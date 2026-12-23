package dev.wystore.ui.library

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkAdoptionSummaryPolicyTest {

    private fun app(pkg: String, source: InstallSource = InstallSource.OTHER) =
        InstalledApp(pkg, pkg, "1.0", 1L, 0L, source, emptySet())

    @Test
    fun separatesGooglePlayFromNonPlayAndExcludesSelf() {
        val summary = BulkAdoptionSummaryPolicy.summarize(
            selectedApps = listOf(
                app("app.wystore", InstallSource.OTHER),
                app("com.example.sideload", InstallSource.OTHER),
                app("com.example.play", InstallSource.GOOGLE_PLAY),
                app("com.example.sideload", InstallSource.OTHER)
            ),
            sdkInt = 34,
            selfPackageName = "app.wystore"
        )

        assertEquals(2, summary.totalSelected)
        assertEquals(listOf("com.example.sideload"), summary.nonGooglePlayApps.map { it.packageName })
        assertEquals(listOf("com.example.play"), summary.googlePlayApps.map { it.packageName })
        assertTrue(summary.hasGooglePlayApps)
        assertFalse(summary.isPreAndroid14)
        assertFalse(summary.defaultIncludeGooglePlay)
        assertEquals(
            listOf("com.example.sideload"),
            summary.effectiveSelection(includeGooglePlay = false).map { it.packageName }
        )
        assertEquals(
            listOf("com.example.sideload", "com.example.play"),
            summary.effectiveSelection(includeGooglePlay = true).map { it.packageName }
        )
    }

    @Test
    fun defaultsToIncludingGooglePlayWhenOnlyGooglePlayAppsSelected() {
        val summary = BulkAdoptionSummaryPolicy.summarize(
            selectedApps = listOf(app("com.example.play", InstallSource.GOOGLE_PLAY)),
            sdkInt = 33,
            selfPackageName = "app.wystore"
        )

        assertTrue(summary.isPreAndroid14)
        assertTrue(summary.defaultIncludeGooglePlay)
        assertEquals(
            listOf("com.example.play"),
            summary.effectiveSelection(includeGooglePlay = true).map { it.packageName }
        )
    }
}
