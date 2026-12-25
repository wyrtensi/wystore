package dev.wystore.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.wystore.data.fdroid.FDroidRepositoryConfig
import dev.wystore.updates.InstallModePolicy
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.model.QueueMode

/**
 * Reads and writes [AppSettings] as DataStore preferences.
 *
 * The rule this file exists to keep: **a key is written only when its value actually changes.**
 *
 * Saving one switch used to persist all twenty-five keys, which quietly turned every untouched
 * default into a stored answer. From then on the phone was pinned to whatever the defaults were on
 * the day its owner first opened Settings: a later, better default could never reach it, and the
 * only way to deliver one was to overwrite the record — which overwrites a deliberate choice just
 * as readily as an inherited default.
 *
 * Leaving an untouched key absent keeps the two apart. An absent key means "no opinion" and follows
 * the default in [read], so a changed default arrives with the next update on its own; a key that is
 * present was set by the user and is never touched again.
 */
internal object SettingsCodec {

    val KEY_WIFI_ONLY = booleanPreferencesKey("wifi_only")
    val KEY_REQUIRES_CHARGING = booleanPreferencesKey("requires_charging")
    val KEY_ALLOW_MOBILE_DATA = booleanPreferencesKey("allow_mobile_data")
    val KEY_ROOT_BG_DOWNLOADS = booleanPreferencesKey("root_background_downloads")
    val KEY_ROOT_SILENT_INSTALL = booleanPreferencesKey("root_silent_install")
    val KEY_ROOT_SILENT_UNINSTALL = booleanPreferencesKey("root_silent_uninstall")
    val KEY_PREFERRED_INSTALL_METHOD = stringPreferencesKey("preferred_install_method")
    val KEY_UPDATE_INTERVAL_HOURS = longPreferencesKey("interval_hours")
    val KEY_QUEUE_MODE = stringPreferencesKey("queue_mode")
    val KEY_SEARCH_SOURCES = stringPreferencesKey("search_sources")
    val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    val KEY_UI_SCALE = stringPreferencesKey("ui_scale")
    val KEY_UI_SCALE_PERCENT = intPreferencesKey("ui_scale_percent")
    val KEY_TEXT_SCALE_PERCENT = intPreferencesKey("text_scale_percent")
    val KEY_LAYOUT_DENSITY = stringPreferencesKey("layout_density")
    val KEY_DEVICE_TYPE = stringPreferencesKey("device_type")
    val KEY_TV_CATALOG = stringPreferencesKey("tv_catalog")
    val KEY_LANGUAGE = stringPreferencesKey("language")
    val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val KEY_ACCENT = stringPreferencesKey("accent")
    val KEY_SEASONAL_THEME_ENABLED = booleanPreferencesKey("seasonal_theme_enabled")
    val KEY_GITHUB_ENABLED = booleanPreferencesKey("github_enabled")
    val KEY_LIBRARY_ENABLED = booleanPreferencesKey("library_enabled")
    val KEY_FDROID_ENABLED = booleanPreferencesKey("fdroid_enabled")
    val KEY_FDROID_IZZY_ENABLED = booleanPreferencesKey("fdroid_izzy_enabled")
    val KEY_FDROID_REPOSITORIES = stringPreferencesKey("fdroid_repositories")
    val KEY_READY_NOTIFICATIONS = booleanPreferencesKey("ready_notifications")
    val KEY_UPDATE_NOTIFICATION_SOUND = booleanPreferencesKey("update_notification_sound")
    val KEY_ERROR_NOTIFICATIONS = booleanPreferencesKey("error_notifications")
    val KEY_CHECK_SUMMARY_NOTIFICATIONS = booleanPreferencesKey("check_summary_notifications")
    val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
    val KEY_QUIET_HOURS_START = intPreferencesKey("quiet_hours_start")
    val KEY_QUIET_HOURS_END = intPreferencesKey("quiet_hours_end")
    val KEY_RESPECT_BATTERY_SAVER = booleanPreferencesKey("respect_battery_saver")
    val KEY_SELF_UPDATE_ENABLED = booleanPreferencesKey("self_update_enabled")
    val KEY_SILENT_UPDATES = booleanPreferencesKey("silent_updates")
    val KEY_DELTA_PATCHING_ENABLED = booleanPreferencesKey("delta_patching_enabled")
    val KEY_AUTO_DOWNLOAD_UPDATES = booleanPreferencesKey("auto_download_updates")
    val KEY_AUTO_INSTALL_UPDATES = booleanPreferencesKey("auto_install_updates")
    val KEY_AUTO_INSTALL_NEW_APPS = booleanPreferencesKey("auto_install_new_apps")
    val KEY_SHOW_EXCLUDED_UPDATES = booleanPreferencesKey("show_excluded_updates")
    val KEY_CONTINUE_CHECKS_AFTER_GOOGLE_PLAY_UPDATE = booleanPreferencesKey("continue_checks_after_google_play_update")
    val KEY_SOURCE_CATEGORIES = booleanPreferencesKey("source_categories")
    val KEY_ARTIFACT_RETENTION_DAYS = intPreferencesKey("retention_days")
    val KEY_ARTIFACT_STORAGE_LIMIT_MB = intPreferencesKey("storage_limit_mb")
    val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")

