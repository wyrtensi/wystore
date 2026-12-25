package dev.wystore.data

import dev.wystore.updates.ShizukuInstallPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SigningVerifierPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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

    @Test
    fun buildVerifiedPlanPlacesBaseApkFirstForMixedDeltaAndFullSplitsAndStagesBaseFirstInShizuku() {
        val deltaSplitArm64 = tempFolder.newFile("delta_patched_0.apk").apply { writeBytes(ByteArray(3100) { 1 }) }
        val fullBaseApk = tempFolder.newFile("item_1_base.apk").apply { writeBytes(ByteArray(8200) { 2 }) }
        val deltaSplitRu = tempFolder.newFile("delta_patched_2.apk").apply { writeBytes(ByteArray(1400) { 3 }) }

        val verification = SigningVerifier.buildVerifiedPlan(
            files = listOf(deltaSplitArm64, fullBaseApk, deltaSplitRu),
            identities = listOf(
                archive(splitName = "config.arm64_v8a", digests = setOf(certA)),
                archive(splitName = null, digests = setOf(certA)),
                archive(splitName = "config.ru", digests = setOf(certA))
            ),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android"
        )

        assertTrue(verification.isValid)
        val plan = verification.plan!!
        assertEquals(
            listOf(fullBaseApk.canonicalFile, deltaSplitArm64.canonicalFile, deltaSplitRu.canonicalFile),
            plan.files
        )

        val staged = ShizukuInstallPolicy.stageWrites(plan.files, sessionId = 909)
        assertEquals(fullBaseApk.canonicalFile, staged[0].first)
        assertEquals(
            listOf("pm", "install-write", "-S", "8200", "909", "base.apk", "-"),
            staged[0].second
        )
        assertEquals(deltaSplitArm64.canonicalFile, staged[1].first)
        assertEquals(
            listOf("pm", "install-write", "-S", "3100", "909", "split_1.apk", "-"),
            staged[1].second
        )
        assertEquals(deltaSplitRu.canonicalFile, staged[2].first)
        assertEquals(
            listOf("pm", "install-write", "-S", "1400", "909", "split_2.apk", "-"),
            staged[2].second
        )
    }

    @Test
    fun orderBaseFirstHandlesUnparsedSplitIdentitiesOnOlderAndroidBuilds() {
        val unparsedSplit = tempFolder.newFile("split_config.xxhdpi.apk").apply { writeBytes(ByteArray(500) { 4 }) }
        val deltaBase = tempFolder.newFile("delta_base.apk").apply { writeBytes(ByteArray(4000) { 5 }) }

        val verification = SigningVerifier.buildVerifiedPlan(
            files = listOf(unparsedSplit, deltaBase),
            identities = listOf(null, archive(splitName = null, digests = setOf(certA))),
            installed = installed(digests = setOf(certA)),
            expectedPackageName = "ru.russianpost.android"
        )

        assertTrue(verification.isValid)
        assertEquals(
            listOf(deltaBase.canonicalFile, unparsedSplit.canonicalFile),
            verification.plan!!.files
        )
    }
}
