package dev.wystore.selfupdate

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubRelease
import dev.wystore.data.library.LibraryDelta
import java.io.File

/** Metadata for a delta patch or signing-block asset referenced inside `wystore-deltas.json`. */
data class SelfUpdateDeltaArtifact(
    val name: String,
    val sha256: String,
    val size: Long
)

/** One source-release delta entry inside `wystore-deltas.json`. */
data class SelfUpdateDeltaEntry(
    val fromTag: String,
    val fromNormSha256: String,
    val windowLog: Int,
    val patch: SelfUpdateDeltaArtifact
)

/** Parsed `wystore-deltas.json` manifest attached to a Wy Store GitHub Release. */
data class SelfUpdateDeltaManifest(
    val schemaVersion: Int,
    val algorithm: String,
    val targetTag: String,
    val targetApk: String,
    val targetSha256: String,
    val targetSize: Long,
    val signatureBlock: SelfUpdateDeltaArtifact?,
    val deltas: List<SelfUpdateDeltaEntry>
)

/** Resolved self-update delta bound to trusted GitHub Release assets and the local base APK. */
data class MatchedSelfUpdateDelta(
    val manifest: SelfUpdateDeltaManifest,
    val entry: SelfUpdateDeltaEntry,
    val signatureBlock: SelfUpdateDeltaArtifact,
    val patchAsset: GitHubAsset,
    val sigAsset: GitHubAsset,
    val sourceApk: File
) {
    val totalDownloadBytes: Long get() = entry.patch.size + signatureBlock.size
}

/**
 * Pure JVM parser and matcher for Wy Store self-update ZSTD delta manifests (`wystore-deltas.json`).
 *
 * Asset URLs are never trusted from the manifest JSON itself: every patch and signing-block
 * download is resolved strictly by filename + exact byte size against the GitHub Release's own
 * [GitHubRelease.assets] list and verified by SHA-256 before and after patching.
 */
object SelfUpdateDeltaPolicy {

    const val MANIFEST_ASSET_NAME = "wystore-deltas.json"
    const val MAX_MANIFEST_BYTES = 64L * 1024L
    const val SUPPORTED_SCHEMA_VERSION = 1

    private val SHA256_HEX = Regex("^[0-9a-fA-F]{64}$")

    fun findManifestAsset(release: GitHubRelease): GitHubAsset? =
        (release.supplementaryAssets + release.assets).firstOrNull { asset ->
            asset.name.equals(MANIFEST_ASSET_NAME, ignoreCase = true) &&
                asset.sizeBytes in 1L..MAX_MANIFEST_BYTES
        }

    fun parseManifest(jsonText: String): SelfUpdateDeltaManifest? {
        if (jsonText.isBlank()) return null
        val root = runCatching { JsonParser.parseString(jsonText) }
            .getOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: return null

        val schemaVersion = root.intOrNull("schema_version") ?: return null
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) return null
        val algorithm = root.stringOrNull("algorithm")?.trim().orEmpty()
        if (!algorithm.equals("ZSTD", ignoreCase = true)) return null
        val targetTag = root.stringOrNull("target_tag")?.trim().orEmpty()
        val targetApk = root.stringOrNull("target_apk")?.trim().orEmpty()
        val targetSha256 = root.stringOrNull("target_sha256")?.trim()?.lowercase().orEmpty()
        val targetSize = root.longOrNull("target_size") ?: return null
        if (targetTag.isEmpty() || targetApk.isEmpty() || !SHA256_HEX.matches(targetSha256) || targetSize <= 0L) {
            return null
        }

        val signatureBlock = root.get("signature_block")
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?.let(::parseArtifact)

        val deltasArray = root.get("deltas")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return null

