package dev.wystore.data

import com.google.gson.JsonParser
import dev.wystore.data.delta.NormalizedApkInputStream
import dev.wystore.data.delta.RuStoreDeltaInfo
import dev.wystore.data.delta.RuStoreDownloadFileInfo
import dev.wystore.data.delta.RuStoreDownloadOption
import dev.wystore.data.delta.RuStoreSignatureBlockInfo
import dev.wystore.data.delta.XxHash64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RuStoreBackendEndpointsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var backend: RuStoreBackendClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        backend = RuStoreBackendClient(
            apiClient = RuStoreApiClient(OkHttpClient()),
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            userAgent = "WyStore/test",
            densityDpi = 440,
            sdkVersion = 34,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            supportedLocalesProvider = { listOf("ru-RU") },
            sessionsRefusedProvider = { false }
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun searchSuggestParsesSuggestionsAndFiltersUntrustedIcons() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "suggests": [
                      {
                        "text": "App One",
                        "textMarked": "<b>App</b> One",
                        "packageName": "ru.example.one",
                        "iconUrl": "https://static-m.rustore.ru/icon.png",
                        "versionId": 12345
                      },
                      {
                        "text": "Untrusted Icon App",
                        "packageName": "ru.example.two",
                        "iconUrl": "https://evil.example.com/icon.png"
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val result = backend.searchSuggest("app one")
        assertEquals(2, result.size)
        assertEquals("App One", result[0].text)
        assertEquals("ru.example.one", result[0].packageName)
        assertEquals("https://static-m.rustore.ru/icon.png", result[0].iconUrl)
        assertEquals(12345L, result[0].versionId)
        assertNull(result[1].iconUrl)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/search/suggest?query=app+one", req.path)
        assertNotNull(req.getHeader("ruStoreVerCode"))
    }

    @Test
    fun versionHistoryParsesPaginatedChangelogs() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "content": [
                      {
                        "versionName": "2.1.0",
                        "versionCode": 210,
                        "whatsNew": "Fixed crashes",
                        "appVerUpdatedAt": "2026-12-06 17:59:58.105"
                      },
                      {
                        "versionName": "2.0.0",
                        "versionCode": 200,
                        "whatsNew": "Major redesign",
                        "appVerUpdatedAt": "2026-11-01 10:00:00.000"
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val history = backend.versionHistory(appId = 462271L, page = 1, pageSize = 5)
        assertEquals(2, history.size)
        assertEquals("2.1.0", history[0].versionName)
        assertEquals("Fixed crashes", history[0].notes)
        assertEquals("2026-12-06 17:59:58.105", history[0].publishedAt)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/applicationData/allAppVersionWhatsNew/462271?pageNumber=1&pageSize=5", req.path)
    }

    @Test
    fun checkBatchUpdatesChunksAtFiftyPackagesPerRequest() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "content": [
                      {
                        "appId": 1001,
                        "packageName": "ru.example.pkg1",
                        "appName": "Pkg 1",
                        "shortDescription": "Desc",
                        "categories": ["tools"],
                        "versionCode": 50,
                        "signatures": ["abcd"],
                        "updatedAt": "2026-12-04 14:12:30.222"
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "content": [
                      {
                        "appId": 1055,
                        "packageName": "ru.example.pkg55",
                        "appName": "Pkg 55",
                        "versionCode": 99
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val installed = (1..55).associate { i -> "ru.example.pkg$i" to 10L }
        val updates = backend.checkBatchUpdates(installed)
        assertEquals(2, updates.size)
        assertEquals(50L, updates.first { it.packageName == "ru.example.pkg1" }.versionCode)
        assertEquals(99L, updates.first { it.packageName == "ru.example.pkg55" }.versionCode)

        assertEquals(2, server.requestCount)
        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("/applicationData/newApps", req1.path)
        assertEquals(50, JsonParser.parseString(req1.body.readUtf8()).asJsonObject.getAsJsonArray("content").size())
        assertEquals(5, JsonParser.parseString(req2.body.readUtf8()).asJsonObject.getAsJsonArray("content").size())
    }

    @Test
    fun batchStoreAppsParsesRawJsonArrayAndChunksAtFifty() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "id": 462271,
                    "versionId": 2065003288,
                    "name": "Example Bank",
                    "packageName": "ru.example.pkg1",
                    "description": "Banking app",
                    "iconUrl": "https://static-m.rustore.ru/apk/462271/icon.png",
                    "categories": ["finance"],
                    "signatures": ["fea43ebf"],
                    "versionCode": 2026062617,
                    "minSdkVersion": 26,
                    "rating": {"average": 4.82, "votes": 1000},
                    "screenshots": [
                      {"url": "https://static-m.rustore.ru/s1.png", "type": "SCREENSHOT"}
                    ],
                    "fileSize": 127648534
                  }
                ]
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

        val pkgs = (1..52).map { "ru.example.pkg$it" }
        val apps = backend.batchStoreApps(pkgs)
        assertEquals(1, apps.size)
        assertEquals(462271L, apps[0].appId)
        assertEquals("ru.example.pkg1", apps[0].packageName)
        assertEquals("Example Bank", apps[0].name)
        assertEquals("fea43ebf", apps[0].signatureHint)
        assertEquals(2026062617L, apps[0].versionCode)
        assertEquals(26, apps[0].minSdkVersion)
        assertEquals(listOf("https://static-m.rustore.ru/s1.png"), apps[0].screenshots)

        assertEquals(2, server.requestCount)
        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("/v2/showcase/store-app", req1.path)
        assertEquals(50, JsonParser.parseString(req1.body.readUtf8()).asJsonObject.getAsJsonArray("packageNames").size())
        assertEquals(2, JsonParser.parseString(req2.body.readUtf8()).asJsonObject.getAsJsonArray("packageNames").size())
    }

    @Test
    fun resolveDownloadPlanUsesV5WithDeltaInfoAndNormalizedBaseSplitHashes() = runTest {
        val baseZip = buildZipBytes(mapOf("AndroidManifest.xml" to "base-apk-manifest".toByteArray()))
        val splitZip = buildZipBytes(mapOf("lib/arm64-v8a/lib.so" to "split-apk-bytes".toByteArray()))
        val baseApk = tempFolder.newFile("base.apk").apply {
            writeBytes(injectSigningBlock(baseZip, buildApkSigningBlock("base-signing-block-payload".toByteArray())))
        }
        val splitApk = tempFolder.newFile("split_arm64.apk").apply {
            writeBytes(injectSigningBlock(splitZip, buildApkSigningBlock("split-signing-block-payload".toByteArray())))
        }

        val rawBaseHash = XxHash64.hash(baseApk)
        val normBaseHash = NormalizedApkInputStream(baseApk).use { XxHash64.hash(it) }
        val rawSplitHash = XxHash64.hash(splitApk)
        val normSplitHash = NormalizedApkInputStream(splitApk).use { XxHash64.hash(it) }
        assertNotEquals(rawBaseHash, normBaseHash)
        assertNotEquals(rawSplitHash, normSplitHash)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "appId": 462271,
                  "versionCode": 200,
                  "versionId": 999,
                  "downloads": [
                    {
                      "fileInfo": {
                        "url": "https://static-m.rustore.ru/full.apk",
                        "size": 50000000,
                        "hash": "aaaaaaaaaaaaaaaa"
                      },
                      "deltaInfo": {
                        "url": "https://static-m.rustore.ru/patch.zst",
                        "size": 3000000,
                        "hash": "bbbbbbbbbbbbbbbb",
                        "algorithm": "ZSTD",
                        "finalApkHash": "cccccccccccccccc",
                        "normApkHash": "dddddddddddddddd"
                      },
                      "signatureBlockInfo": {
                        "url": "https://static-m.rustore.ru/sig.bin",
                        "size": 4096,
                        "hash": "eeeeeeeeeeeeeeee"
                      }
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val plan = backend.resolveDownloadPlan(
            app = sampleStoreApp(),
            installedApkPaths = listOf(baseApk.absolutePath, splitApk.absolutePath),
            existingVersionCode = 190L,
            installedSignatureFingerprints = listOf("AA:BB:CC")
        )

        assertTrue(plan.fromV5)
        assertEquals(1, plan.downloads.size)
        assertTrue(plan.downloads[0].hasUsableZstdDelta())
        assertEquals("ZSTD", plan.downloads[0].deltaInfo?.algorithm)
        assertEquals("dddddddddddddddd", plan.downloads[0].deltaInfo?.normApkHash)
        assertEquals("cccccccccccccccc", plan.downloads[0].deltaInfo?.finalApkHash)
        assertEquals("eeeeeeeeeeeeeeee", plan.downloads[0].signatureBlockInfo?.hash)

        val req = server.takeRequest()
        assertEquals("/v5/showcase/apps/download-link", req.path)
        val body = JsonParser.parseString(req.body.readUtf8()).asJsonObject
        assertEquals(false, body.get("firstInstall").asBoolean)
        assertEquals(190L, body.get("existingVersionCode").asLong)
        assertEquals(normBaseHash, body.get("baseApkHash").asString)
        assertEquals(normSplitHash, body.getAsJsonArray("splitApkHashes")[0].asString)
        assertEquals("aabbcc", body.getAsJsonArray("signatureFingerprints")[0].asString)
        assertEquals("GMS", body.getAsJsonArray("mobileServices")[0].asString)
    }

    @Test
    fun resolveDownloadPlanFirstInstallAndReinstallOmitDeltaFields() = runTest {
        val baseApk = tempFolder.newFile("reinstall_base.apk").apply {
            writeBytes(buildZipBytes(mapOf("AndroidManifest.xml" to "manifest".toByteArray())))
        }
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "appId": 462271,
                  "versionCode": 200,
                  "downloads": [
                    {
                      "fileInfo": {
                        "url": "https://static-m.rustore.ru/full.apk",
                        "size": 10000000,
                        "hash": "aaaaaaaaaaaaaaaa"
                      }
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val plan = backend.resolveDownloadPlan(
            app = sampleStoreApp(),
            installedApkPaths = listOf(baseApk.absolutePath),
            existingVersionCode = null,
            installedSignatureFingerprints = listOf("AA:BB:CC")
        )

        assertTrue(plan.fromV5)
        val req = server.takeRequest()
        val body = JsonParser.parseString(req.body.readUtf8()).asJsonObject
        assertEquals(true, body.get("firstInstall").asBoolean)
        assertFalse(body.has("existingVersionCode"))
        assertFalse(body.has("baseApkHash"))
        assertFalse(body.has("splitApkHashes"))
        assertFalse(body.has("signatureFingerprints"))
    }

    @Test
    fun hasUsableZstdDeltaReturnsFalseWhenFinalApkHashIsNullOrBlank() {
        val fileInfo = RuStoreDownloadFileInfo("https://static-m.rustore.ru/full.apk", size = 50_000L, hash = "aaaa")
        val sig = RuStoreSignatureBlockInfo("https://static-m.rustore.ru/sig.bin", size = 1_000L, hash = "bbbb")
        val validDelta = RuStoreDeltaInfo(
            url = "https://static-m.rustore.ru/patch.zst",
            size = 5_000L,
            hash = "cccc",
            algorithm = "ZSTD",
            finalApkHash = "dddd",
            normApkHash = "eeee"
        )

        assertTrue(RuStoreDownloadOption(fileInfo, validDelta, sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(fileInfo, validDelta.copy(finalApkHash = null), sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(fileInfo, validDelta.copy(finalApkHash = ""), sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(fileInfo, validDelta.copy(finalApkHash = "   "), sig).hasUsableZstdDelta())
    }

    @Test
    fun resolveDownloadPlanUsesInjectedMobileServicesProvider() = runTest {
        val v5Response = """
            {
              "appId": 462271,
              "versionCode": 200,
              "downloads": [
                {
                  "fileInfo": {
                    "url": "https://static-m.rustore.ru/full.apk",
                    "size": 10000000,
                    "hash": "aaaaaaaaaaaaaaaa"
                  }
                }
              ]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(v5Response))
        server.enqueue(MockResponse().setResponseCode(200).setBody(v5Response))

        val hmsBackend = RuStoreBackendClient(
            apiClient = RuStoreApiClient(OkHttpClient()),
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            userAgent = "WyStore/test",
            mobileServicesProvider = { listOf("HMS") }
        )
        hmsBackend.resolveDownloadPlan(app = sampleStoreApp())
        val hmsBody = JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject
        val hmsServices = hmsBody.getAsJsonArray("mobileServices")
        assertEquals(1, hmsServices.size())
        assertEquals("HMS", hmsServices[0].asString)

        val emptyBackend = RuStoreBackendClient(
            apiClient = RuStoreApiClient(OkHttpClient()),
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            userAgent = "WyStore/test",
            mobileServicesProvider = { emptyList() }
        )
        emptyBackend.resolveDownloadPlan(app = sampleStoreApp())
        val emptyBody = JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject
        assertEquals(0, emptyBody.getAsJsonArray("mobileServices").size())
    }

    @Test
    fun resolveDownloadPlanFallsBackToV2WhenV5FailsAndReportsFailureReason() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("internal error"))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "code": "OK",
                  "body": {
                    "downloadUrls": [
                      {
                        "url": "https://static-m.rustore.ru/fallback.zip",
                        "size": 1234567,
                        "hash": "1234567890abcdef"
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        var recordedPkg: String? = null
        var recordedError: Throwable? = null
        val instrumentedBackend = RuStoreBackendClient(
            apiClient = RuStoreApiClient(OkHttpClient()),
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            userAgent = "WyStore/test",
            densityDpi = 440,
            sdkVersion = 34,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            supportedLocalesProvider = { listOf("ru-RU") },
            sessionsRefusedProvider = { false },
            onV5Fallback = { pkg, error ->
                recordedPkg = pkg
                recordedError = error
            }
        )

        val plan = instrumentedBackend.resolveDownloadPlan(app = sampleStoreApp())
        assertFalse(plan.fromV5)
        assertNotNull(plan.v5FallbackReason)
        assertTrue(plan.v5FallbackReason!!.contains("HTTP 500"))
        assertEquals("ru.example.app", recordedPkg)
        assertNotNull(recordedError)
        assertTrue(RuStoreBackendClient.formatV5FailureReason(recordedError!!).contains("HTTP 500"))
        assertEquals(1, plan.downloads.size)
        assertEquals("https://static-m.rustore.ru/fallback.zip", plan.downloads[0].fileInfo.url)
        assertNull(plan.downloads[0].deltaInfo)

        assertEquals(2, server.requestCount)
        assertEquals("/v5/showcase/apps/download-link", server.takeRequest().path)
        assertEquals("/applicationData/v2/download-link", server.takeRequest().path)
    }

    @Test
    fun sessionsRefusedRequestsWithoutSplitsOnlyInStandardMode() {
        assertTrue(
            RuStoreSource.shouldRequestWithoutSplitsForSessionRefusal(
                preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.STANDARD,
                rootSilentInstallEnabled = false,
                sessionsRefused = true
            )
        )
        assertFalse(
            RuStoreSource.shouldRequestWithoutSplitsForSessionRefusal(
                preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.STANDARD,
                rootSilentInstallEnabled = false,
                sessionsRefused = false
            )
        )
        assertFalse(
            RuStoreSource.shouldRequestWithoutSplitsForSessionRefusal(
                preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.SHIZUKU,
                rootSilentInstallEnabled = false,
                sessionsRefused = true
            )
        )
        assertFalse(
            RuStoreSource.shouldRequestWithoutSplitsForSessionRefusal(
                preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.ROOT,
                rootSilentInstallEnabled = false,
                sessionsRefused = true
            )
        )
        assertFalse(
            RuStoreSource.shouldRequestWithoutSplitsForSessionRefusal(
                preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.STANDARD,
                rootSilentInstallEnabled = true,
                sessionsRefused = true
            )
        )
    }

    @Test
    fun cancelledBackendRequestAbortsHungSocketImmediately() = runTest {
        val arrived = CountDownLatch(1)
        val release = CountDownLatch(1)
        MockWebServer().use { hungServer ->
            hungServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    arrived.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    return MockResponse().setResponseCode(200).setBody("""{"code":"OK","body":{"suggests":[]}}""")
                }
            }
            hungServer.start()
            try {
                val hungBackend = RuStoreBackendClient(
                    apiClient = RuStoreApiClient(OkHttpClient()),
                    apiBaseUrl = hungServer.url("").toString().trimEnd('/'),
                    userAgent = "WyStore/test"
                )
                val job = async(Dispatchers.IO) { hungBackend.searchSuggest("test") }
                assertTrue(arrived.await(5, TimeUnit.SECONDS))
                job.cancel()
                val thrown = runCatching { job.await() }.exceptionOrNull()
                assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
            } finally {
                release.countDown()
            }
        }
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, bytes) ->
                val entry = ZipEntry(name).apply { time = 0L }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildApkSigningBlock(payload: ByteArray): ByteArray {
        val blockSizeField = payload.size.toLong() + 8L + 16L
        val total = 8 + payload.size + 8 + 16
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(blockSizeField)
        buf.put(payload)
        buf.putLong(blockSizeField)
        buf.put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        return buf.array()
    }

    private fun injectSigningBlock(zipBytes: ByteArray, sigBlock: ByteArray): ByteArray {
        val tmp = tempFolder.newFile()
        tmp.writeBytes(zipBytes)
        val eocd = RandomAccessFile(tmp, "r").use { raf ->
            NormalizedApkInputStream.findEocd(raf, raf.length())!!
        }
        val cdOffset = eocd.centralDirOffset.toInt()
        val tail = zipBytes.copyOfRange(cdOffset, zipBytes.size)
        val newCdOffset = (cdOffset + sigBlock.size).toLong()
        val eocdCdFieldInTail = (eocd.eocdOffset - eocd.centralDirOffset).toInt() + 16
        for (i in 0 until 4) {
            tail[eocdCdFieldInTail + i] = ((newCdOffset ushr (i * 8)) and 0xFFL).toByte()
        }
        val out = ByteArrayOutputStream(zipBytes.size + sigBlock.size)
        out.write(zipBytes, 0, cdOffset)
        out.write(sigBlock)
        out.write(tail)
        return out.toByteArray()
    }

    private fun sampleStoreApp() = StoreApp(
        appId = 462271L,
        packageName = "ru.example.app",
        name = "Example",
        publisher = "Publisher",
        categories = emptyList(),
        shortDescription = "",
        fullDescription = "",
        iconUrl = null,
        screenshots = emptyList(),
        rating = null,
        ratingCount = null,
        downloadsText = null,
        versionName = "2.0.0",
        versionCode = 200L,
        updatedAt = null,
        sizeBytes = 50_000_000L,
        minAndroidVersion = "Android 9",
        minSdkVersion = 28,
        signatureHint = null,
        sourceVersionId = 999L
    )
}
