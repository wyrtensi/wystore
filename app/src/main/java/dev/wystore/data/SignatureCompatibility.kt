package dev.wystore.data

/** Whether an update from a source can install over what is already on the phone. */
enum class SignatureCompatibility {
    /** The certificate matches what the installed app carries (or proves continuity via lineage). */
    COMPATIBLE,

    /** The certificate is incompatible: Android will refuse to update in place. */
    MISMATCH,

    /**
     * The installed copy carries the signature previously accepted from this source in place of
     * the one its catalogue advertises.
     */
    SOURCE_UNCONFIRMED,

    /** Not enough is known - no comparable certificate, or the installed signature is unreadable. */
    UNKNOWN
}

/**
 * Evaluates signing compatibility between an installed app and either a downloaded archive or a
 * source's declared metadata.
 *
 * Catalogue metadata (`signatureHint`) is frequently stale when developers rotate keys or stores
 * re-sign/rebuild packages without updating listing metadata, so a declared-only disagreement must
 * never block update checks or automatic downloads. Actual installability is decided only from the
 * downloaded APK's signing certificates and v3 signing lineage via [evaluateArchive] (and ultimately
 * enforced by Android's PackageManager).
 */
object SignatureCompatibilityPolicy {

    private val FINGERPRINT = Regex("[0-9a-f]{64}")

    /**
     * Evaluates whether an actual downloaded archive can be installed over an already-installed
     * package. This is the authoritative check that may surface a replace/reinstall warning.
     */
    fun evaluateArchive(
        installedDigests: Set<String>,
        archiveDigests: Set<String>,
        archiveLineage: Set<String> = emptySet()
    ): SignatureCompatibility {
        if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
            return SignatureCompatibility.UNKNOWN
        }
        val normalizedInstalled = installedDigests.mapTo(mutableSetOf()) { it.trim().lowercase() }
        val normalizedArchive = archiveDigests.mapTo(mutableSetOf()) { it.trim().lowercase() }
        val normalizedLineage = archiveLineage.mapTo(mutableSetOf()) { it.trim().lowercase() }
        return if (SigningContinuity.allows(normalizedInstalled, normalizedArchive, normalizedLineage)) {
            SignatureCompatibility.COMPATIBLE
        } else {
            SignatureCompatibility.MISMATCH
        }
    }

    /**
     * Declared catalogue fingerprints never block update checks or automatic downloads: sources
     * manage their own signing metadata, and only an actual APK incompatibility (checked after
     * download via [evaluateArchive] or Android's `INSTALL_FAILED_UPDATE_INCOMPATIBLE`) warrants
     * warning the user.
     */
    fun shouldBlockUpdateForCatalogueFingerprint(): Boolean = false

    /**
     * Compares a source's catalogue-declared fingerprint against what is installed on the phone.
     *
     * Kept for legacy callers (adoption/takeover hints); update checks and verification must use
     * [evaluateArchive] rather than blocking on catalogue-declared fingerprints.
     */
    fun evaluate(
        installedDigests: Set<String>,
        declaredFingerprint: String?,
        acceptedFingerprint: String? = null
    ): SignatureCompatibility {
        val declared = declaredFingerprint?.trim()?.lowercase()?.takeIf { it.matches(FINGERPRINT) }
            ?: return SignatureCompatibility.UNKNOWN
        if (installedDigests.isEmpty()) return SignatureCompatibility.UNKNOWN
        val installed = installedDigests.map { it.lowercase() }
        return when {
            declared in installed -> SignatureCompatibility.COMPATIBLE
            acceptedFingerprint?.trim()?.lowercase() in installed ->
                SignatureCompatibility.SOURCE_UNCONFIRMED
            else -> SignatureCompatibility.MISMATCH
        }
    }
}
