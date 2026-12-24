package dev.wystore.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Persisted TTL cache of package names for which RuStore returned HTTP 404.
 *
 * Avoids repeating hopeless per-app RuStore lookups on every background check while still retrying
 * automatically once the TTL expires (default 24 hours) or when a user triggers an explicit
 * single-app check. Only genuine 404 / not-found answers are cached; transient network errors,
 * rate limits (429), and server errors (5xx) are never cached.
 */
class StoreNotFoundCache(
    private val storage: Storage,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS
) {
    constructor(context: Context, ttlMillis: Long = DEFAULT_TTL_MILLIS) : this(
        storage = SharedPrefsStorage(context),
        ttlMillis = ttlMillis
    )

    interface Storage {
        fun readJson(): String?
        fun writeJson(json: String)
    }

    private val lock = Any()
    private val gson = Gson()
    private val mapType = object : TypeToken<MutableMap<String, Long>>() {}.type

    fun isCachedNotFound(packageName: String, now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val entries = load()
        val cachedAt = entries[packageName] ?: return@synchronized false
        !isExpired(cachedAt, now)
    }

    fun markNotFound(packageName: String, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val entries = load()
        pruneInPlace(entries, now)
        entries[packageName] = now
        save(entries)
    }

    fun clear(packageName: String) = synchronized(lock) {
        val entries = load()
        if (entries.remove(packageName) != null) {
            save(entries)
        }
    }

    fun prune(now: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val entries = load()
        val removed = pruneInPlace(entries, now)
        if (removed > 0) save(entries)
        removed
    }

    fun cachedPackages(now: Long = System.currentTimeMillis()): Set<String> = synchronized(lock) {
        load().filterValues { !isExpired(it, now) }.keys.toSet()
    }

    private fun isExpired(cachedAt: Long, now: Long): Boolean =
        now - cachedAt >= ttlMillis || now < cachedAt - CLOCK_SKEW_TOLERANCE_MILLIS

    private fun pruneInPlace(entries: MutableMap<String, Long>, now: Long): Int {
        var removed = 0
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (isExpired(entry.value, now)) {
                iterator.remove()
                removed++
            }
        }
        return removed
    }

    private fun load(): MutableMap<String, Long> {
        val raw = storage.readJson() ?: return LinkedHashMap()
        return runCatching {
            val parsed: MutableMap<String, Long>? = gson.fromJson(raw, mapType)
            if (parsed != null) LinkedHashMap(parsed) else LinkedHashMap()
        }.getOrElse { LinkedHashMap() }
    }

    private fun save(entries: Map<String, Long>) {
        storage.writeJson(gson.toJson(entries))
    }

    private class SharedPrefsStorage(context: Context) : Storage {
        private val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        override fun readJson(): String? = prefs.getString(KEY_ENTRIES, null)

        override fun writeJson(json: String) {
            // commit() rather than apply(): background workers can exit immediately after saving.
            prefs.edit().putString(KEY_ENTRIES, json).commit()
        }
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 24L * 60L * 60L * 1000L
        private const val CLOCK_SKEW_TOLERANCE_MILLIS = 60L * 60L * 1000L
        private const val PREFS_NAME = "wystore_not_found_cache"
        private const val KEY_ENTRIES = "rustore_not_found_v1"
    }
}
