package dev.wystore.data.fdroid

import java.net.URI
import java.security.MessageDigest

/**
 * Configuration for one F-Droid-compatible repository (official F-Droid, IzzyOnDroid, or user-added).
 */
data class FDroidRepositoryConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val fingerprint: String? = null
) {
    val indexV2Url: String get() = FDroidRepositoryUrlPolicy.indexV2Url(baseUrl)
}

/** Result of normalizing and validating a user-supplied F-Droid repository URL. */
data class NormalizedFDroidUrl(
    val baseUrl: String,
    val fingerprint: String? = null
)

/** Thrown when a user-supplied F-Droid repository URL is malformed or uses an unsafe scheme/host. */
class FDroidInvalidRepoUrlException(message: String) : IllegalArgumentException(message)

/**
 * Built-in F-Droid repository presets and helper factories.
 */
object FDroidRepositories {
    const val OFFICIAL_ID = "fdroid-official"
    const val OFFICIAL_URL = "https://f-droid.org/repo"
    const val OFFICIAL_FINGERPRINT = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"

    const val IZZYONDROID_ID = "izzyondroid"
    const val IZZYONDROID_URL = "https://apt.izzysoft.de/fdroid/repo"
    const val IZZYONDROID_FINGERPRINT = "3bf0d6abfeae2f401707b6d966be743bf0eee49c2561b9ba39073711f628937a"

    val OFFICIAL = FDroidRepositoryConfig(
        id = OFFICIAL_ID,
        name = "F-Droid",
        baseUrl = OFFICIAL_URL,
        enabled = true,
        builtIn = true,
        fingerprint = OFFICIAL_FINGERPRINT
    )

    val IZZYONDROID = FDroidRepositoryConfig(
        id = IZZYONDROID_ID,
        name = "IzzyOnDroid",
        baseUrl = IZZYONDROID_URL,
        enabled = false,
        builtIn = true,
        fingerprint = IZZYONDROID_FINGERPRINT
    )

    val DEFAULTS: List<FDroidRepositoryConfig> = listOf(OFFICIAL, IZZYONDROID)

    /**
     * Builds a validated custom repository configuration from user input.
     *
     * Supports plain `https://...` repo URLs, `fdroidrepos://...` deep links (with optional
     * `?fingerprint=...`), and bare `host/path` inputs.
     */
    fun createCustom(
        rawUrl: String,
        name: String? = null,
        enabled: Boolean = true,
        fingerprint: String? = null
    ): FDroidRepositoryConfig {
        val normalized = FDroidRepositoryUrlPolicy.normalizeAndValidate(rawUrl)
        val resolvedFingerprint = FDroidRepositoryUrlPolicy.normalizeFingerprint(fingerprint)
            ?: normalized.fingerprint
        val uri = URI(normalized.baseUrl)
        val displayName = name?.trim()?.takeIf { it.isNotEmpty() } ?: uri.host.orEmpty()
        val id = "custom-${sha256Short(normalized.baseUrl.lowercase())}"
        return FDroidRepositoryConfig(
            id = id,
            name = displayName,
            baseUrl = normalized.baseUrl,
            enabled = enabled,
            builtIn = false,
            fingerprint = resolvedFingerprint
        )
    }

    /**
     * Combines built-in presets with user-added custom repositories, deduplicating by normalized
     * base URL so a user cannot accidentally register the official or IzzyOnDroid repo twice.
     */
    fun mergeWithDefaults(
        custom: List<FDroidRepositoryConfig>,
        officialEnabled: Boolean = true,
        izzyEnabled: Boolean = false
    ): List<FDroidRepositoryConfig> {
        val builtIns = listOf(
            OFFICIAL.copy(enabled = officialEnabled),
            IZZYONDROID.copy(enabled = izzyEnabled)
        )
        val seenUrls = builtIns.mapTo(mutableSetOf()) { it.baseUrl.lowercase() }
        val filteredCustom = custom.filter { seenUrls.add(it.baseUrl.trimEnd('/').lowercase()) }
        return builtIns + filteredCustom
    }

    private fun sha256Short(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}

/**
 * URL normalization, validation, and safe relative path resolution for F-Droid repositories.
 */
object FDroidRepositoryUrlPolicy {
    private val FINGERPRINT_HEX = Regex("[0-9a-f]{64}")
    private val INDEX_SUFFIXES = listOf(
        "/index-v2.json",
        "/index-v1.jar",
        "/index-v1.json",
        "/index.jar",
        "/index.xml"
    )

