package dev.wystore.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundHealthPolicyTest {

    @Test
    fun workProfileWithoutBatteryExemptionNeedsAttention() {
        val status = BackgroundHealthPolicy.evaluate(
            isManagedProfile = true,
            batteryOptimizationsIgnored = false,
            standbyBucket = 10
        )

        assertTrue(status.workProfileRestricted)
        assertFalse(status.standbyRestricted)
        assertTrue(status.needsAttention)
    }

    @Test
    fun batteryExemptionClearsWorkProfileAndStandbyWarnings() {
        val status = BackgroundHealthPolicy.evaluate(
            isManagedProfile = true,
            batteryOptimizationsIgnored = true,
            standbyBucket = BackgroundHealthPolicy.STANDBY_BUCKET_RESTRICTED
        )

        assertFalse(status.workProfileRestricted)
        assertFalse(status.standbyRestricted)
        assertFalse(status.needsAttention)
    }

    @Test
    fun rareAndRestrictedStandbyBucketsNeedAttentionWhenOptimized() {
        val rare = BackgroundHealthPolicy.evaluate(
            isManagedProfile = false,
            batteryOptimizationsIgnored = false,
            standbyBucket = BackgroundHealthPolicy.STANDBY_BUCKET_RARE
        )
        assertEquals(
            BackgroundHealthStatus(
                workProfileRestricted = false,
                standbyRestricted = true,
                needsAttention = true
            ),
            rare
        )

        val restricted = BackgroundHealthPolicy.evaluate(
            isManagedProfile = false,
            batteryOptimizationsIgnored = false,
            standbyBucket = BackgroundHealthPolicy.STANDBY_BUCKET_RESTRICTED
        )
        assertEquals(
            BackgroundHealthStatus(
                workProfileRestricted = false,
                standbyRestricted = true,
                needsAttention = true
            ),
            restricted
        )
    }

    @Test
    fun activeWorkingSetFrequentAndNullBucketsAreNotStandbyRestricted() {
        for (bucket in listOf(10, 20, 30, null)) {
            val status = BackgroundHealthPolicy.evaluate(
                isManagedProfile = false,
                batteryOptimizationsIgnored = false,
                standbyBucket = bucket
            )
            assertFalse("bucket=$bucket", status.workProfileRestricted)
            assertFalse("bucket=$bucket", status.standbyRestricted)
            assertFalse("bucket=$bucket", status.needsAttention)
        }
    }

    @Test
    fun workProfileAndRestrictedStandbyFlagBoth() {
        val status = BackgroundHealthPolicy.evaluate(
            isManagedProfile = true,
            batteryOptimizationsIgnored = false,
            standbyBucket = BackgroundHealthPolicy.STANDBY_BUCKET_RESTRICTED
        )

        assertTrue(status.workProfileRestricted)
        assertTrue(status.standbyRestricted)
        assertTrue(status.needsAttention)
    }
}
