package dev.wystore.ui.navigation

import dev.wystore.ui.components.OwnershipHandoverNotice
import dev.wystore.ui.components.ownershipHandover
import dev.wystore.data.OwnershipHandover
import dev.wystore.ui.components.DialogButton
import dev.wystore.ui.components.HubAlertDialog
import dev.wystore.githubRowFor
import dev.wystore.rowFor
import androidx.activity.compose.BackHandler
import dev.wystore.background.UpdateCheckPolicy
import dev.wystore.ui.components.SourceFailureDialog
import dev.wystore.ui.components.UnverifiedSourceDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.wystore.BuildConfig
import dev.wystore.R
import dev.wystore.StoreViewModel
import dev.wystore.data.GitHubAsset
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.wystore.data.StoreApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreCategory
import androidx.compose.ui.platform.LocalContext
import dev.wystore.ui.catalog.CategoryScreen
import dev.wystore.ui.catalog.CategoryViewModel
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.LocalAppUninstaller
import dev.wystore.ui.library.AdoptionDialog
import dev.wystore.ui.components.WySnackbarHost
import dev.wystore.ui.details.AppDetailsScreen
import dev.wystore.ui.home.HomeViewModel
import dev.wystore.ui.github.GitHubAppScreen
import dev.wystore.ui.github.GitHubReleaseDetailsScreen
import dev.wystore.ui.github.GitHubScreen
import dev.wystore.ui.library.LibraryScreen
import dev.wystore.ui.search.SearchScreen
import dev.wystore.ui.settings.SettingsScreen
import dev.wystore.updates.UserConfirmedInstaller
import dev.wystore.ui.updates.UpdatesScreen

