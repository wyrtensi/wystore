package dev.wystore.ui.tv

import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.DownloadProgress
import dev.wystore.data.StoreApp
import dev.wystore.localization.StatusTextResolver
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.PackageUiState
import dev.wystore.ui.components.PrimaryAction
import dev.wystore.ui.components.RowAction
import dev.wystore.ui.components.RowActionPolicy
import dev.wystore.ui.components.StatusCode
import dev.wystore.ui.components.StatusMessage
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.StatusTones
import dev.wystore.ui.components.TransferProgress
import dev.wystore.ui.components.TransferVisualPolicy
import dev.wystore.ui.components.formatDuration
import dev.wystore.ui.components.formatSize
import dev.wystore.ui.components.formatSpeed
import dev.wystore.updates.QueuePauseReason
import dev.wystore.updates.QueuePauseReasonPolicy
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * Lets a pointer press what a remote presses.
 *
 * The TV components answer the remote's OK and nothing else, so a mouse, the air mouse many boxes
 * ship with, or a touch in the emulator clicked on a card and nothing happened.
 */
fun Modifier.tvPointerClick(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(onClick) { detectTapGestures(onTap = { onClick() }) }

/**
 * Moves the focus to the first item of a lazy row, the target of Down from a control as wide as the
 * screen: Android's own search picks the item under that control's middle.
 *
 * The first item is not composed when the row was left scrolled along, and a fresh row may not be
 * laid out yet, so the row is scrolled back and the request repeated over a few frames. Returns
 * whether the focus got there.
 */
suspend fun focusRowStart(state: LazyListState, first: FocusRequester): Boolean {
    if (runCatching { first.requestFocus() }.getOrDefault(false)) return true
    runCatching { state.scrollToItem(0) }
    repeat(ROW_START_ATTEMPTS) {
        withFrameNanos { }
        if (runCatching { first.requestFocus() }.getOrDefault(false)) return true
    }
    return false
}

private const val ROW_START_ATTEMPTS = 5

/**
 * A row of cards out to the screen's edges, as the phone's rails are. Inside the overscan margin a
 * row ended on a hard vertical line through the next card; out to the edge it runs off the screen.
 * The row's first card stays where it was through [TvRowContentPadding], and the focused card keeps
 * clear of the edge, where a TV may crop, through the bring-into-view margin.
 */
fun Modifier.tvBleed(): Modifier = bleedToScreenEdges(TvOverscanHorizontal)

/** Room for a focused card to grow, plus the overscan margin the row now runs through. */
val TvRowContentPadding = PaddingValues(horizontal = 12.dp + TvOverscanHorizontal, vertical = 12.dp)

/**
 * Keeps left and right inside a row of cards.
 *
 * At either end of a row Android looked for anything further along, above or below included, so
 * left on the first search result jumped up to the microphone. Up and down still leave the row.
 */
fun Modifier.tvRowEdges(): Modifier = focusProperties {
    onExit = {
        if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
            cancelFocusChange()
        }
    }
}.focusGroup()

/**
 * A package's status as the TV words it. The shared text for an installed app, "Installed
 * successfully", reports an install that has just finished; on a TV card or page it describes any
 * app on the device, and on a card it was cut off mid-word.
 */
fun tvStatusText(context: android.content.Context, status: dev.wystore.ui.components.StatusMessage): String =
    if (status.code == StatusCode.INSTALLED) context.getString(R.string.tv_details_installed)
    else StatusTextResolver.resolve(context, status)

/** What a TV screen can do with a package; the same handlers the phone rows call. */
data class TvPackageActions(
    val onEnqueue: (String) -> Unit,
    val onInstallDownloaded: (String) -> Unit,
    val onDownloadNow: (String) -> Unit,
    val onPause: (String) -> Unit,
    val onResume: (String) -> Unit,
    val onConfirmSource: (String) -> Unit,
    val onLaunch: (String) -> Unit
) {
    fun perform(state: PackageUiState) {
        val packageName = state.packageName
        when (RowActionPolicy.actionFor(state.primaryAction, state.status.code)) {
            RowAction.Enqueue -> onEnqueue(packageName)
            RowAction.InstallDownloaded -> onInstallDownloaded(packageName)
            RowAction.DownloadNow -> onDownloadNow(packageName)
            RowAction.Pause -> onPause(packageName)
            RowAction.Resume -> onResume(packageName)
            RowAction.ConfirmSource -> onConfirmSource(packageName)
            RowAction.OpenApp -> onLaunch(packageName)
            RowAction.Nothing -> Unit
        }
    }
}

