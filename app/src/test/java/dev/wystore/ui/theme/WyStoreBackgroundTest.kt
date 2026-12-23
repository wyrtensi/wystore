package dev.wystore.ui.theme

import androidx.compose.ui.graphics.Color
import dev.wystore.settings.AccentPreset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class WyStoreBackgroundTest {

    private fun linearChannel(value: Float): Double =
        if (value <= 0.03928f) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)

    private fun luminance(color: Color): Double =
        0.2126 * linearChannel(color.red) +
            0.7152 * linearChannel(color.green) +
            0.0722 * linearChannel(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun darkGradientKeepsHighTextContrastAcrossAllAccentPresets() {
        val darkSurface = Color(0xFF15161A)
        val darkOnBackground = Color(0xFFF3F3F1)
        AccentPreset.entries.forEach { preset ->
            val tokens = WyStoreBackgroundTokens.resolve(
                surface = darkSurface,
                accent = Color(preset.argb),
                isDark = true,
                hubStyle = true
            )
            assertTrue(tokens.isDark)
            assertTrue("${preset.name} topStop contrast", contrast(darkOnBackground, tokens.topStop) >= 7.0)
            assertTrue("${preset.name} middleStop contrast", contrast(darkOnBackground, tokens.middleStop) >= 7.0)
            assertTrue("${preset.name} bottomStop contrast", contrast(darkOnBackground, tokens.bottomStop) >= 7.0)
            assertTrue("${preset.name} primary glow stays subtle", tokens.primaryGlow.alpha in 0.05f..0.15f)
            assertTrue("${preset.name} secondary glow stays subtle", tokens.secondaryGlow.alpha in 0.02f..0.09f)
        }
    }

    @Test
    fun lightGradientKeepsHighTextContrastAcrossAllAccentPresets() {
        val lightSurface = Color(0xFFF7F6F4)
        val lightOnBackground = Color(0xFF1B1B1D)
        AccentPreset.entries.forEach { preset ->
            val tokens = WyStoreBackgroundTokens.resolve(
                surface = lightSurface,
                accent = Color(preset.argb),
                isDark = false,
                hubStyle = true
            )
            assertFalse(tokens.isDark)
            assertTrue("${preset.name} topStop contrast", contrast(lightOnBackground, tokens.topStop) >= 7.0)
            assertTrue("${preset.name} middleStop contrast", contrast(lightOnBackground, tokens.middleStop) >= 7.0)
            assertTrue("${preset.name} bottomStop contrast", contrast(lightOnBackground, tokens.bottomStop) >= 7.0)
            assertTrue("${preset.name} primary glow stays subtle", tokens.primaryGlow.alpha in 0.04f..0.12f)
            assertTrue("${preset.name} secondary glow stays subtle", tokens.secondaryGlow.alpha in 0.02f..0.07f)
        }
    }

    @Test
    fun chosenAccentSubtlyInfluencesGradientAndDiffersBetweenPresets() {
        val darkSurface = Color(0xFF15161A)
        val orange = WyStoreBackgroundTokens.resolve(darkSurface, Color(AccentPreset.ORANGE.argb), isDark = true)
        val blue = WyStoreBackgroundTokens.resolve(darkSurface, Color(AccentPreset.BLUE.argb), isDark = true)
        assertNotEquals(orange.topStop, blue.topStop)
        assertNotEquals(orange.primaryGlow, blue.primaryGlow)
        assertNotEquals(orange.topStop, darkSurface)
    }

    @Test
    fun dynamicStyleProducesGentlerGlowThanHubStyle() {
        val surface = Color(0xFF15161A)
        val accent = Color(AccentPreset.INDIGO.argb)
        val hub = WyStoreBackgroundTokens.resolve(surface, accent, isDark = true, hubStyle = true)
        val dynamic = WyStoreBackgroundTokens.resolve(surface, accent, isDark = true, hubStyle = false)
        assertTrue(dynamic.primaryGlow.alpha < hub.primaryGlow.alpha)
        assertTrue(dynamic.secondaryGlow.alpha < hub.secondaryGlow.alpha)
    }
}
