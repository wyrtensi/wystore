package dev.wystore.data.fdroid

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.Reader
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

/**
 * Low-memory streaming parser for F-Droid `index-v2.json`.
 *
 * The official F-Droid index is tens of megabytes uncompressed; materializing it as a Gson DOM
 * tree would spike heap usage by hundreds of megabytes and risk OOM on low-RAM phones and TV
 * boxes. Reading through [JsonReader] keeps only the fields Wy Store needs and skips large unused
 * blocks (permissions, mirrors, screenshot trees) directly on the stream.
 */
object FDroidIndexParser {

    private val PACKAGE_NAME_PATTERN = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")

    fun parse(
        json: String,
        repoId: String,
        repoName: String,
        repoBaseUrl: String
    ): FDroidIndex = parseReader(StringReader(json), repoId, repoName, repoBaseUrl)

    /**
     * Parses an `index-v2.json` byte stream, transparently decompressing gzip if the stream starts
     * with the gzip magic header (`0x1F 0x8B`).
     */
    fun parseStream(
        input: InputStream,
        repoId: String,
        repoName: String,
        repoBaseUrl: String
    ): FDroidIndex {
        val pushback = PushbackInputStream(BufferedInputStream(input, 32 * 1024), 2)
        val header = ByteArray(2)
        val read = pushback.read(header)
        if (read > 0) pushback.unread(header, 0, read)
        val isGzip = read == 2 &&
            (header[0].toInt() and 0xFF) == 0x1F &&
            (header[1].toInt() and 0xFF) == 0x8B
        val decoded: InputStream = if (isGzip) GZIPInputStream(pushback, 32 * 1024) else pushback
        return InputStreamReader(decoded, StandardCharsets.UTF_8).use { reader ->
            parseReader(reader, repoId, repoName, repoBaseUrl)
        }
    }

