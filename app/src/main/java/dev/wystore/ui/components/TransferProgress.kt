package dev.wystore.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.wystore.updates.QueuePauseReason

/** Visual presentation modes for a transfer progress bar and status indicators. */
enum class TransferVisualMode {
    /** Active download in motion: accent bar with smooth progress interpolation and gentle pulse. */
    ACTIVE_DOWNLOAD,

    /** Verifying downloaded artifacts: accent indeterminate motion. */
    VERIFYING,

    /** Explicitly paused by the user: calm muted amber bar, zero motion. */
    PAUSED_USER,

    /** Paused by network constraints (Wi-Fi / offline / metered): calm muted cool-amber bar, zero motion. */
    PAUSED_NETWORK
}

/** Pure decision logic for transfer progress bar visibility, mode, and pulse behavior. */
object TransferVisualPolicy {

    fun modeFor(
        status: StatusCode,
        pauseReason: QueuePauseReason? = null
    ): TransferVisualMode = when (status) {
        StatusCode.VERIFYING -> TransferVisualMode.VERIFYING
        StatusCode.PAUSED -> when (pauseReason) {
            QueuePauseReason.WAITING_WIFI,
            QueuePauseReason.WAITING_NETWORK,
            QueuePauseReason.METERED_NETWORK -> TransferVisualMode.PAUSED_NETWORK
            QueuePauseReason.USER, null -> TransferVisualMode.PAUSED_USER
        }
        else -> TransferVisualMode.ACTIVE_DOWNLOAD
    }

    /** Only actively running download/verifying states pulse; paused states remain calm and static. */
    fun shouldPulse(mode: TransferVisualMode): Boolean =
        mode == TransferVisualMode.ACTIVE_DOWNLOAD || mode == TransferVisualMode.VERIFYING

    fun isPaused(mode: TransferVisualMode): Boolean =
        mode == TransferVisualMode.PAUSED_USER || mode == TransferVisualMode.PAUSED_NETWORK

    /** Whether a row should show a progress bar for this state. */
    fun showsBar(status: StatusCode, progress: Float?, transferInfo: String?): Boolean =
        progress != null ||
            transferInfo != null ||
            status == StatusCode.DOWNLOADING ||
            status == StatusCode.VERIFYING

    /** Whether an app row status badge should show a gentle pulsing activity indicator. */
    fun isPulsingStatus(status: StatusCode): Boolean = when (status) {
        StatusCode.CHECKING,
        StatusCode.DOWNLOADING,
        StatusCode.VERIFYING,
        StatusCode.INSTALLING -> true
        else -> false
    }

    /** Whether an app row status badge benefits from a subtle leading status dot. */
    fun showsStatusDot(status: StatusCode): Boolean = when (status) {
        StatusCode.CHECKING,
        StatusCode.DOWNLOADING,
        StatusCode.VERIFYING,
        StatusCode.INSTALLING,
        StatusCode.PAUSED,
        StatusCode.READY_TO_INSTALL,
        StatusCode.AWAITING_UNKNOWN_SOURCES_PERMISSION,
        StatusCode.AWAITING_USER_CONFIRMATION -> true
        else -> false
    }
}

