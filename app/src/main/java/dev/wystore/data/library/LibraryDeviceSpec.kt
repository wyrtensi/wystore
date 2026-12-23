package dev.wystore.data.library

import android.app.ActivityManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.util.DisplayMetrics
import java.util.Locale

data class LibraryDeviceSpec(
    val sdk: Int,
    val abis: List<String>,
    val density: Int,
    val locales: List<String>,
    val features: Set<String>,
    val glEsVersion: Int,
    val smallestScreenWidthDp: Int = 0
) {
    /** True when the device declares Android TV / Leanback traits. */
    val isTv: Boolean
        get() = FEATURE_LEANBACK in features || FEATURE_TELEVISION in features

    /** True for tablet-class screens (sw600dp+) that are not Android TVs. */
    val isTablet: Boolean
        get() = !isTv && smallestScreenWidthDp >= TABLET_MIN_SW_DP

    /** Human-readable device form factor derived from declared features and screen width. */
    val formFactor: String
        get() = when {
            isTv -> "TV"
            isTablet -> "Tablet"
            else -> "Phone"
        }

    /**
     * Effective feature set used for APK compatibility matching, expanding standard AOSP implied
     * hardware features transitively so OEM ROMs that omit implied entries from
     * `systemAvailableFeatures` do not cause false incompatibility rejections.
     */
    fun effectiveFeatures(): Set<String> = Companion.effectiveFeatures(features)

    /** Concise single-line compatibility summary suitable for diagnostics reports. */
    fun summary(): String {
        val abiPart = abis.ifEmpty { listOf("none") }.joinToString(",")
        val localePart = locales.ifEmpty { listOf("none") }.joinToString(",")
        val densityPart = if (density > 0) "${density}dpi" else "unknown"
        val glPart = formatGlEsVersion(glEsVersion)
        return "$formFactor | SDK $sdk | ABI [$abiPart] | $densityPart | locales [$localePart] | GLES $glPart"
    }

    companion object {
        const val FEATURE_LEANBACK = "android.software.leanback"
        const val FEATURE_TELEVISION = "android.hardware.type.television"
        const val FEATURE_TOUCHSCREEN = "android.hardware.touchscreen"
        const val FEATURE_TOUCHSCREEN_MULTITOUCH = "android.hardware.touchscreen.multitouch"
        const val FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT = "android.hardware.touchscreen.multitouch.distinct"
        const val FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND = "android.hardware.touchscreen.multitouch.jazzhand"
        const val FEATURE_FAKETOUCH = "android.hardware.faketouch"
        const val FEATURE_CAMERA = "android.hardware.camera"
        const val FEATURE_CAMERA_FRONT = "android.hardware.camera.front"
        const val FEATURE_CAMERA_ANY = "android.hardware.camera.any"
        const val FEATURE_LOCATION = "android.hardware.location"
        const val FEATURE_LOCATION_GPS = "android.hardware.location.gps"
        const val FEATURE_LOCATION_NETWORK = "android.hardware.location.network"
        const val FEATURE_BLUETOOTH = "android.hardware.bluetooth"
        const val FEATURE_BLUETOOTH_LE = "android.hardware.bluetooth_le"
        const val TABLET_MIN_SW_DP = 600

        private val IMPLIED_FEATURES: Map<String, Set<String>> = mapOf(
            FEATURE_TOUCHSCREEN to setOf(FEATURE_FAKETOUCH),
            FEATURE_TOUCHSCREEN_MULTITOUCH to setOf(FEATURE_TOUCHSCREEN),
            FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT to setOf(FEATURE_TOUCHSCREEN_MULTITOUCH),
            FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND to setOf(FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT),
            FEATURE_CAMERA to setOf(FEATURE_CAMERA_ANY),
            FEATURE_CAMERA_FRONT to setOf(FEATURE_CAMERA_ANY),
            FEATURE_LOCATION_GPS to setOf(FEATURE_LOCATION),
            FEATURE_LOCATION_NETWORK to setOf(FEATURE_LOCATION),
            FEATURE_BLUETOOTH_LE to setOf(FEATURE_BLUETOOTH)
        )

        /**
         * Computes the transitive closure of [declaredFeatures] under standard AOSP implied
         * hardware feature relationships. Never forges unrelated absent hardware.
         */
        fun effectiveFeatures(declaredFeatures: Set<String>): Set<String> {
            if (declaredFeatures.isEmpty()) return emptySet()
            val result = LinkedHashSet(declaredFeatures)
            val queue = ArrayDeque(declaredFeatures)
            while (queue.isNotEmpty()) {
                val implied = IMPLIED_FEATURES[queue.removeFirst()] ?: continue
                for (feature in implied) {
                    if (result.add(feature)) {
                        queue.addLast(feature)
                    }
                }
            }
            return result
        }

        /**
         * Merges per-app locales and system locales in priority order, normalizing tags to `ll_CC`
         * and deduplicating case-insensitively so per-app language overrides never drop the
         * device's system language when selecting APK language splits.
         */
        fun mergeLocales(appLocales: List<String>, systemLocales: List<String>): List<String> {
            val seen = HashSet<String>()
            val merged = mutableListOf<String>()
            for (raw in appLocales + systemLocales) {
                val normalized = normalizeLocaleTag(raw) ?: continue
                if (seen.add(normalized.lowercase(Locale.ROOT))) {
                    merged += normalized
                }
            }
            return merged
        }

        /**
         * Uses Android's stable physical hardware density (`DENSITY_DEVICE_STABLE`) when valid so
         * user display-zoom overrides do not skew APK density split selection away from the
         * panel's physical DPI, falling back to current runtime density otherwise.
         */
        fun resolveDensityDpi(stableDensityDpi: Int, currentDensityDpi: Int): Int = when {
            stableDensityDpi > 0 -> stableDensityDpi
            currentDensityDpi > 0 -> currentDensityDpi
            else -> 0
        }

        /** Formats Android's packed `ConfigurationInfo.reqGlEsVersion` (e.g. `0x30002` -> `3.2`). */
        fun formatGlEsVersion(version: Int): String {
            if (version <= 0) return "unknown"
            val major = version ushr 16
            val minor = version and 0xFFFF
            return "$major.$minor"
        }

        private fun normalizeLocaleTag(raw: String): String? {
            val parts = raw.trim().replace('-', '_').split('_').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            val language = parts[0].lowercase(Locale.ROOT)
            if (language == "und") return null
            if (parts.size == 1) return language
            val normalizedSubtags = parts.drop(1).map { subtag ->
                when {
                    subtag.length == 2 || (subtag.length == 3 && subtag.all(Char::isDigit)) ->
                        subtag.uppercase(Locale.ROOT)
                    subtag.length == 4 ->
                        subtag.lowercase(Locale.ROOT).replaceFirstChar { it.uppercaseChar() }
                    else -> subtag
                }
            }
            return (listOf(language) + normalizedSubtags).joinToString("_")
        }

        private fun readLocaleTags(locales: LocaleList?): List<String> {
            if (locales == null) return emptyList()
            return (0 until locales.size()).map { locales[it].toLanguageTag() }
        }

        fun current(context: Context): LibraryDeviceSpec {
            val config = context.resources.configuration
            val appLocales = readLocaleTags(config.locales)
            val systemLocales = runCatching {
                readLocaleTags(Resources.getSystem().configuration.locales)
            }.getOrDefault(emptyList())
            val mergedLocales = mergeLocales(appLocales, systemLocales).ifEmpty {
                mergeLocales(listOf(Locale.getDefault().toLanguageTag()), emptyList())
            }
            val abiList = Build.SUPPORTED_ABIS.filter { it.isNotBlank() }.ifEmpty {
                (Build.SUPPORTED_64_BIT_ABIS.toList() + Build.SUPPORTED_32_BIT_ABIS.toList())
                    .filter { it.isNotBlank() }
                    .distinct()
            }
            val densityDpi = resolveDensityDpi(
                stableDensityDpi = DisplayMetrics.DENSITY_DEVICE_STABLE,
                currentDensityDpi = context.resources.displayMetrics.densityDpi
            )
            val glEs = context.getSystemService(ActivityManager::class.java)
                ?.deviceConfigurationInfo
                ?.reqGlEsVersion ?: 0
            val featureNames = runCatching {
                context.packageManager.systemAvailableFeatures.mapNotNull { it.name }.toSet()
            }.getOrDefault(emptySet())
            val swDp = config.smallestScreenWidthDp.takeIf { it > 0 } ?: 0
            return LibraryDeviceSpec(
                sdk = Build.VERSION.SDK_INT,
                abis = abiList,
                density = densityDpi,
                locales = mergedLocales,
                features = featureNames,
                glEsVersion = glEs,
                smallestScreenWidthDp = swDp
            )
        }
    }
}
