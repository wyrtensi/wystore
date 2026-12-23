package dev.wystore.data

import dev.wystore.R

/**
 * A Wy Store category, assembled from the source catalogue rather than mirroring it.
 *
 * RuStore's own sections are broad ("Финансы", "Покупки") and mix, for example, banks with payday
 * loan apps. These categories are the ones a user actually shops by, so each names the source
 * sections to pull cards from and, where the section is too broad, the exact packages that belong.
 *
 * @param sourceSlugs RuStore sections to read cards from, in order.
 * @param packages ordered allowlist. Empty means "everything the sections return".
 */
data class CuratedCategory(
    val slug: String,
    val title: String,
    val titleRes: Int,
    val iconUrl: String?,
    val sourceSlugs: List<String>,
    val packages: List<String> = emptyList()
) {
    /** [title] stays as the value the cache and the tests read; [titleRes] is what a screen shows. */
    fun toStoreCategory(): StoreCategory =
        StoreCategory(slug = slug, title = title, iconUrl = iconUrl, titleRes = titleRes)

    /**
     * Orders and filters cards fetched from [sourceSlugs]. With an allowlist the result follows the
     * curated order; without one the source's own ranking is kept.
     */
    fun select(apps: List<StoreApp>): List<StoreApp> {
        val unique = apps.distinctBy { it.packageName }
        if (packages.isEmpty()) return unique
        val byPackage = unique.associateBy { it.packageName }
        return packages.mapNotNull { byPackage[it] }
    }

    /** Pages to read per source section; an allowlisted app can sit past the first page. */
    val pagesPerSource: Int get() = if (packages.isEmpty()) 1 else 2
}

/**
 * The curated sections offered on Home.
 *
 * Every package here was checked against the source catalogue rather than guessed: a name that does
 * not exist would simply be dropped by [CuratedCategory.select], leaving a category quietly short
 * of what it claims to cover.
 */
object CuratedCategories {

    private const val ICON = "https://static.rustore.ru/icon"

