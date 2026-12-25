package dev.wystore.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Pure policy and geometry helpers for the low-power seasonal garland decoration so lifecycle
 * gating, reduced-motion handling, and bulb glow math stay deterministic and unit-tested.
 */
internal object SeasonalGarlandPolicy {
    const val BULB_COUNT = 10
    const val FRAME_DELAY_MS = 75L
    const val PHASE_STEP_RADIANS = 0.055f
    const val STATIC_PHASE_RADIANS = 0.85f
    private const val TWO_PI = (PI * 2.0).toFloat()

    /** Run the low-FPS twinkle loop only while foregrounded (RESUMED) and animations are enabled. */
    fun shouldAnimate(lifecycleState: Lifecycle.State, animatorDurationScale: Float): Boolean =
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && animatorDurationScale > 0f

    fun advancePhase(currentPhase: Float): Float = (currentPhase + PHASE_STEP_RADIANS) % TWO_PI

    /**
     * Smooth breathing intensity in `[0.35f, 1f]` for [bulbIndex]. When animations are disabled
     * (or paused), bulbs stay softly lit at a balanced static distribution.
     */
    fun bulbIntensity(phase: Float, bulbIndex: Int, animated: Boolean): Float {
        val effectivePhase = if (animated) phase else STATIC_PHASE_RADIANS
        val offset = bulbIndex * 0.92f
        val wave = (sin((effectivePhase + offset).toDouble()).toFloat() + 1f) * 0.5f
        return 0.38f + 0.62f * wave
    }

    /** Gentle multi-arch drape height along normalized horizontal position [t] in `[0, 1]`. */
    fun catenaryY(t: Float, baseY: Float, sagPx: Float, arches: Int = 2): Float {
        val clamped = t.coerceIn(0f, 1f)
        val archWave = kotlin.math.abs(sin((clamped * arches * PI).toDouble())).toFloat()
        return baseY + sagPx * archWave
    }

    /** Pin the top garland wire strictly below the system status bar so icons/clock stay clear. */
    fun topStrandBaseY(statusBarTopPx: Float, topMarginPx: Float): Float =
        statusBarTopPx.coerceAtLeast(0f) + topMarginPx.coerceAtLeast(0f)
}

private val DarkBulbPalette = listOf(
    Color(0xFFFF5A5F), // Festive red
    Color(0xFFFFCA58), // Warm gold
    Color(0xFF4CD98B), // Emerald
    Color(0xFFFF8C42), // Cozy orange
    Color(0xFF69C9FF)  // Ice blue
)

private val LightBulbPalette = listOf(
    Color(0xFFDF3B44), // Festive red
    Color(0xFFD9961A), // Warm gold
    Color(0xFF26A25E), // Emerald
    Color(0xFFE06620), // Cozy orange
    Color(0xFF288FD1)  // Ice blue
)

/**
 * Low-power festive garland draped subtly along the top and bottom edges of the app root.
 *
 * Battery-safe by construction:
 * - Emits zero composition nodes when [enabled] is false.
 * - Observes [LocalLifecycleOwner] and suspends animation whenever the screen leaves `RESUMED`.
 * - Respects system `ANIMATOR_DURATION_SCALE == 0f` by drawing static softly glowing bulbs with no loop.
 * - Ticks a single [Float] phase at ~13 FPS read strictly inside the [Canvas] draw scope, causing
 *   zero recompositions and zero relayouts.
 * - Strictly decorative and non-interactive (consumes no pointer events).
 */
