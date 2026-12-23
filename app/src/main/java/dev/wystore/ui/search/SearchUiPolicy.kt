package dev.wystore.ui.search

import dev.wystore.data.CuratedCategories
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubCategories
import dev.wystore.data.GitHubRepository
import dev.wystore.data.GitHubRepositoryParser
import dev.wystore.data.ManagedSource
import dev.wystore.data.SearchSectionOrder
import dev.wystore.data.SearchSources
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.data.fdroid.FDroidCategorySummary

/** One selectable item inside the Search category dropdown. */
data class SearchCategoryOption(
    val slug: String,
    val title: String,
    val titleRes: Int? = null,
    val fdroidCategoryName: String? = null
)

/**
 * Pure decision logic for the Search screen: source and category dropdown options, inline GitHub
 * repository detection, category matching across sources, and compact GitHub section presentation.
 */
object SearchUiPolicy {

    /**
     * Sources offered in the Source dropdown, hiding any catalogue disabled in settings.
     * When only RuStore remains enabled, returns `[SearchSources.RUSTORE]`.
     */
    fun availableSources(
        githubEnabled: Boolean,
        libraryEnabled: Boolean,
        fdroidEnabled: Boolean
    ): List<SearchSources> {
        val secondaryCount = listOf(githubEnabled, libraryEnabled, fdroidEnabled).count { it }
        if (secondaryCount == 0) return listOf(SearchSources.RUSTORE)
        return SearchSources.entries.filter { option ->
            when (option) {
                SearchSources.ALL -> true
                SearchSources.RUSTORE -> true
                SearchSources.GITHUB -> githubEnabled
                SearchSources.WY_STORE -> libraryEnabled
                SearchSources.FDROID -> fdroidEnabled
            }
        }
    }

    /**
     * Detects when the user pasted or typed a GitHub repository reference (`owner/repo` or a
     * `https://github.com/owner/repo...` URL) so Search can offer a one-tap add banner directly
     * under the search capsule.
     */
    fun detectGitHubRepository(input: String, githubEnabled: Boolean): GitHubRepository? {
        if (!githubEnabled) return null
        val trimmed = input.trim()
        if (trimmed.isEmpty() || !trimmed.contains('/')) return null
        return GitHubRepositoryParser.parseOrNull(trimmed)
    }

    /**
     * Shows the compact "+ Add GitHub repo" trigger only when GitHub is explicitly focused,
     * unless an inline repo-add banner is already displayed for the input.
     */
    fun showCompactAddGitHubTrigger(
        sources: SearchSources,
        @Suppress("UNUSED_PARAMETER") queryText: String,
        @Suppress("UNUSED_PARAMETER") selectedCategorySlug: String?,
        detectedRepo: GitHubRepository?,
        githubEnabled: Boolean
    ): Boolean {
        if (!githubEnabled || detectedRepo != null) return false
        return sources == SearchSources.GITHUB
    }

    /**
     * Builds the Category dropdown list from the curated/catalogue sections plus any additional
     * F-Droid categories when F-Droid is enabled and included in the active source filter.
     */
    fun categoryOptions(
        categories: List<StoreCategory>,
        fdroidCategories: List<FDroidCategorySummary> = emptyList(),
        sources: SearchSources = SearchSources.ALL,
        fdroidEnabled: Boolean = true,
        libraryEnabled: Boolean = true
    ): List<SearchCategoryOption> {
        val result = LinkedHashMap<String, SearchCategoryOption>()
        val base = if (categories.isNotEmpty()) {
            categories
        } else {
            CuratedCategories.ALL.map { it.toStoreCategory() }
        }
        for (cat in base) {
            if (cat.slug == "wy-foreign" && !libraryEnabled) continue
            if (cat.slug == "wy-github" || cat.slug == "wy-all-apps" || cat.slug == "all") continue
            val fdroidName = CuratedCategories.fdroidCategoriesFor(cat.slug).firstOrNull()
            result.putIfAbsent(
                cat.slug,
                SearchCategoryOption(
                    slug = cat.slug,
                    title = cat.title,
                    titleRes = cat.titleRes,
                    fdroidCategoryName = fdroidName
                )
            )
        }
        if (fdroidEnabled && sources.includesFDroid) {
            for (summary in fdroidCategories) {
                val mappedSlug = CuratedCategories.slugForFDroidCategory(summary.id)
                val existing = result[mappedSlug]
                if (existing != null) {
                    if (existing.fdroidCategoryName == null) {
                        result[mappedSlug] = existing.copy(fdroidCategoryName = summary.id)
                    }
                } else {
                    result.putIfAbsent(
                        mappedSlug,
                        SearchCategoryOption(
                            slug = mappedSlug,
                            title = summary.id,
                            titleRes = null,
                            fdroidCategoryName = summary.id
                        )
                    )
                }
            }
        }
        return result.values.toList()
    }

    /**
     * Resolves an optional F-Droid category name for the selected Search category slug so callers
     * can trigger `searchFDroid(query, fdroidCategory)` when filtering by category.
     */
    fun fdroidCategoryForSlug(
        selectedCategorySlug: String?,
        options: List<SearchCategoryOption> = emptyList()
    ): String? {
        val slug = selectedCategorySlug?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        options.firstOrNull { it.slug.equals(slug, ignoreCase = true) }?.fdroidCategoryName?.let { return it }
        return CuratedCategories.fdroidCategoriesFor(slug).firstOrNull()
    }

