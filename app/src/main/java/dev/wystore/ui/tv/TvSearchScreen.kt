package dev.wystore.ui.tv

import dev.wystore.ui.components.fadingTopEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import dev.wystore.settings.TvCatalog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.wystore.R
import dev.wystore.data.StoreApp
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.ui.components.WySpinner
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * Search on a TV shows results as the user types or speaks.
 *
 * Every letter costs several presses on a remote, so the TV catalogue, held whole, is filtered on
 * the spot. Remote sources (RuStore phone catalogue, F-Droid) run once typing pauses, and source
 * filter pills sit directly below the search bar so users can narrow results with predictable
 * D-pad movement.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    catalogMode: TvCatalog,
    catalogApps: List<StoreApp>,
    /** The query the source results below belong to, so results for an older one are not shown. */
    rustoreQuery: String,
    rustoreResults: List<StoreApp>,
    rustoreSearching: Boolean,
    packages: TvPackageContext,
    fieldFocus: FocusRequester,
    /** False while the focus is up in the menu: arriving here must not pull it down. */
    takeFocus: Boolean,
    onSearchRustore: (String) -> Unit,
    onOpenApp: (String) -> Unit,
    /** GitHub projects matching the query, found locally; empty when GitHub is switched off. */
    githubResults: List<GitHubCatalogEntry>,
    onOpenGitHub: (GitHubCatalogEntry) -> Unit,
    modifier: Modifier = Modifier,
    /** Set when the remote's search or voice key brought the user here: listen straight away. */
    startVoice: Boolean = false,
    onVoiceStarted: () -> Unit = {},
    voiceAvailable: Boolean = false,
    onVoiceSearch: () -> Unit = {},
    startTyping: Boolean = false,
    onTypingStarted: () -> Unit = {},
    /** The result last opened - a package name or a GitHub key - to return the focus to after Back. */
    restoreFocusTo: String? = null,
    /** Why the RuStore search failed, so it is not told as "nothing found". */
    rustoreError: String? = null,
    libraryEnabled: Boolean = true,
    libraryResults: List<StoreApp> = emptyList(),
    libraryError: String? = null,
    onRetryLibrary: () -> Unit = {},
    onOpenLibrary: (String) -> Unit = onOpenApp,
    githubEnabled: Boolean = true,
    fdroidEnabled: Boolean = false,
    fdroidResults: List<StoreApp> = emptyList(),
    fdroidLoading: Boolean = false,
    fdroidError: String? = null,
    onSearchFDroid: (String) -> Unit = {},
    onOpenFDroid: (String) -> Unit = onOpenApp,
    /** Optional rich app-card callbacks capturing known icon/title for instant loading cards. */
    onOpenAppCard: ((StoreApp, Boolean) -> Unit)? = null,
    onOpenLibraryCard: ((StoreApp) -> Unit)? = null,
    onOpenFDroidCard: ((StoreApp) -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val trimmed = query.trim()

    val availableFilters = remember(libraryEnabled, githubEnabled, fdroidEnabled) {
        TvSearchFilterPolicy.availableFilters(
            libraryEnabled = libraryEnabled,
            githubEnabled = githubEnabled,
            fdroidEnabled = fdroidEnabled
        )
    }
    var selectedFilter by rememberSaveable { mutableStateOf(TvSearchSourceFilter.ALL) }
    val activeFilter = remember(selectedFilter, availableFilters) {
        TvSearchFilterPolicy.resolveActive(selectedFilter, availableFilters)
    }
    LaunchedEffect(activeFilter, selectedFilter) {
        if (selectedFilter != activeFilter) selectedFilter = activeFilter
    }
    val showFilterRow = availableFilters.size > 2

    val allowRuStoreGroup = TvSearchFilterPolicy.includesRuStore(activeFilter)
    val allowLibrary = TvSearchFilterPolicy.includesLibrary(activeFilter, libraryEnabled)
    val allowGitHub = TvSearchFilterPolicy.includesGitHub(activeFilter, githubEnabled)
    val allowFDroid = TvSearchFilterPolicy.includesFDroid(activeFilter, fdroidEnabled)

    val showsTv = catalogMode != TvCatalog.PHONE && allowRuStoreGroup
    val showsRustore = catalogMode != TvCatalog.TV && allowRuStoreGroup
    val tvPackages = remember(catalogApps) { catalogApps.map { it.packageName }.toSet() }
    val tvMatches = remember(trimmed, catalogApps, showsTv) {
        if (trimmed.isEmpty() || !showsTv) emptyList()
        else catalogApps.filter { app ->
            app.name.contains(trimmed, ignoreCase = true) || app.packageName.contains(trimmed, ignoreCase = true)
        }
    }
    val rustoreMatches = remember(trimmed, rustoreQuery, rustoreResults, tvMatches, showsRustore) {
        if (!showsRustore || trimmed.isEmpty() || !rustoreQuery.equals(trimmed, ignoreCase = true)) emptyList()
        else rustoreResults.filter { result -> tvMatches.none { it.packageName == result.packageName } }
    }
    var fdroidSearchedQuery by rememberSaveable { mutableStateOf("") }
    val fdroidMatches = remember(trimmed, fdroidSearchedQuery, fdroidResults, allowFDroid) {
        if (!allowFDroid || trimmed.isEmpty() || !fdroidSearchedQuery.equals(trimmed, ignoreCase = true)) emptyList()
        else fdroidResults
    }

    var editing by remember { mutableStateOf(false) }
    val editFocus = remember { FocusRequester() }
    val startEditing = { editing = true }
    LaunchedEffect(editing) {
        if (editing) {
            // The focus target must first recompose with canFocus=true.
            androidx.compose.runtime.withFrameNanos { }
            editFocus.requestFocus()
        }
    }
    LaunchedEffect(startTyping) {
        if (startTyping) {
            editing = true
            onTypingStarted()
        }
    }
    val shouldTakeFocus by rememberUpdatedState(takeFocus || startVoice)
    val scope = rememberCoroutineScope()
    val filterRow = rememberLazyListState()
    val tvRow = rememberLazyListState()
    val rustoreRow = rememberLazyListState()
    val libraryRow = rememberLazyListState()
    val githubRow = rememberLazyListState()
    val fdroidRow = rememberLazyListState()
    val filterFocusMap = remember(availableFilters) { availableFilters.associateWith { FocusRequester() } }
    val tvFirst = remember { FocusRequester() }
    val rustoreFirst = remember { FocusRequester() }
    val libraryFirst = remember { FocusRequester() }
    val githubFirst = remember { FocusRequester() }
    val fdroidFirst = remember { FocusRequester() }

    val focusFilterRow: () -> Boolean = {
        if (!showFilterRow) {
            false
        } else {
            val targetFilter = activeFilter
            val requester = filterFocusMap[targetFilter] ?: filterFocusMap[availableFilters.first()]
            val index = availableFilters.indexOf(targetFilter).coerceAtLeast(0)
            if (requester != null) {
                scope.launch {
                    if (!runCatching { requester.requestFocus() }.getOrDefault(false)) {
                        runCatching { filterRow.scrollToItem(index) }
                        repeat(5) {
                            androidx.compose.runtime.withFrameNanos { }
                            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@launch
                        }
                    }
                }
                true
            } else {
                false
            }
        }
    }

    // Down from the filter row (or search bar when filters are hidden) goes to the first result
    // of the first visible result row, avoiding Android's default jump to the middle card.
    val focusFirstResult: () -> Boolean = {
        val target = when {
            tvMatches.isNotEmpty() -> tvRow to tvFirst
            rustoreMatches.isNotEmpty() -> rustoreRow to rustoreFirst
            trimmed.isNotEmpty() && allowLibrary && libraryResults.isNotEmpty() -> libraryRow to libraryFirst
            trimmed.isNotEmpty() && allowGitHub && githubResults.isNotEmpty() -> githubRow to githubFirst
            trimmed.isNotEmpty() && allowFDroid && fdroidMatches.isNotEmpty() -> fdroidRow to fdroidFirst
            else -> null
        }
        target?.let { (state, first) -> scope.launch { focusRowStart(state, first) } }
        target != null
    }
    val restoreFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!shouldTakeFocus) return@LaunchedEffect
        // Back from a result's page lands on that result, as it does on Home, when it is still
        // among the results; otherwise on the field.
        val restored = restoreFocusTo != null && runCatching { restoreFocus.requestFocus() }.getOrDefault(false)
        if (!restored) runCatching { fieldFocus.requestFocus() }
    }

    // Remote sources are asked once typing pauses, not on every letter.
    LaunchedEffect(trimmed, showsRustore, allowFDroid) {
        if (trimmed.isEmpty()) {
            fdroidSearchedQuery = ""
            return@LaunchedEffect
        }
        if (trimmed.length < MIN_SOURCE_QUERY) return@LaunchedEffect
        val needsRustore = showsRustore && !rustoreQuery.equals(trimmed, ignoreCase = true)
        val needsFDroid = allowFDroid && !fdroidSearchedQuery.equals(trimmed, ignoreCase = true)
        if (!needsRustore && !needsFDroid) return@LaunchedEffect
        delay(SOURCE_SEARCH_DELAY_MILLIS)
        if (needsRustore) onSearchRustore(trimmed)
        if (needsFDroid) {
            fdroidSearchedQuery = trimmed
            onSearchFDroid(trimmed)
        }
    }

    LaunchedEffect(startVoice) {
        if (startVoice) {
            onVoiceStarted()
            onVoiceSearch()
        }
    }

    val listState = rememberLazyListState()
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
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "field") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (voiceAvailable) {
                    // Before the field, where TV launchers put it, and the same height, so the two
                    // read as one control.
                    TvIconButton(
                        icon = painterResource(R.drawable.ic_mic),
                        label = stringResource(R.string.tv_search_voice),
                        onClick = onVoiceSearch,
                        modifier = Modifier.onPreviewKeyEvent { event ->
                            if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                            focusFilterRow() || focusFirstResult()
                        }
                    )
                }
                // On a TV a text field that takes the focus also takes the remote: the keyboard
                // comes up the moment the focus passes over it and swallows the arrows. So the remote
                // stops on a stand-in with the field's look, and OK - or a tap - starts typing.
                Box(
                    Modifier
                        .weight(1f)
                        .height(56.dp)
                ) {
                    val m3Colors = M3Theme.colorScheme
                    var fieldFocused by remember { mutableStateOf(false) }
                    val standInBorderColor by animateColorAsState(
                        targetValue = if (fieldFocused) m3Colors.primary else m3Colors.outlineVariant,
                        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
                        label = "tvSearchFieldBorderColor"
                    )
                    val standInBorderWidth by animateDpAsState(
                        targetValue = TvFocusMotionPolicy.borderWidthDp(fieldFocused).dp,
                        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
                        label = "tvSearchFieldBorderWidth"
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        // A placeholder, not a floating label: the label adds a strip on top of the
                        // field that pushed it out of line with the microphone beside it.
                        placeholder = { androidx.compose.material3.Text(stringResource(R.string.search_field_placeholder)) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(m3Colors.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.material3.Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = m3Colors.primary
                                )
                            }
                        },
                        shape = CircleShape,
                        // Filled like the phone's PersistentSearchBar pill, with smooth focus border.
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = m3Colors.surfaceContainerHigh,
                            focusedContainerColor = m3Colors.surfaceContainerHigh,
                            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedBorderColor = m3Colors.primary
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        // The keyboard's own "search" moves on to the results instead of leaving the
                        // focus in a field the user has finished with.
                        keyboardActions = KeyboardActions(onSearch = {
                            if (trimmed.isNotEmpty()) {
                                if (showsRustore) onSearchRustore(trimmed)
                                if (allowFDroid) {
                                    fdroidSearchedQuery = trimmed
                                    onSearchFDroid(trimmed)
                                }
                            }
                            if (!focusFirstResult() && !focusFilterRow()) {
                                focusManager.moveFocus(FocusDirection.Down)
                            }
                        }),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(editFocus)
                            .focusProperties { canFocus = editing }
                            .onFocusChanged { if (!it.hasFocus) editing = false }
                            // On a remote the arrows are the only way out of the field: inside it they
                            // would move the cursor and trap the focus. Text comes from the on-screen
                            // keyboard or the voice button, neither of which needs the cursor keys.
                            .onPreviewKeyEvent { event ->
                                val direction = when (event.key) {
                                    Key.DirectionRight -> FocusDirection.Right
                                    Key.DirectionLeft -> FocusDirection.Left
                                    Key.DirectionDown -> FocusDirection.Down
                                    Key.DirectionUp -> FocusDirection.Up
                                    else -> null
                                } ?: return@onPreviewKeyEvent false
                                if (event.type == KeyEventType.KeyDown) {
                                    if (direction == FocusDirection.Down) {
                                        if (!focusFilterRow() && !focusFirstResult()) {
                                            focusManager.moveFocus(direction)
                                        }
                                    } else {
                                        focusManager.moveFocus(direction)
                                    }
                                }
                                true
                            }
                    )
                    if (!editing) {
                        val fieldShape = CircleShape
                        Surface(
                            onClick = startEditing,
                            modifier = Modifier
                                .matchParentSize()
                                .focusRequester(fieldFocus)
                                .onFocusChanged { fieldFocused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                                    focusFilterRow() || focusFirstResult()
                                }
                                .tvPointerClick(onClick = startEditing),
                            shape = ClickableSurfaceDefaults.shape(fieldShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(standInBorderWidth, standInBorderColor), inset = 0.dp, shape = fieldShape),
                                focusedBorder = Border(BorderStroke(standInBorderWidth, standInBorderColor), inset = 0.dp, shape = fieldShape)
                            ),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                pressedContainerColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        ) {}
                    }
                }
            }
            Text(
                stringResource(R.string.tv_search_hint),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showFilterRow) {
            item(key = "source-filters") {
                LazyRow(
                    state = filterRow,
                    modifier = Modifier.fillMaxWidth().tvBleed().tvRowEdges(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp + TvOverscanHorizontal, vertical = 6.dp)
                ) {
                    itemsIndexed(availableFilters, key = { _, filter -> filter.name }) { _, filter ->
                        val chipRequester = filterFocusMap.getValue(filter)
                        TvFilterChip(
                            label = tvSearchFilterLabel(filter, catalogMode),
                            selected = activeFilter == filter,
                            onClick = { selectedFilter = filter },
                            modifier = Modifier
                                .focusRequester(chipRequester)
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) {
                                        return@onPreviewKeyEvent event.key == Key.DirectionDown || event.key == Key.DirectionUp
                                    }
                                    when (event.key) {
                                        Key.DirectionUp -> {
                                            runCatching { fieldFocus.requestFocus() }
                                            true
                                        }
                                        Key.DirectionDown -> focusFirstResult()
                                        else -> false
                                    }
                                }
                        )
                    }
                }
            }
        }

        if (trimmed.isNotEmpty() && showsTv) {
            item(key = "tv") {
                TvSectionTitle(
                    stringResource(R.string.tv_search_in_tv),
                    meta = tvMatches.size.takeIf { it > 0 }?.toString()
                )
                if (tvMatches.isEmpty()) {
                    TvSearchInlineNote(stringResource(R.string.search_empty_title))
                } else {
                    TvResultRow(
                        apps = tvMatches,
                        packages = packages,
                        onOpenApp = { app, isPhone -> onOpenAppCard?.invoke(app, isPhone) ?: onOpenApp(app.packageName) },
                        markPhone = { false },
                        restore = restoreFocusTo to restoreFocus,
                        state = tvRow,
                        firstFocus = tvFirst
                    )
                }
            }
        }
        if (trimmed.isNotEmpty() && showsRustore) {
            item(key = "rustore") {
                TvSectionTitle(
                    stringResource(R.string.tv_search_in_rustore),
                    meta = rustoreMatches.size.takeIf { it > 0 }?.toString()
                )
                when {
                    rustoreMatches.isNotEmpty() -> TvResultRow(
                        apps = rustoreMatches,
                        packages = packages,
                        onOpenApp = { app, isPhone -> onOpenAppCard?.invoke(app, isPhone) ?: onOpenApp(app.packageName) },
                        // Among TV results a phone app is marked; with the phone catalogue alone
                        // there is nothing to tell apart.
                        markPhone = { app -> catalogMode == TvCatalog.BOTH && app.packageName !in tvPackages },
                        restore = restoreFocusTo to restoreFocus,
                        state = rustoreRow,
                        firstFocus = rustoreFirst
                    )
                    rustoreSearching || trimmed.length >= MIN_SOURCE_QUERY && !rustoreQuery.equals(trimmed, ignoreCase = true) ->
                        TvSearchLoadingRow(stringResource(R.string.vm_searching))
                    rustoreError != null && rustoreQuery.equals(trimmed, ignoreCase = true) -> TvSearchInlineNote(
                        text = stringResource(R.string.search_failed_title) + ". " + rustoreError,
                        isError = true
                    )
                    else -> TvSearchInlineNote(stringResource(R.string.search_empty_title))
                }
            }
        }
        if (trimmed.isNotEmpty() && allowLibrary &&
            (libraryResults.isNotEmpty() || libraryError != null || activeFilter == TvSearchSourceFilter.WY_STORE)
        ) {
            item(key = "library") {
                TvSectionTitle(
                    "Wy Store",
                    meta = libraryResults.size.takeIf { it > 0 }?.toString()
                )
                when {
                    libraryError != null -> TvEmptyState(
                        message = libraryError,
                        actionLabel = stringResource(R.string.common_retry),
                        onAction = onRetryLibrary
                    )
                    libraryResults.isNotEmpty() -> TvResultRow(
                        apps = libraryResults,
                        packages = packages,
                        onOpenApp = { app, _ -> onOpenLibraryCard?.invoke(app) ?: onOpenLibrary(app.packageName) },
                        markPhone = { true },
                        restore = restoreFocusTo to restoreFocus,
                        state = libraryRow,
                        firstFocus = libraryFirst
                    )
                    else -> TvSearchInlineNote(stringResource(R.string.search_empty_title))
                }
            }
        }
        if (trimmed.isNotEmpty() && allowGitHub &&
            (githubResults.isNotEmpty() || activeFilter == TvSearchSourceFilter.GITHUB)
        ) {
            item(key = "github") {
                TvSectionTitle(
                    stringResource(R.string.search_sources_github),
                    meta = githubResults.size.takeIf { it > 0 }?.toString()
                )
                if (githubResults.isNotEmpty()) {
                    TvGitHubResultRow(githubResults, onOpenGitHub, restore = restoreFocusTo to restoreFocus, state = githubRow, firstFocus = githubFirst)
                } else {
                    TvSearchInlineNote(stringResource(R.string.search_empty_title))
                }
            }
        }
        if (trimmed.isNotEmpty() && allowFDroid &&
            (fdroidMatches.isNotEmpty() || fdroidLoading || fdroidError != null ||
                activeFilter == TvSearchSourceFilter.FDROID)
        ) {
            item(key = "fdroid") {
                TvSectionTitle(
                    stringResource(R.string.search_sources_fdroid),
                    meta = fdroidMatches.size.takeIf { it > 0 }?.toString()
                )
                when {
                    fdroidMatches.isNotEmpty() -> TvResultRow(
                        apps = fdroidMatches,
                        packages = packages,
                        onOpenApp = { app, _ -> onOpenFDroidCard?.invoke(app) ?: onOpenFDroid(app.packageName) },
                        markPhone = { false },
                        restore = restoreFocusTo to restoreFocus,
                        state = fdroidRow,
                        firstFocus = fdroidFirst
                    )
                    fdroidLoading || (trimmed.length >= MIN_SOURCE_QUERY && !fdroidSearchedQuery.equals(trimmed, ignoreCase = true)) ->
                        TvSearchLoadingRow(stringResource(R.string.vm_searching))
                    fdroidError != null -> TvEmptyState(
                        message = fdroidError,
                        actionLabel = stringResource(R.string.common_retry),
                        onAction = {
                            fdroidSearchedQuery = trimmed
                            onSearchFDroid(trimmed)
                        }
                    )
                    else -> TvSearchInlineNote(stringResource(R.string.search_empty_title))
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSearchLoadingRow(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = M3Theme.shapes.large,
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = tvPanelBorder()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WySpinner(size = 20.dp, strokeWidth = 2.5.dp)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSearchInlineNote(text: String, isError: Boolean = false) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = M3Theme.shapes.large,
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = tvPanelBorder()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
        )
    }
}

@Composable
private fun tvSearchFilterLabel(filter: TvSearchSourceFilter, catalogMode: TvCatalog): String = when (filter) {
    TvSearchSourceFilter.ALL -> stringResource(R.string.search_sources_all)
    TvSearchSourceFilter.RUSTORE -> if (catalogMode == TvCatalog.TV) {
        stringResource(R.string.tv_brand_badge)
    } else {
        stringResource(R.string.search_sources_rustore)
    }
    TvSearchSourceFilter.WY_STORE -> "Wy Store"
    TvSearchSourceFilter.GITHUB -> stringResource(R.string.search_sources_github)
    TvSearchSourceFilter.FDROID -> stringResource(R.string.search_sources_fdroid)
}

@Composable
private fun TvGitHubResultRow(
    entries: List<GitHubCatalogEntry>,
    onOpenGitHub: (GitHubCatalogEntry) -> Unit,
    restore: Pair<String?, FocusRequester>,
    state: LazyListState,
    firstFocus: FocusRequester
) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().height(TvRowHeight).tvBleed().tvRowEdges(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = TvRowContentPadding
    ) {
        itemsIndexed(entries, key = { _, entry -> entry.slug }) { index, entry ->
            TvGitHubCard(
                entry = entry,
                onClick = { onOpenGitHub(entry) },
                modifier = Modifier
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .then(if (entry.tvKey() == restore.first) Modifier.focusRequester(restore.second) else Modifier)
            )
        }
    }
}

@Composable
private fun TvResultRow(
    apps: List<StoreApp>,
    packages: TvPackageContext,
    onOpenApp: (StoreApp, Boolean) -> Unit,
    markPhone: (StoreApp) -> Boolean,
    restore: Pair<String?, FocusRequester>,
    state: LazyListState,
    firstFocus: FocusRequester
) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().height(TvRowHeight).tvBleed().tvRowEdges(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = TvRowContentPadding
    ) {
        itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
            val isPhone = markPhone(app)
            TvAppCard(
                app = app,
                state = rememberPackageState(app, packages),
                onClick = { onOpenApp(app, isPhone) },
                modifier = Modifier
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .then(if (app.packageName == restore.first) Modifier.focusRequester(restore.second) else Modifier),
                forPhone = isPhone
            )
        }
    }
}

private const val MIN_SOURCE_QUERY = 2
private const val SOURCE_SEARCH_DELAY_MILLIS = 700L