@Composable
fun SeasonalGarlandOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var lifecycleState by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState)
    }
    var animatorScale by remember(context) {
        mutableFloatStateOf(readAnimatorDurationScale(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, _ ->
            val current = lifecycleOwner.lifecycle.currentState
            lifecycleState = current
            if (current.isAtLeast(Lifecycle.State.RESUMED)) {
                animatorScale = readAnimatorDurationScale(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shouldAnimate = SeasonalGarlandPolicy.shouldAnimate(lifecycleState, animatorScale)

    // Keep phase in a plain state holder read ONLY inside Canvas draw scope (zero recompositions).
    val phaseState = remember { mutableFloatStateOf(SeasonalGarlandPolicy.STATIC_PHASE_RADIANS) }
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) return@LaunchedEffect
        while (isActive) {
            delay(SeasonalGarlandPolicy.FRAME_DELAY_MS)
            phaseState.floatValue = SeasonalGarlandPolicy.advancePhase(phaseState.floatValue)
        }
    }

    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val bulbPalette = if (isDark) DarkBulbPalette else LightBulbPalette
    val wireColor = if (isDark) {
        Color(0xFF6B7785).copy(alpha = 0.42f)
    } else {
        Color(0xFF4A5952).copy(alpha = 0.38f)
    }
    val socketColor = if (isDark) {
        Color(0xFF434C56).copy(alpha = 0.88f)
    } else {
        Color(0xFF3A443E).copy(alpha = 0.80f)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val phase = phaseState.floatValue

        // Top garland: pinned strictly below the status bar inset and clipped so even radial bulb
        // glows never bleed upward across the clock or system icons.
        val topBaseY = SeasonalGarlandPolicy.topStrandBaseY(statusBarTopPx, 0.5.dp.toPx())
        val topSagPx = 4.dp.toPx()
        val topBulbRadiusPx = 2.2.dp.toPx()
        val topHaloRadiusPx = 8.dp.toPx()
        val topStemLengthPx = 2.0.dp.toPx()
        clipRect(top = statusBarTopPx.coerceAtLeast(0f)) {
            drawGarlandStrand(
                baseY = topBaseY,
                sagPx = topSagPx,
                bulbHangSign = 1f,
                arches = 2,
                bulbCount = SeasonalGarlandPolicy.BULB_COUNT,
                phase = phase,
                animated = shouldAnimate,
                isDark = isDark,
                wireColor = wireColor,
                socketColor = socketColor,
                palette = bulbPalette,
                phaseIndexOffset = 0,
                bulbRadius = topBulbRadiusPx,
                haloRadius = topHaloRadiusPx,
                stemLengthAbs = topStemLengthPx,
                haloAlphaScale = 0.92f
            )
        }

        // Bottom garland: hugs the very bottom screen edge below the floating navigation bar so it
        // stays visible over scrolled cards without competing with navigation bar labels.
        val bottomBaseY = (size.height - (navBarBottomPx * 0.35f) - 4.dp.toPx())
            .coerceAtMost(size.height - 4.dp.toPx())
        val bottomSagPx = 4.dp.toPx()
        val bulbRadiusPx = 2.6.dp.toPx()
        val haloRadiusPx = 9.5.dp.toPx()
        drawGarlandStrand(
            baseY = bottomBaseY,
            sagPx = bottomSagPx,
            bulbHangSign = -1f,
            arches = 2,
            bulbCount = SeasonalGarlandPolicy.BULB_COUNT,
            phase = phase,
            animated = shouldAnimate,
            isDark = isDark,
            wireColor = wireColor,
            socketColor = socketColor,
            palette = bulbPalette,
            phaseIndexOffset = 5,
            bulbRadius = bulbRadiusPx,
            haloRadius = haloRadiusPx,
            haloAlphaScale = 0.72f
        )
    }
}

private fun DrawScope.drawGarlandStrand(
    baseY: Float,
    sagPx: Float,
    bulbHangSign: Float,
    arches: Int,
    bulbCount: Int,
    phase: Float,
    animated: Boolean,
    isDark: Boolean,
    wireColor: Color,
    socketColor: Color,
    palette: List<Color>,
    phaseIndexOffset: Int,
    bulbRadius: Float = 2.6.dp.toPx(),
    haloRadius: Float = 9.5.dp.toPx(),
    stemLengthAbs: Float = 2.6.dp.toPx(),
    haloAlphaScale: Float = 1f
) {
    val width = size.width
    val wirePath = Path()
    val segments = 32
    for (step in 0..segments) {
        val t = step.toFloat() / segments
        val x = t * width
        val y = SeasonalGarlandPolicy.catenaryY(t, baseY, sagPx * bulbHangSign, arches)
        if (step == 0) wirePath.moveTo(x, y) else wirePath.lineTo(x, y)
    }

    drawPath(
        path = wirePath,
        color = wireColor,
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )

    val socketRadius = 1.4.dp.toPx()
    val stemLength = stemLengthAbs * bulbHangSign

    for (i in 0 until bulbCount) {
        val t = (i + 0.5f) / bulbCount
        val x = t * width
        val wireY = SeasonalGarlandPolicy.catenaryY(t, baseY, sagPx * bulbHangSign, arches)
        val bulbCenter = Offset(x, wireY + stemLength)
        val bulbColor = palette[(i + phaseIndexOffset) % palette.size]
        val intensity = SeasonalGarlandPolicy.bulbIntensity(phase, i + phaseIndexOffset, animated)

        val baseHaloAlpha = if (isDark) {
            0.14f + 0.30f * intensity
        } else {
            0.09f + 0.19f * intensity
        }
        val haloAlpha = baseHaloAlpha * haloAlphaScale
        val coreAlpha = if (isDark) {
            0.76f + 0.24f * intensity
        } else {
            0.80f + 0.20f * intensity
        }

        // Soft radial glow halo.
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to bulbColor.copy(alpha = haloAlpha),
                    0.48f to bulbColor.copy(alpha = haloAlpha * 0.38f),
                    1.0f to Color.Transparent
                ),
                center = bulbCenter,
                radius = haloRadius * (0.88f + 0.20f * intensity)
            ),
            radius = haloRadius * (0.88f + 0.20f * intensity),
            center = bulbCenter
        )

        // Tiny socket cap joining the bulb to the wire.
        drawCircle(
            color = socketColor,
            radius = socketRadius,
            center = Offset(x, wireY + stemLength * 0.28f)
        )

        // Cozy bulb body.
        drawCircle(
            color = bulbColor.copy(alpha = coreAlpha),
            radius = bulbRadius,
            center = bulbCenter
        )

        // Warm pinpoint filament specular highlight.
        drawCircle(
            color = Color.White.copy(alpha = (0.45f + 0.40f * intensity).coerceAtMost(0.9f)),
            radius = bulbRadius * 0.36f,
            center = Offset(bulbCenter.x - bulbRadius * 0.22f, bulbCenter.y - bulbRadius * 0.22f)
        )
    }
}

