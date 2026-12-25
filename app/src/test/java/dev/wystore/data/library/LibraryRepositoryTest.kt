package dev.wystore.data.library

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.*
import org.junit.Test

class LibraryRepositoryTest {
    private fun fixture(name: String) = javaClass.getResource("/library/$name.json")!!.readText()

    @Test fun `parallel reads share a snapshot and force refresh revalidates with ETag`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-cache").toFile()
            try {
                server.enqueue(MockResponse().setBody(fixture("index")).setHeader("ETag", "v1"))
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                coroutineScope {
                    val a = async { repo.index() }
                    val b = async { repo.index() }
                    assertEquals(a.await().value, b.await().value)
                }
                assertEquals(1, server.requestCount)
                server.enqueue(MockResponse().setResponseCode(304))
                assertFalse(repo.index(forceRefresh = true).stale)
                server.takeRequest()
                assertEquals("v1", server.takeRequest().getHeader("If-None-Match"))
                val restored = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                assertEquals(1, restored.index().value.applications.size)
                assertEquals(2, server.requestCount)
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `invalid refresh preserves last valid data and exposes the error`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-cache").toFile()
            try {
                server.enqueue(MockResponse().setBody(fixture("catalog")))
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                val good = repo.catalog().value
                server.enqueue(MockResponse().setBody("{\"schema\":2,\"apps\":[]}"))
                val stale = repo.catalog(forceRefresh = true)
                assertTrue(stale.stale)
                assertNotNull(stale.error)
                assertEquals(good, stale.value)
                val restored = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                assertEquals(good, restored.catalog().value)
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `first unavailable fetch fails instead of inventing empty catalogue`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(503))
            val dir = Files.createTempDirectory("library-cache").toFile()
            try {
                val result = runCatching { LibraryRepository(OkHttpClient(), dir, server.url("/")).catalog() }
                assertTrue(result.isFailure)
                assertFalse(dir.resolve("catalog.json").exists())
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `corrupt disk cache is deleted and refetched cleanly for catalog index and details`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-corrupt").toFile()
            try {
                // 1. Corrupt outer JSON wrapper on catalog.json (even when forceRefresh = true).
                dir.resolve("catalog.json").writeText("{not-valid-json")
                server.enqueue(MockResponse().setBody(fixture("catalog")).setHeader("ETag", "cat-1"))
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                val catalog = repo.catalog(forceRefresh = true)
                assertFalse(catalog.stale)
                assertNull(catalog.error)
                assertNull(server.takeRequest().getHeader("If-None-Match"))

                // 2. Valid outer JSON wrapper with corrupt/incompatible inner payload on index.json.
                dir.resolve("index.json").writeText(
                    """{"json":"{\"schema\":999,\"applications\":{}}","etag":"bad-etag","checkedAt":${System.currentTimeMillis()}}"""
                )
                server.enqueue(MockResponse().setBody(fixture("index")).setHeader("ETag", "idx-1"))
                val idxRepo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                val index = idxRepo.index(forceRefresh = false)
                assertFalse(index.stale)
                assertEquals(1, index.value.applications.size)
                assertNull(server.takeRequest().getHeader("If-None-Match"))

                // 3. Corrupt metadata cache for details().
                dir.resolve("apps_org.example.library_metadata.json").writeText("truncated")
                server.enqueue(MockResponse().setBody(fixture("metadata")).setHeader("ETag", "meta-1"))
                val detailsRepo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                val details = detailsRepo.details("org.example.library", "en")
                assertFalse(details.stale)
                assertNull(server.takeRequest().getHeader("If-None-Match"))
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `cancelled library read aborts hung HTTP call promptly`() = runTest {
        MockWebServer().use { server ->
            val requestArrived = CountDownLatch(1)
            val release = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requestArrived.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    return MockResponse().setBody(fixture("index"))
                }
            }
            server.start()
            val dir = Files.createTempDirectory("library-cancel").toFile()
            try {
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"))
                val job = async(Dispatchers.IO) { repo.index() }
                assertTrue(requestArrived.await(5, TimeUnit.SECONDS))
                job.cancel()
                val thrown = runCatching { job.await() }.exceptionOrNull()
                assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
            } finally {
                release.countDown()
                dir.deleteRecursively()
            }
        }
    }

    @Test fun `default freshness TTL is 30 minutes and revalidates with ETag once expired`() = runTest {
        assertEquals(30 * 60 * 1000L, LibraryRepository.DEFAULT_FRESHNESS_MILLIS)
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-ttl").toFile()
            try {
                var clock = 1_000_000L
                server.enqueue(MockResponse().setBody(fixture("catalog")).setHeader("ETag", "cat-v1"))
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"), now = { clock })

                val initial = repo.catalog()
                assertEquals(1, server.requestCount)
                assertEquals(1_000_000L, initial.checkedAtMillis)

                // 29 minutes later: still fresh, no network request.
                clock += 29 * 60 * 1000L
                val cached = repo.catalog()
                assertEquals(1, server.requestCount)
                assertEquals(1_000_000L, cached.checkedAtMillis)

                // 30 minutes elapsed: revalidates via If-None-Match and bumps checkedAt on 304.
                clock = 1_000_000L + LibraryRepository.DEFAULT_FRESHNESS_MILLIS
                server.enqueue(MockResponse().setResponseCode(304))
                val revalidated = repo.catalog()
                assertFalse(revalidated.stale)
                assertNull(revalidated.error)
                assertEquals(clock, revalidated.checkedAtMillis)
                assertEquals(2, server.requestCount)
                server.takeRequest()
                assertEquals("cat-v1", server.takeRequest().getHeader("If-None-Match"))
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `lastCheckedAtMillis reads latest timestamp from memory and disk cache`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-checked-at").toFile()
            try {
                var clock = 10_000L
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"), now = { clock })
                assertNull(repo.lastCheckedAtMillis())

                server.enqueue(MockResponse().setBody(fixture("catalog")).setHeader("ETag", "c1"))
                repo.catalog()
                assertEquals(10_000L, repo.lastCheckedAtMillis())

                clock = 25_000L
                server.enqueue(MockResponse().setBody(fixture("index")).setHeader("ETag", "i1"))
                repo.index()
                assertEquals(25_000L, repo.lastCheckedAtMillis())

                // Fresh repository instance with empty memory reads disk cache timestamps.
                val restored = LibraryRepository(OkHttpClient(), dir, server.url("/"), now = { clock })
                assertEquals(25_000L, restored.lastCheckedAtMillis())
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun `forceRefresh updates both catalog and index across 304 and 200 responses`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val dir = Files.createTempDirectory("library-force").toFile()
            try {
                var clock = 50_000L
                val repo = LibraryRepository(OkHttpClient(), dir, server.url("/"), now = { clock })

                server.enqueue(MockResponse().setBody(fixture("catalog")).setHeader("ETag", "c1"))
                server.enqueue(MockResponse().setBody(fixture("index")).setHeader("ETag", "i1"))
                assertEquals(1, repo.catalog().value.cards.size)
                assertEquals("Example", repo.index().value.applications["org.example.library"]?.name)

                // 304 Not Modified on forceRefresh preserves cached payload and updates timestamp.
                clock = 60_000L
                server.enqueue(MockResponse().setResponseCode(304))
                val notModified = repo.catalog(forceRefresh = true)
                assertFalse(notModified.stale)
                assertNull(notModified.error)
                assertEquals(1, notModified.value.cards.size)
                assertEquals(60_000L, notModified.checkedAtMillis)

                // 200 OK on forceRefresh replaces both catalog and index with updated content and ETags.
                val updatedCatalog = """
                    {
                      "schema": 1,
                      "apps": [
                        {
                          "package": "org.example.library",
                          "title": "Example",
                          "developer": "Publisher",
                          "metadataPath": "apps/org.example.library/metadata.json",
                          "locales": { "en_US": { "title": "Example", "shortDescription": "English summary" } }
                        },
                        {
                          "package": "org.example.added",
                          "title": "Added App",
                          "developer": "Publisher",
                          "metadataPath": "apps/org.example.added/metadata.json",
                          "locales": { "en_US": { "title": "Added App", "shortDescription": "Newly added" } }
                        }
                      ]
                    }
                """.trimIndent()
                val updatedIndex = fixture("index").replace("\"name\": \"Example\"", "\"name\": \"Example v2\"")

                clock = 70_000L
                server.enqueue(MockResponse().setBody(updatedCatalog).setHeader("ETag", "c2"))
                val refreshedCatalog = repo.catalog(forceRefresh = true)
                assertFalse(refreshedCatalog.stale)
                assertEquals(2, refreshedCatalog.value.cards.size)
                assertEquals(70_000L, refreshedCatalog.checkedAtMillis)

                clock = 75_000L
                server.enqueue(MockResponse().setBody(updatedIndex).setHeader("ETag", "i2"))
                val refreshedIndex = repo.index(forceRefresh = true)
                assertFalse(refreshedIndex.stale)
                assertEquals("Example v2", refreshedIndex.value.applications["org.example.library"]?.name)
                assertEquals(75_000L, refreshedIndex.checkedAtMillis)
                assertEquals(75_000L, repo.lastCheckedAtMillis())

                // Next forceRefresh sends the new ETag "c2".
                clock = 80_000L
                server.enqueue(MockResponse().setResponseCode(304))
                repo.catalog(forceRefresh = true)

                server.takeRequest() // initial catalog
                server.takeRequest() // initial index
                assertEquals("c1", server.takeRequest().getHeader("If-None-Match"))
                assertEquals("c1", server.takeRequest().getHeader("If-None-Match"))
                assertEquals("i1", server.takeRequest().getHeader("If-None-Match"))
                assertEquals("c2", server.takeRequest().getHeader("If-None-Match"))
            } finally { dir.deleteRecursively() }
        }
    }
}
