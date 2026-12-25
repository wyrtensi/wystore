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
 * Decorative Santa hat seated squarely across the top crown of the circular Settings navigation
 * button when the seasonal theme is enabled. Purely visual and non-interactive.
 */
@Composable
fun SantaHatBadge(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val outlineColor = if (isDark) {
        Color(0x38000000)
    } else {
        Color(0x3A242C36)
    }

    Canvas(modifier = modifier.size(width = size, height = size * 0.72f)) {
        val w = this.size.width
        val h = this.size.height

        // Subtle curved contact shadow grounding the fur brim onto the circular button crown.
        val shadowPath = Path().apply {
            moveTo(w * 0.14f, h * 0.86f)
            cubicTo(
                w * 0.34f, h * 0.74f,
                w * 0.66f, h * 0.74f,
                w * 0.86f, h * 0.86f
            )
            cubicTo(
                w * 0.66f, h * 0.90f,
                w * 0.34f, h * 0.90f,
                w * 0.14f, h * 0.86f
            )
            close()
        }
        drawPath(
            path = shadowPath,
            color = Color.Black.copy(alpha = if (isDark) 0.32f else 0.16f)
        )

        // Upright festive red slouching crown rising from the full curved brim and gently drooping
        // right so the tip and pom-pom stay inside the badge bounds.
        val conePath = Path().apply {
            moveTo(w * 0.15f, h * 0.78f)
            cubicTo(
                w * 0.20f, h * 0.20f,
                w * 0.50f, h * 0.04f,
                w * 0.82f, h * 0.26f
            )
            cubicTo(
                w * 0.86f, h * 0.30f,
                w * 0.87f, h * 0.36f,
                w * 0.85f, h * 0.42f
            )
            cubicTo(
                w * 0.76f, h * 0.36f,
                w * 0.69f, h * 0.46f,
                w * 0.78f, h * 0.76f
            )
            cubicTo(
                w * 0.58f, h * 0.68f,
                w * 0.38f, h * 0.68f,
                w * 0.15f, h * 0.78f
            )
            close()
        }
        drawPath(
            path = conePath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFF24B47), Color(0xFFC62121)),
                start = Offset(w * 0.30f, h * 0.12f),
                end = Offset(w * 0.72f, h * 0.76f)
            )
        )

        // Subtle fold shadow crease where the slouching tip bends down on the right.
        val foldPath = Path().apply {
            moveTo(w * 0.63f, h * 0.29f)
            cubicTo(
                w * 0.71f, h * 0.34f,
                w * 0.74f, h * 0.42f,
                w * 0.72f, h * 0.50f
            )
        }
        drawPath(
            path = foldPath,
            color = Color(0x40600808),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = conePath,
            color = outlineColor,
            style = Stroke(width = 0.75.dp.toPx())
        )

        // Curved fluffy white fur brim hugging the upper circular arc of the 56dp Settings button.
        val puffCenters = listOf(
            Offset(w * 0.15f, h * 0.80f) to w * 0.095f,
            Offset(w * 0.26f, h * 0.74f) to w * 0.102f,
            Offset(w * 0.38f, h * 0.71f) to w * 0.106f,
            Offset(w * 0.50f, h * 0.70f) to w * 0.110f,
            Offset(w * 0.62f, h * 0.71f) to w * 0.106f,
            Offset(w * 0.74f, h * 0.74f) to w * 0.102f,
            Offset(w * 0.85f, h * 0.80f) to w * 0.095f
        )
        val strokePx = 0.75.dp.toPx()
        puffCenters.forEach { (center, radius) ->
            drawCircle(
                color = outlineColor,
                radius = radius + strokePx,
                center = center
            )
        }
        puffCenters.forEach { (center, radius) ->
            drawCircle(
                color = Color(0xFFF4F5F8),
                radius = radius,
                center = center
            )
        }
        puffCenters.forEach { (center, radius) ->
            drawCircle(
                color = Color(0xFFFFFFFF),
                radius = radius * 0.72f,
                center = Offset(center.x, center.y - radius * 0.18f)
            )
        }

        // Fluffy white pom-pom at the drooping right tip, kept cleanly within badge bounds.
        val pomCenter = Offset(w * 0.87f, h * 0.42f)
        val pomRadius = w * 0.102f
        drawCircle(
            color = outlineColor,
            radius = pomRadius + strokePx,
            center = pomCenter
        )
        drawCircle(
            color = Color(0xFFF4F5F8),
            radius = pomRadius,
            center = pomCenter
        )
        drawCircle(
            color = Color(0xFFFFFFFF),
            radius = pomRadius * 0.74f,
            center = Offset(pomCenter.x - pomRadius * 0.10f, pomCenter.y - pomRadius * 0.18f)
        )
    }
}

private fun readAnimatorDurationScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
}.getOrDefault(1f)
