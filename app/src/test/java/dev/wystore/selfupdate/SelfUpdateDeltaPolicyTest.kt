package dev.wystore.selfupdate

import com.github.luben.zstd.ZstdCompressCtx
import com.google.gson.JsonParser
import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubRelease
import dev.wystore.data.delta.NormalizedApkInputStream
import dev.wystore.data.delta.RuStoreDeltaPatcher
import dev.wystore.data.parseGitHubReleaseJson
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SelfUpdateDeltaPolicyTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val targetSha = "a".repeat(64)
    private val sigSha = "b".repeat(64)
    private val fromNormSha = "c".repeat(64)
    private val patchSha = "d".repeat(64)

    private fun sampleManifestJson(
        targetSize: Long = 39_000_000L,
        patchSize: Long = 5_000_000L,
        sigSize: Long = 4_096L,
        windowLog: Int = 27
    ): String = """
        {
          "schema_version": 1,
          "algorithm": "ZSTD",
          "target_tag": "v0.8.2",
          "target_apk": "wystore-0.8.2.apk",
          "target_sha256": "$targetSha",
          "target_size": $targetSize,
          "signature_block": {
            "name": "sigblock-bbbbbbbbbbbbbbbb.bin",
            "sha256": "$sigSha",
            "size": $sigSize
          },
          "deltas": [
            {
              "from_tag": "v0.8.1",
              "from_norm_sha256": "$fromNormSha",
              "window_log": $windowLog,
              "patch": {
                "name": "delta-v0.8.1-to-v0.8.2-dddddddddddd.zst",
                "sha256": "$patchSha",
                "size": $patchSize
              }
            }
          ]
        }
    """.trimIndent()

    private fun sampleRelease(
        targetSize: Long = 39_000_000L,
        patchSize: Long = 5_000_000L,
        sigSize: Long = 4_096L,
        targetDigest: String? = "sha256:$targetSha"
    ): GitHubRelease = GitHubRelease(
        id = 100L,
        tagName = "v0.8.2",
        title = "v0.8.2",
        description = "",
        publishedAt = null,
        prerelease = false,
        assets = listOf(
            GitHubAsset(1L, "wystore-0.8.2.apk", targetSize, "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/wystore-0.8.2.apk", targetDigest),
            GitHubAsset(2L, "wystore-deltas.json", 600L, "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/wystore-deltas.json", null),
            GitHubAsset(3L, "sigblock-bbbbbbbbbbbbbbbb.bin", sigSize, "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/sigblock-bbbbbbbbbbbbbbbb.bin", null),
            GitHubAsset(4L, "delta-v0.8.1-to-v0.8.2-dddddddddddd.zst", patchSize, "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/delta-v0.8.1-to-v0.8.2-dddddddddddd.zst", null)
        )
    )

    @Test
    fun parsesValidManifestAndMatchesReleaseAssets() {
        val manifest = SelfUpdateDeltaPolicy.parseManifest(sampleManifestJson())
        assertNotNull(manifest)
        val release = sampleRelease()
        assertNotNull(SelfUpdateDeltaPolicy.findManifestAsset(release))
        val sourceApk = tempDir.newFile("base.apk").apply { writeBytes(ByteArray(1024)) }

        val matched = SelfUpdateDeltaPolicy.match(
            manifest = manifest!!,
            release = release,
            targetApkAsset = release.assets.first(),
            installedNormSha256 = fromNormSha,
            sourceApk = sourceApk,
            maxWindowLog = 28,
            maxBaseApkBytes = 512L * 1024 * 1024
        )

        assertNotNull(matched)
        assertEquals("delta-v0.8.1-to-v0.8.2-dddddddddddd.zst", matched!!.patchAsset.name)
        assertEquals("sha256:$patchSha", matched.patchAsset.digest)
        assertEquals("sigblock-bbbbbbbbbbbbbbbb.bin", matched.sigAsset.name)
        assertEquals("sha256:$sigSha", matched.sigAsset.digest)
        assertEquals(5_004_096L, matched.totalDownloadBytes)
    }

    @Test
    fun rejectsMismatchingWindowLogTargetDigestOrMissingAsset() {
        val manifest = SelfUpdateDeltaPolicy.parseManifest(sampleManifestJson(windowLog = 27))!!
        val release = sampleRelease()
        val sourceApk = tempDir.newFile("base.apk").apply { writeBytes(ByteArray(1024)) }

        // Constrained device with maxWindowLog=26 rejects window_log=27.
        assertNull(
            SelfUpdateDeltaPolicy.match(
                manifest = manifest,
                release = release,
                targetApkAsset = release.assets.first(),
                installedNormSha256 = fromNormSha,
                sourceApk = sourceApk,
                maxWindowLog = 26,
                maxBaseApkBytes = 512L * 1024 * 1024
            )
        )

        // Mismatched GitHub asset digest rejects manifest.
        val wrongDigestAsset = release.assets.first().copy(digest = "sha256:" + "f".repeat(64))
        assertNull(
            SelfUpdateDeltaPolicy.match(
                manifest = manifest,
                release = release,
                targetApkAsset = wrongDigestAsset,
                installedNormSha256 = fromNormSha,
                sourceApk = sourceApk,
                maxWindowLog = 28,
                maxBaseApkBytes = 512L * 1024 * 1024
            )
        )

        // Non-matching installed hash falls back cleanly.
        assertNull(
            SelfUpdateDeltaPolicy.match(
                manifest = manifest,
                release = release,
                targetApkAsset = release.assets.first(),
                installedNormSha256 = "e".repeat(64),
                sourceApk = sourceApk,
                maxWindowLog = 28,
                maxBaseApkBytes = 512L * 1024 * 1024
            )
        )
    }

    @Test
    fun rejectsUnsupportedSchemaOrPathTraversalInAssetName() {
        val badSchema = sampleManifestJson().replace("\"schema_version\": 1", "\"schema_version\": 2")
        assertNull(SelfUpdateDeltaPolicy.parseManifest(badSchema))

        val traversal = sampleManifestJson().replace(
            "delta-v0.8.1-to-v0.8.2-dddddddddddd.zst",
            "../evil.zst"
        )
        val parsed = SelfUpdateDeltaPolicy.parseManifest(traversal)
        assertNotNull(parsed)
        assertEquals(0, parsed!!.deltas.size)
    }

    @Test
    fun endToEndSelfUpdateDeltaMatchesAndReconstructsTargetApkByteForByte() {
        val shared = ByteArray(128 * 1024) { i -> ((i * 29) and 0xFF).toByte() }
        val oldApk = buildSignedFakeApk(tempDir.newFile("wystore-0.8.1.apk"), shared + "OLD".repeat(120).toByteArray(), "sig-old")
        val targetApk = buildSignedFakeApk(tempDir.newFile("wystore-0.8.2.apk"), shared + "NEW".repeat(120).toByteArray(), "sig-new")

        val oldNorm = NormalizedApkInputStream(oldApk).use { it.readBytes() }
        val newNorm = NormalizedApkInputStream(targetApk).use { it.readBytes() }
        val oldNormSha = NormalizedApkInputStream(oldApk).use { RuStoreDeltaPatcher.sha256(it) }
        val targetSha = RuStoreDeltaPatcher.sha256(targetApk)

        val sigBytes = extractSigningBlock(targetApk)
        val sigFile = tempDir.newFile("sigblock.bin").apply { writeBytes(sigBytes) }
        val sigSha = RuStoreDeltaPatcher.sha256(sigFile)

        val patchBytes = ZstdCompressCtx().use { ctx ->
            ctx.setLevel(6)
            ctx.setLong(20)
            ctx.loadDict(oldNorm)
            ctx.compress(newNorm)
        }
        val patchFile = tempDir.newFile("patch.zst").apply { writeBytes(patchBytes) }
        val patchSha = RuStoreDeltaPatcher.sha256(patchFile)

        val manifestJson = """
            {
              "schema_version": 1,
              "algorithm": "ZSTD",
              "target_tag": "v0.8.2",
              "target_apk": "wystore-0.8.2.apk",
              "target_sha256": "$targetSha",
              "target_size": ${targetApk.length()},
              "signature_block": {
                "name": "${sigFile.name}",
                "sha256": "$sigSha",
                "size": ${sigFile.length()}
              },
              "deltas": [
                {
                  "from_tag": "v0.8.1",
                  "from_norm_sha256": "$oldNormSha",
                  "window_log": 20,
                  "patch": {
                    "name": "${patchFile.name}",
                    "sha256": "$patchSha",
                    "size": ${patchFile.length()}
                  }
                }
              ]
            }
        """.trimIndent()

        val manifest = SelfUpdateDeltaPolicy.parseManifest(manifestJson)!!
        val targetAsset = GitHubAsset(1L, "wystore-0.8.2.apk", targetApk.length(), "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/wystore-0.8.2.apk", "sha256:$targetSha")
        val release = GitHubRelease(
            id = 200L,
            tagName = "v0.8.2",
            title = "v0.8.2",
            description = "",
            publishedAt = null,
            prerelease = false,
            assets = listOf(
                targetAsset,
                GitHubAsset(2L, sigFile.name, sigFile.length(), "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/${sigFile.name}", null),
                GitHubAsset(3L, patchFile.name, patchFile.length(), "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/${patchFile.name}", null)
            )
        )

        val matched = SelfUpdateDeltaPolicy.match(
            manifest = manifest,
            release = release,
            targetApkAsset = targetAsset,
            installedNormSha256 = oldNormSha,
            sourceApk = oldApk,
            maxWindowLog = 27,
            maxBaseApkBytes = 64L * 1024 * 1024
        )
        assertNotNull(matched)

        val outputApk = File(tempDir.root, "reconstructed.apk")
        val workDir = tempDir.newFolder("work")
        RuStoreDeltaPatcher.applyPatch(
            baseApkFile = matched!!.sourceApk,
            patchFile = patchFile,
            signatureBlockFile = sigFile,
            outputApkFile = outputApk,
            workDir = workDir,
            expectedPatchSha256 = matched.entry.patch.sha256,
            expectedSignatureBlockSha256 = matched.signatureBlock.sha256,
            expectedSourceNormApkSha256 = matched.entry.fromNormSha256,
            expectedFinalApkSha256 = matched.manifest.targetSha256,
            windowLog = matched.entry.windowLog,
            maxWindowLog = 27,
            maxBaseApkBytes = 64L * 1024 * 1024,
            allowMappedDictionary = false
        )

        assertArrayEquals(targetApk.readBytes(), outputApk.readBytes())
        assertEquals(targetSha, RuStoreDeltaPatcher.sha256(outputApk))
    }

    @Test
    fun parsesRealGitHubReleaseJsonKeepingApkAssetsSeparateFromSupplementaryDeltaAssets() {
        val releaseJson = """
            {
              "id": 42,
              "tag_name": "v0.8.2",
              "name": "Wy Store 0.8.2",
              "body": "Release notes",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "id": 1,
                  "name": "wystore-0.8.2.apk",
                  "size": 39000000,
                  "browser_download_url": "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/wystore-0.8.2.apk",
                  "digest": "sha256:$targetSha"
                },
                {
                  "id": 2,
                  "name": "wystore-deltas.json",
                  "size": 600,
                  "browser_download_url": "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/wystore-deltas.json"
                },
                {
                  "id": 3,
                  "name": "sigblock-bbbbbbbbbbbbbbbb.bin",
                  "size": 4096,
                  "browser_download_url": "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/sigblock-bbbbbbbbbbbbbbbb.bin"
                },
                {
                  "id": 4,
                  "name": "delta-v0.8.1-to-v0.8.2-dddddddddddd.zst",
                  "size": 5000000,
                  "browser_download_url": "https://github.com/wyrtensi/wystore/releases/download/v0.8.2/delta-v0.8.1-to-v0.8.2-dddddddddddd.zst"
                }
              ]
            }
        """.trimIndent()

        val release = parseGitHubReleaseJson(JsonParser.parseString(releaseJson).asJsonObject)
        assertNotNull(release)
        // Normal GitHub screens only see APK assets.
        assertEquals(listOf("wystore-0.8.2.apk"), release!!.assets.map { it.name })
        // Delta files are preserved on supplementaryAssets and resolved by SelfUpdateDeltaPolicy.
        assertEquals("wystore-deltas.json", SelfUpdateDeltaPolicy.findManifestAsset(release)?.name)

        val manifest = SelfUpdateDeltaPolicy.parseManifest(sampleManifestJson())!!
        val sourceApk = tempDir.newFile("real-json-base.apk").apply { writeBytes(ByteArray(1024)) }
        val matched = SelfUpdateDeltaPolicy.match(
            manifest = manifest,
            release = release,
            targetApkAsset = release.assets.first(),
            installedNormSha256 = fromNormSha,
            sourceApk = sourceApk,
            maxWindowLog = 28,
            maxBaseApkBytes = 512L * 1024 * 1024
        )
        assertNotNull(matched)
        assertEquals("delta-v0.8.1-to-v0.8.2-dddddddddddd.zst", matched!!.patchAsset.name)
        assertEquals("sigblock-bbbbbbbbbbbbbbbb.bin", matched.sigAsset.name)
    }

    @Test
    fun parseManifestHandlesNonPrimitiveJsonValuesWithoutThrowing() {
        val malformed = """{"schema_version":1,"algorithm":"ZSTD","target_tag":{},"target_apk":"a.apk","target_sha256":"$targetSha","target_size":10,"deltas":[]}"""
        assertNull(SelfUpdateDeltaPolicy.parseManifest(malformed))
    }

    private fun buildSignedFakeApk(dest: File, payload: ByteArray, sigTag: String): File {
        val raw = ByteArrayOutputStream()
        ZipOutputStream(raw).use { zos ->
            zos.setLevel(0)
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write(payload)
            zos.closeEntry()
        }
        val zipBytes = raw.toByteArray()
        val eocdOffset = findEocdOffset(zipBytes)
        val cdOffset = ByteBuffer.wrap(zipBytes, eocdOffset + 16, 4).order(ByteOrder.LITTLE_ENDIAN).int

        val magic = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)
        val body = sigTag.toByteArray(Charsets.UTF_8).let { if (it.size >= 16) it else ByteArray(16 - it.size) + it }
        val blockSize = body.size.toLong() + 8L + 16L
        val sigBuf = ByteBuffer.allocate(8 + blockSize.toInt()).order(ByteOrder.LITTLE_ENDIAN)
        sigBuf.putLong(blockSize)
        sigBuf.put(body)
        sigBuf.putLong(blockSize)
        sigBuf.put(magic)
        val sigBlock = sigBuf.array()

        val tail = zipBytes.copyOfRange(cdOffset, zipBytes.size)
        val fieldInTail = (eocdOffset - cdOffset) + 16
        ByteBuffer.wrap(tail, fieldInTail, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(cdOffset + sigBlock.size)

        dest.outputStream().use { out ->
            out.write(zipBytes, 0, cdOffset)
            out.write(sigBlock)
            out.write(tail)
        }
        return dest
    }

    private fun extractSigningBlock(apk: File): ByteArray {
        val bytes = apk.readBytes()
        val eocdOffset = findEocdOffset(bytes)
        val cdOffset = ByteBuffer.wrap(bytes, eocdOffset + 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val blockSize = ByteBuffer.wrap(bytes, cdOffset - 24, 8).order(ByteOrder.LITTLE_ENDIAN).long.toInt()
        val totalSize = blockSize + 8
        return bytes.copyOfRange(cdOffset - totalSize, cdOffset)
    }

    private fun findEocdOffset(bytes: ByteArray): Int {
        for (i in bytes.size - 22 downTo 0) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        error("EOCD not found")
    }
}
