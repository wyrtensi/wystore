package dev.wystore.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChangelogSubtitlePolicyTest {

    private val formatVersion: (String) -> String = { "Version $it" }

    @Test
    fun joinsVersionAndDateWhenBothPresent() {
        assertEquals(
            "Version 13.4.6 · 7 Dec 2026",
            ChangelogSubtitlePolicy.format("13.4.6", "7 Dec 2026", formatVersion)
        )
    }

    @Test
    fun omitsVersionPrefixWhenVersionBlankOrNull() {
        assertEquals(
            "7 Dec 2026",
            ChangelogSubtitlePolicy.format("", "7 Dec 2026", formatVersion)
        )
        assertEquals(
            "7 Dec 2026",
            ChangelogSubtitlePolicy.format("   ", "7 Dec 2026", formatVersion)
        )
        assertEquals(
            "7 Dec 2026",
            ChangelogSubtitlePolicy.format(null, "7 Dec 2026", formatVersion)
        )
    }

    @Test
    fun omitsSeparatorWhenDateBlankOrNull() {
        assertEquals(
            "Version 13.4.6",
            ChangelogSubtitlePolicy.format("13.4.6", null, formatVersion)
        )
        assertEquals(
            "Version 13.4.6",
            ChangelogSubtitlePolicy.format(" 13.4.6 ", "  ", formatVersion)
        )
    }

    @Test
    fun returnsNullWhenBothMissingOrBlank() {
        assertNull(ChangelogSubtitlePolicy.format(null, null, formatVersion))
        assertNull(ChangelogSubtitlePolicy.format("", "   ", formatVersion))
    }
}
