package dev.wystore.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingNavigationBarLayoutTest {

    @Test
    fun leftCapsuleHasFourPrimaryTabsAndExcludesSettings() {
        assertEquals(
            listOf(
                WyStoreDestination.Home,
                WyStoreDestination.Search,
                WyStoreDestination.Updates,
                WyStoreDestination.Library
            ),
            FloatingNavigationBarLayout.leftDestinations
        )
        assertFalse(WyStoreDestination.Settings in FloatingNavigationBarLayout.leftDestinations)
        assertNull(FloatingNavigationBarLayout.selectedLeftTabIndex(WyStoreDestination.Settings))
    }

    @Test
    fun activeTabExpandsAndSlotsFillInnerCapsuleWithoutOverlap() {
        FloatingNavigationBarLayout.leftDestinations.forEachIndexed { expectedIndex, destination ->
            val spec = FloatingNavigationBarLayout.resolve(393f, destination)
            assertEquals(expectedIndex, spec.selectedTabIndex)
            assertFalse(spec.settingsSelected)
            assertEquals(4, spec.tabWidthsDp.size)
            assertEquals(4, spec.tabOffsetsDp.size)

            val activeWidth = spec.tabWidthsDp[expectedIndex]
            spec.tabWidthsDp.forEachIndexed { idx, width ->
                if (idx != expectedIndex) {
                    assertTrue(
                        "Active tab ($activeWidth) must be wider than inactive tab $idx ($width)",
                        activeWidth > width
                    )
                }
            }
            assertEquals(spec.pillInnerWidthDp, spec.tabWidthsDp.sum(), 0.05f)
            for (i in 0 until spec.tabOffsetsDp.lastIndex) {
                assertEquals(
                    spec.tabOffsetsDp[i] + spec.tabWidthsDp[i],
                    spec.tabOffsetsDp[i + 1],
                    0.05f
                )
            }
        }
    }

    @Test
    fun settingsSelectionHighlightsCircleAndEqualizesLeftTabs() {
        val spec = FloatingNavigationBarLayout.resolve(393f, WyStoreDestination.Settings)
        assertNull(spec.selectedTabIndex)
        assertTrue(spec.settingsSelected)
        val firstWidth = spec.tabWidthsDp.first()
        spec.tabWidthsDp.forEach { width ->
            assertEquals(firstWidth, width, 0.05f)
        }
        assertEquals(spec.pillInnerWidthDp, spec.tabWidthsDp.sum(), 0.05f)
    }

    @Test
    fun fitsCompactPhonesCleanlyWithGenerousActiveLabelRoom() {
        val compact = FloatingNavigationBarLayout.resolve(393f, WyStoreDestination.Updates)
        val totalUsed = 2f * compact.barHorizontalPaddingDp +
            compact.pillOuterWidthDp +
            compact.pillSettingsGapDp +
            compact.settingsButtonSizeDp
        assertEquals(393f, totalUsed, 0.05f)
        assertEquals(compact.barHeightDp, compact.settingsButtonSizeDp, 0.01f)
        // Inactive tabs keep full 48dp touch width on 393dp phones.
        assertTrue("Inactive width=${compact.tabWidthsDp[0]}", compact.tabWidthsDp[0] >= 48f)
        // Active pill leaves >100dp for Russian "Обновления"/"Приложения" at 1.15 font scale.
        assertTrue("Active label budget=${compact.activeLabelMaxWidthDp}", compact.activeLabelMaxWidthDp >= 100f)

        val small = FloatingNavigationBarLayout.resolve(360f, WyStoreDestination.Library)
        val smallUsed = 2f * small.barHorizontalPaddingDp +
            small.pillOuterWidthDp +
            small.pillSettingsGapDp +
            small.settingsButtonSizeDp
        assertEquals(360f, smallUsed, 0.05f)
        assertTrue("Small inactive width=${small.tabWidthsDp[0]}", small.tabWidthsDp[0] >= 44f)
        assertTrue("Small active label budget=${small.activeLabelMaxWidthDp}", small.activeLabelMaxWidthDp >= 80f)
    }

    @Test
    fun tabletWidthCapsBarInsteadOfOverStretching() {
        val tablet = FloatingNavigationBarLayout.resolve(840f, WyStoreDestination.Home)
        assertEquals(FloatingNavigationBarLayout.MAX_BAR_WIDTH_DP, tablet.barWidthDp, 0.01f)
        assertTrue(tablet.pillOuterWidthDp < 500f)
    }
}
