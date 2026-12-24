package dev.wystore.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Normalized alpha levels for soft, glare-free touch feedback in dark and light themes. */
data class RippleAlphaSpec(
    val draggedAlpha: Float,
    val focusedAlpha: Float,
    val hoveredAlpha: Float,
    val pressedAlpha: Float
)

/** One normalized `[start, end]` sweep segment in `[0f, 1f]` for [WyIndeterminateBar]. */
data class IndeterminateSweepSegment(
    val start: Float,
    val end: Float,
    val alpha: Float
) {
    val width: Float get() = (end - start).coerceAtLeast(0f)
}

/**
 * Pure decision logic for motion specs, ripple alpha softness, lifecycle gating, and
 * indeterminate progress bar geometry so every rule can be verified by JVM unit tests.
 */
object WyMotionPolicy {

    /** Soft low-alpha touch ripple levels: tactile confirmation without harsh surface flashes. */
    fun rippleAlphaSpec(isDark: Boolean): RippleAlphaSpec = if (isDark) {
        RippleAlphaSpec(
            draggedAlpha = 0.08f,
            focusedAlpha = 0.08f,
            hoveredAlpha = 0.04f,
            pressedAlpha = 0.06f
        )
    } else {
        RippleAlphaSpec(
            draggedAlpha = 0.07f,
            focusedAlpha = 0.07f,
            hoveredAlpha = 0.03f,
            pressedAlpha = 0.05f
        )
    }

    /** Target scale when pressed; clamped so invalid caller inputs never invert or enlarge a control. */
    fun pressScale(pressed: Boolean, pressedScale: Float = 0.98f): Float =
        if (pressed) pressedScale.coerceIn(0.85f, 1f) else 1f

    /** Rotation angle for a `KeyboardArrowDown` chevron: `0f` collapsed, `180f` expanded. */
    fun chevronRotation(expanded: Boolean): Float = if (expanded) 180f else 0f

    /** Infinite decorative/progress animations run only while the host UI is at least STARTED. */
    fun isStartedState(state: Lifecycle.State): Boolean = state.isAtLeast(Lifecycle.State.STARTED)

    /**
     * Two staggered, eased segments for [WyIndeterminateBar] at normalized cycle [phase] in `[0, 1)`.
     *
     * Staggering by half a cycle ensures one capsule is always gliding across the track with no
     * blank frame or abrupt jump when [phase] wraps around from `1f` to `0f`.
     */
    fun indeterminateSegments(phase: Float): List<IndeterminateSweepSegment> {
        val wrapped = ((phase % 1f) + 1f) % 1f
        return listOfNotNull(
            sweepSegment(localPhase = wrapped, activeWindow = 0.68f, alpha = 1f),
            sweepSegment(localPhase = (wrapped + 0.50f) % 1f, activeWindow = 0.64f, alpha = 0.82f)
        )
    }

    private fun sweepSegment(
        localPhase: Float,
        activeWindow: Float,
        alpha: Float
    ): IndeterminateSweepSegment? {
        if (localPhase < 0f || localPhase >= activeWindow) return null
        val t = (localPhase / activeWindow).coerceIn(0f, 1f)
        val head = easeOutCubic(t)
        val tailInput = ((t - 0.16f) / 0.84f).coerceIn(0f, 1f)
        val tail = easeInCubic(tailInput)
        val start = tail.coerceIn(0f, 1f)
        val end = head.coerceIn(start, 1f)
        return if (end - start > 0.005f) IndeterminateSweepSegment(start, end, alpha) else null
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t
        return 1f - inv * inv * inv
    }

    private fun easeInCubic(t: Float): Float = t * t * t
}

/**
 * Refined [RippleConfiguration] provided at the theme root so every standard Material control uses
 * a soft, low-alpha touch layer instead of a glaring circular flash.
 */
@OptIn(ExperimentalMaterial3Api::class)
fun wyRippleConfiguration(
    isDark: Boolean,
    color: Color = Color.Unspecified
): RippleConfiguration {
    val spec = WyMotionPolicy.rippleAlphaSpec(isDark)
    return RippleConfiguration(
        color = color,
        rippleAlpha = RippleAlpha(
            draggedAlpha = spec.draggedAlpha,
            focusedAlpha = spec.focusedAlpha,
            hoveredAlpha = spec.hoveredAlpha,
            pressedAlpha = spec.pressedAlpha
        )
    )
}

/**
 * Subtle tactile press scale using a crisp damped spring (`DampingRatioNoBouncy`, `StiffnessMedium`)
 * rendered strictly on the graphics layer so press motion never triggers relayout.
 */
@Composable
fun Modifier.wyPressableScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.98f,
    enabled: Boolean = true
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = WyMotionPolicy.pressScale(pressed && enabled, pressedScale),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "wyPressableScale"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Smoothly animates a `KeyboardArrowDown` chevron between `0f` (collapsed) and `180f` (expanded). */
@Composable
fun rememberChevronRotation(expanded: Boolean): Float {
    val rotation by animateFloatAsState(
        targetValue = WyMotionPolicy.chevronRotation(expanded),
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "wyChevronRotation"
    )
    return rotation
}

/**
 * Observes [LocalLifecycleOwner] so every infinite animation stops cleanly when the app is
 * backgrounded or the screen turns off, avoiding background GPU/battery drain.
 */
@Composable
fun rememberIsLifecycleStarted(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var started by remember(lifecycle) {
        mutableStateOf(WyMotionPolicy.isStartedState(lifecycle.currentState))
    }
    DisposableEffect(lifecycle) {
        started = WyMotionPolicy.isStartedState(lifecycle.currentState)
        val observer = LifecycleEventObserver { _, _ ->
            started = WyMotionPolicy.isStartedState(lifecycle.currentState)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return started
}
