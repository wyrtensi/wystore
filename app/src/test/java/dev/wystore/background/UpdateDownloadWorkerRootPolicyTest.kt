package dev.wystore.background

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.RuStoreSplitFallbackPolicy
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.StoreSettings
import dev.wystore.updates.PreferredInstallMethod
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDownloadWorkerRootPolicyTest {

    private val managed = ManagedApp("ru.example.app", "Example", emptySet())
    private val installed = InstalledApp("ru.example.app", "Example", "1.0", 10L, 0L, InstallSource.WY_STORE, emptySet())

    @Test
    fun rootSilentInstallRespectsAutoInstallNewAppsAndAutoInstallUpdates() {
        // User-requested new app install respects autoInstallNewApps
        assertTrue(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = null,
                installed = null,
                settings = StoreSettings(autoInstallNewApps = true, autoInstallUpdates = false),
                userRequested = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = null,
                installed = null,
                settings = StoreSettings(autoInstallNewApps = false, autoInstallUpdates = true),
                userRequested = true
            )
        )

        // User-requested and unattended updates respect autoInstallUpdates
        assertTrue(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = StoreSettings(autoInstallNewApps = false, autoInstallUpdates = true),
                userRequested = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = StoreSettings(autoInstallNewApps = true, autoInstallUpdates = false),
                userRequested = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = StoreSettings(autoInstallNewApps = true, autoInstallUpdates = false),
                userRequested = false
            )
        )
    }

    @Test
    fun rootSilentInstallBlocksOwnershipHandoverConfirmationReplacementAndPlayPause() {
        val allAutoOn = StoreSettings(autoInstallNewApps = true, autoInstallUpdates = true)

        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = allAutoOn,
                userRequested = true,
                requiresUpdateOwnership = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = allAutoOn,
                userRequested = true,
                requiresUserConfirmation = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed,
                installed = installed,
                settings = allAutoOn,
                userRequested = true,
                sourceReplacement = true
            )
        )
        assertFalse(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed.copy(googlePlayUpdateDetected = true),
                installed = installed,
                settings = allAutoOn.copy(continueChecksAfterGooglePlayUpdate = false),
                userRequested = false
            )
        )
        assertTrue(
            UpdateDownloadWorker.mayInstallSilentlyViaRoot(
                managed = managed.copy(googlePlayUpdateDetected = true),
                installed = installed,
                settings = allAutoOn.copy(continueChecksAfterGooglePlayUpdate = true),
                userRequested = false
            )
        )
    }

    @Test
    fun standardModeSessionsRefusedAvoidsDuplicateWholeApkFallbackWhileNormalSplitsFallbackOn404() {
        val missingSplitError = SourceFormatException(SourceError.DOWNLOAD_FAILED, "HTTP 404")

        // When sessionsRefused == true, RuStore already requested withoutSplits = true, so do not loop.
        assertFalse(
            RuStoreSplitFallbackPolicy.shouldFallbackToWholeApk(
                requestedWithoutSplits = true,
                artifactCount = 1,
                error = missingSplitError
            )
        )
        assertFalse(
            RuStoreSplitFallbackPolicy.shouldFallbackToWholeApk(
                requestedWithoutSplits = true,
                artifactCount = 3,
                error = missingSplitError
            )
        )

        // When sessionsRefused == false and a split fails with 404, fall back cleanly to whole APK.
        assertTrue(
            RuStoreSplitFallbackPolicy.shouldFallbackToWholeApk(
                requestedWithoutSplits = false,
                artifactCount = 3,
                error = missingSplitError
            )
        )
    }

    @Test
    fun effectiveSessionsRefusedAppliesOnlyInStandardModeAndNotForShizukuOrRoot() {
        assertFalse(
            UpdateDownloadWorker.effectiveSessionsRefused(
                sessionsRefused = false,
                settings = StoreSettings(preferredInstallMethod = PreferredInstallMethod.STANDARD)
            )
        )
        assertTrue(
            UpdateDownloadWorker.effectiveSessionsRefused(
                sessionsRefused = true,
                settings = StoreSettings(
                    preferredInstallMethod = PreferredInstallMethod.STANDARD,
                    rootSilentInstallEnabled = false
                )
            )
        )
        assertFalse(
            UpdateDownloadWorker.effectiveSessionsRefused(
                sessionsRefused = true,
                settings = StoreSettings(preferredInstallMethod = PreferredInstallMethod.SHIZUKU)
            )
        )
        assertFalse(
            UpdateDownloadWorker.effectiveSessionsRefused(
                sessionsRefused = true,
                settings = StoreSettings(preferredInstallMethod = PreferredInstallMethod.ROOT)
            )
        )
        assertFalse(
            UpdateDownloadWorker.effectiveSessionsRefused(
                sessionsRefused = true,
                settings = StoreSettings(
                    preferredInstallMethod = PreferredInstallMethod.STANDARD,
                    rootSilentInstallEnabled = true
                )
            )
        )
    }
}
