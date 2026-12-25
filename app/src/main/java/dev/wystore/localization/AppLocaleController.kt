package dev.wystore.localization

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import dev.wystore.settings.AppLanguage
import dev.wystore.ui.theme.ThemePolicy
import java.util.Locale

object AppLocaleController {

    fun toLocaleList(language: AppLanguage): LocaleListCompat {
        val tag = ThemePolicy.languageTag(language)
        return if (tag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
    }

    /**
     * The language the user picked here, in force immediately.
     * Returns `true` when the application locale list actually changed.
     */
    fun apply(language: AppLanguage): Boolean {
        val target = toLocaleList(language)
        if (AppCompatDelegate.getApplicationLocales() != target) {
            AppCompatDelegate.setApplicationLocales(target)
            return true
        }
        return false
    }

    /**
     * The same, at startup, where [AppLanguage.SYSTEM] means "leave it alone".
     *
     * From Android 13 the system has a per-app language picker of its own, fed by
     * `locales_config.xml`. Applying an empty locale list on every launch cleared whatever the user
     * had chosen there, so the app answered its own settings screen and ignored Android's.
     *
     * Returns `true` when [AppCompatDelegate.setApplicationLocales] was updated.
     */
    fun applyOnStartup(language: AppLanguage): Boolean {
        if (language == AppLanguage.SYSTEM) return false
        return apply(language)
    }

    /**
     * Returns a [Context] whose resources resolve strings in [language] on Android 9-12.
     *
     * On API < 33, `AppCompatDelegate` only overrides `AppCompatActivity` resources and leaves
     * `Application` resources in the system locale, causing ViewModel snackbars and background
     * worker notifications to appear in the wrong language. On API 33+, `LocaleManager` already
     * propagates the per-app locale to `applicationContext`.
     */
    fun localizedContext(
        context: Context,
        language: AppLanguage,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Context {
        if (!AppLanguageTags.requiresContextOverride(language, sdkInt)) return context
        val tag = ThemePolicy.languageTag(language)
        if (tag.isEmpty()) return context
        val config = Configuration(context.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return context.createConfigurationContext(config)
    }

    /**
     * The BCP-47 locale tag matching the active in-app language for [context].
     */
    fun effectiveLocaleTag(
        context: Context,
        language: AppLanguage,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): String {
        if (AppLanguageTags.requiresContextOverride(language, sdkInt)) {
            val tag = ThemePolicy.languageTag(language)
            if (tag.isNotEmpty()) return tag
        }
        return context.resources.configuration.locales[0]?.toLanguageTag().orEmpty()
    }

    /**
     * The language the picker should show as chosen - which is not always the one this app stored.
     *
     * A language set from Android's own settings never passes through here, so the stored value is
     * still [AppLanguage.SYSTEM] while the interface is in Ukrainian. The picker reads what is
     * actually in force rather than what was last tapped.
     */
    fun inForce(stored: AppLanguage): AppLanguage =
        AppLanguageTags.resolve(stored, AppCompatDelegate.getApplicationLocales().toLanguageTags())
}

/** Pure locale tag and API-level rules backing [AppLocaleController], testable on the JVM. */
object AppLanguageTags {

    private const val API_PER_APP_LOCALE_NATIVE = 33

    fun primaryLanguage(localeTag: String): String =
        localeTag.substringBefore(',').trim().replace('_', '-').substringBefore('-').lowercase()

    fun resolve(stored: AppLanguage, appliedTags: String): AppLanguage {
        if (stored != AppLanguage.SYSTEM) return stored
        val applied = appliedTags.substringBefore(',').trim()
        if (applied.isEmpty()) return AppLanguage.SYSTEM
        // "uk", but also "uk-UA" and "zh-Hans-CN": the region is the device's business, not ours.
        val primary = primaryLanguage(applied)
        return AppLanguage.entries.firstOrNull { it.tag.isNotEmpty() && it.tag == primary }
            ?: AppLanguage.SYSTEM
    }

    /**
     * Below Android 13 (API 33), `applicationContext` does not inherit `AppCompatDelegate`
     * per-app locales, so non-system selections need a `createConfigurationContext` override.
     */
    fun requiresContextOverride(language: AppLanguage, sdkInt: Int): Boolean =
        sdkInt < API_PER_APP_LOCALE_NATIVE && language != AppLanguage.SYSTEM

    /**
     * True when `applyOnStartup` changed the application locale to a different primary language on
     * API < 33, which causes `AppCompatDelegate` to schedule an immediate Activity recreation.
     */
    fun willRecreateForStartupLocale(
        localeChanged: Boolean,
        currentLocaleTag: String,
        targetLanguage: AppLanguage,
        sdkInt: Int
    ): Boolean {
        if (!localeChanged || sdkInt >= API_PER_APP_LOCALE_NATIVE) return false
        if (targetLanguage == AppLanguage.SYSTEM) return false
        val targetTag = primaryLanguage(targetLanguage.tag)
        if (targetTag.isEmpty()) return false
        return primaryLanguage(currentLocaleTag) != targetTag
    }
}
