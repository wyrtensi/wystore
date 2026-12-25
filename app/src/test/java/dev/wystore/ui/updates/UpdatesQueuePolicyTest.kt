package dev.wystore.ui.updates

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.updates.model.QueueErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesQueuePolicyTest {

    private fun item(
        id: String,
        packageName: String = "com.contextlogic.wish",
        status: InstallQueueStatus,
        source: ManagedSource = ManagedSource.WY_STORE,
        updatedAt: Long = 0L,
        errorCode: QueueErrorCode? = null,
        awaitingConfirmation: Boolean = false
    ) = InstallQueueItem(
        id = id,
        packageName = packageName,
        label = packageName,
        status = status,
        source = source,
        updatedAt = updatedAt,
        errorCode = errorCode,
        awaitingConfirmation = awaitingConfirmation
    )

    private fun pending(
        packageName: String = "com.contextlogic.wish",
        source: ManagedSource = ManagedSource.WY_STORE
    ) = PendingUpdate(
        packageName = packageName,
        label = "Wish",
        versionName = "26.1.0",
        versionCode = 260100L,
        filePaths = listOf("/tmp/wish.apk"),
        signingDigests = setOf("abc"),
        source = source
    )

    @Test
    fun canceledRowsAreExcludedFromActionableQueueAndHeroWaitingCount() {
        val queue = listOf(
            item("wish-canceled", status = InstallQueueStatus.CANCELED, updatedAt = 200L),
            item("app-active", packageName = "org.example.active", status = InstallQueueStatus.DOWNLOADING, updatedAt = 100L)
        )

        val actionable = UpdatesQueuePolicy.actionableQueue(queue)
        assertEquals(listOf("app-active"), actionable.map { it.id })

        val onlyCanceled = UpdatesQueuePolicy.actionableQueue(
            listOf(item("wish-canceled", status = InstallQueueStatus.CANCELED, updatedAt = 200L))
        )
        assertTrue(onlyCanceled.isEmpty())
        assertEquals(
            UpdatesHeroPolicy.Headline.UP_TO_DATE,
            UpdatesHeroPolicy.headline(tracked = 5, ready = 0, waiting = onlyCanceled.size, problems = 0, checking = false)
        )
        assertTrue(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 5, pending = 0, waiting = onlyCanceled.size, checking = false))
    }

    @Test
    fun wishLiveRegression_canceledWyStoreAndOlderFailedRuStoreLeaveZeroPhantoms() {
        val queue = listOf(
            item(
                id = "wish-wy-canceled",
                packageName = "com.contextlogic.wish",
                status = InstallQueueStatus.CANCELED,
                source = ManagedSource.WY_STORE,
                updatedAt = 2_000L
            ),
            item(
                id = "wish-ru-failed",
                packageName = "com.contextlogic.wish",
                status = InstallQueueStatus.FAILED,
                source = ManagedSource.RUSTORE,
                errorCode = QueueErrorCode.SOURCE_CHANGED,
                updatedAt = 1_000L
            )
        )

        assertTrue(UpdatesQueuePolicy.actionableQueue(queue).isEmpty())
        assertTrue(UpdatesQueuePolicy.tvActiveQueue(queue).isEmpty())
    }

    @Test
    fun activePausedReadyOrPendingRowFromAnotherSourceSuppressesOlderFailedRow() {
        val activeCase = listOf(
            item("ru-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L),
            item("wy-dl", status = InstallQueueStatus.DOWNLOADING, source = ManagedSource.WY_STORE, updatedAt = 2_000L)
        )
        assertEquals(listOf("wy-dl"), UpdatesQueuePolicy.actionableQueue(activeCase).map { it.id })

        val pausedCase = listOf(
            item("ru-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L),
            item("wy-pause", status = InstallQueueStatus.PAUSED, source = ManagedSource.WY_STORE, updatedAt = 2_000L)
        )
        assertEquals(listOf("wy-pause"), UpdatesQueuePolicy.actionableQueue(pausedCase).map { it.id })

        val readyCase = listOf(
            item("ru-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L),
            item("wy-ready", status = InstallQueueStatus.READY, source = ManagedSource.WY_STORE, updatedAt = 2_000L)
        )
        assertTrue(UpdatesQueuePolicy.actionableQueue(readyCase).isEmpty())
        assertEquals(listOf("wy-ready"), UpdatesQueuePolicy.tvActiveQueue(readyCase).map { it.id })

        val pendingCase = listOf(
            item("ru-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L)
        )
        assertTrue(UpdatesQueuePolicy.actionableQueue(pendingCase, listOf(pending())).isEmpty())
    }

    @Test
    fun newerCompletedInstallSuppressesOlderFailedRowWhileOlderInstallDoesNot() {
        val supersededByInstall = listOf(
            item("ru-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L),
            item("wy-done", status = InstallQueueStatus.COMPLETE, source = ManagedSource.WY_STORE, updatedAt = 2_000L)
        )
        assertTrue(UpdatesQueuePolicy.actionableQueue(supersededByInstall).isEmpty())

        val freshFailureAfterEarlierInstall = listOf(
            item("wy-old-done", status = InstallQueueStatus.COMPLETE, source = ManagedSource.WY_STORE, updatedAt = 1_000L),
            item("wy-new-fail", status = InstallQueueStatus.FAILED, source = ManagedSource.WY_STORE, updatedAt = 2_000L)
        )
        assertEquals(listOf("wy-new-fail"), UpdatesQueuePolicy.actionableQueue(freshFailureAfterEarlierInstall).map { it.id })
    }

    @Test
    fun duplicateFailedRowsForSamePackageKeepOnlyNewest() {
        val queue = listOf(
            item("ru-fail-old", status = InstallQueueStatus.FAILED, source = ManagedSource.RUSTORE, updatedAt = 1_000L),
            item("wy-fail-new", status = InstallQueueStatus.FAILED, source = ManagedSource.WY_STORE, updatedAt = 3_000L),
            item("fd-fail-mid", status = InstallQueueStatus.FAILED, source = ManagedSource.FDROID, updatedAt = 2_000L)
        )
        assertEquals(listOf("wy-fail-new"), UpdatesQueuePolicy.actionableQueue(queue).map { it.id })
        assertEquals(listOf("wy-fail-new"), UpdatesQueuePolicy.tvActiveQueue(queue).map { it.id })
    }

    @Test
    fun awaitingConfirmationAndOwnershipUnconfirmedRemainVisible() {
        val queue = listOf(
            item("awaiting", packageName = "pkg.a", status = InstallQueueStatus.INSTALLING, awaitingConfirmation = true),
            item("installing-silent", packageName = "pkg.b", status = InstallQueueStatus.INSTALLING, awaitingConfirmation = false),
            item(
                "ownership",
                packageName = "pkg.c",
                status = InstallQueueStatus.COMPLETE,
                errorCode = QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED
            ),
            item("done", packageName = "pkg.d", status = InstallQueueStatus.COMPLETE)
        )

        assertEquals(listOf("awaiting", "ownership"), UpdatesQueuePolicy.actionableQueue(queue).map { it.id })
    }
}