    fun normalizeFingerprint(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(":", "").replace(" ", "").lowercase()
        return cleaned.takeIf { FINGERPRINT_HEX.matches(it) }
    }

    /**
     * Normalizes and validates an F-Droid repository URL.
     *
     * Requires HTTPS (accepting `fdroidrepos://` as an alias for `https://`), rejects embedded
     * credentials and path traversal segments, strips known index filenames, and extracts an
     * optional `?fingerprint=...` query parameter if valid.
     */
    fun normalizeAndValidate(rawUrl: String): NormalizedFDroidUrl {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) throw FDroidInvalidRepoUrlException("Repository URL is empty")
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            throw FDroidInvalidRepoUrlException("Repository URL contains whitespace or control characters")
        }

        val withScheme = when {
            trimmed.startsWith("fdroidrepos://", ignoreCase = true) ->
                "https://" + trimmed.substring("fdroidrepos://".length)
            trimmed.contains("://") -> trimmed
            trimmed.substringBefore('/').contains('.') -> "https://$trimmed"
            else -> throw FDroidInvalidRepoUrlException("Repository URL must specify a valid host")
        }

        val uri = runCatching { URI(withScheme) }.getOrElse {
            throw FDroidInvalidRepoUrlException("Malformed repository URL: ${it.message}")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https") {
            throw FDroidInvalidRepoUrlException("Only HTTPS F-Droid repositories are allowed")
        }
        if (uri.userInfo != null) {
            throw FDroidInvalidRepoUrlException("Repository URL must not contain credentials")
        }
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() }
            ?: throw FDroidInvalidRepoUrlException("Repository URL has no host")
        if (host.contains("..") || !host.contains('.') && host != "localhost") {
            throw FDroidInvalidRepoUrlException("Repository host is invalid: $host")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            throw FDroidInvalidRepoUrlException("Repository port is invalid: ${uri.port}")
        }

        val rawPath = uri.rawPath.orEmpty()
        val segments = rawPath.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == "." || it == ".." }) {
            throw FDroidInvalidRepoUrlException("Repository path must not contain traversal segments")
        }
        var cleanPath = if (segments.isEmpty()) "" else "/" + segments.joinToString("/")
        for (suffix in INDEX_SUFFIXES) {
            if (cleanPath.endsWith(suffix, ignoreCase = true)) {
                cleanPath = cleanPath.dropLast(suffix.length)
                break
            }
        }
        cleanPath = cleanPath.trimEnd('/')

        val fingerprint = extractFingerprint(uri.rawQuery)
        val portPart = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
        return NormalizedFDroidUrl(
            baseUrl = "https://$host$portPart$cleanPath",
            fingerprint = fingerprint
        )
    }

    fun isValid(rawUrl: String): Boolean = runCatching { normalizeAndValidate(rawUrl) }.isSuccess

    fun indexV2Url(baseUrl: String): String = "${baseUrl.trimEnd('/')}/index-v2.json"

    /**
     * Resolves an index-relative asset or icon path (e.g. `/com.example_1.apk` or
     * `icons/com.example.png`) safely under [baseUrl], blocking scheme switches and traversal.
     */
    fun resolveRelativeUrl(baseUrl: String, relativePath: String): String {
        val trimmed = relativePath.trim()
        if (trimmed.isEmpty()) throw FDroidInvalidRepoUrlException("Empty asset path")
        val lowered = trimmed.lowercase()
        if (trimmed.contains('\\') || trimmed.contains('?') || trimmed.contains('#') ||
            trimmed.contains("://") || trimmed.any { it.isISOControl() } ||
            lowered.contains("%2e") || lowered.contains("%2f") || lowered.contains("%5c")
        ) {
            throw FDroidInvalidRepoUrlException("Unsafe asset path: $relativePath")
        }
        val clean = trimmed.trimStart('/')
        val segments = clean.split('/')
        if (segments.isEmpty() || segments.any { it.isEmpty() || it == "." || it == ".." }) {
            throw FDroidInvalidRepoUrlException("Invalid asset path segments: $relativePath")
        }
        return "${baseUrl.trimEnd('/')}/$clean"
    }

    private fun extractFingerprint(rawQuery: String?): String? {
        if (rawQuery.isNullOrBlank()) return null
        return rawQuery.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
            }
            .firstOrNull { (key, _) -> key.equals("fingerprint", ignoreCase = true) }
            ?.second
            ?.let(::normalizeFingerprint)
    }
}
