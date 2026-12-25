package dev.wystore.data.library

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.wystore.data.HttpClients
import dev.wystore.data.SourceFormatException
import dev.wystore.data.withCancellableCall
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class LibraryHttpException(val status: Int) : IOException("Library HTTP $status")

/** Cache only validated documents; failed refreshes retain data and an explicit failure. */
class LibraryRepository(
    private val client: OkHttpClient,
    private val directory: File,
    private val root: HttpUrl = LibraryJson.ROOT.toHttpUrl(),
    private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
    private val now: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val DEFAULT_FRESHNESS_MILLIS = 30 * 60 * 1000L

        @Volatile private var instance: LibraryRepository? = null
        fun getInstance(context: Context): LibraryRepository = instance ?: synchronized(this) {
            instance ?: LibraryRepository(context.applicationContext).also { instance = it }
        }
    }
    private data class Snapshot(val json: String, val etag: String?, val checkedAt: Long, val generation: Long)
    private val mutex = Mutex()
    private val memory = mutableMapOf<String, Snapshot>()
    private var generation = 0L

    constructor(context: Context) : this(HttpClients.gitHub(context), File(context.filesDir, "library_catalog"))

    suspend fun catalog(forceRefresh: Boolean = false): LibraryRead<LibraryCatalog> =
        read("catalog.json", forceRefresh, LibraryJson::parseCatalog)

    suspend fun index(forceRefresh: Boolean = false): LibraryRead<LibraryIndex> =
        read("index.json", forceRefresh, LibraryJson::parseIndex)

    /** Latest successful validation timestamp of `catalog.json` or `index.json` from memory or disk cache. */
    suspend fun lastCheckedAtMillis(): Long? = withContext(Dispatchers.IO) {
        mutex.withLock {
            listOf("catalog.json", "index.json")
                .mapNotNull(::cachedCheckedAtLocked)
                .maxOrNull()
        }
    }

    private fun cachedCheckedAtLocked(path: String): Long? {
        memory[path]?.checkedAt?.takeIf { it > 0L }?.let { return it }
        val cache = File(directory, path.replace('/', '_'))
        if (!cache.exists()) return null
        return runCatching {
            JsonParser.parseString(cache.readText()).asJsonObject
                .get("checkedAt")
                ?.takeUnless { it.isJsonNull }
                ?.asLong
                ?.takeIf { it > 0L }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrNull()
    }

    suspend fun details(packageName: String, locale: String): LibraryRead<LibraryMetadata> {
        LibraryJson.requirePackage(packageName)
        // One metadata record already contains every published locale.
        return read("apps/$packageName/metadata.json", false) { LibraryJson.parseMetadata(it, packageName) }
    }

    private suspend fun <T> read(path: String, force: Boolean, parse: (String) -> T): LibraryRead<T> {
        val requestedGeneration = generation
        return withContext(Dispatchers.IO) { mutex.withLock {
            directory.mkdirs()
            val cache = File(directory, path.replace('/', '_'))
            val existing = memory[path] ?: if (cache.exists()) {
                runCatching {
                    val record = JsonParser.parseString(cache.readText()).asJsonObject
                    Snapshot(
                        json = record.get("json").asString,
                        etag = record.get("etag")?.takeUnless { it.isJsonNull }?.asString,
                        checkedAt = record.get("checkedAt").asLong,
                        generation = 0
                    ).also {
                        parse(it.json)
                        memory[path] = it
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    cache.delete()
                }.getOrNull()
            } else null
            if (existing != null && ((!force && now() - existing.checkedAt < freshnessMillis) ||
                        existing.generation > requestedGeneration)) {
                return@withLock LibraryRead(parse(existing.json), checkedAtMillis = existing.checkedAt)
            }
            try {
                val request = Request.Builder().url(root.resolve(path) ?: throw IOException("Invalid library root"))
                    .header("Cache-Control", "no-cache").apply {
                        existing?.etag?.let { header("If-None-Match", it) }
                    }.build()
                withCancellableCall(client.newCall(request)) { response ->
                    val text = when {
                        response.code == 304 -> existing?.json ?: throw IOException("304 without cached document")
                        response.isSuccessful -> response.body?.string() ?: throw IOException("Empty library response")
                        else -> throw LibraryHttpException(response.code)
                    }
                    val parsed = parse(text)
                    val next = Snapshot(text, response.header("ETag") ?: existing?.etag, now(), ++generation)
                    val record = JsonObject().apply {
                        addProperty("json", next.json); addProperty("etag", next.etag); addProperty("checkedAt", next.checkedAt)
                    }
                    val temp = File(directory, cache.name + ".tmp")
                    temp.writeText(record.toString())
                    try {
                        Files.move(temp.toPath(), cache.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(temp.toPath(), cache.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    } catch (_: UnsupportedOperationException) {
                        Files.move(temp.toPath(), cache.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                    memory[path] = next
                    LibraryRead(parsed, checkedAtMillis = next.checkedAt)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: IOException) {
                fallback(existing, error, if (error is LibraryHttpException) LibraryRefreshKind.HTTP else LibraryRefreshKind.NETWORK, parse)
            } catch (error: SourceFormatException) {
                fallback(existing, error, LibraryRefreshKind.FORMAT, parse)
            }
        } }
    }

    private fun <T> fallback(snapshot: Snapshot?, error: Exception, kind: LibraryRefreshKind, parse: (String) -> T): LibraryRead<T> {
        if (snapshot == null) throw error
        return LibraryRead(parse(snapshot.json), stale = true, error = LibraryRefreshError(kind, error), checkedAtMillis = snapshot.checkedAt)
    }
}
