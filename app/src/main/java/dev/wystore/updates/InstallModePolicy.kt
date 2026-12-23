package dev.wystore.updates

/** Concrete install execution path chosen for one download. */
enum class InstallMode {
    SILENT_ROOT,
    SILENT_SHIZUKU,
    USER_CONFIRMATION
}

/** User-configured install backend preference in Settings. */
enum class PreferredInstallMethod {
    STANDARD,
    SHIZUKU,
    ROOT
}

object InstallModePolicy {

    /** Legacy root-only overload kept compatible for existing callers. */
    fun choose(silentRootInstallEnabled: Boolean, rootAvailable: Boolean): InstallMode =
        if (silentRootInstallEnabled && rootAvailable) InstallMode.SILENT_ROOT
        else InstallMode.USER_CONFIRMATION

    /**
     * Resolves the active [InstallMode] from the user's [preferred] method and live backend
     * availability, gracefully falling back to [InstallMode.USER_CONFIRMATION] (or Shizuku when
     * root is unavailable and Shizuku is already ready) if the preferred backend is unavailable
     * or refused.
     */
    fun choose(
        preferred: PreferredInstallMethod,
        shizukuAvailable: Boolean,
        rootAvailable: Boolean,
        shizukuRefused: Boolean = false,
        rootRefused: Boolean = false,
        allowShizukuFallbackForRoot: Boolean = true
    ): InstallMode {
        val shizukuReady = shizukuAvailable && !shizukuRefused
        val rootReady = rootAvailable && !rootRefused
        return when (preferred) {
            PreferredInstallMethod.STANDARD -> InstallMode.USER_CONFIRMATION
            PreferredInstallMethod.SHIZUKU ->
                if (shizukuReady) InstallMode.SILENT_SHIZUKU else InstallMode.USER_CONFIRMATION
            PreferredInstallMethod.ROOT -> when {
                rootReady -> InstallMode.SILENT_ROOT
                allowShizukuFallbackForRoot && shizukuReady -> InstallMode.SILENT_SHIZUKU
                else -> InstallMode.USER_CONFIRMATION
            }
        }
    }

    /** Maps older boolean switches to [PreferredInstallMethod] during settings migration. */
    fun fromFlags(
        rootSilentInstallEnabled: Boolean,
        shizukuInstallEnabled: Boolean = false
    ): PreferredInstallMethod = when {
        rootSilentInstallEnabled -> PreferredInstallMethod.ROOT
        shizukuInstallEnabled -> PreferredInstallMethod.SHIZUKU
        else -> PreferredInstallMethod.STANDARD
    }

    /** Ordered execution chain for a preferred method, always ending with [InstallMode.USER_CONFIRMATION]. */
    fun fallbackChain(
        preferred: PreferredInstallMethod,
        allowShizukuFallbackForRoot: Boolean = true
    ): List<InstallMode> = when (preferred) {
        PreferredInstallMethod.STANDARD -> listOf(InstallMode.USER_CONFIRMATION)
        PreferredInstallMethod.SHIZUKU -> listOf(
            InstallMode.SILENT_SHIZUKU,
            InstallMode.USER_CONFIRMATION
        )
        PreferredInstallMethod.ROOT -> buildList {
            add(InstallMode.SILENT_ROOT)
            if (allowShizukuFallbackForRoot) add(InstallMode.SILENT_SHIZUKU)
            add(InstallMode.USER_CONFIRMATION)
        }
    }
}
