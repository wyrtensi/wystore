package dev.wystore.data

import dev.wystore.settings.AccentPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackLinksTest {

    @Test
    fun constantsMatchDocumentedUrls() {
        assertEquals("https://wystore.ru/feedback/", FeedbackLinks.FEEDBACK_BASE_URL)
        assertEquals("https://wystore.ru/donate/", FeedbackLinks.DONATE_BASE_URL)
        assertEquals("https://t.me/+_YytpJdDHgQ4OTYy", FeedbackLinks.TELEGRAM_COMMUNITY_CHAT_URL)
        assertEquals("https://t.me/wystore_feedback_bot", FeedbackLinks.TELEGRAM_FEEDBACK_BOT_URL)
    }

    @Test
    fun buildsMinimalDarkUrlWithoutOptionalParameters() {
        val url = FeedbackLinks.buildFeedbackUrl(
            isDark = true,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "ru"
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=dark&accent=f66c3f&lang=ru",
            url
        )
    }

    @Test
    fun buildsFullLightUrlWithRfc3986EncodingAndNoRawPlus() {
        val url = FeedbackLinks.buildFeedbackUrl(
            isDark = false,
            accentColorArgb = 0xFF3E95F5.toInt(),
            languageTag = "en-US",
            appVersion = "0.7.0-beta 1",
            androidVersion = "Android 15",
            deviceModel = "Galaxy S24+ Ultra",
            tab = FeedbackTab.APP
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=light&accent=3e95f5&lang=en&tab=app&ver=0.7.0-beta%201&device=Android%2015%2C%20Galaxy%20S24%2B%20Ultra",
            url
        )
        assertFalse(url.contains('+'))
    }

    @Test
    fun formatsEveryAccentPresetAndLeadingZeroDynamicColorsAsSixLowercaseHexDigits() {
        AccentPreset.entries.forEach { preset ->
            val hex = FeedbackLinks.formatAccentHex(preset.argb.toInt())
            assertEquals(6, hex.length)
            assertTrue("Expected lowercase hex for ${preset.name}, got $hex", hex.matches(Regex("[0-9a-f]{6}")))
        }
        assertEquals("000000", FeedbackLinks.formatAccentHex(0xFF000000.toInt()))
        assertEquals("000a1b", FeedbackLinks.formatAccentHex(0x80000A1B.toInt()))
        assertEquals("abcdef", FeedbackLinks.formatAccentHex(0x00ABCDEF))
    }

    @Test
    fun normalizesLanguageTagsWithRegionScriptListsAndBlankFallback() {
        assertEquals("ru", FeedbackLinks.normalizeLanguageTag(""))
        assertEquals("ru", FeedbackLinks.normalizeLanguageTag("   "))
        assertEquals("ru", FeedbackLinks.normalizeLanguageTag("123"))
        assertEquals("ru", FeedbackLinks.normalizeLanguageTag("RU-ru"))
        assertEquals("en", FeedbackLinks.normalizeLanguageTag("en_GB"))
        assertEquals("zh", FeedbackLinks.normalizeLanguageTag("zh-Hans-CN"))
        assertEquals("uk", FeedbackLinks.normalizeLanguageTag("uk-UA,en-US"))
        assertEquals("sr", FeedbackLinks.normalizeLanguageTag(" sr-Cyrl-RS "))
    }

    @Test
    fun omitsBlankOptionalFieldsAndHandlesHalfPopulatedDeviceInfo() {
        val blankOptionals = FeedbackLinks.buildFeedbackUrl(
            isDark = true,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "uk",
            appVersion = "   ",
            androidVersion = "",
            deviceModel = "  ",
            tab = null
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=dark&accent=f66c3f&lang=uk",
            blankOptionals
        )

        val modelOnly = FeedbackLinks.buildFeedbackUrl(
            isDark = true,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "ru",
            androidVersion = null,
            deviceModel = "Pixel 9 Pro"
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=dark&accent=f66c3f&lang=ru&device=Pixel%209%20Pro",
            modelOnly
        )

        val androidOnly = FeedbackLinks.buildFeedbackUrl(
            isDark = false,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "ru",
            androidVersion = "Android 16",
            deviceModel = "  "
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=light&accent=f66c3f&lang=ru&device=Android%2016",
            androidOnly
        )
    }

    @Test
    fun encodesAllTabsAndSpecialQueryCharactersSafely() {
        FeedbackTab.entries.forEach { tab ->
            val url = FeedbackLinks.buildFeedbackUrl(
                isDark = true,
                accentColorArgb = 0xFFF66C3F.toInt(),
                languageTag = "ru",
                tab = tab
            )
            assertTrue(url.contains("&tab=${tab.queryValue}"))
        }

        val url = FeedbackLinks.buildFeedbackUrl(
            isDark = true,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "ru",
            deviceModel = "Phone & Tab=1?2#3/4%5"
        )
        assertEquals(
            "https://wystore.ru/feedback/?theme=dark&accent=f66c3f&lang=ru&device=Phone%20%26%20Tab%3D1%3F2%233%2F4%255",
            url
        )
    }

    @Test
    fun buildsDonateUrlWithThemeAccentAndNormalizedLanguage() {
        val darkRu = FeedbackLinks.buildDonateUrl(
            isDark = true,
            accentColorArgb = 0xFFF66C3F.toInt(),
            languageTag = "ru-RU"
        )
        assertEquals(
            "https://wystore.ru/donate/?theme=dark&accent=f66c3f&lang=ru",
            darkRu
        )

        val lightEn = FeedbackLinks.buildDonateUrl(
            isDark = false,
            accentColorArgb = 0x80000A1B.toInt(),
            languageTag = "en_US"
        )
        assertEquals(
            "https://wystore.ru/donate/?theme=light&accent=000a1b&lang=en",
            lightEn
        )

        val fallback = FeedbackLinks.buildDonateUrl(
            isDark = true,
            accentColorArgb = 0xFF3E95F5.toInt(),
            languageTag = "   "
        )
        assertEquals(
            "https://wystore.ru/donate/?theme=dark&accent=3e95f5&lang=ru",
            fallback
        )
    }
}
