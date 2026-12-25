package dev.wystore.data.delta

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import kotlin.math.max
import kotlin.math.min

/**
 * Streams an APK with its APK Signing Block v2/v3 stripped out and its ZIP EOCD central directory
 * offset adjusted to point at the shifted central directory.
 *
 * RuStore generates ZSTD delta patches between normalized APKs (without APK Signing Block), then
 * delivers the target APK's signing block separately to reattach after decompression. Removing the
 * signing block and rewriting the 4-byte LE central directory offset in the EOCD produces the exact
 * dictionary byte stream expected by RuStore's ZSTD patches.
 */
class NormalizedApkInputStream(file: File) : InputStream() {
    private val raf: RandomAccessFile = RandomAccessFile(file, "r")
    private val fileLength: Long
    private val skipStart: Long
    private val skipEnd: Long
    private val eocdCdOffsetFieldPos: Long
    private var filePos: Long = 0L

    val hasSigningBlock: Boolean
        get() = skipEnd > skipStart

    val normalizedLength: Long
        get() = fileLength - (skipEnd - skipStart)

    init {
        try {
            fileLength = raf.length()
            val eocd = findEocd(raf, fileLength)
            val sigBlock = if (eocd != null) findSigningBlock(raf, eocd.centralDirOffset) else null
            if (eocd != null && sigBlock != null) {
                skipStart = sigBlock.startOffset
                skipEnd = eocd.centralDirOffset
                eocdCdOffsetFieldPos = eocd.eocdOffset + EOCD_CD_OFFSET_FIELD
            } else {
                skipStart = fileLength
                skipEnd = fileLength
                eocdCdOffsetFieldPos = -1L
            }
            raf.seek(0L)
        } catch (error: Throwable) {
            runCatching { raf.close() }
            throw error
        }
    }

    override fun available(): Int {
        val remaining = if (filePos < skipStart) {
            (fileLength - (skipEnd - skipStart)) - filePos
        } else {
            fileLength - filePos
        }
        return remaining.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    override fun read(): Int {
        if (filePos == skipStart) {
            filePos = skipEnd
            raf.seek(skipEnd)
        }
        if (filePos >= fileLength) return -1

        if (eocdCdOffsetFieldPos >= 0L &&
            filePos >= eocdCdOffsetFieldPos &&
            filePos < eocdCdOffsetFieldPos + 4L
        ) {
            val byteIndex = (filePos - eocdCdOffsetFieldPos).toInt()
            raf.skipBytes(1)
            filePos += 1L
            return ((skipStart ushr (byteIndex * 8)) and 0xFFL).toInt()
        }

        val value = raf.read()
        if (value >= 0) {
            filePos += 1L
        }
        return value
    }

    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || off > buffer.size - len) {
            throw IndexOutOfBoundsException("off=$off, len=$len, size=${buffer.size}")
        }
        if (len == 0) return 0
        if (filePos >= fileLength) return -1

        var totalRead = 0
        while (totalRead < len && filePos < fileLength) {
            if (filePos == skipStart) {
                filePos = skipEnd
                raf.seek(skipEnd)
                if (filePos >= fileLength) break
            }

            val segmentEnd = if (filePos < skipStart) skipStart else fileLength
            val toRead = min((len - totalRead).toLong(), segmentEnd - filePos).toInt()
            val chunkStart = filePos
            val destOffset = off + totalRead
            val count = raf.read(buffer, destOffset, toRead)
            if (count <= 0) break

            if (eocdCdOffsetFieldPos >= 0L) {
                val patchEnd = eocdCdOffsetFieldPos + 4L
                val chunkEnd = chunkStart + count.toLong()
                if (chunkStart < patchEnd && chunkEnd > eocdCdOffsetFieldPos) {
                    val overlapStart = max(chunkStart, eocdCdOffsetFieldPos)
                    val overlapEnd = min(chunkEnd, patchEnd)
                    var pos = overlapStart
                    while (pos < overlapEnd) {
                        val bufferIndex = destOffset + (pos - chunkStart).toInt()
                        val byteIndex = (pos - eocdCdOffsetFieldPos).toInt()
                        buffer[bufferIndex] = ((skipStart ushr (byteIndex * 8)) and 0xFFL).toByte()
                        pos += 1L
                    }
                }
            }

            totalRead += count
            filePos += count.toLong()
        }

