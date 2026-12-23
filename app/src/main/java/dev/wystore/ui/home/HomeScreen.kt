package dev.wystore.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.wystore.InstallQueueItem
import dev.wystore.R
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.rowFor
import dev.wystore.ui.components.AppRow
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubRoundIconButton
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.PackageUiStateReducer
import dev.wystore.ui.components.RowAction
import dev.wystore.ui.components.RowActionPolicy
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.SectionSpacing
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.groupPosition

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    searchQuery: String = "",
    pendingUpdates: List<PendingUpdate> = emptyList(),
    featuredApps: List<StoreApp> = emptyList(),
    categories: List<StoreCategory> = emptyList(),
    catalogLoading: Boolean = false,
    catalogStale: Boolean = false,
    catalogError: String? = null,
    onSearchClick: () -> Unit = {},
    onAppClick: (String) -> Unit = {},
    onCategoryClick: (StoreCategory) -> Unit = {},
    onAllCategoriesClick: () -> Unit = {},
    categoryPreviews: Map<String, List<String>> = emptyMap(),
    onNeedCategoryPreview: (String) -> Unit = {},
    onOpenGitHub: () -> Unit = {},
    onUpdatesClick: () -> Unit = {},
    installed: List<InstalledApp> = emptyList(),
    installedLoaded: Boolean = true,
    managed: List<ManagedApp> = emptyList(),
    queue: List<InstallQueueItem> = emptyList(),
    githubPicks: List<GitHubCatalogEntry> = emptyList(),
    onGitHubPickClick: (GitHubCatalogEntry) -> Unit = {},
    onUpdateAll: () -> Unit = {},
    onRetryCatalog: () -> Unit = {},
    onInstall: (String) -> Unit = {},
    onInstallDownloaded: (String) -> Unit = {},
    /** Take the transfer slot for a queued app now, displacing whatever is running. */
    onDownloadNow: (String) -> Unit = {},
    /** Stop a running transfer and keep the bytes it has. */
    onPauseDownload: (String) -> Unit = {},
    /** Carry a paused transfer on from the bytes on disk. */
    onResumeDownload: (String) -> Unit = {},
    onConfirmUnverifiedSource: (String) -> Unit = {},
    onLaunch: (String) -> Unit = {},
    // --- Wave 2 optional enhancements (all defaulted for compatibility) ---
    /** Routes category taps directly into Search pre-filtered to that category slug. */
    onOpenCategoryInSearch: ((String) -> Unit)? = null,
    /** Optional compact settings shortcut in the brand header. */
    onOpenSettings: (() -> Unit)? = null,
    /** Optional Wy Store Library picks interleaved into curated highlights. */
    wyStorePicks: List<StoreApp> = emptyList(),
    /** Optional F-Droid picks interleaved into curated highlights. */
    fdroidPicks: List<StoreApp> = emptyList(),
    libraryEnabled: Boolean = true,
    fdroidEnabled: Boolean = true,
    /** Optional source-aware app click handler; falls back to [onAppClick]. */
    onOpenApp: ((StoreApp) -> Unit)? = null,
    /** Live update-check progress for the status strip. */
    updateCheckRunning: Boolean = false,
    updateCheckDone: Int = 0,
    updateCheckTotal: Int = 0
) {
    val configuration = LocalConfiguration.current
    val featuredColumns = HomeLayoutPolicy.featuredColumns(configuration.screenWidthDp)
    val installedPackages = remember(installed) { installed.mapTo(HashSet()) { it.packageName } }
    val liveBanner = remember(pendingUpdates, queue, updateCheckRunning, updateCheckDone, updateCheckTotal) {
        HomeStatusPolicy.resolve(
            pendingUpdates = pendingUpdates,
            queue = queue,
            updateCheckRunning = updateCheckRunning,
            updateCheckDone = updateCheckDone,
            updateCheckTotal = updateCheckTotal
        )
    }
    val highlights = remember(featuredApps, wyStorePicks, fdroidPicks, libraryEnabled, fdroidEnabled) {
        HomeHighlightsPolicy.buildHighlights(
            featuredApps = featuredApps,
            wyStorePicks = wyStorePicks,
            fdroidPicks = fdroidPicks,
            libraryEnabled = libraryEnabled,
            fdroidEnabled = fdroidEnabled,
            limit = HOME_HIGHLIGHTS_LIMIT
        )
    }

    // Transparent root so the ambient theme gradient shines through in both Light and Dark themes.
    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().fadingTopEdge(12.dp),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 6.dp,
                bottom = 24.dp + LocalBottomBarInset.current
            )
        ) {
            item(key = "home-header") {
                HubHeader(
                    title = "Wy Store",
                    subtitle = stringResource(R.string.home_tagline),
                    horizontalPadding = 0.dp,
                    insetStatusBar = false,
                    trailing = onOpenSettings?.let { openSettings ->
                        {
                            HubRoundIconButton(
                                icon = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.home_open_settings),
                                onClick = openSettings
                            )
                        }
                    },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            item(key = "home-search") {
                PersistentSearchBar(
                    query = searchQuery,
                    onSearchClick = onSearchClick,
                    modifier = Modifier.padding(bottom = if (liveBanner != null) 12.dp else SectionSpacing)
                )
            }

            // Live status strip: shown ONLY when updates, downloads, or a check are active.
            if (liveBanner != null) {
                item(key = "home-live-status") {
                    HomeLiveStatusBanner(
                        banner = liveBanner,
                        onUpdateAll = onUpdateAll,
                        onOpenUpdates = onUpdatesClick,
                        modifier = Modifier.padding(bottom = SectionSpacing)
                    )
                }
            }

            // Curated highlights across enabled catalogues.
            if (highlights.isNotEmpty()) {
                item(key = "home-highlights") {
                    HomeHighlightsCarousel(
                        apps = highlights,
                        installedPackages = installedPackages,
                        onAppClick = { app ->
                            onOpenApp?.invoke(app) ?: onAppClick(app.packageName)
                        },
                        modifier = Modifier.padding(bottom = SectionSpacing)
                    )
                }
            }

            // Visual Categories grid: tapping any tile routes straight into Search pre-filtered.
            item(key = "home-categories") {
                CategoriesSection(
                    categories = categories,
                    loading = catalogLoading,
                    onCategoryClick = onCategoryClick,
                    onAllCategoriesClick = onAllCategoriesClick,
                    previews = categoryPreviews,
                    onNeedPreview = onNeedCategoryPreview,
                    githubEnabled = githubPicks.isNotEmpty(),
                    onGitHubClick = onOpenGitHub,
                    onOpenCategoryInSearch = onOpenCategoryInSearch,
                    modifier = Modifier.padding(bottom = SectionSpacing)
                )
            }

            if (githubPicks.isNotEmpty()) {
                item(key = "home-github-picks") {
                    Column(
                        modifier = Modifier.padding(bottom = SectionSpacing),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionHeader(
                            title = stringResource(R.string.home_github_title),
                            subtitle = stringResource(R.string.home_github_hint),
                            actionLabel = stringResource(R.string.home_categories_all),
                            onActionClick = onOpenGitHub
                        )
                        val rail = remember(githubPicks) {
                            GitHubCatalog.homeRail(githubPicks, HOME_GITHUB_PICKS)
                        }
                        LazyRow(
                            modifier = Modifier.bleedToScreenEdges(),
                            contentPadding = PaddingValues(horizontal = ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(rail, key = { it.slug }) { entry ->
                                GitHubPickTile(
                                    iconUrl = entry.iconUrl,
                                    title = entry.title,
                                    summary = entry.summaryIn(LocalConfiguration.current.locales[0].language)
                                        .ifBlank { entry.repository.displayName },
                                    category = entry.categories.firstOrNull(),
                                    installed = entry.isInstalled(installedPackages, managed),
                                    onClick = { onGitHubPickClick(entry) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "home-featured-header") {
                SectionHeader(
                    title = stringResource(R.string.home_featured_title),
                    subtitle = if (catalogStale) stringResource(R.string.home_catalog_stale) else null,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            if (featuredApps.isNotEmpty()) {
                if (featuredColumns == 1) {
                    itemsIndexed(featuredApps, key = { _, app -> app.packageName }) { index, app ->
                        HomeFeaturedAppRow(
                            app = app,
                            installed = installed,
                            installedLoaded = installedLoaded,
                            managed = managed,
                            queue = queue,
                            pendingUpdates = pendingUpdates,
                            position = groupPosition(index, featuredApps.size),
                            onRowClick = { onOpenApp?.invoke(app) ?: onAppClick(app.packageName) },
                            onInstall = onInstall,
                            onInstallDownloaded = onInstallDownloaded,
                            onDownloadNow = onDownloadNow,
                            onPauseDownload = onPauseDownload,
                            onResumeDownload = onResumeDownload,
                            onConfirmUnverifiedSource = onConfirmUnverifiedSource,
                            onLaunch = onLaunch
                        )
                    }
                } else {
                    val rows = featuredApps.chunked(featuredColumns)
                    itemsIndexed(rows, key = { idx, row -> "featured-row:$idx:${row.first().packageName}" }) { rowIndex, rowApps ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (rowIndex < rows.lastIndex) 10.dp else 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowApps.forEach { app ->
                                Box(Modifier.weight(1f)) {
                                    HomeFeaturedAppRow(
                                        app = app,
                                        installed = installed,
                                        installedLoaded = installedLoaded,
                                        managed = managed,
                                        queue = queue,
                                        pendingUpdates = pendingUpdates,
                                        position = GroupPosition.SINGLE,
                                        onRowClick = { onOpenApp?.invoke(app) ?: onAppClick(app.packageName) },
                                        onInstall = onInstall,
                                        onInstallDownloaded = onInstallDownloaded,
                                        onDownloadNow = onDownloadNow,
                                        onPauseDownload = onPauseDownload,
                                        onResumeDownload = onResumeDownload,
                                        onConfirmUnverifiedSource = onConfirmUnverifiedSource,
                                        onLaunch = onLaunch
                                    )
                                }
                            }
                            repeat(featuredColumns - rowApps.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                item(key = "home-featured-empty") {
                    if (catalogLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WySpinner(size = 18.dp, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.home_catalog_loading),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.Warning,
                            title = stringResource(R.string.home_empty_featured_title),
                            message = catalogError ?: stringResource(R.string.home_catalog_unavailable),
                            actionLabel = stringResource(R.string.common_retry),
                            onActionClick = onRetryCatalog
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeFeaturedAppRow(
    app: StoreApp,
    installed: List<InstalledApp>,
    installedLoaded: Boolean,
    managed: List<ManagedApp>,
    queue: List<InstallQueueItem>,
    pendingUpdates: List<PendingUpdate>,
    position: GroupPosition,
    onRowClick: () -> Unit,
    onInstall: (String) -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onDownloadNow: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onConfirmUnverifiedSource: (String) -> Unit,
    onLaunch: (String) -> Unit
) {
    val uiState = PackageUiStateReducer.reduce(
        app = app,
        installed = installed.firstOrNull { it.packageName == app.packageName },
        managed = managed.firstOrNull { it.packageName == app.packageName },
        queueItem = queue.rowFor(app.packageName),
        pendingUpdate = pendingUpdates.firstOrNull { it.packageName == app.packageName },
        resources = LocalContext.current.resources,
        installedSnapshotReady = installedLoaded
    )
    AppRow(
        state = uiState,
        onRowClick = onRowClick,
        onPrimaryActionClick = {
            when (RowActionPolicy.actionFor(uiState.primaryAction, uiState.status.code)) {
                RowAction.Enqueue -> onInstall(app.packageName)
                RowAction.InstallDownloaded -> onInstallDownloaded(app.packageName)
                RowAction.DownloadNow -> onDownloadNow(app.packageName)
                RowAction.Pause -> onPauseDownload(app.packageName)
                RowAction.Resume -> onResumeDownload(app.packageName)
                RowAction.ConfirmSource -> onConfirmUnverifiedSource(app.packageName)
                RowAction.OpenApp -> onLaunch(app.packageName)
                RowAction.Nothing -> Unit
            }
        },
        implicitSource = "RuStore",
        groupPosition = position
    )
}

/** How many GitHub entries the Home rail shows before "All". */
private const val HOME_GITHUB_PICKS = 12

/** Maximum number of multi-source picks in the Home Highlights carousel. */
private const val HOME_HIGHLIGHTS_LIMIT = 10
