package dev.wystore.data.library

import android.app.ActivityManager
import android.content.Context
import android.os.Build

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

    /**
     * Effective feature set used for APK compatibility matching. On Android, a touchscreen device
     * implicitly satisfies `android.hardware.faketouch` even on ROMs that omit it from the explicit
     * system feature list.
     */
    fun effectiveFeatures(): Set<String> =
        if (FEATURE_TOUCHSCREEN in features && FEATURE_FAKETOUCH !in features) {
            features + FEATURE_FAKETOUCH
        } else {
            features
        }

    companion object {
        const val FEATURE_LEANBACK = "android.software.leanback"
        const val FEATURE_TELEVISION = "android.hardware.type.television"
        const val FEATURE_TOUCHSCREEN = "android.hardware.touchscreen"
        const val FEATURE_FAKETOUCH = "android.hardware.faketouch"
        const val TABLET_MIN_SW_DP = 600

        fun current(context: Context): LibraryDeviceSpec {
            val config = context.resources.configuration
            val locales = config.locales
            val abiList = Build.SUPPORTED_ABIS.filter { it.isNotBlank() }.ifEmpty {
                (Build.SUPPORTED_64_BIT_ABIS.toList() + Build.SUPPORTED_32_BIT_ABIS.toList())
                    .filter { it.isNotBlank() }
                    .distinct()
            }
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
                density = context.resources.displayMetrics.densityDpi,
                locales = (0 until locales.size()).map { locales[it].toLanguageTag().replace('-', '_') },
                features = featureNames,
                glEsVersion = glEs,
                smallestScreenWidthDp = swDp
            )
        }
    }
}
