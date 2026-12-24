package dev.wystore.data

import java.util.Locale

enum class FeedbackTab(val queryValue: String) {
    BUG("bug"),
    APP("app"),
    IDEA("idea")
}

/**
 * Builds outbound links for the web feedback form and community Telegram channels.
 *
 * The feedback page mirrors the app's active theme, accent colour, language and device details
 * from query parameters so users coming from Wy Store land on a matching form with version and
 * device fields ready to go.
 */
object FeedbackLinks {

    const val FEEDBACK_BASE_URL = "https://wystore.ru/feedback/"
    const val DONATE_BASE_URL = "https://wystore.ru/donate/"
    const val TELEGRAM_COMMUNITY_CHAT_URL = "https://t.me/+_YytpJdDHgQ4OTYy"
    const val TELEGRAM_FEEDBACK_BOT_URL = "https://t.me/wystore_feedback_bot"

    private const val DEFAULT_LANGUAGE = "ru"
    private const val HEX_UPPER = "0123456789ABCDEF"

    fun buildFeedbackUrl(
        isDark: Boolean,
        accentColorArgb: Int,
        languageTag: String,
        appVersion: String? = null,
        androidVersion: String? = null,
        deviceModel: String? = null,
        tab: FeedbackTab? = null
    ): String {
        val params = buildList {
            add("theme" to if (isDark) "dark" else "light")
            add("accent" to formatAccentHex(accentColorArgb))
            add("lang" to normalizeLanguageTag(languageTag))
            tab?.let { add("tab" to it.queryValue) }
            appVersion?.trim()?.takeIf { it.isNotEmpty() }?.let { add("ver" to it) }
            formatDevice(androidVersion, deviceModel)?.let { add("device" to it) }
        }
        return buildUrl(FEEDBACK_BASE_URL, params)
    }

    fun buildDonateUrl(
        isDark: Boolean,
        accentColorArgb: Int,
        languageTag: String
    ): String {
        val params = listOf(
            "theme" to if (isDark) "dark" else "light",
            "accent" to formatAccentHex(accentColorArgb),
            "lang" to normalizeLanguageTag(languageTag)
        )
        return buildUrl(DONATE_BASE_URL, params)
    }

    private fun buildUrl(baseUrl: String, params: List<Pair<String, String>>): String {
        val query = params.joinToString("&") { (key, value) ->
            "${encodeQueryComponent(key)}=${encodeQueryComponent(value)}"
        }
        return "$baseUrl?$query"
    }

    internal fun formatAccentHex(accentColorArgb: Int): String =
        String.format(Locale.US, "%06x", accentColorArgb and 0xFFFFFF)

    internal fun normalizeLanguageTag(languageTag: String): String {
        val primary = languageTag
            .substringBefore(',')
            .trim()
            .substringBefore('-')
            .substringBefore('_')
            .trim()
            .lowercase(Locale.ROOT)
        return primary.takeIf { it.isNotEmpty() && it.all { ch -> ch in 'a'..'z' } } ?: DEFAULT_LANGUAGE
    }

    private fun formatDevice(androidVersion: String?, deviceModel: String?): String? {
        val androidPart = androidVersion?.trim()?.takeIf { it.isNotEmpty() }
        val modelPart = deviceModel?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(androidPart, modelPart)
            .joinToString(", ")
            .takeIf { it.isNotEmpty() }
    }

    // RFC 3986 unreserved characters stay verbatim; everything else is UTF-8 percent-encoded
    // (including spaces as %20 rather than form-style '+' so literal '+' in device names is
    // never confused with a space).
    internal fun encodeQueryComponent(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val code = b.toInt() and 0xFF
            val unreserved = (code in 'A'.code..'Z'.code) ||
                (code in 'a'.code..'z'.code) ||
                (code in '0'.code..'9'.code) ||
                code == '-'.code ||
                code == '.'.code ||
                code == '_'.code ||
                code == '~'.code
            if (unreserved) {
                out.append(code.toChar())
            } else {
                out.append('%')
                out.append(HEX_UPPER[code ushr 4])
                out.append(HEX_UPPER[code and 0x0F])
            }
        }
        return out.toString()
    }
}