    fun parseReader(
        reader: Reader,
        repoId: String,
        repoName: String,
        repoBaseUrl: String
    ): FDroidIndex {
        try {
            val json = JsonReader(reader)
            if (json.peek() != JsonToken.BEGIN_OBJECT) {
                throw SourceFormatException(SourceError.FORMAT_CHANGED, "F-Droid index-v2 root is not a JSON object")
            }
            var repoMeta = FDroidRepoMetadata()
            val packages = LinkedHashMap<String, FDroidPackage>()
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "repo" -> repoMeta = readRepoMetadata(json)
                    "packages" -> readPackages(json, repoId, repoName, repoBaseUrl, packages)
                    else -> json.skipValue()
                }
            }
            json.endObject()
            return FDroidIndex(repo = repoMeta, packages = packages)
        } catch (error: SourceFormatException) {
            throw error
        } catch (error: Exception) {
            throw SourceFormatException(SourceError.FORMAT_CHANGED, "Malformed F-Droid index-v2: ${error.message}")
        }
    }

    private fun readRepoMetadata(json: JsonReader): FDroidRepoMetadata {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return FDroidRepoMetadata()
        }
        var name = FDroidLocalizedText.EMPTY
        var description = FDroidLocalizedText.EMPTY
        var address: String? = null
        var timestamp = 0L
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "name" -> name = readLocalizedText(json)
                "description" -> description = readLocalizedText(json)
                "address" -> address = readNullableString(json)
                "timestamp" -> timestamp = readNullableLong(json) ?: 0L
                else -> json.skipValue()
            }
        }
        json.endObject()
        return FDroidRepoMetadata(name = name, description = description, address = address, timestamp = timestamp)
    }

    private fun readPackages(
        json: JsonReader,
        repoId: String,
        repoName: String,
        repoBaseUrl: String,
        out: MutableMap<String, FDroidPackage>
    ) {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return
        }
        json.beginObject()
        while (json.hasNext()) {
            val packageName = json.nextName()
            if (!PACKAGE_NAME_PATTERN.matches(packageName) || json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue()
                continue
            }
            val parsed = readPackage(json, packageName, repoId, repoName, repoBaseUrl)
            if (parsed != null) {
                out[packageName] = parsed
            }
        }
        json.endObject()
    }

    private fun readPackage(
        json: JsonReader,
        packageName: String,
        repoId: String,
        repoName: String,
        repoBaseUrl: String
    ): FDroidPackage? {
        var meta = PackageMetadata()
        val versions = mutableListOf<FDroidVersion>()
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "metadata" -> meta = readPackageMetadata(json)
                "versions" -> readVersions(json, versions)
                else -> json.skipValue()
            }
        }
        json.endObject()
        if (versions.isEmpty() && meta.name.isEmpty) return null
        versions.sortByDescending { it.versionCode }
        return FDroidPackage(
            packageName = packageName,
            repoId = repoId,
            repoName = repoName,
            repoBaseUrl = repoBaseUrl.trimEnd('/'),
            name = meta.name,
            summary = meta.summary,
            description = meta.description,
            categories = meta.categories,
            iconPaths = meta.iconPaths,
            authorName = meta.authorName,
            license = meta.license,
            webSite = meta.webSite,
            sourceCode = meta.sourceCode,
            issueTracker = meta.issueTracker,
            addedMillis = meta.addedMillis,
            lastUpdatedMillis = meta.lastUpdatedMillis,
            versions = versions
        )
    }

    private data class PackageMetadata(
        val name: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
        val summary: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
        val description: FDroidLocalizedText = FDroidLocalizedText.EMPTY,
        val categories: List<String> = emptyList(),
        val iconPaths: Map<String, String> = emptyMap(),
        val authorName: String? = null,
        val license: String? = null,
        val webSite: String? = null,
        val sourceCode: String? = null,
        val issueTracker: String? = null,
        val addedMillis: Long = 0L,
        val lastUpdatedMillis: Long = 0L
    )

    private fun readPackageMetadata(json: JsonReader): PackageMetadata {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return PackageMetadata()
        }
        var name = FDroidLocalizedText.EMPTY
        var summary = FDroidLocalizedText.EMPTY
        var description = FDroidLocalizedText.EMPTY
        var categories: List<String> = emptyList()
        var iconPaths: Map<String, String> = emptyMap()
        var authorName: String? = null
        var license: String? = null
        var webSite: String? = null
        var sourceCode: String? = null
        var issueTracker: String? = null
        var added = 0L
        var lastUpdated = 0L
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "name" -> name = readLocalizedText(json)
                "summary" -> summary = readLocalizedText(json)
                "description" -> description = readLocalizedText(json)
                "categories" -> categories = readStringList(json)
                "icon" -> iconPaths = readIconMap(json)
                "authorName" -> authorName = readNullableString(json)?.takeIf { it.isNotBlank() }
                "license" -> license = readNullableString(json)?.takeIf { it.isNotBlank() }
                "webSite" -> webSite = readNullableString(json)?.takeIf { it.isNotBlank() }
                "sourceCode" -> sourceCode = readNullableString(json)?.takeIf { it.isNotBlank() }
                "issueTracker" -> issueTracker = readNullableString(json)?.takeIf { it.isNotBlank() }
                "added" -> added = readNullableLong(json) ?: 0L
                "lastUpdated" -> lastUpdated = readNullableLong(json) ?: 0L
                else -> json.skipValue()
            }
        }
        json.endObject()
        return PackageMetadata(
            name = name,
            summary = summary,
            description = description,
            categories = categories,
            iconPaths = iconPaths,
            authorName = authorName,
            license = license,
            webSite = webSite,
            sourceCode = sourceCode,
            issueTracker = issueTracker,
            addedMillis = added,
            lastUpdatedMillis = lastUpdated
        )
    }

    private fun readVersions(json: JsonReader, out: MutableList<FDroidVersion>) {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return
        }
        json.beginObject()
        while (json.hasNext()) {
            json.nextName() // version hash key
            if (json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue()
                continue
            }
            readVersion(json)?.let(out::add)
        }
        json.endObject()
    }

    private fun readVersion(json: JsonReader): FDroidVersion? {
        var added = 0L
        var fileName: String? = null
        var sha256: String? = null
        var sizeBytes = 0L
        var versionCode: Long? = null
        var versionName = ""
        var minSdk: Int? = null
        var targetSdk: Int? = null
        var maxSdk: Int? = null
        var nativeCode: List<String> = emptyList()
        var signers: Set<String> = emptySet()
        var hasMultipleSigners = false
        var antiFeatures: Set<String> = emptySet()
        var whatsNew = FDroidLocalizedText.EMPTY

        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "added" -> added = readNullableLong(json) ?: 0L
                "file" -> {
                    if (json.peek() == JsonToken.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "name" -> fileName = readNullableString(json)
                                "sha256" -> sha256 = readNullableString(json)
                                "size" -> sizeBytes = readNullableLong(json) ?: 0L
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "manifest" -> {
                    if (json.peek() == JsonToken.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "versionName" -> versionName = readNullableString(json).orEmpty()
                                "versionCode" -> versionCode = readNullableLong(json)
                                "maxSdkVersion" -> maxSdk = readNullableInt(json) ?: maxSdk
                                "usesSdk" -> {
                                    if (json.peek() == JsonToken.BEGIN_OBJECT) {
                                        json.beginObject()
                                        while (json.hasNext()) {
                                            when (json.nextName()) {
                                                "minSdkVersion" -> minSdk = readNullableInt(json)
                                                "targetSdkVersion" -> targetSdk = readNullableInt(json)
                                                "maxSdkVersion" -> maxSdk = readNullableInt(json) ?: maxSdk
                                                else -> json.skipValue()
                                            }
                                        }
                                        json.endObject()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "nativecode" -> nativeCode = readStringList(json)
                                "signer" -> {
                                    val signerInfo = readSignerInfo(json)
                                    signers = signerInfo.first
                                    hasMultipleSigners = signerInfo.second
                                }
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "antiFeatures" -> antiFeatures = readAntiFeatures(json)
                "whatsNew" -> whatsNew = readLocalizedText(json)
                else -> json.skipValue()
            }
        }
        json.endObject()

        val validCode = versionCode?.takeIf { it > 0L } ?: return null
        val validFile = fileName?.takeIf { it.isNotBlank() } ?: return null
        val validSha = sha256?.trim()?.lowercase()?.takeIf { FDroidVersionPolicy.isValidSha256(it) } ?: return null
        return FDroidVersion(
            versionCode = validCode,
            versionName = versionName.ifBlank { validCode.toString() },
            fileName = validFile,
            sha256 = validSha,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            minSdk = minSdk,
            targetSdk = targetSdk,
            maxSdk = maxSdk,
            nativeCode = nativeCode,
            signerSha256 = signers,
            hasMultipleSigners = hasMultipleSigners,
            addedMillis = added,
            antiFeatures = antiFeatures,
            whatsNew = whatsNew
        )
    }

    private fun readLocalizedText(json: JsonReader): FDroidLocalizedText {
        return when (json.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                val map = LinkedHashMap<String, String>()
                json.beginObject()
                while (json.hasNext()) {
                    val locale = json.nextName()
                    val text = readNullableString(json)
                    if (!text.isNullOrBlank()) map[locale] = text
                }
                json.endObject()
                FDroidLocalizedText(map)
            }
            JsonToken.STRING -> {
                val value = json.nextString()
                if (value.isBlank()) FDroidLocalizedText.EMPTY else FDroidLocalizedText(mapOf("en-US" to value))
            }
            else -> {
                json.skipValue()
                FDroidLocalizedText.EMPTY
            }
        }
    }

    private fun readIconMap(json: JsonReader): Map<String, String> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return emptyMap()
        }
        val map = LinkedHashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            val locale = json.nextName()
            when (json.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    var iconPath: String? = null
                    json.beginObject()
                    while (json.hasNext()) {
                        when (json.nextName()) {
                            "name" -> iconPath = readNullableString(json)
                            else -> json.skipValue()
                        }
                    }
                    json.endObject()
                    if (!iconPath.isNullOrBlank()) map[locale] = iconPath
                }
                JsonToken.STRING -> {
                    val iconPath = json.nextString()
                    if (iconPath.isNotBlank()) map[locale] = iconPath
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        return map
    }

    private fun readSignerInfo(json: JsonReader): Pair<Set<String>, Boolean> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            json.skipValue()
            return emptySet<String>() to false
        }
        val digests = LinkedHashSet<String>()
        var hasMultipleSigners = false
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "sha256" -> {
                    for (entry in readStringList(json)) {
                        val normalized = entry.trim().lowercase()
                        if (FDroidVersionPolicy.isValidSha256(normalized)) digests += normalized
                    }
                }
                "hasMultipleSigners" -> {
                    hasMultipleSigners = when (json.peek()) {
                        JsonToken.BOOLEAN -> json.nextBoolean()
                        else -> {
                            json.skipValue()
                            false
                        }
                    }
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        return digests to hasMultipleSigners
    }

    private fun readAntiFeatures(json: JsonReader): Set<String> = when (json.peek()) {
        JsonToken.BEGIN_OBJECT -> {
            val keys = LinkedHashSet<String>()
            json.beginObject()
            while (json.hasNext()) {
                val key = json.nextName()
                if (key.isNotBlank()) keys += key
                json.skipValue()
            }
            json.endObject()
            keys
        }
        JsonToken.BEGIN_ARRAY -> readStringList(json).toSet()
        else -> {
            json.skipValue()
            emptySet()
        }
    }

    private fun readStringList(json: JsonReader): List<String> {
        if (json.peek() != JsonToken.BEGIN_ARRAY) {
            json.skipValue()
            return emptyList()
        }
        val list = mutableListOf<String>()
        json.beginArray()
        while (json.hasNext()) {
            readNullableString(json)?.takeIf { it.isNotBlank() }?.let(list::add)
        }
        json.endArray()
        return list
    }

    private fun readNullableString(json: JsonReader): String? = when (json.peek()) {
        JsonToken.STRING -> json.nextString()
        JsonToken.NUMBER -> json.nextString()
        JsonToken.NULL -> {
            json.nextNull()
            null
        }
        else -> {
            json.skipValue()
            null
        }
    }

    private fun readNullableLong(json: JsonReader): Long? = when (json.peek()) {
        JsonToken.NUMBER -> runCatching { json.nextLong() }.getOrNull()
        JsonToken.STRING -> json.nextString().trim().toLongOrNull()
        JsonToken.NULL -> {
            json.nextNull()
            null
        }
        else -> {
            json.skipValue()
            null
        }
    }

    private fun readNullableInt(json: JsonReader): Int? =
        readNullableLong(json)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
}
