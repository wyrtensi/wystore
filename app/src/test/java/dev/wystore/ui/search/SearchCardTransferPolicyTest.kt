package dev.wystore.ui.search

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.ui.components.TransferVisualMode
import dev.wystore.updates.QueuePauseReason
import dev.wystore.updates.QueuePauseReasonPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchCardTransferPolicyTest {

    private fun item(
        status: InstallQueueStatus,
        pauseReason: QueuePauseReason? = null,
        detail: String? = null,
        awaitingConfirmation: Boolean = false
    ) = InstallQueueItem(
        id = "row-1",
        packageName = "org.example.app",
        label = "Example",
        status = status,
        detail = detail,
        awaitingConfirmation = awaitingConfirmation,
        pauseReason = pauseReason
    )

    private fun pending() = PendingUpdate(
        packageName = "org.example.app",
        label = "Example",
        versionName = "2.0.0",
        versionCode = 200L,
        filePaths = listOf("/tmp/app.apk"),
        signingDigests = setOf("abc123"),
        source = ManagedSource.RUSTORE
    )

    @Test
    fun resolvesExplicitAndDecodedPauseReasons() {
        assertEquals(
            QueuePauseReason.WAITING_WIFI,
            SearchCardTransferPolicy.resolvePauseReason(
                item(InstallQueueStatus.PAUSED, pauseReason = QueuePauseReason.WAITING_WIFI)
            )
        )
        assertEquals(
            QueuePauseReason.METERED_NETWORK,
            SearchCardTransferPolicy.resolvePauseReason(
                item(
                    InstallQueueStatus.PAUSED,
                    detail = QueuePauseReasonPolicy.encode(QueuePauseReason.METERED_NETWORK)
                )
            )
        )
        assertEquals(
            QueuePauseReason.WAITING_NETWORK,
            SearchCardTransferPolicy.resolvePauseReason(
                item(
                    InstallQueueStatus.PAUSED,
                    detail = QueuePauseReasonPolicy.encode(QueuePauseReason.WAITING_NETWORK)
                )
            )
        )
        assertEquals(
            QueuePauseReason.USER,
            SearchCardTransferPolicy.resolvePauseReason(
                item(InstallQueueStatus.PAUSED, pauseReason = null, detail = null)
            )
        )
    }

    @Test
    fun pendingUpdateSupersedesPausedState() {
        val paused = item(InstallQueueStatus.PAUSED, pauseReason = QueuePauseReason.USER)
        assertTrue(SearchCardTransferPolicy.isPaused(paused, pendingUpdate = null))
        assertFalse(SearchCardTransferPolicy.isPaused(paused, pendingUpdate = pending()))
        assertTrue(SearchCardTransferPolicy.showsResumeAction(InstallQueueStatus.PAUSED, pendingUpdate = null))
        assertFalse(SearchCardTransferPolicy.showsResumeAction(InstallQueueStatus.PAUSED, pendingUpdate = pending()))
    }

    @Test
    fun mapsVisualModesAndProgressBarVisibilityForAllTransferStates() {
        assertEquals(
            TransferVisualMode.ACTIVE_DOWNLOAD,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.DOWNLOADING, null)
        )
        assertEquals(
            TransferVisualMode.VERIFYING,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.VERIFYING, null)
        )
        assertEquals(
            TransferVisualMode.PAUSED_USER,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.PAUSED, QueuePauseReason.USER)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.PAUSED, QueuePauseReason.WAITING_WIFI)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.PAUSED, QueuePauseReason.WAITING_NETWORK)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            SearchCardTransferPolicy.visualMode(InstallQueueStatus.PAUSED, QueuePauseReason.METERED_NETWORK)
        )

        assertTrue(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.DOWNLOADING, hasKnownTotal = false))
        assertTrue(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.VERIFYING, hasKnownTotal = false))
        assertTrue(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.RESOLVING, hasKnownTotal = false))
        assertTrue(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.PAUSED, hasKnownTotal = true))
        assertFalse(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.PAUSED, hasKnownTotal = false))
        assertFalse(SearchCardTransferPolicy.showsProgressBar(InstallQueueStatus.QUEUED, hasKnownTotal = false))
    }

    @Test
    fun exposesCorrectInlineActionsAndPulseBehavior() {
        assertTrue(SearchCardTransferPolicy.showsPauseAction(InstallQueueStatus.DOWNLOADING))
        assertFalse(SearchCardTransferPolicy.showsPauseAction(InstallQueueStatus.QUEUED))
        assertFalse(SearchCardTransferPolicy.showsPauseAction(InstallQueueStatus.PAUSED))

        assertTrue(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.DOWNLOADING, awaitingConfirmation = false))
        assertTrue(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.PAUSED, awaitingConfirmation = false))
        assertTrue(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.QUEUED, awaitingConfirmation = false))
        assertTrue(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.RESOLVING, awaitingConfirmation = false))
        assertFalse(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.VERIFYING, awaitingConfirmation = false))
        assertFalse(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.INSTALLING, awaitingConfirmation = false))
        assertTrue(SearchCardTransferPolicy.showsCancelAction(InstallQueueStatus.INSTALLING, awaitingConfirmation = true))

        assertTrue(SearchCardTransferPolicy.isPulsing(InstallQueueStatus.DOWNLOADING))
        assertTrue(SearchCardTransferPolicy.isPulsing(InstallQueueStatus.VERIFYING))
        assertTrue(SearchCardTransferPolicy.isPulsing(InstallQueueStatus.RESOLVING))
        assertFalse(SearchCardTransferPolicy.isPulsing(InstallQueueStatus.QUEUED))
        assertFalse(SearchCardTransferPolicy.isPulsing(InstallQueueStatus.PAUSED))
    }
}
