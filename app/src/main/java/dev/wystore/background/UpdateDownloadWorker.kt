package dev.wystore.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import android.os.Build
import dev.wystore.data.CatalogRepository
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubReleasePolicy
import dev.wystore.data.GitHubReleaseSource
import dev.wystore.data.GitHubRepository
import dev.wystore.data.GooglePlayUpdatePolicy
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.RuStoreSource
import dev.wystore.data.SecureArtifactDownloader
import dev.wystore.data.SigningVerifier
import dev.wystore.data.VerificationError
import dev.wystore.data.StoreRepository
import dev.wystore.data.local.QueueBusyException
import dev.wystore.data.invalidateInstalledApps
import dev.wystore.data.classifyThrowable
import dev.wystore.data.logInternalFailure
import dev.wystore.root.RootInstaller
import dev.wystore.selfupdate.SelfUpdateChecker
import dev.wystore.updates.GitHubInstallScheduler
import dev.wystore.updates.InstallMode
import dev.wystore.updates.InstalledAppRegistrar
import dev.wystore.updates.InstallModePolicy
import dev.wystore.updates.AutoInstallStore
import dev.wystore.updates.BackgroundInstaller
import dev.wystore.data.EventLog
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.AvailableUpdateVersion
import dev.wystore.updates.MetadataCheckedDownload
import dev.wystore.updates.UnverifiedSourceConsent
import dev.wystore.updates.UnverifiedSourceStore
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.model.QueueAction
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import dev.wystore.updates.QueueRecoveryPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

