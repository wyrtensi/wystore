package dev.wystore.ui.components

import kotlin.math.roundToInt

/** Pixel bounds `[left, top, right, bottom]` for drawing an icon layer into a viewport canvas. */
data class IconLayerBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Pure geometry helper for rendering Android adaptive icons full-bleed inside rounded-square tiles.
 *
 * Android's `AdaptiveIconDrawable.draw()` clips to the device launcher's mask (often a circle),
 * leaving gaps inside our rounded-square container. Adaptive icon layers are authored on a 108dp
 * canvas around a centered 72dp visible viewport, with 18dp of extra bleed on every side.
 *
 * `AdaptiveIconDrawable.getExtraInsetFraction()` already expresses that bleed relative to the
 * visible 72dp viewport (`18dp / 72dp = 0.25f`), NOT relative to the 108dp canvas (`1/6`).
 * Expanding each side outward directly by `viewport * extraInsetFraction` gives a `1.5x` layer
 * (`1 + 2 * 0.25 = 108 / 72`) that maps the inner `[18dp..90dp]` viewport edge-to-edge onto
 * `[0..viewportWidth, 0..viewportHeight]` without cropping foreground artwork.
 */
object AdaptiveIconBoundsPolicy {
    /** Standard Android `AdaptiveIconDrawable.getExtraInsetFraction()` (`18dp / 72dp = 0.25f`). */
    const val STANDARD_EXTRA_INSET_FRACTION: Float = 0.25f

    private const val MAX_SAFE_INSET_FRACTION: Float = 0.5f

    fun fullBleedLayerBounds(
        viewportWidth: Int,
        viewportHeight: Int = viewportWidth,
        extraInsetFraction: Float = STANDARD_EXTRA_INSET_FRACTION
    ): IconLayerBounds {
        val width = viewportWidth.coerceAtLeast(1)
        val height = viewportHeight.coerceAtLeast(1)
        val clampedFraction = if (extraInsetFraction.isFinite()) {
            extraInsetFraction.coerceIn(0f, MAX_SAFE_INSET_FRACTION)
        } else {
            STANDARD_EXTRA_INSET_FRACTION
        }
        val expandX = (width * clampedFraction).roundToInt()
        val expandY = (height * clampedFraction).roundToInt()
        return IconLayerBounds(
            left = -expandX,
            top = -expandY,
            right = width + expandX,
            bottom = height + expandY
        )
    }
}
