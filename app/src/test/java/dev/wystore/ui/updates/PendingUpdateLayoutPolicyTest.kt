package dev.wystore.ui.updates

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingUpdateLayoutPolicyTest {

    @Test
    fun narrowOrCompactPhonesAlwaysUseTwoBandLayout() {
        assertEquals(
            PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND,
            PendingUpdateLayoutPolicy.layoutMode(isNarrowScreen = true, isCompactLayout = false)
        )
        assertEquals(
            PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND,
            PendingUpdateLayoutPolicy.layoutMode(isNarrowScreen = false, isCompactLayout = true)
        )
        assertEquals(
            PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND,
            PendingUpdateLayoutPolicy.layoutMode(isNarrowScreen = true, isCompactLayout = true)
        )
    }

    @Test
    fun wideStandardScreensKeepSingleRowLayout() {
        assertEquals(
            PendingUpdateLayoutPolicy.LayoutMode.SINGLE_ROW,
            PendingUpdateLayoutPolicy.layoutMode(isNarrowScreen = false, isCompactLayout = false)
        )
    }
}
