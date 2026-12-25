package dev.wystore.ui.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.CuratedCategories
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.data.SearchResultPolicy
import dev.wystore.data.SearchSectionOrder
import dev.wystore.data.SearchSources
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.data.delta.RuStoreSuggestion
import dev.wystore.data.fdroid.FDroidCategorySummary
import dev.wystore.isInFlight
import dev.wystore.localization.StatusTextResolver
import dev.wystore.rowFor
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.CategoryLabels
import dev.wystore.ui.components.CategoryPill
import dev.wystore.ui.components.DialogButton
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.HubAlertDialog
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubHeaderIconButton
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.Loading
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.StatusCode
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.StatusTones
import dev.wystore.ui.components.TransferProgress
import dev.wystore.ui.components.TransferVisualMode
import dev.wystore.ui.components.TransferVisualPolicy
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.color
import dev.wystore.ui.components.formatDuration
import dev.wystore.ui.components.formatSize
import dev.wystore.ui.components.formatSpeed
import dev.wystore.ui.components.groupPosition
import dev.wystore.ui.components.isNarrowScreen
import dev.wystore.ui.components.queueStatusLabel
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.rowButtonPadding
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.github.GitHubInputPolicy
import dev.wystore.ui.github.GitHubInputState
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.updates.QueuePauseReason
import dev.wystore.updates.QueuePauseReasonPolicy
import dev.wystore.updates.UnverifiedSourceConsent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    query: String,
    apps: List<StoreApp>,
    total: Int?,
    busy: Boolean,
    operation: String?,
    installed: List<InstalledApp>,
    queue: List<InstallQueueItem>,
    pendingUpdates: List<PendingUpdate> = emptyList(),
    githubResults: List<GitHubCatalogEntry> = emptyList(),
    onOpenGitHubApp: (GitHubCatalogEntry) -> Unit = {},
    sources: SearchSources = SearchSources.ALL,
    /** The GitHub source in settings; switched off, search skips GitHub completely. */
    githubEnabled: Boolean = true,
    libraryEnabled: Boolean = true,
    fdroidEnabled: Boolean = true,
    onSourcesChange: (SearchSources) -> Unit = {},
    /** Matches local catalogues without asking RuStore anything; see [SearchSources]. */
    onSearchLocal: (String) -> Unit = {},
    onSearch: (String) -> Unit,
    onLoadMore: () -> Unit = {},
    onOpen: (StoreApp) -> Unit,
    onQuickInstall: (String) -> Unit,
    onInstallPending: (String) -> Unit = {},
    onConfirmUnverifiedSource: (String) -> Unit = {},
    onLaunch: (String) -> Unit,
    /** Why the last search came back with nothing, when it failed rather than found nothing. */
    error: String? = null,
    libraryError: String? = null,
    onRetryLibrary: () -> Unit = {},
    /** Forgets the query along with the field, so Home does not go on showing it. */
    onClear: () -> Unit = {},
    /** True when arrived here by tapping the search pill on Home. */
    autoFocus: Boolean = false,
    onAutoFocusConsumed: () -> Unit = {},
    /** Optional F-Droid results when supplied separately from [apps]. */
    fdroidResults: List<StoreApp> = emptyList(),
    /** Optional F-Droid category summaries merged into the Category dropdown. */
    fdroidCategories: List<FDroidCategorySummary> = emptyList(),
    fdroidError: String? = null,
    onRetryFDroid: () -> Unit = {},
    /** Categories offered in the Category dropdown; defaults to Wy Store curated shelves. */
    categories: List<StoreCategory> = CuratedCategories.ALL.map { it.toStoreCategory() },
    /** Currently browsed category slug, or null for all categories. */
    selectedCategorySlug: String? = null,
    onCategoryChange: (String?) -> Unit = {},
    /** Catalogue apps fetched for [selectedCategorySlug] when browsing a category with no query. */
    categoryApps: List<StoreApp> = emptyList(),
    categoryLoading: Boolean = false,
    categoryError: String? = null,
    onRetryCategory: () -> Unit = {},
    /** Full GitHub catalogue for category browsing when no text query is entered. */
    githubCatalog: List<GitHubCatalogEntry> = emptyList(),
    savedGitHubRepositories: List<GitHubRepository> = emptyList(),
    /** Adds a custom GitHub repository directly from Search (inline detection or quick-add). */
    onAddGitHubRepository: (String) -> Unit = {},
    onOpenGitHub: (() -> Unit)? = null,
    onPauseDownload: ((String) -> Unit)? = null,
    onResumeDownload: ((String) -> Unit)? = null,
    onCancelDownload: ((String) -> Unit)? = null,
    onCancelInstall: ((String) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    precomputedVisibleApps: List<StoreApp>? = null,
    suggestions: List<RuStoreSuggestion> = emptyList(),
    onSuggestSearch: (String) -> Unit = {},
    onClearSuggestions: () -> Unit = {},
    onOpenSuggestionPackage: (String) -> Unit = {},
    onQuickInstallApp: ((StoreApp) -> Unit)? = null,
    ruStoreUnavailablePackages: Set<String> = emptySet()
) {
    @Suppress("NAME_SHADOWING")
    val sources = sources.within(githubEnabled, libraryEnabled, fdroidEnabled)
    // Results can acknowledge an older query after another character was typed. Keep the
    // editable value owned here so that acknowledgement cannot replace newer input or its cursor.
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = query, selection = TextRange(query.length)))
    }
    var activeCategorySlug by remember(selectedCategorySlug) { mutableStateOf(selectedCategorySlug) }
    var showAddGitHubDialog by rememberSaveable { mutableStateOf(false) }
    var showSuggestions by remember { mutableStateOf(false) }
    val text = fieldValue.text
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val effectiveBusy = busy || categoryLoading
    val runSearch = {
        val requested = text.trim()
        if (requested.isNotEmpty() && !busy) {
            showSuggestions = false
            onClearSuggestions()
            keyboardController?.hide()
            onSearch(requested)
        }
    }
    // With RuStore out of the picture there is nothing to wait for and nothing to press: local
    // catalogues follow typing immediately. Skip firing when returning to Search with an unchanged
    // query and source selection so tab transitions do not trigger redundant recomposition.
    var lastLocalSources by remember { mutableStateOf(sources) }
    LaunchedEffect(text, sources) {
        if (!sources.includesRuStore) {
            showSuggestions = false
            val sourcesChanged = lastLocalSources != sources
            lastLocalSources = sources
            if (sourcesChanged || text.trim() != query.trim()) {
                onSearchLocal(text)
            }
        } else {
            lastLocalSources = sources
        }
    }

    val detectedGitHubRepo = remember(text, githubEnabled) {
        SearchUiPolicy.detectGitHubRepository(text, githubEnabled)
    }
    val availableSources = remember(githubEnabled, libraryEnabled, fdroidEnabled) {
        SearchUiPolicy.availableSources(githubEnabled, libraryEnabled, fdroidEnabled)
    }
    val categoryOptions = remember(categories, fdroidCategories, sources, fdroidEnabled, libraryEnabled) {
        SearchUiPolicy.categoryOptions(
            categories = categories,
            fdroidCategories = fdroidCategories,
            sources = sources,
            fdroidEnabled = fdroidEnabled,
            libraryEnabled = libraryEnabled
        )
    }

    // Merge primary store results (RuStore, Wy Store Library, F-Droid) and category-browse apps.
    // Reuse precomputed ranked results hoisted by the parent when active inputs match so returning
    // to Search never runs ranking synchronously on Frame 1.
    val visibleApps = if (precomputedVisibleApps != null && activeCategorySlug == selectedCategorySlug) {
        precomputedVisibleApps
    } else {
        remember(
            query,
            apps,
            fdroidResults,
            categoryApps,
            sources,
            libraryEnabled,
            fdroidEnabled,
            activeCategorySlug,
            ruStoreUnavailablePackages
        ) {
            val sourceAllowed: (StoreApp) -> Boolean = { app ->
                (app.source == ManagedSource.WY_STORE && sources.includesLibrary && libraryEnabled) ||
                    (app.source == ManagedSource.FDROID && sources.includesFDroid && fdroidEnabled) ||
                    (app.source == ManagedSource.RUSTORE && sources.includesRuStore)
            }
            val queryFiltered = (apps + fdroidResults)
                .filter(sourceAllowed)
                .filter { SearchUiPolicy.matchesCategory(it, activeCategorySlug) }
            val browseApps = if (activeCategorySlug != null && query.isBlank()) {
                categoryApps.filter(sourceAllowed)
            } else {
                emptyList()
            }
            SearchResultPolicy.rankCombinedResults(
                query = query,
                apps = browseApps + queryFiltered,
                ruStoreUnavailablePackages = ruStoreUnavailablePackages
            )
        }
    }

    val installedByPackage = remember(installed) {
        installed.associateBy { it.packageName }
    }
    val pendingByPackage = remember(pendingUpdates) {
        pendingUpdates.associateBy { it.packageName }
    }
    val queueByPackage = remember(queue) {
        if (queue.isEmpty()) emptyMap()
        else queue.groupBy { it.packageName }.mapNotNull { (pkg, rows) ->
            rows.rowFor(pkg)?.let { pkg to it }
        }.toMap()
    }

    val visibleSuggestions = remember(showSuggestions, suggestions, sources, text) {
        if (showSuggestions && SearchSuggestionPolicy.shouldFetch(text, sources.includesRuStore)) {
            suggestions
        } else {
            emptyList()
        }
    }

    val rawVisibleGitHub = remember(
        sources,
        githubEnabled,
        githubResults,
        githubCatalog,
        activeCategorySlug,
        query
    ) {
        if (!sources.includesGitHub || !githubEnabled) {
            emptyList()
        } else if (query.isNotBlank()) {
            if (activeCategorySlug == null) githubResults
            else SearchUiPolicy.filterGitHubForCategory(githubResults, activeCategorySlug, query = "")
        } else if (activeCategorySlug != null) {
            val pool = githubCatalog.ifEmpty { GitHubCatalog.CURATED }
            SearchUiPolicy.filterGitHubForCategory(pool, activeCategorySlug)
        } else {
            emptyList()
        }
    }

    val visibleGitHub = remember(sources, query, rawVisibleGitHub, visibleApps) {
        if (sources == SearchSources.ALL) {
            SearchResultPolicy.filterGitHubForAllSearch(
                query = query,
                githubEntries = rawVisibleGitHub,
                primaryApps = visibleApps
            )
        } else {
            rawVisibleGitHub.filter { entry ->
                entry.packageName == null || visibleApps.none { it.packageName == entry.packageName }
            }
        }
    }

    val sectionOrder = remember(query, sources, visibleApps, visibleGitHub) {
        SearchResultPolicy.sectionOrder(
            query = query,
            sources = sources,
            primaryApps = visibleApps,
            githubEntries = visibleGitHub
        )
    }
    val compactGitHubSection = SearchUiPolicy.useCompactGitHubSection(sources, sectionOrder, visibleApps)
    var githubSectionExpanded by rememberSaveable(query, activeCategorySlug) { mutableStateOf(true) }
    val hasResults = visibleApps.isNotEmpty() || visibleGitHub.isNotEmpty()
    val showCompactAddTrigger = SearchUiPolicy.showCompactAddGitHubTrigger(
        sources = sources,
        queryText = text,
        selectedCategorySlug = activeCategorySlug,
        detectedRepo = detectedGitHubRepo,
        githubEnabled = githubEnabled
    )

    // Transparent root so the ambient gradient background shows through cleanly.
    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 0.dp,
                bottom = 24.dp + LocalBottomBarInset.current
            )
        ) {
            item(key = "search-header") {
                HubHeader(
                    title = stringResource(R.string.search_title),
                    eyebrow = "Wy Store",
                    subtitle = stringResource(R.string.search_subtitle),
                    horizontalPadding = 0.dp,
                    insetStatusBar = false,
                    trailing = if (githubEnabled) {
                        {
                            HubHeaderIconButton(
                                icon = Icons.Outlined.Add,
                                contentDescription = stringResource(R.string.search_add_or_search_github),
                                onClick = { showAddGitHubDialog = true }
                            )
                        }
                    } else null,
                    modifier = Modifier.padding(
                        bottom = HubHeaderLayoutPolicy.scrollingHeaderBottomGapDp(6f).dp
                    )
                )
            }

            stickyHeader(key = "search-field") {
                LaunchedEffect(autoFocus) {
                    if (!autoFocus) return@LaunchedEffect
                    // The field sits inside a LazyColumn item and only opens its IME input session
                    // once layout and focus have settled; asking on the first frame is ignored.
                    repeat(5) {
                        withFrameNanos { }
                        if (runCatching { focusRequester.requestFocus() }.getOrDefault(false)) {
                            withFrameNanos { }
                            kotlinx.coroutines.delay(50)
                            keyboardController?.show()
                            onAutoFocusConsumed()
                            return@LaunchedEffect
                        }
                    }
                    onAutoFocusConsumed()
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        shape = RoundedCornerShape(percent = 50),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shadowElevation = 4.dp,
                        border = if (LocalHubStyle.current) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        } else null
                    ) {
                        TextField(
                            value = fieldValue,
                            onValueChange = { updated ->
                                val textChanged = updated.text != fieldValue.text
                                fieldValue = updated
                                if (textChanged) {
                                    showSuggestions = SearchSuggestionPolicy.shouldFetch(
                                        updated.text,
                                        sources.includesRuStore
                                    )
                                    onSuggestSearch(updated.text)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    stringResource(R.string.search_field_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = {
                                Row(
                                    modifier = Modifier.padding(end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (busy) {
                                        WySpinner(
                                            size = 18.dp,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )
                                    }
                                    if (text.isNotEmpty()) {
                                        dev.wystore.ui.components.WyIconButton(
                                            onClick = {
                                                showSuggestions = false
                                                onClearSuggestions()
                                                fieldValue = TextFieldValue("")
                                                onClear()
                                            },
                                            size = 36.dp
                                        ) {
                                            Icon(
                                                Icons.Outlined.Clear,
                                                contentDescription = stringResource(R.string.search_clear),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    if (text.isNotBlank() && !busy) {
                                        val submitInteraction = remember { MutableInteractionSource() }
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .wyPressableScale(submitInteraction, pressedScale = 0.92f)
                                                .clip(CircleShape)
                                                .clickable(
                                                    interactionSource = submitInteraction,
                                                    indication = LocalIndication.current,
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                                        runSearch()
                                                    }
                                                )
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Search,
                                                    contentDescription = stringResource(R.string.search_submit),
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                            shape = RoundedCornerShape(percent = 50),
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            )
                        )
                    }
                    if (visibleSuggestions.isNotEmpty()) {
                        SearchSuggestionsCard(
                            suggestions = visibleSuggestions,
                            onSelect = { suggestion ->
                                showSuggestions = false
                                onClearSuggestions()
                                keyboardController?.hide()
                                val pkg = suggestion.packageName?.trim()?.takeIf { it.isNotEmpty() }
                                if (pkg != null) {
                                    onOpenSuggestionPackage(pkg)
                                } else {
                                    fieldValue = TextFieldValue(
                                        text = suggestion.text,
                                        selection = TextRange(suggestion.text.length)
                                    )
                                    onSearch(suggestion.text)
                                }
                            }
                        )
                    }
                }
            }

            // Auto-detected GitHub repository banner directly under the search capsule.
            if (detectedGitHubRepo != null) {
                item(key = "github-detect-banner") {
                    InlineAddGitHubRepoBanner(
                        repository = detectedGitHubRepo,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            onAddGitHubRepository(detectedGitHubRepo.displayName)
                        },
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
                }
            }

            // Single compact row with Source dropdown + Category dropdown.
            item(key = "search-filters") {
                Column(
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SearchFilterDropdownRow(
                        sources = sources,
                        availableSources = availableSources,
                        onSourcesChange = onSourcesChange,
                        selectedCategorySlug = activeCategorySlug,
                        categoryOptions = categoryOptions,
                        onCategoryChange = { chosen ->
                            activeCategorySlug = chosen
                            onCategoryChange(chosen)
                        }
                    )

                    if (showCompactAddTrigger) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CompactAddGitHubButton(
                                onClick = { showAddGitHubDialog = true }
                            )
                            if (sources == SearchSources.GITHUB && onOpenGitHub != null) {
                                HubTextAction(onClick = onOpenGitHub) {
                                    Text(
                                        stringResource(R.string.github_saved),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (effectiveBusy) {
                item(key = "search-loading") {
                    Box(Modifier.padding(bottom = 14.dp)) {
                        Loading(operation)
                    }
                }
            }
            if (libraryError != null && sources.includesLibrary && libraryEnabled) {
                item(key = "library-error") {
                    TextButton(onClick = onRetryLibrary) {
                        Text(libraryError + " · " + stringResource(R.string.common_retry))
                    }
                }
            }
            if (fdroidError != null && sources.includesFDroid && fdroidEnabled) {
                item(key = "fdroid-error") {
                    TextButton(onClick = onRetryFDroid) {
                        Text(fdroidError + " · " + stringResource(R.string.common_retry))
                    }
                }
            }

            if (!effectiveBusy && !hasResults) {
                item(key = "search-empty") {
                    if (categoryError != null && activeCategorySlug != null && query.isBlank()) {
                        EmptyState(
                            icon = Icons.Outlined.Warning,
                            title = stringResource(R.string.catalog_empty),
                            message = categoryError,
                            actionLabel = stringResource(R.string.common_retry),
                            onActionClick = onRetryCategory
                        )
                    } else if (error != null && sources.includesRuStore) {
                        EmptyState(
                            icon = Icons.Outlined.Warning,
                            title = stringResource(R.string.search_failed_title),
                            message = error,
                            actionLabel = stringResource(R.string.common_retry),
                            onActionClick = runSearch
                        )
                    } else if (activeCategorySlug != null && query.isBlank()) {
                        EmptyState(
                            icon = Icons.AutoMirrored.Outlined.List,
                            title = stringResource(R.string.search_category_empty_title),
                            message = stringResource(R.string.search_category_empty_message),
                            actionLabel = stringResource(R.string.search_category_all),
                            onActionClick = {
                                activeCategorySlug = null
                                onCategoryChange(null)
                            }
                        )
                    } else if (query.isBlank()) {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = stringResource(
                                when (sources) {
                                    SearchSources.ALL -> R.string.search_start_title
                                    SearchSources.RUSTORE -> R.string.search_start_rustore_title
                                    SearchSources.GITHUB -> R.string.search_start_github_title
                                    SearchSources.WY_STORE -> R.string.library_sort_wystore
                                    SearchSources.FDROID -> R.string.search_start_fdroid_title
                                }
                            ),
                            message = stringResource(
                                when (sources) {
                                    SearchSources.ALL -> R.string.search_start_message
                                    SearchSources.RUSTORE -> R.string.search_start_rustore_message
                                    SearchSources.GITHUB -> R.string.search_start_github_message
                                    SearchSources.WY_STORE -> R.string.sources_library_description
                                    SearchSources.FDROID -> R.string.search_start_fdroid_message
                                }
                            )
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = stringResource(R.string.search_empty_title),
                            message = stringResource(R.string.search_empty_message)
                        )
                    }
                }
            }

            val githubFirst = sectionOrder == SearchSectionOrder.GITHUB_FIRST
            if (githubFirst && visibleGitHub.isNotEmpty()) {
                item(key = "github-first-header") {
                    SectionHeader(
                        title = stringResource(R.string.github_catalog_section),
                        subtitle = stringResource(R.string.github_catalog_hint),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                itemsIndexed(visibleGitHub, key = { _, it -> "github:${it.slug}" }) { index, entry ->
                    GitHubCatalogCard(
                        entry = entry,
                        onOpen = { onOpenGitHubApp(entry) },
                        position = groupPosition(index, visibleGitHub.size)
                    )
                }
                if (visibleApps.isNotEmpty()) {
                    item(key = "github-first-spacer") { Spacer(Modifier.height(18.dp)) }
                }
            }

            if (visibleApps.isNotEmpty()) {
                val countLabel = total?.takeIf { sources.includesRuStore && activeCategorySlug == null }
                    ?: visibleApps.size
                item(key = "primary-results-header") {
                    SectionHeader(
                        title = stringResource(R.string.search_results_count, countLabel),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                itemsIndexed(visibleApps, key = { _, it -> "${it.source.name}:${it.packageName}" }) { index, app ->
                    SearchCard(
                        position = groupPosition(index, visibleApps.size),
                        app = app,
                        installed = installedByPackage[app.packageName],
                        queueItem = queueByPackage[app.packageName],
                        pendingUpdate = pendingByPackage[app.packageName],
                        onOpen = onOpen,
                        onQuickInstall = onQuickInstall,
                        onInstallPending = onInstallPending,
                        onConfirmUnverifiedSource = onConfirmUnverifiedSource,
                        onLaunch = onLaunch,
                        onPause = onPauseDownload,
                        onResume = onResumeDownload,
                        onCancel = onCancelDownload,
                        onQuickInstallApp = onQuickInstallApp,
                        onCancelInstall = onCancelInstall
                    )
                }
            }

            if (!githubFirst && visibleGitHub.isNotEmpty()) {
                item(key = "github-secondary-spacer") { Spacer(Modifier.height(18.dp)) }
                if (compactGitHubSection) {
                    item(key = "github-collapsible-header") {
                        CollapsibleGitHubHeader(
                            count = visibleGitHub.size,
                            totalCount = rawVisibleGitHub.size,
                            expanded = githubSectionExpanded,
                            onToggle = { githubSectionExpanded = !githubSectionExpanded },
                            onShowAllInGitHub = if (rawVisibleGitHub.size > visibleGitHub.size) {
                                { onSourcesChange(SearchSources.GITHUB) }
                            } else null,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    if (githubSectionExpanded) {
                        itemsIndexed(visibleGitHub, key = { _, it -> "github-compact:${it.slug}" }) { index, entry ->
                            CompactGitHubRow(
                                entry = entry,
                                onOpen = { onOpenGitHubApp(entry) },
                                position = groupPosition(index, visibleGitHub.size),
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                } else {
                    item(key = "github-secondary-header") {
                        SectionHeader(
                            title = stringResource(R.string.github_catalog_section),
                            subtitle = stringResource(R.string.github_catalog_hint),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }
                    itemsIndexed(visibleGitHub, key = { _, it -> "github:${it.slug}" }) { index, entry ->
                        GitHubCatalogCard(
                            entry = entry,
                            onOpen = { onOpenGitHubApp(entry) },
                            position = groupPosition(index, visibleGitHub.size)
                        )
                    }
                }
            }

            // The source returns one page at a time; without this the list stops at the first page.
            if (apps.isNotEmpty() && total != null && apps.size < total && activeCategorySlug == null) {
                item(key = "search-load-more") {
                    HubWideButton(
                        text = stringResource(R.string.search_load_more),
                        onClick = { if (!busy) onLoadMore() },
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }
            } else if (apps.isNotEmpty() && total != null && activeCategorySlug == null) {
                item(key = "search-all-loaded") {
                    Text(
                        stringResource(R.string.search_all_loaded),
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showAddGitHubDialog) {
        QuickAddGitHubDialog(
            catalog = githubCatalog,
            savedRepositories = savedGitHubRepositories,
            onDismiss = { showAddGitHubDialog = false },
            onAdd = { raw ->
                showAddGitHubDialog = false
                onAddGitHubRepository(raw)
            },
            onOpenApp = { entry ->
                showAddGitHubDialog = false
                onOpenGitHubApp(entry)
            },
            onSearchGitHub = { keyword ->
                showAddGitHubDialog = false
                showSuggestions = false
                onClearSuggestions()
                fieldValue = TextFieldValue(text = keyword, selection = TextRange(keyword.length))
                activeCategorySlug = null
                onCategoryChange(null)
                onSourcesChange(SearchSources.GITHUB)
                onSearchLocal(keyword)
            }
        )
    }
}

@Composable
private fun SearchFilterDropdownRow(
    sources: SearchSources,
    availableSources: List<SearchSources>,
    onSourcesChange: (SearchSources) -> Unit,
    selectedCategorySlug: String?,
    categoryOptions: List<SearchCategoryOption>,
    onCategoryChange: (String?) -> Unit
) {
    var sourceMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }

    val activeSourceLabel = sourceOptionLabel(sources)
    val selectedCategoryOption = remember(selectedCategorySlug, categoryOptions) {
        selectedCategorySlug?.let { slug ->
            categoryOptions.firstOrNull { it.slug.equals(slug, ignoreCase = true) }
        }
    }
    val activeCategoryLabel = when {
        selectedCategorySlug == null -> stringResource(R.string.search_category_all)
        selectedCategoryOption != null -> categoryOptionLabel(selectedCategoryOption)
        else -> CategoryLabels.stringRes(selectedCategorySlug)?.let { stringResource(it) }
            ?: CategoryLabels.humanize(selectedCategorySlug)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            SearchDropdownPill(
                label = activeSourceLabel,
                active = sources != SearchSources.ALL && availableSources.size > 1,
                enabled = availableSources.size > 1,
                expanded = sourceMenuOpen,
                onClick = { sourceMenuOpen = true },
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(
                expanded = sourceMenuOpen,
                onDismissRequest = { sourceMenuOpen = false }
            ) {
                availableSources.forEach { option ->
                    val selected = option == sources
                    DropdownMenuItem(
                        text = {
                            Text(
                                sourceOptionLabel(option),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            sourceMenuOpen = false
                            onSourcesChange(option)
                        }
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            SearchDropdownPill(
                label = activeCategoryLabel,
                active = selectedCategorySlug != null,
                enabled = categoryOptions.isNotEmpty(),
                expanded = categoryMenuOpen,
                onClick = { categoryMenuOpen = true },
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(
                expanded = categoryMenuOpen,
                onDismissRequest = { categoryMenuOpen = false },
                modifier = Modifier.heightIn(max = 360.dp)
            ) {
                val allSelected = selectedCategorySlug == null
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(R.string.search_category_all),
                            fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = if (allSelected) {
                        {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else null,
                    onClick = {
                        categoryMenuOpen = false
                        onCategoryChange(null)
                    }
                )
                categoryOptions.forEach { option ->
                    val selected = selectedCategorySlug.equals(option.slug, ignoreCase = true)
                    DropdownMenuItem(
                        text = {
                            Text(
                                categoryOptionLabel(option),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            categoryMenuOpen = false
                            onCategoryChange(option.slug)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchDropdownPill(
    label: String,
    active: Boolean,
    enabled: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation = rememberChevronRotation(expanded)
    val container = if (active) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHigh
    val content = if (active) colors.primary else colors.onSurface
    val borderColor = when {
        active -> colors.primary.copy(alpha = 0.45f)
        LocalHubStyle.current -> colors.outlineVariant
        else -> colors.outlineVariant.copy(alpha = 0.5f)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 42.dp)
            .wyPressableScale(interactionSource, pressedScale = 0.97f, enabled = enabled),
        shape = RoundedCornerShape(percent = 50),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (enabled) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation),
                    tint = if (active) colors.primary else colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun sourceOptionLabel(option: SearchSources): String = stringResource(
    when (option) {
        SearchSources.ALL -> R.string.search_sources_all
        SearchSources.RUSTORE -> R.string.search_sources_rustore
        SearchSources.GITHUB -> R.string.search_sources_github
        SearchSources.WY_STORE -> R.string.library_sort_wystore
        SearchSources.FDROID -> R.string.search_sources_fdroid
    }
)

@Composable
private fun categoryOptionLabel(option: SearchCategoryOption): String =
    option.titleRes?.let { stringResource(it) }
        ?: CategoryLabels.stringRes(option.slug)?.let { stringResource(it) }
        ?: CategoryLabels.humanize(option.title)

@Composable
private fun InlineAddGitHubRepoBanner(
    repository: GitHubRepository,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.primary.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.search_add_github_repo, repository.displayName),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.search_add_github_repo_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CompactAddGitHubButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 36.dp),
        shape = RoundedCornerShape(percent = 50),
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        border = if (LocalHubStyle.current) BorderStroke(1.dp, colors.outlineVariant) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.search_add_github_repo_short),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickAddGitHubDialog(
    catalog: List<GitHubCatalogEntry>,
    savedRepositories: List<GitHubRepository>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onOpenApp: (GitHubCatalogEntry) -> Unit,
    onSearchGitHub: (String) -> Unit
) {
    var rawInput by rememberSaveable { mutableStateOf("") }
    val trimmed = rawInput.trim()
    val state = remember(rawInput, savedRepositories) {
        GitHubInputPolicy.evaluate(rawInput, savedRepositories)
    }
    val parsedRepo = when (state) {
        is GitHubInputState.ValidNew -> state.repository
        is GitHubInputState.AlreadySaved -> state.repository
        else -> null
    }
    val canAdd = parsedRepo != null
    val looksLikeUrl = remember(trimmed) { SearchUiPolicy.looksLikeGitHubUrlOrSlug(trimmed) }
    val canSearchKeyword = trimmed.isNotEmpty() && !canAdd && !looksLikeUrl
    val suggestions = remember(trimmed, canSearchKeyword, catalog, savedRepositories) {
        if (canSearchKeyword) {
            SearchUiPolicy.githubDialogSuggestions(
                query = trimmed,
                catalog = catalog,
                savedRepositories = savedRepositories,
                limit = 6
            )
        } else {
            emptyList()
        }
    }
    val colors = MaterialTheme.colorScheme

    HubAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.search_github_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = {
                        Text(
                            stringResource(R.string.search_github_dialog_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = if (rawInput.isNotEmpty()) {
                        {
                            dev.wystore.ui.components.WyIconButton(onClick = { rawInput = "" }, size = 36.dp) {
                                Icon(
                                    Icons.Outlined.Clear,
                                    contentDescription = stringResource(R.string.search_clear),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        when {
                            parsedRepo != null -> onAdd(parsedRepo.displayName)
                            canSearchKeyword -> onSearchGitHub(trimmed)
                        }
                    }),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface,
                        focusedPlaceholderColor = colors.onSurfaceVariant,
                        unfocusedPlaceholderColor = colors.onSurfaceVariant,
                        focusedTrailingIconColor = colors.onSurfaceVariant,
                        unfocusedTrailingIconColor = colors.onSurfaceVariant,
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
                when {
                    state is GitHubInputState.Empty -> Text(
                        stringResource(R.string.search_github_dialog_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    parsedRepo != null -> Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = parsedRepo.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    if (state is GitHubInputState.AlreadySaved) R.string.github_ui_input_already_saved
                                    else R.string.github_ui_input_valid,
                                    parsedRepo.displayName
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    looksLikeUrl -> Text(
                        stringResource(R.string.github_ui_input_invalid),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.error
                    )
                    suggestions.isNotEmpty() -> {
                        Text(
                            text = stringResource(R.string.search_github_dialog_suggestions),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            suggestions.forEach { entry ->
                                Surface(
                                    onClick = { onOpenApp(entry) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainerLow,
                                    contentColor = colors.onSurface,
                                    border = BorderStroke(1.dp, colors.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AppIcon(
                                            model = entry.iconUrl,
                                            contentDescription = null,
                                            size = 32.dp
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = entry.slug,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> Text(
                        stringResource(R.string.search_github_dialog_no_matches),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            DialogButton(
                primary = true,
                enabled = canAdd,
                onClick = { parsedRepo?.let { onAdd(it.displayName) } }
            ) { Text(stringResource(R.string.github_ui_add_button)) }
            if (canSearchKeyword) {
                DialogButton(
                    primary = false,
                    onClick = { onSearchGitHub(trimmed) }
                ) { Text(stringResource(R.string.search_github_dialog_search)) }
            }
        },
        dismissButton = {
            DialogButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun CollapsibleGitHubHeader(
    count: Int,
    totalCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onShowAllInGitHub: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val chevronRotation = rememberChevronRotation(expanded)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .wyPressableScale(interactionSource, pressedScale = 0.985f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onToggle
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.search_github_section_count, count),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (expanded) R.string.search_collapse_section else R.string.search_expand_section
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }
        if (onShowAllInGitHub != null) {
            HubTextAction(onClick = onShowAllInGitHub) {
                Text(
                    stringResource(R.string.search_github_show_all, totalCount),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CompactGitHubRow(
    entry: GitHubCatalogEntry,
    onOpen: () -> Unit,
    position: GroupPosition,
    modifier: Modifier = Modifier
) {
    val summary = entry.summaryIn(LocalConfiguration.current.locales[0].language)
    HubGroupRow(position = position, modifier = modifier, onClick = onOpen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIcon(model = entry.iconUrl, contentDescription = null, size = 44.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        HubTag("GitHub")
                    }
                    Text(
                        text = summary.ifBlank { entry.repository.displayName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Pure presentation policy for active/paused transfer states on [SearchCard]. */
internal object SearchCardTransferPolicy {
    fun resolvePauseReason(item: InstallQueueItem): QueuePauseReason =
        item.pauseReason ?: QueuePauseReasonPolicy.decode(item.detail)

    fun isPaused(item: InstallQueueItem?, pendingUpdate: PendingUpdate?): Boolean =
        item?.status == InstallQueueStatus.PAUSED && pendingUpdate == null

    fun showsProgressBar(status: InstallQueueStatus, hasKnownTotal: Boolean): Boolean = when (status) {
        InstallQueueStatus.DOWNLOADING,
        InstallQueueStatus.VERIFYING,
        InstallQueueStatus.RESOLVING -> true
        InstallQueueStatus.PAUSED -> hasKnownTotal
        else -> false
    }

    fun visualMode(status: InstallQueueStatus, pauseReason: QueuePauseReason?): TransferVisualMode = when (status) {
        InstallQueueStatus.VERIFYING -> TransferVisualMode.VERIFYING
        InstallQueueStatus.PAUSED -> TransferVisualPolicy.modeFor(StatusCode.PAUSED, pauseReason)
        else -> TransferVisualMode.ACTIVE_DOWNLOAD
    }

    fun isPulsing(status: InstallQueueStatus): Boolean = when (status) {
        InstallQueueStatus.RESOLVING,
        InstallQueueStatus.DOWNLOADING,
        InstallQueueStatus.VERIFYING,
        InstallQueueStatus.INSTALLING -> true
        else -> false
    }

    fun showsPauseAction(status: InstallQueueStatus): Boolean =
        status == InstallQueueStatus.DOWNLOADING

    fun showsResumeAction(status: InstallQueueStatus, pendingUpdate: PendingUpdate?): Boolean =
        status == InstallQueueStatus.PAUSED && pendingUpdate == null

    fun showsCancelAction(status: InstallQueueStatus, awaitingConfirmation: Boolean): Boolean = when (status) {
        InstallQueueStatus.RESOLVING,
        InstallQueueStatus.QUEUED,
        InstallQueueStatus.DOWNLOADING,
        InstallQueueStatus.PAUSED -> true
        InstallQueueStatus.INSTALLING -> awaitingConfirmation
        else -> false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchCard(
    app: StoreApp,
    /** Where the card stands in a list drawn as one panel of rows; null for a card of its own. */
    position: GroupPosition? = null,
    installed: InstalledApp?,
    queueItem: InstallQueueItem?,
    pendingUpdate: PendingUpdate?,
    onOpen: (StoreApp) -> Unit,
    onQuickInstall: (String) -> Unit,
    onInstallPending: (String) -> Unit,
    onConfirmUnverifiedSource: (String) -> Unit,
    onLaunch: (String) -> Unit,
    onPause: ((String) -> Unit)? = null,
    onResume: ((String) -> Unit)? = null,
    onCancel: ((String) -> Unit)? = null,
    onQuickInstallApp: ((StoreApp) -> Unit)? = null,
    onCancelInstall: ((String) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val triggerQuickInstall = {
        onQuickInstallApp?.invoke(app) ?: onQuickInstall(app.packageName)
    }
    val inFlight = queueItem?.status?.isInFlight == true
    val isPaused = SearchCardTransferPolicy.isPaused(queueItem, pendingUpdate)
    val compact = dev.wystore.ui.components.LocalCompactLayout.current

    Framed(position = position, onClick = { onOpen(app) }) {
        Column(
            Modifier.padding(
                horizontal = if (compact) 9.dp else 14.dp,
                vertical = if (compact) 6.dp else 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top
                ) {
                    AppIcon(
                        model = app.iconUrl,
                        contentDescription = stringResource(R.string.common_app_icon, app.name),
                        size = if (position != null) 48.dp else 52.dp
                    )
                    Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            app.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        app.publisher.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (app.rating != null || app.categories.isNotEmpty()) Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            app.rating?.let {
                                Text(
                                    "★ " + String.format(dev.wystore.ui.components.activeLocale(), "%.1f", it),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            app.categories.firstOrNull()?.let { CategoryPill(it) }
                        }
                    }
                }
                if (!inFlight && !isPaused && queueItem?.status != InstallQueueStatus.FAILED) {
                    Spacer(Modifier.width(10.dp))
                    if (pendingUpdate != null) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                onInstallPending(app.packageName)
                            },
                            contentPadding = rowButtonPadding()
                        ) {
                            Text(
                                stringResource(
                                    if (installed == null) R.string.common_install else R.string.common_update
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (installed == null) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                triggerQuickInstall()
                            },
                            contentPadding = rowButtonPadding()
                        ) {
                            Text(
                                stringResource(R.string.common_install),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                onLaunch(installed.packageName)
                            },
                            contentPadding = rowButtonPadding()
                        ) {
                            Text(
                                stringResource(R.string.common_open),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (app.availableSources.isNotEmpty()) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                app.availableSources.forEach { SourceLabel(it) }
            }
            app.shortDescription.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when {
                isPaused && queueItem != null -> {
                    val reason = SearchCardTransferPolicy.resolvePauseReason(queueItem)
                    val pausedTint = if (reason != QueuePauseReason.USER) {
                        StatusTone.ASKING.color()
                    } else {
                        StatusTone.PAUSED.color()
                    }
                    val progress = queueItem.progress?.takeIf { it.totalBytes > 0 }
                    val transferInfo = progress?.let {
                        "${formatSize(it.downloadedBytes)} / ${formatSize(it.totalBytes)} · ${(it.fraction * 100).toInt()}%"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HubTag(
                            text = stringResource(StatusTextResolver.pausedStringRes(reason)),
                            tint = pausedTint,
                            leadingDot = true,
                            pulsing = false
                        )
                        if (SearchCardTransferPolicy.showsProgressBar(queueItem.status, progress != null)) {
                            TransferProgress(
                                progress = progress?.fraction,
                                transferInfo = transferInfo,
                                paused = true,
                                pauseReason = reason,
                                visualMode = SearchCardTransferPolicy.visualMode(queueItem.status, reason)
                            )
                        }
                        val canResume = onResume != null &&
                            SearchCardTransferPolicy.showsResumeAction(queueItem.status, pendingUpdate)
                        val canCancel = onCancel != null &&
                            SearchCardTransferPolicy.showsCancelAction(queueItem.status, queueItem.awaitingConfirmation)
                        if (canResume || canCancel) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canCancel) {
                                    HubTextAction(onClick = { onCancel.invoke(queueItem.id) }) {
                                        Text(
                                            stringResource(R.string.common_cancel),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (canResume) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            onResume.invoke(queueItem.id)
                                        },
                                        contentPadding = rowButtonPadding()
                                    ) {
                                        Text(
                                            stringResource(R.string.common_resume),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                inFlight && queueItem != null -> {
                    val progress = queueItem.progress?.takeIf { it.totalBytes > 0 }
                    val transferInfo = if (queueItem.status == InstallQueueStatus.DOWNLOADING && progress != null) {
                        stringResource(
                            R.string.search_progress_line,
                            formatSize(progress.downloadedBytes),
                            formatSize(progress.totalBytes),
                            formatSpeed(progress.bytesPerSecond)
                        ) + progress.etaSeconds
                            ?.let { " · " + stringResource(R.string.progress_eta, formatDuration(it)) }
                            .orEmpty()
                    } else {
                        null
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HubTag(
                            text = queueStatusLabel(queueItem),
                            tint = StatusTones.of(queueItem.status, queueItem.awaitingConfirmation).color(),
                            leadingDot = true,
                            pulsing = SearchCardTransferPolicy.isPulsing(queueItem.status)
                        )
                        if (SearchCardTransferPolicy.showsProgressBar(queueItem.status, progress != null)) {
                            TransferProgress(
                                progress = if (queueItem.status == InstallQueueStatus.DOWNLOADING) {
                                    progress?.fraction
                                } else {
                                    null
                                },
                                transferInfo = transferInfo,
                                paused = false,
                                visualMode = SearchCardTransferPolicy.visualMode(queueItem.status, null)
                            )
                        }
                        val canPause = onPause != null && SearchCardTransferPolicy.showsPauseAction(queueItem.status)
                        val cancelHandler = if (queueItem.awaitingConfirmation) onCancelInstall else onCancel
                        val canCancel = cancelHandler != null &&
                            SearchCardTransferPolicy.showsCancelAction(queueItem.status, queueItem.awaitingConfirmation)
                        if (canPause || canCancel) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canCancel) {
                                    HubTextAction(onClick = { cancelHandler?.invoke(queueItem.id) }) {
                                        Text(
                                            stringResource(R.string.common_cancel),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (canPause) {
                                    FilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            onPause.invoke(queueItem.id)
                                        },
                                        contentPadding = rowButtonPadding()
                                    ) {
                                        Text(
                                            stringResource(R.string.common_pause),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                queueItem?.status == InstallQueueStatus.FAILED -> {
                    val unconfirmed = UnverifiedSourceConsent
                        .isAnswerable(queueItem.errorCode, queueItem.detail)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            queueStatusLabel(queueItem),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                triggerQuickInstall()
                            }
                        ) { Text(stringResource(R.string.common_retry), maxLines = 1) }
                        if (unconfirmed) {
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onConfirmUnverifiedSource(app.packageName)
                                }
                            ) {
                                Text(stringResource(R.string.unverified_source_confirm), maxLines = 1)
                            }
                        }
                    }
                }
                installed != null -> {
                    val versionLine: @Composable (Modifier) -> Unit = { m ->
                        Text(
                            stringResource(R.string.search_installed_version, installed.versionName),
                            modifier = m,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val checkAction: @Composable () -> Unit = {
                        HubTextAction(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                triggerQuickInstall()
                            }
                        ) { Text(stringResource(R.string.search_check_update), maxLines = 1) }
                    }
                    if (isNarrowScreen()) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                            versionLine(Modifier.fillMaxWidth())
                            checkAction()
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            versionLine(Modifier.weight(1f))
                            checkAction()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full rich GitHub repository card used when GitHub is the selected source or leads the results.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitHubCatalogCard(
    entry: GitHubCatalogEntry,
    onOpen: () -> Unit,
    position: GroupPosition? = null
) {
    Framed(position = position, onClick = onOpen) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                AppIcon(model = entry.iconUrl, contentDescription = null, size = if (position != null) 48.dp else 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        entry.repository.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val summary = entry.summaryIn(LocalConfiguration.current.locales[0].language)
            if (summary.isNotBlank()) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CategoryPill("GitHub")
                entry.categories.forEach { CategoryPill(it) }
            }
            if (position == null) {
                FilledTonalButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.github_view_releases))
                }
            }
        }
    }
}

/** A card of its own, or a row of a panel when it has a [position] in one. */
@Composable
private fun Framed(position: GroupPosition?, onClick: () -> Unit, content: @Composable () -> Unit) {
    if (position != null) HubGroupRow(position = position, onClick = onClick) { content() }
    else WyCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) { content() }
}

/**
 * Pure gating and deduplication rules for RuStore live search suggestions.
 */
internal object SearchSuggestionPolicy {
    const val MIN_QUERY_LENGTH = 2
    const val DEBOUNCE_MS = 220L
    const val MAX_SUGGESTIONS = 6

    fun shouldFetch(query: String, includesRuStore: Boolean): Boolean =
        includesRuStore && query.trim().length >= MIN_QUERY_LENGTH

    fun normalizeSuggestions(
        raw: List<RuStoreSuggestion>,
        maxCount: Int = MAX_SUGGESTIONS
    ): List<RuStoreSuggestion> {
        if (raw.isEmpty() || maxCount <= 0) return emptyList()
        val seenPackages = HashSet<String>()
        val seenTexts = HashSet<String>()
        val result = ArrayList<RuStoreSuggestion>(minOf(raw.size, maxCount))
        for (item in raw) {
            val cleanText = item.text.trim()
            if (cleanText.isEmpty()) continue
            val cleanPkg = item.packageName?.trim()?.takeIf { it.isNotEmpty() }
            val textKey = cleanText.lowercase()
            if (cleanPkg != null) {
                if (!seenPackages.add(cleanPkg.lowercase())) continue
                seenTexts.add(textKey)
            } else {
                if (!seenTexts.add(textKey)) continue
            }
            result.add(item.copy(text = cleanText, packageName = cleanPkg))
            if (result.size >= maxCount) break
        }
        return result
    }
}

@Composable
private fun SearchSuggestionsCard(
    suggestions: List<RuStoreSuggestion>,
    onSelect: (RuStoreSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.search_suggestions_cd)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .semantics { contentDescription = description },
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        shadowElevation = 4.dp,
        border = if (LocalHubStyle.current) {
            BorderStroke(1.dp, colors.outlineVariant)
        } else null
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            suggestions.forEachIndexed { index, suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(suggestion) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!suggestion.iconUrl.isNullOrBlank()) {
                        AppIcon(
                            model = suggestion.iconUrl,
                            contentDescription = null,
                            size = 28.dp
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = suggestion.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!suggestion.packageName.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (index < suggestions.lastIndex) {
                    WyDivider()
                }
            }
        }
    }
}
