package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultPolicyTest {

    private fun page(vararg packages: String, page: Int = 1, total: Int? = null) =
        SearchPage(packages.map(::app), page, total)

    @Test
    fun anExactPackageMatchIsMovedToTheFront() {
        val result = SearchResultPolicy.promoteExactPackage(
            page("com.other.app", "org.telegram.messenger", "com.third.app"),
            "org.telegram.messenger"
        )

        assertEquals(
            listOf("org.telegram.messenger", "com.other.app", "com.third.app"),
            result.apps.map { it.packageName }
        )
    }

    @Test
    fun promotionIsCaseInsensitiveAndIgnoresSurroundingSpace() {
        val result = SearchResultPolicy.promoteExactPackage(
            page("com.other.app", "org.Telegram.Messenger"),
            "  org.telegram.messenger  "
        )

        assertEquals("org.Telegram.Messenger", result.apps.first().packageName)
    }

    @Test
    fun aPlainTextQueryIsLeftAlone() {
        val original = page("com.other.app", "org.telegram.messenger")

        val result = SearchResultPolicy.promoteExactPackage(original, "telegram")

        assertEquals(original.apps.map { it.packageName }, result.apps.map { it.packageName })
    }

    @Test
    fun aPartialPackageMatchIsNotPromoted() {
        val original = page("com.other.app", "org.telegram.messenger.web")

        val result = SearchResultPolicy.promoteExactPackage(original, "org.telegram.messenger")

        assertEquals(original.apps.map { it.packageName }, result.apps.map { it.packageName })
    }

    @Test
    fun anAlreadyFirstMatchIsNotReordered() {
        val original = page("org.telegram.messenger", "com.other.app")

        val result = SearchResultPolicy.promoteExactPackage(original, "org.telegram.messenger")

        assertEquals(original.apps.map { it.packageName }, result.apps.map { it.packageName })
    }

    @Test
    fun appendingKeepsOrderAndDropsRepeats() {
        val first = page("a.one", "a.two", page = 1, total = 5)
        val second = page("a.two", "a.three", page = 2, total = 5)

        val merged = SearchResultPolicy.appendPage(first, second)

        assertEquals(listOf("a.one", "a.two", "a.three"), merged.apps.map { it.packageName })
        assertEquals(2, merged.page)
        assertEquals(5, merged.total)
    }

    @Test
    fun appendingKeepsTheKnownTotalWhenTheNextPageOmitsIt() {
        val first = page("a.one", page = 1, total = 7)
        val second = page("a.two", page = 2, total = null)

        assertEquals(7, SearchResultPolicy.appendPage(first, second).total)
    }

    @Test
    fun exhaustionNeedsAKnownTotal() {
        assertFalse("an unknown total cannot prove exhaustion", SearchResultPolicy.isExhausted(page("a.one")))
        assertFalse(SearchResultPolicy.isExhausted(page("a.one", "a.two", total = 5)))
        assertTrue(SearchResultPolicy.isExhausted(page("a.one", "a.two", total = 2)))
    }

    @Test
    fun primaryResultsLeadOverGitHubForBroadQueriesInAllSearch() {
        val primary = listOf(app("ru.yandex.music").copy(name = "Яндекс Музыка"))
        val github = GitHubCatalog.search("музыка")
        assertTrue(github.size > 5)

        assertEquals(
            SearchSectionOrder.PRIMARY_FIRST,
            SearchResultPolicy.sectionOrder("музыка", SearchSources.ALL, primary, github)
        )
        assertEquals(
            SearchSectionOrder.GITHUB_FIRST,
            SearchResultPolicy.sectionOrder("музыка", SearchSources.GITHUB, primary, github)
        )
        assertEquals(
            SearchSectionOrder.GITHUB_FIRST,
            SearchResultPolicy.sectionOrder("OxygenCobalt/Auxio", SearchSources.ALL, primary, GitHubCatalog.search("OxygenCobalt/Auxio"))
        )
        assertEquals(
            SearchSectionOrder.GITHUB_FIRST,
            SearchResultPolicy.sectionOrder("Auxio", SearchSources.ALL, primary, GitHubCatalog.search("Auxio"))
        )
    }

    @Test
    fun filterGitHubForAllSearchDeduplicatesAndCapsLooseMatches() {
        val primary = listOf(app("org.oxycblt.auxio").copy(name = "Auxio"))
        val github = GitHubCatalog.search("музыка")
        val filtered = SearchResultPolicy.filterGitHubForAllSearch("музыка", github, primary, maxWhenPrimaryPresent = 4)

        assertTrue(filtered.size <= 4)
        assertTrue(filtered.none { it.packageName == "org.oxycblt.auxio" })
    }

    @Test
    fun rankCombinedResultsMergesDuplicatesAndKeepsPrimarySourcePrecedence() {
        val github = app("org.example.music").copy(name = "Music Player", source = ManagedSource.GITHUB)
        val rustore = app("org.example.music").copy(name = "Music Player", source = ManagedSource.RUSTORE)
        val other = app("org.example.other").copy(name = "Other Music", source = ManagedSource.WY_STORE)

        val ranked = SearchResultPolicy.rankCombinedResults("Music Player", listOf(other, github, rustore))
        assertEquals(listOf("org.example.music", "org.example.other"), ranked.map { it.packageName })
        assertEquals(ManagedSource.RUSTORE, ranked.first().source)
        assertEquals(setOf(ManagedSource.RUSTORE, ManagedSource.GITHUB), ranked.first().availableSources)
    }

    @Test
    fun rankCombinedResultsPrefersWyStoreWhenRuStorePackageIsKnown404() {
        val rustoreWish = app("com.contextlogic.wish").copy(name = "Wish", source = ManagedSource.RUSTORE)
        val libraryWish = app("com.contextlogic.wish").copy(name = "Wish", source = ManagedSource.WY_STORE)
        val other = app("com.example.other").copy(name = "Wish List", source = ManagedSource.RUSTORE)

        val ranked = SearchResultPolicy.rankCombinedResults(
            query = "Wish",
            apps = listOf(rustoreWish, other, libraryWish),
            ruStoreUnavailablePackages = setOf("com.contextlogic.wish")
        )

        assertEquals(listOf("com.contextlogic.wish", "com.example.other"), ranked.map { it.packageName })
        assertEquals(ManagedSource.WY_STORE, ranked.first().source)
        assertEquals(setOf(ManagedSource.WY_STORE), ranked.first().availableSources)
    }
}

private fun app(packageName: String) = StoreApp(
    appId = 0,
    packageName = packageName,
    name = packageName,
    publisher = "",
    categories = emptyList(),
    shortDescription = "",
    fullDescription = "",
    iconUrl = null,
    screenshots = emptyList(),
    rating = null,
    ratingCount = null,
    downloadsText = null,
    versionName = "",
    versionCode = 0,
    updatedAt = null,
    sizeBytes = 0,
    minAndroidVersion = null,
    signatureHint = null,
    sourceVersionId = null
)
