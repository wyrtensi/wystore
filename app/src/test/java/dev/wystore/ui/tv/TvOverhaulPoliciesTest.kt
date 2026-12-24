package dev.wystore.ui.tv

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.ui.library.LibraryInstallerFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvOverhaulPoliciesTest {

    @Test
    fun `update summary deduplicates active ready paused and completed queue rows`() {
        val packages = TvPackageContext(
            installed = emptyList(),
            managed = emptyList(),
            queue = listOf(
                InstallQueueItem(id = "1", packageName = "pkg.dl", label = "DL", status = InstallQueueStatus.DOWNLOADING),
                InstallQueueItem(id = "2", packageName = "pkg.pause", label = "P", status = InstallQueueStatus.PAUSED),
                InstallQueueItem(id = "3", packageName = "pkg.ready", label = "R", status = InstallQueueStatus.READY),
                InstallQueueItem(id = "4", packageName = "pkg.fail", label = "F", status = InstallQueueStatus.FAILED),
                InstallQueueItem(id = "5", packageName = "pkg.done", label = "Done", status = InstallQueueStatus.COMPLETE),
                InstallQueueItem(id = "6", packageName = "pkg.cancel", label = "Cancel", status = InstallQueueStatus.CANCELED)
            ),
            pendingUpdates = listOf(
                PendingUpdate(
                    packageName = "pkg.ready",
                    label = "R",
                    versionName = "2.0",
                    versionCode = 2,
                    filePaths = emptyList(),
                    signingDigests = emptySet(),
                    source = ManagedSource.RUSTORE
                ),
                PendingUpdate(
                    packageName = "pkg.pending",
                    label = "Pending",
                    versionName = "3.0",
                    versionCode = 3,
                    filePaths = emptyList(),
                    signingDigests = emptySet(),
                    source = ManagedSource.FDROID
                )
            )
        )

        val summary = TvUpdateSummaryPolicy.summarize(packages)
        assertEquals(1, summary.activeTransferCount)
        assertEquals(2, summary.readyCount)
        assertEquals(1, summary.pausedCount)
        assertEquals(1, summary.failedCount)
        assertEquals(5, summary.totalBadgeCount)
        assertTrue(summary.hasAttention)
    }

    @Test
    fun `badge count formatting caps large counts and omits zero`() {
        assertNull(TvUpdateSummaryPolicy.formatBadgeCount(0))
        assertNull(TvUpdateSummaryPolicy.formatBadgeCount(-2))
        assertEquals("1", TvUpdateSummaryPolicy.formatBadgeCount(1))
        assertEquals("99", TvUpdateSummaryPolicy.formatBadgeCount(99))
        assertEquals("99+", TvUpdateSummaryPolicy.formatBadgeCount(100))
    }

    @Test
    fun `search filter policy shows only enabled sources and falls back to all`() {
        val allEnabled = TvSearchFilterPolicy.availableFilters(
            libraryEnabled = true,
            githubEnabled = true,
            fdroidEnabled = true
        )
        assertEquals(
            listOf(
                TvSearchSourceFilter.ALL,
                TvSearchSourceFilter.RUSTORE,
                TvSearchSourceFilter.WY_STORE,
                TvSearchSourceFilter.GITHUB,
                TvSearchSourceFilter.FDROID
            ),
            allEnabled
        )

        val reduced = TvSearchFilterPolicy.availableFilters(
            libraryEnabled = false,
            githubEnabled = true,
            fdroidEnabled = false
        )
        assertEquals(
            listOf(
                TvSearchSourceFilter.ALL,
                TvSearchSourceFilter.RUSTORE,
                TvSearchSourceFilter.GITHUB
            ),
            reduced
        )
        assertEquals(
            TvSearchSourceFilter.ALL,
            TvSearchFilterPolicy.resolveActive(TvSearchSourceFilter.FDROID, reduced)
        )
        assertEquals(
            TvSearchSourceFilter.GITHUB,
            TvSearchFilterPolicy.resolveActive(TvSearchSourceFilter.GITHUB, reduced)
        )
        assertTrue(TvSearchFilterPolicy.includesFDroid(TvSearchSourceFilter.ALL, fdroidEnabled = true))
        assertFalse(TvSearchFilterPolicy.includesFDroid(TvSearchSourceFilter.RUSTORE, fdroidEnabled = true))
        assertFalse(TvSearchFilterPolicy.includesFDroid(TvSearchSourceFilter.FDROID, fdroidEnabled = false))
    }

    @Test
    fun `installer filter policy detects only stores present on tv in priority order`() {
        val managed = listOf(
            ManagedApp(packageName = "pkg.play", label = "PlayApp", pinnedDigests = emptySet(), source = ManagedSource.RUSTORE),
            ManagedApp(packageName = "pkg.wy", label = "WyApp", pinnedDigests = emptySet(), source = ManagedSource.RUSTORE),
            ManagedApp(packageName = "pkg.fdroid", label = "FDroidApp", pinnedDigests = emptySet(), source = ManagedSource.FDROID),
            ManagedApp(packageName = "pkg.manual", label = "ManualApp", pinnedDigests = emptySet(), source = ManagedSource.GITHUB),
            ManagedApp(packageName = "pkg.missing", label = "RemovedApp", pinnedDigests = emptySet(), source = ManagedSource.RUSTORE)
        )
        val installed = mapOf(
            "pkg.play" to installedApp("pkg.play", installer = "com.android.vending", source = InstallSource.GOOGLE_PLAY),
            "pkg.wy" to installedApp("pkg.wy", installer = "app.wystore", source = InstallSource.WY_STORE),
            "pkg.fdroid" to installedApp("pkg.fdroid", installer = "org.fdroid.fdroid", source = InstallSource.OTHER),
            "pkg.manual" to installedApp("pkg.manual", installer = "com.android.packageinstaller", source = InstallSource.OTHER)
        )

        val filters = TvInstallerFilterPolicy.availableFilters(managed, installed)
        assertEquals(
            listOf(
                LibraryInstallerFilter.All,
                LibraryInstallerFilter.WyStore,
                LibraryInstallerFilter.GooglePlay,
                LibraryInstallerFilter.FDroid,
                LibraryInstallerFilter.Manual
            ),
            filters
        )
        assertTrue(TvInstallerFilterPolicy.matches(installed["pkg.play"], LibraryInstallerFilter.GooglePlay))
        assertFalse(TvInstallerFilterPolicy.matches(installed["pkg.wy"], LibraryInstallerFilter.GooglePlay))
        assertTrue(TvInstallerFilterPolicy.matches(null, LibraryInstallerFilter.All))
        assertFalse(TvInstallerFilterPolicy.matches(null, LibraryInstallerFilter.Manual))
        assertEquals(
            LibraryInstallerFilter.All,
            TvInstallerFilterPolicy.resolveActive(LibraryInstallerFilter.RuStore, filters)
        )
    }

    @Test
    fun `changelog subtitle policy omits dangling separators when version or date missing`() {
        assertEquals(
            "Version 2.1 · 15 Apr 2026",
            TvChangelogSubtitlePolicy.format("2.1", "15 Apr 2026") { "Version $it" }
        )
        assertEquals(
            "Version 2.1",
            TvChangelogSubtitlePolicy.format("2.1", null) { "Version $it" }
        )
        assertEquals(
            "15 Apr 2026",
            TvChangelogSubtitlePolicy.format("  ", "15 Apr 2026") { "Version $it" }
        )
        assertNull(TvChangelogSubtitlePolicy.format(null, " ") { "Version $it" })
    }

    @Test
    fun `transfer meta policy formats size speed and eta cleanly`() {
        assertEquals(
            "12.0 MB / 48.0 MB · 4.0 MB/s · ~9 s left",
            TvTransferMetaPolicy.format("12.0 MB", "48.0 MB", "4.0 MB/s", "~9 s left")
        )
        assertEquals(
            "12.0 MB / 48.0 MB",
            TvTransferMetaPolicy.format("12.0 MB", "48.0 MB", null, " ")
        )
    }

    private fun installedApp(
        pkg: String,
        installer: String?,
        source: InstallSource
    ) = InstalledApp(
        packageName = pkg,
        label = pkg,
        versionName = "1.0",
        versionCode = 1,
        lastUpdateTime = 0L,
        source = source,
        signingDigests = emptySet(),
        installerPackageName = installer
    )
}
