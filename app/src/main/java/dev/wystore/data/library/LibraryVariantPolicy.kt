package dev.wystore.data.library

import kotlin.math.abs

enum class LibraryIncompatibility { ANDROID, ABI, FEATURES, GRAPHICS, SPLITS, NO_VARIANT }
sealed interface LibrarySelection {
    data class Compatible(val version: ResolvedLibraryVersion) : LibrarySelection
    data class Unsupported(val reasons: Set<LibraryIncompatibility>) : LibrarySelection
}
data class ResolvedLibraryVersion(
    val packageName: String, val label: String, val variantId: String,
    val versionCode: Long, val versionName: String, val publicationHash: String,
    val certificates: Set<String>, val certificateScopeSdk: Int?,
    val members: List<LibraryMember>, val artifacts: List<LibraryArtifact>,
    val deltas: List<LibraryDelta> = emptyList()
) {
    val totalBytes: Long get() = artifacts.fold(0L) { total, item -> Math.addExact(total, item.size) }
    fun preliminaryCertificates(sdk: Int): Set<String> =
        if (certificateScopeSdk == null || certificateScopeSdk == sdk) certificates else emptySet()
}

/** Select one complete delivered set; profiles are sampling cohorts rather than device model requirements. */
object LibraryVariantPolicy {
    private val TV_ID_TOKEN = Regex("(?<![a-z0-9])(?:tv|leanback|androidtv)(?![a-z0-9])", RegexOption.IGNORE_CASE)

    fun select(app: LibraryApplication, device: LibraryDeviceSpec): LibrarySelection {
        val failures = linkedSetOf<LibraryIncompatibility>()
        val deviceAbis = device.abis.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val deviceFeatures = device.effectiveFeatures()

        val candidates = app.variants.filter { variant ->
            val reasons = incompatibilityReasons(variant, device, deviceAbis, deviceFeatures)
            if (reasons.isNotEmpty()) failures += reasons
            reasons.isEmpty()
        }
        val selected = candidates.sortedWith(
            compareByDescending<LibraryVariant> { it.versionCode }
                .thenBy { variant -> abiRank(variant.compatibility, deviceAbis) }
                .thenBy { variant -> tvTraitRank(variant, device) }
                .thenBy { variant -> localeRank(variant.compatibility, device.locales) }
                .thenBy { variant -> densityDistance(variant.compatibility.density, device.density) }
                // On equal density distance, prefer higher density so assets scale down crisply.
                .thenBy { variant -> if (variant.compatibility.density >= device.density) 0 else 1 }
                // All candidates satisfy minSdk <= device.sdk; prefer the build targeting a closer
                // modern SDK level over a legacy build of the same version.
                .thenByDescending { variant -> variant.compatibility.minSdk }
                .thenBy { variant -> abiSpecificityRank(variant.compatibility) }
                .thenBy { it.id }
        ).firstOrNull()
            ?: return LibrarySelection.Unsupported(failures.ifEmpty { setOf(LibraryIncompatibility.NO_VARIANT) })
        return LibrarySelection.Compatible(resolve(app, selected))
    }

    fun resolve(app: LibraryApplication, selected: LibraryVariant): ResolvedLibraryVersion {
        require(selected in app.variants) { "Variant does not belong to application" }
        val members = selected.files.sortedBy { if (it.role == "base") 0 else 1 }
        val artifactHashes = members.mapTo(hashSetOf()) { it.artifact }
        val relevantDeltas = app.deltas.filter { it.toArtifact in artifactHashes }
        return ResolvedLibraryVersion(app.packageName, app.name, selected.id,
            selected.versionCode, selected.versionName, app.publication.catalog.sha256,
            selected.certificates, selected.certificateScopeSdk, members,
            members.map { app.artifacts.getValue(it.artifact) },
            deltas = relevantDeltas)
    }

