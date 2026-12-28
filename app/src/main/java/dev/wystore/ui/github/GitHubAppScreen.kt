package dev.wystore.ui.github

import dev.wystore.ui.components.HubPanel
import dev.wystore.ui.components.FactTiles
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.HubRoundIconButton
import dev.wystore.ui.components.HubTextAction
import dev.wystore.ui.components.bleedToScreenEdges
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.wystore.ui.components.WySpinner
import dev.wystore.R
import dev.wystore.isInFlight
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.data.GitHubInstallStatePolicy
import dev.wystore.data.GitHubInstallState
import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubRelease
import dev.wystore.data.GitHubReleasePolicy
import dev.wystore.data.GitHubRepositoryInfo
import dev.wystore.data.InstalledApp
import dev.wystore.ui.components.UninstallIconButton
import dev.wystore.ui.components.installerLabel
import dev.wystore.ui.components.AppIcon
import dev.wystore.ui.components.CategoryPill
import dev.wystore.ui.components.EmptyState
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.SectionHeader
import dev.wystore.ui.components.shareLink
import dev.wystore.ui.components.SourceDisclaimer
import dev.wystore.ui.components.StateBadge
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.formatSize

data class GitHubAppUiState(
    val entry: GitHubCatalogEntry? = null,
    val info: GitHubRepositoryInfo? = null,
    val releases: List<GitHubRelease> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
) {
    private val assetPattern: Regex? get() = entry?.assetPattern()

    /** Newest release that can actually be installed; see [GitHubReleasePolicy]. */
    val latestRelease: GitHubRelease?
        get() = GitHubReleasePolicy.selectRelease(releases, assetPattern)

    val apkAssets: List<GitHubAsset>
        get() = latestRelease?.let { GitHubReleasePolicy.apkAssets(it, assetPattern) }.orEmpty()

    /**
     * The build this device should get. A GitHub app installs with one tap like a RuStore app;
     * picking between per-ABI builds is a deliberate detour, not the default.
     */
    fun recommendedAsset(supportedAbis: List<String>, deviceSdk: Int? = null): GitHubAsset? =
        GitHubReleasePolicy.preferredAsset(apkAssets, supportedAbis, deviceSdk)
}

