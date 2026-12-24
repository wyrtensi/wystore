package dev.wystore.updates

/**
 * Who put a row in the queue.
 *
 * A check that found an update and a button someone pressed produce the same kind of row, and the
 * queue has always told them apart by priority - a user's request goes ahead of background work.
 * That distinction decides more than order: an update nobody asked for has nothing to do when the
 * file turns out to be no newer than what is installed, while a reinstall the user asked for is
 * precisely a file that is not newer. This gives the number a name instead of leaving it to be
 * recognised on sight.
 */
object QueueOrigin {

    /**
     * An explicit single-app install tapped by the user (Search, Home, Details, GitHub, Library,
     * F-Droid), prioritized ahead of both background checks and batch "Update all" downloads.
     */
    const val IMMEDIATE_USER_PRIORITY = 20

    const val USER_REQUESTED_PRIORITY = 10

    /**
     * A row the user asked to *see*, which is not the same as asking for it.
     *
     * Pressing "check" on one app's row is a request for the answer, not for the download. Such a
     * row is kept and offered - the sweep that clears rows for apps left out of auto-updates steps
     * around it - but it is still never started by the queue on its own.
     */
    const val USER_VISIBLE_PRIORITY = 5

    fun isImmediateUserRequest(priority: Int): Boolean = priority >= IMMEDIATE_USER_PRIORITY

    fun isUserRequested(priority: Int): Boolean = priority >= USER_REQUESTED_PRIORITY

    fun isUserVisible(priority: Int): Boolean = priority >= USER_VISIBLE_PRIORITY

    /**
     * Whether a transiently failing row entering retry backoff should immediately yield the free
     * transfer slot to a higher-priority user-requested row waiting in AVAILABLE.
     */
    fun shouldYieldBackoffToWaiting(
        failedId: String,
        failedPriority: Int,
        waitingId: String?,
        waitingPriority: Int?
    ): Boolean =
        waitingId != null &&
            waitingPriority != null &&
            waitingId != failedId &&
            isUserRequested(waitingPriority) &&
            waitingPriority > failedPriority

    /**
     * Whether the queue may start this row on its own, with nobody asked.
     *
     * Withholding an excluded app from the downloader at the moment a check finds it is not enough:
     * the row still waits at AVAILABLE, and the queue passes the turn to whatever is next as soon
     * as a slot frees. One other update in the same round was all it took for the excluded app to
     * be fetched anyway.
     *
     * A row someone pressed a button for is always started, whatever the app's auto-update setting
     * says - the setting is about what happens unasked, and "Install" is asking.
     */
    fun mayStartUnattended(priority: Int, autoUpdateEnabledForApp: Boolean): Boolean =
        isUserRequested(priority) || autoUpdateEnabledForApp
}
