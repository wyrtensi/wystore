package dev.wystore.ui.settings

import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.ShizukuSnapshot
import dev.wystore.updates.ShizukuStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPolicyTest {

    @Test
    fun githubInputValidationAcceptsOwnerRepoAndFullUrls() {
        assertTrue(SettingsPolicy.isValidGitHubInput("Revanced/revanced-manager"))
        assertTrue(SettingsPolicy.isValidGitHubInput("https://github.com/Foo/Bar/releases"))
        assertTrue(SettingsPolicy.isValidGitHubInput("http://github.com/owner/repo"))
        assertTrue(SettingsPolicy.isValidGitHubInput("github.com/owner/repo.git"))
        assertFalse(SettingsPolicy.isValidGitHubInput(""))
        assertFalse(SettingsPolicy.isValidGitHubInput("not-a-repo"))
        assertFalse(SettingsPolicy.isValidGitHubInput("http://gitlab.com/owner/repo"))
        assertFalse(SettingsPolicy.isValidGitHubInput("ftp://github.com/owner/repo"))
    }

    @Test
    fun fdroidUrlValidationRequiresHttpsOrFdroidReposScheme() {
        assertTrue(SettingsPolicy.isValidFDroidUrl("https://apt.izzysoft.de/fdroid/repo"))
        assertTrue(SettingsPolicy.isValidFDroidUrl("fdroidrepos://f-droid.org/repo"))
        assertFalse(SettingsPolicy.isValidFDroidUrl(""))
        assertFalse(SettingsPolicy.isValidFDroidUrl("http://insecure.example.com/repo"))
        assertFalse(SettingsPolicy.isValidFDroidUrl("not a url"))
    }

    @Test
    fun shizukuPermissionRequestAvailableOnlyWhenBinderAliveAndPermissionRequired() {
        val permNeeded = ShizukuSnapshot(
            status = ShizukuStatus.PERMISSION_REQUIRED,
            isInstalled = true,
            binderAlive = true,
            permissionGranted = false,
            preV11 = false
        )
        val ready = permNeeded.copy(status = ShizukuStatus.READY, permissionGranted = true)
        val stopped = permNeeded.copy(status = ShizukuStatus.STOPPED, binderAlive = false)
        val preV11 = permNeeded.copy(preV11 = true)

        assertTrue(SettingsPolicy.canRequestShizukuPermission(permNeeded))
        assertFalse(SettingsPolicy.canRequestShizukuPermission(ready))
        assertFalse(SettingsPolicy.canRequestShizukuPermission(stopped))
        assertFalse(SettingsPolicy.canRequestShizukuPermission(preV11))
    }

    @Test
    fun rootAdvancedSwitchesVisibleWhenRootSelectedOrAnyRootFlagEnabled() {
        assertFalse(SettingsPolicy.showsRootAdvancedSwitches(PreferredInstallMethod.STANDARD, false, false, false))
        assertFalse(SettingsPolicy.showsRootAdvancedSwitches(PreferredInstallMethod.SHIZUKU, false, false, false))
        assertTrue(SettingsPolicy.showsRootAdvancedSwitches(PreferredInstallMethod.ROOT, false, false, false))
        assertTrue(SettingsPolicy.showsRootAdvancedSwitches(PreferredInstallMethod.STANDARD, true, false, false))
    }

    @Test
    fun installMethodConfirmationRequiredOnlyWhenSwitchingIntoShizukuOrRoot() {
        assertTrue(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.STANDARD,
                target = PreferredInstallMethod.SHIZUKU
            )
        )
        assertTrue(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.STANDARD,
                target = PreferredInstallMethod.ROOT
            )
        )
        assertTrue(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.SHIZUKU,
                target = PreferredInstallMethod.ROOT
            )
        )
        assertTrue(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.ROOT,
                target = PreferredInstallMethod.SHIZUKU
            )
        )
        assertFalse(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.SHIZUKU,
                target = PreferredInstallMethod.SHIZUKU
            )
        )
        assertFalse(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.ROOT,
                target = PreferredInstallMethod.ROOT
            )
        )
        assertFalse(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.SHIZUKU,
                target = PreferredInstallMethod.STANDARD
            )
        )
        assertFalse(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.ROOT,
                target = PreferredInstallMethod.STANDARD
            )
        )
        assertFalse(
            SettingsPolicy.requiresInstallMethodConfirmation(
                current = PreferredInstallMethod.STANDARD,
                target = PreferredInstallMethod.STANDARD
            )
        )
    }
}
