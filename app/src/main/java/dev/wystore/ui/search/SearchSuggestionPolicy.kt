package dev.wystore.ui.search

import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.ManagedSource
import dev.wystore.data.SearchSources
import dev.wystore.data.delta.RuStoreSuggestion
import dev.wystore.data.fdroid.FDroidPackage
import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibraryCatalogPolicy

/**
 * One item shown in the live search suggestions dropdown.
 *
 * Represents either a direct app/repository match from an enabled catalogue ([ManagedSource.RUSTORE],
 * [ManagedSource.WY_STORE], [ManagedSource.GITHUB], or [ManagedSource.FDROID] including IzzyOnDroid
 * and custom F-Droid repositories), or a plain-text query completion ([source] == null).
 */
data class SearchSuggestion(
    val text: String,
    val packageName: String? = null,
    val iconUrl: String? = null,
    val source: ManagedSource? = null,
    /** Specific repository name when more precise than [source], e.g. "IzzyOnDroid". */
    val sourceLabel: String? = null,
    val githubEntry: GitHubCatalogEntry? = null
) {
    val opensDirectDetails: Boolean
        get() = githubEntry != null || (!packageName.isNullOrBlank() && source != null)
}

/**
 * Pure gating, ranking, interleaving, and deduplication rules for live search suggestions across
 * RuStore, Wy Store Library, GitHub, and cached F-Droid / IzzyOnDroid catalogues.
 */
internal object SearchSuggestionPolicy {
    const val MIN_QUERY_LENGTH = 2
    const val DEBOUNCE_MS = 220L
    const val RUSTORE_INITIAL_WAIT_MS = 300L
    const val RUSTORE_MAX_WAIT_MS = 2_500L
    const val MAX_SUGGESTIONS = 6

    private const val RANK_EXACT = 0
    private const val RANK_PREFIX = 1
    private const val RANK_CONTAINS = 2
    private const val RANK_PLAIN_TEXT = 3
    private const val RANK_OTHER = 4

    private data class RankedCandidate(
        val suggestion: SearchSuggestion,
        val aliases: List<String> = emptyList()
    )

    fun hasActiveSource(
        sources: SearchSources,
        libraryEnabled: Boolean = true,
        githubEnabled: Boolean = true,
        fdroidEnabled: Boolean = true
    ): Boolean =
        sources.includesRuStore ||
            (sources.includesLibrary && libraryEnabled) ||
            (sources.includesGitHub && githubEnabled) ||
            (sources.includesFDroid && fdroidEnabled)

    fun shouldFetch(query: String, hasActiveSources: Boolean): Boolean =
        hasActiveSources && query.trim().length >= MIN_QUERY_LENGTH

    fun normalizeSuggestions(
        raw: List<RuStoreSuggestion>,
        maxCount: Int = MAX_SUGGESTIONS
    ): List<RuStoreSuggestion> {
        if (raw.isEmpty() || maxCount <= 0) return emptyList()
        val seenPackages = HashSet<String>()
        val seenTexts = HashSet<String>()
        val result = ArrayList<RuStoreSuggestion>(minOf(raw.size, maxCount))
        for (item in raw) {
            val cleanText = item.text.trim()
            if (cleanText.isEmpty()) continue
            val cleanPkg = item.packageName?.trim()?.takeIf { it.isNotEmpty() }
            val textKey = cleanText.lowercase()
            if (cleanPkg != null) {
                if (!seenPackages.add(cleanPkg.lowercase())) continue
                seenTexts.add(textKey)
            } else {
                if (!seenTexts.add(textKey)) continue
            }
            result.add(item.copy(text = cleanText, packageName = cleanPkg))
            if (result.size >= maxCount) break
        }
        return result
    }

    /**
     * Merges live suggestions from all active sources, preferring higher-relevance direct app
     * matches (including localized title aliases) over plain-text completions, interleaving across
     * sources within the same match tier so no single catalogue starves the others, and
     * deduplicating by package name / GitHub slug / plain-text query.
     */
    fun mergeSuggestions(
        query: String,
        ruStore: List<RuStoreSuggestion> = emptyList(),
        library: List<LibraryCard> = emptyList(),
        github: List<GitHubCatalogEntry> = emptyList(),
        fdroid: List<FDroidPackage> = emptyList(),
        locale: String = "en-US",
        maxCount: Int = MAX_SUGGESTIONS
    ): List<SearchSuggestion> {
        if (maxCount <= 0) return emptyList()
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()

        val libraryItems = library.mapNotNull { card ->
            val app = LibraryCatalogPolicy.cardToApp(card, locale)
            val cleanName = app.name.trim()
            val cleanPkg = card.packageName.trim().takeIf { it.isNotEmpty() }
            if (cleanName.isEmpty() || cleanPkg == null) return@mapNotNull null
            val aliases = buildList {
                add(card.title)
                card.locales.values.forEach { add(it.title) }
            }
            RankedCandidate(
                suggestion = SearchSuggestion(
                    text = cleanName,
                    packageName = cleanPkg,
                    iconUrl = card.iconUrl?.trim()?.takeIf { it.isNotEmpty() },
                    source = ManagedSource.WY_STORE
                ),
                aliases = aliases
            )
        }

        val ruStoreApps = mutableListOf<RankedCandidate>()
        val ruStoreTexts = mutableListOf<RankedCandidate>()
        for (item in ruStore) {
            val cleanText = item.text.trim()
            if (cleanText.isEmpty()) continue
            val cleanPkg = item.packageName?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanPkg != null) {
                ruStoreApps.add(
                    RankedCandidate(
                        SearchSuggestion(
                            text = cleanText,
                            packageName = cleanPkg,
                            iconUrl = item.iconUrl?.trim()?.takeIf { it.isNotEmpty() },
                            source = ManagedSource.RUSTORE
                        )
                    )
                )
            } else {
                ruStoreTexts.add(
                    RankedCandidate(
                        SearchSuggestion(
                            text = cleanText,
                            packageName = null,
                            iconUrl = null,
                            source = null
                        )
                    )
                )
            }
        }

