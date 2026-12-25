@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.wystore.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.R
import dev.wystore.localization.StatusTextResolver
import dev.wystore.updates.QueuePauseReason

/**
 * One app in a list.
 *
 * The action sits on the same line as the name, the way a store row reads, instead of on a row of
 * its own underneath: the card used to be twice as tall as its content and every list looked like
 * a stack of forms. Progress and the secondary action only take space when they exist.
 */
@Composable
fun AppRow(
    state: PackageUiState,
    onRowClick: () -> Unit,
    onPrimaryActionClick: () -> Unit,
    onSecondaryActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /**
     * The source every row of the list comes from, when the list is one source's. Its badge then
     * says nothing the section title has not: "Popular on RuStore" put "RuStore" on every row.
     */
    implicitSource: String? = null,
    /** Shows the source's notes for the version it offers; the row only offers it when given. */
    onWhatsNew: (() -> Unit)? = null,
    /**
     * Where the row stands in a group, when the list is drawn as one panel of rows the Wy Hub way;
     * null for a card of its own.
     */
    groupPosition: GroupPosition? = null
) {
    val described = modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) {
            contentDescription = "${state.label}, ${state.versionName.orEmpty()}, ${state.status.code}"
        }
    if (groupPosition != null) {
        HubGroupRow(position = groupPosition, modifier = described, onClick = onRowClick) {
            AppGroupRowContent(state, onPrimaryActionClick, onSecondaryActionClick, implicitSource, onWhatsNew)
        }
    } else {
        WyCard(modifier = described, onClick = onRowClick) {
            AppRowContent(state, onPrimaryActionClick, onSecondaryActionClick, implicitSource, onWhatsNew)
        }
    }
}

