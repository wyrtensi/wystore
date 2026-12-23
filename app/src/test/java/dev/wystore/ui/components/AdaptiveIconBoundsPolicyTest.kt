package dev.wystore.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveIconBoundsPolicyTest {

    @Test
    fun androidExtraInsetFractionOfQuarterMaps100pxViewportWithoutClipping() {
        // Android's AdaptiveIconDrawable.getExtraInsetFraction() returns 0.25f (18dp / 72dp),
        // so expanding each side directly by 0.25f gives a 1.5x (150x150) canvas for a 100x100
        // tile instead of double-expanding to 2.0x and cropping the foreground artwork.
        assertEquals(0.25f, AdaptiveIconBoundsPolicy.STANDARD_EXTRA_INSET_FRACTION, 0.0001f)
        val bounds = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
            viewportWidth = 100,
            viewportHeight = 100,
            extraInsetFraction = 0.25f
        )
        assertEquals(IconLayerBounds(left = -25, top = -25, right = 125, bottom = 125), bounds)
        assertEquals(150, bounds.width)
        assertEquals(150, bounds.height)
    }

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
    fun clampsNonPositiveViewportAndExtremeOrNonFiniteInsetFractions() {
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
        // Clamped to 0.50 -> expand = 50 on each side.
        assertEquals(IconLayerBounds(left = -50, top = -50, right = 150, bottom = 150), extremeInset)

        val nanInset = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
            viewportWidth = 100,
            extraInsetFraction = Float.NaN
        )
        assertEquals(IconLayerBounds(left = -25, top = -25, right = 125, bottom = 125), nanInset)
    }
}