/**
 * A GitHub repository shown the way a store listing is: icon, title, publisher, facts row,
 * description, release notes and an install action â€” rather than a raw list of release tags.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GitHubAppScreen(
    state: GitHubAppUiState,
    installedApp: InstalledApp? = null,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onInstallAsset: (GitHubAsset) -> Unit = {},
    onTransferAsset: (GitHubAsset) -> Unit,
    onOpenInstalled: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    /** Opens one release of this repository on its own page. */
    onOpenRelease: (GitHubRelease) -> Unit = {},
    /** Whether Wy Store already looks after the installed app. */
    installedManaged: Boolean = false,
    /** Accepts the installed app as it is, with updates from this repository. */
    onAdoptInstalled: () -> Unit = {},
    /** This repository's install in the queue, while there is one. */
    install: dev.wystore.InstallQueueItem? = null,
    /** For an install waiting on Android's dialog off screen, by queue row. */
    onShowInstallDialog: (String) -> Unit = {},
    onCancelInstall: (String) -> Unit = {},
    /** Cancels a queued, downloading, verifying, or paused transfer, by queue row. */
    onCancelDownload: (String) -> Unit = {},
    managedApp: dev.wystore.data.ManagedApp? = null,
    continueChecksAfterGooglePlayUpdate: Boolean = false,
    onOpenUpdateSettings: () -> Unit = {},
    deviceSdk: Int = android.os.Build.VERSION.SDK_INT,
    sourceSelector: (@Composable () -> Unit)? = null
) {
    val entry = state.entry
    var showAllAssets by rememberSaveable(entry?.slug) { mutableStateOf(false) }
    // The button that said "All releases (10)" navigated to the GitHub tab - the list of
    // repositories, not of releases - so the other nine were not reachable from here at all. They
    // were already loaded; only somewhere to show them was missing.
    var showAllReleases by rememberSaveable(entry?.slug) { mutableStateOf(false) }
    val deviceAbis = remember { android.os.Build.SUPPORTED_ABIS.toList() }
    val context = LocalContext.current
    Scaffold(
        modifier = modifier,
        topBar = {
            HubPageHeader(
                // The page's kind, as on a RuStore page: the name and the repository are in the panel
                // under it, and repeated up here they read three times on one screen.
                title = stringResource(R.string.details_title),
                eyebrow = "GitHub",
                onBack = onBack,
                actions = {
                    // The same affordance as a RuStore page: both sources behave alike.
                    entry?.let { catalogEntry ->
                        val subject = stringResource(R.string.github_share_subject, catalogEntry.title)
                        val chooserTitle = stringResource(R.string.details_share_chooser)
                        HubRoundIconButton(
                            icon = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.details_share),
                            onClick = {
                                shareLink(
                                    context = context,
                                    subject = subject,
                                    url = "https://github.com/${catalogEntry.repository.owner}/${catalogEntry.repository.name}",
                                    chooserTitle = chooserTitle
                                )
                            }
                        )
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
                bottom = 28.dp + LocalBottomBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            sourceSelector?.let { selector ->
                item(key = "github_source_selector") { selector() }
            }
            if (entry == null) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Warning,
                        title = stringResource(R.string.github_app_missing)
                    )
                }
                return@LazyColumn
            }

            // Who and what, and its tags, in one glass panel, as on a RuStore page.
            item {
                HubPanel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(
                            model = state.info?.avatarUrl ?: entry.iconUrl,
                            contentDescription = null,
                            size = 72.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                entry.title,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                entry.repository.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CategoryPill("GitHub")
                        state.info?.license?.let { CategoryPill(it) }
                        entry.categories.forEach { CategoryPill(it) }
                    }
                    if (state.info?.archived == true) {
                        Text(
                            stringResource(R.string.github_archived),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // The same "what am I about to install" summary the RuStore page shows, as tiles.
            item {
                val release = state.latestRelease
                val unknown = stringResource(R.string.github_fact_unknown)
                FactTiles(
                    listOfNotNull(
                        stringResource(R.string.github_fact_version) to (release?.tagName ?: unknown),
                        stringResource(R.string.github_fact_published) to (release?.publishedAt?.take(10) ?: unknown),
                        // The size shown must be the build the Install button will actually fetch.
                        stringResource(R.string.github_fact_size) to
                            (state.recommendedAsset(deviceAbis, deviceSdk)?.let { formatSize(it.sizeBytes) } ?: unknown),
                        state.info?.stars?.let { stringResource(R.string.github_fact_stars) to it.toString() },
                        installedApp?.let { stringResource(R.string.github_fact_installed) to it.versionName },
                        installedApp?.let { stringResource(if (it.updateOwnerPackageName.isNullOrBlank()) R.string.github_fact_owner else R.string.github_fact_update_owner) to installerLabel(it) }
                    )
                )
            }

            when {
                state.loading -> item {
                    dev.wystore.ui.components.HubPanel(tint = MaterialTheme.colorScheme.primary) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WySpinner(size = 18.dp, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.details_loading_card),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        dev.wystore.ui.components.WyIndeterminateBar(modifier = Modifier.fillMaxWidth())
                    }
                }
                state.error != null -> item {
                    EmptyState(
                        icon = Icons.Outlined.Warning,
                        title = stringResource(R.string.github_load_failed),
                        message = state.error,
                        actionLabel = stringResource(R.string.common_retry),
                        onActionClick = onRetry
                    )
                }
            }

            // One primary action, like a RuStore card. Choosing a specific build is a small
            // secondary control rather than a list of every asset in the release.
            val recommended = state.recommendedAsset(deviceAbis, deviceSdk)
            val handover = installedApp?.let { dev.wystore.ui.components.ownershipHandover(context, it) }
            val ownedByUs = handover == dev.wystore.data.OwnershipHandover.OWNED
            val installState = GitHubInstallStatePolicy.stateFor(
                installedVersionName = installedApp?.versionName,
                releaseTag = state.latestRelease?.tagName
            )
            // The page showed its Install button and nothing else while the install ran, so an
            // install waiting on a closed dialog had no visible state here at all.
            install?.let {
                item {
                    dev.wystore.ui.components.OperationProgress(
                        it,
                        onShowInstallDialog = onShowInstallDialog,
                        onCancelInstall = onCancelInstall,
                        onCancelDownload = onCancelDownload
                    )
                }
            }
            // While the queue has this repository in hand the card above is the action; a second
            // Install beside it started a second fetch of the same file.
            val installBusy = install?.status?.isInFlight == true
            if (managedApp != null && dev.wystore.data.GooglePlayUpdatePolicy.hasGooglePlayUpdate(managedApp, installedApp)) {
                item {
                    dev.wystore.ui.components.GooglePlayUpdateNotice(
                        managedApp, installedApp, continueChecksAfterGooglePlayUpdate, onOpenUpdateSettings
                    )
                }
            }
            if (!installBusy) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Laid out like a RuStore card: what is installed opens, and only a
                        // genuinely newer release is offered as an update. Choosing by "is it
                        // installed at all" offered "Update" for the build already running and
                        // reinstalled the same APK when pressed.
                        when (installState) {
                            GitHubInstallState.NotInstalled -> if (recommended != null) Button(
                                onClick = { onInstallAsset(recommended) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.github_install_primary)) }

                            GitHubInstallState.UpdateAvailable -> Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilledTonalButton(
                                    onClick = { installedApp?.let { onOpenInstalled(it.packageName) } },
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(R.string.common_open)) }
                                if (recommended != null) {
                                    Button(
                                        onClick = { onInstallAsset(recommended) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text(stringResource(R.string.github_update_primary)) }
                                }
                                installedApp?.let { UninstallIconButton(it.packageName) }
                            }

                            // A regular update cannot downgrade the installed app. A separate
                            // ownership handover below explains the reinstall before removal.
                            GitHubInstallState.InstalledNewer -> Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilledTonalButton(
                                    onClick = { installedApp?.let { onOpenInstalled(it.packageName) } },
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(R.string.common_open)) }
                                installedApp?.let { UninstallIconButton(it.packageName) }
                            }

                            GitHubInstallState.Current,
                            GitHubInstallState.Unknown -> Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilledTonalButton(
                                    onClick = { installedApp?.let { onOpenInstalled(it.packageName) } },
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(R.string.common_open)) }
                                if (ownedByUs && recommended != null) {
                                    FilledTonalButton(
                                        onClick = { onInstallAsset(recommended) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text(stringResource(R.string.github_reinstall)) }
                                }
                                installedApp?.let { UninstallIconButton(it.packageName) }
                            }
                        }
                        if (handover == dev.wystore.data.OwnershipHandover.REINSTALL && recommended != null) {
                            FilledTonalButton(
                                onClick = { onTransferAsset(recommended) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.details_take_over)) }
                        }
                        // An app on the phone that Wy Store does not look after yet - an APK from
                        // this repository installed by hand, typically - is accepted as it is.
                        // The page offered only a reinstall, and nothing at all when the phone ran
                        // a build newer than the release, so AmneziaVPN could not be accepted here.
                        if (installedApp != null && !installedManaged) {
                            Button(
                                onClick = onAdoptInstalled,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.github_adopt_installed)) }
                            Text(
                                stringResource(
                                    if (installedApp.installerPackageName == "com.android.vending" && !continueChecksAfterGooglePlayUpdate)
                                        R.string.github_adopt_google_paused_hint else R.string.github_adopt_installed_hint
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (installState == GitHubInstallState.InstalledNewer) {
                            Text(
                                stringResource(
                                    R.string.github_installed_newer,
                                    installedApp?.versionName.orEmpty()
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (handover == dev.wystore.data.OwnershipHandover.REINSTALL && recommended != null) {
                            Text(
                                stringResource(R.string.details_take_over_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (handover == dev.wystore.data.OwnershipHandover.UNSUPPORTED_ANDROID ||
                            handover == dev.wystore.data.OwnershipHandover.UNSUPPORTED_INSTALLER) {
                            dev.wystore.ui.components.OwnershipHandoverNotice(handover)
                        }
                        if (recommended != null) {
                            Text(
                                stringResource(
                                    R.string.github_selected_asset,
                                    recommended.name,
                                    formatSize(recommended.sizeBytes)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.apkAssets.size > 1 || (recommended == null && state.apkAssets.isNotEmpty())) {
                            HubTextAction(
                                onClick = { showAllAssets = !showAllAssets },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    if (showAllAssets) stringResource(R.string.github_hide_versions)
                                    else stringResource(R.string.github_other_version),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                if (showAllAssets) {
                    items(state.apkAssets.filter { it.id != recommended?.id }, key = { it.id }) { asset ->
                        WyCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(asset.name, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        formatSize(asset.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = { onInstallAsset(asset) }) {
                                    Text(stringResource(R.string.common_install))
                                }
                            }
                        }
                    }
                }
            }
            if (recommended == null && !installBusy && !state.loading && state.error == null) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Warning,
                        title = stringResource(if (state.apkAssets.isEmpty()) R.string.github_no_apk else R.string.queue_error_incompatible)
                    )
                }
            }

            val description = state.info?.description?.takeIf { it.isNotBlank() }
                ?: entry.summary.takeIf { it.isNotBlank() }
            if (description != null) {
                item { WyDivider() }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = stringResource(R.string.github_about_section))
                        Text(description, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            val screenshots = state.info?.screenshots.orEmpty()
            if (screenshots.isNotEmpty()) {
                item { WyDivider() }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = stringResource(R.string.github_screenshots))
                        LazyRow(
                            modifier = Modifier.bleedToScreenEdges(),
                            contentPadding = PaddingValues(horizontal = ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(screenshots, key = { it }) { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .height(320.dp)
                                        .clip(MaterialTheme.shapes.large)
                                )
                            }
                        }
                    }
                }
            }

            state.latestRelease?.description?.takeIf { it.isNotBlank() }?.let { notes ->
                item { WyDivider() }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(title = stringResource(R.string.github_changelog_section))
                        WyCard(modifier = Modifier.fillMaxWidth()) {
                            ReleaseNotesText(
                                notes.take(4000),
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (state.releases.size > 1) {
                item {
                    FilledTonalButton(
                        onClick = { showAllReleases = !showAllReleases },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (showAllReleases) stringResource(R.string.github_hide_releases)
                            else stringResource(R.string.github_all_releases, state.releases.size)
                        )
                    }
                }
                if (showAllReleases) {
                    items(state.releases, key = { it.id }) { release ->
                        WyCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenRelease(release) }
                        ) {
                            Column(
                                Modifier
                                    .padding(14.dp)
                                    .alpha(if (release.assets.isNotEmpty()) 1f else MUTED_ALPHA),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        release.tagName,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (release.prerelease) {
                                        StateBadge(text = stringResource(R.string.github_prerelease))
                                    }
                                }
                                Text(
                                    listOfNotNull(
                                        release.publishedAt?.take(10),
                                        if (release.assets.isNotEmpty()) {
                                            stringResource(R.string.github_release_assets, release.assets.size)
                                        } else {
                                            stringResource(R.string.github_no_android_build)
                                        }
                                    ).joinToString(" Â· "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item { SourceDisclaimer(sourceLine = stringResource(R.string.disclaimer_source_github)) }
        }
    }
}

