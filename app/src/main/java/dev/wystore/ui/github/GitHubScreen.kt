package dev.wystore.ui.github

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.InstallQueueItem
import dev.wystore.R
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubRelease
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.CategoryLabels
import dev.wystore.ui.components.CategoryPill
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.HubChoiceChip
import dev.wystore.ui.components.HubGroupRow
import dev.wystore.ui.components.HubHeader
import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.Loading
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.OperationProgress
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.bleedToScreenEdges
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.groupPosition
import dev.wystore.ui.components.isNarrowScreen
import dev.wystore.ui.components.rowButtonPadding

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GitHubScreen(
    modifier: Modifier = Modifier,
    repositories: List<GitHubRepository>,
    activeRepository: GitHubRepository?,
    releases: List<GitHubRelease>,
    loading: Boolean,
    install: InstallQueueItem?,
    catalog: List<GitHubCatalogEntry> = emptyList(),
    onLoad: (String) -> Unit,
    onOpen: (GitHubRelease) -> Unit,
    onOpenCatalogEntry: (GitHubCatalogEntry) -> Unit = {},
    onRemove: (GitHubRepository) -> Unit,
    /** For an install waiting on Android's dialog off screen, by queue row. */
    onShowInstallDialog: (String) -> Unit = {},
    onCancelInstall: (String) -> Unit = {},
    /** Cancels a queued, downloading, verifying, or paused transfer, by queue row. */
    onCancelDownload: (String) -> Unit = {},
    /** What is on the phone, so a catalogue entry can say it is installed. */
    installed: List<InstalledApp> = emptyList(),
    managed: List<ManagedApp> = emptyList(),
    /** Optional direct add handler (e.g. StoreViewModel.addCustomGitHubRepository); falls back to [onLoad]. */
    onAddRepository: ((String) -> Unit)? = null,
    /** Optional shortcut to jump to Search scoped to GitHub. */
    onOpenSearchInGitHub: (() -> Unit)? = null
) {
    var input by rememberSaveable { mutableStateOf("") }
    // The catalogue section shown, or null for all of them.
    var section by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllReleases by rememberSaveable(activeRepository?.displayName) { mutableStateOf(false) }
    val installedPackages = remember(installed) { installed.mapTo(HashSet()) { it.packageName } }
    val inputState = remember(input, repositories) {
        GitHubInputPolicy.evaluate(input, repositories)
    }
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val submitRepo = {
        when (inputState) {
            is GitHubInputState.ValidNew -> {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                keyboardController?.hide()
                if (onAddRepository != null) {
                    onAddRepository(inputState.repository.displayName)
                } else {
                    onLoad(inputState.repository.url)
                }
                input = ""
            }
            is GitHubInputState.AlreadySaved -> {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                keyboardController?.hide()
                onLoad(inputState.repository.url)
                input = ""
            }
            GitHubInputState.Empty, GitHubInputState.Invalid -> Unit
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubHeader(
                title = "GitHub",
                trailing = onOpenSearchInGitHub?.let { openSearch ->
                    {
                        HubTextAction(onClick = openSearch) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.github_ui_search_in_catalog),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            )
        }
    ) { contentPadding ->
        LazyColumn(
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Prominent single-step Add Custom Repository card right at the top.
            item(key = "github-add-card") {
                AddGitHubRepositoryPanel(
                    input = input,
                    onInputChange = { input = it },
                    inputState = inputState,
                    loading = loading,
                    onSubmit = submitRepo
                )
            }

            // Custom saved repositories with explicit Open / Remove actions.
            item(key = "github-saved-header") {
                SectionHeader(
                    title = stringResource(R.string.github_saved),
                    subtitle = if (repositories.isEmpty()) stringResource(R.string.github_ui_saved_empty) else null
                )
            }
            if (repositories.isNotEmpty()) {
                itemsIndexed(repositories, key = { _, repo -> "saved:${repo.displayName}" }) { index, repo ->
                    SavedRepositoryRow(
                        repository = repo,
                        active = repo == activeRepository,
                        position = groupPosition(index, repositories.size),
                        onOpen = { onLoad(repo.url) },
                        onRemove = { onRemove(repo) }
                    )
                }
            }

            // Active repository releases & in-flight install progress right beneath saved repos.
            if (loading) {
                item(key = "github-loading") {
                    Loading(stringResource(R.string.github_loading_releases))
                }
            }
            install?.let {
                item(key = "github-install-progress") {
                    OperationProgress(
                        it,
                        onShowInstallDialog = onShowInstallDialog,
                        onCancelInstall = onCancelInstall,
                        onCancelDownload = onCancelDownload
                    )
                }
            }
            if (!loading && activeRepository != null && releases.isEmpty()) {
                item(key = "github-no-releases") {
                    EmptyState(
                        icon = Icons.Outlined.Info,
                        title = stringResource(R.string.github_no_releases)
                    )
                }
            }
            if (releases.isNotEmpty()) {
                item(key = "github-releases-header") {
                    SectionHeader(
                        title = activeRepository?.displayName
                            ?: stringResource(R.string.github_releases_section)
                    )
                }
                items(
                    if (showAllReleases) releases else releases.take(RELEASES_SHOWN),
                    key = { it.id }
                ) { release ->
                    GitHubReleaseCard(release, onOpen)
                }
                if (releases.size > RELEASES_SHOWN) {
                    item(key = "github-releases-toggle") {
                        HubTextAction(onClick = { showAllReleases = !showAllReleases }) {
                            Text(
                                if (showAllReleases) stringResource(R.string.github_hide_releases)
                                else stringResource(R.string.github_all_releases, releases.size)
                            )
                        }
                    }
                }
            }

            // Lightweight category browser for the bundled catalog.
            if (catalog.isNotEmpty()) {
                item(key = "github-catalog-header") {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(
                        title = stringResource(R.string.github_catalog_section),
                        subtitle = stringResource(R.string.github_ui_catalog_count, catalog.size),
                        actionLabel = onOpenSearchInGitHub?.let { stringResource(R.string.search_submit) },
                        onActionClick = onOpenSearchInGitHub
                    )
                }
                val sections = catalog.flatMap { it.categories }
                    .groupingBy { it }.eachCount()
                    .entries.sortedByDescending { it.value }
                    .map { it.key }
                if (sections.size > 1) {
                    item(key = "github-catalog-categories") {
                        LazyRow(
                            modifier = Modifier.bleedToScreenEdges(),
                            contentPadding = PaddingValues(horizontal = ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                HubChoiceChip(
                                    selected = section == null,
                                    onClick = { section = null },
                                    label = { Text(stringResource(R.string.library_filter_all)) }
                                )
                            }
                            items(sections, key = { it }) { slug ->
                                HubChoiceChip(
                                    selected = section == slug,
                                    onClick = { section = if (section == slug) null else slug },
                                    label = {
                                        Text(
                                            CategoryLabels.stringRes(slug)?.let { stringResource(it) }
                                                ?: CategoryLabels.humanize(slug)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
                val shown = catalog.filter { section == null || section in it.categories }
                itemsIndexed(shown, key = { _, entry -> "catalog:${entry.slug}" }) { index, entry ->
                    HubGroupRow(
                        position = groupPosition(index, shown.size),
                        onClick = { onOpenCatalogEntry(entry) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(model = entry.iconUrl, contentDescription = null, size = 46.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f, fill = false),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.isInstalled(installedPackages, managed)) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.github_fact_installed),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    entry.repository.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val summary = entry.summaryIn(LocalConfiguration.current.locales[0].language)
                                if (summary.isNotBlank()) {
                                    Text(
                                        summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    entry.categories.forEach { CategoryPill(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddGitHubRepositoryPanel(
    input: String,
    onInputChange: (String) -> Unit,
    inputState: GitHubInputState,
    loading: Boolean,
    onSubmit: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val canSubmit = !loading &&
        (inputState is GitHubInputState.ValidNew || inputState is GitHubInputState.AlreadySaved)
    val buttonLabel = when (inputState) {
        is GitHubInputState.AlreadySaved -> stringResource(R.string.common_open)
        else -> stringResource(R.string.github_ui_add_button)
    }

    HubPanel(tint = if (inputState is GitHubInputState.Invalid) colors.error else colors.primary) {
        Text(
            text = stringResource(R.string.github_ui_add_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp)),
                singleLine = true,
                placeholder = {
                    Text(
                        stringResource(R.string.github_ui_add_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canSubmit) onSubmit() }),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerHighest,
                    unfocusedContainerColor = colors.surfaceContainer,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                )
            )
            Button(
                onClick = onSubmit,
                enabled = canSubmit,
                modifier = Modifier.heightIn(min = 52.dp),
                contentPadding = if (isNarrowScreen()) PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                else PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                if (inputState !is GitHubInputState.AlreadySaved) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(buttonLabel, maxLines = 1)
            }
        }
        when (inputState) {
            GitHubInputState.Empty -> Text(
                text = stringResource(R.string.github_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            is GitHubInputState.ValidNew -> Text(
                text = stringResource(R.string.github_ui_input_valid, inputState.repository.displayName),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary
            )
            is GitHubInputState.AlreadySaved -> Text(
                text = stringResource(R.string.github_ui_input_already_saved, inputState.repository.displayName),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary
            )
            GitHubInputState.Invalid -> Text(
                text = stringResource(R.string.github_ui_input_invalid),
                style = MaterialTheme.typography.labelMedium,
                color = colors.error
            )
        }
    }
}

@Composable
private fun SavedRepositoryRow(
    repository: GitHubRepository,
    active: Boolean,
    position: dev.wystore.ui.components.GroupPosition,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    HubGroupRow(
        position = position,
        onClick = onOpen,
        highlighted = active
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppIcon(
                model = "https://github.com/${repository.owner}.png?size=160",
                contentDescription = null,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = repository.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = repository.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onOpen,
                contentPadding = rowButtonPadding()
            ) {
                Text(stringResource(R.string.common_open), maxLines = 1)
            }
            dev.wystore.ui.components.WyIconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.github_remove_repo, repository.displayName),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun GitHubReleaseCard(release: GitHubRelease, onOpen: (GitHubRelease) -> Unit) {
    val installable = release.assets.isNotEmpty()
    WyCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpen(release) }) {
        Column(
            Modifier.padding(14.dp).alpha(if (installable) 1f else MUTED_ALPHA),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    release.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (release.prerelease) CategoryPill("pre-release")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    release.tagName,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (installable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                release.publishedAt?.substringBefore("T")?.let {
                    Text(
                        stringResource(R.string.github_published_at, it),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val summary = remember(release.description) { ReleaseNotes.plainText(release.description) }
            Text(
                summary.ifBlank { stringResource(R.string.github_no_description) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (installable) stringResource(R.string.github_apk_count, release.assets.size)
                else stringResource(R.string.github_no_android_build),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** How far a release with nothing to install on Android recedes from the ones that have an APK. */
internal const val MUTED_ALPHA = 0.55f

/** Releases of the open repository listed before "All releases". */
private const val RELEASES_SHOWN = 3
