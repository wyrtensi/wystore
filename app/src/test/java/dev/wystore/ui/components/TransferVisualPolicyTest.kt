package dev.wystore.ui.components

import dev.wystore.updates.QueuePauseReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferVisualPolicyTest {

    @Test
    fun distinguishesActiveVerifyingAndPausedModes() {
        assertEquals(
            TransferVisualMode.ACTIVE_DOWNLOAD,
            TransferVisualPolicy.modeFor(StatusCode.DOWNLOADING)
        )
        assertEquals(
            TransferVisualMode.VERIFYING,
            TransferVisualPolicy.modeFor(StatusCode.VERIFYING)
        )
        assertEquals(
            TransferVisualMode.PAUSED_USER,
            TransferVisualPolicy.modeFor(StatusCode.PAUSED, QueuePauseReason.USER)
        )
        assertEquals(
            TransferVisualMode.PAUSED_USER,
            TransferVisualPolicy.modeFor(StatusCode.PAUSED, null)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            TransferVisualPolicy.modeFor(StatusCode.PAUSED, QueuePauseReason.WAITING_WIFI)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            TransferVisualPolicy.modeFor(StatusCode.PAUSED, QueuePauseReason.WAITING_NETWORK)
        )
        assertEquals(
            TransferVisualMode.PAUSED_NETWORK,
            TransferVisualPolicy.modeFor(StatusCode.PAUSED, QueuePauseReason.METERED_NETWORK)
        )
    }

    @Test
    fun activeStatesPulseWhilePausedStatesStayCalm() {
        assertTrue(TransferVisualPolicy.shouldPulse(TransferVisualMode.ACTIVE_DOWNLOAD))
        assertTrue(TransferVisualPolicy.shouldPulse(TransferVisualMode.VERIFYING))
        assertFalse(TransferVisualPolicy.shouldPulse(TransferVisualMode.PAUSED_USER))
        assertFalse(TransferVisualPolicy.shouldPulse(TransferVisualMode.PAUSED_NETWORK))

        assertTrue(TransferVisualPolicy.isPaused(TransferVisualMode.PAUSED_USER))
        assertTrue(TransferVisualPolicy.isPaused(TransferVisualMode.PAUSED_NETWORK))
        assertFalse(TransferVisualPolicy.isPaused(TransferVisualMode.ACTIVE_DOWNLOAD))
    }

    @Test
    fun progressBarShowsForDownloadingVerifyingAndPausedWithProgress() {
        assertTrue(TransferVisualPolicy.showsBar(StatusCode.DOWNLOADING, null, null))
        assertTrue(TransferVisualPolicy.showsBar(StatusCode.VERIFYING, null, null))
        assertTrue(TransferVisualPolicy.showsBar(StatusCode.PAUSED, 0.42f, null))
        assertFalse(TransferVisualPolicy.showsBar(StatusCode.PAUSED, null, null))
        assertFalse(TransferVisualPolicy.showsBar(StatusCode.INSTALLED, null, null))
    }

    @Test
    fun statusDotAndPulseDistinguishLiveWorkFromCalmStates() {
        assertTrue(TransferVisualPolicy.isPulsingStatus(StatusCode.DOWNLOADING))
        assertTrue(TransferVisualPolicy.isPulsingStatus(StatusCode.VERIFYING))
        assertTrue(TransferVisualPolicy.isPulsingStatus(StatusCode.INSTALLING))
        assertFalse(TransferVisualPolicy.isPulsingStatus(StatusCode.PAUSED))
        assertFalse(TransferVisualPolicy.isPulsingStatus(StatusCode.READY_TO_INSTALL))

        assertTrue(TransferVisualPolicy.showsStatusDot(StatusCode.PAUSED))
        assertTrue(TransferVisualPolicy.showsStatusDot(StatusCode.READY_TO_INSTALL))
        assertFalse(TransferVisualPolicy.showsStatusDot(StatusCode.INSTALLED))
    }
}
