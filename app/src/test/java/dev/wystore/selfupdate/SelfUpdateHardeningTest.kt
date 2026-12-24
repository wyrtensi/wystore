package dev.wystore.selfupdate

import dev.wystore.data.ArchiveIdentity
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.SigningContinuity
import dev.wystore.data.SigningVerifier
import dev.wystore.data.VerificationError
import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.updates.CheckedUpdateRow
import dev.wystore.updates.QueueOrigin
import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfUpdateHardeningTest {

    private val officialKey = "1".repeat(64)
    private val rogueKey = "2".repeat(64)
    private val rotatedKey = "3".repeat(64)

    private fun installedSelf(
        versionCode: Long = 100L,
        digests: Set<String> = setOf(officialKey)
    ) = InstalledApp(
        packageName = "app.wystore",
        label = SelfUpdateChecker.APP_LABEL,
        versionName = "1.0.0",
        versionCode = versionCode,
        lastUpdateTime = 1_000L,
        source = InstallSource.OTHER,
        signingDigests = digests
    )

    private fun selfArchive(
        versionCode: Long = 101L,
        digests: Set<String> = setOf(officialKey),
        lineage: Set<String> = emptySet()
    ) = ArchiveIdentity(
        packageName = "app.wystore",
        versionName = "1.0.1",
        versionCode = versionCode,
        splitName = null,
        signingDigests = digests,
        signingLineage = lineage
    )

    @Test
    fun selfUpdateRejectsMismatchedSignatureRegardlessOfAllowReinstall() {
        assertFalse(
            SigningContinuity.allows(
                installedDigests = setOf(officialKey),
                archiveDigests = setOf(rogueKey),
                archiveLineage = emptySet()
            )
        )

        listOf(false, true).forEach { allowReinstall ->
            val updateResult = SigningVerifier.verifyIdentities(
                identities = listOf(selfArchive(versionCode = 101L, digests = setOf(rogueKey))),
                installed = installedSelf(versionCode = 100L, digests = setOf(officialKey)),
                expectedPackageName = "app.wystore",
                allowReinstall = allowReinstall
            )
            assertFalse("allowReinstall=$allowReinstall must reject rogue self-update", updateResult.isValid)
            assertEquals(VerificationError.SIGNATURE_MISMATCH, updateResult.error)
        }

        val sameVersionReinstall = SigningVerifier.verifyIdentities(
            identities = listOf(selfArchive(versionCode = 100L, digests = setOf(rogueKey))),
            installed = installedSelf(versionCode = 100L, digests = setOf(officialKey)),
            expectedPackageName = "app.wystore",
            allowReinstall = true
        )
        assertFalse(sameVersionReinstall.isValid)
        assertEquals(VerificationError.SIGNATURE_MISMATCH, sameVersionReinstall.error)
    }

    @Test
    fun selfUpdateAcceptsMatchingSignatureAndValidRotationLineage() {
        val matching = SigningVerifier.verifyIdentities(
            identities = listOf(selfArchive(versionCode = 101L, digests = setOf(officialKey))),
            installed = installedSelf(versionCode = 100L, digests = setOf(officialKey)),
            expectedPackageName = "app.wystore",
            allowReinstall = false
        )
        assertTrue(matching.isValid)
        assertNull(matching.error)

        val rotated = SigningVerifier.verifyIdentities(
            identities = listOf(
                selfArchive(
                    versionCode = 101L,
                    digests = setOf(rotatedKey),
                    lineage = setOf(officialKey, rotatedKey)
                )
            ),
            installed = installedSelf(versionCode = 100L, digests = setOf(officialKey)),
            expectedPackageName = "app.wystore",
            allowReinstall = true
        )
        assertTrue(rotated.isValid)
        assertNull(rotated.error)
    }

    @Test
    fun manualAndBackgroundSelfUpdatePrioritiesMatchQueueOriginSemantics() {
        val manualPriority = SelfUpdateChecker.enqueuePriority(userRequested = true)
        val backgroundPriority = SelfUpdateChecker.enqueuePriority(userRequested = false)

        assertEquals(QueueOrigin.IMMEDIATE_USER_PRIORITY, manualPriority)
        assertEquals(0, backgroundPriority)
        assertTrue(QueueOrigin.isImmediateUserRequest(manualPriority))
        assertTrue(QueueOrigin.isUserRequested(manualPriority))
        assertFalse(QueueOrigin.isUserRequested(backgroundPriority))
    }

    @Test
    fun manualSelfUpdateElevatesExistingBackgroundRowWithoutLaterDemotion() {
        val backgroundRow = UpdateQueueEntity(
            id = "self-bg",
            packageName = "app.wystore",
            label = SelfUpdateChecker.APP_LABEL,
            versionName = "1.2.0",
            versionCode = 555L,
            source = "GITHUB",
            state = QueueState.AVAILABLE.name,
            priority = SelfUpdateChecker.enqueuePriority(userRequested = false),
            githubRepositoryOwner = SelfUpdateChecker.REPOSITORY.owner,
            githubRepositoryName = SelfUpdateChecker.REPOSITORY.name,
            githubReleaseId = 555L,
            createdAt = 10L,
            updatedAt = 10L
        )

        val elevated = CheckedUpdateRow.merge(
            existing = backgroundRow,
            newId = "unused",
            packageName = "app.wystore",
            label = SelfUpdateChecker.APP_LABEL,
            versionName = "1.2.0",
            versionCode = 555L,
            source = "GITHUB",
            priority = SelfUpdateChecker.enqueuePriority(userRequested = true),
            githubRepositoryOwner = SelfUpdateChecker.REPOSITORY.owner,
            githubRepositoryName = SelfUpdateChecker.REPOSITORY.name,
            githubReleaseId = 555L,
            now = 20L
        )
        assertEquals("self-bg", elevated.id)
        assertEquals(QueueOrigin.IMMEDIATE_USER_PRIORITY, elevated.priority)

        val afterLaterBackgroundCheck = CheckedUpdateRow.merge(
            existing = elevated,
            newId = "unused-2",
            packageName = "app.wystore",
            label = SelfUpdateChecker.APP_LABEL,
            versionName = "1.2.0",
            versionCode = 555L,
            source = "GITHUB",
            priority = SelfUpdateChecker.enqueuePriority(userRequested = false),
            githubRepositoryOwner = SelfUpdateChecker.REPOSITORY.owner,
            githubRepositoryName = SelfUpdateChecker.REPOSITORY.name,
            githubReleaseId = 555L,
            now = 30L
        )
        assertEquals(QueueOrigin.IMMEDIATE_USER_PRIORITY, afterLaterBackgroundCheck.priority)
    }
}
