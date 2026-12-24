package dev.wystore.data.delta

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale

/**
 * Pure Kotlin implementation of standard XXH64 (xxHash 64-bit, default seed 0).
 *
 * Used strictly for RuStore ZSTD delta patching (`baseApkHash`, `splitApkHashes`,
 * `deltaInfo.hash`, `normApkHash`, `finalApkHash`, and `signatureBlockInfo.hash`).
 */
object XxHash64 {
    private val PRIME64_1: Long = 0x9E3779B185EBCA87UL.toLong()
    private val PRIME64_2: Long = 0xC2B2AE3D27D4EB4FUL.toLong()
    private val PRIME64_3: Long = 0x165667B19E3779F9UL.toLong()
    private val PRIME64_4: Long = 0x85EBCA77C2B2AE63UL.toLong()
    private val PRIME64_5: Long = 0x27D4EB2F165667C5UL.toLong()

    private const val STREAM_BUFFER_SIZE = 64 * 1024

    fun hashLong(data: ByteArray, offset: Int = 0, length: Int = data.size - offset, seed: Long = 0L): Long {
        val hasher = Hasher(seed)
        hasher.update(data, offset, length)
        return hasher.digestLong()
    }

    fun hash(data: ByteArray, offset: Int = 0, length: Int = data.size - offset, seed: Long = 0L): String =
        formatHex(hashLong(data, offset, length, seed))

    fun hash(input: InputStream, seed: Long = 0L): String {
        val hasher = Hasher(seed)
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) hasher.update(buffer, 0, read)
        }
        return hasher.digestHex()
    }

    fun hash(file: File, seed: Long = 0L): String =
        FileInputStream(file).use { input -> hash(input, seed) }

    fun formatHex(value: Long): String = String.format(Locale.US, "%016x", value)

    class Hasher(private val seed: Long = 0L) {
        private var v1: Long = seed + PRIME64_1 + PRIME64_2
        private var v2: Long = seed + PRIME64_2
        private var v3: Long = seed
        private var v4: Long = seed - PRIME64_1
        private var totalLength: Long = 0L
        private val memory = ByteArray(32)
        private var memSize: Int = 0

        fun update(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
            require(offset >= 0 && length >= 0 && offset <= data.size - length) {
                "Invalid range: offset=$offset, length=$length, size=${data.size}"
            }
            if (length == 0) return

            totalLength += length.toLong()
            var pos = offset
            val end = offset + length

            if (memSize + length < 32) {
                System.arraycopy(data, pos, memory, memSize, length)
                memSize += length
                return
            }

            if (memSize > 0) {
                val fill = 32 - memSize
                System.arraycopy(data, pos, memory, memSize, fill)
                v1 = round(v1, readLe64(memory, 0))
                v2 = round(v2, readLe64(memory, 8))
                v3 = round(v3, readLe64(memory, 16))
                v4 = round(v4, readLe64(memory, 24))
                pos += fill
                memSize = 0
            }

            val limit = end - 32
            while (pos <= limit) {
                v1 = round(v1, readLe64(data, pos))
                v2 = round(v2, readLe64(data, pos + 8))
                v3 = round(v3, readLe64(data, pos + 16))
                v4 = round(v4, readLe64(data, pos + 24))
                pos += 32
            }

            if (pos < end) {
                memSize = end - pos
                System.arraycopy(data, pos, memory, 0, memSize)
            }
        }

        fun digestLong(): Long {
            var h64 = if (totalLength >= 32L) {
                var acc = java.lang.Long.rotateLeft(v1, 1) +
                    java.lang.Long.rotateLeft(v2, 7) +
                    java.lang.Long.rotateLeft(v3, 12) +
                    java.lang.Long.rotateLeft(v4, 18)
                acc = mergeRound(acc, v1)
                acc = mergeRound(acc, v2)
                acc = mergeRound(acc, v3)
                acc = mergeRound(acc, v4)
                acc
            } else {
                seed + PRIME64_5
            }

            h64 += totalLength

            var pos = 0
            while (pos + 8 <= memSize) {
                val k1 = round(0L, readLe64(memory, pos))
                h64 = h64 xor k1
                h64 = java.lang.Long.rotateLeft(h64, 27) * PRIME64_1 + PRIME64_4
                pos += 8
            }

            if (pos + 4 <= memSize) {
                h64 = h64 xor (readLe32Unsigned(memory, pos) * PRIME64_1)
                h64 = java.lang.Long.rotateLeft(h64, 23) * PRIME64_2 + PRIME64_3
                pos += 4
            }

            while (pos < memSize) {
                h64 = h64 xor ((memory[pos].toLong() and 0xFFL) * PRIME64_5)
                h64 = java.lang.Long.rotateLeft(h64, 11) * PRIME64_1
                pos += 1
            }

            h64 = h64 xor (h64 ushr 33)
            h64 *= PRIME64_2
            h64 = h64 xor (h64 ushr 29)
            h64 *= PRIME64_3
            h64 = h64 xor (h64 ushr 32)
            return h64
        }

        fun digestHex(): String = formatHex(digestLong())
    }

    private fun round(acc: Long, input: Long): Long {
        var result = acc + input * PRIME64_2
        result = java.lang.Long.rotateLeft(result, 31)
        return result * PRIME64_1
    }

    private fun mergeRound(acc: Long, value: Long): Long {
        val mixed = round(0L, value)
        val xored = acc xor mixed
        return xored * PRIME64_1 + PRIME64_4
    }

    private fun readLe64(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24) or
            ((buf[offset + 4].toLong() and 0xFFL) shl 32) or
            ((buf[offset + 5].toLong() and 0xFFL) shl 40) or
            ((buf[offset + 6].toLong() and 0xFFL) shl 48) or
            ((buf[offset + 7].toLong() and 0xFFL) shl 56)

    private fun readLe32Unsigned(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
}
