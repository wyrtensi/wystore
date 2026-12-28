package dev.wystore.ui.tv

import dev.wystore.rowFor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.tv.material3.Tab
import androidx.tv.material3.TabDefaults
import androidx.tv.material3.TabRow
import androidx.tv.material3.TabRowDefaults
import dev.wystore.InstallQueueStatus
import dev.wystore.isInFlight
import dev.wystore.settings.TvCatalog
import dev.wystore.ui.theme.WyStoreGradientBackground
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import dev.wystore.settings.ThemeMode
import dev.wystore.settings.toAppSettings
import dev.wystore.ui.theme.WyStoreTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.wystore.R
import dev.wystore.StoreViewModel
import dev.wystore.data.GitHubAsset
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.OwnershipHandover
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.WyStoreWordmark
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.PackageUiStateReducer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import dev.wystore.ui.components.OwnershipHandoverNotice
import dev.wystore.ui.components.ownershipHandover
import dev.wystore.ui.navigation.SharedRootDialogs
import dev.wystore.ui.settings.SettingsScreen
import dev.wystore.ui.theme.ThemePolicy
import kotlinx.coroutines.delay

private enum class TvDestination(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Outlined.Home),
    SEARCH(R.string.nav_search, Icons.Outlined.Search),
    MY_APPS(R.string.tv_nav_my_apps, Icons.AutoMirrored.Outlined.List),
    SETTINGS(R.string.nav_settings, Icons.Outlined.Settings)
}

/**
 * The TV interface: a menu along the top and four screens, driven by the same ViewModel as the
 * phone.
 *
 * Nothing here decides what installing, updating or checking means - it calls exactly what the
 * phone screens call. What differs is how it is reached: by a remote, from a sofa.
 *
 * The menu is a row of tabs, as on the TV's own home screen: moving along it switches the screen
 * below, and OK or down goes into that screen.
 *
 * Back walks outwards one step at a time, the way system TV apps do: from a screenshot to the app
 * page, from the app page to the card it was opened from, from anywhere in a screen up to its tab,
 * from a tab to Home, and from Home out of the app.
 */
