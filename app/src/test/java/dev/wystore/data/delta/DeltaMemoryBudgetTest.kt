package dev.wystore.data.delta

import com.github.luben.zstd.Zstd
import dev.wystore.data.library.LibraryArtifact
import dev.wystore.data.library.LibraryDelta
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DeltaMemoryBudgetTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun deviceBudgetCapsWindowLogAndBaseApkOn32BitAndLowRamDevices() {
        val twoGib = 2L * 1024L * 1024L * 1024L
        val fourGib = 4L * 1024L * 1024L * 1024L
        val sixGib = 6L * 1024L * 1024L * 1024L

        // 32-bit process is always constrained even with plenty of RAM.
        assertEquals(
            DeltaPatchingPolicy.MAX_WINDOW_LOG_CONSTRAINED,
            DeltaPatchingPolicy.maxAllowedWindowLog(is64Bit = false, isLowRamDevice = false, totalMemBytes = sixGib)
        )
        assertEquals(
            DeltaPatchingPolicy.MAX_BASE_APK_BYTES_32BIT,
            DeltaPatchingPolicy.maxAllowedBaseApkBytes(is64Bit = false, isLowRamDevice = false, totalMemBytes = sixGib)
        )

        // 64-bit device with < 4 GiB or lowRam flag is constrained to windowLog 27.
        assertEquals(
            DeltaPatchingPolicy.MAX_WINDOW_LOG_CONSTRAINED,
            DeltaPatchingPolicy.maxAllowedWindowLog(is64Bit = true, isLowRamDevice = false, totalMemBytes = twoGib)
        )
        assertEquals(
            DeltaPatchingPolicy.MAX_WINDOW_LOG_CONSTRAINED,
            DeltaPatchingPolicy.maxAllowedWindowLog(is64Bit = true, isLowRamDevice = true, totalMemBytes = sixGib)
        )
        assertEquals(
            DeltaPatchingPolicy.MAX_BASE_APK_BYTES_LOW_RAM_64BIT,
            DeltaPatchingPolicy.maxAllowedBaseApkBytes(is64Bit = true, isLowRamDevice = false, totalMemBytes = twoGib)
        )

        // 64-bit device with >= 4 GiB RAM allows windowLog 30 and 512 MiB base APKs.
        assertEquals(
            DeltaPatchingPolicy.MAX_WINDOW_LOG_64BIT,
            DeltaPatchingPolicy.maxAllowedWindowLog(is64Bit = true, isLowRamDevice = false, totalMemBytes = fourGib)
        )
        assertEquals(
            DeltaPatchingPolicy.MAX_BASE_APK_BYTES_64BIT,
            DeltaPatchingPolicy.maxAllowedBaseApkBytes(is64Bit = true, isLowRamDevice = false, totalMemBytes = fourGib)
        )
    }

    @Test
    fun shouldUseMappedDictionaryNeverMapsOn32BitOrSmallApks() {
        assertFalse(DeltaPatchingPolicy.shouldUseMappedDictionary(allowMappedDictionary = false, normalizedBaseBytes = 32L * 1024L * 1024L))
        assertFalse(DeltaPatchingPolicy.shouldUseMappedDictionary(allowMappedDictionary = true, normalizedBaseBytes = 16L * 1024L * 1024L))
        assertTrue(DeltaPatchingPolicy.shouldUseMappedDictionary(allowMappedDictionary = true, normalizedBaseBytes = 16L * 1024L * 1024L + 1L))
    }

    @Test
    fun isPatchWithinMemoryBudgetChecksWindowLogBaseSizeAndFrameWindow() {
        val threeGib = 3L * 1024L * 1024L * 1024L
        val sixGib = 6L * 1024L * 1024L * 1024L

        assertTrue(
            DeltaPatchingPolicy.isPatchWithinMemoryBudget(
                windowLog = 27,
                baseApkBytes = 30L * 1024L * 1024L,
                is64Bit = false,
                isLowRamDevice = false,
                totalMemBytes = threeGib,
                frameWindowSizeBytes = 128L * 1024L * 1024L
            )
        )
        assertFalse(
            DeltaPatchingPolicy.isPatchWithinMemoryBudget(
                windowLog = 30,
                baseApkBytes = 30L * 1024L * 1024L,
                is64Bit = false,
                isLowRamDevice = false,
                totalMemBytes = threeGib
            )
        )
        assertFalse(
            DeltaPatchingPolicy.isPatchWithinMemoryBudget(
                windowLog = 27,
                baseApkBytes = 30L * 1024L * 1024L,
                is64Bit = false,
                isLowRamDevice = false,
                totalMemBytes = threeGib,
                frameWindowSizeBytes = 256L * 1024L * 1024L
            )
        )
        assertFalse(
            DeltaPatchingPolicy.isPatchWithinMemoryBudget(
                windowLog = 27,
                baseApkBytes = 60L * 1024L * 1024L,
                is64Bit = false,
                isLowRamDevice = false,
                totalMemBytes = sixGib
            )
        )
        assertTrue(
            DeltaPatchingPolicy.isPatchWithinMemoryBudget(
                windowLog = 30,
                baseApkBytes = 200L * 1024L * 1024L,
                is64Bit = true,
                isLowRamDevice = false,
                totalMemBytes = sixGib,
                frameWindowSizeBytes = 1024L * 1024L * 1024L
            )
        )
    }

    @Test
    fun selectLibraryDeltaRespectsMaxWindowLogAndMaxBaseApkBytes() {
        val apk = tempFolder.newFile("base.apk").apply { writeBytes(ByteArray(4096) { 1 }) }
        val delta30 = LibraryDelta(
            algorithm = "ZSTD",
            windowLog = 30,
            fromVersionCode = 1,
            fromNormSha256 = "aaaa",
            toArtifact = "bbbb",
            patch = LibraryArtifact("p.zst", "1111", 500L, "https://example.com/p.zst"),
            signatureBlock = LibraryArtifact("s.bin", "2222", 100L, "https://example.com/s.bin")
        )
        val delta27 = delta30.copy(windowLog = 27, patch = delta30.patch.copy(size = 800L))

        // On constrained device (maxWindowLog = 27), windowLog 30 is skipped in favor of 27.
        val picked = DeltaPatchingPolicy.selectLibraryDelta(
            deltas = listOf(delta30, delta27),
            targetArtifactSha256 = "bbbb",
            targetArtifactSize = 4096L,
            installedByNormSha256 = mapOf("aaaa" to apk),
            maxWindowLog = 27,
            maxBaseApkBytes = 8192L
        )
        assertEquals(delta27 to apk, picked)

        // When base APK exceeds budget, no delta is selected.
        val rejectedBySize = DeltaPatchingPolicy.selectLibraryDelta(
            deltas = listOf(delta27),
            targetArtifactSha256 = "bbbb",
            targetArtifactSize = 4096L,
            installedByNormSha256 = mapOf("aaaa" to apk),
            maxWindowLog = 27,
            maxBaseApkBytes = 2048L
        )
        assertNull(rejectedBySize)
    }

    @Test
    fun adaptiveWindowLog20To28AcceptsUpTo27OnConstrainedDevicesAndUpTo28On64Bit() {
        val apk = tempFolder.newFile("adaptive_base.apk").apply { writeBytes(ByteArray(4096) { 7 }) }
        val twoGib = 2L * 1024L * 1024L * 1024L
        val sixGib = 6L * 1024L * 1024L * 1024L
        val constrainedMaxLog = DeltaPatchingPolicy.maxAllowedWindowLog(
            is64Bit = false,
            isLowRamDevice = false,
            totalMemBytes = twoGib
        )
        val full64MaxLog = DeltaPatchingPolicy.maxAllowedWindowLog(
            is64Bit = true,
            isLowRamDevice = false,
            totalMemBytes = sixGib
        )
        assertEquals(27, constrainedMaxLog)
        assertEquals(30, full64MaxLog)

        fun deltaWithLog(windowLog: Int, patchSize: Long = 500L) = LibraryDelta(
            algorithm = "ZSTD",
            windowLog = windowLog,
            fromVersionCode = 1,
            fromNormSha256 = "aaaa",
            toArtifact = "bbbb",
            patch = LibraryArtifact("delta-p.zst", "1111", patchSize, "https://example.com/delta-p.zst"),
            signatureBlock = LibraryArtifact("sigblock-s.bin", "2222", 100L, "https://example.com/sigblock-s.bin")
        )

        // Adaptive window_log 20..27 are accepted on both constrained and 64-bit devices.
        for (windowLog in 20..27) {
            val delta = deltaWithLog(windowLog)
            assertTrue("windowLog=$windowLog should be usable on constrained", delta.isUsable(4096L, constrainedMaxLog))
            assertTrue("windowLog=$windowLog should be usable on 64-bit", delta.isUsable(4096L, full64MaxLog))
            assertEquals(
                delta to apk,
                DeltaPatchingPolicy.selectLibraryDelta(
                    deltas = listOf(delta),
                    targetArtifactSha256 = "bbbb",
                    targetArtifactSize = 4096L,
                    installedByNormSha256 = mapOf("aaaa" to apk),
                    maxWindowLog = constrainedMaxLog
                )
            )
            assertEquals(
                delta to apk,
                DeltaPatchingPolicy.selectLibraryDelta(
                    deltas = listOf(delta),
                    targetArtifactSha256 = "bbbb",
                    targetArtifactSize = 4096L,
                    installedByNormSha256 = mapOf("aaaa" to apk),
                    maxWindowLog = full64MaxLog
                )
            )
        }

        // window_log 28 is accepted on 64-bit >= 4 GiB devices and skipped on constrained devices.
        val delta28 = deltaWithLog(28, patchSize = 400L)
        assertFalse(delta28.isUsable(4096L, constrainedMaxLog))
        assertTrue(delta28.isUsable(4096L, full64MaxLog))
        assertNull(
            DeltaPatchingPolicy.selectLibraryDelta(
                deltas = listOf(delta28),
                targetArtifactSha256 = "bbbb",
                targetArtifactSize = 4096L,
                installedByNormSha256 = mapOf("aaaa" to apk),
                maxWindowLog = constrainedMaxLog
            )
        )
        assertEquals(
            delta28 to apk,
            DeltaPatchingPolicy.selectLibraryDelta(
                deltas = listOf(delta28),
                targetArtifactSha256 = "bbbb",
                targetArtifactSize = 4096L,
                installedByNormSha256 = mapOf("aaaa" to apk),
                maxWindowLog = full64MaxLog
            )
        )

        // Verify RuStoreDeltaPatcher applies adaptive windowLog = 22 on constrained devices
        // and windowLog = 28 on 64-bit devices cleanly.
        val v1Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v1".toByteArray(), "classes.dex" to ByteArray(4096) { (it and 0xFF).toByte() }))
        val v2Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v2".toByteArray(), "classes.dex" to ByteArray(4096) { ((it + 5) and 0xFF).toByte() }))
        val sigV1 = buildApkSigningBlock("sig-v1".toByteArray())
        val sigV2 = buildApkSigningBlock("sig-v2".toByteArray())
        val baseApk = tempFolder.newFile("adaptive_v1.apk").apply { writeBytes(injectSigningBlock(v1Zip, sigV1)) }
        val expectedV2 = injectSigningBlock(v2Zip, sigV2)
        val patchBytes = Zstd.compressUsingDict(v2Zip, v1Zip, 3)

        val outConstrained = File(tempFolder.root, "out_w22.apk")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = baseApk,
            patchFile = tempFolder.newFile("p22.zst").apply { writeBytes(patchBytes) },
            signatureBlockFile = tempFolder.newFile("s22.bin").apply { writeBytes(sigV2) },
            outputApkFile = outConstrained,
            workDir = tempFolder.newFolder("w22"),
            windowLog = 22,
            maxWindowLog = constrainedMaxLog,
            maxBaseApkBytes = DeltaPatchingPolicy.MAX_BASE_APK_BYTES_32BIT,
            allowMappedDictionary = false,
            targetSizeBytes = expectedV2.size.toLong()
        )
        assertArrayEquals(expectedV2, outConstrained.readBytes())

        val out64Bit = File(tempFolder.root, "out_w28.apk")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = baseApk,
            patchFile = tempFolder.newFile("p28.zst").apply { writeBytes(patchBytes) },
            signatureBlockFile = tempFolder.newFile("s28.bin").apply { writeBytes(sigV2) },
            outputApkFile = out64Bit,
            workDir = tempFolder.newFolder("w28"),
            windowLog = 28,
            maxWindowLog = full64MaxLog,
            maxBaseApkBytes = DeltaPatchingPolicy.MAX_BASE_APK_BYTES_64BIT,
            allowMappedDictionary = true,
            targetSizeBytes = expectedV2.size.toLong()
        )
        assertArrayEquals(expectedV2, out64Bit.readBytes())
    }

    @Test
    fun zstdFrameHeaderReadsWindowDescriptorSingleSegmentAndSkippableFrames() {
        // Non-single-segment frame: windowLog = 30 -> exponent = 20 (20 << 3 = 0xA0), mantissa = 0 -> 1 GiB
        val frame1GiB = byteArrayOf(
            0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(),
            0x00, // FHD: singleSegment=0, fcs=0, dict=0
            (20 shl 3).toByte() // Window_Descriptor: 2^(10+20) = 1 GiB
        )
        assertEquals(1L shl 30, ZstdFrameHeader.readWindowSize(ByteArrayInputStream(frame1GiB)))

        // Non-single-segment frame: exponent=17 (windowLog=27 => 128 MiB), mantissa=4 (+64 MiB => 192 MiB)
        val frame192MiB = byteArrayOf(
            0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(),
            0x00,
            ((17 shl 3) or 4).toByte()
        )
        assertEquals(192L * 1024L * 1024L, ZstdFrameHeader.readWindowSize(ByteArrayInputStream(frame192MiB)))

        // Single-segment frame with 2-byte FCS (fcsFlag=1 -> value + 256) and 1-byte dictId (dictIdFlag=1)
        val singleSeg2Byte = byteArrayOf(
            0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(),
            ((1 shl 6) or (1 shl 5) or 1).toByte(), // fcs=1, singleSegment=1, dictId=1
            0x7F, // 1-byte dictId
            0x00, 0x04 // uint16 LE = 1024 -> +256 = 1280
        )
        assertEquals(1280L, ZstdFrameHeader.readWindowSize(ByteArrayInputStream(singleSeg2Byte)))

        // Skippable frame (magic 0x184D2A50, size 3 bytes) preceding 1 GiB standard frame
        val withSkippable = byteArrayOf(
            0x50, 0x2A, 0x4D, 0x18, // skippable magic
            0x03, 0x00, 0x00, 0x00, // 3-byte payload
            0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()
        ) + frame1GiB
        assertEquals(1L shl 30, ZstdFrameHeader.readWindowSize(ByteArrayInputStream(withSkippable)))

        // Garbage bytes return null so normal decompression failure runs
        assertNull(ZstdFrameHeader.readWindowSize(ByteArrayInputStream("not-zstd".toByteArray())))
    }

    @Test
    fun applyPatchRejectsOversizedFrameWindowBeforeDecompressingAndSupportsUnmappedMode() {
        val v1Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v1".toByteArray(), "classes.dex" to ByteArray(8192) { (it and 0xFF).toByte() }))
        val v2Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v2".toByteArray(), "classes.dex" to ByteArray(8192) { ((it + 3) and 0xFF).toByte() }))
        val sigV1 = buildApkSigningBlock("sig-v1".toByteArray())
        val sigV2 = buildApkSigningBlock("sig-v2".toByteArray())
        val v1ApkBytes = injectSigningBlock(v1Zip, sigV1)
        val expectedV2ApkBytes = injectSigningBlock(v2Zip, sigV2)

        val baseFile = tempFolder.newFile("base.apk").apply { writeBytes(v1ApkBytes) }
        val sigFile1 = tempFolder.newFile("sig1.bin").apply { writeBytes(sigV2) }

        // Synthetic ZSTD header claiming 1 GiB window (windowLog=30) must be rejected under maxWindowLog=27
        val hugeWindowPatch = tempFolder.newFile("huge.zst").apply {
            writeBytes(
                byteArrayOf(
                    0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(),
                    0x00,
                    (20 shl 3).toByte()
                )
            )
        }
        val outRejected = File(tempFolder.root, "out_rejected.apk")
        val ex = runCatching {
            RuStoreDeltaPatcher.applyPatch(
                baseApkFile = baseFile,
                patchFile = hugeWindowPatch,
                signatureBlockFile = sigFile1,
                outputApkFile = outRejected,
                workDir = tempFolder.newFolder("w_reject"),
                windowLog = 27,
                maxWindowLog = 27
            )
        }.exceptionOrNull()
        assertTrue(ex is DeltaPatchException)
        assertEquals(DeltaPatchError.MEMORY_BUDGET_EXCEEDED, (ex as DeltaPatchException).error)
        assertFalse(outRejected.exists())

        // Valid patch applied with allowMappedDictionary = false (32-bit path) succeeds byte-for-byte
        val validPatch = tempFolder.newFile("valid.zst").apply {
            writeBytes(Zstd.compressUsingDict(v2Zip, v1Zip, 3))
        }
        val sigFile2 = tempFolder.newFile("sig2.bin").apply { writeBytes(sigV2) }
        val outUnmapped = File(tempFolder.root, "out_unmapped.apk")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = baseFile,
            patchFile = validPatch,
            signatureBlockFile = sigFile2,
            outputApkFile = outUnmapped,
            workDir = tempFolder.newFolder("w_unmapped"),
            windowLog = 27,
            maxWindowLog = 27,
            maxBaseApkBytes = DeltaPatchingPolicy.MAX_BASE_APK_BYTES_32BIT,
            allowMappedDictionary = false,
            targetSizeBytes = expectedV2ApkBytes.size.toLong()
        )
        assertArrayEquals(expectedV2ApkBytes, outUnmapped.readBytes())
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name).apply { time = 0L })
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildApkSigningBlock(payload: ByteArray): ByteArray {
        val blockSizeField = payload.size.toLong() + 8L + 16L
        val buf = ByteBuffer.allocate(8 + payload.size + 8 + 16).order(ByteOrder.LITTLE_ENDIAN)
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
        return ByteArrayOutputStream(zipBytes.size + sigBlock.size).apply {
            write(zipBytes, 0, cdOffset)
            write(sigBlock)
            write(tail)
        }.toByteArray()
    }
}
