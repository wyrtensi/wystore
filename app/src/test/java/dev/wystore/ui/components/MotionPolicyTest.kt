package dev.wystore.ui.components

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPolicyTest {

    @Test
    fun rippleAlphaStaysSoftInDarkAndLightThemes() {
        val dark = WyMotionPolicy.rippleAlphaSpec(isDark = true)
        val light = WyMotionPolicy.rippleAlphaSpec(isDark = false)

        assertTrue(dark.pressedAlpha in 0.03f..0.07f)
        assertTrue(light.pressedAlpha in 0.03f..0.07f)
        assertTrue(dark.hoveredAlpha < dark.pressedAlpha)
        assertTrue(light.hoveredAlpha < light.pressedAlpha)
        assertTrue(dark.focusedAlpha <= 0.08f)
        assertTrue(light.focusedAlpha <= 0.08f)
    }

    @Test
    fun pressScaleReturnsUnitWhenReleasedAndClampsPressedScale() {
        assertEquals(1f, WyMotionPolicy.pressScale(pressed = false, pressedScale = 0.96f), 0.0001f)
        assertEquals(0.98f, WyMotionPolicy.pressScale(pressed = true, pressedScale = 0.98f), 0.0001f)
        assertEquals(0.985f, WyMotionPolicy.pressScale(pressed = true, pressedScale = 0.985f), 0.0001f)
        assertEquals(0.85f, WyMotionPolicy.pressScale(pressed = true, pressedScale = 0.2f), 0.0001f)
        assertEquals(1f, WyMotionPolicy.pressScale(pressed = true, pressedScale = 1.4f), 0.0001f)
    }

    @Test
    fun chevronRotationMapsCollapsedAndExpandedCleanly() {
        assertEquals(0f, WyMotionPolicy.chevronRotation(expanded = false), 0.0001f)
        assertEquals(180f, WyMotionPolicy.chevronRotation(expanded = true), 0.0001f)
    }

    @Test
    fun lifecycleGateRunsOnlyWhileStartedOrResumed() {
        assertFalse(WyMotionPolicy.isStartedState(Lifecycle.State.DESTROYED))
        assertFalse(WyMotionPolicy.isStartedState(Lifecycle.State.INITIALIZED))
        assertFalse(WyMotionPolicy.isStartedState(Lifecycle.State.CREATED))
        assertTrue(WyMotionPolicy.isStartedState(Lifecycle.State.STARTED))
        assertTrue(WyMotionPolicy.isStartedState(Lifecycle.State.RESUMED))
    }

    @Test
    fun indeterminateSweepAlwaysHasValidVisibleSegmentsAcrossFullCycle() {
        for (step in 0 until 40) {
            val phase = step / 40f
            val segments = WyMotionPolicy.indeterminateSegments(phase)
            assertTrue("Expected visible segment at phase=$phase", segments.isNotEmpty())
            assertTrue("Expected at most 2 segments at phase=$phase", segments.size <= 2)
            segments.forEach { segment ->
                assertTrue("start out of bounds at phase=$phase: $segment", segment.start in 0f..1f)
                assertTrue("end out of bounds at phase=$phase: $segment", segment.end in 0f..1f)
                assertTrue("segment width must be positive at phase=$phase: $segment", segment.width > 0f)
                assertTrue("alpha out of bounds: $segment", segment.alpha in 0f..1f)
            }
        }
        // Negative and >1 phases wrap cleanly into [0, 1).
        val wrapped = WyMotionPolicy.indeterminateSegments(1.25f)
        val base = WyMotionPolicy.indeterminateSegments(0.25f)
        assertEquals(base.size, wrapped.size)
        assertEquals(base.first().start, wrapped.first().start, 0.0001f)
        assertEquals(base.first().end, wrapped.first().end, 0.0001f)
    }

    @Test
    fun tactileVeilSpecIsSoftAndReleasesMoreSlowlyThanPress() {
        val dark = WyMotionPolicy.tactileVeilSpec(isDark = true)
        val light = WyMotionPolicy.tactileVeilSpec(isDark = false)

        assertTrue(dark.pressedAlpha in 0.04f..0.09f)
        assertTrue(light.pressedAlpha in 0.03f..0.07f)
        assertTrue(dark.pressedAlpha > light.pressedAlpha)
        assertTrue(dark.hoveredAlpha < dark.pressedAlpha)
        assertTrue(light.hoveredAlpha < light.pressedAlpha)
        assertTrue(dark.enterDurationMs in 80..150)
        assertTrue(dark.exitDurationMs > dark.enterDurationMs)
    }

    @Test
    fun tactileTargetAlphaFollowsInteractionPriority() {
        val spec = WyMotionPolicy.tactileVeilSpec(isDark = true)
        assertEquals(0f, WyMotionPolicy.tactileTargetAlpha(spec, false, false, false, false), 0.0001f)
        assertEquals(spec.hoveredAlpha, WyMotionPolicy.tactileTargetAlpha(spec, false, false, false, true), 0.0001f)
        assertEquals(spec.focusedAlpha, WyMotionPolicy.tactileTargetAlpha(spec, false, false, true, true), 0.0001f)
        assertEquals(spec.pressedAlpha, WyMotionPolicy.tactileTargetAlpha(spec, true, false, true, true), 0.0001f)
        assertEquals(spec.draggedAlpha, WyMotionPolicy.tactileTargetAlpha(spec, true, true, true, true), 0.0001f)
    }

    @Test
    fun breatheAlphaRangeStaysCalmRatherThanBlinking() {
        val range = WyMotionPolicy.breatheAlphaRange()
        assertTrue("minAlpha should stay subtle (>= 0.6f), got ${range.minAlpha}", range.minAlpha >= 0.6f)
        assertTrue("maxAlpha should stay <= 1f, got ${range.maxAlpha}", range.maxAlpha <= 1f)
        assertTrue("maxAlpha must exceed minAlpha", range.maxAlpha > range.minAlpha)
        assertTrue("duration should be calm (>= 1400ms), got ${range.durationMs}", range.durationMs >= 1400)
    }

    @Test
    fun shimmerBandSweepsSmoothlyAndWrapsCleanly() {
        var previousStart = Float.NEGATIVE_INFINITY
        for (step in 0 until 20) {
            val phase = step / 20f
            val (start, end) = WyMotionPolicy.shimmerBand(phase)
            assertTrue("band width must stay positive", end > start)
            assertTrue("band must advance monotonically", start > previousStart)
            previousStart = start
        }
        assertEquals(WyMotionPolicy.shimmerBand(0.2f).first, WyMotionPolicy.shimmerBand(1.2f).first, 0.0001f)
        assertEquals(WyMotionPolicy.shimmerBand(0.75f).first, WyMotionPolicy.shimmerBand(-0.25f).first, 0.0001f)
    }
}
