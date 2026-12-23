package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SignatureCompatibilityPolicyTest {

    private val installed = "a".repeat(64)
    private val other = "b".repeat(64)

    @Test
    fun theSameFingerprintIsCompatible() {
        assertEquals(
            SignatureCompatibility.COMPATIBLE,
            SignatureCompatibilityPolicy.evaluate(setOf(installed), installed.uppercase())
        )
    }

    /**
     * The case that used to cost a full download: an app installed from somewhere else, whose
     * store build is signed with a different key and can never install over it.
     */
    @Test
    fun aDifferentDeclaredFingerprintIsAMismatch() {
        assertEquals(
            SignatureCompatibility.MISMATCH,
            SignatureCompatibilityPolicy.evaluate(setOf(installed), other)
        )
    }

    @Test
    fun nothingToCompareIsNotAMismatch() {
        assertEquals(
            SignatureCompatibility.UNKNOWN,
            SignatureCompatibilityPolicy.evaluate(setOf(installed), null)
        )
        assertEquals(
            SignatureCompatibility.UNKNOWN,
            SignatureCompatibilityPolicy.evaluate(setOf(installed), "не отпечаток")
        )
        assertEquals(
            SignatureCompatibility.UNKNOWN,
            SignatureCompatibilityPolicy.evaluate(emptySet(), installed)
        )
    }

    @Test
    fun declaredCatalogueFingerprintNeverBlocksUpdateChecks() {
        assertFalse(SignatureCompatibilityPolicy.shouldBlockUpdateForCatalogueFingerprint())
    }

    @Test
    fun evaluateArchiveAcceptsMatchingCertOrLineageAndRejectsIncompatibleCert() {
        assertEquals(
            SignatureCompatibility.COMPATIBLE,
            SignatureCompatibilityPolicy.evaluateArchive(setOf(installed), setOf(installed.uppercase()))
        )
        assertEquals(
            SignatureCompatibility.COMPATIBLE,
            SignatureCompatibilityPolicy.evaluateArchive(
                installedDigests = setOf(installed),
                archiveDigests = setOf(other),
                archiveLineage = setOf(installed, other)
            )
        )
        assertEquals(
            SignatureCompatibility.MISMATCH,
            SignatureCompatibilityPolicy.evaluateArchive(
                installedDigests = setOf(installed),
                archiveDigests = setOf(other),
                archiveLineage = emptySet()
            )
        )
        assertEquals(
            SignatureCompatibility.UNKNOWN,
            SignatureCompatibilityPolicy.evaluateArchive(emptySet(), setOf(other))
        )
    }
}
