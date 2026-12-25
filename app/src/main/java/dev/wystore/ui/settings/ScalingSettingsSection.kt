package dev.wystore.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.R
import dev.wystore.data.StoreSettings
import dev.wystore.settings.LayoutDensity
import dev.wystore.settings.ScalingPreset
import dev.wystore.settings.UiScalePolicy
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubHeaderPill
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.LayoutDensityPolicy
import dev.wystore.ui.components.LocalCompactLayout
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.ui.theme.LocalSystemDensity
import dev.wystore.ui.theme.UiDensity
import kotlin.math.roundToInt

/**
 * Unified "Scale and density" panel for Appearance settings.
 *
 * Uses local draft slider values for an isolated live preview card so dragging sliders updates the
 * sample row smoothly without shifting the controls under the user's finger.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScalingSettingsSection(
    settings: StoreSettings,
    isTv: Boolean,
    onUpdateSettings: (StoreSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val committedUiPercent = settings.effectiveUiScalePercent()
    val committedTextPercent = settings.effectiveTextScalePercent()

    var draftUiPercent by remember(committedUiPercent) { mutableIntStateOf(committedUiPercent) }
    var draftTextPercent by remember(committedTextPercent) { mutableIntStateOf(committedTextPercent) }

    fun commitScaling(
        uiPercent: Int = draftUiPercent,
        textPercent: Int = draftTextPercent,
        density: LayoutDensity = settings.layoutDensity,
        uiScaleChanged: Boolean = false
    ) {
        val normalizedUi = UiScalePolicy.normalizeUiScalePercent(uiPercent, settings.uiScale)
        val normalizedText = UiScalePolicy.normalizeTextScalePercent(textPercent)
        draftUiPercent = normalizedUi
        draftTextPercent = normalizedText
        onUpdateSettings(
            settings.copy(
                uiScale = if (uiScaleChanged) UiScalePolicy.nearestLegacyScale(normalizedUi) else settings.uiScale,
                uiScalePercent = if (uiScaleChanged) normalizedUi else settings.uiScalePercent,
                textScalePercent = normalizedText,
                layoutDensity = density
            )
        )
    }

    val draftUiFactor = UiScalePolicy.uiScaleFactor(draftUiPercent)
    val draftTextFactor = UiScalePolicy.textScaleFactor(draftTextPercent)
    val activePreset = UiScalePolicy.matchingPreset(
        uiPercent = draftUiPercent,
        textPercent = draftTextPercent,
        density = settings.layoutDensity,
        ignoreDensity = isTv
    )
    val isDefault = UiScalePolicy.isDefault(
        uiPercent = draftUiPercent,
        textPercent = draftTextPercent,
        density = settings.layoutDensity,
        ignoreDensity = isTv
    )

    WyCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.appearance_scaling_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                AnimatedVisibility(visible = !isDefault) {
                    HubHeaderPill(
                        text = stringResource(R.string.appearance_scaling_reset),
                        onClick = {
                            commitScaling(
                                uiPercent = UiScalePolicy.UI_SCALE_DEFAULT,
                                textPercent = UiScalePolicy.TEXT_SCALE_DEFAULT,
                                density = if (isTv) settings.layoutDensity else LayoutDensity.AUTO,
                                uiScaleChanged = committedUiPercent != UiScalePolicy.UI_SCALE_DEFAULT ||
                                    settings.uiScalePercent != null
                            )
                        }
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    ScalingPreset.COMPACT to R.string.appearance_scaling_preset_compact,
                    ScalingPreset.STANDARD to R.string.appearance_scaling_preset_standard,
                    ScalingPreset.COMFORTABLE to R.string.appearance_scaling_preset_comfortable
                ).forEach { (preset, labelRes) ->
                    HubChoiceChip(
                        selected = activePreset == preset,
                        onClick = {
                            commitScaling(
                                uiPercent = preset.uiScalePercent,
                                textPercent = preset.textScalePercent,
                                density = if (isTv) settings.layoutDensity else preset.layoutDensity,
                                uiScaleChanged = preset.uiScalePercent != committedUiPercent
                            )
                        },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }

            ScalingPreviewBox(
                uiScaleFactor = draftUiFactor,
                textScaleFactor = draftTextFactor,
                layoutDensity = settings.layoutDensity,
                isTv = isTv
            )

            ScaleSliderControl(
                title = stringResource(R.string.appearance_scale_title),
                hint = stringResource(R.string.appearance_scaling_ui_hint),
                valuePercent = draftUiPercent,
                minPercent = UiScalePolicy.UI_SCALE_MIN_PERCENT,
                maxPercent = UiScalePolicy.UI_SCALE_MAX_PERCENT,
                stepPercent = UiScalePolicy.UI_SCALE_STEP,
                defaultPercent = UiScalePolicy.UI_SCALE_DEFAULT,
                decreaseContentDescription = stringResource(R.string.appearance_scaling_ui_decrease),
                increaseContentDescription = stringResource(R.string.appearance_scaling_ui_increase),
                onDraftChange = { raw ->
                    draftUiPercent = UiScalePolicy.normalizeUiScalePercent(raw, settings.uiScale)
                },
                onCommit = {
                    if (draftUiPercent != committedUiPercent) {
                        commitScaling(uiPercent = draftUiPercent, uiScaleChanged = true)
                    }
                },
                onStep = { target ->
                    commitScaling(uiPercent = target, uiScaleChanged = true)
                }
            )

            WyDivider()

            ScaleSliderControl(
                title = stringResource(R.string.appearance_scaling_text_title),
                hint = stringResource(R.string.appearance_scaling_text_hint),
                valuePercent = draftTextPercent,
                minPercent = UiScalePolicy.TEXT_SCALE_MIN_PERCENT,
                maxPercent = UiScalePolicy.TEXT_SCALE_MAX_PERCENT,
                stepPercent = UiScalePolicy.TEXT_SCALE_STEP,
                defaultPercent = UiScalePolicy.TEXT_SCALE_DEFAULT,
                decreaseContentDescription = stringResource(R.string.appearance_scaling_text_decrease),
                increaseContentDescription = stringResource(R.string.appearance_scaling_text_increase),
                onDraftChange = { raw ->
                    draftTextPercent = UiScalePolicy.normalizeTextScalePercent(raw)
                },
                onCommit = {
                    if (draftTextPercent != committedTextPercent) {
                        commitScaling(textPercent = draftTextPercent, uiScaleChanged = false)
                    }
                },
                onStep = { target ->
                    commitScaling(textPercent = target, uiScaleChanged = false)
                }
            )

            if (!isTv) {
                WyDivider()
                LayoutDensityControls(
                    selected = settings.layoutDensity,
                    uiScaleFactor = draftUiFactor,
                    textScaleFactor = draftTextFactor,
                    onSelect = { density ->
                        commitScaling(density = density, uiScaleChanged = false)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScalingPreviewBox(
    uiScaleFactor: Float,
    textScaleFactor: Float,
    layoutDensity: LayoutDensity,
    isTv: Boolean
) {
    val configuration = LocalConfiguration.current
    val currentDensity = LocalDensity.current
    val systemDensity = LocalSystemDensity.current ?: UiDensity.unwrap(currentDensity)
    val previewDensity = remember(systemDensity, uiScaleFactor, textScaleFactor) {
        UiDensity(systemDensity, uiScaleFactor, textScaleFactor)
    }
    val previewCompact = LayoutDensityPolicy.isCompact(
        choice = layoutDensity,
        widthDp = configuration.screenWidthDp.toFloat(),
        fontScale = configuration.fontScale,
        tv = isTv,
        uiScaleFactor = uiScaleFactor,
        textScaleFactor = textScaleFactor
    )
    val frameShape = RoundedCornerShape(16.dp)
    val hub = LocalHubStyle.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(frameShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(
                if (hub) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, frameShape)
                else Modifier
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.appearance_scaling_preview_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 144.dp),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(
                LocalDensity provides previewDensity,
                LocalCompactLayout provides previewCompact
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val compact = LocalCompactLayout.current
                    val stackAction = maxWidth.value / textScaleFactor.coerceAtLeast(1f) < 250f
                    WyCard(modifier = Modifier.fillMaxWidth()) {
                        val previewIcon: @Composable () -> Unit = {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_wy_store_monochrome),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                        val previewMeta: @Composable (Modifier) -> Unit = { metaModifier ->
                            Column(
                                modifier = metaModifier,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Wy Store",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.appearance_scaling_preview_app_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    HubTag(text = "v1.9.4")
                                    HubTag(text = "RuStore", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        val previewAction: @Composable () -> Unit = {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ) {
                                Text(
                                    text = stringResource(R.string.common_update),
                                    modifier = Modifier.padding(
                                        horizontal = if (compact) 10.dp else 12.dp,
                                        vertical = if (compact) 6.dp else 7.dp
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (stackAction) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(if (compact) 9.dp else 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    previewIcon()
                                    Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                                    previewMeta(Modifier.weight(1f))
                                }
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    previewAction()
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(if (compact) 9.dp else 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                previewIcon()
                                Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                                previewMeta(Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                previewAction()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScaleSliderControl(
    title: String,
    hint: String,
    valuePercent: Int,
    minPercent: Int,
    maxPercent: Int,
    stepPercent: Int,
    defaultPercent: Int,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    onDraftChange: (Int) -> Unit,
    onCommit: () -> Unit,
    onStep: (Int) -> Unit
) {
    val badgeText = if (valuePercent == defaultPercent) {
        stringResource(R.string.appearance_scaling_percent_system, valuePercent)
    } else {
        stringResource(R.string.appearance_scaling_percent, valuePercent)
    }
    val steps = ((maxPercent - minPercent) / stepPercent - 1).coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            HubTag(
                text = badgeText,
                tint = if (valuePercent == defaultPercent) null else MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ScaleStepButton(
                symbol = "\u2212",
                contentDescription = decreaseContentDescription,
                enabled = valuePercent > minPercent,
                onClick = { onStep((valuePercent - stepPercent).coerceAtLeast(minPercent)) }
            )
            Slider(
                value = valuePercent.toFloat(),
                onValueChange = { onDraftChange(it.roundToInt()) },
                onValueChangeFinished = onCommit,
                valueRange = minPercent.toFloat()..maxPercent.toFloat(),
                steps = steps,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
            ScaleStepButton(
                symbol = "+",
                contentDescription = increaseContentDescription,
                enabled = valuePercent < maxPercent,
                onClick = { onStep((valuePercent + stepPercent).coerceAtMost(maxPercent)) }
            )
        }
    }
}

@Composable
private fun ScaleStepButton(
    symbol: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hub = LocalHubStyle.current
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .size(36.dp)
                .wyPressableScale(interactionSource, pressedScale = 0.92f, enabled = enabled),
            shape = CircleShape,
            color = if (enabled) colors.secondaryContainer else colors.surfaceContainerLow,
            contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurfaceVariant.copy(alpha = 0.45f),
            border = if (hub) androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = symbol,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutDensityControls(
    selected: LayoutDensity,
    uiScaleFactor: Float,
    textScaleFactor: Float,
    onSelect: (LayoutDensity) -> Unit
) {
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp.toFloat()
    val effectiveWidthDp = LayoutDensityPolicy.effectiveWidthDp(screenWidthDp, uiScaleFactor).roundToInt()
    val autoResolvesCompact = LayoutDensityPolicy.isCompact(
        choice = LayoutDensity.AUTO,
        widthDp = screenWidthDp,
        fontScale = configuration.fontScale,
        tv = false,
        uiScaleFactor = uiScaleFactor,
        textScaleFactor = textScaleFactor
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.appearance_density_title),
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = stringResource(R.string.appearance_density_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                LayoutDensity.AUTO to R.string.appearance_scaling_density_auto,
                LayoutDensity.STANDARD to R.string.appearance_density_standard,
                LayoutDensity.COMPACT to R.string.appearance_density_compact
            ).forEach { (density, labelRes) ->
                HubChoiceChip(
                    selected = selected == density,
                    onClick = { onSelect(density) },
                    label = { Text(stringResource(labelRes)) }
                )
            }
        }
        Text(
            text = stringResource(
                if (autoResolvesCompact) R.string.appearance_scaling_density_auto_compact
                else R.string.appearance_scaling_density_auto_standard,
                effectiveWidthDp
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