        return if (totalRead == 0) -1 else totalRead
    }

    override fun close() {
        try {
            raf.close()
        } finally {
            super.close()
        }
    }

    internal data class EocdInfo(
        val eocdOffset: Long,
        val centralDirOffset: Long
    )

    internal data class SigningBlockInfo(
        val startOffset: Long,
        val totalSize: Long
    )

    internal companion object {
        val EOCD_SIGNATURE = byteArrayOf(0x50, 0x4B, 0x05, 0x06)
        val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)
        const val EOCD_MIN_SIZE = 22
        const val EOCD_CD_OFFSET_FIELD = 16
        const val MAX_EOCD_SEARCH_WINDOW = 65536 + EOCD_MIN_SIZE
        private const val MIN_SIG_BLOCK_TOTAL_SIZE = 32L

        /**
         * Locates the ZIP End of Central Directory record by scanning backwards across the maximum
         * ZIP comment window (`65536 + 22` bytes) and validating the comment length against EOF.
         */
        fun findEocd(raf: RandomAccessFile, fileLength: Long): EocdInfo? {
            if (fileLength < EOCD_MIN_SIZE) return null
            val searchStart = max(0L, fileLength - MAX_EOCD_SEARCH_WINDOW.toLong())
            val windowSize = (fileLength - searchStart).toInt()
            val tail = ByteArray(windowSize)
            raf.seek(searchStart)
            raf.readFully(tail)

            var i = windowSize - EOCD_MIN_SIZE
            while (i >= 0) {
                if (tail[i] == EOCD_SIGNATURE[0] &&
                    tail[i + 1] == EOCD_SIGNATURE[1] &&
                    tail[i + 2] == EOCD_SIGNATURE[2] &&
                    tail[i + 3] == EOCD_SIGNATURE[3]
                ) {
                    val eocdOffset = searchStart + i.toLong()
                    val commentLength = (tail[i + 20].toInt() and 0xFF) or
                        ((tail[i + 21].toInt() and 0xFF) shl 8)
                    if (eocdOffset + EOCD_MIN_SIZE.toLong() + commentLength.toLong() == fileLength) {
                        val cdOffset = readLe32Unsigned(tail, i + EOCD_CD_OFFSET_FIELD)
                        return EocdInfo(eocdOffset = eocdOffset, centralDirOffset = cdOffset)
                    }
                }
                i--
            }
            return null
        }

        /**
         * Locates the APK Signing Block immediately preceding [centralDirOffset], if present.
         */
        fun findSigningBlock(raf: RandomAccessFile, centralDirOffset: Long): SigningBlockInfo? {
            if (centralDirOffset < MIN_SIG_BLOCK_TOTAL_SIZE) return null
            val magicOffset = centralDirOffset - 16L
            val magic = ByteArray(16)
            raf.seek(magicOffset)
            raf.readFully(magic)
            if (!magic.contentEquals(APK_SIG_BLOCK_MAGIC)) return null

            val sizeOffset = magicOffset - 8L
            val sizeBytes = ByteArray(8)
            raf.seek(sizeOffset)
            raf.readFully(sizeBytes)
            val blockSize = readLe64(sizeBytes, 0)
            if (blockSize < 24L || blockSize > centralDirOffset - 8L) return null

            val totalSize = blockSize + 8L
            if (totalSize < MIN_SIG_BLOCK_TOTAL_SIZE) return null
            val startOffset = centralDirOffset - totalSize
            if (startOffset < 0L || startOffset >= centralDirOffset) return null

            val leadingSizeBytes = ByteArray(8)
            raf.seek(startOffset)
            raf.readFully(leadingSizeBytes)
            val leadingBlockSize = readLe64(leadingSizeBytes, 0)
            if (leadingBlockSize != blockSize) return null

            return SigningBlockInfo(startOffset = startOffset, totalSize = totalSize)
        }

        private fun readLe32Unsigned(bytes: ByteArray, offset: Int): Long =
            (bytes[offset].toLong() and 0xFFL) or
                ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
                ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
                ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

        private fun readLe64(bytes: ByteArray, offset: Int): Long =
            readLe32Unsigned(bytes, offset) or (readLe32Unsigned(bytes, offset + 4) shl 32)
    }
}
