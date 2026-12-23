package dev.wystore.ui.home

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.isInFlight

/**
 * Live status strip shown near the top of Home ONLY when there is actionable or ongoing activity.
 * Returns null when everything is quiet so Home has zero empty-status clutter.
 */
sealed interface HomeBannerState {
    data class UpdatesReady(
        val readyCount: Int,
        val activeDownloads: Int
    ) : HomeBannerState

    data class DownloadsActive(
        val activeCount: Int,
        val pausedCount: Int,
        val activeLabel: String?,
        val progressFraction: Float?
    ) : HomeBannerState

    data class Checking(
        val done: Int,
        val total: Int
    ) : HomeBannerState
}

object HomeStatusPolicy {

    fun resolve(
        pendingUpdates: List<PendingUpdate>,
        queue: List<InstallQueueItem>,
        updateCheckRunning: Boolean = false,
        updateCheckDone: Int = 0,
        updateCheckTotal: Int = 0
    ): HomeBannerState? {
        val activeItems = queue.filter { it.status.isInFlight }
        val pausedItems = queue.filter { it.status == InstallQueueStatus.PAUSED }

        if (pendingUpdates.isNotEmpty()) {
            return HomeBannerState.UpdatesReady(
                readyCount = pendingUpdates.size,
                activeDownloads = activeItems.size
            )
        }
        if (activeItems.isNotEmpty() || pausedItems.isNotEmpty()) {
            val lead = activeItems.firstOrNull { it.status == InstallQueueStatus.DOWNLOADING }
                ?: activeItems.firstOrNull()
                ?: pausedItems.firstOrNull()
            return HomeBannerState.DownloadsActive(
                activeCount = activeItems.size,
                pausedCount = pausedItems.size,
                activeLabel = lead?.label?.takeIf { it.isNotBlank() },
                progressFraction = lead?.progress?.fraction?.coerceIn(0f, 1f)
            )
        }
        if (updateCheckRunning) {
            return HomeBannerState.Checking(
                done = updateCheckDone.coerceAtLeast(0),
                total = updateCheckTotal.coerceAtLeast(0)
            )
        }
        return null
    }
}

/** Where tapping a category card on Home or AllCategories navigates. */
sealed interface CategoryTapAction {
    data object OpenGitHub : CategoryTapAction
    data class OpenInSearch(val slug: String) : CategoryTapAction
    data class OpenCategoryFallback(val category: StoreCategory) : CategoryTapAction
    data object OpenAllAppsFallback : CategoryTapAction
}

object HomeCategoryRouting {

    /**
     * Routes category taps into Search pre-filtered to that category whenever Search category
     * routing is wired, keeping full backward compatibility with the legacy Category screen when
     * the callback is not supplied.
     */
    fun resolveCategoryTap(
        category: StoreCategory,
        hasSearchCategoryHandler: Boolean
    ): CategoryTapAction = when {
        category.slug == GITHUB_CATEGORY_SLUG -> CategoryTapAction.OpenGitHub
        hasSearchCategoryHandler -> CategoryTapAction.OpenInSearch(category.slug)
        else -> CategoryTapAction.OpenCategoryFallback(category)
    }

    fun resolveAllAppsTap(hasSearchCategoryHandler: Boolean): CategoryTapAction =
        if (hasSearchCategoryHandler) CategoryTapAction.OpenInSearch("")
        else CategoryTapAction.OpenAllAppsFallback
}

/**
 * Interleaves curated highlights across enabled catalogues (RuStore, Wy Store Library, F-Droid)
 * without duplicating packages, so Home showcases multi-source discovery cleanly.
 */
object HomeHighlightsPolicy {

    fun buildHighlights(
        featuredApps: List<StoreApp>,
        wyStorePicks: List<StoreApp> = emptyList(),
        fdroidPicks: List<StoreApp> = emptyList(),
        libraryEnabled: Boolean = true,
        fdroidEnabled: Boolean = true,
        limit: Int = 10
    ): List<StoreApp> {
        if (limit <= 0) return emptyList()
        val pools = buildList {
            if (featuredApps.isNotEmpty()) add(featuredApps.iterator())
            if (libraryEnabled && wyStorePicks.isNotEmpty()) add(wyStorePicks.iterator())
            if (fdroidEnabled && fdroidPicks.isNotEmpty()) add(fdroidPicks.iterator())
        }
        if (pools.isEmpty()) return emptyList()

        val seen = HashSet<String>()
        val result = ArrayList<StoreApp>(limit)
        var progressed = true
        while (result.size < limit && progressed) {
            progressed = false
            for (iterator in pools) {
                while (iterator.hasNext() && result.size < limit) {
                    val candidate = iterator.next()
                    if (seen.add(candidate.packageName)) {
                        result += candidate
                        progressed = true
                        break
                    }
                }
            }
        }
        return result
    }
}

/** Responsive column counts for compact phones (`sw393dp`), large phones, and tablets. */
object HomeLayoutPolicy {

    fun categoryColumns(screenWidthDp: Int): Int = when {
        screenWidthDp >= 840 -> 4
        screenWidthDp >= 600 -> 3
        else -> 2
    }

    fun featuredColumns(screenWidthDp: Int): Int =
        if (screenWidthDp >= 600) 2 else 1

    /** Number of visual category tiles shown on Home before tapping "All". */
    fun homeCategoryPreviewCount(screenWidthDp: Int): Int = when {
        screenWidthDp >= 840 -> 8
        screenWidthDp >= 600 -> 6
        else -> 6
    }
}
