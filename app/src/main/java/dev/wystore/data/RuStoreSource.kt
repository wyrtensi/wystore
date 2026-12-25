package dev.wystore.data

import android.content.Context
import android.os.Build
import dev.wystore.BuildConfig
import dev.wystore.data.delta.NormalizedApkInputStream
import dev.wystore.data.delta.RuStoreBatchUpdate
import dev.wystore.data.delta.RuStoreDeltaInfo
import dev.wystore.data.delta.RuStoreDownloadFileInfo
import dev.wystore.data.delta.RuStoreDownloadOption
import dev.wystore.data.delta.RuStoreDownloadPlan
import dev.wystore.data.delta.RuStoreSignatureBlockInfo
import dev.wystore.data.delta.RuStoreSuggestion
import dev.wystore.data.delta.XxHash64
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class RuStoreSource(context: Context) : StoreSource {
    private val appContext = context.applicationContext
    private val density = context.resources.displayMetrics.densityDpi
    private val repository = StoreRepository(context)
    // Process-wide, so browsing the catalogue reuses one connection instead of opening a TLS
    // session per ViewModel and per worker that happens to construct a source.
    private val client = HttpClients.ruStore(context)
    private val versionSync = RuStoreVersionSync(appContext, repository)
    private val apiClient = RuStoreApiClient(client) { force -> versionSync.currentVersionCode(force) }
    private val deviceTraits by lazy { dev.wystore.device.DeviceTraits.read(appContext) }
    private val backend = RuStoreBackendClient(
        apiClient = apiClient,
        apiBaseUrl = "https://backapi.rustore.ru",
        userAgent = "WyStore/${BuildConfig.VERSION_NAME}",
        cataloguesProvider = ::catalogues,
        densityDpi = density,
        sdkVersion = Build.VERSION.SDK_INT,
        supportedAbis = Build.SUPPORTED_ABIS.toList(),
        supportedLocalesProvider = { RuStoreDeviceSpec.systemLocales() },
        sessionsRefusedProvider = ::sessionsRefusedForCurrentMode,
        mobileServicesProvider = ::mobileServices,
        onV5Fallback = { packageName, error ->
            val reason = RuStoreBackendClient.formatV5FailureReason(error)
            runCatching {
                android.util.Log.w("RuStoreSource", "v5 download-link failed for $packageName; falling back to v2: $reason")
            }
            runCatching {
                EventLog(appContext).record(
                    packageName = packageName,
                    code = EVENT_V5_FALLBACK,
                    detail = reason
                )
            }
        }
    )

    private fun sessionsRefusedForCurrentMode(): Boolean {
        val settings = repository.settings()
        return shouldRequestWithoutSplitsForSessionRefusal(
            preferredInstallMethod = settings.preferredInstallMethod,
            rootSilentInstallEnabled = settings.rootSilentInstallEnabled,
            sessionsRefused = dev.wystore.updates.SessionInstallSupport(appContext).sessionsRefused()
        )
    }

    private fun mobileServices(): List<String> = buildList {
        if (InstalledPackageLookup.isInstalled(appContext.packageManager, "com.google.android.gms")) {
            add("GMS")
        }
        if (InstalledPackageLookup.isInstalled(appContext.packageManager, "com.huawei.hwid")) {
            add("HMS")
        }
    }

    /**
     * Read per request rather than once: the source is a process-wide singleton, and a change of
     * the device type in Settings has to reach the next request, not the next launch.
     */
    private fun catalogues(): List<RuStoreCatalogPolicy.Catalog> = RuStoreCatalogPolicy.catalogues(
        dev.wystore.device.DeviceProfilePolicy.resolve(repository.settings().deviceType, deviceTraits)
    )

    companion object {
        const val EVENT_V5_FALLBACK = "RUSTORE_V5_FALLBACK"

        @Volatile
        private var instance: RuStoreSource? = null

        /**
         * The shared source. Constructing one is cheap on its own, but each instance pulls in a
         * [StoreRepository] and an HTTP client, and ViewModels and workers were each making their
         * own; sharing keeps one warm connection and one settings read for the whole process.
         */
        fun getInstance(context: Context): RuStoreSource = instance ?: synchronized(this) {
            instance ?: RuStoreSource(context.applicationContext).also { instance = it }
        }

        /**
         * Only Standard session installs are affected by ROM session-install refusal; Shizuku and
         * Root install split APKs through privileged shell sessions and must not be forced onto
         * whole-APK `withoutSplits = true` payloads.
         */
        internal fun shouldRequestWithoutSplitsForSessionRefusal(
            preferredInstallMethod: dev.wystore.updates.PreferredInstallMethod,
            rootSilentInstallEnabled: Boolean,
            sessionsRefused: Boolean
        ): Boolean =
            sessionsRefused &&
                preferredInstallMethod == dev.wystore.updates.PreferredInstallMethod.STANDARD &&
                !rootSilentInstallEnabled
    }

    override suspend fun search(query: String, page: Int): SearchPage = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val route = if (page <= 1) "catalog/search?query=$encoded" else "catalog/search/page-$page?query=$encoded"
        val html = getText("https://www.rustore.ru/$route")
        RustoreHtmlParser.parseSearchPage(html, page)
    }

    suspend fun searchSuggest(query: String): List<RuStoreSuggestion> = withContext(Dispatchers.IO) {
        backend.searchSuggest(query)
    }

    suspend fun versionHistory(appId: Long, page: Int = 0, pageSize: Int = 10): List<AppChangelog> =
        withContext(Dispatchers.IO) {
            backend.versionHistory(appId, page, pageSize)
        }

    suspend fun checkBatchUpdates(installedVersions: Map<String, Long>): List<RuStoreBatchUpdate> =
        withContext(Dispatchers.IO) {
            backend.checkBatchUpdates(installedVersions)
        }

    suspend fun batchStoreApps(packageNames: List<String>): List<StoreApp> =
        withContext(Dispatchers.IO) {
            backend.batchStoreApps(packageNames)
        }

    override suspend fun details(packageName: String, includeReviews: Boolean): StoreApp = withContext(Dispatchers.IO) {
        val validPackageName = PackageNameValidator.requireValid(packageName)
        val app = backend.overallInfo(validPackageName)
        if (!includeReviews) {
            app
        } else {
            // One fetch feeds both reviews and the changelog.
            val page = runCatching { getText("https://www.rustore.ru/catalog/app/$validPackageName") }
            app.copy(
                reviews = page.mapCatching { RustoreHtmlParser.parseReviews(it) }
                    .getOrDefault(emptyList()),
                changelog = page.mapCatching { RustoreHtmlParser.parseChangelog(it) }.getOrNull()
            )
        }
    }

    override suspend fun resolveArtifacts(app: StoreApp): List<DownloadArtifact> =
        resolveArtifacts(app, forceWithoutSplits = false)

    suspend fun resolveArtifacts(app: StoreApp, forceWithoutSplits: Boolean): List<DownloadArtifact> =
        withContext(Dispatchers.IO) {
            backend.resolveArtifactsV2(app, forceWithoutSplits)
        }

    suspend fun resolveDownloadPlan(
        app: StoreApp,
        forceWithoutSplits: Boolean = false,
        installedApkPaths: List<String> = emptyList(),
        existingVersionCode: Long? = null,
        installedSignatureFingerprints: List<String> = emptyList(),
        installedBaseNormHash: String? = null,
        installedSplitNormHashes: List<String> = emptyList()
    ): RuStoreDownloadPlan = withContext(Dispatchers.IO) {
        backend.resolveDownloadPlan(
            app = app,
            forceWithoutSplits = forceWithoutSplits,
            installedApkPaths = installedApkPaths,
            existingVersionCode = existingVersionCode,
            installedSignatureFingerprints = installedSignatureFingerprints,
            installedBaseNormHash = installedBaseNormHash,
            installedSplitNormHashes = installedSplitNormHashes
        )
    }

    override suspend fun categories(): List<StoreCategory> = withContext(Dispatchers.IO) {
        RustoreHtmlParser.parseCategories(getText("https://www.rustore.ru/catalog"))
    }

    /**
     * The app page embeds a fixed five reviews, which is why "show more" had nothing to show. The
     * source publishes the rest on a page of their own, in the same embedded format.
     */
    override suspend fun reviews(packageName: String): List<StoreReview> = withContext(Dispatchers.IO) {
        val validPackageName = PackageNameValidator.requireValid(packageName)
        RustoreHtmlParser.parseReviews(
            getText("https://www.rustore.ru/catalog/app/$validPackageName/reviews")
        )
    }

    override suspend fun catalog(slug: String, page: Int): CatalogPage = withContext(Dispatchers.IO) {
        val section = CatalogSlugPolicy.requireValid(slug)
        val base = if (section.isEmpty()) "catalog" else "catalog/$section"
        val route = if (page <= 1) base else "$base/page-$page"
        RustoreHtmlParser.parseCatalogPage(getText("https://www.rustore.ru/$route"), section, page)
    }

    private suspend fun getText(url: String): String {
        val isApi = java.net.URI(url).host == "backapi.rustore.ru"
        return withRateLimitRetries(
            execute = { onResponse ->
                if (isApi) {
                    apiClient.executeCancellable(
                        catalogues = catalogues(),
                        request = { versionCode ->
                            Request.Builder()
                                .url(url)
                                .header("Accept", "application/json")
                                .header("User-Agent", "WyStore/${BuildConfig.VERSION_NAME}")
                                .header("ruStoreVerCode", versionCode.toString())
                        },
                        block = onResponse
                    )
                } else {
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", "WyStore/${BuildConfig.VERSION_NAME}")
                        .build()
                    withCancellableCall(client.newCall(request), onResponse)
                }
            },
            consume = { response ->
                if (!response.isSuccessful) {
                    // 4xx is an answer about this request - most often a package the store does not
                    // carry - and waiting changes nothing. 429 is the exception: it is about pace, and
                    // reading it as "not found" reported apps as gone from the store.
                    throw SourceFormatException(RuStoreRateLimitPolicy.errorFor(response.code), "RuStore HTTP ${response.code}")
                }
                response.body?.string() ?: throw SourceFormatException(SourceError.RUSTORE_EMPTY_RESPONSE, "Empty response body")
            }
        )
    }
}

