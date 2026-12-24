package dev.wystore.ui.onboarding

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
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
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.ShizukuSnapshot
import dev.wystore.updates.ShizukuStatus

/**
 * 3-step first-install setup wizard for Wy Store.
 *
 * Step 1: Welcome & app sources (RuStore, Wy Store, GitHub, F-Droid + optional IzzyOnDroid).
 * Step 2: Install method (Standard / Shizuku / Root) & core permissions.
 * Step 3: Smart app adoption (RuStore in-place apps, RuStore uninstall tip, collapsed other
 *         catalogue matches, info-only Google Play list, and real signature conflicts).
 */
@Composable
fun OnboardingScreen(
    settings: StoreSettings,
    installed: List<InstalledApp>,
    managed: List<ManagedApp>,
    onSaveSettings: (StoreSettings) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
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
    onReinstallConflict: (InstalledApp) -> Unit = {}
) {
    var step by rememberSaveable { mutableStateOf(OnboardingStep.SOURCES) }
    val managedPackages = remember(managed) { managed.mapTo(mutableSetOf()) { it.packageName } }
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
    var selectedPackages by rememberSaveable(
        buckets.rustoreInstalled.map { it.packageName },
        stateSaver = packageSetSaver
    ) {
        mutableStateOf(OnboardingPolicy.defaultSelectedPackages(buckets))
    }
    var signatureChoices by remember(buckets.signatureConflicts) {
        mutableStateOf(OnboardingPolicy.defaultSignatureChoices(buckets))
    }
    val adoptablePackages = remember(buckets.rustoreInstalled, buckets.otherCatalogMatches) {
        (buckets.rustoreInstalled + buckets.otherCatalogMatches).mapTo(mutableSetOf()) { it.packageName }
    }
    val selectedAdoptCount = remember(selectedPackages, adoptablePackages) {
        selectedPackages.count { it in adoptablePackages }
    }

    BackHandler(enabled = OnboardingPolicy.previous(step) != null) {
        OnboardingPolicy.previous(step)?.let { step = it }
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

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(gradientBackdrop),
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
                }
            }
            OnboardingBottomBar(
                step = step,
                selectedAdoptCount = selectedAdoptCount,
                reinstallCount = signatureChoices.values.count { it == SignatureConflictChoice.REINSTALL },
                onBack = { OnboardingPolicy.previous(step)?.let { step = it } },
                onNext = {
                    OnboardingPolicy.next(step)?.let { step = it } ?: onComplete()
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
                    onComplete()
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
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
                                    if (action == NotificationPermissionAction.ASK_SYSTEM &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        permissionStore.markAsked()
                                        notificationsAsked = true
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                        runCatching { context.startActivity(intent) }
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

@Composable
private fun OnboardingBottomBar(
    step: OnboardingStep,
    selectedAdoptCount: Int,
    reinstallCount: Int,
    onBack: () -> Unit,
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

private const val MAX_NO_SOURCE_PREVIEW = 20
