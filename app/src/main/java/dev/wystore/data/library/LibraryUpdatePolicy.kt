package dev.wystore.data.library

object LibraryUpdatePolicy {
    fun isNewer(installedVersionCode: Long, available: ResolvedLibraryVersion): Boolean =
        available.versionCode > 0 && available.versionCode > installedVersionCode

    /**
     * True when [available] is both newer than [installedVersionCode] and compatible with
     * [installedCertificates] (when both sides declare signing digests for [deviceSdk]).
     */
    fun canUpdateInPlace(
        installedVersionCode: Long,
        installedCertificates: Set<String>,
        available: ResolvedLibraryVersion,
        deviceSdk: Int
    ): Boolean {
        if (!isNewer(installedVersionCode, available)) return false
        val expected = available.preliminaryCertificates(deviceSdk)
        if (installedCertificates.isEmpty() || expected.isEmpty()) return true
        val normalizedInstalled = installedCertificates.mapTo(mutableSetOf()) { it.trim().lowercase() }
        return expected.any { it.trim().lowercase() in normalizedInstalled }
    }
}
