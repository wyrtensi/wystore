package dev.wystore.ui.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.wystore.BuildConfig
import dev.wystore.InstallQueueItem
import dev.wystore.R
import dev.wystore.data.FeedbackLinks
import dev.wystore.data.GitHubRepository
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreSettings
import dev.wystore.localization.AppLocaleController
import dev.wystore.permissions.PermissionRepository
import dev.wystore.permissions.WorkProfileEnvironment
import dev.wystore.selfupdate.SelfUpdateStatus
import dev.wystore.ui.components.CompactSettingSwitch
import dev.wystore.ui.components.DialogButton
import dev.wystore.ui.components.HubAlertDialog
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.HubNote
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.SectionSpacing
import dev.wystore.ui.components.SourceDisclaimer
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.color
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.glyphTint
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.ShizukuSnapshot
import dev.wystore.updates.ShizukuStatus
import dev.wystore.updates.SilentInstallRefusal
import dev.wystore.updates.SilentUpdatePolicy
import dev.wystore.updates.model.QueueMode
import kotlin.math.roundToInt

enum class SettingsEntry {
    SOURCES,
    ABOUT,
    INSTALL_AND_UPDATES,
    NOTIFICATIONS,
    APPEARANCE,
    DEVICE_AND_DATA
}

private enum class SettingsSubScreen {
    UPDATES,
    SOURCES,
    NOTIFICATIONS,
    APPEARANCE,
    DEVICE_AND_DATA,
    PERMISSIONS,
    ABOUT
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    settings: StoreSettings,
    rootAvailable: Boolean?,
    managedCount: Int,
    githubCount: Int,
    onSave: (StoreSettings) -> Unit,
    onCheckRoot: () -> Unit,
    onExportUri: (android.net.Uri) -> Unit,
    onImportUri: (android.net.Uri, Boolean) -> Unit,
    onExportJson: () -> String,
    onRestoreJson: (String, Boolean) -> Unit,
    onOpenGitHub: () -> Unit = {},
    selfUpdate: SelfUpdateStatus = SelfUpdateStatus.Idle,
    selfUpdateQueueItem: InstallQueueItem? = null,
    selfUpdatePending: PendingUpdate? = null,
    onCheckSelfUpdate: () -> Unit = {},
    onInstallSelfUpdate: () -> Unit = {},
    onInstallDownloadedSelfUpdate: () -> Unit = {},
    onCancelSelfUpdateDownload: (String) -> Unit = {},
    openGooglePlayUpdates: Boolean = false,
    initialEntry: SettingsEntry? = null,
    shizukuStatus: ShizukuSnapshot = ShizukuSnapshot(
        status = ShizukuStatus.NOT_INSTALLED,
        isInstalled = false,
        binderAlive = false,
        permissionGranted = false
    ),
    onRefreshShizuku: () -> Unit = {},
    onRequestShizukuPermission: () -> Boolean = { false },
    onSetPreferredInstallMethod: ((PreferredInstallMethod) -> Unit)? = null,
    libraryAppsCount: Int = 0,
    libraryUpdatedAtMillis: Long? = null,
    libraryRefreshing: Boolean = false,
    onRefreshLibraryCatalog: (() -> Unit)? = null,
    githubRepositories: List<GitHubRepository> = emptyList(),
    onAddGitHubRepository: ((String) -> Unit)? = null,
    onRemoveGitHubRepository: ((GitHubRepository) -> Unit)? = null,
    onSetFDroidEnabled: ((Boolean) -> Unit)? = null,
    onSetFDroidIzzyEnabled: ((Boolean) -> Unit)? = null,
    onAddFDroidRepository: ((String, String?, String?) -> Boolean)? = null,
    onRemoveFDroidRepository: ((String) -> Unit)? = null,
    onToggleFDroidRepository: ((String, Boolean) -> Unit)? = null,
    onSetUpdateNotificationSoundEnabled: ((Boolean) -> Unit)? = null,
    onSetDeltaPatchingEnabled: ((Boolean) -> Unit)? = null,
    onRunOnboarding: (() -> Unit)? = null
) {
    var subScreen by rememberSaveable {
        mutableStateOf(
            when {
                openGooglePlayUpdates -> SettingsSubScreen.UPDATES
                initialEntry == SettingsEntry.SOURCES -> SettingsSubScreen.SOURCES
                initialEntry == SettingsEntry.ABOUT -> SettingsSubScreen.ABOUT
                initialEntry == SettingsEntry.INSTALL_AND_UPDATES -> SettingsSubScreen.UPDATES
                initialEntry == SettingsEntry.NOTIFICATIONS -> SettingsSubScreen.NOTIFICATIONS
                initialEntry == SettingsEntry.APPEARANCE -> SettingsSubScreen.APPEARANCE
                initialEntry == SettingsEntry.DEVICE_AND_DATA -> SettingsSubScreen.DEVICE_AND_DATA
                else -> null
            }
        )
    }
    var returnTarget by rememberSaveable { mutableStateOf<SettingsSubScreen?>(null) }
    var googlePlayEntryPending by rememberSaveable { mutableStateOf(openGooglePlayUpdates) }
    val updatesScrollState = rememberScrollState()
    var googlePlayGroupTop by remember { mutableIntStateOf(-1) }
    val googlePlayFocus = remember { FocusRequester() }

    val navigateBack: () -> Unit = {
        val parent = returnTarget
        returnTarget = null
        subScreen = parent
    }

    BackHandler(enabled = subScreen != null) { navigateBack() }

    val inputModeManager = LocalInputModeManager.current
    val subScreenFocus = remember { FocusRequester() }
    val hubFocus = remember { SettingsSubScreen.entries.associateWith { FocusRequester() } }
    var lastSubScreen by rememberSaveable { mutableStateOf<SettingsSubScreen?>(null) }
    LaunchedEffect(subScreen) {
        val opened = subScreen
        if (opened != null) lastSubScreen = opened
        if (inputModeManager.inputMode != InputMode.Keyboard) return@LaunchedEffect
        val target = if (opened != null) subScreenFocus else lastSubScreen?.let(hubFocus::getValue)
        target ?: return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            if (runCatching { target.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    LaunchedEffect(subScreen, googlePlayEntryPending, googlePlayGroupTop) {
        if (subScreen != SettingsSubScreen.UPDATES || !googlePlayEntryPending || googlePlayGroupTop < 0) return@LaunchedEffect
        withFrameNanos { }
        updatesScrollState.scrollTo(googlePlayGroupTop)
        if (inputModeManager.inputMode == InputMode.Keyboard) googlePlayFocus.requestFocus()
        googlePlayEntryPending = false
    }

    var editedSettings by remember(settings) { mutableStateOf(settings) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val applySettings: (StoreSettings) -> Unit = { next ->
        editedSettings = next
        onSave(next)
    }

    val selectInstallMethod: (PreferredInstallMethod) -> Unit = { method ->
        val isRoot = method == PreferredInstallMethod.ROOT
        editedSettings = editedSettings.copy(
            preferredInstallMethod = method,
            rootSilentInstallEnabled = isRoot,
            backgroundRootUpdates = isRoot
        )
        if (onSetPreferredInstallMethod != null) {
            onSetPreferredInstallMethod(method)
        } else {
            onSave(editedSettings)
            if (method == PreferredInstallMethod.SHIZUKU) onRefreshShizuku()
            if (method == PreferredInstallMethod.ROOT && rootAvailable == null) onCheckRoot()
        }
    }

    val current = subScreen
    if (current != null) {
        Box(
            modifier
                .fillMaxSize()
                .focusRequester(subScreenFocus)
                .focusGroup()
        ) {
            when (current) {
                SettingsSubScreen.UPDATES -> SettingsSubPage(
                    title = stringResource(R.string.settings_v2_cat_install_title),
                    scrollState = updatesScrollState,
                    onBack = navigateBack
                ) {
                    InstallMethodGroup(
                        selectedMethod = editedSettings.preferredInstallMethod,
                        shizukuStatus = shizukuStatus,
                        rootAvailable = rootAvailable,
                        onSelectMethod = selectInstallMethod,
                        onRefreshShizuku = onRefreshShizuku,
                        onRequestShizukuPermission = { onRequestShizukuPermission() },
                        onCheckRoot = onCheckRoot
                    )

                    if (SettingsPolicy.showsRootAdvancedSwitches(
                            preferredInstallMethod = editedSettings.preferredInstallMethod,
                            rootSilentUninstallEnabled = editedSettings.rootSilentUninstallEnabled,
                            rootBackgroundDownloadsEnabled = editedSettings.rootBackgroundDownloadsEnabled,
                            backgroundRootUpdates = editedSettings.backgroundRootUpdates
                        )
                    ) {
                        SettingsGroup(
                            title = stringResource(R.string.settings_v2_method_root),
                            subtitle = stringResource(R.string.settings_v2_method_root_desc)
                        ) {
                            CompactSettingSwitch(
                                stringResource(R.string.settings_silent_root_install),
                                editedSettings.backgroundRootUpdates,
                                enabled = rootAvailable == true || editedSettings.backgroundRootUpdates
                            ) {
                                applySettings(
                                    editedSettings.copy(
                                        backgroundRootUpdates = it,
                                        rootSilentInstallEnabled = it
                                    )
                                )
                            }
                            CompactSettingSwitch(
                                stringResource(R.string.settings_silent_root_uninstall),
                                editedSettings.rootSilentUninstallEnabled,
                                enabled = rootAvailable == true || editedSettings.rootSilentUninstallEnabled
                            ) {
                                applySettings(editedSettings.copy(rootSilentUninstallEnabled = it))
                            }
                            CompactSettingSwitch(
                                stringResource(R.string.settings_root_background_downloads),
                                editedSettings.rootBackgroundDownloadsEnabled,
                                enabled = rootAvailable == true || editedSettings.rootBackgroundDownloadsEnabled
                            ) {
                                applySettings(editedSettings.copy(rootBackgroundDownloadsEnabled = it))
                            }
                        }
                    }

                    SettingsGroup(
                        title = stringResource(R.string.settings_auto_download_title),
                        subtitle = stringResource(R.string.settings_auto_download_hint)
                    ) {
                        CompactSettingSwitch(
                            stringResource(R.string.settings_auto_download_updates),
                            editedSettings.autoDownloadUpdates
                        ) {
                            applySettings(editedSettings.copy(autoDownloadUpdates = it))
                        }
                        WyDivider()
                        CompactSettingSwitch(
                            stringResource(R.string.settings_auto_install_updates),
                            editedSettings.autoInstallUpdates
                        ) {
                            applySettings(editedSettings.copy(autoInstallUpdates = it))
                        }
                        CompactSettingSwitch(
                            stringResource(R.string.settings_auto_install_new_apps),
                            editedSettings.autoInstallNewApps
                        ) {
                            applySettings(editedSettings.copy(autoInstallNewApps = it))
                        }
                        CompactSettingSwitch(
                            stringResource(R.string.settings_show_excluded_updates),
                            editedSettings.showExcludedUpdates
                        ) {
                            applySettings(editedSettings.copy(showExcludedUpdates = it))
                        }
                    }

                    val supportsSilentUpdates = SilentUpdatePolicy.supportsStandardSilentUpdates()
                    SettingsGroup(
                        title = stringResource(R.string.settings_silent_updates_title),
                        subtitle = stringResource(R.string.settings_silent_updates_hint)
                    ) {
                        CompactSettingSwitch(
                            label = stringResource(R.string.settings_silent_updates_switch),
                            checked = supportsSilentUpdates && editedSettings.silentUpdatesEnabled,
                            enabled = supportsSilentUpdates
                        ) {
                            applySettings(editedSettings.copy(silentUpdatesEnabled = it))
                        }
                        if (!supportsSilentUpdates) {
                            Text(
                                stringResource(R.string.settings_silent_updates_unavailable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val context = LocalContext.current
                        val refused = remember(context) {
                            SilentInstallRefusal(context).refusedOnThisFirmware()
                        }
                        if (supportsSilentUpdates && editedSettings.silentUpdatesEnabled && refused) {
                            Text(
                                stringResource(R.string.settings_silent_updates_refused),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    SettingsGroup(
                        title = stringResource(R.string.settings_delta_patching_title),
                        subtitle = stringResource(R.string.settings_delta_patching_hint)
                    ) {
                        CompactSettingSwitch(
                            stringResource(R.string.settings_delta_patching_switch),
                            editedSettings.deltaPatchingEnabled
                        ) { enabled ->
                            editedSettings = editedSettings.copy(deltaPatchingEnabled = enabled)
                            if (onSetDeltaPatchingEnabled != null) {
                                onSetDeltaPatchingEnabled(enabled)
                            } else {
                                onSave(editedSettings)
                            }
                        }
                    }

                    SettingsGroup(
                        title = stringResource(R.string.settings_background_title),
                        subtitle = stringResource(R.string.settings_background_hint)
                    ) {
                        val bgContext = LocalContext.current
                        val permissionRepository = remember(bgContext) { PermissionRepository(bgContext) }
                        var batteryOptimizationsIgnored by remember(permissionRepository) {
                            mutableStateOf(permissionRepository.snapshot().batteryOptimizationsIgnored)
                        }
                        val isManagedProfile = remember(bgContext) {
                            WorkProfileEnvironment.isManagedProfile(bgContext)
                        }
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner, permissionRepository) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_RESUME) {
                                    batteryOptimizationsIgnored =
                                        permissionRepository.snapshot().batteryOptimizationsIgnored
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }
                        if (!batteryOptimizationsIgnored) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HubNote(
                                    text = stringResource(
                                        if (isManagedProfile) {
                                            R.string.settings_background_work_profile_warning
                                        } else {
                                            R.string.settings_background_battery_warning
                                        }
                                    ),
                                    icon = Icons.Outlined.Info,
                                    tint = StatusTone.PAUSED.color() ?: MaterialTheme.colorScheme.primary
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val opened = runCatching {
                                            bgContext.startActivity(
                                                permissionRepository.batteryOptimizationSettingsIntent()
                                            )
                                        }.isSuccess
                                        if (!opened) {
                                            runCatching {
                                                bgContext.startActivity(
                                                    permissionRepository.applicationDetailsIntent()
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text(stringResource(R.string.settings_background_battery_action))
                                }
                            }
                            WyDivider()
                        }

                        SettingsChoiceRow(label = stringResource(R.string.settings_network)) {
                            HubChoiceChip(
                                selected = editedSettings.wifiOnly,
                                onClick = {
                                    applySettings(editedSettings.copy(wifiOnly = true, allowMobileData = false))
                                },
                                label = { Text("Wi\u2011Fi") }
                            )
                            HubChoiceChip(
                                selected = editedSettings.allowMobileData,
                                onClick = {
                                    applySettings(editedSettings.copy(wifiOnly = false, allowMobileData = true))
                                },
                                label = { Text(stringResource(R.string.settings_network_any)) }
                            )
                        }

                        SettingsChoiceRow(label = stringResource(R.string.settings_interval)) {
                            listOf(6L, 12L, 24L).forEach { hours ->
                                HubChoiceChip(
                                    selected = editedSettings.updateIntervalHours == hours,
                                    onClick = { applySettings(editedSettings.copy(updateIntervalHours = hours)) },
                                    label = { Text(stringResource(R.string.settings_interval_hours, hours)) }
                                )
                            }
                        }

                        SettingsChoiceRow(label = stringResource(R.string.settings_sections)) {
                            HubChoiceChip(
                                selected = editedSettings.sourceCategories,
                                onClick = { applySettings(editedSettings.copy(sourceCategories = true)) },
                                label = { Text("RuStore") }
                            )
                            HubChoiceChip(
                                selected = !editedSettings.sourceCategories,
                                onClick = { applySettings(editedSettings.copy(sourceCategories = false)) },
                                label = { Text("Wy Store") }
                            )
                        }

                        WyDivider()

                        CompactSettingSwitch(
                            stringResource(R.string.settings_charging_only),
                            editedSettings.requiresCharging
                        ) {
                            applySettings(editedSettings.copy(requiresCharging = it))
                        }

                        CompactSettingSwitch(
                            stringResource(R.string.settings_respect_battery_saver),
                            editedSettings.respectBatterySaver
                        ) {
                            applySettings(editedSettings.copy(respectBatterySaver = it))
                        }

                        WyDivider()

                        SettingsChoiceRow(label = stringResource(R.string.settings_queue_mode)) {
                            HubChoiceChip(
                                selected = editedSettings.queueMode == QueueMode.SMART_PROMPTS,
                                onClick = { applySettings(editedSettings.copy(queueMode = QueueMode.SMART_PROMPTS)) },
                                label = { Text(stringResource(R.string.settings_queue_mode_smart)) }
                            )
                            HubChoiceChip(
                                selected = editedSettings.queueMode == QueueMode.MANUAL_ONE_BY_ONE,
                                onClick = { applySettings(editedSettings.copy(queueMode = QueueMode.MANUAL_ONE_BY_ONE)) },
                                label = { Text(stringResource(R.string.settings_queue_mode_manual)) }
                            )
                        }
                    }

                    SettingsGroup(
                        title = stringResource(R.string.settings_google_play_checks_title),
                        modifier = Modifier
                            .onGloballyPositioned { googlePlayGroupTop = it.positionInParent().y.roundToInt() }
                            .focusRequester(googlePlayFocus)
                            .focusGroup(),
                        subtitle = stringResource(R.string.settings_google_play_checks_hint)
                    ) {
                        CompactSettingSwitch(
                            stringResource(R.string.settings_google_play_checks),
                            editedSettings.continueChecksAfterGooglePlayUpdate
                        ) {
                            applySettings(editedSettings.copy(continueChecksAfterGooglePlayUpdate = it))
                        }
                    }
                }

                SettingsSubScreen.SOURCES -> SourceSettingsScreen(
                    settings = editedSettings,
                    githubRepositoriesCount = githubCount,
                    onUpdateSettings = applySettings,
                    onBack = navigateBack,
                    libraryAppsCount = libraryAppsCount,
                    libraryUpdatedAtMillis = libraryUpdatedAtMillis,
                    libraryRefreshing = libraryRefreshing,
                    onRefreshLibraryCatalog = onRefreshLibraryCatalog,
                    githubRepositories = githubRepositories,
                    onAddGitHubRepository = onAddGitHubRepository,
                    onRemoveGitHubRepository = onRemoveGitHubRepository,
                    onOpenGitHub = onOpenGitHub,
                    onSetFDroidEnabled = onSetFDroidEnabled,
                    onSetFDroidIzzyEnabled = onSetFDroidIzzyEnabled,
                    onAddFDroidRepository = onAddFDroidRepository,
                    onRemoveFDroidRepository = onRemoveFDroidRepository,
                    onToggleFDroidRepository = onToggleFDroidRepository
                )

                SettingsSubScreen.NOTIFICATIONS -> NotificationSettingsScreen(
                    settings = editedSettings,
                    onUpdateSettings = applySettings,
                    onBack = navigateBack,
                    onSetUpdateNotificationSoundEnabled = onSetUpdateNotificationSoundEnabled
                )

                SettingsSubScreen.APPEARANCE -> AppearanceSettingsScreen(
                    settings = editedSettings,
                    onUpdateSettings = applySettings,
                    onBack = navigateBack
                )

                SettingsSubScreen.DEVICE_AND_DATA -> SettingsSubPage(
                    title = stringResource(R.string.settings_v2_cat_device_title),
                    onBack = navigateBack
                ) {
                    if (onRunOnboarding != null) {
                        SettingsGroup(
                            title = stringResource(R.string.settings_v2_run_onboarding_title),
                            subtitle = stringResource(R.string.settings_v2_run_onboarding_subtitle)
                        ) {
                            HubWideButton(
                                text = stringResource(R.string.settings_v2_run_onboarding_button),
                                onClick = onRunOnboarding,
                                primary = true
                            )
                        }
                    }

                    SettingsGroup(
                        title = stringResource(R.string.settings_storage_title),
                        subtitle = stringResource(
                            R.string.settings_storage_summary,
                            editedSettings.artifactRetentionDays,
                            editedSettings.artifactStorageLimitMb
                        )
                    ) {
                        SettingsChoiceRow(label = stringResource(R.string.settings_retention_days)) {
                            listOf(3, 7, 14, 30).forEach { days ->
                                HubChoiceChip(
                                    selected = editedSettings.artifactRetentionDays == days,
                                    onClick = { applySettings(editedSettings.copy(artifactRetentionDays = days)) },
                                    label = { Text(stringResource(R.string.settings_retention_days_value, days)) }
                                )
                            }
                        }
                        SettingsChoiceRow(label = stringResource(R.string.settings_storage_limit)) {
                            listOf(512, 1_024, 2_048, 4_096).forEach { megabytes ->
                                HubChoiceChip(
                                    selected = editedSettings.artifactStorageLimitMb == megabytes,
                                    onClick = { applySettings(editedSettings.copy(artifactStorageLimitMb = megabytes)) },
                                    label = { Text(stringResource(R.string.settings_storage_limit_value, megabytes)) }
                                )
                            }
                        }
                    }

                    BackupSettingsSection(
                        managedCount = managedCount,
                        githubCount = githubCount,
                        onExportUri = onExportUri,
                        onImportUri = onImportUri,
                        onExportJson = onExportJson,
                        onRestoreJson = onRestoreJson
                    )
                }

                SettingsSubScreen.PERMISSIONS -> PermissionCenterScreen(
                    onBack = navigateBack,
                    rootAvailable = rootAvailable,
                    onCheckRoot = onCheckRoot
                )

                SettingsSubScreen.ABOUT -> AboutSettingsScreen(
                    settings = editedSettings,
                    status = selfUpdate,
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE.toLong(),
                    onUpdateSettings = applySettings,
                    onCheck = onCheckSelfUpdate,
                    onInstall = onInstallSelfUpdate,
                    onBack = navigateBack,
                    queueItem = selfUpdateQueueItem,
                    pendingUpdate = selfUpdatePending,
                    onInstallDownloaded = onInstallDownloadedSelfUpdate,
                    onCancelDownload = onCancelSelfUpdateDownload
                )
            }
        }
        return
    }

    // 5-category Settings hub: crystal-clear grouping with zero clutter.
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubHeader(title = stringResource(R.string.settings_title), eyebrow = "Wy Store")
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ScreenPadding,
                    end = ScreenPadding,
                    top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                    bottom = 28.dp + LocalBottomBarInset.current
                ),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing)
        ) {
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    // 1. Install & updates
                    SettingsHubRow(
                        title = stringResource(R.string.settings_v2_cat_install_title),
                        icon = Icons.Outlined.Refresh,
                        tint = Color(0xFFF66C3F),
                        subtitle = stringResource(R.string.settings_v2_cat_install_subtitle),
                        badge = stringResource(installMethodLabelRes(editedSettings.preferredInstallMethod)),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.UPDATES
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.UPDATES))
                    )
                    SettingsHubDivider()
                    // 2. App sources
                    SettingsHubRow(
                        title = stringResource(R.string.settings_v2_cat_sources_title),
                        icon = Icons.Outlined.Build,
                        tint = Color(0xFFF2C94C),
                        subtitle = stringResource(R.string.settings_v2_cat_sources_subtitle),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.SOURCES
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.SOURCES))
                    )
                    SettingsHubDivider()
                    // 3. Notifications
                    SettingsHubRow(
                        title = stringResource(R.string.settings_v2_cat_notifications_title),
                        icon = Icons.Outlined.Notifications,
                        tint = Color(0xFFFF8A7A),
                        subtitle = stringResource(R.string.settings_v2_cat_notifications_subtitle),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.NOTIFICATIONS
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.NOTIFICATIONS))
                    )
                    SettingsHubDivider()
                    // 4. Appearance & language
                    SettingsHubRow(
                        title = stringResource(R.string.settings_v2_cat_appearance_title),
                        icon = Icons.Outlined.Face,
                        tint = Color(0xFFBB6BD9),
                        subtitle = stringResource(R.string.settings_v2_cat_appearance_subtitle),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.APPEARANCE
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.APPEARANCE))
                    )
                    SettingsHubDivider()
                    // 5. Device & data
                    SettingsHubRow(
                        title = stringResource(R.string.settings_v2_cat_device_title),
                        icon = Icons.Outlined.Settings,
                        tint = Color(0xFF6CC7F0),
                        subtitle = stringResource(R.string.settings_v2_cat_device_subtitle),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.DEVICE_AND_DATA
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.DEVICE_AND_DATA))
                    )
                }
            }

            // Quick shortcuts for Permissions and First-Install Wizard right below the 5 categories.
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SettingsHubRow(
                        title = stringResource(R.string.settings_hub_permissions_title),
                        icon = Icons.Outlined.Lock,
                        tint = Color(0xFF6FCF97),
                        subtitle = stringResource(R.string.settings_hub_permissions_subtitle),
                        onClick = {
                            returnTarget = null
                            subScreen = SettingsSubScreen.PERMISSIONS
                        },
                        modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.PERMISSIONS))
                    )
                    if (onRunOnboarding != null) {
                        SettingsHubDivider()
                        SettingsHubRow(
                            title = stringResource(R.string.settings_v2_run_onboarding_button),
                            icon = Icons.Outlined.PlayArrow,
                            tint = MaterialTheme.colorScheme.primary,
                            subtitle = stringResource(R.string.settings_v2_run_onboarding_subtitle),
                            onClick = onRunOnboarding
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FeedbackCommunitySection(
                    settings = editedSettings,
                    appVersion = BuildConfig.VERSION_NAME
                )

                // Diagnostics report lives directly beneath Feedback so a user reporting a bug
                // can generate and attach the report without hunting through another sub-screen.
                WyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(R.string.about_diagnostics_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DiagnosticsButton()
                    }
                }
            }

            val hubContext = LocalContext.current
            val hubColorScheme = MaterialTheme.colorScheme
            val hubIsDark = hubColorScheme.background.luminance() < 0.5f
            val hubAccentArgb = hubColorScheme.primary.toArgb()
            val hubLocales = LocalConfiguration.current.locales
            val hubSystemLang = if (!hubLocales.isEmpty) hubLocales[0]?.toLanguageTag().orEmpty() else ""
            val hubLanguageTag = AppLocaleController.inForce(editedSettings.language).tag.ifEmpty { hubSystemLang }

            WyCard(modifier = Modifier.fillMaxWidth()) {
                SettingsHubRow(
                    title = stringResource(R.string.settings_donate_title),
                    icon = Icons.Outlined.FavoriteBorder,
                    tint = Color(0xFFF28A4B),
                    subtitle = stringResource(R.string.settings_donate_subtitle),
                    onClick = {
                        val url = FeedbackLinks.buildDonateUrl(
                            isDark = hubIsDark,
                            accentColorArgb = hubAccentArgb,
                            languageTag = hubLanguageTag
                        )
                        runCatching { hubContext.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                    }
                )
            }

            WyCard(modifier = Modifier.fillMaxWidth()) {
                SettingsHubRow(
                    title = stringResource(R.string.settings_hub_about_title),
                    icon = Icons.Outlined.Info,
                    tint = Color(0xFFA9ABB1),
                    subtitle = "${BuildConfig.VERSION_NAME} · ${stringResource(R.string.settings_hub_about_subtitle)}",
                    onClick = {
                        returnTarget = null
                        subScreen = SettingsSubScreen.ABOUT
                    },
                    modifier = Modifier.focusRequester(hubFocus.getValue(SettingsSubScreen.ABOUT))
                )
            }

            SourceDisclaimer(sourceLine = stringResource(R.string.settings_v2_disclaimer_all_sources))

            HubTextAction(
                onClick = { showPrivacyDialog = true },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(stringResource(R.string.settings_privacy_link))
            }
        }
    }

    if (showPrivacyDialog) {
        HubAlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text(stringResource(R.string.settings_privacy_title)) },
            text = { Text(stringResource(R.string.settings_privacy_text)) },
            confirmButton = {
                DialogButton(onClick = { showPrivacyDialog = false }) {
                    Text(stringResource(R.string.common_got_it))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstallMethodGroup(
    selectedMethod: PreferredInstallMethod,
    shizukuStatus: ShizukuSnapshot,
    rootAvailable: Boolean?,
    onSelectMethod: (PreferredInstallMethod) -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onCheckRoot: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingMethodConfirm by remember { mutableStateOf<PreferredInstallMethod?>(null) }

    SettingsGroup(
        title = stringResource(R.string.settings_v2_install_method_title),
        subtitle = stringResource(R.string.settings_v2_install_method_subtitle),
        modifier = modifier
    ) {
        // Standard
        InstallMethodOptionCard(
            title = stringResource(R.string.settings_v2_method_standard),
            description = stringResource(R.string.settings_v2_method_standard_desc),
            selected = selectedMethod == PreferredInstallMethod.STANDARD,
            onClick = { onSelectMethod(PreferredInstallMethod.STANDARD) }
        )

        // Shizuku
        val shizukuBadgeText = stringResource(shizukuStatusLabelRes(shizukuStatus.status))
        val shizukuBadgeTint = when (shizukuStatus.status) {
            ShizukuStatus.READY -> StatusTone.READY.color()
            ShizukuStatus.PERMISSION_REQUIRED -> StatusTone.PAUSED.color()
            ShizukuStatus.STOPPED, ShizukuStatus.NOT_INSTALLED -> null
        }
        InstallMethodOptionCard(
            title = stringResource(R.string.settings_v2_method_shizuku),
            description = stringResource(R.string.settings_v2_method_shizuku_desc),
            selected = selectedMethod == PreferredInstallMethod.SHIZUKU,
            badgeText = shizukuBadgeText,
            badgeTint = shizukuBadgeTint,
            onClick = {
                val target = PreferredInstallMethod.SHIZUKU
                if (SettingsPolicy.requiresInstallMethodConfirmation(selectedMethod, target)) {
                    pendingMethodConfirm = target
                } else {
                    onSelectMethod(target)
                }
            }
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(onClick = onRefreshShizuku) {
                    Text(stringResource(R.string.settings_v2_shizuku_refresh))
                }
                if (SettingsPolicy.canRequestShizukuPermission(shizukuStatus)) {
                    Button(onClick = onRequestShizukuPermission) {
                        Text(stringResource(R.string.settings_v2_shizuku_grant))
                    }
                }
            }
        }

        // Root
        val rootBadgeText = stringResource(
            when (rootAvailable) {
                true -> R.string.permissions_root_available
                false -> R.string.permissions_root_denied
                null -> R.string.permissions_root_unchecked
            }
        )
        val rootBadgeTint = when (rootAvailable) {
            true -> StatusTone.READY.color()
            false -> MaterialTheme.colorScheme.error
            null -> null
        }
        InstallMethodOptionCard(
            title = stringResource(R.string.settings_v2_method_root),
            description = stringResource(R.string.settings_v2_method_root_desc),
            selected = selectedMethod == PreferredInstallMethod.ROOT,
            badgeText = rootBadgeText,
            badgeTint = rootBadgeTint,
            onClick = {
                val target = PreferredInstallMethod.ROOT
                if (SettingsPolicy.requiresInstallMethodConfirmation(selectedMethod, target)) {
                    pendingMethodConfirm = target
                } else {
                    onSelectMethod(target)
                }
            }
        ) {
            FilledTonalButton(onClick = onCheckRoot) {
                Text(stringResource(R.string.settings_v2_root_check))
            }
        }
    }

    pendingMethodConfirm?.let { method ->
        val (titleRes, bodyRes) = when (method) {
            PreferredInstallMethod.SHIZUKU ->
                R.string.settings_v2_method_confirm_shizuku_title to
                    R.string.settings_v2_method_confirm_shizuku_body
            PreferredInstallMethod.ROOT ->
                R.string.settings_v2_method_confirm_root_title to
                    R.string.settings_v2_method_confirm_root_body
            PreferredInstallMethod.STANDARD -> return@let
        }
        val dismissRes = if (selectedMethod == PreferredInstallMethod.STANDARD) {
            R.string.settings_v2_method_confirm_keep_standard
        } else {
            R.string.common_cancel
        }
        HubAlertDialog(
            onDismissRequest = { pendingMethodConfirm = null },
            title = { Text(stringResource(titleRes)) },
            text = { Text(stringResource(bodyRes)) },
            confirmButton = {
                DialogButton(
                    onClick = {
                        pendingMethodConfirm = null
                        onSelectMethod(method)
                    },
                    primary = true
                ) {
                    Text(stringResource(R.string.settings_v2_method_confirm_enable))
                }
            },
            dismissButton = {
                DialogButton(onClick = { pendingMethodConfirm = null }) {
                    Text(stringResource(dismissRes))
                }
            }
        )
    }
}

@Composable
private fun InstallMethodOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    badgeText: String? = null,
    badgeTint: Color? = null,
    onClick: () -> Unit,
    actions: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.10f) else colors.surfaceContainerHigh.copy(alpha = 0.6f),
        animationSpec = tween(durationMillis = 180),
        label = "installMethodBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(durationMillis = 180),
        label = "installMethodBorder"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wyPressableScale(interactionSource, pressedScale = 0.985f)
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) colors.primary else colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            badgeText?.let { HubTag(it, tint = badgeTint) }
        }
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        if (actions != null) {
            actions()
        }
    }
}

