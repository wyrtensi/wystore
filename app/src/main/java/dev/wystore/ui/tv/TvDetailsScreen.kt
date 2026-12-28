package dev.wystore.ui.tv

import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreApp
import dev.wystore.isInFlight
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.CategoryPill
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.PackageUiState
import dev.wystore.ui.components.PrimaryAction
import dev.wystore.ui.components.ReviewCard
import dev.wystore.ui.components.StatusCode
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.StatusTones
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.WyIndeterminateBar
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.activeLocale
import dev.wystore.ui.components.formatCountInFull
import dev.wystore.ui.components.formatDownloads
import dev.wystore.ui.components.formatSize
import dev.wystore.ui.components.formatStoreDate
import dev.wystore.ui.components.sourceDisplayName
import dev.wystore.ui.components.sourceTint
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * Immediate loading surface shown the instant a user clicks an app card on TV so the screen never
 * freezes silently while metadata is being fetched over the network.
 *
 * Uses the exact same two-column Wy Hub layout as [TvDetailsScreen] with the already-known icon,
 * title, and source badge paired with calm diagonal-sheen placeholders and Back focus support.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TvDetailsLoadingScreen(
    preview: TvCardOpeningPreview,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    onRetry: (() -> Unit)? = null
) {
    val actionFocus = remember { FocusRequester() }
    LaunchedEffect(preview.packageName, error != null) {
        runCatching { actionFocus.requestFocus() }
    }
    val sourceTintColor = preview.source?.let { sourceTint(sourceDisplayName(it.name)) }
        ?: M3Theme.colorScheme.primary
    val hasError = !error.isNullOrBlank()

    // Keep the loading hero anchored at the top when the Back button takes initial focus; without
    // TvMinimalBringIntoViewSpec, Compose scrolls the button toward the center and clips the icon
    // and title under the top fade edge.
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides TvMinimalBringIntoViewSpec
    ) {
        LazyColumn(
            modifier = modifier.fillMaxSize().fadingTopEdge(TvTopFade),
            contentPadding = PaddingValues(
                start = TvOverscanHorizontal,
                end = TvOverscanHorizontal,
                top = TvTopFade,
                bottom = TvOverscanVertical + 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
        item(key = "loading-header") {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.Top) {
                TvGlassPanel(
                    modifier = Modifier.weight(1.3f),
                    tint = if (hasError) M3Theme.colorScheme.error else sourceTintColor
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(
                            model = preview.iconUrl,
                            contentDescription = null,
                            size = 112.dp,
                            fallbackPackageName = preview.packageName
                        )
                        Column(
                            Modifier.padding(start = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = preview.name.ifBlank { preview.packageName },
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (preview.publisher.isNotBlank()) {
                                Text(
                                    text = preview.publisher,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                preview.category?.let { CategoryPill(it) }
                                preview.source?.let { source ->
                                    val name = sourceDisplayName(source.name)
                                    HubTag(name, tint = sourceTint(name))
                                }
                                if (preview.forPhone) {
                                    TvBadge(
                                        stringResource(R.string.tv_badge_phone),
                                        container = M3Theme.colorScheme.tertiaryContainer,
                                        content = M3Theme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                    if (hasError) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.details_load_failed_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = error.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            WySpinner(size = 20.dp, strokeWidth = 2.5.dp, color = M3Theme.colorScheme.primary)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.details_loading_card),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.details_loading_card_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        WyIndeterminateBar(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            height = 5.dp,
                            color = M3Theme.colorScheme.primary
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasError && onRetry != null) {
                            TvPrimaryButton(
                                text = stringResource(R.string.common_retry),
                                onClick = onRetry,
                                modifier = Modifier.focusRequester(actionFocus)
                            )
                            TvSecondaryButton(
                                text = stringResource(R.string.common_back),
                                onClick = onCancel
                            )
                        } else {
                            TvSecondaryButton(
                                text = stringResource(R.string.common_back),
                                onClick = onCancel,
                                modifier = Modifier.focusRequester(actionFocus)
                            )
                        }
                    }
                }

                if (!hasError) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = M3Theme.shapes.large,
                        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        border = tvPanelBorder()
                    ) {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            repeat(5) { idx ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    TvCalmShimmerBar(
                                        modifier = Modifier.width(120.dp),
                                        height = 14.dp
                                    )
                                    TvCalmShimmerBar(
                                        modifier = Modifier.weight(1f),
                                        height = 14.dp
                                    )
                                }
                                if (idx < 4) WyDivider()
                            }
                        }
                    }
                }
            }
        }

        if (!hasError) {
            item(key = "loading-body") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = M3Theme.shapes.large,
                    colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    border = tvPanelBorder()
                ) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvCalmShimmerBar(modifier = Modifier.width(200.dp), height = 18.dp)
                        TvCalmShimmerBar(modifier = Modifier.fillMaxWidth(), height = 14.dp)
                        TvCalmShimmerBar(modifier = Modifier.fillMaxWidth(0.86f), height = 14.dp)
                        TvCalmShimmerBar(modifier = Modifier.fillMaxWidth(0.64f), height = 14.dp)
                    }
                }
            }
        }
        }
    }
}

