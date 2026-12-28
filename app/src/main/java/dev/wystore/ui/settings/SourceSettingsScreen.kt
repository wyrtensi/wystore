package dev.wystore.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wystore.R
import dev.wystore.data.GitHubApiCache
import dev.wystore.data.GitHubRepository
import dev.wystore.data.GitHubTokenStore
import dev.wystore.data.StoreSettings
import dev.wystore.data.fdroid.FDroidRepositories
import dev.wystore.ui.components.HubPageHeader
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.HubWideButton
import dev.wystore.ui.components.LocalBottomBarInset
import dev.wystore.ui.components.ScreenPadding
import dev.wystore.ui.components.WyCard
import dev.wystore.ui.components.WyDivider
import dev.wystore.ui.components.WyIconButton
import dev.wystore.ui.components.HubHeaderLayoutPolicy
import dev.wystore.ui.components.activeLocale
import dev.wystore.ui.components.fadingTopEdge
import dev.wystore.ui.components.sourceTint
import dev.wystore.ui.components.switchRow
import dev.wystore.ui.library.LibraryDateFormatting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSettingsScreen(
    settings: StoreSettings,
    githubRepositoriesCount: Int,
    onUpdateSettings: (StoreSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    libraryAppsCount: Int = 0,
    libraryUpdatedAtMillis: Long? = null,
    libraryRefreshing: Boolean = false,
    onRefreshLibraryCatalog: (() -> Unit)? = null,
    githubRepositories: List<GitHubRepository> = emptyList(),
    onAddGitHubRepository: ((String) -> Unit)? = null,
    onRemoveGitHubRepository: ((GitHubRepository) -> Unit)? = null,
    onOpenGitHub: (() -> Unit)? = null,
    onSetFDroidEnabled: ((Boolean) -> Unit)? = null,
    onSetFDroidIzzyEnabled: ((Boolean) -> Unit)? = null,
    onAddFDroidRepository: ((String, String?, String?) -> Boolean)? = null,
    onRemoveFDroidRepository: ((String) -> Unit)? = null,
    onToggleFDroidRepository: ((String, Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val githubTokenStore = remember(context) { GitHubTokenStore(context) }
    var githubTokenSaved by remember(githubTokenStore) { mutableStateOf(githubTokenStore.hasToken()) }
    var githubTokenExpanded by rememberSaveable { mutableStateOf(false) }
    // Deliberately not rememberSaveable so the raw PAT is never written into saved instance state.
    var githubTokenInput by remember { mutableStateOf("") }
    var githubTokenError by remember { mutableStateOf(false) }

    var githubInput by rememberSaveable { mutableStateOf("") }
    var githubInputError by rememberSaveable { mutableStateOf(false) }

    var fdroidUrlInput by rememberSaveable { mutableStateOf("") }
    var fdroidNameInput by rememberSaveable { mutableStateOf("") }
    var fdroidUrlError by rememberSaveable { mutableStateOf(false) }

    val submitGitHubToken = {
        if (GitHubTokenStore.isValid(githubTokenInput)) {
            githubTokenStore.save(githubTokenInput)
            coroutineScope.launch(Dispatchers.IO) {
                GitHubApiCache.shared(context).clearNegativeEntries()
            }
            githubTokenSaved = githubTokenStore.hasToken()
            githubTokenInput = ""
            githubTokenError = false
        } else {
            githubTokenError = true
        }
    }

    val clearGitHubToken = {
        githubTokenStore.clear()
        githubTokenSaved = false
        githubTokenInput = ""
        githubTokenError = false
    }

    val submitGitHub = {
        val trimmed = githubInput.trim()
        if (SettingsPolicy.isValidGitHubInput(trimmed)) {
            githubInputError = false
            onAddGitHubRepository?.invoke(trimmed)
            githubInput = ""
        } else {
            githubInputError = true
        }
    }

    val submitFDroidRepo = {
        val rawUrl = fdroidUrlInput.trim()
        val rawName = fdroidNameInput.trim().takeIf { it.isNotEmpty() }
        if (SettingsPolicy.isValidFDroidUrl(rawUrl)) {
            val ok = if (onAddFDroidRepository != null) {
                onAddFDroidRepository(rawUrl, rawName, null)
            } else {
                val created = runCatching { FDroidRepositories.createCustom(rawUrl, rawName) }.getOrNull()
                if (created != null) {
                    val updated = settings.fdroidRepositories.filterNot {
                        it.baseUrl.equals(created.baseUrl, ignoreCase = true) || it.id == created.id
                    } + created
                    onUpdateSettings(settings.copy(fdroidRepositories = updated))
                    true
                } else false
            }
            if (ok) {
                fdroidUrlError = false
                fdroidUrlInput = ""
                fdroidNameInput = ""
            } else {
                fdroidUrlError = true
            }
        } else {
            fdroidUrlError = true
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HubPageHeader(
                title = stringResource(R.string.settings_hub_sources_title),
                eyebrow = stringResource(R.string.settings_title),
                onBack = onBack
            )
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .fadingTopEdge()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ScreenPadding,
                    end = ScreenPadding,
                    top = HubHeaderLayoutPolicy.CONTENT_TOP_SPACING_DP.dp,
                    bottom = 24.dp + LocalBottomBarInset.current
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. RuStore
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HubTag("RuStore", tint = sourceTint("RuStore"))
                        HubTag(stringResource(R.string.onboarding_rustore_included))
                    }
                    Text(
                        stringResource(R.string.sources_rustore_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2. Wy Store Library
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubTag("Wy Store", tint = sourceTint("Wy Store"))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .switchRow(settings.libraryEnabled) {
                                onUpdateSettings(settings.copy(libraryEnabled = it))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Wy Store", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = settings.libraryEnabled, onCheckedChange = null)
                    }
                    Text(
                        stringResource(R.string.sources_library_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.libraryEnabled) {
                        WyDivider()
                        val locale = activeLocale()
                        val updatedLabel = remember(libraryUpdatedAtMillis, locale) {
                            libraryUpdatedAtMillis?.let { millis ->
                                LibraryDateFormatting.formatCompactDate(timeMillis = millis, locale = locale)
                            }
                        }
                        val statusText = when {
                            libraryAppsCount <= 0 -> stringResource(R.string.sources_library_status_empty)
                            updatedLabel != null -> stringResource(
                                R.string.sources_library_status_updated,
                                libraryAppsCount,
                                updatedLabel
                            )
                            else -> stringResource(R.string.sources_library_status_count, libraryAppsCount)
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onRefreshLibraryCatalog != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                FilledTonalButton(
                                    onClick = onRefreshLibraryCatalog,
                                    enabled = !libraryRefreshing
                                ) {
                                    if (libraryRefreshing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.sources_library_refreshing),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.sources_library_refresh),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. GitHub Releases + inline custom repo add/manage
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubTag("GitHub Releases", tint = sourceTint("GitHub"))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(settings.githubEnabled) { onUpdateSettings(settings.copy(githubEnabled = it)) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sources_github_enable), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(
                                    R.string.sources_github_enable_subtitle,
                                    githubRepositories.size.coerceAtLeast(githubRepositoriesCount)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.githubEnabled, onCheckedChange = null)
                    }

                    if (settings.githubEnabled) {
                        WyDivider()
                        Text(
                            stringResource(R.string.settings_v2_github_add_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        OutlinedTextField(
                            value = githubInput,
                            onValueChange = {
                                githubInput = it
                                if (githubInputError) githubInputError = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    stringResource(R.string.settings_v2_github_add_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            isError = githubInputError,
                            supportingText = if (githubInputError) {
                                { Text(stringResource(R.string.settings_v2_github_invalid)) }
                            } else null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitGitHub() })
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            Button(
                                onClick = submitGitHub,
                                enabled = githubInput.isNotBlank() && onAddGitHubRepository != null
                            ) {
                                Text(stringResource(R.string.settings_v2_github_add_button))
                            }
                        }

                        if (githubRepositories.isNotEmpty()) {
                            WyDivider()
                            Text(
                                stringResource(R.string.settings_v2_github_saved_repos, githubRepositories.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            githubRepositories.forEachIndexed { index, repo ->
                                if (index > 0) WyDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            repo.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            repo.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (onRemoveGitHubRepository != null) {
                                        WyIconButton(onClick = { onRemoveGitHubRepository(repo) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = stringResource(R.string.settings_v2_fdroid_remove),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        WyDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { githubTokenExpanded = !githubTokenExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_v2_github_token_title),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            HubTag(
                                text = stringResource(
                                    if (githubTokenSaved) R.string.settings_v2_github_token_status_saved
                                    else R.string.settings_v2_github_token_status_not_set
                                ),
                                tint = if (githubTokenSaved) MaterialTheme.colorScheme.primary else null
                            )
                            Icon(
                                imageVector = if (githubTokenExpanded) {
                                    Icons.Outlined.KeyboardArrowUp
                                } else {
                                    Icons.Outlined.KeyboardArrowDown
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = githubTokenExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_v2_github_token_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = githubTokenInput,
                                    onValueChange = {
                                        githubTokenInput = it
                                        if (githubTokenError) githubTokenError = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    placeholder = {
                                        Text(
                                            text = stringResource(
                                                if (githubTokenSaved) {
                                                    R.string.settings_v2_github_token_replace_placeholder
                                                } else {
                                                    R.string.settings_v2_github_token_placeholder
                                                }
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    isError = githubTokenError,
                                    supportingText = if (githubTokenError) {
                                        { Text(stringResource(R.string.settings_v2_github_token_invalid)) }
                                    } else null,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        autoCorrectEnabled = false,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { submitGitHubToken() })
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                ) {
                                    if (githubTokenSaved) {
                                        OutlinedButton(onClick = clearGitHubToken) {
                                            Text(
                                                stringResource(R.string.settings_v2_github_token_clear),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = submitGitHubToken,
                                        enabled = githubTokenInput.isNotBlank()
                                    ) {
                                        Text(
                                            stringResource(R.string.settings_v2_github_token_save),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (onOpenGitHub != null) {
                            HubWideButton(
                                text = stringResource(R.string.settings_v2_github_open_catalog),
                                onClick = onOpenGitHub
                            )
                        }
                    }
                }
            }

            // 4. F-Droid + IzzyOnDroid preset + custom HTTPS repositories
            WyCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubTag(stringResource(R.string.source_fdroid))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .switchRow(settings.fdroidEnabled) { enabled ->
                                if (onSetFDroidEnabled != null) onSetFDroidEnabled(enabled)
                                else onUpdateSettings(settings.copy(fdroidEnabled = enabled))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.settings_v2_fdroid_enable),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                stringResource(R.string.settings_v2_fdroid_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.fdroidEnabled, onCheckedChange = null)
                    }

                    if (settings.fdroidEnabled) {
                        WyDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .switchRow(settings.fdroidIzzyEnabled) { enabled ->
                                    if (onSetFDroidIzzyEnabled != null) onSetFDroidIzzyEnabled(enabled)
                                    else onUpdateSettings(settings.copy(fdroidIzzyEnabled = enabled))
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.settings_v2_fdroid_izzy_title),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    stringResource(R.string.settings_v2_fdroid_izzy_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = settings.fdroidIzzyEnabled, onCheckedChange = null)
                        }

                        WyDivider()
                        Text(
                            stringResource(R.string.settings_v2_fdroid_custom_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (settings.fdroidRepositories.isNotEmpty()) {
                            settings.fdroidRepositories.forEachIndexed { index, repo ->
                                if (index > 0) WyDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            repo.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            repo.baseUrl,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = repo.enabled,
                                        onCheckedChange = { enabled ->
                                            if (onToggleFDroidRepository != null) {
                                                onToggleFDroidRepository(repo.id, enabled)
                                            } else {
                                                onUpdateSettings(
                                                    settings.copy(
                                                        fdroidRepositories = settings.fdroidRepositories.map {
                                                            if (it.id == repo.id) it.copy(enabled = enabled) else it
                                                        }
                                                    )
                                                )
                                            }
                                        }
                                    )
                                    WyIconButton(
                                        onClick = {
                                            if (onRemoveFDroidRepository != null) {
                                                onRemoveFDroidRepository(repo.id)
                                            } else {
                                                onUpdateSettings(
                                                    settings.copy(
                                                        fdroidRepositories = settings.fdroidRepositories.filterNot {
                                                            it.id == repo.id
                                                        }
                                                    )
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.settings_v2_fdroid_remove),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            WyDivider()
                        }

                        OutlinedTextField(
                            value = fdroidUrlInput,
                            onValueChange = {
                                fdroidUrlInput = it
                                if (fdroidUrlError) fdroidUrlError = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    stringResource(R.string.settings_v2_fdroid_url_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            isError = fdroidUrlError,
                            supportingText = if (fdroidUrlError) {
                                { Text(stringResource(R.string.settings_v2_fdroid_https_error)) }
                            } else null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next
                            )
                        )
                        OutlinedTextField(
                            value = fdroidNameInput,
                            onValueChange = { fdroidNameInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    stringResource(R.string.settings_v2_fdroid_name_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitFDroidRepo() })
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            FilledTonalButton(
                                onClick = submitFDroidRepo,
                                enabled = fdroidUrlInput.isNotBlank()
                            ) {
                                Text(stringResource(R.string.settings_v2_github_add_button))
                            }
                        }
                    }
                }
            }
        }
    }
}
