package dev.wystore.updates

import android.os.Build

/**
 * Whether an install session may run without Android's confirmation dialog.
 *
 * On [InstallMode.USER_CONFIRMATION], Android 12+ allows an installer to update an app it
 * installed itself without user interaction via `UPDATE_PACKAGES_WITHOUT_USER_ACTION` and
 * `USER_ACTION_NOT_REQUIRED`. On privileged modes ([InstallMode.SILENT_SHIZUKU] and
 * [InstallMode.SILENT_ROOT]), the package manager session runs directly through Shizuku or root,
 * so Android 12, firmware silent-refusal, and installer-of-record limits do not apply - while
 * explicit replacement and ownership-handover requests still always require confirmation.
 */
object SilentUpdatePolicy {

    /**
     * Standard unprivileged silent updates rely on `SessionParams.setRequireUserAction`, which
     * Android introduced in API 31 (Android 12).
     */
    fun supportsStandardSilentUpdates(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.S

    fun allows(
        enabled: Boolean,
        refusedOnThisFirmware: Boolean = false,
        sdkInt: Int = Build.VERSION.SDK_INT,
        isUpdate: Boolean,
        installerOfRecord: String?,
        ownPackageName: String,
        requiresUpdateOwnership: Boolean = false,
        requiresUserConfirmation: Boolean = false,
        installMode: InstallMode = InstallMode.USER_CONFIRMATION
    ): Boolean {
        if (requiresUpdateOwnership || requiresUserConfirmation) return false
        if (!enabled) return false
        if (installMode == InstallMode.SILENT_SHIZUKU || installMode == InstallMode.SILENT_ROOT) {
            return true
        }
        if (refusedOnThisFirmware) return false
        if (!supportsStandardSilentUpdates(sdkInt)) return false
        // A first install is always the user's decision; the system offers no way around it.
        if (!isUpdate) return false
        // Someone else installed this app, so updating it silently is not ours to do.
        return installerOfRecord == ownPackageName
    }
}
