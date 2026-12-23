package dev.wystore.background

import dev.wystore.updates.model.QueueState

/**
 * Serializes transfer notification ownership by generation so lagging async callbacks cannot
 * overwrite or re-post a canceled/finished transfer notification, and a finishing worker's
 * cleanup cannot cancel a newer transfer's notification.
 */
class NotificationTransferGate {
    private var epoch: Long = 0L
    private var activeQueueId: String? = null
    private var activeGeneration: Long? = null

    /** Registers [queueId] as the owner of the single transfer notification slot. */
    @Synchronized
    fun begin(queueId: String): Long {
        val gen = ++epoch
        activeQueueId = queueId
        activeGeneration = gen
        return gen
    }

    /**
     * Checks whether a progress update for [queueId] in [state] may post to the transfer
     * notification slot.
     *
     * Non-DOWNLOADING rows are always rejected so a terminal or paused snapshot can never leave
     * an ongoing "Downloading..." notification stuck in the shade.
     */
    @Synchronized
    fun canPublish(queueId: String, state: QueueState, generation: Long? = null): Boolean {
        if (state != QueueState.DOWNLOADING) return false
        if (generation != null) {
            return activeQueueId == queueId && activeGeneration == generation
        }
        return activeQueueId == null || activeQueueId == queueId
    }

    /**
     * Releases ownership and answers whether the caller should cancel the system notification.
     *
     * A stale worker passing an older [generation] returns false so its `finally` block cannot
     * tear down a newer transfer's notification. Similarly, canceling a paused or displaced
     * [queueId] that is no longer the active transfer owner leaves the active transfer untouched.
     */
    @Synchronized
    fun end(queueId: String? = null, generation: Long? = null): Boolean {
        if (generation != null) {
            if (activeGeneration != generation) return false
            if (queueId != null && activeQueueId != queueId) return false
            epoch++
            activeQueueId = null
            activeGeneration = null
            return true
        }
        if (queueId != null && activeQueueId != null && activeQueueId != queueId) {
            return false
        }
        epoch++
        activeQueueId = null
        activeGeneration = null
        return true
    }

    @Synchronized
    fun currentOwner(): Pair<String, Long>? {
        val id = activeQueueId ?: return null
        val gen = activeGeneration ?: return null
        return id to gen
    }

    @Synchronized
    fun reset() {
        epoch++
        activeQueueId = null
        activeGeneration = null
    }
}
