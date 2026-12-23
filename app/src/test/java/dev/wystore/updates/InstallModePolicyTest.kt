package dev.wystore.updates

import org.junit.Assert.assertEquals
import org.junit.Test

class InstallModePolicyTest {
    @Test
    fun rootAndEnabledSilentInstallUsesRoot() {
        assertEquals(
            InstallMode.SILENT_ROOT,
            InstallModePolicy.choose(silentRootInstallEnabled = true, rootAvailable = true)
        )
    }

    @Test
    fun disabledSilentInstallRequiresUserConfirmationEvenWithRoot() {
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(silentRootInstallEnabled = false, rootAvailable = true)
        )
    }

    @Test
    fun missingRootFallsBackToUserConfirmation() {
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(silentRootInstallEnabled = true, rootAvailable = false)
        )
    }

    @Test
    fun preferredShizukuUsesShizukuWhenReadyAndFallsBackWhenUnavailableOrRefused() {
        assertEquals(
            InstallMode.SILENT_SHIZUKU,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.SHIZUKU,
                shizukuAvailable = true,
                rootAvailable = true
            )
        )
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.SHIZUKU,
                shizukuAvailable = false,
                rootAvailable = true
            )
        )
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.SHIZUKU,
                shizukuAvailable = true,
                rootAvailable = true,
                shizukuRefused = true
            )
        )
    }

    @Test
    fun preferredRootFallsBackToShizukuWhenReadyOrUserConfirmationOtherwise() {
        assertEquals(
            InstallMode.SILENT_ROOT,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.ROOT,
                shizukuAvailable = true,
                rootAvailable = true
            )
        )
        assertEquals(
            InstallMode.SILENT_SHIZUKU,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.ROOT,
                shizukuAvailable = true,
                rootAvailable = false
            )
        )
        assertEquals(
            InstallMode.SILENT_SHIZUKU,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.ROOT,
                shizukuAvailable = true,
                rootAvailable = true,
                rootRefused = true
            )
        )
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.ROOT,
                shizukuAvailable = true,
                rootAvailable = false,
                allowShizukuFallbackForRoot = false
            )
        )
        assertEquals(
            InstallMode.USER_CONFIRMATION,
            InstallModePolicy.choose(
                preferred = PreferredInstallMethod.STANDARD,
                shizukuAvailable = true,
                rootAvailable = true
            )
        )
    }

    @Test
    fun mapsLegacyFlagsAndFallbackChainsConsistently() {
        assertEquals(PreferredInstallMethod.ROOT, InstallModePolicy.fromFlags(true, true))
        assertEquals(PreferredInstallMethod.SHIZUKU, InstallModePolicy.fromFlags(false, true))
        assertEquals(PreferredInstallMethod.STANDARD, InstallModePolicy.fromFlags(false, false))

        assertEquals(
            listOf(InstallMode.SILENT_SHIZUKU, InstallMode.USER_CONFIRMATION),
            InstallModePolicy.fallbackChain(PreferredInstallMethod.SHIZUKU)
        )
        assertEquals(
            listOf(InstallMode.SILENT_ROOT, InstallMode.SILENT_SHIZUKU, InstallMode.USER_CONFIRMATION),
            InstallModePolicy.fallbackChain(PreferredInstallMethod.ROOT)
        )
    }
}
