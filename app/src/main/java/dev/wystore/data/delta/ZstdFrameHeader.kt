package dev.wystore.data.delta

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Pure RFC 8878 Zstandard frame header reader used to inspect a delta patch's declared window size
 * before allocating native decompression memory.
 *
 * On 32-bit or low-RAM Android 9-11 devices, letting zstd-jni allocate a 512 MiB-1 GiB ring buffer
 * triggers an uncatchable LMK SIGKILL that bypasses the full-APK fallback. Reading the frame header
 * up front lets [RuStoreDeltaPatcher] reject oversized patches cleanly in Kotlin.
 */
object ZstdFrameHeader {

    private const val ZSTD_MAGIC = 0xFD2FB528L
    private const val SKIPPABLE_MAGIC_MASK = 0xFFFFFFF0L
    private const val SKIPPABLE_MAGIC_VALUE = 0x184D2A50L
    private const val MAX_SKIPPABLE_FRAMES = 8

    /**
     * Returns the window size in bytes required by the first ZSTD frame in [file], or `null` if
     * the stream does not begin with a recognizable ZSTD frame header (allowing downstream
     * decompression to report a normal format failure).
     */
    fun readWindowSize(file: File): Long? {
        if (!file.isFile) return null
        return runCatching {
            BufferedInputStream(FileInputStream(file), 256).use(::readWindowSize)
        }.getOrNull()
    }

    fun readWindowSize(input: InputStream): Long? {
        var skippedFrames = 0
        while (true) {
            val magic = readUInt32Le(input) ?: return null
            if (magic == ZSTD_MAGIC) {
                return parseStandardFrameWindowSize(input)
            }
            if ((magic and SKIPPABLE_MAGIC_MASK) == SKIPPABLE_MAGIC_VALUE &&
                skippedFrames < MAX_SKIPPABLE_FRAMES
            ) {
                val frameSize = readUInt32Le(input) ?: return null
                if (!skipExactly(input, frameSize)) return null
                skippedFrames++
                continue
            }
            return null
        }
    }

    private fun parseStandardFrameWindowSize(input: InputStream): Long? {
        val descriptor = input.read()
        if (descriptor < 0) return null

        val fcsFlag = (descriptor ushr 6) and 0x03
        val singleSegment = ((descriptor ushr 5) and 0x01) == 1
        val dictIdFlag = descriptor and 0x03

        if (!singleSegment) {
            val windowDescriptor = input.read()
            if (windowDescriptor < 0) return null
            val exponent = (windowDescriptor ushr 3) and 0x1F
            val mantissa = (windowDescriptor and 0x07).toLong()
            val windowLog = 10 + exponent
            if (windowLog >= 62) return Long.MAX_VALUE
            val windowBase = 1L shl windowLog
            val windowAdd = (windowBase ushr 3) * mantissa
            return windowBase + windowAdd
        }

        val dictIdBytes = when (dictIdFlag) {
            0 -> 0L
            1 -> 1L
            2 -> 2L
            else -> 4L
        }
        if (dictIdBytes > 0L && !skipExactly(input, dictIdBytes)) return null

        return when (fcsFlag) {
            0 -> input.read().takeIf { it >= 0 }?.toLong()
            1 -> readUInt16Le(input)?.let { it + 256L }
            2 -> readUInt32Le(input)
            else -> readUInt64Le(input)
        }
    }

    private fun readUInt16Le(input: InputStream): Long? {
        val b0 = input.read()
        val b1 = input.read()
        if (b0 < 0 || b1 < 0) return null
        return (b0.toLong() and 0xFFL) or ((b1.toLong() and 0xFFL) shl 8)
    }

    private fun readUInt32Le(input: InputStream): Long? {
        var result = 0L
        for (shift in 0 until 32 step 8) {
            val b = input.read()
            if (b < 0) return null
            result = result or ((b.toLong() and 0xFFL) shl shift)
        }
        return result
    }

    private fun readUInt64Le(input: InputStream): Long? {
        var result = 0L
        for (shift in 0 until 64 step 8) {
            val b = input.read()
            if (b < 0) return null
            result = result or ((b.toLong() and 0xFFL) shl shift)
        }
        // Negative signed long means >= 2^63; clamp to Long.MAX_VALUE so budget checks reject it.
        return if (result < 0L) Long.MAX_VALUE else result
    }

    private fun skipExactly(input: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(256)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val toRead = minOf(remaining, scratch.size.toLong()).toInt()
                val read = input.read(scratch, 0, toRead)
                if (read <= 0) return false
                remaining -= read.toLong()
            }
        }
        return true
    }
}