    val ALL: List<CuratedCategory> = listOf(
        CuratedCategory(
            slug = "wy-banks",
            title = "Банки и платежи",
            titleRes = R.string.wy_category_banks,
            iconUrl = "$ICON/finance.svg",
            sourceSlugs = listOf("finance"),
            packages = listOf(
                "ru.sberbankmobile",
                "com.idamob.tinkoff.android",
                "ru.vtb24.mobilebanking.android",
                "ru.alfabank.mobile.android",
                "ru.gazprombank.android.mobilebank.app",
                "logo.com.mbanking",
                "ru.rshb.dbo",
                "ru.otpbank.mobile",
                "ru.bankuralsib.mb.android",
                "ru.sovcomcard.halva.v1",
                "ru.ozon.fintech.finance",
                "ru.wildberries.bank",
                "com.yandex.bank",
                "ru.lewis.dbo",
                "ru.yoo.money",
                "ru.nspk.mirpay",
                "ru.nspk.sbpay",
                "ru.sberbank.investor",
                "ru.tinkoff.investing",
                "com.moex.finuslugi",
                "ru.alfastrah.app",
                "ru.gibdd_pay.app",
                "ru.sberbank.sberkids"
            )
        ),
        CuratedCategory(
            slug = "wy-marketplaces",
            title = "Маркетплейсы",
            titleRes = R.string.wy_category_marketplaces,
            iconUrl = "$ICON/purchases.svg",
            sourceSlugs = listOf("purchases"),
            packages = listOf(
                "ru.ozon.app.android",
                "com.wildberries.ru",
                "ru.beru.android",
                "ru.megamarket.marketplace",
                "ru.aliexpress.buyer",
                "com.kazanexpress.ke_app",
                "ru.ozon.select",
                "com.lamoda.lite",
                "ru.dns.shop.android",
                "ru.filit.mvideo.b2c",
                "ru.sportmaster.app",
                "ru.detmir.dmbonus",
                "ru.bestprice.fixprice",
                "goldapple.ru.goldapple.customers",
                "ru.letu",
                "ru.rivegauche.app",
                "ru.sunlight.sunlight",
                "ru.sokolov.android",
                "ru.leroymerlin.mobile",
                "com.notissimus.allinstruments.android",
                "ru.kari.android",
                "com.gloriajeans.mobile",
                "com.logistic.sdek",
                "com.edadeal.android",
                "ru.cardsmobile.mw3",
                "com.flowwow"
            )
        ),
        CuratedCategory(
            slug = "wy-food",
            title = "Продукты и еда",
            titleRes = R.string.wy_category_food,
            iconUrl = "$ICON/foodAndDrink.svg",
            sourceSlugs = listOf("foodanddrink"),
            packages = listOf(
                "ru.tander.magnit",
                "ru.pyaterochka.app.browser",
                "com.icemobile.lenta.prod",
                "ru.perekrestok.app",
                "ru.vkusvill",
                "ru.sbcs.store",
                "com.yandex.lavka",
                "ru.instamart",
                "ru.ozon.fresh",
                "ru.myauchan.droid",
                "club.chizhik",
                "com.ru.dixy",
                "ru.vcr.verniy_all",
                "ru.mntk.dostavka.prod",
                "ru.reksoft.okey",
                "ru.myspar",
                "www.metro.com",
                "ru.globus.app",
                "ru.napoleonit.kb",
                "ru.bristol.bristol_app",
                "ru.winelab",
                "ru.foodfox.client",
                "com.deliveryclub",
                "ru.dodopizza.app",
                "com.apegroup.mcdonaldsrussia",
                "ru.kfc.kfc_delivery",
                "ru.burgerking",
                "ru.farfor",
                "ru.chibbis"
            )
        ),
        CuratedCategory(
            slug = "wy-state",
            title = "Госуслуги",
            titleRes = R.string.wy_category_state,
            iconUrl = "$ICON/state.svg",
            // "Налоги ФЛ" and "Мой налог" are filed under Финансы by the source but belong here.
            sourceSlugs = listOf("state", "finance"),
            packages = listOf(
                "ru.rostel",
                "ru.gosuslugi.goskey",
                "ru.fns.lkfl",
                "com.gnivts.selfemployed",
                "ru.sigma.gisgkh",
                "ru.gosuslugi.auto",
                "ru.rtlabs.mobile.ebs.gosuslugi.android",
                "ru.gosuslugi.pos",
                "ru.gosuslugi.culture",
                "ru.fanid",
                "ru.altarix.mos.pgu",
                "ru.mos.app",
                "ru.mos.ed",
                "ru.netvoxlab.mydocapp",
                "ru.sitesoft.fssp",
                "io.citizens.security",
                "ru.trudvsem.mobile",
                "ru.gnivc.lkip",
                "ru.mosreg.uslugi.mobile.beta",
                "ru.dobro"
            )
        ),
        CuratedCategory(
            slug = "wy-social",
            title = "Общение",
            titleRes = R.string.wy_category_social,
            iconUrl = "$ICON/social.svg",
            sourceSlugs = listOf("social", "tools"),
            packages = listOf(
                "ru.oneme.app",
                "org.telegram.messenger.web",
                "com.vkontakte.android",
                "ru.ok.android",
                "com.vk.im",
                "ru.zen.android",
                "ru.yandex.telemost",
                "live.vkplay.app",
                "ru.mail.mailapp",
                "ru.yandex.mail",
                "ru.mail.cloud"
            )
        ),
        CuratedCategory(
            slug = "wy-media",
            title = "Кино и музыка",
            titleRes = R.string.wy_category_media,
            iconUrl = "$ICON/entertainment.svg",
            sourceSlugs = listOf("entertainment"),
            packages = listOf(
                "com.vk.vkvideo",
                "ru.rutube.app",
                "ru.kinopoisk",
                "ru.ivi.client",
                "ru.more.play",
                "ru.rt.video.app.mobile",
                "ru.mts.mtstv",
                "ru.yandex.music",
                "com.uma.musicvk",
                "com.zvooq.openplay",
                "ru.mts.music.android",
                "ru.stoloto.mobile"
            )
        ),
        CuratedCategory(
            slug = "wy-transport",
            title = "Транспорт",
            titleRes = R.string.wy_category_transport,
            iconUrl = "$ICON/transport.svg",
            sourceSlugs = listOf("transport"),
            packages = listOf(
                "ru.yandex.taxi",
                "ru.yandex.yandexmaps",
                "ru.yandex.yandexnavi",
                "ru.dublgis.dgismobile",
                "com.taxsee.taxsee",
                "youdrive.today",
                "ru.urentbike.app",
                "com.punicapp.whoosh",
                "ru.mosmetro.metro",
                "ru.russianhighways.mobile",
                "com.gpn.azs",
                "ru.serebryakovas.lukoilmobileapp",
                "ru.tatneft.gasstations",
                "ru.yandex.mobile.gasstations",
                "ru.drom.pdd.android.app"
            )
        ),
        CuratedCategory(
            slug = "wy-travel",
            title = "Путешествия",
            titleRes = R.string.wy_category_travel,
            iconUrl = "$ICON/travelling.svg",
            sourceSlugs = listOf("travelling"),
            packages = listOf(
                "ru.rzd.pass",
                "ru.tutu.tutu_emp",
                "ru.yandex.travel",
                "ru.yandex.rasp",
                "ru.aviasales",
                "travel.ozon.mobile",
                "ru.aeroflot",
                "ru.s7.android",
                "ru.ostrovok.android",
                "ru.sutochno_redesign",
                "otello.dgis.ru",
                "com.avito.android",
                "com.mapswithme.maps.pro"
            )
        ),
        CuratedCategory(
            slug = "wy-health",
            title = "Здоровье и аптеки",
            titleRes = R.string.wy_category_health,
            iconUrl = "$ICON/health.svg",
            sourceSlugs = listOf("health"),
            packages = listOf(
                "com.programmisty.emiasapp",
                "com.docdoc.docdoc",
                "ru.medtochka",
                "ru.swan.kvrachu",
                "com.invitro.app",
                "ru.apteka",
                "com.apteka.sklad",
                "ru.uteka.app",
                "ru.getpharma.eapteka",
                "ru.zdravcity.app",
                "com.platfomni.vita",
                "com.aptekarsk.pz",
                "ru.neopharm.stolichki",
                "ru.apteki.plus",
                "com.platfomni.saas.ma",
                "ru.sogaz.app"
            )
        ),
        CuratedCategory(
            slug = "wy-telecom",
            title = "Связь",
            titleRes = R.string.wy_category_telecom,
            iconUrl = "$ICON/tools.svg",
            sourceSlugs = listOf("tools"),
            packages = listOf(
                "ru.mts.mymts",
                "ru.beeline.services",
                "ru.megafon.mlk",
                "ru.tele2.mytele2",
                "ru.yota.android",
                "ru.sber.telecom"
            )
        )
    )

