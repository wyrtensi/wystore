package dev.wystore.data.fdroid

import dev.wystore.data.DownloadProgress
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

class FDroidSourceTest {

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun indexJson(
        pkg: String,
        nameEn: String,
        nameRu: String,
        category: String,
        versionCode: Long,
        apkName: String,
        apkSha: String,
        apkSize: Long
    ): String = """
        {
          "repo": {
            "name": { "en-US": "Test Repo" },
            "timestamp": 1730000000000
          },
          "packages": {
            "$pkg": {
              "metadata": {
                "name": { "en-US": "$nameEn", "ru-RU": "$nameRu" },
                "summary": { "en-US": "Summary for $nameEn" },
                "categories": ["$category"],
                "lastUpdated": 1730000000000
              },
              "versions": {
                "$apkSha": {
                  "file": { "name": "/$apkName", "sha256": "$apkSha", "size": $apkSize },
                  "manifest": {
                    "versionName": "1.0.$versionCode",
                    "versionCode": $versionCode,
                    "usesSdk": { "minSdkVersion": 24, "targetSdkVersion": 34 }
                  }
                }
              }
            }
          }
        }
    """.trimIndent()

    @Test
    fun syncUsesEtagAndLastModifiedAndFallsBackToDiskCacheOnFailure() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-cache").toFile()
            try {
                val sha = "a".repeat(64)
                val body = indexJson("org.test.app", "Test App", "Тест", "System", 5, "app_5.apk", sha, 100)
                server.enqueue(
                    MockResponse()
                        .setBody(body)
                        .setHeader("ETag", "\"etag-1\"")
                        .setHeader("Last-Modified", "Mon, 01 Jan 2025 00:00:00 GMT")
                )
                val config = FDroidRepositoryConfig("test-repo", "Test", server.url("/repo").toString().trimEnd('/'))
                var clock = 1_000L
                val source = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 500L, now = { clock })

                val first = source.syncRepository(config)
                assertEquals(1, first.packages.size)
                assertEquals(1, server.requestCount)

                // Within TTL: no network request.
                source.syncRepository(config)
                assertEquals(1, server.requestCount)

                // Expired: sends conditional headers and handles 304 Not Modified.
                clock += 1_000L
                server.enqueue(MockResponse().setResponseCode(304))
                val revalidated = source.syncRepository(config)
                assertEquals(1, revalidated.packages.size)
                server.takeRequest()
                val secondReq = server.takeRequest()
                assertEquals("\"etag-1\"", secondReq.getHeader("If-None-Match"))
                assertEquals("Mon, 01 Jan 2025 00:00:00 GMT", secondReq.getHeader("If-Modified-Since"))

