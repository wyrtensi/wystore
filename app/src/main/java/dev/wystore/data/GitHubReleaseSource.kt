package dev.wystore.data

import dev.wystore.BuildConfig
import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * Executes [call] asynchronously so coroutine cancellation aborts the OkHttp socket immediately
 * (both while awaiting HTTP headers and while streaming the response body).
 */
internal suspend fun <T> withCancellableCall(
    call: Call,
    block: suspend (Response) -> T
): T = coroutineScope {
    currentCoroutineContext().ensureActive()
    val response = suspendCancellableCoroutine<Response> { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response) { response.close() }
                } else {
                    response.close()
                }
            }
        })
    }
    var completed = false
    val bodyCancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!completed) call.cancel()
        }
    }
    try {
        response.use { block(it) }.also { completed = true }
    } catch (error: Throwable) {
        currentCoroutineContext().ensureActive()
        throw error
    } finally {
        completed = true
        bodyCancelWatcher.cancel()
    }
}

class GitHubReleaseSource internal constructor(
    client: OkHttpClient,
    apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val cache: GitHubApiCache = GitHubApiCache(),
    private val tokenProvider: () -> String? = { null },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val releasesFreshTtlMillis: Long = DEFAULT_RELEASES_FRESH_TTL_MILLIS,
    private val repoInfoFreshTtlMillis: Long = DEFAULT_REPO_INFO_FRESH_TTL_MILLIS,
    private val screenshotsFreshTtlMillis: Long = DEFAULT_SCREENSHOTS_FRESH_TTL_MILLIS
) {
    constructor(context: Context? = null) : this(
        client = context?.let { HttpClients.gitHub(it) }
            ?: OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .build(),
        apiBaseUrl = DEFAULT_API_BASE_URL,
        cache = context?.let { GitHubApiCache.shared(it) } ?: GitHubApiCache(),
        tokenProvider = context?.let { GitHubTokenStore(it)::token } ?: { null }
    )

    private val normalizedApiBaseUrl = apiBaseUrl.trimEnd('/')
    private val authorizedBaseUrl = normalizedApiBaseUrl.toHttpUrl()
    private val isDefaultApiBase = normalizedApiBaseUrl.equals(DEFAULT_API_BASE_URL, ignoreCase = true)

    // Derived from the shared client so it reuses the connection pool and dispatcher, while
    // bypassing OkHttp's response cache (so GitHubApiCache owns ETag/TTL semantics) and ensuring
    // Authorization headers are stripped on any redirect off the GitHub API host.
    private val apiClient: OkHttpClient = client.newBuilder()
        .cache(null)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val safeRequest = if (request.header("Authorization") != null && !isAuthorizedApiUrl(request.url)) {
                request.newBuilder().removeHeader("Authorization").build()
            } else {
                request
            }
            chain.proceed(safeRequest)
        }
        .build()

    suspend fun releases(
        repository: GitHubRepository,
        forceRefresh: Boolean = false
    ): List<GitHubRelease> = withContext(Dispatchers.IO) {
        val url = "$normalizedApiBaseUrl/repos/${repository.owner}/${repository.name}/releases?per_page=30"
        val body = when (
            val result = fetchConditional(
                url = url,
                freshTtlMillis = releasesFreshTtlMillis,
                cacheNotFound = false,
                forceRefresh = forceRefresh,
                expectedJsonType = ExpectedJsonType.ARRAY
            )
        ) {
            is ApiFetchResult.Body -> result.json
            ApiFetchResult.NotFound -> throw SourceFormatException(SourceError.GITHUB_REPOSITORY_NOT_FOUND, "GitHub 404")
            is ApiFetchResult.RateLimited -> throw SourceFormatException(SourceError.GITHUB_RATE_LIMITED, "GitHub ${result.code}")
            is ApiFetchResult.Unavailable -> throw SourceFormatException(SourceError.GITHUB_UNAVAILABLE, "GitHub HTTP ${result.code}")
        }
        val root = JsonParser.parseString(body).asJsonArray
        root.mapNotNull { element -> element.asJsonObject.toRelease() }
    }

    /**
     * Repository metadata for the store-style page: description, stars, licence and the owner
     * avatar used as the app icon. Curated entries ship with a title and summary, but the live
     * description and release data come from here so a shipped entry cannot go stale.
     */
    suspend fun repositoryInfo(
        repository: GitHubRepository,
        forceRefresh: Boolean = false
    ): GitHubRepositoryInfo = withContext(Dispatchers.IO) {
        val url = "$normalizedApiBaseUrl/repos/${repository.owner}/${repository.name}"
        val body = when (
            val result = fetchConditional(
                url = url,
                freshTtlMillis = repoInfoFreshTtlMillis,
                cacheNotFound = false,
                forceRefresh = forceRefresh,
                expectedJsonType = ExpectedJsonType.OBJECT
            )
        ) {
            is ApiFetchResult.Body -> result.json
            ApiFetchResult.NotFound -> throw SourceFormatException(SourceError.GITHUB_REPOSITORY_NOT_FOUND, "GitHub 404")
            is ApiFetchResult.RateLimited -> throw SourceFormatException(SourceError.GITHUB_RATE_LIMITED, "GitHub ${result.code}")
            is ApiFetchResult.Unavailable -> throw SourceFormatException(SourceError.GITHUB_UNAVAILABLE, "GitHub HTTP ${result.code}")
        }
        val root = JsonParser.parseString(body).asJsonObject
        GitHubRepositoryInfo(
            repository = repository,
            description = root.get("description")?.takeUnless { it.isJsonNull }?.asString,
            stars = root.get("stargazers_count")?.takeUnless { it.isJsonNull }?.asInt,
            homepage = root.get("homepage")?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() },
            avatarUrl = root.getAsJsonObject("owner")
                ?.get("avatar_url")?.takeUnless { it.isJsonNull }?.asString
                ?.takeIf { GitHubUrlPolicy.isTrustedImage(it) },
            topics = root.getAsJsonArray("topics")?.mapNotNull { it.asString }.orEmpty(),
            license = root.getAsJsonObject("license")?.get("spdx_id")?.takeUnless { it.isJsonNull }?.asString,
            archived = root.get("archived")?.takeUnless { it.isJsonNull }?.asBoolean ?: false
        )
    }

    /**
     * Screenshots a project ships in its repository, using the F-Droid/fastlane layout that most
     * Android projects already publish for store listings. Repositories without them simply have
     * no screenshots; that is not an error.
     */
    suspend fun screenshots(
        repository: GitHubRepository,
        forceRefresh: Boolean = false
    ): List<String> = withContext(Dispatchers.IO) {
        for (path in SCREENSHOT_PATHS) {
            val outcome = try {
                listImages(repository, path, forceRefresh)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                ScreenshotLookup.Empty
            }
            when (outcome) {
                is ScreenshotLookup.Found -> if (outcome.urls.isNotEmpty()) {
                    return@withContext outcome.urls.take(MAX_SCREENSHOTS)
                }
                ScreenshotLookup.RateLimited -> return@withContext emptyList()
                ScreenshotLookup.Empty -> Unit
            }
        }
        emptyList()
    }

    private suspend fun listImages(
        repository: GitHubRepository,
        path: String,
        forceRefresh: Boolean
    ): ScreenshotLookup {
        val url = "$normalizedApiBaseUrl/repos/${repository.owner}/${repository.name}/contents/$path"
        return when (
            val result = fetchConditional(
                url = url,
                freshTtlMillis = screenshotsFreshTtlMillis,
                cacheNotFound = true,
                forceRefresh = forceRefresh,
                expectedJsonType = ExpectedJsonType.ARRAY
            )
        ) {
            is ApiFetchResult.Body -> {
                val root = runCatching { JsonParser.parseString(result.json) }.getOrNull()
                    ?: return ScreenshotLookup.Empty
                if (!root.isJsonArray) return ScreenshotLookup.Empty
                val urls = root.asJsonArray.mapNotNull { element ->
                    val entry = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val name = entry.stringOrNull("name").orEmpty()
                    if (!name.matches(IMAGE_NAME)) return@mapNotNull null
                    entry.stringOrNull("download_url")?.takeIf { GitHubUrlPolicy.isTrustedImage(it) }
                }.sorted()
                ScreenshotLookup.Found(urls)
            }
            is ApiFetchResult.RateLimited -> ScreenshotLookup.RateLimited
            ApiFetchResult.NotFound, is ApiFetchResult.Unavailable -> ScreenshotLookup.Empty
        }
    }

    private suspend fun fetchConditional(
        url: String,
        freshTtlMillis: Long,
        cacheNotFound: Boolean,
        forceRefresh: Boolean,
        expectedJsonType: ExpectedJsonType
    ): ApiFetchResult {
        val now = clock()
        val rawCached = cache.get(url)
        val cached = if (rawCached != null && rawCached.statusCode == 200 && !isValidJsonBody(rawCached.body, expectedJsonType)) {
            cache.remove(url)
            null
        } else {
            rawCached
        }
        if (!forceRefresh && cached != null && cache.isFresh(cached, freshTtlMillis, now)) {
            if (cached.statusCode == 404 && cacheNotFound) {
                return ApiFetchResult.NotFound
            }
            if (cached.statusCode == 200) {
                return ApiFetchResult.Body(cached.body)
            }
        }

        val etag = cached?.takeIf { it.statusCode == 200 }?.etag
        val response = executeGetWithAuthFallback(url, etag)
        if (response.code == 304) {
            if (cached != null && cached.statusCode == 200) {
                cache.touch(url, now = clock(), etag = response.etag)
                return ApiFetchResult.Body(cached.body)
            }
            val uncached = executeGetWithAuthFallback(url, etag = null)
            return handleResponse(url, uncached, cacheNotFound, expectedJsonType)
        }
        return handleResponse(url, response, cacheNotFound, expectedJsonType)
    }

    private fun handleResponse(
        url: String,
        response: RawHttpResponse,
        cacheNotFound: Boolean,
        expectedJsonType: ExpectedJsonType
    ): ApiFetchResult = when (response.code) {
        in 200..299 -> {
            if (!isValidJsonBody(response.body, expectedJsonType)) {
                ApiFetchResult.Unavailable(response.code)
            } else {
                cache.put(
                    url,
                    GitHubCacheEntry(
                        etag = response.etag,
                        body = response.body,
                        cachedAtMillis = clock(),
                        statusCode = 200
                    )
                )
                ApiFetchResult.Body(response.body)
            }
        }
        404 -> {
            if (cacheNotFound) {
                cache.put(
                    url,
                    GitHubCacheEntry(
                        etag = response.etag,
                        body = "",
                        cachedAtMillis = clock(),
                        statusCode = 404
                    )
                )
            } else {
                cache.remove(url)
            }
            ApiFetchResult.NotFound
        }
        403, 429 -> ApiFetchResult.RateLimited(response.code)
        else -> ApiFetchResult.Unavailable(response.code)
    }

    private fun isValidJsonBody(body: String, expected: ExpectedJsonType): Boolean {
        if (body.isBlank()) return false
        val parsed = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return false
        return when (expected) {
            ExpectedJsonType.ARRAY -> parsed.isJsonArray
            ExpectedJsonType.OBJECT -> parsed.isJsonObject
        }
    }

    private suspend fun executeGetWithAuthFallback(url: String, etag: String?): RawHttpResponse {
        val token = tokenProvider()?.let(GitHubTokenStore::normalize)?.takeIf(GitHubTokenStore::isValid)
        val first = executeGet(url, etag = etag, token = token)
        if (first.code == 401 && token != null) {
            return executeGet(url, etag = etag, token = null)
        }
        return first
    }

    private suspend fun executeGet(url: String, etag: String?, token: String?): RawHttpResponse {
        val parsedUrl = url.toHttpUrl()
        val builder = Request.Builder()
            .url(parsedUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "WyStore/${BuildConfig.VERSION_NAME}")
        if (!etag.isNullOrBlank()) {
            builder.header("If-None-Match", etag)
        }
        if (token != null && isAuthorizedApiUrl(parsedUrl)) {
            builder.header("Authorization", "Bearer $token")
        }
        return withCancellableCall(apiClient.newCall(builder.build())) { response ->
            RawHttpResponse(
                code = response.code,
                etag = response.header("ETag")?.trim()?.takeIf { it.isNotEmpty() },
                body = if (response.isSuccessful) response.body?.string().orEmpty() else ""
            )
        }
    }

    private fun isAuthorizedApiUrl(url: HttpUrl): Boolean = if (isDefaultApiBase) {
        url.scheme == "https" &&
            url.host.equals("api.github.com", ignoreCase = true) &&
            url.port == 443
    } else {
        url.scheme == authorizedBaseUrl.scheme &&
            url.host.equals(authorizedBaseUrl.host, ignoreCase = true) &&
            url.port == authorizedBaseUrl.port
    }

    fun parseRepository(input: String): GitHubRepository =
        GitHubRepositoryParser.parse(input)

    private enum class ExpectedJsonType {
        ARRAY,
        OBJECT
    }

    private data class RawHttpResponse(
        val code: Int,
        val etag: String?,
        val body: String
    )

    private sealed interface ApiFetchResult {
        data class Body(val json: String) : ApiFetchResult
        data object NotFound : ApiFetchResult
        data class RateLimited(val code: Int) : ApiFetchResult
        data class Unavailable(val code: Int) : ApiFetchResult
    }

    private sealed interface ScreenshotLookup {
        data class Found(val urls: List<String>) : ScreenshotLookup
        data object Empty : ScreenshotLookup
        data object RateLimited : ScreenshotLookup
    }

    companion object {
        const val DEFAULT_API_BASE_URL = "https://api.github.com"
        const val DEFAULT_RELEASES_FRESH_TTL_MILLIS = 60_000L
        const val DEFAULT_REPO_INFO_FRESH_TTL_MILLIS = 10L * 60L * 1000L
        const val DEFAULT_SCREENSHOTS_FRESH_TTL_MILLIS = 24L * 60L * 60L * 1000L
    }
}

