package dev.wystore.settings

import dev.wystore.data.StoreSettings
import dev.wystore.data.fdroid.FDroidRepositoryConfig
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.model.QueueMode

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Relative to Android display size and font preferences; medium is the unmodified system scale. */
enum class UiScale(val factor: Float) { SMALL(0.9f), MEDIUM(1f), LARGE(1.1f) }

enum class LayoutDensity { AUTO, STANDARD, COMPACT }

/** Which interface to show: decided from the device, or forced either way by the user. */
enum class DeviceType { AUTO, PHONE, TV }

/**
 * What a TV browses: RuStore's TV catalogue, its phone catalogue, or both side by side.
 *
 * Browsing only. Whatever the choice, a TV keeps updating every app Wy Store installed from either
 * catalogue - an app does not stop being looked after because the list it came from is hidden.
 */
enum class TvCatalog { TV, PHONE, BOTH }

/**
 * The languages the interface ships in.
 *
 * Every entry carries the tag its resources live under and its own name in its own language: a
 * picker that translates the names hides the one the reader is looking for. [tag] has to match the
 * `values-<tag>` directory and the entry in `locales_config.xml`, which is the list Android's own
 * per-app language picker reads.
 */
enum class AppLanguage(val tag: String, val endonym: String) {
    /** Whatever the device asks for; the only entry whose name has to be translated. */
    SYSTEM("", ""),
    RU("ru", "Русский"),
    EN("en", "English"),
    UK("uk", "Українська"),
    BE("be", "Беларуская"),
    KK("kk", "Қазақша"),
    UZ("uz", "Oʻzbekcha"),
    LV("lv", "Latviešu"),
    SR("sr", "Српски"),
    ZH("zh", "简体中文")
}

data class AppSettings(
    val wifiOnly: Boolean = true,
    /** Off by default: an update that waits for a charger is an update that never arrives. */
    val requiresCharging: Boolean = false,
    val allowMobileData: Boolean = false,
    val rootBackgroundDownloadsEnabled: Boolean = false,
    val rootSilentInstallEnabled: Boolean = false,
    /** Remove an app through root, without Android's dialog. Off by default: nothing asks first. */
    val rootSilentUninstallEnabled: Boolean = false,
    val preferredInstallMethod: PreferredInstallMethod = PreferredInstallMethod.STANDARD,
    val updateIntervalHours: Long = 24,
    val queueMode: QueueMode = QueueMode.SMART_PROMPTS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val uiScale: UiScale = UiScale.MEDIUM,
    val uiScalePercent: Int? = null,
    val textScalePercent: Int = UiScalePolicy.TEXT_SCALE_DEFAULT,
    val layoutDensity: LayoutDensity = LayoutDensity.AUTO,
    val deviceType: DeviceType = DeviceType.AUTO,
    val tvCatalog: TvCatalog = TvCatalog.TV,
    val language: AppLanguage = AppLanguage.SYSTEM,
    // Off: the app's own look is Wy Hub's. The wallpaper's colours are still one switch away.
    val dynamicColorEnabled: Boolean = false,
    val accent: AccentPreset = AccentPreset.ORANGE,
    val seasonalThemeEnabled: Boolean = true,
    val githubEnabled: Boolean = true,
    val libraryEnabled: Boolean = true,
    val fdroidEnabled: Boolean = true,
    val fdroidIzzyEnabled: Boolean = false,
    val fdroidRepositories: List<FDroidRepositoryConfig> = emptyList(),
    val readyNotificationsEnabled: Boolean = true,
    val updateNotificationSoundEnabled: Boolean = false,
    val errorNotificationsEnabled: Boolean = true,
    val checkSummaryNotificationsEnabled: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: Int = 23,
    val quietHoursEnd: Int = 8,
    val respectBatterySaver: Boolean = true,
    val selfUpdateEnabled: Boolean = true,
    /** Update an app Wy Store installed without stopping on Android's dialog. */
    val silentUpdatesEnabled: Boolean = true,
    /** Download compact ZSTD delta patches when the source supports them, falling back to full APKs. */
    val deltaPatchingEnabled: Boolean = true,
    /** Fetch an update as soon as a check finds it, instead of waiting to be asked. */
    val autoDownloadUpdates: Boolean = true,
    /** Hand a downloaded update straight to the installer instead of waiting for a tap. */
    val autoInstallUpdates: Boolean = true,
    /** The same for an app being installed for the first time. */
    val autoInstallNewApps: Boolean = true,
    /**
     * Whether a check looks at apps taken out of auto-updates at all.
     *
     * Off, and the switch means what it says: the app is not checked, nothing about it appears in
     * the queue, and it costs no request. On, the update is found and shown so it can be started by
     * hand - it is still never downloaded on its own, that is decided separately.
     */
    /**
     * Whose sections the catalogue is browsed by.
     *
     * The source's own by default - they are the catalogue as its publisher files it, and they
     * cover everything in it. Wy Store's own are one switch away: assembled out of the source's and
     * filtered, so "Банки и платежи" is banks rather than banks and payday loans.
     */
    val sourceCategories: Boolean = true,
    val showExcludedUpdates: Boolean = false,
    val searchSources: dev.wystore.data.SearchSources = dev.wystore.data.SearchSources.ALL,
    val artifactRetentionDays: Int = 7,
    val artifactStorageLimitMb: Int = 2_048,
    val continueChecksAfterGooglePlayUpdate: Boolean = false,
    val onboardingCompleted: Boolean = false
) {
    fun effectiveUiScalePercent(): Int =
        UiScalePolicy.normalizeUiScalePercent(uiScalePercent, uiScale)

    fun effectiveTextScalePercent(): Int =
        UiScalePolicy.normalizeTextScalePercent(textScalePercent)
}

