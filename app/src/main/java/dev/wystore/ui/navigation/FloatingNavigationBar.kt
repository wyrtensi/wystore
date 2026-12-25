package dev.wystore.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wystore.R
import dev.wystore.ui.components.wyPressableScale
import dev.wystore.ui.theme.LocalHubStyle
import dev.wystore.ui.theme.Manrope
import dev.wystore.ui.theme.SantaHatBadge
import dev.wystore.ui.theme.SantaHatGeometry
import dev.wystore.ui.theme.ThemePolicy
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Pure layout geometry for the Wy Hub 4+1 floating bottom navigation bar. */
data class FloatingNavigationBarSpec(
    val barWidthDp: Float,
    val barHorizontalPaddingDp: Float,
    val pillSettingsGapDp: Float,
    val barHeightDp: Float,
    val settingsButtonSizeDp: Float,
    val pillOuterWidthDp: Float,
    val pillInnerPaddingDp: Float,
    val pillInnerWidthDp: Float,
    val tabWidthsDp: List<Float>,
    val tabOffsetsDp: List<Float>,
    val selectedTabIndex: Int?,
    val settingsSelected: Boolean,
    val activeLabelMaxWidthDp: Float
)

object FloatingNavigationBarLayout {
    const val MAX_BAR_WIDTH_DP = 520f
    const val BAR_HEIGHT_DP = 56f
    const val SETTINGS_BUTTON_SIZE_DP = 56f
    const val PILL_INNER_PADDING_DP = 4f
    const val ACTIVE_CONTENT_PADDING_DP = 10f
    const val ICON_SIZE_DP = 20f
    const val ICON_LABEL_GAP_DP = 6f
    const val LEFT_TAB_COUNT = 4

    val leftDestinations: List<WyStoreDestination> = listOf(
        WyStoreDestination.Home,
        WyStoreDestination.Search,
        WyStoreDestination.Updates,
        WyStoreDestination.Library
    )

    fun selectedLeftTabIndex(destination: WyStoreDestination): Int? =
        leftDestinations.indexOf(destination).takeIf { it >= 0 }

    /**
     * Computes exact non-overlapping slot widths and offsets for the 4-tab left capsule and the
     * separate right Settings circle at [availableWidthDp].
     */
    fun resolve(
        availableWidthDp: Float,
        currentDestination: WyStoreDestination
    ): FloatingNavigationBarSpec {
        val barWidth = availableWidthDp.coerceAtMost(MAX_BAR_WIDTH_DP)
        val horizontalPadding = if (barWidth < 360f) 8f else 12f
        val gap = if (barWidth < 360f) 8f else 10f
        val pillOuterWidth = (barWidth - 2f * horizontalPadding - gap - SETTINGS_BUTTON_SIZE_DP)
            .coerceAtLeast(160f)
        val pillInnerWidth = (pillOuterWidth - 2f * PILL_INNER_PADDING_DP).coerceAtLeast(140f)

        val selectedIndex = selectedLeftTabIndex(currentDestination)
        val settingsSelected = currentDestination == WyStoreDestination.Settings

        val minInactive = if (pillInnerWidth < 250f) 38f else 44f
        val inactiveWidth = (pillInnerWidth * 0.163f).coerceIn(minInactive, 76f)
        val activeWidth = (pillInnerWidth - (LEFT_TAB_COUNT - 1) * inactiveWidth)
            .coerceAtLeast(inactiveWidth)

        val tabWidths = if (selectedIndex != null) {
            List(LEFT_TAB_COUNT) { index ->
                if (index == selectedIndex) activeWidth else inactiveWidth
            }
        } else {
            val even = pillInnerWidth / LEFT_TAB_COUNT
            List(LEFT_TAB_COUNT) { even }
        }

        val offsets = buildList(LEFT_TAB_COUNT) {
            var cursor = 0f
            tabWidths.forEach { width ->
                add(cursor)
                cursor += width
            }
        }

        val activeLabelMaxWidth = (activeWidth - 2f * ACTIVE_CONTENT_PADDING_DP - ICON_SIZE_DP - ICON_LABEL_GAP_DP)
            .coerceAtLeast(0f)

        return FloatingNavigationBarSpec(
            barWidthDp = barWidth,
            barHorizontalPaddingDp = horizontalPadding,
            pillSettingsGapDp = gap,
            barHeightDp = BAR_HEIGHT_DP,
            settingsButtonSizeDp = SETTINGS_BUTTON_SIZE_DP,
            pillOuterWidthDp = pillOuterWidth,
            pillInnerPaddingDp = PILL_INNER_PADDING_DP,
            pillInnerWidthDp = pillInnerWidth,
            tabWidthsDp = tabWidths,
            tabOffsetsDp = offsets,
            selectedTabIndex = selectedIndex,
            settingsSelected = settingsSelected,
            activeLabelMaxWidthDp = activeLabelMaxWidth
        )
    }
}

