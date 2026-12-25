package dev.wystore.updates

import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertEquals
import org.junit.Test

class StaleStoppedRowsPolicyTest {

    private fun entity(
        id: String,
        packageName: String = "com.contextlogic.wish",
        source: String = "RUSTORE",
        state: QueueState,
        updatedAt: Long = 1L
    ) = UpdateQueueEntity(
        id = id,
        packageName = packageName,
        label = packageName,
        versionName = "1.0",
        versionCode = 1L,
        source = source,
        state = state.name,
        updatedAt = updatedAt
    )

    @Test
    fun stoppedForPackageSelectsFailedCanceledAndSkippedAcrossAllSourcesExceptKeepId() {
        val rows = listOf(
            entity("ru-fail", source = "RUSTORE", state = QueueState.FAILED),
            entity("wy-cancel", source = "WY_STORE", state = QueueState.CANCELED),
            entity("fd-skip", source = "FDROID", state = QueueState.SKIPPED),
            entity("wy-active", source = "WY_STORE", state = QueueState.DOWNLOADING),
            entity("gh-ready", source = "GITHUB", state = QueueState.READY_TO_INSTALL),
            entity("wy-installed", source = "WY_STORE", state = QueueState.INSTALLED)
        )

        val stale = StaleStoppedRowsPolicy.stoppedForPackage(rows, keepId = "wy-active")
        assertEquals(setOf("ru-fail", "wy-cancel", "fd-skip"), stale.map { it.id }.toSet())

        val keepingCanceled = StaleStoppedRowsPolicy.stoppedForPackage(rows, keepId = "wy-cancel")
        assertEquals(setOf("ru-fail", "fd-skip"), keepingCanceled.map { it.id }.toSet())
    }

    @Test
    fun selectSupersededFailedSuppressesCrossSourceFailureWhenActiveReadyOrNewerOutcomeExists() {
        val rows = listOf(
            // Package A: active WY_STORE download supersedes older RUSTORE FAILED
            entity("a-ru-fail", packageName = "pkg.a", source = "RUSTORE", state = QueueState.FAILED, updatedAt = 100L),
            entity("a-wy-dl", packageName = "pkg.a", source = "WY_STORE", state = QueueState.DOWNLOADING, updatedAt = 200L),
            // Package B: newer WY_STORE CANCELED supersedes older RUSTORE FAILED (Wish scenario)
            entity("b-ru-fail", packageName = "pkg.b", source = "RUSTORE", state = QueueState.FAILED, updatedAt = 100L),
            entity("b-wy-cancel", packageName = "pkg.b", source = "WY_STORE", state = QueueState.CANCELED, updatedAt = 200L),
            // Package C: newer WY_STORE INSTALLED supersedes older RUSTORE FAILED
            entity("c-ru-fail", packageName = "pkg.c", source = "RUSTORE", state = QueueState.FAILED, updatedAt = 100L),
            entity("c-wy-done", packageName = "pkg.c", source = "WY_STORE", state = QueueState.INSTALLED, updatedAt = 200L),
            // Package D: standalone current failure must stay
            entity("d-ru-fail", packageName = "pkg.d", source = "RUSTORE", state = QueueState.FAILED, updatedAt = 300L),
            entity("d-ru-old-done", packageName = "pkg.d", source = "RUSTORE", state = QueueState.INSTALLED, updatedAt = 100L)
        )

        val superseded = StaleStoppedRowsPolicy.selectSupersededFailed(rows)
        assertEquals(setOf("a-ru-fail", "b-ru-fail", "c-ru-fail"), superseded.map { it.id }.toSet())
    }

    @Test
    fun selectStaleForRecoveryPrunesSupersededFailedAndSupersededCanceledRows() {
        val rows = listOf(
            entity("old-fail", packageName = "pkg.x", source = "RUSTORE", state = QueueState.FAILED, updatedAt = 100L),
            entity("old-cancel", packageName = "pkg.x", source = "WY_STORE", state = QueueState.CANCELED, updatedAt = 150L),
            entity("new-done", packageName = "pkg.x", source = "WY_STORE", state = QueueState.INSTALLED, updatedAt = 200L)
        )

        val stale = StaleStoppedRowsPolicy.selectStaleForRecovery(rows)
        assertEquals(setOf("old-fail", "old-cancel"), stale.map { it.id }.toSet())
    }
}
