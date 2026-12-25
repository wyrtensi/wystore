package dev.wystore.ui.components

import dev.wystore.R

/**
 * Turns the source's category identifiers into words.
 *
 * The catalogue tags every app with its own slugs - "adsAndServices", "foodanddrink" - and the app
 * page printed them verbatim, so a Russian card carried two English identifiers under it. Known
 * slugs get the name the source itself shows in its catalogue; an unknown one is split into words
 * rather than hidden, because a new section is still information.
 */
object CategoryLabels {
    private val known = mapOf(
        // The catalogue's own "everything" section; without it the English list of sections had
        // one tile left in Russian.
        "all" to R.string.home_all_apps,
        "wy-foreign" to R.string.wy_category_foreign,
        "productivity" to R.string.category_productivity,
        "creativity" to R.string.category_creativity,
        "maps" to R.string.category_maps,
        "smarthome" to R.string.category_smarthome,
        "video" to R.string.category_video,
        "ai" to R.string.category_ai,
        "dating" to R.string.category_dating,
        "musiceducation" to R.string.category_musiceducation,
        "adsandservices" to R.string.category_adsandservices,
        "books" to R.string.category_books,
        "business" to R.string.category_business,
        "education" to R.string.category_education,
        "entertainment" to R.string.category_entertainment,
        "finance" to R.string.category_finance,
        "foodanddrink" to R.string.category_foodanddrink,
        "gambling" to R.string.category_gambling,
        "games" to R.string.category_games,
        "health" to R.string.category_health,
        "lifestyle" to R.string.category_lifestyle,
        "news" to R.string.category_news,
        "parenting" to R.string.category_parenting,
        "pets" to R.string.category_pets,
        "purchases" to R.string.category_purchases,
        "social" to R.string.category_social,
        "sport" to R.string.category_sport,
        "state" to R.string.category_state,
        "tools" to R.string.category_tools,
        "transport" to R.string.category_transport,
        "travelling" to R.string.category_travelling,
        // The GitHub catalogue's own sections; see GitHubCategories.
        "vpn" to R.string.category_vpn,
        "proxy" to R.string.category_proxy,
        "unblock" to R.string.category_unblock,
        "network" to R.string.category_network,
        "privacy" to R.string.category_privacy,
        "messengers" to R.string.category_messengers,
        "media" to R.string.category_media,
        "music" to R.string.category_music,
        "browsers" to R.string.category_browsers,
        "stores" to R.string.category_stores,
        "files" to R.string.category_files,
        "backup" to R.string.category_backup,
        "photos" to R.string.category_photos,
        "security" to R.string.category_security,
        "utilities" to R.string.category_utilities,
        "keyboards" to R.string.category_keyboards,
        "torrents" to R.string.category_torrents,
        "reading" to R.string.category_reading,
        "weather" to R.string.category_weather,
        "learning" to R.string.category_learning,
        // RuStore game genres: HTML cards carry Russian genre words while API responses carry
        // camelCase slugs (e.g. "rolePlaying", "boardAndCard").
        "аркады" to R.string.category_genre_arcade,
        "arcade" to R.string.category_genre_arcade,
        "arcades" to R.string.category_genre_arcade,
        "головоломки" to R.string.category_genre_puzzle,
        "puzzle" to R.string.category_genre_puzzle,
        "puzzles" to R.string.category_genre_puzzle,
        "ролевые" to R.string.category_genre_rpg,
        "ролевые игры" to R.string.category_genre_rpg,
        "roleplaying" to R.string.category_genre_rpg,
        "rpg" to R.string.category_genre_rpg,
        "стратегии" to R.string.category_genre_strategy,
        "strategy" to R.string.category_genre_strategy,
        "strategies" to R.string.category_genre_strategy,
        "экшен" to R.string.category_genre_action,
        "экшн" to R.string.category_genre_action,
        "action" to R.string.category_genre_action,
        "приключения" to R.string.category_genre_adventure,
        "adventure" to R.string.category_genre_adventure,
        "adventures" to R.string.category_genre_adventure,
        "казуальные" to R.string.category_genre_casual,
        "casual" to R.string.category_genre_casual,
        "симуляторы" to R.string.category_genre_simulation,
        "simulator" to R.string.category_genre_simulation,
        "simulation" to R.string.category_genre_simulation,
        "simulators" to R.string.category_genre_simulation,
        "шутеры" to R.string.category_genre_shooter,
        "shooter" to R.string.category_genre_shooter,
        "shooters" to R.string.category_genre_shooter,
        "гоночные" to R.string.category_genre_racing,
        "гонки" to R.string.category_genre_racing,
        "racing" to R.string.category_genre_racing,
        "настольные и карточные" to R.string.category_genre_board_card,
        "boardandcard" to R.string.category_genre_board_card,
        "настольные" to R.string.category_genre_board,
        "настольные игры" to R.string.category_genre_board,
        "board" to R.string.category_genre_board,
        "карточные" to R.string.category_genre_card,
        "карточные игры" to R.string.category_genre_card,
        "card" to R.string.category_genre_card,
        "cards" to R.string.category_genre_card,
        "викторины" to R.string.category_genre_trivia,
        "trivia" to R.string.category_genre_trivia,
        "quiz" to R.string.category_genre_trivia,
        "спортивные" to R.string.category_genre_sports,
        "спортивные игры" to R.string.category_genre_sports,
        "sports" to R.string.category_genre_sports,
        "музыкальные" to R.string.category_genre_music,
        "музыкальные игры" to R.string.category_genre_music,
        "musicgames" to R.string.category_genre_music,
        "musical" to R.string.category_genre_music,
        "словесные" to R.string.category_genre_word,
        "словесные игры" to R.string.category_genre_word,
        "word" to R.string.category_genre_word,
        "words" to R.string.category_genre_word,
        "обучающие" to R.string.category_genre_educational,
        "обучающие игры" to R.string.category_genre_educational,
        "educational" to R.string.category_genre_educational,
        "семейные" to R.string.category_genre_family,
        "семейные игры" to R.string.category_genre_family,
        "family" to R.string.category_genre_family
    )

