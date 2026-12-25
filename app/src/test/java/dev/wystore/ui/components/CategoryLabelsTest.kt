package dev.wystore.ui.components

import dev.wystore.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryLabelsTest {
    @Test
    fun namesTheSectionsTheCatalogActuallyPublishes() {
        assertEquals(R.string.category_finance, CategoryLabels.stringRes("finance"))
        assertEquals(R.string.category_travelling, CategoryLabels.stringRes("travelling"))
        assertEquals(R.string.home_all_apps, CategoryLabels.stringRes("all"))
        assertEquals(R.string.wy_category_foreign, CategoryLabels.stringRes("wy-foreign"))
    }

    /** The app JSON spells it "adsAndServices"; the catalogue URL spells it "adsandservices". */
    @Test
    fun matchesTheSameSectionInEitherSpelling() {
        assertEquals(
            CategoryLabels.stringRes("adsandservices"),
            CategoryLabels.stringRes("adsAndServices")
        )
    }

    /** Catalogue pages cached before cards were read as slugs hold RuStore's Russian names. */
    @Test
    fun namesASectionByTheWordsRuStorePrints() {
        assertEquals(R.string.category_entertainment, CategoryLabels.stringRes("Развлечения"))
    }

    /**
     * Game cards and TV rows carry RuStore's genre words ("Аркады", "Головоломки") rather than
     * section slugs; they were printed verbatim, so an English TV home read "Аркады".
     */
    @Test
    fun namesTheGameGenresRuStorePrints() {
        assertEquals(R.string.category_genre_arcade, CategoryLabels.stringRes("Аркады"))
        assertEquals(R.string.category_genre_puzzle, CategoryLabels.stringRes("Головоломки"))
        assertEquals(R.string.category_genre_rpg, CategoryLabels.stringRes(" ролевые "))
        assertEquals(R.string.category_genre_strategy, CategoryLabels.stringRes("Стратегии"))
        assertEquals(R.string.category_genre_action, CategoryLabels.stringRes("Экшен"))
        assertEquals(R.string.category_genre_adventure, CategoryLabels.stringRes("Приключения"))
        assertEquals(R.string.category_genre_casual, CategoryLabels.stringRes("Казуальные"))
        assertEquals(R.string.category_genre_simulation, CategoryLabels.stringRes("Симуляторы"))
        assertEquals(R.string.category_genre_shooter, CategoryLabels.stringRes("Шутеры"))
        assertEquals(R.string.category_genre_racing, CategoryLabels.stringRes("Гоночные"))
        assertEquals(R.string.category_genre_board_card, CategoryLabels.stringRes("Настольные и карточные"))
        assertEquals(R.string.category_genre_board, CategoryLabels.stringRes("Настольные"))
        assertEquals(R.string.category_genre_board, CategoryLabels.stringRes("Настольные игры"))
        assertEquals(R.string.category_genre_card, CategoryLabels.stringRes("Карточные"))
        assertEquals(R.string.category_genre_trivia, CategoryLabels.stringRes("Викторины"))
        assertEquals(R.string.category_genre_sports, CategoryLabels.stringRes("Спортивные"))
        assertEquals(R.string.category_genre_music, CategoryLabels.stringRes("Музыкальные"))
        assertEquals(R.string.category_genre_word, CategoryLabels.stringRes("Словесные"))
        assertEquals(R.string.category_genre_educational, CategoryLabels.stringRes("Обучающие"))
        assertEquals(R.string.category_genre_family, CategoryLabels.stringRes("Семейные"))
        assertEquals(R.string.category_genre_rpg, CategoryLabels.stringRes("rolePlaying"))
        assertEquals(R.string.category_genre_board_card, CategoryLabels.stringRes("boardAndCard"))
        assertNull(CategoryLabels.stringRes("Мир за решёткой"))
    }

    @Test
    fun hasNoNameForASectionItHasNotSeen() {
        assertNull(CategoryLabels.stringRes("quantumComputing"))
    }

    @Test
    fun turnsAnUnknownSlugIntoWords() {
        assertEquals("Quantum computing", CategoryLabels.humanize("quantumComputing"))
        assertEquals("Books", CategoryLabels.humanize("books"))
        assertEquals("", CategoryLabels.humanize(""))
    }

    /**
     * The same pill carries the GitHub catalogue's own labels, which are already written for
     * people. Split on case, "GitHub" became "Git hub" and "GPL-3.0" became "G p l-3.0".
     */
    @Test
    fun leavesLabelsWrittenForPeopleAlone() {
        assertEquals("GitHub", CategoryLabels.humanize("GitHub"))
        assertEquals("GPL-3.0", CategoryLabels.humanize("GPL-3.0"))
        assertEquals("Обход блокировок", CategoryLabels.humanize("Обход блокировок"))
        assertEquals("VPN", CategoryLabels.humanize("VPN"))
    }
}
