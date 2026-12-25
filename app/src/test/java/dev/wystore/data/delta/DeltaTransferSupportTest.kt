package dev.wystore.data.delta

import dev.wystore.data.DownloadProgress
import dev.wystore.data.PartialDownloadIdentity
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.library.LibraryArtifact
import dev.wystore.data.library.LibraryDelta
import dev.wystore.data.library.LibraryFileIntegrity
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeltaTransferSupportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun ruStorePreMatchAndCumulativeProgressTrackSpeedEtaAndFallbackAcrossSplits() {
        val baseApk = tempFolder.newFile("base.apk").apply { writeBytes(ByteArray(2000) { 1 }) }
        val split1Apk = tempFolder.newFile("split1.apk").apply { writeBytes(ByteArray(500) { 2 }) }
        val split2Apk = tempFolder.newFile("split2.apk").apply { writeBytes(ByteArray(300) { 3 }) }

        val opt0 = ruStoreOption(
            fullSize = 30_000_000L,
            deltaSize = 14_000_000L,
            sigSize = 500_000L,
            normHash = "h0"
        )
        val opt1 = ruStoreOption(
            fullSize = 2_000_000L,
            deltaSize = 100_000L,
            sigSize = 12_000L,
            normHash = "h1"
        )
        // Tiny last split (like ru.oneme.app's 8 KB split) must still leave final cumulative totals intact.
        val opt2 = ruStoreOption(
            fullSize = 500_000L,
            deltaSize = 7_000L,
            sigSize = 1_000L,
            normHash = "h2"
        )

        val installed = mapOf("h0" to baseApk, "h1" to split1Apk, "h2" to split2Apk)
        val planned = DeltaTransferSupport.planRuStoreDownloads(
            options = listOf(opt0, opt1, opt2),
            baseApkFile = baseApk,
            installedByNormHash = installed,
            maxBaseApkBytes = 50_000L,
            matcher = { opt, _, _, map -> opt.deltaInfo?.normApkHash?.let(map::get) }
        )

        assertTrue(planned.hasAnyMatchedDelta)
        val expectedInitialTotal = (14_000_000L + 500_000L) + (100_000L + 12_000L) + (7_000L + 1_000L)
        assertEquals(expectedInitialTotal, planned.plannedTotalBytes)

        var nowNanos = 1_000_000_000L
        val tracker = CumulativeTransferProgress(planned.plannedTotalBytes) { nowNanos }

        // Split 0 downloads 7 MB in 1 second -> 7 MB/s, ETA > 0
        nowNanos += 1_000_000_000L
        val p0Mid = tracker.onDeltaStreamProgress(7_000_000L, artifactIndex = 1, artifactCount = 3)
        assertEquals(7_000_000L, p0Mid.downloadedBytes)
        assertEquals(expectedInitialTotal, p0Mid.totalBytes)
        assertEquals(7_000_000L, p0Mid.bytesPerSecond)
        assertNotNull(p0Mid.etaSeconds)
        assertTrue(p0Mid.etaSeconds!! > 0L)

        // Split 0 finishes (14.5 MB)
        nowNanos += 1_000_000_000L
        val p0End = tracker.onDeltaStreamProgress(14_500_000L, artifactIndex = 1, artifactCount = 3)
        assertEquals(14_500_000L, p0End.downloadedBytes)
        assertEquals(expectedInitialTotal, p0End.totalBytes)
        assertEquals(7_500_000L, p0End.bytesPerSecond)
        tracker.markItemCompleted(14_500_000L, artifactIndex = 1, artifactCount = 3, preserveSpeed = true)

        // Split 1 falls back from 112 KB delta to 2 MB full download -> plannedTotalBytes increases dynamically
        tracker.adjustForFallback(oldItemPlannedBytes = 112_000L, newItemPlannedBytes = 2_000_000L)
        val expectedAfterFallback = expectedInitialTotal - 112_000L + 2_000_000L
        assertEquals(expectedAfterFallback, tracker.plannedTotalBytes)

        val p1Fallback = tracker.onDownloaderProgress(
            DownloadProgress(
                downloadedBytes = 1_000_000L,
                totalBytes = 2_000_000L,
                artifactIndex = 1,
                artifactCount = 1,
                bytesPerSecond = 2_000_000L,
                etaSeconds = 1L
            ),
            artifactIndex = 2,
            artifactCount = 3
        )
        assertEquals(15_500_000L, p1Fallback.downloadedBytes)
        assertEquals(expectedAfterFallback, p1Fallback.totalBytes)
        assertEquals(2_000_000L, p1Fallback.bytesPerSecond)
        assertEquals(1L, p1Fallback.etaSeconds)
        tracker.markItemCompleted(2_000_000L, artifactIndex = 2, artifactCount = 3, preserveSpeed = true)

        // Tiny split 2 finishes -> cumulative total is preserved (never 8 KB / 8 KB -> 0 / 0 MB)
        nowNanos += 100_000_000L
        val p2End = tracker.onDeltaStreamProgress(8_000L, artifactIndex = 3, artifactCount = 3)
        val p2Final = tracker.markItemCompleted(8_000L, artifactIndex = 3, artifactCount = 3, preserveSpeed = true)
        assertEquals(expectedAfterFallback, p2End.downloadedBytes)
        assertEquals(expectedAfterFallback, p2Final.downloadedBytes)
        assertEquals(expectedAfterFallback, p2Final.totalBytes)
        assertEquals(0L, p2Final.etaSeconds)
    }

    @Test
    fun libraryPreSelectAndCumulativeProgressTrackPlannedDeltaBytesAndFallback() {
        val baseApk = tempFolder.newFile("lib_base.apk").apply { writeBytes(ByteArray(4096) { 9 }) }
        val art0 = LibraryArtifact("base.apk", "sha_target_0", 100_000_000L, "https://github.com/a/b/releases/download/t/base.apk")
        val art1 = LibraryArtifact("split.apk", "sha_target_1", 20_000_000L, "https://github.com/a/b/releases/download/t/split.apk")
        val delta0 = LibraryDelta(
            algorithm = "ZSTD",
            windowLog = 27,
            fromVersionCode = 1,
            fromNormSha256 = "norm_base_sha",
            toArtifact = "sha_target_0",
            patch = LibraryArtifact("p0.zst", "p0sha", 5_000_000L, "https://github.com/a/b/releases/download/t/p0.zst"),
            signatureBlock = LibraryArtifact("s0.bin", "s0sha", 4_096L, "https://github.com/a/b/releases/download/t/s0.bin")
        )

        val planned = DeltaTransferSupport.planLibraryDownloads(
            artifacts = listOf(art0, art1),
            deltas = listOf(delta0),
            installedByNormSha256 = mapOf("norm_base_sha" to baseApk),
            maxWindowLog = 27,
            maxBaseApkBytes = 50_000L
        )

        // art0 uses 5_004_096 delta bytes; art1 has no delta so uses full 20_000_000 bytes (NOT 120 MB)
        assertEquals(25_004_096L, planned.plannedTotalBytes)
        assertNotNull(planned.artifacts[0].matchedDelta)
        assertEquals(null, planned.artifacts[1].matchedDelta)

        val tracker = CumulativeTransferProgress(planned.plannedTotalBytes)
        val reused = tracker.markItemCompleted(delta0.totalDownloadBytes, artifactIndex = 1, artifactCount = 2)
        assertEquals(5_004_096L, reused.downloadedBytes)
        assertEquals(25_004_096L, reused.totalBytes)

        val secondMid = tracker.onDownloaderProgress(
            DownloadProgress(
                downloadedBytes = 10_000_000L,
                totalBytes = 20_000_000L,
                artifactIndex = 1,
                artifactCount = 1,
                bytesPerSecond = 5_000_000L,
                etaSeconds = 2L
            ),
            artifactIndex = 2,
            artifactCount = 2
        )
        assertEquals(15_004_096L, secondMid.downloadedBytes)
        assertEquals(25_004_096L, secondMid.totalBytes)
        assertEquals(5_000_000L, secondMid.bytesPerSecond)
        assertEquals(2L, secondMid.etaSeconds)
    }

    @Test
    fun reuseHelpersVerifyRuStoreXxh64AndLibrarySha256() {
        val ruStorePatched = tempFolder.newFile("delta_patched_0.apk").apply {
            writeBytes("patched-rustore-apk-content".toByteArray())
        }
        val expectedXxh64 = XxHash64.hash(ruStorePatched)
        assertTrue(DeltaTransferSupport.canReusePatchedRuStoreApk(ruStorePatched, expectedXxh64.uppercase()))
        assertFalse(DeltaTransferSupport.canReusePatchedRuStoreApk(ruStorePatched, "0000000000000000"))
        assertFalse(DeltaTransferSupport.canReusePatchedRuStoreApk(ruStorePatched, null))
        assertFalse(DeltaTransferSupport.canReusePatchedRuStoreApk(File(tempFolder.root, "missing.apk"), expectedXxh64))

        val libPatched = tempFolder.newFile("patched.apk").apply {
            writeBytes("patched-library-apk-content".toByteArray())
        }
        val expectedSha256 = LibraryFileIntegrity.sha256(libPatched)
        assertTrue(
            DeltaTransferSupport.canReusePatchedLibraryApk(
                patchedOut = libPatched,
                expectedSize = libPatched.length(),
                expectedSha256 = expectedSha256.uppercase()
            )
        )
        assertFalse(
            DeltaTransferSupport.canReusePatchedLibraryApk(
                patchedOut = libPatched,
                expectedSize = libPatched.length() + 1L,
                expectedSha256 = expectedSha256
            )
        )
        assertFalse(
            DeltaTransferSupport.canReusePatchedLibraryApk(
                patchedOut = libPatched,
                expectedSize = libPatched.length(),
                expectedSha256 = "0".repeat(64)
            )
        )
    }

    @Test
    fun downloadTrustedDeltaFileResumesWithHttp206PartialContent() = runTest {
        val fullPayload = ByteArray(1024) { ((it * 17 + 3) and 0xFF).toByte() }
        val splitPoint = 400
        val url = server.url("/patch.zst").toString()
        val dest = File(tempFolder.newFolder("resume206"), "patch.zst")
        val part = File(dest.parentFile, "${dest.name}.part").apply {
            writeBytes(fullPayload.copyOfRange(0, splitPoint))
        }
        val marker = File(dest.parentFile, "${dest.name}.id").apply {
            writeText(PartialDownloadIdentity.marker(url, fullPayload.size.toLong()))
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .addHeader("Content-Range", "bytes $splitPoint-${fullPayload.size - 1}/${fullPayload.size}")
                .setBody(okio.Buffer().write(fullPayload, splitPoint, fullPayload.size - splitPoint))
        )

        var baselineSeen = -1L
        val reported = mutableListOf<Long>()
        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            onBaseline = { baselineSeen = it },
            onProgress = { reported += it },
            urlValidator = { true }
        )

        val request = server.takeRequest()
        assertEquals("bytes=$splitPoint-", request.getHeader("Range"))
        assertEquals(splitPoint.toLong(), baselineSeen)
        assertArrayEquals(fullPayload, dest.readBytes())
        assertFalse(part.exists())
        assertTrue(marker.exists())
        assertEquals(fullPayload.size.toLong(), reported.last())

        // Second call with already-fetched destination + matching marker makes zero HTTP requests.
        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            urlValidator = { true }
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun downloadTrustedDeltaFileReplacesPartialWhenServerIgnoresRangeWith200Ok() = runTest {
        val fullPayload = ByteArray(512) { ((it * 29 + 5) and 0xFF).toByte() }
        val url = server.url("/patch_200.zst").toString()
        val dest = File(tempFolder.newFolder("resume200"), "patch.zst")
        File(dest.parentFile, "${dest.name}.part").apply {
            writeBytes(ByteArray(200) { 0x7F })
        }
        File(dest.parentFile, "${dest.name}.id").apply {
            writeText(PartialDownloadIdentity.marker(url, fullPayload.size.toLong()))
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(fullPayload))
        )

        var baselineSeen = -1L
        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            onBaseline = { baselineSeen = it },
            urlValidator = { true }
        )

        val request = server.takeRequest()
        assertEquals("bytes=200-", request.getHeader("Range"))
        assertEquals(0L, baselineSeen)
        assertArrayEquals(fullPayload, dest.readBytes())
    }

    @Test
    fun downloadTrustedDeltaFileDiscardsForeignPartialAndRejectsUntrustedHost() = runTest {
        val fullPayload = ByteArray(256) { it.toByte() }
        val url = server.url("/patch_foreign.zst").toString()
        val dest = File(tempFolder.newFolder("foreign"), "patch.zst")
        File(dest.parentFile, "${dest.name}.part").apply { writeBytes(ByteArray(100) { 0x55 }) }
        File(dest.parentFile, "${dest.name}.id").apply { writeText("foreign-marker") }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(fullPayload))
        )

        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            urlValidator = { true }
        )
        val req = server.takeRequest()
        assertEquals(null, req.getHeader("Range"))
        assertArrayEquals(fullPayload, dest.readBytes())

        // Default validator enforces RuStore trusted media hosts.
        val err = runCatching {
            DeltaTransferSupport.downloadTrustedDeltaFile(
                client = OkHttpClient(),
                url = "https://evil.example.com/patch.zst",
                expectedSize = 100L,
                destination = File(tempFolder.root, "untrusted.zst")
            )
        }.exceptionOrNull()
        assertTrue(err is SourceFormatException)
        assertEquals(SourceError.UNTRUSTED_HOST, (err as SourceFormatException).error)
    }

    @Test
    fun contentRangeValidationAndMismatched206FallbackToCleanByteZeroRetry() = runTest {
        assertTrue(DeltaTransferSupport.isValidPartialContentRange("bytes 400-1023/1024", 400L, 1024L))
        assertTrue(DeltaTransferSupport.isValidPartialContentRange("bytes 400-1023/*", 400L, 1024L))
        assertFalse(DeltaTransferSupport.isValidPartialContentRange("bytes 0-623/1024", 400L, 1024L))
        assertFalse(DeltaTransferSupport.isValidPartialContentRange("bytes 400-1023/2048", 400L, 1024L))
        assertFalse(DeltaTransferSupport.isValidPartialContentRange("bytes 400-999/1024", 400L, 1024L))
        assertFalse(DeltaTransferSupport.isValidPartialContentRange(null, 400L, 1024L))
        assertFalse(DeltaTransferSupport.isValidPartialContentRange("", 400L, 1024L))

        val fullPayload = ByteArray(1024) { ((it * 31 + 7) and 0xFF).toByte() }
        val splitPoint = 400
        val url = server.url("/patch_bad_range.zst").toString()
        val dest = File(tempFolder.newFolder("bad_content_range"), "patch.zst")
        File(dest.parentFile, "${dest.name}.part").apply {
            writeBytes(fullPayload.copyOfRange(0, splitPoint))
        }
        File(dest.parentFile, "${dest.name}.id").apply {
            writeText(PartialDownloadIdentity.marker(url, fullPayload.size.toLong()))
        }

        // First response: 206 with equal body length but wrong Content-Range start (0 instead of 400).
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-${fullPayload.size - splitPoint - 1}/${fullPayload.size}")
                .setBody(okio.Buffer().write(fullPayload, 0, fullPayload.size - splitPoint))
        )
        // Second response: clean retry from byte 0 succeeds.
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(fullPayload))
        )

        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            urlValidator = { true }
        )

        assertEquals(2, server.requestCount)
        assertEquals("bytes=$splitPoint-", server.takeRequest().getHeader("Range"))
        assertEquals(null, server.takeRequest().getHeader("Range"))
        assertArrayEquals(fullPayload, dest.readBytes())
    }

    @Test
    fun http416DeletesPartialAndMarkerAndRetriesOnceFromByteZero() = runTest {
        val fullPayload = ByteArray(512) { ((it * 13 + 1) and 0xFF).toByte() }
        val url = server.url("/patch_416_ok.zst").toString()
        val dest = File(tempFolder.newFolder("http416_ok"), "patch.zst")
        val part = File(dest.parentFile, "${dest.name}.part").apply {
            writeBytes(ByteArray(200) { 0x42 })
        }
        val marker = File(dest.parentFile, "${dest.name}.id").apply {
            writeText(PartialDownloadIdentity.marker(url, fullPayload.size.toLong()))
        }

        server.enqueue(MockResponse().setResponseCode(416))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(fullPayload))
        )

        DeltaTransferSupport.downloadTrustedDeltaFile(
            client = OkHttpClient(),
            url = url,
            expectedSize = fullPayload.size.toLong(),
            destination = dest,
            urlValidator = { true }
        )

        assertEquals(2, server.requestCount)
        assertEquals("bytes=200-", server.takeRequest().getHeader("Range"))
        assertEquals(null, server.takeRequest().getHeader("Range"))
        assertArrayEquals(fullPayload, dest.readBytes())
        assertFalse(part.exists())
        assertTrue(marker.exists())

        // If the byte-0 retry also fails with 416, fail with DOWNLOAD_FAILED without looping.
        val failUrl = server.url("/patch_416_fail.zst").toString()
        val failDest = File(tempFolder.newFolder("http416_fail"), "patch.zst")
        val failPart = File(failDest.parentFile, "${failDest.name}.part").apply {
            writeBytes(ByteArray(128) { 0x11 })
        }
        val failMarker = File(failDest.parentFile, "${failDest.name}.id").apply {
            writeText(PartialDownloadIdentity.marker(failUrl, fullPayload.size.toLong()))
        }
        server.enqueue(MockResponse().setResponseCode(416))
        server.enqueue(MockResponse().setResponseCode(416))

        val error = runCatching {
            DeltaTransferSupport.downloadTrustedDeltaFile(
                client = OkHttpClient(),
                url = failUrl,
                expectedSize = fullPayload.size.toLong(),
                destination = failDest,
                urlValidator = { true }
            )
        }.exceptionOrNull()

        assertTrue(error is SourceFormatException)
        assertEquals(SourceError.DOWNLOAD_FAILED, (error as SourceFormatException).error)
        assertEquals(4, server.requestCount)
        assertEquals("bytes=128-", server.takeRequest().getHeader("Range"))
        assertEquals(null, server.takeRequest().getHeader("Range"))
        assertFalse(failPart.exists())
        assertFalse(failMarker.exists())
        assertFalse(failDest.exists())
    }

    @Test
    fun onDownloaderProgressDoesNotFlashZeroEtaWhenEarlierSplitIsCached() {
        val tracker = CumulativeTransferProgress(initialTotalBytes = 30_000_000L)

        // SecureArtifactDownloader emits bytesPerSecond=0, etaSeconds=0 for a cached split 1/2
        // while 20 MB of split 2 remain. Cumulative ETA must be null, NOT 0s.
        val cachedEarly = tracker.onDownloaderProgress(
            itemProgress = DownloadProgress(
                downloadedBytes = 10_000_000L,
                totalBytes = 10_000_000L,
                artifactIndex = 1,
                artifactCount = 1,
                bytesPerSecond = 0L,
                etaSeconds = 0L
            ),
            artifactIndex = 1,
            artifactCount = 2
        )
        assertEquals(10_000_000L, cachedEarly.downloadedBytes)
        assertEquals(30_000_000L, cachedEarly.totalBytes)
        assertEquals(null, cachedEarly.etaSeconds)

        tracker.markItemCompleted(10_000_000L, artifactIndex = 1, artifactCount = 2)

        // When the final split completes (downloaded == total), ETA becomes 0L.
        val cachedFinal = tracker.onDownloaderProgress(
            itemProgress = DownloadProgress(
                downloadedBytes = 20_000_000L,
                totalBytes = 20_000_000L,
                artifactIndex = 1,
                artifactCount = 1,
                bytesPerSecond = 0L,
                etaSeconds = 0L
            ),
            artifactIndex = 2,
            artifactCount = 2
        )
        assertEquals(30_000_000L, cachedFinal.downloadedBytes)
        assertEquals(30_000_000L, cachedFinal.totalBytes)
        assertEquals(0L, cachedFinal.etaSeconds)
    }

    @Test
    fun estimatedTargetSizeUsesMaxOfDeclaredAndSourceApkForDiskSpaceCheck() {
        val compressedZipSize = 77_700_000L
        val uncompressedInstalledSize = 181_800_000L
        val estimated = DeltaPatchingPolicy.estimatedTargetSizeBytes(
            declaredTargetBytes = compressedZipSize,
            sourceApkBytes = uncompressedInstalledSize
        )
        assertEquals(uncompressedInstalledSize, estimated)
        assertEquals(
            200_000_000L,
            DeltaPatchingPolicy.estimatedTargetSizeBytes(200_000_000L, 120_000_000L)
        )
        assertEquals(
            DeltaTransferSupport.formatDeltaAppliedDetail(3, 4, 14_100_000L),
            "splits=3/4, saved=14100000"
        )

        // Verify RuStoreDeltaPatcher rejects low disk space based on the larger source APK size.
        val base = tempFolder.newFile("big_source.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val patch = tempFolder.newFile("p.zst").apply { writeBytes(byteArrayOf(4, 5)) }
        val sig = tempFolder.newFile("s.bin").apply { writeBytes(byteArrayOf(6, 7)) }
        val out = File(tempFolder.root, "space_out.apk")

        val availableEnoughForCompressedOnly = RuStoreDeltaPatcher.requiredWorkSpaceBytes(compressedZipSize) + 1_000_000L
        val ex = runCatching {
            RuStoreDeltaPatcher.applyPatch(
                baseApkFile = base,
                patchFile = patch,
                signatureBlockFile = sig,
                outputApkFile = out,
                targetSizeBytes = estimated,
                availableSpaceBytes = availableEnoughForCompressedOnly
            )
        }.exceptionOrNull()
        assertTrue(ex is DeltaPatchException)
        assertEquals(DeltaPatchError.INSUFFICIENT_SPACE, (ex as DeltaPatchException).error)
    }

    private fun ruStoreOption(
        fullSize: Long,
        deltaSize: Long,
        sigSize: Long,
        normHash: String
    ) = RuStoreDownloadOption(
        fileInfo = RuStoreDownloadFileInfo("https://static-m.rustore.ru/$normHash.apk", fullSize, "fhash"),
        deltaInfo = RuStoreDeltaInfo(
            url = "https://static-m.rustore.ru/$normHash.zst",
            size = deltaSize,
            hash = "dhash",
            algorithm = "ZSTD",
            finalApkHash = "final_$normHash",
            normApkHash = normHash
        ),
        signatureBlockInfo = RuStoreSignatureBlockInfo(
            url = "https://static-m.rustore.ru/$normHash.sig",
            size = sigSize,
            hash = "shash"
        )
    )
}
