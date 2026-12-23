package dev.wystore.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import coil.compose.AsyncImage
import dev.wystore.R
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.CategoryLabels
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubRing
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.SourceLabel
import dev.wystore.ui.components.WySpinner
import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.fontScaledWidth
import dev.wystore.ui.theme.LocalHubStyle

@Composable
fun PersistentSearchBar(
    query: String,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onSearchClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(percent = 50),
        color = colors.surfaceContainerHigh,
        shadowElevation = 3.dp,
        border = BorderStroke(
            1.dp,
            if (LocalHubStyle.current) colors.outlineVariant else colors.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.primary
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = query.ifBlank { stringResource(R.string.home_search_placeholder) },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (query.isBlank()) colors.onSurface else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (query.isBlank()) {
                    Text(
                        text = stringResource(R.string.home_search_hint_sources),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant
            )
        }
    }
}

/**
 * Live status strip shown on Home ONLY when updates are ready, downloads are active/paused, or an
 * update check is running. Nothing is rendered when everything is quiet.
 */
@Composable
fun HomeLiveStatusBanner(
    banner: HomeBannerState,
    onUpdateAll: () -> Unit,
    onOpenUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    when (banner) {
        is HomeBannerState.UpdatesReady -> {
            HubPanel(
                modifier = modifier,
                tint = colors.primary,
                onClick = onOpenUpdates
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                            tint = colors.primary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.home_updates_available),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.home_ready_to_install_count, banner.readyCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                HubWideButton(
                    text = stringResource(R.string.home_update_all),
                    onClick = onUpdateAll,
                    primary = true
                )
            }
        }
        is HomeBannerState.DownloadsActive -> {
            val pausedOnly = banner.activeCount == 0 && banner.pausedCount > 0
            val accent = if (pausedOnly) colors.tertiary else colors.primary
            HubPanel(
                modifier = modifier,
                tint = accent,
                onClick = onOpenUpdates
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (pausedOnly) Icons.Outlined.Info else Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = accent
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (pausedOnly) {
                                stringResource(R.string.home_status_downloads_paused, banner.pausedCount)
                            } else {
                                stringResource(R.string.home_status_downloads_active, banner.activeCount)
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = banner.activeLabel ?: stringResource(R.string.home_status_open_queue),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!pausedOnly && banner.progressFraction == null) {
                        Spacer(Modifier.width(8.dp))
                        WySpinner(size = 18.dp, strokeWidth = 2.dp)
                    }
                }
                banner.progressFraction?.let { fraction ->
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                    )
                }
            }
        }
        is HomeBannerState.Checking -> {
            HubPanel(
                modifier = modifier,
                tint = colors.primary,
                onClick = onOpenUpdates
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.home_status_checking),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (banner.total > 0) {
                            Text(
                                text = stringResource(R.string.home_status_checking_progress, banner.done, banner.total),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    HubRing(done = banner.done, total = banner.total, size = 38.dp)
                }
            }
        }
    }
}

/** Kept for source compatibility with any external caller; delegates to [HomeLiveStatusBanner]. */
@Composable
fun UpdateHeroSection(
    pendingUpdates: List<PendingUpdate>,
    onUpdateAll: () -> Unit,
    onOpenUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (pendingUpdates.isEmpty()) return
    HomeLiveStatusBanner(
        banner = HomeBannerState.UpdatesReady(readyCount = pendingUpdates.size, activeDownloads = 0),
        onUpdateAll = onUpdateAll,
        onOpenUpdates = onOpenUpdates,
        modifier = modifier
    )
}

/**
 * Multi-source curated highlights carousel across RuStore, Wy Store Library, and F-Droid.
 */
@Composable
internal fun HomeHighlightsCarousel(
    apps: List<StoreApp>,
    installedPackages: Set<String>,
    onAppClick: (StoreApp) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = stringResource(R.string.home_highlights_title),
            subtitle = stringResource(R.string.home_highlights_subtitle)
        )
        LazyRow(
            modifier = Modifier.bleedToScreenEdges(),
            contentPadding = PaddingValues(horizontal = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(apps, key = { "highlight:${it.source.name}:${it.packageName}" }) { app ->
                HighlightPickCard(
                    app = app,
                    installed = app.packageName in installedPackages,
                    onClick = { onAppClick(app) }
                )
            }
        }
    }
}

