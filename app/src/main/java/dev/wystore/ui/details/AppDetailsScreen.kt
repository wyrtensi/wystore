package dev.wystore.ui.details

import dev.wystore.ui.components.color
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.CategoryPill
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubRoundIconButton
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.isNarrowScreen
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import androidx.core.net.toUri
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.isInFlight
import dev.wystore.R
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.data.AndroidSdkCompatibility
import dev.wystore.data.AppChangelog
import dev.wystore.data.InstalledApp
import dev.wystore.data.PendingUpdate
import dev.wystore.data.ReviewSummary
import dev.wystore.data.StoreReview
import dev.wystore.data.StoreApp
import dev.wystore.data.ManagedSource
import dev.wystore.localization.StatusTextResolver
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.UninstallIconButton
import dev.wystore.updates.QueuePauseReason
import dev.wystore.updates.ReplaceOfferPolicy
import dev.wystore.updates.SessionInstallSupport
import dev.wystore.updates.UnverifiedSourceStore
import dev.wystore.ui.components.installerLabel
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.DetailFacts
import dev.wystore.ui.components.OperationProgress
import dev.wystore.ui.components.RatingPill
import dev.wystore.ui.components.ReviewCard
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.TransferProgress
import dev.wystore.ui.components.activeLocale
import dev.wystore.ui.components.formatDownloads
import dev.wystore.ui.components.formatStoreDate
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.shareLink
import dev.wystore.ui.components.SourceDisclaimer
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.WyIndeterminateBar
import dev.wystore.ui.components.WyShimmerBox
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.components.sourceLabel
import dev.wystore.ui.components.sourceDisplayName

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailsScreen(
    app: StoreApp,
    installed: InstalledApp?,
    pendingUpdate: PendingUpdate?,
    rootAvailable: Boolean?,
    busy: Boolean,
    queueItem: InstallQueueItem?,
    reviewsLoading: Boolean,
    canLoadMoreReviews: Boolean,
    onLoadMoreReviews: () -> Unit,
    onBack: () -> Unit,
    onLaunch: (String) -> Unit,
    onInstallPending: (String) -> Unit,
    onInstall: () -> Unit,
    onConfirmUnverifiedSource: (String) -> Unit = {},
    /** Asks to remove the installed copy and install this one, when nothing can install in place. */
    onReplace: () -> Unit,
    /** For an install waiting on Android's dialog off screen, by queue row. */
    onShowInstallDialog: (String) -> Unit = {},
    onCancelInstall: (String) -> Unit = {},
    /** Cancels a queued, downloading, verifying, or paused transfer, by queue row. */
    onCancelDownload: (String) -> Unit = {},
    /** Carries a paused download on, by queue row. */
    onResume: (String) -> Unit = {},
    /** Pauses an active download without losing bytes already fetched. */
    onPause: (String) -> Unit = {},
    managedApp: dev.wystore.data.ManagedApp? = null,
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {},
    sourceSelector: (@Composable () -> Unit)? = null,
    onVerifySource: () -> Unit = {},
    versionHistory: List<AppChangelog> = emptyList(),
    versionHistoryLoading: Boolean = false,
    onLoadVersionHistory: (StoreApp) -> Unit = {}
) {
    var screenshotPreview by remember { mutableStateOf<String?>(null) }
    var shownReviews by remember(app.packageName) { mutableIntStateOf(REVIEW_PAGE) }
    // Which star the list is cut to, or null for all of them.
    var reviewStars by remember(app.packageName) { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val queueActive = queueItem?.status?.isInFlight == true
    // A paused download is not running, so the page offered "Install" over it as though nothing had
    // been fetched; the answer to a paused download is to carry it on.
    val paused = queueItem?.takeIf { it.status == InstallQueueStatus.PAUSED && pendingUpdate == null }
    // Most of what the catalogue carries needs a newer Android than this app's own minimum, and
    // the page used to offer "Install" all the same: the download ran to the end and the source
    // refused it. The requirement is on the page, so the answer belongs there too.
    val requiredSdk = AndroidSdkCompatibility.requiredSdk(app)
    val deviceTooOld = AndroidSdkCompatibility.tooOld(requiredSdk, Build.VERSION.SDK_INT)
    val canUpdate = (installed == null || app.versionCode > installed.versionCode) &&
        !queueActive && !deviceTooOld && app.installationAvailable
    val installLabel = stringResource(
        when {
            pendingUpdate != null -> if (installed == null) R.string.details_install_downloaded else R.string.common_update
            paused != null -> R.string.common_resume
            queueActive -> R.string.queue_status_queued
            installed == null && !app.installationAvailable -> R.string.library_install_unavailable
            installed == null -> R.string.common_install
            canUpdate -> R.string.common_update
            else -> R.string.queue_status_complete
        }
    )
    val runInstall = {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        when {
            pendingUpdate != null -> onInstallPending(pendingUpdate.packageName)
            paused != null -> onResume(paused.id)
            else -> onInstall()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
        HubPageHeader(
            title = stringResource(R.string.details_title),
            eyebrow = sourceDisplayName(app.source.name),
            onBack = onBack,
            actions = {
                val shareSubject = stringResource(R.string.details_share_subject, app.name)
                val chooserTitle = stringResource(R.string.details_share_chooser)
                HubRoundIconButton(
                    icon = Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.details_share),
                    onClick = {
                        shareLink(
                            context = context,
                            subject = shareSubject,
                            url = dev.wystore.data.AppSourceLinks.shareUrl(app),
                            chooserTitle = chooserTitle
                        )
                    }
                )
            }
        )
    }) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()).fadingTopEdge(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                bottom = 28.dp + LocalBottomBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            sourceSelector?.let { selector ->
                item(key = "details_source_selector") { selector() }
            }
            if (busy) {
                item(key = "details_source_switching") {
                    HubPanel(tint = MaterialTheme.colorScheme.primary) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WySpinner(size = 18.dp, strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.details_loading_card),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        WyIndeterminateBar(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (!app.installationAvailable) item { Text(app.installationUnavailableReason ?: stringResource(R.string.library_incompatible)) }
            item {
                // The concept's detail page: who and what, the one-line pitch and the one button,
                // in a single glass panel instead of loose lines on the page.
                HubPanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(
                        model = app.iconUrl,
                        contentDescription = stringResource(R.string.common_app_icon, app.name),
                        size = 76.dp,
                        fallbackPackageName = app.packageName
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            app.name,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            app.publisher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // A Row cut the category to "Развлечен..." beside the rating on a compact
                        // phone; the tags wrap to a second line instead.
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            SourceLabel(app.source)
                            app.rating?.let { RatingPill(it, app.ratingCount) }
                            app.categories.firstOrNull()?.let { CategoryPill(it) }
                        }
                    }
                }
                app.shortDescription.takeIf { it.isNotBlank() }?.let { summary ->
                    Spacer(Modifier.height(6.dp))
                    Text(summary, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                    if (installed == null) {
                        Button(
                            onClick = runInstall,
                            enabled = !busy && (canUpdate || pendingUpdate != null || paused != null),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(installLabel, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    } else {
                        val showUpdate = canUpdate || queueActive || pendingUpdate != null || paused != null
                        val openButton: @Composable (Modifier) -> Unit = { m ->
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onLaunch(installed.packageName)
                                },
                                modifier = m
                            ) { Text(stringResource(R.string.common_open), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                        val updateButton: @Composable (Modifier) -> Unit = { m ->
                            Button(
                                onClick = runInstall,
                                enabled = !busy && (canUpdate || pendingUpdate != null || paused != null),
                                modifier = m
                            ) { Text(installLabel, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                        if (showUpdate && isNarrowScreen()) {
                            // Three controls in one row squeezed the update label to two lines of
                            // letters on a compact phone at a large font. The primary action takes
                            // the full width; the secondary one and the delete icon sit under it.
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                updateButton(Modifier.fillMaxWidth())
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    openButton(Modifier.weight(1f))
                                    UninstallIconButton(installed.packageName)
                                }
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                openButton(Modifier.weight(1f))
                                if (showUpdate) updateButton(Modifier.weight(1f))
                                UninstallIconButton(installed.packageName)
                            }
                        }
                    }

                    app.downloadsText?.takeIf { it.isNotBlank() }?.let { downloads ->
                        Text(
                            text = stringResource(R.string.details_downloads_caption, formatDownloads(downloads)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }

                    // Everything the user needs to know about the local state of this app, in one
                    // quiet block rather than four loose lines under the button.
                    val notes = buildList {
                        add(
                            if (installed != null) {
                                stringResource(
                                    R.string.details_installed_from,
                                    installed.versionName,
                                    sourceLabel(installed.source)
                                )
                            } else {
                                stringResource(R.string.details_not_installed)
                            }
                        )
                        if (pendingUpdate != null) {
                            add(stringResource(R.string.details_pending_downloaded, pendingUpdate.versionName))
                        } else if (installed != null && !canUpdate) {
                            // "You already have the latest" is true only when the card is not
                            // behind the phone. On an app the catalogue has not caught up with it
                            // read as reassurance while the take-over button below it was quietly
                            // impossible.
                            add(
                                if (app.versionCode < installed.versionCode) {
                                    stringResource(R.string.details_catalog_older, app.versionName)
                                } else {
                                    stringResource(R.string.details_already_latest)
                                }
                            )
                        }
                        if (rootAvailable == false) add(stringResource(R.string.details_no_root))
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            // The reason Install is greyed out, so it goes first and in the
                            // failure colour: in grey after "Not installed" it read as one more
                            // remark rather than as why nothing on the page works.
                            if (deviceTooOld && requiredSdk != null) {
                                Text(
                                    stringResource(
                                        R.string.details_incompatible,
                                        AndroidSdkCompatibility.label(requiredSdk),
                                        AndroidSdkCompatibility.label(Build.VERSION.SDK_INT)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = dev.wystore.ui.components.StatusTone.FAILED.color()
                                        ?: MaterialTheme.colorScheme.error
                                )
                            }
                            notes.forEach {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // Who updates this app is decided by Android, not by us, and until now
                            // the page never said so. It matters: only the installer of record may
                            // update an app without asking, so "why does this one still stop on a
                            // dialog?" has an answer, and something can be done about it.
                            if (installed != null) {
                                Text(
                                    stringResource(if (installed.updateOwnerPackageName.isNullOrBlank()) R.string.details_owner else R.string.details_update_owner, installerLabel(installed)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                dev.wystore.ui.components.GooglePlayUpdateNotice(
                                    managedApp, installed, continueChecksAfterGooglePlayUpdate, onOpenUpdateSettings
                                )
                                val handover = dev.wystore.ui.components.ownershipHandover(context, installed)
                                when (handover) {
                                    dev.wystore.data.OwnershipHandover.OWNED -> {
                                        // Do not warn or force replacement based on a stale catalogue
                                        // signatureHint; real signature incompatibilities are verified
                                        // from the downloaded APK and surfaced via ReplaceOfferPolicy.
                                    }
                                    dev.wystore.data.OwnershipHandover.REINSTALL -> {
                                        Text(stringResource(R.string.details_take_over_hint),
                                            style = MaterialTheme.typography.bodySmall)
                                        HubTextAction(onClick = onReplace, enabled = !busy) {
                                            Text(stringResource(R.string.details_take_over))
                                        }
                                    }
                                    else -> dev.wystore.ui.components.OwnershipHandoverNotice(handover)
                                }
                            }
                        }
                    }
                }
            }

            // Paused download: show explicit pause reason, saved progress, and Resume/Cancel controls.
            paused?.let { pausedItem ->
                item(key = "details_paused_status") {
                    val reason = pausedItem.pauseReason ?: QueuePauseReason.USER
                    WyCard(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HubTag(
                                    stringResource(StatusTextResolver.pausedStringRes(reason)),
                                    tint = StatusTone.PAUSED.color()
                                )
                            }
                            Text(
                                stringResource(
                                    when (reason) {
                                        QueuePauseReason.USER -> R.string.updates_v2_pause_hint_user
                                        QueuePauseReason.WAITING_WIFI -> R.string.updates_v2_pause_hint_wifi
                                        QueuePauseReason.WAITING_NETWORK -> R.string.updates_v2_pause_hint_network
                                        QueuePauseReason.METERED_NETWORK -> R.string.updates_v2_pause_hint_metered
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            pausedItem.progress?.takeIf { it.totalBytes > 0 }?.let { progress ->
                                TransferProgress(
                                    progress = progress.fraction,
                                    transferInfo = null,
                                    paused = true,
                                    pauseReason = reason
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                            ) {
                                FilledTonalButton(onClick = { onCancelDownload(pausedItem.id) }) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                                Button(onClick = { onResume(pausedItem.id) }) {
                                    Text(stringResource(R.string.common_resume))
                                }
                            }
                        }
                    }
                }
            }

            // Only while something is happening, or when it stopped with an error. A finished row
            // stays in the queue until cleanup, and rendering it left a transfer card sitting on the
            // page of an app that had been up to date for days.
            queueItem
                ?.takeIf { it.status.isInFlight || it.status == InstallQueueStatus.FAILED ||
                    it.errorCode == dev.wystore.updates.model.QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED }
                ?.let { activeItem ->
                    item(key = "details_queue_progress") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OperationProgress(
                                item = activeItem,
                                onConfirmUnverifiedSource = { onConfirmUnverifiedSource(app.packageName) },
                                onRetry = onInstall,
                                onShowInstallDialog = onShowInstallDialog,
                                onCancelInstall = onCancelInstall,
                                onCancelDownload = onCancelDownload,
                                onPause = if (activeItem.status == InstallQueueStatus.DOWNLOADING) {
                                    { onPause(activeItem.id) }
                                } else {
                                    null
                                }
                            )
                            // Only offer replacement for a real verified APK/install signature conflict,
                            // never for stale catalogue signatureHint strings.
                            val realConflict = activeItem.status == InstallQueueStatus.FAILED &&
                                ReplaceOfferPolicy.offersReplace(
                                    errorCode = activeItem.errorCode,
                                    detail = activeItem.detail,
                                    appInstalled = installed != null
                                )
                            if (realConflict) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Button(onClick = onReplace, enabled = !busy) {
                                        Text(stringResource(R.string.queue_replace))
                                    }
                                }
                            }
                        }
                    }
                }

            item { DetailFacts(app) }

            // What changed in the version being offered - collapsed by default with the date and
            // version always visible on the header so long release notes never push screenshots
            // off screen while remaining one tap away.
            app.changelog?.let { changelog ->
                item {
                    val formattedVersion = changelog.versionName
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { stringResource(R.string.whats_new_version, it) }
                    val locale = activeLocale()
                    val changelogDate = formatStoreDate(changelog.publishedAt, locale)
                        ?: formatStoreDate(app.updatedAt, locale)
                    val changelogSubtitle = ChangelogSubtitlePolicy.format(
                        versionName = changelog.versionName,
                        publishedAt = changelogDate,
                        formatVersion = { formattedVersion.orEmpty() }
                    )
                    var changelogExpanded by rememberSaveable(app.packageName) { mutableStateOf(false) }
                    LaunchedEffect(changelogExpanded, app.packageName, app.appId, app.source) {
                        if (changelogExpanded && app.source == ManagedSource.RUSTORE && (app.appId ?: 0L) > 0L) {
                            onLoadVersionHistory(app)
                        }
                    }
                    val previousVersions = remember(versionHistory, changelog, app.versionName) {
                        VersionHistoryPolicy.previousVersions(
                            history = versionHistory,
                            current = changelog,
                            currentVersionName = app.versionName
                        )
                    }
                    val chevronRotation = rememberChevronRotation(changelogExpanded)
                    val interactionSource = remember { MutableInteractionSource() }
                    WyCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wyPressableScale(interactionSource, pressedScale = 0.985f)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.large)
                                    .toggleable(
                                        value = changelogExpanded,
                                        interactionSource = interactionSource,
                                        indication = LocalIndication.current,
                                        role = Role.Button,
                                        onValueChange = { changelogExpanded = it }
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.details_changelog),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    changelogSubtitle?.let { subtitle ->
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (changelogExpanded) R.string.details_extra_info_collapse
                                            else R.string.details_extra_info_expand
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .rotate(chevronRotation),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = changelogExpanded,
                                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                            ) {
                                Column(
                                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WyDivider()
                                    Text(
                                        text = changelog.notes,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (VersionHistoryPolicy.shouldShowHistorySection(previousVersions, versionHistoryLoading)) {
                                        WyDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.details_version_history),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (versionHistoryLoading) {
                                                WySpinner(size = 16.dp, strokeWidth = 2.dp)
                                            }
                                        }
                                        if (previousVersions.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                previousVersions.forEachIndexed { index, entry ->
                                                    if (index > 0) WyDivider()
                                                    VersionHistoryEntryRow(entry)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (app.screenshots.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.details_screenshots),
                            subtitle = stringResource(R.string.details_screenshots_hint)
                        )
                        LazyRow(
                            modifier = Modifier.bleedToScreenEdges(),
                            contentPadding = PaddingValues(horizontal = ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(app.screenshots, key = { it }) { url ->
                                val shotInteraction = remember { MutableInteractionSource() }
                                AsyncImage(
                                    model = url,
                                    contentDescription = stringResource(R.string.common_screenshot, app.name),
                                    modifier = Modifier
                                        .size(width = 210.dp, height = 374.dp)
                                        .wyPressableScale(shotInteraction, pressedScale = 0.98f)
                                        .clip(MaterialTheme.shapes.large)
                                        .clickable(
                                            interactionSource = shotInteraction,
                                            indication = LocalIndication.current
                                        ) { screenshotPreview = url },
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }

            // Shown even with nothing embedded in the card: the source publishes reviews on a page
            // of their own, and an app whose card carries none used to offer no way to reach them.
            if (app.source == ManagedSource.RUSTORE && (app.reviews.isNotEmpty() || canLoadMoreReviews)) {
                val filtered = ReviewSummary.filter(app.reviews, reviewStars)
                item {
                    SectionHeader(
                        title = if (app.reviews.isEmpty()) {
                            stringResource(R.string.details_reviews)
                        } else {
                            stringResource(R.string.details_reviews_count, app.reviews.size)
                        },
                        subtitle = stringResource(R.string.details_reviews_hint)
                    )
                }
                if (app.reviews.isNotEmpty()) {
                    item {
                        ReviewBreakdown(
                            reviews = app.reviews,
                            selected = reviewStars,
                            onSelect = { stars ->
                                reviewStars = stars
                                shownReviews = REVIEW_PAGE
                                // A star chosen over five embedded reviews would answer from a
                                // sample far too small; the rest are fetched before it can.
                                if (ReviewSummary.needsEveryReview(stars, canLoadMoreReviews)) {
                                    onLoadMoreReviews()
                                }
                            }
                        )
                    }
                }
                // Paged rather than rendered in one item: the parser no longer caps the list at
                // five, and a hundred cards inside a single LazyColumn item would all be composed
                // at once.
                items(
                    filtered.take(shownReviews),
                    key = { "review:${it.author}:${it.publishedAt}:${it.text.hashCode()}" }
                ) { review ->
                    ReviewCard(review)
                }
                if (filtered.isEmpty() && app.reviews.isNotEmpty() && !reviewsLoading) {
                    item {
                        Text(
                            stringResource(R.string.details_reviews_none_with_stars),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // The page the app card comes from embeds exactly five reviews, so this used to be
                // hidden behind `size > REVIEW_PAGE` and never appeared. The rest are fetched from
                // the source's own review page the first time the user asks for them.
                val remaining = filtered.size - shownReviews
                // Said rather than left to be inferred from a missing button. With a star chosen,
                // a rating with five reviews and one with fifty otherwise look the same at the
                // bottom of the list - one simply has no control under it.
                if (remaining <= 0 && !canLoadMoreReviews && reviewStars != null && filtered.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.details_reviews_all_shown, filtered.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (remaining > 0 || canLoadMoreReviews || shownReviews > REVIEW_PAGE) {
                    item {
                        HubTextAction(
                            onClick = {
                                when {
                                    remaining > 0 ->
                                        shownReviews = (shownReviews + REVIEW_PAGE).coerceAtMost(filtered.size)
                                    canLoadMoreReviews -> {
                                        onLoadMoreReviews()
                                        shownReviews += REVIEW_PAGE
                                    }
                                    else -> shownReviews = REVIEW_PAGE
                                }
                            },
                            enabled = !reviewsLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                when {
                                    reviewsLoading -> stringResource(R.string.details_reviews_loading)
                                    remaining > 0 -> stringResource(
                                        R.string.details_reviews_show_more,
                                        remaining.coerceAtMost(REVIEW_PAGE)
                                    )
                                    canLoadMoreReviews -> stringResource(R.string.details_reviews_load_all)
                                    else -> stringResource(R.string.details_reviews_show_less)
                                }
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = stringResource(R.string.details_description))
                    Text(
                        app.fullDescription.ifBlank { app.shortDescription },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            item {
                SourceDisclaimer(
                    sourceLine = stringResource(
                        when (app.source) {
                            ManagedSource.WY_STORE -> R.string.disclaimer_source_library
                            ManagedSource.FDROID -> R.string.disclaimer_source_fdroid
                            ManagedSource.GITHUB -> R.string.disclaimer_source_github
                            ManagedSource.RUSTORE -> R.string.disclaimer_source_rustore
                        }
                    )
                )
                if (app.source == ManagedSource.WY_STORE) {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    androidx.compose.material3.TextButton(onClick = { uriHandler.openUri(dev.wystore.data.AppSourceLinks.LIBRARY) }) {
                        Text(stringResource(R.string.library_repository))
                    }
                    app.upstreamUrl?.let { url ->
                        androidx.compose.material3.TextButton(onClick = { uriHandler.openUri(url) }) {
                            Text(stringResource(R.string.library_upstream))
                        }
                    }
                } else if (app.source == ManagedSource.FDROID && !app.upstreamUrl.isNullOrBlank()) {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    androidx.compose.material3.TextButton(onClick = { uriHandler.openUri(app.upstreamUrl) }) {
                        Text(stringResource(R.string.library_upstream))
                    }
                }
            }
        }
    }

    screenshotPreview?.let { url ->
        Dialog(onDismissRequest = { screenshotPreview = null }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = url,
                        contentDescription = stringResource(R.string.common_screenshot, app.name),
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.large),
                        contentScale = ContentScale.Fit
                    )
                    HubTextAction(
                        onClick = { screenshotPreview = null },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text(stringResource(R.string.common_close)) }
                }
            }
        }
    }
}

/** How many reviews a page of the list shows. */
/**
 * How the reviews on screen are distributed, and the way to cut them by star.
 *
 * Deliberately labelled as the sample rather than the app's score: the source publishes its own
 * average over every review ever left, and that is what the rating at the top of the card shows.
 * These bars describe what has been loaded here, which is a different and smaller thing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewBreakdown(
    reviews: List<StoreReview>,
    selected: Int?,
    onSelect: (Int?) -> Unit
) {
    val distribution = remember(reviews) { ReviewSummary.distribution(reviews) }
    val rated = remember(distribution) { distribution.sumOf { it.second } }
    if (rated == 0) return
    WyCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            distribution.forEach { (stars, count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$stars",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(12.dp)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    LinearProgressIndicator(
                        progress = { count.toFloat() / rated },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp),
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {}
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "$count",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                stringResource(R.string.details_reviews_sample, rated),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubChoiceChip(
                    selected = selected == null,
                    onClick = { onSelect(null) },
                    label = { Text(stringResource(R.string.details_reviews_all)) }
                )
                // Only the stars somebody actually gave: a chip that can only ever be empty is a
                // dead end dressed as a choice.
                distribution.filter { it.second > 0 }.forEach { (stars, _) ->
                    HubChoiceChip(
                        selected = selected == stars,
                        onClick = { onSelect(if (selected == stars) null else stars) },
                        label = { Text("$stars") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Star,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

private const val REVIEW_PAGE = 5

/**
 * Formats the "What is new" subtitle from optional version and publish date without ever leaving
 * dangling separators or blank "Version  · date" prefixes when a source omits one half.
 */
internal object ChangelogSubtitlePolicy {
    fun format(
        versionName: String?,
        publishedAt: String?,
        formatVersion: (String) -> String
    ): String? {
        val versionPart = versionName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(formatVersion)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val datePart = publishedAt?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(versionPart, datePart)
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }
    }
}

@Composable
private fun VersionHistoryEntryRow(entry: AppChangelog) {
    val formattedVersion = entry.versionName
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.whats_new_version, it) }
    val formattedDate = formatStoreDate(entry.publishedAt, activeLocale())
    val header = ChangelogSubtitlePolicy.format(
        versionName = entry.versionName,
        publishedAt = formattedDate,
        formatVersion = { formattedVersion.orEmpty() }
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        header?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (entry.notes.isNotBlank()) {
            Text(
                text = entry.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Pure filtering and deduplication logic for previous release notes shown inside the collapsible
 * "What's new" card on [AppDetailsScreen].
 */
internal object VersionHistoryPolicy {
    fun previousVersions(
        history: List<AppChangelog>,
        current: AppChangelog?,
        currentVersionName: String? = null
    ): List<AppChangelog> {
        if (history.isEmpty()) return emptyList()
        val effectiveCurrentVersion = current?.versionName?.trim()?.takeIf { it.isNotEmpty() }
            ?: currentVersionName?.trim()?.takeIf { it.isNotEmpty() }
        val currentNotes = current?.notes?.trim()?.takeIf { it.isNotEmpty() }
        val seenVersions = HashSet<String>()
        val seenFallbacks = HashSet<String>()
        val result = ArrayList<AppChangelog>(history.size)
        for (raw in history) {
            val version = raw.versionName?.trim()?.takeIf { it.isNotEmpty() }
            val publishedAt = raw.publishedAt?.trim()?.takeIf { it.isNotEmpty() }
            val notes = raw.notes.trim()
            if (version == null && notes.isEmpty()) continue
            if (effectiveCurrentVersion != null && version != null && version.equals(effectiveCurrentVersion, ignoreCase = true)) {
                continue
            }
            val versionMatchesOrAbsent = effectiveCurrentVersion == null ||
                version == null ||
                version.equals(effectiveCurrentVersion, ignoreCase = true)
            if (versionMatchesOrAbsent && currentNotes != null && notes.isNotEmpty() && notes == currentNotes) {
                continue
            }
            val unique = if (version != null) {
                seenVersions.add(version.lowercase())
            } else {
                seenFallbacks.add("${publishedAt.orEmpty()}|$notes")
            }
            if (unique) {
                result.add(AppChangelog(versionName = version, publishedAt = publishedAt, notes = notes))
            }
        }
        return result
    }

    fun shouldShowHistorySection(
        previousVersions: List<AppChangelog>,
        loading: Boolean
    ): Boolean = loading || previousVersions.isNotEmpty()
}

/**
 * Immediate loading (or retryable error) app card shown on the very next frame after tapping any
 * app icon or row so the user never stares at an unresponsive screen while metadata is fetched.
 */
@Composable
fun AppDetailsLoadingScreen(
    preview: DetailsLoadingPreview,
    onBack: () -> Unit,
    onRetry: () -> Unit
) {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubPageHeader(
                title = stringResource(R.string.details_title),
                eyebrow = sourceDisplayName(preview.source.name),
                onBack = onBack
            )
        }
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                bottom = 28.dp + LocalBottomBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "details_loading_hero") {
                HubPanel(tint = MaterialTheme.colorScheme.primary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(
                            model = preview.iconUrl,
                            contentDescription = stringResource(R.string.common_app_icon, preview.label),
                            size = 76.dp,
                            fallbackPackageName = preview.packageName
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = preview.label,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            SourceLabel(preview.source)
                        }
                    }

                    if (preview.error == null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WySpinner(size = 20.dp, strokeWidth = 2.5.dp)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.details_loading_card),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.details_loading_card_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                WyIndeterminateBar(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            if (preview.error != null) {
                item(key = "details_loading_error") {
                    HubPanel(tint = MaterialTheme.colorScheme.error) {
                        EmptyState(
                            icon = Icons.Outlined.Warning,
                            title = stringResource(R.string.details_load_failed_title),
                            message = preview.error,
                            actionLabel = stringResource(R.string.common_retry),
                            onActionClick = onRetry
                        )
                    }
                }
            } else {
                // Calm, shape-clipped shimmer placeholders matching the real details layout.
                item(key = "details_loading_facts_skeleton") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WyShimmerBox(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(66.dp),
                                    shape = MaterialTheme.shapes.large
                                )
                                WyShimmerBox(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(66.dp),
                                    shape = MaterialTheme.shapes.large
                                )
                            }
                        }
                    }
                }
                item(key = "details_loading_body_skeleton") {
                    WyCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WyShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(16.dp),
                                shape = MaterialTheme.shapes.small
                            )
                            WyShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp),
                                shape = MaterialTheme.shapes.small
                            )
                            WyShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(14.dp),
                                shape = MaterialTheme.shapes.small
                            )
                            WyShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .height(14.dp),
                                shape = MaterialTheme.shapes.small
                            )
                        }
                    }
                }
            }
        }
    }
}
