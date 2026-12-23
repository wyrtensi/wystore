package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSourcesTest {

    @Test
    fun withOptionalSourcesSwitchedOffEveryChoiceSearchesRuStore() {
        // A saved optional-only choice must not search nowhere once that source is switched off.
        SearchSources.entries.forEach {
            assertEquals(
                SearchSources.RUSTORE,
                it.within(githubEnabled = false, libraryEnabled = false, fdroidEnabled = false)
            )
        }
    }

    @Test
    fun withOptionalSourcesOnTheChoiceStands() {
        SearchSources.entries.forEach {
            assertEquals(it, it.within(githubEnabled = true, libraryEnabled = true, fdroidEnabled = true))
        }
    }

    @Test
    fun withFDroidSwitchedOffFDroidFallsBackToRuStore() {
        assertEquals(SearchSources.RUSTORE, SearchSources.FDROID.within(githubEnabled = true, libraryEnabled = true, fdroidEnabled = false))
        assertEquals(SearchSources.FDROID, SearchSources.FDROID.within(githubEnabled = false, libraryEnabled = false, fdroidEnabled = true))
    }
}
