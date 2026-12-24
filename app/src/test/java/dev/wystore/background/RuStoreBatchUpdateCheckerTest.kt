package dev.wystore.background

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.RuStoreApiClient
import dev.wystore.data.RuStoreBackendClient
import dev.wystore.data.StoreNotFoundCache
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class RuStoreBatchUpdateCheckerTest {

    private class MemoryStorage : StoreNotFoundCache.Storage {
        var json: String? = null
        override fun readJson(): String? = json
        override fun writeJson(json: String) {
            this.json = json
        }
    }

    private lateinit var server: MockWebServer
    private lateinit var backend: RuStoreBackendClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        backend = RuStoreBackendClient(
            apiClient = RuStoreApiClient(OkHttpClient()),
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            userAgent = "WyStore/test"
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun batchCheckSkipsCached404DistinguishesUpdateUpToDateAndNew404() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())
        cache.markNotFound("ru.example.cached404", now = now)

        // 1. POST /applicationData/newApps -> only ru.example.hasupdate has a newer version
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "content": [
                      {
                        "appId": 10,
                        "packageName": "ru.example.hasupdate",
                        "appName": "Updated App",
                        "versionCode": 20
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        // 2. POST /v2/showcase/store-app -> confirms ru.example.hasupdate + ru.example.current exist; ru.example.missing absent
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {"id": 10, "packageName": "ru.example.hasupdate", "name": "Updated App", "versionCode": 20},
                  {"id": 11, "packageName": "ru.example.current", "name": "Current App", "versionCode": 10}
                ]
                """.trimIndent()
            )
        )
        // 3. GET /applicationData/overallInfo/ru.example.hasupdate -> full details with versionName
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "appId": 10,
                    "packageName": "ru.example.hasupdate",
                    "appName": "Updated App",
                    "versionName": "2.0.0",
                    "versionCode": 20
                  }
                }
                """.trimIndent()
            )
        )
        // 4. GET /applicationData/overallInfo/ru.example.missing -> confirms 404 before caching
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))

        val candidates = listOf(
            pair("ru.example.cached404", 10L),
            pair("ru.example.hasupdate", 10L),
            pair("ru.example.current", 10L),
            pair("ru.example.missing", 10L)
        )

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = candidates,
            isManualCheck = false,
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now + 1_000L,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = backend::overallInfo
        )

        assertTrue(outcomes["ru.example.cached404"] is RuStoreCheckOutcome.SkippedCachedNotFound)
        val update = outcomes["ru.example.hasupdate"] as RuStoreCheckOutcome.UpdateAvailable
        assertEquals("2.0.0", update.app.versionName)
        assertEquals(20L, update.app.versionCode)
        assertTrue(outcomes["ru.example.current"] is RuStoreCheckOutcome.UpToDate)
        assertTrue(outcomes["ru.example.missing"] is RuStoreCheckOutcome.NotFound)

        // New 404 is cached; existing apps are not cached
        assertTrue(cache.isCachedNotFound("ru.example.missing", now = now + 1_000L))
        assertFalse(cache.isCachedNotFound("ru.example.current", now = now + 1_000L))
        assertFalse(cache.isCachedNotFound("ru.example.hasupdate", now = now + 1_000L))

        // 4 HTTP requests total for 4 apps (newApps + store-app + overallInfo for 1 update + overallInfo confirmation for 1 missing)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun singleAppManualCheckBypassesNotFoundCacheAndClearsOnRecovery() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())
        cache.markNotFound("ru.example.recovered", now = now)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "appId": 99,
                    "packageName": "ru.example.recovered",
                    "appName": "Recovered",
                    "versionName": "1.1",
                    "versionCode": 11
                  }
                }
                """.trimIndent()
            )
        )

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = listOf(pair("ru.example.recovered", 10L)),
            isSingleAppManualCheck = true,
            notFoundCache = cache,
            nowMillis = now + 1_000L,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = backend::overallInfo
        )

        assertTrue(outcomes["ru.example.recovered"] is RuStoreCheckOutcome.UpdateAvailable)
        assertFalse(cache.isCachedNotFound("ru.example.recovered", now = now + 1_000L))
        assertEquals(1, server.requestCount)
        assertEquals("/applicationData/overallInfo/ru.example.recovered", server.takeRequest().path)
    }

    @Test
    fun batchErrorFallsBackToPerAppOverallInfoWithoutCachingNon404Errors() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())

        // Batch endpoint fails with HTTP 500
        server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
        // Per-app fallback for app1: 404 -> cached
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        // Per-app fallback for app2: 503 -> NOT cached
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = listOf(pair("ru.example.absent", 1L), pair("ru.example.flaky", 1L)),
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = backend::overallInfo
        )

        assertTrue(outcomes["ru.example.absent"] is RuStoreCheckOutcome.NotFound)
        assertTrue(outcomes["ru.example.flaky"] is RuStoreCheckOutcome.Failed)
        assertTrue(cache.isCachedNotFound("ru.example.absent", now = now))
        assertFalse(cache.isCachedNotFound("ru.example.flaky", now = now))
    }

    @Test
    fun manualCheckDoesNotSkipCachedNotFoundPackages() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())
        cache.markNotFound("ru.example.cached404", now = now)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code": "OK", "body": {"content": []}}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"id": 77, "packageName": "ru.example.cached404", "name": "Restored App", "versionCode": 10}]"""
            )
        )

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = listOf(pair("ru.example.cached404", 10L)),
            isManualCheck = true,
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now + 1_000L,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = backend::overallInfo
        )

        assertTrue(outcomes["ru.example.cached404"] is RuStoreCheckOutcome.UpToDate)
        assertFalse(cache.isCachedNotFound("ru.example.cached404", now = now + 1_000L))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun packageOmittedFromBatchMetaIsConfirmedViaOverallInfo() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())

        // Both batch endpoints omit all four packages
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code": "OK", "body": {"content": []}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        // 1. ru.example.uptodate -> overallInfo 200 (same version)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code": "OK", "body": {"appId": 1, "packageName": "ru.example.uptodate", "appName": "UpToDate", "versionName": "1.0", "versionCode": 10}}"""
            )
        )
        // 2. ru.example.updated -> overallInfo 200 (newer version)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code": "OK", "body": {"appId": 2, "packageName": "ru.example.updated", "appName": "Updated", "versionName": "2.0", "versionCode": 20}}"""
            )
        )
        // 3. ru.example.gone -> overallInfo 404
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))

        val candidates = listOf(
            pair("ru.example.uptodate", 10L),
            pair("ru.example.updated", 10L),
            pair("ru.example.gone", 10L),
            pair("ru.example.transient", 10L)
        )

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = candidates,
            isManualCheck = false,
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = { pkg ->
                if (pkg == "ru.example.transient") {
                    throw IOException("transient socket reset")
                }
                backend.overallInfo(pkg)
            }
        )

        assertTrue(outcomes["ru.example.uptodate"] is RuStoreCheckOutcome.UpToDate)
        val update = outcomes["ru.example.updated"] as RuStoreCheckOutcome.UpdateAvailable
        assertEquals("2.0", update.app.versionName)
        assertTrue(outcomes["ru.example.gone"] is RuStoreCheckOutcome.NotFound)
        assertTrue(outcomes["ru.example.transient"] is RuStoreCheckOutcome.Failed)

        assertFalse(cache.isCachedNotFound("ru.example.uptodate", now = now))
        assertFalse(cache.isCachedNotFound("ru.example.updated", now = now))
        assertTrue(cache.isCachedNotFound("ru.example.gone", now = now))
        assertFalse(cache.isCachedNotFound("ru.example.transient", now = now))
    }

    @Test
    fun batchUpdateWhoseOverallInfoFailsReturnsFailedInsteadOfEmptyVersionCard() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "content": [
                      {"appId": 10, "packageName": "ru.example.hasupdate", "appName": "Updated App", "versionCode": 20}
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"id": 10, "packageName": "ru.example.hasupdate", "name": "Updated App", "versionCode": 20}]"""
            )
        )

        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = listOf(pair("ru.example.hasupdate", 10L)),
            isManualCheck = false,
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = { throw IOException("connection reset") }
        )

        assertTrue(outcomes["ru.example.hasupdate"] is RuStoreCheckOutcome.Failed)
        assertFalse(cache.isCachedNotFound("ru.example.hasupdate", now = now))
    }

    @Test
    fun fallbackCheckReportsProgressUpdates() = runTest {
        val now = 1_700_000_000_000L
        val cache = StoreNotFoundCache(MemoryStorage())

        // Batch endpoint fails -> per-app fallback loop
        server.enqueue(MockResponse().setResponseCode(500).setBody("error"))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code": "OK", "body": {"appId": 1, "packageName": "ru.example.one", "appName": "One", "versionName": "1.0", "versionCode": 1}}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code": "OK", "body": {"appId": 2, "packageName": "ru.example.two", "appName": "Two", "versionName": "2.0", "versionCode": 2}}"""
            )
        )

        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val outcomes = RuStoreBatchUpdateChecker.check(
            candidates = listOf(pair("ru.example.one", 1L), pair("ru.example.two", 1L)),
            isManualCheck = false,
            isSingleAppManualCheck = false,
            notFoundCache = cache,
            nowMillis = now,
            checkBatchUpdates = backend::checkBatchUpdates,
            batchStoreApps = backend::batchStoreApps,
            fetchOverallInfo = backend::overallInfo,
            onProgress = { checked, total -> progressEvents += checked to total }
        )

        assertTrue(outcomes["ru.example.one"] is RuStoreCheckOutcome.UpToDate)
        assertTrue(outcomes["ru.example.two"] is RuStoreCheckOutcome.UpdateAvailable)
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progressEvents)
    }

    private fun pair(packageName: String, versionCode: Long): Pair<ManagedApp, InstalledApp> {
        val managed = ManagedApp(
            packageName = packageName,
            label = packageName,
            pinnedDigests = emptySet(),
            source = ManagedSource.RUSTORE
        )
        val installed = InstalledApp(
            packageName = packageName,
            label = packageName,
            versionName = "1.0",
            versionCode = versionCode,
            lastUpdateTime = 0L,
            source = InstallSource.WY_STORE,
            signingDigests = emptySet()
        )
        return managed to installed
    }
}
