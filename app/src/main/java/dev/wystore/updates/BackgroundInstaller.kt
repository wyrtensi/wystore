package dev.wystore.updates

import android.content.Context
import android.os.Build
import dev.wystore.data.EventLog
import dev.wystore.data.SigningVerifier
import dev.wystore.data.StoreRepository
import dev.wystore.data.invalidateInstalledApps
import dev.wystore.root.RootInstaller
import dev.wystore.updates.model.QueueAction
import dev.wystore.updates.model.QueueErrorCode
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Finishes an update while nobody is looking.
 *
 * Committing a PackageInstaller session needs no Activity - only Android's confirmation dialog
 * did. When Shizuku is selected and ready, updates and installs can also be committed directly
 * through [ShizukuInstaller] without root and without waiting for the app to be opened.
 *
 * Everything this cannot do falls back cleanly: a first install under standard mode, an app
 * another store owns without Shizuku/root, or a Shizuku/system refusal leaves the verified row
 * ready for the standard confirmation dialog.
 */
class BackgroundInstaller(context: Context) {

    private val appContext = context.applicationContext
    private val sessionWriter = InstallSessionWriter(appContext)
    private val queueRepository = QueueRepository.getInstance(appContext)
    private val storeRepository = StoreRepository(appContext)
    private val shizukuInstaller = ShizukuInstaller(appContext)
    private val rootInstaller = RootInstaller()

    /** True when the install was handed off or finished here and needs no further help. */
    suspend fun install(queueId: String, packageName: String): Boolean =
        install(queueId, packageName, PreferredInstallMethod.STANDARD)

    /**
     * Attempts silent installation using [preferredInstallMethod] (trying Shizuku first when
     * selected and ready, then falling back to Android's session-based silent update when allowed).
     */
    suspend fun install(
        queueId: String,
        packageName: String,
        preferredInstallMethod: PreferredInstallMethod
    ): Boolean = withContext(Dispatchers.IO) {
        val attempt = InstallAttemptTracker.begin(queueId) ?: return@withContext false
        try {
            // A silent install must not read as one waiting on a dialog from an earlier attempt: its
            // Cancel would drop a session nobody is asked about. See UserConfirmedInstaller.install.
            ConfirmationDialogs.closed(queueId)
            val shizukuAvailable = preferredInstallMethod != PreferredInstallMethod.STANDARD &&
                shizukuInstaller.awaitReady()
            val chosenMode = InstallModePolicy.choose(
                preferred = preferredInstallMethod,
                shizukuAvailable = shizukuAvailable,
                rootAvailable = false
            )
            if (chosenMode == InstallMode.SILENT_SHIZUKU) {
                val handledByShizuku = installWithShizukuInternal(
                    queueId = queueId,
                    packageName = packageName,
                    explicitRequest = false,
                    attemptToken = attempt
                )
                if (handledByShizuku) return@withContext true
            }
            installWithPackageInstaller(queueId, packageName)
        } finally {
            InstallAttemptTracker.end(queueId, attempt)
        }
    }