@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TvApp(
    viewModel: StoreViewModel,
    onInstallPending: (String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val catalogViewModel: TvCatalogViewModel = viewModel()
    val catalog by catalogViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var destination by rememberSaveable { mutableStateOf(TvDestination.HOME) }
    var settingsGooglePlayEntry by rememberSaveable { mutableStateOf(false) }
    var settingsEntry by rememberSaveable { mutableStateOf<dev.wystore.ui.settings.SettingsEntry?>(null) }
    var settingsRequestId by rememberSaveable { mutableStateOf(0) }
    val navigationRequest by viewModel.navigationRequest.collectAsState()
    LaunchedEffect(navigationRequest) {
        if (navigationRequest == "library") {
            viewModel.clearDetails()
            viewModel.closeGitHubApp()
            destination = TvDestination.MY_APPS
            viewModel.consumeNavigationRequest()
        } else if (navigationRequest == "google_play_settings") {
            viewModel.clearDetails()
            viewModel.closeGitHubApp()
            settingsGooglePlayEntry = true
            settingsEntry = null
            settingsRequestId++
            destination = TvDestination.SETTINGS
            viewModel.consumeNavigationRequest()
        } else if (navigationRequest == "source_settings" || navigationRequest == "about_settings") {
            settingsGooglePlayEntry = false
            settingsEntry = if (navigationRequest == "source_settings") dev.wystore.ui.settings.SettingsEntry.SOURCES else dev.wystore.ui.settings.SettingsEntry.ABOUT
            settingsRequestId++
            destination = TvDestination.SETTINGS
            viewModel.consumeNavigationRequest()
        }
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var voiceRequested by remember { mutableStateOf(false) }
    var keyboardRequested by rememberSaveable { mutableStateOf(false) }
    // Keep the result receiver outside the search destination: TV focus restoration can leave
    // that screen while the recognizer is open. Its reply still belongs to this search.
    val voiceIntent = remember(context) {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            .takeIf { it.resolveActivity(context.packageManager) != null }
    }
    var voiceError by rememberSaveable { mutableStateOf(false) }
    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { reply ->
        val hypotheses = reply.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
        val result = VoiceSearchPolicy.result(reply.resultCode, hypotheses)
        dev.wystore.data.EventLog(context).record(context.packageName, "TV_VOICE_RESULT",
            "code=${reply.resultCode}; candidates=${hypotheses?.size ?: 0}; outcome=${result.javaClass.simpleName}")
        when (result) {
            is VoiceSearchResult.Query -> {
                searchQuery = result.text
                destination = TvDestination.SEARCH
                voiceError = false
            }
            VoiceSearchResult.Canceled -> Unit
            else -> voiceError = true
        }
    }
    val voiceLanguage = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].toLanguageTag()
    val launchVoice: () -> Unit = {
        voiceError = false
        if (voiceIntent == null) voiceError = true
        else try {
            voiceLauncher.launch(android.content.Intent(voiceIntent).putExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE,
                voiceLanguage))
        } catch (error: android.content.ActivityNotFoundException) {
            voiceError = true
            dev.wystore.data.EventLog(context).record(context.packageName, "TV_VOICE_LAUNCH_FAILED", error.javaClass.simpleName)
        } catch (error: SecurityException) {
            voiceError = true
            dev.wystore.data.EventLog(context).record(context.packageName, "TV_VOICE_LAUNCH_FAILED", error.javaClass.simpleName)
        }
    }
    var sourceFailureHelp by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val contentFocus = remember { FocusRequester() }
    // One requester per tab, looked up by the current destination when it is used. A single
    // requester moved onto the selected tab lags a frame behind a change of destination: when the
    // focused item vanished with the old screen, Android put the focus back into the menu, the
    // requester still sat on the old screen's tab, that tab switched the screen back, and the two
    // screens swapped places every frame.
    val tabFocus = remember { TvDestination.entries.associateWith { FocusRequester() } }
    var tabsFocused by remember { mutableStateOf(false) }
    var focusTabPending by remember { mutableStateOf(false) }
    // TabRow is a SubcomposeLayout, so its tabs attach after frame 0. Keep the standalone Settings
    // button out of initial focus so cold launch never hijacks Home onto Settings.
    var navBarReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        navBarReady = true
    }
    // The app whose page was last opened, so Back lands on its card rather than on the first one.
    var lastOpened by rememberSaveable { mutableStateOf<String?>(null) }
    // Immediate preview captured when clicking an app card so TV transitions straight to a loading
    // card with the known icon and title instead of hanging silently while metadata fetches.
    var openingPreview by remember { mutableStateOf<TvCardOpeningPreview?>(null) }
    val openApp: (String) -> Unit = { packageName ->
        lastOpened = packageName
        viewModel.openDetails(packageName)
    }
    val openAppCard: (dev.wystore.data.StoreApp, Boolean) -> Unit = { app, forPhone ->
        lastOpened = app.packageName
        val managedSource = state.managed.firstOrNull { it.packageName == app.packageName }?.source
        val preferredSource = managedSource ?: app.source
        openingPreview = TvCardOpeningPolicy.fromStoreApp(app, forPhone = forPhone)
            .copy(source = preferredSource)
        if (managedSource == null) {
            viewModel.openAppDetails(app)
        } else {
            viewModel.openDetailsFromSource(
                packageName = app.packageName,
                preferred = preferredSource,
                label = app.name,
                iconUrl = app.iconUrl
            )
        }
    }
    val openLibrary: (String) -> Unit = { packageName ->
        lastOpened = packageName
        viewModel.openDetailsFromSource(packageName, dev.wystore.data.ManagedSource.WY_STORE)
    }
    val openLibraryCard: (dev.wystore.data.StoreApp) -> Unit = { app ->
        lastOpened = app.packageName
        openingPreview = TvCardOpeningPolicy.fromStoreApp(app, forPhone = true)
            .copy(source = dev.wystore.data.ManagedSource.WY_STORE)
        viewModel.openDetailsFromSource(
            packageName = app.packageName,
            preferred = dev.wystore.data.ManagedSource.WY_STORE,
            label = app.name,
            iconUrl = app.iconUrl
        )
    }
    val openFDroid: (String) -> Unit = { packageName ->
        lastOpened = packageName
        viewModel.openDetailsFromSource(packageName, dev.wystore.data.ManagedSource.FDROID)
    }
    val openFDroidCard: (dev.wystore.data.StoreApp) -> Unit = { app ->
        lastOpened = app.packageName
        openingPreview = TvCardOpeningPolicy.fromStoreApp(app, forPhone = false)
            .copy(source = dev.wystore.data.ManagedSource.FDROID)
        viewModel.openDetailsFromSource(
            packageName = app.packageName,
            preferred = dev.wystore.data.ManagedSource.FDROID,
            label = app.name,
            iconUrl = app.iconUrl
        )
    }
    val libraryLanguage = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    val sourceIndex = viewModel.sourceMembershipIndex(state)
    val libraryApps = remember(state.settings.libraryEnabled, state.libraryCards, libraryLanguage, sourceIndex) {
        if (state.settings.libraryEnabled) state.libraryCards.map {
            val app = dev.wystore.data.library.LibraryCatalogPolicy.cardToApp(it,
                if (libraryLanguage == "ru") "ru_RU" else "en_US")
            app.copy(availableSources = sourceIndex.sourcesFor(app.packageName, app.availableSources))
        } else emptyList()
    }
    val foreignLibraryApps = remember(libraryApps, state.libraryCards) {
        val packages = state.libraryCards.filter { it.foreignCategory }.mapTo(hashSetOf()) { it.packageName }
        libraryApps.filter { it.packageName in packages }
    }
    val decoratedCatalog = remember(catalog, sourceIndex) {
        fun decorate(app: dev.wystore.data.StoreApp) = app.copy(
            availableSources = sourceIndex.sourcesFor(app.packageName, app.availableSources))
        catalog.copy(apps = catalog.apps.map(::decorate), phoneApps = catalog.phoneApps.map(::decorate))
    }
    val decoratedSearch = remember(state.search, sourceIndex) {
        state.search?.apps.orEmpty().map { app -> app.copy(
            availableSources = sourceIndex.sourcesFor(app.packageName, app.availableSources)) }
    }
    val decoratedFDroid = remember(state.settings.fdroidEnabled, state.fdroidResults, sourceIndex) {
        if (state.settings.fdroidEnabled) {
            state.fdroidResults.map { app ->
                app.copy(availableSources = sourceIndex.sourcesFor(app.packageName, app.availableSources))
            }
        } else {
            emptyList()
        }
    }
    val sourceSelectorFor: (String, dev.wystore.data.ManagedSource) -> (@Composable () -> Unit)? = { pkg, preview ->
        val choices = viewModel.sourceChoices(pkg)
        if (choices.size < 2) {
            null
        } else {
            {
                TvSourceSelector(
                    choices,
                    preview,
                    state.managed.firstOrNull { it.packageName == pkg }?.source,
                    viewModel::selectAppSource
                )
            }
        }
    }
    val catalogMode = state.settings.tvCatalog
    // The GitHub catalogue on a TV as on a phone, and gone from both when switched off in the
    // source settings.
    val githubEnabled = state.settings.githubEnabled
    val githubEntries = remember(githubEnabled, state.githubRepositories, state.managed) {
        if (githubEnabled) GitHubCatalog.entries(state.githubRepositories).map(viewModel::knownGitHubEntry) else emptyList()
    }
    val githubResults = remember(githubEnabled, searchQuery, state.githubRepositories, state.managed) {
        if (githubEnabled) GitHubCatalog.search(searchQuery, state.githubRepositories).map(viewModel::knownGitHubEntry) else emptyList()
    }
    var githubInstallDialog by remember { mutableStateOf<GitHubAsset?>(null) }
    var githubTransferPackage by remember { mutableStateOf<String?>(null) }
    val openGitHub: (GitHubCatalogEntry) -> Unit = { entry ->
        lastOpened = entry.tvKey()
        viewModel.openGitHubApp(entry)
    }
    val githubPage = state.githubApp.entry
    val githubInstalledApp = githubPage?.let { page ->
        state.installed.firstOrNull { installed ->
            state.managed.any { managed ->
                managed.githubRepository == page.repository && managed.packageName == installed.packageName
            } || page.packageName == installed.packageName
        }
    }
    val homeListState = rememberLazyListState()
    val homeRowStates = remember { mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>() }
    var fullScreen by remember { mutableStateOf(false) }
    val closePages = {
        openingPreview = null
        viewModel.clearDetails()
        viewModel.closeGitHubApp()
    }
    val selected = state.selected
    LaunchedEffect(state.detailsLoading, selected, githubPage) {
        openingPreview = TvCardOpeningPolicy.resolveRetainedPreview(
            current = openingPreview,
            detailsLoading = state.detailsLoading,
            hasSelectedApp = selected != null,
            hasGitHubPage = githubPage != null
        )
    }
    val vmDetailsPreview = state.detailsPreview
    val activeLoadingPreview: TvCardOpeningPreview? = remember(
        openingPreview,
        vmDetailsPreview,
        state.detailsLoading,
        selected,
        githubPage
    ) {
        when {
            selected != null || githubPage != null -> null
            TvCardOpeningPolicy.shouldShowLoadingCard(
                preview = openingPreview,
                detailsLoading = state.detailsLoading,
                hasSelectedApp = false,
                hasGitHubPage = false
            ) -> {
                val local = openingPreview
                val resolvedSource = vmDetailsPreview
                    ?.takeIf { local != null && it.packageName == local.packageName }
                    ?.source
                if (local != null && resolvedSource != null && resolvedSource != local.source) {
                    local.copy(source = resolvedSource)
                } else {
                    local
                }
            }
            vmDetailsPreview != null -> {
                if (openingPreview != null && openingPreview?.packageName == vmDetailsPreview.packageName) {
                    val resolvedSource = vmDetailsPreview.source ?: openingPreview?.source
                    openingPreview?.copy(source = resolvedSource)
                } else {
                    TvCardOpeningPreview(
                        packageName = vmDetailsPreview.packageName,
                        name = vmDetailsPreview.label.ifBlank { vmDetailsPreview.packageName },
                        iconUrl = vmDetailsPreview.iconUrl,
                        source = vmDetailsPreview.source
                    )
                }
            }
            else -> null
        }
    }
    val activeLoadingError = vmDetailsPreview?.error
    val hasDetailOverlay = selected != null || githubPage != null || activeLoadingPreview != null
    LaunchedEffect(catalogMode) {
        if (catalogMode != TvCatalog.TV) catalogViewModel.requirePhoneCatalog()
    }

    val packages = remember(state.installed, state.managed, state.installQueue, state.pendingUpdates) {
        TvPackageContext(state.installed, state.managed, state.installQueue, state.pendingUpdates)
    }
    val updateSummary = remember(packages) { TvUpdateSummaryPolicy.summarize(packages) }
    val githubInstall = remember(state.installQueue, githubPage, githubInstalledApp) {
        val repoRow = githubPage?.repository?.let { repo ->
            state.installQueue
                .filter { it.githubRepository == repo }
                .firstOrNull {
                    it.status.isInFlight ||
                        it.status == InstallQueueStatus.PAUSED ||
                        it.status == InstallQueueStatus.FAILED
                }
        }
        repoRow ?: githubInstalledApp?.packageName
            ?.let { state.installQueue.rowFor(it) }
            ?.takeIf {
                it.status.isInFlight ||
                    it.status == InstallQueueStatus.PAUSED ||
                    it.status == InstallQueueStatus.FAILED
            }
    }
    val actions = TvPackageActions(
        onEnqueue = { packageName ->
            // On the app page the page's own flow runs, which asks before taking over an app that
            // came from somewhere else; everywhere else it is the quick install the phone rows use.
            if (selected?.packageName == packageName) viewModel.installSelected() else viewModel.quickInstall(packageName)
        },
        onInstallDownloaded = onInstallPending,
        onDownloadNow = viewModel::downloadNow,
        onPause = viewModel::pauseDownload,
        onResume = viewModel::resumeDownload,
        onConfirmSource = viewModel::askAboutUnverifiedSource,
        onLaunch = viewModel::launchInstalledApp
    )

    // A TV is watched in a dark room, and TV firmware rarely reports a dark system theme: on a TV
    // "follow the system" means dark. A light or dark choice made by hand is kept as it is.
    val tvSettings = state.settings.toAppSettings().let { settings ->
        if (settings.themeMode == ThemeMode.SYSTEM) settings.copy(themeMode = ThemeMode.DARK) else settings
    }
    WyStoreTheme(settings = tvSettings, tv = true) {
    TvTheme(dark = ThemePolicy.isDark(tvSettings.themeMode, isSystemInDarkTheme())) {
        if (voiceError) {
            val retryFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos { }
                retryFocus.requestFocus()
            }
            dev.wystore.ui.components.HubAlertDialog(
                onDismissRequest = { voiceError = false },
                title = { androidx.compose.material3.Text(stringResource(R.string.tv_search_voice)) },
                text = { androidx.compose.material3.Text(stringResource(R.string.tv_voice_no_result)) },
                confirmButton = {
                    Box(Modifier.focusRequester(retryFocus).focusGroup()) {
                        dev.wystore.ui.components.DialogButton(primary = true, onClick = launchVoice) {
                            androidx.compose.material3.Text(stringResource(R.string.common_retry))
                        }
                    }
                },
                dismissButton = {
                    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        dev.wystore.ui.components.DialogButton(onClick = {
                            voiceError = false
                            destination = TvDestination.SEARCH
                            keyboardRequested = true
                        }) { androidx.compose.material3.Text(stringResource(R.string.tv_search_keyboard)) }
                        dev.wystore.ui.components.DialogButton(onClick = { voiceError = false }) {
                            androidx.compose.material3.Text(stringResource(R.string.common_close))
                        }
                    }
                }
            )
        }
        SharedRootDialogs(
            viewModel = viewModel,
            state = state,
            sourceFailureHelp = sourceFailureHelp,
            onSourceFailureHelpDismiss = { sourceFailureHelp = false }
        )

        LaunchedEffect(state.message) {
            state.message?.let {
                message = it
                viewModel.consumeMessage()
            }
        }
        LaunchedEffect(message) {
            if (message != null) {
                delay(MESSAGE_MILLIS)
                message = null
            }
        }

        BackHandler(enabled = hasDetailOverlay) {
            if (githubPage != null) {
                viewModel.closeGitHubApp()
            } else {
                openingPreview = null
                viewModel.clearDetails()
            }
        }
        // Registered after the app page's handler would be, but that page replaces the menu, so
        // the two are never enabled together. A settings page keeps its own, registered later.
        BackHandler(enabled = !hasDetailOverlay && (!tabsFocused || destination != TvDestination.HOME)) {
            if (!tabsFocused) {
                runCatching { tabFocus.getValue(destination).requestFocus() }
            } else {
                destination = TvDestination.HOME
                focusTabPending = true
            }
        }
        LaunchedEffect(destination, focusTabPending) {
            if (focusTabPending) {
                runCatching { tabFocus.getValue(destination).requestFocus() }
                focusTabPending = false
            }
        }

        // Ambient Wy Hub gradient behind a transparent TV Surface so the multi-stop atmospheric
        // backdrop shines through while every Text still inherits the theme's content colour.
        WyStoreGradientBackground(modifier = Modifier.fillMaxSize()) {
        androidx.tv.material3.Surface(
            modifier = Modifier.fillMaxSize(),
            colors = androidx.tv.material3.SurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground
            )
        ) {
        Box(
            Modifier
                .fillMaxSize()
                // The remote's search key opens search and listens, as it does in system TV apps.
                .onPreviewKeyEvent { event ->
                    val isSearchKey = event.key == Key.Search || event.key == Key.VoiceAssist
                    if (!isSearchKey || event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent isSearchKey
                    closePages()
                    destination = TvDestination.SEARCH
                    voiceRequested = true
                    true
                }
        ) {
                Column(Modifier.fillMaxSize()) {
                    // The menu stays on an app page too, as the phone's bar does; only a screenshot
                    // opened full screen covers it.
                    if (!(fullScreen && selected != null)) androidx.compose.foundation.layout.FlowRow(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = TvOverscanHorizontal,
                                end = TvOverscanHorizontal,
                                top = TvOverscanVertical,
                                bottom = 12.dp
                            ),
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(40.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                    ) {
                        TvBrand()
                        val m3Colors = androidx.compose.material3.MaterialTheme.colorScheme
                        val isDarkNav = m3Colors.surface.luminance() < 0.5f
                        val primaryDestinations = remember {
                            TvDestination.entries.filter { TvNavBarPolicy.isPrimaryTab(it.ordinal) }
                        }
                        val selectedPrimaryIndex = TvNavBarPolicy.selectedPrimaryIndex(destination.ordinal)
                        // 3+1 Wy Hub floating chrome: three primary tabs inside the frosted pill
                        // capsule paired with a separate circular Settings button inside one shared
                        // focus group so Left/Right/Down/Back D-pad traversal stays seamless.
                        Row(
                            modifier = Modifier
                                // Coming up from a screen lands on that screen's own tab; landing
                                // on whichever tab is nearest would switch to another screen.
                                .focusProperties { onEnter = { tabFocus.getValue(destination).requestFocus() } }
                                .focusGroup()
                                .onFocusChanged { tabsFocused = it.hasFocus },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                        ) {
                            TvGlassNavCapsule {
                                TabRow(
                                    selectedTabIndex = selectedPrimaryIndex ?: 0,
                                    containerColor = Color.Transparent,
                                    indicator = { tabPositions, doesTabRowHaveFocus ->
                                        selectedPrimaryIndex?.let { index ->
                                            tabPositions.getOrNull(index)?.let { currentTabPosition ->
                                                TabRowDefaults.PillIndicator(
                                                    currentTabPosition = currentTabPosition,
                                                    doesTabRowHaveFocus = doesTabRowHaveFocus,
                                                    activeColor = m3Colors.primary,
                                                    inactiveColor = m3Colors.primary.copy(
                                                        alpha = if (isDarkNav) 0.26f else 0.18f
                                                    )
                                                )
                                            }
                                        }
                                    }
                                ) {
                                    primaryDestinations.forEach { item ->
                                        val isSelected = destination == item
                                        val badgeText = if (item == TvDestination.MY_APPS) {
                                            TvUpdateSummaryPolicy.formatBadgeCount(updateSummary.totalBadgeCount)
                                        } else {
                                            null
                                        }
                                        val focusedOnAccent = tabsFocused && isSelected
                                        Tab(
                                            selected = isSelected,
                                            colors = TabDefaults.pillIndicatorTabColors(
                                                contentColor = m3Colors.onSurfaceVariant,
                                                selectedContentColor = m3Colors.onSurface,
                                                focusedContentColor = m3Colors.onPrimary,
                                                focusedSelectedContentColor = m3Colors.onPrimary
                                            ),
                                            onFocus = {
                                                // Moving onto another tab leaves an open page for that
                                                // tab's screen; coming up onto this one keeps it.
                                                if (destination != item) {
                                                    closePages()
                                                    settingsGooglePlayEntry = false
                                                    settingsEntry = null
                                                    destination = item
                                                }
                                            },
                                            onClick = { focusManager.moveFocus(FocusDirection.Down) },
                                            modifier = Modifier
                                                .focusRequester(tabFocus.getValue(item))
                                                .focusProperties {
                                                    when (item) {
                                                        TvDestination.HOME -> {
                                                            left = FocusRequester.Cancel
                                                            right = tabFocus.getValue(TvDestination.SEARCH)
                                                        }
                                                        TvDestination.SEARCH -> {
                                                            left = tabFocus.getValue(TvDestination.HOME)
                                                            right = tabFocus.getValue(TvDestination.MY_APPS)
                                                        }
                                                        TvDestination.MY_APPS -> {
                                                            left = tabFocus.getValue(TvDestination.SEARCH)
                                                            right = tabFocus.getValue(TvDestination.SETTINGS)
                                                        }
                                                        TvDestination.SETTINGS -> Unit
                                                    }
                                                }
                                                .tvPointerClick {
                                                    closePages()
                                                    settingsGooglePlayEntry = false
                                                    settingsEntry = null
                                                    destination = item
                                                    focusManager.moveFocus(FocusDirection.Down)
                                                }
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(item.icon, contentDescription = null, modifier = Modifier.size(21.dp))
                                                Spacer(Modifier.width(10.dp))
                                                Text(stringResource(item.labelRes), style = MaterialTheme.typography.titleSmall)
                                                if (badgeText != null) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (focusedOnAccent) m3Colors.onPrimary.copy(alpha = 0.24f)
                                                                else m3Colors.primary
                                                            )
                                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = badgeText,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = m3Colors.onPrimary,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            TvNavSettingsButton(
                                selected = TvNavBarPolicy.isSettingsSelected(destination.ordinal),
                                onFocus = {
                                    if (TvNavBarPolicy.shouldSelectSettingsOnFocus(
                                            currentOrdinal = destination.ordinal,
                                            navBarReady = navBarReady
                                        )
                                    ) {
                                        closePages()
                                        settingsGooglePlayEntry = false
                                        settingsEntry = null
                                        destination = TvDestination.SETTINGS
                                    }
                                },
                                onClick = {
                                    if (destination != TvDestination.SETTINGS) {
                                        closePages()
                                        settingsGooglePlayEntry = false
                                        settingsEntry = null
                                        destination = TvDestination.SETTINGS
                                    }
                                    focusManager.moveFocus(FocusDirection.Down)
                                },
                                modifier = Modifier
                                    .focusRequester(tabFocus.getValue(TvDestination.SETTINGS))
                                    .focusProperties {
                                        canFocus = navBarReady || destination == TvDestination.SETTINGS
                                        left = tabFocus.getValue(TvDestination.MY_APPS)
                                        right = FocusRequester.Cancel
                                    }
                            )
                        }
                    }

                    val takeFocus = !tabsFocused
                    Box(Modifier.weight(1f)) {
                        if (githubPage != null) {
                            TvGitHubAppScreen(
                                state = state.githubApp,
                                sourceSelector = (githubPage.packageName ?: githubInstalledApp?.packageName)?.let {
                                    sourceSelectorFor(it, dev.wystore.data.ManagedSource.GITHUB)
                                },
                                // Recognised as the phone page recognises it: through the record of what Wy Store
                                // installed, or by the package a curated entry states.
                                installedApp = githubInstalledApp,
                                managedApp = state.managed.firstOrNull { it.packageName == githubInstalledApp?.packageName },
                                install = githubInstall,
                                onPauseDownload = viewModel::pauseDownload,
                                onResumeDownload = viewModel::resumeDownload,
                                onCancelInstall = viewModel::cancelAwaitingInstall,
                                onCancelDownload = viewModel::queueCancel,
                                continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                                onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                                onAdoptInstalled = {
                                    githubInstalledApp?.let { viewModel.adoptFromRepository(it, githubPage.repository) }
                                },
                                onInstallAsset = {
                                    githubTransferPackage = null
                                    githubInstallDialog = it
                                },
                                onTransferAsset = { asset ->
                                    githubInstalledApp?.packageName?.let { packageName ->
                                        githubTransferPackage = packageName
                                        githubInstallDialog = asset
                                    }
                                },
                                onOpenInstalled = viewModel::launchInstalledApp,
                                onUninstall = viewModel::uninstall,
                                onRetry = viewModel::retryGitHubApp
                            )
                        } else if (selected != null) {
                            val selectedQueueItem = state.installQueue.rowFor(selected.packageName)
                            TvDetailsScreen(
                                app = selected,
                                sourceSelector = sourceSelectorFor(selected.packageName, selected.source),
                                onVerifySource = { viewModel.beginSourceVerification(selected) },
                                state = PackageUiStateReducer.reduce(
                                    app = selected,
                                    installed = state.installed.firstOrNull { it.packageName == selected.packageName },
                                    managed = state.managed.firstOrNull { it.packageName == selected.packageName },
                                    queueItem = selectedQueueItem,
                                    pendingUpdate = state.pendingUpdates.firstOrNull { it.packageName == selected.packageName },
                                    resources = context.resources
                                ),
                                queueItem = selectedQueueItem,
                                onCancelInstall = viewModel::cancelAwaitingInstall,
                                onCancelDownload = viewModel::queueCancel,
                                installed = state.installed.firstOrNull { it.packageName == selected.packageName },
                                managedApp = state.managed.firstOrNull { it.packageName == selected.packageName },
                                continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                                onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                                loading = state.detailsLoading,
                                // Marked the way its card was: a phone app opened from among TV apps.
                                forPhone = catalogMode == TvCatalog.BOTH && catalog.apps.none { it.packageName == selected.packageName },
                                actions = actions,
                                onUninstall = viewModel::uninstall,
                                onFullScreenChange = { fullScreen = it }
                            )
                        } else if (activeLoadingPreview != null) {
                            TvDetailsLoadingScreen(
                                preview = activeLoadingPreview,
                                error = activeLoadingError,
                                onRetry = if (!activeLoadingError.isNullOrBlank()) {
                                    {
                                        if (vmDetailsPreview != null) {
                                            viewModel.retryDetailsLoading()
                                        } else {
                                            val source = activeLoadingPreview.source ?: dev.wystore.data.ManagedSource.RUSTORE
                                            viewModel.openDetailsFromSource(
                                                packageName = activeLoadingPreview.packageName,
                                                preferred = source,
                                                label = activeLoadingPreview.name,
                                                iconUrl = activeLoadingPreview.iconUrl
                                            )
                                        }
                                    }
                                } else null,
                                onCancel = {
                                    openingPreview = null
                                    viewModel.clearDetails()
                                }
                            )
                        } else when (destination) {
                            TvDestination.HOME -> TvHomeScreen(
                                catalog = decoratedCatalog,
                                libraryApps = foreignLibraryApps,
                                onOpenLibrary = openLibrary,
                                onOpenAppCard = openAppCard,
                                onOpenLibraryCard = openLibraryCard,
                                catalogMode = catalogMode,
                                packages = packages,
                                firstFocus = contentFocus,
                                takeFocus = takeFocus,
                                restoreFocusTo = lastOpened,
                                onOpenApp = openApp,
                                onRetry = catalogViewModel::retry,
                                onOpenMyApps = { destination = TvDestination.MY_APPS },
                                githubEntries = githubEntries,
                                onOpenGitHub = openGitHub,
                                listState = homeListState,
                                rowStates = homeRowStates
                            )
                            TvDestination.SEARCH -> TvSearchScreen(
                                restoreFocusTo = lastOpened,
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                catalogMode = catalogMode,
                                catalogApps = decoratedCatalog.apps,
                                rustoreQuery = state.query,
                                rustoreResults = decoratedSearch,
                                libraryEnabled = state.settings.libraryEnabled,
                                libraryResults = libraryApps.filter { it.name.contains(searchQuery, true) || it.packageName.contains(searchQuery, true) },
                                libraryError = if (state.settings.libraryEnabled) state.libraryError else null,
                                onRetryLibrary = viewModel::retryLibraryCatalog,
                                onOpenLibrary = openLibrary,
                                onOpenAppCard = openAppCard,
                                onOpenLibraryCard = openLibraryCard,
                                onOpenFDroidCard = openFDroidCard,
                                fdroidEnabled = state.settings.fdroidEnabled,
                                fdroidResults = decoratedFDroid,
                                fdroidLoading = state.fdroidLoading,
                                fdroidError = state.fdroidError,
                                onSearchFDroid = { viewModel.searchFDroid(it) },
                                onOpenFDroid = openFDroid,
                                rustoreSearching = state.searching,
                                rustoreError = state.searchError,
                                packages = packages,
                                fieldFocus = contentFocus,
                                takeFocus = takeFocus,
                                onSearchRustore = viewModel::search,
                                onOpenApp = openApp,
                                githubEnabled = githubEnabled,
                                githubResults = githubResults,
                                onOpenGitHub = openGitHub,
                                startVoice = voiceRequested,
                                onVoiceStarted = { voiceRequested = false },
                                voiceAvailable = voiceIntent != null,
                                onVoiceSearch = launchVoice,
                                startTyping = keyboardRequested,
                                onTypingStarted = { keyboardRequested = false }
                            )
                            TvDestination.MY_APPS -> TvMyAppsScreen(
                                packages = packages,
                                selfInstalledApp = state.selfInstalledApp,
                                continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                                onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                                packageIcons = state.packageIcons,
                                checking = state.updateCheckTask?.active == true,
                                firstFocus = contentFocus,
                                takeFocus = takeFocus,
                                actions = actions,
                                onCheckUpdates = { viewModel.checkForUpdates() },
                                onUpdateAll = viewModel::updateAll,
                                onCancel = viewModel::queueCancel,
                                onCancelInstall = viewModel::cancelAwaitingInstall,
                                onOpenManaged = { app ->
                                    lastOpened = app.packageName
                                    openingPreview = TvCardOpeningPolicy.fromManagedApp(
                                        app = app,
                                        iconUrl = state.packageIcons[app.packageName]
                                    )
                                    // The GitHub page, as from Home, or the catalogue page.
                                    viewModel.openAppPage(app.packageName, app.label)
                                },
                                onOpenRecentUpdate = { entry ->
                                    lastOpened = entry.packageName
                                    openingPreview = TvRecentUpdatesPolicy.openingPreview(
                                        entry = entry,
                                        iconUrl = state.packageIcons[entry.packageName]
                                    )
                                    viewModel.openAppPage(entry.packageName, entry.label, entry.githubRepository)
                                },
                                onWhatsNew = viewModel::showWhatsNew
                            )
                            // The phone's settings, as they are: every option stays reachable on a
                            // TV, including the device type for anyone the detection got wrong.
                            TvDestination.SETTINGS -> {
                                val settingsColors = androidx.compose.material3.MaterialTheme.colorScheme
                                val settingsPrimary = settingsColors.primary
                                val isDarkSettings = settingsColors.surface.luminance() < 0.5f
                                val settingsIndication = remember(isDarkSettings, settingsPrimary) {
                                    dev.wystore.ui.components.wyTactileIndication(
                                        isDark = isDarkSettings,
                                        color = settingsPrimary,
                                        spec = TvFocusMotionPolicy.settingsTactileVeilSpec()
                                    )
                                }
                                CompositionLocalProvider(
                                    LocalBottomBarInset provides TvOverscanVertical,
                                    // Phone Settings rows use LocalIndication (wyTactileIndication),
                                    // while Material controls read LocalRippleConfiguration. Override
                                    // both with a TV-legible primary focus veil readable from a sofa.
                                    androidx.compose.foundation.LocalIndication provides settingsIndication,
                                    LocalRippleConfiguration provides RippleConfiguration(
                                        color = settingsPrimary,
                                        rippleAlpha = TvSettingsFocusAlpha
                                    )
                                ) {
                                    // The phone's settings keep a phone's margin; a TV crops its edges,
                                    // so the rest of the overscan margin is added around them.
                                    androidx.compose.runtime.key(settingsRequestId) { SettingsScreen(
                                        modifier = Modifier.padding(horizontal = TvOverscanHorizontal - ScreenPadding),
                                        settings = state.settings,
                                        openGooglePlayUpdates = settingsGooglePlayEntry,
                                        initialEntry = settingsEntry,
                                        rootAvailable = state.rootAvailable,
                                        managedCount = state.managed.size,
                                        githubCount = state.githubRepositories.size,
                                        onSave = viewModel::saveSettings,
                                        onCheckRoot = viewModel::checkRoot,
                                        onExportUri = viewModel::exportBackupToUri,
                                        onImportUri = { uri, merge -> viewModel.importBackupFromUri(uri, merge) },
                                        onExportJson = viewModel::exportBackupJson,
                                        onRestoreJson = viewModel::restoreBackupJson,
                                        selfUpdate = state.selfUpdate,
                                        selfUpdateQueueItem = state.installQueue.rowFor(dev.wystore.BuildConfig.APPLICATION_ID),
                                        selfUpdatePending = state.pendingUpdates.firstOrNull { it.packageName == dev.wystore.BuildConfig.APPLICATION_ID },
                                        onCheckSelfUpdate = viewModel::checkSelfUpdate,
                                        onInstallSelfUpdate = viewModel::installSelfUpdate,
                                        onInstallDownloadedSelfUpdate = { onInstallPending(dev.wystore.BuildConfig.APPLICATION_ID) },
                                        onCancelSelfUpdateDownload = viewModel::queueCancel,
                                        shizukuStatus = state.shizukuStatus,
                                        onRefreshShizuku = viewModel::refreshShizukuStatus,
                                        onRequestShizukuPermission = viewModel::requestShizukuPermission,
                                        onSetPreferredInstallMethod = viewModel::setPreferredInstallMethod,
                                        libraryAppsCount = state.libraryCards.size,
                                        libraryUpdatedAtMillis = state.libraryUpdatedAtMillis,
                                        libraryRefreshing = state.libraryRefreshing,
                                        onRefreshLibraryCatalog = viewModel::refreshLibraryCatalog,
                                        githubRepositories = state.githubRepositories,
                                        onAddGitHubRepository = viewModel::addCustomGitHubRepository,
                                        onRemoveGitHubRepository = viewModel::removeGitHubRepository,
                                        onSetFDroidEnabled = viewModel::setFDroidEnabled,
                                        onSetFDroidIzzyEnabled = viewModel::setFDroidIzzyEnabled,
                                        onAddFDroidRepository = viewModel::addFDroidRepository,
                                        onRemoveFDroidRepository = viewModel::removeFDroidRepository,
                                        onToggleFDroidRepository = viewModel::toggleFDroidRepository,
                                        onSetUpdateNotificationSoundEnabled = viewModel::setUpdateNotificationSoundEnabled,
                                        onSetDeltaPatchingEnabled = viewModel::setDeltaPatchingEnabled,
                                        onRunOnboarding = null
                                    ) }
                                }
                            }
                        }
                    }
                }

            message?.let {
                TvMessageBanner(it, Modifier.align(Alignment.BottomCenter))
            }

            githubInstallDialog?.let { asset ->
                val transferPackage = githubTransferPackage
                val transferInstalled = state.installed.firstOrNull { it.packageName == transferPackage }
                val handover = transferInstalled?.let { ownershipHandover(context, it) }
                val transferRelease = dev.wystore.data.GitHubReleasePolicy.releaseForAsset(
            state.githubApp.releases, asset.id, state.githubSelectedRelease
        )
                val closeDialog = {
                    githubInstallDialog = null
                    githubTransferPackage = null
                }
                val showConfirm = transferPackage == null || handover == OwnershipHandover.REINSTALL
                val dialogPrimaryFocus = remember { FocusRequester() }
                LaunchedEffect(asset.id) {
                    androidx.compose.runtime.withFrameNanos { }
                    runCatching { dialogPrimaryFocus.requestFocus() }
                }
                dev.wystore.ui.components.HubAlertDialog(
                    onDismissRequest = closeDialog,
                    title = {
                        androidx.compose.material3.Text(stringResource(
                            if (transferPackage != null) R.string.details_take_over else R.string.dialog_github_install_title
                        ))
                    },
                    text = {
                        if (transferInstalled != null && handover != null) {
                            dev.wystore.ui.components.OwnershipTransferDetails(
                                installed = transferInstalled, targetVersion = transferRelease?.tagName,
                                handover = handover, assetName = asset.name, targetIsReleaseTag = true,
                                modifier = Modifier.verticalScroll(rememberScrollState())
                            )
                        } else {
                            androidx.compose.material3.Text(stringResource(R.string.dialog_github_install_text, asset.name))
                        }
                    },
                    confirmButton = {
                        if (showConfirm) {
                            Box(Modifier.focusRequester(dialogPrimaryFocus).focusGroup()) {
                                dev.wystore.ui.components.DialogButton(
                                    primary = true,
                                    onClick = {
                                        closeDialog()
                                        if (transferPackage != null) {
                                            if (viewModel.confirmGitHubTransfer(asset, transferPackage)) {
                                                viewModel.uninstall(transferPackage)
                                            }
                                        } else {
                                            viewModel.installGitHubAsset(asset)
                                        }
                                    }
                                ) {
                                    androidx.compose.material3.Text(stringResource(
                                        if (transferPackage != null) R.string.dialog_replace_confirm else R.string.common_install
                                    ))
                                }
                            }
                        }
                    },
                    dismissButton = {
                        Box(
                            if (!showConfirm) Modifier.focusRequester(dialogPrimaryFocus).focusGroup()
                            else Modifier
                        ) {
                            dev.wystore.ui.components.DialogButton(onClick = closeDialog) {
                                androidx.compose.material3.Text(stringResource(R.string.common_cancel))
                            }
                        }
                    }
                )
            }
        }
        }
        }
    }
    }
}

private const val MESSAGE_MILLIS = 4_000L

/** The app's wordmark and a "TV" label, so a screenshot says which version this is. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvBrand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        WyStoreWordmark(
            height = 24.dp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(10.dp))
        TvBadge(
            stringResource(R.string.tv_brand_badge),
            container = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary
        )
    }
}

private val TvSettingsFocusAlpha = RippleAlpha(
    draggedAlpha = TvFocusMotionPolicy.SETTINGS_DRAGGED_ALPHA,
    focusedAlpha = TvFocusMotionPolicy.SETTINGS_FOCUSED_ALPHA,
    hoveredAlpha = TvFocusMotionPolicy.SETTINGS_HOVERED_ALPHA,
    pressedAlpha = TvFocusMotionPolicy.SETTINGS_PRESSED_ALPHA
)
