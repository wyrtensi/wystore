package dev.wystore.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.wystore.R
import dev.wystore.data.StoreCategory
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.fadingTopEdge

/**
 * Every section in one place as visual cards. Tapping any category routes straight into Search
 * pre-filtered to that category when [onOpenCategoryInSearch] is supplied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllCategoriesScreen(
    categories: List<StoreCategory>,
    modifier: Modifier = Modifier,
    githubEnabled: Boolean = true,
    onBack: () -> Unit = {},
    onCategoryClick: (StoreCategory) -> Unit = {},
    onGitHubClick: () -> Unit = {},
    onAllAppsClick: () -> Unit = {},
    previews: Map<String, List<String>> = emptyMap(),
    onNeedPreview: (String) -> Unit = {},
    /** Routes category taps directly into Search pre-filtered to that category slug. */
    onOpenCategoryInSearch: ((String) -> Unit)? = null
) {
    val githubTitle = stringResource(R.string.categories_github_tile)
    val allAppsTitle = stringResource(R.string.home_all_apps)
    val columns = HomeLayoutPolicy.categoryColumns(effectiveScreenWidthDp())
    val github = StoreCategory(slug = GITHUB_CATEGORY_SLUG, title = githubTitle, iconUrl = null)
    val allApps = StoreCategory(slug = ALL_APPS_SLUG, title = allAppsTitle, iconUrl = null)
    val tiles = buildList {
        if (githubEnabled) add(github)
        addAll(categories)
        add(allApps)
    }.distinctBy { it.slug }
    val watermarked = remember(tiles) {
        val seen = mutableSetOf<String>()
        tiles.map { it.iconUrl == null || seen.add(it.iconUrl) }
    }
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubPageHeader(
                title = stringResource(R.string.categories_all_title),
                onBack = onBack
            )
        }
    ) { contentPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge(),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                bottom = 24.dp + LocalBottomBarInset.current
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(tiles, key = { _, category -> category.slug }) { index, category ->
                CategoryTile(
                    category = category,
                    accent = index,
                    fallbackIcon = if (category.slug == GITHUB_CATEGORY_SLUG) R.drawable.ic_github else null,
                    showWatermark = watermarked.getOrElse(index) { true },
                    previewIcons = previews[category.slug].orEmpty(),
                    previewLimit = if (columns == 2) 5 else 4,
                    onNeedPreview = onNeedPreview,
                    onClick = {
                        when (category.slug) {
                            ALL_APPS_SLUG -> {
                                when (val action = HomeCategoryRouting.resolveAllAppsTap(onOpenCategoryInSearch != null)) {
                                    is CategoryTapAction.OpenInSearch -> onOpenCategoryInSearch?.invoke(action.slug)
                                    else -> onAllAppsClick()
                                }
                            }
                            else -> {
                                when (val action = HomeCategoryRouting.resolveCategoryTap(category, onOpenCategoryInSearch != null)) {
                                    CategoryTapAction.OpenGitHub -> onGitHubClick()
                                    is CategoryTapAction.OpenInSearch -> onOpenCategoryInSearch?.invoke(action.slug)
                                    is CategoryTapAction.OpenCategoryFallback -> onCategoryClick(action.category)
                                    CategoryTapAction.OpenAllAppsFallback -> onAllAppsClick()
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private const val ALL_APPS_SLUG = "wy-all-apps"