/**
 * Pure-JVM HTTP client for RuStore's JSON backend endpoints so every request/response contract
 * (v5 download-link with delta, v2 fallback, search suggest, version history, batch update checks,
 * and batch showcase metadata) can be exercised directly against MockWebServer in unit tests.
 */
internal class RuStoreBackendClient(
    private val apiClient: RuStoreApiClient,
    private val apiBaseUrl: String = "https://backapi.rustore.ru",
    private val userAgent: String = "WyStore/${BuildConfig.VERSION_NAME}",
    private val cataloguesProvider: () -> List<RuStoreCatalogPolicy.Catalog> = { listOf(RuStoreCatalogPolicy.Catalog.PHONE) },
    private val densityDpi: Int = 440,
    private val sdkVersion: Int = 34,
    private val supportedAbis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
    private val supportedLocalesProvider: () -> List<String> = { listOf("ru-RU") },
    private val sessionsRefusedProvider: () -> Boolean = { false },
    private val mobileServicesProvider: () -> List<String> = { listOf("GMS") },
    private val onV5Fallback: (packageName: String, error: Throwable) -> Unit = { _, _ -> }
) {
    private val base = apiBaseUrl.trimEnd('/')

    suspend fun overallInfo(packageName: String): StoreApp {
        val validPackageName = PackageNameValidator.requireValid(packageName)
        val root = parseObject(getApiText("$base/applicationData/overallInfo/$validPackageName"))
        val body = root.requiredObject("body")
        return body.toStoreApp().also {
            if (it.packageName != validPackageName) {
                throw SourceFormatException(SourceError.WRONG_PACKAGE, "Overview returned another package")
            }
        }
    }

    suspend fun resolveArtifactsV2(app: StoreApp, forceWithoutSplits: Boolean): List<DownloadArtifact> {
        PackageNameValidator.requireValid(app.packageName)
        AndroidSdkCompatibility.requireSupported(app.minSdkVersion, sdkVersion)
        val appId = app.appId.takeIf { app.source == ManagedSource.RUSTORE }
            ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing RuStore application identity")
        val payload = JsonObject().apply {
            addProperty("appId", appId)
            addProperty("firstInstall", true)
            addProperty("screenDensity", densityDpi)
            addProperty("sdkVersion", sdkVersion)
            // Split parts need an installer session. A device whose firmware refuses sessions
            // installs through the system installer, which takes one file, so it gets the whole
            // APK the source also publishes - larger, and the only thing that device can install.
            // Callers can also force the whole APK as a fallback if a split CDN artifact is missing.
            addProperty("withoutSplits", forceWithoutSplits || sessionsRefusedProvider())
            add("supportedAbis", JsonArray().apply { supportedAbis.forEach { add(it) } })
            add("supportedLocales", JsonArray().apply { supportedLocalesProvider().forEach { add(it) } })
        }
        val root = postApiJsonObject(
            url = "$base/applicationData/v2/download-link",
            payload = payload.toString(),
            errorOnHttpFailure = SourceError.RUSTORE_NO_DOWNLOAD_LINK,
            failurePrefix = "download-link"
        )
        val urls = root.requiredObject("body").getAsJsonArray("downloadUrls")
            ?: throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "downloadUrls missing")
        return urls.map { item ->
            val objectItem = item.asJsonObject
            val url = objectItem.string("url")
                ?: throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "Artifact without url")
            val size = objectItem.long("size")?.takeIf { it > 0L } ?: 0L
            DownloadArtifact(url, size, objectItem.string("hash"))
        }.also {
            if (it.isEmpty()) {
                throw SourceFormatException(
                    SourceError.RUSTORE_NO_DOWNLOAD_LINK,
                    "No APK for ${AndroidSdkCompatibility.label(sdkVersion)} " +
                        "and ABIs ${supportedAbis.joinToString()}"
                )
            }
        }
    }

    suspend fun resolveDownloadPlan(
        app: StoreApp,
        forceWithoutSplits: Boolean = false,
        installedApkPaths: List<String> = emptyList(),
        existingVersionCode: Long? = null,
        installedSignatureFingerprints: List<String> = emptyList(),
        installedBaseNormHash: String? = null,
        installedSplitNormHashes: List<String> = emptyList()
    ): RuStoreDownloadPlan {
        PackageNameValidator.requireValid(app.packageName)
        AndroidSdkCompatibility.requireSupported(app.minSdkVersion, sdkVersion)
        val appId = app.appId.takeIf { app.source == ManagedSource.RUSTORE }
            ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing RuStore application identity")

        var v5Failure: Throwable? = null
        val v5Result = try {
            resolveDownloadPlanV5(
                appId = appId,
                fallbackVersionCode = app.versionCode,
                forceWithoutSplits = forceWithoutSplits,
                installedApkPaths = installedApkPaths,
                existingVersionCode = existingVersionCode,
                installedSignatureFingerprints = installedSignatureFingerprints,
                installedBaseNormHash = installedBaseNormHash,
                installedSplitNormHashes = installedSplitNormHashes
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            v5Failure = error
            null
        }
        if (v5Result != null) return v5Result

        val fallbackReason = v5Failure?.let(::formatV5FailureReason)
        v5Failure?.let { error ->
            runCatching { onV5Fallback(app.packageName, error) }
        }
        val v2Artifacts = resolveArtifactsV2(app, forceWithoutSplits)
        return RuStoreDownloadPlan(
            appId = appId,
            versionCode = app.versionCode,
            versionId = app.sourceVersionId,
            downloads = v2Artifacts.map { artifact ->
                RuStoreDownloadOption(
                    fileInfo = RuStoreDownloadFileInfo(
                        url = artifact.url,
                        size = artifact.sizeBytes,
                        hash = artifact.sourceHash
                    )
                )
            },
            fromV5 = false,
            v5FallbackReason = fallbackReason
        )
    }

    private suspend fun resolveDownloadPlanV5(
        appId: Long,
        fallbackVersionCode: Long,
        forceWithoutSplits: Boolean,
        installedApkPaths: List<String>,
        existingVersionCode: Long?,
        installedSignatureFingerprints: List<String>,
        installedBaseNormHash: String? = null,
        installedSplitNormHashes: List<String> = emptyList()
    ): RuStoreDownloadPlan {
        val withoutSplits = forceWithoutSplits || sessionsRefusedProvider()
        val payload = JsonObject().apply {
            addProperty("appId", appId)
            addProperty("firstInstall", existingVersionCode == null)
            add("mobileServices", JsonArray().apply { mobileServicesProvider().forEach { add(it) } })
            add("supportedAbis", JsonArray().apply { supportedAbis.forEach { add(it) } })
            addProperty("screenDensity", densityDpi)
            add("supportedLocales", JsonArray().apply { supportedLocalesProvider().forEach { add(it) } })
            addProperty("sdkVersion", sdkVersion)
            addProperty("withoutSplits", withoutSplits)
            if (existingVersionCode != null) {
                addProperty("existingVersionCode", existingVersionCode)
                val usePrecomputed = !installedBaseNormHash.isNullOrBlank() || installedSplitNormHashes.isNotEmpty()
                val apkFiles = if (usePrecomputed) {
                    emptyList()
                } else {
                    installedApkPaths.map(::File).filter { it.isFile && it.canRead() }
                }
                val baseHash = if (usePrecomputed) {
                    installedBaseNormHash?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                } else {
                    apkFiles.firstOrNull()?.let { file ->
                        runCatching { NormalizedApkInputStream(file).use { XxHash64.hash(it) } }.getOrNull()
                    }
                }
                if (!baseHash.isNullOrBlank()) {
                    addProperty("baseApkHash", baseHash)
                }
                val splitHashes = if (usePrecomputed) {
                    installedSplitNormHashes.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                } else {
                    apkFiles.drop(1).mapNotNull { file ->
                        runCatching { NormalizedApkInputStream(file).use { XxHash64.hash(it) } }.getOrNull()
                    }
                }
                if (splitHashes.isNotEmpty()) {
                    add("splitApkHashes", JsonArray().apply { splitHashes.forEach { add(it) } })
                }
                val fingerprints = installedSignatureFingerprints
                    .map { it.replace(":", "").trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                if (fingerprints.isNotEmpty()) {
                    add("signatureFingerprints", JsonArray().apply { fingerprints.forEach { add(it) } })
                }
            }
        }

        val rawRoot = postApiJsonObject(
            url = "$base/v5/showcase/apps/download-link",
            payload = payload.toString(),
            errorOnHttpFailure = SourceError.RUSTORE_NO_DOWNLOAD_LINK,
            failurePrefix = "v5 download-link"
        )
        // Production v5 returns a top-level object without a `body` envelope, while still
        // tolerating an envelope if a proxy or future version wraps it.
        val container = rawRoot.get("body")?.takeIf { it.isJsonObject }?.asJsonObject ?: rawRoot
        val downloadsArray = container.getAsJsonArray("downloads")
            ?: throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "v5 downloads missing")

        val options = downloadsArray.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val fileObj = obj.get("fileInfo")?.takeIf { it.isJsonObject }?.asJsonObject
                ?: throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "v5 fileInfo missing")
            val url = fileObj.string("url")
                ?: throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "v5 fileInfo url missing")
            val fileInfo = RuStoreDownloadFileInfo(
                url = url,
                size = fileObj.long("size")?.takeIf { it > 0L } ?: 0L,
                hash = fileObj.string("hash")
            )
            val deltaInfo = obj.get("deltaInfo")?.takeIf { it.isJsonObject }?.asJsonObject?.let { delta ->
                val deltaUrl = delta.string("url")
                val algorithm = delta.string("algorithm")
                if (deltaUrl.isNullOrBlank() || algorithm.isNullOrBlank()) {
                    null
                } else {
                    RuStoreDeltaInfo(
                        url = deltaUrl,
                        size = delta.long("size")?.takeIf { it > 0L } ?: 0L,
                        hash = delta.string("hash"),
                        algorithm = algorithm,
                        finalApkHash = delta.string("finalApkHash"),
                        normApkHash = delta.string("normApkHash")
                    )
                }
            }
            val sigInfo = obj.get("signatureBlockInfo")?.takeIf { it.isJsonObject }?.asJsonObject?.let { sig ->
                val sigUrl = sig.string("url")
                if (sigUrl.isNullOrBlank()) {
                    null
                } else {
                    RuStoreSignatureBlockInfo(
                        url = sigUrl,
                        size = sig.long("size")?.takeIf { it > 0L } ?: 0L,
                        hash = sig.string("hash")
                    )
                }
            }
            RuStoreDownloadOption(
                fileInfo = fileInfo,
                deltaInfo = deltaInfo,
                signatureBlockInfo = sigInfo
            )
        }
        if (options.isEmpty()) {
            throw SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "v5 returned no downloads")
        }

        return RuStoreDownloadPlan(
            appId = container.long("appId") ?: appId,
            versionCode = container.long("versionCode") ?: fallbackVersionCode,
            versionId = container.long("versionId"),
            downloads = options,
            fromV5 = true
        )
    }

    suspend fun searchSuggest(query: String): List<RuStoreSuggestion> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.toString())
        val root = parseObject(getApiText("$base/search/suggest?query=$encoded"))
        val body = root.get("body")?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyList()
        val suggests = body.getAsJsonArray("suggests") ?: return emptyList()
        return suggests.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val text = obj.string("text")?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            val pkg = obj.string("packageName")
                ?.takeIf { runCatching { PackageNameValidator.requireValid(it) }.isSuccess }
            RuStoreSuggestion(
                text = text,
                textMarked = obj.string("textMarked"),
                packageName = pkg,
                iconUrl = obj.string("iconUrl")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) },
                versionId = obj.long("versionId")
            )
        }
    }

    suspend fun versionHistory(appId: Long, page: Int = 0, pageSize: Int = 10): List<AppChangelog> {
        require(appId > 0L) { "appId must be positive" }
        val safePage = page.coerceAtLeast(0)
        val safeSize = pageSize.coerceIn(1, 100)
        val root = parseObject(
            getApiText("$base/applicationData/allAppVersionWhatsNew/$appId?pageNumber=$safePage&pageSize=$safeSize")
        )
        val body = root.requiredObject("body")
        val content = body.getAsJsonArray("content") ?: return emptyList()
        return content.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val versionName = obj.string("versionName")?.trim()?.takeIf { it.isNotEmpty() }
            val publishedAt = obj.string("appVerUpdatedAt")?.trim()?.takeIf { it.isNotEmpty() }
            val notes = obj.string("whatsNew")?.trim().orEmpty()
            if (versionName == null && notes.isEmpty()) return@mapNotNull null
            AppChangelog(
                versionName = versionName,
                publishedAt = publishedAt,
                notes = notes
            )
        }
    }

    suspend fun checkBatchUpdates(installedVersions: Map<String, Long>): List<RuStoreBatchUpdate> {
        val entries = installedVersions.entries
            .filter { (pkg, _) -> runCatching { PackageNameValidator.requireValid(pkg) }.isSuccess }
        if (entries.isEmpty()) return emptyList()

        val results = LinkedHashMap<String, RuStoreBatchUpdate>()
        entries.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            val payload = JsonObject().apply {
                add("content", JsonArray().apply {
                    chunk.forEach { (pkg, versionCode) ->
                        add(JsonObject().apply {
                            addProperty("packageName", pkg)
                            addProperty("versionCode", versionCode)
                        })
                    }
                })
            }
            val root = postApiJsonObject(
                url = "$base/applicationData/newApps",
                payload = payload.toString()
            )
            val content = root.get("body")?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonArray("content") ?: return@forEach
            content.forEach { element ->
                val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                val pkg = obj.string("packageName") ?: return@forEach
                val versionCode = obj.long("versionCode") ?: return@forEach
                val update = RuStoreBatchUpdate(
                    appId = obj.long("appId") ?: 0L,
                    packageName = pkg,
                    appName = obj.string("appName").orEmpty(),
                    shortDescription = obj.string("shortDescription").orEmpty(),
                    categories = obj.getAsJsonArray("categories")
                        ?.mapNotNull { it.takeUnless { e -> e.isJsonNull }?.asString }
                        .orEmpty(),
                    iconUrl = obj.string("iconUrl")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) },
                    versionCode = versionCode,
                    signatures = obj.getAsJsonArray("signatures")
                        ?.mapNotNull { it.takeUnless { e -> e.isJsonNull }?.asString }
                        .orEmpty(),
                    updatedAt = obj.string("updatedAt")
                )
                results[pkg] = update
            }
        }
        return results.values.toList()
    }

    suspend fun batchStoreApps(packageNames: List<String>): List<StoreApp> {
        val valid = packageNames
            .filter { runCatching { PackageNameValidator.requireValid(it) }.isSuccess }
            .distinct()
        if (valid.isEmpty()) return emptyList()

        val results = LinkedHashMap<String, StoreApp>()
        valid.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            val payload = JsonObject().apply {
                add("packageNames", JsonArray().apply { chunk.forEach { add(it) } })
            }
            val element = postApiJsonElement(
                url = "$base/v2/showcase/store-app",
                payload = payload.toString()
            )
            val array = when {
                element.isJsonArray -> element.asJsonArray
                element.isJsonObject && element.asJsonObject.get("body")?.isJsonArray == true ->
                    element.asJsonObject.getAsJsonArray("body")
                else -> throw SourceFormatException(SourceError.FORMAT_CHANGED, "Expected array from v2/showcase/store-app")
            }
            array.forEach { item ->
                val obj = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                val storeApp = runCatching { obj.toShowcaseStoreApp() }.getOrNull() ?: return@forEach
                results[storeApp.packageName] = storeApp
            }
        }
        return results.values.toList()
    }

    private suspend fun getApiText(url: String): String =
        withRateLimitRetries(
            execute = { onResponse ->
                apiClient.executeCancellable(
                    catalogues = cataloguesProvider(),
                    request = { versionCode ->
                        Request.Builder()
                            .url(url)
                            .header("Accept", "application/json")
                            .header("User-Agent", userAgent)
                            .header("ruStoreVerCode", versionCode.toString())
                    },
                    block = onResponse
                )
            },
            consume = { response ->
                if (!response.isSuccessful) {
                    throw SourceFormatException(RuStoreRateLimitPolicy.errorFor(response.code), "RuStore HTTP ${response.code}")
                }
                response.body?.string() ?: throw SourceFormatException(SourceError.RUSTORE_EMPTY_RESPONSE, "Empty response body")
            }
        )

    private suspend fun postApiJsonElement(
        url: String,
        payload: String,
        errorOnHttpFailure: SourceError? = null,
        failurePrefix: String = "RuStore"
    ): JsonElement {
        val text = withRateLimitRetries(
            execute = { onResponse ->
                apiClient.executeCancellable(
                    catalogues = cataloguesProvider(),
                    request = { versionCode ->
                        Request.Builder()
                            .url(url)
                            .header("Content-Type", "application/json; charset=utf-8")
                            .header("Accept", "application/json")
                            .header("User-Agent", userAgent)
                            .header("ruStoreVerCode", versionCode.toString())
                            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    },
                    block = onResponse
                )
            },
            consume = { response ->
                if (!response.isSuccessful) {
                    val err = errorOnHttpFailure ?: RuStoreRateLimitPolicy.errorFor(response.code)
                    throw SourceFormatException(err, "$failurePrefix HTTP ${response.code}")
                }
                response.body?.string() ?: throw SourceFormatException(SourceError.RUSTORE_EMPTY_RESPONSE, "Empty response body")
            }
        )
        return try {
            JsonParser.parseString(text)
        } catch (_: Exception) {
            throw SourceFormatException(SourceError.FORMAT_CHANGED, "Unparseable response")
        }
    }

    private suspend fun postApiJsonObject(
        url: String,
        payload: String,
        errorOnHttpFailure: SourceError? = null,
        failurePrefix: String = "RuStore"
    ): JsonObject {
        val element = postApiJsonElement(url, payload, errorOnHttpFailure, failurePrefix)
        if (!element.isJsonObject) {
            throw SourceFormatException(SourceError.FORMAT_CHANGED, "Expected JSON object")
        }
        return element.asJsonObject
    }

    private fun parseObject(text: String): JsonObject = try {
        JsonParser.parseString(text).asJsonObject
    } catch (_: Exception) {
        throw SourceFormatException(SourceError.FORMAT_CHANGED, "Unparseable response")
    }

    companion object {
        const val BATCH_CHUNK_SIZE = 50

        internal fun formatV5FailureReason(error: Throwable): String = when (error) {
            is SourceFormatException -> {
                val detail = error.message?.takeIf { it.isNotBlank() }
                if (detail != null) "${error.error.name}: $detail" else error.error.name
            }
            else -> {
                val name = error::class.java.simpleName
                val msg = error.message?.takeIf { it.isNotBlank() }
                if (msg != null) "$name: $msg" else name
            }
        }
    }
}