        val githubItems = github.mapNotNull { entry ->
            val cleanTitle = entry.title.trim()
            if (cleanTitle.isEmpty()) return@mapNotNull null
            RankedCandidate(
                suggestion = SearchSuggestion(
                    text = cleanTitle,
                    packageName = entry.packageName?.trim()?.takeIf { it.isNotEmpty() },
                    iconUrl = entry.iconUrl,
                    source = ManagedSource.GITHUB,
                    githubEntry = entry
                ),
                aliases = listOf(entry.repository.name, entry.slug)
            )
        }

        val fdroidItems = fdroid.mapNotNull { pkg ->
            val cleanName = pkg.localizedName(locale).trim()
            val cleanPkg = pkg.packageName.trim().takeIf { it.isNotEmpty() }
            if (cleanName.isEmpty() || cleanPkg == null) return@mapNotNull null
            RankedCandidate(
                suggestion = SearchSuggestion(
                    text = cleanName,
                    packageName = cleanPkg,
                    iconUrl = pkg.iconUrl(locale),
                    source = ManagedSource.FDROID,
                    sourceLabel = pkg.repoName.trim().takeIf { it.isNotEmpty() }
                ),
                aliases = pkg.name.allValues().toList()
            )
        }

        val sourceBuckets = listOf(libraryItems, ruStoreApps, githubItems, fdroidItems, ruStoreTexts)
        val seenPackages = HashSet<String>()
        val seenGitHubSlugs = HashSet<String>()
        val seenPlainTexts = HashSet<String>()
        val result = ArrayList<SearchSuggestion>(maxCount)

        for (tier in RANK_EXACT..RANK_OTHER) {
            if (result.size >= maxCount) break
            val queues = sourceBuckets.mapNotNull { bucket ->
                val matching = bucket.filter { matchRank(it, needle) == tier }
                if (matching.isEmpty()) null else ArrayDeque(matching)
            }
            while (result.size < maxCount) {
                var addedAny = false
                for (queue in queues) {
                    if (result.size >= maxCount) break
                    while (queue.isNotEmpty()) {
                        val candidate = queue.removeFirst().suggestion
                        if (accept(candidate, seenPackages, seenGitHubSlugs, seenPlainTexts)) {
                            result.add(candidate)
                            addedAny = true
                            break
                        }
                    }
                }
                if (!addedAny) break
            }
        }
        return result
    }

    private fun accept(
        candidate: SearchSuggestion,
        seenPackages: MutableSet<String>,
        seenGitHubSlugs: MutableSet<String>,
        seenPlainTexts: MutableSet<String>
    ): Boolean {
        val textKey = candidate.text.lowercase()
        val pkgKey = candidate.packageName?.lowercase()
        val slugKey = candidate.githubEntry?.slug?.lowercase()
        return if (candidate.opensDirectDetails) {
            if (pkgKey != null && pkgKey in seenPackages) return false
            if (slugKey != null && slugKey in seenGitHubSlugs) return false
            if (pkgKey != null) seenPackages.add(pkgKey)
            if (slugKey != null) seenGitHubSlugs.add(slugKey)
            seenPlainTexts.add(textKey)
            true
        } else {
            seenPlainTexts.add(textKey)
        }
    }

    private fun matchRank(candidate: RankedCandidate, needle: String): Int {
        val item = candidate.suggestion
        if (!item.opensDirectDetails) return RANK_PLAIN_TEXT
        val pkgLower = item.packageName?.lowercase()
        val names = buildList(candidate.aliases.size + 1) {
            add(item.text.lowercase())
            for (alias in candidate.aliases) {
                val trimmed = alias.trim().lowercase()
                if (trimmed.isNotEmpty()) add(trimmed)
            }
        }

        if (pkgLower == needle || names.any { it == needle }) {
            return RANK_EXACT
        }
        if (names.any { it.startsWith(needle) }) {
            return RANK_PREFIX
        }
        if (pkgLower?.contains(needle) == true || names.any { it.contains(needle) }) {
            return RANK_CONTAINS
        }
        return RANK_OTHER
    }
}
