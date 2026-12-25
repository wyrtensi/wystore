package dev.wystore.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * RuStore returns a full ISO-8601 instant for the publication time. The app page has a "Updated"
 * row, not a timestamp row, and used to print the instant verbatim.
 */
class StoreDateFormatTest {

    @Test
    fun anIsoInstantBecomesADateWithoutTheTimePart() {
        val formatted = formatStoreDate("2026-08-26T14:58:02.517+00:00")

        assertTrue("must not keep the ISO separator: $formatted", formatted?.contains("T") != true)
        assertTrue("must not keep the clock time: $formatted", formatted?.contains(":") != true)
        assertTrue("must mention the year", formatted?.contains("2026") == true)
    }

    @Test
    fun aPlainDateIsAccepted() {
        val formatted = formatStoreDate("2026-08-26")

        assertTrue(formatted?.contains("2026") == true)
        assertTrue(formatted?.contains("T") != true)
    }

    @Test
    fun aSpaceSeparatedTimestampBecomesADateWithoutTheTimePart() {
        val formatted = formatStoreDate("2026-12-23 13:51:03.427")

        assertTrue("must not keep the clock time: $formatted", formatted?.contains(":") != true)
        assertTrue("must not keep milliseconds: $formatted", formatted?.contains("427") != true)
        assertTrue("must mention the year: $formatted", formatted?.contains("2026") == true)
    }

    /**
     * The RuStore web page prints the changelog date in Russian ("18 дек 2026"); passed through as
     * text, an English app page showed a Russian month under "What's new".
     */
    @Test
    fun aRussianWebDateFollowsTheInterfaceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            val expected = LocalDate.of(2026, 12, 18)
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            assertEquals(expected, formatStoreDate("18 дек 2026"))
            assertEquals(expected, formatStoreDate("18 дек. 2026 г."))
            assertEquals(expected, formatStoreDate("18 декабря 2026"))
            assertEquals(expected, formatStoreDate("18\u00A0дек.\u00A02026\u00A0года"))
            assertEquals(
                LocalDate.of(2026, 5, 3).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                formatStoreDate("3 мая 2026")
            )
            // Explicit locale overrides JVM default (Android < 13 in-app locale switch).
            Locale.setDefault(Locale.forLanguageTag("ru"))
            assertEquals(expected, formatStoreDate("18 дек 2026", Locale.ENGLISH))
            assertEquals("31 фев 2026", formatStoreDate("31 фев 2026", Locale.ENGLISH))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun blankInputYieldsNothingToRender() {
        assertNull(formatStoreDate(null))
        assertNull(formatStoreDate(""))
        assertNull(formatStoreDate("   "))
    }

    @Test
    fun textThatIsNotADateIsPassedThroughRatherThanDropped() {
        // Some listings carry a human phrase where the timestamp would be; losing it would be
        // worse than showing it.
        assertEquals("недавно", formatStoreDate("недавно"))
    }
}
