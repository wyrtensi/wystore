package dev.wystore.ui.tv

import dev.wystore.InstallQueueItem
import dev.wystore.data.DownloadProgress
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.color
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.sourceDisplayName
import dev.wystore.ui.components.sourceTint
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.groupPosition
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.installerShortLabel
import dev.wystore.ui.components.shortVersionName
import dev.wystore.ui.library.InstalledAppIcon
import dev.wystore.ui.library.LibraryDateFormatting
import dev.wystore.ui.library.LibraryGrouping
import dev.wystore.ui.library.LibraryInstallerFilter
import dev.wystore.ui.library.LibrarySortDirection
import dev.wystore.ui.library.LibrarySortField
import dev.wystore.ui.updates.RecentUpdateEntry
import dev.wystore.ui.updates.RecentUpdatesPolicy
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import dev.wystore.ui.components.fadingTopEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.TimeZone
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.material3.MaterialTheme as M3Theme
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedApp
import dev.wystore.selfupdate.SelfUpdateChecker
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.PackageUiState
import dev.wystore.ui.components.PackageUiStateReducer
import dev.wystore.ui.components.PrimaryAction

/**
 * Updates, the queue and the managed apps on one screen.
 *
 * The phone splits them across two tabs; on a remote every tab is more presses, and on a TV this
 * screen is also where anything waiting is found, since notifications are not shown. What needs
 * doing is at the top, the list of apps below with dynamic installer filter pills.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TvMyAppsScreen(
    packages: TvPackageContext,
    packageIcons: Map<String, String>,
    checking: Boolean,
    firstFocus: FocusRequester,
    /** False while the focus is up in the menu: arriving here must not pull it down. */
    takeFocus: Boolean,
    actions: TvPackageActions,
    onCheckUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    onCancel: (String) -> Unit,
    onCancelInstall: (String) -> Unit = {},
    onOpenManaged: (ManagedApp) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The source's notes for a waiting update: package, name and the repository a GitHub row
     * names. A row here had no way to its page, and so none to what the update brings.
     */
    onWhatsNew: (String, String, GitHubRepository?) -> Unit = { _, _, _ -> },
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {},
    selfInstalledApp: InstalledApp? = null,
    onOpenRecentUpdate: (RecentUpdateEntry) -> Unit = {}
) {
    val context = LocalContext.current
    val ownPackageName = context.packageName
    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(packages.installed, selfInstalledApp) {
        val latest = System.currentTimeMillis()
        if (latest > nowMillis) nowMillis = latest
    }
    var recentExpanded by rememberSaveable { mutableStateOf(false) }
    val recentUpdates = remember(packages, selfInstalledApp, ownPackageName, nowMillis) {
        TvRecentUpdatesPolicy.select(
            packages = packages,
            selfInstalledApp = selfInstalledApp,
            nowMillis = nowMillis,
            ownPackageName = ownPackageName
        )
    }
    val installedByPackage = remember(packages.installed) {
        packages.installed.associateBy { it.packageName }
    }
    val installerLabelResolver = remember(context) {
        val cache = HashMap<String, String?>()
        val ownPackage = context.packageName
        { pkg: String ->
            cache.getOrPut(pkg) {
                if (pkg == ownPackage) {
                    SelfUpdateChecker.APP_LABEL
                } else {
                    runCatching {
                        val info = context.packageManager.getApplicationInfo(pkg, 0)
                        context.packageManager.getApplicationLabel(info).toString()
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                }
            }
        }
    }
    var installerFilter by rememberSaveable(
        stateSaver = Saver(
            save = { it.key },
            restore = { LibraryInstallerFilter.fromKey(it) }
        )
    ) { mutableStateOf<LibraryInstallerFilter>(LibraryInstallerFilter.All) }
    var sortField by rememberSaveable { mutableStateOf(LibrarySortField.NAME) }
    var sortDirection by rememberSaveable { mutableStateOf(LibrarySortField.NAME.defaultDirection()) }

    val availableInstallers = remember(packages.managed, installedByPackage, installerLabelResolver) {
        TvInstallerFilterPolicy.availableFilters(
            managed = packages.managed,
            installedByPackage = installedByPackage,
            installerLabelResolver = installerLabelResolver
        )
    }
    val activeInstallerFilter = remember(installerFilter, availableInstallers) {
        TvInstallerFilterPolicy.resolveActive(installerFilter, availableInstallers)
    }
    LaunchedEffect(activeInstallerFilter, installerFilter) {
        if (installerFilter != activeInstallerFilter) {
            installerFilter = activeInstallerFilter
        }
    }

    val locale = dev.wystore.ui.components.activeLocale()
    val filteredManaged = remember(
        packages.managed,
        installedByPackage,
        activeInstallerFilter,
        sortField,
        sortDirection,
        installerLabelResolver,
        locale
    ) {
        packages.managed
            .filter { app ->
                TvInstallerFilterPolicy.matches(
                    installed = installedByPackage[app.packageName],
                    filter = activeInstallerFilter,
                    installerLabelResolver = installerLabelResolver
                )
            }
            .let { LibraryGrouping.sortManagedApps(it, installedByPackage, sortField, sortDirection, locale = locale) }
    }

    val active = remember(packages) { packages.activeQueue }
    val pendingOnly = remember(packages, active) {
        packages.pendingUpdates.filter { pending -> active.none { it.packageName == pending.packageName } }
    }
    val candidateKeys = active.map { "q-${it.id}" } + pendingOnly.map { "p-${it.listKey}" }
    val currentKeys by rememberUpdatedState(candidateKeys)
    val shouldTakeFocus by rememberUpdatedState(takeFocus)
    val candidateFocus = remember { mutableMapOf<String, FocusRequester>() }
    var focusedCandidate by remember { mutableStateOf<String?>(null) }
    var previousKeys by remember { mutableStateOf(candidateKeys) }
    LaunchedEffect(Unit) { if (takeFocus) runCatching { firstFocus.requestFocus() } }

    val listState = rememberLazyListState()
    LaunchedEffect(candidateKeys) {
        val removed = focusedCandidate
        if (removed != null && removed !in candidateKeys) {
            focusedCandidate = null
            val oldIndex = previousKeys.indexOf(removed)
            val target = previousKeys.drop(oldIndex + 1).firstOrNull { it in candidateKeys }
                ?: previousKeys.take(oldIndex).lastOrNull { it in candidateKeys }
                ?: candidateKeys.firstOrNull()
            if (shouldTakeFocus && target != null) {
                listState.scrollToItem(candidateKeys.indexOf(target) + 2)
                withFrameNanos { }
                if (shouldTakeFocus) candidateFocus[target]?.requestFocus()
            } else if (shouldTakeFocus) {
                listState.scrollToItem(0)
                withFrameNanos { }
                if (shouldTakeFocus) firstFocus.requestFocus()
            }
        }
        previousKeys = candidateKeys
    }
    // Back from inside the screen sends the focus up to the menu; the screen goes back to its top
    // with it, so the menu is not left above a list scrolled halfway down.
    LaunchedEffect(takeFocus) { if (!takeFocus) listState.animateScrollToItem(0) }

    LazyColumn(
        state = listState,
        // Rows scrolled up under the menu dissolve instead of ending on a hard line across a card.
        modifier = modifier.fillMaxSize().fadingTopEdge(TvTopFade),
        contentPadding = PaddingValues(
            start = TvOverscanHorizontal,
            end = TvOverscanHorizontal,
            top = TvTopFade,
            bottom = TvOverscanVertical + 48.dp
        ),
        // Rows of a group are separate items and must touch; sections keep their gap through
        // the titles' own padding.
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // The phone's opening panel: multi-tone summary icon, status tags, and primary action row.
        item(key = "header") {
            val summary = remember(packages) { TvUpdateSummaryPolicy.summarize(packages) }
            val ready = active.size + pendingOnly.size
            val activeColor = StatusTone.ACTIVE.color() ?: M3Theme.colorScheme.primary
            val readyColor = StatusTone.READY.color() ?: M3Theme.colorScheme.primary
            val pausedColor = StatusTone.PAUSED.color() ?: M3Theme.colorScheme.tertiary
            val failedColor = StatusTone.FAILED.color() ?: M3Theme.colorScheme.error
            val heroTint = when {
                summary.activeTransferCount > 0 -> activeColor
                summary.readyCount > 0 -> readyColor
                summary.pausedCount > 0 -> pausedColor
                summary.failedCount > 0 -> failedColor
                else -> M3Theme.colorScheme.outline
            }
            val iconColor = when {
                summary.activeTransferCount > 0 -> activeColor
                summary.readyCount > 0 -> readyColor
                summary.pausedCount > 0 -> pausedColor
                summary.failedCount > 0 -> failedColor
                else -> readyColor
            }
            TvGlassPanel(modifier = Modifier.padding(top = 4.dp, bottom = 8.dp), tint = heroTint) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(iconColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                summary.failedCount > 0 && summary.activeTransferCount == 0 && summary.readyCount == 0 -> Icons.Outlined.Warning
                                summary.hasAttention -> Icons.Outlined.Refresh
                                else -> Icons.Outlined.CheckCircle
                            },
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = iconColor
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (ready > 0) stringResource(R.string.updates_hero_ready, ready)
                            else stringResource(R.string.home_all_up_to_date),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            stringResource(R.string.home_background_checks),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (summary.hasAttention) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (summary.activeTransferCount > 0) {
                                HubTag(
                                    text = stringResource(R.string.home_status_downloads_active, summary.activeTransferCount),
                                    tint = activeColor,
                                    leadingDot = true
                                )
                            }
                            if (summary.readyCount > 0) {
                                HubTag(
                                    text = stringResource(R.string.home_ready_to_install_count, summary.readyCount),
                                    tint = readyColor,
                                    leadingDot = true
                                )
                            }
                            if (summary.pausedCount > 0) {
                                HubTag(
                                    text = stringResource(R.string.home_status_downloads_paused, summary.pausedCount),
                                    tint = pausedColor,
                                    leadingDot = true
                                )
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (ready > 0) {
                        TvPrimaryButton(
                            text = stringResource(R.string.home_update_all),
                            onClick = onUpdateAll,
                            modifier = Modifier.focusRequester(firstFocus)
                        )
                        TvSecondaryButton(
                            text = stringResource(if (checking) R.string.status_checking else R.string.updates_check_now),
                            onClick = onCheckUpdates,
                            enabled = !checking
                        )
                    } else {
                        TvPrimaryButton(
                            text = stringResource(if (checking) R.string.status_checking else R.string.updates_check_now),
                            onClick = onCheckUpdates,
                            enabled = !checking,
                            modifier = Modifier.focusRequester(firstFocus)
                        )
                    }
                }
            }
        }

        if (active.isNotEmpty() || pendingOnly.isNotEmpty()) {
            val readyCount = active.size + pendingOnly.size
            item(key = "ready-title") {
                TvSectionTitle(
                    stringResource(R.string.tv_row_ready),
                    Modifier.padding(top = 20.dp),
                    meta = readyCount.toString()
                )
            }
            itemsIndexed(active, key = { _, it -> "q-${it.id}" }) { index, item ->
                val state = PackageUiStateReducer.reduce(
                    queueItem = item,
                    installed = installedByPackage[item.packageName],
                    managed = packages.managed.firstOrNull { it.packageName == item.packageName },
                    pendingUpdate = packages.pendingUpdates.firstOrNull { it.packageName == item.packageName },
                    resources = context.resources
                )
                val sourceTag = sourceDisplayName(
                    (packages.managed.firstOrNull { it.packageName == item.packageName }?.source
                        ?: if (item.githubRepository != null) ManagedSource.GITHUB else ManagedSource.RUSTORE).name
                )
                HubGroupRow(position = groupPosition(index, readyCount)) {
                    TvPackageRow(
                        state = state,
                        iconUrl = packageIcons[item.packageName],
                        downloadProgress = item.progress,
                        versionTag = item.versionName?.takeIf { it.isNotBlank() }?.let { shortVersionName(it) },
                        sourceTag = sourceTag,
                        actions = actions,
                        onCancel = when {
                            item.awaitingConfirmation -> ({ onCancelInstall(item.id) })
                            item.status != InstallQueueStatus.INSTALLING -> ({ onCancel(item.id) })
                            else -> null
                        },
                        onWhatsNew = { onWhatsNew(item.packageName, item.label, item.githubRepository) },
                        focusRequester = candidateFocus.getOrPut("q-${item.id}") { FocusRequester() },
                        onFocusChanged = { focused ->
                            val key = "q-${item.id}"
                            // Removing a focused row can move focus to another row before the effect
                            // runs; retain the removed key until the intended successor is chosen.
                            if (focused && focusedCandidate?.let { it in currentKeys } != false) focusedCandidate = key
                            else if (key in currentKeys && focusedCandidate == key) focusedCandidate = null
                        }
                    )
                }
            }
            itemsIndexed(pendingOnly, key = { _, it -> "p-${it.listKey}" }) { index, pending ->
                val state = PackageUiStateReducer.reduce(
                    pendingUpdate = pending,
                    installed = installedByPackage[pending.packageName],
                    managed = packages.managed.firstOrNull { it.packageName == pending.packageName },
                    resources = context.resources
                )
                val sourceTag = sourceDisplayName(pending.source.name)
                HubGroupRow(position = groupPosition(active.size + index, readyCount)) {
                    TvPackageRow(
                        state = state,
                        iconUrl = packageIcons[pending.packageName],
                        downloadProgress = null,
                        versionTag = pending.versionName.takeIf { it.isNotBlank() }?.let { shortVersionName(it) },
                        sourceTag = sourceTag,
                        actions = actions,
                        onCancel = null,
                        onWhatsNew = { onWhatsNew(pending.packageName, pending.label, pending.githubRepository) },
                        focusRequester = candidateFocus.getOrPut("p-${pending.listKey}") { FocusRequester() },
                        onFocusChanged = { focused ->
                            val key = "p-${pending.listKey}"
                            if (focused && focusedCandidate?.let { it in currentKeys } != false) focusedCandidate = key
                            else if (key in currentKeys && focusedCandidate == key) focusedCandidate = null
                        }
                    )
                }
            }
        }

        if (recentUpdates.isNotEmpty()) {
            item(key = "recent-24h-spacer") { Spacer(Modifier.height(20.dp)) }
            item(key = "recent-24h-header") {
                TvRecentUpdatesHeaderRow(
                    count = recentUpdates.size,
                    expanded = recentExpanded,
                    onToggle = { recentExpanded = !recentExpanded }
                )
            }
            if (recentExpanded) {
                itemsIndexed(
                    items = recentUpdates,
                    key = { _, entry -> "recent-24h:${entry.packageName}" }
                ) { index, entry ->
                    TvRecentUpdateRow(
                        entry = entry,
                        position = TvRecentUpdatesPolicy.itemPosition(index, recentUpdates.size),
                        nowMillis = nowMillis,
                        canOpen = TvRecentUpdatesPolicy.canOpenDetails(entry, ownPackageName),
                        onOpen = { onOpenRecentUpdate(entry) }
                    )
                }
            }
        }

        item(key = "managed-title") {
            TvSectionTitle(
                stringResource(R.string.tv_my_apps_managed),
                Modifier.padding(top = 28.dp),
                meta = filteredManaged.size.takeIf { it > 0 }?.toString()
            )
        }
        if (packages.managed.isNotEmpty() && availableInstallers.size > 1) {
            item(key = "installer-filters") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .tvBleed()
                        .tvRowEdges(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp + TvOverscanHorizontal, vertical = 6.dp)
                ) {
                    items(availableInstallers, key = { it.key }) { filter ->
                        TvFilterChip(
                            label = tvInstallerFilterLabel(filter),
                            selected = activeInstallerFilter == filter,
                            onClick = { installerFilter = filter }
                        )
                    }
                }
            }
        }
        if (packages.managed.isNotEmpty()) {
            item(key = "sort-controls") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .tvBleed()
                        .tvRowEdges(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(horizontal = 12.dp + TvOverscanHorizontal, vertical = 6.dp)
                ) {
                    item(key = "tv-sort-label") {
                        Text(
                            text = stringResource(R.string.library_sort_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    item(key = "tv-sort-name") {
                        TvFilterChip(
                            label = stringResource(R.string.library_sort_by_name),
                            selected = sortField == LibrarySortField.NAME,
                            onClick = {
                                val (nextField, nextDirection) = LibraryGrouping.toggleSort(
                                    sortField,
                                    sortDirection,
                                    LibrarySortField.NAME
                                )
                                sortField = nextField
                                sortDirection = nextDirection
                            }
                        )
                    }
                    item(key = "tv-sort-updated") {
                        TvFilterChip(
                            label = stringResource(R.string.library_sort_by_updated),
                            selected = sortField == LibrarySortField.LAST_UPDATED,
                            onClick = {
                                val (nextField, nextDirection) = LibraryGrouping.toggleSort(
                                    sortField,
                                    sortDirection,
                                    LibrarySortField.LAST_UPDATED
                                )
                                sortField = nextField
                                sortDirection = nextDirection
                            }
                        )
                    }
                    item(key = "tv-sort-direction") {
                        TvFilterChip(
                            label = stringResource(
                                when (sortField) {
                                    LibrarySortField.NAME -> if (sortDirection == LibrarySortDirection.ASCENDING) {
                                        R.string.library_sort_dir_name_asc
                                    } else {
                                        R.string.library_sort_dir_name_desc
                                    }
                                    LibrarySortField.LAST_UPDATED -> if (sortDirection == LibrarySortDirection.DESCENDING) {
                                        R.string.library_sort_dir_updated_desc
                                    } else {
                                        R.string.library_sort_dir_updated_asc
                                    }
                                }
                            ),
                            selected = false,
                            onClick = { sortDirection = sortDirection.reversed() }
                        )
                    }
                }
            }
        }
        if (packages.managed.isEmpty()) {
            item(key = "managed-empty") { TvEmptyState(stringResource(R.string.tv_my_apps_empty)) }
        } else if (filteredManaged.isEmpty()) {
            item(key = "managed-filter-empty") { TvEmptyState(stringResource(R.string.library_filter_empty)) }
        } else {
            // One panel of rows, as the phone lists them; a card per app made a column of slabs.
            itemsIndexed(filteredManaged, key = { _, app -> "m-${app.packageName}" }) { index, app ->
                val installed = installedByPackage[app.packageName]
                TvGroupRow(position = groupPosition(index, filteredManaged.size), onClick = { onOpenManaged(app) }) {
                    AppIcon(
                        model = packageIcons[app.packageName],
                        contentDescription = null,
                        size = 48.dp,
                        fallbackPackageName = app.packageName
                    )
                    Column(Modifier.weight(1f).padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            app.label.ifBlank { app.packageName },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HubTag(installed?.versionName ?: stringResource(R.string.details_not_installed))
                            val source = when (app.source) {
                                ManagedSource.GITHUB -> "GitHub"
                                ManagedSource.WY_STORE -> "Wy Store"
                                ManagedSource.FDROID -> "F-Droid"
                                else -> "RuStore"
                            }
                            HubTag(source, tint = sourceTint(source))
                            installed?.let { inst ->
                                val installer = installerShortLabel(inst)
                                if (!installer.equals(source, ignoreCase = true)) {
                                    HubTag(installer, tint = sourceTint(installer))
                                }
                                if (sortField == LibrarySortField.LAST_UPDATED && inst.lastUpdateTime > 0L) {
                                    LibraryDateFormatting.formatCompactDate(
                                        inst.lastUpdateTime,
                                        locale = dev.wystore.ui.components.activeLocale()
                                    )?.let { updated ->
                                        HubTag(updated)
                                    }
                                }
                            }
                        }
                        dev.wystore.ui.components.GooglePlayUpdateNotice(
                            app, installed, continueChecksAfterGooglePlayUpdate, onOpenUpdateSettings,
                            action = { label, onClick -> TvSecondaryButton(label, onClick) }
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun tvInstallerFilterLabel(filter: LibraryInstallerFilter): String = when (filter) {
    LibraryInstallerFilter.All -> stringResource(R.string.library_filter_all)
    LibraryInstallerFilter.WyStore -> stringResource(R.string.library_sort_wystore)
    LibraryInstallerFilter.RuStore -> stringResource(R.string.library_sort_rustore)
    LibraryInstallerFilter.GooglePlay -> "Google Play"
    LibraryInstallerFilter.GitHub -> stringResource(R.string.library_sort_github)
    LibraryInstallerFilter.FDroid -> stringResource(R.string.library_v2_filter_fdroid)
    is LibraryInstallerFilter.Store -> filter.label
    LibraryInstallerFilter.Manual -> stringResource(R.string.installer_manual_short)
    LibraryInstallerFilter.Preinstalled -> stringResource(R.string.installer_preinstalled_short)
}

/**
 * One package with work in progress: app icon, clean title + non-wrapping version/source metadata
 * pills separated cleanly from the aligned single-line action pills so badges and buttons never
 * collide or wrap into orphan rows.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TvPackageRow(
    state: PackageUiState,
    iconUrl: String?,
    downloadProgress: DownloadProgress?,
    versionTag: String?,
    sourceTag: String?,
    actions: TvPackageActions,
    onCancel: (() -> Unit)?,
    onWhatsNew: (() -> Unit)? = null,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        AppIcon(model = iconUrl, contentDescription = null, size = 54.dp, fallbackPackageName = state.packageName)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                state.label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (versionTag != null || sourceTag != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    versionTag?.let { HubTag(it) }
                    sourceTag?.let { HubTag(it, tint = sourceTint(it)) }
                }
            }
            TvTransferStatusBlock(
                status = state.status,
                progress = state.progress,
                downloadProgress = downloadProgress,
                fallbackTransferInfo = state.transferInfo,
                pauseReason = state.pauseReason
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tvPrimaryLabel(state.primaryAction)?.let { label ->
                TvPrimaryButton(
                    text = label,
                    onClick = { actions.perform(state) },
                    enabled = state.primaryAction != PrimaryAction.Installing
                )
            }
            onWhatsNew?.let { showNotes ->
                TvSecondaryButton(
                    text = stringResource(R.string.details_changelog),
                    onClick = showNotes,
                    modifier = if (onCancel == null) Modifier.focusRequester(focusRequester) else Modifier
                )
            }
            if (onCancel != null) {
                TvSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onCancel,
                    modifier = Modifier.focusRequester(focusRequester)
                )
            }
        }
    }
}

/**
 * Pure TV helper bridging [TvPackageContext] and [RecentUpdatesPolicy] so TV and Phone share
 * identical 24-hour recent-updates filtering, sorting, and self-update click handling.
 */
internal object TvRecentUpdatesPolicy {

    fun completedMeta(
        queue: List<InstallQueueItem>
    ): Map<String, Pair<ManagedSource?, GitHubRepository?>> =
        queue
            .filter { it.status == InstallQueueStatus.COMPLETE }
            .sortedBy { it.updatedAt }
            .associate {
                it.packageName to Pair<ManagedSource?, GitHubRepository?>(it.source, it.githubRepository)
            }

    fun select(
        packages: TvPackageContext,
        selfInstalledApp: InstalledApp?,
        nowMillis: Long,
        ownPackageName: String?
    ): List<RecentUpdateEntry> = RecentUpdatesPolicy.select(
        managed = packages.managed,
        installed = packages.installed,
        completedMeta = completedMeta(packages.queue),
        selfInstalledApp = selfInstalledApp,
        nowMillis = nowMillis,
        ownPackageName = ownPackageName
    )

    fun canOpenDetails(entry: RecentUpdateEntry, ownPackageName: String?): Boolean =
        ownPackageName == null || entry.packageName != ownPackageName

    fun headerPosition(expanded: Boolean): GroupPosition =
        if (expanded) GroupPosition.FIRST else GroupPosition.SINGLE

    fun itemPosition(index: Int, totalCount: Int): GroupPosition =
        if (index == totalCount - 1) GroupPosition.LAST else GroupPosition.MIDDLE

    fun openingPreview(
        entry: RecentUpdateEntry,
        iconUrl: String?
    ): TvCardOpeningPreview? = if (entry.githubRepository != null) {
        null
    } else {
        TvCardOpeningPreview(
            packageName = entry.packageName,
            name = entry.label.ifBlank { entry.packageName },
            iconUrl = iconUrl,
            source = entry.source
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvRecentUpdatesHeaderRow(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val chevronRotation = rememberChevronRotation(expanded)
    TvGroupRow(
        position = TvRecentUpdatesPolicy.headerPosition(expanded),
        onClick = onToggle
    ) {
        Text(
            text = stringResource(R.string.updates_recent_24h_title),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        HubTag(
            text = count.toString(),
            tint = StatusTone.READY.color()
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = stringResource(
                if (expanded) R.string.library_collapse else R.string.library_expand
            ),
            modifier = Modifier
                .size(22.dp)
                .rotate(chevronRotation),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TvRecentUpdateRow(
    entry: RecentUpdateEntry,
    position: GroupPosition,
    nowMillis: Long,
    canOpen: Boolean,
    onOpen: () -> Unit
) {
    val locale = dev.wystore.ui.components.activeLocale()
    val timeZone = TimeZone.getDefault()
    val updatedLabel = remember(entry.updatedAtMillis, nowMillis, locale, timeZone.id) {
        RecentUpdatesPolicy.formatUpdatedTime(
            timeMillis = entry.updatedAtMillis,
            nowMillis = nowMillis,
            locale = locale,
            timeZone = timeZone
        )
    }
    TvGroupRow(
        position = position,
        onClick = { if (canOpen) onOpen() }
    ) {
        InstalledAppIcon(
            app = entry.installedApp,
            size = 48.dp
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val version = shortVersionName(entry.versionName) ?: entry.versionName
                if (version.isNotBlank()) {
                    HubTag(text = version, tint = StatusTone.READY.color())
                }
                entry.source?.let { source ->
                    SourceLabel(source)
                }
                updatedLabel?.let { time ->
                    HubTag(text = time)
                }
            }
        }
        if (canOpen) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
