package dev.wystore.background

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.wystore.data.MeteredDownloadConsent
import dev.wystore.data.MeteredDownloadPolicy
import dev.wystore.data.StoreRepository
import dev.wystore.data.invalidateInstalledApps
import dev.wystore.data.isActiveNetworkMetered
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.updates.InstallAttemptTracker
import dev.wystore.updates.InstallReconciliationPolicy
import dev.wystore.updates.InstallSessionWriter
import dev.wystore.updates.InstalledAppRegistrar
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.QueuePauseReasonPolicy
import dev.wystore.updates.QueueRecoveryPolicy
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.model.QueueErrorCode
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Picks the queue up again when the app is opened.
 *
 * Updates a background check found are downloaded by background work, which the system is free to
 * stop or never to run. Opening the app is the moment to notice: a row whose runner is gone goes
 * back in line with its bytes, and the queue is started on whatever is waiting, under the same
 * rules an unattended download follows - Wi-Fi only, charging, and the per-app auto-update switch.
 */
object QueueRecovery {

    suspend fun resume(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val repository = QueueRepository.getInstance(appContext)
        dev.wystore.updates.InstallSessionRecovery.recoverAll(appContext)
        val workManager = WorkManager.getInstance(appContext)

        // Older builds kept every download of an app; the extra ones crashed the Updates tab.
        runCatching { repository.discardAllSuperseded() }
        // Older builds or cross-source switches could leave stale FAILED/CANCELED rows beside a
        // newer row for the same package; prune them so phantom cards never linger in Updates.
        runCatching { repository.discardStaleStoppedRows() }
        // An app another store updated while Wy Store was not running.
        runCatching {
            val discarded = repository.discardOutdated { packageName ->
                dev.wystore.data.InstalledPackageLookup.versionCode(appContext.packageManager, packageName)
            }
            if (discarded) dev.wystore.updates.PendingUpdateNotifier(appContext).refresh()
        }

        val rows = runCatching { repository.snapshotAll() }.getOrDefault(emptyList())
        rows
            .filter { it.state in QueueRecoveryPolicy.INTERRUPTIBLE_STATES }
            .forEach { row ->
                val workRunning = runCatching {
                    workManager.getWorkInfosForUniqueWork(TransferDispatcher.downloadWorkName(row.id)).get()
                        .any { it.state == WorkInfo.State.RUNNING }
                }.getOrDefault(false)
                val activeInProcess = TransferExecutionTracker.isActive(row.id)
                if (QueueRecoveryPolicy.isOrphanedInProcess(row.state, activeInProcess, workRunning)) {
                    runCatching { repository.releaseInterrupted(row.id) }
                }
            }

        releaseStuckInstalls(appContext, repository, rows)
        releaseAbandonedHandovers(appContext, repository)
        autoResumeNetworkPaused(appContext, repository)

        // Re-read after recovery releases: orphaned user-requested rows released above are now
        // AVAILABLE and must be pumped even when auto-download is turned off.
        val refreshedRows = runCatching { repository.snapshotAll() }.getOrDefault(emptyList())
        val autoDownload = runCatching { StoreRepository(appContext).settings().autoDownloadUpdates }.getOrDefault(false)
        val requestedWaiting = refreshedRows.any {
            it.state == QueueState.AVAILABLE && QueueOrigin.isUserRequested(it.priority)
        }
        if (autoDownload || requestedWaiting) {
            runCatching { QueuePump.startNext(appContext) }
        }
    }

    /**
     * Automatically resumes rows that were paused for network/Wi-Fi reasons once the current
     * connection satisfies their constraint. User-paused rows are never auto-resumed.
     */
    private suspend fun autoResumeNetworkPaused(context: Context, repository: QueueRepository) {
        val pausedRows = runCatching { repository.snapshotAll() }
            .getOrDefault(emptyList())
            .filter { it.state == QueueState.PAUSED }
        if (pausedRows.isEmpty()) return

        val settings = runCatching { StoreRepository(context).settings() }.getOrNull() ?: return
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val networkAvailable = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val networkMetered = isActiveNetworkMetered(context)
        val allowMobileData = MeteredDownloadPolicy.allowsMobileData(
            allowMobileData = settings.allowMobileData || !settings.wifiOnly,
            allowedThisSession = MeteredDownloadConsent.isAllowedThisSession()
        )
        for (row in pausedRows) {
            val reason = QueuePauseReasonPolicy.decode(row.errorDetail)
            if (QueuePauseReasonPolicy.canAutoResume(reason, networkAvailable, networkMetered, allowMobileData)) {
                runCatching { repository.resume(row.id) }
            }
        }
    }

