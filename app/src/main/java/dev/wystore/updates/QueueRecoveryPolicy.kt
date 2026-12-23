package dev.wystore.updates

import dev.wystore.updates.model.QueueState

/**
 * Which queue rows are left holding the transfer slot with nothing carrying them.
 *
 * The queue moves one transfer at a time, and a row marked as in flight keeps every other row
 * waiting. When the process dies mid-download, or a background job is stopped before it can write
 * anything, the row keeps saying it is downloading. The work that reruns cannot claim a row in that
 * state, so it finishes at once, and everything a background check found stayed queued until the
 * user pressed a button.
 */
object QueueRecoveryPolicy {

    /** The states a runner holds a row in, and so the ones a lost runner leaves it in. */
    val INTERRUPTIBLE_STATES: Set<QueueState> = setOf(
        QueueState.CHECKING,
        QueueState.DOWNLOADING,
        QueueState.VERIFYING
    )

    /** A row is orphaned when it says it is being carried and no scheduled work is carrying it. */
    fun isOrphaned(state: QueueState, workScheduled: Boolean, jobScheduled: Boolean): Boolean =
        state in INTERRUPTIBLE_STATES && !workScheduled && !jobScheduled

    /**
     * A row in [INTERRUPTIBLE_STATES] is orphaned whenever nothing in this process is actually
     * executing it right now.
     *
     * Checking only whether a WorkManager request is unfinished or a JobScheduler job is pending
     * missed rows left in DOWNLOADING/VERIFYING after a process kill: WorkManager/JobScheduler
     * keep the retry ENQUEUED/pending, so [isOrphaned] answered false, and when the retry later
     * ran `claimForDownload` rejected DOWNLOADING and exited immediately, wedging the slot.
     */
    fun isOrphanedInProcess(
        state: QueueState,
        activeInProcess: Boolean,
        workRunning: Boolean
    ): Boolean = state in INTERRUPTIBLE_STATES && !activeInProcess && !workRunning

    /**
     * Writing the installer session takes seconds, so a row still being handed to Android long
     * after was left there by a process that died on the way. The cards read that state as an install
     * in progress and offer nothing, so it goes back to waiting with its files.
     */
    const val HANDOVER_TIMEOUT_MILLIS: Long = 10 * 60 * 1000L

    fun isAbandonedHandover(state: QueueState, updatedAt: Long, now: Long): Boolean =
        state == QueueState.AWAITING_USER_CONFIRMATION && now - updatedAt >= HANDOVER_TIMEOUT_MILLIS
}
