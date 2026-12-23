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
}
