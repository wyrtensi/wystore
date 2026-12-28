package dev.wystore.updates

import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallSessionParamsPolicyTest {

    @Test
    fun android9Through11SetsInstallReasonOnly() {
        for (sdkInt in listOf(Build.VERSION_CODES.P, Build.VERSION_CODES.Q, Build.VERSION_CODES.R)) {
            val spec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = true,
                requiresUpdateOwnership = true
            )
            assertEquals("com.example.app", spec.packageName)
            assertEquals(PackageManager.INSTALL_REASON_USER, spec.installReason)
            assertNull(spec.packageSource)
            assertNull(spec.requireUserAction)
            assertFalse(spec.requestUpdateOwnership)
            assertFalse(spec.requestsSilence)
        }
    }

    @Test
    fun android12SetsRequireUserActionWithoutPackageSourceOrUpdateOwnership() {
        for (sdkInt in listOf(Build.VERSION_CODES.S, Build.VERSION_CODES.S_V2)) {
            val defaultSpec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = false,
                requiresUpdateOwnership = false
            )
            assertEquals(PackageManager.INSTALL_REASON_USER, defaultSpec.installReason)
            assertNull(defaultSpec.packageSource)
            assertNull(defaultSpec.requireUserAction)
            assertFalse(defaultSpec.requestUpdateOwnership)
            assertFalse(defaultSpec.requestsSilence)

            val silentSpec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = true,
                requiresUpdateOwnership = false
            )
            assertEquals(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED, silentSpec.requireUserAction)
            assertTrue(silentSpec.requestsSilence)
            assertNull(silentSpec.packageSource)
            assertFalse(silentSpec.requestUpdateOwnership)

            val ownershipSpec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = true,
                requiresUpdateOwnership = true
            )
            assertEquals(PackageInstaller.SessionParams.USER_ACTION_REQUIRED, ownershipSpec.requireUserAction)
            assertFalse(ownershipSpec.requestsSilence)
            assertNull(ownershipSpec.packageSource)
            assertFalse(ownershipSpec.requestUpdateOwnership)
        }
    }

    @Test
    fun android13AddsPackageSourceStoreWithoutUpdateOwnership() {
        val spec = InstallSessionParamsPolicy.build(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            packageName = "com.example.app",
            silent = true,
            requiresUpdateOwnership = false
        )
        assertEquals(PackageManager.INSTALL_REASON_USER, spec.installReason)
        assertEquals(PackageInstaller.PACKAGE_SOURCE_STORE, spec.packageSource)
        assertEquals(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED, spec.requireUserAction)
        assertTrue(spec.requestsSilence)
        assertFalse(spec.requestUpdateOwnership)
    }

    @Test
    fun android14AndNewerEnablesPackageSourceStoreAndUpdateOwnership() {
        for (sdkInt in listOf(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, 35, 36)) {
            val silentSpec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = true,
                requiresUpdateOwnership = false
            )
            assertEquals(PackageManager.INSTALL_REASON_USER, silentSpec.installReason)
            assertEquals(PackageInstaller.PACKAGE_SOURCE_STORE, silentSpec.packageSource)
            assertEquals(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED, silentSpec.requireUserAction)
            assertTrue(silentSpec.requestsSilence)
            assertTrue(silentSpec.requestUpdateOwnership)

            val ownershipSpec = InstallSessionParamsPolicy.build(
                sdkInt = sdkInt,
                packageName = "com.example.app",
                silent = false,
                requiresUpdateOwnership = true
            )
            assertEquals(PackageManager.INSTALL_REASON_USER, ownershipSpec.installReason)
            assertEquals(PackageInstaller.PACKAGE_SOURCE_STORE, ownershipSpec.packageSource)
            assertEquals(PackageInstaller.SessionParams.USER_ACTION_REQUIRED, ownershipSpec.requireUserAction)
            assertFalse(ownershipSpec.requestsSilence)
            assertTrue(ownershipSpec.requestUpdateOwnership)
        }
    }
}
