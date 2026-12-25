package dev.wystore.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiScalePolicyTest {

    @Test
    fun `normalizeUiScalePercent derives from legacy UiScale when raw is null`() {
        assertEquals(90, UiScalePolicy.normalizeUiScalePercent(null, UiScale.SMALL))
        assertEquals(100, UiScalePolicy.normalizeUiScalePercent(null, UiScale.MEDIUM))
        assertEquals(110, UiScalePolicy.normalizeUiScalePercent(null, UiScale.LARGE))
    }

    @Test
    fun `normalizeUiScalePercent clamps and snaps to five percent steps`() {
        assertEquals(85, UiScalePolicy.normalizeUiScalePercent(50, UiScale.MEDIUM))
        assertEquals(85, UiScalePolicy.normalizeUiScalePercent(85, UiScale.MEDIUM))
        assertEquals(85, UiScalePolicy.normalizeUiScalePercent(87, UiScale.MEDIUM))
        assertEquals(90, UiScalePolicy.normalizeUiScalePercent(88, UiScale.MEDIUM))
        assertEquals(105, UiScalePolicy.normalizeUiScalePercent(103, UiScale.MEDIUM))
        assertEquals(120, UiScalePolicy.normalizeUiScalePercent(120, UiScale.MEDIUM))
        assertEquals(120, UiScalePolicy.normalizeUiScalePercent(150, UiScale.MEDIUM))
    }

    @Test
    fun `normalizeTextScalePercent clamps and snaps to five percent steps`() {
        assertEquals(85, UiScalePolicy.normalizeTextScalePercent(0))
        assertEquals(85, UiScalePolicy.normalizeTextScalePercent(85))
        assertEquals(95, UiScalePolicy.normalizeTextScalePercent(93))
        assertEquals(100, UiScalePolicy.normalizeTextScalePercent(100))
        assertEquals(125, UiScalePolicy.normalizeTextScalePercent(125))
        assertEquals(125, UiScalePolicy.normalizeTextScalePercent(200))
    }

    @Test
    fun `nearestLegacyScale maps percentages symmetrically to UiScale`() {
        assertEquals(UiScale.SMALL, UiScalePolicy.nearestLegacyScale(85))
        assertEquals(UiScale.SMALL, UiScalePolicy.nearestLegacyScale(90))
        assertEquals(UiScale.MEDIUM, UiScalePolicy.nearestLegacyScale(95))
        assertEquals(UiScale.MEDIUM, UiScalePolicy.nearestLegacyScale(100))
        assertEquals(UiScale.MEDIUM, UiScalePolicy.nearestLegacyScale(105))
        assertEquals(UiScale.LARGE, UiScalePolicy.nearestLegacyScale(110))
        assertEquals(UiScale.LARGE, UiScalePolicy.nearestLegacyScale(115))
        assertEquals(UiScale.LARGE, UiScalePolicy.nearestLegacyScale(120))
    }

    @Test
    fun `factors and default detection reflect normalized percentages`() {
        assertEquals(0.85f, UiScalePolicy.uiScaleFactor(85), 0.0001f)
        assertEquals(1.20f, UiScalePolicy.uiScaleFactor(150), 0.0001f)
        assertEquals(0.95f, UiScalePolicy.textScaleFactor(95), 0.0001f)
        assertEquals(1.25f, UiScalePolicy.textScaleFactor(140), 0.0001f)

        assertTrue(UiScalePolicy.isDefault(100, 100, LayoutDensity.AUTO))
        assertFalse(UiScalePolicy.isDefault(95, 100, LayoutDensity.AUTO))
        assertFalse(UiScalePolicy.isDefault(100, 105, LayoutDensity.AUTO))
        assertFalse(UiScalePolicy.isDefault(100, 100, LayoutDensity.COMPACT))
    }

    @Test
    fun `matchingPreset identifies presets and returns null for custom combinations`() {
        assertEquals(
            ScalingPreset.COMPACT,
            UiScalePolicy.matchingPreset(90, 95, LayoutDensity.COMPACT)
        )
        assertEquals(
            ScalingPreset.STANDARD,
            UiScalePolicy.matchingPreset(100, 100, LayoutDensity.AUTO)
        )
        assertEquals(
            ScalingPreset.COMFORTABLE,
            UiScalePolicy.matchingPreset(110, 110, LayoutDensity.STANDARD)
        )
        assertNull(UiScalePolicy.matchingPreset(105, 100, LayoutDensity.AUTO))
        assertNull(UiScalePolicy.matchingPreset(90, 100, LayoutDensity.COMPACT))
        assertNull(UiScalePolicy.matchingPreset(110, 110, LayoutDensity.AUTO))
    }

    @Test
    fun `ignoreDensity matches presets and default by scale percentages only for TV mode`() {
        assertTrue(UiScalePolicy.isDefault(100, 100, LayoutDensity.COMPACT, ignoreDensity = true))
        assertFalse(UiScalePolicy.isDefault(105, 100, LayoutDensity.COMPACT, ignoreDensity = true))
        assertEquals(
            ScalingPreset.COMPACT,
            UiScalePolicy.matchingPreset(90, 95, LayoutDensity.AUTO, ignoreDensity = true)
        )
        assertEquals(
            ScalingPreset.STANDARD,
            UiScalePolicy.matchingPreset(100, 100, LayoutDensity.COMPACT, ignoreDensity = true)
        )
        assertEquals(
            ScalingPreset.COMFORTABLE,
            UiScalePolicy.matchingPreset(110, 110, LayoutDensity.AUTO, ignoreDensity = true)
        )
    }
}
