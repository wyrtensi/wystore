package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SigningVerifierPolicyTest {

    private val certA = "a".repeat(64)
    private val certB = "b".repeat(64)
    private val staleCatalogCert = "c".repeat(64)

    private fun installed(
        packageName: String = "ru.russianpost.android",
        versionCode: Long = 100L,
        digests: Set<String> = setOf(certA)
    ) = InstalledApp(
        packageName = packageName,
        label = "Russian Post",
        versionName = "1.0",
        versionCode = versionCode,
        lastUpdateTime = 1L,
        source = InstallSource.OTHER,
        signingDigests = digests
    )

    private fun archive(
        packageName: String = "ru.russianpost.android",
        versionCode: Long = 101L,
        splitName: String? = null,
        digests: Set<String> = setOf(certA),
        lineage: Set<String> = emptySet()
    ) = ArchiveIdentity(
        packageName = packageName,
        versionName = "1.1",
        versionCode = versionCode,
        splitName = splitName,
        signingDigests = digests,
        signingLineage = lineage
    )

    @Test
    fun catalogueDeclaredFingerprintMismatchDoesNotBlockCompatibleUpdateOrFreshInstall() {
        val updateResult = SigningVerifier.verifyIdentities(
            identities = listOf(archive(digests = setOf(certA))),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android",
            expectedSourceDigest = staleCatalogCert,
            acceptedSourceDigest = null
        )
        assertTrue(updateResult.isValid)
        assertNull(updateResult.error)

        val freshInstallResult = SigningVerifier.verifyIdentities(
            identities = listOf(archive(digests = setOf(certB))),
            installed = null,
            expectedPackageName = "ru.russianpost.android",
            expectedSourceDigest = staleCatalogCert,
            acceptedSourceDigest = null
        )
        assertTrue(freshInstallResult.isValid)
        assertNull(freshInstallResult.error)
    }

    @Test
    fun incompatibleActualApkCertificateWithoutMatchingLineageSurfacesSignatureMismatch() {
        val result = SigningVerifier.verifyIdentities(
            identities = listOf(archive(digests = setOf(certB), lineage = emptySet())),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android",
            expectedSourceDigest = certB
        )
        assertFalse(result.isValid)
        assertEquals(VerificationError.SIGNATURE_MISMATCH, result.error)
    }

    @Test
    fun compatibleV3SigningLineageProceedsEvenWhenCatalogueDeclaredFingerprintDiffers() {
        val result = SigningVerifier.verifyIdentities(
            identities = listOf(archive(digests = setOf(certB), lineage = setOf(certA, certB))),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android",
            expectedSourceDigest = staleCatalogCert
        )
        assertTrue(result.isValid)
        assertNull(result.error)
    }

    @Test
    fun splitApkWithUnpopulatedSigningInfoOnAndroid16ProceedsWhenBaseIsValid() {
        val base = archive(splitName = null, digests = setOf(certA))
        val splitWithoutSigning = archive(splitName = "config.arm64_v8a", digests = emptySet())
        val result = SigningVerifier.verifyIdentities(
            identities = listOf(base, splitWithoutSigning),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android"
        )
        assertTrue(result.isValid)
    }

    @Test
    fun splitApkWithDifferentNonEmptyCertificateIsRejectedAsMixedSignatures() {
        val base = archive(splitName = null, digests = setOf(certA))
        val mismatchedSplit = archive(splitName = "config.arm64_v8a", digests = setOf(certB))
        val result = SigningVerifier.verifyIdentities(
            identities = listOf(base, mismatchedSplit),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android"
        )
        assertFalse(result.isValid)
        assertEquals(VerificationError.MIXED_SIGNATURES, result.error)
    }
}
