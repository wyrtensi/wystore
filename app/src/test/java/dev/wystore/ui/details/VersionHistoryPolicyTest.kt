package dev.wystore.ui.details

import dev.wystore.data.AppChangelog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionHistoryPolicyTest {

    @Test
    fun previousVersionsSkipsCurrentVersionDeduplicatesAndTrims() {
        val current = AppChangelog(
            versionName = "2.5.0",
            publishedAt = "2026-12-20",
            notes = "Current notes"
        )
        val history = listOf(
            AppChangelog(" 2.5.0 ", "2026-12-20", "Current notes"),
            AppChangelog("2.4.1", " 2026-12-10 ", " Bug fixes "),
            AppChangelog("2.4.1", "2026-12-10", "Duplicate entry"),
            AppChangelog(null, null, "   "),
            AppChangelog("2.4.0", "2026-11-28", "New design")
        )

        val filtered = VersionHistoryPolicy.previousVersions(history, current)

        assertEquals(2, filtered.size)
        assertEquals(AppChangelog("2.4.1", "2026-12-10", "Bug fixes"), filtered[0])
        assertEquals(AppChangelog("2.4.0", "2026-11-28", "New design"), filtered[1])
    }

    @Test
    fun previousVersionsSkipsMatchingNotesWhenVersionNameMissing() {
        val current = AppChangelog(versionName = null, publishedAt = null, notes = "Minor fixes")
        val history = listOf(
            AppChangelog(null, "2026-12-20", " Minor fixes "),
            AppChangelog(null, "2026-12-01", "Earlier fixes"),
            AppChangelog(null, "2026-12-01", "Earlier fixes")
        )

        val filtered = VersionHistoryPolicy.previousVersions(history, current)

        assertEquals(1, filtered.size)
        assertEquals(AppChangelog(null, "2026-12-01", "Earlier fixes"), filtered[0])
    }

    @Test
    fun previousVersionsFallsBackToAppVersionNameToSkipCurrentEntry() {
        val current = AppChangelog(versionName = null, publishedAt = null, notes = "Current changelog")
        val history = listOf(
            AppChangelog("3.2.1", "2026-12-23 13:51:03.427", "Current changelog"),
            AppChangelog("3.2.0", "2026-12-10 09:15:00.000", "Previous changelog")
        )

        val filtered = VersionHistoryPolicy.previousVersions(
            history = history,
            current = current,
            currentVersionName = " 3.2.1 "
        )

        assertEquals(1, filtered.size)
        assertEquals(
            AppChangelog("3.2.0", "2026-12-10 09:15:00.000", "Previous changelog"),
            filtered[0]
        )
    }

    @Test
    fun previousVersionsSkipsVersionlessDuplicateNotesWhileKeepingDistinctOlderVersions() {
        val current = AppChangelog(versionName = "3.2.1", publishedAt = null, notes = "Bug fixes")
        val history = listOf(
            AppChangelog(null, "2026-12-23", "Bug fixes"),
            AppChangelog("3.2.0", "2026-12-10", "Bug fixes")
        )

        val filtered = VersionHistoryPolicy.previousVersions(history, current)

        assertEquals(1, filtered.size)
        assertEquals(AppChangelog("3.2.0", "2026-12-10", "Bug fixes"), filtered[0])
    }

    @Test
    fun shouldShowHistorySectionReflectsLoadingOrNonEmptyHistory() {
        assertFalse(VersionHistoryPolicy.shouldShowHistorySection(emptyList(), loading = false))
        assertTrue(VersionHistoryPolicy.shouldShowHistorySection(emptyList(), loading = true))
        assertTrue(
            VersionHistoryPolicy.shouldShowHistorySection(
                listOf(AppChangelog("1.0", null, "Initial")),
                loading = false
            )
        )
    }
}