@Composable
private fun AppRowContent(
    state: PackageUiState,
    onPrimaryActionClick: () -> Unit,
    onSecondaryActionClick: (() -> Unit)?,
    implicitSource: String?,
    onWhatsNew: (() -> Unit)?
) {
    run {
        Column(
            modifier = Modifier
                .padding(if (LocalCompactLayout.current) 9.dp else 14.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top
                ) {
                    AppIcon(
                        model = state.iconUrl,
                        contentDescription = null,
                        size = 48.dp,
                        fallbackPackageName = state.packageName
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        // Two lines: catalogue names run long ("VK Видео: кино, сериалы, ТВ...") and one
                        // line cut every one of them after the first word or two.
                        Text(
                            text = state.label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val version = shortVersionName(state.versionName)
                        val shownSource = state.sourceProvenance
                            ?.takeUnless { implicitSource != null && it.equals(implicitSource, ignoreCase = true) }
                        if (version != null || shownSource != null || state.availableSources.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // The catalogue does not state a version for every app, and a lone dash
                            // in front of the badge says nothing worth a line.
                            version?.let { version ->
                                Text(
                                    text = version,
                                    // A long version string used to claim the whole line and squeeze
                                    // the source badge down to nothing: the badge is a word, the
                                    // version is the part that can be cut.
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            state.availableSources.filter { it.name != state.sourceProvenance }.forEach { SourceLabel(it) }
                            shownSource?.let { source ->
                                // The reducer carries the raw enum name; the card shows the name the
                                // source actually goes by.
                                SourceLabel(text = sourceDisplayName(source))
                            }
                        }
                        // A catalogue row says what a store listing says - rating and section. The
                        // package name stays for rows the catalogue knows nothing about.
                        val listing = listingLine(state.rating, state.category)
                        Text(
                            text = listing.ifEmpty { state.packageName },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.primaryAction != PrimaryAction.None) {
                    Spacer(Modifier.width(10.dp))
                    AnimatedPrimaryActionButton(
                        action = state.primaryAction,
                        onClick = onPrimaryActionClick
                    )
                }
            }

            // What is happening to this app, in words. Keyed on status code + pause reason so live
            // percent ticks update in place while state transitions animate smoothly.
            val statusReported = state.status.code in REPORTED_STATES
            val statusText = if (statusReported) StatusTextResolver.resolve(LocalContext.current, state.status) else null
            AnimatedContent(
                targetState = if (statusReported) StatusTransitionKey(state.status.code, state.pauseReason) else null,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                },
                label = "appRowStatusLine"
            ) { statusKey ->
                if (statusKey != null && statusText != null) {
                    val tint = statusTint(statusKey.code, statusKey.pauseReason)
                        ?: MaterialTheme.colorScheme.onSurfaceVariant
                    val showDot = TransferVisualPolicy.showsStatusDot(statusKey.code)
                    val pulsing = TransferVisualPolicy.isPulsingStatus(statusKey.code)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showDot) {
                            StatusIndicatorDot(color = tint, pulsing = pulsing)
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = tint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Same for a row: until the download reports a size there is no fraction to draw,
            // and the row showed a percentage that never moved.
            if (TransferVisualPolicy.showsBar(state.status.code, state.progress, state.transferInfo)) {
                TransferProgress(
                    progress = state.progress,
                    transferInfo = state.transferInfo,
                    paused = state.status.code == StatusCode.PAUSED,
                    pauseReason = state.pauseReason,
                    visualMode = TransferVisualPolicy.modeFor(state.status.code, state.pauseReason)
                )
            }

            val secondaryClick = onSecondaryActionClick?.takeIf {
                state.secondaryAction != null && state.secondaryAction != SecondaryAction.None
            }
            if (secondaryClick != null || onWhatsNew != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    // Quiet, like the secondary action beside it: the row's own button is the step to
                    // take, this only answers what the version on offer brings.
                    onWhatsNew?.let { showNotes ->
                        HubTextAction(
                            onClick = showNotes,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 40.dp),
                            // Grey: in the accent it was the brightest thing on every accepted row.
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) { Text(stringResource(R.string.details_changelog)) }
                    }
                    if (secondaryClick != null) HubTextAction(
                        onClick = secondaryClick,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    ) {
                        Text(
                            when (state.secondaryAction) {
                                SecondaryAction.Cancel -> stringResource(R.string.common_cancel)
                                SecondaryAction.Retry -> stringResource(R.string.common_retry)
                                SecondaryAction.CheckUpdate -> stringResource(R.string.common_check)
                                SecondaryAction.None, null -> ""
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * A row as one line of a Wy Hub group: icon, name, one grey line under it, and the action at the
 * right. The card version stacks a version chip, a listing line and a strip of extra buttons, which
 * inside a panel of a hundred rows made each one three times the height of the concept's.
 */
@Composable
private fun AppGroupRowContent(
    state: PackageUiState,
    onPrimaryActionClick: () -> Unit,
    onSecondaryActionClick: (() -> Unit)?,
    implicitSource: String?,
    onWhatsNew: (() -> Unit)?
) {
    val compact = LocalCompactLayout.current
    val reported = state.status.code in REPORTED_STATES
    val failure = state.status.code in FAILURE_STATES
    val statusText = if (reported && !failure) StatusTextResolver.resolve(LocalContext.current, state.status) else null
    val secondaryClick = onSecondaryActionClick?.takeIf {
        state.secondaryAction != null && state.secondaryAction != SecondaryAction.None
    }

    Column(
        Modifier
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 5.dp else 9.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top
            ) {
                AppIcon(
                    model = state.iconUrl,
                    contentDescription = null,
                    size = 44.dp,
                    fallbackPackageName = state.packageName
                )
                Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)) {
                    // Up to two lines: catalogue names run long, and on a compact phone one line left
                    // "VK Муз..." of them.
                    Text(
                        state.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val source = state.sourceProvenance
                        ?.takeUnless { implicitSource != null && it.equals(implicitSource, ignoreCase = true) }
                        ?.let { sourceDisplayName(it) }
                    val version = shortVersionName(state.versionName)
                    val category = state.category?.let { slug ->
                        CategoryLabels.stringRes(slug)?.let { stringResource(it) } ?: CategoryLabels.humanize(slug)
                    }
                    // A catalogue row is told by its rating and section, an installed one by its
                    // version; with both, the section was cut down to "Развлече...".
                    val shownVersion = version.takeIf { state.rating == null && category == null }
                    // Facts in faint tags, the rating as plain text beside them: a line of grey words
                    // separated by dots was hard to take in at a glance.
                    if (shownVersion != null || source != null || category != null || state.rating != null) androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        shownVersion?.let { HubTag(it, Modifier.weight(1f, fill = false)) }
                        source?.let { HubTag(it, tint = sourceTint(it)) }
                        state.availableSources.filter { it.name != state.sourceProvenance }.forEach { SourceLabel(it) }
                        state.rating?.let {
                            Text(
                                "★ " + String.format(java.util.Locale.getDefault(), "%.1f", it),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        category?.let { HubTag(it, Modifier.weight(1f, fill = false)) }
                    } else Text(
                        state.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Quiet: an icon in the grey of the text beside it, the way the concept keeps
            // secondary actions out of the row's way.
            onWhatsNew?.let { showNotes ->
                WyIconButton(onClick = showNotes) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.details_changelog),
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (state.primaryAction != PrimaryAction.None) {
                Spacer(Modifier.width(6.dp))
                AnimatedPrimaryActionButton(action = state.primaryAction, onClick = onPrimaryActionClick)
            }
        }
        // Full-width status + optional secondary action below the header row so transfer statuses
        // ("Скачивание 42% (18.4 МБ/43.2 МБ)", "Пауза: мобильная сеть", "Проверка пакета…") never
        // clip beside a wide primary button on compact 393dp @ 1.15x screens.
        if (statusText != null || secondaryClick != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedContent(
                    targetState = if (statusText != null) StatusTransitionKey(state.status.code, state.pauseReason) else null,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    },
                    modifier = Modifier.weight(1f),
                    label = "appGroupRowStatusTag"
                ) { statusKey ->
                    if (statusKey != null && statusText != null) {
                        HubTag(
                            text = statusText,
                            tint = statusTint(statusKey.code, statusKey.pauseReason),
                            leadingDot = TransferVisualPolicy.showsStatusDot(statusKey.code),
                            pulsing = TransferVisualPolicy.isPulsingStatus(statusKey.code)
                        )
                    }
                }
                if (secondaryClick != null) {
                    HubTextAction(
                        onClick = secondaryClick,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                    ) {
                        Text(
                            when (state.secondaryAction) {
                                SecondaryAction.Cancel -> stringResource(R.string.common_cancel)
                                SecondaryAction.Retry -> stringResource(R.string.common_retry)
                                SecondaryAction.CheckUpdate -> stringResource(R.string.common_check)
                                SecondaryAction.None, null -> ""
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (state.status.code in FAILURE_STATES) {
            Text(
                text = StatusTextResolver.resolve(LocalContext.current, state.status),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (TransferVisualPolicy.showsBar(state.status.code, state.progress, state.transferInfo)) {
            TransferProgress(
                progress = state.progress,
                transferInfo = state.transferInfo,
                paused = state.status.code == StatusCode.PAUSED,
                pauseReason = state.pauseReason,
                visualMode = TransferVisualPolicy.modeFor(state.status.code, state.pauseReason)
            )
        }
    }
}

/**
 * What a store listing says under the name: rating and section, "★ 4,7 · Финансы". Empty when the
 * catalogue states neither. Shared by every list that shows a catalogue app, so Home and Search
 * stop describing the same app in two different ways.
 */
@Composable
fun listingLine(rating: Double?, categorySlug: String?): String {
    val category = categorySlug?.let { slug ->
        CategoryLabels.stringRes(slug)?.let { stringResource(it) } ?: CategoryLabels.humanize(slug)
    }
    return listOfNotNull(
        rating?.let { "★ " + String.format(java.util.Locale.getDefault(), "%.1f", it) },
        category
    ).joinToString(" · ")
}

/**
 * The one action a row offers. Filled for the step the user is expected to take, tonal for the
 * ones that merely acknowledge a state the app is already in.
 *
 * Install is outlined: a catalogue list is a column of apps that are not installed, and a filled
 * button on every one of them made ten identical bright buttons in a row, pushed the names onto
 * two lines and left nothing to tell the update waiting for the user from an offer.
 */
@Composable
private fun PrimaryActionButton(action: PrimaryAction, onClick: () -> Unit) {
    val contentPadding = rowButtonPadding()
    val narrow = isNarrowScreen()
    val interactionSource = remember { MutableInteractionSource() }
    val sizing = Modifier
        .defaultMinSize(minWidth = if (narrow) 68.dp else 76.dp, minHeight = 40.dp)
        .wyPressableScale(interactionSource, pressedScale = 0.96f, enabled = action != PrimaryAction.Installing)
    when (action) {
        PrimaryAction.Install -> OutlinedButton(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_install),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Update -> Button(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_update),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Resume -> Button(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_resume),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Retry -> Button(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_retry),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.ConfirmSource -> Button(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.unverified_source_confirm),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.DownloadNow -> Button(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.queue_download_now),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Open -> FilledTonalButton(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_open),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Pause -> FilledTonalButton(
            onClick = onClick,
            modifier = sizing,
            interactionSource = interactionSource,
            contentPadding = contentPadding
        ) {
            Text(
                stringResource(R.string.common_pause),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.Installing -> FilledTonalButton(
            onClick = {},
            modifier = sizing,
            enabled = false,
            contentPadding = contentPadding
        ) {
            WySpinner(size = 14.dp, strokeWidth = 2.dp)
            Spacer(Modifier.width(if (narrow) 6.dp else 8.dp))
            Text(
                stringResource(R.string.common_installing),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        PrimaryAction.None -> Unit
    }
}

@Composable
private fun AnimatedPrimaryActionButton(action: PrimaryAction, onClick: () -> Unit) {
    AnimatedContent(
        targetState = action,
        transitionSpec = {
            (fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180))) togetherWith
                fadeOut(tween(120))
        },
        label = "primaryActionButton"
    ) { currentAction ->
        PrimaryActionButton(action = currentAction, onClick = onClick)
    }
}

@Composable
private fun StatusIndicatorDot(color: Color, pulsing: Boolean) {
    val isLifecycleStarted = rememberIsLifecycleStarted()
    val breathe = remember { WyMotionPolicy.breatheAlphaRange() }
    val alpha = if (pulsing && isLifecycleStarted) {
        val transition = rememberInfiniteTransition(label = "statusDotPulse")
        val animated by transition.animateFloat(
            initialValue = breathe.minAlpha,
            targetValue = breathe.maxAlpha,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = breathe.durationMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "statusDotPulseAlpha"
        )
        animated
    } else {
        0.9f
    }
    Box(
        modifier = Modifier
            .size(6.dp)
            .background(color.copy(alpha = alpha), CircleShape)
    )
}

@Composable
private fun statusTint(code: StatusCode, pauseReason: QueuePauseReason?): Color? = when {
    code == StatusCode.PAUSED && pauseReason != null && pauseReason != QueuePauseReason.USER ->
        StatusTone.ASKING.color()
    else -> StatusTones.of(code).color()
}

private data class StatusTransitionKey(
    val code: StatusCode,
    val pauseReason: QueuePauseReason?
)

/**
 * States worth a line of their own. "Installed" and the idle states say nothing the row does not
 * already show through its action button.
 */
private val REPORTED_STATES = setOf(
    StatusCode.CHECKING,
    StatusCode.QUEUED,
    StatusCode.DOWNLOADING,
    StatusCode.PAUSED,
    StatusCode.VERIFYING,
    StatusCode.READY_TO_INSTALL,
    StatusCode.AWAITING_UNKNOWN_SOURCES_PERMISSION,
    StatusCode.AWAITING_USER_CONFIRMATION,
    StatusCode.INSTALLING,
    StatusCode.FAILED_NETWORK,
    StatusCode.FAILED_STORAGE,
    StatusCode.FAILED_SIGNATURE,
    StatusCode.FAILED_SOURCE_UNCONFIRMED,
    StatusCode.FAILED_GENERIC,
    StatusCode.CANCELLED
)

/** States that are a failure: told by a red sentence, not a tag. */
private val FAILURE_STATES = StatusCode.entries.filter { StatusTones.of(it) == StatusTone.FAILED }.toSet()
