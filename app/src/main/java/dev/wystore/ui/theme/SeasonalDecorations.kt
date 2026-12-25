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
 * Pure geometry contract for [SantaHatBadge] seated tilted over the upper-right arc of the
 * 56dp circular Settings navigation button. Kept deterministic and unit-tested so the hat
 * never encroaches on the left navigation pill gap and never clips against the right screen edge.
 */
internal object SantaHatGeometry {
    const val BADGE_WIDTH_DP = 56f
    const val BADGE_HEIGHT_DP = 46f
    const val ASPECT_RATIO = BADGE_HEIGHT_DP / BADGE_WIDTH_DP

    // Placement relative to Alignment.TopStart of the 56dp Settings circle Box.
    const val OFFSET_X_DP = 6.0f
    const val OFFSET_Y_DP = -16.5f

    // Normalized drawn bounds inside [0..1] of the 56dp x 46dp badge canvas.
    const val MIN_DRAWN_U = 0.036f
    const val POM_CENTER_U = 0.89f
    const val POM_CENTER_V = 0.835f
    const val POM_RADIUS_DP = 5.8f

    /** Leftmost drawn X in Settings-button coordinates (`x = 0` is the Settings circle left edge). */
    fun leftmostXInButtonDp(): Float = OFFSET_X_DP + MIN_DRAWN_U * BADGE_WIDTH_DP

    /** Rightmost drawn X in Settings-button coordinates (`x = 56` is the Settings circle right edge). */
    fun rightmostXInButtonDp(): Float = OFFSET_X_DP + POM_CENTER_U * BADGE_WIDTH_DP + POM_RADIUS_DP

    /** Horizontal overhang past the right edge of a [buttonSizeDp] Settings circle. */
    fun rightOverhangDp(buttonSizeDp: Float = 56f): Float =
        (rightmostXInButtonDp() - buttonSizeDp).coerceAtLeast(0f)
}

/**
 * Decorative plush 3D Santa hat worn tilted slightly to the right over the upper-right rim of
 * the circular Settings navigation button when the seasonal theme is enabled. Purely visual and
 * non-interactive.
 *
 * Tilting gently to the right leans the crown and pom-pom away from the adjacent left floating
 * navigation pill while staying comfortably inside the bar's right screen margin.
 */
