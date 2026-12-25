package dev.wystore.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch

/** Normalized alpha levels for soft, glare-free touch feedback in dark and light themes. */
data class RippleAlphaSpec(
    val draggedAlpha: Float,
    val focusedAlpha: Float,
    val hoveredAlpha: Float,
    val pressedAlpha: Float
)

/** Alpha and timing parameters for [wyTactileIndication]'s shape-clipped tonal veil. */
data class TactileVeilSpec(
    val pressedAlpha: Float,
    val draggedAlpha: Float,
    val focusedAlpha: Float,
    val hoveredAlpha: Float,
    val enterDurationMs: Int,
    val exitDurationMs: Int
)

/** Calm, low-contrast breathing alpha range for active status dots (never a harsh blink). */
data class BreatheAlphaRange(
    val minAlpha: Float,
    val maxAlpha: Float,
    val durationMs: Int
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
 * Pure decision logic for motion specs, tactile veil softness, lifecycle gating, shimmer geometry,
 * and indeterminate progress bar geometry so every rule can be verified by JVM unit tests.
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

    /**
     * Smooth, uniform tonal veil alphas and timings for [wyTactileIndication].
     *
     * Replaces Material's expanding circular wave flash with a calm surface wash that conforms
     * strictly to the control's clipped shape.
     */
    fun tactileVeilSpec(isDark: Boolean): TactileVeilSpec = if (isDark) {
        TactileVeilSpec(
            pressedAlpha = 0.07f,
            draggedAlpha = 0.08f,
            focusedAlpha = 0.08f,
            hoveredAlpha = 0.035f,
            enterDurationMs = 115,
            exitDurationMs = 220
        )
    } else {
        TactileVeilSpec(
            pressedAlpha = 0.05f,
            draggedAlpha = 0.06f,
            focusedAlpha = 0.06f,
            hoveredAlpha = 0.025f,
            enterDurationMs = 115,
            exitDurationMs = 220
        )
    }

    /** Target veil alpha for the highest-priority active interaction state. */
    fun tactileTargetAlpha(
        spec: TactileVeilSpec,
        pressed: Boolean,
        dragged: Boolean,
        focused: Boolean,
        hovered: Boolean
    ): Float = when {
        dragged -> spec.draggedAlpha
        pressed -> spec.pressedAlpha
        focused -> spec.focusedAlpha
        hovered -> spec.hoveredAlpha
        else -> 0f
    }

    /** Gentle low-contrast breathing range for active status indicators instead of harsh blinking. */
    fun breatheAlphaRange(): BreatheAlphaRange = BreatheAlphaRange(
        minAlpha = 0.66f,
        maxAlpha = 1.0f,
        durationMs = 1600
    )

    /**
     * Diagonal sheen band start/end coordinates normalized to surface width for [WyShimmerBox].
     * Sweeps smoothly across `[-0.55f, 1.55f]` so the highlight enters and exits without a snap.
     */
    fun shimmerBand(phase: Float): Pair<Float, Float> {
        val wrapped = ((phase % 1f) + 1f) % 1f
        val bandWidth = 0.55f
        val start = -bandWidth + wrapped * (1f + 2f * bandWidth)
        return start to (start + bandWidth)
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
 * Shape-matched, non-blinking touch indication provided via [LocalIndication] at the theme root.
 *
 * Instead of an expanding circular ripple flash, this smoothly fades a subtle tonal veil that
 * conforms strictly to the control's clipped bounds (`RoundedCornerShape`, `CircleShape`, pill,
 * or grouped-row corners).
 */
fun wyTactileIndication(
    isDark: Boolean,
    color: Color = Color.Unspecified,
    spec: TactileVeilSpec = WyMotionPolicy.tactileVeilSpec(isDark)
): IndicationNodeFactory = WyTactileIndicationFactory(
    spec = spec,
    color = color
)

private class WyTactileIndicationFactory(
    private val spec: TactileVeilSpec,
    private val color: Color
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        WyTactileIndicationNode(interactionSource, spec, color)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WyTactileIndicationFactory) return false
        return spec == other.spec && color == other.color
    }

    override fun hashCode(): Int = 31 * spec.hashCode() + color.hashCode()
}

private class WyTactileIndicationNode(
    private val interactionSource: InteractionSource,
    private val spec: TactileVeilSpec,
    private val color: Color
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {

    private val alpha = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            var dragCount = 0
            var focusCount = 0
            var hoverCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> pressCount = (pressCount - 1).coerceAtLeast(0)
                    is DragInteraction.Start -> dragCount++
                    is DragInteraction.Stop,
                    is DragInteraction.Cancel -> dragCount = (dragCount - 1).coerceAtLeast(0)
                    is FocusInteraction.Focus -> focusCount++
                    is FocusInteraction.Unfocus -> focusCount = (focusCount - 1).coerceAtLeast(0)
                    is HoverInteraction.Enter -> hoverCount++
                    is HoverInteraction.Exit -> hoverCount = (hoverCount - 1).coerceAtLeast(0)
                }
                val target = WyMotionPolicy.tactileTargetAlpha(
                    spec = spec,
                    pressed = pressCount > 0,
                    dragged = dragCount > 0,
                    focused = focusCount > 0,
                    hovered = hoverCount > 0
                )
                val duration = if (target > alpha.value) spec.enterDurationMs else spec.exitDurationMs
                launch {
                    alpha.animateTo(
                        targetValue = target,
                        animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val currentAlpha = alpha.value
        if (currentAlpha > 0.001f) {
            val resolved = if (color != Color.Unspecified) color else currentValueOf(LocalContentColor)
            drawRect(color = resolved.copy(alpha = currentAlpha))
        }
    }
}

/**
 * Refined [RippleConfiguration] provided at the theme root so any stock Material control that
 * still reads [LocalRippleConfiguration] stays soft and glare-free.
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
 * Shape-clipped circular icon button using [wyTactileIndication] and [wyPressableScale] instead
 * of Material's unbounded circular ripple flash.
 */
@Composable
fun WyIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    containerColor: Color = Color.Transparent,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedContentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        modifier = modifier
            .then(minimumTouchTarget())
            .wyPressableScale(interactionSource, pressedScale = 0.92f, enabled = enabled),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .then(if (containerColor != Color.Transparent) Modifier.background(containerColor) else Modifier)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
                content()
            }
        }
    }
}

/**
 * Calm, shape-clipped loading placeholder with a slow diagonal tonal sheen instead of a harsh
 * blinking alpha pulse. Lifecycle-gated so backgrounded tabs consume zero GPU/battery.
 */
@Composable
fun WyShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val isLifecycleStarted = rememberIsLifecycleStarted()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val sheenColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.065f else 0.055f)
    val phase: Float? = if (isLifecycleStarted) {
        val transition = rememberInfiniteTransition(label = "wyShimmer")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1650, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wyShimmerPhase"
        )
        animated
    } else {
        null
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(baseColor)
            .drawBehind {
                if (phase == null || size.width <= 0f || size.height <= 0f) return@drawBehind
                val (startNorm, endNorm) = WyMotionPolicy.shimmerBand(phase)
                val startX = startNorm * size.width
                val endX = endNorm * size.width
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
                        start = Offset(startX, 0f),
                        end = Offset(endX, size.height)
                    )
                )
            }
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
