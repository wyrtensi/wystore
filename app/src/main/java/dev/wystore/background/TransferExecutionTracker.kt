package dev.wystore.background

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-local registry of transfers that are actively executing right now.
 *
 * WorkManager and JobScheduler both keep a rescheduled or backoff-delayed item "scheduled" even
 * when no coroutine is actually running it. If a runner died mid-flight and left its database row
 * in DOWNLOADING or VERIFYING, checking only whether work is scheduled mistook that dead row for
 * a live transfer; when the rescheduled work later ran, `claimForDownload` saw DOWNLOADING and
 * exited without doing anything, wedging the transfer slot indefinitely.
 *
 * Tracking active executions in-process mirrors [dev.wystore.updates.InstallAttemptTracker] for
 * installs: a process restart starts with an empty set, and a cancelled coroutine releases its
 * token in `finally`, so [QueueRecovery] and [dev.wystore.updates.QueueCoordinator] can reliably
 * tell an orphaned in-flight row apart from a running transfer.
 */
object TransferExecutionTracker {
    private val nextToken = AtomicLong(0L)
    private val active = ConcurrentHashMap<String, MutableSet<Long>>()

    /** Marks [queueId] as actively executing and returns a unique token for [end]. */
    fun begin(queueId: String): Long {
        val token = nextToken.incrementAndGet()
        active.compute(queueId) { _, existing ->
            (existing ?: mutableSetOf()).apply { add(token) }
        }
        return token
    }

    /** Releases [token] for [queueId] without disturbing any other active token for the same row. */
    fun end(queueId: String, token: Long) {
        active.computeIfPresent(queueId) { _, tokens ->
            tokens.remove(token)
            if (tokens.isEmpty()) null else tokens
        }
    }

    fun isActive(queueId: String): Boolean = active.containsKey(queueId)

    fun activeIds(): Set<String> = active.keys.toSet()

    internal fun clearForTests() {
        active.clear()
    }
}
