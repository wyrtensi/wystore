package dev.wystore.ui.search

import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedSource
import dev.wystore.data.SearchSources
import dev.wystore.data.delta.RuStoreSuggestion
import dev.wystore.data.fdroid.FDroidLocalizedText
import dev.wystore.data.fdroid.FDroidPackage
import dev.wystore.data.fdroid.FDroidRepositories
import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibrarySearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionPolicyTest {

    @Test
    fun shouldFetchRequiresActiveSourceAndMinimumTrimmedLength() {
        assertFalse(SearchSuggestionPolicy.shouldFetch("", hasActiveSources = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch(" ", hasActiveSources = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch("a", hasActiveSources = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch(" a ", hasActiveSources = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch("telegram", hasActiveSources = false))

        assertTrue(SearchSuggestionPolicy.shouldFetch("vk", hasActiveSources = true))
        assertTrue(SearchSuggestionPolicy.shouldFetch("  vk  ", hasActiveSources = true))
    }

    @Test
    fun hasActiveSourceAllowsAnyEnabledCatalogue() {
        assertTrue(SearchSuggestionPolicy.hasActiveSource(SearchSources.ALL))
        assertTrue(
            SearchSuggestionPolicy.hasActiveSource(
                SearchSources.RUSTORE,
                libraryEnabled = false,
                githubEnabled = false,
                fdroidEnabled = false
            )
        )
        assertTrue(SearchSuggestionPolicy.hasActiveSource(SearchSources.WY_STORE, libraryEnabled = true))
        assertFalse(SearchSuggestionPolicy.hasActiveSource(SearchSources.WY_STORE, libraryEnabled = false))
        assertTrue(SearchSuggestionPolicy.hasActiveSource(SearchSources.GITHUB, githubEnabled = true))
        assertFalse(SearchSuggestionPolicy.hasActiveSource(SearchSources.GITHUB, githubEnabled = false))
        assertTrue(SearchSuggestionPolicy.hasActiveSource(SearchSources.FDROID, fdroidEnabled = true))
        assertFalse(SearchSuggestionPolicy.hasActiveSource(SearchSources.FDROID, fdroidEnabled = false))
    }

    @Test
    fun normalizeSuggestionsDropsBlanksDeduplicatesPackagesAndPlainTextAndCaps() {
        val raw = listOf(
            RuStoreSuggestion(text = "   ", packageName = null),
            RuStoreSuggestion(text = " Telegram ", packageName = " org.telegram.messenger ", iconUrl = "https://cdn.example/tg.png"),
            RuStoreSuggestion(text = "Telegram duplicate pkg", packageName = "ORG.TELEGRAM.MESSENGER"),
            RuStoreSuggestion(text = "telegram", packageName = null),
            RuStoreSuggestion(text = "Telegram X", packageName = "org.thunderdog.challegram"),
            RuStoreSuggestion(text = "Telegram bot", packageName = null),
            RuStoreSuggestion(text = "TELEGRAM BOT", packageName = "   "),
            RuStoreSuggestion(text = "Extra 1", packageName = null),
            RuStoreSuggestion(text = "Extra 2", packageName = null),
            RuStoreSuggestion(text = "Extra 3", packageName = null),
            RuStoreSuggestion(text = "Extra 4", packageName = null)
        )

        val normalized = SearchSuggestionPolicy.normalizeSuggestions(raw, maxCount = 6)

        assertEquals(6, normalized.size)
        assertEquals("Telegram", normalized[0].text)
        assertEquals("org.telegram.messenger", normalized[0].packageName)
        assertEquals("Telegram X", normalized[1].text)
        assertEquals("org.thunderdog.challegram", normalized[1].packageName)
        assertEquals("Telegram bot", normalized[2].text)
        assertNull(normalized[2].packageName)
        assertEquals("Extra 1", normalized[3].text)
        assertEquals("Extra 2", normalized[4].text)
        assertEquals("Extra 3", normalized[5].text)
    }

    @Test
    fun normalizeSuggestionsAllowsDistinctPackagesSharingDisplayName() {
        val raw = listOf(
            RuStoreSuggestion(text = "Maps", packageName = "ru.yandex.yandexmaps"),
            RuStoreSuggestion(text = "Maps", packageName = "ru.dublgis.dgismobile")
        )

        val normalized = SearchSuggestionPolicy.normalizeSuggestions(raw)

        assertEquals(2, normalized.size)
        assertEquals(listOf("ru.yandex.yandexmaps", "ru.dublgis.dgismobile"), normalized.map { it.packageName })
    }

    @Test
    fun mergeSuggestionsInterleavesAllSourcesAndPreservesIzzyOnDroidLabel() {
        val library = listOf(
            libraryCard(pkg = "com.example.anti", nameEn = "AntiApp")
        )
        val ruStore = listOf(
            RuStoreSuggestion(text = "AntiVirus Pro", packageName = "ru.av.pro", iconUrl = "https://cdn.example/av.png"),
            RuStoreSuggestion(text = "anti spam", packageName = null)
        )
        val github = listOf(
            GitHubCatalogEntry(
                repository = GitHubRepository("org", "anti-tracker"),
                title = "AntiTracker",
                publisher = "org",
                summary = "Privacy tool",
                curated = true,
                packageName = "org.antitracker"
            )
        )
        val fdroid = listOf(
            FDroidPackage(
                packageName = "de.izzy.antifeature",
                repoId = FDroidRepositories.IZZYONDROID_ID,
                repoName = "IzzyOnDroid",
                repoBaseUrl = FDroidRepositories.IZZYONDROID_URL,
                name = FDroidLocalizedText(mapOf("en-US" to "AntiFeature")),
                iconPaths = mapOf("en-US" to "icons/anti.png")
            ),
            FDroidPackage(
                packageName = "org.fdroid.antidote",
                repoId = FDroidRepositories.OFFICIAL_ID,
                repoName = "F-Droid",
                repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
                name = FDroidLocalizedText(mapOf("en-US" to "Antidote"))
            )
        )

        val merged = SearchSuggestionPolicy.mergeSuggestions(
            query = "anti",
            ruStore = ruStore,
            library = library,
            github = github,
            fdroid = fdroid,
            locale = "en-US",
            maxCount = 6
        )

        assertEquals(6, merged.size)
        // All 4 sources appear in prefix tier before the plain-text completion.
        assertEquals(
            listOf(ManagedSource.WY_STORE, ManagedSource.RUSTORE, ManagedSource.GITHUB, ManagedSource.FDROID, ManagedSource.FDROID, null),
            merged.map { it.source }
        )
        assertEquals("IzzyOnDroid", merged[3].sourceLabel)
        assertEquals("https://apt.izzysoft.de/fdroid/repo/icons/anti.png", merged[3].iconUrl)
        assertEquals("F-Droid", merged[4].sourceLabel)
        assertNotNull(merged[2].githubEntry)
        assertFalse(merged[5].opensDirectDetails)
        assertEquals("anti spam", merged[5].text)
    }

    @Test
    fun mergeSuggestionsDeduplicatesSamePackageAcrossSources() {
        val library = listOf(
            libraryCard(pkg = "org.telegram.messenger", nameEn = "Telegram")
        )
        val ruStore = listOf(
            RuStoreSuggestion(text = "Telegram", packageName = "org.telegram.messenger"),
            RuStoreSuggestion(text = "telegram", packageName = null)
        )
        val fdroid = listOf(
            FDroidPackage(
                packageName = "org.telegram.messenger",
                repoId = FDroidRepositories.OFFICIAL_ID,
                repoName = "F-Droid",
                repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
                name = FDroidLocalizedText(mapOf("en-US" to "Telegram"))
            )
        )

        val merged = SearchSuggestionPolicy.mergeSuggestions(
            query = "tele",
            ruStore = ruStore,
            library = library,
            fdroid = fdroid
        )

        assertEquals(1, merged.size)
        assertEquals(ManagedSource.WY_STORE, merged[0].source)
        assertEquals("org.telegram.messenger", merged[0].packageName)
    }

    @Test
    fun mergeSuggestionsRanksLocalizedRussianTitlesHighForEnglishQueries() {
        val library = listOf(
            libraryCard(pkg = "ru.dublgis.dgismobile", nameEn = "2GIS", nameRu = "2ГИС")
        )
        val fdroid = listOf(
            FDroidPackage(
                packageName = "org.example.shell",
                repoId = FDroidRepositories.OFFICIAL_ID,
                repoName = "F-Droid",
                repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
                name = FDroidLocalizedText(mapOf("en-US" to "2GIS Companion", "ru-RU" to "Компаньон"))
            )
        )
        val ruStore = listOf(
            RuStoreSuggestion(text = "2gis maps", packageName = null)
        )

        val merged = SearchSuggestionPolicy.mergeSuggestions(
            query = "2gis",
            ruStore = ruStore,
            library = library,
            fdroid = fdroid,
            locale = "ru-RU"
        )

        assertEquals(3, merged.size)
        // Exact alias match ("2GIS" -> displayed as "2ГИС") first, prefix alias ("2GIS Companion" -> "Компаньон") second, plain text last.
        assertEquals("2ГИС", merged[0].text)
        assertEquals(ManagedSource.WY_STORE, merged[0].source)
        assertEquals("Компаньон", merged[1].text)
        assertEquals(ManagedSource.FDROID, merged[1].source)
        assertEquals("2gis maps", merged[2].text)
        assertNull(merged[2].source)
    }

    @Test
    fun mergeSuggestionsWorksWhenRuStoreReturnsEmpty() {
        val github = listOf(
            GitHubCatalogEntry(
                repository = GitHubRepository("amnezia-vpn", "amnezia-client"),
                title = "AmneziaVPN",
                publisher = "amnezia-vpn",
                summary = "VPN",
                curated = true,
                packageName = "org.amnezia.vpn"
            )
        )

        val merged = SearchSuggestionPolicy.mergeSuggestions(
            query = "amnezia",
            ruStore = emptyList(),
            github = github
        )

        assertEquals(1, merged.size)
        assertEquals("AmneziaVPN", merged[0].text)
        assertEquals(ManagedSource.GITHUB, merged[0].source)
        assertTrue(merged[0].opensDirectDetails)
    }

    private fun libraryCard(
        pkg: String,
        nameEn: String,
        nameRu: String? = null
    ): LibraryCard = LibraryCard(
        packageName = pkg,
        title = nameEn,
        developer = "Publisher",
        iconUrl = "https://cdn.example/$pkg.png",
        foreignCategory = true,
        locales = buildMap {
            put("en_US", LibrarySearchText(title = nameEn, shortDescription = ""))
            if (nameRu != null) put("ru_RU", LibrarySearchText(title = nameRu, shortDescription = ""))
        }
    )
}
