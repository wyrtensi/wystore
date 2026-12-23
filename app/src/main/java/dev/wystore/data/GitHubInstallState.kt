package dev.wystore.data

/** Where a GitHub-hosted app stands against the release the page is showing. */
enum class GitHubInstallState {
    /** Nothing of it on the device. */
    NotInstalled,

    /** The release is genuinely newer than what is installed. */
    UpdateAvailable,

    /** What is installed is exactly this release. */
    Current,

    /**
     * The phone is ahead of the release on screen - an older one picked from the list, or a
     * project whose GitHub builds trail what is installed. Nothing can be installed over it:
     * Android refuses a downgrade, and the store used to download the whole asset before finding
     * that out and dropping it without a word.
     */
    InstalledNewer,

    /** Installed, but the two version strings cannot be compared. */
    Unknown
}

/**
 * Structured representation of a GitHub release tag or installed Android `versionName`.
 *
 * Handles common repository prefixes (`v`, `v.`, `release-`, `rel/`, `android-`, `app-v`),
 * numeric segment comparison (`1.9 < 1.10`, `1.2 == 1.2.0`), and prerelease ordering
 * (`dev/nightly < alpha < beta < preview/pre < rc < stable`) while ignoring non-prerelease build
 * metadata (`+build7`) and flavor suffixes (`-foss`, `-fdroid`, `-libre`, `-release`).
 */
data class GitHubVersion(
    val segments: List<Int>,
    val prereleaseStage: Int = STAGE_STABLE,
    val prereleaseNumbers: List<Int> = emptyList()
) : Comparable<GitHubVersion> {

    val isPrerelease: Boolean get() = prereleaseStage < STAGE_STABLE

    override fun compareTo(other: GitHubVersion): Int {
        val maxLen = maxOf(segments.size, other.segments.size)
        for (i in 0 until maxLen) {
            val left = segments.getOrElse(i) { 0 }
            val right = other.segments.getOrElse(i) { 0 }
            if (left != right) return left.compareTo(right)
        }
        if (prereleaseStage != other.prereleaseStage) {
            return prereleaseStage.compareTo(other.prereleaseStage)
        }
        if (prereleaseStage == STAGE_STABLE) return 0
        val preLen = maxOf(prereleaseNumbers.size, other.prereleaseNumbers.size)
        for (i in 0 until preLen) {
            val left = prereleaseNumbers.getOrElse(i) { 0 }
            val right = other.prereleaseNumbers.getOrElse(i) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    companion object {
        const val STAGE_DEV = 1
        const val STAGE_ALPHA = 2
        const val STAGE_BETA = 3
        const val STAGE_PREVIEW = 4
        const val STAGE_RC = 5
        const val STAGE_STABLE = Int.MAX_VALUE

        private val LEADING_PREFIX = Regex(
            "(?i)^(?:(?:release|rel|ver|version|android|app|client|tag|build)[-_/.\\s]*)*v?\\.?"
        )
        private val CORE_NUMERIC = Regex("^(\\d+(?:\\.\\d+)*)(.*)$")
        private val EMBEDDED_VERSION = Regex("(?:^|[-_/.\\s])v?\\.?(\\d+(?:\\.\\d+)+)(.*)$", RegexOption.IGNORE_CASE)
        private val PRERELEASE_PATTERN = Regex(
            "(?i)(?:^|[-_.\\s])(dev|nightly|canary|snapshot|alpha|a|beta|b|preview|pre|rc)(?:[-_.]?(\\d+(?:\\.\\d+)*))?(?=$|[-_.+\\s])"
        )

        fun parse(raw: String?): GitHubVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            // Strip SemVer build metadata (+build123) first so it never interferes with prerelease parsing.
            val withoutBuild = trimmed.substringBefore('+').trim()
            if (withoutBuild.isEmpty()) return null

            val stripped = withoutBuild.replaceFirst(LEADING_PREFIX, "")
            val coreMatch = CORE_NUMERIC.find(stripped)
                ?: EMBEDDED_VERSION.find(withoutBuild)
                ?: return null

            val numericPart = coreMatch.groupValues[1]
            val suffixPart = coreMatch.groupValues[2]
            val segments = numericPart.split('.').map { it.toIntOrNull() ?: return null }
            if (segments.isEmpty()) return null

            val preMatch = PRERELEASE_PATTERN.find(suffixPart)
            if (preMatch == null) {
                return GitHubVersion(segments = segments)
            }
            val token = preMatch.groupValues[1].lowercase()
            val stage = when (token) {
                "dev", "nightly", "canary", "snapshot" -> STAGE_DEV
                "alpha", "a" -> STAGE_ALPHA
                "beta", "b" -> STAGE_BETA
                "preview", "pre" -> STAGE_PREVIEW
                "rc" -> STAGE_RC
                else -> STAGE_STABLE
            }
            val preNumbers = preMatch.groupValues[2]
                .takeIf { it.isNotEmpty() }
                ?.split('.')
                ?.mapNotNull { it.toIntOrNull() }
                .orEmpty()
            return GitHubVersion(
                segments = segments,
                prereleaseStage = stage,
                prereleaseNumbers = preNumbers
            )
        }

        fun compare(left: GitHubVersion, right: GitHubVersion): Int = left.compareTo(right)
    }
}

/**
 * Decides what a GitHub app page should offer.
 *
 * The page used to choose by "is it installed at all", so an app already running the release on
 * screen was still offered "Update" — and pressing it downloaded and reinstalled the same build.
 * A RuStore card has never behaved that way, and there is no reason this one should.
 */
object GitHubInstallStatePolicy {

    fun stateFor(installedVersionName: String?, releaseTag: String?): GitHubInstallState {
        if (installedVersionName.isNullOrBlank()) return GitHubInstallState.NotInstalled
        val installed = GitHubVersion.parse(installedVersionName)
            ?: return GitHubInstallState.Unknown
        val release = GitHubVersion.parse(releaseTag) ?: return GitHubInstallState.Unknown
        val comparison = GitHubVersion.compare(release, installed)
        return when {
            comparison > 0 -> GitHubInstallState.UpdateAvailable
            comparison < 0 -> GitHubInstallState.InstalledNewer
            else -> GitHubInstallState.Current
        }
    }
}
