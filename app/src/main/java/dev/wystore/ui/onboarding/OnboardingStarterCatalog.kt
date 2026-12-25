package dev.wystore.ui.onboarding

import androidx.annotation.StringRes
import dev.wystore.R
import dev.wystore.data.ManagedSource
import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibraryCatalogPolicy

/** A single curated starter app offered during onboarding step 4. */
data class OnboardingStarterApp(
    val packageName: String,
    val displayName: String,
    val shortTag: String = "",
    @StringRes val shortTagRes: Int? = null,
    val source: ManagedSource = ManagedSource.RUSTORE,
    val iconUrl: String? = null
)

/** Logical icon key for a starter category, mapped to a Material vector icon in UI. */
enum class StarterCategoryIcon {
    MARKETPLACES,
    FOOD,
    BANKS,
    STATE,
    SOCIAL,
    TRANSPORT,
    MEDIA,
    TELECOM_HEALTH,
    FOREIGN_LIBRARY
}

/** A curated everyday app category displayed on onboarding step 4. */
data class OnboardingStarterCategory(
    val id: String,
    @StringRes val titleRes: Int,
    val icon: StarterCategoryIcon,
    /** RuStore catalogue section slugs reused for cache-first icon loading. */
    val sourceSlugs: List<String>,
    val apps: List<OnboardingStarterApp>,
    val source: ManagedSource = ManagedSource.RUSTORE
)

/**
 * Curated everyday starter apps for onboarding step 4.
 *
 * Every static package name is drawn verbatim from [dev.wystore.data.CuratedCategories] so no
 * unverified or guessed package can ever be queued during first setup.
 */
object OnboardingStarterCatalog {

    const val CATEGORY_MARKETPLACES: String = "marketplaces"
    const val CATEGORY_FOOD: String = "food"
    const val CATEGORY_BANKS: String = "banks"
    const val CATEGORY_STATE: String = "state"
    const val CATEGORY_SOCIAL: String = "social"
    const val CATEGORY_TRANSPORT: String = "transport"
    const val CATEGORY_MEDIA: String = "media"
    const val CATEGORY_TELECOM_HEALTH: String = "telecom_health"
    const val CATEGORY_FOREIGN_LIBRARY: String = "foreign_library"

