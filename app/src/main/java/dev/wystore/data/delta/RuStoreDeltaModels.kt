package dev.wystore.data.delta

import dev.wystore.data.DownloadArtifact

data class RuStoreDownloadFileInfo(
    val url: String,
    val size: Long,
    val hash: String?
)

data class RuStoreDeltaInfo(
    val url: String,
    val size: Long,
    val hash: String?,
    val algorithm: String,
    val finalApkHash: String?,
    val normApkHash: String?
)

data class RuStoreSignatureBlockInfo(
    val url: String,
    val size: Long,
    val hash: String?
)

data class RuStoreDownloadOption(
    val fileInfo: RuStoreDownloadFileInfo,
    val deltaInfo: RuStoreDeltaInfo? = null,
    val signatureBlockInfo: RuStoreSignatureBlockInfo? = null
) {
    /**
     * True when RuStore returned a ZSTD delta patch plus a separate APK signing block that is
     * strictly smaller than fetching the full artifact.
     */
    fun hasUsableZstdDelta(): Boolean {
        val delta = deltaInfo ?: return false
        val sig = signatureBlockInfo ?: return false
        if (!delta.algorithm.equals(ALGORITHM_ZSTD, ignoreCase = true)) return false
        if (delta.url.isBlank() || sig.url.isBlank()) return false
        if (delta.finalApkHash.isNullOrBlank()) return false
        if (delta.size <= 0L || sig.size <= 0L || fileInfo.size <= 0L) return false
        return delta.size + sig.size < fileInfo.size
    }

    companion object {
        const val ALGORITHM_ZSTD = "ZSTD"
    }
}

data class RuStoreDownloadPlan(
    val appId: Long,
    val versionCode: Long,
    val versionId: Long? = null,
    val downloads: List<RuStoreDownloadOption>,
    val fromV5: Boolean = true,
    val v5FallbackReason: String? = null
) {
    fun toFullArtifacts(): List<DownloadArtifact> = downloads.map { option ->
        DownloadArtifact(
            url = option.fileInfo.url,
            sizeBytes = option.fileInfo.size,
            sourceHash = option.fileInfo.hash
        )
    }
}

data class RuStoreSuggestion(
    val text: String,
    val textMarked: String? = null,
    val packageName: String? = null,
    val iconUrl: String? = null,
    val versionId: Long? = null
)

data class RuStoreBatchUpdate(
    val appId: Long,
    val packageName: String,
    val appName: String,
    val shortDescription: String,
    val categories: List<String>,
    val iconUrl: String?,
    val versionCode: Long,
    val signatures: List<String>,
    val updatedAt: String?
)