    /** See [QueueRecoveryPolicy.isAbandonedHandover]. */
    private suspend fun releaseAbandonedHandovers(context: Context, repository: QueueRepository) {
        val now = System.currentTimeMillis()
        runCatching { WyStoreDatabase.getInstance(context).updateQueueDao.getAll() }
            .getOrDefault(emptyList())
            .filter { row ->
                val state = runCatching { QueueState.valueOf(row.state) }.getOrNull() ?: return@filter false
                QueueRecoveryPolicy.isAbandonedHandover(state, row.updatedAt, now)
            }
            .forEach { row -> runCatching {
                if (WyStoreDatabase.getInstance(context).updateQueueDao.getSession(row.id) == null)
                    repository.resetReadyToInstall(row.id)
            } }
    }

    /**
     * Reconciles INSTALLING rows when returning to the app: immediately closes installs whose
     * version has already landed, releases unanswered dialogs past grace, and recovers stale
     * sessionless INSTALLING rows so they cannot wedge the install slot forever.
     */
    private suspend fun releaseStuckInstalls(
        context: Context,
        repository: QueueRepository,
        rows: List<QueueItemSnapshot>
    ) {
        val dao = WyStoreDatabase.getInstance(context).updateQueueDao
        val installer = context.packageManager.packageInstaller
        var reconciledAny = false
        rows.filter { it.state == QueueState.INSTALLING }.forEach { row ->
            runCatching {
                val entity = dao.getById(row.id) ?: return@runCatching
                if (entity.state != QueueState.INSTALLING.name) return@runCatching
                val session = dao.getSession(row.id)
                val awaitingUserSince = session
                    ?.takeIf { it.state == InstallSessionWriter.SESSION_AWAITING_USER }
                    ?.updatedAt
                // The app is in front, so the dialog is not: the row can offer its own way out now
                // instead of only after the grace below.
                if (awaitingUserSince != null) dev.wystore.updates.ConfirmationDialogs.noticed(row.id)
                val installedInfo = dev.wystore.data.InstalledPackageLookup.packageInfo(
                    context.packageManager,
                    row.packageName
                )
                val hasLiveSession = session != null &&
                    session.sessionId >= 0 &&
                    runCatching { installer.getSessionInfo(session.sessionId) != null }.getOrDefault(false)
                val hasActiveAttempt = session != null &&
                    InstallAttemptTracker.isActive(row.id, session.callbackToken)
                val decision = InstallReconciliationPolicy.reconcileReturningInstalling(
                    item = row,
                    installedVersionCode = installedInfo?.longVersionCode,
                    installedUpdatedAt = installedInfo?.lastUpdateTime,
                    rowUpdatedAt = entity.updatedAt,
                    awaitingUserSince = awaitingUserSince,
                    nowMillis = System.currentTimeMillis(),
                    hasActiveAttempt = hasActiveAttempt,
                    hasLiveSession = hasLiveSession
                )
                if (decision == InstallReconciliationPolicy.ReturningInstallDecision.LEAVE) return@runCatching
                // Read again: the result receiver may have closed the row since the snapshot, and
                // its answer is better than this guess.
                val current = dao.getById(row.id) ?: return@runCatching
                if (current.state != QueueState.INSTALLING.name) return@runCatching
                when (decision) {
                    InstallReconciliationPolicy.ReturningInstallDecision.MARK_INSTALLED -> {
                        runCatching { InstalledAppRegistrar.register(context, current) }
                        repository.reconcileInstallResult(row.id, success = true)
                        invalidateInstalledApps()
                        reconciledAny = true
                    }
                    InstallReconciliationPolicy.ReturningInstallDecision.RELEASE_AWAITING_DIALOG -> {
                        dev.wystore.updates.AwaitingInstallRelease.release(
                            context,
                            row.id,
                            reason = "Install confirmation was left unanswered"
                        )
                        reconciledAny = true
                    }
                    InstallReconciliationPolicy.ReturningInstallDecision.RETURN_TO_READY_OR_TIMEOUT -> {
                        val ready = repository.resetReadyToInstall(row.id)
                        if (ready?.state != QueueState.READY_TO_INSTALL) {
                            repository.reconcileInstallResult(
                                id = row.id,
                                success = false,
                                errorCode = QueueErrorCode.TIMEOUT,
                                errorDetail = "Install confirmation timed out"
                            )
                        }
                        reconciledAny = true
                    }
                    InstallReconciliationPolicy.ReturningInstallDecision.LEAVE -> Unit
                }
            }
        }
        if (reconciledAny) {
            val notifier = NotificationCoordinator(context)
            runCatching { notifier.publishReady(repository.readyToInstallSnapshots()) }
            runCatching { notifier.publishErrors(repository.failedSnapshots()) }
        }
    }
}
