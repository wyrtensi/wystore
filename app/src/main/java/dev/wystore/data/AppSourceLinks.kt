package dev.wystore.data

import dev.wystore.data.fdroid.FDroidRepositories
import java.net.URI

object AppSourceLinks {
    const val LIBRARY = "https://github.com/wyrtensi/wystore-library"

    private const val OFFICIAL_FDROID_HOST = "f-droid.org"
    private const val OFFICIAL_FDROID_WWW_HOST = "www.f-droid.org"
    private const val IZZYONDROID_HOST = "apt.izzysoft.de"

    fun page(source: ManagedSource, packageName: String): String = when (source) {
        ManagedSource.WY_STORE -> "$LIBRARY/releases/tag/$packageName-library"
        ManagedSource.RUSTORE -> "https://www.rustore.ru/catalog/app/$packageName"
        ManagedSource.FDROID -> "https://f-droid.org/packages/$packageName/"
        ManagedSource.GITHUB -> throw IllegalArgumentException("A GitHub page requires its repository identity")
    }

    /**
     * Resolves the canonical web page URL for an F-Droid package according to its originating
     * repository. Never returns an `f-droid.org` listing URL for non-official repositories.
     */
    fun fdroidPage(
        packageName: String,
        repoId: String,
        repoBaseUrl: String,
        webSite: String? = null,
        sourceCode: String? = null
    ): String? {
        val host = parseHost(repoBaseUrl)
        if (repoId == FDroidRepositories.OFFICIAL_ID ||
            host == OFFICIAL_FDROID_HOST ||
            host == OFFICIAL_FDROID_WWW_HOST
        ) {
            return "https://f-droid.org/packages/$packageName/"
        }
        if (repoId == FDroidRepositories.IZZYONDROID_ID || host == IZZYONDROID_HOST) {
            return "https://apt.izzysoft.de/fdroid/index/apk/$packageName"
        }
        return safeHttpsUrl(webSite)
            ?: safeHttpsUrl(sourceCode)
            ?: cleanRepoPageUrl(repoBaseUrl)
    }

    /**
     * Resolves the shareable source page URL for [app].
     *
     * Prefers an explicit HTTPS [StoreApp.sourcePageUrl] when present, falls back to an HTTPS
     * [StoreApp.upstreamUrl] for F-Droid apps without a resolved repository page URL, and
     * delegates to [page] otherwise.
     */
    fun shareUrl(app: StoreApp): String {
        safeHttpsUrl(app.sourcePageUrl)?.let { return it }
        if (app.source == ManagedSource.FDROID) {
            safeHttpsUrl(app.upstreamUrl)?.let { return it }
        }
        return page(app.source, app.packageName)
    }

    private fun parseHost(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { URI(trimmed).host?.lowercase() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun safeHttpsUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.userInfo != null) return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        if (host.contains("..")) return null
        return trimmed
    }

    private fun cleanRepoPageUrl(repoBaseUrl: String): String? {
        val safe = safeHttpsUrl(repoBaseUrl) ?: return null
        val uri = runCatching { URI(safe) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        if (uri.port != -1 && uri.port !in 1..65535) return null
        val portPart = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }.toMutableList()
        if (segments.any { it == "." || it == ".." }) return null
        if (segments.lastOrNull().equals("repo", ignoreCase = true)) {
            segments.removeAt(segments.lastIndex)
        }
        val cleanPath = if (segments.isEmpty()) "" else "/" + segments.joinToString("/")
        return "https://$host$portPart$cleanPath"
    }
}
