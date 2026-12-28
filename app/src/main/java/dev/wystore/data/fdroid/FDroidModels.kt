package dev.wystore.data.fdroid

import dev.wystore.data.AppChangelog
import dev.wystore.data.AppSourceLinks
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreApp
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Localized text map from an F-Droid `index-v2.json` field, e.g. `{"en-US": "...", "ru-RU": "..."}`.
 */
data class FDroidLocalizedText(val values: Map<String, String>) {
    val isEmpty: Boolean get() = values.isEmpty()

    /**
     * Resolves the best translation using the fallback order:
     * requested exact locale -> requested language -> `en-US` -> `en` -> first non-blank entry.
     */
    fun resolve(preferredLocale: String = "en-US"): String? {
        if (values.isEmpty()) return null
        val normalizedMap = LinkedHashMap<String, String>(values.size)
        for ((key, value) in values) {
            if (value.isNotBlank()) normalizedMap[normalizeTag(key)] = value
        }
        if (normalizedMap.isEmpty()) return null

        val wanted = normalizeTag(preferredLocale)
        if (wanted.isNotEmpty()) {
            normalizedMap[wanted]?.let { return it }
            val wantedLang = wanted.substringBefore('-')
            normalizedMap[wantedLang]?.let { return it }
            normalizedMap.entries.firstOrNull { it.key.substringBefore('-') == wantedLang }?.let { return it.value }
        }
        normalizedMap["en-us"]?.let { return it }
        normalizedMap["en"]?.let { return it }
        normalizedMap.entries.firstOrNull { it.key.substringBefore('-') == "en" }?.let { return it.value }
        return normalizedMap.values.firstOrNull()
    }

    fun allValues(): Collection<String> = values.values

    companion object {
        val EMPTY = FDroidLocalizedText(emptyMap())

        internal fun normalizeTag(tag: String): String =
            tag.trim().replace('_', '-').lowercase()
    }
}

/** Repository-level metadata parsed from the `repo` block of `index-v2.json`. */
data class FDroidRepoMetadata(
    val name: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
    val description: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
    val address: String? = null,
    val timestamp: Long = 0L
)

/** One installable APK version from `packages.<pkg>.versions.<hash>`. */
data class FDroidVersion(
    val versionCode: Long,
    val versionName: String,
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
    val maxSdk: Int? = null,
    val nativeCode: List<String> = emptyList(),
    val signerSha256: Set<String> = emptySet(),
    val hasMultipleSigners: Boolean = false,
    val addedMillis: Long = 0L,
    val antiFeatures: Set<String> = emptySet(),
    val whatsNew: FDroidLocalizedText = FDroidLocalizedText.EMPTY
)

/** One application entry from `packages.<pkg>` in an F-Droid v2 index. */
data class FDroidPackage(
    val packageName: String,
    val repoId: String,
    val repoName: String,
    val repoBaseUrl: String,
    val name: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
    val summary: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
    val description: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
    val categories: List<String> = emptyList(),
    val iconPaths: Map<String, String> = emptyMap(),
    val authorName: String? = null,
    val license: String? = null,
    val webSite: String? = null,
    val sourceCode: String? = null,
    val issueTracker: String? = null,
    val addedMillis: Long = 0L,
    val lastUpdatedMillis: Long = 0L,
    val versions: List<FDroidVersion> = emptyList()
) {
    fun localizedName(locale: String = "en-US"): String =
        name.resolve(locale) ?: packageName

    fun localizedSummary(locale: String = "en-US"): String =
        summary.resolve(locale).orEmpty()

    fun localizedDescription(locale: String = "en-US"): String =
        description.resolve(locale).orEmpty()

    fun iconUrl(locale: String = "en-US"): String? {
        if (iconPaths.isEmpty()) return null
        val path = FDroidLocalizedText(iconPaths).resolve(locale) ?: return null
        return runCatching { FDroidRepositoryUrlPolicy.resolveRelativeUrl(repoBaseUrl, path) }.getOrNull()
    }

    /**
     * Converts this F-Droid entry into a [StoreApp] for unified display once the caller provides
     * the target [ManagedSource] (e.g. `ManagedSource.FDROID` after Wave 1 enum integration).
     */
    fun toStoreApp(
        source: ManagedSource,
        locale: String = "en-US",
        selectedVersion: FDroidVersion? = versions.firstOrNull()
    ): StoreApp {
        val updated = lastUpdatedMillis.takeIf { it > 0L }?.let(::formatIsoDate)
        val notes = selectedVersion?.whatsNew?.resolve(locale)
        return StoreApp(
            appId = null,
            packageName = packageName,
            name = localizedName(locale),
            publisher = authorName?.takeIf { it.isNotBlank() } ?: repoName,
            categories = categories,
            shortDescription = localizedSummary(locale),
            fullDescription = localizedDescription(locale).ifBlank { localizedSummary(locale) },
            iconUrl = iconUrl(locale),
            screenshots = emptyList(),
            rating = null,
            ratingCount = null,
            downloadsText = null,
            versionName = selectedVersion?.versionName.orEmpty(),
            versionCode = selectedVersion?.versionCode ?: 0L,
            updatedAt = updated,
            sizeBytes = selectedVersion?.sizeBytes ?: 0L,
            minAndroidVersion = null,
            minSdkVersion = selectedVersion?.minSdk,
            signatureHint = selectedVersion?.signerSha256?.singleOrNull(),
            sourceVersionId = null,
            changelog = notes?.let { AppChangelog(selectedVersion.versionName, updated, it) },
            source = source,
            availableSources = setOf(source),
            installationAvailable = selectedVersion != null,
            upstreamUrl = sourceCode ?: webSite,
            sourcePageUrl = AppSourceLinks.fdroidPage(
                packageName = packageName,
                repoId = repoId,
                repoBaseUrl = repoBaseUrl,
                webSite = webSite,
                sourceCode = sourceCode
            )
        )
    }

    private companion object {
        val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC)

        fun formatIsoDate(epochMillis: Long): String =
            DATE_FORMATTER.format(Instant.ofEpochMilli(epochMillis))
    }
}

/** Parsed F-Droid v2 repository index. */
data class FDroidIndex(
    val repo: FDroidRepoMetadata,
    val packages: Map<String, FDroidPackage>
)

/** Category with the number of packages belonging to it across enabled repositories. */
data class FDroidCategorySummary(
    val id: String,
    val count: Int
)

/** Available update for an installed package from an F-Droid repository. */
data class FDroidUpdateCandidate(
    val pkg: FDroidPackage,
    val installedVersionCode: Long,
    val availableVersion: FDroidVersion
)
