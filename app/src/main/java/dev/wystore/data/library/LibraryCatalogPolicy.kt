package dev.wystore.data.library

import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreApp

object LibraryCatalogPolicy {
    fun foreign(catalog: LibraryCatalog): List<LibraryCard> = catalog.cards.filter { it.foreignCategory }

    fun search(catalog: LibraryCatalog, query: String): List<LibraryCard> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return catalog.cards
            .mapNotNull { card ->
                val rank = matchRank(card, text)
                if (rank == Int.MAX_VALUE) null else card to rank
            }
            .sortedWith(compareBy<Pair<LibraryCard, Int>> { it.second }.thenBy { it.first.title.lowercase() })
            .map { it.first }
    }

    fun cardToApp(card: LibraryCard, locale: String): StoreApp {
        val text = resolveLocale(card.locales, locale)
        return StoreApp(
            appId = null,
            packageName = card.packageName,
            name = LibraryListingText.plain(text?.title ?: card.title),
            publisher = card.developer,
            categories = card.categories,
            shortDescription = LibraryListingText.plain(text?.shortDescription.orEmpty()),
            fullDescription = "",
            iconUrl = card.iconUrl,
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
            sourceVersionId = null,
            source = ManagedSource.WY_STORE
        )
    }

    private fun resolveLocale(locales: Map<String, LibrarySearchText>, locale: String): LibrarySearchText? {
        if (locales.isEmpty()) return null
        val wanted = locale.trim().replace('-', '_').lowercase()
        val wantedLang = wanted.substringBefore('_')
        return locales[locale]
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').equals(wanted, ignoreCase = true) }?.value
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').substringBefore('_').equals(wantedLang, ignoreCase = true) }?.value
            ?: locales["en_US"]
            ?: locales.entries.firstOrNull { it.key.replace('-', '_').substringBefore('_').equals("en", ignoreCase = true) }?.value
            ?: locales.values.firstOrNull()
    }

    private fun matchRank(card: LibraryCard, text: String): Int {
        if (card.packageName.equals(text, ignoreCase = true)) return 0
        val titles = listOf(card.title) + card.locales.values.map { it.title }
        if (titles.any { it.equals(text, ignoreCase = true) }) return 1
        if (titles.any { it.startsWith(text, ignoreCase = true) }) return 2
        if (titles.any { it.contains(text, ignoreCase = true) }) return 3
        if (card.packageName.contains(text, ignoreCase = true)) return 4
        if (card.developer.contains(text, ignoreCase = true)) return 5
        if (card.locales.values.any { it.shortDescription.contains(text, ignoreCase = true) }) return 6
        return Int.MAX_VALUE
    }
}