private sealed interface RateLimitOutcome<out T> {
    data class Done<T>(val value: T) : RateLimitOutcome<T>
    data class RetryAfter(val delayMillis: Long) : RateLimitOutcome<Nothing>
}

/**
 * Sends [execute] again while RuStore answers 429, waiting as [RuStoreRateLimitPolicy] says, and
 * passes the final response (still a 429 when waits run out) to [consume] inside the active
 * cancellable HTTP call so body reads also observe coroutine cancellation immediately.
 */
private suspend fun <T> withRateLimitRetries(
    execute: suspend (onResponse: suspend (Response) -> RateLimitOutcome<T>) -> RateLimitOutcome<T>,
    consume: suspend (Response) -> T
): T {
    var retry = 0
    while (true) {
        val outcome = execute { response ->
            if (response.code == RuStoreRateLimitPolicy.TOO_MANY_REQUESTS) {
                val wait = RuStoreRateLimitPolicy.delayBeforeRetry(
                    retry,
                    parseRetryAfterHeader(response.header("Retry-After"))
                )
                if (wait != null) return@execute RateLimitOutcome.RetryAfter(wait)
            }
            RateLimitOutcome.Done(consume(response))
        }
        when (outcome) {
            is RateLimitOutcome.Done -> return outcome.value
            is RateLimitOutcome.RetryAfter -> {
                delay(outcome.delayMillis)
                retry++
            }
        }
    }
}

