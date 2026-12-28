package dev.wystore.data

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicLong

class GitHubReleaseSourceCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var clock: AtomicLong
    private val repo = GitHubRepository("octo", "demo")

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        clock = AtomicLong(1_000_000L)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createSource(
        cache: GitHubApiCache = GitHubApiCache(),
        tokenProvider: () -> String? = { null },
        releasesFreshTtlMillis: Long = GitHubReleaseSource.DEFAULT_RELEASES_FRESH_TTL_MILLIS,
        repoInfoFreshTtlMillis: Long = GitHubReleaseSource.DEFAULT_REPO_INFO_FRESH_TTL_MILLIS,
        screenshotsFreshTtlMillis: Long = GitHubReleaseSource.DEFAULT_SCREENSHOTS_FRESH_TTL_MILLIS
    ): GitHubReleaseSource = GitHubReleaseSource(
        client = OkHttpClient(),
        apiBaseUrl = server.url("").toString().trimEnd('/'),
        cache = cache,
        tokenProvider = tokenProvider,
        clock = { clock.get() },
        releasesFreshTtlMillis = releasesFreshTtlMillis,
        repoInfoFreshTtlMillis = repoInfoFreshTtlMillis,
        screenshotsFreshTtlMillis = screenshotsFreshTtlMillis
    )

    @Test
    fun releasesUsesFreshCacheWithinTtlAndRevalidatesWithIfNoneMatchOn304() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"rel-v1\"")
                .setBody(sampleReleasesJson("v1.0.0"))
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(304)
                .setHeader("ETag", "\"rel-v1\"")
        )

        val source = createSource()

        // 1. Initial fetch populates cache.
        val first = source.releases(repo)
        assertEquals(listOf("v1.0.0"), first.map { it.tagName })
        assertEquals(1, server.requestCount)
        val req1 = server.takeRequest()
        assertNull(req1.getHeader("If-None-Match"))

        // 2. Within fresh TTL (30s < 60s), served directly from cache with zero network requests.
        clock.addAndGet(30_000L)
        val second = source.releases(repo)
        assertEquals(listOf("v1.0.0"), second.map { it.tagName })
        assertEquals(1, server.requestCount)

        // 3. Past fresh TTL (90s total), sends If-None-Match and returns cached body on 304.
        clock.addAndGet(60_000L)
        val third = source.releases(repo)
        assertEquals(listOf("v1.0.0"), third.map { it.tagName })
        assertEquals(2, server.requestCount)
        val req2 = server.takeRequest()
        assertEquals("\"rel-v1\"", req2.getHeader("If-None-Match"))

        // 4. 304 refreshed cachedAtMillis, so another call 20s later is served from fresh cache.
        clock.addAndGet(20_000L)
        val fourth = source.releases(repo)
        assertEquals(listOf("v1.0.0"), fourth.map { it.tagName })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun releasesForceRefreshSendsIfNoneMatchAndReplacesCacheOn200() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"rel-v1\"")
                .setBody(sampleReleasesJson("v1.0.0"))
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"rel-v2\"")
                .setBody(sampleReleasesJson("v2.0.0"))
        )

        val source = createSource()
        assertEquals(listOf("v1.0.0"), source.releases(repo).map { it.tagName })

        // Force refresh within TTL still sends If-None-Match and updates cache on 200.
        clock.addAndGet(5_000L)
        assertEquals(listOf("v2.0.0"), source.releases(repo, forceRefresh = true).map { it.tagName })
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("\"rel-v1\"", req2.getHeader("If-None-Match"))

        // Subsequent call returns updated v2.0.0 from cache without hitting network.
        assertEquals(listOf("v2.0.0"), source.releases(repo).map { it.tagName })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun repositoryInfoSendsIfNoneMatchAndReturnsCachedBodyOn304() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "W/\"repo-etag-1\"")
                .setBody(sampleRepoInfoJson("Fast open-source app", 42))
        )
        server.enqueue(
            MockResponse().setResponseCode(304)
        )

        val source = createSource()

        val first = source.repositoryInfo(repo)
        assertEquals("Fast open-source app", first.description)
        assertEquals(42, first.stars)
        assertEquals(1, server.requestCount)

        // Within 10-minute fresh window: zero network requests.
        clock.addAndGet(5 * 60_000L)
        val cached = source.repositoryInfo(repo)
        assertEquals("Fast open-source app", cached.description)
        assertEquals(1, server.requestCount)

        // Past 10-minute window: conditional GET with If-None-Match gets 304 and returns cached info.
        clock.addAndGet(10 * 60_000L)
        val revalidated = source.repositoryInfo(repo)
        assertEquals("Fast open-source app", revalidated.description)
        assertEquals(42, revalidated.stars)
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val conditionalReq = server.takeRequest()
        assertEquals("W/\"repo-etag-1\"", conditionalReq.getHeader("If-None-Match"))
    }

    @Test
    fun screenshotsNegativeCacheAvoidsRepeated404Calls() = runTest {
        repeat(6) {
            server.enqueue(MockResponse().setResponseCode(404))
        }

        val source = createSource()

        // First visit probes all 3 fastlane paths and gets 404.
        assertTrue(source.screenshots(repo).isEmpty())
        assertEquals(3, server.requestCount)

        // Reopening app page within 24h makes zero network calls.
        clock.addAndGet(60 * 60_000L)
        assertTrue(source.screenshots(repo).isEmpty())
        assertEquals(3, server.requestCount)

        // After 24h TTL expires, probes again.
        clock.addAndGet(24 * 60 * 60_000L)
        assertTrue(source.screenshots(repo).isEmpty())
        assertEquals(6, server.requestCount)
    }

    @Test
    fun screenshotsCachesFoundImagesAndRevalidatesWithEtagAfterTtl() = runTest {
        val shot1 = "https://raw.githubusercontent.com/octo/demo/main/fastlane/1.png"
        val shot2 = "https://raw.githubusercontent.com/octo/demo/main/fastlane/2.png"
        val screenshotsJson = """
            [
              {"name": "2.png", "download_url": "$shot2"},
              {"name": "1.png", "download_url": "$shot1"},
              {"name": "README.md", "download_url": "https://raw.githubusercontent.com/octo/demo/main/README.md"}
            ]
        """.trimIndent()

        // Initial visit: path 1 -> 404, path 2 -> 200 with ETag (path 3 skipped).
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"shots-1\"")
                .setBody(screenshotsJson)
        )
        // Revalidation after 24h: path 1 -> 404, path 2 -> 304 Not Modified.
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(304))

        val source = createSource()
        val first = source.screenshots(repo)
        assertEquals(listOf(shot1, shot2), first)
        assertEquals(2, server.requestCount)

        // Second visit within 24h hits cache with zero HTTP calls.
        clock.addAndGet(2 * 60 * 60_000L)
        assertEquals(listOf(shot1, shot2), source.screenshots(repo))
        assertEquals(2, server.requestCount)

        // After 24h, path 2 sends If-None-Match and reuses cached list on 304.
        clock.addAndGet(23 * 60 * 60_000L)
        assertEquals(listOf(shot1, shot2), source.screenshots(repo))
        assertEquals(4, server.requestCount)

        server.takeRequest()
        server.takeRequest()
        server.takeRequest()
        val revalidatedPath2 = server.takeRequest()
        assertEquals("\"shots-1\"", revalidatedPath2.getHeader("If-None-Match"))
    }

    @Test
    fun screenshotsDoesNotCacheRateLimitAndStopsProbingRemainingPaths() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(404))

        val source = createSource()

        // 403 stops after the very first path instead of burning 2 more doomed requests.
        assertTrue(source.screenshots(repo).isEmpty())
        assertEquals(1, server.requestCount)

        // 403 was NOT negative-cached, so a later call retries normally.
        assertTrue(source.screenshots(repo).isEmpty())
        assertEquals(4, server.requestCount)
    }

    @Test
    fun authorizationHeaderSentOnlyWhenTokenIsSetAndOmittedWhenEmpty() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleReleasesJson("v1.0.0")))
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleReleasesJson("v1.0.1")))

        var activeToken: String? = "  ghp_liveTestToken  "
        val source = createSource(tokenProvider = { activeToken })

        source.releases(repo, forceRefresh = true)
        val authedReq = server.takeRequest()
        assertEquals("Bearer ghp_liveTestToken", authedReq.getHeader("Authorization"))

        activeToken = "   "
        source.releases(repo, forceRefresh = true)
        val anonReq = server.takeRequest()
        assertNull(anonReq.getHeader("Authorization"))
    }

    @Test
    fun http401WithConfiguredTokenFallsBackOnceAnonymously() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"anon-v1\"")
                .setBody(sampleReleasesJson("v1.2.3"))
        )

        val source = createSource(tokenProvider = { "ghp_revokedToken" })

        val releases = source.releases(repo)
        assertEquals(listOf("v1.2.3"), releases.map { it.tagName })
        assertEquals(2, server.requestCount)

        val firstReq = server.takeRequest()
        assertEquals("Bearer ghp_revokedToken", firstReq.getHeader("Authorization"))

        val retryReq = server.takeRequest()
        assertNull(retryReq.getHeader("Authorization"))
    }

    @Test
    fun authorizationHeaderDoesNotLeakOnCrossHostRedirect() = runTest {
        val redirectTarget = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", redirectTarget.url("/redirected-releases").toString())
            )
            redirectTarget.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(sampleReleasesJson("v3.0.0"))
            )

            val source = createSource(tokenProvider = { "ghp_sensitiveToken" })
            val releases = source.releases(repo)
            assertEquals(listOf("v3.0.0"), releases.map { it.tagName })

            val apiReq = server.takeRequest()
            assertEquals("Bearer ghp_sensitiveToken", apiReq.getHeader("Authorization"))

            val redirectedReq = redirectTarget.takeRequest()
            assertNull(redirectedReq.getHeader("Authorization"))
        } finally {
            redirectTarget.shutdown()
        }
    }

    @Test
    fun diskCachePersistsEtagAndBodyAcrossCacheInstances() = runTest {
        val cacheDir = tempFolder.newFolder("github_api_cache")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"disk-v1\"")
                .setBody(sampleReleasesJson("v4.0.0"))
        )
        server.enqueue(MockResponse().setResponseCode(304))

        val firstSource = createSource(cache = GitHubApiCache(cacheDir = cacheDir))
        assertEquals(listOf("v4.0.0"), firstSource.releases(repo).map { it.tagName })

        // Simulate app restart with a brand new GitHubApiCache pointing at the same cacheDir.
        clock.addAndGet(120_000L)
        val secondSource = createSource(cache = GitHubApiCache(cacheDir = cacheDir))
        val revalidated = secondSource.releases(repo)
        assertEquals(listOf("v4.0.0"), revalidated.map { it.tagName })

        server.takeRequest()
        val secondReq = server.takeRequest()
        assertEquals("\"disk-v1\"", secondReq.getHeader("If-None-Match"))
    }

    @Test
    fun captivePortalHtml200IsNotCachedAndSubsequentJsonSucceeds() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"portal\"")
                .setBody("<html><body>Sign in to Wi-Fi</body></html>")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"real-v1\"")
                .setBody(sampleReleasesJson("v5.0.0"))
        )

        val cache = GitHubApiCache()
        val source = createSource(cache = cache)

        val error = runCatching { source.releases(repo) }.exceptionOrNull()
        assertTrue(error is SourceFormatException)
        assertEquals(SourceError.GITHUB_UNAVAILABLE, (error as SourceFormatException).error)

        // Immediately retrying within TTL must hit the network (HTML was NOT cached) and succeed.
        val releases = source.releases(repo)
        assertEquals(listOf("v5.0.0"), releases.map { it.tagName })
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val secondReq = server.takeRequest()
        assertNull(secondReq.getHeader("If-None-Match"))
    }

    private fun sampleReleasesJson(tag: String): String = """
        [
          {
            "id": 101,
            "tag_name": "$tag",
            "name": "Release $tag",
            "body": "Changelog",
            "published_at": "2026-01-01T00:00:00Z",
            "draft": false,
            "prerelease": false,
            "assets": [
              {
                "id": 201,
                "name": "demo-$tag.apk",
                "size": 1024,
                "browser_download_url": "https://github.com/octo/demo/releases/download/$tag/demo-$tag.apk",
                "digest": null
              }
            ]
          }
        ]
    """.trimIndent()

    private fun sampleRepoInfoJson(description: String, stars: Int): String = """
        {
          "description": "$description",
          "stargazers_count": $stars,
          "homepage": "https://example.org",
          "owner": {
            "avatar_url": "https://avatars.githubusercontent.com/u/1?v=4"
          },
          "topics": ["android"],
          "license": {
            "spdx_id": "MIT"
          },
          "archived": false
        }
    """.trimIndent()
}