                // Fresh instance reads from disk and gracefully falls back on HTTP 503.
                server.enqueue(MockResponse().setResponseCode(503))
                val restored = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 0L, now = { clock + 10_000L })
                val fallback = restored.syncRepository(config)
                assertNotNull(fallback.packages["org.test.app"])
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun searchesFiltersCategoriesMergesReposAndChecksUpdates() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-multi").toFile()
            try {
                val sha1 = "1".repeat(64)
                val sha2 = "2".repeat(64)
                val gzippedOfficial = ByteArrayOutputStream().use { out ->
                    GZIPOutputStream(out).use { gz ->
                        gz.write(indexJson("org.shared.app", "Shared App", "Общее", "Internet", 10, "s10.apk", sha1, 50).toByteArray())
                    }
                    out.toByteArray()
                }
                val izzyBody = indexJson("org.shared.app", "Shared App", "Общее", "Internet", 12, "s12.apk", sha2, 60)

                server.enqueue(MockResponse().setBody(Buffer().write(gzippedOfficial)))
                server.enqueue(MockResponse().setBody(izzyBody))

                val official = FDroidRepositoryConfig(FDroidRepositories.OFFICIAL_ID, "F-Droid", server.url("/official").toString().trimEnd('/'))
                val izzy = FDroidRepositoryConfig(FDroidRepositories.IZZYONDROID_ID, "IzzyOnDroid", server.url("/izzy").toString().trimEnd('/'))
                val repos = listOf(official, izzy)
                val source = FDroidSource(OkHttpClient(), cacheDir)

                // Izzy has higher versionCode (12 > 10), so merged entry picks version 12.
                val details = source.details("org.shared.app", repos)
                assertNotNull(details)
                assertEquals(12L, details!!.versions.first().versionCode)

                val searchRu = source.search("Общее", repos, category = "Internet", locale = "ru-RU")
                assertEquals(listOf("org.shared.app"), searchRu.map { it.packageName })
                assertTrue(source.search("Общее", repos, category = "Games").isEmpty())

                val categories = source.categories(repos)
                assertEquals(listOf(FDroidCategorySummary("Internet", 1)), categories)

                val installed = listOf(
                    InstalledApp("org.shared.app", "Shared", "1.0.9", 9, 0, InstallSource.OTHER, emptySet())
                )
                val updates = source.checkUpdates(installed, repos, FDroidDeviceProfile(34, listOf("arm64-v8a")))
                assertEquals(1, updates.size)
                assertEquals(12L, updates.single().availableVersion.versionCode)
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun downloadApkVerifiesSha256ReportsProgressAndRejectsTamperedPayload() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-dl-cache").toFile()
            val downloadDir = Files.createTempDirectory("fdroid-dl-out").toFile()
            try {
                val payload = "fake-apk-binary-content-1234567890".toByteArray()
                val goodSha = sha256(payload)
                val pkg = FDroidPackage(
                    packageName = "org.test.dl",
                    repoId = "repo",
                    repoName = "Repo",
                    repoBaseUrl = server.url("/repo").toString().trimEnd('/')
                )
                val version = FDroidVersion(
                    versionCode = 7,
                    versionName = "1.7",
                    fileName = "/org.test.dl_7.apk",
                    sha256 = goodSha,
                    sizeBytes = payload.size.toLong()
                )
                val source = FDroidSource(OkHttpClient(), cacheDir)

                // 1. Valid download verifies SHA-256 and reports progress.
                server.enqueue(MockResponse().setBody(Buffer().write(payload)))
                val updates = mutableListOf<DownloadProgress>()
                val file = source.downloadApk(pkg, version, downloadDir) { updates += it }
                assertTrue(file.isFile)
                assertEquals(payload.size.toLong(), file.length())
                assertTrue(updates.isNotEmpty())
                assertEquals(payload.size.toLong(), updates.last().downloadedBytes)

                // 2. Tampered download fails with ARTIFACT_INTEGRITY_MISMATCH and leaves no file behind.
                val badDir = Files.createTempDirectory("fdroid-dl-bad").toFile()
                try {
                    val tampered = "tampered-bytes-with-same-length-xx".toByteArray()
                    server.enqueue(MockResponse().setBody(Buffer().write(tampered)))
                    val error = assertThrows(SourceFormatException::class.java) {
                        kotlinx.coroutines.runBlocking {
                            source.downloadApk(pkg, version, badDir)
                        }
                    }
                    assertEquals(SourceError.ARTIFACT_INTEGRITY_MISMATCH, error.error)
                    assertFalse(badDir.resolve("org.test.dl_7.apk").exists())
                } finally {
                    badDir.deleteRecursively()
                }
            } finally {
                cacheDir.deleteRecursively()
                downloadDir.deleteRecursively()
            }
        }
    }

    @Test
    fun staleFallbackAppliesFailureBackoffUntilCooldownExpiresOrForceRefreshed() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-backoff").toFile()
            try {
                val sha = "b".repeat(64)
                val body = indexJson("org.test.backoff", "Backoff App", "Бэкофф", "Tools", 3, "b_3.apk", sha, 100)
                server.enqueue(MockResponse().setBody(body).setHeader("ETag", "\"etag-b1\""))

                val config = FDroidRepositoryConfig("backoff-repo", "Backoff", server.url("/repo").toString().trimEnd('/'))
                var clock = 10_000L
                val source = FDroidSource(
                    client = OkHttpClient(),
                    cacheDirectory = cacheDir,
                    freshnessMillis = 1_000L,
                    failureBackoffMillis = 5_000L,
                    now = { clock }
                )

                // Initial sync populates cache.
                assertEquals(1, source.syncRepository(config).packages.size)
                assertEquals(1, server.requestCount)

                // TTL expires; server returns 503 -> falls back to stale cache.
                clock += 2_000L
                server.enqueue(MockResponse().setResponseCode(503))
                assertNotNull(source.syncRepository(config).packages["org.test.backoff"])
                assertEquals(2, server.requestCount)

                // Within failure backoff: non-forced browse/search/categories do NOT hit the network again.
                clock += 1_000L
                val cachedPackages = source.loadPackages(listOf(config), forceRefresh = false)
                assertNotNull(cachedPackages["org.test.backoff"])
                assertEquals(listOf(FDroidCategorySummary("Tools", 1)), source.categoriesFrom(cachedPackages))
                assertEquals(1, source.search("Backoff", listOf(config)).size)
                assertEquals(listOf(FDroidCategorySummary("Tools", 1)), source.categories(listOf(config)))
                assertEquals(2, server.requestCount)

                // Once failure backoff expires, non-forced sync retries conditionally.
                clock += 5_000L
                server.enqueue(MockResponse().setResponseCode(503))
                assertNotNull(source.syncRepository(config, forceRefresh = false).packages["org.test.backoff"])
                assertEquals(3, server.requestCount)

                // Explicit forceRefresh bypasses the fresh failure backoff and revalidates conditionally.
                server.enqueue(MockResponse().setResponseCode(304))
                assertNotNull(source.syncRepository(config, forceRefresh = true).packages["org.test.backoff"])
                assertEquals(4, server.requestCount)

                // After successful 304, freshness window is restored so non-forced call stays local.
                clock += 500L
                assertNotNull(source.syncRepository(config, forceRefresh = false).packages["org.test.backoff"])
                assertEquals(4, server.requestCount)
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun freshnessAndBackoffHelpersHandleNormalBoundariesAndClockSkew() {
        assertEquals(6L * 60 * 60 * 1000, FDroidSource.DEFAULT_FRESHNESS_MILLIS)
        assertEquals(15L * 60 * 1000, FDroidSource.DEFAULT_FAILURE_BACKOFF_MILLIS)

        assertTrue(FDroidSource.isFresh(checkedAtMillis = 1_000L, nowMillis = 1_000L, freshnessMillis = 500L))
        assertTrue(FDroidSource.isFresh(checkedAtMillis = 1_000L, nowMillis = 1_499L, freshnessMillis = 500L))
        assertFalse(FDroidSource.isFresh(checkedAtMillis = 1_000L, nowMillis = 1_500L, freshnessMillis = 500L))
        // Clock moved backwards: must not stay pinned as fresh indefinitely.
        assertFalse(FDroidSource.isFresh(checkedAtMillis = 2_000L, nowMillis = 1_000L, freshnessMillis = 500L))
        assertFalse(FDroidSource.isFresh(checkedAtMillis = 1_000L, nowMillis = 1_000L, freshnessMillis = 0L))

        assertFalse(FDroidSource.isInFailureBackoff(failedAtMillis = null, nowMillis = 1_000L, backoffMillis = 500L))
        assertTrue(FDroidSource.isInFailureBackoff(failedAtMillis = 1_000L, nowMillis = 1_499L, backoffMillis = 500L))
        assertFalse(FDroidSource.isInFailureBackoff(failedAtMillis = 1_000L, nowMillis = 1_500L, backoffMillis = 500L))
        assertFalse(FDroidSource.isInFailureBackoff(failedAtMillis = 2_000L, nowMillis = 1_000L, backoffMillis = 500L))
    }

    @Test
    fun corruptDiskCacheIsPurgedAndRefetchedWithoutStaleConditionalHeaders() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-corrupt").toFile()
            try {
                val sha = "c".repeat(64)
                val validBody = indexJson("org.test.heal", "Heal App", "Лечение", "Tools", 8, "h_8.apk", sha, 100)
                val config = FDroidRepositoryConfig("heal-repo", "Heal", server.url("/repo").toString().trimEnd('/'))
                var clock = 10_000L
                val source = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock })

                server.enqueue(MockResponse().setBody(validBody).setHeader("ETag", "\"etag-1\""))
                assertEquals(1, source.syncRepository(config).packages.size)
                server.takeRequest()

                // Corrupt the cached disk file and open a fresh source instance within TTL.
                cacheDir.resolve("heal-repo.index-v2.json").writeText("{not-valid-json")
                server.enqueue(MockResponse().setBody(validBody).setHeader("ETag", "\"etag-2\""))
                val restarted = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock + 100L })
                val healed = restarted.syncRepository(config)
                assertNotNull(healed.packages["org.test.heal"])
                val refetchReq = server.takeRequest()
                assertEquals(null, refetchReq.getHeader("If-None-Match"))
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun cancelledSyncPropagatesCancellationWithoutTriggeringFailureBackoff() = runTest {
        MockWebServer().use { server ->
            val sha = "d".repeat(64)
            val validBody = indexJson("org.test.cancel", "Cancel App", "Отмена", "Tools", 4, "c_4.apk", sha, 100)
            val secondRequestArrived = CountDownLatch(1)
            val releaseSecondRequest = CountDownLatch(1)
            val requestCounter = AtomicInteger(0)

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (requestCounter.incrementAndGet()) {
                        1 -> MockResponse().setBody(validBody).setHeader("ETag", "\"etag-c1\"")
                        2 -> {
                            secondRequestArrived.countDown()
                            releaseSecondRequest.await(5, TimeUnit.SECONDS)
                            MockResponse().setResponseCode(304)
                        }
                        else -> MockResponse().setResponseCode(304)
                    }
                }
            }
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-cancel").toFile()
            try {
                val config = FDroidRepositoryConfig("cancel-repo", "Cancel", server.url("/repo").toString().trimEnd('/'))
                var clock = 10_000L
                val source = FDroidSource(
                    client = OkHttpClient(),
                    cacheDirectory = cacheDir,
                    freshnessMillis = 1_000L,
                    failureBackoffMillis = 60_000L,
                    now = { clock }
                )

                // 1. Populate cache.
                assertEquals(1, source.syncRepository(config).packages.size)
                assertEquals(1, requestCounter.get())

                // 2. Expire TTL and cancel an in-flight refresh once the HTTP call reaches the server.
                clock += 2_000L
                val deferred = async(Dispatchers.IO) {
                    source.syncRepository(config, forceRefresh = false)
                }
                assertTrue(secondRequestArrived.await(5, TimeUnit.SECONDS))
                deferred.cancel()
                val thrown = runCatching { deferred.await() }.exceptionOrNull()
                assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
                releaseSecondRequest.countDown()

                // 3. Cancellation must NOT have set lastFailureAt / 60s failure backoff, so the
                // next non-forced sync hits the server immediately instead of staying poisoned.
                clock += 100L
                assertNotNull(source.syncRepository(config, forceRefresh = false).packages["org.test.cancel"])
                assertEquals(3, requestCounter.get())
            } finally {
                releaseSecondRequest.countDown()
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun corruptDiskCacheOn304PurgesCacheAndRetriesUnconditionally() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-corrupt-304").toFile()
            try {
                val sha = "e".repeat(64)
                val validBody = indexJson("org.test.heal304", "Heal 304", "Лечение 304", "Tools", 9, "h_9.apk", sha, 100)
                val config = FDroidRepositoryConfig("heal304-repo", "Heal304", server.url("/repo").toString().trimEnd('/'))
                var clock = 10_000L
                val source = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock })

                server.enqueue(
                    MockResponse()
                        .setBody(validBody)
                        .setHeader("ETag", "\"etag-1\"")
                        .setHeader("Last-Modified", "Mon, 01 Jan 2025 00:00:00 GMT")
                )
                assertEquals(1, source.syncRepository(config).packages.size)
                server.takeRequest()

                // Corrupt diskFile and expire TTL (or forceRefresh) so conditional headers are sent.
                cacheDir.resolve("heal304-repo.index-v2.json").writeText("{corrupt-on-304")
                clock += 10_000L
                server.enqueue(MockResponse().setResponseCode(304))
                server.enqueue(MockResponse().setBody(validBody).setHeader("ETag", "\"etag-2\""))

                val restarted = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock })
                val healed = restarted.syncRepository(config, forceRefresh = false)
                assertNotNull(healed.packages["org.test.heal304"])

                val firstReq = server.takeRequest()
                assertEquals("\"etag-1\"", firstReq.getHeader("If-None-Match"))
                assertEquals("Mon, 01 Jan 2025 00:00:00 GMT", firstReq.getHeader("If-Modified-Since"))

                val retryReq = server.takeRequest()
                assertEquals(null, retryReq.getHeader("If-None-Match"))
                assertEquals(null, retryReq.getHeader("If-Modified-Since"))

                // Disk cache is healed: a fresh instance within TTL reads from disk without network.
                val verifyHealed = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock + 100L })
                assertNotNull(verifyHealed.syncRepository(config).packages["org.test.heal304"])
                assertEquals(3, server.requestCount)

                // Even if the unconditional retry fails (e.g. 503), both corrupt files are purged
                // so a later sync does not stay stuck sending stale conditional headers.
                cacheDir.resolve("heal304-repo.index-v2.json").writeText("{corrupt-again")
                server.enqueue(MockResponse().setResponseCode(304))
                server.enqueue(MockResponse().setResponseCode(503))
                val failing = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 5_000L, now = { clock + 20_000L })
                assertTrue(runCatching { failing.syncRepository(config, forceRefresh = true) }.isFailure)
                assertFalse(cacheDir.resolve("heal304-repo.index-v2.json").exists())
                assertFalse(cacheDir.resolve("heal304-repo.meta.json").exists())
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun concurrentMultiRepoSyncAndClearCacheDoesNotCorruptMemoryMap() = runTest {
        MockWebServer().use { server ->
            val sha = "f".repeat(64)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val repoIndex = request.path?.substringAfter("/repo-")?.substringBefore("/") ?: "0"
                    val body = indexJson(
                        pkg = "org.test.concurrent.r$repoIndex",
                        nameEn = "App $repoIndex",
                        nameRu = "App $repoIndex",
                        category = "Tools",
                        versionCode = 1L,
                        apkName = "a_$repoIndex.apk",
                        apkSha = sha,
                        apkSize = 100L
                    )
                    return MockResponse().setBody(body).setHeader("ETag", "\"etag-$repoIndex\"")
                }
            }
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-concurrent").toFile()
            try {
                val repos = (1..8).map { idx ->
                    FDroidRepositoryConfig("repo-$idx", "Repo $idx", server.url("/repo-$idx").toString().trimEnd('/'))
                }
                val source = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 60_000L)
                val clearJob = async(Dispatchers.IO) {
                    repeat(5) { source.clearCache() }
                }
                val syncJob = async(Dispatchers.IO) {
                    repeat(3) {
                        val all = source.loadAllPackages(repos, forceRefresh = true)
                        assertEquals(8, all.size)
                    }
                }
                clearJob.await()
                syncJob.await()
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun searchCachedReadsMemoryAndDiskAcrossFDroidAndIzzyOnDroidWithoutNetwork() = runTest {
        MockWebServer().use { server ->
            server.start()
            val cacheDir = Files.createTempDirectory("fdroid-search-cached").toFile()
            try {
                val sha = "e".repeat(64)
                val fdroidBody = indexJson("org.fdroid.term", "Termux Official", "Термукс", "Tools", 10, "t_10.apk", sha, 100)
                val izzyBody = indexJson("de.izzy.term", "Termux Izzy", "Термукс Иззи", "Tools", 11, "i_11.apk", sha, 100)
                val fdroidRepo = FDroidRepositoryConfig(
                    id = FDroidRepositories.OFFICIAL_ID,
                    name = "F-Droid",
                    baseUrl = server.url("/fdroid").toString().trimEnd('/')
                )
                val izzyRepo = FDroidRepositoryConfig(
                    id = FDroidRepositories.IZZYONDROID_ID,
                    name = "IzzyOnDroid",
                    baseUrl = server.url("/izzy").toString().trimEnd('/')
                )
                val repos = listOf(fdroidRepo, izzyRepo)
                val source = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 60_000L)

                // Cold cache: searchCached returns empty without touching the network.
                assertTrue(source.searchCached("term", repos).isEmpty())
                assertEquals(0, server.requestCount)

                // Warm cache via syncRepository.
                server.enqueue(MockResponse().setBody(fdroidBody).setHeader("ETag", "\"f1\""))
                server.enqueue(MockResponse().setBody(izzyBody).setHeader("ETag", "\"i1\""))
                source.syncRepository(fdroidRepo)
                source.syncRepository(izzyRepo)
                assertEquals(2, server.requestCount)

                // Fresh instance with empty memory reads from disk cache with zero network requests.
                val coldMemorySource = FDroidSource(OkHttpClient(), cacheDir, freshnessMillis = 60_000L)
                val hits = coldMemorySource.searchCached("term", repos, locale = "en-US", limit = 6)
                assertEquals(2, hits.size)
                assertEquals(setOf("F-Droid", "IzzyOnDroid"), hits.map { it.repoName }.toSet())
                assertEquals(2, server.requestCount)

                // Device compatibility filter excludes single-repo packages whose minSdk exceeds device SDK.
                val lowSdkDevice = FDroidDeviceProfile(sdkInt = 19, supportedAbis = listOf("arm64-v8a"))
                assertTrue(coldMemorySource.searchCached("term", repos, locale = "en-US", limit = 6, device = lowSdkDevice).isEmpty())
                val compatibleDevice = FDroidDeviceProfile(sdkInt = 34, supportedAbis = listOf("arm64-v8a"))
                assertEquals(2, coldMemorySource.searchCached("term", repos, locale = "en-US", limit = 6, device = compatibleDevice).size)
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }
}
