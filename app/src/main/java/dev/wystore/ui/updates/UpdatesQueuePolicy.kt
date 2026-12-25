package dev.wystore.ui.updates

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.PendingUpdate
import dev.wystore.updates.model.QueueErrorCode

/**
 * Pure filtering and defensive deduplication for queue items shown on phone Updates and TV My Apps.
 *
 * `CANCELED` rows never appear in actionable queues or inflate waiting/badge counts. Stale `FAILED`
 * rows left behind from another source or an older attempt are suppressed whenever the same package
 * already has an active, paused, or ready row (or pending update), or a strictly newer completed or
 * canceled row. At most one `FAILED` row per package is kept.
 */
object UpdatesQueuePolicy {

    fun actionableQueue(
        queue: List<InstallQueueItem>,
        pendingUpdates: List<PendingUpdate> = emptyList()
    ): List<InstallQueueItem> {
        val visibleFailedIds = visibleFailedRowIds(queue, pendingUpdates)
        return queue.filter { item ->
            when (item.status) {
                InstallQueueStatus.DOWNLOADING,
                InstallQueueStatus.VERIFYING,
                InstallQueueStatus.RESOLVING,
                InstallQueueStatus.QUEUED,
                InstallQueueStatus.PAUSED -> true
                InstallQueueStatus.FAILED -> item.id in visibleFailedIds
                InstallQueueStatus.INSTALLING -> item.awaitingConfirmation
                InstallQueueStatus.COMPLETE -> item.errorCode == QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED
                InstallQueueStatus.READY,
                InstallQueueStatus.CANCELED -> false
            }
        }
    }

    fun tvActiveQueue(
        queue: List<InstallQueueItem>,
        pendingUpdates: List<PendingUpdate> = emptyList()
    ): List<InstallQueueItem> {
        val visibleFailedIds = visibleFailedRowIds(queue, pendingUpdates)
        return queue.filter { item ->
            when (item.status) {
                InstallQueueStatus.COMPLETE,
                InstallQueueStatus.CANCELED -> false
                InstallQueueStatus.FAILED -> item.id in visibleFailedIds
                else -> true
            }
        }
    }

    /**
     * Returns whether a `FAILED` [candidate] row is superseded by another row for the same package
     * in [samePackageRows] (or by a ready pending update).
     */
    internal fun isSupersededFailed(
        candidate: InstallQueueItem,
        samePackageRows: List<InstallQueueItem>,
        hasPendingUpdate: Boolean = false
    ): Boolean {
        if (candidate.status != InstallQueueStatus.FAILED) return false
        if (hasPendingUpdate) return true
        return samePackageRows.any { other ->
            other.id != candidate.id && when (other.status) {
                InstallQueueStatus.RESOLVING,
                InstallQueueStatus.QUEUED,
                InstallQueueStatus.DOWNLOADING,
                InstallQueueStatus.PAUSED,
                InstallQueueStatus.VERIFYING,
                InstallQueueStatus.READY,
                InstallQueueStatus.INSTALLING -> true
                InstallQueueStatus.COMPLETE,
                InstallQueueStatus.CANCELED -> other.updatedAt > candidate.updatedAt
                InstallQueueStatus.FAILED -> other.updatedAt > candidate.updatedAt
            }
        }
    }

    private fun visibleFailedRowIds(
        queue: List<InstallQueueItem>,
        pendingUpdates: List<PendingUpdate>
    ): Set<String> {
        val pendingPackages = pendingUpdates.mapTo(HashSet()) { it.packageName }
        val byPackage = queue.groupBy { it.packageName }
        val visible = HashSet<String>()
        for ((packageName, rows) in byPackage) {
            val hasPending = packageName in pendingPackages
            val survivingFailed = rows.filter { row ->
                row.status == InstallQueueStatus.FAILED &&
                    !isSupersededFailed(row, rows, hasPending)
            }
            if (survivingFailed.isEmpty()) continue
            val chosen = survivingFailed.maxByOrNull { it.updatedAt } ?: continue
            visible += chosen.id
        }
        return visible
    }
}
