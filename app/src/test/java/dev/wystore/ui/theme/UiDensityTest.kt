package dev.wystore.ui.theme

import androidx.compose.ui.unit.*
import dev.wystore.settings.UiScale
import org.junit.Assert.*
import org.junit.Test

class UiDensityTest {
    @Test fun `medium leaves device density and system fonts unchanged`() {
        val source = Density(2.75f, 1.3f)
        val scaled = UiDensity(source, UiScale.MEDIUM)
        assertEquals(2.75f, scaled.density, 0f)
        assertEquals(1.3f, scaled.fontScale, 0f)
        assertEquals(with(source) { 16.sp.toPx() }, with(scaled) { 16.sp.toPx() }, 0.001f)
    }
    @Test fun `app scale changes layout while preserving system font preference`() {
        val source = Density(2f, 1.4f)
        assertEquals(180f, with(UiDensity(source, UiScale.SMALL)) { 100.dp.toPx() }, 0.001f)
        assertEquals(220f, with(UiDensity(source, UiScale.LARGE)) { 100.dp.toPx() }, 0.001f)
        assertEquals(1.4f, UiDensity(source, UiScale.LARGE).fontScale, 0f)
    }
    @Test fun `system nonlinear font conversions survive app scaling`() {
        val source = object : Density {
            override val density = 2f
            override val fontScale = 2f
            override fun TextUnit.toDp(): Dp = (value * 1.5f).dp
            override fun Dp.toSp(): TextUnit = (value / 1.5f).sp
        }
        val scaled = UiDensity(source, UiScale.LARGE)
        assertEquals(52.8f, with(scaled) { 16.sp.toPx() }, 0.001f)
        assertEquals(16f, with(scaled) { 24.dp.toSp().value }, 0.001f)
    }

    @Test fun `explicit ui and text scale factors compose on top of nonlinear system font scaling`() {
        val source = object : Density {
            override val density = 2f
            override val fontScale = 2f
            override fun TextUnit.toDp(): Dp = (value * 1.5f).dp
            override fun Dp.toSp(): TextUnit = (value / 1.5f).sp
        }
        val scaled = UiDensity(source, uiScaleFactor = 1.15f, textScaleFactor = 1.25f)
        assertEquals(2.3f, scaled.density, 0.001f)
        assertEquals(2.5f, scaled.fontScale, 0.001f)
        // Base nonlinear 16.sp -> 24.dp; multiplied by textScaleFactor 1.25 -> 30.dp.
        assertEquals(30f, with(scaled) { 16.sp.toDp().value }, 0.001f)
        assertEquals(69f, with(scaled) { 16.sp.toPx() }, 0.001f)
        // Inverse Dp.toSp matches TextUnit.toDp.
        assertEquals(16f, with(scaled) { 30.dp.toSp().value }, 0.001f)
        assertEquals(16f, with(scaled) { 16.sp.toDp().toSp().value }, 0.001f)
    }

    @Test fun `unwrap returns original system density across nested UiDensity instances`() {
        val source = Density(3f, 1.1f)
        val first = UiDensity(source, uiScaleFactor = 0.9f, textScaleFactor = 1.05f)
        val nested = UiDensity(first, uiScaleFactor = 1.1f, textScaleFactor = 1f)
        assertSame(source, UiDensity.unwrap(first))
        assertSame(source, UiDensity.unwrap(nested))
        assertEquals(UiDensity(source, 0.9f, 1.05f), first)
    }
}
