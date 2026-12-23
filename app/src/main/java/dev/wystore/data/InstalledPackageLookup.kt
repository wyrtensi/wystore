package dev.wystore.data

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

/**
 * Package lookups that also see apps frozen in a work profile.
 *
 * Shelter and other profile managers freeze an app by hiding it (DevicePolicyManager
 * .setApplicationHidden). Android then leaves it out of every plain lookup, so a frozen app read
 * as uninstalled: the update check skipped it and nothing was offered until the user unfroze it by
 * hand. It is still installed, and an update installs over it and leaves it frozen, so it is asked
 * for with [SEE_FROZEN].
 *
 * That flag also returns apps removed with "keep data", which are not installed at all; those are
 * told apart by [isOnDevice].
 */
object InstalledPackageLookup {

    const val SEE_FROZEN = PackageManager.MATCH_UNINSTALLED_PACKAGES

    /** Installed for this user - frozen or not - as opposed to only having its data kept. */
    fun isOnDevice(applicationFlags: Int?): Boolean =
        applicationFlags != null && applicationFlags and ApplicationInfo.FLAG_INSTALLED != 0

    /**
     * Frozen: found only once hidden packages are asked for. Shown as such, because a frozen app
     * cannot be opened until it is unfrozen.
     */
    fun isFrozen(visibleWithoutFlag: Boolean, onDevice: Boolean): Boolean = onDevice && !visibleWithoutFlag

    /**
     * Android sends `ACTION_PACKAGE_REMOVED` with `EXTRA_REPLACING = true` mid-update right before
     * `ACTION_PACKAGE_ADDED` / `ACTION_PACKAGE_REPLACED`. Triggering a full library rescan on that
     * transient removal briefly drops the app (or fails mid-commit) and makes rows flash "Install".
     */
    fun isTransientReplacementRemoval(action: String?, isReplacing: Boolean): Boolean =
        action == Intent.ACTION_PACKAGE_REMOVED && isReplacing

    /**
     * Merges a newly read installed-app snapshot with [previous] so a transient PackageManager
     * failure or mid-install replacement never blanks the list or flips every app to "Install".
     *
     * - `fresh == null` (bulk read threw, e.g. TransactionTooLargeException / DeadObjectException):
     *   retain [previous].
     * - `fresh.isEmpty()` while [previous] was non-empty and [probeStillInstalled] confirms at least
     *   one previously known package is still on device: treat as a bogus empty read and retain
     *   [previous].
     * - [replacingPackage] temporarily absent from [fresh] during an upgrade: preserve its previous
     *   entry until the replacement completes.
     */
    fun <T> reconcileSnapshot(
        previous: List<T>,
        fresh: List<T>?,
        packageNameOf: (T) -> String,
        replacingPackage: String? = null,
        probeStillInstalled: (String) -> Boolean = { false }
    ): List<T> {
        if (fresh == null) return previous
        if (fresh.isEmpty() && previous.isNotEmpty()) {
            val sampleStillThere = previous.take(3).any { probeStillInstalled(packageNameOf(it)) }
            if (sampleStillThere) return previous
        }
        if (replacingPackage != null && fresh.none { packageNameOf(it) == replacingPackage }) {
            val preserved = previous.firstOrNull { packageNameOf(it) == replacingPackage }
            if (preserved != null) return fresh + preserved
        }
        return fresh
    }

    /**
     * Bulk `getInstalledPackages` with signing certificates can exceed the 1 MB Binder transaction
     * limit on devices with many apps or fail mid-install. When the bulk read throws, fall back to
     * fetching lightweight package names first and reading each package's full [PackageInfo]
     * individually so a single large package never wipes the entire installed list.
     */
    fun queryInstalledPackagesSafely(
        packageManager: PackageManager,
        flags: Int
    ): List<PackageInfo> {
        val bulk = runCatching { queryInstalledPackagesRaw(packageManager, flags) }.getOrNull()
        if (bulk != null) return bulk

        val lightweightFlags = flags and SEE_FROZEN
        val names = queryInstalledPackagesRaw(packageManager, lightweightFlags)
            .filter { isOnDevice(it.applicationInfo?.flags) }
            .map { it.packageName }
        return names.mapNotNull { pkg -> packageInfo(packageManager, pkg, flags) }
    }

    /** The installed package, frozen included, or null when it is not on the device. */
    fun packageInfo(packageManager: PackageManager, packageName: String, flags: Int = 0): PackageInfo? =
        runCatching { query(packageManager, packageName, flags or SEE_FROZEN) }
            .getOrNull()
            ?.takeIf { isOnDevice(it.applicationInfo?.flags) }

    /** A failed package-manager read must not make an automatic update look like a new install. */
    fun packageInfoStrict(packageManager: PackageManager, packageName: String, flags: Int = 0): PackageInfo? =
        try {
            query(packageManager, packageName, flags or SEE_FROZEN)
                .takeIf { isOnDevice(it.applicationInfo?.flags) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    fun versionCode(packageManager: PackageManager, packageName: String): Long? =
        packageInfo(packageManager, packageName)?.longVersionCode

    fun isInstalled(packageManager: PackageManager, packageName: String): Boolean =
        packageInfo(packageManager, packageName) != null

    /**
     * The app's own icon, frozen apps included. A plain icon lookup misses a frozen app, so its
     * row in My apps went blank.
     */
    fun icon(packageManager: PackageManager, packageName: String): android.graphics.drawable.Drawable? =
        runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull()
            ?: runCatching { packageInfo(packageManager, packageName)?.applicationInfo?.loadIcon(packageManager) }.getOrNull()

    /** Whether a plain lookup, the kind a frozen app is hidden from, finds the package. */
    fun visibleWithoutFlag(packageManager: PackageManager, packageName: String): Boolean =
        runCatching { query(packageManager, packageName, 0) }.isSuccess

    private fun queryInstalledPackagesRaw(packageManager: PackageManager, flags: Int): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledPackages(flags)
        }

    private fun query(packageManager: PackageManager, packageName: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, flags)
        }
}
