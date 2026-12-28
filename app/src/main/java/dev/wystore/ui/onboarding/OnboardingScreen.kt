package dev.wystore.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.wystore.InstallQueueItem
import dev.wystore.R
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.StoreSettings
import dev.wystore.data.library.LibraryCard
import dev.wystore.permissions.NotificationPermissionAction
import dev.wystore.permissions.NotificationPermissionPolicy
import dev.wystore.permissions.NotificationPermissionStore
import dev.wystore.permissions.PermissionRepository
import dev.wystore.permissions.openUnknownSourcesSettings
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubHeaderPill
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.color
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.sourceTint
import dev.wystore.ui.components.switchRow
import dev.wystore.ui.library.InstalledAppIcon
import dev.wystore.ui.settings.InstallMethodGroup
import dev.wystore.ui.settings.openNotificationSettingsWithFallback
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.ShizukuSnapshot
import dev.wystore.updates.ShizukuStatus

/**
 * 4-step first-install setup wizard for Wy Store.
 *
 * Step 1: Welcome & app sources (RuStore, Wy Store, GitHub, F-Droid + optional IzzyOnDroid).
 * Step 2: Install method (Standard / Shizuku / Root) & core permissions.
 * Step 3: Smart app adoption (RuStore in-place apps, RuStore uninstall tip, collapsed other
 *         catalogue matches, info-only Google Play list, and real signature conflicts).
 * Step 4: Curated everyday starter apps by category with drill-in checkbox selection.
 */
