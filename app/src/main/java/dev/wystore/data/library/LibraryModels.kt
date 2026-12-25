package dev.wystore.data.library

data class LibraryCatalog(val cards: List<LibraryCard>)
data class LibrarySearchText(val title: String, val shortDescription: String)
data class LibraryCard(
    val packageName: String, val title: String, val developer: String,
    val iconUrl: String?, val foreignCategory: Boolean,
    val locales: Map<String, LibrarySearchText>,
    val categories: List<String> = emptyList()
)
data class LibraryIndex(val applications: Map<String, LibraryApplication>)
class LibraryApplicationMissing(val packageName: String) : IllegalStateException("Application absent from library: $packageName")
data class LibraryApplication(
    val packageName: String, val name: String, val defaultVariant: String,
    val variants: List<LibraryVariant>, val artifacts: Map<String, LibraryArtifact>,
    val publication: LibraryPublication,
    val deltas: List<LibraryDelta> = emptyList()
)
data class LibraryArtifact(val name: String, val sha256: String, val size: Long, val url: String)
data class LibraryDelta(
    val algorithm: String,
    val windowLog: Int,
    val fromVersionCode: Long,
    val fromNormSha256: String,
    val toArtifact: String,
    val patch: LibraryArtifact,
    val signatureBlock: LibraryArtifact
) {
    val totalDownloadBytes: Long get() = patch.size + signatureBlock.size

    fun isUsable(
        targetArtifactSize: Long,
        maxWindowLog: Int = MAX_WINDOW_LOG
    ): Boolean {
        val cappedWindowLog = maxWindowLog.coerceAtMost(MAX_WINDOW_LOG)
        return algorithm.equals(ALGORITHM_ZSTD, ignoreCase = true) &&
            windowLog in MIN_WINDOW_LOG..cappedWindowLog &&
            patch.size > 0L &&
            signatureBlock.size > 0L &&
            targetArtifactSize > 0L &&
            totalDownloadBytes < targetArtifactSize
    }

    companion object {
        const val ALGORITHM_ZSTD = "ZSTD"
        const val MIN_WINDOW_LOG = 10
        const val MAX_WINDOW_LOG = 30
    }
}
data class LibraryPublication(
    val tag: String, val releaseUrl: String,
    val catalog: LibraryArtifact, val compatManifest: LibraryArtifact
)
data class LibraryMember(val artifact: String, val originalName: String, val role: String, val split: String)
data class LibraryVariant(
    val id: String, val versionCode: Long, val versionName: String,
    val certificates: Set<String>, val certificateScopeSdk: Int?,
    val compatibility: LibraryCompatibility, val files: List<LibraryMember>,
    val profileFingerprint: String
)
data class LibraryCompatibility(
    val minSdk: Int, val abis: List<String>, val nativeAbis: Set<String>,
    val density: Int, val locale: String, val languages: Set<String>,
    val requiredFeatures: Set<String>, val glEsVersion: Int,
    val requiredSplitTypes: Set<String>, val providedSplitTypes: Set<String>,
    val usesSplits: Set<String>,
    val maxSdk: Int? = null
)
data class LibraryMetadata(
    val packageName: String, val locales: Map<String, LibraryLocale>
) {
    fun localized(locale: String): LibraryLocale {
        val wanted = locale.trim().replace('-', '_').lowercase()
        val wantedLang = wanted.substringBefore('_')
        return locales[locale]
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').equals(wanted, ignoreCase = true) }?.value
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').substringBefore('_').equals(wantedLang, ignoreCase = true) }?.value
            ?: locales["en_US"]
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').substringBefore('_').equals("en", ignoreCase = true) }?.value
            ?: locales.values.first()
    }
}
data class LibraryLocale(
    val title: String, val developer: String, val description: String,
    val shortDescription: String, val versionName: String?, val updatedDate: String?,
    val changelog: String?, val iconUrl: String?, val screenshots: List<String>,
    val playUrl: String?
)
enum class LibraryRefreshKind { NETWORK, HTTP, FORMAT }
data class LibraryRefreshError(val kind: LibraryRefreshKind, val cause: Exception)
data class LibraryRead<T>(
    val value: T,
    val stale: Boolean = false,
    val error: LibraryRefreshError? = null,
    val checkedAtMillis: Long? = null
) {
    fun requireFresh(): T { error?.let { throw it.cause }; return value }
}
