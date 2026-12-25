package dev.wystore.background

import android.content.Context
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.wystore.data.EventLog
import dev.wystore.data.GooglePlayUpdateMonitor
import dev.wystore.data.GooglePlayUpdatePolicy
import dev.wystore.data.invalidateInstalledApps
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubInstallState
import dev.wystore.data.GitHubInstallStatePolicy
import dev.wystore.data.GitHubReleasePolicy
import dev.wystore.data.GitHubReleaseSource
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.CheckProblemReason
import dev.wystore.data.MissingFromSourcePolicy
import dev.wystore.data.MissingFromSourceStore
import dev.wystore.data.RuStoreSource
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreNotFoundCache
import dev.wystore.data.UpdateCheckProblem
import dev.wystore.data.delta.RuStoreBatchUpdate
import dev.wystore.R
import dev.wystore.data.StoreRepository
import dev.wystore.data.StoreSettings
import dev.wystore.data.UpdateCheckSummary
import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.selfupdate.SelfUpdateChecker
import dev.wystore.selfupdate.SelfUpdateStatus
import dev.wystore.root.RootInstaller
import dev.wystore.updates.CatalogVersionSkipStore
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import dev.wystore.data.RuStoreRateLimitPolicy

class UpdateCheckWorker(
    appContext: Context,
    parameters: WorkerParameters
) : CoroutineWorker(appContext, parameters) {

    private val repository = StoreRepository(appContext)
    private val ruStoreSource = RuStoreSource.getInstance(appContext)
    private val gitHubSource = GitHubReleaseSource(appContext)
    private val fdroidSource = dev.wystore.data.fdroid.FDroidSource.getInstance(appContext)
    private val queueRepository = QueueRepository.getInstance(appContext)
    private val libraryRepository = dev.wystore.data.library.LibraryRepository.getInstance(appContext)
    private val catalogVersionSkipStore = CatalogVersionSkipStore(appContext)
    private val notFoundCache = StoreNotFoundCache(appContext)

    private fun localizedContext(): Context =
        dev.wystore.localization.AppLocaleController.localizedContext(
            applicationContext,
            repository.settings().language
        )

    override suspend fun doWork(): Result {
        val isManualCheck = inputData.getBoolean(KEY_MANUAL_CHECK, false)
        // One check at a time. The scheduled check and the button run as separate work, and when
        // they overlapped every app was asked about twice at once - which is what made RuStore
        // start answering 429. A scheduled check that finds one running stands down; a manual check
        // preempts any slow periodic check immediately (without cancelling WorkManager's periodic
        // schedule) so the user is never blocked waiting behind a stalled background run.
        if (isManualCheck) {
            manualCheckWaiting = true
            activePeriodicJob?.cancel()
            try {
                CHECK_LOCK.lock()
            } finally {
                manualCheckWaiting = false
            }
            return try {
                runCheck(isManualCheck = true)
            } finally {
                CHECK_LOCK.unlock()
            }
        }
        if (!CHECK_LOCK.tryLock()) return Result.success()
        return try {
            try {
                coroutineScope {
                    val myJob = coroutineContext[Job]
                    activePeriodicJob = myJob
                    try {
                        if (manualCheckWaiting) return@coroutineScope Result.success()
                        runCheck(isManualCheck = false)
                    } finally {
                        if (activePeriodicJob == myJob) activePeriodicJob = null
                    }
                }
            } catch (c: CancellationException) {
                // Only swallow cancellation when preempted by a manual check so WorkManager keeps
                // the periodic schedule intact; rethrow if WorkManager itself stopped this worker.
                if (isStopped) throw c
                Result.success()
            }
        } finally {
            CHECK_LOCK.unlock()
        }
    }

    private suspend fun runCheck(isManualCheck: Boolean): Result {
        val requestedPackage = inputData.getString(KEY_PACKAGE) ?: inputData.getString("package")

        invalidateInstalledApps()
        val installedList = repository.installedApps()
        GooglePlayUpdateMonitor(applicationContext).refresh(installedList)
        val installed = installedList.associateBy { it.packageName }
        val managedApps = repository.retainManagedInstalled(installed.keys)

        val settings = repository.settings()
        val powerSaveMode = runCatching {
            applicationContext.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        }.getOrDefault(false)
        // Standing down here rather than in the constraints: WorkManager has no battery-saver
        // constraint, and a check skipped now simply happens at the next period.
        if (!BackgroundPolicy.shouldRunCheck(
                manual = isManualCheck,
                powerSaveMode = powerSaveMode,
                respectBatterySaver = settings.respectBatterySaver,
                managedAppCount = managedApps.size,
                selfUpdateEnabled = settings.selfUpdateEnabled
            )
        ) {
            if (!isManualCheck && powerSaveMode && settings.respectBatterySaver) {
                runCatching {
                    EventLog(applicationContext).record(
                        packageName = applicationContext.packageName,
                        code = "PERIODIC_CHECK_SKIPPED",
                        detail = "power_save_mode"
                    )
                }
            }
            return Result.success()
        }

        val candidates = managedApps.filter { managed ->
            UpdateCheckPolicy.evaluateAppEligibility(
                isManualCheck = isManualCheck,
                targetPackageName = requestedPackage,
                appPackageName = managed.packageName,
                autoCheckEnabledForApp = managed.autoUpdate,
                showExcludedUpdates = settings.showExcludedUpdates,
                pausedByGooglePlay = GooglePlayUpdatePolicy.isPaused(
                    managed, installed[managed.packageName], settings.continueChecksAfterGooglePlayUpdate
                )
            )
        }

        // An app taken out of auto-updates leaves nothing behind either. A row queued before the
        // switch was turned off - or by an older build, which queued them all - would otherwise sit
        // in the queue for good, since nothing automatic will ever start it. A row the user asked
        // for by hand is theirs and is left alone.
        if (!settings.showExcludedUpdates) {
            for (managed in managedApps.filterNot { it.autoUpdate }) {
                runCatching {
                    queueRepository.snapshotAll()
                        .filter { it.packageName == managed.packageName }
                        .filter { it.state == QueueState.AVAILABLE }
                        .filterNot { QueueOrigin.isUserVisible(it.priority) }
                        .forEach { queueRepository.discard(it.id) }
                }
            }
        }

        var attempted = 0
        var retryableFailures = 0
        var updatesFound = 0
        var problems = 0
        // Named, not just counted: "2 problems" says neither which apps nor whether they are
        // unreachable for a moment or cannot be updated from here at all.
        val problemApps = mutableListOf<UpdateCheckProblem>()
        // A 404 reads the same on every round. Which of them the user has already been told about
        // is decided after the loop; these two are what that decision is made from.
        val missingNow = mutableSetOf<String>()
        val answeredNow = mutableSetOf<String>()
        // Queue rows created by this run, so an unattended download starts only what was just
        // found rather than everything ever left in the queue. Carried with their package names:
        // a row id in the failure log is a UUID nobody can match to an app.
        val queuedThisRun = mutableListOf<QueuedRow>()

        val libraryBatch = if (settings.libraryEnabled && candidates.any { it.source == ManagedSource.WY_STORE }) {
            runCatching {
                withTimeout(BATCH_LOAD_TIMEOUT_MILLIS) {
                    libraryRepository.index(forceRefresh = true).requireFresh()
                }
            }.also {
                val error = it.exceptionOrNull()
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
            }
        } else null
        val fdroidBatch = if (settings.fdroidEnabled && candidates.any { it.source == ManagedSource.FDROID }) {
            val repos = repository.activeFDroidRepositories(settings)
            runCatching {
                withTimeout(FDROID_BATCH_LOAD_TIMEOUT_MILLIS) {
                    fdroidSource.loadAllPackages(repos, forceRefresh = isManualCheck)
                }
            }.also {
                val error = it.exceptionOrNull()
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
            }
        } else null

        val isSingleAppManualCheck = isManualCheck && requestedPackage != null
        val ruStoreCandidates = candidates.mapNotNull { managed ->
            if (managed.source != ManagedSource.RUSTORE) return@mapNotNull null
            val local = installed[managed.packageName] ?: return@mapNotNull null
            managed to local
        }
        val ruStoreBatchOutcomes: Map<String, RuStoreCheckOutcome> = if (ruStoreCandidates.isNotEmpty()) {
            RuStoreBatchUpdateChecker.check(
                candidates = ruStoreCandidates,
                isManualCheck = isManualCheck,
                isSingleAppManualCheck = isSingleAppManualCheck,
                notFoundCache = notFoundCache,
                checkBatchUpdates = { versions ->
                    withTimeout(BATCH_LOAD_TIMEOUT_MILLIS) {
                        ruStoreSource.checkBatchUpdates(versions)
                    }
                },
                batchStoreApps = { pkgs ->
                    withTimeout(BATCH_LOAD_TIMEOUT_MILLIS) {
                        ruStoreSource.batchStoreApps(pkgs)
                    }
                },
                fetchOverallInfo = { pkg ->
                    withTimeout(PER_APP_CHECK_TIMEOUT_MILLIS) {
                        ruStoreSource.details(pkg, includeReviews = false)
                    }
                },
                paceDelay = { delay(RuStoreRateLimitPolicy.CHECK_PACE_MILLIS) },
                onProgress = { checked, _ ->
                    val clamped = checked.coerceAtMost(candidates.size)
                    runCatching {
                        setProgress(
                            UpdateCheckReport.progress(
                                checked = clamped,
                                total = candidates.size,
                                updates = updatesFound,
                                detail = localizedContext().getString(
                                    R.string.check_progress_detail, clamped, candidates.size
                                )
                            )
                        )
                    }
                }
            )
        } else {
            emptyMap()
        }

        for ((index, managed) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            // Nothing was ever published here, so the card the Library shows while a check runs
            // had no counts to display and the check button's only feedback was going grey.
            runCatching {
                setProgress(
                    UpdateCheckReport.progress(
                        checked = index,
                        total = candidates.size,
                        updates = updatesFound,
                        detail = localizedContext().getString(
                            R.string.check_progress_detail, index, candidates.size
                        )
                    )
                )
            }
            val local = installed[managed.packageName] ?: continue
            if (managed.source == ManagedSource.GITHUB && !settings.githubEnabled) {
                continue
            }
            if (managed.source == ManagedSource.WY_STORE && !settings.libraryEnabled) continue
            if (managed.source == ManagedSource.FDROID && !settings.fdroidEnabled) continue

            val priority = if (requestedPackage == managed.packageName) {
                QueueOrigin.USER_VISIBLE_PRIORITY
            } else {
                0
            }

            if (managed.source == ManagedSource.RUSTORE) {
                when (val outcome = ruStoreBatchOutcomes[managed.packageName]) {
                    is RuStoreCheckOutcome.SkippedCachedNotFound -> continue
                    is RuStoreCheckOutcome.UpToDate -> {
                        attempted++
                        answeredNow += managed.packageName
                        continue
                    }
                    is RuStoreCheckOutcome.UpdateAvailable -> {
                        attempted++
                        answeredNow += managed.packageName
                        try {
                            val queuedEntity = enqueueRuStoreUpdateIfEligible(managed, local, outcome.app, priority)
                            if (queuedEntity != null &&
                                queuedEntity.state != QueueState.INSTALLED.name &&
                                queuedEntity.state != QueueState.OFFER_NEXT.name
                            ) {
                                updatesFound++
                                if (queuedEntity.state == QueueState.AVAILABLE.name &&
                                    UpdateCheckPolicy.mayDownloadAfterCheck(managed.autoUpdate) &&
                                    !GooglePlayUpdatePolicy.isPaused(managed, local, settings.continueChecksAfterGooglePlayUpdate)
                                ) {
                                    queuedThisRun += QueuedRow(id = queuedEntity.id, packageName = managed.packageName)
                                }
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (error: Throwable) {
                            problems++
                            problemApps += UpdateCheckProblem(
                                packageName = managed.packageName,
                                label = managed.label.ifBlank { managed.packageName },
                                reason = CheckProblemReason.UNREACHABLE
                            )
                            runCatching {
                                EventLog(applicationContext).record(
                                    packageName = managed.packageName,
                                    code = "CHECK_FAILED",
                                    detail = error.message ?: error::class.java.simpleName
                                )
                            }
                            if (UpdateCheckPolicy.shouldRetryWorker(error)) {
                                retryableFailures++
                            }
                        }
                        continue
                    }
                    is RuStoreCheckOutcome.NotFound -> {
                        attempted++
                        problems++
                        missingNow += managed.packageName
                        problemApps += UpdateCheckProblem(
                            packageName = managed.packageName,
                            label = managed.label.ifBlank { managed.packageName },
                            reason = CheckProblemReason.NOT_IN_SOURCE
                        )
                        runCatching {
                            EventLog(applicationContext).record(
                                packageName = managed.packageName,
                                code = "CHECK_FAILED",
                                detail = outcome.detail
                            )
                        }
                        continue
                    }
                    is RuStoreCheckOutcome.Failed -> {
                        attempted++
                        problems++
                        problemApps += UpdateCheckProblem(
                            packageName = managed.packageName,
                            label = managed.label.ifBlank { managed.packageName },
                            reason = CheckProblemReason.UNREACHABLE
                        )
                        runCatching {
                            EventLog(applicationContext).record(
                                packageName = managed.packageName,
                                code = "CHECK_FAILED",
                                detail = outcome.error.message ?: outcome.error::class.java.simpleName
                            )
                        }
                        if (UpdateCheckPolicy.shouldRetryWorker(outcome.error)) {
                            retryableFailures++
                        }
                        continue
                    }
                    null -> Unit
                }
            }

            try {
                // Paced, so forty apps are not forty requests fired back to back.
                if (attempted > 0 && managed.source != ManagedSource.WY_STORE && managed.source != ManagedSource.FDROID) {
                    delay(RuStoreRateLimitPolicy.CHECK_PACE_MILLIS)
                }
                attempted++
                val queuedEntity = withTimeout(PER_APP_CHECK_TIMEOUT_MILLIS) {
                    when (managed.source) {
                        ManagedSource.RUSTORE -> checkRuStoreUpdate(managed, local, priority)
                        ManagedSource.GITHUB -> checkGitHubUpdate(managed, local.versionName, priority)
                        ManagedSource.WY_STORE -> checkLibraryUpdate(managed, local, priority, requireNotNull(libraryBatch).getOrThrow())
                        ManagedSource.FDROID -> checkFDroidUpdate(managed, local, priority, requireNotNull(fdroidBatch).getOrThrow())
                        null -> null
                    }
                }
                answeredNow += managed.packageName
                if (queuedEntity != null &&
                    queuedEntity.state != QueueState.INSTALLED.name &&
                    queuedEntity.state != QueueState.OFFER_NEXT.name
                ) {
                    updatesFound++
                    // Found, and shown in the queue either way. Only an app the user still lets
                    // update by itself — and whose row is still AVAILABLE (never already
                    // READY_TO_INSTALL / DOWNLOADING / VERIFYING / INSTALLING) — is queued to
                    // start downloading.
                    if (queuedEntity.state == QueueState.AVAILABLE.name &&
                        UpdateCheckPolicy.mayDownloadAfterCheck(managed.autoUpdate) &&
                        !GooglePlayUpdatePolicy.isPaused(managed, local, settings.continueChecksAfterGooglePlayUpdate)
                    ) {
                        queuedThisRun += QueuedRow(id = queuedEntity.id, packageName = managed.packageName)
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                // Treat per-app timeout as a normal UNREACHABLE failure so one hung request never
                // aborts the check or holds CHECK_LOCK indefinitely.
                problems++
                problemApps += UpdateCheckProblem(
                    packageName = managed.packageName,
                    label = managed.label.ifBlank { managed.packageName },
                    reason = CheckProblemReason.UNREACHABLE
                )
                runCatching {
                    EventLog(applicationContext).record(
                        packageName = managed.packageName,
                        code = "CHECK_FAILED",
                        detail = timeout.message ?: "Timed out"
                    )
                }
                if (UpdateCheckPolicy.shouldRetryWorker(timeout)) {
                    retryableFailures++
                }
            } catch (c: CancellationException) {
                throw c
            } catch (error: Throwable) {
                problems++
                problemApps += UpdateCheckProblem(
                    packageName = managed.packageName,
                    label = managed.label.ifBlank { managed.packageName },
                    // "Could not be reached" and "is not there" read the same in a count and mean
                    // opposite things: one is worth waiting out, the other never resolves.
                    reason = if (isMissingFromSource(error)) {
                        missingNow += managed.packageName
                        CheckProblemReason.NOT_IN_SOURCE
                    } else {
                        CheckProblemReason.UNREACHABLE
                    }
                )
                // The count alone tells nobody which app or why; the report needs both.
                runCatching {
                    EventLog(applicationContext).record(
                        packageName = managed.packageName,
                        code = "CHECK_FAILED",
                        detail = error.message ?: error::class.java.simpleName
                    )
                }
                if (UpdateCheckPolicy.shouldRetryWorker(error)) {
                    retryableFailures++
                }
            }
        }

        // Wy Store updates itself through the same queue as everything else, so this only has to
        // put the release in it; download, signature check and confirmation are unchanged.
        if (settings.selfUpdateEnabled && requestedPackage == null) {
            try {
                val status = withTimeout(PER_APP_CHECK_TIMEOUT_MILLIS) {
                    SelfUpdateChecker(applicationContext).check()
                }
                when (status) {
                    is SelfUpdateStatus.Available -> {
                        val selfId = SelfUpdateChecker(applicationContext).enqueue(status.release)
                        val selfRow = queueRepository.getById(selfId)
                        if (selfRow != null &&
                            selfRow.state != QueueState.INSTALLED &&
                            selfRow.state != QueueState.OFFER_NEXT
                        ) {
                            updatesFound++
                            if (selfRow.state == QueueState.AVAILABLE) {
                                queuedThisRun += QueuedRow(
                                    id = selfId,
                                    packageName = applicationContext.packageName
                                )
                            }
                        }
                    }
                    is SelfUpdateStatus.Failed -> {
                        problems++
                        problemApps += UpdateCheckProblem(
                            packageName = applicationContext.packageName,
                            label = applicationContext.getString(R.string.app_name),
                            reason = CheckProblemReason.UNREACHABLE
                        )
                        runCatching {
                            EventLog(applicationContext).record(
                                packageName = applicationContext.packageName,
                                code = "SELF_UPDATE_CHECK_FAILED",
                                detail = status.reason.ifBlank { "Self-update check failed" }
                            )
                        }
                    }
                    else -> Unit
                }
            } catch (timeout: TimeoutCancellationException) {
                problems++
                problemApps += UpdateCheckProblem(
                    packageName = applicationContext.packageName,
                    label = applicationContext.getString(R.string.app_name),
                    reason = CheckProblemReason.UNREACHABLE
                )
                runCatching {
                    EventLog(applicationContext).record(
                        packageName = applicationContext.packageName,
                        code = "SELF_UPDATE_CHECK_FAILED",
                        detail = timeout.message ?: "Timed out"
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (error: Throwable) {
                // The store failing to check itself is worth the same words as any other app.
                problems++
                problemApps += UpdateCheckProblem(
                    packageName = applicationContext.packageName,
                    label = applicationContext.getString(R.string.app_name),
                    reason = CheckProblemReason.UNREACHABLE
                )
                runCatching {
                    EventLog(applicationContext).record(
                        packageName = applicationContext.packageName,
                        code = "SELF_UPDATE_CHECK_FAILED",
                        detail = error.message ?: error::class.java.simpleName
                    )
                }
            }
        }

        // Finding an update is only half of what the user asked for. Fetching it used to require
        // root, so on an ordinary phone the check announced the update and then stood still.
        val rootAvailable = if (settings.autoDownloadUpdates || !settings.rootBackgroundDownloadsEnabled) {
            false
        } else {
            runCatching { RootInstaller().isAvailable() }.getOrDefault(false)
        }
        val willAutoDownload = UpdateCheckPolicy.shouldEnqueueDownload(
            autoDownloadEnabled = settings.autoDownloadUpdates,
            rootBackgroundDownloadsEnabled = settings.rootBackgroundDownloadsEnabled,
            isRootAvailable = rootAvailable
        )
        if (queuedThisRun.isNotEmpty() && willAutoDownload) {
            startDownloads(queuedThisRun)
        }
        if (!isManualCheck) {
            runCatching {
                val coordinator = NotificationCoordinator(applicationContext)
                if (!willAutoDownload) {
                    val availableSnapshots = queueRepository.snapshotAll()
                        .filter { it.state == QueueState.AVAILABLE }
                    if (availableSnapshots.isNotEmpty()) {
                        coordinator.publishAvailableUpdates(availableSnapshots)
                    } else {
                        coordinator.cancelAvailable()
                    }
                } else {
                    coordinator.cancelAvailable()
                }
            }
        }

        // What was actually looked at. The candidate list is what the loop started with, and it
        // steps over apps as it goes - one no longer installed, a Google app the user has not
        // handed over, a GitHub app with GitHub switched off - so reporting its size counted apps
        // that were never checked.
        // Said once, not on every check. The app is still looked up each round and the moment the
        // source answers for it this is forgotten, so an app that comes back and then disappears
        // again is news again. Every occurrence still reaches the failure log either way.
        val missingStore = MissingFromSourceStore(applicationContext)
        val knownMissing = runCatching { missingStore.read() }.getOrDefault(emptySet())
        val newlyMissing = MissingFromSourcePolicy.newlyMissing(knownMissing, missingNow)
        val reportedProblems = UpdateCheckReport.filterReportedProblems(problemApps)
            .filterNot { problem ->
                problem.reason == CheckProblemReason.NOT_IN_SOURCE &&
                    problem.packageName !in newlyMissing
            }
        problems = reportedProblems.size
        runCatching {
            missingStore.write(
                MissingFromSourcePolicy.remember(knownMissing, missingNow, answeredNow)
            )
        }

        val detail = describe(attempted, updatesFound, problems)

        // The Updates screen has always had a "last check" card, and StoreRepository has always had
        // somewhere to put the result — but nothing ever wrote it, so the card never appeared.
        runCatching {
            repository.saveLastUpdateCheck(
                UpdateCheckSummary(
                    finishedAt = System.currentTimeMillis(),
                    checked = attempted,
                    total = managedApps.size,
                    updates = updatesFound,
                    problems = problems,
                    manual = isManualCheck,
                    problemApps = reportedProblems
                )
            )
        }

        // The summary switch in Settings guarded a notification that was never written; a manual
        // check finished with no feedback at all unless it happened to find something.
        runCatching {
            NotificationCoordinator(applicationContext).showCheckSummary(
                manual = isManualCheck,
                updatesFound = updatesFound,
                problems = problems
            )
        }

        return if (UpdateCheckPolicy.shouldRetryCheck(attempted, retryableFailures, runAttemptCount)) {
            Result.retry()
        } else {
            // Progress is dropped the moment a worker finishes, so the closing line has to travel
            // in the output data or the screen that started the check is told nothing.
            Result.success(
                UpdateCheckReport.result(
                    checked = attempted,
                    total = managedApps.size,
                    updates = updatesFound,
                    detail = detail
                )
            )
        }
    }

    /** One line for the snackbar: what was looked at, what was found, what could not be reached. */
    private fun describe(checked: Int, updates: Int, problems: Int): String {
        val localized = localizedContext()
        return when (UpdateCheckReport.outcome(updates, problems)) {
            CheckOutcome.UP_TO_DATE ->
                localized.getString(R.string.check_result_up_to_date, checked)
            CheckOutcome.UPDATES_FOUND ->
                localized.getString(R.string.check_result_updates, checked, updates)
            CheckOutcome.PROBLEMS ->
                localized.getString(R.string.check_result_problems, checked, updates, problems)
        }
    }

    private suspend fun checkLibraryUpdate(
        managed: ManagedApp, local: InstalledApp, priority: Int,
        index: dev.wystore.data.library.LibraryIndex
    ): UpdateQueueEntity? {
        val app = index.applications[managed.packageName]
            ?: throw dev.wystore.data.library.LibraryApplicationMissing(managed.packageName)
        val selection = dev.wystore.data.library.LibraryVariantPolicy.select(app,
            dev.wystore.data.library.LibraryDeviceSpec.current(applicationContext))
        val version = (selection as? dev.wystore.data.library.LibrarySelection.Compatible)?.version
            ?: throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.INCOMPATIBLE,
                detail = "No published library variant supports this device")
        if (!dev.wystore.data.library.LibraryUpdatePolicy.isNewer(local.versionCode, version)) return null
        if (catalogVersionSkipStore.shouldSkip(
                packageName = managed.packageName,
                source = ManagedSource.WY_STORE.name,
                catalogVersionCode = version.versionCode,
                installedVersionCode = local.versionCode
            )
        ) {
            return null
        }
        return queueRepository.enqueueLibraryUpdate(app, version.variantId, priority, managed.sourceRevision)
    }

    private suspend fun checkFDroidUpdate(
        managed: ManagedApp,
        local: InstalledApp,
        priority: Int,
        packagesByName: Map<String, List<dev.wystore.data.fdroid.FDroidPackage>>
    ): UpdateQueueEntity? {
        val candidates = packagesByName[managed.packageName]
            ?.takeIf { it.isNotEmpty() }
            ?: throw FDroidApplicationMissing(managed.packageName)
        val candidate = dev.wystore.data.fdroid.FDroidVersionPolicy.findUpdateAcrossRepos(
            candidates = candidates,
            installedVersionCode = local.versionCode,
            device = dev.wystore.data.fdroid.FDroidDeviceProfile.current(),
            installedSigners = local.signingDigests
        ) ?: return null
        if (catalogVersionSkipStore.shouldSkip(
                packageName = managed.packageName,
                source = ManagedSource.FDROID.name,
                catalogVersionCode = candidate.availableVersion.versionCode,
                installedVersionCode = local.versionCode
            )
        ) {
            return null
        }
        val locale = dev.wystore.localization.AppLocaleController.effectiveLocaleTag(
            applicationContext,
            repository.settings().language
        )
        return queueRepository.enqueueAvailableUpdate(
            packageName = managed.packageName,
            label = candidate.pkg.localizedName(locale).ifBlank { managed.label },
            versionName = candidate.availableVersion.versionName,
            versionCode = candidate.availableVersion.versionCode,
            source = ManagedSource.FDROID,
            priority = priority
        )
    }

    private suspend fun checkRuStoreUpdate(
        managed: ManagedApp,
        local: InstalledApp,
        priority: Int
    ): UpdateQueueEntity? {
        // Not caught here on purpose. Swallowing the failure made an unreachable source look like
        // an app that is already current: the run counted no problem, and the summary said
        // "everything up to date" while every request had failed. The loop above counts it and
        // decides whether the whole check is worth retrying.
        val app = ruStoreSource.details(managed.packageName, includeReviews = false)
        notFoundCache.clear(managed.packageName)
        return enqueueRuStoreUpdateIfEligible(managed, local, app, priority)
    }

    private suspend fun enqueueRuStoreUpdateIfEligible(
        managed: ManagedApp,
        local: InstalledApp,
        app: StoreApp,
        priority: Int
    ): UpdateQueueEntity? {
        if (app.versionCode <= local.versionCode) return null
        if (catalogVersionSkipStore.shouldSkip(
                packageName = managed.packageName,
                source = ManagedSource.RUSTORE.name,
                catalogVersionCode = app.versionCode,
                installedVersionCode = local.versionCode
            )
        ) {
            return null
        }

        // Do not reject or skip updates based on the catalogue's declared signatureHint: stores
        // manage their own signing keys and listing metadata often lags behind actual APK builds
        // or key-rotation lineages. Actual install compatibility is checked once the APK is on
        // disk (and enforced by Android during install).
        return queueRepository.enqueueAvailableUpdate(
            packageName = managed.packageName,
            label = app.name.ifBlank { managed.label },
            versionName = app.versionName,
            versionCode = app.versionCode,
            source = ManagedSource.RUSTORE,
            priority = priority
        )
    }

    /** Returns the queue row when an update was queued for this app, or null when it is current. */
    private suspend fun checkGitHubUpdate(
        managed: ManagedApp,
        localVersionName: String,
        priority: Int
    ): UpdateQueueEntity? {
        val repo = managed.githubRepository ?: return null
        dev.wystore.data.ReservedGitHubRepository.requireAllowed(repo)
        val assetPattern = GitHubCatalog.find(repo.displayName)?.assetPattern()
        // Skips rolling nightly tags and releases with no installable APK; see GitHubReleasePolicy.
        val latest = GitHubReleasePolicy.selectRelease(gitHubSource.releases(repo), assetPattern)
            ?: return null

        // A GitHub release id is not a version code. Comparing the two — a nine-digit release id
        // against an app's versionCode — was always "newer", so every check re-offered an update
        // for an app that was already current. The installed release is tracked instead.
        val installedReleaseId = managed.githubReleaseId
        if (installedReleaseId != null && latest.id == installedReleaseId) return null

        // ...and the release id on its own is not enough either. It is absent for an app adopted
        // rather than installed here, and older installs recorded an asset id in its place, which
        // belongs to a different numbering entirely and can never match. Either way the check kept
        // offering a release the phone was already running, downloading it, and failing
        // verification on "not newer than installed" - reported to the user as a signature
        // problem. The tag says what the release is; that is what gets compared.
        // Only a release that is demonstrably newer. "Current" is the case above; "Unknown" means
        // one of the two version strings could not be read, and queueing on that guess is how the
        // loop started - the archive would be fetched and then refused for not being newer anyway.
        // The app's own page still offers a reinstall by hand when that is what someone wants.
        if (GitHubInstallStatePolicy.stateFor(localVersionName, latest.tagName) !=
            GitHubInstallState.UpdateAvailable
        ) {
            return null
        }

        return queueRepository.enqueueAvailableUpdate(
            packageName = managed.packageName,
            label = managed.label,
            versionName = latest.tagName.removePrefix("v"),
            // Placeholder only: verification replaces it with the version read out of the APK.
            versionCode = latest.id,
            source = ManagedSource.GITHUB,
            priority = priority,
            githubRepository = repo,
            githubReleaseId = latest.id
        )
    }

    /**
     * Fetches what was just found.
     *
     * Hands the queue to [QueuePump.startNext] instead of firing all N downloads at once, so
     * transfers advance sequentially without [dev.wystore.data.local.QueueBusyException]
     * collisions while preserving unattended constraints (Wi-Fi only, charging).
     */
    private suspend fun startDownloads(
        queued: List<QueuedRow>
    ) {
        val hasAvailableRow = queued.any { row ->
            runCatching { queueRepository.getById(row.id)?.state == QueueState.AVAILABLE }.getOrDefault(false)
        }
        if (!hasAvailableRow) return
        QueuePump.startNext(applicationContext)
    }

    /** A row this run created, and the app it belongs to - which is what a report has to name. */
    private data class QueuedRow(val id: String, val packageName: String)

    /** Whether the source answered "no such app" rather than failing to answer at all. */
    private fun isMissingFromSource(error: Throwable): Boolean =
        (error is SourceFormatException && error.error == SourceError.RUSTORE_NOT_FOUND) ||
            error is dev.wystore.data.library.LibraryApplicationMissing ||
            error is FDroidApplicationMissing

    private class FDroidApplicationMissing(packageName: String) :
        NoSuchElementException("F-Droid package not found: $packageName")

    companion object {
        private val CHECK_LOCK = Mutex()
        @Volatile
        private var activePeriodicJob: Job? = null
        @Volatile
        private var manualCheckWaiting: Boolean = false

        private const val BATCH_LOAD_TIMEOUT_MILLIS = 30_000L
        private const val FDROID_BATCH_LOAD_TIMEOUT_MILLIS = 60_000L
        private const val PER_APP_CHECK_TIMEOUT_MILLIS = 20_000L

        const val KEY_MANUAL_CHECK = "manual_check"
        const val KEY_PACKAGE = "package_name"
    }
}

internal sealed class RuStoreCheckOutcome {
    data object SkippedCachedNotFound : RuStoreCheckOutcome()
    data object UpToDate : RuStoreCheckOutcome()
    data class UpdateAvailable(val app: StoreApp) : RuStoreCheckOutcome()
    data class NotFound(val detail: String) : RuStoreCheckOutcome()
    data class Failed(val error: Throwable) : RuStoreCheckOutcome()
}

/**
 * Coordinates RuStore batch update checks (`applicationData/newApps` + `v2/showcase/store-app`),
 * [StoreNotFoundCache] skipping/population, and per-app `overallInfo` fallback.
 */
internal object RuStoreBatchUpdateChecker {
    suspend fun check(
        candidates: List<Pair<ManagedApp, InstalledApp>>,
        isManualCheck: Boolean = false,
        isSingleAppManualCheck: Boolean = false,
        notFoundCache: StoreNotFoundCache,
        nowMillis: Long = System.currentTimeMillis(),
        checkBatchUpdates: suspend (Map<String, Long>) -> List<RuStoreBatchUpdate>,
        batchStoreApps: suspend (List<String>) -> List<StoreApp>,
        fetchOverallInfo: suspend (String) -> StoreApp,
        paceDelay: suspend () -> Unit = {},
        onProgress: suspend (checked: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, RuStoreCheckOutcome> {
        runCatching { notFoundCache.prune(nowMillis) }
        val outcomes = LinkedHashMap<String, RuStoreCheckOutcome>()
        val toCheck = mutableListOf<Pair<ManagedApp, InstalledApp>>()

        // Manual checks always bypass the 404 cache so a user explicitly re-checking apps
        // sees newly restored or previously missed listings right away.
        val skipCachedNotFound = !isManualCheck && !isSingleAppManualCheck
        for (pair in candidates) {
            val pkg = pair.first.packageName
            if (skipCachedNotFound && notFoundCache.isCachedNotFound(pkg, nowMillis)) {
                outcomes[pkg] = RuStoreCheckOutcome.SkippedCachedNotFound
            } else {
                toCheck += pair
            }
        }
        if (toCheck.isEmpty()) return outcomes

        var lastReportedChecked = -1
        suspend fun reportProgress(checked: Int) {
            if (checked != lastReportedChecked) {
                lastReportedChecked = checked
                onProgress(checked, toCheck.size)
            }
        }

        if (!isSingleAppManualCheck) {
            val batchUpdates = try {
                checkBatchUpdates(toCheck.associate { (managed, local) -> managed.packageName to local.versionCode })
            } catch (cancellation: CancellationException) {
                if (cancellation !is TimeoutCancellationException) throw cancellation
                null
            } catch (_: Throwable) {
                null
            }

            if (batchUpdates != null) {
                val updatesByPkg = batchUpdates.associateBy { it.packageName }
                val batchMeta = try {
                    batchStoreApps(toCheck.map { it.first.packageName })
                } catch (cancellation: CancellationException) {
                    if (cancellation !is TimeoutCancellationException) throw cancellation
                    null
                } catch (_: Throwable) {
                    null
                }

                if (batchMeta != null) {
                    val metaByPkg = batchMeta.associateBy { it.packageName }
                    var overallInfoCalls = 0
                    for ((index, pair) in toCheck.withIndex()) {
                        val (managed, local) = pair
                        val pkg = managed.packageName
                        val batchUpdate = updatesByPkg[pkg]
                        val meta = metaByPkg[pkg]
                        val candidateVersion = maxOf(batchUpdate?.versionCode ?: 0L, meta?.versionCode ?: 0L)

                        when {
                            candidateVersion > local.versionCode || (meta == null && batchUpdate == null) -> {
                                // Both candidate updates (which need full versionName/details) and
                                // packages omitted from batch responses (which can happen transiently
                                // or for restricted showcase items) are confirmed via overallInfo.
                                reportProgress(index)
                                if (overallInfoCalls > 0) paceDelay()
                                overallInfoCalls++
                                outcomes[pkg] = resolveViaOverallInfo(
                                    pkg = pkg,
                                    localVersionCode = local.versionCode,
                                    notFoundCache = notFoundCache,
                                    nowMillis = nowMillis,
                                    fetchOverallInfo = fetchOverallInfo
                                )
                                reportProgress(index + 1)
                            }
                            else -> {
                                notFoundCache.clear(pkg)
                                outcomes[pkg] = RuStoreCheckOutcome.UpToDate
                            }
                        }
                    }
                    return outcomes
                }
            }
        }

        // Per-app fallback (used for single-app manual checks or when batch endpoints fail).
        var perAppCalls = 0
        for ((index, pair) in toCheck.withIndex()) {
            reportProgress(index)
            if (perAppCalls > 0) paceDelay()
            perAppCalls++
            val (managed, local) = pair
            outcomes[managed.packageName] = resolveViaOverallInfo(
                pkg = managed.packageName,
                localVersionCode = local.versionCode,
                notFoundCache = notFoundCache,
                nowMillis = nowMillis,
                fetchOverallInfo = fetchOverallInfo
            )
            reportProgress(index + 1)
        }
        return outcomes
    }

    private suspend fun resolveViaOverallInfo(
        pkg: String,
        localVersionCode: Long,
        notFoundCache: StoreNotFoundCache,
        nowMillis: Long,
        fetchOverallInfo: suspend (String) -> StoreApp
    ): RuStoreCheckOutcome = try {
        val app = fetchOverallInfo(pkg)
        notFoundCache.clear(pkg)
        if (app.versionCode > localVersionCode) {
            RuStoreCheckOutcome.UpdateAvailable(app)
        } else {
            RuStoreCheckOutcome.UpToDate
        }
    } catch (cancellation: CancellationException) {
        if (cancellation !is TimeoutCancellationException) throw cancellation
        RuStoreCheckOutcome.Failed(cancellation)
    } catch (error: Throwable) {
        if (error is SourceFormatException && error.error == SourceError.RUSTORE_NOT_FOUND) {
            notFoundCache.markNotFound(pkg, nowMillis)
            RuStoreCheckOutcome.NotFound(error.message ?: "RuStore HTTP 404")
        } else {
            RuStoreCheckOutcome.Failed(error)
        }
    }
}
