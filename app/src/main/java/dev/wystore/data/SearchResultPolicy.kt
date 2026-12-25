package dev.wystore.data

/**
 * Which result group should lead on the Search screen when both primary catalogue apps (RuStore /
 * Wy Store Library) and GitHub repositories match a query.
 */
enum class SearchSectionOrder {
    PRIMARY_FIRST,
    GITHUB_FIRST
}

/**
 * Ordering and merging rules for search results, kept out of the ViewModel so they can be tested
 * without an Android runtime.
 */
object SearchResultPolicy {

    /**
     * Moves an exact package-name match to the front.
     *
     * The source ranks by relevance to the typed text, so searching for a package id can leave the
     * package itself below similarly named apps. Only queries that look like a package id are
     * considered, and only an exact (case-insensitive) match is promoted.
     */
    fun promoteExactPackage(page: SearchPage, query: String): SearchPage {
        val trimmed = query.trim()
        if (!trimmed.contains('.') || page.apps.isEmpty()) return page
        val index = page.apps.indexOfFirst { it.packageName.equals(trimmed, ignoreCase = true) }
        if (index <= 0) return page
        val reordered = page.apps.toMutableList().apply { add(0, removeAt(index)) }
        return page.copy(apps = reordered)
    }

    /**
     * Appends a newly fetched page, keeping the order and dropping repeats. Sources can return the
     * same app on consecutive pages while the catalogue shifts under paging.
     */
    fun appendPage(current: SearchPage, next: SearchPage): SearchPage = next.copy(
        apps = (current.apps + next.apps).distinctBy { it.packageName },
        total = next.total ?: current.total
    )

    /** True when the source has nothing further to give for this query. */
    fun isExhausted(page: SearchPage): Boolean {
        val total = page.total ?: return false
        return page.apps.size >= total
    }

    /**
     * Decides whether primary catalogue results (RuStore / Wy Store) or GitHub repositories should
     * appear first when searching.
     *
     * Broad queries like "музыка" or "браузер" match dozens of curated GitHub entries. Showing the
     * whole GitHub block above RuStore buried the primary store results. GitHub only leads when the
     * user explicitly scopes to GitHub, has no primary results, or typed an explicit GitHub
     * reference (`owner/repo`, GitHub URL, or exact GitHub title/slug when no primary app matches
     * exactly).
     */
    fun sectionOrder(
        query: String,
        sources: SearchSources,
        primaryApps: List<StoreApp>,
        githubEntries: List<GitHubCatalogEntry>
    ): SearchSectionOrder {
        if (sources == SearchSources.GITHUB) return SearchSectionOrder.GITHUB_FIRST
        if (githubEntries.isEmpty()) return SearchSectionOrder.PRIMARY_FIRST
        if (primaryApps.isEmpty()) return SearchSectionOrder.GITHUB_FIRST

        val trimmed = query.trim()
        if (trimmed.contains('/') || trimmed.startsWith("https://github.com/", ignoreCase = true)) {
            return SearchSectionOrder.GITHUB_FIRST
        }
        val primaryHasExact = primaryApps.any {
            it.packageName.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
        }
        if (primaryHasExact) return SearchSectionOrder.PRIMARY_FIRST

        val githubHasExact = githubEntries.any {
            it.slug.equals(trimmed, ignoreCase = true) ||
                it.title.equals(trimmed, ignoreCase = true) ||
                it.repository.name.equals(trimmed, ignoreCase = true) ||
                it.packageName.equals(trimmed, ignoreCase = true) ||
                it.alternatePackageNames.any { alt -> alt.equals(trimmed, ignoreCase = true) }
        }
        return if (githubHasExact) SearchSectionOrder.GITHUB_FIRST else SearchSectionOrder.PRIMARY_FIRST
    }

    /**
     * Deduplicates and caps GitHub results when combined with primary store results in "All"
     * search so a broad keyword cannot flood the screen with dozens of loose summary matches.
     */
    fun filterGitHubForAllSearch(
        query: String,
        githubEntries: List<GitHubCatalogEntry>,
        primaryApps: List<StoreApp>,
        maxWhenPrimaryPresent: Int = 5
    ): List<GitHubCatalogEntry> {
        if (githubEntries.isEmpty()) return emptyList()
        val primaryPackages = primaryApps.mapTo(mutableSetOf()) { it.packageName }
        val deduped = githubEntries.filter { entry ->
            val knownPackages = listOfNotNull(entry.packageName) + entry.alternatePackageNames
            knownPackages.none { it in primaryPackages }
        }
        if (primaryApps.isEmpty()) return deduped

        val needle = query.trim().lowercase()
        val strong = deduped.filter { entry ->
            entry.slug.contains(needle, ignoreCase = true) ||
                entry.title.contains(needle, ignoreCase = true) ||
                entry.repository.name.contains(needle, ignoreCase = true) ||
                entry.packageName?.contains(needle, ignoreCase = true) == true ||
                entry.alternatePackageNames.any { it.contains(needle, ignoreCase = true) }
        }
        val limit = maxWhenPrimaryPresent.coerceAtLeast(1)
        return if (strong.isNotEmpty()) {
            strong.take(maxOf(limit, strong.count { it.title.equals(needle, ignoreCase = true) || it.slug.equals(needle, ignoreCase = true) }))
        } else {
            deduped.take(limit)
        }
    }

    /**
     * Merges and ranks multi-source [StoreApp] results (RuStore, Wy Store Library, and any
     * additional StoreApp-backed sources) while preserving RuStore/primary precedence on ties,
     * unless a RuStore entry is known unavailable/404 and another installable source carries it.
     */
    fun rankCombinedResults(
        query: String,
        apps: List<StoreApp>,
        ruStoreUnavailablePackages: Set<String> = emptySet()
    ): List<StoreApp> {
        if (apps.size <= 1) return apps
        val merged = AppSourceIdentity.merge(
            apps = apps.sortedBy { effectiveSourcePriority(it, ruStoreUnavailablePackages) },
            ruStoreUnavailablePackages = ruStoreUnavailablePackages
        )
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return merged
        val looksLikePackage = trimmed.contains('.')
        return merged.withIndex()
            .sortedWith(
                compareBy<IndexedValue<StoreApp>> { (_, app) ->
                    when {
                        looksLikePackage && app.packageName.equals(trimmed, ignoreCase = true) -> 0
                        app.name.equals(trimmed, ignoreCase = true) -> 1
                        app.name.startsWith(trimmed, ignoreCase = true) -> 2
                        app.name.contains(trimmed, ignoreCase = true) -> 3
                        else -> 4
                    }
                }
                    .thenBy { effectiveSourcePriority(it.value, ruStoreUnavailablePackages) }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    private fun effectiveSourcePriority(
        app: StoreApp,
        ruStoreUnavailablePackages: Set<String>
    ): Int = if (
        app.source == ManagedSource.RUSTORE &&
        (app.packageName in ruStoreUnavailablePackages || !app.installationAvailable)
    ) {
        4
    } else {
        sourcePriority(app.source)
    }

    private fun sourcePriority(source: ManagedSource): Int = when (source) {
        ManagedSource.RUSTORE -> 0
        ManagedSource.WY_STORE -> 1
        ManagedSource.FDROID -> 2
        ManagedSource.GITHUB -> 3
    }
}
