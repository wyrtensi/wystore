package dev.wystore.ui.tv

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.updates.RecentUpdateEntry
import dev.wystore.ui.updates.RecentUpdatesPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRecentUpdatesTest {

    private val now = 1_798_230_000_000L

    private fun installed(
        pkg: String,
        label: String,
        updatedAt: Long,
        version: String = "1.0"
    ) = InstalledApp(
        packageName = pkg,
        label = label,
        versionName = version,
        versionCode = 10L,
        lastUpdateTime = updatedAt,
        source = InstallSource.OTHER,
        signingDigests = setOf("abc")
    )

    private fun managed(
        pkg: String,
        label: String,
        source: ManagedSource = ManagedSource.RUSTORE
    ) = ManagedApp(
        packageName = pkg,
        label = label,
        pinnedDigests = setOf("abc"),
        source = source
    )

    @Test
    fun `select delegates to RecentUpdatesPolicy with completed queue metadata and self update`() {
        val repo = GitHubRepository(owner = "org", name = "tool")
        val packages = TvPackageContext(
            installed = listOf(
                installed("pkg.managed", "Managed App", now - 2L * 60 * 60 * 1000, "2.1"),
                installed("pkg.completed", "Completed App", now - 30L * 60 * 1000, "3.0"),
                installed("pkg.failed", "Failed Only", now - 10L * 60 * 1000, "1.0"),
                installed("pkg.old", "Expired App", now - RecentUpdatesPolicy.WINDOW_MILLIS - 1L, "1.0")
            ),
            managed = listOf(
                managed("pkg.managed", "Managed App", ManagedSource.FDROID),
                managed("pkg.old", "Expired App", ManagedSource.RUSTORE)
            ),
            queue = listOf(
                InstallQueueItem(
                    id = "done-gh",
                    packageName = "pkg.completed",
                    label = "Completed App",
                    status = InstallQueueStatus.COMPLETE,
                    source = ManagedSource.GITHUB,
                    githubRepository = repo,
                    updatedAt = 200L
                ),
                InstallQueueItem(
                    id = "failed-row",
                    packageName = "pkg.failed",
                    label = "Failed Only",
                    status = InstallQueueStatus.FAILED,
                    source = ManagedSource.RUSTORE,
                    updatedAt = 300L
                )
            ),
            pendingUpdates = emptyList()
        )
        val selfApp = installed("dev.wystore", "Wy Store", now - 60L * 60 * 1000, "0.9.0")

        val entries = TvRecentUpdatesPolicy.select(
            packages = packages,
            selfInstalledApp = selfApp,
            nowMillis = now,
            ownPackageName = "dev.wystore"
        )

        assertEquals(listOf("pkg.completed", "dev.wystore", "pkg.managed"), entries.map { it.packageName })
        assertEquals(ManagedSource.GITHUB, entries[0].source)
        assertEquals(repo, entries[0].githubRepository)
        assertEquals(ManagedSource.FDROID, entries[2].source)
    }

    @Test
    fun `completedMeta prefers newest completed row by updatedAt`() {
        val queue = listOf(
            InstallQueueItem(
                id = "older",
                packageName = "pkg.app",
                label = "App",
                status = InstallQueueStatus.COMPLETE,
                source = ManagedSource.RUSTORE,
                updatedAt = 100L
            ),
            InstallQueueItem(
                id = "canceled",
                packageName = "pkg.app",
                label = "App",
                status = InstallQueueStatus.CANCELED,
                source = ManagedSource.FDROID,
                updatedAt = 500L
            ),
            InstallQueueItem(
                id = "newer",
                packageName = "pkg.app",
                label = "App",
                status = InstallQueueStatus.COMPLETE,
                source = ManagedSource.WY_STORE,
                updatedAt = 300L
            )
        )

        val meta = TvRecentUpdatesPolicy.completedMeta(queue)
        assertEquals(ManagedSource.WY_STORE, meta["pkg.app"]?.first)
        assertNull(meta["pkg.app"]?.second)
    }

    @Test
    fun `canOpenDetails disables navigation for self update only`() {
        val selfEntry = RecentUpdateEntry(
            installedApp = installed("dev.wystore", "Wy Store", now - 1_000L),
            packageName = "dev.wystore",
            label = "Wy Store",
            versionName = "0.9.0",
            updatedAtMillis = now - 1_000L,
            source = null,
            githubRepository = null
        )
        val regularEntry = selfEntry.copy(
            installedApp = installed("pkg.regular", "Regular", now - 1_000L),
            packageName = "pkg.regular",
            label = "Regular"
        )

        assertFalse(TvRecentUpdatesPolicy.canOpenDetails(selfEntry, "dev.wystore"))
        assertTrue(TvRecentUpdatesPolicy.canOpenDetails(regularEntry, "dev.wystore"))
        assertTrue(TvRecentUpdatesPolicy.canOpenDetails(selfEntry, null))
    }

    @Test
    fun `header and item positions match grouped panel geometry`() {
        assertEquals(GroupPosition.SINGLE, TvRecentUpdatesPolicy.headerPosition(expanded = false))
        assertEquals(GroupPosition.FIRST, TvRecentUpdatesPolicy.headerPosition(expanded = true))
        assertEquals(GroupPosition.LAST, TvRecentUpdatesPolicy.itemPosition(index = 0, totalCount = 1))
        assertEquals(GroupPosition.MIDDLE, TvRecentUpdatesPolicy.itemPosition(index = 0, totalCount = 3))
        assertEquals(GroupPosition.MIDDLE, TvRecentUpdatesPolicy.itemPosition(index = 1, totalCount = 3))
        assertEquals(GroupPosition.LAST, TvRecentUpdatesPolicy.itemPosition(index = 2, totalCount = 3))
    }

    @Test
    fun `openingPreview returns store preview and omits preview for GitHub entries`() {
        val storeEntry = RecentUpdateEntry(
            installedApp = installed("pkg.store", "Store App", now - 1_000L),
            packageName = "pkg.store",
            label = "",
            versionName = "1.2",
            updatedAtMillis = now - 1_000L,
            source = ManagedSource.WY_STORE,
            githubRepository = null
        )
        val preview = TvRecentUpdatesPolicy.openingPreview(storeEntry, "https://example.invalid/icon.png")
        assertEquals("pkg.store", preview?.packageName)
        assertEquals("pkg.store", preview?.name)
        assertEquals("https://example.invalid/icon.png", preview?.iconUrl)
        assertEquals(ManagedSource.WY_STORE, preview?.source)

        val ghEntry = storeEntry.copy(
            source = ManagedSource.GITHUB,
            githubRepository = GitHubRepository("owner", "repo")
        )
        assertNull(TvRecentUpdatesPolicy.openingPreview(ghEntry, null))
    }
}
