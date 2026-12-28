package dev.wystore.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HubHeaderLayoutPolicyTest {

    @Test
    fun standardFontScaleUsesBaselineEyebrowRowHeight() {
        // Phone labelMedium lineHeight is 17sp (16 + step 1); pill natural height is <= 30dp.
        val rowHeight = HubHeaderLayoutPolicy.eyebrowRowMinHeightDp(labelMediumLineHeightDp = 17f)
        assertEquals(30f, rowHeight, 0.001f)
        assertEquals(15f, HubHeaderLayoutPolicy.wordmarkTopOffsetDp(17f), 0.001f)
        assertEquals(38f, HubHeaderLayoutPolicy.titleTopOffsetDp(17f), 0.001f)
    }

    @Test
    fun scaledFontsGrowEyebrowSlotUniformlyPastPillMetrics() {
        // At 1.15x, 1.3x, and 1.5x font scale, Manrope 13sp*scale has intrinsic height ~1.366*13*scale.
        val scales = listOf(1.0f, 1.15f, 1.3f, 1.5f)
        for (scale in scales) {
            val lineHeightDp = 17f * scale
            val rowHeight = HubHeaderLayoutPolicy.eyebrowRowMinHeightDp(lineHeightDp)
            val manropePillHeight = 13f * scale * 1.366f + HubHeaderLayoutPolicy.HEADER_PILL_VERTICAL_PADDING_DP * 2f
            assertTrue(
                "Eyebrow row ($rowHeight dp) must contain pill ($manropePillHeight dp) at scale $scale",
                rowHeight >= manropePillHeight
            )
            assertTrue(
                "Eyebrow row ($rowHeight dp) must contain icon button at scale $scale",
                rowHeight >= HubHeaderLayoutPolicy.HEADER_ICON_BUTTON_HEIGHT_DP
            )
            assertTrue(
                "Wordmark must stay vertically centered inside eyebrow row at scale $scale",
                HubHeaderLayoutPolicy.wordmarkTopOffsetDp(lineHeightDp) >= HubHeaderLayoutPolicy.TOP_PADDING_DP
            )
        }
    }

    @Test
    fun headerIconButtonFitsBaselineEyebrowRowWithoutExpansion() {
        assertTrue(
            HubHeaderLayoutPolicy.HEADER_ICON_BUTTON_HEIGHT_DP <= HubHeaderLayoutPolicy.EYEBROW_ROW_MIN_HEIGHT_DP
        )
        assertTrue(
            HubHeaderLayoutPolicy.HEADER_ICON_BUTTON_WIDTH_DP >= HubHeaderLayoutPolicy.HEADER_ICON_BUTTON_HEIGHT_DP
        )
    }

    @Test
    fun defaultTopFadeNeverClipsFirstCardAtRest() {
        assertTrue(
            "Fade length must not exceed content top spacing",
            HubHeaderLayoutPolicy.DEFAULT_TOP_FADE_DP <= HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP
        )
        assertEquals(0f, HubHeaderLayoutPolicy.BOTTOM_PADDING_DP, 0.001f)
        assertEquals(0f, HubHeaderLayoutPolicy.PAGE_HEADER_BOTTOM_PADDING_DP, 0.001f)
        assertTrue(HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP in 6f..12f)
    }

    @Test
    fun scrollingHeaderBottomGapMatchesUnifiedContentTopSpacing() {
        val stickySurfaceTopPadding = 6f
        val extraGap = HubHeaderLayoutPolicy.scrollingHeaderBottomGapDp(stickySurfaceTopPadding)
        assertEquals(
            HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP,
            extraGap + stickySurfaceTopPadding,
            0.001f
        )
        assertEquals(0f, HubHeaderLayoutPolicy.scrollingHeaderBottomGapDp(20f), 0.001f)
    }
}