/**
 * The focus look every TV control shares: outlined in the primary colour, over the shape the
 * phone uses for the same element. Material's phone highlight is a faint tint nobody sees from a
 * sofa; this is the one signal on the screen that says where the remote is.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun tvFocusBorder(shape: androidx.compose.ui.graphics.Shape = M3Theme.shapes.large): Border = Border(
    border = BorderStroke(3.dp, MaterialTheme.colorScheme.border),
    inset = 0.dp,
    shape = shape
)

/**
 * The Wy Hub hairline around a card at rest, as on the phone, and the focus ring when focused: a
 * card on the graphite page otherwise had no edge until the remote reached it.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun tvCardBorder(shape: androidx.compose.ui.graphics.Shape = M3Theme.shapes.large) =
    androidx.tv.material3.ClickableSurfaceDefaults.border(
        border = Border(
            border = BorderStroke(1.dp, M3Theme.colorScheme.outlineVariant),
            inset = 0.dp,
            shape = shape
        ),
        focusedBorder = tvFocusBorder(shape)
    )

/**
 * Card border for TV [Card] tiles: subtle resting Wy Hub hairline (`outlineVariant`) paired with
 * the primary focus ring so cards stay crisply separated over the ambient gradient at rest.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun tvCardSurfaceBorder(shape: androidx.compose.ui.graphics.Shape = M3Theme.shapes.large) =
    CardDefaults.border(
        border = Border(
            border = BorderStroke(1.dp, M3Theme.colorScheme.outlineVariant),
            inset = 0.dp,
            shape = shape
        ),
        focusedBorder = tvFocusBorder(shape)
    )

/**
 * The hairline of a panel that takes no focus - facts, what's new, an empty list - as the phone's
 * panels have. Without it they were flat grey slabs beside cards that had one.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun tvPanelBorder(shape: androidx.compose.ui.graphics.Shape = M3Theme.shapes.large) =
    Border(border = BorderStroke(1.dp, M3Theme.colorScheme.outlineVariant), inset = 0.dp, shape = shape)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun tvFocusGlow(): Glow = Glow(
    elevationColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
    elevation = 14.dp
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSectionTitle(text: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.padding(bottom = 8.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The phone's tag: a small tonal label. A source's name takes the source's colour, as on the
 * phone - "GitHub" under every GitHub card was grey here and violet there.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvBadge(
    text: String,
    modifier: Modifier = Modifier,
    container: androidx.compose.ui.graphics.Color? = null,
    content: androidx.compose.ui.graphics.Color? = null
) {
    val tint = dev.wystore.ui.components.sourceTint(text)
    val container = container ?: tint?.copy(alpha = 0.16f) ?: MaterialTheme.colorScheme.secondaryContainer
    val content = content ?: tint ?: MaterialTheme.colorScheme.onSecondaryContainer
    Text(
        text = text,
        color = content,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(M3Theme.shapes.extraSmall)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/**
 * One app in a row: icon, name, and either what is happening to it or where it comes from.
 *
 * The same parts as the phone's app row, stacked for a rail instead of laid out for a list, in the
 * same container tone on the same page, so the two interfaces read as one app.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAppCard(
    app: StoreApp,
    state: PackageUiState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Marks an app from the phone catalogue shown among TV apps, so the two are not confused. */
    forPhone: Boolean = false
) {
    val context = LocalContext.current
    val status = state?.status?.takeIf { it.code in CARD_STATES }?.let { tvStatusText(context, it) }
    val shape = M3Theme.shapes.large
    Card(
        onClick = onClick,
        modifier = modifier
            .width(TvCardWidth)
            .tvPointerClick(onClick = onClick)
            .semantics { contentDescription = listOfNotNull(app.name, status).joinToString(", ") },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = tvCardSurfaceBorder(shape),
        glow = CardDefaults.glow(focusedGlow = tvFocusGlow()),
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedContentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                AppIcon(
                    model = app.iconUrl,
                    contentDescription = null,
                    size = 52.dp,
                    fallbackPackageName = app.packageName
                )
                app.rating?.takeIf { it > 0.0 }?.let { rating ->
                    HubTag(
                        text = "★ " + String.format(java.util.Locale.getDefault(), "%.1f", rating),
                        tint = StatusTone.PAUSED.color()
                    )
                }
            }
            // Three lines, as the phone's rows have: at two, "Фильмы бесплатно без ..." lost the
            // words that told one app from the next. Every card keeps room for three so a row's
            // bottoms line up.
            Text(
                text = app.name.ifBlank { app.packageName },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 3,
                minLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (status != null) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    // "Installed" and "Ready to install" were the same accent; the phone's tones
                    // tell done from waiting.
                    color = state?.status?.code?.let { dev.wystore.ui.components.StatusTones.of(it).color() }
                        ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (forPhone) {
                TvBadge(
                    stringResource(R.string.tv_badge_phone),
                    container = MaterialTheme.colorScheme.tertiary,
                    content = MaterialTheme.colorScheme.onTertiary
                )
            } else {
                // A slug since the catalogue's sections were turned into slugs; the badge read
                // "entertainment" under every card in a Russian interface.
                TvBadge(
                    app.primaryCategory()?.let { slug ->
                        dev.wystore.ui.components.CategoryLabels.stringRes(slug)?.let { stringResource(it) }
                            ?: dev.wystore.ui.components.CategoryLabels.humanize(slug)
                    } ?: stringResource(R.string.source_rustore)
                )
            }
        }
    }
}