    private val gson = Gson()
    private val fdroidRepoListType = object : TypeToken<List<FDroidRepositoryConfig>>() {}.type

    // Names that StoreRepository used in SharedPreferences before DataStore became the single
    // source of truth. The SharedPreferences migration copies keys verbatim, so these are what an
    // upgrading install actually has on disk; without the fallbacks below every switch silently
    // reverts to its default.

    /** An absent key takes the default from [AppSettings], which is where defaults are declared. */
    fun read(prefs: Preferences): AppSettings {
        val defaults = AppSettings()
        val storedRootSilent = prefs[KEY_ROOT_SILENT_INSTALL]
        val preferredInstallMethod = prefs[KEY_PREFERRED_INSTALL_METHOD]?.let { raw ->
            runCatching { PreferredInstallMethod.valueOf(raw) }.getOrNull()
        } ?: InstallModePolicy.fromFlags(storedRootSilent ?: defaults.rootSilentInstallEnabled)
        val rootSilentInstall = storedRootSilent
            ?: (preferredInstallMethod == PreferredInstallMethod.ROOT)
        val uiScale = prefs[KEY_UI_SCALE]?.let { raw ->
            UiScale.entries.firstOrNull { it.name == raw }
        } ?: defaults.uiScale
        val uiScalePercent = prefs[KEY_UI_SCALE_PERCENT]?.let { raw ->
            UiScalePolicy.normalizeUiScalePercent(raw, uiScale)
        }
        val textScalePercent = prefs[KEY_TEXT_SCALE_PERCENT]?.let { raw ->
            UiScalePolicy.normalizeTextScalePercent(raw)
        } ?: defaults.textScalePercent
        return AppSettings(
            wifiOnly = prefs[KEY_WIFI_ONLY] ?: defaults.wifiOnly,
            requiresCharging = prefs[KEY_REQUIRES_CHARGING] ?: defaults.requiresCharging,
            allowMobileData = prefs[KEY_ALLOW_MOBILE_DATA] ?: defaults.allowMobileData,
            rootBackgroundDownloadsEnabled = prefs[KEY_ROOT_BG_DOWNLOADS]
                ?: defaults.rootBackgroundDownloadsEnabled,
            rootSilentInstallEnabled = rootSilentInstall,
            rootSilentUninstallEnabled = prefs[KEY_ROOT_SILENT_UNINSTALL]
                ?: defaults.rootSilentUninstallEnabled,
            preferredInstallMethod = preferredInstallMethod,
            updateIntervalHours = prefs[KEY_UPDATE_INTERVAL_HOURS] ?: defaults.updateIntervalHours,
            queueMode = prefs[KEY_QUEUE_MODE]?.let { raw ->
                runCatching { QueueMode.valueOf(raw) }.getOrNull()
            } ?: defaults.queueMode,
            themeMode = prefs[KEY_THEME_MODE]?.let { raw ->
                runCatching { ThemeMode.valueOf(raw) }.getOrNull()
            } ?: defaults.themeMode,
            uiScale = uiScale,
            uiScalePercent = uiScalePercent,
            textScalePercent = textScalePercent,
            layoutDensity = prefs[KEY_LAYOUT_DENSITY]?.let { raw ->
                LayoutDensity.entries.firstOrNull { it.name == raw }
            } ?: defaults.layoutDensity,
            deviceType = prefs[KEY_DEVICE_TYPE]?.let { raw ->
                runCatching { DeviceType.valueOf(raw) }.getOrNull()
            } ?: defaults.deviceType,
            tvCatalog = prefs[KEY_TV_CATALOG]?.let { raw ->
                runCatching { TvCatalog.valueOf(raw) }.getOrNull()
            } ?: defaults.tvCatalog,
            language = prefs[KEY_LANGUAGE]?.let { raw ->
                runCatching { AppLanguage.valueOf(raw) }.getOrNull()
            } ?: defaults.language,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: defaults.dynamicColorEnabled,
            accent = prefs[KEY_ACCENT]?.let { raw ->
                runCatching { AccentPreset.valueOf(raw) }.getOrNull()
            } ?: defaults.accent,
            seasonalThemeEnabled = prefs[KEY_SEASONAL_THEME_ENABLED] ?: defaults.seasonalThemeEnabled,
            githubEnabled = prefs[KEY_GITHUB_ENABLED] ?: defaults.githubEnabled,
            libraryEnabled = prefs[KEY_LIBRARY_ENABLED] ?: defaults.libraryEnabled,
            fdroidEnabled = prefs[KEY_FDROID_ENABLED] ?: defaults.fdroidEnabled,
            fdroidIzzyEnabled = prefs[KEY_FDROID_IZZY_ENABLED] ?: defaults.fdroidIzzyEnabled,
            fdroidRepositories = decodeFDroidRepositories(prefs[KEY_FDROID_REPOSITORIES]),
            readyNotificationsEnabled = prefs[KEY_READY_NOTIFICATIONS]
                ?: defaults.readyNotificationsEnabled,
            updateNotificationSoundEnabled = prefs[KEY_UPDATE_NOTIFICATION_SOUND]
                ?: defaults.updateNotificationSoundEnabled,
            errorNotificationsEnabled = prefs[KEY_ERROR_NOTIFICATIONS]
                ?: defaults.errorNotificationsEnabled,
            checkSummaryNotificationsEnabled = prefs[KEY_CHECK_SUMMARY_NOTIFICATIONS]
                ?: defaults.checkSummaryNotificationsEnabled,
            quietHoursEnabled = prefs[KEY_QUIET_HOURS_ENABLED] ?: defaults.quietHoursEnabled,
            quietHoursStart = prefs[KEY_QUIET_HOURS_START] ?: defaults.quietHoursStart,
            quietHoursEnd = prefs[KEY_QUIET_HOURS_END] ?: defaults.quietHoursEnd,
            respectBatterySaver = prefs[KEY_RESPECT_BATTERY_SAVER] ?: defaults.respectBatterySaver,
            selfUpdateEnabled = prefs[KEY_SELF_UPDATE_ENABLED] ?: defaults.selfUpdateEnabled,
            silentUpdatesEnabled = prefs[KEY_SILENT_UPDATES] ?: defaults.silentUpdatesEnabled,
            deltaPatchingEnabled = prefs[KEY_DELTA_PATCHING_ENABLED] ?: defaults.deltaPatchingEnabled,
            autoDownloadUpdates = prefs[KEY_AUTO_DOWNLOAD_UPDATES] ?: defaults.autoDownloadUpdates,
            autoInstallUpdates = prefs[KEY_AUTO_INSTALL_UPDATES] ?: defaults.autoInstallUpdates,
            autoInstallNewApps = prefs[KEY_AUTO_INSTALL_NEW_APPS] ?: defaults.autoInstallNewApps,
            showExcludedUpdates = prefs[KEY_SHOW_EXCLUDED_UPDATES] ?: defaults.showExcludedUpdates,
            continueChecksAfterGooglePlayUpdate = prefs[KEY_CONTINUE_CHECKS_AFTER_GOOGLE_PLAY_UPDATE]
                ?: defaults.continueChecksAfterGooglePlayUpdate,
            sourceCategories = prefs[KEY_SOURCE_CATEGORIES] ?: defaults.sourceCategories,
            searchSources = prefs[KEY_SEARCH_SOURCES]?.let { raw ->
                runCatching { dev.wystore.data.SearchSources.valueOf(raw) }.getOrNull()
            } ?: defaults.searchSources,
            artifactRetentionDays = prefs[KEY_ARTIFACT_RETENTION_DAYS] ?: defaults.artifactRetentionDays,
            artifactStorageLimitMb = prefs[KEY_ARTIFACT_STORAGE_LIMIT_MB] ?: defaults.artifactStorageLimitMb,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted
        )
    }