/**
 * An app's page on a TV.
 *
 * The one thing people open it for - install, update, open - holds the focus when it appears, so
 * the common path from Home is two presses of OK. Everything below it is reachable by pressing down:
 * collapsible release notes above screenshots, description, collapsible technical info, and reviews.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TvDetailsScreen(
    app: StoreApp,
    state: PackageUiState,
    installed: InstalledApp?,
    loading: Boolean,
    /** An app from the phone catalogue shown among TV apps, marked as its card was. */
    forPhone: Boolean,
    actions: TvPackageActions,
    onUninstall: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Told when a screenshot opens full screen and closes, so the menu can make way for it. */
    onFullScreenChange: (Boolean) -> Unit = {},
    managedApp: dev.wystore.data.ManagedApp? = null,
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {},
    sourceSelector: (@Composable () -> Unit)? = null,
    onVerifySource: () -> Unit = {},
    queueItem: InstallQueueItem? = null,
    onCancelInstall: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val locale = activeLocale()
    val primaryFocus = remember { FocusRequester() }
    var viewerIndex by rememberSaveable(app.packageName) { mutableStateOf<Int?>(null) }
    var changelogExpanded by rememberSaveable(app.packageName) { mutableStateOf(false) }
    var extraInfoExpanded by rememberSaveable(app.packageName) { mutableStateOf(false) }
    val primaryLabel = tvPrimaryLabel(state.primaryAction)
    val activeTransfer = queueItem?.takeIf {
        it.status.isInFlight || it.status == InstallQueueStatus.PAUSED
    }
    val canCancelQueue = activeTransfer != null &&
        (activeTransfer.status != InstallQueueStatus.INSTALLING || activeTransfer.awaitingConfirmation)
    val heroTint = sourceTint(sourceDisplayName(app.source.name)) ?: M3Theme.colorScheme.primary

    LaunchedEffect(app.packageName, primaryLabel != null) {
        runCatching { primaryFocus.requestFocus() }
    }

    val viewerOpen = viewerIndex != null
    LaunchedEffect(viewerOpen) { onFullScreenChange(viewerOpen) }
    DisposableEffect(Unit) { onDispose { onFullScreenChange(false) } }

    viewerIndex?.let { index ->
        TvScreenshotViewer(
            screenshots = app.screenshots,
            startIndex = index,
            appName = app.name,
            onClose = { viewerIndex = null }
        )
        return
    }

    // Pages keep their header in place; see TvMinimalBringIntoViewSpec.
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides TvMinimalBringIntoViewSpec
    ) {
        LazyColumn(
            // Rows scrolled up under the menu dissolve instead of ending on a hard line across a card.
            modifier = modifier.fillMaxSize().fadingTopEdge(TvTopFade),
            contentPadding = PaddingValues(
                start = TvOverscanHorizontal,
                end = TvOverscanHorizontal,
                top = TvTopFade,
                bottom = TvOverscanVertical + 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item(key = "header") {
                // The phone page's parts, side by side for a wide screen: who and what on the left with
                // the one button, the facts in a card on the right.
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.Top) {
                    // The phone's hero: who and what, the state and the one step, in a glass panel
                    // washed with the source/accent colour.
                    TvGlassPanel(Modifier.weight(1.3f), tint = heroTint) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(model = app.iconUrl, contentDescription = null, size = 112.dp, fallbackPackageName = app.packageName)
                            Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    app.name.ifBlank { app.packageName },
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.publisher.isNotBlank()) {
                                    Text(
                                        app.publisher,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    app.rating?.let { rating ->
                                        HubTag(
                                            "★ " + String.format(locale, "%.1f", rating),
                                            tint = StatusTone.PAUSED.color()
                                        )
                                    }
                                    app.primaryCategory()?.let { CategoryPill(it) }
                                    val srcName = sourceDisplayName(app.source.name)
                                    HubTag(srcName, tint = sourceTint(srcName))
                                    if (forPhone) {
                                        TvBadge(
                                            stringResource(R.string.tv_badge_phone),
                                            container = M3Theme.colorScheme.tertiaryContainer,
                                            content = M3Theme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                            }
                        }
                        if (loading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WySpinner(size = 18.dp, strokeWidth = 2.dp, color = heroTint)
                                Text(
                                    text = stringResource(R.string.details_loading_card),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            WyIndeterminateBar(
                                modifier = Modifier.fillMaxWidth(),
                                height = 4.dp,
                                color = heroTint
                            )
                        } else if (activeTransfer != null ||
                            state.status.code == StatusCode.DOWNLOADING ||
                            state.status.code == StatusCode.PAUSED ||
                            state.status.code == StatusCode.VERIFYING ||
                            state.status.code == StatusCode.INSTALLING
                        ) {
                            TvTransferStatusBlock(
                                status = state.status,
                                progress = state.progress,
                                downloadProgress = activeTransfer?.progress,
                                fallbackTransferInfo = state.transferInfo,
                                pauseReason = state.pauseReason ?: activeTransfer?.pauseReason
                            )
                        } else {
                            Text(
                                tvStatusText(context, state.status),
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusTones.of(state.status.code).color()
                                    ?: MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (primaryLabel != null) {
                                TvPrimaryButton(
                                    text = primaryLabel,
                                    onClick = { actions.perform(state) },
                                    enabled = state.primaryAction != PrimaryAction.Installing && !loading,
                                    modifier = Modifier.focusRequester(primaryFocus)
                                )
                            }
                            if (canCancelQueue) {
                                val transferId = activeTransfer.id
                                val isAwaitingConfirmation = activeTransfer.awaitingConfirmation
                                TvSecondaryButton(
                                    text = stringResource(R.string.common_cancel),
                                    onClick = {
                                        if (isAwaitingConfirmation) {
                                            onCancelInstall(transferId)
                                        } else {
                                            onCancelDownload(transferId)
                                        }
                                    },
                                    modifier = if (primaryLabel == null) Modifier.focusRequester(primaryFocus) else Modifier
                                )
                            }
                            if (installed != null) {
                                TvSecondaryButton(
                                    text = stringResource(R.string.details_uninstall),
                                    onClick = { onUninstall(app.packageName) },
                                    modifier = if (primaryLabel == null && !canCancelQueue) Modifier.focusRequester(primaryFocus) else Modifier
                                )
                            }
                        }
                        app.downloadsText?.takeIf { it.isNotBlank() }?.let { downloads ->
                            Text(
                                text = stringResource(R.string.details_downloads_caption, formatDownloads(downloads)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        dev.wystore.ui.components.GooglePlayUpdateNotice(
                            managedApp, installed, continueChecksAfterGooglePlayUpdate, onOpenUpdateSettings,
                            action = { label, onClick -> TvSecondaryButton(label, onClick) }
                        )
                        if (installed != null && app.source == ManagedSource.WY_STORE &&
                            dev.wystore.data.SignatureCompatibilityPolicy.shouldBlockUpdateForCatalogueFingerprint() &&
                            dev.wystore.data.SignatureCompatibilityPolicy.evaluate(installed.signingDigests, app.signatureHint, null) ==
                                dev.wystore.data.SignatureCompatibility.MISMATCH) {
                            TvSecondaryButton(stringResource(R.string.source_verify_title), onVerifySource)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = M3Theme.shapes.large,
                        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        border = tvPanelBorder()
                    ) {
                        val facts = buildList {
                            if (app.versionName.isNotBlank()) add(stringResource(R.string.details_label_version) to app.versionName)
                            installed?.let {
                                add(stringResource(R.string.tv_details_installed) to it.versionName)
                                add(
                                    stringResource(if (it.updateOwnerPackageName.isNullOrBlank()) R.string.github_fact_owner else R.string.github_fact_update_owner) to
                                        dev.wystore.ui.components.installerLabel(it)
                                )
                            }
                            app.sizeBytes.takeIf { it > 0 }?.let {
                                add(stringResource(R.string.details_label_size) to formatSize(context.resources, it))
                            }
                            app.rating?.let { rating ->
                                add(
                                    stringResource(R.string.details_label_rating) to
                                        (String.format(locale, "%.1f", rating) +
                                            (app.ratingCount?.let { " (" + formatCountInFull(it) + ")" } ?: ""))
                                )
                            }
                            formatStoreDate(app.updatedAt, locale)?.let { add(stringResource(R.string.details_label_updated) to it) }
                            if (app.minSdkVersion != null) {
                                add(stringResource(R.string.details_label_min_android) to dev.wystore.data.AndroidSdkCompatibility.label(app.minSdkVersion))
                            } else app.minAndroidVersion?.let {
                                add(stringResource(R.string.details_label_min_android) to stringResource(R.string.details_min_android_value, it))
                            }
                        }
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            facts.forEachIndexed { idx, (label, value) ->
                                TvFact(label, value)
                                if (idx < facts.lastIndex) WyDivider()
                            }
                        }
                    }
                }
            }

            sourceSelector?.let { selector ->
                item(key = "sources") { selector() }
            }
            if (!app.installationAvailable) item(key = "incompatible") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = M3Theme.shapes.large,
                    colors = SurfaceDefaults.colors(containerColor = M3Theme.colorScheme.errorContainer.copy(alpha = 0.4f)),
                    border = tvPanelBorder()
                ) {
                    Text(
                        app.installationUnavailableReason ?: stringResource(R.string.library_incompatible),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
            }

            // What's new sits ABOVE screenshots and starts collapsed with version + release date
            // always visible, matching the phone Wy Hub detail layout.
            app.changelog?.takeIf { it.notes.isNotBlank() }?.let { changelog ->
                item(key = "changelog") {
                    val formattedVersion = changelog.versionName
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { stringResource(R.string.whats_new_version, it) }
                    val changelogDate = formatStoreDate(changelog.publishedAt, locale)
                        ?: formatStoreDate(app.updatedAt, locale)
                    val subtitle = TvChangelogSubtitlePolicy.format(
                        versionName = changelog.versionName,
                        publishedAt = changelogDate,
                        formatVersion = { formattedVersion.orEmpty() }
                    )
                    TvCollapsiblePanel(
                        title = stringResource(R.string.details_changelog),
                        subtitle = subtitle,
                        expanded = changelogExpanded,
                        onToggle = { changelogExpanded = !changelogExpanded }
                    ) {
                        Text(changelog.notes, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            if (app.screenshots.isNotEmpty()) {
                item(key = "screenshots") {
                    TvSectionTitle(
                        stringResource(R.string.details_screenshots),
                        meta = app.screenshots.size.toString()
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = TvRowContentPadding,
                        modifier = Modifier.height(300.dp).tvBleed().tvRowEdges()
                    ) {
                        itemsIndexed(app.screenshots, key = { index, url -> "$index-$url" }) { index, url ->
                            val shotShape = M3Theme.shapes.large
                            Card(
                                onClick = { viewerIndex = index },
                                modifier = Modifier.height(260.dp).tvPointerClick { viewerIndex = index },
                                shape = CardDefaults.shape(shotShape),
                                scale = CardDefaults.scale(focusedScale = TvFocusMotionPolicy.SCREENSHOT_FOCUSED_SCALE),
                                border = tvCardSurfaceBorder(shotShape)
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = stringResource(R.string.common_screenshot, app.name),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(260.dp).clip(shotShape)
                                )
                            }
                        }
                    }
                }
            }

            val description = app.fullDescription.ifBlank { app.shortDescription }
            if (description.isNotBlank()) {
                item(key = "description") {
                    TvSectionTitle(stringResource(R.string.details_description))
                    // Focusable so pressing down reaches it and brings it into view; long text on a TV
                    // is otherwise out of reach of a remote.
                    Surface(
                        modifier = Modifier.fillMaxWidth().focusable(),
                        shape = M3Theme.shapes.large,
                        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        border = tvPanelBorder()
                    ) {
                        Text(
                            description,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 12,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            }

            item(key = "additional-info") {
                val notSpecified = stringResource(R.string.common_not_specified)
                val fingerprint = app.signatureHint?.takeIf { it.isNotBlank() }
                    ?: installed?.signingDigests?.firstOrNull()?.takeIf { it.isNotBlank() }
                val minAndroid = app.minSdkVersion?.let(dev.wystore.data.AndroidSdkCompatibility::label)
                    ?: app.minAndroidVersion?.let { stringResource(R.string.details_min_android_value, it) }
                    ?: notSpecified
                TvCollapsiblePanel(
                    title = stringResource(R.string.details_extra_info_title),
                    expanded = extraInfoExpanded,
                    onToggle = { extraInfoExpanded = !extraInfoExpanded }
                ) {
                    TvTechnicalFact(
                        label = stringResource(R.string.details_label_package_id),
                        value = app.packageName,
                        monospace = true
                    )
                    if (fingerprint != null) {
                        TvTechnicalFact(
                            label = stringResource(R.string.details_label_fingerprint),
                            value = fingerprint,
                            monospace = true
                        )
                        if (!app.signatureHint.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.details_fingerprint_note, sourceDisplayName(app.source.name)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TvTechnicalFact(
                        label = stringResource(R.string.details_label_min_android),
                        value = minAndroid
                    )
                    installed?.let { inst ->
                        TvTechnicalFact(
                            label = stringResource(
                                if (inst.updateOwnerPackageName.isNullOrBlank()) R.string.github_fact_owner
                                else R.string.github_fact_update_owner
                            ),
                            value = dev.wystore.ui.components.installerLabel(inst)
                        )
                    }
                }
            }

            // The reviews the page came with, in a row: each focusable, so the remote can move along
            // them and a long one is brought fully into view.
            if (app.source == ManagedSource.RUSTORE && app.reviews.isNotEmpty()) {
                item(key = "reviews") {
                    TvSectionTitle(
                        stringResource(R.string.details_reviews),
                        meta = app.reviews.size.toString()
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = TvRowContentPadding,
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.tvBleed().tvRowEdges()
                    ) {
                        itemsIndexed(app.reviews, key = { index, review -> "$index-${review.author}" }) { _, review ->
                            val shape = M3Theme.shapes.large
                            Surface(
                                onClick = {},
                                modifier = Modifier.width(TvReviewWidth),
                                shape = ClickableSurfaceDefaults.shape(shape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = TvFocusMotionPolicy.REVIEW_FOCUSED_SCALE),
                                border = tvCardBorder(shape),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent
                                )
                            ) {
                                ReviewCard(review)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvTechnicalFact(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
    }
}

private val TvReviewWidth = 420.dp

/** Full screen, left and right to page, Back to return to the screenshot that was opened. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvScreenshotViewer(
    screenshots: List<String>,
    startIndex: Int,
    appName: String,
    onClose: () -> Unit
) {
    var index by rememberSaveable { mutableStateOf(startIndex.coerceIn(0, screenshots.lastIndex)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onClose)
    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .focusRequester(focus)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> { index = (index + 1).coerceAtMost(screenshots.lastIndex); true }
                    Key.DirectionLeft -> { index = (index - 1).coerceAtLeast(0); true }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = screenshots[index],
            contentDescription = stringResource(R.string.common_screenshot, appName),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(TvOverscanVertical).clip(RoundedCornerShape(16.dp))
        )
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).padding(TvOverscanVertical),
            shape = CircleShape,
            colors = SurfaceDefaults.colors(
                containerColor = M3Theme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = tvPanelBorder(CircleShape)
        ) {
            Text(
                "${index + 1} / ${screenshots.size}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvFact(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(172.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