/**
 * Decorative plush Santa hat seated squarely across the top crown of the circular Settings
 * navigation button when the seasonal theme is enabled. Purely visual and non-interactive.
 *
 * The 56dp Settings circle center maps to `cx = w * 0.45f` horizontally so the fur cuff stays
 * dead-center over the crown while leaving comfortable room on the right for the draped tail
 * and pom-pom without clipping the canvas or screen margin.
 */
@Composable
fun SantaHatBadge(
    modifier: Modifier = Modifier,
    size: Dp = 62.dp
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val outlineColor = if (isDark) {
        Color(0x48000000)
    } else {
        Color(0x36232A34)
    }

    // No clipPath() here: HWUI on API 28 clips concave clipPath masks against parent y >= 0,
    // which cuts off the top of the hat above the Settings circle. Every highlight and shade is
    // shaped directly inside its parent contour instead.
    Canvas(modifier = modifier.size(width = size, height = size * 0.71f)) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = 0.7.dp.toPx()

        // 1. Soft multi-step contact shadow hugging the upper arc of the Settings circle.
        fun curvedShadowBand(offsetY: Float, halfHeight: Float, insetX: Float): Path = Path().apply {
            val left = w * (0.11f + insetX)
            val right = w * (0.79f - insetX)
            val topY = h * 0.69f + offsetY
            val edgeY = h * 0.85f + offsetY
            moveTo(left, edgeY)
            cubicTo(
                w * 0.28f, topY,
                w * 0.62f, topY,
                right, edgeY
            )
            cubicTo(
                w * 0.62f, topY + halfHeight,
                w * 0.28f, topY + halfHeight,
                left, edgeY
            )
            close()
        }
        drawPath(
            path = curvedShadowBand(offsetY = 3.0.dp.toPx(), halfHeight = h * 0.10f, insetX = 0.01f),
            color = Color.Black.copy(alpha = if (isDark) 0.10f else 0.05f)
        )
        drawPath(
            path = curvedShadowBand(offsetY = 1.5.dp.toPx(), halfHeight = h * 0.08f, insetX = 0f),
            color = Color.Black.copy(alpha = if (isDark) 0.24f else 0.12f)
        )

        // 2. Classic sculpted Santa-hat velvet crown + gracefully draped conical tail.
        val hatPath = Path().apply {
            moveTo(w * 0.14f, h * 0.73f)
            // Left sweeping cone rising up to an iconic soft-rounded peak slightly right of center.
            cubicTo(
                w * 0.17f, h * 0.36f,
                w * 0.34f, h * 0.08f,
                w * 0.50f, h * 0.06f
            )
            // Smooth drooping arch curving outward and down into the tail tip.
            cubicTo(
                w * 0.63f, h * 0.045f,
                w * 0.75f, h * 0.14f,
                w * 0.82f, h * 0.32f
            )
            cubicTo(
                w * 0.85f, h * 0.40f,
                w * 0.86f, h * 0.48f,
                w * 0.85f, h * 0.55f
            )
            lineTo(w * 0.77f, h * 0.56f)
            // Underside fold tucking naturally behind the right shoulder of the hat.
            cubicTo(
                w * 0.74f, h * 0.44f,
                w * 0.68f, h * 0.33f,
                w * 0.60f, h * 0.32f
            )
            cubicTo(
                w * 0.68f, h * 0.42f,
                w * 0.73f, h * 0.56f,
                w * 0.75f, h * 0.73f
            )
            // Bottom arc tucked seamlessly behind the fur cuff.
            cubicTo(
                w * 0.55f, h * 0.60f,
                w * 0.34f, h * 0.60f,
                w * 0.14f, h * 0.73f
            )
            close()
        }

        // Base rich Santa velvet gradient from warm bright crimson to deep burgundy.
        drawPath(
            path = hatPath,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFF6524B),
                    0.45f to Color(0xFFD62228),
                    0.82f to Color(0xFFAE151E),
                    1.0f to Color(0xFF880D16)
                ),
                start = Offset(w * 0.22f, h * 0.08f),
                end = Offset(w * 0.84f, h * 0.72f)
            )
        )

        // Broad soft velvet sheen sweep hugging the upper-left side of the cone.
        val sheenPath = Path().apply {
            moveTo(w * 0.22f, h * 0.52f)
            cubicTo(
                w * 0.24f, h * 0.28f,
                w * 0.36f, h * 0.11f,
                w * 0.50f, h * 0.10f
            )
            cubicTo(
                w * 0.56f, h * 0.095f,
                w * 0.58f, h * 0.15f,
                w * 0.52f, h * 0.20f
            )
            cubicTo(
                w * 0.40f, h * 0.22f,
                w * 0.30f, h * 0.36f,
                w * 0.26f, h * 0.54f
            )
            cubicTo(
                w * 0.24f, h * 0.57f,
                w * 0.21f, h * 0.56f,
                w * 0.22f, h * 0.52f
            )
            close()
        }
        drawPath(
            path = sheenPath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0x50FFE2D8), Color(0x16FFFFFF), Color.Transparent),
                start = Offset(w * 0.38f, h * 0.10f),
                end = Offset(w * 0.26f, h * 0.56f)
            )
        )

        // Darker underside shading inside the draped tail (bounded strictly inside hatPath).
        val tailShadePath = Path().apply {
            moveTo(w * 0.60f, h * 0.32f)
            cubicTo(
                w * 0.69f, h * 0.33f,
                w * 0.77f, h * 0.39f,
                w * 0.85f, h * 0.55f
            )
            lineTo(w * 0.77f, h * 0.56f)
            cubicTo(
                w * 0.74f, h * 0.44f,
                w * 0.68f, h * 0.33f,
                w * 0.60f, h * 0.32f
            )
            close()
        }
        drawPath(
            path = tailShadePath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0x2848050A), Color(0x643A0309)),
                start = Offset(w * 0.63f, h * 0.32f),
                end = Offset(w * 0.83f, h * 0.56f)
            )
        )

        // Sculpted fabric fold crease where the draped tail bends gracefully downward.
        val foldPath = Path().apply {
            moveTo(w * 0.53f, h * 0.23f)
            cubicTo(
                w * 0.62f, h * 0.28f,
                w * 0.68f, h * 0.38f,
                w * 0.72f, h * 0.50f
            )
        }
        drawPath(
            path = foldPath,
            color = Color(0x2448050A),
            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = foldPath,
            color = Color(0x4E420409),
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Subtle ambient occlusion band nestled right along the top curve of the fur cuff.
        val cuffAoPath = Path().apply {
            moveTo(w * 0.15f, h * 0.69f)
            cubicTo(
                w * 0.30f, h * 0.51f,
                w * 0.60f, h * 0.51f,
                w * 0.74f, h * 0.69f
            )
            cubicTo(
                w * 0.58f, h * 0.59f,
                w * 0.32f, h * 0.59f,
                w * 0.15f, h * 0.69f
            )
            close()
        }
        drawPath(
            path = cuffAoPath,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.65f to Color(0x403A050A),
                    1.0f to Color(0x5E2B0307)
                ),
                startY = h * 0.52f,
                endY = h * 0.69f
            )
        )

        // Crisp subtle velvet outline.
        drawPath(
            path = hatPath,
            color = outlineColor,
            style = Stroke(width = strokePx, join = StrokeJoin.Round)
        )

        // 3. Unified plush curved fur cuff hugging the 56dp Settings circle crown.
        val furPath = Path().apply {
            // Left rounded pillow end up to top crest.
            moveTo(w * 0.09f, h * 0.78f)
            cubicTo(
                w * 0.085f, h * 0.72f,
                w * 0.13f, h * 0.68f,
                w * 0.19f, h * 0.685f
            )
            // Organic billowing upper fleece contour across the arc.
            cubicTo(
                w * 0.25f, h * 0.61f,
                w * 0.31f, h * 0.595f,
                w * 0.36f, h * 0.605f
            )
            cubicTo(
                w * 0.42f, h * 0.55f,
                w * 0.48f, h * 0.55f,
                w * 0.54f, h * 0.605f
            )
            cubicTo(
                w * 0.59f, h * 0.595f,
                w * 0.65f, h * 0.61f,
                w * 0.71f, h * 0.685f
            )
            // Right rounded pillow end.
            cubicTo(
                w * 0.77f, h * 0.68f,
                w * 0.815f, h * 0.72f,
                w * 0.81f, h * 0.78f
            )
            cubicTo(
                w * 0.805f, h * 0.845f,
                w * 0.75f, h * 0.875f,
                w * 0.695f, h * 0.845f
            )
            // Soft pillowy lower belly contour mirroring the circle crown.
            cubicTo(
                w * 0.64f, h * 0.815f,
                w * 0.59f, h * 0.775f,
                w * 0.53f, h * 0.775f
            )
            cubicTo(
                w * 0.48f, h * 0.74f,
                w * 0.42f, h * 0.74f,
                w * 0.37f, h * 0.775f
            )
            cubicTo(
                w * 0.31f, h * 0.775f,
                w * 0.26f, h * 0.815f,
                w * 0.205f, h * 0.845f
            )
            cubicTo(
                w * 0.15f, h * 0.875f,
                w * 0.095f, h * 0.845f,
                w * 0.09f, h * 0.78f
            )
            close()
        }

        drawPath(
            path = furPath,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFFFFF),
                    0.50f to Color(0xFFF4F7FB),
                    1.0f to Color(0xFFD5DEEA)
                ),
                startY = h * 0.55f,
                endY = h * 0.87f
            )
        )
        // Soft snow-white top crest sheen strictly inside the plush upper ridge.
        val furHighlightPath = Path().apply {
            moveTo(w * 0.20f, h * 0.70f)
            cubicTo(
                w * 0.32f, h * 0.59f,
                w * 0.56f, h * 0.59f,
                w * 0.68f, h * 0.695f
            )
            cubicTo(
                w * 0.56f, h * 0.64f,
                w * 0.34f, h * 0.64f,
                w * 0.20f, h * 0.70f
            )
            close()
        }
        drawPath(
            path = furHighlightPath,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0x00FFFFFF), Color(0xD8FFFFFF), Color(0x00FFFFFF)),
                startX = w * 0.20f,
                endX = w * 0.68f
            )
        )
        // Whisper-soft cool-silver fleece dimple arcs contoured along the curved cuff.
        val dimpleStroke = Stroke(width = 0.95.dp.toPx(), cap = StrokeCap.Round)
        val dimpleColor = Color(0x2E8D9BB0)
        val dimpleLeft = Path().apply {
            moveTo(w * 0.255f, h * 0.73f)
            quadraticTo(w * 0.295f, h * 0.765f, w * 0.335f, h * 0.72f)
        }
        val dimpleCenter = Path().apply {
            moveTo(w * 0.415f, h * 0.665f)
            quadraticTo(w * 0.455f, h * 0.70f, w * 0.495f, h * 0.665f)
        }
        val dimpleRight = Path().apply {
            moveTo(w * 0.565f, h * 0.715f)
            quadraticTo(w * 0.605f, h * 0.76f, w * 0.645f, h * 0.725f)
        }
        drawPath(dimpleLeft, color = dimpleColor, style = dimpleStroke)
        drawPath(dimpleCenter, color = dimpleColor, style = dimpleStroke)
        drawPath(dimpleRight, color = dimpleColor, style = dimpleStroke)
        drawPath(
            path = furPath,
            color = outlineColor,
            style = Stroke(width = strokePx, join = StrokeJoin.Round)
        )

        // 4. Volumetric fluffy round cotton pom-pom (soft 11-lobe cloud, zero faceted edges).
        val pomCenter = Offset(w * 0.855f, h * 0.59f)
        val pomRadius = w * 0.106f
        val pomPath = fluffyPomPomPath(pomCenter, pomRadius, lobes = 11, modulation = 0.042f)

        // Soft contact shadow tucked behind the pom-pom onto the tail/cuff edge.
        drawCircle(
            color = Color.Black.copy(alpha = if (isDark) 0.26f else 0.13f),
            radius = pomRadius * 0.96f,
            center = Offset(pomCenter.x - 1.0.dp.toPx(), pomCenter.y + 1.0.dp.toPx())
        )
        drawPath(
            path = pomPath,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFFFFF),
                    0.56f to Color(0xFFF3F6FB),
                    1.0f to Color(0xFFCFD8E6)
                ),
                center = Offset(pomCenter.x - pomRadius * 0.28f, pomCenter.y - pomRadius * 0.30f),
                radius = pomRadius * 1.48f
            )
        )
        // Tiny warm-white top puff highlight.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xC8FFFFFF), Color.Transparent),
                center = Offset(pomCenter.x - pomRadius * 0.24f, pomCenter.y - pomRadius * 0.28f),
                radius = pomRadius * 0.55f
            ),
            radius = pomRadius * 0.55f,
            center = Offset(pomCenter.x - pomRadius * 0.24f, pomCenter.y - pomRadius * 0.28f)
        )
        drawPath(
            path = pomPath,
            color = outlineColor,
            style = Stroke(width = 0.65.dp.toPx(), join = StrokeJoin.Round)
        )
    }
}

private fun fluffyPomPomPath(
    center: Offset,
    baseRadius: Float,
    lobes: Int,
    modulation: Float
): Path {
    val samples = lobes * 2
    val points = List(samples) { i ->
        val angle = (i.toDouble() / samples.toDouble()) * 2.0 * PI - PI / 2.0
        val factor = if (i % 2 == 0) 1f + modulation else 1f - modulation
        val r = baseRadius * factor
        Offset(
            x = center.x + (cos(angle) * r).toFloat(),
            y = center.y + (sin(angle) * r).toFloat()
        )
    }
    return Path().apply {
        val firstMid = Offset(
            (points.last().x + points.first().x) * 0.5f,
            (points.last().y + points.first().y) * 0.5f
        )
        moveTo(firstMid.x, firstMid.y)
        for (i in points.indices) {
            val current = points[i]
            val next = points[(i + 1) % points.size]
            val mid = Offset((current.x + next.x) * 0.5f, (current.y + next.y) * 0.5f)
            quadraticTo(current.x, current.y, mid.x, mid.y)
        }
        close()
    }
}

private fun readAnimatorDurationScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
}.getOrDefault(1f)