/**
 * Parses user-entered GitHub repository references into a canonical [GitHubRepository].
 *
 * Accepts `owner/repo`, `github.com/owner/repo`, `https://github.com/owner/repo`,
 * `http://github.com/owner/repo` (normalized to HTTPS), `www`/`m` subdomains, `.git` suffixes,
 * query/fragment suffixes, and subpaths people copy straight from their browser such as
 * `/releases`, `/releases/latest`, `/releases/tag/v1.2.3`, or `/releases/download/...`.
 */
object GitHubRepositoryParser {
    private val SEGMENT = Regex("[A-Za-z0-9_.-]+")
    private val ALLOWED_HOSTS = setOf("github.com", "www.github.com", "m.github.com")
    private val ALLOWED_SUBPATHS = setOf(
        "releases", "tags", "tree", "blob", "issues", "pulls", "wiki", "actions", "packages", "commits"
    )
    // Punctuation that commonly trails a URL copied out of a chat message or sentence but is never
    // valid inside a GitHub owner or repository segment. Dots are deliberately not stripped here so
    // repository names containing dots stay intact.
    private val TRAILING_PUNCTUATION = charArrayOf(',', ';', ')', ']', '>')

    fun parseOrNull(input: String): GitHubRepository? = runCatching { parse(input) }.getOrNull()

