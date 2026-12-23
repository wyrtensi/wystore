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
 * canvas whose centered 72dp viewport has an 18dp inset (`extraInsetFraction = 1/6`) on every side.
 * Expanding the layer bounds outward by `f / (1 - 2f) = 0.25` of the viewport size maps the inner
 * 72dp safe viewport edge-to-edge onto `[0..viewportWidth, 0..viewportHeight]`.
 */
object AdaptiveIconBoundsPolicy {
    /** Standard Android `AdaptiveIconDrawable.getExtraInsetFraction()` (18dp / 108dp). */
    const val STANDARD_EXTRA_INSET_FRACTION: Float = 1f / 6f

    private const val MAX_SAFE_INSET_FRACTION: Float = 0.45f

    fun fullBleedLayerBounds(
        viewportWidth: Int,
        viewportHeight: Int = viewportWidth,
        extraInsetFraction: Float = STANDARD_EXTRA_INSET_FRACTION
    ): IconLayerBounds {
        val width = viewportWidth.coerceAtLeast(1)
        val height = viewportHeight.coerceAtLeast(1)
        val clampedFraction = extraInsetFraction.coerceIn(0f, MAX_SAFE_INSET_FRACTION)
        val expansionRatio = clampedFraction / (1f - 2f * clampedFraction)
        val expandX = (width * expansionRatio).roundToInt()
        val expandY = (height * expansionRatio).roundToInt()
        return IconLayerBounds(
            left = -expandX,
            top = -expandY,
            right = width + expandX,
            bottom = height + expandY
        )
    }
}
