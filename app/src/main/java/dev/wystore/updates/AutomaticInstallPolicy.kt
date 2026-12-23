package dev.wystore.updates

import dev.wystore.data.GooglePlayUpdatePolicy
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreSettings

/** Applies current choices to durable install requests, including files downloaded before them. */
object AutomaticInstallPolicy {
    fun mayOffer(
        managed: ManagedApp?,
        installed: InstalledApp?,
        settings: StoreSettings,
        userRequested: Boolean,
        requiresUpdateOwnership: Boolean = false,
        requiresUserConfirmation: Boolean = false
    ): Boolean {
        // This grants an offer of Android's dialog, never permission for a silent installer.
        if (userRequested && (requiresUpdateOwnership || requiresUserConfirmation)) return true
        if (!settings.autoInstallUpdates) return false
        if (userRequested) return true
        if (installed == null) return false
        if (managed == null) return true
        if (!managed.autoUpdate || (managed.source == ManagedSource.GITHUB && !settings.githubEnabled) ||
            (managed.source == ManagedSource.WY_STORE && !settings.libraryEnabled) ||
            (managed.source == ManagedSource.FDROID && !settings.fdroidEnabled)) return false
        return !GooglePlayUpdatePolicy.isPaused(managed, installed, settings.continueChecksAfterGooglePlayUpdate)
    }

    /**
     * Whether a verified download may be installed silently in the background under [installMode].
     *
     * Explicit replacement and ownership-handover rows always stay on Android's confirmation dialog
     * even when Shizuku or root is active. For privileged modes ([InstallMode.SILENT_SHIZUKU] and
     * [InstallMode.SILENT_ROOT]), user-requested first installs respect [StoreSettings.autoInstallNewApps]
     * while updates follow the same automatic-update and Play-pause rules as [mayOffer].
     */
    fun mayInstallSilently(
        managed: ManagedApp?,
        installed: InstalledApp?,
        settings: StoreSettings,
        userRequested: Boolean,
        installMode: InstallMode,
        requiresUpdateOwnership: Boolean = false,
        requiresUserConfirmation: Boolean = false
    ): Boolean {
        if (requiresUpdateOwnership || requiresUserConfirmation) return false
        if (installMode == InstallMode.SILENT_SHIZUKU || installMode == InstallMode.SILENT_ROOT) {
            if (userRequested) {
                return if (installed == null) settings.autoInstallNewApps else settings.autoInstallUpdates
            }
            return mayOffer(managed, installed, settings, userRequested = false)
        }
        return mayOffer(managed, installed, settings, userRequested)
    }
}