    fun find(slug: String): CuratedCategory? = ALL.firstOrNull { it.slug == slug }

    /** Curated categories are shown first; the source's own sections stay available below them. */
    /**
     * Wy Store's own sections first, each followed by the source sections it is built from.
     *
     * The two used to be concatenated: ten curated sections, then everything the source publishes.
     * That put "Продукты и еда" at the front of the rail and "Еда и напитки" - the section it is
     * assembled out of - eight tiles further along, so the two nearest neighbours in meaning were
     * the furthest apart on screen. A section already declares which of the source's it reads;
     * that is the affinity, and it decides the order.
     */
    fun merge(sourceCategories: List<StoreCategory>): List<StoreCategory> {
        val curatedSlugs = ALL.mapTo(mutableSetOf()) { it.slug }
        val bySlug = sourceCategories.associateBy { it.slug }
        val placed = mutableSetOf<String>()
        val ordered = mutableListOf<StoreCategory>()
        for (curated in ALL) {
            ordered += curated.toStoreCategory()
            for (slug in curated.sourceSlugs) {
                // A source section belongs to whichever curated section names it first: several
                // read "finance" or "tools", and a tile must not appear twice in one rail.
                if (slug in curatedSlugs || !placed.add(slug)) continue
                bySlug[slug]?.let { source ->
                    // A source section that publishes no icon borrows the one from the curated
                    // section built on it: they stand for the same shelf, and a tile without a
                    // picture is the only one in a grid with nothing in its corner.
                    ordered += if (source.iconUrl.isNullOrBlank()) {
                        source.copy(iconUrl = curated.iconUrl)
                    } else {
                        source
                    }
                }
            }
        }
        ordered += sourceCategories.filterNot { it.slug in curatedSlugs || it.slug in placed }
        return ordered
    }

