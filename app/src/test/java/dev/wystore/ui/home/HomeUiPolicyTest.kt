package dev.wystore.ui.home

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.DownloadProgress
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiPolicyTest {

    private fun storeApp(pkg: String, source: ManagedSource = ManagedSource.RUSTORE) = StoreApp(
        appId = null,
        packageName = pkg,
        name = pkg,
        publisher = "dev",
        categories = emptyList(),
        shortDescription = "",
        fullDescription = "",
        iconUrl = null,
        screenshots = emptyList(),
        rating = null,
        ratingCount = null,
        downloadsText = null,
        versionName = "1.0",
        versionCode = 1L,
        updatedAt = null,
        sizeBytes = 0L,
        minAndroidVersion = null,
        signatureHint = null,
        sourceVersionId = null,
        source = source
    )

    private fun pending(pkg: String) = PendingUpdate(
        packageName = pkg,
        label = pkg,
        versionName = "2.0",
        versionCode = 2L,
        filePaths = listOf("/tmp/$pkg.apk"),
        signingDigests = setOf("abc"),
        source = ManagedSource.RUSTORE
    )

    private fun queueRow(
        pkg: String,
        status: InstallQueueStatus,
        progress: DownloadProgress? = null
    ) = InstallQueueItem(
        id = pkg,
        packageName = pkg,
        label = pkg,
        status = status,
        versionName = "2.0",
        progress = progress
    )

    @Test
    fun statusBannerIsHiddenWhenIdle() {
        assertNull(
            HomeStatusPolicy.resolve(
                pendingUpdates = emptyList(),
                queue = emptyList(),
                updateCheckRunning = false
            )
        )
        // Completed/failed/canceled rows do not create home clutter.
        assertNull(
            HomeStatusPolicy.resolve(
                pendingUpdates = emptyList(),
                queue = listOf(queueRow("a", InstallQueueStatus.COMPLETE)),
                updateCheckRunning = false
            )
        )
    }

    @Test
    fun statusBannerPrioritizesUpdatesOverDownloadsOverChecking() {
        val ready = HomeStatusPolicy.resolve(
            pendingUpdates = listOf(pending("a"), pending("b")),
            queue = listOf(queueRow("c", InstallQueueStatus.DOWNLOADING)),
            updateCheckRunning = true
        )
        assertEquals(HomeBannerState.UpdatesReady(readyCount = 2, activeDownloads = 1), ready)

        val downloading = HomeStatusPolicy.resolve(
            pendingUpdates = emptyList(),
            queue = listOf(
                queueRow(
                    "c",
                    InstallQueueStatus.DOWNLOADING,
                    DownloadProgress(
                        downloadedBytes = 50,
                        totalBytes = 100,
                        artifactIndex = 1,
                        artifactCount = 1,
                        bytesPerSecond = 10
                    )
                ),
                queueRow("d", InstallQueueStatus.PAUSED)
            ),
            updateCheckRunning = true
        )
        assertTrue(downloading is HomeBannerState.DownloadsActive)
        val activeState = downloading as HomeBannerState.DownloadsActive
        assertEquals(1, activeState.activeCount)
        assertEquals(1, activeState.pausedCount)
        assertEquals("c", activeState.activeLabel)
        assertEquals(0.5f, activeState.progressFraction!!, 0.001f)

        val pausedOnly = HomeStatusPolicy.resolve(
            pendingUpdates = emptyList(),
            queue = listOf(queueRow("d", InstallQueueStatus.PAUSED)),
            updateCheckRunning = false
        )
        assertEquals(
            HomeBannerState.DownloadsActive(activeCount = 0, pausedCount = 1, activeLabel = "d", progressFraction = null),
            pausedOnly
        )

        val checking = HomeStatusPolicy.resolve(
            pendingUpdates = emptyList(),
            queue = emptyList(),
            updateCheckRunning = true,
            updateCheckDone = 3,
            updateCheckTotal = 10
        )
        assertEquals(HomeBannerState.Checking(done = 3, total = 10), checking)
    }

    @Test
    fun categoryRoutingSendsCategoriesToSearchWhenHandlerIsPresent() {
        val media = StoreCategory("wy-media", "Media")
        val github = StoreCategory(GITHUB_CATEGORY_SLUG, "GitHub")

        assertEquals(
            CategoryTapAction.OpenInSearch("wy-media"),
            HomeCategoryRouting.resolveCategoryTap(media, hasSearchCategoryHandler = true)
        )
        assertEquals(
            CategoryTapAction.OpenCategoryFallback(media),
            HomeCategoryRouting.resolveCategoryTap(media, hasSearchCategoryHandler = false)
        )
        assertEquals(
            CategoryTapAction.OpenGitHub,
            HomeCategoryRouting.resolveCategoryTap(github, hasSearchCategoryHandler = true)
        )
        assertEquals(
            CategoryTapAction.OpenInSearch(""),
            HomeCategoryRouting.resolveAllAppsTap(hasSearchCategoryHandler = true)
        )
        assertEquals(
            CategoryTapAction.OpenAllAppsFallback,
            HomeCategoryRouting.resolveAllAppsTap(hasSearchCategoryHandler = false)
        )
    }

    @Test
    fun highlightsInterleaveEnabledSourcesAndDeduplicatePackages() {
        val rustore = listOf(
            storeApp("pkg.a", ManagedSource.RUSTORE),
            storeApp("pkg.b", ManagedSource.RUSTORE)
        )
        val wyStore = listOf(
            storeApp("pkg.b", ManagedSource.WY_STORE),
            storeApp("pkg.c", ManagedSource.WY_STORE)
        )
        val fdroid = listOf(
            storeApp("pkg.d", ManagedSource.FDROID)
        )

        val combined = HomeHighlightsPolicy.buildHighlights(
            featuredApps = rustore,
            wyStorePicks = wyStore,
            fdroidPicks = fdroid,
            libraryEnabled = true,
            fdroidEnabled = true,
            limit = 10
        )
        assertEquals(listOf("pkg.a", "pkg.b", "pkg.d", "pkg.c"), combined.map { it.packageName })

        val fdroidOff = HomeHighlightsPolicy.buildHighlights(
            featuredApps = rustore,
            wyStorePicks = wyStore,
            fdroidPicks = fdroid,
            libraryEnabled = false,
            fdroidEnabled = false,
            limit = 10
        )
        assertEquals(listOf("pkg.a", "pkg.b"), fdroidOff.map { it.packageName })
    }

    @Test
    fun layoutPolicyAdaptsColumnsAcrossCompactPhoneAndTabletWidths() {
        assertEquals(2, HomeLayoutPolicy.categoryColumns(393))
        assertEquals(1, HomeLayoutPolicy.featuredColumns(393))
        assertEquals(6, HomeLayoutPolicy.homeCategoryPreviewCount(393))

        assertEquals(3, HomeLayoutPolicy.categoryColumns(600))
        assertEquals(2, HomeLayoutPolicy.featuredColumns(600))

        assertEquals(4, HomeLayoutPolicy.categoryColumns(840))
        assertEquals(2, HomeLayoutPolicy.featuredColumns(840))
        assertEquals(8, HomeLayoutPolicy.homeCategoryPreviewCount(840))
    }
}
