package dev.wystore.data.delta

import com.github.luben.zstd.ZstdDictDecompress
import com.github.luben.zstd.ZstdInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

enum class DeltaPatchError {
    INSUFFICIENT_SPACE,
    MEMORY_BUDGET_EXCEEDED,
    MISSING_INPUT,
    PATCH_HASH_MISMATCH,
    SIGNATURE_BLOCK_HASH_MISMATCH,
    SOURCE_NORM_HASH_MISMATCH,
    DECOMPRESSION_FAILED,
    SIGNATURE_REATTACH_FAILED,
    FINAL_HASH_MISMATCH
}

class DeltaPatchException(
    val error: DeltaPatchError,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * Applies a RuStore ZSTD delta patch to an installed APK and reattaches the target APK Signing
 * Block v2/v3, verifying XXH64 checksums at every stage.
 *
 * Any failure throws [DeltaPatchException] and cleans up temporary working files so callers can
 * fall back cleanly to downloading the full APK.
 */
object RuStoreDeltaPatcher {
    private const val STREAM_BUFFER_SIZE = 256 * 1024
    private const val ZSTD_LONG_WINDOW_LOG = 30
    private const val EXTRA_SPACE_BUFFER_BYTES = 32L * 1024L * 1024L
    private const val SPACE_MULTIPLIER = 2.2
    private val CENTRAL_DIR_SIGNATURE = byteArrayOf(0x50, 0x4B, 0x01, 0x02)

    fun requiredWorkSpaceBytes(targetSizeBytes: Long): Long =
        (targetSizeBytes.coerceAtLeast(0L) * SPACE_MULTIPLIER).toLong() + EXTRA_SPACE_BUFFER_BYTES

    fun applyPatch(
        baseApkFile: File,
        patchFile: File,
        signatureBlockFile: File,
        outputApkFile: File,
        workDir: File = outputApkFile.parentFile ?: File("."),
        expectedPatchHash: String? = null,
        expectedSignatureBlockHash: String? = null,
        expectedSourceNormApkHash: String? = null,
        expectedFinalApkHash: String? = null,
        expectedPatchSha256: String? = null,
        expectedSignatureBlockSha256: String? = null,
        expectedSourceNormApkSha256: String? = null,
        expectedFinalApkSha256: String? = null,
        windowLog: Int = ZSTD_LONG_WINDOW_LOG,
        maxWindowLog: Int = ZSTD_LONG_WINDOW_LOG,
        maxBaseApkBytes: Long = Long.MAX_VALUE,
        allowMappedDictionary: Boolean = true,
        targetSizeBytes: Long = 0L,
        availableSpaceBytes: Long = workDir.usableSpace
    ): File {
        val requiredSpace = requiredWorkSpaceBytes(targetSizeBytes)
        if (availableSpaceBytes < requiredSpace) {
            throw DeltaPatchException(
                DeltaPatchError.INSUFFICIENT_SPACE,
                "Insufficient space for delta patch: available=$availableSpaceBytes, required=$requiredSpace"
            )
        }
        if (!baseApkFile.isFile) {
            throw DeltaPatchException(DeltaPatchError.MISSING_INPUT, "Base APK missing: ${baseApkFile.name}")
        }
        if (!patchFile.isFile) {
            throw DeltaPatchException(DeltaPatchError.MISSING_INPUT, "Patch file missing: ${patchFile.name}")
        }
        if (!signatureBlockFile.isFile) {
            throw DeltaPatchException(DeltaPatchError.MISSING_INPUT, "Signature block missing: ${signatureBlockFile.name}")
        }

        val effectiveMaxWindowLog = maxWindowLog.coerceIn(10, ZSTD_LONG_WINDOW_LOG)
        if (windowLog > effectiveMaxWindowLog) {
            throw DeltaPatchException(
                DeltaPatchError.MEMORY_BUDGET_EXCEEDED,
                "Delta patch windowLog=$windowLog exceeds device budget maxWindowLog=$effectiveMaxWindowLog"
            )
        }
        val baseApkLength = baseApkFile.length()
        if (baseApkLength > maxBaseApkBytes) {
            throw DeltaPatchException(
                DeltaPatchError.MEMORY_BUDGET_EXCEEDED,
                "Base APK size=$baseApkLength exceeds device delta budget maxBaseApkBytes=$maxBaseApkBytes"
            )
        }
        val frameWindowSize = ZstdFrameHeader.readWindowSize(patchFile)
        val maxWindowBytes = DeltaPatchingPolicy.maxAllowedWindowBytes(effectiveMaxWindowLog)
        if (frameWindowSize != null && frameWindowSize > maxWindowBytes) {
            throw DeltaPatchException(
                DeltaPatchError.MEMORY_BUDGET_EXCEEDED,
                "ZSTD frame window size=$frameWindowSize exceeds device budget=$maxWindowBytes"
            )
        }

        workDir.mkdirs()
        outputApkFile.parentFile?.mkdirs()

        val normalizedBaseFile = File(workDir, "${outputApkFile.name}.normalized.tmp")
        val patchedNormFile = File(workDir, "${outputApkFile.name}.patched.tmp")

        try {
            if (!expectedPatchHash.isNullOrBlank()) {
                val actualPatchHash = XxHash64.hash(patchFile)
                if (!actualPatchHash.equals(expectedPatchHash, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.PATCH_HASH_MISMATCH,
                        "Patch XXH64 mismatch: expected=$expectedPatchHash, actual=$actualPatchHash"
                    )
                }
            }
            if (!expectedPatchSha256.isNullOrBlank()) {
                val actualPatchSha = sha256(patchFile)
                if (!actualPatchSha.equals(expectedPatchSha256, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.PATCH_HASH_MISMATCH,
                        "Patch SHA-256 mismatch: expected=$expectedPatchSha256, actual=$actualPatchSha"
                    )
                }
            }

            if (!expectedSignatureBlockHash.isNullOrBlank()) {
                val actualSigHash = XxHash64.hash(signatureBlockFile)
                if (!actualSigHash.equals(expectedSignatureBlockHash, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.SIGNATURE_BLOCK_HASH_MISMATCH,
                        "Signature block XXH64 mismatch: expected=$expectedSignatureBlockHash, actual=$actualSigHash"
                    )
                }
            }
            if (!expectedSignatureBlockSha256.isNullOrBlank()) {
                val actualSigSha = sha256(signatureBlockFile)
                if (!actualSigSha.equals(expectedSignatureBlockSha256, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.SIGNATURE_BLOCK_HASH_MISMATCH,
                        "Signature block SHA-256 mismatch: expected=$expectedSignatureBlockSha256, actual=$actualSigSha"
                    )
                }
            }

            normalizeBaseApk(baseApkFile, normalizedBaseFile)

            // In RuStore's delta protocol, normApkHash is the normalized XXH64 of the installed
            // source APK that acts as the ZSTD dictionary. Checking it before decompression lets us
            // abort immediately if the local APK does not match what the patch was generated against.
            if (!expectedSourceNormApkHash.isNullOrBlank()) {
                val actualSourceNormHash = XxHash64.hash(normalizedBaseFile)
                if (!actualSourceNormHash.equals(expectedSourceNormApkHash, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.SOURCE_NORM_HASH_MISMATCH,
                        "Source normalized APK XXH64 mismatch: expected=$expectedSourceNormApkHash, actual=$actualSourceNormHash"
                    )
                }
            }
            if (!expectedSourceNormApkSha256.isNullOrBlank()) {
                val actualSourceNormSha = sha256(normalizedBaseFile)
                if (!actualSourceNormSha.equals(expectedSourceNormApkSha256, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.SOURCE_NORM_HASH_MISMATCH,
                        "Source normalized APK SHA-256 mismatch: expected=$expectedSourceNormApkSha256, actual=$actualSourceNormSha"
                    )
                }
            }

            decompressWithDictionary(
                normalizedBaseFile = normalizedBaseFile,
                patchFile = patchFile,
                patchedOutFile = patchedNormFile,
                windowLog = windowLog.coerceIn(10, effectiveMaxWindowLog),
                allowMappedDictionary = allowMappedDictionary
            )

            reattachSignatureBlock(patchedNormFile, signatureBlockFile)

            if (!expectedFinalApkHash.isNullOrBlank()) {
                val actualFinalHash = XxHash64.hash(patchedNormFile)
                if (!actualFinalHash.equals(expectedFinalApkHash, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.FINAL_HASH_MISMATCH,
                        "Final APK XXH64 mismatch: expected=$expectedFinalApkHash, actual=$actualFinalHash"
                    )
                }
            }
            if (!expectedFinalApkSha256.isNullOrBlank()) {
                val actualFinalSha = sha256(patchedNormFile)
                if (!actualFinalSha.equals(expectedFinalApkSha256, ignoreCase = true)) {
                    throw DeltaPatchException(
                        DeltaPatchError.FINAL_HASH_MISMATCH,
                        "Final APK SHA-256 mismatch: expected=$expectedFinalApkSha256, actual=$actualFinalSha"
                    )
                }
            }

            if (outputApkFile.exists()) outputApkFile.delete()
            if (!patchedNormFile.renameTo(outputApkFile)) {
                patchedNormFile.copyTo(outputApkFile, overwrite = true)
                patchedNormFile.delete()
            }
            return outputApkFile
        } catch (error: Throwable) {
            runCatching { outputApkFile.delete() }
            runCatching { patchedNormFile.delete() }
            if (error is DeltaPatchException) throw error
            throw DeltaPatchException(
                DeltaPatchError.DECOMPRESSION_FAILED,
                error.message ?: error::class.java.simpleName,
                error
            )
        } finally {
            runCatching { normalizedBaseFile.delete() }
            runCatching { patchFile.delete() }
            runCatching { signatureBlockFile.delete() }
            if (patchedNormFile.exists()) {
                runCatching { patchedNormFile.delete() }
            }
        }
    }

    private fun normalizeBaseApk(sourceApk: File, normalizedOut: File) {
        NormalizedApkInputStream(sourceApk).use { input ->
            BufferedOutputStream(FileOutputStream(normalizedOut), STREAM_BUFFER_SIZE).use { output ->
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    private fun decompressWithDictionary(
        normalizedBaseFile: File,
        patchFile: File,
        patchedOutFile: File,
        windowLog: Int = ZSTD_LONG_WINDOW_LOG,
        allowMappedDictionary: Boolean = true
    ) {
        try {
            val length = normalizedBaseFile.length()
            val useMapped = DeltaPatchingPolicy.shouldUseMappedDictionary(
                allowMappedDictionary = allowMappedDictionary,
                normalizedBaseBytes = length
            )
            if (useMapped) {
                RandomAccessFile(normalizedBaseFile, "r").use { raf ->
                    val mapped = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0L, length)
                    ZstdDictDecompress(mapped, true).use { dict ->
                        decompressPatchStream(dict, patchFile, patchedOutFile, windowLog)
                    }
                }
            } else {
                if (length > Int.MAX_VALUE.toLong()) {
                    throw DeltaPatchException(
                        DeltaPatchError.MEMORY_BUDGET_EXCEEDED,
                        "Normalized base APK too large for bounded in-memory dictionary: $length"
                    )
                }
                val directDict = readIntoDirectBuffer(normalizedBaseFile, length.toInt())
                ZstdDictDecompress(directDict, true).use { dict ->
                    decompressPatchStream(dict, patchFile, patchedOutFile, windowLog)
                }
            }
        } catch (error: DeltaPatchException) {
            throw error
        } catch (error: Throwable) {
            throw DeltaPatchException(
                DeltaPatchError.DECOMPRESSION_FAILED,
                "ZSTD delta decompression failed: ${error.message}",
                error
            )
        }
    }

    /**
     * Reads [file] into a single off-heap direct [ByteBuffer] so 32-bit processes avoid allocating
     * up to 48 MiB on the Java heap (and avoid a second native copy inside `zstd-jni`) without
     * leaving a `MappedByteBuffer` pinned to the unlinked temp file until GC.
     */
    private fun readIntoDirectBuffer(file: File, size: Int): ByteBuffer {
        val direct = ByteBuffer.allocateDirect(size)
        RandomAccessFile(file, "r").use { raf ->
            val channel = raf.channel
            while (direct.hasRemaining()) {
                val read = channel.read(direct)
                if (read < 0) break
            }
        }
        if (direct.position() != size) {
            throw DeltaPatchException(
                DeltaPatchError.DECOMPRESSION_FAILED,
                "Short read into direct dictionary buffer: read ${direct.position()} of $size bytes"
            )
        }
        direct.flip()
        return direct
    }

    private fun decompressPatchStream(
        dict: ZstdDictDecompress,
        patchFile: File,
        patchedOutFile: File,
        windowLog: Int
    ) {
        ZstdInputStream(FileInputStream(patchFile)).use { zstdIn ->
            zstdIn.setDict(dict)
            zstdIn.setLongMax(windowLog)
            BufferedOutputStream(FileOutputStream(patchedOutFile), STREAM_BUFFER_SIZE).use { out ->
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                while (true) {
                    val read = zstdIn.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
            }
        }
    }

    internal fun reattachSignatureBlock(apkFile: File, signatureBlockFile: File) {
        try {
            val sigBytes = signatureBlockFile.readBytes()
            if (sigBytes.isEmpty()) {
                throw IllegalArgumentException("Signature block file is empty")
            }
            val magic = NormalizedApkInputStream.APK_SIG_BLOCK_MAGIC
            if (sigBytes.size < magic.size) {
                throw IllegalArgumentException("Signature block is shorter than magic header")
            }
            val tailMagicOffset = sigBytes.size - magic.size
            for (i in magic.indices) {
                if (sigBytes[tailMagicOffset + i] != magic[i]) {
                    throw IllegalArgumentException("Signature block does not end with APK Signing Block magic")
                }
            }

            RandomAccessFile(apkFile, "rw").use { raf ->
                val fileLength = raf.length()
                val eocd = NormalizedApkInputStream.findEocd(raf, fileLength)
                    ?: throw IllegalStateException("Patched APK does not contain a valid ZIP EOCD")
                val cdOffset = eocd.centralDirOffset
                if (cdOffset < 0L || cdOffset >= fileLength) {
                    throw IllegalArgumentException("Invalid central directory offset: $cdOffset")
                }

                raf.seek(cdOffset)
                val cdMagic = ByteArray(4)
                raf.readFully(cdMagic)
                if (!cdMagic.contentEquals(CENTRAL_DIR_SIGNATURE)) {
                    throw IllegalArgumentException(
                        "Central directory does not start with expected signature at offset $cdOffset"
                    )
                }

                val tailSize = fileLength - cdOffset
                if (tailSize <= 0L || tailSize > Int.MAX_VALUE.toLong()) {
                    throw IllegalArgumentException("APK tail section size out of bounds: $tailSize")
                }

                val tailBytes = ByteArray(tailSize.toInt())
                raf.seek(cdOffset)
                raf.readFully(tailBytes)

                val newCdOffset = cdOffset + sigBytes.size.toLong()
                val eocdFieldInTail = ((eocd.eocdOffset - cdOffset) + NormalizedApkInputStream.EOCD_CD_OFFSET_FIELD.toLong()).toInt()
                if (eocdFieldInTail < 0 || eocdFieldInTail + 4 > tailBytes.size) {
                    throw IllegalArgumentException("EOCD central directory offset field out of tail bounds")
                }
                for (i in 0 until 4) {
                    tailBytes[eocdFieldInTail + i] = ((newCdOffset ushr (i * 8)) and 0xFFL).toByte()
                }

                raf.seek(cdOffset)
                raf.write(sigBytes)
                raf.write(tailBytes)
            }
        } catch (error: Throwable) {
            throw DeltaPatchException(
                DeltaPatchError.SIGNATURE_REATTACH_FAILED,
                "Failed to reattach APK Signing Block: ${error.message}",
                error
            )
        }
    }

    internal fun sha256(file: File): String = FileInputStream(file).use(::sha256)

    internal fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
