package dev.wystore.updates

/**
 * Why a queue item is currently paused.
 *
 * Stored without a schema change inside [dev.wystore.updates.model.QueueItemSnapshot.errorDetail]
 * while the row is in [dev.wystore.updates.model.QueueState.PAUSED] and `errorCode == null`.
 * [USER] pauses always wait for an explicit resume tap; network-constraint pauses can be resumed
 * automatically by [dev.wystore.background.QueueRecovery] / [dev.wystore.background.QueuePump]
 * once network constraints are satisfied, or immediately by the user.
 */
enum class QueuePauseReason {
    /** Explicitly paused by the user; never auto-resumed. */
    USER,

    /** Waiting for an unmetered Wi-Fi connection. */
    WAITING_WIFI,

    /** Waiting for any internet connection to return. */
    WAITING_NETWORK,

    /** Paused on a metered connection pending Wi-Fi or user override. */
    METERED_NETWORK
}

object QueuePauseReasonPolicy {
    private const val PREFIX = "PAUSE_REASON:"

    fun encode(reason: QueuePauseReason): String = "$PREFIX${reason.name}"

    fun decode(detail: String?): QueuePauseReason {
        if (detail.isNullOrBlank()) return QueuePauseReason.USER
        if (!detail.startsWith(PREFIX)) return QueuePauseReason.USER
        val raw = detail.removePrefix(PREFIX).trim()
        return QueuePauseReason.entries.firstOrNull { it.name == raw } ?: QueuePauseReason.USER
    }

    /** Whether background recovery or the queue pump may resume this pause on its own. */
    fun isAutoResumable(reason: QueuePauseReason): Boolean = reason != QueuePauseReason.USER

    /**
     * Whether a paused row's network conditions are currently satisfied for automatic resume.
     * [USER] pauses always return false.
     */
    fun canAutoResume(
        reason: QueuePauseReason,
        networkAvailable: Boolean,
        networkMetered: Boolean,
        allowMobileData: Boolean
    ): Boolean = when (reason) {
        QueuePauseReason.USER -> false
        QueuePauseReason.WAITING_NETWORK -> networkAvailable
        QueuePauseReason.WAITING_WIFI,
        QueuePauseReason.METERED_NETWORK -> networkAvailable && (!networkMetered || allowMobileData)
    }
}
