package dev.wystore.ui.tv

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.ui.components.StatusCode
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
    fun `tv active queue and badge count ignore canceled and superseded cross-source failed rows`() {
        val packages = TvPackageContext(
            installed = emptyList(),
            managed = emptyList(),
            queue = listOf(
                InstallQueueItem(
                    id = "wish-wy-cancel",
                    packageName = "com.contextlogic.wish",
                    label = "Wish",
                    status = InstallQueueStatus.CANCELED,
                    source = ManagedSource.WY_STORE,
                    updatedAt = 2_000L
                ),
                InstallQueueItem(
                    id = "wish-ru-fail",
                    packageName = "com.contextlogic.wish",
                    label = "Wish",
                    status = InstallQueueStatus.FAILED,
                    source = ManagedSource.RUSTORE,
                    updatedAt = 1_000L
                )
            ),
            pendingUpdates = emptyList()
        )

        assertTrue(packages.activeQueue.isEmpty())
        val summary = TvUpdateSummaryPolicy.summarize(packages)
        assertEquals(0, summary.failedCount)
        assertEquals(0, summary.totalBadgeCount)
        assertFalse(summary.hasAttention)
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

    @Test
    fun `focus motion policy stays restrained and non-blinking across roles`() {
        TvFocusRole.entries.forEach { role ->
            assertEquals(1f, TvFocusMotionPolicy.scaleFor(role, focused = false), 0.0001f)
            val focusedScale = TvFocusMotionPolicy.scaleFor(role, focused = true)
            assertTrue("Scale for $role must stay in [1.0, 1.05]", focusedScale in 1.0f..1.05f)
        }
        assertEquals(1f, TvFocusMotionPolicy.scaleFor(TvFocusRole.GROUP_ROW, focused = true), 0.0001f)
        assertEquals(TvFocusMotionPolicy.REST_BORDER_DP, TvFocusMotionPolicy.borderWidthDp(focused = false), 0.0001f)
        assertEquals(0f, TvFocusMotionPolicy.borderWidthDp(focused = false, hasRestBorder = false), 0.0001f)
        assertEquals(TvFocusMotionPolicy.FOCUSED_BORDER_DP, TvFocusMotionPolicy.borderWidthDp(focused = true), 0.0001f)
        assertEquals(0f, TvFocusMotionPolicy.veilAlpha(isDark = true, focused = false, pressed = false), 0.0001f)
        assertTrue(TvFocusMotionPolicy.veilAlpha(isDark = true, focused = true, pressed = false) in 0.01f..0.12f)
        assertTrue(TvFocusMotionPolicy.SETTINGS_FOCUSED_ALPHA <= 0.22f)
        val settingsVeil = TvFocusMotionPolicy.settingsTactileVeilSpec()
        assertEquals(TvFocusMotionPolicy.SETTINGS_FOCUSED_ALPHA, settingsVeil.focusedAlpha, 0.0001f)
        assertEquals(TvFocusMotionPolicy.SETTINGS_PRESSED_ALPHA, settingsVeil.pressedAlpha, 0.0001f)
        assertTrue(TvFocusMotionPolicy.glowAlpha(isDark = true) <= 0.20f)
        assertTrue(TvFocusMotionPolicy.glowAlpha(isDark = false) <= 0.15f)
    }

    @Test
    fun `card opening policy captures preview and clears cleanly once details load or fail`() {
        val storeApp = StoreApp(
            appId = 1L,
            packageName = "app.example.tv",
            name = "  ",
            publisher = "Example Dev",
            categories = listOf("entertainment·tools"),
            shortDescription = "",
            fullDescription = "",
            iconUrl = "https://example.com/icon.png",
            screenshots = emptyList(),
            rating = 4.8,
            ratingCount = 120,
            downloadsText = null,
            versionName = "1.0",
            versionCode = 1L,
            updatedAt = null,
            sizeBytes = 1024L,
            minAndroidVersion = "8.0",
            signatureHint = null,
            sourceVersionId = null,
            source = ManagedSource.RUSTORE
        )
        val fromStore = TvCardOpeningPolicy.fromStoreApp(storeApp, forPhone = true)
        assertEquals("app.example.tv", fromStore.packageName)
        assertEquals("app.example.tv", fromStore.name)
        assertEquals("entertainment", fromStore.category)
        assertTrue(fromStore.forPhone)

        val managed = ManagedApp(
            packageName = "app.example.managed",
            label = "Managed TV",
            pinnedDigests = emptySet(),
            source = ManagedSource.WY_STORE
        )
        val fromManaged = TvCardOpeningPolicy.fromManagedApp(managed, iconUrl = "https://example.com/m.png")
        assertEquals("Managed TV", fromManaged.name)
        assertEquals(ManagedSource.WY_STORE, fromManaged.source)
        assertEquals("https://example.com/m.png", fromManaged.iconUrl)

        assertTrue(
            TvCardOpeningPolicy.shouldShowLoadingCard(
                preview = fromStore,
                detailsLoading = true,
                hasSelectedApp = false,
                hasGitHubPage = false
            )
        )
        assertFalse(
            TvCardOpeningPolicy.shouldShowLoadingCard(
                preview = fromStore,
                detailsLoading = true,
                hasSelectedApp = true,
                hasGitHubPage = false
            )
        )
        assertFalse(
            TvCardOpeningPolicy.shouldShowLoadingCard(
                preview = fromStore,
                detailsLoading = false,
                hasSelectedApp = false,
                hasGitHubPage = false
            )
        )
        assertEquals(
            fromStore,
            TvCardOpeningPolicy.resolveRetainedPreview(
                current = fromStore,
                detailsLoading = true,
                hasSelectedApp = false,
                hasGitHubPage = false
            )
        )
        assertNull(
            TvCardOpeningPolicy.resolveRetainedPreview(
                current = fromStore,
                detailsLoading = true,
                hasSelectedApp = true,
                hasGitHubPage = false
            )
        )
        assertNull(
            TvCardOpeningPolicy.resolveRetainedPreview(
                current = fromStore,
                detailsLoading = false,
                hasSelectedApp = false,
                hasGitHubPage = false
            )
        )
    }

    @Test
    fun `nav bar policy separates three primary capsule tabs from circular settings button`() {
        assertTrue(TvNavBarPolicy.isPrimaryTab(0))
        assertTrue(TvNavBarPolicy.isPrimaryTab(1))
        assertTrue(TvNavBarPolicy.isPrimaryTab(2))
        assertFalse(TvNavBarPolicy.isPrimaryTab(3))
        assertEquals(0, TvNavBarPolicy.selectedPrimaryIndex(0))
        assertEquals(2, TvNavBarPolicy.selectedPrimaryIndex(2))
        assertNull(TvNavBarPolicy.selectedPrimaryIndex(TvNavBarPolicy.SETTINGS_ORDINAL))
        assertTrue(TvNavBarPolicy.isSettingsSelected(TvNavBarPolicy.SETTINGS_ORDINAL))
        assertFalse(TvNavBarPolicy.isSettingsSelected(1))
        assertFalse(TvNavBarPolicy.shouldSelectSettingsOnFocus(currentOrdinal = 0, navBarReady = false))
        assertFalse(TvNavBarPolicy.shouldSelectSettingsOnFocus(currentOrdinal = TvNavBarPolicy.SETTINGS_ORDINAL, navBarReady = false))
        assertFalse(TvNavBarPolicy.shouldSelectSettingsOnFocus(currentOrdinal = TvNavBarPolicy.SETTINGS_ORDINAL, navBarReady = true))
        assertTrue(TvNavBarPolicy.shouldSelectSettingsOnFocus(currentOrdinal = 0, navBarReady = true))
        assertTrue(TvNavBarPolicy.shouldSelectSettingsOnFocus(currentOrdinal = 2, navBarReady = true))
    }

    @Test
    fun `tv card status policy uses concise labels for ready-to-install and installed chips`() {
        assertEquals(R.string.tv_status_ready, TvCardStatusPolicy.compactStringRes(StatusCode.READY_TO_INSTALL))
        assertEquals(R.string.tv_details_installed, TvCardStatusPolicy.compactStringRes(StatusCode.INSTALLED))
        assertNull(TvCardStatusPolicy.compactStringRes(StatusCode.DOWNLOADING))
        assertNull(TvCardStatusPolicy.compactStringRes(StatusCode.QUEUED))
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