    /**
     * The string resource naming [slug], or null when the source invented a new one. Also takes a
     * section name or game genre as RuStore's web cards print it.
     */
    fun stringRes(slug: String): Int? {
        val normalized = slug.trim().lowercase(java.util.Locale.ROOT).replace(WHITESPACE, " ")
        if (normalized.isEmpty()) return null
        return known[normalized] ?: dev.wystore.data.RuStoreCategoryNames.slugOf(normalized)?.let { known[it] }
    }

    /**
     * The name to show for a whole section, rather than for a tag under a card.
     *
     * A section Wy Store assembles itself carries its own resource. A section read from the source
     * arrives named in Russian, which is what the catalogue publishes - but these are the same
     * slugs this table already names, so the rail follows the interface language too. A section
     * nobody has a name for keeps what the catalogue published.
     */
    fun titleRes(category: dev.wystore.data.StoreCategory): Int? =
        category.titleRes ?: stringRes(category.slug) ?: stringRes(category.title)

    /**
     * "adsAndServices" -> "Ads and services", for a slug this table has never seen.
     *
     * Only for text shaped like a slug. The same pill also carries labels that were written for
     * people - "GitHub", "GPL-3.0", "Обход блокировок" - and splitting those on case turned them
     * into "Git hub" and "G p l-3.0".
     */
    fun humanize(slug: String): String {
        val trimmed = slug.trim()
        if (!SLUG.matches(trimmed)) return trimmed
        val spaced = buildString {
            trimmed.forEachIndexed { index, char ->
                if (index > 0 && char.isUpperCase()) append(' ')
                append(char)
            }
        }
        return spaced.first().uppercaseChar() + spaced.drop(1).lowercase(java.util.Locale.ROOT)
    }

    /** Lower-case word, then optional capitalised words joined to it: the shape the source uses. */
    private val SLUG = Regex("[a-z]+([A-Z][a-z0-9]*)*")
    private val WHITESPACE = Regex("""\s+""")
}
