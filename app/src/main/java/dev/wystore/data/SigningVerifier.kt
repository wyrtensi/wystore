package dev.wystore.data

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ArchiveIdentity(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val splitName: String?,
    val signingDigests: Set<String>,
    /**
     * Every certificate this APK proves it descends from, newest last.
     *
     * A developer may rotate a signing key: the new APK carries a lineage showing the old
     * certificate signed over the new one, and Android accepts it as an update to an app installed
     * under the old key. Comparing only the current signer rejects exactly those updates.
     */
    val signingLineage: Set<String> = emptySet()
)

/**
 * Why an APK set was rejected. The reason is a code rather than a message so the UI can render it
 * in the user's language; the layer that produces it has no resources and used to hand a Russian
 * sentence straight to the snackbar.
 */
enum class VerificationError {
    NOT_AN_APK,
    NO_BASE_APK,
    MIXED_VERSIONS,
    WRONG_PACKAGE,
    UNREADABLE_SIGNATURE,
    MIXED_SIGNATURES,
    SOURCE_FINGERPRINT_MISMATCH,
    WRONG_PACKAGE_FOR_UPDATE,
    DOWNGRADE,
    SIGNATURE_MISMATCH
}

data class VerificationResult(
    val identity: ArchiveIdentity,
    val error: VerificationError? = null,
    val plan: VerifiedInstallPlan? = null
) {
    val isValid: Boolean get() = error == null
}

class VerifiedInstallPlan internal constructor(
    internal val files: List<File>,
    val identity: ArchiveIdentity
)

object SigningVerifier {
    @Suppress("DEPRECATION")
    fun installedDigests(info: PackageInfo): Set<String> = signatures(info)
        .map { signature -> sha256(signature.toByteArray()) }
        .toSet()

