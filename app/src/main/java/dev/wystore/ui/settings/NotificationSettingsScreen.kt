package dev.wystore.ui.settings

import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.fadingTopEdge
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.foundation.clickable
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.switchRow
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.wystore.R
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.background.NotificationCoordinator
import dev.wystore.data.StoreSettings
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.SectionSpacing
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    settings: StoreSettings,
    onUpdateSettings: (StoreSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSetUpdateNotificationSoundEnabled: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            // The concept's page header: a round back button, where the page belongs as the
            // accent line, the title in plain weight.
            HubPageHeader(
                title = stringResource(R.string.settings_hub_notifications_title),
                eyebrow = stringResource(R.string.settings_title),
                onBack = onBack
            )
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding()).fadingTopEdge()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenPadding, end = ScreenPadding, top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp, bottom = 28.dp + LocalBottomBarInset.current),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing)
        ) {
            Text(
                stringResource(R.string.notifications_policy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = stringResource(R.string.notifications_categories_title))
                WyCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        CategoryRow(
                            title = stringResource(R.string.notifications_ready_title),
                            subtitle = stringResource(R.string.notifications_ready_subtitle),
                            checked = settings.readyNotificationsEnabled,
                            onChange = { onUpdateSettings(settings.copy(readyNotificationsEnabled = it)) }
                        )
                        WyDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        CategoryRow(
                            title = stringResource(R.string.notifications_sound_title),
                            subtitle = stringResource(R.string.notifications_sound_subtitle),
                            checked = settings.updateNotificationSoundEnabled,
                            onChange = { enabled ->
                                if (onSetUpdateNotificationSoundEnabled != null) {
                                    onSetUpdateNotificationSoundEnabled(enabled)
                                } else {
                                    onUpdateSettings(settings.copy(updateNotificationSoundEnabled = enabled))
                                }
                            }
                        )
                        WyDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        CategoryRow(
                            title = stringResource(R.string.notifications_errors_title),
                            subtitle = stringResource(R.string.notifications_errors_subtitle),
                            checked = settings.errorNotificationsEnabled,
                            onChange = { onUpdateSettings(settings.copy(errorNotificationsEnabled = it)) }
                        )
                        WyDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        CategoryRow(
                            title = stringResource(R.string.notifications_summary_title),
                            subtitle = stringResource(R.string.notifications_summary_subtitle),
                            checked = settings.checkSummaryNotificationsEnabled,
                            onChange = { onUpdateSettings(settings.copy(checkSummaryNotificationsEnabled = it)) }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.notifications_quiet_title),
                    subtitle = stringResource(R.string.notifications_quiet_subtitle)
                )
                WyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .switchRow(settings.quietHoursEnabled) { onUpdateSettings(settings.copy(quietHoursEnabled = it)) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.notifications_quiet_title),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(checked = settings.quietHoursEnabled, onCheckedChange = null)
                        }
                        if (settings.quietHoursEnabled) {
                            HourPicker(
                                label = stringResource(R.string.notifications_quiet_from),
                                selected = settings.quietHoursStart,
                                onSelect = { onUpdateSettings(settings.copy(quietHoursStart = it)) }
                            )
                            HourPicker(
                                label = stringResource(R.string.notifications_quiet_to),
                                selected = settings.quietHoursEnd,
                                onSelect = { onUpdateSettings(settings.copy(quietHoursEnd = it)) }
                            )
                        }
                    }
                }
            }

            // Deep links into the system settings for each channel: importance, sound and vibration
            // belong to Android, and this is the only place a user can actually change them.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = stringResource(R.string.notifications_channel_links_title))
                WyCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        val channels = listOf(
                            NotificationCoordinator.CHANNEL_READY to R.string.notifications_channel_ready,
                            NotificationCoordinator.CHANNEL_READY_SOUND to R.string.channel_ready_sound,
                            NotificationCoordinator.CHANNEL_ERRORS to R.string.notifications_channel_errors,
                            NotificationCoordinator.CHANNEL_TRANSFERS to R.string.notifications_channel_transfers,
                            NotificationCoordinator.CHANNEL_CHECKS to R.string.notifications_channel_checks
                        )
                        channels.forEachIndexed { index, (channelId, labelRes) ->
                            if (index > 0) WyDivider(modifier = Modifier.padding(horizontal = 14.dp))
                            // Rows of a menu leading to the system's own screen, with the chevron that
                            // says so - not a column of buttons.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openChannelSettings(context, channelId) }
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun CategoryRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .switchRow(checked, onChange = onChange)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Hours as a scrolling rail: a 24-entry dropdown is worse to use than a row you can flick. */
@Composable
private fun HourPicker(label: String, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0))
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items((0..23).toList(), key = { it }) { hour ->
                HubChoiceChip(
                    selected = hour == selected,
                    onClick = { onSelect(hour) },
                    label = { Text(stringResource(R.string.notifications_hour_value, hour)) }
                )
            }
        }
    }
}

private fun openChannelSettings(context: android.content.Context, channelId: String) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
    runCatching { context.startActivity(intent) }
}
