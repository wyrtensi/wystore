package dev.wystore.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadForegroundInfoFactoryTest {

    @Test
    fun normalizeLabelTurnsNullEmptyAndWhitespaceIntoNull() {
        assertNull(DownloadForegroundInfoFactory.normalizeLabel(null))
        assertNull(DownloadForegroundInfoFactory.normalizeLabel(""))
        assertNull(DownloadForegroundInfoFactory.normalizeLabel("   "))
        assertNull(DownloadForegroundInfoFactory.normalizeLabel("\t\n  "))
    }

    @Test
    fun normalizeLabelTrimsNonBlankLabels() {
        assertEquals("Wy Store", DownloadForegroundInfoFactory.normalizeLabel("Wy Store"))
        assertEquals("Wy Store", DownloadForegroundInfoFactory.normalizeLabel("  Wy Store\t\n"))
    }

    @Test
    fun blankAndNullLabelsFallBackToGenericTitle() {
        listOf(null, "", "   ", "\t\n").forEach { rawLabel ->
            val title = DownloadForegroundInfoFactory.resolveContentTitle(
                label = rawLabel,
                formatWithLabel = {
                    throw AssertionError("Blank label '$rawLabel' must not format titled string")
                },
                genericTitle = { "Downloading" }
            )
            assertEquals("Downloading", title)
        }
    }

    @Test
    fun nonBlankLabelFormatsTitledStringWithTrimmedName() {
        val title = DownloadForegroundInfoFactory.resolveContentTitle(
            label = "  Telegram  ",
            formatWithLabel = { "Downloading $it" },
            genericTitle = {
                throw AssertionError("Non-blank label must not use generic title")
            }
        )
        assertEquals("Downloading Telegram", title)
    }
}
