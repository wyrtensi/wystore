package dev.wystore.data.fdroid

import android.os.Build
import dev.wystore.data.InstalledApp

/** Minimal device capability profile used for F-Droid APK compatibility filtering. */
data class FDroidDeviceProfile(
    val sdkInt: Int,
    val supportedAbis: List<String>
) {
    companion object {
        fun current(): FDroidDeviceProfile = FDroidDeviceProfile(
            sdkInt = Build.VERSION.SDK_INT,
            supportedAbis = Build.SUPPORTED_ABIS.toList()
        )
    }
}

/**
 * Selects the best installable APK version from an F-Droid package for the current device.
 *
 * Enforces ABI compatibility, `minSdk`/`maxSdk` bounds, valid SHA-256 metadata, and optional
 * signer continuity for in-place updates.
 */
object FDroidVersionPolicy {

    private val SHA256_PATTERN = Regex("[0-9a-f]{64}")

    fun isValidSha256(value: String?): Boolean =
        value != null && SHA256_PATTERN.matches(value.trim().lowercase())

    fun isCompatible(version: FDroidVersion, device: FDroidDeviceProfile): Boolean {
        if (version.versionCode <= 0L) return false
        if (!version.fileName.endsWith(".apk", ignoreCase = true)) return false
        if (!isValidSha256(version.sha256)) return false
        if (version.minSdk != null && device.sdkInt < version.minSdk) return false
        if (version.maxSdk != null && device.sdkInt > version.maxSdk) return false
        if (version.nativeCode.isNotEmpty()) {
            val deviceAbis = device.supportedAbis.map { it.lowercase() }
            val versionAbis = version.nativeCode.map { it.lowercase() }.toSet()
            if (deviceAbis.none { it in versionAbis }) return false
        }
        return true
    }

    /**
     * Returns true when [version] can update an app signed with [installedSigners]. If either side
     * lacks signer digests, compatibility is not ruled out statically.
     */
    fun signerMatches(version: FDroidVersion, installedSigners: Set<String>): Boolean {
        if (installedSigners.isEmpty() || version.signerSha256.isEmpty()) return true
        val normalizedInstalled = installedSigners.mapTo(mutableSetOf()) { it.trim().lowercase() }
        return version.signerSha256.any { it.trim().lowercase() in normalizedInstalled }
    }

    /**
     * Picks the highest compatible `versionCode`, breaking ties by best ABI match in the device's
     * preference order (primary ABI -> secondary ABI -> universal), highest `targetSdk`, newest
     * `addedMillis`, and deterministic SHA-256.
     */
    fun selectBestVersion(
        versions: List<FDroidVersion>,
        device: FDroidDeviceProfile,
        requiredSigners: Set<String> = emptySet()
    ): FDroidVersion? {
        val deviceAbis = device.supportedAbis.map { it.lowercase() }
        return versions
            .filter { isCompatible(it, device) && signerMatches(it, requiredSigners) }
            .sortedWith(
                compareByDescending<FDroidVersion> { it.versionCode }
                    .thenBy { abiPreferenceRank(it, deviceAbis) }
                    .thenByDescending { it.targetSdk ?: 0 }
                    .thenByDescending { it.addedMillis }
                    .thenBy { it.sha256 }
            )
            .firstOrNull()
    }

    fun findUpdate(
        pkg: FDroidPackage,
        installedVersionCode: Long,
        device: FDroidDeviceProfile,
        installedSigners: Set<String> = emptySet()
    ): FDroidUpdateCandidate? {
        val best = selectBestVersion(pkg.versions, device, installedSigners) ?: return null
        if (best.versionCode <= installedVersionCode) return null
        return FDroidUpdateCandidate(
            pkg = pkg,
            installedVersionCode = installedVersionCode,
            availableVersion = best
        )
    }

    fun findUpdates(
        packages: Map<String, FDroidPackage>,
        installed: List<InstalledApp>,
        device: FDroidDeviceProfile
    ): List<FDroidUpdateCandidate> = installed.mapNotNull { app ->
        val pkg = packages[app.packageName] ?: return@mapNotNull null
        findUpdate(pkg, app.versionCode, device, app.signingDigests)
    }

    private fun abiPreferenceRank(version: FDroidVersion, deviceAbis: List<String>): Int {
        if (version.nativeCode.isEmpty()) return deviceAbis.size
        val versionAbis = version.nativeCode.map { it.lowercase() }.toSet()
        val index = deviceAbis.indexOfFirst { it in versionAbis }
        return if (index >= 0) index else deviceAbis.size + 1
    }
}
