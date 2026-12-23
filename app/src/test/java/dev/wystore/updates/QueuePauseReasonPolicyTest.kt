package dev.wystore.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePauseReasonPolicyTest {

    @Test
    fun roundTripsEveryPauseReason() {
        for (reason in QueuePauseReason.entries) {
            val encoded = QueuePauseReasonPolicy.encode(reason)
            assertEquals(reason, QueuePauseReasonPolicy.decode(encoded))
        }
    }

    @Test
    fun nullBlankOrLegacyDetailDefaultsToUserPause() {
        assertEquals(QueuePauseReason.USER, QueuePauseReasonPolicy.decode(null))
        assertEquals(QueuePauseReason.USER, QueuePauseReasonPolicy.decode(""))
        assertEquals(QueuePauseReason.USER, QueuePauseReasonPolicy.decode("   "))
        assertEquals(QueuePauseReason.USER, QueuePauseReasonPolicy.decode("some legacy detail"))
        assertEquals(QueuePauseReason.USER, QueuePauseReasonPolicy.decode("PAUSE_REASON:UNKNOWN_VALUE"))
    }

    @Test
    fun userPauseNeverAutoResumes() {
        assertFalse(QueuePauseReasonPolicy.isAutoResumable(QueuePauseReason.USER))
        assertFalse(
            QueuePauseReasonPolicy.canAutoResume(
                reason = QueuePauseReason.USER,
                networkAvailable = true,
                networkMetered = false,
                allowMobileData = true
            )
        )
    }

    @Test
    fun waitingNetworkResumesOnAnyAvailableNetwork() {
        assertTrue(QueuePauseReasonPolicy.isAutoResumable(QueuePauseReason.WAITING_NETWORK))
        assertFalse(
            QueuePauseReasonPolicy.canAutoResume(
                reason = QueuePauseReason.WAITING_NETWORK,
                networkAvailable = false,
                networkMetered = false,
                allowMobileData = true
            )
        )
        assertTrue(
            QueuePauseReasonPolicy.canAutoResume(
                reason = QueuePauseReason.WAITING_NETWORK,
                networkAvailable = true,
                networkMetered = true,
                allowMobileData = false
            )
        )
    }

    @Test
    fun waitingWifiAndMeteredResumeOnlyOnUnmeteredOrAllowedMobile() {
        for (reason in listOf(QueuePauseReason.WAITING_WIFI, QueuePauseReason.METERED_NETWORK)) {
            assertTrue(QueuePauseReasonPolicy.isAutoResumable(reason))
            assertFalse(
                QueuePauseReasonPolicy.canAutoResume(
                    reason = reason,
                    networkAvailable = false,
                    networkMetered = false,
                    allowMobileData = true
                )
            )
            assertFalse(
                QueuePauseReasonPolicy.canAutoResume(
                    reason = reason,
                    networkAvailable = true,
                    networkMetered = true,
                    allowMobileData = false
                )
            )
            assertTrue(
                QueuePauseReasonPolicy.canAutoResume(
                    reason = reason,
                    networkAvailable = true,
                    networkMetered = false,
                    allowMobileData = false
                )
            )
            assertTrue(
                QueuePauseReasonPolicy.canAutoResume(
                    reason = reason,
                    networkAvailable = true,
                    networkMetered = true,
                    allowMobileData = true
                )
            )
        }
    }
}
