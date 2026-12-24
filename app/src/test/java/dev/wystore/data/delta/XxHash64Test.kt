package dev.wystore.data.delta

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

class XxHash64Test {

    @Test
    fun matchesOfficialTestVectorsSeedZero() {
        // Official xxHash64 reference vectors (seed = 0)
        assertEquals("ef46db3751d8e999", XxHash64.hash(ByteArray(0)))
        assertEquals("d24ec4f1a98c6e5b", XxHash64.hash("a".toByteArray(StandardCharsets.US_ASCII)))
        assertEquals("44bc2cf5ad770999", XxHash64.hash("abc".toByteArray(StandardCharsets.US_ASCII)))
        assertEquals("de0327b0d25d92cc", XxHash64.hash("abcd".toByteArray(StandardCharsets.US_ASCII)))
        assertEquals(
            "5c5b90c34e376d0b",
            XxHash64.hash("0123456789abcdef".toByteArray(StandardCharsets.US_ASCII))
        )
        assertEquals(
            "fbcea83c8a378bf1",
            XxHash64.hash("Nobody inspects the spammish repetition".toByteArray(StandardCharsets.US_ASCII))
        )
        // Reference xxHash sanity test buffer (>32 bytes and edge lengths)
        assertEquals("cffa8db881bc3a3d", XxHash64.hash(buildSanityBuffer(14)))
        assertEquals("0eab543384f878ad", XxHash64.hash(buildSanityBuffer(101)))
        assertEquals("9dd507880debb03d", XxHash64.hash(buildSanityBuffer(222)))
    }

    @Test
    fun streamingAndChunkedHashingMatchesSingleShot() {
        val data = ByteArray(100_000) { i -> ((i * 73 + 19) and 0xFF).toByte() }
        val expected = XxHash64.hash(data)

        // InputStream hashing
        assertEquals(expected, XxHash64.hash(ByteArrayInputStream(data)))

        // Arbitrary irregular chunk sizes crossing 32-byte stripe boundaries
        val chunkSizes = intArrayOf(1, 2, 3, 5, 7, 13, 31, 32, 33, 64, 127, 1024, 4099)
        for (chunkSize in chunkSizes) {
            val hasher = XxHash64.Hasher()
            var offset = 0
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                hasher.update(data, offset, len)
                offset += len
            }
            assertEquals("Mismatch for chunkSize=$chunkSize", expected, hasher.digestHex())
        }
    }

    @Test
    fun hashesFileAndReturnsZeroPaddedSixteenCharLowercaseHex() {
        val temp = File.createTempFile("xxh64_test", ".bin")
        try {
            val bytes = "RuStore delta verification payload 0123456789".toByteArray(StandardCharsets.UTF_8)
            temp.writeBytes(bytes)
            val hex = XxHash64.hash(temp)
            assertEquals(16, hex.length)
            assertEquals(hex.lowercase(), hex)
            assertEquals(XxHash64.hash(bytes), hex)
        } finally {
            temp.delete()
        }
    }

    /** Standard xxHash sanity buffer generator from the official xxHash specification. */
    private fun buildSanityBuffer(length: Int): ByteArray {
        val prime32 = 2654435761L
        var byteGen = prime32
        val out = ByteArray(length)
        for (i in 0 until length) {
            out[i] = ((byteGen ushr 24) and 0xFFL).toByte()
            byteGen = (byteGen * byteGen) and 0xFFFF_FFFFL
        }
        return out
    }
}