/**
 * The first category an app is filed under. The source joins several into one string with a
 * middle dot ("Развлечения·Полезные инструменты"), which as a label or a row title reads as one
 * long, cut-off name.
 */
fun StoreApp.primaryCategory(): String? =
    categories.firstOrNull()?.substringBefore('·')?.trim()?.takeIf { it.isNotEmpty() }

val TvCardWidth: androidx.compose.ui.unit.Dp
    @Composable get() = 148.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

/** Height a row of [TvAppCard]s needs so a grown, focused card is not clipped. */
val TvRowHeight: androidx.compose.ui.unit.Dp
    @Composable get() = 228.dp + 92.dp *
        (androidx.compose.ui.platform.LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)

private val CARD_STATES = setOf(
    StatusCode.QUEUED,
    StatusCode.DOWNLOADING,
    StatusCode.PAUSED,
    StatusCode.VERIFYING,
    StatusCode.READY_TO_INSTALL,
    StatusCode.AWAITING_UNKNOWN_SOURCES_PERMISSION,
    StatusCode.AWAITING_USER_CONFIRMATION,
    StatusCode.INSTALLING,
    StatusCode.INSTALLED,
    StatusCode.FAILED_NETWORK,
    StatusCode.FAILED_STORAGE,
    StatusCode.FAILED_SIGNATURE,
    StatusCode.FAILED_SOURCE_UNCONFIRMED,
    StatusCode.FAILED_GENERIC
)