/**
 * Wy Hub-style 4+1 floating navigation bar: a left pill capsule holding Home, Search, Updates and
 * Library with a flowing active indicator that expands to `[Icon] [Label]`, paired with a separate
 * circular Settings button on the right without a visible label.
 */
@Composable
fun FloatingNavigationBar(
    currentDestination: WyStoreDestination,
    onNavigate: (WyStoreDestination) -> Unit,
    modifier: Modifier = Modifier,
    seasonalThemeEnabled: Boolean = false
) {
    val items = listOf(
        NavigationItem(
            WyStoreDestination.Home,
            Icons.Outlined.Home,
            stringResource(R.string.bottom_nav_home),
            stringResource(R.string.nav_home)
        ),
        NavigationItem(
            WyStoreDestination.Search,
            Icons.Outlined.Search,
            stringResource(R.string.bottom_nav_search),
            stringResource(R.string.nav_search)
        ),
        NavigationItem(
            WyStoreDestination.Updates,
            Icons.Outlined.Refresh,
            stringResource(R.string.bottom_nav_updates),
            stringResource(R.string.nav_updates)
        ),
        NavigationItem(
            WyStoreDestination.Library,
            Icons.AutoMirrored.Outlined.List,
            stringResource(R.string.bottom_nav_library),
            stringResource(R.string.nav_library)
        )
    )
    val settingsTitle = stringResource(R.string.nav_settings)

    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val hubStyle = LocalHubStyle.current
    val density = LocalDensity.current
    val language = LocalConfiguration.current.locales[0].language
    val measurer = rememberTextMeasurer(cacheSize = 32)

    val barSurfaceColor = if (isDark) colors.surfaceContainer else colors.surfaceContainerLow
    val barShadowElevation = if (isDark) 6.dp else 8.dp
    val barBorder = if (hubStyle) BorderStroke(1.dp, colors.outlineVariant) else null

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val availableWidthDp = with(density) { constraints.maxWidth.toDp().value }
        val spec = remember(availableWidthDp, currentDestination) {
            FloatingNavigationBarLayout.resolve(availableWidthDp, currentDestination)
        }

        val labelBudgetPx = with(density) { spec.activeLabelMaxWidthDp.dp.roundToPx() }
            .coerceAtLeast(0)
        val labelFontFamily = if (ThemePolicy.brandFontCovers(language)) Manrope else FontFamily.Default
        val baseLabelStyle = MaterialTheme.typography.labelLarge.copy(
            fontFamily = labelFontFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )

        // Fit one font size across all 4 left-pill captions in the current locale so switching tabs
        // never shifts text scale, while longer languages (e.g. Latvian, Uzbek) still fit cleanly.
        val fittedFontSp = remember(items.map { it.label }, density, labelBudgetPx, labelFontFamily) {
            fun fits(sizeSp: Float): Boolean {
                val style = baseLabelStyle.copy(
                    fontSize = sizeSp.sp,
                    lineHeight = (sizeSp * 1.25f).sp
                )
                return items.all { item ->
                    !measurer.measure(
                        text = item.label,
                        style = style,
                        constraints = Constraints(maxWidth = labelBudgetPx),
                        maxLines = 1,
                        softWrap = false
                    ).hasVisualOverflow
                }
            }
            val upper = 13f
            if (labelBudgetPx <= 0 || fits(upper)) {
                upper
            } else {
                // Allow shrinking further when fontScale is raised (e.g. 125% text on 300dp effective
                // width) so 10-char active labels fit cleanly instead of clipping mid-letter.
                var low = (8.0f / density.fontScale.coerceAtLeast(1f)).coerceIn(6f, 8.0f)
                var high = upper
                repeat(12) {
                    val mid = (low + high) / 2f
                    if (fits(mid)) low = mid else high = mid
                }
                low
            }
        }
        val labelStyle = baseLabelStyle.copy(
            fontSize = fittedFontSp.sp,
            lineHeight = (fittedFontSp * 1.25f).sp
        )

        // Shared flowing indicator state: glides smoothly between tabs on the same spring as the
        // expanding/collapsing tab slots, and fades softly when moving to/from Settings.
        val flowSpringFloat = remember {
            spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
        }
        val flowSpringDp = remember {
            spring<androidx.compose.ui.unit.Dp>(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMediumLow
            )
        }
        val initialSelected = spec.selectedTabIndex
        val indicatorOffsetDp = remember {
            Animatable(initialSelected?.let { spec.tabOffsetsDp[it] } ?: 0f)
        }
        val indicatorWidthDp = remember {
            Animatable(initialSelected?.let { spec.tabWidthsDp[it] } ?: 0f)
        }
        var hadLeftSelection by remember { mutableStateOf(initialSelected != null) }
        var lastPillInnerWidth by remember { mutableFloatStateOf(spec.pillInnerWidthDp) }

        LaunchedEffect(spec.selectedTabIndex, spec.pillInnerWidthDp) {
            val targetIdx = spec.selectedTabIndex
            val widthChanged = abs(spec.pillInnerWidthDp - lastPillInnerWidth) > 0.5f
            lastPillInnerWidth = spec.pillInnerWidthDp
            if (targetIdx != null) {
                val targetX = spec.tabOffsetsDp[targetIdx]
                val targetW = spec.tabWidthsDp[targetIdx]
                if (!hadLeftSelection || widthChanged) {
                    indicatorOffsetDp.snapTo(targetX)
                    indicatorWidthDp.snapTo(targetW)
                } else {
                    launch { indicatorOffsetDp.animateTo(targetX, flowSpringFloat) }
                    launch { indicatorWidthDp.animateTo(targetW, flowSpringFloat) }
                }
                hadLeftSelection = true
            } else {
                hadLeftSelection = false
            }
        }

        val indicatorAlpha by animateFloatAsState(
            targetValue = if (spec.selectedTabIndex != null) 1f else 0f,
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            label = "navPillIndicatorAlpha"
        )
        val indicatorScale by animateFloatAsState(
            targetValue = if (spec.selectedTabIndex != null) 1f else 0.88f,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium),
            label = "navPillIndicatorScale"
        )

        Row(
            modifier = Modifier
                .width(spec.barWidthDp.dp)
                .padding(horizontal = spec.barHorizontalPaddingDp.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spec.pillSettingsGapDp.dp)
        ) {
            // Left floating pill capsule containing the 4 primary tabs.
            Surface(
                modifier = Modifier
                    .width(spec.pillOuterWidthDp.dp)
                    .height(spec.barHeightDp.dp),
                shape = CircleShape,
                color = barSurfaceColor,
                shadowElevation = barShadowElevation,
                border = barBorder
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(spec.pillInnerPaddingDp.dp)
                ) {
                    // Flowing accent highlight pill shared across the 4 tabs.
                    if (indicatorAlpha > 0.01f && indicatorWidthDp.value > 0f) {
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = with(density) { indicatorOffsetDp.value.dp.toPx().roundToInt() },
                                        y = 0
                                    )
                                }
                                .width(indicatorWidthDp.value.dp)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    alpha = indicatorAlpha
                                    scaleX = indicatorScale
                                    scaleY = indicatorScale
                                }
                                .background(colors.primary, CircleShape)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items.forEachIndexed { index, item ->
                            val selected = index == spec.selectedTabIndex
                            val slotWidth by animateDpAsState(
                                targetValue = spec.tabWidthsDp[index].dp,
                                animationSpec = flowSpringDp,
                                label = "navTabWidth_$index"
                            )
                            val iconTint by animateColorAsState(
                                targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                animationSpec = tween(durationMillis = 190),
                                label = "navTabTint_$index"
                            )

                            val tabInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .width(slotWidth)
                                    .fillMaxHeight()
                                    .wyPressableScale(tabInteraction, pressedScale = 0.95f)
                                    .clip(CircleShape)
                                    .selectable(
                                        selected = selected,
                                        interactionSource = tabInteraction,
                                        indication = LocalIndication.current,
                                        role = Role.Tab,
                                        onClick = { onNavigate(item.destination) }
                                    )
                                    .semantics { contentDescription = item.title },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clipToBounds()
                                        .padding(
                                            horizontal = if (selected) {
                                                FloatingNavigationBarLayout.ACTIVE_CONTENT_PADDING_DP.dp
                                            } else {
                                                0.dp
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(FloatingNavigationBarLayout.ICON_SIZE_DP.dp),
                                        tint = iconTint
                                    )
                                    AnimatedVisibility(
                                        visible = selected,
                                        enter = fadeIn(tween(durationMillis = 180, delayMillis = 45)) +
                                            expandHorizontally(
                                                expandFrom = Alignment.Start,
                                                animationSpec = spring(
                                                    dampingRatio = 0.85f,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            ),
                                        exit = fadeOut(tween(durationMillis = 100)) +
                                            shrinkHorizontally(
                                                shrinkTowards = Alignment.Start,
                                                animationSpec = tween(
                                                    durationMillis = 140,
                                                    easing = FastOutSlowInEasing
                                                )
                                            )
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.width(FloatingNavigationBarLayout.ICON_LABEL_GAP_DP.dp))
                                            Text(
                                                text = item.label,
                                                style = labelStyle,
                                                color = colors.onPrimary,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right separate circular Settings button (no text label).
            val settingsFill by animateColorAsState(
                targetValue = if (spec.settingsSelected) colors.primary else Color.Transparent,
                animationSpec = tween(durationMillis = 200),
                label = "navSettingsFill"
            )
            val settingsIconTint by animateColorAsState(
                targetValue = if (spec.settingsSelected) colors.onPrimary else colors.onSurfaceVariant,
                animationSpec = tween(durationMillis = 200),
                label = "navSettingsTint"
            )
            val settingsFillScale by animateFloatAsState(
                targetValue = if (spec.settingsSelected) 1f else 0.84f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
                label = "navSettingsScale"
            )

            val settingsInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(spec.settingsButtonSizeDp.dp)
                    .wyPressableScale(settingsInteraction, pressedScale = 0.94f),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = barSurfaceColor,
                    shadowElevation = barShadowElevation,
                    border = barBorder
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spec.pillInnerPaddingDp.dp)
                            .clip(CircleShape)
                            .selectable(
                                selected = spec.settingsSelected,
                                interactionSource = settingsInteraction,
                                indication = LocalIndication.current,
                                role = Role.Tab,
                                onClick = { onNavigate(WyStoreDestination.Settings) }
                            )
                            .semantics { contentDescription = settingsTitle },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    scaleX = settingsFillScale
                                    scaleY = settingsFillScale
                                }
                                .background(settingsFill, CircleShape)
                        )
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = settingsIconTint
                        )
                    }
                }
                if (seasonalThemeEnabled) {
                    SantaHatBadge(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(
                                x = SantaHatGeometry.OFFSET_X_DP.dp,
                                y = SantaHatGeometry.OFFSET_Y_DP.dp
                            )
                    )
                }
            }
        }
    }
}

private data class NavigationItem(
    val destination: WyStoreDestination,
    val icon: ImageVector,
    val label: String,
    val title: String
)
