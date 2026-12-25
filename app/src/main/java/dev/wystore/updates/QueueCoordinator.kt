package dev.wystore.updates

import android.content.Context
import dev.wystore.background.NotificationCoordinator
import dev.wystore.background.QueuePump
import dev.wystore.background.TransferDispatcher
import dev.wystore.background.TransferExecutionTracker
import dev.wystore.data.QueueMode
import dev.wystore.data.StoreRepository
import dev.wystore.permissions.PermissionRepository
import dev.wystore.permissions.PermissionSnapshot
import dev.wystore.updates.model.QueueAction
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow

private const val DISPLACE_POLLS = 20
private const val DISPLACE_POLL_MILLIS = 100L

class QueueCoordinator(
    private val context: Context,
    private val repository: QueueRepository = QueueRepository.getInstance(context),
    private val storeRepository: StoreRepository = StoreRepository(context),
    private val permissionRepository: PermissionRepository = PermissionRepository(context),
    private val promptState: QueuePromptState = QueuePromptState(context)
) {
    private val _offeredNext = MutableStateFlow<QueueItemSnapshot?>(null)
    val offeredNext = _offeredNext.asStateFlow()

    fun observeAll(): Flow<List<QueueItemSnapshot>> = repository.observeAll()

    fun permissionSnapshot(): PermissionSnapshot = permissionRepository.snapshot()

    suspend fun startQueue() {
        QueuePump.releaseOrphanedTransfers(context.applicationContext, repository)
        // Everything waiting, not only the row that goes first: see markWaitingAsUserRequested.
        runCatching { repository.markWaitingAsUserRequested() }
        val next = repository.nextEligible() ?: return
        download(next.id)
    }

    suspend fun download(id: String) {
        TransferDispatcher.dispatch(context, id)
    }

    /**
     * Makes this row the one being fetched, now, displacing whatever holds the transfer slot.
     *
     * The queue moves one item at a time, so asking for a download while another is running used
     * to do nothing visible at all: the worker started, found the slot taken, and left the row
     * waiting exactly where it was. "Download now" has to mean now, or it should not be offered.
     *
     * What it displaces goes back to waiting rather than to failed: it keeps its place in the
     * queue and starts again when the slot frees. It does start again from the beginning - the
     * cancelled transfer clears its partial files, the same as any other cancellation - which is
     * the price of jumping the line and the reason this is a button rather than something the
     * queue does on its own.
     *
     * An install is never interrupted: it is Android's operation by then, and there is no safe
     * moment to take a package away from it.
     */
    suspend fun downloadNow(id: String) {
        val target = repository.getById(id) ?: return
        when (target.state) {
            QueueState.DOWNLOADING, QueueState.VERIFYING, QueueState.CHECKING -> {
                if (TransferExecutionTracker.isActive(id)) return
                // Orphaned row with no live runner: release it so the fresh dispatch can claim it.
                repository.releaseInterrupted(id)
            }
            QueueState.PAUSED -> {
                waitUntilInactive(id)
                repository.resume(id)
            }
            QueueState.FAILED, QueueState.CANCELED -> {
                repository.transition(id, QueueAction.Retry)
            }
            QueueState.SKIPPED -> {
                repository.resetForRetry(id, errorCode = null, errorDetail = null)
            }
            QueueState.AVAILABLE -> Unit
            else -> return
        }
        repository.snapshotAll()
            .filter { it.id != id && it.state in QueueRecoveryPolicy.INTERRUPTIBLE_STATES }
            .forEach { active -> displace(active.id) }
        runCatching { repository.markUserRequested(id) }
        download(id)
    }

    /**
     * Stops a transfer and puts its row back in line, keeping partial bytes on disk so it resumes
     * cleanly when its turn returns.
     *
     * The reset waits for the worker to finish unwinding: a stopped worker puts its row back in line
     * on its way out, and resetting before that lands would be overwritten by it.
     */
    private suspend fun displace(id: String) {
        TransferDispatcher.cancel(context, id)
        runCatching { NotificationCoordinator(context).cancelTransfer(queueId = id) }
        waitUntilInactive(id)
        repository.resetForRetry(id, errorCode = null, errorDetail = null, preserveProgress = true)
    }

    private suspend fun waitUntilInactive(id: String) {
        var waited = 0
        while (waited < DISPLACE_POLLS &&
            (TransferExecutionTracker.isActive(id) ||
                repository.getById(id)?.state in QueueRecoveryPolicy.INTERRUPTIBLE_STATES)
        ) {
            delay(DISPLACE_POLL_MILLIS)
            waited++
        }
    }

    /**
     * Stops a transfer without losing what it has fetched.
     *
     * The row is marked PAUSED before the work is cancelled, and that order is the whole trick:
     * the worker checks its row on the way out and leaves a paused one alone, where a cancelled
     * one is marked CANCELED and has its partial files deleted. Resuming then hands the bytes on
     * disk back to the server as a range, which the downloader has always been able to do - it
     * simply had no way to be asked.
     */
    suspend fun pause(id: String, reason: QueuePauseReason = QueuePauseReason.USER) {
        val current = repository.getById(id) ?: return
        if (current.state !in setOf(QueueState.DOWNLOADING, QueueState.CHECKING, QueueState.AVAILABLE)) return
        repository.pause(id, reason)
        TransferDispatcher.cancel(context, id)
        runCatching { NotificationCoordinator(context).cancelTransfer(queueId = id) }
        // Let the next eligible item in the queue run while this one is paused.
        runCatching { QueuePump.startNext(context) }
    }

    /** Puts a paused row back in line and starts it, taking the slot as "download now" does. */
    suspend fun resume(id: String) {
        val current = repository.getById(id) ?: return
        if (current.state != QueueState.PAUSED) return
        // Wait for any unwinding previous worker of this row before re-dispatching, so two runners
        // never race on the same partial file.
        var waited = 0
        while (waited < DISPLACE_POLLS && TransferExecutionTracker.isActive(id)) {
            delay(DISPLACE_POLL_MILLIS)
            waited++
        }
        repository.resume(id)
        downloadNow(id)
    }

    suspend fun install(id: String, installer: UserConfirmedInstaller) {
        installer.install(id)
    }

    suspend fun skip(id: String) {
        // Skipping an in-flight item has to stop the transfer too, not just relabel the row. The row
        // is relabelled first, as pause does: a runner stopped while its row still reads as
        // downloading takes the stop for the system's and puts the row back in line.
        repository.endHandoff(id)
        repository.transition(id, QueueAction.Skip)
        TransferDispatcher.cancel(context, id)
        runCatching { NotificationCoordinator(context).cancelTransfer(queueId = id) }
        if (!TransferExecutionTracker.isActive(id)) {
            runCatching { java.io.File(context.cacheDir, "download_$id").deleteRecursively() }
        }
        advanceSmartPromptIfNeeded(id)
        runCatching { QueuePump.startNext(context) }
    }

    suspend fun retry(id: String) {
        // Retry is offered from FAILED, CANCELED, SKIPPED and PAUSED.
        val current = repository.getById(id) ?: return
        when (current.state) {
            QueueState.FAILED, QueueState.CANCELED -> repository.transition(id, QueueAction.Retry)
            QueueState.SKIPPED -> repository.resetForRetry(id, errorCode = null, errorDetail = null)
            QueueState.PAUSED -> repository.resume(id)
            QueueState.AVAILABLE -> Unit
            else -> return
        }
        // Retried from inside the app: the install is the app's now, not an agent's.
        repository.endHandoff(id)
        runCatching { repository.markUserRequested(id) }
        download(id)
    }

    /** A verified replacement already has its files; retrying a READY row would do nothing. */
    suspend fun resumeReplacement(id: String) {
        val ready = SourceSelectionGate.locked {
            val row = repository.getEntityById(id) ?: error("Replacement queue item is missing")
            if (row.state != QueueState.READY_TO_INSTALL.name) return@locked false
            SourceSelectionCoordinator.requireCurrent(context, row)
            AutoInstallStore(context).request(row.packageName)
            true
        }
        if (ready) dev.wystore.background.NotificationCoordinator(context).publishReady(repository.readyToInstallSnapshots())
        else retry(id)
    }

    suspend fun cancel(id: String) {
        val notifier = NotificationCoordinator(context)
        cancelRow(
            id = id,
            getById = repository::getById,
            endHandoff = repository::endHandoff,
            transitionToCanceled = { repository.transition(it, QueueAction.Cancel) },
            cancelTransfer = { TransferDispatcher.cancel(context, it) },
            cancelTransferNotification = { runCatching { notifier.cancelTransfer(queueId = it) } },
            isTransferActive = TransferExecutionTracker::isActive,
            waitPoll = { delay(DISPLACE_POLL_MILLIS) },
            deleteWorkingDir = { runCatching { java.io.File(context.cacheDir, "download_$it").deleteRecursively() } },
            discardIfCanceled = { runCatching { repository.discardIfCanceled(it) }.getOrDefault(false) },
            refreshReadyNotification = {
                runCatching { notifier.publishReady(repository.readyToInstallSnapshots()) }
            },
            startNext = { runCatching { QueuePump.startNext(context) } }
        )
    }

    companion object {
        private val READY_NOTIFICATION_STATES = setOf(
            QueueState.READY_TO_INSTALL,
            QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION,
            QueueState.AWAITING_USER_CONFIRMATION
        )

        /**
         * Stops an in-flight, paused, queued, failed, or ready row without leaving phantom
         * `CANCELED` rows or orphaned partial/verified files behind.
         *
         * The row is marked `CANCELED` *before* the transfer is cancelled so the UI clears
         * immediately and any unwinding worker sees `CANCELED` via [RunnerStopPolicy] rather than
         * treating the stop as a system interruption. Once the runner has unwound (immediately for
         * paused/queued/failed rows), the row and its working directory are deleted only if the row
         * is still `CANCELED` (so a rapid user re-tap to start a new download is never wiped). If a
         * slow worker is still active after the unwind wait, the row stays `CANCELED` (hidden from
         * UI) and the worker itself deletes files and discards the row in `settleStopped`.
         */
        internal suspend fun cancelRow(
            id: String,
            getById: suspend (String) -> QueueItemSnapshot?,
            endHandoff: (String) -> Unit,
            transitionToCanceled: suspend (String) -> Unit,
            cancelTransfer: (String) -> Unit,
            cancelTransferNotification: (String) -> Unit,
            isTransferActive: (String) -> Boolean,
            waitPoll: suspend () -> Unit,
            deleteWorkingDir: (String) -> Unit,
            discardIfCanceled: suspend (String) -> Boolean,
            refreshReadyNotification: suspend () -> Unit,
            startNext: suspend () -> Unit,
            maxUnwindPolls: Int = DISPLACE_POLLS
        ): Boolean {
            val current = getById(id) ?: return false
            // An install belongs to Android by then, and a finished row has nothing left to stop.
            // One still waiting on Android's dialog has its own way out, cancelAwaitingInstall.
            if (current.state !in QueueReducer.CANCELLABLE_STATES) return false
            endHandoff(id)
            // Row first, then the work - see skip.
            transitionToCanceled(id)
            cancelTransfer(id)
            cancelTransferNotification(id)
            var waited = 0
            while (waited < maxUnwindPolls && isTransferActive(id)) {
                waitPoll()
                waited++
            }
            if (!isTransferActive(id)) {
                if (discardIfCanceled(id)) {
                    deleteWorkingDir(id)
                }
            }
            if (current.state in READY_NOTIFICATION_STATES) {
                refreshReadyNotification()
            }
            startNext()
            return true
        }
    }

    /**
     * Calls off an install waiting on Android's dialog - see [AwaitingInstallRelease].
     *
     * Kept apart from [cancel] on purpose: a second tap from a frame drawn before the first one
     * landed finds the row already back to ready, and [cancel] would turn that into a cancelled row
     * whose only way back is downloading the file again. Here it does nothing.
     */
    suspend fun cancelAwaitingInstall(id: String) {
        AwaitingInstallRelease.release(context, id, reason = "Install cancelled while waiting for confirmation")
    }

    suspend fun acceptNext(installer: UserConfirmedInstaller) {
        val next = _offeredNext.value ?: return
        _offeredNext.value = null
        promptState.recordAnswered()
        if (next.state == QueueState.READY_TO_INSTALL) {
            install(next.id, installer)
        } else if (next.state == QueueState.AVAILABLE) {
            runCatching { repository.markUserRequested(next.id) }
            download(next.id)
        }
    }

    suspend fun dismissOfferedNext() {
        _offeredNext.value = null
        // Recorded, so a prompt the user has already turned down does not return on the next start.
        promptState.recordAnswered()
    }

    suspend fun onInstallResult(id: String, success: Boolean, message: String? = null) {
        // Same reasoning as InstallResultReceiver: the Activity callback can arrive for a row that
        // is no longer INSTALLING, so the outcome is reconciled rather than pushed through the
        // reducer, which would throw and drop the result.
        repository.reconcileInstallResult(
            id = id,
            success = success,
            errorCode = InstallRefusal.codeFor(status = null, message = message),
            errorDetail = message
        )
        if (success) {
            advanceSmartPromptIfNeeded(id)
        }
    }

    private suspend fun advanceSmartPromptIfNeeded(justFinishedId: String) {
        val settings = storeRepository.settings()
        val next = repository.nextToOffer()
        val nextAction = QueueCoordinatorPolicy.determineNextAction(
            mode = settings.queueMode,
            justInstalledId = justFinishedId,
            nextEligible = next
        )
        if (nextAction == QueueAction.OfferNext && next != null) {
            _offeredNext.value = next
        } else {
            _offeredNext.value = null
        }
    }

    /**
     * Rebuilds the smart prompt after a cold start.
     *
     * The offered-next item used to live only in [_offeredNext], so a process death between one
     * install finishing and the user answering the prompt silently dropped the rest of the queue.
     *
     * It is restored only while that is actually the situation. The condition used to be "the
     * database holds a finished install", which stays true for the life of the row, so the dialog
     * arrived on every launch for as long as anything sat in the queue, unrelated to any install the
     * user had just done.
     */
    suspend fun restoreOfferedNext() {
        val settings = storeRepository.settings()
        if (settings.queueMode != QueueMode.SMART_PROMPTS) {
            _offeredNext.value = null
            return
        }
        val restore = QueueCoordinatorPolicy.shouldRestoreOffer(
            finishedAt = repository.lastFinishedInstallAt(),
            lastAnsweredAt = promptState.lastAnsweredAt(),
            now = System.currentTimeMillis()
        )
        _offeredNext.value = if (restore) repository.nextToOffer() else null
    }
}