@Composable
fun OnboardingScreen(
    settings: StoreSettings,
    installed: List<InstalledApp>,
    managed: List<ManagedApp>,
    onSaveSettings: (StoreSettings) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    onFinish: (queuedStarterApps: Boolean) -> Unit = { onComplete() },
    onSkip: () -> Unit = onComplete,
    shizukuStatus: ShizukuSnapshot = ShizukuSnapshot(
        status = ShizukuStatus.NOT_INSTALLED,
        isInstalled = false,
        binderAlive = false,
        permissionGranted = false
    ),
    rootAvailable: Boolean? = null,
    onSelectInstallMethod: ((PreferredInstallMethod) -> Unit)? = null,
    onRefreshShizuku: () -> Unit = {},
    onRequestShizukuPermission: () -> Boolean = { false },
    onCheckRoot: () -> Unit = {},
    onSetFDroidEnabled: ((Boolean) -> Unit)? = null,
    onSetFDroidIzzyEnabled: ((Boolean) -> Unit)? = null,
    knownSourcePackages: Set<String> = emptySet(),
    queue: List<InstallQueueItem> = emptyList(),
    onAdoptSelected: (List<InstalledApp>) -> Unit = {},
    onUninstallRuStore: () -> Unit = {},
    onReinstallConflict: (InstalledApp) -> Unit = {},
    libraryCards: List<LibraryCard> = emptyList(),
    starterIcons: Map<String, String> = emptyMap(),
    onLoadStarterCategoryIcons: (OnboardingStarterCategory) -> Unit = {},
    onInstallStarterApps: (List<OnboardingStarterApp>) -> Unit = {}
) {
    var step by rememberSaveable { mutableStateOf(OnboardingStep.SOURCES) }
    val managedPackages = remember(managed) { managed.mapTo(mutableSetOf()) { it.packageName } }
    val installedPackages = remember(installed) { installed.mapTo(mutableSetOf()) { it.packageName } }
    val installedByPackage = remember(installed) { installed.associateBy { it.packageName } }
    val signatureConflictPackages = remember(queue) {
        OnboardingPolicy.resolveSignatureConflictPackages(queue)
    }
    val buckets = remember(installed, managedPackages, knownSourcePackages, signatureConflictPackages) {
        OnboardingPolicy.categorizeInstalledApps(
            installed = installed,
            managedPackages = managedPackages,
            knownSourcePackages = knownSourcePackages,
            signatureConflictPackages = signatureConflictPackages
        )
    }

    val packageSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    val signatureChoicesSaver = listSaver<Map<String, SignatureConflictChoice>, String>(
        save = { choices ->
            buildList(choices.size * 2) {
                choices.forEach { (pkg, choice) ->
                    add(pkg)
                    add(choice.name)
                }
            }
        },
        restore = { raw ->
            buildMap {
                var idx = 0
                while (idx + 1 < raw.size) {
                    val choice = runCatching { SignatureConflictChoice.valueOf(raw[idx + 1]) }.getOrNull()
                    if (choice != null) {
                        put(raw[idx], choice)
                    }
                    idx += 2
                }
            }
        }
    )
    var seededRuStorePackages by rememberSaveable(stateSaver = packageSetSaver) {
        mutableStateOf(OnboardingPolicy.defaultSelectedPackages(buckets))
    }
    var selectedPackages by rememberSaveable(stateSaver = packageSetSaver) {
        mutableStateOf(OnboardingPolicy.defaultSelectedPackages(buckets))
    }
    var selectedStarterPackages by rememberSaveable(stateSaver = packageSetSaver) {
        mutableStateOf(emptySet())
    }
    var activeStarterCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var signatureChoices by rememberSaveable(stateSaver = signatureChoicesSaver) {
        mutableStateOf(OnboardingPolicy.defaultSignatureChoices(buckets))
    }
    val adoptablePackages = remember(buckets.rustoreInstalled, buckets.otherCatalogMatches) {
        (buckets.rustoreInstalled + buckets.otherCatalogMatches).mapTo(mutableSetOf()) { it.packageName }
    }
    LaunchedEffect(buckets.rustoreInstalled, adoptablePackages) {
        val currentRuStore = buckets.rustoreInstalled.mapTo(mutableSetOf()) { it.packageName }
        val newlyDiscoveredRuStore = currentRuStore - seededRuStorePackages
        if (newlyDiscoveredRuStore.isNotEmpty()) {
            seededRuStorePackages = seededRuStorePackages + newlyDiscoveredRuStore
            selectedPackages = (selectedPackages + newlyDiscoveredRuStore).intersect(adoptablePackages)
        } else {
            val pruned = selectedPackages.intersect(adoptablePackages)
            if (pruned != selectedPackages) {
                selectedPackages = pruned
            }
        }
    }
    LaunchedEffect(buckets.signatureConflicts) {
        val nextChoices = buildMap {
            buckets.signatureConflicts.forEach { app ->
                put(app.packageName, signatureChoices[app.packageName] ?: SignatureConflictChoice.SKIP)
            }
        }
        if (nextChoices != signatureChoices) {
            signatureChoices = nextChoices
        }
    }
    val selectedAdoptCount = remember(selectedPackages, adoptablePackages) {
        selectedPackages.count { it in adoptablePackages }
    }
    val locale = LocalConfiguration.current.locales[0].let {
        if (it.language == "ru") "ru_RU" else "en_US"
    }
    val starterCategories = remember(settings.libraryEnabled, libraryCards, locale) {
        OnboardingStarterCatalog.categories(
            libraryEnabled = settings.libraryEnabled,
            libraryCards = libraryCards,
            locale = locale
        )
    }
    val activeStarterCategory = remember(starterCategories, activeStarterCategoryId) {
        starterCategories.firstOrNull { it.id == activeStarterCategoryId }
    }
    LaunchedEffect(activeStarterCategoryId, activeStarterCategory) {
        if (activeStarterCategoryId != null && activeStarterCategory == null) {
            activeStarterCategoryId = null
        }
    }
    LaunchedEffect(step, activeStarterCategory?.id) {
        if (step == OnboardingStep.STARTER_APPS && activeStarterCategory != null) {
            onLoadStarterCategoryIcons(activeStarterCategory)
        }
    }
    val selectedStarterApps = remember(starterCategories, selectedStarterPackages, installedPackages) {
        OnboardingStarterCatalog.resolveSelectedApps(
            categories = starterCategories,
            selectedPackages = selectedStarterPackages,
            installedPackages = installedPackages
        )
    }
    val selectedInActiveCategoryCount = remember(activeStarterCategory, selectedStarterPackages, installedPackages) {
        activeStarterCategory?.let {
            OnboardingStarterCatalog.selectedAppsInCategory(it, selectedStarterPackages, installedPackages).size
        } ?: 0
    }

    BackHandler(
        enabled = (step == OnboardingStep.STARTER_APPS && activeStarterCategory != null) ||
            OnboardingPolicy.previous(step) != null
    ) {
        if (step == OnboardingStep.STARTER_APPS && activeStarterCategory != null) {
            activeStarterCategoryId = null
        } else {
            OnboardingPolicy.previous(step)?.let { step = it }
        }
    }

    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val gradientBackdrop = Brush.verticalGradient(
        colors = listOf(
            colors.primary.copy(alpha = if (isDark) 0.14f else 0.08f),
            colors.background,
            colors.background
        )
    )
    val animatedProgress by animateFloatAsState(
        targetValue = OnboardingPolicy.progress(step),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "onboardingProgress"
    )

    val selectMethod: (PreferredInstallMethod) -> Unit = { method ->
        if (onSelectInstallMethod != null) {
            onSelectInstallMethod(method)
        } else {
            val isRoot = method == PreferredInstallMethod.ROOT
            onSaveSettings(
                settings.copy(
                    preferredInstallMethod = method,
                    rootSilentInstallEnabled = isRoot,
                    backgroundRootUpdates = isRoot
                )
            )
            if (method == PreferredInstallMethod.SHIZUKU) onRefreshShizuku()
            if (method == PreferredInstallMethod.ROOT && rootAvailable == null) onCheckRoot()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(gradientBackdrop)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter
    ) {
        Scaffold(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = ScreenPadding, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(
                            R.string.onboarding_step_counter,
                            OnboardingPolicy.stepNumber(step),
                            OnboardingPolicy.totalSteps()
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary
                    )
                    // Skip is always reachable on every step so the user is never trapped.
                    HubHeaderPill(
                        text = stringResource(R.string.onboarding_skip),
                        onClick = onSkip
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    trackColor = colors.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }
        }
    ) { contentPadding ->
        val listBottomPadding = 104.dp + contentPadding.calculateBottomPadding()
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = contentPadding.calculateTopPadding()),
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val slideIn = slideInHorizontally(tween(260)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(220))
                    val slideOut = slideOutHorizontally(tween(200)) { if (forward) -it / 5 else it / 5 } + fadeOut(tween(160))
                    slideIn togetherWith slideOut
                },
                label = "onboardingStepContent"
            ) { currentStep ->
                when (currentStep) {
                    OnboardingStep.SOURCES -> StepSources(
                        settings = settings,
                        onSaveSettings = onSaveSettings,
                        onSetFDroidEnabled = onSetFDroidEnabled,
                        onSetFDroidIzzyEnabled = onSetFDroidIzzyEnabled,
                        bottomContentPadding = listBottomPadding
                    )
                    OnboardingStep.INSTALL_METHOD_AND_PERMISSIONS -> StepInstallAndPermissions(
                        settings = settings,
                        shizukuStatus = shizukuStatus,
                        rootAvailable = rootAvailable,
                        onSelectMethod = selectMethod,
                        onRefreshShizuku = onRefreshShizuku,
                        onRequestShizukuPermission = { onRequestShizukuPermission() },
                        onCheckRoot = onCheckRoot,
                        bottomContentPadding = listBottomPadding
                    )
                    OnboardingStep.SMART_ADOPTION -> StepSmartAdoption(
                        buckets = buckets,
                        selectedPackages = selectedPackages,
                        onTogglePackage = { pkg ->
                            selectedPackages = if (pkg in selectedPackages) selectedPackages - pkg
                            else selectedPackages + pkg
                        },
                        onSelectAllRuStore = {
                            val rustorePkgs = buckets.rustoreInstalled.mapTo(mutableSetOf()) { it.packageName }
                            val allSelected = rustorePkgs.isNotEmpty() && rustorePkgs.all { it in selectedPackages }
                            selectedPackages = if (allSelected) selectedPackages - rustorePkgs
                            else selectedPackages + rustorePkgs
                        },
                        onUninstallRuStore = onUninstallRuStore,
                        signatureChoices = signatureChoices,
                        onSignatureChoice = { pkg, choice ->
                            signatureChoices = signatureChoices + (pkg to choice)
                        },
                        bottomContentPadding = listBottomPadding
                    )
                    OnboardingStep.STARTER_APPS -> StepStarterApps(
                        categories = starterCategories,
                        activeCategory = activeStarterCategory,
                        selectedStarterPackages = selectedStarterPackages,
                        installedPackages = installedPackages,
                        installedByPackage = installedByPackage,
                        starterIcons = starterIcons,
                        totalSelectedCount = selectedStarterApps.size,
                        onOpenCategory = { category -> activeStarterCategoryId = category.id },
                        onBackToCategories = { activeStarterCategoryId = null },
                        onTogglePackage = { pkg ->
                            if (pkg !in installedPackages) {
                                selectedStarterPackages = if (pkg in selectedStarterPackages) {
                                    selectedStarterPackages - pkg
                                } else {
                                    selectedStarterPackages + pkg
                                }
                            }
                        },
                        onToggleAllInCategory = { category ->
                            val selectable = category.apps
                                .filterNot { it.packageName in installedPackages }
                                .mapTo(mutableSetOf()) { it.packageName }
                            if (selectable.isNotEmpty()) {
                                val allSelected = selectable.all { it in selectedStarterPackages }
                                selectedStarterPackages = if (allSelected) {
                                    selectedStarterPackages - selectable
                                } else {
                                    selectedStarterPackages + selectable
                                }
                            }
                        },
                        onClearSelection = { selectedStarterPackages = emptySet() },
                        bottomContentPadding = listBottomPadding
                    )
                }
            }
            OnboardingBottomBar(
                step = step,
                inStarterCategoryDetail = step == OnboardingStep.STARTER_APPS && activeStarterCategory != null,
                selectedInActiveCategoryCount = selectedInActiveCategoryCount,
                selectedAdoptCount = selectedAdoptCount,
                reinstallCount = buckets.signatureConflicts.count {
                    signatureChoices[it.packageName] == SignatureConflictChoice.REINSTALL
                },
                selectedStarterCount = selectedStarterApps.size,
                onBack = { OnboardingPolicy.previous(step)?.let { step = it } },
                onBackToCategories = { activeStarterCategoryId = null },
                onNext = {
                    OnboardingPolicy.next(step)?.let { step = it } ?: onFinish(false)
                },
                onFinish = {
                    val toAdopt = (buckets.rustoreInstalled + buckets.otherCatalogMatches)
                        .filter { it.packageName in selectedPackages }
                    if (toAdopt.isNotEmpty()) {
                        onAdoptSelected(toAdopt)
                    }
                    buckets.signatureConflicts
                        .filter { signatureChoices[it.packageName] == SignatureConflictChoice.REINSTALL }
                        .forEach(onReinstallConflict)
                    if (selectedStarterApps.isNotEmpty()) {
                        onInstallStarterApps(selectedStarterApps)
                    }
                    onFinish(selectedStarterApps.isNotEmpty())
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        }
    }
}