@Composable
fun WyStoreRoot(
    viewModel: StoreViewModel,
    onInstallPending: (String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    var destination by rememberSaveable(stateSaver = WyStoreDestination.Saver) {
        mutableStateOf<WyStoreDestination>(WyStoreDestination.Home)
    }
    val navigationRequest by viewModel.navigationRequest.collectAsState()
    var settingsGooglePlayEntry by rememberSaveable { mutableStateOf(false) }
    var settingsEntry by rememberSaveable { mutableStateOf<dev.wystore.ui.settings.SettingsEntry?>(null) }
    var settingsRequestId by rememberSaveable { mutableStateOf(0) }
    // Tapping the search pill on Home looks like tapping a text field, so the real field on Search
    // takes focus and opens the keyboard once it arrives.
    var focusSearchOnOpen by rememberSaveable { mutableStateOf(false) }
    // The open app page lives in the ViewModel, which does not survive process death: backgrounding
    // the app on a store page and coming back after Android reclaimed the process dropped the user
    // on a bare tab. The package name is small and saveable, so the page is reopened from it.
    var openedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    // Captured during the very first composition, before any effect can run. Reading it later
    // would be too late: the effect that tracks the open page runs first and would have written
    // the current (empty) selection over the value that was just restored.
    val restoredPackage = remember { openedPackage }
    LaunchedEffect(navigationRequest) {
        if (navigationRequest == "google_play_settings") {
            openedPackage = null
            settingsGooglePlayEntry = true
            settingsEntry = null
            settingsRequestId++
            destination = WyStoreDestination.Settings
            viewModel.consumeNavigationRequest()
        }
        if (navigationRequest == "source_settings" || navigationRequest == "about_settings") {
            openedPackage = null
            settingsGooglePlayEntry = false
            settingsEntry = if (navigationRequest == "source_settings") dev.wystore.ui.settings.SettingsEntry.SOURCES else dev.wystore.ui.settings.SettingsEntry.ABOUT
            settingsRequestId++
            destination = WyStoreDestination.Settings
            viewModel.consumeNavigationRequest()
        }
        if (navigationRequest == "library") {
            openedPackage = null
            viewModel.clearDetails()
            viewModel.closeGitHubApp()
            destination = WyStoreDestination.Library
            viewModel.consumeNavigationRequest()
        }
    }
    LaunchedEffect(Unit) {
        if (navigationRequest != "library") {
            restoredPackage?.takeIf { state.selected == null }?.let(viewModel::openDetails)
        }
    }
    // Only ever records an open page. Closing one clears the record explicitly, so a transient
    // null while details load cannot wipe it.
    LaunchedEffect(state.selected?.packageName) {
        state.selected?.packageName?.let { openedPackage = it }
    }

    val homeViewModel: HomeViewModel = viewModel()
    val homeState by homeViewModel.uiState.collectAsState()
    val categoryViewModel: CategoryViewModel = viewModel()
    val categoryState by categoryViewModel.uiState.collectAsState()
    val openCategory: (StoreCategory) -> Unit = { category ->
        categoryViewModel.open(category)
        destination = WyStoreDestination.Category(category.slug)
    }
    var installDialog by remember { mutableStateOf(false) }
    var forceDialog by remember { mutableStateOf<ManagedApp?>(null) }
    // What is on the phone and what the catalogue offers in its place, for a handover that cannot
    // happen as an install and has to go through a removal.
    // The same offer made from a stopped queue row, where the signature is what stands in the way.
    var queueReplaceDialog by remember { mutableStateOf<dev.wystore.InstallQueueItem?>(null) }
    var preparingQueueReplacement by remember { mutableStateOf(false) }
    var githubInstallDialog by remember { mutableStateOf<GitHubAsset?>(null) }
    var githubTransferPackage by remember { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val context = LocalContext.current
    val allCategoriesTitle = stringResource(R.string.home_all_apps)
    // Whose sections to browse by. Both sets come back merged from the catalogue; which of them is
    // shown is a setting rather than a fetch, so switching is instant and costs no request.
    val visibleCategories = remember(homeState.categories, state.settings.sourceCategories, state.settings.libraryEnabled) {
        val curated = { slug: String -> slug.startsWith("wy-") }
        val existing = homeState.categories.filter { curated(it.slug) != state.settings.sourceCategories }
            .ifEmpty { homeState.categories }
        if (state.settings.libraryEnabled) listOf(StoreCategory("wy-foreign", "Foreign apps", titleRes = R.string.wy_category_foreign)) + existing
        else existing.filterNot { it.slug == "wy-foreign" }
    }
    val sourceSelector: @Composable (String, dev.wystore.data.ManagedSource) -> Unit = { packageName, preview ->
        dev.wystore.ui.components.AppSourceSelector(viewModel.sourceChoices(packageName), preview,
            state.managed.firstOrNull { it.packageName == packageName }?.source, viewModel::selectAppSource)
    }

    // The one failure the user cannot retry their way out of, because it is not theirs.
    var sourceFailureHelp by rememberSaveable { mutableStateOf(false) }

    BackHandler(
        enabled = state.selected != null ||
            state.githubSelectedRelease != null ||
            state.githubApp.entry != null ||
            destination != WyStoreDestination.Home
    ) {
        when {
            state.githubSelectedRelease != null -> viewModel.closeGitHubRelease()
            state.githubApp.entry != null -> viewModel.closeGitHubApp()
            state.selected != null -> {
                openedPackage = null
                viewModel.clearDetails()
            }
            else -> destination = WyStoreDestination.Home
        }
    }


    LaunchedEffect(state.message) {
        state.message?.let {
            snackbars.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val selected = state.selected
    val githubSelectedRelease = state.githubSelectedRelease

    val githubApp = state.githubApp
    // App, release and GitHub pages open inside the Scaffold, in place of the tab's screen: the
    // navigation bar stays on them, and so does the snackbar host - which, when the pages replaced
    // the Scaffold, was not on screen for anything said while one was open.
    Box(Modifier.fillMaxSize().then(Modifier.background(androidx.compose.material3.MaterialTheme.colorScheme.background)),
        contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            // Every screen carries its own Scaffold and top bar, and those already stand clear of
            // the status bar. Letting this one reserve the system bars too pushed each title down
            // by a second status bar's worth - an empty strip above every screen.
            contentWindowInsets = WindowInsets(0),
            snackbarHost = {
                // Both, stacked: the install queue outlasts any snackbar and needs somewhere to
                // live, but replacing the host with it would swallow every message raised during
                // exactly the stretch when something is most likely to go wrong.
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    dev.wystore.ui.components.InstallQueueBanner(
                        current = state.installAllCurrent,
                        waiting = state.installAllRemaining.size
                    )
                    WySnackbarHost(snackbars)
                }
            },
            bottomBar = {
                FloatingNavigationBar(
                    currentDestination = destination,
                    onNavigate = {
                        // A tab leaves whatever page is open on top of the current one.
                        viewModel.closeGitHubRelease()
                        viewModel.closeGitHubApp()
                        if (state.selected != null) {
                            openedPackage = null
                            viewModel.clearDetails()
                        }
                        focusSearchOnOpen = false
                        settingsGooglePlayEntry = false
                        settingsEntry = null
                        destination = it
                    }
                )
            }
        ) { padding ->
            // The bar's height reaches the screens as content padding rather than as layout
            // padding: reserving it made the bar a band the list stopped above, with an empty
            // strip of background underneath.
            val screenModifier = Modifier.fillMaxSize()
            CompositionLocalProvider(
                // The install banner stays up for as long as Android is asked one dialog after
                // another, and it sat over the last rows of every list; while it is up, the lists
                // leave it room as they do for the bar.
                LocalBottomBarInset provides padding.calculateBottomPadding() +
                    if (state.installAllCurrent != null || state.installAllRemaining.isNotEmpty()) 60.dp else 0.dp,
                LocalAppUninstaller provides viewModel::uninstall
            ) {
                if (githubApp.entry != null && githubSelectedRelease == null) {
                    val githubInstalled = state.installed.firstOrNull { installed ->
                        // What Wy Store installed itself carries the link in its managed record; a curated
                        // entry that states its package is recognised however the app got onto the phone.
                        state.managed.any { managed ->
                            managed.githubRepository == githubApp.entry.repository &&
                                managed.packageName == installed.packageName
                        } || githubApp.entry.packageName == installed.packageName
                    }
                    GitHubAppScreen(
                        state = githubApp,
                        sourceSelector = { (githubApp.entry?.packageName ?: githubInstalled?.packageName)?.let { sourceSelector(it, dev.wystore.data.ManagedSource.GITHUB) } },
                        installedApp = githubInstalled,
                        managedApp = state.managed.firstOrNull { it.packageName == githubInstalled?.packageName },
                        continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                        onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                        onBack = viewModel::closeGitHubApp,
                        onInstallAsset = { githubTransferPackage = null; githubInstallDialog = it },
                        onTransferAsset = { asset ->
                            githubTransferPackage = githubInstalled?.packageName
                            githubInstallDialog = asset
                        },
                        onOpenInstalled = viewModel::launchInstalledApp,
                        onRetry = viewModel::retryGitHubApp,
                        onOpenRelease = viewModel::openGitHubRelease,
                        installedManaged = githubInstalled != null &&
                            state.managed.any { it.packageName == githubInstalled.packageName },
                        onAdoptInstalled = {
                            githubInstalled?.let { viewModel.adoptFromRepository(it, githubApp.entry.repository) }
                        },
                        install = state.installQueue.githubRowFor(githubApp.entry.repository),
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall
                    )
                } else if (githubSelectedRelease != null) {
                    GitHubReleaseDetailsScreen(
                        release = githubSelectedRelease,
                        install = state.installQueue.githubRowFor(state.githubActiveRepository),
                        onBack = viewModel::closeGitHubRelease,
                        onInstall = { githubInstallDialog = it },
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall
                    )
                } else if (selected != null) {
                    val selectedInstalled = state.installed.firstOrNull { it.packageName == selected.packageName }
                    val selectedManaged = state.managed.firstOrNull { it.packageName == selected.packageName }
                    AppDetailsScreen(
                        app = selected,
                        sourceSelector = { sourceSelector(selected.packageName, selected.source) },
                        onVerifySource = { viewModel.beginSourceVerification(selected) },
                        installed = selectedInstalled,
                        managedApp = selectedManaged,
                        continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                        onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                        pendingUpdate = state.pendingUpdates.firstOrNull { it.packageName == selected.packageName && it.source == selected.source },
                        rootAvailable = state.rootAvailable,
                        busy = state.detailsLoading,
                        queueItem = state.installQueue.rowFor(selected.packageName),
                        reviewsLoading = state.reviewsLoading,
                        canLoadMoreReviews = selected.source == ManagedSource.RUSTORE &&
                            selected.packageName !in state.fullReviewsLoaded,
                        onLoadMoreReviews = viewModel::loadAllReviews,
                        onBack = {
                            openedPackage = null
                            viewModel.clearDetails()
                        },
                        onLaunch = viewModel::launchInstalledApp,
                        onInstallPending = onInstallPending,
                        onInstall = {
                            if (selectedInstalled != null && selectedManaged == null) installDialog = true
                            else viewModel.installSelected()
                        },
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedInstalled,
                        onReplace = { viewModel.beginSourceReplacement(selected) },
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall,
                        onResume = viewModel::queueResume
                    )
                } else when (destination) {
                    WyStoreDestination.Home -> dev.wystore.ui.home.HomeScreen(
                        modifier = screenModifier,
                        searchQuery = state.query,
                        pendingUpdates = state.pendingUpdates,
                        featuredApps = homeState.featuredApps.map(viewModel::decorateSources),
                        categories = visibleCategories,
                        catalogLoading = homeState.loading,
                        catalogStale = homeState.stale,
                        catalogError = homeState.error,
                        installed = state.installed,
                        installedLoaded = state.installedLoaded,
                        managed = state.managed,
                        queue = state.installQueue,
                        onSearchClick = {
                            focusSearchOnOpen = true
                            destination = WyStoreDestination.Search
                        },
                        onAppClick = { packageName -> viewModel.openDetailsFromSource(packageName, dev.wystore.data.ManagedSource.RUSTORE) },
                        onCategoryClick = openCategory,
                        // Running out of rail widens the choice; it used to replace it with one
                        // long list of every app the source has, which is a different question.
                        onAllCategoriesClick = { destination = WyStoreDestination.Categories },
                        categoryPreviews = homeState.categoryPreviews,
                        onNeedCategoryPreview = homeViewModel::requestCategoryPreview,
                        onOpenGitHub = { destination = WyStoreDestination.GitHub },
                        onUpdatesClick = { destination = WyStoreDestination.Updates },
                        // Downloading what is already verified is the point of the queue; a metadata
                        // re-check here would leave ready updates untouched.
                        githubPicks = if (state.settings.githubEnabled) {
                            dev.wystore.data.GitHubCatalog.entries(state.githubRepositories).map(viewModel::knownGitHubEntry)
                        } else {
                            emptyList()
                        },
                        onGitHubPickClick = viewModel::openGitHubApp,
                        onUpdateAll = { viewModel.updateAll() },
                        onRetryCatalog = homeViewModel::retry,
                        // The one button that says what it will do used to open the app's page
                        // instead of doing it.
                        onInstall = viewModel::quickInstall,
                        onInstallDownloaded = onInstallPending,
                        onDownloadNow = viewModel::downloadNow,
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload,
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onLaunch = viewModel::launchInstalledApp
                    )
                    is WyStoreDestination.Category -> CategoryScreen(
                        state = categoryState,
                        installed = state.installed,
                        installedLoaded = state.installedLoaded,
                        managed = state.managed,
                        queue = state.installQueue,
                        pendingUpdates = state.pendingUpdates,
                        modifier = screenModifier,
                        onBack = { destination = WyStoreDestination.Home },
                        onAppClick = { packageName -> viewModel.openDetailsFromSource(packageName,
                            if (categoryState.slug == "wy-foreign") dev.wystore.data.ManagedSource.WY_STORE else dev.wystore.data.ManagedSource.RUSTORE) },
                        onPreviousPage = categoryViewModel::previousPage,
                        onNextPage = categoryViewModel::nextPage,
                        onRetry = categoryViewModel::retry,
                        onInstall = { pkg -> viewModel.quickInstallFromSource(pkg,
                            if (categoryState.slug == "wy-foreign") dev.wystore.data.ManagedSource.WY_STORE else dev.wystore.data.ManagedSource.RUSTORE) },
                        onInstallDownloaded = onInstallPending,
                        onDownloadNow = viewModel::downloadNow,
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload,
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onLaunch = viewModel::launchInstalledApp
                    )
                    WyStoreDestination.Search -> {
                        val activeSearchSources = state.settings.searchSources.within(
                            githubEnabled = state.settings.githubEnabled,
                            libraryEnabled = state.settings.libraryEnabled,
                            fdroidEnabled = state.settings.fdroidEnabled
                        )
                        SearchScreen(
                            modifier = screenModifier,
                            query = state.query,
                            apps = dev.wystore.data.AppSourceIdentity.merge(
                                (if (activeSearchSources.includesRuStore) state.search?.apps.orEmpty() else emptyList()) +
                                    (if (activeSearchSources.includesLibrary) viewModel.librarySearchResults() else emptyList()) +
                                    (if (activeSearchSources.includesFDroid && state.settings.fdroidEnabled) state.fdroidResults else emptyList())
                            ).map(viewModel::decorateSources),
                            total = state.search?.total,
                            busy = state.searching || state.fdroidLoading,
                            operation = state.operation,
                            installed = state.installed,
                            queue = state.installQueue,
                            pendingUpdates = state.pendingUpdates,
                            onInstallPending = onInstallPending,
                            // Switched off in the source settings means gone from search too, not only
                            // from Home: the results used to keep appearing.
                            githubResults = if (state.settings.githubEnabled) state.githubSearchResults.map(viewModel::knownGitHubEntry) else emptyList(),
                            onOpenGitHubApp = viewModel::openGitHubApp,
                            sources = state.settings.searchSources,
                            githubEnabled = state.settings.githubEnabled,
                            libraryEnabled = state.settings.libraryEnabled,
                            fdroidEnabled = state.settings.fdroidEnabled,
                            onSourcesChange = { chosen ->
                                viewModel.saveSettings(state.settings.copy(searchSources = chosen))
                            },
                            onSearchLocal = viewModel::searchLocal,
                            onSearch = viewModel::search,
                            onLoadMore = viewModel::searchMore,
                            onOpen = { app -> viewModel.openDetailsFromSource(app.packageName, app.source) },
                            onQuickInstall = viewModel::quickInstall,
                            onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                            onLaunch = viewModel::launchInstalledApp,
                            error = state.searchError,
                            libraryError = state.libraryError,
                            onRetryLibrary = viewModel::retryLibraryCatalog,
                            onClear = viewModel::clearSearch,
                            autoFocus = focusSearchOnOpen,
                            onAutoFocusConsumed = { focusSearchOnOpen = false }
                        )
                    }
                    WyStoreDestination.GitHub -> GitHubScreen(
                        modifier = screenModifier,
                        repositories = state.githubRepositories,
                        activeRepository = state.githubActiveRepository,
                        releases = state.githubReleases,
                        loading = state.githubLoading,
                        install = state.installQueue.githubRowFor(state.githubActiveRepository),
                        catalog = dev.wystore.data.GitHubCatalog.entries(state.githubRepositories).map(viewModel::knownGitHubEntry),
                        onLoad = viewModel::loadGitHubRepository,
                        onOpen = viewModel::openGitHubRelease,
                        onOpenCatalogEntry = viewModel::openGitHubApp,
                        onRemove = viewModel::removeGitHubRepository,
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall,
                        installed = state.installed,
                        managed = state.managed
                    )
                    WyStoreDestination.Updates -> UpdatesScreen(
                        modifier = screenModifier,
                        managed = state.managed,
                        installed = state.installed,
                        pendingUpdates = state.pendingUpdates,
                        updateCheckTask = state.updateCheckTask,
                        lastUpdateCheck = state.lastUpdateCheck,
                        queue = state.installQueue,
                        packageIcons = state.packageIcons,
                        installsWhatItFinds = UpdateCheckPolicy.checkWillInstallWhatItFinds(
                            autoDownloadEnabled = state.settings.autoDownloadUpdates,
                            autoInstallEnabled = state.settings.autoInstallUpdates
                        ),
                        onCheckUpdates = { viewModel.checkForUpdates() },
                        onUpdateAll = { viewModel.updateAll() },
                        onOpen = { managedApp -> viewModel.openAppPage(managedApp.packageName, managedApp.label) },
                        onInstallPending = onInstallPending,
                        onDiscardPending = viewModel::discardPendingUpdate,
                        onQueueRetry = viewModel::queueRetry,
                        onQueueCancel = viewModel::queueCancel,
                        onQueueSkip = viewModel::queueSkip,
                        onQueueDownload = viewModel::queueDownload,
                        onQueueDiscard = viewModel::queueDiscard,
                        onQueueReplace = { if (it.source == dev.wystore.data.ManagedSource.WY_STORE)
                            viewModel.beginLibraryQueueReplacement(it) else queueReplaceDialog = it },
                        onSourceFailureHelp = { sourceFailureHelp = true },
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onOpenPackage = { packageName -> viewModel.openDetails(packageName) },
                        onQueuePause = viewModel::queuePause,
                        onQueueResume = viewModel::queueResume,
                        onStartQueue = viewModel::startQueue,
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelAwaitingInstall = viewModel::cancelAwaitingInstall,
                        onOpenAppPage = viewModel::openAppPage,
                        onWhatsNew = viewModel::showWhatsNew
                    )
                    WyStoreDestination.Categories -> dev.wystore.ui.home.AllCategoriesScreen(
                        modifier = screenModifier,
                        categories = visibleCategories,
                        githubEnabled = state.settings.githubEnabled,
                        onBack = { destination = WyStoreDestination.Home },
                        onCategoryClick = openCategory,
                        previews = homeState.categoryPreviews,
                        onNeedPreview = homeViewModel::requestCategoryPreview,
                        onGitHubClick = { destination = WyStoreDestination.GitHub },
                        onAllAppsClick = {
                            openCategory(StoreCategory(slug = "all", title = allCategoriesTitle))
                        }
                    )
                    WyStoreDestination.Library -> LibraryScreen(
                        modifier = screenModifier,
                        onOpenUpdateSettings = viewModel::openGooglePlayUpdateSettings,
                        continueChecksAfterGooglePlayUpdate = state.settings.continueChecksAfterGooglePlayUpdate,
                        installed = state.installed,
                        managed = state.managed,
                        pendingUpdates = state.pendingUpdates,
                        updateCheckTask = state.updateCheckTask,
                        onCheckUpdates = { viewModel.checkForUpdates() },
                        installsWhatItFinds = UpdateCheckPolicy.checkWillInstallWhatItFinds(
                            autoDownloadEnabled = state.settings.autoDownloadUpdates,
                            autoInstallEnabled = state.settings.autoInstallUpdates
                        ),
                        onUpdateAll = { viewModel.updateAll() },
                        onOpenStorePage = viewModel::openDetails,
                        onAdopt = viewModel::beginAdoption,
                        onAdoptMany = viewModel::adoptMany,
                        adoptionBatch = state.adoptionBatch,
                        missingFromSource = state.missingFromSource,
                        onExportBackup = viewModel::exportBackupToUri,
                        onImportBackup = { uri -> viewModel.importBackupFromUri(uri, true) },
                        onUpdateManaged = viewModel::updateManaged,
                        onRequestForce = { forceDialog = it },
                        onRemoveManaged = viewModel::stopManaging,
                        onUninstall = { viewModel.uninstall(it.packageName) },
                        onCheck = viewModel::checkManagedApp,
                        queue = state.installQueue,
                        onDownloadUpdate = viewModel::queueDownload,
                        onOpenDetails = { managedApp -> viewModel.openAppPage(managedApp.packageName, managedApp.label) },
                        onWhatsNew = { managedApp -> viewModel.showWhatsNew(managedApp.packageName, managedApp.label) },
                        onLaunch = viewModel::launchInstalledApp,
                        onInstallPending = onInstallPending
                    )
                    WyStoreDestination.Settings -> androidx.compose.runtime.key(settingsRequestId) { SettingsScreen(
                        openGooglePlayUpdates = settingsGooglePlayEntry,
                        initialEntry = settingsEntry,
                        modifier = screenModifier,
                        settings = state.settings,
                        rootAvailable = state.rootAvailable,
                        managedCount = state.managed.size,
                        githubCount = state.githubRepositories.size,
                        onSave = viewModel::saveSettings,
                        onCheckRoot = viewModel::checkRoot,
                        onExportUri = viewModel::exportBackupToUri,
                        onImportUri = { uri, merge -> viewModel.importBackupFromUri(uri, merge) },
                        onExportJson = viewModel::exportBackupJson,
                        onRestoreJson = viewModel::restoreBackupJson,
                        onOpenGitHub = { destination = WyStoreDestination.GitHub },
                        selfUpdate = state.selfUpdate,
                        // Wy Store's own row in the queue, so its page can show the download instead
                        // of sending the user to Updates to watch it.
                        selfUpdateQueueItem = state.installQueue.rowFor(BuildConfig.APPLICATION_ID),
                        selfUpdatePending = state.pendingUpdates.firstOrNull {
                            it.packageName == BuildConfig.APPLICATION_ID
                        },
                        onCheckSelfUpdate = viewModel::checkSelfUpdate,
                        onInstallSelfUpdate = viewModel::installSelfUpdate,
                        onInstallDownloadedSelfUpdate = { onInstallPending(BuildConfig.APPLICATION_ID) },
                        onCancelSelfUpdateDownload = viewModel::queueCancel
                    ) }
                    is WyStoreDestination.AppDetails -> Unit
                }
            }
        }
    }

    if (installDialog) {
        HubAlertDialog(
            onDismissRequest = { installDialog = false },
            title = { Text(stringResource(R.string.dialog_install_existing_title)) },
            text = { Text(stringResource(R.string.dialog_install_existing_text)) },
            confirmButton = {
                DialogButton(primary = true, onClick = {
                    installDialog = false
                    viewModel.installSelected()
                }) { Text(stringResource(R.string.common_continue)) }
            },
            dismissButton = { DialogButton(onClick = { installDialog = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    state.adoption?.takeIf { destination != WyStoreDestination.Settings }?.let { prompt ->
        AdoptionDialog(
            prompt = prompt,
            onPick = { option ->
                // A replacement is recorded first: the uninstall dialog takes the screen and may
                // outlive this process, and the install has to survive that trip.
                if (viewModel.acceptAdoption(option)) viewModel.uninstall(prompt.app.packageName)
            },
            onGitHub = viewModel::adoptFromGitHub,
            onRetry = { viewModel.beginAdoption(prompt.app) },
            onDismiss = viewModel::dismissAdoption,
            onDismissAll = viewModel::dismissAllAdoptions
        )
    }

    queueReplaceDialog?.let { item ->
        val installedVersion = state.installed.firstOrNull { it.packageName == item.packageName }?.versionName
        HubAlertDialog(
            onDismissRequest = { if (!preparingQueueReplacement) queueReplaceDialog = null },
            title = { Text(stringResource(R.string.dialog_replace_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.dialog_replace_text,
                        item.label.ifBlank { item.packageName },
                        item.versionName.ifBlank { stringResource(R.string.common_no_data) },
                        installedVersion ?: stringResource(R.string.common_no_data)
                    )
                )
            },
            confirmButton = {
                DialogButton(primary = true, enabled = !preparingQueueReplacement, onClick = {
                    preparingQueueReplacement = true
                    viewModel.confirmReplaceFromQueue(item) { prepared ->
                        preparingQueueReplacement = false
                        queueReplaceDialog = null
                        if (prepared) viewModel.uninstall(item.packageName)
                    }
                }) { Text(stringResource(R.string.dialog_replace_confirm)) }
            },
            dismissButton = {
                DialogButton(enabled = !preparingQueueReplacement, onClick = { queueReplaceDialog = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    forceDialog?.let { target ->
        HubAlertDialog(
            onDismissRequest = { forceDialog = null },
            title = { Text(stringResource(R.string.dialog_force_title)) },
            text = { Text(stringResource(R.string.dialog_force_text, target.label)) },
            confirmButton = {
                DialogButton(primary = true, onClick = {
                    viewModel.updateManaged(target.copy(forceWyStore = true))
                    forceDialog = null
                }) { Text(stringResource(R.string.dialog_force_confirm)) }
            },
            dismissButton = { DialogButton(onClick = { forceDialog = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    githubInstallDialog?.let { asset ->
        val transferPackage = githubTransferPackage
        val transferInstalled = state.installed.firstOrNull { it.packageName == transferPackage }
        val handover = transferInstalled?.let { ownershipHandover(context, it) }
        val transferRelease = dev.wystore.data.GitHubReleasePolicy.releaseForAsset(
            state.githubApp.releases, asset.id, state.githubSelectedRelease
        )
        val closeDialog = { githubInstallDialog = null; githubTransferPackage = null }
        HubAlertDialog(
            onDismissRequest = closeDialog,
            title = { Text(stringResource(if (transferPackage != null) R.string.details_take_over else R.string.dialog_github_install_title)) },
            text = {
                if (transferInstalled != null && handover != null) {
                    dev.wystore.ui.components.OwnershipTransferDetails(
                        installed = transferInstalled, targetVersion = transferRelease?.tagName,
                        handover = handover, assetName = asset.name, targetIsReleaseTag = true,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
                else Text(stringResource(R.string.dialog_github_install_text, asset.name))
            },
            confirmButton = {
                if (transferPackage == null || handover == OwnershipHandover.REINSTALL) {
                    DialogButton(primary = true, onClick = {
                        closeDialog()
                        if (transferPackage != null) {
                            if (viewModel.confirmGitHubTransfer(asset, transferPackage)) viewModel.uninstall(transferPackage)
                        } else viewModel.installGitHubAsset(asset)
                    }) { Text(stringResource(if (transferPackage != null) R.string.dialog_replace_confirm else R.string.common_install)) }
                }
            },
            dismissButton = { DialogButton(onClick = closeDialog) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    SharedRootDialogs(
        viewModel = viewModel,
        state = state,
        sourceFailureHelp = sourceFailureHelp,
        onSourceFailureHelpDismiss = { sourceFailureHelp = false }
    )
}
