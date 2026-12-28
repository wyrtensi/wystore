package dev.wystore.background

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.wystore.data.EventLog
import dev.wystore.data.GooglePlayUpdateMonitor
import dev.wystore.data.GooglePlayUpdatePolicy
import dev.wystore.data.MeteredDownloadConsent
import dev.wystore.data.MeteredDownloadPolicy
import dev.wystore.data.StoreRepository
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.QueueRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Passes the turn to whatever is queued behind.
 *
 * The queue moves one item at a time, so something has to start the next one when the current
 * transfer or install lets go. Nothing did: a second app added while the first was working stayed
 * at AVAILABLE until the user found the "start" button - and before that it was refused outright,
 * reported as "Wy Store itself failed" over a queue behaving exactly as designed.
 *
 * Safe to call from anywhere a slot is released, including twice: it starts nothing while an item
 * is still active, and nothing when the queue is empty.
 */
object QueuePump {

    /**
     * Releases any transfer row left in CHECKING/DOWNLOADING/VERIFYING when neither this process
     * nor a RUNNING WorkManager worker is carrying it, preventing a killed runner from wedging the
     * single transfer slot.
     */
    suspend fun releaseOrphanedTransfers(
        appContext: Context,
        repository: QueueRepository = QueueRepository.getInstance(appContext)
    ) = withContext(Dispatchers.IO) {
        val activeIds = runCatching { repository.activeTransferIds() }.getOrDefault(emptyList())
        if (activeIds.isEmpty()) return@withContext
        val workManager = runCatching { WorkManager.getInstance(appContext) }.getOrNull()
        for (id in activeIds) {
            if (TransferExecutionTracker.isActive(id)) continue
            val workRunning = workManager != null && runCatching {
                workManager.getWorkInfosForUniqueWork(TransferDispatcher.downloadWorkName(id)).get()
                    .any { it.state == WorkInfo.State.RUNNING }
            }.getOrDefault(false)
            if (!workRunning) {
                runCatching { repository.releaseInterrupted(id) }
            }
        }
    }

    /**
     * Lets a higher-priority user-requested row take the transfer slot immediately when a lower-
     * priority row fails transiently and enters retry backoff.
     */
    suspend fun startHigherPriorityIfWaiting(context: Context, failedQueueId: String) {
        val appContext = context.applicationContext
        val repository = QueueRepository.getInstance(appContext)
        val failedPriority = runCatching { repository.getById(failedQueueId)?.priority }.getOrNull() ?: 0
        val waiting = runCatching { repository.nextEligible() }.getOrNull()
        if (QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = failedQueueId,
                failedPriority = failedPriority,
                waitingId = waiting?.id,
                waitingPriority = waiting?.priority
            )
        ) {
            runCatching { startNext(appContext) }
        }
    }

    suspend fun startNext(context: Context) {
        val appContext = context.applicationContext
        val repository = QueueRepository.getInstance(appContext)
        releaseOrphanedTransfers(appContext, repository)
        // Check the cheap DB preconditions first: when the transfer slot is busy or the queue has
        // no AVAILABLE items, skip the expensive full PackageManager + certificate scan below.
        val hasWaitingWork = runCatching {
            repository.activeTransferIds().isEmpty() && repository.nextEligible() != null
        }.getOrDefault(false)
        if (!hasWaitingWork) return

        // Nobody is being asked here, so the library's auto-update switch applies: an excluded app
        // waits for a button instead. Withholding it from the check's own downloader was not
        // enough - its row still sat at AVAILABLE, and one other update in the same round handed
        // it the turn as soon as that download finished.
        val store = StoreRepository(appContext)
        val settings = store.settings()
        val installed = store.installedApps()
        val managed = GooglePlayUpdateMonitor(appContext).refresh(installed)
            .associateBy { it.packageName }
        val installedByPackage = installed.associateBy { it.packageName }
        val next = runCatching {
            if (repository.activeTransferIds().isNotEmpty()) return
            repository.nextEligible { item ->
                QueueOrigin.mayStartUnattended(
                    priority = item.priority,
                    // An app that is not managed yet is being installed for the first time, which
                    // is a request in itself.
                    autoUpdateEnabledForApp = managed[item.packageName]?.autoUpdate ?: true
                ) && (managed[item.packageName]?.let { app ->
                    val installedForItem = installedByPackage[item.packageName]
                        ?: runCatching { store.installedApp(item.packageName) }.getOrNull()
                    GooglePlayUpdatePolicy.mayProceed(
                        app,
                        installedForItem,
                        settings.continueChecksAfterGooglePlayUpdate,
                        item.priority
                    )
                } ?: true)
            }
        }.getOrNull() ?: return
        // Which mechanism, and under whose rules. A row someone pressed a button for starts now;
        // one a check found keeps the constraints that check would have applied. Passing the turn
        // used to start everything the way a button does, so "only on Wi-Fi" and "only while
        // charging" held for the first download of a round and were dropped for every one behind
        // it - and, since the queue moves one item at a time, that is most of them.
        runCatching {
            if (QueueOrigin.isUserRequested(next.priority)) {
                TransferDispatcher.dispatch(context.applicationContext, next.id, label = next.label)
            } else {
                TransferDispatcher.dispatchUnattended(
                    context = context.applicationContext,
                    queueId = next.id,
                    settings = settings.copy(
                        // A "yes, on mobile" given in the dialog covers the rest of the round.
                        allowMobileData = MeteredDownloadPolicy.allowsMobileData(
                            allowMobileData = settings.allowMobileData,
                            allowedThisSession = MeteredDownloadConsent.isAllowedThisSession()
                        )
                    )
                )
            }
        }
            .onFailure { error ->
                // If the turn cannot be passed on, the whole queue stops here. Written down, since
                // from the outside it is indistinguishable from a queue with nothing left to do.
                runCatching {
                    EventLog(context).record(
                        packageName = next.packageName,
                        code = "DISPATCH_FAILED",
                        detail = error.message ?: error::class.java.simpleName
                    )
                }
            }
    }
}
