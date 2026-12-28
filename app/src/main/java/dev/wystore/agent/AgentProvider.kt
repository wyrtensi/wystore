package dev.wystore.agent

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.wystore.background.TransferDispatcher
import dev.wystore.data.AppSourceChoice
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubReleasePolicy
import dev.wystore.data.GitHubReleaseSource
import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedSource
import dev.wystore.data.ReservedGitHubRepository
import dev.wystore.data.RuStoreSource
import dev.wystore.data.StoreRepository
import dev.wystore.data.StoreSettings
import dev.wystore.data.fdroid.FDroidDeviceProfile
import dev.wystore.data.fdroid.FDroidPackage
import dev.wystore.data.fdroid.FDroidSource
import dev.wystore.data.fdroid.FDroidVersionPolicy
import dev.wystore.data.library.LibraryApplication
import dev.wystore.data.library.LibraryDeviceSpec
import dev.wystore.data.library.LibraryIndex
import dev.wystore.data.library.LibraryRepository
import dev.wystore.data.library.LibrarySelection
import dev.wystore.data.library.LibraryVariantPolicy
import dev.wystore.data.local.UpdateQueueDao
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.data.local.toSnapshot
import dev.wystore.localization.AppLocaleController
import dev.wystore.updates.GitHubInstallScheduler
import dev.wystore.updates.QueueCoordinator
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.SourceSelectionCoordinator
import dev.wystore.updates.SourceSwitchResult
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileNotFoundException

/**
 * Lets an agent on a computer install a list of apps through Wy Store over adb, without root.
 *
 *     adb shell content call --uri content://app.wystore.agent --method install --arg "ru.one,wystore:ru.two,github:owner/repo"
 *     adb shell content call --uri content://app.wystore.agent --method install --arg "ru.two" --extra source:s:wystore
 *     adb shell content call --uri content://app.wystore.agent --method status
 *     adb shell "content read --uri content://app.wystore.agent/artifact/<id>/0 | pm install-write -S <size> <session> 0.apk -"
 *     adb shell content call --uri content://app.wystore.agent --method installed --arg <id>
 *
 * Every answer is a Bundle holding one `json` string. Only the shell and root may call it; see
 * [AgentPolicy.isAllowedCaller]. The design is in docs/plans/2026-10-09-adb-agent-install.md and
 * tools/wystore_adb_install.py drives the whole round.
 */
class AgentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        requireAllowedCaller()
        val context = requireNotNull(context).applicationContext
        val json = runBlocking {
            when (method) {
                METHOD_INSTALL -> install(context, arg, extras?.getString(EXTRA_SOURCE))
                METHOD_STATUS -> status(context, arg)
                METHOD_INSTALLED -> installed(context, arg)
                METHOD_CANCEL -> cancel(context, arg)
                else -> error("unknown method $method")
            }
        }
        return Bundle().apply { putString(KEY_JSON, json) }
    }

    private sealed interface ResolvedTarget {
        val source: ManagedSource

        data class RuStore(val packageName: String, val label: String) : ResolvedTarget {
            override val source = ManagedSource.RUSTORE
        }

        data class Library(
            val packageName: String,
            val app: LibraryApplication? = null,
            val variantId: String? = null
        ) : ResolvedTarget {
            override val source = ManagedSource.WY_STORE
        }

        data class FDroid(val packageName: String, val label: String) : ResolvedTarget {
            override val source = ManagedSource.FDROID
        }

        data class GitHub(
            val repository: GitHubRepository,
            val requestedPackageName: String? = null
        ) : ResolvedTarget {
            override val source = ManagedSource.GITHUB
        }
    }

    private suspend fun install(
        context: Context,
        arg: String?,
        defaultSourceArg: String?
    ): String {
        val parsed = AgentPolicy.parseInstallRequests(arg, defaultSourceArg)
        val repository = QueueRepository.getInstance(context)
        val dao = WyStoreDatabase.getInstance(context).updateQueueDao
        val handoff = AdbHandoff(context)
        val storeRepository = StoreRepository(context)
        val settings = storeRepository.settings()
        val libraryDevice = LibraryDeviceSpec.current(context)
        val fdroidDevice = FDroidDeviceProfile.current()
        val locale = AppLocaleController.effectiveLocaleTag(context, settings.language)

        val fdroidActive = settings.fdroidEnabled && storeRepository.activeFDroidRepositories(settings).isNotEmpty()

        var libraryIndexLoaded = false
        var cachedLibraryIndex: LibraryIndex? = null
        suspend fun libraryIndex(): LibraryIndex? {
            if (!libraryIndexLoaded) {
                libraryIndexLoaded = true
                cachedLibraryIndex = probeWithTimeout(SOURCE_PROBE_TIMEOUT_MS) {
                    LibraryRepository.getInstance(context).index().value
                }
            }
            return cachedLibraryIndex
        }

        var fdroidPackagesLoaded = false
        var cachedFDroidPackages: Map<String, List<FDroidPackage>>? = null
        suspend fun fdroidPackages(): Map<String, List<FDroidPackage>>? {
            if (!fdroidPackagesLoaded) {
                fdroidPackagesLoaded = true
                val repos = storeRepository.activeFDroidRepositories(settings)
                cachedFDroidPackages = if (repos.isEmpty()) {
                    emptyMap()
                } else {
                    probeWithTimeout(FDROID_PROBE_TIMEOUT_MS) {
                        FDroidSource.getInstance(context).loadAllPackages(repos)
                    }
                }
            }
            return cachedFDroidPackages
        }

        suspend fun resolveAuto(packageName: String): ResolvedTarget {
            val managed = storeRepository.managedApps().firstOrNull { it.packageName == packageName }
            when (
                AgentPolicy.preferredManagedSourceForAuto(
                    managed = managed,
                    libraryEnabled = settings.libraryEnabled,
                    fdroidEnabled = fdroidActive,
                    githubEnabled = settings.githubEnabled
                )
            ) {
                ManagedSource.RUSTORE -> return ResolvedTarget.RuStore(
                    packageName = packageName,
                    label = managed?.label?.ifBlank { packageName } ?: packageName
                )
                ManagedSource.WY_STORE -> return ResolvedTarget.Library(packageName = packageName)
                ManagedSource.FDROID -> return ResolvedTarget.FDroid(
                    packageName = packageName,
                    label = managed?.label?.ifBlank { packageName } ?: packageName
                )
                ManagedSource.GITHUB -> {
                    val repo = managed?.githubRepository
                        ?: managed?.knownGithubRepository
                        ?: GitHubCatalog.findByPackage(packageName)?.repository
                    if (repo != null && ReservedGitHubRepository.error(repo) == null) {
                        return ResolvedTarget.GitHub(
                            repository = repo,
                            requestedPackageName = packageName
                        )
                    }
                }
                null -> Unit
            }

            val ruStoreApp = probeWithTimeout(SOURCE_PROBE_TIMEOUT_MS) {
                RuStoreSource.getInstance(context).details(packageName, includeReviews = false)
            }
            if (ruStoreApp != null) {
                return ResolvedTarget.RuStore(
                    packageName = packageName,
                    label = ruStoreApp.name.ifBlank { packageName }
                )
            }
            if (settings.libraryEnabled) {
                val libApp = libraryIndex()?.applications?.get(packageName)
                if (libApp != null) {
                    val compatible = LibraryVariantPolicy.select(libApp, libraryDevice) as? LibrarySelection.Compatible
                    if (compatible != null) {
                        return ResolvedTarget.Library(
                            packageName = packageName,
                            app = libApp,
                            variantId = compatible.version.variantId
                        )
                    }
                }
            }
            if (fdroidActive) {
                val candidates = fdroidPackages()?.get(packageName).orEmpty()
                if (candidates.isNotEmpty()) {
                    val installedSigners = storeRepository.installedAppFresh(packageName)?.signingDigests.orEmpty()
                    val matched = FDroidVersionPolicy.selectBestPackageAndVersion(
                        candidates = candidates,
                        device = fdroidDevice,
                        requiredSigners = installedSigners
                    ) ?: FDroidVersionPolicy.selectBestPackageAndVersion(
                        candidates = candidates,
                        device = fdroidDevice
                    )
                    if (matched != null) {
                        return ResolvedTarget.FDroid(
                            packageName = packageName,
                            label = matched.first.localizedName(locale).ifBlank { packageName }
                        )
                    }
                }
            }
            if (settings.githubEnabled) {
                val curated = GitHubCatalog.findByPackage(packageName)
                if (curated != null) {
                    return ResolvedTarget.GitHub(
                        repository = curated.repository,
                        requestedPackageName = packageName
                    )
                }
            }
            // Fall back to RuStore when offline or unresolved so plain RuStore requests never regress.
            return ResolvedTarget.RuStore(packageName = packageName, label = packageName)
        }

        val queued = JsonArray()
        for (request in parsed.valid) {
            val resolved = when (request.source) {
                AgentPolicy.RequestedSource.AUTO -> resolveAuto(requireNotNull(request.packageName))
                AgentPolicy.RequestedSource.RUSTORE -> ResolvedTarget.RuStore(
                    packageName = requireNotNull(request.packageName),
                    label = requireNotNull(request.packageName)
                )
                AgentPolicy.RequestedSource.WY_STORE -> ResolvedTarget.Library(
                    packageName = requireNotNull(request.packageName)
                )
                AgentPolicy.RequestedSource.FDROID -> ResolvedTarget.FDroid(
                    packageName = requireNotNull(request.packageName),
                    label = requireNotNull(request.packageName)
                )
                AgentPolicy.RequestedSource.GITHUB -> ResolvedTarget.GitHub(
                    repository = requireNotNull(request.githubRepository),
                    requestedPackageName = request.packageName
                )
            }
            queued.add(
                enqueueResolved(
                    context = context,
                    target = resolved,
                    settings = settings,
                    repository = repository,
                    dao = dao,
                    handoff = handoff,
                    storeRepository = storeRepository,
                    libraryDevice = libraryDevice,
                    loadLibraryIndex = ::libraryIndex
                )
            )
        }
        return JsonObject().apply {
            add("queued", queued)
            add("invalid", JsonArray().apply { parsed.invalid.forEach(::add) })
            add("overLimit", JsonArray().apply { parsed.overLimit.forEach(::add) })
            parsed.invalidSource?.let { addProperty("invalidSource", it) }
        }.toString()
    }

    private suspend fun enqueueResolved(
        context: Context,
        target: ResolvedTarget,
        settings: StoreSettings,
        repository: QueueRepository,
        dao: UpdateQueueDao,
        handoff: AdbHandoff,
        storeRepository: StoreRepository,
        libraryDevice: LibraryDeviceSpec,
        loadLibraryIndex: suspend () -> LibraryIndex?
    ): JsonObject = when (target) {
        is ResolvedTarget.RuStore -> enqueuePackageSource(
            context = context,
            packageName = target.packageName,
            label = target.label,
            source = ManagedSource.RUSTORE,
            choice = AppSourceChoice.RuStore(target.packageName),
            repository = repository,
            dao = dao,
            handoff = handoff,
            storeRepository = storeRepository
        )
        is ResolvedTarget.FDroid -> {
            if (!settings.fdroidEnabled) {
                errorJson(target.packageName, ManagedSource.FDROID, "source FDROID is disabled")
            } else if (storeRepository.activeFDroidRepositories(settings).isEmpty()) {
                errorJson(target.packageName, ManagedSource.FDROID, "no enabled F-Droid repositories")
            } else {
                enqueuePackageSource(
                    context = context,
                    packageName = target.packageName,
                    label = target.label,
                    source = ManagedSource.FDROID,
                    choice = AppSourceChoice.FDroid(target.packageName),
                    repository = repository,
                    dao = dao,
                    handoff = handoff,
                    storeRepository = storeRepository
                )
            }
        }
        is ResolvedTarget.Library -> enqueueLibrary(
            context = context,
            target = target,
            settings = settings,
            repository = repository,
            dao = dao,
            handoff = handoff,
            storeRepository = storeRepository,
            libraryDevice = libraryDevice,
            loadLibraryIndex = loadLibraryIndex
        )
        is ResolvedTarget.GitHub -> enqueueGitHub(
            context = context,
            target = target,
            settings = settings,
            repository = repository,
            dao = dao,
            handoff = handoff,
            storeRepository = storeRepository
        )
    }

    private suspend fun ensureManagedSource(
        context: Context,
        storeRepository: StoreRepository,
        packageName: String,
        targetSource: ManagedSource,
        choice: AppSourceChoice,
        githubRepository: GitHubRepository? = null
    ): String? {
        val managed = storeRepository.managedApps().firstOrNull { it.packageName == packageName }
            ?: return null
        val sameSource = managed.source == targetSource &&
            (targetSource != ManagedSource.GITHUB || managed.githubRepository == githubRepository)
        if (sameSource || managed.sourceRevision == 0L) return null
        val result = runCatching {
            SourceSelectionCoordinator(context).select(packageName, choice)
        }.getOrElse { error ->
            return error.message ?: "could not switch managed source"
        }
        return when (result) {
            is SourceSwitchResult.Saved -> null
            is SourceSwitchResult.InstallInProgress -> "install already in progress"
            is SourceSwitchResult.VerificationRequired ->
                "signature mismatch with installed app; switch source in Wy Store first"
        }
    }

    private suspend fun enqueuePackageSource(
        context: Context,
        packageName: String,
        label: String,
        source: ManagedSource,
        choice: AppSourceChoice,
        repository: QueueRepository,
        dao: UpdateQueueDao,
        handoff: AdbHandoff,
        storeRepository: StoreRepository
    ): JsonObject {
        ensureManagedSource(context, storeRepository, packageName, source, choice)?.let { error ->
            return errorJson(packageName, source, error)
        }
        val created = repository.enqueueManualInstall(packageName, label, source)
        // Nothing created means the queue is already working on this package; that row is
        // what the agent gets, rather than a refusal it would have to work around.
        val row = created ?: dao.getByPackage(packageName)
            .filter { it.source == source.name && it.state !in FINISHED }
            .maxByOrNull { it.updatedAt }
            ?: return errorJson(packageName, source, "not queued")
        handoff.mark(row.id)
        if (created != null && row.state == QueueState.AVAILABLE.name) {
            TransferDispatcher.dispatch(context, row.id, label = row.label)
        }
        return queuedJson(
            packageName = row.packageName,
            source = source,
            id = row.id,
            state = row.state
        )
    }

    private suspend fun enqueueLibrary(
        context: Context,
        target: ResolvedTarget.Library,
        settings: StoreSettings,
        repository: QueueRepository,
        dao: UpdateQueueDao,
        handoff: AdbHandoff,
        storeRepository: StoreRepository,
        libraryDevice: LibraryDeviceSpec,
        loadLibraryIndex: suspend () -> LibraryIndex?
    ): JsonObject {
        if (!settings.libraryEnabled) {
            return errorJson(target.packageName, ManagedSource.WY_STORE, "source WY_STORE is disabled")
        }
        val app = target.app ?: loadLibraryIndex()?.applications?.get(target.packageName)
            ?: return errorJson(target.packageName, ManagedSource.WY_STORE, "not found in Wy Store Library")
        val variantId = target.variantId ?: run {
            val selected = LibraryVariantPolicy.select(app, libraryDevice) as? LibrarySelection.Compatible
            selected?.version?.variantId
        } ?: return errorJson(target.packageName, ManagedSource.WY_STORE, "no compatible Wy Store Library variant")

        ensureManagedSource(
            context = context,
            storeRepository = storeRepository,
            packageName = target.packageName,
            targetSource = ManagedSource.WY_STORE,
            choice = AppSourceChoice.Library(target.packageName)
        )?.let { error ->
            return errorJson(target.packageName, ManagedSource.WY_STORE, error)
        }

        val created = runCatching {
            repository.enqueueLibraryUpdate(
                app = app,
                variantId = variantId,
                priority = QueueOrigin.USER_REQUESTED_PRIORITY,
                sourceRevision = storeRepository.sourceRevision(target.packageName),
                manual = true
            )
        }.getOrElse { error ->
            return errorJson(
                target.packageName,
                ManagedSource.WY_STORE,
                error.message ?: "could not queue Wy Store Library install"
            )
        }
        val row = created ?: dao.getByPackage(target.packageName)
            .filter { it.source == ManagedSource.WY_STORE.name && it.state !in FINISHED }
            .maxByOrNull { it.updatedAt }
            ?: return errorJson(target.packageName, ManagedSource.WY_STORE, "not queued")
        handoff.mark(row.id)
        if (created != null && row.state == QueueState.AVAILABLE.name) {
            TransferDispatcher.dispatch(context, row.id, label = row.label)
        }
        return queuedJson(
            packageName = row.packageName,
            source = ManagedSource.WY_STORE,
            id = row.id,
            state = row.state
        )
    }

    private suspend fun enqueueGitHub(
        context: Context,
        target: ResolvedTarget.GitHub,
        settings: StoreSettings,
        repository: QueueRepository,
        dao: UpdateQueueDao,
        handoff: AdbHandoff,
        storeRepository: StoreRepository
    ): JsonObject {
        val repo = target.repository
        if (!settings.githubEnabled) {
            return errorJson(
                target.requestedPackageName ?: repo.displayName,
                ManagedSource.GITHUB,
                "source GITHUB is disabled",
                githubRepository = repo
            )
        }
        if (ReservedGitHubRepository.error(repo) != null) {
            return errorJson(
                target.requestedPackageName ?: repo.displayName,
                ManagedSource.GITHUB,
                "reserved repository",
                githubRepository = repo
            )
        }
        val curated = GitHubCatalog.find(repo.displayName)
        val expectedPackageName = AgentPolicy.resolveGitHubExpectedPackageName(
            repository = repo,
            requestedPackageName = target.requestedPackageName
        )
        if (expectedPackageName != null) {
            ensureManagedSource(
                context = context,
                storeRepository = storeRepository,
                packageName = expectedPackageName,
                targetSource = ManagedSource.GITHUB,
                choice = AppSourceChoice.GitHub(repo, expectedPackageName),
                githubRepository = repo
            )?.let { error ->
                return errorJson(expectedPackageName, ManagedSource.GITHUB, error, githubRepository = repo)
            }
        }

        // Reuse an existing in-flight, ready, available, or paused row for this repository
        // (its packageName may already have been updated from the placeholder to the real APK id,
        // and background checks may already hold an AVAILABLE row with a resolved release id).
        val repoRows = dao.getAll().filter {
            it.source == ManagedSource.GITHUB.name &&
                it.githubRepositoryOwner.equals(repo.owner, ignoreCase = true) &&
                it.githubRepositoryName.equals(repo.name, ignoreCase = true)
        }
        val reusable = AgentPolicy.selectReusableGitHubRow(repoRows.map { it.toSnapshot() })
            ?.let { match -> repoRows.firstOrNull { it.id == match.id } }
        if (reusable != null) {
            if (reusable.state == QueueState.PAUSED.name) {
                repository.resume(reusable.id)
            }
            if (reusable.state == QueueState.AVAILABLE.name || reusable.state == QueueState.PAUSED.name) {
                repository.markUserRequested(reusable.id)
            }
            val row = repository.getEntityById(reusable.id) ?: reusable
            handoff.mark(row.id)
            if (row.state == QueueState.AVAILABLE.name) {
                TransferDispatcher.dispatch(context, row.id, label = row.label)
            }
            return queuedJson(
                packageName = row.packageName,
                source = ManagedSource.GITHUB,
                id = row.id,
                state = row.state,
                githubRepository = repo
            )
        }

        val latestRelease = probeWithTimeout(SOURCE_PROBE_TIMEOUT_MS) {
            val releases = GitHubReleaseSource(context).releases(repo)
            GitHubReleasePolicy.selectRelease(releases, curated?.assetPattern())
        }
        val releaseId = latestRelease?.id
        val queuePackageName = GitHubInstallScheduler.queuePackageName(repo, expectedPackageName)
        val label = curated?.title ?: repo.name
        val enqueued = repository.enqueueAvailableUpdate(
            packageName = queuePackageName,
            label = label,
            versionName = "",
            versionCode = releaseId ?: 0L,
            source = ManagedSource.GITHUB,
            priority = QueueOrigin.USER_REQUESTED_PRIORITY,
            githubRepository = repo,
            githubReleaseId = releaseId
        )
        val row = if (enqueued.state in RESTARTABLE_STATES || enqueued.state == QueueState.PAUSED.name) {
            repository.resetForRetry(enqueued.id, errorCode = null, errorDetail = null)
            repository.getEntityById(enqueued.id) ?: enqueued
        } else {
            enqueued
        }
        handoff.mark(row.id)
        if (row.state == QueueState.AVAILABLE.name) {
            TransferDispatcher.dispatch(context, row.id, label = row.label)
        }
        return queuedJson(
            packageName = row.packageName,
            source = ManagedSource.GITHUB,
            id = row.id,
            state = row.state,
            githubRepository = repo
        )
    }

    private suspend fun <T> probeWithTimeout(timeoutMs: Long, block: suspend () -> T): T? =
        withTimeoutOrNull(timeoutMs) {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                null
            }
        }

    private fun queuedJson(
        packageName: String,
        source: ManagedSource,
        id: String,
        state: String,
        githubRepository: GitHubRepository? = null
    ): JsonObject = JsonObject().apply {
        addProperty("package", packageName)
        addProperty("source", source.name)
        githubRepository?.let { addProperty("githubRepository", it.displayName) }
        addProperty("id", id)
        addProperty("state", state)
    }

    private fun errorJson(
        packageName: String,
        source: ManagedSource,
        error: String,
        githubRepository: GitHubRepository? = null
    ): JsonObject = JsonObject().apply {
        addProperty("package", packageName)
        addProperty("source", source.name)
        githubRepository?.let { addProperty("githubRepository", it.displayName) }
        addProperty("error", error)
    }

    private suspend fun status(context: Context, arg: String?): String {
        val repository = QueueRepository.getInstance(context)
        val handoff = AdbHandoff(context)
        val wanted = arg?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: handoff.ids()
        val rows = wanted.mapNotNull { id ->
            val entity = repository.getEntityById(id)
            if (entity == null) {
                // The row was removed in the app; nothing will ever come of the mark.
                handoff.unmark(id)
                return@mapNotNull null
            }
            val sizes = if (entity.state == QueueState.READY_TO_INSTALL.name) {
                repository.artifactFilesFor(id).map { it.length() }
            } else {
                emptyList()
            }
            AgentPolicy.RowStatus(entity.toSnapshot(), sizes)
        }
        return AgentPolicy.statusJson(rows)
    }

    private suspend fun installed(context: Context, arg: String?): String {
        val id = arg?.trim().orEmpty()
        val result = AdbHandoff(context).confirm(id)
        return JsonObject().apply {
            addProperty("id", id)
            when (result) {
                AdbHandoff.Confirmation.Confirmed -> addProperty("confirmed", true)
                is AdbHandoff.Confirmation.Refused -> {
                    addProperty("confirmed", false)
                    addProperty("reason", result.reason)
                }
            }
        }.toString()
    }

    private suspend fun cancel(context: Context, arg: String?): String {
        val id = arg?.trim().orEmpty()
        runCatching { QueueCoordinator(context).cancel(id) }
        AdbHandoff(context).unmark(id)
        return JsonObject().apply { addProperty("id", id); addProperty("canceled", true) }.toString()
    }

    /** `content://app.wystore.agent/artifact/<queueId>/<index>`, read-only, verified copies only. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        requireAllowedCaller()
        if (mode != "r") throw FileNotFoundException("read-only")
        val segments = uri.pathSegments
        if (segments == listOf("diagnostics")) {
            val context = requireNotNull(context).applicationContext
            val report = runBlocking {
                dev.wystore.data.DiagnosticsReport.render(
                    dev.wystore.data.DiagnosticsCollector(context).collect(), System.currentTimeMillis())
            }
            return openPipeHelper(uri, "text/plain", null, report) { output, _, _, _, text ->
                ParcelFileDescriptor.AutoCloseOutputStream(output).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
            }
        }
        if (segments.size != 3 || segments[0] != "artifact") throw FileNotFoundException("unknown uri")
        val id = segments[1]
        val index = segments[2].toIntOrNull() ?: throw FileNotFoundException("bad index")
        val context = requireNotNull(context).applicationContext
        if (!AdbHandoff(context).isHandedOff(id)) throw FileNotFoundException("not handed off")
        val file = runBlocking {
            val repository = QueueRepository.getInstance(context)
            val entity = repository.getEntityById(id)
            if (entity?.state != QueueState.READY_TO_INSTALL.name) null
            else repository.artifactFilesFor(id).getOrNull(index)
        } ?: throw FileNotFoundException("no artifact $index for $id")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun requireAllowedCaller() {
        if (!AgentPolicy.isAllowedCaller(Binder.getCallingUid())) {
            throw SecurityException("Only adb shell may use the Wy Store agent interface")
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = when {
        uri.pathSegments == listOf("diagnostics") -> "text/plain"
        uri.pathSegments.firstOrNull() == "artifact" -> "application/vnd.android.package-archive"
        else -> null
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val METHOD_INSTALL = "install"
        const val METHOD_STATUS = "status"
        const val METHOD_INSTALLED = "installed"
        const val METHOD_CANCEL = "cancel"
        const val EXTRA_SOURCE = "source"
        const val KEY_JSON = "json"
        const val SOURCE_PROBE_TIMEOUT_MS = 8_000L
        const val FDROID_PROBE_TIMEOUT_MS = 10_000L
        val FINISHED = setOf(QueueState.INSTALLED.name, QueueState.CANCELED.name, QueueState.SKIPPED.name, QueueState.OFFER_NEXT.name)
        val RESTARTABLE_STATES = setOf(QueueState.FAILED.name, QueueState.CANCELED.name, QueueState.SKIPPED.name)
    }
}