    /**
     * Installs a verified queue item directly via root (`su`), for user-initiated installs of
     * already-downloaded updates when root is configured as the install method.
     *
     * Returns true when the install succeeded, remained active after an uncertain commit, or
     * terminated with a definitive verification/source error. Returns false when root is
     * unavailable or refused, leaving the verified row ready for Shizuku or Android's dialog.
     */
    suspend fun installViaRoot(
        queueId: String,
        packageName: String,
        explicitRequest: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val item = queueRepository.getEntityById(queueId) ?: return@withContext false
        if (item.requiresUpdateOwnership || item.requiresUserConfirmation || item.sourceReplacement) {
            return@withContext false
        }
        if (!rootInstaller.isAvailable()) return@withContext false
        val settings = storeRepository.settings()
        val installed = storeRepository.installedAppFresh(packageName)
        val userRequested = explicitRequest || QueueOrigin.isUserRequested(item.priority)
        if (!explicitRequest) {
            val managed = storeRepository.observeGooglePlayUpdates(listOfNotNull(installed))
                .firstOrNull { it.packageName == packageName }
            if (!AutomaticInstallPolicy.mayInstallSilently(
                    managed = managed,
                    installed = installed,
                    settings = settings,
                    userRequested = userRequested,
                    installMode = InstallMode.SILENT_ROOT,
                    requiresUpdateOwnership = item.requiresUpdateOwnership,
                    requiresUserConfirmation = item.requiresUserConfirmation
                )
            ) {
                return@withContext false
            }
        }
        if (!SilentUpdatePolicy.allows(
                enabled = true,
                isUpdate = isInstalled(packageName),
                installerOfRecord = installerOfRecord(packageName),
                ownPackageName = appContext.packageName,
                requiresUpdateOwnership = item.requiresUpdateOwnership,
                requiresUserConfirmation = item.requiresUserConfirmation,
                installMode = InstallMode.SILENT_ROOT
            )
        ) {
            return@withContext false
        }

        val files = queueRepository.verifiedArtifactFilesFor(queueId)
        if (files.isEmpty()) return@withContext false
        val recheck = SigningVerifier.verifyArtifacts(
            packageManager = appContext.packageManager,
            files = files,
            installed = installed,
            expectedPackageName = item.packageName,
            allowReinstall = userRequested
        )
        val plan = recheck.plan
        if (!recheck.isValid || plan == null) {
            if (recheck.error != null) {
                queueRepository.reconcileInstallResult(
                    id = queueId,
                    success = false,
                    errorCode = QueueErrorCode.SIGNATURE,
                    errorDetail = recheck.error.name
                )
                return@withContext true
            }
            return@withContext false
        }

        ConfirmationDialogs.closed(queueId)
        val rootClaim = try {
            queueRepository.transitionIfIn(
                id = queueId,
                allowedFrom = setOf(QueueState.READY_TO_INSTALL),
                action = QueueAction.RequestInstallConfirmation
            )
            RootInstallJournal.claim(appContext, queueId)
        } catch (c: CancellationException) {
            withContext(NonCancellable) {
                if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                    runCatching { queueRepository.resetReadyToInstall(queueId) }
                }
            }
            throw c
        } catch (error: Throwable) {
            if (error is dev.wystore.data.TransferFailure && error.code == QueueErrorCode.SOURCE_CHANGED) {
                queueRepository.reconcileInstallResult(
                    id = queueId,
                    success = false,
                    errorCode = QueueErrorCode.SOURCE_CHANGED,
                    errorDetail = error.detail
                )
                return@withContext true
            }
            if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                runCatching { queueRepository.resetReadyToInstall(queueId) }
            }
            return@withContext false
        }
        if (rootClaim == null) {
            if (InstallAttemptTracker.current(queueId) != null ||
                dev.wystore.data.local.WyStoreDatabase.getInstance(appContext)
                    .updateQueueDao.getSession(queueId) != null
            ) {
                return@withContext true
            }
            if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                queueRepository.resetReadyToInstall(queueId)
            }
            return@withContext false
        }

        try {
            val result = rootInstaller.install(
                plan = plan,
                update = isInstalled(packageName),
                installerPackageName = appContext.packageName,
                onSessionCreated = rootClaim::sessionCreated,
                beforeCommit = { sessionId ->
                    if (!explicitRequest) {
                        val liveSettings = storeRepository.settings()
                        val stillRoot = liveSettings.rootSilentInstallEnabled ||
                            liveSettings.preferredInstallMethod == PreferredInstallMethod.ROOT
                        val liveInstalled = storeRepository.installedAppFresh(packageName)
                        val liveManaged = storeRepository.observeGooglePlayUpdates(listOfNotNull(liveInstalled))
                            .firstOrNull { it.packageName == packageName }
                        val liveItem = queueRepository.getEntityById(queueId)
                        if (!stillRoot ||
                            liveItem == null ||
                            !AutomaticInstallPolicy.mayInstallSilently(
                                managed = liveManaged,
                                installed = liveInstalled,
                                settings = liveSettings,
                                userRequested = QueueOrigin.isUserRequested(liveItem.priority),
                                installMode = InstallMode.SILENT_ROOT,
                                requiresUpdateOwnership = liveItem.requiresUpdateOwnership,
                                requiresUserConfirmation = liveItem.requiresUserConfirmation
                            )
                        ) {
                            throw IllegalStateException("Silent root install no longer permitted before commit")
                        }
                    }
                    rootClaim.beforeCommit(sessionId)
                }
            )
            if (result.success) {
                finishPrivilegedSuccess(queueId, item)
                return@withContext true
            }
            rootClaim.close()
            InstallSessionRecovery.recover(appContext, queueId)
            val stateAfter = queueRepository.getEntityById(queueId)?.state
            if (stateAfter == QueueState.INSTALLED.name) {
                invalidateInstalledApps()
                runCatching { PendingUpdateNotifier(appContext).refresh() }
                return@withContext true
            }
            if (stateAfter == QueueState.INSTALLING.name ||
                stateAfter == QueueState.CANCELED.name ||
                stateAfter == QueueState.FAILED.name
            ) {
                return@withContext true
            }
            runCatching {
                EventLog(appContext).record(
                    packageName = packageName,
                    code = "ROOT_INSTALL_FALLBACK",
                    detail = result.output.ifBlank { result.failure?.name }
                )
            }
            false
        } catch (c: CancellationException) {
            throw c
        } catch (error: Throwable) {
            rootClaim.close()
            InstallSessionRecovery.recover(appContext, queueId)
            val stateAfter = queueRepository.getEntityById(queueId)?.state
            if (stateAfter == QueueState.INSTALLED.name) {
                invalidateInstalledApps()
                runCatching { PendingUpdateNotifier(appContext).refresh() }
                return@withContext true
            }
            if (stateAfter == QueueState.INSTALLING.name ||
                stateAfter == QueueState.CANCELED.name ||
                stateAfter == QueueState.FAILED.name
            ) {
                return@withContext true
            }
            runCatching {
                EventLog(appContext).record(packageName, "ROOT_INSTALL_FALLBACK", error.message)
            }
            false
        } finally {
            rootClaim.close()
            withContext(NonCancellable) {
                val recovered = runCatching { InstallSessionRecovery.recover(appContext, queueId) }.getOrDefault(false)
                if (recovered && queueRepository.getEntityById(queueId)?.state == QueueState.INSTALLED.name) {
                    invalidateInstalledApps()
                    runCatching { PendingUpdateNotifier(appContext).refresh() }
                }
            }
        }
    }

    /**
     * Installs a verified queue item directly via Shizuku, for both background updates and
     * user-initiated installs when the user configured Shizuku as their install method.
     *
     * Returns true when the install succeeded or terminated with an authoritative Android refusal
     * (such as `INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Returns false when Shizuku is unavailable or
     * refused, leaving the row ready for the standard confirmation flow.
     */
    suspend fun installViaShizuku(
        queueId: String,
        packageName: String,
        explicitRequest: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val attempt = InstallAttemptTracker.begin(queueId) ?: return@withContext false
        try {
            ConfirmationDialogs.closed(queueId)
            installWithShizukuInternal(
                queueId = queueId,
                packageName = packageName,
                explicitRequest = explicitRequest,
                attemptToken = attempt
            )
        } finally {
            InstallAttemptTracker.end(queueId, attempt)
        }
    }

    private suspend fun installWithShizukuInternal(
        queueId: String,
        packageName: String,
        explicitRequest: Boolean,
        attemptToken: String
    ): Boolean {
        if (!shizukuInstaller.awaitReady()) return false
        val item = queueRepository.getEntityById(queueId) ?: return false
        if (item.requiresUpdateOwnership || item.requiresUserConfirmation || item.sourceReplacement) {
            return false
        }
        val settings = storeRepository.settings()
        val installed = storeRepository.installedAppFresh(packageName)
        val userRequested = explicitRequest || QueueOrigin.isUserRequested(item.priority)
        if (!explicitRequest) {
            val managed = storeRepository.observeGooglePlayUpdates(listOfNotNull(installed))
                .firstOrNull { it.packageName == packageName }
            if (!AutomaticInstallPolicy.mayInstallSilently(
                    managed = managed,
                    installed = installed,
                    settings = settings,
                    userRequested = userRequested,
                    installMode = InstallMode.SILENT_SHIZUKU,
                    requiresUpdateOwnership = item.requiresUpdateOwnership,
                    requiresUserConfirmation = item.requiresUserConfirmation
                )
            ) {
                return false
            }
        }
        if (!SilentUpdatePolicy.allows(
                enabled = true,
                isUpdate = isInstalled(packageName),
                installerOfRecord = installerOfRecord(packageName),
                ownPackageName = appContext.packageName,
                requiresUpdateOwnership = item.requiresUpdateOwnership,
                requiresUserConfirmation = item.requiresUserConfirmation,
                installMode = InstallMode.SILENT_SHIZUKU
            )
        ) {
            return false
        }

        val files = queueRepository.verifiedArtifactFilesFor(queueId)
        if (files.isEmpty()) return false
        val recheck = SigningVerifier.verifyArtifacts(
            packageManager = appContext.packageManager,
            files = files,
            installed = installed,
            expectedPackageName = item.packageName,
            allowReinstall = userRequested
        )
        val plan = recheck.plan
        if (!recheck.isValid || plan == null) {
            if (recheck.error != null) {
                queueRepository.reconcileInstallResult(
                    id = queueId,
                    success = false,
                    errorCode = QueueErrorCode.SIGNATURE,
                    errorDetail = recheck.error.name
                )
                return true
            }
            return false
        }

        val journal = try {
            queueRepository.transitionIfIn(
                id = queueId,
                allowedFrom = setOf(QueueState.READY_TO_INSTALL),
                action = QueueAction.RequestInstallConfirmation
            )
            ShizukuInstallJournal.claim(
                context = appContext,
                queueId = queueId,
                attemptToken = attemptToken
            )
        } catch (c: CancellationException) {
            withContext(NonCancellable) {
                if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                    runCatching { queueRepository.resetReadyToInstall(queueId) }
                }
            }
            throw c
        } catch (error: Throwable) {
            if (error is dev.wystore.data.TransferFailure && error.code == QueueErrorCode.SOURCE_CHANGED) {
                queueRepository.reconcileInstallResult(
                    id = queueId,
                    success = false,
                    errorCode = QueueErrorCode.SOURCE_CHANGED,
                    errorDetail = error.detail
                )
                return true
            }
            if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                runCatching { queueRepository.resetReadyToInstall(queueId) }
            }
            return false
        }
        if (journal == null) {
            val existingSession = dev.wystore.data.local.WyStoreDatabase.getInstance(appContext)
                .updateQueueDao.getSession(queueId)
            if (existingSession != null) return true
            if (queueRepository.getEntityById(queueId)?.state == QueueState.AWAITING_USER_CONFIRMATION.name) {
                queueRepository.resetReadyToInstall(queueId)
            }
            return false
        }

        val outcome = try {
            shizukuInstaller.install(
                plan = plan,
                update = isInstalled(packageName),
                installerPackageName = appContext.packageName,
                onSessionCreated = journal::sessionCreated,
                beforeCommit = { sessionId ->
                    if (!explicitRequest) {
                        val liveSettings = storeRepository.settings()
                        val shizukuStillPreferred = liveSettings.preferredInstallMethod == PreferredInstallMethod.SHIZUKU ||
                            liveSettings.preferredInstallMethod == PreferredInstallMethod.ROOT ||
                            liveSettings.rootSilentInstallEnabled
                        val liveInstalled = storeRepository.installedAppFresh(packageName)
                        val liveManaged = storeRepository.observeGooglePlayUpdates(listOfNotNull(liveInstalled))
                            .firstOrNull { it.packageName == packageName }
                        val liveItem = queueRepository.getEntityById(queueId)
                        if (!shizukuStillPreferred ||
                            liveItem == null ||
                            !AutomaticInstallPolicy.mayInstallSilently(
                                managed = liveManaged,
                                installed = liveInstalled,
                                settings = liveSettings,
                                userRequested = QueueOrigin.isUserRequested(liveItem.priority),
                                installMode = InstallMode.SILENT_SHIZUKU,
                                requiresUpdateOwnership = liveItem.requiresUpdateOwnership,
                                requiresUserConfirmation = liveItem.requiresUserConfirmation
                            )
                        ) {
                            throw IllegalStateException("Silent Shizuku install no longer permitted before commit")
                        }
                    }
                    journal.beforeCommit(sessionId)
                }
            )
        } catch (c: CancellationException) {
            withContext(NonCancellable) {
                if (!journal.isCommittedSessionActive()) {
                    if (didCommittedInstallLand(packageName, plan.identity, journal.committedAtMillis)) {
                        runCatching { finishPrivilegedSuccess(queueId, item) }
                    } else {
                        runCatching { queueRepository.resetReadyToInstall(queueId) }
                        runCatching { journal.clearSession() }
                    }
                }
            }
            throw c
        } catch (error: Throwable) {
            if (journal.isCommittedSessionActive()) {
                runCatching {
                    EventLog(appContext).record(packageName, "SHIZUKU_COMMIT_UNCERTAIN", error.message)
                }
                return true
            }
            if (didCommittedInstallLand(packageName, plan.identity, journal.committedAtMillis)) {
                finishPrivilegedSuccess(queueId, item)
                return true
            }
            if (error is dev.wystore.data.TransferFailure && error.code == QueueErrorCode.SOURCE_CHANGED) {
                runCatching { journal.clearSession() }
                queueRepository.reconcileInstallResult(
                    id = queueId,
                    success = false,
                    errorCode = QueueErrorCode.SOURCE_CHANGED,
                    errorDetail = error.detail
                )
                return true
            }
            runCatching {
                EventLog(appContext).record(packageName, "SHIZUKU_INSTALL_FALLBACK", error.message)
            }
            queueRepository.resetReadyToInstall(queueId)
            runCatching { journal.clearSession() }
            return false
        } finally {
            journal.close()
        }

        if (outcome.success) {
            finishPrivilegedSuccess(queueId, item)
            return true
        }

        if (outcome.shouldFallbackToStandardInstaller) {
            if (journal.isCommittedSessionActive()) {
                runCatching {
                    EventLog(appContext).record(
                        packageName = packageName,
                        code = "SHIZUKU_COMMIT_UNCERTAIN",
                        detail = outcome.output.ifBlank { outcome.failure?.name }
                    )
                }
                return true
            }
            if (didCommittedInstallLand(packageName, plan.identity, journal.committedAtMillis)) {
                finishPrivilegedSuccess(queueId, item)
                return true
            }
            runCatching {
                EventLog(appContext).record(
                    packageName = packageName,
                    code = "SHIZUKU_INSTALL_FALLBACK",
                    detail = outcome.output.ifBlank { outcome.failure?.name }
                )
            }
            queueRepository.resetReadyToInstall(queueId)
            runCatching { journal.clearSession() }
            return false
        }

        queueRepository.reconcileInstallResult(
            id = queueId,
            success = false,
            errorCode = outcome.errorCode ?: QueueErrorCode.INSTALL_FAILED,
            errorDetail = outcome.output.ifBlank { outcome.failure?.name }
        )
        return true
    }

    private suspend fun finishPrivilegedSuccess(
        queueId: String,
        item: dev.wystore.data.local.UpdateQueueEntity
    ) {
        runCatching { InstalledAppRegistrar.register(appContext, item) }
            .onFailure { error ->
                runCatching {
                    EventLog(appContext).record(
                        packageName = item.packageName,
                        code = "REGISTER_FAILED",
                        detail = error.message ?: error::class.java.simpleName
                    )
                }
            }
        queueRepository.reconcileInstallResult(queueId, success = true)
        invalidateInstalledApps()
        runCatching { PendingUpdateNotifier(appContext).refresh() }
    }

    private fun didCommittedInstallLand(
        packageName: String,
        identity: dev.wystore.data.ArchiveIdentity,
        committedAtMillis: Long?
    ): Boolean {
        val committedAt = committedAtMillis ?: return false
        val installedNow = storeRepository.installedAppFresh(packageName) ?: return false
        return AwaitingConfirmationPolicy.wasInstalled(
            expectedVersionCode = identity.versionCode,
            installedVersionCode = installedNow.versionCode,
            installedUpdatedAt = installedNow.lastUpdateTime,
            askedAt = committedAt
        ) && installedNow.signingDigests == identity.signingDigests
    }

    private suspend fun installWithPackageInstaller(queueId: String, packageName: String): Boolean {
        val settings = storeRepository.settings()
        if (!mayInstallAutomatically(queueId, packageName)) return false
        if (!SilentUpdatePolicy.allows(
                enabled = settings.silentUpdatesEnabled,
                refusedOnThisFirmware = SilentInstallRefusal(appContext).refusedOnThisFirmware(),
                isUpdate = isInstalled(packageName),
                installerOfRecord = installerOfRecord(packageName),
                ownPackageName = appContext.packageName,
                installMode = InstallMode.USER_CONFIRMATION
            )
        ) {
            return false
        }

        queueRepository.transitionIfIn(
            id = queueId,
            allowedFrom = setOf(QueueState.READY_TO_INSTALL),
            action = QueueAction.RequestInstallConfirmation
        )

        val prepared = try {
            sessionWriter.prepare(queueId)
        } catch (error: Throwable) {
            queueRepository.resetReadyToInstall(queueId)
            return false
        }

        // The legacy route hands Android an Intent, and an Intent needs an Activity. Old enough
        // devices keep the behaviour they always had.
        if (prepared !is PreparedInstall.Session) {
            runCatching { sessionWriter.abandon(queueId) }
            queueRepository.resetReadyToInstall(queueId)
            return false
        }

        // Another install is in progress; this one keeps its verified files and waits its turn.
        if (!queueRepository.transitionIfFree(
                id = queueId,
                allowedFrom = setOf(QueueState.AWAITING_USER_CONFIRMATION),
                action = QueueAction.StartInstall
            )
        ) {
            runCatching { sessionWriter.abandon(queueId) }
            queueRepository.resetReadyToInstall(queueId)
            return false
        }

        return try {
            // Preparing the session copies the APKs and may take long enough for Play or the
            // user's settings to change. Ask again immediately before committing to Android.
            if (!mayInstallAutomatically(queueId, packageName)) {
                sessionWriter.abandon(queueId)
                queueRepository.resetReadyToInstall(queueId)
                return false
            }
            sessionWriter.commitSession(prepared)
            // Whether it actually installs is decided by InstallResultReceiver. If Android asks
            // for confirmation after all, that receiver puts the row back where the user can
            // reach it rather than leaving it mid-install.
            true
        } catch (error: Throwable) {
            if (!sessionWriter.abandon(queueId)) {
                EventLog(appContext).record(packageName, "INSTALL_COMMIT_UNCERTAIN", error.message)
                return true
            }
            queueRepository.reconcileInstallResult(
                id = queueId,
                success = false,
                errorCode = QueueErrorCode.INSTALL_FAILED,
                errorDetail = error.message
            )
            false
        }
    }

    private suspend fun mayInstallAutomatically(queueId: String, packageName: String): Boolean {
        val settings = storeRepository.settings()
        if (!settings.autoInstallUpdates) return false
        val item = queueRepository.getEntityById(queueId) ?: return false
        if (item.requiresUpdateOwnership || item.requiresUserConfirmation) return false
        val installed = storeRepository.installedAppFresh(packageName)
        val managed = storeRepository.observeGooglePlayUpdates(listOfNotNull(installed))
            .firstOrNull { it.packageName == packageName }
        return AutomaticInstallPolicy.mayOffer(managed, installed, settings, QueueOrigin.isUserRequested(item.priority))
    }

    private fun isInstalled(packageName: String): Boolean =
        dev.wystore.data.InstalledPackageLookup.isInstalled(appContext.packageManager, packageName)

    private fun installerOfRecord(packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            appContext.packageManager.getInstallSourceInfo(packageName).let { source ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    source.updateOwnerPackageName ?: source.installingPackageName
                } else {
                    source.installingPackageName
                }
            }
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull()
}