    private fun incompatibilityReasons(
        variant: LibraryVariant,
        device: LibraryDeviceSpec,
        deviceAbis: List<String>,
        deviceFeatures: Set<String>
    ): List<LibraryIncompatibility> {
        val c = variant.compatibility
        val reasons = mutableListOf<LibraryIncompatibility>()
        if (variant.versionCode <= 0L) {
            reasons += LibraryIncompatibility.NO_VARIANT
        }
        if (c.minSdk > device.sdk || (c.maxSdk != null && device.sdk > c.maxSdk)) {
            reasons += LibraryIncompatibility.ANDROID
        }
        val variantAbis = c.nativeAbis.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (variantAbis.isNotEmpty() && deviceAbis.none { it in variantAbis }) {
            reasons += LibraryIncompatibility.ABI
        }
        if (!deviceFeatures.containsAll(c.requiredFeatures)) {
            reasons += LibraryIncompatibility.FEATURES
        }
        // Only enforce OpenGL ES version when the device actually reported a valid version (> 0);
        // an undefined 0 read must not reject every app that declares a minimum GL ES level.
        if (device.glEsVersion > 0 && c.glEsVersion > device.glEsVersion) {
            reasons += LibraryIncompatibility.GRAPHICS
        }
        if (!c.providedSplitTypes.containsAll(c.requiredSplitTypes) ||
            !variant.files.map { it.split }.toSet().containsAll(c.usesSplits)
        ) {
            reasons += LibraryIncompatibility.SPLITS
        }
        return reasons
    }

    /**
     * Prefers the earliest matching ABI in [deviceAbis] (e.g. `arm64-v8a` before `armeabi-v7a`
     * fallback), and places universal (no native libraries) builds right after native matches.
     */
    private fun abiRank(c: LibraryCompatibility, deviceAbis: List<String>): Int {
        val variantAbis = c.nativeAbis.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (variantAbis.isEmpty()) return deviceAbis.size
        val matchIndex = deviceAbis.indexOfFirst { it in variantAbis }
        return if (matchIndex >= 0) matchIndex else deviceAbis.size + 1
    }

    private fun abiSpecificityRank(c: LibraryCompatibility): Int =
        if (c.nativeAbis.isEmpty()) 0 else c.nativeAbis.size

    private fun tvTraitRank(variant: LibraryVariant, device: LibraryDeviceSpec): Int {
        if (!device.isTv) return 0
        val isTvVariant = LibraryDeviceSpec.FEATURE_LEANBACK in variant.compatibility.requiredFeatures ||
            LibraryDeviceSpec.FEATURE_TELEVISION in variant.compatibility.requiredFeatures ||
            TV_ID_TOKEN.containsMatchIn(variant.id)
        return if (isTvVariant) 0 else 1
    }

    private fun densityDistance(variantDensity: Int, deviceDensity: Int): Long {
        if (variantDensity <= 0 || deviceDensity <= 0) return 0L
        return abs(variantDensity.toLong() - deviceDensity.toLong())
    }

    /**
     * Ranks locale compatibility in strict user-preference order across [preferred]: matching a
     * higher-priority user locale (whether via primary [LibraryCompatibility.locale] or bundled
     * [LibraryCompatibility.languages] splits) always beats falling back to a lower-priority
     * locale. Within the same preferred locale slot, prefers exact primary locale -> same primary
     * language -> bundled language split, with English as the final fallback.
     */
    private fun localeRank(c: LibraryCompatibility, preferred: List<String>): Int {
        val normalizedPreferred = preferred.map(::normalizeLocale).filter { it.isNotEmpty() }
        val primaryLocale = normalizeLocale(c.locale)
        val primaryLanguage = primaryLocale.substringBefore('_')
        val bundled = c.languages.map(::normalizeLocale).toSet()
        val bundledLanguages = bundled.map { it.substringBefore('_') }.toSet()

        for ((index, pref) in normalizedPreferred.withIndex()) {
            val prefLang = pref.substringBefore('_')
            if (pref == primaryLocale) return index * 3
            if (prefLang == primaryLanguage) return index * 3 + 1
            if (pref in bundled || prefLang in bundledLanguages) return index * 3 + 2
        }

        val fallbackBase = normalizedPreferred.size * 3
        return when {
            primaryLanguage == "en" -> fallbackBase
            "en" in bundledLanguages -> fallbackBase + 1
            else -> fallbackBase + 2
        }
    }

    private fun normalizeLocale(tag: String): String =
        tag.trim().replace('-', '_').lowercase()
}
