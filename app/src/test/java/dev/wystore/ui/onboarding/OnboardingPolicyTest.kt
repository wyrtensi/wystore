package dev.wystore.ui.onboarding

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.updates.model.QueueErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnboardingPolicyTest {

    private fun app(pkg: String, label: String = pkg, source: InstallSource = InstallSource.OTHER) =
        InstalledApp(pkg, label, "1.0", 1L, 0L, source, emptySet())

    @Test
    fun stepNavigationCoversAllFourStepsCleanly() {
        assertEquals(4, OnboardingPolicy.totalSteps())
        assertEquals(1, OnboardingPolicy.stepNumber(OnboardingStep.SOURCES))
        assertNull(OnboardingPolicy.previous(OnboardingStep.SOURCES))
        assertEquals(OnboardingStep.INSTALL_METHOD_AND_PERMISSIONS, OnboardingPolicy.next(OnboardingStep.SOURCES))
        assertEquals(OnboardingStep.SMART_ADOPTION, OnboardingPolicy.next(OnboardingStep.INSTALL_METHOD_AND_PERMISSIONS))
        assertEquals(OnboardingStep.QUICK_START, OnboardingPolicy.next(OnboardingStep.SMART_ADOPTION))
        assertNull(OnboardingPolicy.next(OnboardingStep.QUICK_START))
        assertEquals(1.0f, OnboardingPolicy.progress(OnboardingStep.QUICK_START), 0.001f)
    }

    @Test
    fun categorizesCleanGooglePlaySignatureConflictsAndNoSourceSeparately() {
        val installed = listOf(
            app("app.wystore", "Wy Store"),
            app("com.example.managed", "Already Managed"),
            app("com.example.clean", "Clean App", InstallSource.OTHER),
            app("com.example.play", "Play App", InstallSource.GOOGLE_PLAY),
            app("com.example.conflict", "Conflict App", InstallSource.OTHER),
            app("com.example.unknown", "Unknown App", InstallSource.OTHER)
        )

        val buckets = OnboardingPolicy.categorizeInstalledApps(
            installed = installed,
            managedPackages = setOf("com.example.managed"),
            knownSourcePackages = setOf("com.example.clean", "com.example.play", "com.example.conflict"),
            signatureConflictPackages = setOf("com.example.conflict"),
            selfPackageName = "app.wystore"
        )

        assertEquals(listOf("com.example.clean"), buckets.cleanMatches.map { it.packageName })
        assertEquals(listOf("com.example.play"), buckets.googlePlayConflicts.map { it.packageName })
        assertEquals(listOf("com.example.conflict"), buckets.signatureConflicts.map { it.packageName })
        assertEquals(listOf("com.example.unknown"), buckets.noSourceApps.map { it.packageName })

        // Only safe matches are pre-selected by default; Google Play & conflicts are opt-in.
        assertEquals(setOf("com.example.clean"), OnboardingPolicy.defaultSelectedPackages(buckets))
        assertEquals(
            mapOf("com.example.conflict" to SignatureConflictChoice.SKIP),
            OnboardingPolicy.defaultSignatureChoices(buckets)
        )
    }

    @Test
    fun resolvesOnlyRealInstallSignatureConflictsFromQueue() {
        val queue = listOf(
            InstallQueueItem(
                id = "1",
                packageName = "com.example.realconflict",
                label = "Conflict",
                status = InstallQueueStatus.FAILED,
                errorCode = QueueErrorCode.INSTALL_CONFLICT
            ),
            InstallQueueItem(
                id = "2",
                packageName = "com.example.networkerr",
                label = "Network",
                status = InstallQueueStatus.FAILED,
                errorCode = QueueErrorCode.NETWORK
            ),
            InstallQueueItem(
                id = "3",
                packageName = "com.example.completed",
                label = "Done",
                status = InstallQueueStatus.COMPLETE,
                errorCode = QueueErrorCode.INSTALL_CONFLICT
            )
        )

        assertEquals(
            setOf("com.example.realconflict"),
            OnboardingPolicy.resolveSignatureConflictPackages(queue)
        )
    }

    @Test
    fun filtersStarterPicksByEnabledSources() {
        val picks = listOf(
            OnboardingStarterApp("ru.app", "RuApp", "", ManagedSource.RUSTORE),
            OnboardingStarterApp("wy.app", "WyApp", "", ManagedSource.WY_STORE),
            OnboardingStarterApp("gh.app", "GhApp", "", ManagedSource.GITHUB),
            OnboardingStarterApp("fd.app", "FdApp", "", ManagedSource.FDROID)
        )

        val filtered = OnboardingPolicy.filterStarterPicks(
            picks = picks,
            rustoreEnabled = true,
            libraryEnabled = false,
            githubEnabled = true,
            fdroidEnabled = false
        )

        assertEquals(listOf("ru.app", "gh.app"), filtered.map { it.packageName })
    }
}