    /**
     * Categories ordered for Search-based category browsing.
     *
     * When [useSourceCategories] is true, keeps the catalogue's own sections while borrowing icons
     * from matching curated shelves so no tile is left blank; otherwise returns [merge].
     */
    fun browseCategories(
        sourceCategories: List<StoreCategory>,
        useSourceCategories: Boolean = true
    ): List<StoreCategory> {
        if (!useSourceCategories) return merge(sourceCategories)
        val fallbackIconBySourceSlug = buildMap {
            for (curated in ALL) {
                val icon = curated.iconUrl ?: continue
                for (slug in curated.sourceSlugs) {
                    putIfAbsent(slug, icon)
                }
            }
        }
        return sourceCategories
            .distinctBy { it.slug }
            .map { category ->
                if (category.iconUrl.isNullOrBlank()) {
                    category.copy(iconUrl = fallbackIconBySourceSlug[category.slug])
                } else {
                    category
                }
            }
    }

    /**
     * Finds categories matching a Search query by slug, title, or Russian/English category
     * keywords so Search can offer direct category jump chips.
     */
    fun matchingQuery(
        query: String,
        categories: List<StoreCategory> = ALL.map { it.toStoreCategory() }
    ): List<StoreCategory> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return categories.filter { category ->
            val slug = category.slug.lowercase()
            slug.contains(needle) ||
                category.title.contains(needle, ignoreCase = true) ||
                CATEGORY_SEARCH_KEYWORDS[slug].orEmpty().any { it.contains(needle) }
        }
    }

    /** Maps a Wy Store curated or RuStore category slug to matching [GitHubCategories] slugs. */
    fun githubCategoriesFor(slug: String): List<String> =
        GITHUB_CATEGORY_MAP[slug.trim().lowercase()].orEmpty()

    /** Maps a Wy Store, RuStore, or GitHub category slug to standard F-Droid v2 category names. */
    fun fdroidCategoriesFor(slug: String): List<String> =
        FDROID_CATEGORY_MAP[slug.trim().lowercase()].orEmpty()

    /**
     * Maps a standard F-Droid v2 category name (e.g. `"Internet"`, `"Multimedia"`) to a known
     * Wy Store category slug that already has localized labels in `CategoryLabels`.
     */
    fun slugForFDroidCategory(fdroidCategory: String): String =
        FDROID_TO_WYSTORE_SLUG[fdroidCategory.trim().lowercase()] ?: fdroidCategory.trim().lowercase()

    private val CATEGORY_SEARCH_KEYWORDS: Map<String, List<String>> = mapOf(
        "wy-banks" to listOf("банк", "платеж", "финанс", "bank", "finance", "payment"),
        "wy-marketplaces" to listOf("маркетплейс", "покупк", "магазин", "marketplace", "shopping"),
        "wy-food" to listOf("еда", "продукт", "доставк", "food", "grocery", "delivery"),
        "wy-state" to listOf("госуслуг", "налог", "государств", "government", "state", "tax"),
        "wy-social" to listOf("общен", "мессенджер", "соцсет", "social", "chat", "messenger"),
        "wy-media" to listOf("кино", "музык", "видео", "media", "video", "music", "entertainment"),
        "wy-transport" to listOf("транспорт", "такси", "карт", "навигац", "transport", "taxi", "maps"),
        "wy-travel" to listOf("путешеств", "билет", "отел", "travel", "flights", "hotels"),
        "wy-health" to listOf("здоровь", "аптек", "медиц", "health", "pharmacy", "medicine"),
        "wy-telecom" to listOf("связь", "оператор", "мобильн", "telecom", "carrier")
    )

    private val GITHUB_CATEGORY_MAP: Map<String, List<String>> = mapOf(
        "wy-social" to listOf(GitHubCategories.MESSENGERS),
        "social" to listOf(GitHubCategories.MESSENGERS),
        "wy-media" to listOf(GitHubCategories.MEDIA, GitHubCategories.MUSIC),
        "entertainment" to listOf(GitHubCategories.MEDIA, GitHubCategories.MUSIC),
        "video" to listOf(GitHubCategories.MEDIA),
        "tools" to listOf(GitHubCategories.UTILITIES, GitHubCategories.FILES, GitHubCategories.KEYBOARDS),
        "productivity" to listOf(GitHubCategories.PRODUCTIVITY),
        "books" to listOf(GitHubCategories.READING),
        "education" to listOf(GitHubCategories.LEARNING),
        "maps" to listOf(GitHubCategories.MAPS),
        "wy-transport" to listOf(GitHubCategories.MAPS),
        "news" to listOf(GitHubCategories.NEWS),
        "smarthome" to listOf(GitHubCategories.SMARTHOME),
        "games" to listOf(GitHubCategories.GAMES)
    )

    private val FDROID_CATEGORY_MAP: Map<String, List<String>> = mapOf(
        "browsers" to listOf("Internet"),
        "vpn" to listOf("Internet", "Connectivity", "Security"),
        "proxy" to listOf("Internet", "Connectivity"),
        "network" to listOf("Internet", "Connectivity"),
        "privacy" to listOf("Security", "Internet"),
        "security" to listOf("Security"),
        "messengers" to listOf("Internet", "Phone & SMS"),
        "wy-social" to listOf("Internet", "Phone & SMS"),
        "social" to listOf("Internet", "Phone & SMS"),
        "media" to listOf("Multimedia"),
        "music" to listOf("Multimedia"),
        "wy-media" to listOf("Multimedia"),
        "entertainment" to listOf("Multimedia"),
        "photos" to listOf("Graphics", "Multimedia"),
        "files" to listOf("System"),
        "utilities" to listOf("System", "Time", "Development"),
        "tools" to listOf("System", "Time", "Development"),
        "keyboards" to listOf("Writing", "System"),
        "reading" to listOf("Reading"),
        "books" to listOf("Reading"),
        "news" to listOf("Reading", "Internet"),
        "productivity" to listOf("Time", "Writing"),
        "learning" to listOf("Science & Education"),
        "education" to listOf("Science & Education"),
        "maps" to listOf("Navigation"),
        "wy-transport" to listOf("Navigation"),
        "transport" to listOf("Navigation"),
        "games" to listOf("Games"),
        "health" to listOf("Sports & Health"),
        "wy-health" to listOf("Sports & Health"),
        "finance" to listOf("Money"),
        "wy-banks" to listOf("Money")
    )

    private val FDROID_TO_WYSTORE_SLUG: Map<String, String> = mapOf(
        "internet" to "network",
        "connectivity" to "network",
        "multimedia" to "media",
        "system" to "utilities",
        "reading" to "reading",
        "security" to "security",
        "navigation" to "maps",
        "time" to "productivity",
        "writing" to "productivity",
        "science & education" to "learning",
        "games" to "games",
        "graphics" to "photos",
        "money" to "finance",
        "phone & sms" to "messengers",
        "sports & health" to "health",
        "theming" to "utilities",
        "development" to "utilities"
    )
}
