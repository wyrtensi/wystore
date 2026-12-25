package dev.wystore.updates

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootReceiverPolicyTest {

    @Test
    fun handlesBootPackageReplacedAndUserUnlocked() {
        assertTrue(BootReceiverPolicy.shouldHandle(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiverPolicy.shouldHandle(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertTrue(BootReceiverPolicy.shouldHandle(Intent.ACTION_USER_UNLOCKED))
    }

    @Test
    fun ignoresUnknownOrNullActions() {
        assertFalse(BootReceiverPolicy.shouldHandle(null))
        assertFalse(BootReceiverPolicy.shouldHandle(""))
        assertFalse(BootReceiverPolicy.shouldHandle(Intent.ACTION_LOCALE_CHANGED))
        assertFalse(BootReceiverPolicy.shouldHandle("dev.wystore.UNKNOWN"))
    }

    @Test
    fun reconcilesStaleInstallingOnlyOnBootAndPackageReplace() {
        assertTrue(BootReceiverPolicy.shouldReconcileStaleInstalling(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiverPolicy.shouldReconcileStaleInstalling(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(BootReceiverPolicy.shouldReconcileStaleInstalling(Intent.ACTION_USER_UNLOCKED))
        assertFalse(BootReceiverPolicy.shouldReconcileStaleInstalling(null))
        assertFalse(BootReceiverPolicy.shouldReconcileStaleInstalling(Intent.ACTION_LOCALE_CHANGED))
    }
}