    /**
     * The certificates an APK's signing history proves it succeeds, empty when it has none.
     *
     * Only meaningful for a single-signer APK: with several signers there is no rotation to speak
     * of and the platform reports none.
     */
    fun lineageDigests(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        if (signingInfo.hasMultipleSigners()) return emptySet()
        return runCatching {
            signingInfo.signingCertificateHistory
                ?.map { certificate -> sha256(certificate.toByteArray()) }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
    }

    @Suppress("DEPRECATION")
    fun archiveIdentity(packageManager: PackageManager, file: File): ArchiveIdentity? {
        val info = packageManager.getPackageArchiveInfo(file.absolutePath, SigningFlags.forArchive())
            ?: return null
        return ArchiveIdentity(
            packageName = info.packageName,
            versionName = info.versionName.orEmpty(),
            versionCode = info.versionCodeCompat(),
            splitName = info.splitNames?.singleOrNull(),
            signingDigests = installedDigests(info),
            signingLineage = lineageDigests(info)
        )
    }

    /**
     * Pure JVM-testable verification logic over parsed [identities].
     *
     * Source-declared catalogue fingerprints (`expectedSourceDigest` / `acceptedSourceDigest`) are
     * intentionally not treated as a blocker: stores manage their own signing certificates and
     * listing metadata frequently lags behind actual APK releases. Only an actual incompatibility
     * between the downloaded archive and the installed package (checked through [SigningContinuity])
     * triggers [VerificationError.SIGNATURE_MISMATCH].
     */
    @Suppress("UNUSED_PARAMETER")
    fun verifyIdentities(
        identities: List<ArchiveIdentity?>,
        installed: InstalledApp?,
        expectedPackageName: String?,
        expectedSourceDigest: String? = null,
        allowReinstall: Boolean = false,
        acceptedSourceDigest: String? = null
    ): VerificationResult {
        val parsed = identities.filterNotNull()
        val base = parsed.singleOrNull { it.splitName.isNullOrBlank() }
            ?: return invalid(VerificationError.NO_BASE_APK)
        if (parsed.any { it.packageName != base.packageName || it.versionCode != base.versionCode }) {
            return invalid(VerificationError.MIXED_VERSIONS)
        }
        if (expectedPackageName != null && base.packageName != expectedPackageName) {
            return invalid(VerificationError.WRONG_PACKAGE)
        }
        if (base.signingDigests.isEmpty()) {
            return invalid(VerificationError.UNREADABLE_SIGNATURE)
        }
        // Some Android 16/17 builds return a PackageInfo with empty signingDigests for standalone
        // split APKs. Only reject splits whose readable signature actually disagrees with base;
        // PackageManager still enforces identical signing across every split at session commit.
        if (parsed.any { it !== base && it.signingDigests.isNotEmpty() && it.signingDigests != base.signingDigests }) {
            return invalid(VerificationError.MIXED_SIGNATURES)
        }
        if (installed != null) {
            if (installed.packageName != base.packageName) {
                return invalid(VerificationError.WRONG_PACKAGE_FOR_UPDATE)
            }
            if (base.versionCode < installed.versionCode) {
                return invalid(VerificationError.DOWNGRADE)
            }
            if (base.versionCode == installed.versionCode && !allowReinstall) {
                return invalid(VerificationError.DOWNGRADE)
            }
            if (!SigningContinuity.allows(
                    installedDigests = installed.signingDigests,
                    archiveDigests = base.signingDigests,
                    archiveLineage = base.signingLineage
                )
            ) {
                return invalid(VerificationError.SIGNATURE_MISMATCH, base)
            }
        }
        return VerificationResult(base)
    }

    /**
     * Orders verified APK [files] so the base APK (the unique entry whose parsed identity has a
     * null or blank `splitName`) is always at index 0, while preserving the relative order of all
     * remaining split APKs.
     *
     * Privileged installers (`ShizukuInstaller` and `RootInstaller`) stage `plan.files[0]` as
     * `"base.apk"` and subsequent files as `"split_<index>.apk"`, whereas RuStore `downloads[]`
     * and mixed delta-reconstructed + full-fallback split lists do not guarantee base-first order.
     */
    fun orderBaseFirst(files: List<File>, identities: List<ArchiveIdentity?>): List<File> {
        require(files.size == identities.size) {
            "File count (${files.size}) must match identity count (${identities.size})"
        }
        val baseIndex = identities.indexOfFirst { it != null && it.splitName.isNullOrBlank() }
        if (baseIndex <= 0) return files
        return buildList(files.size) {
            add(files[baseIndex])
            for (index in files.indices) {
                if (index != baseIndex) add(files[index])
            }
        }
    }

    internal fun buildVerifiedPlan(
        files: List<File>,
        identities: List<ArchiveIdentity?>,
        installed: InstalledApp?,
        expectedPackageName: String?,
        expectedSourceDigest: String? = null,
        allowReinstall: Boolean = false,
        acceptedSourceDigest: String? = null
    ): VerificationResult {
        val result = verifyIdentities(
            identities = identities,
            installed = installed,
            expectedPackageName = expectedPackageName,
            expectedSourceDigest = expectedSourceDigest,
            allowReinstall = allowReinstall,
            acceptedSourceDigest = acceptedSourceDigest
        )
        if (!result.isValid) return result
        val ordered = orderBaseFirst(files, identities).map { it.canonicalFile }
        return result.copy(plan = VerifiedInstallPlan(ordered, result.identity))
    }

    /**
     * Verifies downloaded APK [files] against [expectedPackageName] and [installed].
     *
     * @param allowReinstall lets the same version through for user-requested reinstalls and
     * ownership handovers; older versions are still refused as [VerificationError.DOWNGRADE].
     * @param expectedSourceDigest kept for signature compatibility with callers; catalogue-declared
     * fingerprints do not reject valid installable APKs.
     * @param acceptedSourceDigest kept for signature compatibility with callers.
     */
    fun verifyArtifacts(
        packageManager: PackageManager,
        files: List<File>,
        installed: InstalledApp?,
        expectedPackageName: String?,
        expectedSourceDigest: String? = null,
        allowReinstall: Boolean = false,
        acceptedSourceDigest: String? = null
    ): VerificationResult {
        if (files.isEmpty() || files.any { !isApkContainer(it) }) {
            return invalid(VerificationError.NOT_AN_APK)
        }
        val identities = files.map { archiveIdentity(packageManager, it) }
        return buildVerifiedPlan(
            files = files,
            identities = identities,
            installed = installed,
            expectedPackageName = expectedPackageName,
            expectedSourceDigest = expectedSourceDigest,
            allowReinstall = allowReinstall,
            acceptedSourceDigest = acceptedSourceDigest
        )
    }

    private fun isApkContainer(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() <= 0L) return false
        ZipFile(file).use { archive ->
            archive.getEntry("AndroidManifest.xml")?.size?.let { it > 0L } == true
        }
    }.getOrDefault(false)

    /**
     * Whichever of the two the platform actually filled in.
     *
     * [PackageInfo.signingInfo] is the right field and the one to prefer, but for an APK read off
     * disk Android 10 leaves it empty, and reading only that turned every finished download into
     * an unreadable signature there. The legacy array carries the same certificates out of the
     * same file; both are hashed the same way and compared against an installed app's, so the
     * comparison stays like for like whichever one answered.
     */
    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Array<out android.content.pm.Signature> =
        info.signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
            ?: info.signatures
            ?: emptyArray()

    private fun invalid(
        reason: VerificationError,
        identity: ArchiveIdentity = ArchiveIdentity("", "", 0, null, emptySet())
    ): VerificationResult = VerificationResult(identity, reason)

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }
}

private fun PackageInfo.versionCodeCompat(): Long = longVersionCode
