package dev.wystore.ui.search

import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubCategories
import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedSource
import dev.wystore.data.SearchSectionOrder
import dev.wystore.data.SearchSources
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.data.fdroid.FDroidCategorySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchUiPolicyTest {

    private fun app(
        pkg: String,
        source: ManagedSource = ManagedSource.RUSTORE,
        categories: List<String> = emptyList()
    ) = StoreApp(
        appId = null,
        packageName = pkg,
        name = pkg,
        publisher = "dev",
        categories = categories,
        shortDescription = "",
        fullDescription = "",
        iconUrl = null,
        screenshots = emptyList(),
        rating = null,
        ratingCount = null,
        downloadsText = null,
        versionName = "1.0",
        versionCode = 1L,
        updatedAt = null,
        sizeBytes = 0L,
        minAndroidVersion = null,
        signatureHint = null,
        sourceVersionId = null,
        source = source
    )

    private fun ghEntry(owner: String, repo: String, title: String, categories: List<String>) =
        GitHubCatalogEntry(
            repository = GitHubRepository(owner, repo),
            title = title,
            publisher = owner,
            summary = "summary",
            categories = categories,
            curated = true
        )

    @Test
    fun availableSourcesHidesDisabledCataloguesAndCollapsesWhenOnlyRuStoreLeft() {
        assertEquals(
            listOf(
                SearchSources.ALL,
                SearchSources.RUSTORE,
                SearchSources.GITHUB,
                SearchSources.WY_STORE,
                SearchSources.FDROID
            ),
            SearchUiPolicy.availableSources(githubEnabled = true, libraryEnabled = true, fdroidEnabled = true)
        )
        assertEquals(
            listOf(SearchSources.ALL, SearchSources.RUSTORE, SearchSources.FDROID),
            SearchUiPolicy.availableSources(githubEnabled = false, libraryEnabled = false, fdroidEnabled = true)
        )
        assertEquals(
            listOf(SearchSources.RUSTORE),
            SearchUiPolicy.availableSources(githubEnabled = false, libraryEnabled = false, fdroidEnabled = false)
        )
    }

    @Test
    fun detectGitHubRepositoryParsesShorthandAndUrlsAndIgnoresPlainQueries() {
        val short = SearchUiPolicy.detectGitHubRepository("TeamNewPipe/NewPipe", githubEnabled = true)
        assertEquals(GitHubRepository("TeamNewPipe", "NewPipe"), short)

        val full = SearchUiPolicy.detectGitHubRepository(
            "https://github.com/romanvht/ByeDPIAndroid/releases/latest",
            githubEnabled = true
        )
        assertEquals(GitHubRepository("romanvht", "ByeDPIAndroid"), full)

        assertNull(SearchUiPolicy.detectGitHubRepository("telegram", githubEnabled = true))
        assertNull(SearchUiPolicy.detectGitHubRepository("org.telegram.messenger", githubEnabled = true))
        assertNull(SearchUiPolicy.detectGitHubRepository("https://example.com/a/b", githubEnabled = true))
        assertNull(SearchUiPolicy.detectGitHubRepository("TeamNewPipe/NewPipe", githubEnabled = false))
    }

    @Test
    fun compactAddGitHubTriggerShowsOnlyWhenGitHubFocusedAndHidesWhenBannerActive() {
        assertTrue(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.GITHUB,
                queryText = "music",
                selectedCategorySlug = "media",
                detectedRepo = null,
                githubEnabled = true
            )
        )
        assertTrue(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.GITHUB,
                queryText = "",
                selectedCategorySlug = null,
                detectedRepo = null,
                githubEnabled = true
            )
        )
        assertFalse(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.ALL,
                queryText = "",
                selectedCategorySlug = null,
                detectedRepo = null,
                githubEnabled = true
            )
        )
        assertFalse(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.FDROID,
                queryText = "",
                selectedCategorySlug = null,
                detectedRepo = null,
                githubEnabled = true
            )
        )
        assertFalse(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.ALL,
                queryText = "vk",
                selectedCategorySlug = null,
                detectedRepo = null,
                githubEnabled = true
            )
        )
        assertFalse(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.GITHUB,
                queryText = "TeamNewPipe/NewPipe",
                selectedCategorySlug = null,
                detectedRepo = GitHubRepository("TeamNewPipe", "NewPipe"),
                githubEnabled = true
            )
        )
        assertFalse(
            SearchUiPolicy.showCompactAddGitHubTrigger(
                sources = SearchSources.GITHUB,
                queryText = "",
                selectedCategorySlug = null,
                detectedRepo = null,
                githubEnabled = false
            )
        )
    }

    @Test
    fun categoryOptionsMergesFDroidAndDropsSyntheticAndDisabledForeign() {
        val base = listOf(
            StoreCategory("wy-foreign", "Foreign apps"),
            StoreCategory("wy-github", "GitHub"),
            StoreCategory("wy-media", "Media"),
            StoreCategory("wy-all-apps", "All")
        )
        val fdroid = listOf(
            FDroidCategorySummary("Multimedia", 40),
            FDroidCategorySummary("Science & Education", 12)
        )

        val withoutLibrary = SearchUiPolicy.categoryOptions(
            categories = base,
            fdroidCategories = fdroid,
            sources = SearchSources.ALL,
            fdroidEnabled = true,
            libraryEnabled = false
        )
        assertFalse(withoutLibrary.any { it.slug == "wy-foreign" })
        assertFalse(withoutLibrary.any { it.slug == "wy-github" || it.slug == "wy-all-apps" })
        assertTrue(withoutLibrary.any { it.slug == "wy-media" })
        assertTrue(withoutLibrary.any { it.slug == "learning" && it.fdroidCategoryName == "Science & Education" })
        assertEquals("Multimedia", SearchUiPolicy.fdroidCategoryForSlug("wy-media", withoutLibrary))
    }

    @Test
    fun matchesCategorySupportsRuStoreCuratedForeignAndFDroid() {
        val bankApp = app("ru.sberbankmobile", ManagedSource.RUSTORE, listOf("finance"))
        val foreignApp = app("com.example.foreign", ManagedSource.WY_STORE)
        val fdroidPlayer = app("org.example.player", ManagedSource.FDROID, listOf("Multimedia"))

        assertTrue(SearchUiPolicy.matchesCategory(bankApp, null))
        assertTrue(SearchUiPolicy.matchesCategory(bankApp, "wy-banks"))
        assertFalse(SearchUiPolicy.matchesCategory(bankApp, "wy-media"))
        assertTrue(SearchUiPolicy.matchesCategory(foreignApp, "wy-foreign"))
        assertFalse(SearchUiPolicy.matchesCategory(bankApp, "wy-foreign"))
        assertTrue(SearchUiPolicy.matchesCategory(fdroidPlayer, "wy-media"))
        assertTrue(SearchUiPolicy.matchesCategory(fdroidPlayer, "media"))
    }

    @Test
    fun filterGitHubForCategoryMapsCuratedSlugsAndQuery() {
        val catalog = listOf(
            ghEntry("TeamNewPipe", "NewPipe", "NewPipe", listOf(GitHubCategories.MEDIA)),
            ghEntry("signalapp", "Signal-Android", "Signal", listOf(GitHubCategories.MESSENGERS))
        )

        val media = SearchUiPolicy.filterGitHubForCategory(catalog, "wy-media")
        assertEquals(listOf("NewPipe"), media.map { it.title })

        val messengers = SearchUiPolicy.filterGitHubForCategory(catalog, "wy-social", query = "sig")
        assertEquals(listOf("Signal"), messengers.map { it.title })

        assertTrue(SearchUiPolicy.filterGitHubForCategory(catalog, null).isEmpty())
    }

    @Test
    fun compactGitHubSectionOnlyUsedWhenSearchingAllWithPrimaryFirst() {
        val primary = listOf(app("com.vkontakte.android"))
        assertTrue(
            SearchUiPolicy.useCompactGitHubSection(
                sources = SearchSources.ALL,
                sectionOrder = SearchSectionOrder.PRIMARY_FIRST,
                primaryApps = primary
            )
        )
        assertFalse(
            SearchUiPolicy.useCompactGitHubSection(
                sources = SearchSources.GITHUB,
                sectionOrder = SearchSectionOrder.GITHUB_FIRST,
                primaryApps = primary
            )
        )
        assertFalse(
            SearchUiPolicy.useCompactGitHubSection(
                sources = SearchSources.ALL,
                sectionOrder = SearchSectionOrder.GITHUB_FIRST,
                primaryApps = primary
            )
        )
        assertFalse(
            SearchUiPolicy.useCompactGitHubSection(
                sources = SearchSources.ALL,
                sectionOrder = SearchSectionOrder.PRIMARY_FIRST,
                primaryApps = emptyList()
            )
        )
        assertNotNull(SearchUiPolicy.fdroidCategoryForSlug("wy-social"))
    }

    @Test
    fun looksLikeGitHubUrlOrSlugDistinguishesMalformedLinksFromPlainKeywords() {
        assertTrue(SearchUiPolicy.looksLikeGitHubUrlOrSlug("https://gitlab.com/a/b"))
        assertTrue(SearchUiPolicy.looksLikeGitHubUrlOrSlug("http://github.com/onlyowner"))
        assertTrue(SearchUiPolicy.looksLikeGitHubUrlOrSlug("github.com/onlyowner"))
        assertTrue(SearchUiPolicy.looksLikeGitHubUrlOrSlug("owner/"))
        assertFalse(SearchUiPolicy.looksLikeGitHubUrlOrSlug("newpipe"))
        assertFalse(SearchUiPolicy.looksLikeGitHubUrlOrSlug("music player"))
        assertFalse(SearchUiPolicy.looksLikeGitHubUrlOrSlug("   "))
    }

    @Test
    fun githubDialogSuggestionsMergesSavedReposRanksExactMatchesAndRespectsLimit() {
        val catalog = listOf(
            ghEntry("TeamNewPipe", "NewPipe", "NewPipe", listOf(GitHubCategories.MEDIA)),
            ghEntry("InfinityLoop1308", "PipePipe", "PipePipe", listOf(GitHubCategories.MEDIA)),
            ghEntry("libre-tube", "LibreTube", "LibreTube", listOf(GitHubCategories.MEDIA)),
            ghEntry("signalapp", "Signal-Android", "Signal", listOf(GitHubCategories.MESSENGERS))
        )
        val saved = listOf(
            GitHubRepository("TeamNewPipe", "NewPipe"),
            GitHubRepository("custom-dev", "PipePlayer")
        )

        val pipeMatches = SearchUiPolicy.githubDialogSuggestions(
            query = "pipe",
            catalog = catalog,
            savedRepositories = saved,
            limit = 6
        )
        assertEquals(listOf("PipePipe", "PipePlayer", "NewPipe"), pipeMatches.map { it.title })

        val capped = SearchUiPolicy.githubDialogSuggestions(
            query = "pipe",
            catalog = catalog,
            savedRepositories = saved,
            limit = 2
        )
        assertEquals(2, capped.size)

        assertTrue(SearchUiPolicy.githubDialogSuggestions("", catalog, saved).isEmpty())
        assertTrue(SearchUiPolicy.githubDialogSuggestions("pipe", emptyList(), emptyList()).isEmpty())
    }
}
