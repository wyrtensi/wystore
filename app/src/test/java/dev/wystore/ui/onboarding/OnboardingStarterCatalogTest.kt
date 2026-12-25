package dev.wystore.ui.onboarding

import dev.wystore.data.CuratedCategories
import dev.wystore.data.ManagedSource
import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibrarySearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStarterCatalogTest {

    private fun libraryCard(
        pkg: String,
        title: String,
        ruTitle: String = title,
        developer: String = "Dev",
        iconUrl: String? = "https://example.com/$pkg.png"
    ) = LibraryCard(
        packageName = pkg,
        title = title,
        developer = developer,
        iconUrl = iconUrl,
        foreignCategory = true,
        locales = mapOf(
            "en_US" to LibrarySearchText(title = title, shortDescription = "En desc"),
            "ru_RU" to LibrarySearchText(title = ruTitle, shortDescription = "Ru desc")
        )
    )

    @Test
    fun everyStaticPackageExistsInCuratedCategories() {
        val curatedPackages = CuratedCategories.ALL.flatMap { it.packages }.toSet()
        val staticApps = OnboardingStarterCatalog.STATIC_CATEGORIES.flatMap { it.apps }
        val unknown = staticApps.filterNot { it.packageName in curatedPackages }.map { it.packageName }

        assertTrue("Unverified packages not found in CuratedCategories: $unknown", unknown.isEmpty())
    }

    @Test
    fun staticCategoriesHaveExpectedStructureAndUniquePackages() {
        val categories = OnboardingStarterCatalog.STATIC_CATEGORIES
        assertEquals(8, categories.size)
        assertEquals(
            listOf(
                OnboardingStarterCatalog.CATEGORY_MARKETPLACES,
                OnboardingStarterCatalog.CATEGORY_FOOD,
                OnboardingStarterCatalog.CATEGORY_BANKS,
                OnboardingStarterCatalog.CATEGORY_STATE,
                OnboardingStarterCatalog.CATEGORY_SOCIAL,
                OnboardingStarterCatalog.CATEGORY_TRANSPORT,
                OnboardingStarterCatalog.CATEGORY_MEDIA,
                OnboardingStarterCatalog.CATEGORY_TELECOM_HEALTH
            ),
            categories.map { it.id }
        )

        val allPackages = categories.flatMap { it.apps }.map { it.packageName }
        assertEquals(allPackages.size, allPackages.toSet().size)
        assertTrue(categories.all { it.apps.isNotEmpty() })
        assertTrue(categories.all { it.source == ManagedSource.RUSTORE })
        assertTrue(categories.all { it.sourceSlugs.isNotEmpty() })
    }

    @Test
    fun dynamicForeignLibraryCategoryAppendedOnlyWhenEnabledAndPopulated() {
        val cards = listOf(
            libraryCard("com.google.android.youtube", "YouTube", developer = "Google LLC"),
            libraryCard("com.instagram.android", "Instagram", developer = "Instagram")
        )

        val disabled = OnboardingStarterCatalog.categories(libraryEnabled = false, libraryCards = cards)
        assertEquals(8, disabled.size)
        assertFalse(disabled.any { it.id == OnboardingStarterCatalog.CATEGORY_FOREIGN_LIBRARY })

        val empty = OnboardingStarterCatalog.categories(libraryEnabled = true, libraryCards = emptyList())
        assertEquals(8, empty.size)

        val enabled = OnboardingStarterCatalog.categories(libraryEnabled = true, libraryCards = cards, locale = "ru_RU")
        assertEquals(9, enabled.size)
        val foreign = enabled.last()
        assertEquals(OnboardingStarterCatalog.CATEGORY_FOREIGN_LIBRARY, foreign.id)
        assertEquals(ManagedSource.WY_STORE, foreign.source)
        assertEquals(listOf("com.google.android.youtube", "com.instagram.android"), foreign.apps.map { it.packageName })
        assertTrue(foreign.apps.all { it.source == ManagedSource.WY_STORE })
        assertEquals("https://example.com/com.google.android.youtube.png", foreign.apps.first().iconUrl)
    }

    @Test
    fun selectionHelpersRespectCategoryOrderAndExcludeInstalledApps() {
        val marketplaces = OnboardingStarterCatalog.STATIC_CATEGORIES.first {
            it.id == OnboardingStarterCatalog.CATEGORY_MARKETPLACES
        }
        val banks = OnboardingStarterCatalog.STATIC_CATEGORIES.first {
            it.id == OnboardingStarterCatalog.CATEGORY_BANKS
        }
        val selected = setOf(
            "com.wildberries.ru",
            "ru.ozon.app.android",
            "ru.beru.android",
            "ru.sberbankmobile",
            "com.idamob.tinkoff.android"
        )
        val installed = setOf("ru.beru.android", "ru.sberbankmobile")

        val selectedMarketplaces = OnboardingStarterCatalog.selectedAppsInCategory(
            category = marketplaces,
            selectedPackages = selected,
            installedPackages = installed
        )
        assertEquals(
            listOf("ru.ozon.app.android", "com.wildberries.ru"),
            selectedMarketplaces.map { it.packageName }
        )

        val selectedBanks = OnboardingStarterCatalog.selectedAppsInCategory(
            category = banks,
            selectedPackages = selected,
            installedPackages = installed
        )
        assertEquals(listOf("com.idamob.tinkoff.android"), selectedBanks.map { it.packageName })

        assertEquals(
            3,
            OnboardingStarterCatalog.totalSelected(
                categories = OnboardingStarterCatalog.STATIC_CATEGORIES,
                selectedPackages = selected,
                installedPackages = installed
            )
        )
        assertEquals(1, OnboardingStarterCatalog.installedCountInCategory(marketplaces, installed))
    }

    @Test
    fun visiblePreviewExamplesRespectsLimit() {
        val marketplaces = OnboardingStarterCatalog.STATIC_CATEGORIES.first {
            it.id == OnboardingStarterCatalog.CATEGORY_MARKETPLACES
        }
        assertEquals(
            listOf("Ozon", "Wildberries", "Яндекс Маркет"),
            OnboardingStarterCatalog.visiblePreviewExamples(marketplaces, limit = 3)
        )
        assertEquals(
            listOf("Ozon", "Wildberries"),
            OnboardingStarterCatalog.visiblePreviewExamples(marketplaces, limit = 2)
        )
        assertTrue(OnboardingStarterCatalog.visiblePreviewExamples(marketplaces, limit = 0).isEmpty())
    }
}