object RustoreHtmlParser {
    /** Upper bound on parsed reviews: a guard against a pathological document, not a preview cap. */
    private const val MAX_REVIEWS = 100
    private const val BACKSLASH = '\u005C'
    private const val REVIEWS_KEY = "\"reviews\":["

    private const val CHANGELOG_HEADING = "Что нового"
    private const val CHANGELOG_VERSION_LABEL = "Версия"
    private const val CHANGELOG_DATE_LABEL = "Дата"

    fun parseSearchPage(html: String, page: Int): SearchPage {
        val document = Jsoup.parse(html)
        val cards = document.select("[data-testid=app-card]")
        val title = document.select("h1").text()
        val total = Regex("найдено\\s+(\\d+)").find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (cards.isEmpty()) {
            // "Nothing matched" and "the markup changed" are indistinguishable if both throw, and
            // the user is told the source broke when their query simply had no results.
            if (!renderedSearchResults(document, total)) {
                throw SourceFormatException(SourceError.FORMAT_CHANGED, "Search markup changed")
            }
            return SearchPage(emptyList(), page, total ?: 0)
        }
        return SearchPage(
            cards.mapNotNull(::parseAppCard)
                .filter { it.name.isNotBlank() }
                .distinctBy { it.packageName },
            page,
            total
        )
    }