@Composable
private fun HighlightPickCard(
    app: StoreApp,
    installed: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.width(fontScaledWidth(172.dp)),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (LocalHubStyle.current) colors.outlineVariant else colors.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    model = app.iconUrl,
                    contentDescription = stringResource(R.string.common_app_icon, app.name),
                    size = 46.dp
                )
                Spacer(Modifier.weight(1f))
                if (installed) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = stringResource(R.string.github_fact_installed),
                        modifier = Modifier.size(18.dp),
                        tint = colors.primary
                    )
                }
            }
            Text(
                text = app.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = app.shortDescription.ifBlank { app.publisher },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SourceLabel(app.source)
                app.rating?.let { rating ->
                    Text(
                        text = "★ " + String.format(java.util.Locale.getDefault(), "%.1f", rating),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Visual multi-column category grid on Home. Tapping any tile routes straight into Search
 * pre-filtered to that category when [onOpenCategoryInSearch] is supplied.
 */
@Composable
fun CategoriesSection(
    categories: List<StoreCategory>,
    loading: Boolean = false,
    onCategoryClick: (StoreCategory) -> Unit,
    onAllCategoriesClick: () -> Unit,
    modifier: Modifier = Modifier,
    previews: Map<String, List<String>> = emptyMap(),
    onNeedPreview: (String) -> Unit = {},
    githubEnabled: Boolean = true,
    onGitHubClick: () -> Unit = {},
    onOpenCategoryInSearch: ((String) -> Unit)? = null
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columns = HomeLayoutPolicy.categoryColumns(screenWidthDp)
    val previewCount = HomeLayoutPolicy.homeCategoryPreviewCount(screenWidthDp)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = stringResource(R.string.home_categories_title),
            actionLabel = stringResource(R.string.home_categories_all),
            onActionClick = onAllCategoriesClick
        )

        if (categories.isEmpty()) {
            Text(
                stringResource(
                    if (loading) R.string.home_categories_loading else R.string.home_categories_unavailable
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val githubTitle = stringResource(R.string.categories_github_tile)
            val tiles = remember(categories, githubEnabled, githubTitle, previewCount) {
                buildList {
                    if (githubEnabled) {
                        add(StoreCategory(slug = GITHUB_CATEGORY_SLUG, title = githubTitle, iconUrl = null))
                    }
                    addAll(categories)
                }.distinctBy { it.slug }.take(previewCount)
            }
            val watermarked = remember(tiles) {
                val seen = mutableSetOf<String>()
                tiles.map { it.iconUrl == null || seen.add(it.iconUrl) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(columns).forEachIndexed { rowIndex, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEachIndexed { colIndex, category ->
                            val tileIndex = rowIndex * columns + colIndex
                            CategoryTile(
                                category = category,
                                accent = tileIndex,
                                showWatermark = watermarked.getOrElse(tileIndex) { true },
                                fallbackIcon = if (category.slug == GITHUB_CATEGORY_SLUG) R.drawable.ic_github else null,
                                onClick = {
                                    when (val action = HomeCategoryRouting.resolveCategoryTap(category, onOpenCategoryInSearch != null)) {
                                        CategoryTapAction.OpenGitHub -> onGitHubClick()
                                        is CategoryTapAction.OpenInSearch -> onOpenCategoryInSearch?.invoke(action.slug)
                                        is CategoryTapAction.OpenCategoryFallback -> onCategoryClick(action.category)
                                        CategoryTapAction.OpenAllAppsFallback -> onAllCategoriesClick()
                                    }
                                },
                                previewIcons = previews[category.slug].orEmpty(),
                                previewLimit = if (columns == 2) 4 else 3,
                                onNeedPreview = onNeedPreview,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryTile(
    category: StoreCategory,
    accent: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(fontScaledWidth(124.dp)),
    fallbackIcon: Int? = null,
    previewIcons: List<String> = emptyList(),
    previewLimit: Int = 3,
    onNeedPreview: (String) -> Unit = {},
    showWatermark: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val (container, onContainer) = categoryTone(accent)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "categoryTile")
    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        border = if (LocalHubStyle.current) BorderStroke(1.dp, scheme.outlineVariant) else null
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    listOf(container, lerp(container, scheme.scrim, 0.12f))
                )
            )
        ) {
            if (showWatermark) Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 14.dp, y = 12.dp)
                    .size(64.dp)
                    .rotate(-8f)
                    .alpha(0.18f)
            ) {
                CategoryGlyph(
                    category = category,
                    tint = onContainer,
                    modifier = Modifier.fillMaxSize(),
                    tintSourceIcon = true,
                    fallbackIcon = fallbackIcon
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 13.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LaunchedEffect(category.slug) {
                    if (fallbackIcon == null) onNeedPreview(category.slug)
                }
                if (previewIcons.isEmpty()) {
                    CategoryGlyph(
                        category = category,
                        tint = onContainer,
                        modifier = Modifier.size(30.dp),
                        fallbackIcon = fallbackIcon
                    )
                } else {
                    CategoryPreviewRow(
                        icons = previewIcons.take(previewLimit),
                        ring = container
                    )
                }
                Text(
                    CategoryLabels.titleRes(category)?.let { stringResource(it) } ?: category.title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Medium,
                        hyphens = Hyphens.Auto
                    ),
                    color = onContainer,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    minLines = 2,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
internal fun categoryTone(index: Int): Pair<Color, Color> {
    val base = MaterialTheme.colorScheme.primaryContainer
    return remember(base, index) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(base.toArgb(), hsl)
        val hue = (hsl[0] + index * GOLDEN_ANGLE_DEGREES) % 360f
        val saturation = (hsl[1] * SATURATION_STEPS[index.mod(SATURATION_STEPS.size)])
            .coerceIn(0.14f, 0.46f)
        val lightness = (hsl[2] * LIGHTNESS_STEPS[index.mod(LIGHTNESS_STEPS.size)])
            .coerceIn(0.20f, 0.92f)
        val container = Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
        val ink = if (ColorUtils.calculateLuminance(container.toArgb()) > 0.42) {
            Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation.coerceAtMost(0.55f), 0.15f)))
        } else {
            Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation.coerceAtMost(0.40f), 0.95f)))
        }
        container to ink
    }
}

private const val GOLDEN_ANGLE_DEGREES = 137.50776f
private val SATURATION_STEPS = floatArrayOf(0.92f, 1.12f, 0.74f)
private val LIGHTNESS_STEPS = floatArrayOf(1.0f, 0.88f, 1.06f, 0.94f)

@Composable
internal fun CategoryPreviewRow(icons: List<String>, ring: Color) {
    Row(
        modifier = Modifier.height(30.dp),
        horizontalArrangement = Arrangement.spacedBy((-8).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icons.forEach { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, ring, CircleShape)
            )
        }
    }
}

@Composable
internal fun CategoryGlyph(
    category: StoreCategory,
    tint: Color,
    modifier: Modifier = Modifier,
    tintSourceIcon: Boolean = false,
    fallbackIcon: Int? = null
) {
    val iconUrl = category.iconUrl
    if (iconUrl == null && fallbackIcon != null) {
        Icon(
            painter = painterResource(fallbackIcon),
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
    } else if (iconUrl != null) {
        AsyncImage(
            model = iconUrl,
            contentDescription = null,
            modifier = modifier,
            colorFilter = if (tintSourceIcon) ColorFilter.tint(tint) else null
        )
    } else {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.List,
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
    }
}

@Composable
internal fun GitHubPickTile(
    iconUrl: String?,
    title: String,
    summary: String,
    category: String?,
    installed: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.width(fontScaledWidth(176.dp)),
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (LocalHubStyle.current) colors.outlineVariant else colors.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(model = iconUrl, contentDescription = null, size = 44.dp)
                Spacer(Modifier.weight(1f))
                if (installed) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = stringResource(R.string.github_fact_installed),
                        modifier = Modifier.size(20.dp),
                        tint = colors.primary
                    )
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                category?.let { slug ->
                    CategoryLabels.stringRes(slug)?.let { stringResource(it) }
                        ?: CategoryLabels.humanize(slug)
                }.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The tile that stands for the GitHub catalogue rather than a section of the source. */
internal const val GITHUB_CATEGORY_SLUG = "wy-github"
