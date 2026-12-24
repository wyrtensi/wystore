package dev.wystore.data.fdroid

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.wystore.BuildConfig
import dev.wystore.data.DownloadProgress
import dev.wystore.data.HttpClients
import dev.wystore.data.InstalledApp
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * F-Droid v2 repository client with conditional HTTP caching (`ETag` / `Last-Modified`), disk
 * persistence under `cacheDir/fdroid/`, multi-repository search/category aggregation, update
 * checking, and SHA-256 verified APK downloads.
 */
class FDroidSource(
    private val client: OkHttpClient,
    private val cacheDirectory: File,
    private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
    private val failureBackoffMillis: Long = DEFAULT_FAILURE_BACKOFF_MILLIS,
    private val now: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(
        client = HttpClients.withTimeouts(context, 20, 90).newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build(),
        cacheDirectory = File(context.applicationContext.cacheDir, CACHE_SUBDIR)
    )

    private data class CachedIndex(
        val index: FDroidIndex,
        val baseUrl: String,
        val etag: String?,
        val lastModified: String?,
        val checkedAt: Long,
        val lastFailureAt: Long? = null
    )

    private data class CacheMeta(
        val baseUrl: String,
        val etag: String?,
        val lastModified: String?,
        val checkedAt: Long
    )

    private val mapMutex = Mutex()
    private val repoMutexes = mutableMapOf<String, Mutex>()
    private val memory = mutableMapOf<String, CachedIndex>()

    private suspend fun mutexFor(repoId: String): Mutex =
        mapMutex.withLock { repoMutexes.getOrPut(repoId) { Mutex() } }

    suspend fun syncRepository(
        config: FDroidRepositoryConfig,
        forceRefresh: Boolean = false
    ): FDroidIndex = withContext(Dispatchers.IO) {
        mutexFor(config.id).withLock {
            cacheDirectory.mkdirs()
            val normalizedBase = config.baseUrl.trimEnd('/')
            val nowMillis = now()
            val inMemory = memory[config.id]?.takeIf { it.baseUrl == normalizedBase }
            if (!forceRefresh && inMemory != null &&
                (isFresh(inMemory.checkedAt, nowMillis, freshnessMillis) ||
                    isInFailureBackoff(inMemory.lastFailureAt, nowMillis, failureBackoffMillis))
            ) {
                return@withLock inMemory.index
            }

            val diskMeta = readMeta(config.id)?.takeIf { it.baseUrl == normalizedBase }
            val diskFile = indexFile(config.id)
            if (!forceRefresh && inMemory == null && diskMeta != null && diskFile.isFile &&
                isFresh(diskMeta.checkedAt, nowMillis, freshnessMillis)
            ) {
                val parsed = runCatching { parseFile(diskFile, config) }.getOrNull()
                if (parsed != null) {
                    memory[config.id] = CachedIndex(parsed, normalizedBase, diskMeta.etag, diskMeta.lastModified, diskMeta.checkedAt)
                    return@withLock parsed
                }
            }

            val etag = inMemory?.etag ?: diskMeta?.etag
            val lastModified = inMemory?.lastModified ?: diskMeta?.lastModified
            val request = Request.Builder()
                .url(config.indexV2Url)
                .header("User-Agent", "WyStore/${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/json")
                .apply {
                    if (!etag.isNullOrBlank()) header("If-None-Match", etag)
                    if (!lastModified.isNullOrBlank()) header("If-Modified-Since", lastModified)
                }
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    when {
                        response.code == 304 -> {
                            val existingIndex = inMemory?.index
                                ?: diskFile.takeIf { it.isFile }?.let { parseFile(it, config) }
                                ?: throw IOException("304 Not Modified without cached F-Droid index")
                            val refreshedAt = now()
                            val newEtag = response.header("ETag") ?: etag
                            val newLastModified = response.header("Last-Modified") ?: lastModified
                            writeMeta(config.id, CacheMeta(normalizedBase, newEtag, newLastModified, refreshedAt))
                            memory[config.id] = CachedIndex(existingIndex, normalizedBase, newEtag, newLastModified, refreshedAt)
                            existingIndex
                        }
                        response.isSuccessful -> {
                            val body = response.body ?: throw IOException("Empty F-Droid index response")
                            val tempFile = File(cacheDirectory, "${safeFileId(config.id)}.index-v2.json.tmp")
                            try {
                                body.byteStream().use { input ->
                                    FileOutputStream(tempFile).use { output ->
                                        input.copyTo(output, bufferSize = 32 * 1024)
                                    }
                                }
                                val parsed = parseFile(tempFile, config)
                                replaceFile(tempFile, diskFile)
                                val checkedAt = now()
                                val newEtag = response.header("ETag")
                                val newLastModified = response.header("Last-Modified")
                                writeMeta(config.id, CacheMeta(normalizedBase, newEtag, newLastModified, checkedAt))
                                memory[config.id] = CachedIndex(parsed, normalizedBase, newEtag, newLastModified, checkedAt)
                                parsed
                            } catch (error: Throwable) {
                                tempFile.delete()
                                throw error
                            }
                        }
                        else -> throw IOException("F-Droid HTTP ${response.code}")
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                val fallback = inMemory?.index
                    ?: diskFile.takeIf { it.isFile && diskMeta != null }?.let { runCatching { parseFile(it, config) }.getOrNull() }
                if (fallback != null) {
                    // Record the failure timestamp so subsequent non-forced browse/search calls
                    // serve the stale cache instead of waking the radio on every keystroke while
                    // the device is offline or the repository is returning 5xx.
                    val preservedCheckedAt = inMemory?.checkedAt ?: diskMeta?.checkedAt ?: 0L
                    memory[config.id] = CachedIndex(
                        index = fallback,
                        baseUrl = normalizedBase,
                        etag = etag,
                        lastModified = lastModified,
                        checkedAt = preservedCheckedAt,
                        lastFailureAt = now()
                    )
                    fallback
                } else {
                    throw error
                }
            }
        }
    }

    /**
     * Loads and merges packages across all enabled repositories. When the same package exists in
     * multiple repositories, keeps the copy offering the higher latest `versionCode` (preferring
     * official F-Droid on a tie).
     */
    suspend fun loadPackages(
        repositories: List<FDroidRepositoryConfig>,
        forceRefresh: Boolean = false
    ): Map<String, FDroidPackage> = coroutineScope {
        val active = repositories.filter { it.enabled }
        if (active.isEmpty()) return@coroutineScope emptyMap()
        val results = active.map { config ->
            async { config to runCatching { syncRepository(config, forceRefresh) } }
        }.awaitAll()

        val merged = LinkedHashMap<String, FDroidPackage>()
        var firstError: Throwable? = null
        var anySucceeded = false
        for ((_, result) in results) {
            result.fold(
                onSuccess = { index ->
                    anySucceeded = true
                    for ((pkgName, candidate) in index.packages) {
                        val existing = merged[pkgName]
                        if (existing == null || shouldPrefer(candidate, existing)) {
                            merged[pkgName] = candidate
                        }
                    }
                },
                onFailure = { err -> if (firstError == null) firstError = err }
            )
        }
        if (!anySucceeded && firstError != null) throw firstError!!
        merged
    }

    suspend fun search(
        query: String,
        repositories: List<FDroidRepositoryConfig>,
        category: String? = null,
        locale: String = "en-US",
        limit: Int = 60
    ): List<FDroidPackage> {
        val needle = query.trim().lowercase()
        val categoryNeedle = category?.trim()?.takeIf { it.isNotEmpty() }
        if (needle.isEmpty() && categoryNeedle == null) return emptyList()
        val packages = loadPackages(repositories)
        return packages.values
            .asSequence()
            .filter { pkg ->
                categoryNeedle == null || pkg.categories.any { it.equals(categoryNeedle, ignoreCase = true) }
            }
            .mapNotNull { pkg ->
                if (needle.isEmpty()) {
                    pkg to 0
                } else {
                    val rank = matchRank(pkg, needle, locale)
                    if (rank == Int.MAX_VALUE) null else pkg to rank
                }
            }
            .sortedWith(
                compareBy<Pair<FDroidPackage, Int>> { it.second }
                    .thenByDescending { it.first.lastUpdatedMillis }
                    .thenBy { it.first.localizedName(locale).lowercase() }
            )
            .take(limit.coerceAtLeast(1))
            .map { it.first }
            .toList()
    }

    fun categoriesFrom(packages: Map<String, FDroidPackage>): List<FDroidCategorySummary> {
        val counts = LinkedHashMap<String, Int>()
        for (pkg in packages.values) {
            for (cat in pkg.categories.distinct()) {
                counts[cat] = (counts[cat] ?: 0) + 1
            }
        }
        return counts.entries
            .map { FDroidCategorySummary(id = it.key, count = it.value) }
            .sortedWith(compareByDescending<FDroidCategorySummary> { it.count }.thenBy { it.id.lowercase() })
    }

    suspend fun categories(repositories: List<FDroidRepositoryConfig>): List<FDroidCategorySummary> =
        categoriesFrom(loadPackages(repositories))

    suspend fun details(
        packageName: String,
        repositories: List<FDroidRepositoryConfig>
    ): FDroidPackage? = loadPackages(repositories)[packageName]

    suspend fun checkUpdates(
        installed: List<InstalledApp>,
        repositories: List<FDroidRepositoryConfig>,
        device: FDroidDeviceProfile = FDroidDeviceProfile.current()
    ): List<FDroidUpdateCandidate> {
        if (installed.isEmpty()) return emptyList()
        val packages = loadPackages(repositories)
        return FDroidVersionPolicy.findUpdates(packages, installed, device)
    }

    /**
     * Downloads [version] of [pkg] into [destinationDir], reporting progress and verifying the
     * streamed SHA-256 against [FDroidVersion.sha256] before committing the final APK file.
     */
    suspend fun downloadApk(
        pkg: FDroidPackage,
        version: FDroidVersion,
        destinationDir: File,
        onProgress: suspend (DownloadProgress) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val expectedSha = version.sha256.trim().lowercase()
        if (!FDroidVersionPolicy.isValidSha256(expectedSha)) {
            throw SourceFormatException(SourceError.ARTIFACT_INTEGRITY_MISMATCH, "Invalid expected SHA-256")
        }
        val apkUrl = FDroidRepositoryUrlPolicy.resolveRelativeUrl(pkg.repoBaseUrl, version.fileName)
        destinationDir.mkdirs()
        val destination = File(destinationDir, "${safeFileId(pkg.packageName)}_${version.versionCode}.apk")
        val temporary = File(destinationDir, "${safeFileId(pkg.packageName)}_${version.versionCode}.apk.part")

        if (destination.isFile && sha256Of(destination) == expectedSha) {
            val size = destination.length()
            onProgress(DownloadProgress(size, size, 1, 1, 0L, 0L))
            return@withContext destination
        }

        val request = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "WyStore/${BuildConfig.VERSION_NAME}")
            .build()
        val expectedHost = runCatching { URI(pkg.repoBaseUrl).host?.lowercase() }.getOrNull()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw SourceFormatException(SourceError.DOWNLOAD_FAILED, "F-Droid APK HTTP ${response.code}")
                }
                val finalScheme = response.request.url.scheme.lowercase()
                val initialScheme = runCatching { URI(pkg.repoBaseUrl).scheme?.lowercase() }.getOrNull()
                if (initialScheme == "https" && finalScheme != "https") {
                    throw SourceFormatException(SourceError.UNTRUSTED_HOST, "Downgraded redirect scheme: $finalScheme")
                }
                val body = response.body
                    ?: throw SourceFormatException(SourceError.DOWNLOAD_FAILED, "Empty F-Droid APK body")
                val declared = body.contentLength()
                val totalExpected = when {
                    version.sizeBytes > 0L -> version.sizeBytes
                    declared > 0L -> declared
                    else -> 0L
                }
                if (version.sizeBytes > MAX_APK_BYTES || declared > MAX_APK_BYTES) {
                    throw SourceFormatException(SourceError.ARTIFACT_TOO_LARGE, "APK exceeds size limit")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportedAt = System.nanoTime()
                var lastSampleBytes = 0L
                body.byteStream().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloaded += count
                            if (downloaded > MAX_APK_BYTES) {
                                throw SourceFormatException(SourceError.ARTIFACT_TOO_LARGE, "APK exceeded $MAX_APK_BYTES bytes")
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val currentNanos = System.nanoTime()
                            if (currentNanos - lastReportedAt >= PROGRESS_INTERVAL_NANOS ||
                                (totalExpected > 0L && downloaded >= totalExpected)
                            ) {
                                val elapsed = (currentNanos - lastReportedAt).coerceAtLeast(1L)
                                val speed = ((downloaded - lastSampleBytes) * 1_000_000_000L / elapsed).coerceAtLeast(0L)
                                val eta = if (speed > 0L && totalExpected > 0L) {
                                    ((totalExpected - downloaded).coerceAtLeast(0L) + speed - 1L) / speed
                                } else null
                                onProgress(DownloadProgress(downloaded, totalExpected, 1, 1, speed, eta))
                                lastReportedAt = currentNanos
                                lastSampleBytes = downloaded
                            }
                        }
                    }
                }
                if (version.sizeBytes > 0L && downloaded != version.sizeBytes) {
                    throw SourceFormatException(
                        SourceError.ARTIFACT_SIZE_MISMATCH,
                        "F-Droid APK size mismatch from $expectedHost: got $downloaded, expected ${version.sizeBytes}"
                    )
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (actualSha != expectedSha) {
                    throw SourceFormatException(
                        SourceError.ARTIFACT_INTEGRITY_MISMATCH,
                        "F-Droid APK SHA-256 mismatch: expected $expectedSha, got $actualSha"
                    )
                }
                replaceFile(temporary, destination)
                onProgress(DownloadProgress(downloaded, totalExpected.coerceAtLeast(downloaded), 1, 1, 0L, 0L))
                destination
            }
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    suspend fun clearCache(repoId: String? = null) = withContext(Dispatchers.IO) {
        if (repoId == null) {
            mapMutex.withLock { memory.clear() }
            cacheDirectory.listFiles()?.forEach { it.delete() }
        } else {
            mutexFor(repoId).withLock {
                memory.remove(repoId)
                indexFile(repoId).delete()
                metaFile(repoId).delete()
            }
        }
    }

    private fun parseFile(file: File, config: FDroidRepositoryConfig): FDroidIndex =
        file.inputStream().use { input ->
            FDroidIndexParser.parseStream(input, config.id, config.name, config.baseUrl)
        }

    private fun shouldPrefer(candidate: FDroidPackage, existing: FDroidPackage): Boolean {
        val candidateCode = candidate.versions.maxOfOrNull { it.versionCode } ?: 0L
        val existingCode = existing.versions.maxOfOrNull { it.versionCode } ?: 0L
        if (candidateCode != existingCode) return candidateCode > existingCode
        return candidate.repoId == FDroidRepositories.OFFICIAL_ID && existing.repoId != FDroidRepositories.OFFICIAL_ID
    }

    private fun matchRank(pkg: FDroidPackage, needle: String, locale: String): Int {
        if (pkg.packageName.equals(needle, ignoreCase = true)) return 0
        val localizedName = pkg.localizedName(locale).lowercase()
        val englishName = pkg.name.resolve("en-US")?.lowercase().orEmpty()
        if (localizedName == needle || englishName == needle) return 1
        if (localizedName.startsWith(needle) || englishName.startsWith(needle)) return 2
        if (localizedName.contains(needle) || englishName.contains(needle) ||
            pkg.name.allValues().any { it.contains(needle, ignoreCase = true) }
        ) return 3
        if (pkg.packageName.contains(needle, ignoreCase = true)) return 4
        if (pkg.localizedSummary(locale).contains(needle, ignoreCase = true) ||
            pkg.summary.allValues().any { it.contains(needle, ignoreCase = true) } ||
            pkg.authorName?.contains(needle, ignoreCase = true) == true
        ) return 5
        if (pkg.categories.any { it.contains(needle, ignoreCase = true) }) return 6
        if (pkg.localizedDescription(locale).contains(needle, ignoreCase = true) ||
            pkg.description.allValues().any { it.contains(needle, ignoreCase = true) }
        ) return 7
        return Int.MAX_VALUE
    }

    private fun indexFile(repoId: String): File = File(cacheDirectory, "${safeFileId(repoId)}.index-v2.json")
    private fun metaFile(repoId: String): File = File(cacheDirectory, "${safeFileId(repoId)}.meta.json")

    private fun readMeta(repoId: String): CacheMeta? {
        val file = metaFile(repoId)
        if (!file.isFile) return null
        return runCatching {
            val obj = JsonParser.parseString(file.readText()).asJsonObject
            CacheMeta(
                baseUrl = obj.get("baseUrl").asString,
                etag = obj.get("etag")?.takeUnless { it.isJsonNull }?.asString,
                lastModified = obj.get("lastModified")?.takeUnless { it.isJsonNull }?.asString,
                checkedAt = obj.get("checkedAt").asLong
            )
        }.getOrNull()
    }

    private fun writeMeta(repoId: String, meta: CacheMeta) {
        val obj = JsonObject().apply {
            addProperty("baseUrl", meta.baseUrl)
            if (meta.etag != null) addProperty("etag", meta.etag)
            if (meta.lastModified != null) addProperty("lastModified", meta.lastModified)
            addProperty("checkedAt", meta.checkedAt)
        }
        val target = metaFile(repoId)
        val temp = File(cacheDirectory, "${target.name}.tmp")
        temp.writeText(obj.toString())
        replaceFile(temp, target)
    }

    private fun replaceFile(source: File, target: File) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun safeFileId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_.-]"), "_")

    companion object {
        const val CACHE_SUBDIR = "fdroid"
        val DEFAULT_FRESHNESS_MILLIS = TimeUnit.HOURS.toMillis(6)
        val DEFAULT_FAILURE_BACKOFF_MILLIS = TimeUnit.MINUTES.toMillis(15)
        private const val MAX_APK_BYTES = 1_073_741_824L
        private const val PROGRESS_INTERVAL_NANOS = 250_000_000L

        @Volatile
        private var instance: FDroidSource? = null

        /**
         * Process-wide instance so ViewModel, update checks, and download workers share the
         * parsed multi-MB in-memory index cache and per-repository sync mutexes.
         */
        fun getInstance(context: Context): FDroidSource =
            instance ?: synchronized(this) {
                instance ?: FDroidSource(context.applicationContext).also { instance = it }
            }

        /**
         * True when [checkedAtMillis] is within [freshnessMillis] of [nowMillis]. Rejects negative
         * deltas so a clock moving backwards cannot pin a stale cache indefinitely.
         */
        fun isFresh(checkedAtMillis: Long, nowMillis: Long, freshnessMillis: Long): Boolean =
            freshnessMillis > 0L && nowMillis >= checkedAtMillis && (nowMillis - checkedAtMillis) < freshnessMillis

        /**
         * True while a recent network failure is still within its cooldown window so non-forced
         * browse/search calls reuse the stale cache instead of repeatedly waking the radio.
         */
        fun isInFailureBackoff(failedAtMillis: Long?, nowMillis: Long, backoffMillis: Long): Boolean =
            failedAtMillis != null && backoffMillis > 0L && nowMillis >= failedAtMillis &&
                (nowMillis - failedAtMillis) < backoffMillis
    }
}
