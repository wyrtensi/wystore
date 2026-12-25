package dev.wystore.data.delta

import com.github.luben.zstd.Zstd
import dev.wystore.background.UpdateDownloadWorker
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class RuStoreDeltaPatcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizedApkStreamStripsSigningBlockAndRewritesEocdOffset() {
        val rawZip = buildZipBytes(
            mapOf(
                "AndroidManifest.xml" to ByteArray(256) { (it and 0xFF).toByte() },
                "classes.dex" to ByteArray(4096) { ((it * 13) and 0xFF).toByte() }
            )
        )
        val sigBlock = buildApkSigningBlock("v1-signature-payload-bytes".toByteArray())
        val signedApkBytes = injectSigningBlock(rawZip, sigBlock)

        val signedApkFile = tempFolder.newFile("base_v1.apk").apply { writeBytes(signedApkBytes) }

        // Read in small irregular chunks to exercise EOCD 4-byte field boundary crossing
        val normalizedChunked = ByteArrayOutputStream()
        NormalizedApkInputStream(signedApkFile).use { stream ->
            assertTrue(stream.hasSigningBlock)
            assertEquals(rawZip.size.toLong(), stream.normalizedLength)
            val buf = ByteArray(7)
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                normalizedChunked.write(buf, 0, n)
            }
        }
        assertArrayEquals(rawZip, normalizedChunked.toByteArray())

        // Also verify single-byte read() produces identical output
        val normalizedSingleByte = ByteArrayOutputStream()
        NormalizedApkInputStream(signedApkFile).use { stream ->
            while (true) {
                val b = stream.read()
                if (b < 0) break
                normalizedSingleByte.write(b)
            }
        }
        assertArrayEquals(rawZip, normalizedSingleByte.toByteArray())

        // Verify normalized output is a valid ZIP archive
        val normalizedFile = tempFolder.newFile("normalized.apk").apply { writeBytes(rawZip) }
        ZipFile(normalizedFile).use { zip ->
            assertEquals(256L, zip.getEntry("AndroidManifest.xml").size)
            assertEquals(4096L, zip.getEntry("classes.dex").size)
        }
    }

    @Test
    fun normalizedApkStreamPassesThroughUnsignedApkUnchanged() {
        val unsignedZip = buildZipBytes(mapOf("AndroidManifest.xml" to "manifest".toByteArray()))
        val file = tempFolder.newFile("unsigned.apk").apply { writeBytes(unsignedZip) }
        NormalizedApkInputStream(file).use { stream ->
            assertFalse(stream.hasSigningBlock)
            assertArrayEquals(unsignedZip, stream.readBytes())
        }
    }

    @Test
    fun findSigningBlockRejectsMismatchedLeadingAndTrailingSizeFields() {
        val rawZip = buildZipBytes(mapOf("AndroidManifest.xml" to "manifest".toByteArray()))
        val sigBlock = buildApkSigningBlock("v2-signature-payload-bytes".toByteArray())
        // Corrupt the leading 8-byte size_of_block so it disagrees with the trailing size_of_block.
        val corruptedSigBlock = sigBlock.copyOf().apply {
            this[0] = (this[0].toInt() xor 0x01).toByte()
        }
        val corruptedApkBytes = injectSigningBlock(rawZip, corruptedSigBlock)
        val apkFile = tempFolder.newFile("corrupted_sig_header.apk").apply { writeBytes(corruptedApkBytes) }

        RandomAccessFile(apkFile, "r").use { raf ->
            val eocd = NormalizedApkInputStream.findEocd(raf, raf.length())!!
            assertNull(NormalizedApkInputStream.findSigningBlock(raf, eocd.centralDirOffset))
        }
        NormalizedApkInputStream(apkFile).use { stream ->
            assertFalse(stream.hasSigningBlock)
            assertArrayEquals(corruptedApkBytes, stream.readBytes())
        }
    }

    @Test
    fun appliesZstdDeltaPatchAndReattachesNewSignatureBlockByteForByte() {
        val sharedPayload = ByteArray(32_768) { ((it * 31 + 7) and 0xFF).toByte() }
        val v1Zip = buildZipBytes(
            mapOf(
                "AndroidManifest.xml" to "manifest-v1".toByteArray(),
                "classes.dex" to sharedPayload,
                "res/layout.xml" to "layout-v1".toByteArray()
            )
        )
        val mutatedPayload = sharedPayload.copyOf().apply {
            for (i in 1000 until 1200) this[i] = (this[i].toInt() xor 0x5A).toByte()
        }
        val v2Zip = buildZipBytes(
            mapOf(
                "AndroidManifest.xml" to "manifest-v2-newer".toByteArray(),
                "classes.dex" to mutatedPayload,
                "res/layout.xml" to "layout-v2-updated".toByteArray()
            )
        )

        val sigBlockV1 = buildApkSigningBlock("old-v2-signature-block-content-111".toByteArray())
        val sigBlockV2 = buildApkSigningBlock("new-v2-signature-block-content-2222222222".toByteArray())

        val v1ApkBytes = injectSigningBlock(v1Zip, sigBlockV1)
        val expectedV2ApkBytes = injectSigningBlock(v2Zip, sigBlockV2)

        val v1ApkFile = tempFolder.newFile("installed_v1.apk").apply { writeBytes(v1ApkBytes) }
        // Real ZSTD dictionary compression: dictionary = normalized v1, source = normalized v2
        val patchBytes = Zstd.compressUsingDict(v2Zip, v1Zip, 3)
        val patchFile = tempFolder.newFile("update.patch.zst").apply { writeBytes(patchBytes) }
        val sigBlockFile = tempFolder.newFile("v2.sig").apply { writeBytes(sigBlockV2) }
        val workDir = tempFolder.newFolder("patch_work")
        val outputFile = File(tempFolder.root, "patched_v2.apk")

        val expectedPatchHash = XxHash64.hash(patchBytes)
        val expectedSigHash = XxHash64.hash(sigBlockV2)
        val expectedSourceNormHash = XxHash64.hash(v1Zip)
        val targetNormHash = XxHash64.hash(v2Zip)
        assertNotEquals(expectedSourceNormHash, targetNormHash)
        val expectedFinalHash = XxHash64.hash(expectedV2ApkBytes)

        val result = RuStoreDeltaPatcher.applyPatch(
            baseApkFile = v1ApkFile,
            patchFile = patchFile,
            signatureBlockFile = sigBlockFile,
            outputApkFile = outputFile,
            workDir = workDir,
            expectedPatchHash = expectedPatchHash,
            expectedSignatureBlockHash = expectedSigHash,
            expectedSourceNormApkHash = expectedSourceNormHash,
            expectedFinalApkHash = expectedFinalHash,
            targetSizeBytes = expectedV2ApkBytes.size.toLong()
        )

        assertEquals(outputFile, result)
        assertTrue(outputFile.isFile)
        assertArrayEquals(expectedV2ApkBytes, outputFile.readBytes())
        assertEquals(expectedFinalHash, XxHash64.hash(outputFile))
        // Patch and signature block files are cleaned up in finally
        assertFalse(patchFile.exists())
        assertFalse(sigBlockFile.exists())
        // Reconstructed APK is a valid ZIP archive
        ZipFile(outputFile).use { zip ->
            assertEquals("manifest-v2-newer", zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes().decodeToString())
        }
    }

    @Test
    fun failsFastOnInsufficientDiskSpace() {
        val base = tempFolder.newFile("base.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val patch = tempFolder.newFile("patch.zst").apply { writeBytes(byteArrayOf(4, 5)) }
        val sig = tempFolder.newFile("sig.bin").apply { writeBytes(byteArrayOf(6, 7)) }
        val out = File(tempFolder.root, "out.apk")

        val ex = runCatching {
            RuStoreDeltaPatcher.applyPatch(
                baseApkFile = base,
                patchFile = patch,
                signatureBlockFile = sig,
                outputApkFile = out,
                targetSizeBytes = 100L * 1024L * 1024L,
                availableSpaceBytes = 10L * 1024L * 1024L
            )
        }.exceptionOrNull()

        assertTrue(ex is DeltaPatchException)
        assertEquals(DeltaPatchError.INSUFFICIENT_SPACE, (ex as DeltaPatchException).error)
        assertFalse(out.exists())
    }

    @Test
    fun failsOnCorruptPatchAndHashMismatchesAndMissingSigMagic() {
        val v1Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v1".toByteArray(), "a.bin" to ByteArray(2048) { 1 }))
        val v2Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v2".toByteArray(), "a.bin" to ByteArray(2048) { 2 }))
        val sigV1 = buildApkSigningBlock("sig1".toByteArray())
        val sigV2 = buildApkSigningBlock("sig2".toByteArray())
        val v1Apk = tempFolder.newFile("base_err.apk").apply { writeBytes(injectSigningBlock(v1Zip, sigV1)) }
        val validPatch = Zstd.compressUsingDict(v2Zip, v1Zip, 3)

        // 1. Corrupt ZSTD stream
        val corruptPatch = tempFolder.newFile("corrupt.zst").apply { writeBytes("not-a-zstd-frame".toByteArray()) }
        val sig1 = tempFolder.newFile("sig_a.bin").apply { writeBytes(sigV2) }
        val out1 = File(tempFolder.root, "out_corrupt.apk")
        val err1 = runCatching {
            RuStoreDeltaPatcher.applyPatch(v1Apk, corruptPatch, sig1, out1, tempFolder.newFolder("w1"))
        }.exceptionOrNull() as DeltaPatchException
        assertEquals(DeltaPatchError.DECOMPRESSION_FAILED, err1.error)
        assertFalse(out1.exists())

        // 2. Source normalized APK hash mismatch fails BEFORE decompression (even with a corrupt patch)
        val corruptPatch2 = tempFolder.newFile("p2_corrupt.zst").apply { writeBytes("not-a-zstd-frame".toByteArray()) }
        val sig2 = tempFolder.newFile("sig_b.bin").apply { writeBytes(sigV2) }
        val out2 = File(tempFolder.root, "out_norm.apk")
        val err2 = runCatching {
            RuStoreDeltaPatcher.applyPatch(
                baseApkFile = v1Apk,
                patchFile = corruptPatch2,
                signatureBlockFile = sig2,
                outputApkFile = out2,
                workDir = tempFolder.newFolder("w2"),
                expectedSourceNormApkHash = XxHash64.hash(v2Zip)
            )
        }.exceptionOrNull() as DeltaPatchException
        assertEquals(DeltaPatchError.SOURCE_NORM_HASH_MISMATCH, err2.error)
        assertFalse(out2.exists())

        // 3. Final APK hash mismatch
        val patch3 = tempFolder.newFile("p3.zst").apply { writeBytes(validPatch) }
        val sig3 = tempFolder.newFile("sig_c.bin").apply { writeBytes(sigV2) }
        val out3 = File(tempFolder.root, "out_final.apk")
        val err3 = runCatching {
            RuStoreDeltaPatcher.applyPatch(
                baseApkFile = v1Apk,
                patchFile = patch3,
                signatureBlockFile = sig3,
                outputApkFile = out3,
                workDir = tempFolder.newFolder("w3"),
                expectedFinalApkHash = "ffffffffffffffff"
            )
        }.exceptionOrNull() as DeltaPatchException
        assertEquals(DeltaPatchError.FINAL_HASH_MISMATCH, err3.error)
        assertFalse(out3.exists())

        // 4. Missing APK Sig Block 42 magic in signature block
        val patch4 = tempFolder.newFile("p4.zst").apply { writeBytes(validPatch) }
        val badSig = tempFolder.newFile("sig_bad.bin").apply { writeBytes("invalid-signature-block-without-magic".toByteArray()) }
        val out4 = File(tempFolder.root, "out_badsig.apk")
        val err4 = runCatching {
            RuStoreDeltaPatcher.applyPatch(v1Apk, patch4, badSig, out4, tempFolder.newFolder("w4"))
        }.exceptionOrNull() as DeltaPatchException
        assertEquals(DeltaPatchError.SIGNATURE_REATTACH_FAILED, err4.error)
        assertFalse(out4.exists())
    }

    @Test
    fun downloadOptionUsableZstdDeltaGuardChecksAlgorithmSigAndSavings() {
        val full = RuStoreDownloadFileInfo("https://static-m.rustore.ru/a.apk", size = 10_000L, hash = "abcd")
        val zstd = RuStoreDeltaInfo("https://static-m.rustore.ru/a.zst", size = 2_000L, hash = "1111", algorithm = "ZSTD", finalApkHash = "2222", normApkHash = "3333")
        val sig = RuStoreSignatureBlockInfo("https://static-m.rustore.ru/a.sig", size = 500L, hash = "4444")

        assertTrue(RuStoreDownloadOption(full, zstd, sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(full, zstd, null).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(full, zstd.copy(algorithm = "BSDIFF"), sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(full, zstd.copy(size = 9_600L), sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(full, zstd.copy(finalApkHash = null), sig).hasUsableZstdDelta())
        assertFalse(RuStoreDownloadOption(full, zstd.copy(finalApkHash = "   "), sig).hasUsableZstdDelta())
    }

    @Test
    fun splitMatchingByNormApkHashHandlesShuffledInstalledSplitsAndMissingHashes() {
        val baseZip = buildZipBytes(mapOf("AndroidManifest.xml" to "base".toByteArray()))
        val arm64Zip = buildZipBytes(mapOf("lib/arm64-v8a/liba.so" to "arm64".toByteArray()))
        val ruZip = buildZipBytes(mapOf("res/values-ru.arsc" to "ru".toByteArray()))

        val baseFile = tempFolder.newFile("base.apk").apply {
            writeBytes(injectSigningBlock(baseZip, buildApkSigningBlock("sig-base".toByteArray())))
        }
        val arm64File = tempFolder.newFile("split_config.arm64_v8a.apk").apply {
            writeBytes(injectSigningBlock(arm64Zip, buildApkSigningBlock("sig-arm64".toByteArray())))
        }
        val ruFile = tempFolder.newFile("split_config.ru.apk").apply {
            writeBytes(injectSigningBlock(ruZip, buildApkSigningBlock("sig-ru".toByteArray())))
        }

        val baseHash = NormalizedApkInputStream(baseFile).use { XxHash64.hash(it) }
        val arm64Hash = NormalizedApkInputStream(arm64File).use { XxHash64.hash(it) }
        val ruHash = NormalizedApkInputStream(ruFile).use { XxHash64.hash(it) }

        // Installed files populated in reversed/shuffled order relative to downloads[].
        val installedByNormHash = linkedMapOf(
            ruHash to ruFile,
            arm64Hash to arm64File,
            baseHash to baseFile
        )

        val full = RuStoreDownloadFileInfo("https://static-m.rustore.ru/a.apk", size = 10_000L, hash = "abcd")
        val sig = RuStoreSignatureBlockInfo("https://static-m.rustore.ru/a.sig", size = 500L, hash = "4444")
        fun optionWithNormHash(normHash: String?) = RuStoreDownloadOption(
            fileInfo = full,
            deltaInfo = RuStoreDeltaInfo(
                url = "https://static-m.rustore.ru/a.zst",
                size = 2_000L,
                hash = "1111",
                algorithm = "ZSTD",
                finalApkHash = "2222",
                normApkHash = normHash
            ),
            signatureBlockInfo = sig
        )

        val optBase = optionWithNormHash(baseHash.uppercase())
        val optArm64 = optionWithNormHash(arm64Hash)
        val optRu = optionWithNormHash(ruHash)
        val optNoHash = optionWithNormHash(null)
        val optUnknown = optionWithNormHash("deadbeefdeadbeef")

        assertEquals(baseFile, UpdateDownloadWorker.matchInstalledApkForOption(optBase, 3, baseFile, installedByNormHash))
        assertEquals(arm64File, UpdateDownloadWorker.matchInstalledApkForOption(optArm64, 3, baseFile, installedByNormHash))
        assertEquals(ruFile, UpdateDownloadWorker.matchInstalledApkForOption(optRu, 3, baseFile, installedByNormHash))

        // Multi-split option without normApkHash must NOT guess by index.
        assertNull(UpdateDownloadWorker.matchInstalledApkForOption(optNoHash, 3, baseFile, installedByNormHash))
        // Unknown normApkHash returns null even for single-option plans so caller falls back to full APK.
        assertNull(UpdateDownloadWorker.matchInstalledApkForOption(optUnknown, 1, baseFile, installedByNormHash))
        // Single-option plan with blank normApkHash falls back to baseApkFile.
        assertEquals(baseFile, UpdateDownloadWorker.matchInstalledApkForOption(optNoHash, 1, baseFile, installedByNormHash))
    }

    @Test
    fun appliesLibrarySha256VerifiedZstdDeltaPatchAndRespectsDeltaPatchingPolicy() {
        assertTrue(DeltaPatchingPolicy.shouldAttemptDelta(deltaPatchingEnabled = true, isUpgrade = true))
        assertFalse(DeltaPatchingPolicy.shouldAttemptDelta(deltaPatchingEnabled = false, isUpgrade = true))
        assertFalse(DeltaPatchingPolicy.shouldAttemptDelta(deltaPatchingEnabled = true, isUpgrade = false))

        val sharedPayload = ByteArray(16_384) { ((it * 19 + 5) and 0xFF).toByte() }
        val v1Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "lib-v1".toByteArray(), "classes.dex" to sharedPayload))
        val v2Payload = sharedPayload.copyOf().apply { for (i in 200 until 400) this[i] = 0x33 }
        val v2Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "lib-v2".toByteArray(), "classes.dex" to v2Payload))

        val sigV1 = buildApkSigningBlock("lib-sig-v1".toByteArray())
        val sigV2 = buildApkSigningBlock("lib-sig-v2-updated".toByteArray())
        val v1ApkBytes = injectSigningBlock(v1Zip, sigV1)
        val expectedV2Bytes = injectSigningBlock(v2Zip, sigV2)

        val v1File = tempFolder.newFile("lib_v1.apk").apply { writeBytes(v1ApkBytes) }
        val patchBytes = Zstd.compressUsingDict(v2Zip, v1Zip, 3)
        val patchFile = tempFolder.newFile("lib.patch.zst").apply { writeBytes(patchBytes) }
        val sigFile = tempFolder.newFile("lib.sig.bin").apply { writeBytes(sigV2) }

        val fromNormSha = NormalizedApkInputStream(v1File).use { RuStoreDeltaPatcher.sha256(it) }
        val patchSha = RuStoreDeltaPatcher.sha256(patchFile)
        val sigSha = RuStoreDeltaPatcher.sha256(sigFile)
        val targetSha = RuStoreDeltaPatcher.sha256(expectedV2Bytes.inputStream())

        val libDelta = dev.wystore.data.library.LibraryDelta(
            algorithm = "ZSTD",
            windowLog = 30,
            fromVersionCode = 1,
            fromNormSha256 = fromNormSha,
            toArtifact = targetSha,
            patch = dev.wystore.data.library.LibraryArtifact(
                "delta-$patchSha.zst",
                patchSha,
                patchBytes.size.toLong(),
                "https://github.com/wyrtensi/wystore-library/releases/download/org.example.app-library/delta-$patchSha.zst"
            ),
            signatureBlock = dev.wystore.data.library.LibraryArtifact(
                "sigblock-$sigSha.bin",
                sigSha,
                sigV2.size.toLong(),
                "https://github.com/wyrtensi/wystore-library/releases/download/org.example.app-library/sigblock-$sigSha.bin"
            )
        )

        val selected = DeltaPatchingPolicy.selectLibraryDelta(
            deltas = listOf(libDelta),
            targetArtifactSha256 = targetSha,
            targetArtifactSize = expectedV2Bytes.size.toLong(),
            installedByNormSha256 = mapOf(fromNormSha to v1File)
        )
        assertEquals(libDelta to v1File, selected)

        val outputFile = File(tempFolder.root, "lib_patched_v2.apk")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = v1File,
            patchFile = patchFile,
            signatureBlockFile = sigFile,
            outputApkFile = outputFile,
            workDir = tempFolder.newFolder("lib_work"),
            expectedPatchSha256 = patchSha,
            expectedSignatureBlockSha256 = sigSha,
            expectedSourceNormApkSha256 = fromNormSha,
            expectedFinalApkSha256 = targetSha,
            windowLog = libDelta.windowLog,
            targetSizeBytes = expectedV2Bytes.size.toLong()
        )
        assertArrayEquals(expectedV2Bytes, outputFile.readBytes())
        assertEquals(targetSha, RuStoreDeltaPatcher.sha256(outputFile))
    }

    @Test
    fun appliesPatchUsingNonMappedDirectBufferDictionary() {
        val sharedPayload = ByteArray(16_384) { ((it * 13 + 7) and 0xFF).toByte() }
        val v1Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v1".toByteArray(), "classes.dex" to sharedPayload))
        val v2Payload = sharedPayload.copyOf().apply { for (i in 128 until 320) this[i] = 0x5A }
        val v2Zip = buildZipBytes(mapOf("AndroidManifest.xml" to "v2".toByteArray(), "classes.dex" to v2Payload))

        val sigV1 = buildApkSigningBlock("sig-v1".toByteArray())
        val sigV2 = buildApkSigningBlock("sig-v2".toByteArray())
        val v1ApkBytes = injectSigningBlock(v1Zip, sigV1)
        val expectedV2Bytes = injectSigningBlock(v2Zip, sigV2)

        val v1File = tempFolder.newFile("direct_v1.apk").apply { writeBytes(v1ApkBytes) }
        val patchBytes = Zstd.compressUsingDict(v2Zip, v1Zip, 3)
        val patchFile = tempFolder.newFile("direct.patch.zst").apply { writeBytes(patchBytes) }
        val sigFile = tempFolder.newFile("direct.sig.bin").apply { writeBytes(sigV2) }

        val fromNormSha = NormalizedApkInputStream(v1File).use { RuStoreDeltaPatcher.sha256(it) }
        val patchSha = RuStoreDeltaPatcher.sha256(patchFile)
        val sigSha = RuStoreDeltaPatcher.sha256(sigFile)
        val targetSha = RuStoreDeltaPatcher.sha256(expectedV2Bytes.inputStream())

        val outputFile = File(tempFolder.root, "direct_patched_v2.apk")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = v1File,
            patchFile = patchFile,
            signatureBlockFile = sigFile,
            outputApkFile = outputFile,
            workDir = tempFolder.newFolder("direct_work"),
            expectedPatchSha256 = patchSha,
            expectedSignatureBlockSha256 = sigSha,
            expectedSourceNormApkSha256 = fromNormSha,
            expectedFinalApkSha256 = targetSha,
            allowMappedDictionary = false,
            targetSizeBytes = expectedV2Bytes.size.toLong()
        )
        assertArrayEquals(expectedV2Bytes, outputFile.readBytes())
        assertEquals(targetSha, RuStoreDeltaPatcher.sha256(outputFile))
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

    /** Builds a spec-compliant APK Signing Block: [size_of_block: u64][payload][size_of_block: u64]["APK Sig Block 42"]. */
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

    /** Inserts [sigBlock] before the Central Directory and updates the EOCD central directory offset. */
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
}
