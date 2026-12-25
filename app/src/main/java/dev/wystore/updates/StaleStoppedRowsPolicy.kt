package dev.wystore.updates

import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.updates.model.QueueState

/**
 * Identifies obsolete stopped queue rows (`FAILED`, `CANCELED`, `SKIPPED`) across all sources for
 * the same package so cross-source switches, fresh downloads, and completed installs never leave
 * phantom or duplicate rows behind.
 */
object StaleStoppedRowsPolicy {

    val STOPPED_STATES: Set<String> = setOf(
        QueueState.FAILED.name,
        QueueState.CANCELED.name,
        QueueState.SKIPPED.name
    )

    private val ACTIVE_OR_READY: Set<String> = setOf(
        QueueState.AVAILABLE.name,
        QueueState.CHECKING.name,
        QueueState.DOWNLOADING.name,
        QueueState.PAUSED.name,
        QueueState.VERIFYING.name,
        QueueState.READY_TO_INSTALL.name,
        QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION.name,
        QueueState.AWAITING_USER_CONFIRMATION.name,
        QueueState.INSTALLING.name
    )

    private val FINISHED_OR_CANCELED: Set<String> = setOf(
        QueueState.INSTALLED.name,
        QueueState.OFFER_NEXT.name,
        QueueState.CANCELED.name,
        QueueState.SKIPPED.name
    )

    /**
     * All stopped (`FAILED`, `CANCELED`, `SKIPPED`) rows for one package across every source
     * except [keepId]. Called when a package starts a download/update/install or completes one.
     */
    fun stoppedForPackage(
        rows: List<UpdateQueueEntity>,
        keepId: String? = null
    ): List<UpdateQueueEntity> = rows.filter { row ->
        row.id != keepId && row.state in STOPPED_STATES
    }

    /**
     * `FAILED` rows that are superseded by an active/ready row for the same package (any source)
     * or by a strictly newer installed/canceled/skipped/failed row for the same package.
     */
    fun selectSupersededFailed(allRows: List<UpdateQueueEntity>): List<UpdateQueueEntity> =
        allRows.groupBy { it.packageName }.values.flatMap { packageRows ->
            val failedRows = packageRows.filter { it.state == QueueState.FAILED.name }
            if (failedRows.isEmpty()) return@flatMap emptyList()
            val hasActiveOrReady = packageRows.any { it.state in ACTIVE_OR_READY }
            if (hasActiveOrReady) return@flatMap failedRows

            val latestFinishedOrCanceledAt = packageRows
                .filter { it.state in FINISHED_OR_CANCELED }
                .maxOfOrNull { it.updatedAt }

            val surviving = failedRows.filter { failed ->
                latestFinishedOrCanceledAt == null || latestFinishedOrCanceledAt <= failed.updatedAt
            }
            val keeperId = surviving.maxByOrNull { it.updatedAt }?.id
            failedRows.filter { it.id != keeperId }
        }

    /**
     * Stale rows safe to clean up during startup recovery:
     * - all superseded `FAILED` rows (from [selectSupersededFailed]);
     * - any `CANCELED` or `SKIPPED` rows that have another newer or active/ready/installed row for
     *   the same package.
     */
    fun selectStaleForRecovery(allRows: List<UpdateQueueEntity>): List<UpdateQueueEntity> {
        val stale = LinkedHashMap<String, UpdateQueueEntity>()
        for (row in selectSupersededFailed(allRows)) {
            stale[row.id] = row
        }
        for (packageRows in allRows.groupBy { it.packageName }.values) {
            val hasOther = packageRows.size > 1
            if (!hasOther) continue
            for (row in packageRows) {
                if (row.state != QueueState.CANCELED.name && row.state != QueueState.SKIPPED.name) continue
                val superseded = packageRows.any { other ->
                    other.id != row.id && (
                        other.state in ACTIVE_OR_READY ||
                            other.state == QueueState.INSTALLED.name ||
                            other.state == QueueState.OFFER_NEXT.name ||
                            other.updatedAt > row.updatedAt
                        )
                }
                if (superseded) {
                    stale[row.id] = row
                }
            }
        }
        return stale.values.toList()
    }
}
