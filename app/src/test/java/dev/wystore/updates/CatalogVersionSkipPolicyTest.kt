package dev.wystore.updates

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogVersionSkipPolicyTest {

    @Test
    fun skipsWhenBothCatalogAndInstalledVersionsMatchRecordedDowngrade() {
        assertTrue(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = 500L,
                recordedInstalledVersionCode = 450L,
                catalogVersionCode = 500L,
                installedVersionCode = 450L
            )
        )
    }

    @Test
    fun doesNotSkipWhenNothingWasRecorded() {
        assertFalse(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = null,
                recordedInstalledVersionCode = null,
                catalogVersionCode = 500L,
                installedVersionCode = 450L
            )
        )
        assertFalse(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = 500L,
                recordedInstalledVersionCode = null,
                catalogVersionCode = 500L,
                installedVersionCode = 450L
            )
        )
    }

    @Test
    fun stopsSkippingWhenCatalogPublishesANewerVersion() {
        assertFalse(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = 500L,
                recordedInstalledVersionCode = 450L,
                catalogVersionCode = 501L,
                installedVersionCode = 450L
            )
        )
    }

    @Test
    fun stopsSkippingWhenInstalledVersionChanges() {
        assertFalse(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = 500L,
                recordedInstalledVersionCode = 450L,
                catalogVersionCode = 500L,
                installedVersionCode = 440L
            )
        )
    }

    @Test
    fun neverSkipsNonPositiveCatalogVersionCode() {
        assertFalse(
            CatalogVersionSkipPolicy.shouldSkip(
                recordedCatalogVersionCode = 0L,
                recordedInstalledVersionCode = 450L,
                catalogVersionCode = 0L,
                installedVersionCode = 450L
            )
        )
    }
}