internal fun installMethodLabelRes(method: PreferredInstallMethod): Int = when (method) {
    PreferredInstallMethod.STANDARD -> R.string.settings_v2_method_standard
    PreferredInstallMethod.SHIZUKU -> R.string.settings_v2_method_shizuku
    PreferredInstallMethod.ROOT -> R.string.settings_v2_method_root
}

internal fun shizukuStatusLabelRes(status: ShizukuStatus): Int = when (status) {
    ShizukuStatus.READY -> R.string.settings_v2_shizuku_ready
    ShizukuStatus.PERMISSION_REQUIRED -> R.string.settings_v2_shizuku_permission_required
    ShizukuStatus.STOPPED -> R.string.settings_v2_shizuku_stopped
    ShizukuStatus.NOT_INSTALLED -> R.string.settings_v2_shizuku_not_installed
}

private const val FOCUS_ATTEMPTS = 5

/** One destination inside the settings menu card. */
@Composable
private fun SettingsHubRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    badge: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val resolvedTint = glyphTint(tint)
        icon?.let {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(resolvedTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(it, contentDescription = null, tint = resolvedTint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                badge?.let { HubTag(it, tint = MaterialTheme.colorScheme.primary) }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The hairline between two menu rows, inset past the text so the group reads as one block. */
@Composable
private fun SettingsHubDivider() {
    WyDivider(modifier = Modifier.padding(start = 66.dp, end = 16.dp))
}

/** A titled block of related settings, boxed so the screen is not one long undivided column. */
@Composable
private fun SettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title = title, subtitle = subtitle)
        WyCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        }
    }
}

/** A label with its choice chips, wrapping instead of pushing the last chip off the screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsChoiceRow(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            content()
        }
    }
}

/** A settings section of its own: the page header and its groups in one scrolling column. */
@Composable
private fun SettingsSubPage(
    title: String,
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubPageHeader(title = title, eyebrow = stringResource(R.string.settings_title), onBack = onBack)
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge()
                .verticalScroll(scrollState)
                .padding(
                    start = ScreenPadding,
                    end = ScreenPadding,
                    top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                    bottom = 28.dp + LocalBottomBarInset.current
                ),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
            content = content
        )
    }
}