    /**
     * Checks whether [app] belongs to [selectedCategorySlug] across RuStore, Wy Store Library,
     * and F-Droid category naming schemes.
     */
    fun matchesCategory(app: StoreApp, selectedCategorySlug: String?): Boolean {
        val slug = selectedCategorySlug?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        if (slug == "all") return true
        if (slug == "wy-foreign") return app.source == ManagedSource.WY_STORE

        val curated = CuratedCategories.find(slug)
        if (curated != null) {
            if (curated.packages.isNotEmpty() && app.packageName in curated.packages) return true
            val sourceSlugs = curated.sourceSlugs.mapTo(hashSetOf()) { it.lowercase() }
            if (app.categories.any { it.trim().lowercase() in sourceSlugs }) return true
        }

        val normalizedAppCategories = app.categories.mapTo(hashSetOf()) { it.trim().lowercase() }
        if (slug in normalizedAppCategories) return true

        val mappedFDroid = CuratedCategories.fdroidCategoriesFor(slug).mapTo(hashSetOf()) { it.lowercase() }
        if (mappedFDroid.isNotEmpty() && normalizedAppCategories.any { it in mappedFDroid }) return true

        return app.categories.any { CuratedCategories.slugForFDroidCategory(it).equals(slug, ignoreCase = true) }
    }

    /**
     * Filters GitHub catalogue entries for a selected category (and optional query) so picking a
     * category in Search surfaces matching open-source apps immediately.
     */
    fun filterGitHubForCategory(
        catalog: List<GitHubCatalogEntry>,
        selectedCategorySlug: String?,
        query: String = ""
    ): List<GitHubCatalogEntry> {
        val slug = selectedCategorySlug?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "all" }
            ?: return emptyList()
        val mapped = CuratedCategories.githubCategoriesFor(slug).mapTo(hashSetOf()) { it.lowercase() }
        val allowed = mapped + slug
        val needle = query.trim().lowercase()
        return catalog.filter { entry ->
            val categoryMatch = entry.categories.any { it.trim().lowercase() in allowed }
            if (!categoryMatch) return@filter false
            if (needle.isEmpty()) return@filter true
            entry.title.contains(needle, ignoreCase = true) ||
                entry.slug.contains(needle, ignoreCase = true) ||
                entry.summary.contains(needle, ignoreCase = true) ||
                entry.summaryEn?.contains(needle, ignoreCase = true) == true
        }
    }

    /**
     * True when GitHub results should render as a compact, collapsible secondary section beneath
     * primary store results rather than a full expanded catalogue list.
     */
    fun useCompactGitHubSection(
        sources: SearchSources,
        sectionOrder: SearchSectionOrder,
        primaryApps: List<StoreApp>
    ): Boolean =
        sources == SearchSources.ALL &&
            sectionOrder == SearchSectionOrder.PRIMARY_FIRST &&
            primaryApps.isNotEmpty()

    /**
     * Distinguishes a malformed URL or repo-slug attempt from a plain keyword query inside the
     * Add-or-Search GitHub popup so plain keywords offer catalogue search instead of a red URL error.
     */
    fun looksLikeGitHubUrlOrSlug(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.contains("://") ||
            trimmed.startsWith("github.com", ignoreCase = true) ||
            trimmed.startsWith("www.github.com", ignoreCase = true) ||
            trimmed.startsWith("m.github.com", ignoreCase = true) ||
            (trimmed.contains('/') && !trimmed.any { it.isWhitespace() })
    }

    /**
     * Live matches shown inside the Add-or-Search GitHub popup when the user enters a keyword
     * instead of a direct `owner/repo` or GitHub URL. Merges [catalog] with [savedRepositories]
     * without duplicating slugs and caps the list to [limit] entries so large catalogues stay fast.
     */
    fun githubDialogSuggestions(
        query: String,
        catalog: List<GitHubCatalogEntry>,
        savedRepositories: List<GitHubRepository> = emptyList(),
        limit: Int = 6
    ): List<GitHubCatalogEntry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val seenSlugs = LinkedHashSet<String>()
        val pool = ArrayList<GitHubCatalogEntry>(catalog.size + savedRepositories.size)
        for (entry in catalog) {
            if (seenSlugs.add(entry.slug.lowercase())) {
                pool.add(entry)
            }
        }
        for (repo in savedRepositories) {
            if (seenSlugs.add(repo.displayName.lowercase())) {
                pool.add(
                    GitHubCatalogEntry(
                        repository = repo,
                        title = repo.name,
                        publisher = repo.owner,
                        summary = "",
                        curated = false
                    )
                )
            }
        }
        return pool
            .filter { entry ->
                entry.title.lowercase().contains(needle) ||
                    entry.slug.lowercase().contains(needle) ||
                    entry.repository.name.lowercase().contains(needle) ||
                    entry.repository.owner.lowercase().contains(needle) ||
                    entry.publisher.lowercase().contains(needle) ||
                    entry.packageName?.lowercase()?.contains(needle) == true ||
                    entry.alternatePackageNames.any { it.lowercase().contains(needle) } ||
                    entry.summary.lowercase().contains(needle) ||
                    entry.summaryEn.orEmpty().lowercase().contains(needle) ||
                    entry.categories.any { GitHubCategories.matches(it, needle) }
            }
            .sortedWith(
                compareByDescending<GitHubCatalogEntry> {
                    it.slug.equals(needle, ignoreCase = true) ||
                        it.title.equals(needle, ignoreCase = true) ||
                        it.repository.name.equals(needle, ignoreCase = true)
                }
                    .thenByDescending {
                        it.title.startsWith(needle, ignoreCase = true) ||
                            it.repository.name.startsWith(needle, ignoreCase = true)
                    }
                    .thenByDescending { it.curated }
                    .thenBy { it.title.lowercase() }
            )
            .take(limit)
    }
}
