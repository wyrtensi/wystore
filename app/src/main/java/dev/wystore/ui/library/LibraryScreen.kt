package dev.wystore.ui.library

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wystore.AdoptionBatch
import dev.wystore.InstallQueueItem
import dev.wystore.R
import dev.wystore.UpdateCheckTask
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.PendingUpdate
import dev.wystore.data.SentenceJoin
import dev.wystore.rowFor
import dev.wystore.selfupdate.SelfUpdateChecker
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.DialogButton
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.HubAlertDialog
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.HubHeaderPill
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubProgressPanel
import dev.wystore.ui.components.HubRing
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.WyIconButton
import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.groupPosition
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.switchRow
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.ui.updates.UpdateCheckText
import java.text.DateFormat
import java.util.Date

/**
 * Source and management filters for the Apps tab.
 *
 * Leads with the compact source filters (All, RuStore, Wy Store, GitHub, F-Droid, Other) followed
 * by adoption and auto-update filters.
 */
enum class LibrarySort(@StringRes val labelRes: Int) {
    ALL(R.string.library_filter_all),
    RUSTORE(R.string.library_sort_rustore),
    WY_STORE(R.string.library_sort_wystore),
    GITHUB(R.string.library_sort_github),
    FDROID(R.string.library_v2_filter_fdroid),
    OTHER(R.string.library_v2_filter_other),
    NOT_ADOPTED(R.string.library_filter_not_adopted),
    AUTO_ON(R.string.library_sort_auto_on),
    AUTO_OFF(R.string.library_sort_auto_off)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    installed: List<InstalledApp>,
    managed: List<ManagedApp>,
    pendingUpdates: List<PendingUpdate>,
    updateCheckTask: UpdateCheckTask?,
    onCheckUpdates: () -> Unit,
    /** Whether a check will also fetch and install what it finds; see the Updates screen. */
    installsWhatItFinds: Boolean = false,
    onUpdateAll: () -> Unit,
    onAdopt: (InstalledApp) -> Unit,
    /** Several apps accepted at once; see [dev.wystore.StoreViewModel.adoptMany]. */
    onAdoptMany: (List<InstalledApp>) -> Unit = {},
    /** How far accepting several apps has got, while it runs. */
    adoptionBatch: AdoptionBatch? = null,
    /** Packages RuStore has said it does not carry. */
    missingFromSource: Set<String> = emptySet(),
    /** Starts the kept-current backup file; see [dev.wystore.data.BackupLocation]. */
    onExportBackup: (android.net.Uri) -> Unit = {},
    /** Restores a backup file, merged into what is there. */
    onImportBackup: (android.net.Uri) -> Unit = {},
    onUpdateManaged: (ManagedApp) -> Unit,
    onRequestForce: (ManagedApp) -> Unit,
    onRemoveManaged: (InstalledApp) -> Unit,
    onUninstall: (InstalledApp) -> Unit,
    onCheck: (ManagedApp) -> Unit,
    onOpenDetails: (ManagedApp) -> Unit,
    onWhatsNew: (ManagedApp) -> Unit = {},
    onOpenStorePage: (String) -> Unit,
    onLaunch: (String) -> Unit,
    onInstallPending: (String) -> Unit,
    /** The queue, so a row can say a check found something that is not downloaded yet. */
    queue: List<InstallQueueItem> = emptyList(),
    onDownloadUpdate: (String) -> Unit = {},
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {}
) {
    val managedByPackage = remember(managed) { managed.associateBy { it.packageName } }
    val pendingByPackage = remember(pendingUpdates) { pendingUpdates.associateBy { it.packageName } }
    val queueByPackage = remember(queue) { queue.map { it.packageName }.distinct().associateWith { queue.rowFor(it) } }
    val context = LocalContext.current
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
    var query by remember { mutableStateOf("") }
    var installerFilter by rememberSaveable(
        stateSaver = Saver(
            save = { it.key },
            restore = { LibraryInstallerFilter.fromKey(it) }
        )
    ) { mutableStateOf<LibraryInstallerFilter>(LibraryInstallerFilter.All) }
    var adoptionFilter by rememberSaveable { mutableStateOf(LibraryAdoptionFilter.ALL) }
    var autoFilter by rememberSaveable { mutableStateOf(LibraryAutoFilter.ALL) }
    var sortField by rememberSaveable { mutableStateOf(LibrarySortField.NAME) }
    var sortDirection by rememberSaveable { mutableStateOf(LibrarySortField.NAME.defaultDirection()) }
    var bulkAdoptionSummary by remember { mutableStateOf<BulkAdoptionSummaryPolicy.Summary?>(null) }

    val availableInstallers = remember(installed, managedByPackage, installerLabelResolver) {
        LibraryGrouping.availableInstallerFilters(installed, managedByPackage, installerLabelResolver)
    }
    val activeInstallerFilter = remember(installerFilter, availableInstallers) {
        LibraryGrouping.resolveActiveInstallerFilter(installerFilter, availableInstallers)
    }
    LaunchedEffect(activeInstallerFilter, installerFilter) {
        if (installerFilter != activeInstallerFilter) {
            installerFilter = activeInstallerFilter
        }
    }

    var expandedPackages by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) { mutableStateOf(emptySet<String>()) }

    val locale = dev.wystore.ui.components.activeLocale()
    val orderedInstalled = remember(
        installed,
        managedByPackage,
        activeInstallerFilter,
        adoptionFilter,
        autoFilter,
        sortField,
        sortDirection,
        installerLabelResolver,
        locale
    ) {
        installed
            .filter { app ->
                LibraryGrouping.matchesFilter(
                    app = app,
                    management = managedByPackage[app.packageName],
                    installer = activeInstallerFilter,
                    adoption = adoptionFilter,
                    autoUpdate = autoFilter,
                    installerLabelResolver = installerLabelResolver
                )
            }
            .let { LibraryGrouping.sortApps(it, sortField, sortDirection, locale = locale) }
    }
    val filteredInstalled = remember(orderedInstalled, query) {
        val normalizedQuery = query.trim().lowercase()
        if (normalizedQuery.isEmpty()) orderedInstalled else orderedInstalled.filter {
            it.label.lowercase().contains(normalizedQuery) || it.packageName.lowercase().contains(normalizedQuery)
        }
    }
    val packageSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    var collapsedGroups by rememberSaveable(stateSaver = packageSetSaver) { mutableStateOf(emptySet<String>()) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedPackages by rememberSaveable(stateSaver = packageSetSaver) { mutableStateOf(emptySet<String>()) }
    fun stopSelecting() {
        selecting = false
        selectedPackages = emptySet()
    }
    BackHandler(enabled = selecting) { stopSelecting() }
    val groups = remember(filteredInstalled, managedByPackage, adoptionFilter, autoFilter, selecting) {
        LibraryGrouping.groups(filteredInstalled, managedByPackage.keys, adoptionFilter, autoFilter, selecting)
    }
    val visibleInstalled = remember(groups, collapsedGroups) {
        groups.filterNot { it.key in collapsedGroups }.flatMap { it.apps }
    }
    val selectable = remember(groups) {
        groups.filter { it.key == LibraryGrouping.NOT_ADOPTED }.flatMap { it.apps }
    }
    val selectedApps = selectable.filter { it.packageName in selectedPackages }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
        if (selecting) {
            TopAppBar(
                navigationIcon = {
                    WyIconButton(onClick = ::stopSelecting) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.common_cancel))
                    }
                },
                title = {
                    Text(
                        stringResource(R.string.library_selected_count, selectedApps.size),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    Button(
                        onClick = {
                            val summary = BulkAdoptionSummaryPolicy.summarize(selectedApps, Build.VERSION.SDK_INT)
                            if (summary.totalSelected > 0) {
                                bulkAdoptionSummary = summary
                            }
                        },
                        enabled = selectedApps.isNotEmpty() && adoptionBatch == null,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(stringResource(R.string.library_adopt_selected, selectedApps.size), maxLines = 1)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        } else HubHeader(
            title = stringResource(R.string.library_title),
            eyebrow = "Wy Store",
            trailing = {
                val installsWaiting = pendingUpdates.isNotEmpty()
                HubHeaderPill(
                    text = when {
                        installsWaiting -> stringResource(R.string.library_install_count, pendingUpdates.size)
                        updateCheckTask?.running == true -> stringResource(R.string.library_checking)
                        installsWhatItFinds -> stringResource(R.string.library_check_and_install)
                        else -> stringResource(R.string.updates_check_now)
                    },
                    onClick = if (installsWaiting) onUpdateAll else onCheckUpdates,
                    enabled = installsWaiting || updateCheckTask?.running != true
                )
            }
        )
    }) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                bottom = 24.dp + LocalBottomBarInset.current
            )
        ) {
            if (!selecting) item(key = "library_hero") {
                val notAccepted = installed.count { it.packageName !in managedByPackage }
                LibraryHero(
                    accepted = installed.size - notAccepted,
                    total = installed.size,
                    onPick = if (notAccepted > 0 && adoptionBatch == null) {
                        {
                            selecting = true
                            collapsedGroups = collapsedGroups - LibraryGrouping.NOT_ADOPTED
                        }
                    } else null,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }
            if (!selecting && installed.isNotEmpty()) item(key = "backup_nudge") {
                Box(Modifier.padding(bottom = 10.dp)) {
                    BackupNudge(
                        hasAccepted = managed.isNotEmpty(),
                        onExportUri = onExportBackup,
                        onImportUri = onImportBackup
                    )
                }
            }
            updateCheckTask?.takeIf { it.active }?.let { task ->
                item(key = "update_check_card") { Box(Modifier.padding(bottom = 10.dp)) { UpdateCheckStatusCard(task) } }
            }
            adoptionBatch?.let { batch ->
                item(key = "adoption_batch_card") { Box(Modifier.padding(bottom = 10.dp)) { AdoptionBatchCard(batch) } }
            }
            item(key = "library_search") {
                val allExpanded = visibleInstalled.isNotEmpty() &&
                    visibleInstalled.all { expandedPackages.contains(it.packageName) }
                val colors = MaterialTheme.colorScheme
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .then(
                            if (LocalHubStyle.current) Modifier.border(
                                1.dp, colors.outlineVariant, RoundedCornerShape(percent = 50)
                            ) else Modifier
                        ),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = {
                        Text(
                            stringResource(R.string.library_search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            WyIconButton(onClick = { query = "" }, size = 36.dp) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.library_search_clear)
                                )
                            }
                        } else if (visibleInstalled.isNotEmpty() && !selecting) {
                            val expandAllRotation = rememberChevronRotation(allExpanded)
                            WyIconButton(
                                onClick = {
                                    expandedPackages = if (allExpanded) {
                                        emptySet()
                                    } else {
                                        visibleInstalled.map { it.packageName }.toSet()
                                    }
                                },
                                size = 36.dp
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = stringResource(
                                        if (allExpanded) R.string.library_collapse_all
                                        else R.string.library_expand_all
                                    ),
                                    modifier = Modifier.rotate(expandAllRotation)
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(percent = 50),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface,
                        focusedPlaceholderColor = colors.onSurfaceVariant,
                        unfocusedPlaceholderColor = colors.onSurfaceVariant,
                        focusedLeadingIconColor = colors.onSurfaceVariant,
                        unfocusedLeadingIconColor = colors.onSurfaceVariant,
                        focusedTrailingIconColor = colors.onSurfaceVariant,
                        unfocusedTrailingIconColor = colors.onSurfaceVariant,
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    )
                )
            }
            item(key = "library_filters") {
                val hasActiveControls = LibraryGrouping.hasActiveControls(
                    installer = activeInstallerFilter,
                    adoption = adoptionFilter,
                    autoUpdate = autoFilter,
                    sortField = sortField,
                    sortDirection = sortDirection
                )
                val sortNonDefault = sortField != LibrarySortField.NAME ||
                    sortDirection != LibrarySortField.NAME.defaultDirection()
                val sourceActive = activeInstallerFilter != LibraryInstallerFilter.All
                val statusActive = adoptionFilter != LibraryAdoptionFilter.ALL ||
                    autoFilter != LibraryAutoFilter.ALL

                var sortMenuOpen by remember { mutableStateOf(false) }
                var sourceMenuOpen by remember { mutableStateOf(false) }
                var statusMenuOpen by remember { mutableStateOf(false) }
                val sortChevronRotation = rememberChevronRotation(sortMenuOpen)
                val sourceChevronRotation = rememberChevronRotation(sourceMenuOpen)
                val statusChevronRotation = rememberChevronRotation(statusMenuOpen)

                val currentDirectionLabel = stringResource(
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
                )
                val sortButtonLabel = when (sortField) {
                    LibrarySortField.NAME -> if (sortDirection == LibrarySortDirection.ASCENDING) {
                        stringResource(R.string.library_sort_by_name)
                    } else {
                        "${stringResource(R.string.library_sort_by_name)} · ${stringResource(R.string.library_sort_dir_name_desc)}"
                    }
                    LibrarySortField.LAST_UPDATED -> if (sortDirection == LibrarySortDirection.DESCENDING) {
                        stringResource(R.string.library_sort_dir_updated_desc)
                    } else {
                        stringResource(R.string.library_sort_dir_updated_asc)
                    }
                }
                val sourceButtonLabel = if (sourceActive) {
                    installerFilterLabel(activeInstallerFilter)
                } else {
                    stringResource(R.string.library_filter_source)
                }
                val statusButtonLabel = if (!statusActive) {
                    stringResource(R.string.library_filter_status)
                } else {
                    listOfNotNull(
                        when (adoptionFilter) {
                            LibraryAdoptionFilter.ALL -> null
                            LibraryAdoptionFilter.ACCEPTED -> stringResource(R.string.library_filter_accepted)
                            LibraryAdoptionFilter.NOT_ACCEPTED -> stringResource(R.string.library_filter_not_adopted)
                        },
                        when (autoFilter) {
                            LibraryAutoFilter.ALL -> null
                            LibraryAutoFilter.ON -> stringResource(R.string.library_sort_auto_on)
                            LibraryAutoFilter.OFF -> stringResource(R.string.library_sort_auto_off)
                        }
                    ).joinToString(" · ")
                }

                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.library_sort_label).trimEnd(':', '：'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Spacer(Modifier.weight(1f))
                        if (hasActiveControls) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        installerFilter = LibraryInstallerFilter.All
                                        adoptionFilter = LibraryAdoptionFilter.ALL
                                        autoFilter = LibraryAutoFilter.ALL
                                        sortField = LibrarySortField.NAME
                                        sortDirection = LibrarySortField.NAME.defaultDirection()
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    stringResource(R.string.library_sort_reset),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    LazyRow(
                        modifier = Modifier.bleedToScreenEdges(),
                        contentPadding = PaddingValues(horizontal = ScreenPadding),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "sort_dropdown") {
                            Box {
                                HubChoiceChip(
                                    selected = sortNonDefault,
                                    onClick = { sortMenuOpen = true },
                                    compact = true,
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(sortChevronRotation)
                                        )
                                    },
                                    label = {
                                        Text(
                                            sortButtonLabel,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                                DropdownMenu(
                                    expanded = sortMenuOpen,
                                    onDismissRequest = { sortMenuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_sort_by_name),
                                                fontWeight = if (sortField == LibrarySortField.NAME) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (sortField == LibrarySortField.NAME) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            sortMenuOpen = false
                                            if (sortField != LibrarySortField.NAME) {
                                                sortField = LibrarySortField.NAME
                                                sortDirection = LibrarySortField.NAME.defaultDirection()
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_sort_by_updated),
                                                fontWeight = if (sortField == LibrarySortField.LAST_UPDATED) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (sortField == LibrarySortField.LAST_UPDATED) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            sortMenuOpen = false
                                            if (sortField != LibrarySortField.LAST_UPDATED) {
                                                sortField = LibrarySortField.LAST_UPDATED
                                                sortDirection = LibrarySortField.LAST_UPDATED.defaultDirection()
                                            }
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_sort_reverse),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = {
                                            Text(
                                                currentDirectionLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        },
                                        onClick = {
                                            sortMenuOpen = false
                                            sortDirection = sortDirection.reversed()
                                        }
                                    )
                                }
                            }
                        }
                        item(key = "source_dropdown") {
                            Box {
                                HubChoiceChip(
                                    selected = sourceActive,
                                    onClick = { sourceMenuOpen = true },
                                    compact = true,
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(sourceChevronRotation)
                                        )
                                    },
                                    label = {
                                        Text(
                                            sourceButtonLabel,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                                DropdownMenu(
                                    expanded = sourceMenuOpen,
                                    onDismissRequest = { sourceMenuOpen = false },
                                    modifier = Modifier.heightIn(max = 360.dp)
                                ) {
                                    availableInstallers.forEach { filter ->
                                        val selected = activeInstallerFilter == filter
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    installerFilterLabel(filter),
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            trailingIcon = if (selected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else null,
                                            onClick = {
                                                sourceMenuOpen = false
                                                installerFilter = filter
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "status_dropdown") {
                            Box {
                                HubChoiceChip(
                                    selected = statusActive,
                                    onClick = { statusMenuOpen = true },
                                    compact = true,
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(statusChevronRotation)
                                        )
                                    },
                                    label = {
                                        Text(
                                            statusButtonLabel,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                                DropdownMenu(
                                    expanded = statusMenuOpen,
                                    onDismissRequest = { statusMenuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_filter_all),
                                                fontWeight = if (adoptionFilter == LibraryAdoptionFilter.ALL) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (adoptionFilter == LibraryAdoptionFilter.ALL) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            statusMenuOpen = false
                                            adoptionFilter = LibraryAdoptionFilter.ALL
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_filter_accepted),
                                                fontWeight = if (adoptionFilter == LibraryAdoptionFilter.ACCEPTED) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (adoptionFilter == LibraryAdoptionFilter.ACCEPTED) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            statusMenuOpen = false
                                            adoptionFilter = LibraryAdoptionFilter.ACCEPTED
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_filter_not_adopted),
                                                fontWeight = if (adoptionFilter == LibraryAdoptionFilter.NOT_ACCEPTED) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (adoptionFilter == LibraryAdoptionFilter.NOT_ACCEPTED) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            statusMenuOpen = false
                                            adoptionFilter = LibraryAdoptionFilter.NOT_ACCEPTED
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_sort_auto_on),
                                                fontWeight = if (autoFilter == LibraryAutoFilter.ON) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (autoFilter == LibraryAutoFilter.ON) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            statusMenuOpen = false
                                            autoFilter = if (autoFilter == LibraryAutoFilter.ON) {
                                                LibraryAutoFilter.ALL
                                            } else {
                                                LibraryAutoFilter.ON
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.library_sort_auto_off),
                                                fontWeight = if (autoFilter == LibraryAutoFilter.OFF) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = if (autoFilter == LibraryAutoFilter.OFF) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            statusMenuOpen = false
                                            autoFilter = if (autoFilter == LibraryAutoFilter.OFF) {
                                                LibraryAutoFilter.ALL
                                            } else {
                                                LibraryAutoFilter.OFF
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (filteredInstalled.isEmpty()) {
                item(key = "library_empty") {
                    val reason = LibraryGrouping.emptyReason(
                        query = query,
                        installer = activeInstallerFilter,
                        adoption = adoptionFilter,
                        autoUpdate = autoFilter
                    )
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.List,
                        title = stringResource(
                            when (reason) {
                                LibraryGrouping.EmptyReason.SEARCH -> R.string.library_empty_title
                                LibraryGrouping.EmptyReason.ALL_ACCEPTED -> R.string.library_all_accepted_title
                                LibraryGrouping.EmptyReason.FILTER -> R.string.library_filter_empty
                            }
                        ),
                        message = stringResource(
                            when (reason) {
                                LibraryGrouping.EmptyReason.SEARCH -> R.string.library_empty_message
                                LibraryGrouping.EmptyReason.ALL_ACCEPTED -> R.string.library_all_accepted_message
                                LibraryGrouping.EmptyReason.FILTER -> R.string.library_filter_empty_message
                            }
                        )
                    )
                }
            }
            groups.forEach { group ->
                val collapsed = group.key in collapsedGroups
                if (group.titled) item(key = "group:${group.key}") {
                    Column(modifier = Modifier.animateItem()) {
                        if (group.key != groups.first().key) Spacer(Modifier.height(16.dp))
                        val notAdopted = group.key == LibraryGrouping.NOT_ADOPTED
                        val allSelected = notAdopted && group.apps.all { it.packageName in selectedPackages }
                        LibraryGroupHeader(
                            title = stringResource(
                                if (notAdopted) R.string.library_group_not_adopted else R.string.library_group_adopted,
                                group.apps.size
                            ),
                            collapsed = collapsed,
                            onToggle = {
                                collapsedGroups = if (collapsed) collapsedGroups - group.key else collapsedGroups + group.key
                            },
                            action = when {
                                !notAdopted || adoptionBatch != null -> null
                                !selecting -> stringResource(R.string.library_select) to {
                                    selecting = true
                                    collapsedGroups = collapsedGroups - group.key
                                }
                                allSelected -> stringResource(R.string.library_select_none) to { selectedPackages = emptySet() }
                                else -> stringResource(R.string.library_select_all) to {
                                    selectedPackages = group.apps.mapTo(mutableSetOf()) { it.packageName }
                                }
                            }
                        )
                    }
                }
                if (!collapsed) itemsIndexed(group.apps, key = { _, it -> it.packageName }) { index, app ->
                    val managedApp = managedByPackage[app.packageName]
                    val toggle = {
                        selectedPackages = if (app.packageName in selectedPackages) selectedPackages - app.packageName
                        else selectedPackages + app.packageName
                    }
                    LibraryAppRow(
                        app = app,
                        managed = managedApp,
                        pendingUpdate = pendingByPackage[app.packageName],
                        queueItem = queueByPackage[app.packageName],
                        onAdopt = onAdopt,
                        onUpdateManaged = onUpdateManaged,
                        onRequestForce = onRequestForce,
                        onRemoveManaged = onRemoveManaged,
                        onUninstall = onUninstall,
                        onCheck = onCheck,
                        onOpenDetails = onOpenDetails,
                        onOpenStorePage = onOpenStorePage,
                        onLaunch = onLaunch,
                        onInstallPending = onInstallPending,
                        onDownloadUpdate = onDownloadUpdate,
                        modifier = Modifier.animateItem(),
                        expanded = !selecting && expandedPackages.contains(app.packageName),
                        onExpandedChange = { open ->
                            expandedPackages = if (open) expandedPackages + app.packageName
                            else expandedPackages - app.packageName
                        },
                        selected = if (selecting) app.packageName in selectedPackages else null,
                        missingFromSource = app.packageName in missingFromSource,
                        onToggleSelected = toggle,
                        onWhatsNew = onWhatsNew,
                        position = groupPosition(index, group.apps.size),
                        showLastUpdated = sortField == LibrarySortField.LAST_UPDATED,
                        continueChecksAfterGooglePlayUpdate = continueChecksAfterGooglePlayUpdate,
                        onOpenUpdateSettings = onOpenUpdateSettings,
                        onStartSelection = if (managedApp == null && !selecting && adoptionBatch == null) {
                            {
                                selecting = true
                                selectedPackages = setOf(app.packageName)
                            }
                        } else null
                    )
                }
            }
        }
    }

    // Issue #22: single summary & confirmation before bulk adoption explains Google Play conflicts
    // and Android < 14 in-place tracking without repetitive per-app modal loops.
    bulkAdoptionSummary?.let { summary ->
        BulkAdoptionConfirmDialog(
            summary = summary,
            onConfirm = { chosen ->
                bulkAdoptionSummary = null
                if (chosen.isNotEmpty()) {
                    onAdoptMany(chosen)
                }
                stopSelecting()
            },
            onDismiss = { bulkAdoptionSummary = null }
        )
    }
}

@Composable
private fun installerFilterLabel(filter: LibraryInstallerFilter): String = when (filter) {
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

@Composable
private fun BulkAdoptionConfirmDialog(
    summary: BulkAdoptionSummaryPolicy.Summary,
    onConfirm: (List<InstalledApp>) -> Unit,
    onDismiss: () -> Unit
) {
    var includeGooglePlay by remember(summary) { mutableStateOf(summary.defaultIncludeGooglePlay) }
    val effective = summary.effectiveSelection(includeGooglePlay)

    HubAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.library_v2_bulk_title, summary.totalSelected))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        R.string.library_v2_bulk_summary,
                        summary.nonGooglePlayApps.size,
                        summary.googlePlayApps.size
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (summary.hasGooglePlayApps) {
                    Text(
                        stringResource(R.string.library_v2_bulk_google_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(includeGooglePlay) { includeGooglePlay = it },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.library_v2_bulk_include_google, summary.googlePlayApps.size),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(checked = includeGooglePlay, onCheckedChange = null)
                    }
                    if (!includeGooglePlay) {
                        Text(
                            stringResource(R.string.library_v2_bulk_skip_google_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (summary.isPreAndroid14) {
                    Text(
                        stringResource(R.string.library_v2_bulk_pre14_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            DialogButton(
                primary = true,
                enabled = effective.isNotEmpty(),
                onClick = { onConfirm(effective) }
            ) {
                Text(stringResource(R.string.library_v2_bulk_confirm, effective.size))
            }
        },
        dismissButton = {
            DialogButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

/** A group's title, which opens and closes it, and the one action the group offers. */
@Composable
private fun LibraryGroupHeader(
    title: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
    action: Pair<String, () -> Unit>?
) {
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation = rememberChevronRotation(expanded = !collapsed)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shape-clipped wyTactileIndication + gentle press scale instead of Material's circular
        // ripple, which flashed outside this narrow header row.
        Row(
            modifier = Modifier
                .weight(1f)
                .wyPressableScale(interactionSource, pressedScale = 0.985f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onToggle
                )
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (collapsed) R.string.library_group_expand else R.string.library_group_collapse
                ),
                modifier = Modifier.rotate(chevronRotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        action?.let { (label, onClick) ->
            HubTextAction(onClick = onClick) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
private fun AdoptionBatchCard(batch: AdoptionBatch) {
    HubProgressPanel(
        title = stringResource(R.string.library_adopt_progress_title),
        line = if (Build.VERSION.SDK_INT < BulkAdoptionSummaryPolicy.ANDROID_14_API) {
            stringResource(R.string.library_v2_bulk_pre14_note)
        } else null,
        done = batch.checked,
        total = batch.total
    )
}

@Composable
fun UpdateCheckStatusCard(task: UpdateCheckTask) {
    HubProgressPanel(
        title = stringResource(UpdateCheckText.titleRes(task.status)),
        line = if (UpdateCheckText.showsCount(task)) {
            stringResource(R.string.library_check_progress, task.checked, task.total, task.updates)
        } else {
            task.detail
        },
        done = task.checked,
        total = task.total
    )
}

@Composable
fun InstalledAppIcon(
    app: InstalledApp,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    AppIcon(
        model = null,
        contentDescription = stringResource(R.string.common_app_icon, app.label),
        modifier = modifier,
        size = size,
        fallbackPackageName = app.packageName
    )
}

@Composable
fun formatLastUpdated(time: Long): String =
    if (time <= 0) stringResource(R.string.common_no_data) else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))

/** How much of the phone Wy Store looks after, and the way to look after the rest. */
@Composable
private fun LibraryHero(accepted: Int, total: Int, onPick: (() -> Unit)?, modifier: Modifier = Modifier) {
    HubPanel(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    SentenceJoin.keepValueTogether(
                        stringResource(R.string.library_hero_title, accepted, total)
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    stringResource(R.string.library_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (total > 0) {
                Spacer(Modifier.width(14.dp))
                HubRing(done = accepted, total = total)
            }
        }
        onPick?.let {
            Spacer(Modifier.height(4.dp))
            HubWideButton(text = stringResource(R.string.library_hero_pick), onClick = it)
        }
    }
}