    /** True when the page really is a rendered search screen that happens to hold no cards. */
    private fun renderedSearchResults(document: org.jsoup.nodes.Document, total: Int?): Boolean =
        total == 0 ||
            document.selectFirst("[data-testid=search_screen_empty_result]") != null ||
            document.selectFirst("[data-testid=appslist]") != null

    fun parseCategories(html: String): List<StoreCategory> {
        val document = Jsoup.parse(html)
        val links = document.select("a[data-testid=category], a[data-testid=all]")
        if (links.isEmpty()) throw SourceFormatException(SourceError.FORMAT_CHANGED, "Catalog markup changed")
        return links.mapNotNull { link ->
            val slug = link.attr("href").substringAfterLast("/catalog/", "").trim('/')
            val title = link.text().trim()
            if (slug.isBlank() || title.isBlank()) return@mapNotNull null
            if (runCatching { CatalogSlugPolicy.requireValid(slug) }.isFailure) return@mapNotNull null
            StoreCategory(
                slug = slug,
                title = title,
                iconUrl = link.select("img").firstOrNull()?.attr("src")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) }
            )
        }.distinctBy { it.slug }
    }

    fun parseCatalogPage(html: String, slug: String, page: Int): CatalogPage {
        val document = Jsoup.parse(html)
        val cards = document.select("[data-testid=app-card]")
        if (cards.isEmpty() && document.selectFirst("a[data-testid=category]") == null) {
            // The category nav is on every catalog page, so its absence means the markup changed
            // rather than the section genuinely holding nothing.
            throw SourceFormatException(SourceError.FORMAT_CHANGED, "Catalog markup changed")
        }
        val base = if (slug.isEmpty()) "/catalog" else "/catalog/$slug"
        // The pager lists a window of page links; its highest entry is the last page of the section.
        val lastPage = document.select("a[href^=$base/page-]")
            .mapNotNull { it.attr("href").substringAfterLast("/page-", "").toIntOrNull() }
            .maxOrNull()
            ?.coerceAtLeast(page)
        return CatalogPage(
            // The landing page emits an anchor for every app but renders only some of them on the
            // server; the rest arrive empty and are filled in by its own scripts. Those carry no
            // name and no icon, so keeping them put blank rows in the list. The same app also
            // appears on more than one rail, hence the de-duplication.
            apps = cards.mapNotNull(::parseAppCard)
                .filter { it.name.isNotBlank() }
                .distinctBy { it.packageName },
            page = page,
            lastPage = lastPage
        )
    }

    /**
     * The "Что нового" block. Class names on the page are build-generated hashes, so the block is
     * located by its heading and its fields by the visually-hidden labels the source renders for
     * screen readers, which are far more stable.
     */
    fun parseChangelog(html: String): AppChangelog? {
        val document = Jsoup.parse(html)
        val heading = document.select("h2").firstOrNull { it.text().trim().equals(CHANGELOG_HEADING, true) }
            ?: return null
        val section = heading.parent() ?: return null

        fun labelled(prefix: String): String? = section.select("p").firstOrNull { paragraph ->
            paragraph.selectFirst("span")?.text()?.trim()?.startsWith(prefix, ignoreCase = true) == true
        }?.let { paragraph ->
            paragraph.text().removePrefix(paragraph.selectFirst("span")?.text().orEmpty()).trim()
                .takeIf { it.isNotBlank() }
        }

        val notes = section.select("p")
            .lastOrNull { it.selectFirst("span") == null && it.text().isNotBlank() }
            ?.wholeText()?.trim()
            .orEmpty()
        if (notes.isBlank()) return null
        return AppChangelog(
            versionName = labelled(CHANGELOG_VERSION_LABEL),
            publishedAt = labelled(CHANGELOG_DATE_LABEL),
            notes = notes
        )
    }

    /**
     * Every review embedded in the page.
     *
     * This used to end in `take(5)`, which threw away whatever else the page carried without
     * telling anyone; the app page pages through the full list instead. The remaining bound is a
     * guard against an unexpectedly huge document, not an editorial choice.
     */
    /**
     * Every review the page carries, with everything it says about them.
     *
     * The page renders reviews from a payload embedded for its own use, and that payload has what
     * the schema.org block beside it does not: the developer's reply, the votes, whether the review
     * was edited after posting. A reply is often the answer to the complaint above it, so dropping
     * it left the worst reviews looking unanswered when they had been answered.
     *
     * Falls back to the schema.org block, which is a stable published format and needs no knowledge
     * of how the page is built. That is the point of the fallback: this reads a private payload,
     * and the day its shape changes the reviews go back to what they were rather than disappearing.
     */
    fun parseReviews(html: String): List<StoreReview> =
        runCatching { parseEmbeddedReviews(html) }.getOrDefault(emptyList())
            .ifEmpty { parseReviewPreviews(html) }

    private fun parseEmbeddedReviews(html: String): List<StoreReview> {
        // The payload is a JSON string inside a script, so every quote in it is escaped once.
        val text = html.replace("\\\"", "\"")
        val start = text.indexOf(REVIEWS_KEY)
        if (start < 0) return emptyList()
        val array = balancedArray(text, start + REVIEWS_KEY.length - 1) ?: return emptyList()
        val parsed = JsonParser.parseString(array).takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return parsed.mapNotNull { element ->
            val review = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val body = review.string("comment")?.let { RuStoreText.decodeEscapes(it) }?.trim().orEmpty()
            if (body.isBlank()) return@mapNotNull null
            StoreReview(
                author = review.string("firstName")
                    ?.let { RuStoreText.decodeEscapes(it) }?.trim().orEmpty(),
                publishedAt = review.string("commentDate"),
                rating = review.get("rating")?.takeUnless { it.isJsonNull }?.asInt?.takeIf { it in 1..5 },
                text = body,
                likes = review.get("likesCount")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                dislikes = review.get("dislikesCount")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                developerResponse = review.string("devResponse")
                    ?.let { RuStoreText.decodeEscapes(it) }?.trim()?.takeIf { it.isNotBlank() },
                developerRespondedAt = review.string("devResponseDate"),
                edited = review.string("editedAt") != null
            )
        }.distinctBy { listOf(it.author, it.publishedAt, it.text) }.take(MAX_REVIEWS)
    }

    /** The array starting at [open], with quotes and nesting inside it respected. */
    private fun balancedArray(text: String, open: Int): String? {
        if (text.getOrNull(open) != '[') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (index in open until text.length) {
            val character = text[index]
            when {
                inString && escaped -> escaped = false
                inString && character == BACKSLASH -> escaped = true
                inString && character == '"' -> inString = false
                inString -> Unit
                character == '"' -> inString = true
                character == '[' -> depth++
                character == ']' -> {
                    depth--
                    if (depth == 0) return text.substring(open, index + 1)
                }
            }
        }
        return null
    }

    fun parseReviewPreviews(html: String): List<StoreReview> {
        val documents = Jsoup.parse(html).select("script[type=application/ld+json]")
        return documents.flatMap { script ->
            runCatching { JsonParser.parseString(script.data()) }.getOrNull()
                ?.let(::findReviewArrays)
                .orEmpty()
        }.mapNotNull { review ->
            val reviewObject = review.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val text = reviewObject.string("reviewBody")?.trim().orEmpty()
            if (text.isBlank()) return@mapNotNull null
            val author = reviewObject.getAsJsonObject("author")?.string("name")?.trim().orEmpty()
            val rating = reviewObject.getAsJsonObject("reviewRating")?.get("ratingValue")
                ?.takeUnless { it.isJsonNull }?.asInt
            StoreReview(
                // Left blank rather than filled with a Russian placeholder: the review card
                // renders its own fallback from resources.
                author = author,
                publishedAt = reviewObject.string("datePublished"),
                rating = rating?.takeIf { it in 1..5 },
                text = text
            )
        }.distinctBy { listOf(it.author, it.publishedAt, it.text) }.take(MAX_REVIEWS)
    }

    /**
     * Search results and catalog sections render the same card markup, so both routes share this.
     * A card only carries listing data; version and size come from the details endpoint.
     */
    private fun parseAppCard(card: org.jsoup.nodes.Element): StoreApp? {
        val packageName = card.attr("href").substringAfterLast("/catalog/app/", "")
        if (runCatching { PackageNameValidator.requireValid(packageName) }.isFailure) return null
        val paragraphs = card.select("p")
        return StoreApp(
            appId = 0,
            packageName = packageName,
            name = paragraphs.getOrNull(0)?.text().orEmpty(),
            publisher = "",
            categories = paragraphs.getOrNull(1)?.text()?.let(RuStoreCategoryNames::slugsOf).orEmpty(),
            shortDescription = "",
            fullDescription = "",
            iconUrl = card.select("img").firstOrNull()?.attr("src")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) },
            screenshots = emptyList(),
            rating = card.select("[data-testid=rating]").text().replace(',', '.').toDoubleOrNull(),
            ratingCount = null,
            downloadsText = null,
            versionName = "",
            versionCode = 0,
            updatedAt = null,
            sizeBytes = 0,
            minAndroidVersion = null,
            signatureHint = null,
            sourceVersionId = null
        )
    }

    private fun findReviewArrays(element: JsonElement): List<JsonElement> = when {
        element.isJsonArray -> element.asJsonArray.flatMap(::findReviewArrays)
        !element.isJsonObject -> emptyList()
        else -> element.asJsonObject.entrySet().flatMap { (key, value) ->
            if (key == "review" && value.isJsonArray) value.asJsonArray.toList()
            else findReviewArrays(value)
        }
    }
}

