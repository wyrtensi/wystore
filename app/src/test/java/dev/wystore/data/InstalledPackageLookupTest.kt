package dev.wystore.data

import android.content.Intent
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledPackageLookupTest {

    @Test
    fun anInstalledAppIsOnTheDeviceFrozenOrNot() {
        // A frozen (hidden) app keeps FLAG_INSTALLED; only the lookup has to ask for it.
        assertTrue(InstalledPackageLookup.isOnDevice(ApplicationInfo.FLAG_INSTALLED))
        assertTrue(InstalledPackageLookup.isOnDevice(ApplicationInfo.FLAG_INSTALLED or ApplicationInfo.FLAG_HAS_CODE))
    }

    @Test
    fun anAppRemovedWithItsDataKeptIsNot() {
        // The same flag that reveals frozen apps returns these too; offering an update for one
        // would reinstall something the user removed.
        assertFalse(InstalledPackageLookup.isOnDevice(ApplicationInfo.FLAG_HAS_CODE))
        assertFalse(InstalledPackageLookup.isOnDevice(null))
    }

    @Test
    fun frozenIsInstalledButHiddenFromAPlainLookup() {
        assertTrue(InstalledPackageLookup.isFrozen(visibleWithoutFlag = false, onDevice = true))
        assertFalse(InstalledPackageLookup.isFrozen(visibleWithoutFlag = true, onDevice = true))
        assertFalse(InstalledPackageLookup.isFrozen(visibleWithoutFlag = false, onDevice = false))
    }

    @Test
    fun transientReplacementRemovalIsIgnored() {
        assertTrue(InstalledPackageLookup.isTransientReplacementRemoval(Intent.ACTION_PACKAGE_REMOVED, isReplacing = true))
        assertFalse(InstalledPackageLookup.isTransientReplacementRemoval(Intent.ACTION_PACKAGE_REMOVED, isReplacing = false))
        assertFalse(InstalledPackageLookup.isTransientReplacementRemoval(Intent.ACTION_PACKAGE_REPLACED, isReplacing = true))
    }

    @Test
    fun reconcileSnapshotPreservesPreviousOnFailedOrBogusEmptyRead() {
        val previous = listOf("app.one", "app.two")

        assertEquals(
            previous,
            InstalledPackageLookup.reconcileSnapshot(previous, fresh = null, packageNameOf = { it })
        )
        assertEquals(
            previous,
            InstalledPackageLookup.reconcileSnapshot(
                previous = previous,
                fresh = emptyList(),
                packageNameOf = { it },
                probeStillInstalled = { it == "app.one" }
            )
        )
        assertEquals(
            emptyList<String>(),
            InstalledPackageLookup.reconcileSnapshot(
                previous = previous,
                fresh = emptyList(),
                packageNameOf = { it },
                probeStillInstalled = { false }
            )
        )
    }

    @Test
    fun reconcileSnapshotPreservesReplacingPackageDuringInstallTransition() {
        val previous = listOf("app.one", "app.two")
        val fresh = listOf("app.one")

        assertEquals(
            listOf("app.one", "app.two"),
            InstalledPackageLookup.reconcileSnapshot(
                previous = previous,
                fresh = fresh,
                packageNameOf = { it },
                replacingPackage = "app.two"
            )
        )
    }

    private data class FakePkg(val name: String, val flags: Int)

    @Test
    fun queryInstalledPackagesWithFallbackRecoversFromSamsungBinderBadParcelableViaApplications() {
        val seeFrozen = InstalledPackageLookup.SEE_FROZEN
        val fullFlags = SigningFlags.forSdk(37) or seeFrozen
        val installedUserFlags = ApplicationInfo.FLAG_INSTALLED
        val installedSystemFlags = ApplicationInfo.FLAG_INSTALLED or ApplicationInfo.FLAG_SYSTEM
        val singleQueries = mutableListOf<String>()

        val result = InstalledPackageLookup.queryInstalledPackagesWithFallback(
            flags = fullFlags,
            nonSystemOnly = true,
            fallbackPackageNames = setOf("ru.ozon.app.android"),
            queryBulkPackages = {
                throw android.os.BadParcelableException("Failure retrieving array; only received 353 of 658")
            },
            queryBulkApplications = { queryFlags ->
                if (queryFlags == seeFrozen) {
                    listOf(
                        FakePkg("com.android.systemui", installedSystemFlags),
                        FakePkg("ru.ozon.app.android", installedUserFlags),
                        FakePkg("ru.oneme.app", installedUserFlags)
                    )
                } else {
                    emptyList()
                }
            },
            queryLauncherPackages = { emptyList() },
            packageNameOfPackage = { it.name },
            appFlagsOfPackage = { it.flags },
            packageNameOfApp = { it.name },
            appFlagsOfApp = { it.flags },
            querySinglePackage = { pkg, _ ->
                singleQueries += pkg
                FakePkg(pkg, installedUserFlags)
            }
        )

        // System packages are filtered out before per-package IPC; user apps are all recovered.
        assertEquals(listOf("ru.ozon.app.android", "ru.oneme.app"), singleQueries)
        assertEquals(listOf("ru.ozon.app.android", "ru.oneme.app"), result.map { it.name })
    }

    @Test
    fun queryInstalledPackagesWithFallbackDropsSeeFrozenAndMergesKnownFrozenManagedApps() {
        val seeFrozen = InstalledPackageLookup.SEE_FROZEN
        val fullFlags = SigningFlags.forSdk(37) or seeFrozen
        val installedUserFlags = ApplicationInfo.FLAG_INSTALLED

        val result = InstalledPackageLookup.queryInstalledPackagesWithFallback(
            flags = fullFlags,
            nonSystemOnly = true,
            fallbackPackageNames = setOf("ru.frozen.managed"),
            queryBulkPackages = {
                throw android.os.BadParcelableException("Failure retrieving array; only received 400 of 658")
            },
            queryBulkApplications = { queryFlags ->
                if (queryFlags != 0) {
                    throw android.os.BadParcelableException("Failure retrieving array; only received 400 of 658")
                }
                listOf(FakePkg("ru.ozon.app.android", installedUserFlags))
            },
            queryLauncherPackages = { emptyList() },
            packageNameOfPackage = { it.name },
            appFlagsOfPackage = { it.flags },
            packageNameOfApp = { it.name },
            appFlagsOfApp = { it.flags },
            querySinglePackage = { pkg, _ -> FakePkg(pkg, installedUserFlags) }
        )

        assertEquals(listOf("ru.ozon.app.android", "ru.frozen.managed"), result.map { it.name })
    }

    @Test
    fun queryInstalledPackagesWithFallbackUsesLauncherAndKnownPackagesWhenAllBulkQueriesFail() {
        val fullFlags = SigningFlags.forSdk(37) or InstalledPackageLookup.SEE_FROZEN
        val installedUserFlags = ApplicationInfo.FLAG_INSTALLED

        val result = InstalledPackageLookup.queryInstalledPackagesWithFallback<FakePkg, FakePkg>(
            flags = fullFlags,
            nonSystemOnly = true,
            fallbackPackageNames = setOf("ru.ozon.app.android"),
            queryBulkPackages = { throw RuntimeException("TransactionTooLargeException") },
            queryBulkApplications = { throw RuntimeException("TransactionTooLargeException") },
            queryLauncherPackages = { listOf("ru.oneme.app", "ru.ozon.app.android") },
            packageNameOfPackage = { it.name },
            appFlagsOfPackage = { it.flags },
            packageNameOfApp = { it.name },
            appFlagsOfApp = { it.flags },
            querySinglePackage = { pkg, _ -> FakePkg(pkg, installedUserFlags) }
        )

        assertEquals(listOf("ru.oneme.app", "ru.ozon.app.android"), result.map { it.name })
    }

    @Test
    fun queryInstalledPackagesWithFallbackRethrowsOriginalErrorWhenAllSourcesFailAndNoFallbacks() {
        val original = IllegalStateException("Binder transaction failed")
        val thrown = runCatching {
            InstalledPackageLookup.queryInstalledPackagesWithFallback<FakePkg, FakePkg>(
                flags = SigningFlags.forSdk(37) or InstalledPackageLookup.SEE_FROZEN,
                nonSystemOnly = true,
                fallbackPackageNames = emptySet(),
                queryBulkPackages = { throw original },
                queryBulkApplications = { throw RuntimeException("apps failed") },
                queryLauncherPackages = { throw RuntimeException("launcher failed") },
                packageNameOfPackage = { it.name },
                appFlagsOfPackage = { it.flags },
                packageNameOfApp = { it.name },
                appFlagsOfApp = { it.flags },
                querySinglePackage = { _, _ -> null }
            )
        }.exceptionOrNull()

        assertEquals(original, thrown)
    }
}
