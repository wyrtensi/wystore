package dev.wystore.ui.components

import dev.wystore.settings.LayoutDensity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutDensityPolicyTest {
    @Test fun explicitChoicesOverrideAutomaticWidth() {
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.COMPACT, 800f, 1f, false))
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.STANDARD, 320f, 1.3f, false))
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.COMPACT, 320f, 1f, true))
    }
    @Test fun automaticUsesSystemWidthAndFont() {
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 400f, 1f, false))
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 480f, 1.2f, false))
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 600f, 1f, false))
    }

    @Test fun automaticAccountsForUiAndTextScaleFactors() {
        // 460dp is standard at 100%, but enlarging UI to 115% drops effective width to 400dp (< 420dp).
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 460f, 1f, false, 1f, 1f))
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 460f, 1f, false, 1.15f, 1f))

        // 400dp is compact at 100%, but shrinking UI to 85% expands effective width to ~470dp (>= 420dp).
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 400f, 1f, false, 0.85f, 1f))

        // Enlarging text to 120% shrinks effective budget: 460 / 1.2 = 383.3dp (< 420dp).
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 460f, 1f, false, 1f, 1.2f))

        // Shrinking text below 1.0 clamps effective font scale at 1.0.
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 400f, 1f, false, 1f, 0.85f))

        // Explicit modes and TV still override automatic calculation.
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.STANDARD, 360f, 1.2f, false, 1.2f, 1.25f))
        assertTrue(LayoutDensityPolicy.isCompact(LayoutDensity.COMPACT, 800f, 1f, false, 0.85f, 0.85f))
        assertFalse(LayoutDensityPolicy.isCompact(LayoutDensity.AUTO, 360f, 1.2f, true, 1.2f, 1.25f))
    }
}