private fun JsonObject.requiredObject(name: String): JsonObject = getAsJsonObject(name)
    ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing field: $name")

private fun JsonObject.string(name: String): String? = get(name)?.takeUnless { it.isJsonNull }?.asString
private fun JsonObject.long(name: String): Long? = get(name)?.takeUnless { it.isJsonNull }?.asLong
private fun JsonObject.int(name: String): Int? = get(name)?.takeUnless { it.isJsonNull }?.let { value ->
    runCatching { value.asInt }.getOrNull()
}

/**
 * The file types that are screenshots. Asked for the TV catalogue, the source labels them
 * `TV_SCREENSHOT` and sends no `SCREENSHOT` at all, so every TV app page came without them; the
 * phone catalogue never sends the TV type, so a phone page is unchanged.
 */
private val SCREENSHOT_TYPES = setOf("SCREENSHOT", "TV_SCREENSHOT")

internal fun JsonObject.toStoreApp(): StoreApp {
    val files = getAsJsonArray("fileUrls")?.mapNotNull { element ->
        element.asJsonObject.takeIf { it.string("type") in SCREENSHOT_TYPES }?.string("fileUrl")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) }
    }.orEmpty()
    val ratingObject = getAsJsonObject("rating")
    val minSdkVersion = int("minSdkVersion")
    return StoreApp(
        appId = long("appId") ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing field: appId"),
        packageName = string("packageName") ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing field: packageName"),
        name = string("appName").orEmpty(),
        publisher = string("companyName").orEmpty(),
        categories = getAsJsonArray("categories")?.mapNotNull { it.asString }.orEmpty(),
        shortDescription = string("shortDescription").orEmpty(),
        fullDescription = string("fullDescription").orEmpty(),
        iconUrl = string("iconUrl")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) },
        screenshots = files,
        rating = ratingObject?.get("average")?.takeUnless { it.isJsonNull }?.asDouble,
        ratingCount = ratingObject?.get("votes")?.takeUnless { it.isJsonNull }?.asInt,
        downloadsText = string("roundedDownloadsText"),
        versionName = string("versionName").orEmpty(),
        versionCode = long("versionCode") ?: 0L,
        updatedAt = string("appVerUpdatedAt"),
        sizeBytes = long("fileSize") ?: 0L,
        minAndroidVersion = string("minAndroidVersion") ?: minSdkVersion?.let(AndroidSdkCompatibility::label),
        minSdkVersion = minSdkVersion,
        signatureHint = string("signature"),
        sourceVersionId = long("versionId")
    )
}

