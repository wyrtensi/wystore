package dev.wystore.ui.onboarding

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.updates.model.QueueErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPolicyTest {

    private fun app(
        pkg: String,
        label: String = pkg,
        source: InstallSource = InstallSource.OTHER,
        installerPackageName: String? = null
    ) = InstalledApp(
        packageName = pkg,
        label = label,
        versionName = "1.0",
        versionCode = 1L,
        lastUpdateTime = 0L,
        source = source,
        signingDigests = emptySet(),
        installerPackageName = installerPackageName
    )

    @Test
    fun stepNavigationCoversAllFourStepsCleanly() {
        assertEquals(4, OnboardingPolicy.totalSteps())
        assertEquals(1, OnboardingPolicy.stepNumber(OnboardingStep.SOURCES))
        assertEquals(4, OnboardingPolicy.stepNumber(OnboardingStep.STARTER_APPS))
        assertNull(OnboardingPolicy.previous(OnboardingStep.SOURCES))
        assertEquals(OnboardingStep.INSTALL_METHOD_AND_PERMISSIONS, OnboardingPolicy.next(OnboardingStep.SOURCES))
        assertEquals(OnboardingStep.SMART_ADOPTION, OnboardingPolicy.next(OnboardingStep.INSTALL_METHOD_AND_PERMISSIONS))
        assertEquals(OnboardingStep.STARTER_APPS, OnboardingPolicy.next(OnboardingStep.SMART_ADOPTION))
        assertNull(OnboardingPolicy.next(OnboardingStep.STARTER_APPS))
        assertEquals(OnboardingStep.SMART_ADOPTION, OnboardingPolicy.previous(OnboardingStep.STARTER_APPS))
        assertEquals(0.75f, OnboardingPolicy.progress(OnboardingStep.SMART_ADOPTION), 0.001f)
        assertEquals(1.0f, OnboardingPolicy.progress(OnboardingStep.STARTER_APPS), 0.001f)
    }

    @Test
    fun categorizesRuStoreFirstAndKeepsOtherCatalogAppsUnselectedByDefault() {
        val installed = listOf(
            app("app.wystore", "Wy Store"),
            app("ru.vk.store", "RuStore", InstallSource.OTHER, installerPackageName = "ru.vk.store"),
            app("com.example.managed", "Already Managed", InstallSource.OTHER, installerPackageName = "ru.vk.store"),
            app("ru.sberbankmobile", "Sber", InstallSource.OTHER, installerPackageName = "ru.vk.store"),
            app("moe.shizuku.privileged.api", "Shizuku", InstallSource.OTHER, installerPackageName = "com.android.packageinstaller"),
            app("com.facebook.katana", "Facebook", InstallSource.OTHER, installerPackageName = null),
            app("com.example.play", "Play App", InstallSource.GOOGLE_PLAY, installerPackageName = "com.android.vending"),
            app("com.example.conflict", "Conflict App", InstallSource.OTHER, installerPackageName = "ru.vk.store"),
            app("com.example.unknown", "Unknown App", InstallSource.OTHER)
        )

        val buckets = OnboardingPolicy.categorizeInstalledApps(
            installed = installed,
            managedPackages = setOf("com.example.managed"),
            knownSourcePackages = setOf(
                "ru.vk.store",
                "ru.sberbankmobile",
                "moe.shizuku.privileged.api",
                "com.facebook.katana",
                "com.example.play",
                "com.example.conflict"
            ),
            signatureConflictPackages = setOf("com.example.conflict"),
            selfPackageName = "app.wystore"
        )

        assertTrue(buckets.rustoreAppInstalled)
        assertEquals(listOf("ru.sberbankmobile"), buckets.rustoreInstalled.map { it.packageName })
        assertEquals(
            listOf("com.facebook.katana", "moe.shizuku.privileged.api"),
            buckets.otherCatalogMatches.map { it.packageName }
        )
        assertEquals(listOf("com.example.play"), buckets.googlePlayConflicts.map { it.packageName })
        assertEquals(listOf("com.example.conflict"), buckets.signatureConflicts.map { it.packageName })
        assertEquals(listOf("com.example.unknown"), buckets.noSourceApps.map { it.packageName })
        assertEquals(4, buckets.totalActionable)

        // Only RuStore-installed apps are pre-selected; other catalogue matches, Play, and conflicts are not.
        assertEquals(setOf("ru.sberbankmobile"), OnboardingPolicy.defaultSelectedPackages(buckets))
        assertEquals(
            mapOf("com.example.conflict" to SignatureConflictChoice.SKIP),
            OnboardingPolicy.defaultSignatureChoices(buckets)
        )
    }

    @Test
    fun rustoreAppInstalledIsFalseWhenRuStoreClientIsAbsent() {
        val installed = listOf(
            app("app.wystore", "Wy Store"),
            app("moe.shizuku.privileged.api", "Shizuku", InstallSource.OTHER)
        )

        val buckets = OnboardingPolicy.categorizeInstalledApps(
            installed = installed,
            managedPackages = emptySet(),
            knownSourcePackages = setOf("moe.shizuku.privileged.api"),
            selfPackageName = "app.wystore"
        )

        assertFalse(buckets.rustoreAppInstalled)
        assertTrue(buckets.rustoreInstalled.isEmpty())
        assertEquals(listOf("moe.shizuku.privileged.api"), buckets.otherCatalogMatches.map { it.packageName })
        assertTrue(OnboardingPolicy.defaultSelectedPackages(buckets).isEmpty())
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
}
