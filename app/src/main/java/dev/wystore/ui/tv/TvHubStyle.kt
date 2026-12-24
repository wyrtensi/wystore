package dev.wystore.ui.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.rememberChevronRotation
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * The phone's glass panel at TV scale: the falling fill, the accent wash low in one corner, the
 * hairline. The TV's own panels were flat grey slabs, which is most of why it looked bare beside
 * the phone.
 */
@Composable
fun TvGlassPanel(
    modifier: Modifier = Modifier,
    tint: Color = M3Theme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit
) = HubPanel(
    modifier = modifier,
    tint = tint,
    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 24.dp),
    spacing = 12.dp,
    content = content
)

/**
 * Frosted glass capsule for the TV top navigation bar, matching the Wy Hub floating chrome with a
 * translucent vertical surface wash and a subtle hairline outline over the ambient gradient.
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
            colors.surfaceContainerHigh.copy(alpha = 0.80f),
            colors.surfaceContainerLow.copy(alpha = 0.72f)
        )
    } else {
        listOf(
            colors.surfaceContainerLowest.copy(alpha = 0.88f),
            colors.surfaceContainerLow.copy(alpha = 0.78f)
        )
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Brush.verticalGradient(gradient))
            .border(1.dp, colors.outlineVariant, CircleShape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        content = content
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
    val shape = M3Theme.shapes.large
    val chevronRotation = rememberChevronRotation(expanded)
    Surface(
        onClick = onToggle,
        modifier = modifier
            .fillMaxWidth()
            .tvPointerClick(onClick = onToggle),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        border = tvCardBorder(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedContentColor = MaterialTheme.colorScheme.onSurface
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
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    subtitle?.takeIf { it.isNotBlank() }?.let { meta ->
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (expanded) R.string.details_extra_info_collapse
                            else R.string.details_extra_info_expand
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(chevronRotation),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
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
 * highlight with the accent ring, so it never spills over the panel's edge as a scaled card would.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvGroupRow(
    position: GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    HubGroupRow(position = position, modifier = modifier) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .tvPointerClick(onClick = onClick),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            border = ClickableSurfaceDefaults.border(focusedBorder = tvFocusBorder(shape)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = M3Theme.colorScheme.surfaceContainerHighest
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
