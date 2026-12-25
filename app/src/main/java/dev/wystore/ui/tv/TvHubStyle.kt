package dev.wystore.ui.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.wystore.R
import dev.wystore.ui.components.GroupPosition
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.PanelRadius
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.rememberChevronRotation
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * The phone's glass panel at TV scale: the falling fill, the accent wash low in one corner, the
 * hairline. When [focused] is true, smoothly animates a shape-clipped accent ring and subtle tonal
 * lift without harsh flashing.
 */
@Composable
fun TvGlassPanel(
    modifier: Modifier = Modifier,
    tint: Color = M3Theme.colorScheme.primary,
    focused: Boolean = false,
    focusBorderColor: Color = M3Theme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 24.dp),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(PanelRadius)
    val animatedBorderColor by animateColorAsState(
        targetValue = if (focused) focusBorderColor else Color.Transparent,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGlassPanelBorderColor"
    )
    val animatedBorderWidth by animateDpAsState(
        targetValue = if (focused) TvFocusMotionPolicy.FOCUSED_BORDER_DP.dp else 0.dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGlassPanelBorderWidth"
    )
    val veilAlpha by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.veilAlpha(isDark = isDark, focused = focused, pressed = false),
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGlassPanelVeil"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (animatedBorderWidth > 0.dp) Modifier.border(animatedBorderWidth, animatedBorderColor, shape)
                else Modifier
            )
    ) {
        HubPanel(
            tint = tint,
            contentPadding = contentPadding,
            spacing = spacing,
            content = content
        )
        if (veilAlpha > 0.001f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(focusBorderColor.copy(alpha = veilAlpha), shape)
            )
        }
    }
}

/**
 * Frosted glass capsule for the TV top navigation bar, matching the Wy Hub floating pill chrome
 * (`FloatingNavigationBar`) with a matte vertical surface wash and a subtle hairline outline over
 * the ambient gradient.
 */
@Composable
fun TvGlassNavCapsule(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val gradient = if (isDark) {
        listOf(
            colors.surfaceContainerHigh.copy(alpha = 0.88f),
            colors.surfaceContainer.copy(alpha = 0.82f)
        )
    } else {
        listOf(
            colors.surfaceContainerLowest.copy(alpha = 0.94f),
            colors.surfaceContainerLow.copy(alpha = 0.86f)
        )
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Brush.verticalGradient(gradient))
            .border(1.dp, colors.outlineVariant, CircleShape)
            .padding(horizontal = 5.dp, vertical = 5.dp),
        content = content
    )
}

/**
 * Separate circular Settings button paired beside [TvGlassNavCapsule], mirroring the phone's 4+1
 * `FloatingNavigationBar` chrome on TV with full D-pad focus and click traversal.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvNavSettingsButton(
    selected: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.PILL, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvNavSettingsScale"
    )
    val outerBg = if (isDark) colors.surfaceContainer.copy(alpha = 0.88f) else colors.surfaceContainerLow.copy(alpha = 0.94f)
    val innerFill by animateColorAsState(
        targetValue = when {
            focused -> colors.primary
            selected -> colors.primary.copy(alpha = if (isDark) 0.26f else 0.18f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvNavSettingsFill"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            focused -> colors.onPrimary
            selected -> colors.onSurface
            else -> colors.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvNavSettingsTint"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            focused -> colors.onBackground.copy(alpha = 0.85f)
            selected -> colors.primary.copy(alpha = 0.45f)
            else -> colors.outlineVariant
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvNavSettingsBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) 2.dp else 1.dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvNavSettingsBorderWidth"
    )
    val label = stringResource(R.string.nav_settings)

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                focused = nowFocused
                if (nowFocused) onFocus()
            }
            .tvPointerClick(onClick = onClick)
            .semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = CircleShape),
            focusedBorder = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = CircleShape)
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = outerBg,
            focusedContainerColor = outerBg,
            contentColor = iconTint,
            focusedContentColor = iconTint
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
                .clip(CircleShape)
                .background(innerFill, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = iconTint
            )
        }
    }
}

/**
 * Calm, lifecycle-gated diagonal tonal sheen placeholder bar strictly clipped to [shape], reusing
 * the phone's [dev.wystore.ui.components.WyShimmerBox] so TV and phone loading states match.
 */
@Composable
fun TvCalmShimmerBar(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    shape: Shape = RoundedCornerShape(8.dp)
) {
    dev.wystore.ui.components.WyShimmerBox(
        modifier = modifier.height(height),
        shape = shape
    )
}

/**
 * D-pad-focusable collapsible panel for TV detail sections ("What's new", "Additional info").
 *
 * Focus remains anchored on the panel surface when toggling between collapsed and expanded states
 * so pressing OK never drops or jumps focus.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvCollapsiblePanel(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = M3Theme.shapes.large
    val chevronRotation = rememberChevronRotation(expanded)
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = TvFocusMotionPolicy.scaleFor(TvFocusRole.COLLAPSIBLE, focused),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tvCollapsibleScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (focused) {
            lerp(colors.surfaceContainerHigh, colors.primary, if (isDark) 0.06f else 0.04f)
        } else {
            colors.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvCollapsibleBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.outlineVariant,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvCollapsibleBorderColor"
    )
    val borderWidth by animateDpAsState(
        targetValue = TvFocusMotionPolicy.borderWidthDp(focused).dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvCollapsibleBorderWidth"
    )

    Surface(
        onClick = onToggle,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onToggle),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape),
            focusedBorder = Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape)
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = colors.onSurface,
            focusedContainerColor = containerColor,
            focusedContentColor = colors.onSurface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    subtitle?.takeIf { it.isNotBlank() }?.let { meta ->
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = if (isDark) 0.14f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (expanded) R.string.details_extra_info_collapse
                            else R.string.details_extra_info_expand
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation),
                        tint = colors.primary
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WyDivider()
                    content()
                }
            }
        }
    }
}

/**
 * One row of a list drawn as one panel, as the phone's lists are, that the remote can land on. The
 * panel's outline and dividers are the phone's [HubGroupRow]; the focus is an inset rounded
 * highlight with a smooth animated accent ring, so it never spills over the panel's edge or blinks.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvGroupRow(
    position: GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val colors = M3Theme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(16.dp)
    var focused by remember { mutableStateOf(false) }

    val containerColor by animateColorAsState(
        targetValue = if (focused) {
            lerp(colors.surfaceContainerHigh, colors.primary, if (isDark) 0.10f else 0.08f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGroupRowBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.primary else Color.Transparent,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGroupRowBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = TvFocusMotionPolicy.COLOR_ANIM_MS, easing = FastOutSlowInEasing),
        label = "tvGroupRowBorderWidth"
    )

    HubGroupRow(position = position, modifier = modifier) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .onFocusChanged { focused = it.isFocused }
                .tvPointerClick(onClick = onClick),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = TvFocusMotionPolicy.GROUP_ROW_FOCUSED_SCALE),
            border = ClickableSurfaceDefaults.border(
                border = if (borderWidth > 0.dp) Border(BorderStroke(borderWidth, borderColor), inset = 0.dp, shape = shape) else Border.None,
                focusedBorder = Border(BorderStroke(2.dp, borderColor), inset = 0.dp, shape = shape)
            ),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                focusedContainerColor = containerColor,
                contentColor = colors.onSurface,
                focusedContentColor = colors.onSurface
            )
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}
