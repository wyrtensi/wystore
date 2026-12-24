package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreNotFoundCacheTest {

    private class MemoryStorage : StoreNotFoundCache.Storage {
        var json: String? = null
        override fun readJson(): String? = json
        override fun writeJson(json: String) {
            this.json = json
        }
    }

    @Test
    fun cachesNotFoundUntilTtlExpires() {
        val storage = MemoryStorage()
        val ttl = 24L * 60L * 60L * 1000L
        val cache = StoreNotFoundCache(storage, ttlMillis = ttl)
        val t0 = 1_700_000_000_000L

        assertFalse(cache.isCachedNotFound("com.example.absent", now = t0))
        cache.markNotFound("com.example.absent", now = t0)

        assertTrue(cache.isCachedNotFound("com.example.absent", now = t0))
        assertTrue(cache.isCachedNotFound("com.example.absent", now = t0 + ttl - 1L))
        assertFalse(cache.isCachedNotFound("com.example.absent", now = t0 + ttl))
    }

    @Test
    fun persistsAcrossInstancesAndSupportsClearAndPrune() {
        val storage = MemoryStorage()
        val ttl = 1_000L
        val t0 = 10_000L

        val writer = StoreNotFoundCache(storage, ttlMillis = ttl)
        writer.markNotFound("com.example.first", now = t0)
        writer.markNotFound("com.example.second", now = t0 + 500L)

        // New instance backed by same persisted storage sees both entries
        val reader = StoreNotFoundCache(storage, ttlMillis = ttl)
        assertTrue(reader.isCachedNotFound("com.example.first", now = t0 + 900L))
        assertTrue(reader.isCachedNotFound("com.example.second", now = t0 + 900L))

        // Clear removes only target package
        reader.clear("com.example.second")
        assertTrue(reader.isCachedNotFound("com.example.first", now = t0 + 900L))
        assertFalse(reader.isCachedNotFound("com.example.second", now = t0 + 900L))

        // Prune removes expired entries
        reader.markNotFound("com.example.third", now = t0 + 800L)
        val removed = reader.prune(now = t0 + 1_100L)
        assertEquals(1, removed)
        assertFalse(reader.isCachedNotFound("com.example.first", now = t0 + 1_100L))
        assertTrue(reader.isCachedNotFound("com.example.third", now = t0 + 1_100L))
    }

    @Test
    fun recoversGracefullyFromCorruptPersistedJson() {
        val storage = MemoryStorage().apply { json = "{corrupt-json" }
        val cache = StoreNotFoundCache(storage)
        assertFalse(cache.isCachedNotFound("com.example.any", now = 1_000L))
        cache.markNotFound("com.example.any", now = 1_000L)
        assertTrue(cache.isCachedNotFound("com.example.any", now = 1_000L))
    }
}
