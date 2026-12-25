package dev.wystore.ui.catalog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.wystore.data.CatalogRepository
import dev.wystore.data.CuratedCategories
import dev.wystore.R
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreCategory
import dev.wystore.localization.AppLocaleController
import dev.wystore.localization.SourceTextResolver
import dev.wystore.settings.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryUiState(
    val slug: String = "",
    val title: String = "",
    val titleRes: Int? = null,
    val apps: List<StoreApp> = emptyList(),
    val page: Int = 1,
    val lastPage: Int? = null,
    val loading: Boolean = false,
    val stale: Boolean = false,
    val error: String? = null,
    /** The page that failed to load, when it is not the one on screen - "Next" with no network. */
    val failedPage: Int? = null
) {
    /**
     * Which page "Retry" loads. A failed "Next" leaves the previous page's apps on screen and
     * [page] where it was; retrying [page] would reload what is already shown.
     */
    val retryPage: Int get() = failedPage ?: page

    /** A failure the empty-list message cannot show, because there is a list. */
    val failedOverList: Boolean get() = error != null && apps.isNotEmpty()

    val canGoBack: Boolean get() = page > 1 && !loading
    val canGoForward: Boolean get() = !loading && (lastPage == null || page < lastPage)
}

class CategoryViewModel(
    application: Application,
    private val catalogRepository: CatalogRepository
) : AndroidViewModel(application) {

    /** Spelled out for the reflective default AndroidViewModelFactory; see [HomeViewModel]. */
    constructor(application: Application) : this(application, CatalogRepository.getInstance(application))

    private val _uiState = MutableStateFlow(CategoryUiState())
    val uiState: StateFlow<CategoryUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    private fun localizedAppContext(): android.content.Context =
        AppLocaleController.localizedContext(
            getApplication(),
            SettingsRepository(getApplication()).currentSettings().language
        )

    fun open(category: StoreCategory) {
        if (_uiState.value.slug == category.slug && _uiState.value.apps.isNotEmpty()) return
        // Same rule as the tile on Home.
        val titleRes = dev.wystore.ui.components.CategoryLabels.titleRes(category)
        val title = titleRes?.let { localizedAppContext().getString(it) } ?: category.title
        _uiState.value = CategoryUiState(slug = category.slug, title = title, titleRes = titleRes)
        loadPage(1)
    }

    fun nextPage() {
        val state = _uiState.value
        if (!state.canGoForward) return
        loadPage(state.page + 1)
    }

    fun previousPage() {
        val state = _uiState.value
        if (!state.canGoBack) return
        loadPage(state.page - 1)
    }

    fun retry() = loadPage(_uiState.value.retryPage, forceRefresh = true)

    /** Reloads the currently open section when its backing catalogue was refreshed elsewhere. */
    fun refreshIfActive(slug: String) {
        if (_uiState.value.slug == slug) {
            loadPage(1, forceRefresh = false)
        }
    }

    private fun loadPage(page: Int, forceRefresh: Boolean = false) {
        // Paging taps arrive faster than a page loads; only the newest request may write state.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val slug = _uiState.value.slug
            val curated = CuratedCategories.find(slug)
            // Plain sections have a cached page on disk; showing it first turns a section reopened
            // from Home into an instant paint with a refresh behind it.
            if (!forceRefresh && curated == null && slug != "wy-foreign" && _uiState.value.apps.isEmpty()) {
                runCatching { catalogRepository.cachedCatalog(slug, page) }.getOrNull()?.let { cached ->
                    _uiState.update {
                        it.copy(apps = cached.apps, page = cached.page, lastPage = cached.lastPage)
                    }
                }
            }
            _uiState.update { it.copy(loading = true, error = null, failedPage = null) }
            runCatching {
                if (slug == "wy-foreign") {
                    val read = dev.wystore.data.library.WyStoreLibrarySource(getApplication()).foreign(forceRefresh)
                    dev.wystore.data.CatalogRepository.Result(dev.wystore.data.CatalogPage(read.value, 1, 1), read.stale, read.error?.cause)
                } else if (curated != null) catalogRepository.curatedCatalog(curated, forceRefresh)
                else catalogRepository.catalog(slug, page, forceRefresh)
            }
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            apps = result.value.apps,
                            page = result.value.page,
                            lastPage = result.value.lastPage,
                            loading = false,
                            stale = result.stale,
                            error = result.error?.let {
                                val ctx = localizedAppContext()
                                SourceTextResolver.describe(ctx, it) ?: ctx.getString(R.string.catalog_load_failed)
                            }
                        )
                    }
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _uiState.update {
                        it.copy(
                            loading = false,
                            failedPage = page,
                            error = localizedAppContext().let { ctx ->
                                SourceTextResolver.describe(ctx, error)
                                    ?: ctx.getString(R.string.catalog_load_failed)
                            }
                        )
                    }
                }
        }
    }
}
