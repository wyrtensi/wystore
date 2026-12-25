package dev.wystore.ui.tv

import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.color
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
 * Compact status overrides for narrow 148dp TV Home cards so badges fit cleanly without mid-word
 * ellipsis across locales and font scales, while full detail screens keep the full wording.
 */
object TvCardStatusPolicy {
    @androidx.annotation.StringRes
    fun compactStringRes(code: StatusCode): Int? = when (code) {
        StatusCode.INSTALLED -> R.string.tv_details_installed
        StatusCode.READY_TO_INSTALL -> R.string.tv_status_ready
        else -> null
    }
}

/**
 * A package's status as the TV words it. The shared text for an installed app, "Installed
 * successfully", reports an install that has just finished; on a TV card or page it describes any
 * app on the device, and on a card it was cut off mid-word.
 */
fun tvStatusText(context: android.content.Context, status: dev.wystore.ui.components.StatusMessage): String =
    if (status.code == StatusCode.INSTALLED) context.getString(R.string.tv_details_installed)
    else StatusTextResolver.resolve(context, status)

/** Concise status badge text sized for a narrow [TvAppCard]. */
fun tvCardStatusText(context: android.content.Context, status: dev.wystore.ui.components.StatusMessage): String =
    TvCardStatusPolicy.compactStringRes(status.code)?.let(context::getString)
        ?: StatusTextResolver.resolve(context, status)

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
 * phone uses for the same element. Refined 2.5dp ring stays unmistakable from across the room
 * without jarring visual weight.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun tvFocusBorder(shape: androidx.compose.ui.graphics.Shape = M3Theme.shapes.large): Border = Border(
    border = BorderStroke(TvFocusMotionPolicy.FOCUSED_BORDER_DP.dp, MaterialTheme.colorScheme.border),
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
            border = BorderStroke(TvFocusMotionPolicy.REST_BORDER_DP.dp, M3Theme.colorScheme.outlineVariant),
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
            border = BorderStroke(TvFocusMotionPolicy.REST_BORDER_DP.dp, M3Theme.colorScheme.outlineVariant),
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
    Border(border = BorderStroke(TvFocusMotionPolicy.REST_BORDER_DP.dp, M3Theme.colorScheme.outlineVariant), inset = 0.dp, shape = shape)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun tvFocusGlow(): Glow {
    val isDark = M3Theme.colorScheme.surface.luminance() < 0.5f
    return Glow(
        elevationColor = MaterialTheme.colorScheme.primary.copy(alpha = TvFocusMotionPolicy.glowAlpha(isDark)),
        elevation = TvFocusMotionPolicy.FOCUSED_GLOW_ELEVATION_DP.dp
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null
) {
    Column(modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            meta?.takeIf { it.isNotBlank() }?.let { note ->
                HubTag(text = note)
            }
        }
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
    val dark = M3Theme.colorScheme.surface.luminance() < 0.5f
    val resolvedContainer = container
        ?: tint?.copy(alpha = if (dark) 0.16f else 0.12f)
        ?: M3Theme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)
    val resolvedContent = content ?: tint ?: MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = text,
        color = resolvedContent,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(resolvedContainer)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    )
}