@Composable
private fun StepSources(
    settings: StoreSettings,
    onSaveSettings: (StoreSettings) -> Unit,
    onSetFDroidEnabled: ((Boolean) -> Unit)?,
    onSetFDroidIzzyEnabled: ((Boolean) -> Unit)?,
    bottomContentPadding: Dp
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().fadingTopEdge(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 12.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "welcome_hero") {
            HubPanel(tint = MaterialTheme.colorScheme.primary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(
                        model = null,
                        contentDescription = null,
                        size = 52.dp,
                        fallbackPackageName = context.packageName
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.onboarding_welcome_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            stringResource(R.string.onboarding_welcome_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item(key = "step1_heading") {
            Text(
                stringResource(R.string.onboarding_step1_title),
                style = MaterialTheme.typography.titleMedium
            )
        }
        // RuStore
        item(key = "source_rustore") {
            WyCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HubTag("RuStore", tint = sourceTint("RuStore"))
                        HubTag(
                            stringResource(R.string.onboarding_rustore_included),
                            tint = StatusTone.READY.color()
                        )
                    }
                    Text(
                        stringResource(R.string.sources_rustore_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        // Wy Store Library
        item(key = "source_library") {
            WyCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HubTag("Wy Store", tint = sourceTint("Wy Store"))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(settings.libraryEnabled) {
                                onSaveSettings(settings.copy(libraryEnabled = it))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.sources_library_description),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Switch(checked = settings.libraryEnabled, onCheckedChange = null)
                    }
                }
            }
        }
        // GitHub
        item(key = "source_github") {
            WyCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HubTag("GitHub Releases", tint = sourceTint("GitHub"))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(settings.githubEnabled) {
                                onSaveSettings(settings.copy(githubEnabled = it))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.sources_github_enable),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(checked = settings.githubEnabled, onCheckedChange = null)
                    }
                }
            }
        }
        // F-Droid + optional IzzyOnDroid
        item(key = "source_fdroid") {
            WyCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HubTag(stringResource(R.string.source_fdroid))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(settings.fdroidEnabled) { enabled ->
                                if (onSetFDroidEnabled != null) onSetFDroidEnabled(enabled)
                                else onSaveSettings(settings.copy(fdroidEnabled = enabled))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.settings_v2_fdroid_enable),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                stringResource(R.string.settings_v2_fdroid_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = settings.fdroidEnabled, onCheckedChange = null)
                    }
                    AnimatedVisibility(visible = settings.fdroidEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            WyDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .switchRow(settings.fdroidIzzyEnabled) { enabled ->
                                        if (onSetFDroidIzzyEnabled != null) onSetFDroidIzzyEnabled(enabled)
                                        else onSaveSettings(settings.copy(fdroidIzzyEnabled = enabled))
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.settings_v2_fdroid_izzy_title),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        stringResource(R.string.settings_v2_fdroid_izzy_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = settings.fdroidIzzyEnabled, onCheckedChange = null)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepInstallAndPermissions(
    settings: StoreSettings,
    shizukuStatus: ShizukuSnapshot,
    rootAvailable: Boolean?,
    onSelectMethod: (PreferredInstallMethod) -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onCheckRoot: () -> Unit,
    bottomContentPadding: Dp
) {
    val context = LocalContext.current
    val permissionRepository = remember(context) { PermissionRepository(context) }
    var snapshot by remember { mutableStateOf(permissionRepository.snapshot()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, permissionRepository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = permissionRepository.snapshot()
                onRefreshShizuku()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionStore = remember(context) { NotificationPermissionStore(context) }
    var notificationsAsked by remember { mutableStateOf(permissionStore.asked()) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        snapshot = permissionRepository.snapshot()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().fadingTopEdge(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 12.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "step2_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.onboarding_step2_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    stringResource(R.string.onboarding_step2_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item(key = "install_methods") {
            InstallMethodGroup(
                selectedMethod = settings.preferredInstallMethod,
                shizukuStatus = shizukuStatus,
                rootAvailable = rootAvailable,
                onSelectMethod = onSelectMethod,
                onRefreshShizuku = onRefreshShizuku,
                onRequestShizukuPermission = onRequestShizukuPermission,
                onCheckRoot = onCheckRoot
            )
        }
        item(key = "permissions_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.onboarding_permissions_title),
                    style = MaterialTheme.typography.titleMedium
                )
                // Notifications permission
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.permissions_notifications_title),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            HubTag(
                                stringResource(
                                    if (snapshot.notificationsGranted) R.string.onboarding_perm_granted
                                    else R.string.onboarding_perm_needed
                                ),
                                tint = if (snapshot.notificationsGranted) StatusTone.READY.color()
                                else StatusTone.PAUSED.color()
                            )
                        }
                        Text(
                            stringResource(R.string.permissions_notifications_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!snapshot.notificationsGranted) {
                            FilledTonalButton(
                                onClick = {
                                    val action = NotificationPermissionPolicy.actionForRequest(
                                        granted = snapshot.notificationsGranted,
                                        alreadyAsked = notificationsAsked
                                    )
                                    val openSettings = {
                                        openNotificationSettingsWithFallback(context)
                                    }
                                    if (action == NotificationPermissionAction.ASK_SYSTEM &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        permissionStore.markAsked()
                                        notificationsAsked = true
                                        if (runCatching {
                                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }.isFailure
                                        ) {
                                            openSettings()
                                        }
                                    } else {
                                        openSettings()
                                    }
                                },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(stringResource(R.string.onboarding_perm_grant))
                            }
                        }
                    }
                }

                // Unknown sources permission
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.permissions_unknown_sources_title),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            HubTag(
                                stringResource(
                                    if (snapshot.canInstallUnknownApps) R.string.onboarding_perm_granted
                                    else R.string.onboarding_perm_needed
                                ),
                                tint = if (snapshot.canInstallUnknownApps) StatusTone.READY.color()
                                else StatusTone.PAUSED.color()
                            )
                        }
                        Text(
                            stringResource(R.string.permissions_unknown_sources_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!snapshot.canInstallUnknownApps) {
                            FilledTonalButton(
                                onClick = { context.openUnknownSourcesSettings() },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(stringResource(R.string.onboarding_perm_grant))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepSmartAdoption(
    buckets: OnboardingAdoptionBuckets,
    selectedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onSelectAllRuStore: () -> Unit,
    onUninstallRuStore: () -> Unit,
    signatureChoices: Map<String, SignatureConflictChoice>,
    onSignatureChoice: (String, SignatureConflictChoice) -> Unit,
    bottomContentPadding: Dp
) {
    // Non-RuStore groups stay collapsed by default so users focus on safe RuStore transfers first.
    var otherCatalogExpanded by rememberSaveable { mutableStateOf(false) }
    var googleExpanded by rememberSaveable { mutableStateOf(false) }
    var noSourceExpanded by rememberSaveable { mutableStateOf(false) }

    val allRuStoreSelected = buckets.rustoreInstalled.isNotEmpty() &&
        buckets.rustoreInstalled.all { it.packageName in selectedPackages }

    LazyColumn(
        modifier = Modifier.fillMaxSize().fadingTopEdge(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 12.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "step3_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.onboarding_step3_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    stringResource(R.string.onboarding_step3_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (buckets.totalActionable == 0 && buckets.googlePlayConflicts.isEmpty() && buckets.noSourceApps.isEmpty()) {
            item(key = "step3_empty") {
                HubPanel(tint = StatusTone.READY.color() ?: MaterialTheme.colorScheme.primary) {
                    Text(
                        stringResource(R.string.onboarding_nothing_to_adopt),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // 1. RuStore-installed apps (expanded & pre-selected)
        if (buckets.rustoreInstalled.isNotEmpty()) {
            item(key = "rustore_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.onboarding_clean_group, buckets.rustoreInstalled.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            stringResource(R.string.onboarding_clean_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HubTextAction(onClick = onSelectAllRuStore) {
                        Text(
                            stringResource(
                                if (allRuStoreSelected) R.string.library_select_none else R.string.library_select_all
                            )
                        )
                    }
                }
            }
            items(buckets.rustoreInstalled, key = { "rustore:${it.packageName}" }) { app ->
                SelectableAdoptionRow(
                    app = app,
                    checked = app.packageName in selectedPackages,
                    onToggle = { onTogglePackage(app.packageName) }
                )
            }
        }

        // RuStore client uninstall recommendation (shown whenever ru.vk.store is installed)
        if (buckets.rustoreAppInstalled) {
            item(key = "rustore_uninstall_card") {
                HubPanel(tint = MaterialTheme.colorScheme.primary) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.onboarding_rustore_uninstall_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            stringResource(R.string.onboarding_rustore_uninstall_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = onUninstallRuStore,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                stringResource(R.string.onboarding_rustore_uninstall_button),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 2. Other catalogue matches (collapsed & unchecked by default)
        if (buckets.otherCatalogMatches.isNotEmpty()) {
            item(key = "other_catalog_card") {
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { otherCatalogExpanded = !otherCatalogExpanded },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(
                                        R.string.onboarding_other_catalog_group,
                                        buckets.otherCatalogMatches.size
                                    ),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(R.string.onboarding_other_catalog_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (otherCatalogExpanded) Icons.Outlined.KeyboardArrowUp
                                else Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(
                            visible = otherCatalogExpanded,
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WyDivider()
                                buckets.otherCatalogMatches.forEach { app ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onTogglePackage(app.packageName) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        InstalledAppIcon(app, Modifier.size(34.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                app.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                app.versionName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        Checkbox(
                                            checked = app.packageName in selectedPackages,
                                            onCheckedChange = { onTogglePackage(app.packageName) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Google Play apps (collapsed, info-only, no checkboxes)
        if (buckets.googlePlayConflicts.isNotEmpty()) {
            item(key = "google_play_card") {
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { googleExpanded = !googleExpanded },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(R.string.onboarding_google_group, buckets.googlePlayConflicts.size),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    HubTag(
                                        "Google Play",
                                        tint = StatusTone.PAUSED.color()
                                    )
                                }
                                Text(
                                    stringResource(R.string.onboarding_google_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (googleExpanded) Icons.Outlined.KeyboardArrowUp
                                else Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(
                            visible = googleExpanded,
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WyDivider()
                                buckets.googlePlayConflicts.forEach { app ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        InstalledAppIcon(app, Modifier.size(34.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                app.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                app.versionName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Real signature conflicts (explicit Skip vs Reinstall, zero spam dialogs)
        if (buckets.signatureConflicts.isNotEmpty()) {
            item(key = "signature_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            stringResource(R.string.onboarding_signature_group, buckets.signatureConflicts.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                        HubTag(
                            stringResource(R.string.onboarding_signature_badge),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        stringResource(R.string.onboarding_signature_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(buckets.signatureConflicts, key = { "sig:${it.packageName}" }) { app ->
                val choice = signatureChoices[app.packageName] ?: SignatureConflictChoice.SKIP
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InstalledAppIcon(app, Modifier.size(36.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    app.versionName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HubChoiceChip(
                                selected = choice == SignatureConflictChoice.SKIP,
                                onClick = { onSignatureChoice(app.packageName, SignatureConflictChoice.SKIP) },
                                label = { Text(stringResource(R.string.onboarding_choice_skip)) }
                            )
                            HubChoiceChip(
                                selected = choice == SignatureConflictChoice.REINSTALL,
                                onClick = { onSignatureChoice(app.packageName, SignatureConflictChoice.REINSTALL) },
                                label = { Text(stringResource(R.string.onboarding_choice_reinstall)) }
                            )
                        }
                    }
                }
            }
        }

        // 5. No-source apps (quiet collapsed summary)
        if (buckets.noSourceApps.isNotEmpty()) {
            item(key = "no_source_card") {
                WyCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { noSourceExpanded = !noSourceExpanded },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(R.string.onboarding_no_source_group, buckets.noSourceApps.size),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(R.string.onboarding_no_source_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (noSourceExpanded) Icons.Outlined.KeyboardArrowUp
                                else Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(visible = noSourceExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                WyDivider()
                                buckets.noSourceApps.take(MAX_NO_SOURCE_PREVIEW).forEach { app ->
                                    Text(
                                        app.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableAdoptionRow(
    app: InstalledApp,
    checked: Boolean,
    onToggle: () -> Unit
) {
    WyCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onToggle
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstalledAppIcon(app, Modifier.size(38.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    app.label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    app.versionName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepStarterApps(
    categories: List<OnboardingStarterCategory>,
    activeCategory: OnboardingStarterCategory?,
    selectedStarterPackages: Set<String>,
    installedPackages: Set<String>,
    installedByPackage: Map<String, InstalledApp>,
    starterIcons: Map<String, String>,
    totalSelectedCount: Int,
    onOpenCategory: (OnboardingStarterCategory) -> Unit,
    onBackToCategories: () -> Unit,
    onTogglePackage: (String) -> Unit,
    onToggleAllInCategory: (OnboardingStarterCategory) -> Unit,
    onClearSelection: () -> Unit,
    bottomContentPadding: Dp
) {
    AnimatedContent(
        targetState = activeCategory,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val enteringDetail = targetState != null
            val slideIn = slideInHorizontally(tween(240)) { if (enteringDetail) it / 4 else -it / 4 } + fadeIn(tween(200))
            val slideOut = slideOutHorizontally(tween(190)) { if (enteringDetail) -it / 5 else it / 5 } + fadeOut(tween(150))
            slideIn togetherWith slideOut
        },
        contentKey = { it?.id },
        label = "onboardingStarterCategoryContent"
    ) { category ->
        if (category == null) {
            StarterCategoryOverviewList(
                categories = categories,
                selectedStarterPackages = selectedStarterPackages,
                installedPackages = installedPackages,
                totalSelectedCount = totalSelectedCount,
                onOpenCategory = onOpenCategory,
                onClearSelection = onClearSelection,
                bottomContentPadding = bottomContentPadding
            )
        } else {
            StarterCategoryDetailList(
                category = category,
                selectedStarterPackages = selectedStarterPackages,
                installedPackages = installedPackages,
                installedByPackage = installedByPackage,
                starterIcons = starterIcons,
                onBackToCategories = onBackToCategories,
                onTogglePackage = onTogglePackage,
                onToggleAll = { onToggleAllInCategory(category) },
                bottomContentPadding = bottomContentPadding
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterCategoryOverviewList(
    categories: List<OnboardingStarterCategory>,
    selectedStarterPackages: Set<String>,
    installedPackages: Set<String>,
    totalSelectedCount: Int,
    onOpenCategory: (OnboardingStarterCategory) -> Unit,
    onClearSelection: () -> Unit,
    bottomContentPadding: Dp
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f

    LazyColumn(
        modifier = Modifier.fillMaxSize().fadingTopEdge(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 12.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "step4_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.onboarding_step4_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    stringResource(R.string.onboarding_step4_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        item(key = "step4_notice") {
            HubPanel(tint = colors.primary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            stringResource(R.string.onboarding_starter_notice_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            stringResource(R.string.onboarding_starter_notice_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (totalSelectedCount > 0) {
            item(key = "step4_summary") {
                WyCard(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.onboarding_starter_selected_summary, totalSelectedCount),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.primary,
                            modifier = Modifier.weight(1f)
                        )
                        HubTextAction(onClick = onClearSelection) {
                            Text(stringResource(R.string.onboarding_starter_clear))
                        }
                    }
                }
            }
        }

        items(categories, key = { "starter_cat:${it.id}" }) { category ->
            val selectedInCategory = remember(category, selectedStarterPackages, installedPackages) {
                OnboardingStarterCatalog.selectedAppsInCategory(
                    category = category,
                    selectedPackages = selectedStarterPackages,
                    installedPackages = installedPackages
                )
            }
            val installedCount = remember(category, installedPackages) {
                OnboardingStarterCatalog.installedCountInCategory(category, installedPackages)
            }
            val examples = remember(category) {
                OnboardingStarterCatalog.visiblePreviewExamples(category, limit = 3)
            }
            val accent = starterCategoryTint(category.icon)

            WyCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenCategory(category) }
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = if (isDark) 0.18f else 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = starterCategoryVector(category.icon),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                stringResource(category.titleRes),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedInCategory.isEmpty()) {
                                val joined = examples.joinToString(", ")
                                val previewText = if (category.apps.size > examples.size) {
                                    stringResource(R.string.onboarding_starter_examples, joined)
                                } else {
                                    joined
                                }
                                Text(
                                    previewText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (installedCount > 0) {
                                Text(
                                    stringResource(R.string.onboarding_starter_installed_count, installedCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        if (selectedInCategory.isNotEmpty()) {
                            HubTag(
                                text = selectedInCategory.size.toString(),
                                tint = colors.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant
                        )
                    }

                    if (selectedInCategory.isNotEmpty()) {
                        val visibleChips = selectedInCategory.take(MAX_STARTER_SELECTED_CHIPS)
                        val overflowCount = selectedInCategory.size - visibleChips.size
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            visibleChips.forEach { app ->
                                HubTag(
                                    text = app.displayName,
                                    tint = colors.primary
                                )
                            }
                            if (overflowCount > 0) {
                                HubTag(
                                    text = stringResource(R.string.onboarding_starter_more_selected, overflowCount),
                                    tint = colors.secondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StarterCategoryDetailList(
    category: OnboardingStarterCategory,
    selectedStarterPackages: Set<String>,
    installedPackages: Set<String>,
    installedByPackage: Map<String, InstalledApp>,
    starterIcons: Map<String, String>,
    onBackToCategories: () -> Unit,
    onTogglePackage: (String) -> Unit,
    onToggleAll: () -> Unit,
    bottomContentPadding: Dp
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val accent = starterCategoryTint(category.icon)
    val selectablePackages = remember(category, installedPackages) {
        category.apps.filterNot { it.packageName in installedPackages }.mapTo(mutableSetOf()) { it.packageName }
    }
    val allSelectableSelected = selectablePackages.isNotEmpty() &&
        selectablePackages.all { it in selectedStarterPackages }
    val selectedCount = remember(category, selectedStarterPackages, installedPackages) {
        OnboardingStarterCatalog.selectedAppsInCategory(category, selectedStarterPackages, installedPackages).size
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().fadingTopEdge(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 12.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "starter_detail_header:${category.id}") {
            WyCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onBackToCategories)
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                stringResource(R.string.onboarding_starter_categories_back),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selectablePackages.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            HubTextAction(onClick = onToggleAll) {
                                Text(
                                    stringResource(
                                        if (allSelectableSelected) R.string.onboarding_starter_select_none
                                        else R.string.library_select_all
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(accent.copy(alpha = if (isDark) 0.18f else 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = starterCategoryVector(category.icon),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            stringResource(category.titleRes),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedCount > 0) {
                            HubTag(text = selectedCount.toString(), tint = colors.primary)
                        }
                    }
                }
            }
        }

        items(category.apps, key = { "starter_app:${category.id}:${it.packageName}" }) { app ->
            val installedApp = installedByPackage[app.packageName]
            val isInstalled = installedApp != null
            val checked = !isInstalled && app.packageName in selectedStarterPackages
            val tagText = app.shortTagRes?.let { stringResource(it) } ?: app.shortTag

            if (isInstalled) {
                WyCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .alpha(0.76f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InstalledAppIcon(installedApp, Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                app.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tagText.isNotBlank()) {
                                Text(
                                    tagText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        HubTag(
                            text = stringResource(R.string.onboarding_starter_installed_badge),
                            tint = StatusTone.READY.color()
                        )
                    }
                }
            } else {
                WyCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onTogglePackage(app.packageName) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            model = starterIcons[app.packageName] ?: app.iconUrl,
                            contentDescription = null,
                            size = 40.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                app.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tagText.isNotBlank()) {
                                Text(
                                    tagText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onTogglePackage(app.packageName) }
                        )
                    }
                }
            }
        }
    }
}

private fun starterCategoryVector(icon: StarterCategoryIcon): ImageVector = when (icon) {
    StarterCategoryIcon.MARKETPLACES -> Icons.Outlined.ShoppingCart
    StarterCategoryIcon.FOOD -> Icons.Outlined.Home
    StarterCategoryIcon.BANKS -> Icons.Outlined.Lock
    StarterCategoryIcon.STATE -> Icons.Outlined.AccountBox
    StarterCategoryIcon.SOCIAL -> Icons.Outlined.MailOutline
    StarterCategoryIcon.TRANSPORT -> Icons.Outlined.Place
    StarterCategoryIcon.MEDIA -> Icons.Outlined.PlayArrow
    StarterCategoryIcon.TELECOM_HEALTH -> Icons.Outlined.Call
    StarterCategoryIcon.FOREIGN_LIBRARY -> Icons.Outlined.Star
}

@Composable
private fun starterCategoryTint(icon: StarterCategoryIcon): Color {
    val colors = MaterialTheme.colorScheme
    return when (icon) {
        StarterCategoryIcon.MARKETPLACES -> colors.primary
        StarterCategoryIcon.FOOD -> StatusTone.READY.color() ?: colors.primary
        StarterCategoryIcon.BANKS -> colors.tertiary
        StarterCategoryIcon.STATE -> colors.secondary
        StarterCategoryIcon.SOCIAL -> colors.primary
        StarterCategoryIcon.TRANSPORT -> StatusTone.PAUSED.color() ?: colors.secondary
        StarterCategoryIcon.MEDIA -> colors.tertiary
        StarterCategoryIcon.TELECOM_HEALTH -> StatusTone.READY.color() ?: colors.secondary
        StarterCategoryIcon.FOREIGN_LIBRARY -> sourceTint("Wy Store") ?: colors.primary
    }
}

@Composable
private fun OnboardingBottomBar(
    step: OnboardingStep,
    inStarterCategoryDetail: Boolean,
    selectedInActiveCategoryCount: Int,
    selectedAdoptCount: Int,
    reinstallCount: Int,
    selectedStarterCount: Int,
    onBack: () -> Unit,
    onBackToCategories: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasPrevious = OnboardingPolicy.previous(step) != null
    val isLast = OnboardingPolicy.next(step) == null
    val colors = MaterialTheme.colorScheme
    // Floating capsule matching FloatingNavigationBar so scrolled step cards pass smoothly under
    // the controls without a hard horizontal Scaffold divider.
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = ScreenPadding, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainer,
        shadowElevation = 6.dp,
        border = if (LocalHubStyle.current) BorderStroke(1.dp, colors.outlineVariant) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inStarterCategoryDetail) {
                Button(
                    onClick = onBackToCategories,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (selectedInActiveCategoryCount > 0) {
                            stringResource(R.string.onboarding_starter_category_done, selectedInActiveCategoryCount)
                        } else {
                            stringResource(R.string.onboarding_starter_back_to_categories)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                if (hasPrevious) {
                    FilledTonalButton(onClick = onBack) {
                        Text(stringResource(R.string.onboarding_back), maxLines = 1)
                    }
                }
                Button(
                    onClick = if (isLast) onFinish else onNext,
                    modifier = Modifier.weight(1f)
                ) {
                    val totalAdoptActions = selectedAdoptCount + reinstallCount
                    Text(
                        when {
                            isLast && selectedStarterCount > 0 ->
                                stringResource(R.string.onboarding_starter_install_and_finish, selectedStarterCount)
                            isLast && totalAdoptActions > 0 ->
                                stringResource(R.string.onboarding_adopt_and_finish, totalAdoptActions)
                            isLast -> stringResource(R.string.onboarding_finish)
                            else -> stringResource(R.string.onboarding_next)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private const val MAX_NO_SOURCE_PREVIEW = 20
private const val MAX_STARTER_SELECTED_CHIPS = 5