@Composable
fun SantaHatBadge(
    modifier: Modifier = Modifier,
    size: Dp = SantaHatGeometry.BADGE_WIDTH_DP.dp
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val brimRimColor = if (isDark) {
        Color(0x1C000000)
    } else {
        Color(0x2E5C6C82)
    }

    // No clipPath() here: HWUI on API 28 clips concave clipPath masks against parent y >= 0,
    // which cuts off the top of the hat above the Settings circle. Every highlight, fold, and
    // shadow is shaped strictly inside its parent contour using layered paths, gradients, and
    // round-capped strokes.
    Canvas(modifier = modifier.size(width = size, height = size * SantaHatGeometry.ASPECT_RATIO)) {
        val w = this.size.width
        val h = this.size.height
        val scale = w / SantaHatGeometry.BADGE_WIDTH_DP

        // 1. Soft feathered contact shadow hugging the upper-right arc of the Settings circle.
        fun drawContactShadow(dxDp: Float, dyDp: Float, alpha: Float) {
            val sdx = dxDp * scale
            val sdy = dyDp * scale
            val shadowPath = Path().apply {
                moveTo(w * 0.08f + sdx, h * 0.52f + sdy)
                cubicTo(
                    w * 0.32f + sdx, h * 0.37f + sdy,
                    w * 0.67f + sdx, h * 0.50f + sdy,
                    w * 0.87f + sdx, h * 0.81f + sdy
                )
                cubicTo(
                    w * 0.81f + sdx, h * 0.87f + sdy,
                    w * 0.71f + sdx, h * 0.78f + sdy,
                    w * 0.56f + sdx, h * 0.63f + sdy
                )
                cubicTo(
                    w * 0.37f + sdx, h * 0.49f + sdy,
                    w * 0.19f + sdx, h * 0.53f + sdy,
                    w * 0.08f + sdx, h * 0.52f + sdy
                )
                close()
            }
            drawPath(
                path = shadowPath,
                color = Color(0xFF0C101C).copy(alpha = alpha)
            )
        }
        drawContactShadow(dxDp = -1.6f, dyDp = 3.8f, alpha = if (isDark) 0.07f else 0.045f)
        drawContactShadow(dxDp = -1.0f, dyDp = 2.4f, alpha = if (isDark) 0.15f else 0.085f)
        drawContactShadow(dxDp = -0.4f, dyDp = 1.2f, alpha = if (isDark) 0.24f else 0.135f)

        // 2. Plush 3D red velvet crown + draped right tail.
        val crownPath = Path().apply {
            moveTo(w * 0.13f, h * 0.46f)
            // Full rounded plush dome rising from behind the upper-left fur brim.
            cubicTo(
                w * 0.18f, h * 0.19f,
                w * 0.34f, h * 0.03f,
                w * 0.55f, h * 0.04f
            )
            // Top arch folding naturally into the draped outer right flank.
            cubicTo(
                w * 0.75f, h * 0.05f,
                w * 0.90f, h * 0.24f,
                w * 0.94f, h * 0.52f
            )
            // Tail end curving smoothly into the top-back of the pom-pom.
            cubicTo(
                w * 0.955f, h * 0.63f,
                w * 0.935f, h * 0.72f,
                w * 0.875f, h * 0.77f
            )
            // Bottom edge tucked behind the curved white fur brim.
            cubicTo(
                w * 0.69f, h * 0.51f,
                w * 0.37f, h * 0.36f,
                w * 0.13f, h * 0.46f
            )
            close()
        }

        // Rich velvety crimson-to-burgundy base gradient.
        drawPath(
            path = crownPath,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFEC2426),
                    0.42f to Color(0xFFCE1218),
                    0.76f to Color(0xFF9C0A12),
                    1.0f to Color(0xFF68060D)
                ),
                start = Offset(w * 0.30f, h * 0.04f),
                end = Offset(w * 0.80f, h * 0.74f)
            )
        )

        // Soft radial velvet sheen across the upper-left dome cushion (fades to transparent
        // strictly inside domeGlowPath so there is never a hard edge).
        val domeGlowPath = Path().apply {
            moveTo(w * 0.17f, h * 0.40f)
            cubicTo(
                w * 0.22f, h * 0.15f,
                w * 0.38f, h * 0.05f,
                w * 0.58f, h * 0.07f
            )
            cubicTo(
                w * 0.62f, h * 0.16f,
                w * 0.59f, h * 0.32f,
                w * 0.48f, h * 0.37f
            )
            cubicTo(
                w * 0.36f, h * 0.37f,
                w * 0.25f, h * 0.39f,
                w * 0.17f, h * 0.40f
            )
            close()
        }
        drawPath(
            path = domeGlowPath,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0x88FF7260),
                    0.52f to Color(0x42FF453A),
                    1.0f to Color.Transparent
                ),
                center = Offset(w * 0.39f, h * 0.16f),
                radius = w * 0.23f
            )
        )

        // Soft feathered drapery crease curving down from the upper arch toward the right brim.
        val foldPath = Path().apply {
            moveTo(w * 0.62f, h * 0.13f)
            cubicTo(
                w * 0.62f, h * 0.26f,
                w * 0.66f, h * 0.42f,
                w * 0.76f, h * 0.59f
            )
        }
        drawPath(
            path = foldPath,
            color = Color(0x1850040A),
            style = Stroke(width = 5.4f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = foldPath,
            color = Color(0x2A440309),
            style = Stroke(width = 3.8f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = foldPath,
            color = Color(0x4A380208),
            style = Stroke(width = 2.2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = foldPath,
            color = Color(0x602A0106),
            style = Stroke(width = 1.0f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Soft plush highlight ridge running along the folded-over outer right tail.
        val tailRidgePath = Path().apply {
            moveTo(w * 0.70f, h * 0.15f)
            cubicTo(
                w * 0.81f, h * 0.23f,
                w * 0.88f, h * 0.39f,
                w * 0.89f, h * 0.59f
            )
        }
        drawPath(
            path = tailRidgePath,
            color = Color(0x30FF4A40),
            style = Stroke(width = 4.0f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = tailRidgePath,
            color = Color(0x4EFF685C),
            style = Stroke(width = 2.0f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Subtle ambient occlusion tucked directly behind the white fur brim so the brim pops.
        val brimAoPath = Path().apply {
            moveTo(w * 0.16f, h * 0.41f)
            cubicTo(
                w * 0.38f, h * 0.30f,
                w * 0.67f, h * 0.42f,
                w * 0.85f, h * 0.71f
            )
        }
        drawPath(
            path = brimAoPath,
            color = Color(0x2C36030A),
            style = Stroke(width = 4.2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = brimAoPath,
            color = Color(0x4E36030A),
            style = Stroke(width = 2.0f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 3. Thick, plush, smoothly curved white fur brim hugging the Settings circle rim.
        val brimPath = Path().apply {
            moveTo(w * 0.04f, h * 0.495f)
            // Left rounded pillow end tucked over the upper-left curve of the circle.
            cubicTo(
                w * 0.025f, h * 0.415f,
                w * 0.105f, h * 0.335f,
                w * 0.22f, h * 0.305f
            )
            // Continuous plush upper bolster crest sweeping toward the upper-right.
            cubicTo(
                w * 0.45f, h * 0.255f,
                w * 0.72f, h * 0.41f,
                w * 0.885f, h * 0.695f
            )
            // Right rounded tip tucking snugly under the pom-pom.
            cubicTo(
                w * 0.925f, h * 0.76f,
                w * 0.88f, h * 0.845f,
                w * 0.81f, h * 0.83f
            )
            // Smooth concave underside hugging the circular button curvature.
            cubicTo(
                w * 0.725f, h * 0.81f,
                w * 0.65f, h * 0.62f,
                w * 0.48f, h * 0.525f
            )
            cubicTo(
                w * 0.33f, h * 0.445f,
                w * 0.175f, h * 0.495f,
                w * 0.105f, h * 0.545f
            )
            cubicTo(
                w * 0.065f, h * 0.565f,
                w * 0.048f, h * 0.54f,
                w * 0.04f, h * 0.495f
            )
            close()
        }

        // 3D cylindrical volume gradient perpendicular to the tilted brim.
        drawPath(
            path = brimPath,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFFFFF),
                    0.38f to Color(0xFFF7F9FD),
                    0.76f to Color(0xFFDEE6F0),
                    1.0f to Color(0xFFB6C2D2)
                ),
                start = Offset(w * 0.54f, h * 0.28f),
                end = Offset(w * 0.39f, h * 0.66f)
            )
        )

        // Soft feathered snow-white top crest sheen strictly inside the plush upper ridge.
        val brimCrestPath = Path().apply {
            moveTo(w * 0.12f, h * 0.415f)
            cubicTo(
                w * 0.34f, h * 0.31f,
                w * 0.62f, h * 0.41f,
                w * 0.80f, h * 0.68f
            )
        }
        drawPath(
            path = brimCrestPath,
            color = Color(0x58FFFFFF),
            style = Stroke(width = 4.0f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = brimCrestPath,
            color = Color(0x98FFFFFF),
            style = Stroke(width = 1.9f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Whisper-soft rim edge so white fur stays legible on Light surfaces without cartoon lines.
        drawPath(
            path = brimPath,
            color = brimRimColor,
            style = Stroke(width = 0.55f * scale, join = StrokeJoin.Round)
        )

        // 4. Plump 3D white wool pom-pom resting neatly off the right slope and brim tip.
        val pomCenter = Offset(
            x = w * SantaHatGeometry.POM_CENTER_U,
            y = h * SantaHatGeometry.POM_CENTER_V
        )
        val pomRadius = SantaHatGeometry.POM_RADIUS_DP * scale

        // Soft two-step contact shadow onto the brim tip and upper-right shoulder of the button.
        drawCircle(
            color = Color(0xFF0C101C).copy(alpha = if (isDark) 0.14f else 0.08f),
            radius = pomRadius * 1.04f,
            center = Offset(pomCenter.x - 1.4f * scale, pomCenter.y + 1.8f * scale)
        )
        drawCircle(
            color = Color(0xFF0C101C).copy(alpha = if (isDark) 0.30f else 0.16f),
            radius = pomRadius * 0.94f,
            center = Offset(pomCenter.x - 0.9f * scale, pomCenter.y + 1.0f * scale)
        )

        // Volumetric 3D sphere shading.
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFFFFF),
                    0.46f to Color(0xFFF6F8FC),
                    0.78f to Color(0xFFDCE4F0),
                    1.0f to Color(0xFFB2BED0)
                ),
                center = Offset(pomCenter.x - pomRadius * 0.28f, pomCenter.y - pomRadius * 0.30f),
                radius = pomRadius * 1.42f
            ),
            radius = pomRadius,
            center = pomCenter
        )

        // Subtle rim definition matching the brim for Light-theme contrast.
        drawCircle(
            color = brimRimColor,
            radius = pomRadius,
            center = pomCenter,
            style = Stroke(width = 0.5f * scale)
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
