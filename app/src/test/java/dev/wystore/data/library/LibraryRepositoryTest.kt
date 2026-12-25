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
}
