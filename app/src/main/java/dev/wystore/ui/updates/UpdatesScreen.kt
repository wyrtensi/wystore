package dev.wystore.ui.updates

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.UpdateCheckTask
import dev.wystore.data.CheckProblemReason
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.PendingUpdate
import dev.wystore.data.UpdateCheckSummary
import dev.wystore.localization.StatusTextResolver
import dev.wystore.rowFor
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.AwaitingConfirmationActions
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.HubGroupTitle
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.HubHeaderPill
import dev.wystore.ui.components.HubNote
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.LocalCompactLayout
import dev.wystore.ui.components.QueueRetryError
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.StatusTones
import dev.wystore.ui.components.TransferProgress
import dev.wystore.ui.components.TransferProgressText
import dev.wystore.ui.components.TransferVisualMode
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyIconButton
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.color
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.groupPosition
import dev.wystore.ui.components.isNarrowScreen
import dev.wystore.ui.components.queueStatusLabel
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.rowButtonPadding
import dev.wystore.ui.components.shortVersionName
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.library.InstalledAppIcon
import dev.wystore.updates.PreferredInstallMethod
import dev.wystore.updates.QueuePauseReason
import dev.wystore.updates.ReplaceOfferPolicy
import dev.wystore.updates.SourceFailurePolicy
import dev.wystore.updates.UnverifiedSourceConsent
import dev.wystore.updates.model.QueueErrorCode
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen(
    modifier: Modifier = Modifier,
    managed: List<ManagedApp>,
    installed: List<InstalledApp>,
    selfInstalledApp: InstalledApp? = null,
    pendingUpdates: List<PendingUpdate>,
    updateCheckTask: UpdateCheckTask?,
    lastUpdateCheck: UpdateCheckSummary?,
    queue: List<InstallQueueItem> = emptyList(),
    packageIcons: Map<String, String> = emptyMap(),
    @Suppress("UNUSED_PARAMETER")
    onOpen: (ManagedApp) -> Unit,
    onCheckUpdates: () -> Unit = {},
    /**
     * Whether a check will also hand what it finds to the installer, so the button can say so.
     *
     * It is the same switch that governs it - "install as soon as it is downloaded" - rather than
     * a second one beside it: two settings for one behaviour would eventually disagree. The button
     * only reports what is already true.
     */
    installsWhatItFinds: Boolean = false,
    onUpdateAll: () -> Unit = {},
    onInstallPending: (String) -> Unit,
    onDiscardPending: (String) -> Unit,
    onQueueRetry: (String) -> Unit = {},
    onQueueCancel: (String) -> Unit = {},
    onQueueSkip: (String) -> Unit = {},
    onQueueDownload: (String) -> Unit = {},
    onQueueDiscard: (String) -> Unit = {},
    /** Asks to remove the installed copy so this row can be installed in its place. */
    onQueueReplace: (InstallQueueItem) -> Unit = {},
    /** Opens the "the source, not you" dialog for a failure nothing on this phone can fix. */
    onSourceFailureHelp: () -> Unit = {},
    onConfirmUnverifiedSource: (String) -> Unit = {},
    /** Opens an app's page by package name, for a check problem that has to be answered there. */
    onOpenPackage: (String) -> Unit = {},
    /** Stops a running transfer and keeps the bytes it has. */
    onQueuePause: (String) -> Unit = {},
    /** Carries a paused transfer on from the bytes on disk. */
    onQueueResume: (String) -> Unit = {},
    onStartQueue: () -> Unit = {},
    /** Brings back Android's dialog for an install waiting on it off screen. */
    onShowInstallDialog: (String) -> Unit = {},
    onCancelAwaitingInstall: (String) -> Unit = {},
    /**
     * Opens the page of a queued or downloaded app: package, name and the repository a GitHub row
     * names, since such a row's package is a placeholder until its file is verified.
     */
    onOpenAppPage: (String, String, GitHubRepository?) -> Unit = { _, _, _ -> },
    /** Shows the source's notes for the version waiting here; same arguments as [onOpenAppPage]. */
    onWhatsNew: (String, String, GitHubRepository?) -> Unit = { _, _, _ -> },
    /** Active install method so the intro note explains how updates will actually be installed. */
    preferredInstallMethod: PreferredInstallMethod = PreferredInstallMethod.STANDARD,
    /** Live Shizuku readiness, used when [preferredInstallMethod] is [PreferredInstallMethod.SHIZUKU]. */
    shizukuReady: Boolean = false,
    /** Live Root availability, used when [preferredInstallMethod] is [PreferredInstallMethod.ROOT]. */
    rootAvailable: Boolean? = null,
    /** Optional navigation shortcut to the Apps tab from the empty or all-caught-up states. */
    onOpenLibrary: (() -> Unit)? = null
) {
    // Only active transfers, waiting rows, paused rows, and non-superseded actionable errors
    // belong on Updates. Canceled rows and older cross-source failures are filtered out.
    val actionableQueue = remember(queue, pendingUpdates) {
        UpdatesQueuePolicy.actionableQueue(queue, pendingUpdates)
    }

    val readyUpdates = remember(pendingUpdates, queue) {
        pendingUpdates.filterNot { queue.rowFor(it.packageName)?.awaitingConfirmation == true }
    }

    val checkingTask = updateCheckTask?.takeIf { it.active }
    val effectiveProblems = remember(lastUpdateCheck) {
        UpdatesHeroPolicy.effectiveProblemCount(lastUpdateCheck)
    }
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
    var recentExpanded by rememberSaveable { mutableStateOf(false) }
    val recentUpdates = remember(managed, installed, selfInstalledApp, queue, ownPackageName, nowMillis) {
        val completedMeta = queue
            .filter { it.status == InstallQueueStatus.COMPLETE }
            .associate { it.packageName to (it.source to it.githubRepository) }
        RecentUpdatesPolicy.select(
            managed = managed,
            installed = installed,
            completedMeta = completedMeta,
            selfInstalledApp = selfInstalledApp,
            nowMillis = nowMillis,
            ownPackageName = ownPackageName
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        HubHeader(
            title = stringResource(R.string.updates_title),
            eyebrow = "Wy Store",
            trailing = {
                HubHeaderPill(
                    text = stringResource(
                        when {
                            updateCheckTask?.running == true -> R.string.library_checking
                            installsWhatItFinds -> R.string.updates_check_and_install
                            else -> R.string.updates_check_now
                        }
                    ),
                    onClick = onCheckUpdates,
                    enabled = updateCheckTask?.running != true
                )
            }
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .fadingTopEdge(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                bottom = 24.dp + LocalBottomBarInset.current
            )
        ) {
            val heroHeadline = UpdatesHeroPolicy.headline(
                tracked = managed.size,
                ready = readyUpdates.size,
                waiting = actionableQueue.size,
                problems = effectiveProblems,
                checking = checkingTask != null
            )
            if (heroHeadline != null) {
                item(key = "updates_hero") {
                    UpdatesHero(
                        headline = heroHeadline,
                        summary = lastUpdateCheck,
                        effectiveProblems = effectiveProblems,
                        checking = checkingTask,
                        ready = readyUpdates.size,
                        waiting = actionableQueue.size,
                        onOpenApp = onOpenPackage,
                        onInstallAll = onUpdateAll,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
            }

            item(key = "updates_intro_note") {
                val introMode = UpdatesHeroPolicy.introMode(
                    preferredInstallMethod = preferredInstallMethod,
                    shizukuReady = shizukuReady,
                    rootAvailable = rootAvailable == true
                )
                HubNote(
                    text = stringResource(introNoteStringRes(introMode)),
                    icon = Icons.Outlined.Info,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            if (actionableQueue.isNotEmpty()) {
                item(key = "queue_header") {
                    val canStart = actionableQueue.any { it.status == InstallQueueStatus.QUEUED }
                    HubGroupTitle(
                        title = stringResource(R.string.updates_queue_title, actionableQueue.size),
                        meta = if (canStart) stringResource(R.string.updates_queue_start) else null,
                        onMetaClick = if (canStart) onStartQueue else null,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                items(actionableQueue, key = { "queue:${it.id}" }) { item ->
                    Box(
                        Modifier
                            .animateItem()
                            .padding(bottom = 10.dp)
                    ) {
                        QueueItemCard(
                            item = item,
                            iconUrl = packageIcons[item.packageName],
                            onRetry = { onQueueRetry(item.id) },
                            onCancel = { onQueueCancel(item.id) },
                            onSkip = { onQueueSkip(item.id) },
                            onDownload = { onQueueDownload(item.id) },
                            onDiscard = { onQueueDiscard(item.id) },
                            onReplace = { onQueueReplace(item) },
                            onSourceFailureHelp = onSourceFailureHelp,
                            onConfirmUnverifiedSource = { onConfirmUnverifiedSource(item.packageName) },
                            canReplace = ReplaceOfferPolicy.offersReplace(
                                errorCode = item.errorCode,
                                detail = item.detail,
                                appInstalled = installed.any { it.packageName == item.packageName }
                            ),
                            onPause = { onQueuePause(item.id) },
                            onResume = { onQueueResume(item.id) },
                            onShowInstallDialog = { onShowInstallDialog(item.id) },
                            onCancelAwaitingInstall = { onCancelAwaitingInstall(item.id) },
                            onOpen = { onOpenAppPage(item.packageName, item.label, item.githubRepository) },
                            onWhatsNew = { onWhatsNew(item.packageName, item.label, item.githubRepository) }
                        )
                    }
                }
                item(key = "queue_spacer") { Spacer(Modifier.height(10.dp)) }
            }

            if (readyUpdates.isNotEmpty()) {
                item(key = "ready_header") {
                    HubGroupTitle(
                        title = stringResource(R.string.updates_ready_title, readyUpdates.size),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                itemsIndexed(readyUpdates, key = { _, it -> "pending:${it.listKey}" }) { index, pending ->
                    Box(Modifier.animateItem()) {
                        PendingUpdateRow(
                            update = pending,
                            position = groupPosition(index, readyUpdates.size),
                            installing = queue.rowFor(pending.packageName)?.status == InstallQueueStatus.INSTALLING,
                            iconUrl = packageIcons[pending.packageName],
                            onInstallPending = onInstallPending,
                            onDiscardPending = onDiscardPending,
                            onOpen = { onOpenAppPage(pending.packageName, pending.label, pending.githubRepository) },
                            onWhatsNew = { onWhatsNew(pending.packageName, pending.label, pending.githubRepository) }
                        )
                    }
                }
                item(key = "ready_spacer") { Spacer(Modifier.height(18.dp)) }
            }

            if (UpdatesHeroPolicy.showsAllCaughtUp(managed.size, readyUpdates.size, actionableQueue.size, checkingTask != null)) {
                item(key = "all_caught_up") {
                    AllCaughtUpCard(
                        trackedCount = managed.size,
                        onOpenLibrary = onOpenLibrary
                    )
                }
            } else if (UpdatesHeroPolicy.showsEmptyState(managed.size, readyUpdates.size, actionableQueue.size)) {
                item(key = "updates_empty") {
                    HubPanel(tint = MaterialTheme.colorScheme.primary) {
                        EmptyState(
                            icon = Icons.Outlined.CheckCircle,
                            title = stringResource(R.string.updates_managed_empty_title),
                            message = stringResource(R.string.updates_managed_empty),
                            actionLabel = onOpenLibrary?.let { stringResource(R.string.updates_v2_open_apps) },
                            onActionClick = onOpenLibrary
                        )
                    }
                }
            }

            if (recentUpdates.isNotEmpty()) {
                item(key = "recent_24h_spacer") { Spacer(Modifier.height(14.dp)) }
                item(key = "recent_24h_header") {
                    RecentUpdatesHeaderRow(
                        count = recentUpdates.size,
                        expanded = recentExpanded,
                        onToggle = { recentExpanded = !recentExpanded }
                    )
                }
                if (recentExpanded) {
                    itemsIndexed(recentUpdates, key = { _, it -> "recent24h:${it.packageName}" }) { index, entry ->
                        Box(Modifier.animateItem()) {
                            RecentUpdateRow(
                                entry = entry,
                                position = if (index == recentUpdates.lastIndex) GroupPosition.LAST else GroupPosition.MIDDLE,
                                nowMillis = nowMillis,
                                onOpen = if (entry.packageName == ownPackageName) {
                                    null
                                } else {
                                    { onOpenAppPage(entry.packageName, entry.label, entry.githubRepository) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentUpdatesHeaderRow(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val compact = LocalCompactLayout.current
    val chevronRotation = rememberChevronRotation(expanded)
    HubGroupRow(
        position = if (expanded) GroupPosition.FIRST else GroupPosition.SINGLE,
        onClick = onToggle
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 12.dp else 14.dp,
                    vertical = if (compact) 10.dp else 12.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.updates_recent_24h_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            HubTag(
                text = count.toString(),
                tint = StatusTone.READY.color()
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (expanded) R.string.library_collapse else R.string.library_expand
                ),
                modifier = Modifier.rotate(chevronRotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentUpdateRow(
    entry: RecentUpdateEntry,
    position: GroupPosition,
    nowMillis: Long,
    onOpen: (() -> Unit)?
) {
    val compact = LocalCompactLayout.current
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
    HubGroupRow(position = position, onClick = onOpen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 12.dp,
                    vertical = if (compact) 8.dp else 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstalledAppIcon(
                app = entry.installedApp,
                size = 40.dp
            )
            Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
        }
    }
}

private fun introNoteStringRes(mode: UpdatesHeroPolicy.IntroMode): Int = when (mode) {
    UpdatesHeroPolicy.IntroMode.STANDARD -> R.string.updates_v2_intro_standard
    UpdatesHeroPolicy.IntroMode.SHIZUKU_READY -> R.string.updates_v2_intro_shizuku_ready
    UpdatesHeroPolicy.IntroMode.SHIZUKU_FALLBACK -> R.string.updates_v2_intro_shizuku_fallback
    UpdatesHeroPolicy.IntroMode.ROOT_READY -> R.string.updates_v2_intro_root_ready
    UpdatesHeroPolicy.IntroMode.ROOT_FALLBACK -> R.string.updates_v2_intro_root_fallback
}

private fun pauseHintStringRes(reason: QueuePauseReason): Int = when (reason) {
    QueuePauseReason.USER -> R.string.updates_v2_pause_hint_user
    QueuePauseReason.WAITING_WIFI -> R.string.updates_v2_pause_hint_wifi
    QueuePauseReason.WAITING_NETWORK -> R.string.updates_v2_pause_hint_network
    QueuePauseReason.METERED_NETWORK -> R.string.updates_v2_pause_hint_metered
}

@Composable
private fun AllCaughtUpCard(
    trackedCount: Int,
    onOpenLibrary: (() -> Unit)?
) {
    val readyTint = StatusTone.READY.color() ?: MaterialTheme.colorScheme.primary
    HubPanel(tint = readyTint) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(readyTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = readyTint
                )
            }
            Text(
                stringResource(R.string.updates_v2_all_caught_up_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.updates_v2_all_caught_up_body, trackedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            onOpenLibrary?.let { openApps ->
                Spacer(Modifier.height(2.dp))
                HubWideButton(
                    text = stringResource(R.string.updates_v2_open_apps),
                    onClick = openApps
                )
            }
        }
    }
}

/**
 * How things stand, in one sentence and one animated ring - the panel every Wy Hub screen opens with.
 */
@Composable
private fun UpdatesHero(
    headline: UpdatesHeroPolicy.Headline,
    summary: UpdateCheckSummary?,
    effectiveProblems: Int,
    checking: UpdateCheckTask?,
    ready: Int,
    waiting: Int,
    onOpenApp: (String) -> Unit,
    onInstallAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedReady by animateIntAsState(
        targetValue = ready,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "heroReadyCount"
    )
    val animatedWaiting by animateIntAsState(
        targetValue = waiting,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "heroWaitingCount"
    )
    val heroTint = when (headline) {
        UpdatesHeroPolicy.Headline.READY -> StatusTone.READY.color() ?: MaterialTheme.colorScheme.primary
        UpdatesHeroPolicy.Headline.PROBLEMS -> MaterialTheme.colorScheme.error
        UpdatesHeroPolicy.Headline.UP_TO_DATE -> StatusTone.READY.color() ?: MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary
    }

    HubPanel(modifier = modifier, tint = heroTint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AnimatedContent(
                    targetState = headline,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "heroHeadline"
                ) { targetHeadline ->
                    Text(
                        when (targetHeadline) {
                            UpdatesHeroPolicy.Headline.READY -> stringResource(R.string.updates_hero_ready, animatedReady)
                            UpdatesHeroPolicy.Headline.WAITING -> stringResource(R.string.updates_hero_waiting, animatedWaiting)
                            UpdatesHeroPolicy.Headline.PROBLEMS ->
                                stringResource(R.string.updates_hero_problems, effectiveProblems)
                            UpdatesHeroPolicy.Headline.CHECKING ->
                                stringResource(UpdateCheckText.titleRes(checking?.status.orEmpty()))
                            UpdatesHeroPolicy.Headline.UP_TO_DATE -> stringResource(R.string.home_all_up_to_date)
                        },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                    )
                }
                if (checking != null) {
                    val line = if (UpdateCheckText.showsCount(checking)) {
                        stringResource(R.string.library_check_progress, checking.checked, checking.total, checking.updates)
                    } else {
                        checking.detail
                    }
                    line?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                } else summary?.let {
                    Text(
                        stringResource(
                            if (it.manual) R.string.updates_hero_checked_manual else R.string.updates_hero_checked,
                            it.checked,
                            it.total,
                            formatCheckTime(it.finishedAt)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (checking != null) {
                Spacer(Modifier.width(14.dp))
                AnimatedUpdatesRing(done = checking.checked, total = checking.total, color = MaterialTheme.colorScheme.primary)
            } else summary?.takeIf { it.total > 0 && ready == 0 && waiting == 0 }?.let {
                Spacer(Modifier.width(14.dp))
                AnimatedUpdatesRing(done = it.checked, total = it.total, color = heroTint)
            }
        }
        summary?.let { ProblemLines(it, onOpenApp) }
        if (ready > 0) {
            Spacer(Modifier.height(4.dp))
            HubWideButton(
                text = stringResource(R.string.updates_install_all),
                onClick = onInstallAll,
                primary = true
            )
        }
    }
}

/** Smoothly animated ring for update check progress and completion counts. */
@Composable
private fun AnimatedUpdatesRing(
    done: Int,
    total: Int,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    val targetFraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "updatesRingProgress"
    )
    val animatedDone by animateIntAsState(
        targetValue = done,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "updatesRingDone"
    )
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        val stroke = if (size < 48.dp) 4.dp else 5.dp
        if (total > 0) {
            CircularProgressIndicator(
                progress = { animatedFraction },
                modifier = Modifier.matchParentSize(),
                strokeWidth = stroke,
                strokeCap = StrokeCap.Round,
                gapSize = 4.dp,
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Text(
                "$animatedDone/$total",
                style = (if (size < 48.dp) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium)
                    .copy(fontWeight = FontWeight.SemiBold)
            )
        } else {
            WySpinner(
                size = size,
                strokeWidth = stroke,
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

/**
 * Which apps the check could not handle, and why. Stale catalogue signature problems are filtered
 * so only actionable issues appear here.
 */
@Composable
private fun ProblemLines(summary: UpdateCheckSummary, onOpenApp: (String) -> Unit) {
    val visibleProblems = summary.problemApps.filterNot { it.reason == CheckProblemReason.SIGNATURE_CHANGED }
    visibleProblems.take(PROBLEMS_SHOWN).forEach { problem ->
        Text(
            stringResource(
                when (problem.reason) {
                    CheckProblemReason.SIGNATURE_CHANGED -> R.string.check_problem_signature
                    CheckProblemReason.NOT_IN_SOURCE -> R.string.check_problem_not_in_source
                    CheckProblemReason.UNREACHABLE -> R.string.check_problem_unreachable
                },
                problem.label
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    if (visibleProblems.size > PROBLEMS_SHOWN) {
        Text(
            stringResource(R.string.check_problem_more, visibleProblems.size - PROBLEMS_SHOWN),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * A downloaded update as one row of the "ready to install" group.
 *
 * Metadata badges (version + source) stay strictly separated from utility icon buttons so long
 * version names never push the info or dismiss button onto a lonely second line on compact phones.
 */
@Composable
private fun PendingUpdateRow(
    update: PendingUpdate,
    position: GroupPosition,
    installing: Boolean,
    iconUrl: String?,
    onInstallPending: (String) -> Unit,
    onDiscardPending: (String) -> Unit,
    onOpen: () -> Unit,
    onWhatsNew: () -> Unit
) {
    val narrow = isNarrowScreen()
    val compact = LocalCompactLayout.current
    val layoutMode = PendingUpdateLayoutPolicy.layoutMode(narrow, compact)
    val installInteraction = remember { MutableInteractionSource() }
    val utilityBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)

    val notesButton: @Composable () -> Unit = {
        WyIconButton(
            onClick = onWhatsNew,
            size = 38.dp,
            containerColor = if (layoutMode == PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND) utilityBg else Color.Transparent
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = stringResource(R.string.details_changelog),
                modifier = Modifier.size(19.dp)
            )
        }
    }
    val discardButton: @Composable () -> Unit = {
        WyIconButton(
            onClick = { onDiscardPending(update.packageName) },
            size = 38.dp,
            containerColor = if (layoutMode == PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND) utilityBg else Color.Transparent
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.updates_discard_pending),
                modifier = Modifier.size(19.dp)
            )
        }
    }
    val installButton: @Composable () -> Unit = {
        FilledTonalButton(
            onClick = { onInstallPending(update.packageName) },
            enabled = !installing,
            interactionSource = installInteraction,
            modifier = Modifier.wyPressableScale(installInteraction, pressedScale = 0.96f, enabled = !installing),
            contentPadding = rowButtonPadding()
        ) {
            Text(
                stringResource(if (installing) R.string.common_installing else R.string.common_install),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    val metadataLine: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HubTag(
                text = shortVersionName(update.versionName) ?: update.versionName,
                modifier = Modifier.weight(1f, fill = false),
                tint = StatusTone.READY.color()
            )
            SourceLabel(update.source)
        }
    }

    HubGroupRow(position = position, onClick = onOpen) {
        if (layoutMode == PendingUpdateLayoutPolicy.LayoutMode.TWO_BAND) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (compact) 10.dp else 12.dp,
                        vertical = if (compact) 8.dp else 10.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(
                        model = iconUrl,
                        contentDescription = null,
                        size = 44.dp,
                        fallbackPackageName = update.packageName
                    )
                    Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            update.label.ifBlank { update.packageName },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        metadataLine()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    notesButton()
                    discardButton()
                    Spacer(Modifier.weight(1f))
                    installButton()
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    model = iconUrl,
                    contentDescription = null,
                    size = 44.dp,
                    fallbackPackageName = update.packageName
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        update.label.ifBlank { update.packageName },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    metadataLine()
                }
                Spacer(Modifier.width(6.dp))
                notesButton()
                Spacer(Modifier.width(4.dp))
                installButton()
                Spacer(Modifier.width(2.dp))
                discardButton()
            }
        }
    }
}

fun formatCheckTime(time: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

/**
 * One durable queue row with explicit pause-reason labels and the actions its state allows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueItemCard(
    item: InstallQueueItem,
    iconUrl: String? = null,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onSkip: () -> Unit,
    onDownload: () -> Unit = {},
    onDiscard: () -> Unit = {},
    onReplace: () -> Unit = {},
    onSourceFailureHelp: () -> Unit = {},
    onConfirmUnverifiedSource: () -> Unit = {},
    /** Whether removing the installed app would get this row past its failure - see ReplaceOfferPolicy. */
    canReplace: Boolean = false,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onShowInstallDialog: () -> Unit = {},
    onCancelAwaitingInstall: () -> Unit = {},
    onOpen: () -> Unit = {},
    onWhatsNew: (() -> Unit)? = null
) {
    val ownershipUnconfirmed = item.errorCode == QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED
    val stopped = item.status == InstallQueueStatus.FAILED || item.status == InstallQueueStatus.CANCELED || ownershipUnconfirmed
    val failed = item.status == InstallQueueStatus.FAILED || ownershipUnconfirmed
    val unconfirmed = failed && UnverifiedSourceConsent.isAnswerable(item.errorCode, item.detail)
    val needsReplace = failed && canReplace
    val sourceProblem = failed && SourceFailurePolicy.looksLikeSourceProblem(item.errorCode)
    val pauseReason = if (item.status == InstallQueueStatus.PAUSED) {
        item.pauseReason ?: QueuePauseReason.USER
    } else null

    val statusText = if (pauseReason != null) {
        stringResource(StatusTextResolver.pausedStringRes(pauseReason))
    } else {
        queueStatusLabel(item)
    }

    WyCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    model = iconUrl,
                    contentDescription = null,
                    size = 40.dp,
                    fallbackPackageName = item.packageName
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.label.ifBlank { item.packageName },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        shortVersionName(item.versionName)?.let { HubTag(it) }
                        SourceLabel(item.source)
                        if (!failed) {
                            HubTag(
                                statusText,
                                tint = StatusTones.of(item.status, item.awaitingConfirmation).color()
                            )
                        }
                    }
                }
                if (onWhatsNew != null && !failed) {
                    WyIconButton(onClick = onWhatsNew) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.details_changelog),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                if (stopped) {
                    WyIconButton(onClick = onDiscard) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.queue_discard),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            if (pauseReason != null) {
                Text(
                    stringResource(pauseHintStringRes(pauseReason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (failed) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    queueStatusLabel(item),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                if (unconfirmed) {
                    WyIconButton(onClick = onConfirmUnverifiedSource) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.unverified_source_why_open),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            QueueRetryError(item)
            val progress = item.progress?.takeIf { it.totalBytes > 0 }
            val showTransferBar = item.status == InstallQueueStatus.DOWNLOADING ||
                item.status == InstallQueueStatus.VERIFYING ||
                (item.status == InstallQueueStatus.PAUSED && progress != null)
            if (showTransferBar) {
                TransferProgress(
                    progress = if (item.status == InstallQueueStatus.VERIFYING) null else progress?.fraction,
                    transferInfo = null,
                    paused = item.status == InstallQueueStatus.PAUSED,
                    pauseReason = pauseReason,
                    visualMode = when (item.status) {
                        InstallQueueStatus.VERIFYING -> TransferVisualMode.VERIFYING
                        InstallQueueStatus.PAUSED -> if (pauseReason != null && pauseReason != QueuePauseReason.USER) {
                            TransferVisualMode.PAUSED_NETWORK
                        } else {
                            TransferVisualMode.PAUSED_USER
                        }
                        else -> TransferVisualMode.ACTIVE_DOWNLOAD
                    }
                )
                if (item.status == InstallQueueStatus.DOWNLOADING && progress != null) {
                    TransferProgressText(
                        progress,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (sourceProblem) {
                HubTextAction(
                    onClick = onSourceFailureHelp,
                    modifier = Modifier.align(Alignment.End)
                ) { Text(stringResource(R.string.source_failure_help)) }
            }
            if (item.awaitingConfirmation) {
                AwaitingConfirmationActions(
                    item = item,
                    onShowInstallDialog = onShowInstallDialog,
                    onCancelInstall = onCancelAwaitingInstall
                )
            } else FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    ownershipUnconfirmed -> Unit
                    unconfirmed -> {
                        FilledTonalButton(onClick = onRetry) {
                            Text(stringResource(R.string.common_retry), textAlign = TextAlign.Center)
                        }
                        Button(onClick = onConfirmUnverifiedSource) {
                            Text(stringResource(R.string.unverified_source_confirm), textAlign = TextAlign.Center)
                        }
                    }
                    needsReplace -> {
                        FilledTonalButton(onClick = onRetry) {
                            Text(stringResource(R.string.common_retry), textAlign = TextAlign.Center)
                        }
                        Button(onClick = onReplace) {
                            Text(stringResource(R.string.queue_replace), textAlign = TextAlign.Center)
                        }
                    }
                    stopped -> Button(onClick = onRetry) {
                        Text(stringResource(R.string.common_retry), textAlign = TextAlign.Center)
                    }
                    item.status == InstallQueueStatus.QUEUED -> {
                        FilledTonalButton(onClick = onSkip) {
                            Text(stringResource(R.string.common_skip), textAlign = TextAlign.Center)
                        }
                        Button(onClick = onDownload) {
                            Text(stringResource(R.string.queue_download_now), textAlign = TextAlign.Center)
                        }
                    }
                    item.status == InstallQueueStatus.DOWNLOADING -> {
                        FilledTonalButton(onClick = onCancel) {
                            Text(stringResource(R.string.common_cancel), textAlign = TextAlign.Center)
                        }
                        FilledTonalButton(onClick = onPause) {
                            Text(stringResource(R.string.common_pause), textAlign = TextAlign.Center)
                        }
                    }
                    item.status == InstallQueueStatus.PAUSED -> {
                        FilledTonalButton(onClick = onCancel) {
                            Text(stringResource(R.string.common_cancel), textAlign = TextAlign.Center)
                        }
                        Button(onClick = onResume) {
                            Text(stringResource(R.string.common_resume), textAlign = TextAlign.Center)
                        }
                    }
                    else -> {
                        FilledTonalButton(onClick = onSkip) {
                            Text(stringResource(R.string.common_skip), textAlign = TextAlign.Center)
                        }
                        FilledTonalButton(onClick = onCancel) {
                            Text(stringResource(R.string.common_cancel), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Enough to name the trouble without turning the card into a list. */
private const val PROBLEMS_SHOWN = 4
