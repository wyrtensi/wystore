package dev.wystore.data

import android.content.Context
import com.google.gson.Gson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Cached response for a GitHub REST API GET request.
 *
 * [statusCode] is typically `200` for cached JSON payloads or `404` for negative-cached
 * screenshot directory lookups.
 */
data class GitHubCacheEntry(
    val etag: String?,
    val body: String,
    val cachedAtMillis: Long,
    val statusCode: Int = 200
)

/**
 * Conditional HTTP cache for GitHub API responses (in-memory LRU + lightweight disk persistence
 * under `cacheDir/github_api_cache` when a directory or [Context] is supplied).
 *
 * Keyed by canonical request URL. Supports fresh TTL checks, ETag / `If-None-Match` revalidation
 * (`304 Not Modified`), and negative caching for missing screenshot directories.
 */
class GitHubApiCache(
    private val cacheDir: File? = null,
    private val maxMemoryEntries: Int = DEFAULT_MAX_MEMORY_ENTRIES,
    private val maxDiskEntries: Int = DEFAULT_MAX_DISK_ENTRIES
) {
    constructor(context: Context) : this(
        cacheDir = File((context.applicationContext ?: context).cacheDir, CACHE_DIR_NAME)
    )

    private data class StoredEntry(
        val url: String?,
        val etag: String?,
        val body: String?,
        val cachedAtMillis: Long,
        val statusCode: Int
    )

    private val lock = Any()
    private val gson = Gson()
    private val memory = object : LinkedHashMap<String, GitHubCacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GitHubCacheEntry>?): Boolean =
            size > maxMemoryEntries
    }

    fun get(url: String): GitHubCacheEntry? = synchronized(lock) {
        memory[url]?.let { return@synchronized it }
        val loaded = readFromDisk(url) ?: return@synchronized null
        memory[url] = loaded
        loaded
    }

    fun isFresh(
        entry: GitHubCacheEntry,
        freshTtlMillis: Long,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (freshTtlMillis <= 0L) return false
        val age = now - entry.cachedAtMillis
        return age >= -CLOCK_SKEW_TOLERANCE_MILLIS && age < freshTtlMillis
    }

    fun put(url: String, entry: GitHubCacheEntry) = synchronized(lock) {
        if (entry.body.length > MAX_BODY_CHARS) return@synchronized
        val normalized = entry.copy(etag = entry.etag?.trim()?.takeIf { it.isNotEmpty() })
        memory[url] = normalized
        writeToDisk(url, normalized)
    }

    /**
     * Refreshes [GitHubCacheEntry.cachedAtMillis] (and optional updated [etag]) after a
     * `304 Not Modified` revalidation without rewriting the response payload from scratch.
     */
    fun touch(
        url: String,
        now: Long = System.currentTimeMillis(),
        etag: String? = null
    ): GitHubCacheEntry? = synchronized(lock) {
        val existing = memory[url] ?: readFromDisk(url) ?: return@synchronized null
        val updated = existing.copy(
            cachedAtMillis = now,
            etag = etag?.trim()?.takeIf { it.isNotEmpty() } ?: existing.etag
        )
        memory[url] = updated
        writeToDisk(url, updated)
        updated
    }

    fun remove(url: String) = synchronized(lock) {
        memory.remove(url)
        val file = entryFile(url) ?: return@synchronized
        runCatching { file.delete() }
    }

    /**
     * Drops cached non-200 entries (such as negative-cached screenshot 404s) while preserving
     * positive ETag payloads.
     */
    fun clearNegativeEntries() = synchronized(lock) {
        val iterator = memory.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.statusCode != 200) {
                iterator.remove()
            }
        }
        val dir = cacheDir ?: return@synchronized
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return@synchronized
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(FILE_EXTENSION)) continue
            val parsed = runCatching {
                gson.fromJson(file.readText(Charsets.UTF_8), StoredEntry::class.java)
            }.getOrNull()
            if (parsed == null || parsed.statusCode != 200) {
                runCatching { file.delete() }
            }
        }
    }

    fun clear() = synchronized(lock) {
        memory.clear()
        val dir = cacheDir ?: return@synchronized
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return@synchronized
        for (file in files) {
            if (file.isFile && (file.name.endsWith(FILE_EXTENSION) || file.name.endsWith(TEMP_EXTENSION))) {
                runCatching { file.delete() }
            }
        }
    }

    private fun readFromDisk(url: String): GitHubCacheEntry? {
        val file = entryFile(url) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val stored = gson.fromJson(file.readText(Charsets.UTF_8), StoredEntry::class.java)
                ?: return null
            if (stored.url != url) return null
            val statusCode = if (stored.statusCode == 0) 200 else stored.statusCode
            GitHubCacheEntry(
                etag = stored.etag?.trim()?.takeIf { it.isNotEmpty() },
                body = stored.body.orEmpty(),
                cachedAtMillis = stored.cachedAtMillis,
                statusCode = statusCode
            )
        }.getOrNull()
    }

    private fun writeToDisk(url: String, entry: GitHubCacheEntry) {
        val dir = cacheDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, hashKey(url) + FILE_EXTENSION)
            val temp = File(dir, hashKey(url) + TEMP_EXTENSION)
            val payload = gson.toJson(
                StoredEntry(
                    url = url,
                    etag = entry.etag,
                    body = entry.body,
                    cachedAtMillis = entry.cachedAtMillis,
                    statusCode = entry.statusCode
                )
            )
            temp.writeText(payload, Charsets.UTF_8)
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            pruneDiskIfNeeded(dir)
        }
    }

    private fun pruneDiskIfNeeded(dir: File) {
        val files = dir.listFiles { file ->
            file.isFile && file.name.endsWith(FILE_EXTENSION)
        } ?: return
        if (files.size <= maxDiskEntries) return
        files.sortBy { it.lastModified() }
        val toRemove = files.size - maxDiskEntries
        for (i in 0 until toRemove) {
            runCatching { files[i].delete() }
        }
    }

    private fun entryFile(url: String): File? {
        val dir = cacheDir ?: return null
        return File(dir, hashKey(url) + FILE_EXTENSION)
    }

    private fun hashKey(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    companion object {
        const val CACHE_DIR_NAME = "github_api_cache"
        private const val FILE_EXTENSION = ".json"
        private const val TEMP_EXTENSION = ".tmp"
        private const val DEFAULT_MAX_MEMORY_ENTRIES = 200
        private const val DEFAULT_MAX_DISK_ENTRIES = 400
        private const val MAX_BODY_CHARS = 2 * 1024 * 1024
        private const val CLOCK_SKEW_TOLERANCE_MILLIS = 5_000L
        private val HEX_CHARS = "0123456789abcdef".toCharArray()

        @Volatile
        private var sharedInstance: GitHubApiCache? = null

        fun shared(context: Context): GitHubApiCache = sharedInstance ?: synchronized(this) {
            sharedInstance ?: GitHubApiCache(context.applicationContext ?: context).also {
                sharedInstance = it
            }
        }
    }
}
