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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import dev.wystore.data.CuratedCategories
import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.wystore.data.SearchSources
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
import dev.wystore.ui.details.AppDetailsLoadingScreen
import dev.wystore.ui.details.AppDetailsScreen
import dev.wystore.ui.home.HomeViewModel
import dev.wystore.ui.github.GitHubAppScreen
import dev.wystore.ui.github.GitHubReleaseDetailsScreen
import dev.wystore.ui.github.GitHubScreen
import dev.wystore.ui.library.LibraryScreen
import dev.wystore.ui.onboarding.OnboardingPolicy
import dev.wystore.ui.onboarding.OnboardingScreen
import dev.wystore.ui.search.SearchScreen
import dev.wystore.ui.search.SearchUiPolicy
import dev.wystore.ui.settings.SettingsScreen
import dev.wystore.ui.theme.SeasonalGarlandOverlay
import dev.wystore.ui.theme.WyStoreGradientBackground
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
    var onboardingReturnDestination by rememberSaveable(stateSaver = WyStoreDestination.Saver) {
        mutableStateOf<WyStoreDestination>(WyStoreDestination.Home)
    }
    var onboardingAutoLaunched by rememberSaveable { mutableStateOf(false) }
    var searchCategorySlug by rememberSaveable { mutableStateOf<String?>(null) }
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
    LaunchedEffect(state.onboardingInitialized, state.settings.onboardingCompleted) {
        if (state.onboardingInitialized && !state.settings.onboardingCompleted && !onboardingAutoLaunched) {
            onboardingAutoLaunched = true
            onboardingReturnDestination = WyStoreDestination.Home
            destination = WyStoreDestination.Onboarding
        }
    }
    val finishOnboarding: (Boolean) -> Unit = { openUpdates ->
        viewModel.completeOnboarding()
        destination = if (openUpdates) WyStoreDestination.Updates else onboardingReturnDestination
        onboardingReturnDestination = WyStoreDestination.Home
    }

    val homeViewModel: HomeViewModel = viewModel()
    val homeState by homeViewModel.uiState.collectAsState()
    val categoryViewModel: CategoryViewModel = viewModel()
    val categoryState by categoryViewModel.uiState.collectAsState()
    LaunchedEffect(state.libraryUpdatedAtMillis, state.libraryCards) {
        if (state.libraryUpdatedAtMillis != null) {
            categoryViewModel.refreshIfActive("wy-foreign")
        }
    }
    val openCategory: (StoreCategory) -> Unit = { category ->
        categoryViewModel.open(category)
        destination = WyStoreDestination.Category(category.slug)
    }
    var installDialog by remember { mutableStateOf(false) }
    var forceDialog by remember { mutableStateOf<ManagedApp?>(null) }
    // What is on the phone and what the catalogue offers in its place, for a handover that cannot
    // happen as an install and has to go through a removal.
    // The same offer made from a stopped queue row, where the signature is what stands in the way.
    // Stored as a FIFO queue so multiple Step 3 REINSTALL conflicts are confirmed one after another.
    var pendingQueueReplaceDialogs by remember { mutableStateOf<List<dev.wystore.InstallQueueItem>>(emptyList()) }
    val enqueueQueueReplaceDialog: (dev.wystore.InstallQueueItem) -> Unit = { item ->
        if (pendingQueueReplaceDialogs.none { it.packageName == item.packageName }) {
            pendingQueueReplaceDialogs = pendingQueueReplaceDialogs + item
        }
    }
    val advanceQueueReplaceDialog: () -> Unit = {
        pendingQueueReplaceDialogs = pendingQueueReplaceDialogs.drop(1)
    }
    var preparingQueueReplacement by remember { mutableStateOf(false) }
    var githubInstallDialog by remember { mutableStateOf<GitHubAsset?>(null) }
    var githubTransferPackage by remember { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val context = LocalContext.current
    val libraryLanguage = LocalConfiguration.current.locales[0].language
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
    val wyStorePicks = remember(state.settings.libraryEnabled, state.libraryCards, libraryLanguage, state.managed) {
        if (state.settings.libraryEnabled) {
            state.libraryCards.map { card ->
                viewModel.decorateSources(
                    dev.wystore.data.library.LibraryCatalogPolicy.cardToApp(
                        card,
                        if (libraryLanguage == "ru") "ru_RU" else "en_US"
                    )
                )
            }
        } else {
            emptyList()
        }
    }
    val githubCatalogEntries = remember(state.settings.githubEnabled, state.githubRepositories, state.managed) {
        if (state.settings.githubEnabled) {
            GitHubCatalog.entries(state.githubRepositories).map(viewModel::knownGitHubEntry)
        } else {
            emptyList()
        }
    }
    val activeSearchSources = state.settings.searchSources.within(
        githubEnabled = state.settings.githubEnabled,
        libraryEnabled = state.settings.libraryEnabled,
        fdroidEnabled = state.settings.fdroidEnabled
    )
    val searchCategoryOptions = remember(
        visibleCategories,
        state.fdroidCategories,
        activeSearchSources,
        state.settings.fdroidEnabled,
        state.settings.libraryEnabled
    ) {
        SearchUiPolicy.categoryOptions(
            categories = visibleCategories,
            fdroidCategories = state.fdroidCategories,
            sources = activeSearchSources,
            fdroidEnabled = state.settings.fdroidEnabled,
            libraryEnabled = state.settings.libraryEnabled
        )
    }
    val activeSearchFDroidCategory = remember(searchCategorySlug, searchCategoryOptions) {
        SearchUiPolicy.fdroidCategoryForSlug(searchCategorySlug, searchCategoryOptions)
    }
    // Hoisted above `when (destination)` so returning to Search with populated results reuses the
    // already-merged, decorated, and ranked lists plus scroll state without hitching Frame 1 of
    // FloatingNavigationBar's spring animation.
    val searchListState = rememberLazyListState()
    val mergedSearchApps = remember(
        activeSearchSources,
        state.search,
        state.settings.libraryEnabled,
        state.libraryCards,
        state.query,
        libraryLanguage,
        state.managed,
        state.knownRuStorePackages,
        state.ruStoreNotFoundPackages,
        state.fdroidKnownPackages,
        state.fdroidResults,
        state.githubRepositories,
        state.settings.githubEnabled,
        state.settings.fdroidEnabled
    ) {
        dev.wystore.data.AppSourceIdentity.merge(
            apps = (if (activeSearchSources.includesRuStore) state.search?.apps.orEmpty() else emptyList()) +
                (if (activeSearchSources.includesLibrary) viewModel.librarySearchResults() else emptyList()),
            ruStoreUnavailablePackages = state.ruStoreNotFoundPackages
        ).map(viewModel::decorateSources)
    }
    val searchGitHubResults = remember(state.settings.githubEnabled, state.githubSearchResults, state.managed) {
        if (state.settings.githubEnabled) {
            state.githubSearchResults.map(viewModel::knownGitHubEntry)
        } else {
            emptyList()
        }
    }
    val searchFDroidResults = remember(activeSearchSources, state.settings.fdroidEnabled, state.fdroidResults) {
        if (activeSearchSources.includesFDroid && state.settings.fdroidEnabled) {
            state.fdroidResults
        } else {
            emptyList()
        }
    }
    val searchCategoryApps = remember(
        searchCategorySlug,
        categoryState.slug,
        categoryState.apps,
        activeSearchSources,
        state.settings.libraryEnabled,
        wyStorePicks
    ) {
        val slug = searchCategorySlug ?: return@remember emptyList()
        val fromCatalog = if (categoryState.slug == slug) {
            categoryState.apps.map(viewModel::decorateSources)
        } else {
            emptyList()
        }
        val fromLibrary = if (activeSearchSources.includesLibrary && state.settings.libraryEnabled && slug != "wy-foreign") {
            wyStorePicks.filter { SearchUiPolicy.matchesCategory(it, slug) }
        } else {
            emptyList()
        }
        fromCatalog + fromLibrary
    }
    val searchVisibleApps = remember(
        state.query,
        mergedSearchApps,
        searchFDroidResults,
        searchCategoryApps,
        activeSearchSources,
        state.settings.libraryEnabled,
        state.settings.fdroidEnabled,
        searchCategorySlug,
        state.ruStoreNotFoundPackages
    ) {
        val sourceAllowed: (StoreApp) -> Boolean = { app ->
            (app.source == ManagedSource.WY_STORE && activeSearchSources.includesLibrary && state.settings.libraryEnabled) ||
                (app.source == ManagedSource.FDROID && activeSearchSources.includesFDroid && state.settings.fdroidEnabled) ||
                (app.source == ManagedSource.RUSTORE && activeSearchSources.includesRuStore)
        }
        val queryFiltered = (mergedSearchApps + searchFDroidResults)
            .filter(sourceAllowed)
            .filter { SearchUiPolicy.matchesCategory(it, searchCategorySlug) }
        val browseApps = if (searchCategorySlug != null && state.query.isBlank()) {
            searchCategoryApps.filter(sourceAllowed)
        } else {
            emptyList()
        }
        dev.wystore.data.SearchResultPolicy.rankCombinedResults(
            query = state.query,
            apps = browseApps + queryFiltered,
            ruStoreUnavailablePackages = state.ruStoreNotFoundPackages
        )
    }
    var lastSyncedSearchFilter by remember {
        mutableStateOf<Triple<String?, SearchSources, Boolean>?>(null)
    }
    val selectSearchCategory: (String?) -> Unit = { rawSlug ->
        val normalized = rawSlug?.trim()?.takeIf { it.isNotEmpty() }
        searchCategorySlug = normalized
        lastSyncedSearchFilter = Triple(normalized, activeSearchSources, state.settings.fdroidEnabled)
        val fdroidCat = SearchUiPolicy.fdroidCategoryForSlug(normalized, searchCategoryOptions)
        viewModel.setSearchFDroidCategory(fdroidCat)
        if (normalized != null && (normalized == "wy-foreign" || normalized == "all" || activeSearchSources.includesRuStore)) {
            val category = visibleCategories.firstOrNull { it.slug == normalized }
                ?: StoreCategory(slug = normalized, title = if (normalized == "all") allCategoriesTitle else normalized)
            if (categoryState.slug != category.slug || (categoryState.apps.isEmpty() && !categoryState.loading)) {
                categoryViewModel.open(category)
            }
        }
    }
    val openCategoryInSearch: (String) -> Unit = { rawSlug ->
        val normalized = rawSlug.trim().takeIf { it.isNotEmpty() }
        if (state.query.isNotBlank()) viewModel.clearSearch()
        focusSearchOnOpen = normalized == null
        selectSearchCategory(normalized)
        destination = WyStoreDestination.Search
    }
    LaunchedEffect(destination, searchCategorySlug, activeSearchSources, state.settings.fdroidEnabled) {
        if (destination != WyStoreDestination.Search) {
            viewModel.clearSearchSuggestions()
            return@LaunchedEffect
        }
        val filterKey = Triple(searchCategorySlug, activeSearchSources, state.settings.fdroidEnabled)
        if (lastSyncedSearchFilter == filterKey) return@LaunchedEffect
        lastSyncedSearchFilter = filterKey
        val slug = searchCategorySlug
        val fdroidCat = SearchUiPolicy.fdroidCategoryForSlug(slug, searchCategoryOptions)
        viewModel.setSearchFDroidCategory(fdroidCat)
        if (slug != null && (slug == "wy-foreign" || slug == "all" || activeSearchSources.includesRuStore)) {
            val category = visibleCategories.firstOrNull { it.slug == slug }
                ?: StoreCategory(slug = slug, title = if (slug == "all") allCategoriesTitle else slug)
            if (categoryState.slug != category.slug || (categoryState.apps.isEmpty() && !categoryState.loading)) {
                categoryViewModel.open(category)
            }
        }
    }
    val onboardingKnownSourcePackages = remember(
        state.knownRuStorePackages,
        homeState.featuredApps,
        state.installed,
        state.settings.libraryEnabled,
        state.libraryCards,
        state.settings.githubEnabled,
        githubCatalogEntries,
        state.settings.fdroidEnabled,
        state.fdroidKnownPackages
    ) {
        buildSet {
            addAll(state.knownRuStorePackages)
            homeState.featuredApps.forEach { add(it.packageName) }
            CuratedCategories.ALL.forEach { cat -> addAll(cat.packages) }
            state.installed.forEach { app ->
                if (app.installerPackageName == "ru.vk.store") add(app.packageName)
            }
            if (state.settings.libraryEnabled) {
                state.libraryCards.forEach { add(it.packageName) }
            }
            if (state.settings.githubEnabled) {
                githubCatalogEntries.forEach { entry ->
                    entry.packageName?.let(::add)
                    addAll(entry.alternatePackageNames)
                }
            }
            if (state.settings.fdroidEnabled) {
                addAll(state.fdroidKnownPackages)
            }
        }
    }
    val sourceSelectorFor: (String, dev.wystore.data.ManagedSource) -> (@Composable () -> Unit)? = { packageName, preview ->
        val choices = viewModel.sourceChoices(packageName)
        if (choices.size < 2) {
            null
        } else {
            {
                dev.wystore.ui.components.AppSourceSelector(
                    choices,
                    preview,
                    state.managed.firstOrNull { it.packageName == packageName }?.source,
                    viewModel::selectAppSource
                )
            }
        }
    }

    // The one failure the user cannot retry their way out of, because it is not theirs.
    var sourceFailureHelp by rememberSaveable { mutableStateOf(false) }

    BackHandler(
        enabled = state.selected != null ||
            state.detailsPreview != null ||
            state.githubSelectedRelease != null ||
            state.githubApp.entry != null ||
            destination != WyStoreDestination.Home
    ) {
        when {
            state.githubSelectedRelease != null -> viewModel.closeGitHubRelease()
            state.githubApp.entry != null -> viewModel.closeGitHubApp()
            state.selected != null || state.detailsPreview != null -> {
                openedPackage = null
                viewModel.clearDetails()
            }
            destination == WyStoreDestination.Onboarding -> {
                if (onboardingReturnDestination == WyStoreDestination.Settings) {
                    destination = WyStoreDestination.Settings
                    onboardingReturnDestination = WyStoreDestination.Home
                } else {
                    finishOnboarding(false)
                }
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
    val detailsPreview = state.detailsPreview
    val githubSelectedRelease = state.githubSelectedRelease

    val githubApp = state.githubApp
    // App, release and GitHub pages open inside the Scaffold, in place of the tab's screen: the
    // navigation bar stays on them, and so does the snackbar host - which, when the pages replaced
    // the Scaffold, was not on screen for anything said while one was open.
    WyStoreGradientBackground(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Onboarding paints its own full-bleed backdrop before applying horizontal cutout insets
        // and max-width centering; keeping WyStoreRoot's Scaffold full-bleed avoids side strips
        // and asymmetric cutout offsets on wide (>840dp) landscape screens.
        val scaffoldModifier = if (destination == WyStoreDestination.Onboarding) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .widthIn(max = 840.dp)
                .fillMaxSize()
        }
        Scaffold(
            modifier = scaffoldModifier,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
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
                if (destination != WyStoreDestination.Onboarding) {
                    FloatingNavigationBar(
                        currentDestination = destination,
                        seasonalThemeEnabled = state.settings.seasonalThemeEnabled,
                        onNavigate = {
                            // A tab leaves whatever page is open on top of the current one.
                            viewModel.closeGitHubRelease()
                            viewModel.closeGitHubApp()
                            if (state.selected != null || state.detailsPreview != null) {
                                openedPackage = null
                                viewModel.clearDetails()
                            }
                            focusSearchOnOpen = false
                            settingsGooglePlayEntry = false
                            settingsEntry = null
                            if (it != WyStoreDestination.Search) {
                                viewModel.clearSearchSuggestions()
                            }
                            destination = it
                        }
                    )
                }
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
                        sourceSelector = (githubApp.entry?.packageName ?: githubInstalled?.packageName)?.let {
                            sourceSelectorFor(it, dev.wystore.data.ManagedSource.GITHUB)
                        },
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
                        onCancelInstall = viewModel::cancelAwaitingInstall,
                        onCancelDownload = viewModel::queueCancel
                    )
                } else if (githubSelectedRelease != null) {
                    GitHubReleaseDetailsScreen(
                        release = githubSelectedRelease,
                        install = state.installQueue.githubRowFor(state.githubActiveRepository),
                        onBack = viewModel::closeGitHubRelease,
                        onInstall = { githubInstallDialog = it },
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall,
                        onCancelDownload = viewModel::queueCancel
                    )
                } else if (selected != null) {
                    val selectedInstalled = state.installed.firstOrNull { it.packageName == selected.packageName }
                    val selectedManaged = state.managed.firstOrNull { it.packageName == selected.packageName }
                    AppDetailsScreen(
                        app = selected,
                        sourceSelector = sourceSelectorFor(selected.packageName, selected.source),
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
                        onCancelDownload = viewModel::queueCancel,
                        onResume = viewModel::queueResume,
                        onPause = viewModel::queuePause,
                        versionHistory = state.versionHistory,
                        versionHistoryLoading = state.versionHistoryLoading,
                        onLoadVersionHistory = viewModel::loadVersionHistory
                    )
                } else if (detailsPreview != null) {
                    AppDetailsLoadingScreen(
                        preview = detailsPreview,
                        onBack = {
                            openedPackage = null
                            viewModel.clearDetails()
                        },
                        onRetry = viewModel::retryDetailsLoading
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
                        githubPicks = githubCatalogEntries,
                        onGitHubPickClick = viewModel::openGitHubApp,
                        onUpdateAll = { viewModel.updateAll() },
                        onRetryCatalog = homeViewModel::retry,
                        // The one button that says what it will do used to open the app's page
                        // instead of doing it.
                        onInstall = viewModel::quickInstall,
                        onInstallApp = viewModel::quickInstall,
                        onInstallDownloaded = onInstallPending,
                        onDownloadNow = viewModel::downloadNow,
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload,
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onLaunch = viewModel::launchInstalledApp,
                        onOpenCategoryInSearch = openCategoryInSearch,
                        wyStorePicks = wyStorePicks,
                        fdroidPicks = state.fdroidPicks,
                        libraryEnabled = state.settings.libraryEnabled,
                        fdroidEnabled = state.settings.fdroidEnabled,
                        onOpenApp = viewModel::openAppDetails,
                        updateCheckRunning = state.updateCheckTask?.running == true,
                        updateCheckDone = state.updateCheckTask?.checked ?: 0,
                        updateCheckTotal = state.updateCheckTask?.total ?: 0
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
                        onAppClick = { packageName ->
                            val categoryApp = categoryState.apps.firstOrNull { it.packageName == packageName }
                            if (categoryApp != null && categoryState.slug != "wy-foreign") {
                                viewModel.openAppDetails(categoryApp)
                            } else {
                                viewModel.openDetailsFromSource(
                                    packageName = packageName,
                                    preferred = if (categoryState.slug == "wy-foreign") dev.wystore.data.ManagedSource.WY_STORE else dev.wystore.data.ManagedSource.RUSTORE,
                                    label = categoryApp?.name,
                                    iconUrl = categoryApp?.iconUrl,
                                    allowSourceFallback = categoryState.slug != "wy-foreign"
                                )
                            }
                        },
                        onPreviousPage = categoryViewModel::previousPage,
                        onNextPage = categoryViewModel::nextPage,
                        onRetry = categoryViewModel::retry,
                        onInstall = { pkg -> viewModel.quickInstallFromSource(pkg,
                            if (categoryState.slug == "wy-foreign") dev.wystore.data.ManagedSource.WY_STORE else dev.wystore.data.ManagedSource.RUSTORE) },
                        onInstallApp = { app ->
                            val targetApp = if (categoryState.slug == "wy-foreign") {
                                app.copy(source = dev.wystore.data.ManagedSource.WY_STORE)
                            } else {
                                app
                            }
                            viewModel.quickInstall(targetApp)
                        },
                        onInstallDownloaded = onInstallPending,
                        onDownloadNow = viewModel::downloadNow,
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload,
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onLaunch = viewModel::launchInstalledApp
                    )
                    WyStoreDestination.Search -> {
                        val catalogCategoryActive = searchCategorySlug != null &&
                            (activeSearchSources.includesRuStore || searchCategorySlug == "wy-foreign" || searchCategorySlug == "all")
                        SearchScreen(
                            modifier = screenModifier,
                            query = state.query,
                            apps = mergedSearchApps,
                            total = state.search?.total,
                            busy = state.searching || state.fdroidLoading,
                            operation = state.operation,
                            installed = state.installed,
                            queue = state.installQueue,
                            pendingUpdates = state.pendingUpdates,
                            onInstallPending = onInstallPending,
                            // Switched off in the source settings means gone from search too, not only
                            // from Home: the results used to keep appearing.
                            githubResults = searchGitHubResults,
                            onOpenGitHubApp = viewModel::openGitHubApp,
                            sources = state.settings.searchSources,
                            githubEnabled = state.settings.githubEnabled,
                            libraryEnabled = state.settings.libraryEnabled,
                            fdroidEnabled = state.settings.fdroidEnabled,
                            onSourcesChange = { chosen ->
                                if (chosen != state.settings.searchSources) {
                                    viewModel.clearSearchSuggestions()
                                }
                                viewModel.saveSettings(state.settings.copy(searchSources = chosen))
                            },
                            onSearchLocal = viewModel::searchLocal,
                            onSearch = viewModel::search,
                            onLoadMore = viewModel::searchMore,
                            onOpen = viewModel::openAppDetails,
                            onQuickInstall = viewModel::quickInstall,
                            onQuickInstallApp = viewModel::quickInstall,
                            ruStoreUnavailablePackages = state.ruStoreNotFoundPackages,
                            onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                            onLaunch = viewModel::launchInstalledApp,
                            error = state.searchError,
                            libraryError = state.libraryError,
                            onRetryLibrary = viewModel::retryLibraryCatalog,
                            onClear = viewModel::clearSearch,
                            autoFocus = focusSearchOnOpen,
                            onAutoFocusConsumed = { focusSearchOnOpen = false },
                            fdroidResults = searchFDroidResults,
                            fdroidCategories = state.fdroidCategories,
                            fdroidError = state.fdroidError,
                            onRetryFDroid = {
                                viewModel.loadFDroidCategories(forceRefresh = true)
                                viewModel.searchFDroid(state.query, activeSearchFDroidCategory)
                            },
                            categories = visibleCategories,
                            selectedCategorySlug = searchCategorySlug,
                            onCategoryChange = selectSearchCategory,
                            categoryApps = searchCategoryApps,
                            categoryLoading = catalogCategoryActive && categoryState.loading,
                            categoryError = if (catalogCategoryActive && categoryState.slug == searchCategorySlug) categoryState.error else null,
                            onRetryCategory = categoryViewModel::retry,
                            githubCatalog = githubCatalogEntries,
                            savedGitHubRepositories = state.githubRepositories,
                            onAddGitHubRepository = viewModel::addCustomGitHubRepository,
                            onOpenGitHub = { destination = WyStoreDestination.GitHub },
                            onPauseDownload = viewModel::queuePause,
                            onResumeDownload = viewModel::queueResume,
                            onCancelDownload = viewModel::queueCancel,
                            onCancelInstall = viewModel::cancelAwaitingInstall,
                            listState = searchListState,
                            precomputedVisibleApps = searchVisibleApps,
                            suggestions = state.searchSuggestions,
                            onSuggestSearch = viewModel::suggestSearch,
                            onClearSuggestions = viewModel::clearSearchSuggestions,
                            onOpenSuggestion = { suggestion ->
                                viewModel.clearSearchSuggestions()
                                val gh = suggestion.githubEntry
                                val pkg = suggestion.packageName?.trim()?.takeIf { it.isNotEmpty() }
                                when {
                                    gh != null -> viewModel.openGitHubApp(gh)
                                    pkg != null -> {
                                        val targetSource = suggestion.source ?: ManagedSource.RUSTORE
                                        viewModel.openDetailsFromSource(
                                            packageName = pkg,
                                            preferred = targetSource,
                                            label = suggestion.text,
                                            iconUrl = suggestion.iconUrl,
                                            allowSourceFallback = targetSource == ManagedSource.RUSTORE
                                        )
                                    }
                                }
                            }
                        )
                    }
                    WyStoreDestination.GitHub -> GitHubScreen(
                        modifier = screenModifier,
                        repositories = state.githubRepositories,
                        activeRepository = state.githubActiveRepository,
                        releases = state.githubReleases,
                        loading = state.githubLoading,
                        install = state.installQueue.githubRowFor(state.githubActiveRepository),
                        catalog = githubCatalogEntries,
                        onLoad = viewModel::loadGitHubRepository,
                        onOpen = viewModel::openGitHubRelease,
                        onOpenCatalogEntry = viewModel::openGitHubApp,
                        onRemove = viewModel::removeGitHubRepository,
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelInstall = viewModel::cancelAwaitingInstall,
                        onCancelDownload = viewModel::queueCancel,
                        installed = state.installed,
                        managed = state.managed,
                        onAddRepository = viewModel::addCustomGitHubRepository,
                        onOpenSearchInGitHub = {
                            selectSearchCategory(null)
                            viewModel.saveSettings(state.settings.copy(searchSources = SearchSources.GITHUB))
                            destination = WyStoreDestination.Search
                        }
                    )
                    WyStoreDestination.Updates -> UpdatesScreen(
                        modifier = screenModifier,
                        managed = state.managed,
                        installed = state.installed,
                        selfInstalledApp = state.selfInstalledApp,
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
                            viewModel.beginLibraryQueueReplacement(it) else enqueueQueueReplaceDialog(it) },
                        onSourceFailureHelp = { sourceFailureHelp = true },
                        onConfirmUnverifiedSource = viewModel::askAboutUnverifiedSource,
                        onOpenPackage = { packageName -> viewModel.openDetails(packageName) },
                        onQueuePause = viewModel::queuePause,
                        onQueueResume = viewModel::queueResume,
                        onStartQueue = viewModel::startQueue,
                        onShowInstallDialog = viewModel::showInstallDialogAgain,
                        onCancelAwaitingInstall = viewModel::cancelAwaitingInstall,
                        onOpenAppPage = viewModel::openAppPage,
                        onWhatsNew = viewModel::showWhatsNew,
                        preferredInstallMethod = state.settings.preferredInstallMethod,
                        shizukuReady = state.shizukuStatus.isReady,
                        rootAvailable = state.rootAvailable,
                        onOpenLibrary = { destination = WyStoreDestination.Library }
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
                        },
                        onOpenCategoryInSearch = openCategoryInSearch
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
                        onRunOnboarding = {
                            onboardingReturnDestination = WyStoreDestination.Settings
                            destination = WyStoreDestination.Onboarding
                        }
                    ) }
                    WyStoreDestination.Onboarding -> OnboardingScreen(
                        settings = state.settings,
                        installed = state.installed,
                        managed = state.managed,
                        onSaveSettings = viewModel::saveSettings,
                        onComplete = { finishOnboarding(false) },
                        onFinish = { queuedStarterApps -> finishOnboarding(queuedStarterApps) },
                        modifier = screenModifier,
                        onSkip = { finishOnboarding(false) },
                        shizukuStatus = state.shizukuStatus,
                        rootAvailable = state.rootAvailable,
                        onSelectInstallMethod = viewModel::setPreferredInstallMethod,
                        onRefreshShizuku = viewModel::refreshShizukuStatus,
                        onRequestShizukuPermission = viewModel::requestShizukuPermission,
                        onCheckRoot = viewModel::checkRoot,
                        onSetFDroidEnabled = viewModel::setFDroidEnabled,
                        onSetFDroidIzzyEnabled = viewModel::setFDroidIzzyEnabled,
                        knownSourcePackages = onboardingKnownSourcePackages,
                        queue = state.installQueue,
                        onAdoptSelected = viewModel::adoptOnboardingInPlace,
                        onUninstallRuStore = { viewModel.uninstall(OnboardingPolicy.RUSTORE_PACKAGE) },
                        onReinstallConflict = { installedApp ->
                            val conflictItem = state.installQueue.rowFor(installedApp.packageName)
                            if (conflictItem != null) {
                                if (conflictItem.source == ManagedSource.WY_STORE) {
                                    viewModel.beginLibraryQueueReplacement(conflictItem)
                                } else {
                                    enqueueQueueReplaceDialog(conflictItem)
                                }
                            } else {
                                viewModel.beginAdoption(installedApp)
                            }
                        },
                        libraryCards = state.libraryCards,
                        starterIcons = state.onboardingStarterIcons,
                        onLoadStarterCategoryIcons = viewModel::loadOnboardingStarterIcons,
                        onInstallStarterApps = viewModel::enqueueOnboardingStarterApps
                    )
                    is WyStoreDestination.AppDetails -> Unit
                }
            }
        }
        // Drawn after Scaffold so opaque cards scrolling beneath the floating nav bar never hide
        // the bottom garland; the Canvas is purely decorative and consumes no pointer events.
        SeasonalGarlandOverlay(
            enabled = state.settings.seasonalThemeEnabled,
            modifier = Modifier.fillMaxSize()
        )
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

    pendingQueueReplaceDialogs.firstOrNull()?.let { item ->
        val installedVersion = state.installed.firstOrNull { it.packageName == item.packageName }?.versionName
        HubAlertDialog(
            onDismissRequest = { if (!preparingQueueReplacement) advanceQueueReplaceDialog() },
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
                        advanceQueueReplaceDialog()
                        if (prepared) viewModel.uninstall(item.packageName)
                    }
                }) { Text(stringResource(R.string.dialog_replace_confirm)) }
            },
            dismissButton = {
                DialogButton(enabled = !preparingQueueReplacement, onClick = { advanceQueueReplaceDialog() }) {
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
