package dev.wystore.updates

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentUpdatePolicyTest {

    private fun allows(
        enabled: Boolean = true,
        sdkInt: Int = 34,
        isUpdate: Boolean = true,
        installerOfRecord: String? = "dev.wystore",
        refusedOnThisFirmware: Boolean = false
    ) = SilentUpdatePolicy.allows(
        enabled = enabled,
        refusedOnThisFirmware = refusedOnThisFirmware,
        sdkInt = sdkInt,
        isUpdate = isUpdate,
        installerOfRecord = installerOfRecord,
        ownPackageName = "dev.wystore"
    )

    @Test
    fun updatingAnAppWeInstalledNeedsNoDialog() {
        assertTrue(allows())
    }

    @Test
    fun anExplicitReplacementAlwaysRequiresConfirmation() {
        assertFalse(SilentUpdatePolicy.allows(enabled = true, sdkInt = 33,
            isUpdate = true, installerOfRecord = "app.wystore", ownPackageName = "app.wystore",
            requiresUserConfirmation = true))
    }

    @Test
    fun theSettingTurnsItOff() {
        assertFalse(allows(enabled = false))
    }

    @Test
    fun aFirstInstallAlwaysAsks() {
        // Android offers no way around it, and it should not: nothing has been trusted yet.
        assertFalse(allows(isUpdate = false))
    }

    @Test
    fun anAppSomebodyElseInstalledIsNotOursToUpdateSilently() {
        assertFalse(allows(installerOfRecord = "com.android.vending"))
        assertFalse(allows(installerOfRecord = "ru.vk.store"))
    }

    @Test
    fun anAppWithNoInstallerOfRecordAsks() {
        // Sideloaded by hand or pushed over adb: nobody was given the job.
        assertFalse(allows(installerOfRecord = null))
    }

    @Test
    fun theApiIsNotThereBeforeAndroid12() {
        assertFalse(SilentUpdatePolicy.supportsStandardSilentUpdates(sdkInt = 28))
        assertFalse(SilentUpdatePolicy.supportsStandardSilentUpdates(sdkInt = 30))
        assertTrue(SilentUpdatePolicy.supportsStandardSilentUpdates(sdkInt = 31))
        assertFalse(allows(sdkInt = 30))
        assertTrue(allows(sdkInt = 31))
    }

    @Test
    fun firmwareThatRefusedItIsNotAskedAgain() {
        // HyperOS on Android 16 aborts such a session instead of asking the user, so every update
        // ended in nothing and the row went quietly back to ready.
        assertFalse(allows(refusedOnThisFirmware = true))
    }

    @Test
    fun shizukuAndRootModesAllowSilentInstallAcrossApiLevelsAndInstallers() {
        for (mode in listOf(InstallMode.SILENT_SHIZUKU, InstallMode.SILENT_ROOT)) {
            assertTrue(
                SilentUpdatePolicy.allows(
                    enabled = true,
                    refusedOnThisFirmware = true,
                    sdkInt = 28,
                    isUpdate = false,
                    installerOfRecord = "com.android.vending",
                    ownPackageName = "app.wystore",
                    installMode = mode
                )
            )
            assertFalse(
                SilentUpdatePolicy.allows(
                    enabled = false,
                    sdkInt = 34,
                    isUpdate = true,
                    installerOfRecord = "app.wystore",
                    ownPackageName = "app.wystore",
                    installMode = mode
                )
            )
            assertFalse(
                SilentUpdatePolicy.allows(
                    enabled = true,
                    sdkInt = 34,
                    isUpdate = true,
                    installerOfRecord = "app.wystore",
                    ownPackageName = "app.wystore",
                    requiresUpdateOwnership = true,
                    installMode = mode
                )
            )
            assertFalse(
                SilentUpdatePolicy.allows(
                    enabled = true,
                    sdkInt = 34,
                    isUpdate = true,
                    installerOfRecord = "app.wystore",
                    ownPackageName = "app.wystore",
                    requiresUserConfirmation = true,
                    installMode = mode
                )
            )
        }
    }
}