class UpdateDownloadWorker(
    appContext: Context,
    parameters: WorkerParameters
) : CoroutineWorker(appContext, parameters) {

    private val queueRepository = QueueRepository.getInstance(appContext)
    private val executor = TransferExecutor(appContext, queueRepository)

    /**
     * The notification Android shows while this transfer runs.
     *
     * Below API 31 WorkManager carries an expedited request as a foreground service, and it asks
     * for this before [doWork] is ever entered. The inherited implementation throws, so every
     * transfer a user started on Android 9, 10 or 11 died there: the work failed before any of
     * this app's code ran, the queue row stayed at AVAILABLE, and nothing was recorded because
     * the recording happens inside [doWork]. The buttons looked dead because they were.
     *
     * It has to answer even when the row cannot be read, so the notification falls back to a
     * title without the app's name rather than letting an exception kill the transfer.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val item = inputData.getString(KEY_QUEUE_ID)
            ?.let { queueId -> runCatching { queueRepository.getById(queueId) }.getOrNull() }
        return DownloadForegroundInfoFactory.createForegroundInfo(
            context = applicationContext,
            label = item?.label,
            packageName = item?.packageName
        )
    }

    override suspend fun doWork(): Result {
        val queueId = inputData.getString(KEY_QUEUE_ID) ?: return Result.failure()
        val item = queueRepository.getById(queueId) ?: return Result.failure()

        val allowForeground = inputData.getBoolean(KEY_ALLOW_FOREGROUND, true)
        if (shouldPromoteToForeground(
                sdkInt = Build.VERSION.SDK_INT,
                allowForegroundFlag = allowForeground,
                isAppForeground = TransferDispatcher.isProcessInForeground(),
                isIgnoringBatteryOptimizations = TransferDispatcher.isIgnoringBatteryOptimizations(applicationContext)
            )
        ) {
            // Promotion can still be refused if the app transitions to background mid-race or
            // notifications are blocked; let WorkManager continue the download instead of failing.
            runCatching {
                setForeground(
                    DownloadForegroundInfoFactory.createForegroundInfo(
                        context = applicationContext,
                        label = item.label,
                        packageName = item.packageName
                    )
                )
            }
        }

        return try {
            executor.execute(queueId, priorAttempts = runAttemptCount)
            // The transfer slot is free again; whatever is queued behind this can have it. Without
            // this the next item would sit at AVAILABLE until someone pressed "start" by hand.
            QueuePump.startNext(applicationContext)
            Result.success()
        } catch (busy: QueueBusyException) {
            // Another item holds the one transfer slot. This row stays AVAILABLE and is started by
            // whoever finishes; being second in line is not a failure and must not be shown as one.
            Result.success()
        } catch (cancellation: CancellationException) {
            // Pause, cancel and skip all arrive as a cancellation, and are told apart by the row:
            // whoever decided marks it before stopping the work. A row still marked as in flight
            // was stopped by nobody's decision - the system ran out of time for a background job,
            // lost the network it was waiting on, or the work was replaced. That used to be
            // written down as a cancellation: the download was never started again, and the rows
            // behind it waited for a pump that runs only when a transfer ends by itself. Such a row goes
            // back in line with its bytes, and WorkManager runs the stopped work again.
            settleStopped(applicationContext, queueRepository, queueId)
            throw cancellation
        } catch (error: Throwable) {
            if (!currentCoroutineContext().isActive) {
                settleStopped(applicationContext, queueRepository, queueId)
                currentCoroutineContext().ensureActive()
            }
            val currentState = runCatching { queueRepository.getById(queueId)?.state }.getOrNull()
            if (RunnerStopPolicy.shouldIgnoreTransferFailure(currentState)) {
                settleStopped(applicationContext, queueRepository, queueId)
                if (currentState == null) {
                    runCatching { workingDirectory(queueId).deleteRecursively() }
                }
                return Result.success()
            }
            val failure = classifyThrowable(error)
            logInternalFailure(queueId, failure, error)
            // A WorkManager retry re-enters doWork() and starts from StartDownload, which is only
            // legal from AVAILABLE/CHECKING. Parking a retryable failure in FAILED would make the
            // next attempt throw on its very first transition, so the row is reset to AVAILABLE
            // instead and only a terminal failure is recorded as FAILED.
            if (failure.retryable && runAttemptCount < MAX_RUN_ATTEMPTS) {
                runCatching { queueRepository.resetForRetry(queueId, failure.code, failure.detail, preserveProgress = true) }
                runCatching { QueuePump.startHigherPriorityIfWaiting(applicationContext, queueId) }
                Result.retry()
            } else {
                runCatching { queueRepository.markFailed(queueId, failure.code, failure.detail) }
                // Nothing will resume this, so the partial bytes are dead weight - unless the
                // refusal is one the user is about to be asked about. Answering "take it anyway"
                // is an answer about the file that was refused, and it should act on that file
                // rather than spend the whole transfer again to arrive at the same bytes.
                if (!UnverifiedSourceConsent.isAnswerable(failure.code, failure.detail)) {
                    runCatching { workingDirectory(queueId).deleteRecursively() }
                }
                // A background download that died used to be silent: the error switch in Settings
                // guarded a method with no callers.
                runCatching {
                    NotificationCoordinator(applicationContext)
                        .publishErrors(queueRepository.failedSnapshots())
                }
                QueuePump.startNext(applicationContext)
                Result.failure()
            }
        }
    }

    class TransferExecutor(
        private val context: Context,
        private val queueRepository: QueueRepository
    ) {
        private val ruStoreSource = RuStoreSource.getInstance(context)
        private val gitHubSource = GitHubReleaseSource(context)
        private val fdroidSource = dev.wystore.data.fdroid.FDroidSource.getInstance(context)
        private val downloader = SecureArtifactDownloader(context)
        private val coordinator = NotificationCoordinator(context)
        private val storeRepository = StoreRepository(context)

        suspend fun execute(queueId: String, priorAttempts: Int = 0) = withContext(Dispatchers.IO) {
            val entity = queueRepository.getEntityById(queueId)
                ?: throw IllegalArgumentException("Queue item not found: $queueId")

            dev.wystore.updates.SourceSelectionCoordinator.requireCurrent(context, entity)

            // One row, one runner. Losing the claim means something else is already carrying this
            // transfer, which is nothing to report and nothing to clean up: the files on disk
            // belong to whoever holds the row.
            if (!queueRepository.claimForDownload(queueId)) return@withContext

            val executionToken = TransferExecutionTracker.begin(queueId)
            val transferGeneration = coordinator.beginTransfer(queueId)
            try {
            // Kept across attempts on purpose: partial files are what makes a resumed download
            // possible, and wiping the directory on entry meant every retry restarted from zero.
            val tempDir = File(context.cacheDir, "download_$queueId").apply { mkdirs() }

            if (discardBlockedAutomatic(queueId)) {
                tempDir.deleteRecursively()
                return@withContext
            }

            // Kept alongside the files so verification can enforce the fingerprint the source
            // advertised, and so the artifact row records what the source claimed.
            var sourceSignatureHint: String? = null
            var sourceArtifactHash: String? = null
            var libraryVersion: dev.wystore.data.library.ResolvedLibraryVersion? = null

            val downloadedFiles: List<File>? = try {
                when (entity.source) {
                    ManagedSource.WY_STORE.name -> {
                        val stored = dev.wystore.data.library.LibraryRequestCodec.decode(
                            entity.libraryRequestJson ?: error("Missing library install request"))
                        require(stored.application.packageName == entity.packageName && stored.sourceRevision == entity.sourceRevision)
                        val device = dev.wystore.data.library.LibraryDeviceSpec.current(context)
                        val repo = dev.wystore.data.library.LibraryRepository.getInstance(context)
                        var application = stored.application
                        val compatible = dev.wystore.data.library.LibraryVariantPolicy.select(application.copy(
                            variants = application.variants.filter { it.id == stored.variantId }), device)
                        val initial = (compatible as? dev.wystore.data.library.LibrarySelection.Compatible)?.version
                            ?: throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.INCOMPATIBLE,
                                detail = "The stored library variant no longer supports this device")
                        val result = dev.wystore.data.library.LibraryTransfer.download(initial,
                            resolveLatest = {
                                application = repo.index(forceRefresh = true).requireFresh().applications[entity.packageName]
                                    ?: throw dev.wystore.data.library.LibraryApplicationMissing(entity.packageName)
                                (dev.wystore.data.library.LibraryVariantPolicy.select(application, device)
                                    as? dev.wystore.data.library.LibrarySelection.Compatible)?.version
                                    ?: throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.INCOMPATIBLE,
                                        detail = "No replacement library variant supports this device")
                            },
                            allowed = { version ->
                                val item = queueRepository.getEntityById(queueId)
                                item != null && item.state == QueueState.DOWNLOADING.name &&
                                    !isUnattendedBlocked(queueId, storeRepository.installedAppFresh(entity.packageName)) &&
                                    (QueueOrigin.isUserRequested(item.priority) ||
                                        storeRepository.installedAppFresh(entity.packageName)?.let {
                                            version.versionCode > it.versionCode
                                        } == true)
                            },
                            onResolved = { version ->
                                queueRepository.updateLibraryRequest(queueId, application, version.variantId, entity.sourceRevision)
                            }
                        ) { version ->
                            val deltaPatchingEnabled = storeRepository.settings().deltaPatchingEnabled
                            val installedPackage = if (deltaPatchingEnabled && version.deltas.isNotEmpty()) {
                                dev.wystore.data.InstalledPackageLookup.packageInfo(
                                    context.packageManager,
                                    entity.packageName,
                                    dev.wystore.data.SigningFlags.forSdk(Build.VERSION.SDK_INT)
                                )
                            } else {
                                null
                            }
                            val isUpgrade = installedPackage != null && installedPackage.longVersionCode < version.versionCode
                            val installedByNormSha256 = if (
                                dev.wystore.data.delta.DeltaPatchingPolicy.shouldAttemptDelta(
                                    deltaPatchingEnabled = deltaPatchingEnabled,
                                    isUpgrade = isUpgrade
                                ) && version.deltas.isNotEmpty()
                            ) {
                                buildMap<String, File> {
                                    val candidateFiles = buildList {
                                        installedPackage?.applicationInfo?.sourceDir
                                            ?.takeIf { it.isNotBlank() }?.let(::File)?.let(::add)
                                        installedPackage?.applicationInfo?.splitSourceDirs
                                            ?.filter { it.isNotBlank() }?.map(::File)?.let(::addAll)
                                    }.filter { it.isFile && it.canRead() }
                                    for (apkFile in candidateFiles) {
                                        runCatching {
                                            dev.wystore.data.delta.NormalizedApkInputStream(apkFile).use { stream ->
                                                dev.wystore.data.delta.RuStoreDeltaPatcher.sha256(stream)
                                            }
                                        }.getOrNull()?.let { normSha ->
                                            put(normSha.lowercase(), apkFile)
                                        }
                                    }
                                }
                            } else {
                                emptyMap()
                            }

                            val deltaBudget = readDeltaMemoryBudget()
                            val planned = dev.wystore.data.delta.DeltaTransferSupport.planLibraryDownloads(
                                artifacts = version.artifacts,
                                deltas = version.deltas,
                                installedByNormSha256 = installedByNormSha256,
                                maxWindowLog = deltaBudget.maxWindowLog,
                                maxBaseApkBytes = deltaBudget.maxBaseApkBytes
                            )
                            val progressTracker = dev.wystore.data.delta.CumulativeTransferProgress(planned.plannedTotalBytes)
                            val artifactCount = version.artifacts.size
                            var patchedSplits = 0
                            var totalSavedBytes = 0L
                            val files = planned.artifacts.map { plannedItem ->
                                currentCoroutineContext().ensureActive()
                                val index = plannedItem.index
                                val artifact = plannedItem.artifact
                                val matchedDelta = plannedItem.matchedDelta
                                val patchedFile = if (matchedDelta != null) {
                                    val (delta, sourceApk) = matchedDelta
                                    val deltaWorkDir = File(tempDir, "${version.publicationHash}/delta_${artifact.sha256}").apply { mkdirs() }
                                    val patchedOut = File(tempDir, "${version.publicationHash}/${artifact.sha256}/patched.apk")
                                    if (dev.wystore.data.delta.DeltaTransferSupport.canReusePatchedLibraryApk(
                                            patchedOut = patchedOut,
                                            expectedSize = artifact.size,
                                            expectedSha256 = artifact.sha256
                                        )
                                    ) {
                                        runCatching { deltaWorkDir.deleteRecursively() }
                                        patchedSplits += 1
                                        totalSavedBytes += (artifact.size - delta.totalDownloadBytes).coerceAtLeast(0L)
                                        val reusedProgress = progressTracker.markItemCompleted(
                                            actualItemBytes = delta.totalDownloadBytes,
                                            artifactIndex = index + 1,
                                            artifactCount = artifactCount
                                        )
                                        reportProgress(queueId, reusedProgress, coordinator, transferGeneration)
                                        patchedOut
                                    } else {
                                        val insufficientSpaceDetail = insufficientDeltaSpaceDetail(
                                            declaredTargetBytes = artifact.size,
                                            sourceApkBytes = sourceApk.length(),
                                            workDir = deltaWorkDir,
                                            fallbackDir = tempDir
                                        )
                                        if (insufficientSpaceDetail != null) {
                                            runCatching {
                                                EventLog(context).record(
                                                    packageName = entity.packageName,
                                                    code = "LIBRARY_DELTA_FALLBACK",
                                                    detail = insufficientSpaceDetail
                                                )
                                            }
                                            runCatching { deltaWorkDir.deleteRecursively() }
                                            progressTracker.adjustForFallback(
                                                oldItemPlannedBytes = delta.totalDownloadBytes,
                                                newItemPlannedBytes = artifact.size
                                            )
                                            null
                                        } else try {
                                        val patchFile = downloader.downloadGitHubApk(
                                            dev.wystore.data.GitHubAsset(
                                                0,
                                                delta.patch.name,
                                                delta.patch.size,
                                                delta.patch.url,
                                                "sha256:${delta.patch.sha256}"
                                            ),
                                            File(deltaWorkDir, "patch"),
                                            requiresExactSelection = true
                                        ) { progress ->
                                            currentCoroutineContext().ensureActive()
                                            reportProgress(
                                                queueId,
                                                progressTracker.onDownloaderProgress(
                                                    itemProgress = progress,
                                                    artifactIndex = index + 1,
                                                    artifactCount = artifactCount
                                                ),
                                                coordinator,
                                                transferGeneration
                                            )
                                        }
                                        val sigFile = downloader.downloadGitHubApk(
                                            dev.wystore.data.GitHubAsset(
                                                0,
                                                delta.signatureBlock.name,
                                                delta.signatureBlock.size,
                                                delta.signatureBlock.url,
                                                "sha256:${delta.signatureBlock.sha256}"
                                            ),
                                            File(deltaWorkDir, "sig"),
                                            requiresExactSelection = true
                                        ) { progress ->
                                            currentCoroutineContext().ensureActive()
                                            reportProgress(
                                                queueId,
                                                progressTracker.onDownloaderProgress(
                                                    itemProgress = progress.copy(
                                                        downloadedBytes = delta.patch.size + progress.downloadedBytes
                                                    ),
                                                    artifactIndex = index + 1,
                                                    artifactCount = artifactCount
                                                ),
                                                coordinator,
                                                transferGeneration
                                            )
                                        }
                                        dev.wystore.data.delta.RuStoreDeltaPatcher.applyPatch(
                                            baseApkFile = sourceApk,
                                            patchFile = patchFile,
                                            signatureBlockFile = sigFile,
                                            outputApkFile = patchedOut,
                                            workDir = deltaWorkDir,
                                            expectedPatchSha256 = delta.patch.sha256,
                                            expectedSignatureBlockSha256 = delta.signatureBlock.sha256,
                                            expectedSourceNormApkSha256 = delta.fromNormSha256,
                                            expectedFinalApkSha256 = artifact.sha256,
                                            windowLog = delta.windowLog,
                                            maxWindowLog = deltaBudget.maxWindowLog,
                                            maxBaseApkBytes = deltaBudget.maxBaseApkBytes,
                                            allowMappedDictionary = deltaBudget.is64Bit,
                                            targetSizeBytes = dev.wystore.data.delta.DeltaPatchingPolicy
                                                .estimatedTargetSizeBytes(artifact.size, sourceApk.length())
                                        )
                                        patchedSplits += 1
                                        totalSavedBytes += (artifact.size - delta.totalDownloadBytes).coerceAtLeast(0L)
                                        val completedProgress = progressTracker.markItemCompleted(
                                            actualItemBytes = delta.totalDownloadBytes,
                                            artifactIndex = index + 1,
                                            artifactCount = artifactCount,
                                            preserveSpeed = true
                                        )
                                        reportProgress(queueId, completedProgress, coordinator, transferGeneration)
                                        deltaWorkDir.deleteRecursively()
                                        patchedOut
                                    } catch (cancellation: CancellationException) {
                                        throw cancellation
                                    } catch (error: Throwable) {
                                        currentCoroutineContext().ensureActive()
                                        if (dev.wystore.data.delta.DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                                                error = error,
                                                priorAttempts = priorAttempts
                                            )
                                        ) {
                                            throw error
                                        }
                                        runCatching {
                                            EventLog(context).record(
                                                packageName = entity.packageName,
                                                code = "LIBRARY_DELTA_FALLBACK",
                                                detail = error.message ?: error::class.java.simpleName
                                            )
                                        }
                                        runCatching { patchedOut.delete() }
                                        runCatching { deltaWorkDir.deleteRecursively() }
                                        progressTracker.adjustForFallback(
                                            oldItemPlannedBytes = delta.totalDownloadBytes,
                                            newItemPlannedBytes = artifact.size
                                        )
                                        null
                                    }
                                    }
                                } else {
                                    null
                                }
                                if (patchedFile != null) {
                                    patchedFile
                                } else {
                                    val downloadedFile = downloader.downloadGitHubApk(
                                        dev.wystore.data.GitHubAsset(
                                            0,
                                            artifact.name,
                                            artifact.size,
                                            artifact.url,
                                            "sha256:${artifact.sha256}"
                                        ),
                                        File(tempDir, "${version.publicationHash}/${artifact.sha256}"),
                                        requiresExactSelection = true
                                    ) { progress ->
                                        currentCoroutineContext().ensureActive()
                                        reportProgress(
                                            queueId,
                                            progressTracker.onDownloaderProgress(
                                                itemProgress = progress,
                                                artifactIndex = index + 1,
                                                artifactCount = artifactCount
                                            ),
                                            coordinator,
                                            transferGeneration
                                        )
                                    }
                                    val completedProgress = progressTracker.markItemCompleted(
                                        actualItemBytes = artifact.size,
                                        artifactIndex = index + 1,
                                        artifactCount = artifactCount,
                                        preserveSpeed = true
                                    )
                                    reportProgress(queueId, completedProgress, coordinator, transferGeneration)
                                    downloadedFile
                                }
                            }
                            if (patchedSplits > 0) {
                                runCatching {
                                    EventLog(context).record(
                                        packageName = entity.packageName,
                                        code = dev.wystore.data.DiagnosticsReport.EVENT_LIBRARY_DELTA_APPLIED,
                                        detail = dev.wystore.data.delta.DeltaTransferSupport.formatDeltaAppliedDetail(
                                            patchedSplits = patchedSplits,
                                            totalSplits = artifactCount,
                                            savedBytes = totalSavedBytes
                                        )
                                    )
                                }
                            }
                            dev.wystore.data.library.LibraryFileIntegrity.requireMatches(files, version.artifacts)
                            files
                        }
                        libraryVersion = result?.version
                        sourceSignatureHint = result?.version?.preliminaryCertificates(device.sdk)?.singleOrNull()
                        if (result == null && queueRepository.getEntityById(queueId)?.state != QueueState.DOWNLOADING.name) {
                            throw CancellationException("Library request was paused or canceled during resolution")
                        }
                        if (result == null) queueRepository.discardAutomatic(queueId)
                        result?.data
                    }
                    ManagedSource.RUSTORE.name -> {
                        val storeApp = ruStoreSource.details(entity.packageName, includeReviews = false)
                        // The name the source publishes, so the queue and the ready-to-install
                        // cards stop showing a package name for anything installed from a card.
                        queueRepository.updateLabel(queueId, storeApp.name)
                        // ...and its picture, for the same cards. An app being installed for the
                        // first time is on no launcher yet, so there is nothing else to draw.
                        runCatching {
                            CatalogRepository.getInstance(context)
                                .rememberIcons(listOf(storeApp))
                        }
                        val version = AvailableUpdateVersion.RuStore(storeApp.versionCode)
                        checkedDownload(queueId, version) {
                            val settings = storeRepository.settings()
                            val sessionsRefused = effectiveSessionsRefused(
                                sessionsRefused = dev.wystore.updates.SessionInstallSupport(context).sessionsRefused(),
                                settings = settings
                            )
                            val deltaPatchingEnabled = settings.deltaPatchingEnabled
                            val installedPackage = if (deltaPatchingEnabled) {
                                dev.wystore.data.InstalledPackageLookup.packageInfo(
                                    context.packageManager,
                                    entity.packageName,
                                    dev.wystore.data.SigningFlags.forSdk(Build.VERSION.SDK_INT)
                                )
                            } else {
                                null
                            }
                            val existingVersionCode = installedPackage?.longVersionCode
                            // Only request a delta patch when enabled in Settings and for an actual
                            // upgrade; reinstalls and ownership transfers need full artifacts.
                            val isUpgrade = existingVersionCode != null && existingVersionCode < storeApp.versionCode
                            val attemptDelta = dev.wystore.data.delta.DeltaPatchingPolicy.shouldAttemptDelta(
                                deltaPatchingEnabled = deltaPatchingEnabled,
                                isUpgrade = isUpgrade
                            )
                            val baseApkFile = if (attemptDelta) {
                                installedPackage?.applicationInfo?.sourceDir
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let(::File)
                                    ?.takeIf { it.isFile && it.canRead() }
                            } else {
                                null
                            }
                            val splitApkFiles = if (attemptDelta) {
                                installedPackage?.applicationInfo?.splitSourceDirs
                                    ?.filter { it.isNotBlank() }
                                    ?.map(::File)
                                    ?.filter { it.isFile && it.canRead() }
                                    .orEmpty()
                            } else {
                                emptyList()
                            }
                            val installedByNormHash = LinkedHashMap<String, File>()
                            val installedBaseNormHash = baseApkFile?.let { file ->
                                runCatching {
                                    dev.wystore.data.delta.NormalizedApkInputStream(file).use {
                                        dev.wystore.data.delta.XxHash64.hash(it)
                                    }.lowercase()
                                }.getOrNull()?.also { hash ->
                                    installedByNormHash[hash] = file
                                }
                            }
                            val installedSplitNormHashes = splitApkFiles.mapNotNull { file ->
                                runCatching {
                                    dev.wystore.data.delta.NormalizedApkInputStream(file).use {
                                        dev.wystore.data.delta.XxHash64.hash(it)
                                    }.lowercase()
                                }.getOrNull()?.also { hash ->
                                    installedByNormHash[hash] = file
                                }
                            }
                            val installedFingerprints = if (attemptDelta) {
                                installedPackage?.let {
                                    SigningVerifier.installedDigests(it).toList()
                                }.orEmpty()
                            } else {
                                emptyList()
                            }
                            val plan = ruStoreSource.resolveDownloadPlan(
                                app = storeApp,
                                forceWithoutSplits = false,
                                existingVersionCode = if (attemptDelta) existingVersionCode else null,
                                installedSignatureFingerprints = installedFingerprints,
                                installedBaseNormHash = installedBaseNormHash,
                                installedSplitNormHashes = installedSplitNormHashes
                            )
                            sourceSignatureHint = storeApp.signatureHint
                            sourceArtifactHash = plan.downloads.firstOrNull()?.fileInfo?.hash
                            // Resolving links is another network wait. Google Play may have
                            // installed this version while that request was in flight.
                            checkedDownload(queueId, version) {
                                downloadRuStorePlan(
                                    plan = plan,
                                    storeApp = storeApp,
                                    packageName = entity.packageName,
                                    tempDir = tempDir,
                                    sessionsRefused = sessionsRefused,
                                    deltaPatchingEnabled = attemptDelta,
                                    baseApkFile = baseApkFile,
                                    installedByNormHash = installedByNormHash,
                                    queueId = queueId,
                                    transferGeneration = transferGeneration,
                                    priorAttempts = priorAttempts,
                                    onFullArtifactsFallback = { wholeArtifacts ->
                                        sourceArtifactHash = wholeArtifacts.firstOrNull()?.sourceHash
                                    }
                                )
                            }
                        }
                    }
                    ManagedSource.FDROID.name -> {
                        val repos = storeRepository.activeFDroidRepositories()
                        val device = dev.wystore.data.fdroid.FDroidDeviceProfile.current()
                        val installedSigners = storeRepository.installedAppFresh(entity.packageName)
                            ?.signingDigests.orEmpty()
                        val allCandidates = fdroidSource.loadAllPackages(repos)[entity.packageName].orEmpty()
                        if (allCandidates.isEmpty()) {
                            throw dev.wystore.data.TransferFailure(
                                retryable = false,
                                code = dev.wystore.updates.model.QueueErrorCode.SOURCE_CHANGED,
                                detail = "Package not found in enabled F-Droid repositories"
                            )
                        }
                        val (fdroidPkg, version) = dev.wystore.data.fdroid.FDroidVersionPolicy
                            .selectBestPackageAndVersion(
                                candidates = allCandidates,
                                device = device,
                                requiredSigners = installedSigners
                            )
                            ?: dev.wystore.data.fdroid.FDroidVersionPolicy
                                .selectBestPackageAndVersion(
                                    candidates = allCandidates,
                                    device = device
                                )
                            ?: throw dev.wystore.data.TransferFailure(
                                retryable = false,
                                code = dev.wystore.updates.model.QueueErrorCode.INCOMPATIBLE,
                                detail = "No compatible F-Droid APK for this device"
                            )
                        val locale = dev.wystore.localization.AppLocaleController.effectiveLocaleTag(
                            context,
                            storeRepository.settings().language
                        )
                        queueRepository.updateLabel(queueId, fdroidPkg.localizedName(locale))
                        runCatching {
                            CatalogRepository.getInstance(context)
                                .rememberIcons(listOf(fdroidPkg.toStoreApp(ManagedSource.FDROID, locale, version)))
                        }
                        sourceSignatureHint = version.signerSha256.singleOrNull()
                        sourceArtifactHash = version.sha256
                        checkedDownload(queueId, AvailableUpdateVersion.FDroid(version.versionCode)) {
                            val file = fdroidSource.downloadApk(fdroidPkg, version, tempDir) { progress ->
                                currentCoroutineContext().ensureActive()
                                reportProgress(queueId, progress, coordinator, transferGeneration)
                            }
                            listOf(file)
                        }
                    }
                    ManagedSource.GITHUB.name -> {
                        val repo = GitHubRepository(
                            owner = entity.githubRepositoryOwner ?: error("Missing GitHub owner"),
                            name = entity.githubRepositoryName ?: error("Missing GitHub repo name")
                        )
                        if (!dev.wystore.updates.SupersededDownloads.isSelfUpdate(entity)) {
                            dev.wystore.data.ReservedGitHubRepository.requireAllowed(repo)
                        }
                        // Rows written by an older build were named after the asset file. The name
                        // of the app is what belongs in a list of apps, so it is corrected here too
                        // and not only where the row is created.
                        queueRepository.updateLabel(
                            queueId,
                            // Wy Store is not in the curated catalogue, so its own update was
                            // relabelled after the repository and appeared as "wystore".
                            if (entity.packageName == context.packageName) {
                                SelfUpdateChecker.APP_LABEL
                            } else {
                                GitHubCatalog.find(repo.displayName)?.title ?: repo.name
                            }
                        )
                        val isSelfUpdate = dev.wystore.updates.SupersededDownloads.isSelfUpdate(entity)
                        val assetChoice = dev.wystore.updates.GitHubAssetChoice(context)
                        var selectedReleaseTag: String? = null
                        var selectedRelease: dev.wystore.data.GitHubRelease? = null
                        val asset = assetChoice.prepareDownload(
                            queueId = queueId,
                            requiresExactSelection = entity.requiresUpdateOwnership
                        ) {
                            val releases = gitHubSource.releases(repo)
                            val assetPattern = GitHubCatalog.find(repo.displayName)?.assetPattern()
                            // A pinned release id can point at a tag whose APK was removed, and the
                            // newest tag is often a rolling nightly or a notes-only release, so both
                            // paths fall back to the newest release that actually has an installable
                            // asset instead of throwing.
                            // The file a person picked, when they picked one - see GitHubAssetChoice.
                            val chosenAsset = assetChoice.chosen(queueId)
                            val release = entity.githubReleaseId
                                ?.let { id -> releases.firstOrNull { it.id == id } }
                                ?.takeIf { release ->
                                    GitHubReleasePolicy.apkAssets(release, assetPattern).isNotEmpty() ||
                                        (chosenAsset != null && release.assets.any { it.id == chosenAsset })
                                }
                                ?: GitHubReleasePolicy.selectRelease(releases, assetPattern)
                                ?: error("No APK asset in GitHub release")
                            selectedReleaseTag = release.tagName
                            selectedRelease = release
                            dev.wystore.updates.GitHubAssetChoice.pick(
                                // Any APK of the release: "show all files" offers ones the catalogue's
                                // pattern would have hidden.
                                candidates = GitHubReleasePolicy.apkAssets(release),
                                chosenId = chosenAsset
                            ) {
                                GitHubReleasePolicy.preferredAsset(
                                    assets = GitHubReleasePolicy.apkAssets(release, assetPattern),
                                    supportedAbis = Build.SUPPORTED_ABIS.toList(),
                                    deviceSdk = Build.VERSION.SDK_INT
                                )
                            }
                        } ?: error("No APK asset in GitHub release")

                        checkedDownload(queueId, AvailableUpdateVersion.GitHub(selectedReleaseTag)) {
                            val patchedSelfUpdate = if (
                                isSelfUpdate &&
                                storeRepository.settings().deltaPatchingEnabled &&
                                selectedRelease != null
                            ) {
                                trySelfUpdateDelta(
                                    queueId = queueId,
                                    release = selectedRelease!!,
                                    targetApkAsset = asset,
                                    tempDir = tempDir,
                                    transferGeneration = transferGeneration,
                                    priorAttempts = priorAttempts
                                )
                            } else {
                                null
                            }
                            if (patchedSelfUpdate != null) {
                                listOf(patchedSelfUpdate)
                            } else {
                                val file = downloader.downloadGitHubApk(
                                    asset, tempDir, requiresExactSelection = entity.requiresUpdateOwnership
                                ) { progress ->
                                    currentCoroutineContext().ensureActive()
                                    reportProgress(queueId, progress, coordinator, transferGeneration)
                                }
                                listOf(file)
                            }
                        }
                    }
                    else -> error("Unknown source: ${entity.source}")
                }
            } catch (t: Throwable) {
                // The files stay: whether they are worth keeping is decided in doWork, which keeps
                // them for a retry and for a pause - the bytes are the whole point of pausing - and
                // deletes them once the transfer is over for good. Deleting them here emptied the
                // directory before that decision was ever reached.
                coordinator.cancelTransfer(queueId, transferGeneration)
                throw t
            }

            if (downloadedFiles == null) {
                tempDir.deleteRecursively()
                coordinator.cancelTransfer(queueId, transferGeneration)
                return@withContext
            }

            try {
                // Paused or cancelled after the last progress tick: the row is no longer this
                // runner's, exactly as reportProgress would have found a moment earlier. Taking the
                // step anyway threw on the refused transition and recorded Wy Store itself failing,
                // with the bytes the pause was meant to keep deleted.
                if (queueRepository.getById(queueId)?.state != QueueState.DOWNLOADING) {
                    throw CancellationException("Queue item $queueId is no longer downloading")
                }
                queueRepository.transition(queueId, QueueAction.StartVerification)

                // A GitHub row is created from a release asset, whose file name says nothing about
                // the package inside. Asserting the placeholder would fail every GitHub install, so
                // the package name is adopted from the archive instead of asserted against.
                val expectedPackageName = entity.packageName.takeIf {
                    entity.source != ManagedSource.GITHUB.name || !GitHubInstallScheduler.isPlaceholder(it)
                }
                val installed = expectedPackageName?.let(storeRepository::installedAppFresh)
                val currentItem = queueRepository.getEntityById(queueId)
                    ?: throw CancellationException("Queue item $queueId was removed")
                dev.wystore.updates.SourceSelectionCoordinator.requireCurrent(context, currentItem)
                val verification = SigningVerifier.verifyArtifacts(
                    packageManager = context.packageManager,
                    files = downloadedFiles,
                    installed = installed,
                    expectedPackageName = expectedPackageName,
                    expectedSourceDigest = sourceSignatureHint,
                    // Set only where the user was shown this exact refusal and answered it.
                    acceptedSourceDigest = UnverifiedSourceStore(context)
                        .acceptedArchiveDigest(entity.packageName, sourceSignatureHint),
                    // "Hand updates to Wy Store" and "reinstall" are requests to install the
                    // version that is already there - that install is the whole point, since it is
                    // what makes Wy Store the installer of record.
                    allowReinstall = QueueOrigin.isUserRequested(currentItem.priority)
                )
                libraryVersion?.let { expected ->
                    if (!dev.wystore.data.library.LibraryArchivePolicy.matches(expected, verification.identity, downloadedFiles.size)) {
                        throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.INTEGRITY,
                            detail = "Library archive identity differs from the selected immutable set")
                    }
                }
                // Not newer than what is installed means there was nothing to fetch. For a check
                // nobody asked for that is neither a failure nor an install: reported as a failure
                // it left a red row about an app that is perfectly up to date. But the same silence
                // swallowed downloads people started by hand - "hand updates to Wy Store" on an app
                // the catalogue is behind fetched the whole APK, dropped it, said nothing, and
                // offered the button again. Written down either way, so the diagnostics report has
                // it the first time rather than the third.
                if (verification.error == VerificationError.DOWNGRADE) {
                    runCatching {
                        EventLog(context).record(
                            packageName = entity.packageName,
                            code = VerificationError.DOWNGRADE.name,
                            detail = "source ${verification.identity.versionCode} < installed ${installed?.versionCode}"
                        )
                    }
                    tempDir.deleteRecursively()
                    if (QueueOrigin.isUserRequested(currentItem.priority)) {
                        throw dev.wystore.data.TransferFailure(
                            retryable = false,
                            code = dev.wystore.updates.model.QueueErrorCode.DOWNGRADE,
                            detail = VerificationError.DOWNGRADE.name
                        )
                    }
                    if (installed != null) {
                        runCatching {
                            dev.wystore.updates.CatalogVersionSkipStore(context).record(
                                packageName = entity.packageName,
                                source = entity.source,
                                catalogVersionCode = entity.versionCode,
                                installedVersionCode = installed.versionCode
                            )
                        }
                    }
                    queueRepository.discard(queueId)
                    return@withContext
                }
                if (!verification.isValid) {
                    // The one refusal that is a question rather than a verdict: both fingerprints
                    // are written down here so the row can ask about them and a later answer can
                    // name the file it was given for.
                    // An answer given on the app's page says the installed copy is the file this
                    // source serves. The file just proved otherwise, so the answer goes with it -
                    // and the page stops repeating a claim the download disproved.
                    if (verification.error == VerificationError.SIGNATURE_MISMATCH) {
                        runCatching { UnverifiedSourceStore(context).clear(entity.packageName) }
                    }
                    if (verification.error == VerificationError.SOURCE_FINGERPRINT_MISMATCH) {
                        runCatching {
                            UnverifiedSourceStore(context).rememberRefusal(
                                packageName = entity.packageName,
                                advertisedDigest = sourceSignatureHint,
                                archiveDigests = verification.identity.signingDigests
                            )
                        }
                    }
                    // Surfaced to the user through the queue's typed error code, not this text.
                    throw dev.wystore.data.TransferFailure(
                        retryable = false,
                        code = dev.wystore.updates.model.QueueErrorCode.SIGNATURE,
                        detail = verification.error?.name
                    )
                }

                // The identity read during verification is the only record install time can
                // re-check against, so it has to be stored with the files, not discarded.
                // Persist non-library artifacts in verified base-APK-first order; library
                // artifacts are already sorted base-first by LibraryVariantPolicy and remain
                // aligned with sourceHashes.
                val persistedFiles = if (libraryVersion != null) {
                    downloadedFiles
                } else {
                    verification.plan?.files ?: downloadedFiles
                }
                queueRepository.saveVerifiedArtifacts(
                    queueId = queueId,
                    identity = verification.identity,
                    files = persistedFiles,
                    sourceHash = sourceArtifactHash,
                    sourceHashes = libraryVersion?.artifacts?.map { it.sha256 },
                    expectedSourceRevision = entity.sourceRevision
                )
                queueRepository.transition(queueId, QueueAction.Verified)
                // An older download of the same app left beside this one was a second ready item
                // for one app, which the screens cannot show.
                runCatching { queueRepository.discardSuperseded(verification.identity.packageName, keepId = queueId) }

                // The verified files have been copied into durable storage by now, so the working
                // directory and any partial files in it are no longer needed. Removed before the
                // install paths below, two of which return early and used to leave it behind.
                tempDir.deleteRecursively()

                // An agent asked for this one over adb and installs it itself, naming Wy Store as
                // the installer. The row waits at READY_TO_INSTALL with its verified files; any
                // install from here - root, background or a dialog - would race the agent's.
                if (dev.wystore.agent.AdbHandoff(context).isHandedOff(queueId)) return@withContext

                // A replacement approved before removal is an explicit request for Android's
                // confirmation. Its durable intent must survive global auto-install settings,
                // while neither the root nor background installer may spend it silently.
                val prepared = queueRepository.getEntityById(queueId)
                if (prepared?.requiresUpdateOwnership == true || prepared?.requiresUserConfirmation == true) {
                    dev.wystore.updates.PreparedInstallDispatcher.dispatch(context, queueId)
                    coordinator.publishReady(queueRepository.readyToInstallSnapshots())
                    return@withContext
                }

                if (isUnattendedBlocked(queueId, storeRepository.installedAppFresh(verification.identity.packageName))) {
                    coordinator.publishReady(queueRepository.readyToInstallSnapshots())
                    return@withContext
                }

                // Silent root or Shizuku install, when enabled and available.
                if (installSilentlyIfEnabled(queueId, installed != null)) return@withContext

                // An update Wy Store installed itself needs no dialog and therefore no Activity,
                // so it can be finished here and now rather than waiting for the app to be opened.
                // Standard mode only: Shizuku was already tried in installSilentlyIfEnabled above.
                if (BackgroundInstaller(context).install(
                        queueId = queueId,
                        packageName = verification.identity.packageName,
                        preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.STANDARD
                    )
                ) {
                    return@withContext
                }

                if (isUnattendedBlocked(queueId, storeRepository.installedAppFresh(verification.identity.packageName))) {
                    coordinator.publishReady(queueRepository.readyToInstallSnapshots())
                    return@withContext
                }

                // Everything else still needs Android's confirmation dialog, which needs an
                // Activity. The request is recorded here and carried out the next time the app is on
                // screen, so "install as soon as it is downloaded" means what it says on a device
                // where silent installs are not possible.
                requestAutoInstallIfEnabled(
                    queueId = queueId,
                    packageName = verification.identity.packageName,
                    isUpdate = installed != null
                )

                // One entry for the whole set. A bulk update used to post a notification per app
                // plus a group summary, so twenty updates meant twenty-one notifications.
                coordinator.publishReady(queueRepository.readyToInstallSnapshots())

                // Each finished download adds to private storage, so this is where the retention
                // and quota settings are applied. Failing to prune must not fail the download.
                runCatching { queueRepository.cleanupWithSettings(storeRepository.settings()) }
            } finally {
                coordinator.cancelTransfer(queueId, transferGeneration)
            }
            } finally {
                coordinator.cancelTransfer(queueId, transferGeneration)
                TransferExecutionTracker.end(queueId, executionToken)
            }
        }

        private suspend fun isUnattendedBlocked(queueId: String, installed: InstalledApp?): Boolean {
            val item = queueRepository.getEntityById(queueId) ?: return true
            dev.wystore.updates.SourceSelectionCoordinator.requireCurrent(context, item)
            if (QueueOrigin.isUserRequested(item.priority)) return false
            if (installed == null) return true
            val managed = storeRepository.managedApps().firstOrNull { it.packageName == item.packageName }
                ?: return false
            val settings = storeRepository.settings()
            if (!managed.autoUpdate || (item.source == ManagedSource.GITHUB.name && !settings.githubEnabled) ||
                (item.source == ManagedSource.WY_STORE.name && !settings.libraryEnabled) ||
                (item.source == ManagedSource.FDROID.name && !settings.fdroidEnabled)) return true
            return GooglePlayUpdatePolicy.isPaused(
                managed, installed, settings.continueChecksAfterGooglePlayUpdate
            )
        }

        private suspend fun discardBlockedAutomatic(queueId: String): Boolean {
            val item = queueRepository.getEntityById(queueId) ?: return true
            if (QueueOrigin.isUserRequested(item.priority)) return false
            val installed = storeRepository.installedAppFresh(item.packageName)
            if (installed != null && !isUnattendedBlocked(queueId, installed)) return false
            return queueRepository.discardAutomatic(queueId) || queueRepository.getEntityById(queueId) == null
        }

        private suspend fun <T> checkedDownload(
            queueId: String,
            version: AvailableUpdateVersion,
            transfer: suspend () -> T
        ): T? {
            val item = queueRepository.getEntityById(queueId) ?: return null
            val result = MetadataCheckedDownload.download(
                userRequested = QueueOrigin.isUserRequested(item.priority),
                version = version,
                readInstalled = { storeRepository.installedAppFresh(item.packageName) },
                isPaused = { installed -> isUnattendedBlocked(queueId, installed) },
                transfer = transfer
            )
            if (result != null) return result
            if (queueRepository.discardAutomatic(queueId)) return null
            // An explicit request can arrive during metadata lookup. The conditional deletion
            // preserves it, and its existing file selection is still the one being downloaded.
            val current = queueRepository.getEntityById(queueId) ?: return null
            return if (QueueOrigin.isUserRequested(current.priority)) transfer() else null
        }

        /**
         * Shows how far the transfer has got, in the notification and on the row.
         *
         * A row that has stopped being DOWNLOADING is no longer this runner's, so the transfer
         * stops rather than writing onto it. Pausing arrives exactly this way.
         */
        private suspend fun reportProgress(
            queueId: String,
            progress: dev.wystore.data.DownloadProgress,
            coordinator: NotificationCoordinator,
            transferGeneration: Long
        ) {
            if (!queueRepository.recordProgress(queueId, progress.downloadedBytes, progress.totalBytes,
                    progress.artifactIndex, progress.artifactCount)) {
                throw CancellationException("Queue item $queueId is no longer downloading")
            }
            val snapshot = queueRepository.getById(queueId) ?: return
            coordinator.showTransfer(
                item = snapshot,
                downloadedBytes = progress.downloadedBytes,
                totalBytes = progress.totalBytes,
                speed = progress.bytesPerSecond,
                eta = progress.etaSeconds,
                transferGeneration = transferGeneration
            )
        }

        /**
         * Installs a verified download without the Android dialog when the user turned silent root
         * install on and root is granted. Returns true when the install was handled here.
         *
         * The persisted copies are re-verified rather than reusing the plan from the temporary
         * download directory, both because that directory is about to be deleted and because the
         * bytes that get installed should be the bytes that were checked.
         */
        private suspend fun installSilentlyIfEnabled(queueId: String, isUpdate: Boolean): Boolean {
            val settings = storeRepository.settings()
            val effectivePreferred = if (
                settings.preferredInstallMethod == dev.wystore.updates.PreferredInstallMethod.STANDARD &&
                settings.rootSilentInstallEnabled
            ) {
                dev.wystore.updates.PreferredInstallMethod.ROOT
            } else {
                settings.preferredInstallMethod
            }
            if (effectivePreferred == dev.wystore.updates.PreferredInstallMethod.STANDARD) return false

            val entity = queueRepository.getEntityById(queueId) ?: return false
            if (entity.requiresUpdateOwnership || entity.requiresUserConfirmation || entity.sourceReplacement) {
                return false
            }

            val rootInstaller = RootInstaller()
            val rootAvailable = if (effectivePreferred == dev.wystore.updates.PreferredInstallMethod.ROOT) {
                rootInstaller.isAvailable()
            } else {
                false
            }
            val shizukuAvailable = if (
                effectivePreferred == dev.wystore.updates.PreferredInstallMethod.SHIZUKU ||
                (effectivePreferred == dev.wystore.updates.PreferredInstallMethod.ROOT && !rootAvailable)
            ) {
                dev.wystore.updates.ShizukuInstaller(context).awaitReady()
            } else {
                false
            }
            val mode = InstallModePolicy.choose(
                preferred = effectivePreferred,
                shizukuAvailable = shizukuAvailable,
                rootAvailable = rootAvailable
            )
            if (mode == InstallMode.SILENT_SHIZUKU) {
                // Pass explicitRequest = false so AutomaticInstallPolicy.mayInstallSilently honors
                // settings.autoInstallNewApps and settings.autoInstallUpdates after a download finishes.
                val handled = BackgroundInstaller(context).installViaShizuku(
                    queueId = queueId,
                    packageName = entity.packageName,
                    explicitRequest = false
                )
                if (handled) {
                    coordinator.publishReady(queueRepository.readyToInstallSnapshots())
                    return true
                }
                return false
            }
            if (mode != InstallMode.SILENT_ROOT) return false

            val installedApp = storeRepository.installedAppFresh(entity.packageName)
            val managedApp = storeRepository.observeGooglePlayUpdates(listOfNotNull(installedApp))
                .firstOrNull { it.packageName == entity.packageName }
            val userRequested = QueueOrigin.isUserRequested(entity.priority)
            if (!mayInstallSilentlyViaRoot(
                    managed = managedApp,
                    installed = installedApp,
                    settings = settings,
                    userRequested = userRequested,
                    requiresUpdateOwnership = entity.requiresUpdateOwnership,
                    requiresUserConfirmation = entity.requiresUserConfirmation,
                    sourceReplacement = entity.sourceReplacement
                )
            ) {
                return false
            }

            val files = queueRepository.verifiedArtifactFilesFor(queueId)
            if (files.isEmpty()) return false

            if (isUnattendedBlocked(queueId, installedApp)) return false
            val recheck = SigningVerifier.verifyArtifacts(
                packageManager = context.packageManager,
                files = files,
                installed = installedApp,
                expectedPackageName = entity.packageName,
                // Same reason as the two dialog paths: a reinstall the user asked for is not a
                // downgrade. Without this the root route quietly produced no plan and handed the
                // handover back to a confirmation flow that refused it too.
                allowReinstall = userRequested
            )
            val plan = recheck.plan ?: return false

            queueRepository.transitionIfIn(
                queueId,
                setOf(QueueState.READY_TO_INSTALL),
                QueueAction.RequestInstallConfirmation
            )
            // The root path is no more entitled to the slot than any other; if it is taken, this
            // item keeps its files and is installed when its turn comes.
            val rootClaim = dev.wystore.updates.RootInstallJournal.claim(context, queueId)
            if (rootClaim == null) {
                if (dev.wystore.updates.InstallAttemptTracker.current(queueId) != null ||
                    dev.wystore.data.local.WyStoreDatabase.getInstance(context).updateQueueDao.getSession(queueId) != null)
                    return true
                if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name)
                    queueRepository.resetReadyToInstall(queueId)
                return false
            }
            try {
                val beforeInstall = queueRepository.getEntityById(queueId)
                val beforeInstalled = storeRepository.installedAppFresh(entity.packageName)
                val beforeManaged = storeRepository.observeGooglePlayUpdates(listOfNotNull(beforeInstalled))
                    .firstOrNull { it.packageName == entity.packageName }
                if (beforeInstall == null ||
                    !mayInstallSilentlyViaRoot(
                        managed = beforeManaged,
                        installed = beforeInstalled,
                        settings = storeRepository.settings(),
                        userRequested = QueueOrigin.isUserRequested(beforeInstall.priority),
                        requiresUpdateOwnership = beforeInstall.requiresUpdateOwnership,
                        requiresUserConfirmation = beforeInstall.requiresUserConfirmation,
                        sourceReplacement = beforeInstall.sourceReplacement
                    ) ||
                    isUnattendedBlocked(queueId, beforeInstalled)
                ) {
                    queueRepository.resetReadyToInstall(queueId)
                    return false
                }
                val result = rootInstaller.install(plan, update = isUpdate, installerPackageName = context.packageName,
                    onSessionCreated = rootClaim::sessionCreated,
                    beforeCommit = { id ->
                        val liveSettings = storeRepository.settings()
                        val stillRoot = liveSettings.rootSilentInstallEnabled ||
                            liveSettings.preferredInstallMethod == dev.wystore.updates.PreferredInstallMethod.ROOT
                        val liveInstalled = storeRepository.installedAppFresh(entity.packageName)
                        val liveManaged = storeRepository.observeGooglePlayUpdates(listOfNotNull(liveInstalled))
                            .firstOrNull { it.packageName == entity.packageName }
                        val liveItem = queueRepository.getEntityById(queueId)
                        if (!stillRoot ||
                            liveItem == null ||
                            !mayInstallSilentlyViaRoot(
                                managed = liveManaged,
                                installed = liveInstalled,
                                settings = liveSettings,
                                userRequested = QueueOrigin.isUserRequested(liveItem.priority),
                                requiresUpdateOwnership = liveItem.requiresUpdateOwnership,
                                requiresUserConfirmation = liveItem.requiresUserConfirmation,
                                sourceReplacement = liveItem.sourceReplacement
                            ) ||
                            isUnattendedBlocked(queueId, liveInstalled)
                        ) {
                            throw SilentRootInstallAbortedException()
                        }
                        rootClaim.beforeCommit(id)
                    })
                return if (result.success) {
                    // What makes the app eligible for later update checks. The dialog path does this
                    // when Android reports the result; this path gets no such report, so root installs
                    // landed on the device and were never offered an update. Registered before
                    // reconciling, while the row still carries the verified identity and source.
                    runCatching { InstalledAppRegistrar.register(context, entity) }
                        .onFailure { error ->
                            runCatching {
                                EventLog(context).record(
                                    packageName = entity.packageName,
                                    code = "REGISTER_FAILED",
                                    detail = error.message ?: error::class.java.simpleName
                                )
                            }
                        }
                    queueRepository.reconcileInstallResult(queueId, success = true)
                    invalidateInstalledApps()
                    coordinator.publishReady(queueRepository.readyToInstallSnapshots())
                    true
                } else {
                    rootClaim.close()
                    dev.wystore.updates.InstallSessionRecovery.recover(context, queueId)
                    queueRepository.getEntityById(queueId)?.state == QueueState.INSTALLING.name
                }
            } catch (_: SilentRootInstallAbortedException) {
                return false
            } finally {
                rootClaim.close()
                withContext(NonCancellable) { dev.wystore.updates.InstallSessionRecovery.recover(context, queueId) }
            }
        }

        /** Records the user's "install it straight away" choice for the app just downloaded. */
        private suspend fun requestAutoInstallIfEnabled(queueId: String, packageName: String, isUpdate: Boolean) {
            val settings = storeRepository.settings()
            val item = queueRepository.getEntityById(queueId)
            val confirmationRequested = item?.requiresUpdateOwnership == true || item?.requiresUserConfirmation == true
            val wanted = confirmationRequested || if (isUpdate) settings.autoInstallUpdates else settings.autoInstallNewApps
            if (!wanted) return
            runCatching { AutoInstallStore(context).request(packageName) }
        }

        private data class DeltaMemoryBudget(
            val is64Bit: Boolean,
            val maxWindowLog: Int,
            val maxBaseApkBytes: Long
        )

        private fun readDeltaMemoryBudget(): DeltaMemoryBudget {
            val is64Bit = android.os.Process.is64Bit()
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val isLowRam = activityManager?.isLowRamDevice == true
            val totalMem = activityManager?.let { am ->
                android.app.ActivityManager.MemoryInfo().also(am::getMemoryInfo).totalMem
            } ?: 0L
            return DeltaMemoryBudget(
                is64Bit = is64Bit,
                maxWindowLog = dev.wystore.data.delta.DeltaPatchingPolicy.maxAllowedWindowLog(
                    is64Bit = is64Bit,
                    isLowRamDevice = isLowRam,
                    totalMemBytes = totalMem
                ),
                maxBaseApkBytes = dev.wystore.data.delta.DeltaPatchingPolicy.maxAllowedBaseApkBytes(
                    is64Bit = is64Bit,
                    isLowRamDevice = isLowRam,
                    totalMemBytes = totalMem
                )
            )
        }

        private fun insufficientDeltaSpaceDetail(
            declaredTargetBytes: Long,
            sourceApkBytes: Long,
            workDir: File,
            fallbackDir: File
        ): String? {
            val availableSpaceBytes = (workDir.takeIf { it.exists() } ?: fallbackDir).usableSpace
            if (dev.wystore.data.delta.DeltaPatchingPolicy.hasEnoughWorkSpace(
                    declaredTargetBytes = declaredTargetBytes,
                    sourceApkBytes = sourceApkBytes,
                    availableSpaceBytes = availableSpaceBytes
                )
            ) {
                return null
            }
            val requiredSpace = dev.wystore.data.delta.RuStoreDeltaPatcher.requiredWorkSpaceBytes(
                dev.wystore.data.delta.DeltaPatchingPolicy.estimatedTargetSizeBytes(
                    declaredTargetBytes,
                    sourceApkBytes
                )
            )
            return "Insufficient space before delta download: available=$availableSpaceBytes, required=$requiredSpace"
        }

        /**
         * Attempts to assemble a Wy Store self-update APK from a ZSTD delta asset attached to
         * [release] (`wystore-deltas.json` + `.zst` + `.bin`). Returns the verified reconstructed
         * APK on success, or `null` so the caller transparently falls back to the full APK.
         */
        private suspend fun trySelfUpdateDelta(
            queueId: String,
            release: dev.wystore.data.GitHubRelease,
            targetApkAsset: dev.wystore.data.GitHubAsset,
            tempDir: File,
            transferGeneration: Long,
            priorAttempts: Int = 0
        ): File? {
            val manifestAsset = dev.wystore.selfupdate.SelfUpdateDeltaPolicy.findManifestAsset(release)
                ?: return null
            val deltaBudget = readDeltaMemoryBudget()
            val sourceApk = File(context.applicationInfo.sourceDir)
            if (!sourceApk.isFile || !sourceApk.canRead() || sourceApk.length() !in 1L..deltaBudget.maxBaseApkBytes) {
                return null
            }

            val deltaRoot = File(tempDir, "self_update_delta_${release.id}")
            var deltaWorkDir: File? = null
            var patchedOut: File? = null
            return try {
                val installedNormSha256 = dev.wystore.data.delta.NormalizedApkInputStream(sourceApk).use { stream ->
                    dev.wystore.data.delta.RuStoreDeltaPatcher.sha256(stream)
                }
                val manifestFile = downloader.downloadGitHubApk(
                    asset = manifestAsset,
                    directory = File(deltaRoot, "manifest")
                )
                val manifest = dev.wystore.selfupdate.SelfUpdateDeltaPolicy.parseManifest(
                    manifestFile.readText()
                ) ?: return null
                val matched = dev.wystore.selfupdate.SelfUpdateDeltaPolicy.match(
                    manifest = manifest,
                    release = release,
                    targetApkAsset = targetApkAsset,
                    installedNormSha256 = installedNormSha256,
                    sourceApk = sourceApk,
                    maxWindowLog = deltaBudget.maxWindowLog,
                    maxBaseApkBytes = deltaBudget.maxBaseApkBytes
                ) ?: return null

                val targetDir = File(deltaRoot, matched.manifest.targetSha256).apply { mkdirs() }
                val candidateOut = File(targetDir, "patched.apk")
                patchedOut = candidateOut
                val workDir = File(deltaRoot, "work_${matched.entry.patch.sha256.take(12)}").apply { mkdirs() }
                deltaWorkDir = workDir
                val progressTracker = dev.wystore.data.delta.CumulativeTransferProgress(matched.totalDownloadBytes)

                if (dev.wystore.data.delta.DeltaTransferSupport.canReusePatchedLibraryApk(
                        patchedOut = candidateOut,
                        expectedSize = matched.manifest.targetSize,
                        expectedSha256 = matched.manifest.targetSha256
                    )
                ) {
                    runCatching { workDir.deleteRecursively() }
                    val savedBytes = (matched.manifest.targetSize - matched.totalDownloadBytes).coerceAtLeast(0L)
                    reportProgress(
                        queueId,
                        progressTracker.markItemCompleted(
                            actualItemBytes = matched.totalDownloadBytes,
                            artifactIndex = 1,
                            artifactCount = 1
                        ),
                        coordinator,
                        transferGeneration
                    )
                    runCatching {
                        EventLog(context).recordTelemetry(
                            packageName = context.packageName,
                            code = dev.wystore.data.DiagnosticsReport.EVENT_SELF_UPDATE_DELTA_APPLIED,
                            detail = dev.wystore.data.delta.DeltaTransferSupport.formatDeltaAppliedDetail(
                                patchedSplits = 1,
                                totalSplits = 1,
                                savedBytes = savedBytes
                            )
                        )
                    }
                    return candidateOut
                }

                val insufficientSpaceDetail = insufficientDeltaSpaceDetail(
                    declaredTargetBytes = matched.manifest.targetSize,
                    sourceApkBytes = sourceApk.length(),
                    workDir = workDir,
                    fallbackDir = tempDir
                )
                if (insufficientSpaceDetail != null) {
                    runCatching {
                        EventLog(context).record(
                            packageName = context.packageName,
                            code = "SELF_UPDATE_DELTA_FALLBACK",
                            detail = insufficientSpaceDetail
                        )
                    }
                    runCatching { workDir.deleteRecursively() }
                    return null
                }

                val patchFile = downloader.downloadGitHubApk(
                    asset = matched.patchAsset,
                    directory = File(workDir, "patch")
                ) { progress ->
                    currentCoroutineContext().ensureActive()
                    reportProgress(
                        queueId,
                        progressTracker.onDownloaderProgress(
                            itemProgress = progress,
                            artifactIndex = 1,
                            artifactCount = 1
                        ),
                        coordinator,
                        transferGeneration
                    )
                }
                val sigFile = downloader.downloadGitHubApk(
                    asset = matched.sigAsset,
                    directory = File(workDir, "sig")
                ) { progress ->
                    currentCoroutineContext().ensureActive()
                    reportProgress(
                        queueId,
                        progressTracker.onDownloaderProgress(
                            itemProgress = progress.copy(
                                downloadedBytes = matched.entry.patch.size + progress.downloadedBytes
                            ),
                            artifactIndex = 1,
                            artifactCount = 1
                        ),
                        coordinator,
                        transferGeneration
                    )
                }

                dev.wystore.data.delta.RuStoreDeltaPatcher.applyPatch(
                    baseApkFile = sourceApk,
                    patchFile = patchFile,
                    signatureBlockFile = sigFile,
                    outputApkFile = candidateOut,
                    workDir = workDir,
                    expectedPatchSha256 = matched.entry.patch.sha256,
                    expectedSignatureBlockSha256 = matched.signatureBlock.sha256,
                    expectedSourceNormApkSha256 = matched.entry.fromNormSha256,
                    expectedFinalApkSha256 = matched.manifest.targetSha256,
                    windowLog = matched.entry.windowLog,
                    maxWindowLog = deltaBudget.maxWindowLog,
                    maxBaseApkBytes = deltaBudget.maxBaseApkBytes,
                    allowMappedDictionary = deltaBudget.is64Bit,
                    targetSizeBytes = dev.wystore.data.delta.DeltaPatchingPolicy
                        .estimatedTargetSizeBytes(matched.manifest.targetSize, sourceApk.length())
                )

                val savedBytes = (matched.manifest.targetSize - matched.totalDownloadBytes).coerceAtLeast(0L)
                reportProgress(
                    queueId,
                    progressTracker.markItemCompleted(
                        actualItemBytes = matched.totalDownloadBytes,
                        artifactIndex = 1,
                        artifactCount = 1,
                        preserveSpeed = true
                    ),
                    coordinator,
                    transferGeneration
                )
                runCatching {
                    EventLog(context).recordTelemetry(
                        packageName = context.packageName,
                        code = "SELF_UPDATE_DELTA_APPLIED",
                        detail = dev.wystore.data.delta.DeltaTransferSupport.formatDeltaAppliedDetail(
                            patchedSplits = 1,
                            totalSplits = 1,
                            savedBytes = savedBytes
                        )
                    )
                }
                runCatching { workDir.deleteRecursively() }
                candidateOut
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                if (dev.wystore.data.delta.DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                        error = error,
                        priorAttempts = priorAttempts
                    )
                ) {
                    throw error
                }
                runCatching {
                    EventLog(context).record(
                        packageName = context.packageName,
                        code = "SELF_UPDATE_DELTA_FALLBACK",
                        detail = error.message ?: error::class.java.simpleName
                    )
                }
                runCatching { patchedOut?.delete() }
                runCatching { deltaWorkDir?.deleteRecursively() }
                null
            }
        }

        private suspend fun downloadRuStorePlan(
            plan: dev.wystore.data.delta.RuStoreDownloadPlan,
            storeApp: dev.wystore.data.StoreApp,
            packageName: String,
            tempDir: File,
            sessionsRefused: Boolean,
            deltaPatchingEnabled: Boolean,
            baseApkFile: File?,
            installedByNormHash: Map<String, File>,
            queueId: String,
            transferGeneration: Long,
            priorAttempts: Int = 0,
            onFullArtifactsFallback: (List<dev.wystore.data.DownloadArtifact>) -> Unit
        ): List<File> {
            val deltaBudget = readDeltaMemoryBudget()
            val planned = if (deltaPatchingEnabled && (baseApkFile != null || installedByNormHash.isNotEmpty())) {
                dev.wystore.data.delta.DeltaTransferSupport.planRuStoreDownloads(
                    options = plan.downloads,
                    baseApkFile = baseApkFile,
                    installedByNormHash = installedByNormHash,
                    maxBaseApkBytes = deltaBudget.maxBaseApkBytes,
                    matcher = ::matchInstalledApkForOption
                )
            } else {
                null
            }
            if (planned == null || !planned.hasAnyMatchedDelta) {
                return downloadRuStoreFull(
                    artifacts = plan.toFullArtifacts(),
                    storeApp = storeApp,
                    packageName = packageName,
                    tempDir = tempDir,
                    sessionsRefused = sessionsRefused,
                    queueId = queueId,
                    transferGeneration = transferGeneration,
                    onWholeArtifacts = onFullArtifactsFallback
                )
            }

            val deltaHttpClient = dev.wystore.data.HttpClients.withTimeouts(context, 20, 90)
            val progressTracker = dev.wystore.data.delta.CumulativeTransferProgress(planned.plannedTotalBytes)
            val totalOptions = planned.options.size
            val resultFiles = mutableListOf<File>()
            var patchedSplits = 0
            var totalSavedBytes = 0L

            for (plannedItem in planned.options) {
                currentCoroutineContext().ensureActive()
                val index = plannedItem.index
                val option = plannedItem.option
                val sourceApk = plannedItem.sourceApk
                val delta = option.deltaInfo
                val sig = option.signatureBlockInfo

                if (plannedItem.useDelta && delta != null && sig != null && sourceApk != null) {
                    val deltaWorkDir = File(tempDir, "delta_$index").apply { mkdirs() }
                    val patchFile = File(deltaWorkDir, "patch.zst")
                    val sigFile = File(deltaWorkDir, "signature.bin")
                    val patchedApk = File(tempDir, "delta_patched_$index.apk")
                    val expectedDeltaBytes = delta.size + sig.size

                    if (dev.wystore.data.delta.DeltaTransferSupport.canReusePatchedRuStoreApk(
                            patchedApk = patchedApk,
                            expectedFinalApkHash = delta.finalApkHash
                        )
                    ) {
                        runCatching { deltaWorkDir.deleteRecursively() }
                        patchedSplits += 1
                        totalSavedBytes += (option.fileInfo.size - expectedDeltaBytes).coerceAtLeast(0L)
                        val reusedProgress = progressTracker.markItemCompleted(
                            actualItemBytes = expectedDeltaBytes,
                            artifactIndex = index + 1,
                            artifactCount = totalOptions
                        )
                        reportProgress(queueId, reusedProgress, coordinator, transferGeneration)
                        resultFiles += patchedApk
                        continue
                    }

                    val insufficientSpaceDetail = insufficientDeltaSpaceDetail(
                        declaredTargetBytes = option.fileInfo.size,
                        sourceApkBytes = sourceApk.length(),
                        workDir = deltaWorkDir,
                        fallbackDir = tempDir
                    )
                    if (insufficientSpaceDetail != null) {
                        runCatching {
                            EventLog(context).record(
                                packageName = packageName,
                                code = "RUSTORE_DELTA_FALLBACK",
                                detail = insufficientSpaceDetail
                            )
                        }
                        runCatching { deltaWorkDir.deleteRecursively() }
                        progressTracker.adjustForFallback(
                            oldItemPlannedBytes = expectedDeltaBytes,
                            newItemPlannedBytes = option.fileInfo.size
                        )
                    } else try {
                        progressTracker.resetSpeedBaseline(progressTracker.completedBytes)
                        dev.wystore.data.delta.DeltaTransferSupport.downloadTrustedDeltaFile(
                            client = deltaHttpClient,
                            url = delta.url,
                            expectedSize = delta.size,
                            destination = patchFile,
                            onBaseline = { alreadyOnDisk ->
                                if (alreadyOnDisk > 0L) {
                                    progressTracker.resetSpeedBaseline(
                                        progressTracker.completedBytes + alreadyOnDisk
                                    )
                                }
                            },
                            onProgress = { deltaBytes ->
                                currentCoroutineContext().ensureActive()
                                reportProgress(
                                    queueId,
                                    progressTracker.onDeltaStreamProgress(
                                        itemDownloadedBytes = deltaBytes,
                                        artifactIndex = index + 1,
                                        artifactCount = totalOptions
                                    ),
                                    coordinator,
                                    transferGeneration
                                )
                            }
                        )
                        val patchDownloaded = patchFile.length()
                        dev.wystore.data.delta.DeltaTransferSupport.downloadTrustedDeltaFile(
                            client = deltaHttpClient,
                            url = sig.url,
                            expectedSize = sig.size,
                            destination = sigFile,
                            onBaseline = { alreadyOnDisk ->
                                if (alreadyOnDisk > 0L) {
                                    progressTracker.resetSpeedBaseline(
                                        progressTracker.completedBytes + patchDownloaded + alreadyOnDisk
                                    )
                                }
                            },
                            onProgress = { sigBytes ->
                                currentCoroutineContext().ensureActive()
                                reportProgress(
                                    queueId,
                                    progressTracker.onDeltaStreamProgress(
                                        itemDownloadedBytes = patchDownloaded + sigBytes,
                                        artifactIndex = index + 1,
                                        artifactCount = totalOptions
                                    ),
                                    coordinator,
                                    transferGeneration
                                )
                            }
                        )
                        dev.wystore.data.delta.RuStoreDeltaPatcher.applyPatch(
                            baseApkFile = sourceApk,
                            patchFile = patchFile,
                            signatureBlockFile = sigFile,
                            outputApkFile = patchedApk,
                            workDir = deltaWorkDir,
                            expectedPatchHash = delta.hash,
                            expectedSignatureBlockHash = sig.hash,
                            expectedSourceNormApkHash = delta.normApkHash,
                            expectedFinalApkHash = delta.finalApkHash,
                            windowLog = deltaBudget.maxWindowLog,
                            maxWindowLog = deltaBudget.maxWindowLog,
                            maxBaseApkBytes = deltaBudget.maxBaseApkBytes,
                            allowMappedDictionary = deltaBudget.is64Bit,
                            targetSizeBytes = dev.wystore.data.delta.DeltaPatchingPolicy
                                .estimatedTargetSizeBytes(option.fileInfo.size, sourceApk.length())
                        )
                        patchedSplits += 1
                        totalSavedBytes += (option.fileInfo.size - expectedDeltaBytes).coerceAtLeast(0L)
                        val completedProgress = progressTracker.markItemCompleted(
                            actualItemBytes = expectedDeltaBytes,
                            artifactIndex = index + 1,
                            artifactCount = totalOptions,
                            preserveSpeed = true
                        )
                        reportProgress(queueId, completedProgress, coordinator, transferGeneration)
                        deltaWorkDir.deleteRecursively()
                        resultFiles += patchedApk
                        continue
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        currentCoroutineContext().ensureActive()
                        if (dev.wystore.data.delta.DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                                error = error,
                                priorAttempts = priorAttempts
                            )
                        ) {
                            throw error
                        }
                        runCatching {
                            EventLog(context).record(
                                packageName = packageName,
                                code = "RUSTORE_DELTA_FALLBACK",
                                detail = error.message ?: error::class.java.simpleName
                            )
                        }
                        runCatching { patchedApk.delete() }
                        runCatching { deltaWorkDir.deleteRecursively() }
                        progressTracker.adjustForFallback(
                            oldItemPlannedBytes = expectedDeltaBytes,
                            newItemPlannedBytes = option.fileInfo.size
                        )
                    }
                }

                // Fallback for this artifact (or non-delta split): regular full download without
                // XXH64 verification.
                val fullArtifact = dev.wystore.data.DownloadArtifact(
                    url = option.fileInfo.url,
                    sizeBytes = option.fileInfo.size,
                    sourceHash = option.fileInfo.hash
                )
                val itemDir = File(tempDir, "item_$index").apply { mkdirs() }
                var downloadedForItem = option.fileInfo.size.coerceAtLeast(0L)
                try {
                    resultFiles += downloader.download(listOf(fullArtifact), itemDir) { progress ->
                        currentCoroutineContext().ensureActive()
                        downloadedForItem = maxOf(downloadedForItem, progress.downloadedBytes)
                        reportProgress(
                            queueId,
                            progressTracker.onDownloaderProgress(
                                itemProgress = progress,
                                artifactIndex = index + 1,
                                artifactCount = totalOptions
                            ),
                            coordinator,
                            transferGeneration
                        )
                    }
                    val completedProgress = progressTracker.markItemCompleted(
                        actualItemBytes = downloadedForItem,
                        artifactIndex = index + 1,
                        artifactCount = totalOptions,
                        preserveSpeed = true
                    )
                    reportProgress(queueId, completedProgress, coordinator, transferGeneration)
                } catch (error: Throwable) {
                    val allArtifacts = plan.toFullArtifacts()
                    val hasZipArtifact = allArtifacts.any {
                        it.url.substringBefore('?').endsWith(".zip", ignoreCase = true)
                    }
                    if (!dev.wystore.data.RuStoreSplitFallbackPolicy.shouldFallbackToWholeApk(
                            requestedWithoutSplits = sessionsRefused,
                            artifactCount = allArtifacts.size,
                            error = error,
                            hasZipArtifact = hasZipArtifact
                        )
                    ) {
                        throw error
                    }
                    runCatching {
                        EventLog(context).record(
                            packageName = packageName,
                            code = "RUSTORE_SPLIT_FALLBACK",
                            detail = error.message
                        )
                    }
                    tempDir.listFiles()?.forEach { it.deleteRecursively() }
                    val wholeArtifacts = ruStoreSource.resolveArtifacts(storeApp, forceWithoutSplits = true)
                    onFullArtifactsFallback(wholeArtifacts)
                    return downloader.download(wholeArtifacts, tempDir) { progress ->
                        currentCoroutineContext().ensureActive()
                        reportProgress(queueId, progress, coordinator, transferGeneration)
                    }
                }
            }
            if (patchedSplits > 0) {
                runCatching {
                    EventLog(context).record(
                        packageName = packageName,
                        code = dev.wystore.data.DiagnosticsReport.EVENT_RUSTORE_DELTA_APPLIED,
                        detail = dev.wystore.data.delta.DeltaTransferSupport.formatDeltaAppliedDetail(
                            patchedSplits = patchedSplits,
                            totalSplits = totalOptions,
                            savedBytes = totalSavedBytes
                        )
                    )
                }
            }
            return resultFiles
        }

        private suspend fun downloadRuStoreFull(
            artifacts: List<dev.wystore.data.DownloadArtifact>,
            storeApp: dev.wystore.data.StoreApp,
            packageName: String,
            tempDir: File,
            sessionsRefused: Boolean,
            queueId: String,
            transferGeneration: Long,
            onWholeArtifacts: (List<dev.wystore.data.DownloadArtifact>) -> Unit
        ): List<File> {
            return try {
                downloader.download(artifacts, tempDir) { progress ->
                    currentCoroutineContext().ensureActive()
                    reportProgress(queueId, progress, coordinator, transferGeneration)
                }
            } catch (error: Throwable) {
                val hasZipArtifact = artifacts.any {
                    it.url.substringBefore('?').endsWith(".zip", ignoreCase = true)
                }
                if (!dev.wystore.data.RuStoreSplitFallbackPolicy.shouldFallbackToWholeApk(
                        requestedWithoutSplits = sessionsRefused,
                        artifactCount = artifacts.size,
                        error = error,
                        hasZipArtifact = hasZipArtifact
                    )
                ) {
                    throw error
                }
                // A split artifact went missing on the CDN; retry once with the
                // universal APK before surfacing a download failure.
                runCatching {
                    EventLog(context).record(
                        packageName = packageName,
                        code = "RUSTORE_SPLIT_FALLBACK",
                        detail = error.message
                    )
                }
                tempDir.listFiles()?.forEach { it.deleteRecursively() }
                val wholeArtifacts = ruStoreSource.resolveArtifacts(storeApp, forceWithoutSplits = true)
                onWholeArtifacts(wholeArtifacts)
                downloader.download(wholeArtifacts, tempDir) { progress ->
                    currentCoroutineContext().ensureActive()
                    reportProgress(queueId, progress, coordinator, transferGeneration)
                }
            }
        }
    }

    private class SilentRootInstallAbortedException :
        IllegalStateException("Silent root install no longer permitted before commit")

    private fun workingDirectory(queueId: String) = File(applicationContext.cacheDir, "download_$queueId")

    companion object {
        const val KEY_QUEUE_ID = "queue_id"
        const val KEY_ALLOW_FOREGROUND = "allow_foreground"
        const val MAX_RUN_ATTEMPTS = 5

        /**
         * Decides whether [doWork] should call `setForeground(...)`.
         *
         * Unattended background downloads ([allowForegroundFlag] == false) skip promotion so they
         * do not trigger `ForegroundServiceStartNotAllowedException` on API 31+ or consume
         * Android 15/16's 6-hour daily `dataSync` foreground service quota.
         *
         * Below API 31 background FGS starts are unrestricted, so user-initiated work promotes
         * freely. On API 31+, promotion is attempted only while the app is in the foreground or
         * exempted from battery optimizations; background retries and background queue continuations
         * keep running inside WorkManager without attempting rejected FGS starts.
         */
        internal fun shouldPromoteToForeground(
            sdkInt: Int = Build.VERSION.SDK_INT,
            allowForegroundFlag: Boolean,
            isAppForeground: Boolean,
            isIgnoringBatteryOptimizations: Boolean
        ): Boolean {
            if (!allowForegroundFlag) return false
            if (sdkInt < Build.VERSION_CODES.S) return true
            return isAppForeground || isIgnoringBatteryOptimizations
        }

        /**
         * Returns true only when third-party PackageInstaller sessions are refused AND the active
         * install method is Standard (so `RuStoreSource` actually requested `withoutSplits = true`).
         * Shizuku and Root install splits directly through `pm`, so a latched Standard-mode refusal
         * must not suppress split APKs, split deltas, or split-to-whole fallback.
         */
        internal fun effectiveSessionsRefused(
            sessionsRefused: Boolean,
            settings: dev.wystore.data.StoreSettings
        ): Boolean {
            if (!sessionsRefused) return false
            if (settings.preferredInstallMethod != dev.wystore.updates.PreferredInstallMethod.STANDARD ||
                settings.rootSilentInstallEnabled
            ) {
                return false
            }
            return true
        }

        /**
         * Pure gate governing whether a verified download may be committed silently via
         * [InstallMode.SILENT_ROOT]. Mirrors Shizuku's [dev.wystore.updates.AutomaticInstallPolicy]
         * checks so `autoInstallNewApps`, `autoInstallUpdates`, explicit confirmations, source
         * replacements, and Play-paused apps are enforced identically across privileged installers.
         */
        internal fun mayInstallSilentlyViaRoot(
            managed: dev.wystore.data.ManagedApp?,
            installed: InstalledApp?,
            settings: dev.wystore.data.StoreSettings,
            userRequested: Boolean,
            requiresUpdateOwnership: Boolean = false,
            requiresUserConfirmation: Boolean = false,
            sourceReplacement: Boolean = false
        ): Boolean {
            if (sourceReplacement) return false
            return dev.wystore.updates.AutomaticInstallPolicy.mayInstallSilently(
                managed = managed,
                installed = installed,
                settings = settings,
                userRequested = userRequested,
                installMode = InstallMode.SILENT_ROOT,
                requiresUpdateOwnership = requiresUpdateOwnership,
                requiresUserConfirmation = requiresUserConfirmation
            )
        }

        /**
         * Matches a RuStore download option to the installed APK file that its delta patch targets.
         *
         * Matching relies on the source APK's normalized XXH64 (`deltaInfo.normApkHash`) because
         * RuStore does not guarantee that `downloads[]` preserves Android's `[sourceDir, *splitSourceDirs]`
         * ordering. Only single-APK downloads without `normApkHash` may fall back to [baseApkFile];
         * any unmatched split returns null so the caller downloads that split's full `fileInfo.url`.
         */
        internal fun matchInstalledApkForOption(
            option: dev.wystore.data.delta.RuStoreDownloadOption,
            totalOptions: Int,
            baseApkFile: File?,
            installedByNormHash: Map<String, File>
        ): File? {
            val delta = option.deltaInfo ?: return null
            val normHash = delta.normApkHash?.trim()?.lowercase()
            if (!normHash.isNullOrEmpty()) {
                return installedByNormHash[normHash]?.takeIf { it.isFile && it.canRead() }
            }
            if (totalOptions == 1) {
                return baseApkFile?.takeIf { it.isFile && it.canRead() }
            }
            return null
        }

        /** Leaves the row of a stopped runner where [RunnerStopPolicy] says. Shared by both runners. */
        suspend fun settleStopped(context: Context, queueRepository: QueueRepository, queueId: String) =
            withContext(NonCancellable) {
                settleStoppedWith(
                    lookupState = { runCatching { queueRepository.getById(queueId)?.state } },
                    releaseInterrupted = { runCatching { queueRepository.releaseInterrupted(queueId) } },
                    deleteWorkingDir = { runCatching { File(context.cacheDir, "download_$queueId").deleteRecursively() } },
                    discardIfCanceled = { runCatching { queueRepository.discardIfCanceled(queueId) } }
                )
            }

        internal suspend fun settleStoppedWith(
            lookupState: suspend () -> kotlin.Result<QueueState?>,
            releaseInterrupted: suspend () -> Unit,
            deleteWorkingDir: () -> Unit,
            discardIfCanceled: suspend () -> Unit
        ) {
            val lookup = lookupState()
            if (lookup.isFailure) return
            val state = lookup.getOrNull()
            if (state == null) {
                deleteWorkingDir()
                return
            }
            when (RunnerStopPolicy.onStopped(state)) {
                RunnerStopPolicy.Outcome.RELEASE -> releaseInterrupted()
                RunnerStopPolicy.Outcome.DELETE_FILES -> {
                    deleteWorkingDir()
                    if (state == QueueState.CANCELED) {
                        discardIfCanceled()
                    }
                }
                RunnerStopPolicy.Outcome.NOTHING -> Unit
            }
        }
    }
}