    fun parse(input: String): GitHubRepository {
        val trimmed = input.trim().trimEnd(*TRAILING_PUNCTUATION)
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Unparseable repository URL")
        }

        val normalized = when {
            trimmed.startsWith("http://github.com/", ignoreCase = true) ||
                trimmed.startsWith("http://www.github.com/", ignoreCase = true) ||
                trimmed.startsWith("http://m.github.com/", ignoreCase = true) ->
                "https://" + trimmed.substring("http://".length)
            trimmed.startsWith("github.com/", ignoreCase = true) ||
                trimmed.startsWith("www.github.com/", ignoreCase = true) ||
                trimmed.startsWith("m.github.com/", ignoreCase = true) -> "https://$trimmed"
            else -> trimmed
        }

        val parts = if (!normalized.contains("://")) {
            val cleanedShorthand = normalized
                .substringBefore('#')
                .substringBefore('?')
                .trimEnd('/')
            if (cleanedShorthand.count { it == '/' } != 1) {
                throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Repository URL is not owner/name")
            }
            cleanedShorthand.split('/').mapIndexed { idx, part ->
                if (idx == 1) part.replace(Regex("(?i)\\.git$"), "") else part
            }
        } else {
            val uri = runCatching { URI(normalized) }.getOrElse {
                throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Unparseable repository URL")
            }
            val host = uri.host?.lowercase()
            if (uri.scheme?.lowercase() != "https" ||
                host !in ALLOWED_HOSTS ||
                uri.port !in setOf(-1, 443) ||
                uri.userInfo != null
            ) {
                throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Not a github.com https URL")
            }
            val segments = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }
            if (segments.size < 2) {
                throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Repository URL is not owner/name")
            }
            if (segments.size > 2 && segments[2].lowercase() !in ALLOWED_SUBPATHS) {
                throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Unsupported GitHub repository subpath")
            }
            listOf(segments[0], segments[1].replace(Regex("(?i)\\.git$"), ""))
        }

        if (parts.size != 2 || parts.any { it.isEmpty() || it == "." || it == ".." || !SEGMENT.matches(it) }) {
            throw SourceFormatException(SourceError.GITHUB_INVALID_URL, "Repository URL is not owner/name")
        }
        return GitHubRepository(parts[0], parts[1]).also(ReservedGitHubRepository::requireAllowed)
    }
}