    val STATIC_CATEGORIES: List<OnboardingStarterCategory> = listOf(
        OnboardingStarterCategory(
            id = CATEGORY_MARKETPLACES,
            titleRes = R.string.onboarding_starter_cat_marketplaces,
            icon = StarterCategoryIcon.MARKETPLACES,
            sourceSlugs = listOf("purchases", "travelling"),
            apps = listOf(
                OnboardingStarterApp("ru.ozon.app.android", "Ozon", shortTagRes = R.string.onboarding_tag_marketplace),
                OnboardingStarterApp("com.wildberries.ru", "Wildberries", shortTagRes = R.string.onboarding_tag_marketplace),
                OnboardingStarterApp("ru.beru.android", "Яндекс Маркет", shortTagRes = R.string.onboarding_tag_marketplace),
                OnboardingStarterApp("ru.megamarket.marketplace", "Мегамаркет", shortTagRes = R.string.onboarding_tag_marketplace),
                OnboardingStarterApp("com.avito.android", "Авито", shortTagRes = R.string.onboarding_tag_classifieds),
                OnboardingStarterApp("ru.dns.shop.android", "DNS", shortTagRes = R.string.onboarding_tag_electronics),
                OnboardingStarterApp("ru.filit.mvideo.b2c", "М.Видео", shortTagRes = R.string.onboarding_tag_electronics),
                OnboardingStarterApp("goldapple.ru.goldapple.customers", "Золотое Яблоко", shortTagRes = R.string.onboarding_tag_cosmetics),
                OnboardingStarterApp("com.logistic.sdek", "СДЭК", shortTagRes = R.string.onboarding_tag_delivery),
                OnboardingStarterApp("com.lamoda.lite", "Lamoda", shortTagRes = R.string.onboarding_tag_fashion)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_FOOD,
            titleRes = R.string.onboarding_starter_cat_food,
            icon = StarterCategoryIcon.FOOD,
            sourceSlugs = listOf("foodanddrink"),
            apps = listOf(
                OnboardingStarterApp("ru.pyaterochka.app.browser", "Пятёрочка", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("ru.tander.magnit", "Магнит", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("ru.perekrestok.app", "Перекрёсток", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("ru.sbcs.store", "Самокат", shortTagRes = R.string.onboarding_tag_delivery),
                OnboardingStarterApp("com.yandex.lavka", "Яндекс Лавка", shortTagRes = R.string.onboarding_tag_delivery),
                OnboardingStarterApp("ru.vkusvill", "ВкусВилл", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("com.icemobile.lenta.prod", "Лента", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("club.chizhik", "Чижик", shortTagRes = R.string.onboarding_tag_groceries),
                OnboardingStarterApp("ru.instamart", "Купер", shortTagRes = R.string.onboarding_tag_delivery),
                OnboardingStarterApp("ru.foodfox.client", "Яндекс Еда", shortTagRes = R.string.onboarding_tag_food_delivery),
                OnboardingStarterApp("ru.dodopizza.app", "Додо Пицца", shortTagRes = R.string.onboarding_tag_food_delivery)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_BANKS,
            titleRes = R.string.onboarding_starter_cat_banks,
            icon = StarterCategoryIcon.BANKS,
            sourceSlugs = listOf("finance"),
            apps = listOf(
                OnboardingStarterApp("ru.sberbankmobile", "СберБанк", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("com.idamob.tinkoff.android", "Т-Банк", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.alfabank.mobile.android", "Альфа-Банк", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.vtb24.mobilebanking.android", "ВТБ Онлайн", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.gazprombank.android.mobilebank.app", "Газпромбанк", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.ozon.fintech.finance", "Ozon Банк", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("com.yandex.bank", "Яндекс Пэй", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.sovcomcard.halva.v1", "Халва", shortTagRes = R.string.onboarding_tag_bank),
                OnboardingStarterApp("ru.nspk.mirpay", "Mir Pay", shortTagRes = R.string.onboarding_tag_payments),
                OnboardingStarterApp("ru.nspk.sbpay", "СБПэй", shortTagRes = R.string.onboarding_tag_payments),
                OnboardingStarterApp("ru.yoo.money", "ЮMoney", shortTagRes = R.string.onboarding_tag_payments)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_STATE,
            titleRes = R.string.onboarding_starter_cat_state,
            icon = StarterCategoryIcon.STATE,
            sourceSlugs = listOf("state", "finance"),
            apps = listOf(
                OnboardingStarterApp("ru.rostel", "Госуслуги", shortTagRes = R.string.onboarding_tag_state),
                OnboardingStarterApp("ru.gosuslugi.goskey", "Госключ", shortTagRes = R.string.onboarding_tag_state),
                OnboardingStarterApp("ru.fns.lkfl", "Налоги ФЛ", shortTagRes = R.string.onboarding_tag_taxes),
                OnboardingStarterApp("com.gnivts.selfemployed", "Мой налог", shortTagRes = R.string.onboarding_tag_taxes),
                OnboardingStarterApp("ru.gosuslugi.auto", "Госуслуги Авто", shortTagRes = R.string.onboarding_tag_state),
                OnboardingStarterApp("ru.sigma.gisgkh", "Госуслуги Дом", shortTagRes = R.string.onboarding_tag_state),
                OnboardingStarterApp("ru.sitesoft.fssp", "ФССП", shortTagRes = R.string.onboarding_tag_state)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_SOCIAL,
            titleRes = R.string.onboarding_starter_cat_social,
            icon = StarterCategoryIcon.SOCIAL,
            sourceSlugs = listOf("social", "tools"),
            apps = listOf(
                OnboardingStarterApp("org.telegram.messenger.web", "Telegram", shortTagRes = R.string.onboarding_tag_messenger),
                OnboardingStarterApp("com.vkontakte.android", "ВКонтакте", shortTagRes = R.string.onboarding_tag_social),
                OnboardingStarterApp("ru.oneme.app", "MAX", shortTagRes = R.string.onboarding_tag_messenger),
                OnboardingStarterApp("ru.ok.android", "Одноклассники", shortTagRes = R.string.onboarding_tag_social),
                OnboardingStarterApp("ru.mail.mailapp", "Почта Mail", shortTagRes = R.string.onboarding_tag_mail),
                OnboardingStarterApp("ru.yandex.mail", "Яндекс Почта", shortTagRes = R.string.onboarding_tag_mail),
                OnboardingStarterApp("ru.yandex.telemost", "Яндекс Телемост", shortTagRes = R.string.onboarding_tag_video_calls)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_TRANSPORT,
            titleRes = R.string.onboarding_starter_cat_transport,
            icon = StarterCategoryIcon.TRANSPORT,
            sourceSlugs = listOf("transport", "travelling"),
            apps = listOf(
                OnboardingStarterApp("ru.yandex.taxi", "Яндекс Go", shortTagRes = R.string.onboarding_tag_taxi),
                OnboardingStarterApp("ru.yandex.yandexmaps", "Яндекс Карты", shortTagRes = R.string.onboarding_tag_maps),
                OnboardingStarterApp("ru.dublgis.dgismobile", "2ГИС", shortTagRes = R.string.onboarding_tag_maps),
                OnboardingStarterApp("ru.yandex.yandexnavi", "Яндекс Навигатор", shortTagRes = R.string.onboarding_tag_maps),
                OnboardingStarterApp("ru.yandex.mobile.gasstations", "Яндекс Заправки", shortTagRes = R.string.onboarding_tag_fuel),
                OnboardingStarterApp("com.punicapp.whoosh", "Whoosh", shortTagRes = R.string.onboarding_tag_scooters),
                OnboardingStarterApp("ru.rzd.pass", "РЖД Пассажирам", shortTagRes = R.string.onboarding_tag_tickets),
                OnboardingStarterApp("ru.aviasales", "Авиасейлс", shortTagRes = R.string.onboarding_tag_tickets)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_MEDIA,
            titleRes = R.string.onboarding_starter_cat_media,
            icon = StarterCategoryIcon.MEDIA,
            sourceSlugs = listOf("entertainment"),
            apps = listOf(
                OnboardingStarterApp("ru.kinopoisk", "Кинопоиск", shortTagRes = R.string.onboarding_tag_cinema),
                OnboardingStarterApp("ru.yandex.music", "Яндекс Музыка", shortTagRes = R.string.onboarding_tag_music),
                OnboardingStarterApp("com.vk.vkvideo", "VK Видео", shortTagRes = R.string.onboarding_tag_video),
                OnboardingStarterApp("ru.rutube.app", "RUTUBE", shortTagRes = R.string.onboarding_tag_video),
                OnboardingStarterApp("ru.ivi.client", "Иви", shortTagRes = R.string.onboarding_tag_cinema),
                OnboardingStarterApp("com.zvooq.openplay", "Звук", shortTagRes = R.string.onboarding_tag_music)
            )
        ),
        OnboardingStarterCategory(
            id = CATEGORY_TELECOM_HEALTH,
            titleRes = R.string.onboarding_starter_cat_telecom_health,
            icon = StarterCategoryIcon.TELECOM_HEALTH,
            sourceSlugs = listOf("tools", "health"),
            apps = listOf(
                OnboardingStarterApp("ru.mts.mymts", "Мой МТС", shortTagRes = R.string.onboarding_tag_telecom),
                OnboardingStarterApp("ru.beeline.services", "Билайн", shortTagRes = R.string.onboarding_tag_telecom),
                OnboardingStarterApp("ru.megafon.mlk", "МегаФон", shortTagRes = R.string.onboarding_tag_telecom),
                OnboardingStarterApp("ru.tele2.mytele2", "t2", shortTagRes = R.string.onboarding_tag_telecom),
                OnboardingStarterApp("ru.yota.android", "Yota", shortTagRes = R.string.onboarding_tag_telecom),
                OnboardingStarterApp("com.programmisty.emiasapp", "ЕМИАС.ИНФО", shortTagRes = R.string.onboarding_tag_health),
                OnboardingStarterApp("ru.apteka", "Аптека.ру", shortTagRes = R.string.onboarding_tag_pharmacy),
                OnboardingStarterApp("ru.uteka.app", "Ютека", shortTagRes = R.string.onboarding_tag_pharmacy),
                OnboardingStarterApp("ru.getpharma.eapteka", "ЕАПТЕКА", shortTagRes = R.string.onboarding_tag_pharmacy)
            )
        )
    )

    /**
     * Builds the full list of starter categories, appending the dynamic Wy Store foreign apps
     * category whenever [libraryEnabled] is true and [libraryCards] is non-empty.
     */
    fun categories(
        libraryEnabled: Boolean,
        libraryCards: List<LibraryCard>,
        locale: String = "ru_RU"
    ): List<OnboardingStarterCategory> {
        if (!libraryEnabled || libraryCards.isEmpty()) return STATIC_CATEGORIES
        val foreignApps = libraryCards
            .distinctBy { it.packageName }
            .map { card ->
                val localized = LibraryCatalogPolicy.cardToApp(card, locale)
                OnboardingStarterApp(
                    packageName = card.packageName,
                    displayName = localized.name.ifBlank { card.title },
                    shortTag = card.developer.ifBlank { localized.shortDescription },
                    shortTagRes = null,
                    source = ManagedSource.WY_STORE,
                    iconUrl = card.iconUrl
                )
            }
        if (foreignApps.isEmpty()) return STATIC_CATEGORIES
        return STATIC_CATEGORIES + OnboardingStarterCategory(
            id = CATEGORY_FOREIGN_LIBRARY,
            titleRes = R.string.onboarding_starter_cat_foreign,
            icon = StarterCategoryIcon.FOREIGN_LIBRARY,
            sourceSlugs = emptyList(),
            apps = foreignApps,
            source = ManagedSource.WY_STORE
        )
    }

    /** Returns apps in [category] that are currently selected and not already installed. */
    fun selectedAppsInCategory(
        category: OnboardingStarterCategory,
        selectedPackages: Set<String>,
        installedPackages: Set<String> = emptySet()
    ): List<OnboardingStarterApp> =
        category.apps.filter { it.packageName in selectedPackages && it.packageName !in installedPackages }

    /** Returns up to [limit] example display names for a category preview line. */
    fun visiblePreviewExamples(
        category: OnboardingStarterCategory,
        limit: Int = 3
    ): List<String> =
        category.apps.take(limit.coerceAtLeast(0)).map { it.displayName }

    /** Counts unique selected non-installed starter apps across [categories]. */
    fun totalSelected(
        categories: List<OnboardingStarterCategory>,
        selectedPackages: Set<String>,
        installedPackages: Set<String> = emptySet()
    ): Int = resolveSelectedApps(categories, selectedPackages, installedPackages).size

    /** Resolves unique selected non-installed starter apps across [categories] in display order. */
    fun resolveSelectedApps(
        categories: List<OnboardingStarterCategory>,
        selectedPackages: Set<String>,
        installedPackages: Set<String> = emptySet()
    ): List<OnboardingStarterApp> {
        if (selectedPackages.isEmpty()) return emptyList()
        val seen = mutableSetOf<String>()
        val result = mutableListOf<OnboardingStarterApp>()
        for (category in categories) {
            for (app in category.apps) {
                if (app.packageName in selectedPackages &&
                    app.packageName !in installedPackages &&
                    seen.add(app.packageName)
                ) {
                    result += app
                }
            }
        }
        return result
    }

    /** Counts apps in [category] that are already installed on the device. */
    fun installedCountInCategory(
        category: OnboardingStarterCategory,
        installedPackages: Set<String>
    ): Int = category.apps.count { it.packageName in installedPackages }
}
