package dev.wystore.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Ambient multi-stop background tokens derived from the active surface and accent color.
 *
 * Keeps a calm neutral base so cards and text maintain full legibility in both Light and Dark
 * themes, while softly lifting the top edge and adding gentle radial depth from the chosen accent.
 */
@Immutable
data class WyStoreBackgroundTokens(
    val base: Color,
    val topStop: Color,
    val middleStop: Color,
    val bottomStop: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val isDark: Boolean
) {
    companion object {
        val DefaultDark: WyStoreBackgroundTokens = resolve(
            surface = Color(0xFF15161A),
            accent = Color(0xFFCF4A1A),
            isDark = true,
            hubStyle = true
        )

        val DefaultLight: WyStoreBackgroundTokens = resolve(
            surface = Color(0xFFF7F6F4),
            accent = Color(0xFFCF4A1A),
            isDark = false,
            hubStyle = true
        )

        /**
         * Resolves subtle multi-stop vertical tones and corner ambient washes for [surface] and
         * [accent]. Blends stay restrained so text on background retains high contrast and cards
         * remain clearly separated from the page.
         */
        fun resolve(
            surface: Color,
            accent: Color,
            isDark: Boolean = surface.luminance() < 0.5f,
            hubStyle: Boolean = true
        ): WyStoreBackgroundTokens {
            return if (isDark) {
                val topMix = if (hubStyle) 0.065f else 0.045f
                val midMix = if (hubStyle) 0.018f else 0.012f
                val bottomAnchor = lerp(surface, Color.Black, if (hubStyle) 0.16f else 0.10f)
                WyStoreBackgroundTokens(
                    base = surface,
                    topStop = lerp(surface, accent, topMix),
                    middleStop = lerp(surface, accent, midMix),
                    bottomStop = bottomAnchor,
                    primaryGlow = accent.copy(alpha = if (hubStyle) 0.12f else 0.08f),
                    secondaryGlow = accent.copy(alpha = if (hubStyle) 0.06f else 0.04f),
                    isDark = true
                )
            } else {
                val topMix = if (hubStyle) 0.055f else 0.040f
                val midMix = if (hubStyle) 0.014f else 0.010f
                val bottomShade = lerp(surface, Color(0xFFE7E3DD), if (hubStyle) 0.30f else 0.18f)
                WyStoreBackgroundTokens(
                    base = surface,
                    topStop = lerp(surface, accent, topMix),
                    middleStop = lerp(surface, accent, midMix),
                    bottomStop = lerp(bottomShade, accent, 0.018f),
                    primaryGlow = accent.copy(alpha = if (hubStyle) 0.09f else 0.06f),
                    secondaryGlow = accent.copy(alpha = if (hubStyle) 0.045f else 0.03f),
                    isDark = false
                )
            }
        }
    }
}

val LocalWyStoreBackground = staticCompositionLocalOf { WyStoreBackgroundTokens.DefaultDark }

/**
 * Draws the Wy Store multi-stop ambient background behind a surface or root container.
 *
 * Uses [drawBehind] so screens and `WyStoreRoot` can apply the gradient with zero extra layout
 * passes. Pair with `Scaffold(containerColor = Color.Transparent)` when layering over a root host.
 */
@Composable
fun Modifier.wyStoreGradientBackground(
    tokens: WyStoreBackgroundTokens = LocalWyStoreBackground.current
): Modifier = drawBehind {
    val width = size.width.coerceAtLeast(1f)
    val height = size.height.coerceAtLeast(1f)

    // Multi-stop vertical base canvas.
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to tokens.topStop,
                0.42f to tokens.middleStop,
                1.0f to tokens.bottomStop
            ),
            startY = 0f,
            endY = height
        )
    )

    // Soft upper-start atmospheric wash from the active accent.
    val topRadius = maxOf(width * 0.95f, height * 0.42f)
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to tokens.primaryGlow,
                0.55f to tokens.primaryGlow.copy(alpha = tokens.primaryGlow.alpha * 0.32f),
                1.0f to Color.Transparent
            ),
            center = Offset(width * 0.14f, height * 0.04f),
            radius = topRadius
        )
    )

    // Subtle counter-balanced glow near the lower-end corner to anchor floating chrome.
    val bottomRadius = maxOf(width * 0.85f, height * 0.36f)
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to tokens.secondaryGlow,
                0.55f to tokens.secondaryGlow.copy(alpha = tokens.secondaryGlow.alpha * 0.30f),
                1.0f to Color.Transparent
            ),
            center = Offset(width * 0.90f, height * 0.92f),
            radius = bottomRadius
        )
    )
}

/** Convenience container applying [wyStoreGradientBackground] for root hosts and full-screen flows. */
@Composable
fun WyStoreGradientBackground(
    modifier: Modifier = Modifier,
    tokens: WyStoreBackgroundTokens = LocalWyStoreBackground.current,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    // Provide onBackground so transparent Scaffolds and non-Surface containers inherit legible
    // text color in Dark theme instead of falling back to Compose's default Color.Black.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(
            modifier = modifier.wyStoreGradientBackground(tokens),
            contentAlignment = contentAlignment,
            content = content
        )
    }
}
