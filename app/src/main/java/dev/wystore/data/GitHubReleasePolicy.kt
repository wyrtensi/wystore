package dev.wystore.data

/**
 * Chooses which GitHub release to install and which of its assets to download.
 *
 * Real repositories break the naive "first release that is not a prerelease" rule in three ways:
 * some publish a rolling `nightly`/`canary` tag that is *not* flagged as a prerelease and always
 * sorts first; some publish releases with no APK at all (notes-only tags, or desktop-only builds);
 * and some attach unrelated `.apk` files — sing-box ships OpenWrt/Alpine packages that also end in
 * `.apk`. Picking blindly hands the user a router package or an empty release.
 */
object GitHubReleasePolicy {

    /** Confirmation must describe the selected APK, including an explicitly opened older release. */
    fun releaseForAsset(
        releases: List<GitHubRelease>,
        assetId: Long,
        openedRelease: GitHubRelease? = null
    ): GitHubRelease? = releases.firstOrNull { release -> release.assets.any { it.id == assetId } }
        ?: openedRelease?.takeIf { release -> release.assets.any { it.id == assetId } }

    /** Tags that are not a stable build even when the release is not flagged `prerelease`. */
    private val UNSTABLE_TAG = Regex(
        "(?i)(^|[^a-z0-9])(nightly|canary|snapshot|preview|dev|alpha|beta|rc)([^a-z0-9]|\\d|$)"
    )

    /** How release assets spell each Android ABI in their file names. */
    private val ABI_ALIASES = mapOf(
        "arm64-v8a" to listOf("arm64-v8a", "arm64_v8a", "arm64v8a", "arm64-v8", "arm64", "aarch64", "armv8a", "armv8", "v8a"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armeabi_v7a", "armeabiv7a", "armeabi-v7", "armeabi", "armv7a", "armv7", "arm32", "v7a"),
        "armeabi" to listOf("armeabi"),
        "x86_64" to listOf("x86_64", "x86-64", "x8664", "x64", "amd64"),
        "x86" to listOf("x86", "i686", "i386", "ia32")
    )
    private val ABI_TOKEN = Regex(
        "(?<![a-z0-9])(?:" + ABI_ALIASES.values.flatten().distinct()
            .sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![a-z0-9])",
        RegexOption.IGNORE_CASE
    )
    private val ANDROID_RANGE = Regex(
        "(?<![a-z0-9])android(\\d+(?:\\.\\d+)?)(\\+|-(\\d+(?:\\.\\d+)?))(?![a-z0-9])",
        RegexOption.IGNORE_CASE
    )
    private val UNIVERSAL_ALIASES = listOf("universal", "all", "fat")
    private val UNSIGNED_TOKEN = Regex("(?<![a-z0-9])(?:unsigned|unaligned)(?![a-z0-9])", RegexOption.IGNORE_CASE)
    private val TEST_TOKEN = Regex("(?<![a-z0-9])(?:androidtest|test|mock)(?![a-z0-9])", RegexOption.IGNORE_CASE)
    private val DEBUG_TOKEN = Regex("(?<![a-z0-9])debug(?![a-z0-9])", RegexOption.IGNORE_CASE)
    private val WEAR_AUTO_TOKEN = Regex("(?<![a-z0-9])(?:wear|wearos|automotive)(?![a-z0-9])", RegexOption.IGNORE_CASE)
    private val FDROID_TOKEN = Regex("(?<![a-z0-9])fdroid(?![a-z0-9])", RegexOption.IGNORE_CASE)
    private val RELEASE_TOKEN = Regex("(?<![a-z0-9])(?:release|signed|github|standalone|standard)(?![a-z0-9])", RegexOption.IGNORE_CASE)

    fun isStable(release: GitHubRelease): Boolean =
        !release.prerelease && !UNSTABLE_TAG.containsMatchIn(release.tagName)

    /** Installable assets of one release, after applying an entry-specific name filter. */
    fun apkAssets(release: GitHubRelease, assetPattern: Regex? = null): List<GitHubAsset> =
        release.assets
            .filter { it.name.endsWith(".apk", ignoreCase = true) }
            .filter { assetPattern == null || assetPattern.containsMatchIn(it.name) }

    /**
     * Newest release that can actually be installed. Prefers a stable tag, then any non-prerelease,
     * then anything at all — but never returns a release with no installable asset.
     */
    fun selectRelease(releases: List<GitHubRelease>, assetPattern: Regex? = null): GitHubRelease? {
        val installable = releases.filter { apkAssets(it, assetPattern).isNotEmpty() }
        return installable.firstOrNull { isStable(it) }
            ?: installable.firstOrNull { !it.prerelease }
            ?: installable.firstOrNull()
    }