@Composable
fun TransferProgress(
    progress: Float?,
    transferInfo: String?,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    pauseReason: QueuePauseReason? = null,
    visualMode: TransferVisualMode? = null
) {
    val resolvedMode = visualMode ?: when {
        paused && pauseReason != null && pauseReason != QueuePauseReason.USER ->
            TransferVisualMode.PAUSED_NETWORK
        paused -> TransferVisualMode.PAUSED_USER
        else -> TransferVisualMode.ACTIVE_DOWNLOAD
    }
    val isPausedMode = TransferVisualPolicy.isPaused(resolvedMode)
    val isLifecycleStarted = rememberIsLifecycleStarted()
    val showSheen = resolvedMode == TransferVisualMode.ACTIVE_DOWNLOAD && isLifecycleStarted

    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f

    val targetFillColor = when (resolvedMode) {
        TransferVisualMode.ACTIVE_DOWNLOAD,
        TransferVisualMode.VERIFYING -> colors.primary
        TransferVisualMode.PAUSED_USER ->
            (StatusTone.PAUSED.color() ?: colors.tertiary).copy(alpha = if (isDark) 0.72f else 0.68f)
        TransferVisualMode.PAUSED_NETWORK ->
            (StatusTone.ASKING.color() ?: colors.secondary).copy(alpha = if (isDark) 0.70f else 0.66f)
    }
    val fillColor by animateColorAsState(
        targetValue = targetFillColor,
        animationSpec = tween(durationMillis = 220),
        label = "transferBarColor"
    )
    val trackColor by animateColorAsState(
        targetValue = if (isPausedMode) {
            colors.surfaceContainerHighest.copy(alpha = 0.75f)
        } else {
            colors.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 220),
        label = "transferTrackColor"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val barModifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)

        if (progress != null) {
            val animatedProgress by animateFloatAsState(
                targetValue = progress.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                label = "transferProgressFraction"
            )
            val sheenPhase: Float? = if (showSheen) {
                val transition = rememberInfiniteTransition(label = "transferSheen")
                val value by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1550, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "transferSheenPhase"
                )
                value
            } else {
                null
            }

            SmoothCapsuleProgressBar(
                progress = animatedProgress,
                fillColor = fillColor,
                trackColor = trackColor,
                sheenPhase = sheenPhase,
                sheenColor = Color.White.copy(alpha = if (isDark) 0.34f else 0.44f),
                modifier = barModifier
            )
        } else if (isPausedMode) {
            // Calm static muted track when paused before any byte total was reported.
            SmoothCapsuleProgressBar(
                progress = 0f,
                fillColor = fillColor,
                trackColor = trackColor,
                sheenPhase = null,
                sheenColor = Color.Transparent,
                modifier = barModifier
            )
        } else {
            WyIndeterminateBar(
                modifier = barModifier,
                height = 6.dp,
                color = fillColor,
                trackColor = trackColor
            )
        }

        AnimatedContent(
            targetState = transferInfo?.takeIf { it.isNotBlank() },
            transitionSpec = {
                fadeIn(tween(160)) togetherWith fadeOut(tween(120))
            },
            contentKey = { it != null },
            label = "transferInfoText"
        ) { info ->
            if (info != null) {
                Text(
                    text = info,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SmoothCapsuleProgressBar(
    progress: Float,
    fillColor: Color,
    trackColor: Color,
    sheenPhase: Float?,
    sheenColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped > 0f) {
            val fillWidth = (size.width * clamped).coerceAtLeast(size.height.coerceAtMost(size.width))
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        fillColor.copy(alpha = fillColor.alpha * 0.88f),
                        fillColor
                    ),
                    startX = 0f,
                    endX = fillWidth
                ),
                size = Size(fillWidth, size.height),
                cornerRadius = radius
            )
            if (sheenPhase != null && sheenColor.alpha > 0f && fillWidth > 1f) {
                val fillPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = 0f,
                            right = fillWidth,
                            bottom = size.height,
                            cornerRadius = radius
                        )
                    )
                }
                val bandWidth = (size.width * 0.34f).coerceAtLeast(size.height * 3f)
                val travelDistance = maxOf(fillWidth, size.width * 0.45f) + bandWidth
                val bandStart = -bandWidth + sheenPhase.coerceIn(0f, 1f) * travelDistance
                val bandEnd = bandStart + bandWidth
                clipPath(fillPath) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
                            startX = bandStart,
                            endX = bandEnd
                        ),
                        topLeft = Offset(bandStart, 0f),
                        size = Size(bandWidth, size.height)
                    )
                }
            }
        }
    }
}
