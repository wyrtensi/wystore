package dev.wystore.updates

import android.content.Intent
import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageChangedReceiverTest {

    @Test
    fun packageAddedRoutesToInstalledForFreshAndReplacementInstalls() {
        assertEquals(
            PackageChangeDecision.Installed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_ADDED,
                packageName = "com.example.app",
                replacing = false
            )
        )
        assertEquals(
            PackageChangeDecision.Installed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_ADDED,
                packageName = "com.example.app",
                replacing = true
            )
        )
    }

    @Test
    fun packageReplacedRoutesToInstalled() {
        assertEquals(
            PackageChangeDecision.Installed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_REPLACED,
                packageName = "com.example.app",
                replacing = false
            )
        )
        assertEquals(
            PackageChangeDecision.Installed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_REPLACED,
                packageName = "com.example.app",
                replacing = true
            )
        )
    }

    @Test
    fun packageRemovedWithoutReplacingRoutesToRemoved() {
        assertEquals(
            PackageChangeDecision.Removed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_REMOVED,
                packageName = "com.example.app",
                replacing = false
            )
        )
    }

    @Test
    fun packageRemovedDuringReplacementIsIgnored() {
        assertEquals(
            PackageChangeDecision.Ignore,
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_REMOVED,
                packageName = "com.example.app",
                replacing = true
            )
        )
    }

    @Test
    fun packageFullyRemovedRoutesToRemoved() {
        assertEquals(
            PackageChangeDecision.Removed("com.example.app"),
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_FULLY_REMOVED,
                packageName = "com.example.app",
                replacing = false
            )
        )
    }

    @Test
    fun missingPackageOrUnknownActionIsIgnored() {
        assertEquals(
            PackageChangeDecision.Ignore,
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_ADDED,
                packageName = null,
                replacing = false
            )
        )
        assertEquals(
            PackageChangeDecision.Ignore,
            PackageChangedReceiver.classify(
                action = Intent.ACTION_PACKAGE_ADDED,
                packageName = "   ",
                replacing = false
            )
        )
        assertEquals(
            PackageChangeDecision.Ignore,
            PackageChangedReceiver.classify(
                action = Intent.ACTION_LOCALE_CHANGED,
                packageName = "com.example.app",
                replacing = false
            )
        )
        assertEquals(
            PackageChangeDecision.Ignore,
            PackageChangedReceiver.classify(
                action = null,
                packageName = "com.example.app",
                replacing = false
            )
        )
    }

    @Test
    fun registrationCandidateMatchesOnlyInFlightVerifiedInstalls() {
        assertTrue(
            PackageChangedReceiver.isRegistrationCandidate(
                state = QueueState.INSTALLING.name,
                signingDigests = "abc123",
                rowVersionCode = 10,
                installedVersionCode = 10
            )
        )
        assertTrue(
            PackageChangedReceiver.isRegistrationCandidate(
                state = QueueState.AWAITING_USER_CONFIRMATION.name,
                signingDigests = "abc123",
                rowVersionCode = 10,
                installedVersionCode = 12
            )
        )

        // Non-installing rows must not hijack adoption when another store installs the package.
        listOf(
            QueueState.READY_TO_INSTALL.name,
            QueueState.AVAILABLE.name,
            QueueState.DOWNLOADING.name,
            QueueState.VERIFYING.name,
            QueueState.FAILED.name,
            QueueState.CANCELED.name,
            QueueState.INSTALLED.name
        ).forEach { state ->
            assertFalse(
                "state=$state must not be treated as an active install registration candidate",
                PackageChangedReceiver.isRegistrationCandidate(
                    state = state,
                    signingDigests = "abc123",
                    rowVersionCode = 10,
                    installedVersionCode = 10
                )
            )
        }

        // Unverified digests or newer pending versions must not register either.
        assertFalse(
            PackageChangedReceiver.isRegistrationCandidate(
                state = QueueState.INSTALLING.name,
                signingDigests = "   ",
                rowVersionCode = 10,
                installedVersionCode = 10
            )
        )
        assertFalse(
            PackageChangedReceiver.isRegistrationCandidate(
                state = QueueState.INSTALLING.name,
                signingDigests = "abc123",
                rowVersionCode = 0,
                installedVersionCode = 10
            )
        )
        assertFalse(
            PackageChangedReceiver.isRegistrationCandidate(
                state = QueueState.INSTALLING.name,
                signingDigests = "abc123",
                rowVersionCode = 11,
                installedVersionCode = 10
            )
        )
    }
}
