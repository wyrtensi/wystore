package dev.wystore.ui.theme

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonalGarlandPolicyTest {

    @Test
    fun animatesOnlyWhenResumedAndAnimatorScalePositive() {
        assertTrue(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.RESUMED, 1f))
        assertTrue(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.RESUMED, 0.5f))

        assertFalse(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.RESUMED, 0f))
        assertFalse(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.STARTED, 1f))
        assertFalse(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.CREATED, 1f))
        assertFalse(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.INITIALIZED, 1f))
        assertFalse(SeasonalGarlandPolicy.shouldAnimate(Lifecycle.State.DESTROYED, 1f))
    }

    @Test
    fun staticModeReturnsStableIntensityIgnoringPhase() {
        for (i in 0 until SeasonalGarlandPolicy.BULB_COUNT) {
            val a = SeasonalGarlandPolicy.bulbIntensity(phase = 0f, bulbIndex = i, animated = false)
            val b = SeasonalGarlandPolicy.bulbIntensity(phase = 2.5f, bulbIndex = i, animated = false)
            assertEquals(a, b, 1e-6f)
            assertTrue("Expected intensity in [0.35, 1.0], got $a", a in 0.35f..1f)
        }
    }

    @Test
    fun animatedModeVariesIntensityWithinBoundsAndWrapsPhase() {
        val start = SeasonalGarlandPolicy.bulbIntensity(phase = 0f, bulbIndex = 0, animated = true)
        val shifted = SeasonalGarlandPolicy.bulbIntensity(phase = 1.6f, bulbIndex = 0, animated = true)
        assertTrue(start in 0.35f..1f)
        assertTrue(shifted in 0.35f..1f)
        assertTrue(kotlin.math.abs(start - shifted) > 0.05f)

        var phase = 0f
        repeat(200) {
            phase = SeasonalGarlandPolicy.advancePhase(phase)
            assertTrue(phase >= 0f && phase < (Math.PI * 2.0).toFloat())
        }
    }

    @Test
    fun catenaryPinsArchEndpointsAndDrapesBetweenThem() {
        val baseY = 10f
        val sag = 8f
        assertEquals(baseY, SeasonalGarlandPolicy.catenaryY(0f, baseY, sag, arches = 2), 1e-4f)
        assertEquals(baseY, SeasonalGarlandPolicy.catenaryY(0.5f, baseY, sag, arches = 2), 1e-4f)
        assertEquals(baseY, SeasonalGarlandPolicy.catenaryY(1f, baseY, sag, arches = 2), 1e-4f)
        assertEquals(baseY + sag, SeasonalGarlandPolicy.catenaryY(0.25f, baseY, sag, arches = 2), 1e-4f)
        assertEquals(baseY + sag, SeasonalGarlandPolicy.catenaryY(0.75f, baseY, sag, arches = 2), 1e-4f)
    }

    @Test
    fun topStrandBaseYAlwaysStaysBelowStatusBar() {
        assertEquals(1.5f, SeasonalGarlandPolicy.topStrandBaseY(0f, 1.5f), 1e-4f)
        assertEquals(73.5f, SeasonalGarlandPolicy.topStrandBaseY(72f, 1.5f), 1e-4f)
        assertEquals(122f, SeasonalGarlandPolicy.topStrandBaseY(120f, 2f), 1e-4f)
        assertEquals(0f, SeasonalGarlandPolicy.topStrandBaseY(-10f, -5f), 1e-4f)
        assertTrue(SeasonalGarlandPolicy.topStrandBaseY(72f, 0.5f) >= 72f)
        assertTrue(SeasonalGarlandPolicy.topStrandBaseY(120f, 0.5f) >= 120f)
    }
}
