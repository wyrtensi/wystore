package dev.wystore.ui.components

/**
 * Pure vertical geometry specification shared by [HubHeader], [HubPageHeader], and screen bodies
 * so switching tabs (`Search`, `Updates`, `Apps`, `Settings`) never shifts the `Wy Store` eyebrow
 * or title vertically, and the gap below every header stays crisp and uniform.
 */
object HubHeaderLayoutPolicy {
    /** Padding between the status bar (or list top) and the header's first row. */
    const val TOP_PADDING_DP = 8f

    /** Bottom padding inside [HubHeader]; content containers own the exact post-header gap. */
    const val BOTTOM_PADDING_DP = 0f

    /** Bottom padding inside [HubPageHeader]; content containers own the exact post-header gap. */
    const val PAGE_HEADER_BOTTOM_PADDING_DP = 0f

    /**
     * Gap between the header container bottom and the first content block across all menus and
     * sub-screens. Tight enough to avoid dead air under Manrope's headline descender box while
     * leaving clean breathing room above cards and panels.
     */
    const val CONTENT_TOP_SPACING_DP = 8f

    /** Height of the bespoke "Wy Store" eyebrow wordmark. */
    const val WORDMARK_EYEBROW_HEIGHT_DP = 16f

    /**
     * Baseline minimum height of the eyebrow/action row so screens with a [HubHeaderPill],
     * [HubHeaderIconButton], or no trailing action (`Settings`, `Search` without GitHub) share
     * identical vertical geometry.
     */
    const val EYEBROW_ROW_MIN_HEIGHT_DP = 30f

    /** Top and bottom padding inside [HubHeaderPill]. */
    const val HEADER_PILL_VERTICAL_PADDING_DP = 6f

    /** Visual height of [HubHeaderIconButton], matching the eyebrow slot so it never pushes title. */
    const val HEADER_ICON_BUTTON_HEIGHT_DP = 30f

    /** Visual width of [HubHeaderIconButton], matching [HubHeaderPill]'s pill proportions. */
    const val HEADER_ICON_BUTTON_WIDTH_DP = 36f

    /** Gap between the eyebrow row and the title; zero because the 30dp eyebrow row already frames the 16dp wordmark. */
    const val EYEBROW_TO_TITLE_SPACING_DP = 0f

    /** Gap between a trailing-only top row (no eyebrow) and the title. */
    const val TRAILING_ONLY_TO_TITLE_SPACING_DP = 2f

    /** Gap between the title and an optional subtitle. */
    const val TITLE_TO_SUBTITLE_SPACING_DP = 2f

    /**
     * Multiplier over `labelMedium.lineHeight` covering Manrope's intrinsic vertical glyph metrics
     * at arbitrary font scales (e.g. 1.15x, 1.3x) so pill-bearing screens and trailing-less
     * screens still share the exact same eyebrow row height.
     */
    private const val PILL_TEXT_METRIC_HEADROOM = 1.05f

    /**
     * Default top-edge fade length for scrolling lists under a pinned header; never exceeds
     * [CONTENT_TOP_SPACING_DP] so the first card's top hairline is 100% opaque at scroll offset 0.
     */
    const val DEFAULT_TOP_FADE_DP = CONTENT_TOP_SPACING_DP

    /**
     * Exact minimum height (dp) of the eyebrow row for a given `labelMedium` line height in dp.
     * Applied unconditionally whenever an eyebrow is present (even when `trailing == null`).
     */
    fun eyebrowRowMinHeightDp(labelMediumLineHeightDp: Float): Float {
        val pillNaturalHeight =
            labelMediumLineHeightDp.coerceAtLeast(0f) * PILL_TEXT_METRIC_HEADROOM +
                HEADER_PILL_VERTICAL_PADDING_DP * 2f
        return maxOf(EYEBROW_ROW_MIN_HEIGHT_DP, pillNaturalHeight)
    }

    /** Exact top offset (dp from header top) of the vertically centered 16dp Wy Store wordmark. */
    fun wordmarkTopOffsetDp(labelMediumLineHeightDp: Float): Float {
        val rowHeight = eyebrowRowMinHeightDp(labelMediumLineHeightDp)
        return TOP_PADDING_DP + (rowHeight - WORDMARK_EYEBROW_HEIGHT_DP) / 2f
    }

    /** Exact top offset (dp from header top) of the title below an eyebrow row. */
    fun titleTopOffsetDp(labelMediumLineHeightDp: Float): Float =
        TOP_PADDING_DP + eyebrowRowMinHeightDp(labelMediumLineHeightDp) + EYEBROW_TO_TITLE_SPACING_DP

    /**
     * Top gap (dp) between a scrolling [HubHeader] and a sticky search surface that already carries
     * its own vertical padding ([stickySurfaceTopPaddingDp]), keeping total gap equal to
     * [CONTENT_TOP_SPACING_DP].
     */
    fun scrollingHeaderBottomGapDp(stickySurfaceTopPaddingDp: Float): Float =
        (CONTENT_TOP_SPACING_DP - stickySurfaceTopPaddingDp).coerceAtLeast(0f)
}
