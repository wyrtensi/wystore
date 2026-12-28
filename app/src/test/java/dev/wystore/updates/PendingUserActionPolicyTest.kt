package dev.wystore.updates

import android.app.ActivityManager.RunningAppProcessInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingUserActionPolicyTest {

    @Test
    fun focusedForegroundAppCanRaiseTheDialog() {
        assertTrue(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_FOREGROUND))
    }

    @Test
    fun visibleMultiWindowAppCanRaiseTheDialog() {
        // In split-screen / multi-window mode, an unfocused but visible window reports
        // IMPORTANCE_VISIBLE (200) and Android permits it to launch the confirmation dialog.
        assertTrue(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_VISIBLE))
    }

    @Test
    fun foregroundServiceCannotRaiseTheDialog() {
        // IMPORTANCE_FOREGROUND_SERVICE (125) sits numerically between IMPORTANCE_FOREGROUND (100)
        // and IMPORTANCE_VISIBLE (200). The download worker runs as a foreground service, and since
        // Android 12 that is not enough to start an activity; trying anyway loses the install.
        assertFalse(
            PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE)
        )
    }

    @Test
    fun sleepingBackgroundOrCachedProcessCannotRaiseTheDialog() {
        assertFalse(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING))
        assertFalse(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE))
        assertFalse(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_SERVICE))
        assertFalse(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_CACHED))
        assertFalse(PendingUserActionPolicy.canConfirmNow(RunningAppProcessInfo.IMPORTANCE_GONE))
    }
}
