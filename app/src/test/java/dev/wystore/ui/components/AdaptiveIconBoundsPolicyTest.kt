package dev.wystore.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveIconBoundsPolicyTest {

    @Test
    fun standardExtraInsetMapsInner72dpViewportToFullTile() {
        // 72dp safe zone inside 108dp layer -> 1.5x total size, 0.25x expansion on each side.
        val bounds = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(viewportWidth = 144)
        assertEquals(IconLayerBounds(left = -36, top = -36, right = 180, bottom = 180), bounds)
        assertEquals(216, bounds.width)
        assertEquals(216, bounds.height)
    }

    @Test
    fun supportsRectangularAndOddPixelViewportsSymmetrically() {
        val rect = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(viewportWidth = 100, viewportHeight = 80)
        assertEquals(IconLayerBounds(left = -25, top = -20, right = 125, bottom = 100), rect)
        assertEquals(150, rect.width)
        assertEquals(120, rect.height)

        val odd = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(viewportWidth = 110)
        assertEquals(IconLayerBounds(left = -28, top = -28, right = 138, bottom = 138), odd)
        assertEquals(-odd.left, odd.right - 110)
    }

    @Test
    fun zeroInsetLeavesBoundsUnchanged() {
        val bounds = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
            viewportWidth = 96,
            viewportHeight = 96,
            extraInsetFraction = 0f
        )
        assertEquals(IconLayerBounds(left = 0, top = 0, right = 96, bottom = 96), bounds)
    }

    @Test
    fun clampsNonPositiveViewportAndExtremeInsetFractions() {
        val tiny = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(viewportWidth = 0, viewportHeight = -5)
        assertEquals(IconLayerBounds(left = 0, top = 0, right = 1, bottom = 1), tiny)

        val negativeInset = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
            viewportWidth = 64,
            extraInsetFraction = -0.2f
        )
        assertEquals(IconLayerBounds(left = 0, top = 0, right = 64, bottom = 64), negativeInset)

        val extremeInset = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
            viewportWidth = 100,
            extraInsetFraction = 0.9f
        )
        // Clamped to 0.45 -> 0.45 / (1 - 0.9) = 4.5 -> expand = 450
        assertEquals(IconLayerBounds(left = -450, top = -450, right = 550, bottom = 550), extremeInset)
    }
}