/**
 * Home's first card, as on the phone: is anything waiting. Primary-toned when active, green when
 * ready, yellow when paused, and quiet when everything is current. It opens Apps.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvUpdateHero(
    readyCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeTransferCount: Int = 0,
    pausedCount: Int = 0,
    failedCount: Int = 0
) {
    val activeColor = StatusTone.ACTIVE.color() ?: M3Theme.colorScheme.primary
    val readyColor = StatusTone.READY.color() ?: M3Theme.colorScheme.primary
    val pausedColor = StatusTone.PAUSED.color() ?: M3Theme.colorScheme.tertiary
    val failedColor = StatusTone.FAILED.color() ?: M3Theme.colorScheme.error
    val totalAttention = activeTransferCount + readyCount + pausedCount + failedCount
    val hasAttention = totalAttention > 0

    val heroTint = when {
        activeTransferCount > 0 -> activeColor
        readyCount > 0 -> readyColor
        pausedCount > 0 -> pausedColor
        failedCount > 0 -> failedColor
        else -> M3Theme.colorScheme.outline
    }
    val iconColor = when {
        activeTransferCount > 0 -> activeColor
        readyCount > 0 -> readyColor
        pausedCount > 0 -> pausedColor
        failedCount > 0 -> failedColor
        else -> readyColor
    }
    val headline = when {
        activeTransferCount > 0 -> stringResource(R.string.home_status_downloads_active, activeTransferCount)
        readyCount > 0 -> stringResource(R.string.updates_hero_ready, readyCount)
        pausedCount > 0 -> stringResource(R.string.home_status_downloads_paused, pausedCount)
        failedCount > 0 -> stringResource(R.string.updates_hero_waiting, failedCount)
        else -> stringResource(R.string.home_all_up_to_date)
    }

    val shape = androidx.compose.foundation.shape.RoundedCornerShape(dev.wystore.ui.components.PanelRadius)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(focusedBorder = tvFocusBorder(shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent
        )
    ) {
        TvGlassPanel(tint = heroTint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(M3Theme.shapes.medium)
                        .background(iconColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            failedCount > 0 && activeTransferCount == 0 && readyCount == 0 -> Icons.Outlined.Warning
                            hasAttention -> Icons.Outlined.Refresh
                            else -> Icons.Outlined.CheckCircle
                        },
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = iconColor
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        headline,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        stringResource(R.string.home_background_checks),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hasAttention) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeTransferCount > 0) {
                            HubTag(
                                text = stringResource(R.string.home_status_downloads_active, activeTransferCount),
                                tint = activeColor,
                                leadingDot = true,
                                pulsing = true
                            )
                        }
                        if (readyCount > 0) {
                            HubTag(
                                text = stringResource(R.string.home_ready_to_install_count, readyCount),
                                tint = readyColor,
                                leadingDot = true
                            )
                        }
                        if (pausedCount > 0) {
                            HubTag(
                                text = stringResource(R.string.home_status_downloads_paused, pausedCount),
                                tint = pausedColor,
                                leadingDot = true
                            )
                        }
                        if (failedCount > 0 && activeTransferCount == 0 && readyCount == 0 && pausedCount == 0) {
                            HubTag(
                                text = stringResource(R.string.updates_hero_waiting, failedCount),
                                tint = failedColor,
                                leadingDot = true
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * D-pad-focusable pill chip matching Wy Hub's segmented pills for TV search source filters and
 * Apps installer filters.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    val selectedFocusBorder = Border(
        border = BorderStroke(3.dp, MaterialTheme.colorScheme.onBackground),
        inset = 0.dp,
        shape = shape
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 40.dp)
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = if (selected) {
            ClickableSurfaceDefaults.border(focusedBorder = selectedFocusBorder)
        } else {
            tvCardBorder(shape)
        },
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
            focusedContainerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            focusedContentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Shared TV live transfer progress block showing the resolved status/pause reason, smooth capsule
 * progress bar, speed + ETA metadata, and explicit pause guidance when paused.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvTransferStatusBlock(
    status: StatusMessage,
    progress: Float?,
    downloadProgress: DownloadProgress?,
    fallbackTransferInfo: String?,
    pauseReason: QueuePauseReason?,
    modifier: Modifier = Modifier,
    showStatusLine: Boolean = true
) {
    val context = LocalContext.current
    val resolvedPauseReason = if (status.code == StatusCode.PAUSED) {
        pauseReason ?: status.args[StatusMessage.ARG_PAUSE_REASON]
            ?.let { raw -> QueuePauseReason.entries.firstOrNull { it.name == raw } }
            ?: QueuePauseReason.USER
    } else {
        null
    }
    val transferLine = downloadProgress?.takeIf { it.totalBytes > 0 }?.let { dp ->
        val speed = dp.bytesPerSecond.takeIf { it > 0 }?.let { formatSpeed(it) }
        val eta = dp.etaSeconds?.let { stringResource(R.string.progress_eta, formatDuration(it)) }
        TvTransferMetaPolicy.format(
            downloaded = formatSize(dp.downloadedBytes),
            total = formatSize(dp.totalBytes),
            speed = speed,
            eta = eta
        )
    } ?: fallbackTransferInfo
    val showBar = TransferVisualPolicy.showsBar(status.code, progress, transferLine) ||
        status.code == StatusCode.PAUSED ||
        status.code == StatusCode.QUEUED ||
        status.code == StatusCode.INSTALLING

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showStatusLine) {
            val statusText = StatusTextResolver.resolve(context, status)
            val statusColor = StatusTones.of(status.code).color()
                ?: MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = statusColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showBar) {
            val effectiveProgress = progress ?: downloadProgress?.takeIf { it.totalBytes > 0 }?.fraction
            TransferProgress(
                progress = effectiveProgress,
                transferInfo = if (status.code == StatusCode.PAUSED) {
                    downloadProgress?.takeIf { it.totalBytes > 0 }?.let { dp ->
                        TvTransferMetaPolicy.format(
                            downloaded = formatSize(dp.downloadedBytes),
                            total = formatSize(dp.totalBytes)
                        )
                    }
                } else {
                    transferLine
                },
                paused = status.code == StatusCode.PAUSED,
                pauseReason = resolvedPauseReason,
                visualMode = TransferVisualPolicy.modeFor(status.code, resolvedPauseReason)
            )
        }
        if (resolvedPauseReason != null) {
            Text(
                text = stringResource(tvPauseHintRes(resolvedPauseReason)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun tvPauseHintRes(reason: QueuePauseReason): Int = when (reason) {
    QueuePauseReason.USER -> R.string.updates_v2_pause_hint_user
    QueuePauseReason.WAITING_WIFI -> R.string.updates_v2_pause_hint_wifi
    QueuePauseReason.WAITING_NETWORK -> R.string.updates_v2_pause_hint_network
    QueuePauseReason.METERED_NETWORK -> R.string.updates_v2_pause_hint_metered
}

/** Resolves the status message for an [InstallQueueItem] when no [PackageUiState] reducer output is present. */
internal fun queueItemStatusMessage(item: InstallQueueItem, resources: android.content.res.Resources): StatusMessage = when (item.status) {
    InstallQueueStatus.DOWNLOADING -> StatusMessage(
        StatusCode.DOWNLOADING,
        item.progress?.let { progress ->
            mapOf(
                "percent" to "${(progress.fraction * 100).toInt()}",
                "downloaded" to formatSize(resources, progress.downloadedBytes),
                "total" to formatSize(resources, progress.totalBytes)
            )
        } ?: emptyMap()
    )
    InstallQueueStatus.PAUSED -> {
        val reason = item.pauseReason ?: QueuePauseReasonPolicy.decode(item.detail)
        StatusMessage(StatusCode.PAUSED, mapOf(StatusMessage.ARG_PAUSE_REASON to reason.name))
    }
    InstallQueueStatus.VERIFYING -> StatusMessage(StatusCode.VERIFYING)
    InstallQueueStatus.INSTALLING -> StatusMessage(
        if (item.awaitingConfirmation) StatusCode.AWAITING_USER_CONFIRMATION else StatusCode.INSTALLING
    )
    InstallQueueStatus.READY -> StatusMessage(StatusCode.READY_TO_INSTALL)
    InstallQueueStatus.RESOLVING, InstallQueueStatus.QUEUED -> StatusMessage(StatusCode.QUEUED)
    InstallQueueStatus.FAILED -> StatusMessage(
        dev.wystore.ui.components.FailureStatusPolicy.statusFor(item.errorCode, item.detail),
        buildMap {
            item.errorCode?.let { put(StatusMessage.ARG_ERROR_CODE, it.name) }
            item.detail
                ?.takeIf { name -> dev.wystore.data.VerificationError.entries.any { it.name == name } }
                ?.let { put(StatusMessage.ARG_VERIFICATION_ERROR, it) }
        }
    )
    InstallQueueStatus.CANCELED -> StatusMessage(StatusCode.CANCELLED)
    InstallQueueStatus.COMPLETE -> StatusMessage(StatusCode.INSTALLED)
}

