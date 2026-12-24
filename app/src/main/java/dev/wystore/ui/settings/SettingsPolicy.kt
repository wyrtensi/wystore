package dev.wystore.ui.settings

import dev.wystore.data.GitHubRepositoryParser
import dev.wystore.data.fdroid.FDroidRepositoryUrlPolicy
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.ShizukuSnapshot
import dev.wystore.updates.ShizukuStatus

/**
 * Pure validation and presentation helpers for Settings screens so input rules and install-method
 * status mapping stay unit-tested on the JVM.
 */
object SettingsPolicy {

    /** Whether a non-blank GitHub repository input is valid (`owner/repo` or `https://github.com/...`). */
    fun isValidGitHubInput(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return GitHubRepositoryParser.parseOrNull(trimmed) != null
    }

    /** Whether a non-blank F-Droid custom repository URL passes strict HTTPS validation. */
    fun isValidFDroidUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return FDroidRepositoryUrlPolicy.isValid(trimmed)
    }

    /** Whether the Shizuku "Grant permission" action should be active. */
    fun canRequestShizukuPermission(snapshot: ShizukuSnapshot): Boolean =
        snapshot.status == ShizukuStatus.PERMISSION_REQUIRED && snapshot.binderAlive && !snapshot.preV11

    /** Whether Root-only advanced switches should be visible under Install & Updates. */
    fun showsRootAdvancedSwitches(
        preferredInstallMethod: PreferredInstallMethod,
        rootSilentUninstallEnabled: Boolean,
        rootBackgroundDownloadsEnabled: Boolean,
        backgroundRootUpdates: Boolean
    ): Boolean = preferredInstallMethod == PreferredInstallMethod.ROOT ||
        rootSilentUninstallEnabled ||
        rootBackgroundDownloadsEnabled ||
        backgroundRootUpdates

    /**
     * Whether switching from [current] to [target] install method should require explicit user
     * confirmation. Shizuku and Root require external setup and privileges, so switching into
     * either of them warns the user first.
     */
    fun requiresInstallMethodConfirmation(
        current: PreferredInstallMethod,
        target: PreferredInstallMethod
    ): Boolean = target != current &&
        (target == PreferredInstallMethod.SHIZUKU || target == PreferredInstallMethod.ROOT)
}