/**
 * One app in a row: icon, name, and either what is happening to it or where it comes from.
 *
 * Uses smooth animated focus border + subtle tonal lift + gentle spring scale strictly clipped to
 * the Wy Hub card geometry so moving across rows feels fluid and calm with zero harsh blinking.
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
    val status = state?.status?.takeIf { it.code in CARD_STATES }?.let { tvCardStatusText(context, it) }
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = M3Theme.shapes.large
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.CARD, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvAppCardScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (focused) {
            lerp(colors.surfaceContainerHigh, colors.primary, if (isDark) 0.08f else 0.05f)
        } else {
            colors.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvAppCardBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.outlineVariant,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvAppCardBorderColor"
    )
    val borderWidth by animateDpAsState(
        targetValue = TvFocusMotionPolicy.borderWidthDp(focused).dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvAppCardBorderWidth"
    )

    Card(
        onClick = onClick,
        modifier = modifier
            .width(TvCardWidth)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick)
            .semantics { contentDescription = listOfNotNull(app.name, status).joinToString(", ") },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape),
            focusedBorder = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape)
        ),
        glow = CardDefaults.glow(focusedGlow = tvFocusGlow()),
        colors = CardDefaults.colors(
            containerColor = containerColor,
            contentColor = colors.onSurface,
            focusedContainerColor = containerColor,
            focusedContentColor = colors.onSurface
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
                    size = 54.dp,
                    fallbackPackageName = app.packageName
                )
                app.rating?.takeIf { it > 0.0 }?.let { rating ->
                    HubTag(
                        text = "★ " + String.format(dev.wystore.ui.components.activeLocale(), "%.1f", rating),
                        tint = StatusTone.PAUSED.color()
                    )
                }
            }
            // Three lines, as the phone's rows have: every card keeps room for three so row bottoms
            // line up cleanly across the rail.
            Text(
                text = app.name.ifBlank { app.packageName },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 3,
                minLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (status != null) {
                val statusCode = state?.status?.code
                val statusToneColor = statusCode?.let { StatusTones.of(it).color() }
                HubTag(
                    text = status,
                    tint = statusToneColor,
                    leadingDot = statusCode != null && TransferVisualPolicy.showsStatusDot(statusCode)
                )
            } else if (forPhone) {
                TvBadge(
                    stringResource(R.string.tv_badge_phone),
                    container = colors.tertiaryContainer,
                    content = colors.onTertiaryContainer
                )
            } else {
                // A slug since the catalogue's sections were turned into slugs; translate it to the
                // active interface language.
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

    val shape = RoundedCornerShape(dev.wystore.ui.components.PanelRadius)
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.HERO_PANEL, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvUpdateHeroScale"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent
        )
    ) {
        TvGlassPanel(
            tint = heroTint,
            focused = focused,
            focusBorderColor = M3Theme.colorScheme.primary
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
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
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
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
                                leadingDot = true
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
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (focused) M3Theme.colorScheme.primary.copy(alpha = 0.20f)
                            else M3Theme.colorScheme.secondaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (focused) M3Theme.colorScheme.primary else M3Theme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

/**
 * D-pad-focusable pill chip matching Wy Hub's segmented pills (`HubChoiceChip`) for TV search
 * source filters, source selection, and Apps installer filters.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.PILL, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvFilterChipScale"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> colors.primary
            focused -> lerp(colors.surfaceContainerHigh, colors.primary, if (isDark) 0.12f else 0.08f)
            else -> colors.secondaryContainer
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvFilterChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> colors.onPrimary
            focused -> colors.onSurface
            else -> colors.onSecondaryContainer
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvFilterChipFg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            focused && selected -> colors.onBackground
            focused -> colors.primary
            selected -> Color.Transparent
            else -> colors.outlineVariant
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvFilterChipBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = TvFocusMotionPolicy.borderWidthDp(focused, hasRestBorder = !selected).dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvFilterChipBorderWidth"
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = if (borderWidth > 0.dp) Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(TvFocusMotionPolicy.FOCUSED_BORDER_DP.dp, borderColor), inset = 0.dp, shape = shape)
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = containerColor,
            focusedContentColor = contentColor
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

/** The filled pill button for the step the user is expected to take. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null
) {
    val colors = M3Theme.colorScheme
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.BUTTON, focused && enabled),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvPrimaryButtonScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused && enabled) colors.onBackground else Color.Transparent,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvPrimaryButtonBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused && enabled) TvFocusMotionPolicy.FOCUSED_BORDER_DP.dp else 0.dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvPrimaryButtonBorderWidth"
    )
    Button(
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(enabled, onClick),
        enabled = enabled,
        shape = ButtonDefaults.shape(shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary
        ),
        border = ButtonDefaults.border(
            border = if (borderWidth > 0.dp) Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(TvFocusMotionPolicy.FOCUSED_BORDER_DP.dp, borderColor), inset = 0.dp, shape = shape)
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.widthIn(min = 104.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ButtonContent(text, icon)
        }
    }
}

/** The tonal pill button for everything beside the main step, matching the phone's Hub pills. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.BUTTON, focused && enabled),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvSecondaryButtonScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (focused && enabled) {
            lerp(colors.surfaceContainerHigh, colors.primary, if (isDark) 0.12f else 0.08f)
        } else {
            colors.secondaryContainer
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvSecondaryButtonBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused && enabled) colors.primary else colors.outlineVariant,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvSecondaryButtonBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = TvFocusMotionPolicy.borderWidthDp(focused && enabled).dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvSecondaryButtonBorderWidth"
    )
    Button(
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(enabled, onClick),
        enabled = enabled,
        shape = ButtonDefaults.shape(shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = containerColor,
            contentColor = colors.onSecondaryContainer,
            focusedContainerColor = containerColor,
            focusedContentColor = colors.onSurface
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape),
            focusedBorder = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape)
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
    ) {
        ButtonContent(text, icon)
    }
}

/**
 * A round button that is only an icon, matching the phone's `HubRoundIconButton` with smooth
 * shape-clipped focus color and scale animation.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvIconButton(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = M3Theme.colorScheme
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.PILL, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvIconButtonScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.secondaryContainer,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvIconButtonBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (focused) colors.onPrimary else colors.onSecondaryContainer,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvIconButtonFg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.onBackground else colors.outlineVariant,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvIconButtonBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = TvFocusMotionPolicy.borderWidthDp(focused).dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvIconButtonBorderWidth"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick)
            .semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape),
            focusedBorder = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape)
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = containerColor,
            focusedContentColor = contentColor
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
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun rememberIconPainter(vector: ImageVector): Painter = rememberVectorPainter(vector)

/** What a screen shows instead of an empty list, laid out like the phone's Hub empty state. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector = Icons.Outlined.Info
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = M3Theme.shapes.large,
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = tvPanelBorder()
    ) {
        Row(
            Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(M3Theme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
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
            shape = CircleShape,
            colors = SurfaceDefaults.colors(
                containerColor = M3Theme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = tvPanelBorder(CircleShape)
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