    /**
     * The asset to download for this device. Prefers a build for the device's own ABI over a
     * universal one, avoids debug/unsigned/test/wear/fdroid-mismatch builds when clean release
     * candidates exist, and uses file size as the final tie-breaker.
     */
    fun preferredAsset(
        assets: List<GitHubAsset>,
        supportedAbis: List<String> = emptyList(),
        deviceSdk: Int? = null
    ): GitHubAsset? {
        val eligible = assets.filter { isAndroidCompatible(it.name, deviceSdk) }
        if (eligible.isEmpty()) return null
        if (eligible.size == 1) return eligible.single()
        // The device's own ABIs, in the device's order of preference.
        for (abi in supportedAbis.map { it.lowercase() }) {
            val aliases = ABI_ALIASES[abi] ?: listOf(abi)
            pickBestVariant(eligible.filter { asset -> abiTokens(asset.name).any { it in aliases } })
                ?.let { return it }
        }
        UNIVERSAL_ALIASES.forEach { alias ->
            pickBestVariant(eligible.filter { nameHasToken(it.name, alias) })?.let { return it }
        }
        // A build that names no ABI at all is presumably for every ABI. One that names another
        // ABI is not: a 32-bit TV box handed the arm64 build fails with NO_MATCHING_ABIS.
        pickBestVariant(eligible.filter { asset -> abiTokens(asset.name).isEmpty() })
            ?.let { return it }
        // Every build is for some other ABI. The best-scoring smallest still fails, but with the
        // installer's own explanation rather than a silent "nothing to install".
        return pickBestVariant(eligible)
    }

    private fun pickBestVariant(candidates: List<GitHubAsset>): GitHubAsset? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.single()
        return candidates.minWithOrNull(
            compareBy<GitHubAsset> { variantPenalty(it.name) }
                .thenBy { it.sizeBytes }
        )
    }

    /**
     * Lower is better. Keeps unsigned/debug/test/wear/fdroid builds behind regular release APKs
     * when both appear in the same ABI bucket, without ever rejecting a repository whose only
     * published APKs carry those tokens (such as Termux's `github-debug` builds).
     */
    private fun variantPenalty(name: String): Int {
        var score = 0
        if (UNSIGNED_TOKEN.containsMatchIn(name)) score += 400
        if (TEST_TOKEN.containsMatchIn(name)) score += 300
        if (DEBUG_TOKEN.containsMatchIn(name)) score += 200
        if (WEAR_AUTO_TOKEN.containsMatchIn(name)) score += 150
        if (FDROID_TOKEN.containsMatchIn(name)) score += 50
        if (RELEASE_TOKEN.containsMatchIn(name)) score -= 10
        return score
    }

    private fun abiTokens(name: String): Set<String> =
        ABI_TOKEN.findAll(name).map { it.value.lowercase() }.toSet()

    private fun isAndroidCompatible(name: String, deviceSdk: Int?): Boolean {
        if (deviceSdk == null) return true
        val match = ANDROID_RANGE.find(name) ?: return true
        val minimum = AndroidSdkCompatibility.sdkForRelease(match.groupValues[1]) ?: return true
        val upperLabel = match.groupValues[3]
        val maximum = if (upperLabel.isEmpty()) null else {
            val firstSdk = AndroidSdkCompatibility.sdkForRelease(upperLabel) ?: return true
            // A whole Android release can span several SDKs, such as Android 12 and 12.1.
            val nextRelease = upperLabel.toIntOrNull()?.plus(1)?.toString()
            val nextSdk = nextRelease?.let(AndroidSdkCompatibility::sdkForRelease)
            nextSdk?.minus(1) ?: firstSdk
        }
        return deviceSdk >= minimum && (maximum == null || deviceSdk <= maximum)
    }

    /**
     * Whether [alias] appears in [name] as a whole token separated by non-alphanumeric characters
     * (including hyphens, dots, and underscores): "x86" must not match "x86_64" when checked via
     * [ABI_TOKEN], and "universal" matches both `app-universal.apk` and `app_universal.apk`.
     */
    private fun nameHasToken(name: String, alias: String): Boolean {
        val lower = name.lowercase()
        var from = 0
        while (true) {
            val index = lower.indexOf(alias, from)
            if (index < 0) return false
            val before = lower.getOrNull(index - 1)
            val after = lower.getOrNull(index + alias.length)
            if (!before.isWordChar() && !after.isWordChar()) return true
            from = index + 1
        }
    }

    private fun Char?.isWordChar(): Boolean = this != null && isLetterOrDigit()
}