internal fun JsonObject.toShowcaseStoreApp(): StoreApp {
    val screenshots = getAsJsonArray("screenshots")?.mapNotNull { element ->
        val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
        val type = obj.string("type")
        if (type != null && type !in SCREENSHOT_TYPES) return@mapNotNull null
        obj.string("url")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) }
    }.orEmpty().ifEmpty {
        getAsJsonArray("fileUrls")?.mapNotNull { element ->
            element.takeIf { it.isJsonObject }?.asJsonObject
                ?.takeIf { it.string("type") in SCREENSHOT_TYPES }
                ?.string("fileUrl")
                ?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) }
        }.orEmpty()
    }
    val ratingObject = get("rating")?.takeIf { it.isJsonObject }?.asJsonObject
    val minSdkVersion = int("minSdkVersion")
    val signatureHint = getAsJsonArray("signatures")
        ?.firstOrNull()
        ?.takeUnless { it.isJsonNull }
        ?.asString
        ?: string("signature")
    return StoreApp(
        appId = long("id") ?: long("appId")
            ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing field: id"),
        packageName = string("packageName")
            ?: throw SourceFormatException(SourceError.FORMAT_CHANGED, "Missing field: packageName"),
        name = string("name") ?: string("appName").orEmpty(),
        publisher = string("companyName").orEmpty(),
        categories = getAsJsonArray("categories")
            ?.mapNotNull { it.takeUnless { e -> e.isJsonNull }?.asString }
            .orEmpty(),
        shortDescription = string("description") ?: string("shortDescription").orEmpty(),
        fullDescription = string("fullDescription").orEmpty(),
        iconUrl = string("iconUrl")?.takeIf { RustoreUrlPolicy.isTrustedMedia(it) },
        screenshots = screenshots,
        rating = ratingObject?.get("average")?.takeUnless { it.isJsonNull }?.asDouble,
        ratingCount = ratingObject?.get("votes")?.takeUnless { it.isJsonNull }?.asInt,
        downloadsText = string("roundedDownloadsText"),
        versionName = string("versionName").orEmpty(),
        versionCode = long("versionCode") ?: 0L,
        updatedAt = string("appVerUpdatedAt") ?: string("updatedAt"),
        sizeBytes = long("fileSize") ?: 0L,
        minAndroidVersion = string("minAndroidVersion") ?: minSdkVersion?.let(AndroidSdkCompatibility::label),
        minSdkVersion = minSdkVersion,
        signatureHint = signatureHint,
        sourceVersionId = long("versionId")
    )
}

object RustoreUrlPolicy {
    fun isTrustedMedia(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        val host = uri.host.orEmpty()
        uri.scheme == "https" && (host == "rustore.ru" || host.endsWith(".rustore.ru")) && uri.port in setOf(-1, 443) && uri.userInfo == null
    }.getOrDefault(false)
}
