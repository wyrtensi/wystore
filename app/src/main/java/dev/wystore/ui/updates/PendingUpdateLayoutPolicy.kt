package dev.wystore.ui.updates

/**
 * Layout decision for a "Ready to install" row on the Updates screen.
 *
 * Keeping utility icon buttons (changelog/details and dismiss) separated from metadata tags
 * (version and source) prevents icons from wrapping onto orphan lines beneath long version names
 * on compact phones and large font scales.
 */
object PendingUpdateLayoutPolicy {

    enum class LayoutMode {
        /** Wide phone / tablet: icon, title + metadata, and trailing utility + install controls on one band. */
        SINGLE_ROW,

        /** Compact phone / enlarged font: identity + metadata on top band, dedicated action strip below. */
        TWO_BAND
    }

    fun layoutMode(isNarrowScreen: Boolean, isCompactLayout: Boolean): LayoutMode =
        if (isNarrowScreen || isCompactLayout) LayoutMode.TWO_BAND else LayoutMode.SINGLE_ROW
}
