package dev.wystore.background

import android.app.ActivityManager.RunningAppProcessInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadWorkPolicyTest {

    @Test
    fun workNameIsUniquePerQueueId() {
        val name1 = TransferDispatcher.downloadWorkName("queue-1")
        val name2 = TransferDispatcher.downloadWorkName("queue-2")

        assertEquals("wystore:download:queue-1", name1)
        assertEquals("wystore:download:queue-2", name2)
        assertNotEquals(name1, name2)
    }

    @Test
    fun selectsTransferMechanismBasedOnSdkLevel() {
        // API 26-33 selects WorkManager foreground
        assertEquals(
            TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
            TransferDispatcher.determineMechanism(sdkInt = 26, uidtSchedulingAllowed = true)
        )
        assertEquals(
            TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
            TransferDispatcher.determineMechanism(sdkInt = 33, uidtSchedulingAllowed = true)
        )

        // API 34+ selects User Initiated Data Transfer (UIDT)
        assertEquals(
            TransferDispatcher.TransferMechanism.USER_INITIATED_JOB,
            TransferDispatcher.determineMechanism(sdkInt = 34, uidtSchedulingAllowed = true)
        )
        assertEquals(
            TransferDispatcher.TransferMechanism.USER_INITIATED_JOB,
            TransferDispatcher.determineMechanism(sdkInt = 36, uidtSchedulingAllowed = true)
        )

        // Refused UIDT scheduling on API 34+ falls back to WorkManager foreground
        assertEquals(
            TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
            TransferDispatcher.determineMechanism(sdkInt = 34, uidtSchedulingAllowed = false)
        )
    }

    @Test
    fun unattendedTransfersNeverUseUserInitiatedJobs() {
        listOf(28, 31, 33, 34, 35, 36).forEach { sdkInt ->
            assertEquals(
                "Unattended transfer on API $sdkInt must stay on WorkManager",
                TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
                TransferDispatcher.determineMechanism(
                    sdkInt = sdkInt,
                    uidtSchedulingAllowed = true,
                    userInitiated = false
                )
            )
        }
    }

    @Test
    fun uidtSchedulingRequiresVisibleWindowOrBatteryExemption() {
        assertTrue(
            TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND,
                isIgnoringBatteryOptimizations = false
            )
        )
        assertTrue(
            "Split-screen visible window (IMPORTANCE_VISIBLE) may schedule UIDT",
            TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_VISIBLE,
                isIgnoringBatteryOptimizations = false
            )
        )

        // Background states, including an active FGS (125) sitting between FOREGROUND (100)
        // and VISIBLE (200), must fall back to WorkManager unless battery optimizations are ignored.
        val nonVisibleStates = listOf(
            0,
            -1,
            RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE,
            RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE,
            RunningAppProcessInfo.IMPORTANCE_SERVICE,
            RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING,
            RunningAppProcessInfo.IMPORTANCE_CACHED,
            RunningAppProcessInfo.IMPORTANCE_GONE
        )
        nonVisibleStates.forEach { importance ->
            assertFalse(
                "importance=$importance without battery exemption must not schedule UIDT",
                TransferDispatcher.canScheduleUserInitiatedJob(
                    importance = importance,
                    isIgnoringBatteryOptimizations = false
                )
            )
            assertTrue(
                "importance=$importance with battery exemption may schedule UIDT",
                TransferDispatcher.canScheduleUserInitiatedJob(
                    importance = importance,
                    isIgnoringBatteryOptimizations = true
                )
            )
        }
    }

    @Test
    fun api34PlusBackgroundBatchFallsBackToWorkManagerUnlessBatteryExempt() {
        listOf(34, 35, 36).forEach { sdkInt ->
            val fgAllowed = TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND,
                isIgnoringBatteryOptimizations = false
            )
            assertEquals(
                TransferDispatcher.TransferMechanism.USER_INITIATED_JOB,
                TransferDispatcher.determineMechanism(sdkInt = sdkInt, uidtSchedulingAllowed = fgAllowed)
            )

            val fgsBgAllowed = TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE,
                isIgnoringBatteryOptimizations = false
            )
            assertEquals(
                TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
                TransferDispatcher.determineMechanism(sdkInt = sdkInt, uidtSchedulingAllowed = fgsBgAllowed)
            )

            val cachedBgAllowed = TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_CACHED,
                isIgnoringBatteryOptimizations = false
            )
            assertEquals(
                TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
                TransferDispatcher.determineMechanism(sdkInt = sdkInt, uidtSchedulingAllowed = cachedBgAllowed)
            )

            val exemptBgAllowed = TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_CACHED,
                isIgnoringBatteryOptimizations = true
            )
            assertEquals(
                TransferDispatcher.TransferMechanism.USER_INITIATED_JOB,
                TransferDispatcher.determineMechanism(sdkInt = sdkInt, uidtSchedulingAllowed = exemptBgAllowed)
            )
        }

        // API 33 and below always stay on WorkManager even in foreground with battery exemption.
        listOf(28, 30, 31, 33).forEach { sdkInt ->
            val allowed = TransferDispatcher.canScheduleUserInitiatedJob(
                importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND,
                isIgnoringBatteryOptimizations = true
            )
            assertEquals(
                TransferDispatcher.TransferMechanism.WORK_MANAGER_FOREGROUND,
                TransferDispatcher.determineMechanism(sdkInt = sdkInt, uidtSchedulingAllowed = allowed)
            )
        }
    }

    @Test
    fun workInputDataCarriesAllowForegroundFlag() {
        val userInitiated = TransferDispatcher.buildWorkInputData("q-1", allowForeground = true)
        assertEquals("q-1", userInitiated.getString(UpdateDownloadWorker.KEY_QUEUE_ID))
        assertTrue(userInitiated.getBoolean(UpdateDownloadWorker.KEY_ALLOW_FOREGROUND, false))

        val unattended = TransferDispatcher.buildWorkInputData("q-2", allowForeground = false)
        assertEquals("q-2", unattended.getString(UpdateDownloadWorker.KEY_QUEUE_ID))
        assertFalse(unattended.getBoolean(UpdateDownloadWorker.KEY_ALLOW_FOREGROUND, true))
    }

    @Test
    fun workerForegroundPromotionBelowApi31FollowsAllowForegroundFlag() {
        listOf(28, 29, 30).forEach { sdkInt ->
            assertTrue(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = false,
                    isIgnoringBatteryOptimizations = false
                )
            )
            assertTrue(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = true,
                    isIgnoringBatteryOptimizations = false
                )
            )
            assertFalse(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = false,
                    isAppForeground = true,
                    isIgnoringBatteryOptimizations = true
                )
            )
        }
    }

    @Test
    fun workerForegroundPromotionOnApi31PlusRequiresAllowFlagAndForegroundOrExemption() {
        listOf(31, 33, 34, 35, 36).forEach { sdkInt ->
            // User-initiated in foreground -> promote
            assertTrue(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = true,
                    isIgnoringBatteryOptimizations = false
                )
            )
            // User-initiated in background with battery exemption -> promote
            assertTrue(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = false,
                    isIgnoringBatteryOptimizations = true
                )
            )
            // User-initiated in foreground with battery exemption -> promote
            assertTrue(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = true,
                    isIgnoringBatteryOptimizations = true
                )
            )
            // Background retry or background continuation without exemption -> skip setForeground
            assertFalse(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = true,
                    isAppForeground = false,
                    isIgnoringBatteryOptimizations = false
                )
            )
            // Unattended background download -> never promote even if foreground or battery-exempt
            assertFalse(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = false,
                    isAppForeground = true,
                    isIgnoringBatteryOptimizations = true
                )
            )
            assertFalse(
                UpdateDownloadWorker.shouldPromoteToForeground(
                    sdkInt = sdkInt,
                    allowForegroundFlag = false,
                    isAppForeground = false,
                    isIgnoringBatteryOptimizations = true
                )
            )
        }
    }
}
