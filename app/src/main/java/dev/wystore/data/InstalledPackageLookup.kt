package dev.wystore.data

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CancellationException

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
     * Bulk `getInstalledPackages` with signing certificates (or with `MATCH_UNINSTALLED_PACKAGES`
     * on devices with 600+ packages, e.g. Samsung Android 17 `ParceledListSlice` throwing
     * `BadParcelableException: Failure retrieving array; only received N of M`) can exceed Binder
     * limits or fail mid-slice.
     *
     * Falls back progressively through smaller Binder payloads:
     * 1. `getInstalledPackages(flags)`
     * 2. `getInstalledPackages(flags and SEE_FROZEN)` -> per-package `packageInfo`
     * 3. `getInstalledApplications(flags and SEE_FROZEN)` -> per-package `packageInfo`
     * 4. `getInstalledApplications(0)` + [fallbackPackageNames] -> per-package `packageInfo`
     * 5. `getInstalledPackages(0)` + [fallbackPackageNames] -> per-package `packageInfo`
     * 6. Launcher activities (`ACTION_MAIN`/`CATEGORY_LAUNCHER`) + [fallbackPackageNames] -> per-package `packageInfo`
     * 7. [fallbackPackageNames] alone -> per-package `packageInfo`
     */
    fun queryInstalledPackagesSafely(
        packageManager: PackageManager,
        flags: Int,
        nonSystemOnly: Boolean = false,
        fallbackPackageNames: Set<String> = emptySet()
    ): List<PackageInfo> = queryInstalledPackagesWithFallback(
        flags = flags,
        nonSystemOnly = nonSystemOnly,
        fallbackPackageNames = fallbackPackageNames,
        queryBulkPackages = { queryFlags -> queryInstalledPackagesRaw(packageManager, queryFlags) },
        queryBulkApplications = { queryFlags -> queryInstalledApplicationsRaw(packageManager, queryFlags) },
        queryLauncherPackages = { queryLauncherPackageNamesRaw(packageManager) },
        packageNameOfPackage = { it.packageName },
        appFlagsOfPackage = { it.applicationInfo?.flags },
        packageNameOfApp = { it.packageName },
        appFlagsOfApp = { it.flags },
        querySinglePackage = { pkg, queryFlags -> packageInfo(packageManager, pkg, queryFlags) }
    )

    internal fun <P, A> queryInstalledPackagesWithFallback(
        flags: Int,
        nonSystemOnly: Boolean,
        fallbackPackageNames: Set<String>,
        queryBulkPackages: (Int) -> List<P>,
        queryBulkApplications: (Int) -> List<A>,
        queryLauncherPackages: () -> List<String>,
        packageNameOfPackage: (P) -> String,
        appFlagsOfPackage: (P) -> Int?,
        packageNameOfApp: (A) -> String,
        appFlagsOfApp: (A) -> Int?,
        querySinglePackage: (String, Int) -> P?
    ): List<P> {
        val firstFailure = try {
            return queryBulkPackages(flags)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            error
        }

        fun matches(appFlags: Int?): Boolean =
            isOnDevice(appFlags) &&
                (!nonSystemOnly || ((appFlags ?: 0) and ApplicationInfo.FLAG_SYSTEM) == 0)

        fun loadIndividually(names: Collection<String>): List<P> =
            names.mapNotNull { pkg -> querySinglePackage(pkg, flags) }

        val lightweightFlags = flags and SEE_FROZEN

        if (lightweightFlags != flags) {
            runSafeQuery { queryBulkPackages(lightweightFlags) }?.let { pkgs ->
                val names = pkgs.asSequence()
                    .filter { matches(appFlagsOfPackage(it)) }
                    .mapTo(LinkedHashSet(), packageNameOfPackage)
                return loadIndividually(names)
            }
        }

        runSafeQuery { queryBulkApplications(lightweightFlags) }?.let { apps ->
            val names = apps.asSequence()
                .filter { matches(appFlagsOfApp(it)) }
                .mapTo(LinkedHashSet(), packageNameOfApp)
            if (lightweightFlags == 0) names.addAll(fallbackPackageNames)
            return loadIndividually(names)
        }

        if (lightweightFlags != 0) {
            runSafeQuery { queryBulkApplications(0) }?.let { apps ->
                val names = apps.asSequence()
                    .filter { matches(appFlagsOfApp(it)) }
                    .mapTo(LinkedHashSet(), packageNameOfApp)
                names.addAll(fallbackPackageNames)
                return loadIndividually(names)
            }

            runSafeQuery { queryBulkPackages(0) }?.let { pkgs ->
                val names = pkgs.asSequence()
                    .filter { matches(appFlagsOfPackage(it)) }
                    .mapTo(LinkedHashSet(), packageNameOfPackage)
                names.addAll(fallbackPackageNames)
                return loadIndividually(names)
            }
        }

        runSafeQuery { queryLauncherPackages() }?.let { launcherNames ->
            val names = LinkedHashSet<String>(launcherNames.size + fallbackPackageNames.size)
            names.addAll(launcherNames)
            names.addAll(fallbackPackageNames)
            if (names.isNotEmpty()) {
                return loadIndividually(names)
            }
        }

        if (fallbackPackageNames.isNotEmpty()) {
            val recovered = loadIndividually(fallbackPackageNames)
            if (recovered.isNotEmpty()) return recovered
        }

        throw firstFailure
    }

    /**
     * Queries the set of visible (non-hidden/non-frozen) installed package names using the
     * lightest available PackageManager call first.
     */
    fun queryVisiblePackageNames(packageManager: PackageManager): Set<String>? =
        runSafeQuery {
            queryInstalledApplicationsRaw(packageManager, 0).mapTo(HashSet()) { it.packageName }
        } ?: runSafeQuery {
            queryInstalledPackagesRaw(packageManager, 0).mapTo(HashSet()) { it.packageName }
        }

    private inline fun <T> runSafeQuery(block: () -> T): T? = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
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

    private fun queryInstalledApplicationsRaw(packageManager: PackageManager, flags: Int): List<ApplicationInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledApplications(flags)
        }

    private fun queryLauncherPackageNamesRaw(packageManager: PackageManager): List<String> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }
        return resolves.mapNotNull { it.activityInfo?.packageName }.distinct()
    }

    private fun query(packageManager: PackageManager, packageName: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, flags)
        }
}