    /**
     * Persists the difference between [current] - what [read] returns right now - and [updated].
     *
     * [current] has to be the effective settings rather than the raw file, so a field the user
     * never touched compares equal to its default and stays out of the file.
     */
    fun write(prefs: MutablePreferences, current: AppSettings, updated: AppSettings) {
        prefs.put(KEY_WIFI_ONLY, updated.wifiOnly, current.wifiOnly)
        prefs.put(KEY_REQUIRES_CHARGING, updated.requiresCharging, current.requiresCharging)
        prefs.put(KEY_ALLOW_MOBILE_DATA, updated.allowMobileData, current.allowMobileData)
        prefs.put(
            KEY_ROOT_BG_DOWNLOADS,
            updated.rootBackgroundDownloadsEnabled,
            current.rootBackgroundDownloadsEnabled
        )
        prefs.put(
            KEY_ROOT_SILENT_INSTALL,
            updated.rootSilentInstallEnabled,
            current.rootSilentInstallEnabled
        )
        prefs.put(
            KEY_ROOT_SILENT_UNINSTALL,
            updated.rootSilentUninstallEnabled,
            current.rootSilentUninstallEnabled
        )
        prefs.put(
            KEY_PREFERRED_INSTALL_METHOD,
            updated.preferredInstallMethod.name,
            current.preferredInstallMethod.name
        )
        prefs.put(KEY_UPDATE_INTERVAL_HOURS, updated.updateIntervalHours, current.updateIntervalHours)
        prefs.put(KEY_QUEUE_MODE, updated.queueMode.name, current.queueMode.name)
        prefs.put(KEY_THEME_MODE, updated.themeMode.name, current.themeMode.name)
        prefs.put(KEY_UI_SCALE, updated.uiScale.name, current.uiScale.name)
        val updatedUiPercent = updated.uiScalePercent?.let {
            UiScalePolicy.normalizeUiScalePercent(it, updated.uiScale)
        }
        val currentUiPercent = current.uiScalePercent?.let {
            UiScalePolicy.normalizeUiScalePercent(it, current.uiScale)
        }
        if (updatedUiPercent != currentUiPercent) {
            if (updatedUiPercent == null) {
                prefs.remove(KEY_UI_SCALE_PERCENT)
            } else {
                prefs[KEY_UI_SCALE_PERCENT] = updatedUiPercent
            }
        }
        prefs.put(
            KEY_TEXT_SCALE_PERCENT,
            UiScalePolicy.normalizeTextScalePercent(updated.textScalePercent),
            UiScalePolicy.normalizeTextScalePercent(current.textScalePercent)
        )
        prefs.put(KEY_LAYOUT_DENSITY, updated.layoutDensity.name, current.layoutDensity.name)
        prefs.put(KEY_DEVICE_TYPE, updated.deviceType.name, current.deviceType.name)
        prefs.put(KEY_TV_CATALOG, updated.tvCatalog.name, current.tvCatalog.name)
        prefs.put(KEY_LANGUAGE, updated.language.name, current.language.name)
        prefs.put(KEY_DYNAMIC_COLOR, updated.dynamicColorEnabled, current.dynamicColorEnabled)
        prefs.put(KEY_ACCENT, updated.accent.name, current.accent.name)
        prefs.put(
            KEY_SEASONAL_THEME_ENABLED,
            updated.seasonalThemeEnabled,
            current.seasonalThemeEnabled
        )
        prefs.put(KEY_GITHUB_ENABLED, updated.githubEnabled, current.githubEnabled)
        prefs.put(KEY_LIBRARY_ENABLED, updated.libraryEnabled, current.libraryEnabled)
        prefs.put(KEY_FDROID_ENABLED, updated.fdroidEnabled, current.fdroidEnabled)
        prefs.put(KEY_FDROID_IZZY_ENABLED, updated.fdroidIzzyEnabled, current.fdroidIzzyEnabled)
        if (updated.fdroidRepositories != current.fdroidRepositories) {
            prefs[KEY_FDROID_REPOSITORIES] = encodeFDroidRepositories(updated.fdroidRepositories)
        }
        prefs.put(
            KEY_READY_NOTIFICATIONS,
            updated.readyNotificationsEnabled,
            current.readyNotificationsEnabled
        )
        prefs.put(
            KEY_UPDATE_NOTIFICATION_SOUND,
            updated.updateNotificationSoundEnabled,
            current.updateNotificationSoundEnabled
        )
        prefs.put(
            KEY_ERROR_NOTIFICATIONS,
            updated.errorNotificationsEnabled,
            current.errorNotificationsEnabled
        )
        prefs.put(
            KEY_CHECK_SUMMARY_NOTIFICATIONS,
            updated.checkSummaryNotificationsEnabled,
            current.checkSummaryNotificationsEnabled
        )
        prefs.put(KEY_QUIET_HOURS_ENABLED, updated.quietHoursEnabled, current.quietHoursEnabled)
        prefs.put(KEY_QUIET_HOURS_START, updated.quietHoursStart, current.quietHoursStart)
        prefs.put(KEY_QUIET_HOURS_END, updated.quietHoursEnd, current.quietHoursEnd)
        prefs.put(KEY_RESPECT_BATTERY_SAVER, updated.respectBatterySaver, current.respectBatterySaver)
        prefs.put(KEY_SELF_UPDATE_ENABLED, updated.selfUpdateEnabled, current.selfUpdateEnabled)
        prefs.put(KEY_SILENT_UPDATES, updated.silentUpdatesEnabled, current.silentUpdatesEnabled)
        prefs.put(KEY_DELTA_PATCHING_ENABLED, updated.deltaPatchingEnabled, current.deltaPatchingEnabled)
        prefs.put(KEY_AUTO_DOWNLOAD_UPDATES, updated.autoDownloadUpdates, current.autoDownloadUpdates)
        prefs.put(KEY_AUTO_INSTALL_UPDATES, updated.autoInstallUpdates, current.autoInstallUpdates)
        prefs.put(KEY_AUTO_INSTALL_NEW_APPS, updated.autoInstallNewApps, current.autoInstallNewApps)
        prefs.put(KEY_SHOW_EXCLUDED_UPDATES, updated.showExcludedUpdates, current.showExcludedUpdates)
        prefs.put(KEY_CONTINUE_CHECKS_AFTER_GOOGLE_PLAY_UPDATE,
            updated.continueChecksAfterGooglePlayUpdate, current.continueChecksAfterGooglePlayUpdate)
        prefs.put(KEY_SOURCE_CATEGORIES, updated.sourceCategories, current.sourceCategories)
        prefs.put(KEY_SEARCH_SOURCES, updated.searchSources.name, current.searchSources.name)
        prefs.put(
            KEY_ARTIFACT_RETENTION_DAYS,
            updated.artifactRetentionDays,
            current.artifactRetentionDays
        )
        prefs.put(
            KEY_ARTIFACT_STORAGE_LIMIT_MB,
            updated.artifactStorageLimitMb,
            current.artifactStorageLimitMb
        )
        prefs.put(
            KEY_ONBOARDING_COMPLETED,
            updated.onboardingCompleted,
            current.onboardingCompleted
        )
    }

    private fun decodeFDroidRepositories(raw: String?): List<FDroidRepositoryConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson<List<FDroidRepositoryConfig>>(raw, fdroidRepoListType).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun encodeFDroidRepositories(repos: List<FDroidRepositoryConfig>): String =
        gson.toJson(repos)

    private fun <T : Any> MutablePreferences.put(key: Preferences.Key<T>, updated: T, current: T) {
        if (updated != current) {
            this[key] = updated
        }
    }
}