/** The label of the one button that moves a package forward, or null when there is none. */
@Composable
fun tvPrimaryLabel(action: PrimaryAction): String? = when (action) {
    PrimaryAction.Install -> stringResource(R.string.common_install)
    PrimaryAction.Update -> stringResource(R.string.common_update)
    PrimaryAction.Resume -> stringResource(R.string.common_resume)
    PrimaryAction.Retry -> stringResource(R.string.common_retry)
    PrimaryAction.ConfirmSource -> stringResource(R.string.unverified_source_confirm)
    PrimaryAction.DownloadNow -> stringResource(R.string.queue_download_now)
    PrimaryAction.Open -> stringResource(R.string.common_open)
    PrimaryAction.Pause -> stringResource(R.string.common_pause)
    PrimaryAction.Installing -> stringResource(R.string.common_installing)
    PrimaryAction.None -> null
}

/** The filled button for the step the user is expected to take. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null
) {
    val shape = M3Theme.shapes.extraLarge
    Button(
        onClick = onClick,
        // As wide as the phone's main button reads: a short word like "Install" made a small pill
        // that was easy to miss on a wide screen.
        modifier = modifier.tvPointerClick(enabled, onClick),
        enabled = enabled,
        shape = ButtonDefaults.shape(shape),
        colors = ButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary
        ),
        border = ButtonDefaults.border(focusedBorder = tvFocusBorder(shape).copy(
            border = BorderStroke(3.dp, MaterialTheme.colorScheme.onBackground)
        )),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.widthIn(min = 112.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ButtonContent(text, icon)
        }
    }
}

/** The tonal button for everything beside the main step, as on the phone. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null
) {
    val shape = M3Theme.shapes.extraLarge
    Button(
        onClick = onClick,
        modifier = modifier.tvPointerClick(enabled, onClick),
        enabled = enabled,
        shape = ButtonDefaults.shape(shape),
        colors = ButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            focusedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            focusedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        border = ButtonDefaults.border(focusedBorder = tvFocusBorder(shape)),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
    ) {
        ButtonContent(text, icon)
    }
}

/**
 * A round button that is only an icon, for an action every TV user recognises by its picture -
 * the microphone. [label] is still read out by TalkBack.
 *
 * A clickable surface rather than a Button: a Button lays its content out in a row with its own
 * minimum size and padding, which pushed the icon off the centre of the circle.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvIconButton(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = androidx.compose.foundation.shape.CircleShape
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(56.dp)
            .tvPointerClick(onClick = onClick)
            .semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        border = tvCardBorder(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun ButtonContent(text: String, icon: Painter?) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
fun rememberIconPainter(vector: ImageVector): Painter = rememberVectorPainter(vector)

/** What a screen shows instead of an empty list, laid out like the phone's empty state. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = M3Theme.shapes.large,
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = tvPanelBorder()
    ) {
        Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(24.dp))
                TvSecondaryButton(actionLabel, onAction)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvMessageBanner(text: String, modifier: Modifier = Modifier) {
    Box(modifier.padding(32.dp)) {
        Surface(
            shape = M3Theme.shapes.large,
            colors = SurfaceDefaults.colors(
                containerColor = M3Theme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Text(text, modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun TvVerticalGap() = Spacer(Modifier.height(28.dp))

/**
 * Scrolls only as far as it takes to show what got the focus, and not at all when it is already
 * on screen.
 *
 * On a TV, Compose brings the focused element to about a third of the way down the list. That
 * suits Home's rows; on an app page it scrolled the page as soon as its first button took the
 * focus, and the name and icon slid up under the menu.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
object TvMinimalBringIntoViewSpec : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        // A little room past the element, so it does not end flush against the screen edge where a
        // TV may cut it off - never so much that an element taller than the rest would not fit.
        val margin = minOf(containerSize * 0.08f, ((containerSize - size) / 2f).coerceAtLeast(0f))
        return when {
            offset >= 0f && trailing <= containerSize -> 0f
            // Larger than the viewport and already covering it: leave it where it is.
            offset < 0f && trailing > containerSize -> 0f
            kotlin.math.abs(offset) < kotlin.math.abs(trailing - containerSize) -> offset - margin
            else -> trailing - containerSize + margin
        }
    }
}
