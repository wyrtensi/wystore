package dev.wystore.updates

import android.content.Context
import dev.wystore.background.NotificationCoordinator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the single "ready to install" notification in step with the queue.
 *
 * Every call renders the whole pending set rather than adding or removing one entry: showing an
 * update used to post its own notification and installing it cancelled that one by id, so a bulk
 * download left a column of separate notifications in the shade and any that failed to be
 * cancelled stayed there for good.
 */
class PendingUpdateNotifier(
    context: Context,
    private val queueRepository: QueueRepository = QueueRepository.getInstance(context)
) {
    private val coordinator = NotificationCoordinator(context)

    /**
     * Re-renders from the queue. Serialized across coroutines so an older database snapshot
     * cannot overtake a newer one and re-post an already-installed update.
     */
    suspend fun refresh() = refreshMutex.withLock {
        coordinator.publishReady(queueRepository.readyToInstallSnapshots())
    }

    private companion object {
        val refreshMutex = Mutex()
    }
}
