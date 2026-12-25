package dev.wystore.data.delta

import dev.wystore.data.library.LibraryDelta
import java.io.File

/**
 * Pure decision logic governing when ZSTD delta patching is allowed and which static library
 * delta matches a locally installed APK.
 */
object DeltaPatchingPolicy {

    /**
     * Delta patching is only attempted when the user's [deltaPatchingEnabled] setting is on and
     * the transfer is an actual version upgrade (not a fresh install or same-version handover).
     */
    fun shouldAttemptDelta(
        deltaPatchingEnabled: Boolean,
        isUpgrade: Boolean
    ): Boolean = deltaPatchingEnabled && isUpgrade

    /**
     * Selects the smallest usable static ZSTD delta targeting [targetArtifactSha256] whose
     * normalized source SHA-256 matches one of the locally installed readable APK files in
     * [installedByNormSha256].
     */
    fun selectLibraryDelta(
        deltas: List<LibraryDelta>,
        targetArtifactSha256: String,
        targetArtifactSize: Long,
        installedByNormSha256: Map<String, File>
    ): Pair<LibraryDelta, File>? {
        if (deltas.isEmpty() || installedByNormSha256.isEmpty()) return null
        val targetHash = targetArtifactSha256.trim().lowercase()
        val matched = deltas
            .filter { delta ->
                delta.toArtifact.equals(targetHash, ignoreCase = true) &&
                    delta.isUsable(targetArtifactSize)
            }
            .sortedBy { it.totalDownloadBytes }
        for (delta in matched) {
            val sourceFile = installedByNormSha256[delta.fromNormSha256.lowercase()]
                ?.takeIf { it.isFile && it.canRead() }
            if (sourceFile != null) {
                return delta to sourceFile
            }
        }
        return null
    }
}