        val deltas = deltasArray.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val fromTag = obj.stringOrNull("from_tag")?.trim().orEmpty()
            val fromNormSha256 = obj.stringOrNull("from_norm_sha256")?.trim()?.lowercase().orEmpty()
            val windowLog = obj.intOrNull("window_log") ?: return@mapNotNull null
            val patch = obj.get("patch")
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?.let(::parseArtifact)
                ?: return@mapNotNull null
            if (fromTag.isEmpty() ||
                !SHA256_HEX.matches(fromNormSha256) ||
                windowLog !in LibraryDelta.MIN_WINDOW_LOG..LibraryDelta.MAX_WINDOW_LOG
            ) {
                return@mapNotNull null
            }
            SelfUpdateDeltaEntry(
                fromTag = fromTag,
                fromNormSha256 = fromNormSha256,
                windowLog = windowLog,
                patch = patch
            )
        }

        return SelfUpdateDeltaManifest(
            schemaVersion = schemaVersion,
            algorithm = algorithm.uppercase(),
            targetTag = targetTag,
            targetApk = targetApk,
            targetSha256 = targetSha256,
            targetSize = targetSize,
            signatureBlock = signatureBlock,
            deltas = deltas
        )
    }

    /**
     * Selects the smallest usable self-update delta whose normalized source hash matches the
     * locally installed Wy Store APK and whose assets exist with exact sizes on [release].
     */
    fun match(
        manifest: SelfUpdateDeltaManifest,
        release: GitHubRelease,
        targetApkAsset: GitHubAsset,
        installedNormSha256: String,
        sourceApk: File,
        maxWindowLog: Int,
        maxBaseApkBytes: Long
    ): MatchedSelfUpdateDelta? {
        val signatureBlock = manifest.signatureBlock ?: return null
        if (manifest.deltas.isEmpty()) return null
        if (manifest.targetTag != release.tagName) return null
        if (manifest.targetSize <= 0L || manifest.targetSize != targetApkAsset.sizeBytes) return null
        val declaredAssetSha = targetApkAsset.digest
            ?.trim()
            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.lowercase()
        if (declaredAssetSha != null && declaredAssetSha != manifest.targetSha256) return null

        val normalizedInstalled = installedNormSha256.trim().lowercase()
        if (!SHA256_HEX.matches(normalizedInstalled)) return null
        val sourceSize = sourceApk.length()
        if (!sourceApk.isFile || sourceSize !in 1L..maxBaseApkBytes) return null

        val deltaAssets = release.supplementaryAssets + release.assets
        val sigAsset = deltaAssets.firstOrNull { asset ->
            asset.name == signatureBlock.name && asset.sizeBytes == signatureBlock.size
        } ?: return null

        return manifest.deltas
            .asSequence()
            .filter { entry ->
                entry.fromNormSha256 == normalizedInstalled &&
                    entry.windowLog in LibraryDelta.MIN_WINDOW_LOG..maxWindowLog &&
                    entry.patch.size < manifest.targetSize &&
                    signatureBlock.size < manifest.targetSize - entry.patch.size
            }
            .mapNotNull { entry ->
                val patchAsset = deltaAssets.firstOrNull { asset ->
                    asset.name == entry.patch.name && asset.sizeBytes == entry.patch.size
                } ?: return@mapNotNull null
                MatchedSelfUpdateDelta(
                    manifest = manifest,
                    entry = entry,
                    signatureBlock = signatureBlock,
                    patchAsset = patchAsset.copy(digest = "sha256:${entry.patch.sha256}"),
                    sigAsset = sigAsset.copy(digest = "sha256:${signatureBlock.sha256}"),
                    sourceApk = sourceApk
                )
            }
            .minByOrNull { it.totalDownloadBytes }
    }

    private fun parseArtifact(obj: JsonObject): SelfUpdateDeltaArtifact? {
        val name = obj.stringOrNull("name")?.trim().orEmpty()
        val sha256 = obj.stringOrNull("sha256")?.trim()?.lowercase().orEmpty()
        val size = obj.longOrNull("size") ?: return null
        if (name.isEmpty() || name.contains('/') || name.contains('\\') || !SHA256_HEX.matches(sha256) || size <= 0L) {
            return null
        }
        return SelfUpdateDeltaArtifact(name = name, sha256 = sha256, size = size)
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        runCatching {
            get(key)?.takeIf { it.isJsonPrimitive }?.asString
        }.getOrNull()

    private fun JsonObject.intOrNull(key: String): Int? =
        runCatching { get(key)?.takeUnless { it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(key: String): Long? =
        runCatching { get(key)?.takeUnless { it.isJsonNull }?.asLong }.getOrNull()
}