fun AppSettings.toStoreSettings(): StoreSettings = StoreSettings(
    wifiOnly = wifiOnly,
    requiresCharging = requiresCharging,
    allowMobileData = allowMobileData,
    backgroundRootUpdates = rootSilentInstallEnabled,
    updateIntervalHours = updateIntervalHours,
    queueMode = queueMode,
    rootBackgroundDownloadsEnabled = rootBackgroundDownloadsEnabled,
    rootSilentInstallEnabled = rootSilentInstallEnabled,
    rootSilentUninstallEnabled = rootSilentUninstallEnabled,
    preferredInstallMethod = preferredInstallMethod,
    themeMode = themeMode,
    uiScale = uiScale,
    uiScalePercent = uiScalePercent,
    textScalePercent = textScalePercent,
    layoutDensity = layoutDensity,
    deviceType = deviceType,
    tvCatalog = tvCatalog,
    language = language,
    dynamicColorEnabled = dynamicColorEnabled,
    accent = accent,
    seasonalThemeEnabled = seasonalThemeEnabled,
    githubEnabled = githubEnabled,
    libraryEnabled = libraryEnabled,
    fdroidEnabled = fdroidEnabled,
    fdroidIzzyEnabled = fdroidIzzyEnabled,
    fdroidRepositories = fdroidRepositories,
    readyNotificationsEnabled = readyNotificationsEnabled,
    updateNotificationSoundEnabled = updateNotificationSoundEnabled,
    errorNotificationsEnabled = errorNotificationsEnabled,
    checkSummaryNotificationsEnabled = checkSummaryNotificationsEnabled,
    quietHoursEnabled = quietHoursEnabled,
    quietHoursStart = quietHoursStart,
    quietHoursEnd = quietHoursEnd,
    respectBatterySaver = respectBatterySaver,
    selfUpdateEnabled = selfUpdateEnabled,
    silentUpdatesEnabled = silentUpdatesEnabled,
    deltaPatchingEnabled = deltaPatchingEnabled,
    autoDownloadUpdates = autoDownloadUpdates,
    autoInstallUpdates = autoInstallUpdates,
    autoInstallNewApps = autoInstallNewApps,
    sourceCategories = sourceCategories,
    showExcludedUpdates = showExcludedUpdates,
    continueChecksAfterGooglePlayUpdate = continueChecksAfterGooglePlayUpdate,
    searchSources = searchSources,
    artifactRetentionDays = artifactRetentionDays,
    artifactStorageLimitMb = artifactStorageLimitMb,
    onboardingCompleted = onboardingCompleted
)

fun StoreSettings.toAppSettings(): AppSettings = AppSettings(
    wifiOnly = wifiOnly,
    requiresCharging = requiresCharging,
    allowMobileData = allowMobileData,
    rootBackgroundDownloadsEnabled = rootBackgroundDownloadsEnabled,
    rootSilentInstallEnabled = rootSilentInstallEnabled,
    rootSilentUninstallEnabled = rootSilentUninstallEnabled,
    preferredInstallMethod = preferredInstallMethod,
    updateIntervalHours = updateIntervalHours,
    queueMode = queueMode,
    themeMode = themeMode,
    uiScale = uiScale,
    uiScalePercent = uiScalePercent,
    textScalePercent = textScalePercent,
    layoutDensity = layoutDensity,
    deviceType = deviceType,
    tvCatalog = tvCatalog,
    language = language,
    dynamicColorEnabled = dynamicColorEnabled,
    accent = accent,
    seasonalThemeEnabled = seasonalThemeEnabled,
    githubEnabled = githubEnabled,
    libraryEnabled = libraryEnabled,
    fdroidEnabled = fdroidEnabled,
    fdroidIzzyEnabled = fdroidIzzyEnabled,
    fdroidRepositories = fdroidRepositories,
    readyNotificationsEnabled = readyNotificationsEnabled,
    updateNotificationSoundEnabled = updateNotificationSoundEnabled,
    errorNotificationsEnabled = errorNotificationsEnabled,
    checkSummaryNotificationsEnabled = checkSummaryNotificationsEnabled,
    quietHoursEnabled = quietHoursEnabled,
    quietHoursStart = quietHoursStart,
    quietHoursEnd = quietHoursEnd,
    respectBatterySaver = respectBatterySaver,
    selfUpdateEnabled = selfUpdateEnabled,
    silentUpdatesEnabled = silentUpdatesEnabled,
    deltaPatchingEnabled = deltaPatchingEnabled,
    autoDownloadUpdates = autoDownloadUpdates,
    autoInstallUpdates = autoInstallUpdates,
    autoInstallNewApps = autoInstallNewApps,
    sourceCategories = sourceCategories,
    showExcludedUpdates = showExcludedUpdates,
    continueChecksAfterGooglePlayUpdate = continueChecksAfterGooglePlayUpdate,
    searchSources = searchSources,
    artifactRetentionDays = artifactRetentionDays,
    artifactStorageLimitMb = artifactStorageLimitMb,
    onboardingCompleted = onboardingCompleted
)