/**
 * GitHub sends JSON `null` for optional fields such as a release `name`, `body` or an asset
 * `digest`. Gson returns a JsonNull instance for those, not a Kotlin null, so a plain `?.asString`
 * throws and the whole release list fails to parse. These accessors treat JsonNull as absent.
 */
private val SCREENSHOT_PATHS = listOf(
    "fastlane/metadata/android/en-US/images/phoneScreenshots",
    "metadata/en-US/images/phoneScreenshots",
    "fastlane/metadata/android/en/images/phoneScreenshots"
)

private val IMAGE_NAME = Regex("(?i).+\\.(png|jpe?g|webp)$")

private const val MAX_SCREENSHOTS = 8

private fun JsonObject.stringOrNull(name: String): String? =
    get(name)?.takeUnless { it.isJsonNull }?.asString

private fun JsonObject.longOrNull(name: String): Long? =
    get(name)?.takeUnless { it.isJsonNull }?.asLong

private fun JsonObject.booleanOrNull(name: String): Boolean? =
    get(name)?.takeUnless { it.isJsonNull }?.asBoolean

private fun JsonObject.toRelease(): GitHubRelease? = parseGitHubReleaseJson(this)

internal fun parseGitHubReleaseJson(obj: JsonObject): GitHubRelease? {
    if (obj.booleanOrNull("draft") == true) return null
    val id = obj.longOrNull("id") ?: return null
    val tag = obj.stringOrNull("tag_name") ?: return null
    val apkAssets = mutableListOf<GitHubAsset>()
    val supplementaryAssets = mutableListOf<GitHubAsset>()
    obj.getAsJsonArray("assets")?.forEach { assetElement ->
        if (!assetElement.isJsonObject) return@forEach
        val asset = assetElement.asJsonObject
        val name = asset.stringOrNull("name") ?: return@forEach
        val url = asset.stringOrNull("browser_download_url") ?: return@forEach
        val parsed = GitHubAsset(
            id = asset.longOrNull("id") ?: return@forEach,
            name = name,
            sizeBytes = asset.longOrNull("size") ?: 0L,
            downloadUrl = url,
            digest = asset.stringOrNull("digest")
        )
        if (name.endsWith(".apk", ignoreCase = true)) {
            apkAssets += parsed
        } else {
            supplementaryAssets += parsed
        }
    }
    return GitHubRelease(
        id = id,
        tagName = tag,
        title = obj.stringOrNull("name")?.takeIf { it.isNotBlank() } ?: tag,
        description = obj.stringOrNull("body").orEmpty(),
        publishedAt = obj.stringOrNull("published_at"),
        prerelease = obj.booleanOrNull("prerelease") ?: false,
        assets = apkAssets,
        supplementaryAssets = supplementaryAssets
    )
}
