package dev.wystore.ui.search

import dev.wystore.data.delta.RuStoreSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionPolicyTest {

    @Test
    fun shouldFetchRequiresRuStoreAndMinimumTrimmedLength() {
        assertFalse(SearchSuggestionPolicy.shouldFetch("", includesRuStore = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch(" ", includesRuStore = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch("a", includesRuStore = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch(" a ", includesRuStore = true))
        assertFalse(SearchSuggestionPolicy.shouldFetch("telegram", includesRuStore = false))

        assertTrue(SearchSuggestionPolicy.shouldFetch("vk", includesRuStore = true))
        assertTrue(SearchSuggestionPolicy.shouldFetch("  vk  ", includesRuStore = true))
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
}
