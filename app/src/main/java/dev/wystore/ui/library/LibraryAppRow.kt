package dev.wystore.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.R
import dev.wystore.data.GooglePlayUpdatePolicy
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.PendingUpdate
import dev.wystore.isInFlight
import dev.wystore.localization.StatusTextResolver
import dev.wystore.ui.components.GooglePlayUpdateNotice
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.LocalCompactLayout
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.StatusTone
import dev.wystore.ui.components.StatusTones
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.color
import dev.wystore.ui.components.installerLabel
import dev.wystore.ui.components.installerShortLabel
import dev.wystore.ui.components.managedSourceLabel
import dev.wystore.ui.components.queueStatusLabel
import dev.wystore.ui.components.rememberChevronRotation
import dev.wystore.ui.components.rowButtonPadding
import dev.wystore.ui.components.shortVersionName
import dev.wystore.ui.components.sourceTint
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.updates.QueuePauseReason

/**
 * One installed app row in the Apps tab.
 *
 * Compact and scannable while collapsed: icon, title, version, source/installer tag, live
 * update/installing/paused badge, and primary action. Tapping expands management controls smoothly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryAppRow(
    app: InstalledApp,
    managed: ManagedApp?,
    pendingUpdate: PendingUpdate?,
    /** The queue's own row for this app, when an update or transfer is active or queued. */
    queueItem: InstallQueueItem?,
    onAdopt: (InstalledApp) -> Unit,
    onUpdateManaged: (ManagedApp) -> Unit,
    onRequestForce: (ManagedApp) -> Unit,
    onRemoveManaged: (InstalledApp) -> Unit,
    onUninstall: (InstalledApp) -> Unit,
    onCheck: (ManagedApp) -> Unit,
    onOpenDetails: (ManagedApp) -> Unit,
    onOpenStorePage: (String) -> Unit,
    onLaunch: (String) -> Unit,
    onInstallPending: (String) -> Unit,
    onDownloadUpdate: (String) -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    /** Null outside selection; otherwise whether this row is picked. */
    selected: Boolean? = null,
    /** RuStore has said it does not carry this package. */
    missingFromSource: Boolean = false,
    onToggleSelected: () -> Unit = {},
    onStartSelection: (() -> Unit)? = null,
    /** The source's notes for the version it offers, without opening the page. */
    onWhatsNew: (ManagedApp) -> Unit = {},
    /** Where the row stands in its group, which is drawn as one panel of rows. */
    position: GroupPosition = GroupPosition.SINGLE,
    showLastUpdated: Boolean = false,
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {}
) {
    val selectable = selected != null && managed == null
    val compact = LocalCompactLayout.current
    val availableQueue = queueItem?.takeIf {
        pendingUpdate == null && it.status == InstallQueueStatus.QUEUED
    }
    val inFlightQueue = queueItem?.takeIf { it.status.isInFlight }
    val pausedQueue = queueItem?.takeIf { pendingUpdate == null && it.status == InstallQueueStatus.PAUSED }

    HubGroupRow(
        position = position,
        modifier = modifier,
        highlighted = selected == true,
        onClick = { if (selectable) onToggleSelected() else onExpandedChange(!expanded) },
        onLongClick = onStartSelection
    ) {
        Column(
            Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 5.dp else 10.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top
                ) {
                    // 44.dp matches titleSmall (20.dp) + 4.dp gap + HubTag (20.dp) and stays on
                    // AppIcon's 0.27x corner radius so the icon aligns flush with title top and
                    // badge bottom.
                    val iconSize = 44.dp
                    val iconShape = RoundedCornerShape(iconSize * 0.27f)
                    val iconInteraction = remember { MutableInteractionSource() }
                    InstalledAppIcon(
                        app = app,
                        size = iconSize,
                        modifier = Modifier
                            .wyPressableScale(iconInteraction, pressedScale = 0.93f)
                            .clip(iconShape)
                            .clickable(
                                interactionSource = iconInteraction,
                                indication = LocalIndication.current,
                                onClick = { onOpenStorePage(app.packageName) }
                            )
                    )
                    Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HubTag(shortVersionName(app.versionName) ?: app.versionName)
                            if (managed?.source != null) {
                                SourceLabel(managed.source)
                            } else {
                                installerShortLabel(app).let {
                                    HubTag(it, tint = sourceTint(it))
                                }
                            }
                            when {
                                pendingUpdate != null -> HubTag(
                                    stringResource(R.string.library_v2_badge_update),
                                    tint = StatusTone.READY.color()
                                )
                                inFlightQueue != null -> HubTag(
                                    queueStatusLabel(inFlightQueue),
                                    tint = StatusTones.of(inFlightQueue.status, inFlightQueue.awaitingConfirmation).color()
                                )
                                pausedQueue != null -> HubTag(
                                    stringResource(
                                        StatusTextResolver.pausedStringRes(pausedQueue.pauseReason ?: QueuePauseReason.USER)
                                    ),
                                    tint = StatusTone.PAUSED.color()
                                )
                                availableQueue != null -> HubTag(
                                    stringResource(R.string.library_v2_badge_available),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (app.frozen) {
                                HubTag(
                                    stringResource(R.string.library_frozen_short),
                                    tint = StatusTone.PAUSED.color()
                                )
                            }
                            if (showLastUpdated && app.lastUpdateTime > 0L) {
                                LibraryDateFormatting.formatCompactDate(
                                    app.lastUpdateTime,
                                    locale = dev.wystore.ui.components.activeLocale()
                                )?.let { updated ->
                                    HubTag(updated)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                if (selectable) {
                    Checkbox(checked = selected == true, onCheckedChange = { onToggleSelected() })
                } else {
                    if (pendingUpdate != null) {
                        Button(
                            onClick = { onInstallPending(app.packageName) },
                            enabled = inFlightQueue?.status != InstallQueueStatus.INSTALLING,
                            contentPadding = rowButtonPadding()
                        ) {
                            Text(
                                stringResource(
                                    if (inFlightQueue?.status == InstallQueueStatus.INSTALLING) R.string.common_installing
                                    else R.string.common_update
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { onLaunch(app.packageName) },
                            contentPadding = rowButtonPadding()
                        ) {
                            Text(
                                stringResource(R.string.common_open),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(2.dp))
                    val chevronRotation = rememberChevronRotation(expanded)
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

            if (managed != null && GooglePlayUpdatePolicy.hasGooglePlayUpdate(managed, app)) {
                val paused = GooglePlayUpdatePolicy.isPaused(
                    managed, app, continueChecksAfterGooglePlayUpdate
                )
                if (paused || expanded) {
                    GooglePlayUpdateNotice(
                        managed, app, continueChecksAfterGooglePlayUpdate, onOpenUpdateSettings
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        stringResource(R.string.library_updated_at, formatLastUpdated(app.lastUpdateTime)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        stringResource(
                            if (app.updateOwnerPackageName.isNullOrBlank()) R.string.details_owner
                            else R.string.details_update_owner,
                            installerLabel(app)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (app.frozen) {
                        Text(
                            stringResource(R.string.library_frozen),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (managed != null) {
                        Text(
                            stringResource(
                                R.string.library_updates_from,
                                managed.githubRepository?.takeIf { managed.source == ManagedSource.GITHUB }
                                    ?.let { "GitHub · ${it.displayName}" }
                                    ?: managedSourceLabel(managed)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (missingFromSource && managed.source == ManagedSource.RUSTORE) {
                            val installedByUs = app.installerPackageName == LocalContext.current.packageName
                            Text(
                                stringResource(
                                    if (installedByUs) R.string.library_withdrawn_from_rustore
                                    else R.string.library_missing_from_rustore
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        WyDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.library_auto_update),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Switch(
                                checked = managed.autoUpdate,
                                onCheckedChange = { onUpdateManaged(managed.copy(autoUpdate = it)) }
                            )
                        }
                        if (GooglePlayUpdatePolicy.hasGooglePlayUpdate(managed, app)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.library_force_wystore),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Switch(
                                    checked = managed.forceWyStore,
                                    onCheckedChange = { enabled ->
                                        if (enabled) onRequestForce(managed)
                                        else onUpdateManaged(managed.copy(forceWyStore = false))
                                    }
                                )
                            }
                        }
                    }

                    if (availableQueue != null) {
                        Text(
                            if (availableQueue.versionName.isBlank()) {
                                stringResource(R.string.library_update_available)
                            } else {
                                stringResource(R.string.library_update_available_version, availableQueue.versionName)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    WyDivider()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (managed == null) {
                            RowAction(stringResource(R.string.dialog_adopt_confirm), accent = true) { onAdopt(app) }
                        } else {
                            RowAction(stringResource(R.string.library_open_page)) { onOpenDetails(managed) }
                            RowAction(stringResource(R.string.details_changelog)) { onWhatsNew(managed) }
                            if (availableQueue != null) {
                                RowAction(stringResource(R.string.common_update), accent = true) {
                                    onDownloadUpdate(availableQueue.id)
                                }
                            } else if (pendingUpdate == null) {
                                RowAction(stringResource(R.string.common_check)) { onCheck(managed) }
                            }
                            RowAction(stringResource(R.string.library_remove)) { onRemoveManaged(app) }
                        }
                        RowAction(stringResource(R.string.dialog_uninstall_confirm), destructive = true) {
                            onUninstall(app)
                        }
                    }
                }
            }
        }
    }
}

/** One of a row's actions: a small grey pill, the accent for the step offered, red for removal. */
@Composable
private fun RowAction(text: String, accent: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        modifier = Modifier
            .wyPressableScale(interactionSource, pressedScale = 0.96f)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        shape = shape,
        color = if (accent) colors.primary else colors.secondaryContainer,
        contentColor = when {
            accent -> colors.onPrimary
            destructive -> colors.error
            else -> colors.onSecondaryContainer
        }
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
