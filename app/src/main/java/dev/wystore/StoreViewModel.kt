package dev.wystore

import android.os.Build
import dev.wystore.data.AndroidSdkCompatibility
import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.wystore.data.AppChangelog
import dev.wystore.data.AppPage
import dev.wystore.data.AppPages
import dev.wystore.data.SentenceJoin
import dev.wystore.data.DownloadProgress
import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubCatalogEntry
import dev.wystore.data.GitHubRelease
import dev.wystore.data.GitHubReleaseSource
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.RuStoreSource
import dev.wystore.data.SearchPage
import dev.wystore.data.SearchResultPolicy
import dev.wystore.data.StoreApp
import dev.wystore.data.StoreRepository
import dev.wystore.data.StoreSettings
import dev.wystore.data.UpdateCheckSummary
import dev.wystore.R
import dev.wystore.data.AdoptionOption
import dev.wystore.data.AdoptionPolicy
import dev.wystore.data.GitHubReleasePolicy
import dev.wystore.data.ManagedSource
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.BackupLocation
import dev.wystore.data.InstallSource
import dev.wystore.data.MeteredDownloadConsent
import dev.wystore.data.MeteredDownloadPolicy
import dev.wystore.data.isActiveNetworkMetered
import dev.wystore.data.PendingUpdate
import dev.wystore.data.local.toSnapshot
import dev.wystore.root.RootInstaller
import dev.wystore.root.RootSettingsGuard
import dev.wystore.updates.UpdateScheduler
import dev.wystore.updates.ManualInstallScheduler
import dev.wystore.updates.GitHubInstallScheduler
import dev.wystore.updates.InstalledUpdateMatcher
import dev.wystore.ui.github.GitHubAppUiState
import dev.wystore.ui.components.launchUninstall
import dev.wystore.data.CatalogRepository
import dev.wystore.localization.RootTextResolver
import dev.wystore.localization.SourceTextResolver
import dev.wystore.selfupdate.SelfUpdateChecker
import dev.wystore.selfupdate.SelfUpdateStatus
import dev.wystore.updates.PendingUpdateNotifier
import dev.wystore.updates.PendingUpdateCatalog
import dev.wystore.updates.PendingReinstall
import dev.wystore.updates.PendingReinstallStore
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.UnverifiedSourceConsent
import dev.wystore.updates.UnverifiedSourceStore
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import dev.wystore.settings.toStoreSettings
import dev.wystore.settings.toAppSettings
import dev.wystore.ui.search.SearchSuggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.UUID

enum class InstallQueueStatus {
    RESOLVING,
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY,
    INSTALLING,
    COMPLETE,
    CANCELED,
    FAILED
}

/**
 * How a durable queue row reads on screen.
 *
 * OFFER_NEXT is here for rows written by older versions: an install used to end there and stay,
 * which is why an updated app went on showing a queued, disabled button. Those rows are finished
 * installs and are reported as such.
 */
fun QueueState.toInstallQueueStatus(): InstallQueueStatus = when (this) {
    QueueState.AVAILABLE,
    QueueState.CHECKING -> InstallQueueStatus.QUEUED
    QueueState.DOWNLOADING -> InstallQueueStatus.DOWNLOADING
    QueueState.PAUSED -> InstallQueueStatus.PAUSED
    QueueState.VERIFYING -> InstallQueueStatus.VERIFYING
    // The download is finished and the item is waiting for the user to start the install, so cards
    // must offer Install rather than keep saying queued.
    QueueState.READY_TO_INSTALL,
    QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION,
    QueueState.AWAITING_USER_CONFIRMATION -> InstallQueueStatus.READY
    QueueState.INSTALLING -> InstallQueueStatus.INSTALLING
    QueueState.INSTALLED,
    QueueState.OFFER_NEXT -> InstallQueueStatus.COMPLETE
    QueueState.CANCELED,
    QueueState.SKIPPED -> InstallQueueStatus.CANCELED
    QueueState.FAILED -> InstallQueueStatus.FAILED
}

/**
 * How a row reads on the cards, where an install that has started must not offer Install again.
 *
 * [toInstallQueueStatus] calls a row READY until Android has the install, and the batch needs it
 * that way: a READY row after the handover is how it learns the dialog was dismissed. But the
 * handover takes seconds - the archive is verified again while the row is READY_TO_INSTALL, then the
 * installer session is written in AWAITING_USER_CONFIRMATION - and every card offered Install the
 * whole time. [startingInstall] is the package the batch has just asked the Activity to install.
 */
fun QueueState.toDisplayedStatus(packageName: String, startingInstall: String?): InstallQueueStatus = when {
    this == QueueState.AWAITING_USER_CONFIRMATION -> InstallQueueStatus.INSTALLING
    this == QueueState.READY_TO_INSTALL && packageName == startingInstall -> InstallQueueStatus.INSTALLING
    else -> toInstallQueueStatus()
}

/**
 * Whether the queue is actively working on the item, so the UI shows progress and holds its actions.
 *
 * Screens used to spell this out as "anything that is not COMPLETE or FAILED", which also caught
 * states in which nothing is running: a canceled download, or an install that had already finished,
 * left the app page with a disabled "Queued" button forever.
 */
val InstallQueueStatus.isInFlight: Boolean
    get() = when (this) {
        InstallQueueStatus.RESOLVING,
        InstallQueueStatus.QUEUED,
        InstallQueueStatus.DOWNLOADING,
        InstallQueueStatus.VERIFYING,
        InstallQueueStatus.INSTALLING -> true
        // Paused is a row with nothing running: the button that resumes it has to be live.
        InstallQueueStatus.PAUSED,
        InstallQueueStatus.READY,
        InstallQueueStatus.COMPLETE,
        InstallQueueStatus.CANCELED,
        InstallQueueStatus.FAILED -> false
    }

/**
 * Whether the queue already owns this package, so a second transfer must not be started for it.
 *
 * Wider than [isInFlight] by one state: a downloaded item waiting for the user is idle, but its
 * artifact is on disk and re-downloading it would be pure waste.
 */
val InstallQueueStatus.occupiesQueue: Boolean
    get() = isInFlight || this == InstallQueueStatus.READY

/**
 * The queue row that speaks for [packageName] now.
 *
 * A package collects rows: every finished update stays behind as history. The queue is ordered by
 * priority, so the first match was often an old row a button had created - finished long ago -
 * standing in front of the row a background check had just found. Cards then showed "Open" for
 * an app with an update downloading or waiting, and Wy Store's own page showed no download. The
 * row still being worked on wins, then one that stopped with an error, then whatever is left.
 */
fun List<InstallQueueItem>.rowFor(packageName: String): InstallQueueItem? =
    filter { it.packageName == packageName }.mostRelevant()

/**
 * The install of a release from [repository] that the GitHub screens report, if one is under way.
 *
 * Matched by repository, because the row's package name stays a placeholder until the APK is
 * verified. These screens used to keep their own copy of the row, made up as QUEUED when the
 * button was pressed and never updated, so "Queued - please do not close Wy Store" stayed for the
 * life of the process. Only work in progress and a failure are reported: a downloaded APK waiting
 * for the user is offered on Updates, and the progress card would draw it as a running spinner.
 */
fun List<InstallQueueItem>.githubRowFor(repository: GitHubRepository?): InstallQueueItem? {
    if (repository == null) return null
    return filter { it.githubRepository == repository }.mostRelevant()?.takeIf {
        it.status.isInFlight || it.status == InstallQueueStatus.FAILED ||
            it.errorCode == dev.wystore.updates.model.QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED
    }
}

private fun List<InstallQueueItem>.mostRelevant(): InstallQueueItem? {
    val newestTerminalOrCanceledAt = filter {
        it.status == InstallQueueStatus.COMPLETE || it.status == InstallQueueStatus.CANCELED
    }.maxOfOrNull { it.updatedAt }
    val candidates = filterNot { row ->
        row.status == InstallQueueStatus.FAILED &&
            newestTerminalOrCanceledAt != null &&
            newestTerminalOrCanceledAt > row.updatedAt
    }.ifEmpty { this }
    return candidates.minWithOrNull(
        compareBy<InstallQueueItem> { row ->
            when {
                // A download and an install can run side by side, so one app can have both: the
                // install is what is happening to the app on the phone right now.
                row.status == InstallQueueStatus.INSTALLING -> 0
                row.status.occupiesQueue || row.status == InstallQueueStatus.PAUSED -> 1
                row.status == InstallQueueStatus.FAILED || row.errorCode == dev.wystore.updates.model.QueueErrorCode.UPDATE_OWNERSHIP_UNCONFIRMED -> 2
                else -> 3
            }
        }.thenByDescending { it.updatedAt }
    )
}

data class InstallQueueItem(
    /** Durable queue row id; queue actions are addressed by it, not by package name. */
    val id: String = "",
    val packageName: String,
    val label: String,
    val status: InstallQueueStatus,
    /** What the source offers, so a row can say what is waiting rather than only that something is. */
    val versionName: String = "",
    val progress: DownloadProgress? = null,
    /** Typed reason, so the UI can render a localized message instead of the raw detail text. */
    val errorCode: dev.wystore.updates.model.QueueErrorCode? = null,
    val detail: String? = null,
    val githubRepository: GitHubRepository? = null,
    /**
     * Android is waiting for an answer in its dialog, which is not on screen: the app is in front
     * of it. The row then offers a way out instead of an "Installing" with nothing to press.
     */
    val awaitingConfirmation: Boolean = false,
    /** The dialog can be brought back; after a restart of the app it can only be cancelled. */
    val canShowDialogAgain: Boolean = false,
    val requiresUpdateOwnership: Boolean = false,
    val source: ManagedSource = if (githubRepository != null) ManagedSource.GITHUB else ManagedSource.RUSTORE,
    val pauseReason: dev.wystore.updates.QueuePauseReason? = null,
    val updatedAt: Long = 0L
)

/**
 * The question about a file the source would not vouch for, and where it was raised.
 *
 * A refused download names its row; an app already on the phone names the two fingerprints that
 * disagree, because there is no row and nothing has been fetched yet.
 */
data class UnverifiedSourcePrompt(
    val packageName: String,
    val label: String,
    val queueId: String? = null,
    val advertisedDigest: String? = null,
    val installedDigest: String? = null
)

data class UpdateCheckTask(
    val status: String,
    val detail: String? = null,
    val checked: Int = 0,
    val total: Int = 0,
    val updates: Int = 0,
    val active: Boolean = false,
    /**
     * Whether the check is on a thread right now rather than waiting for its constraints.
     *
     * The check button is disabled while a check is under way, and it used to read [active], which
     * is also true for a run that is merely queued. A check that could not start - no network it
     * was allowed to use, say - therefore disabled the only control that could enqueue a new one,
     * and the screen stayed on "queued" with nothing the user could do about it.
     */
    val running: Boolean = false
)

/**
 * What the store found when asked to take over an installed app, and what is being tried.
 *
 * Every option is shown and chosen, never taken silently: a replacement ends in an uninstall, and
 * an app with no source at all is not accepted. See [AdoptionPolicy].
 */
data class AdoptionPrompt(
    val app: InstalledApp,
    val loading: Boolean = true,
    val options: List<AdoptionOption> = emptyList(),
    /** RuStore could not be asked, so "it is not there" is not actually known. */
    val lookupFailed: Boolean = false,
    /** A typed repository link is being checked for an Android release. */
    val githubChecking: Boolean = false,
    val githubError: String? = null,
    /** Apps still waiting for a decision after this one, when several were accepted at once. */
    val waiting: Int = 0,
    val requestId: Long = 0L
)

/**
 * The "what's new" window for one app: the source's notes for the version it offers.
 *
 * Only the app page showed them, and an app whose update was waiting in the queue or already
 * downloaded could not be opened from there, so the notes could not be reached at the moment they
 * matter - before installing.
 */
data class WhatsNewPrompt(
    val packageName: String,
    val label: String,
    val githubRepository: GitHubRepository? = null,
    val loading: Boolean = true,
    val versionName: String? = null,
    val publishedAt: String? = null,
    val notes: String? = null,
    /** GitHub release notes are Markdown; RuStore's are plain text. */
    val markdown: Boolean = false,
    val error: String? = null
)

/** Several apps being accepted at once: how far the lookups have got. */
data class AdoptionBatch(val checked: Int, val total: Int)

data class SourceReplacementPrompt(
    val operation: Long,
    val choice: dev.wystore.data.AppSourceChoice,
    val label: String,
    val forceReinstall: Boolean = false,
    val preparing: Boolean = false,
    val staged: dev.wystore.updates.StagedSourceReplacement? = null,
    val consent: dev.wystore.data.SourceReplacementConsent? = null
)

data class StoreUiState(
    val reservedSourcePrompt: dev.wystore.data.ReservedSourcePrompt? = null,
    val query: String = "",
    val search: SearchPage? = null,
    val searchSuggestions: List<SearchSuggestion> = emptyList(),
    val selected: StoreApp? = null,
    /** Immediate loading card preview shown the moment an app icon or row is tapped. */
    val detailsPreview: dev.wystore.ui.details.DetailsLoadingPreview? = null,
    /** Previous version release notes fetched lazily when expanding "What's new". */
    val versionHistory: List<AppChangelog> = emptyList(),
    val versionHistoryLoading: Boolean = false,
    val sourceReplacement: SourceReplacementPrompt? = null,
    val sourceRemoval: dev.wystore.updates.PendingReinstall? = null,
    val sourceRecoveryFailure: PendingReinstall? = null,
    val sourceRecoveryBusy: Boolean = false,
    val installed: List<InstalledApp> = emptyList(),
    val selfInstalledApp: InstalledApp? = null,
    val installedLoaded: Boolean = false,
    val onboardingInitialized: Boolean = false,
    val managed: List<ManagedApp> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val shizukuStatus: dev.wystore.updates.ShizukuSnapshot = dev.wystore.updates.ShizukuSnapshot(
        status = dev.wystore.updates.ShizukuStatus.NOT_INSTALLED,
        isInstalled = false,
        binderAlive = false,
        permissionGranted = false
    ),
    val updateCheckTask: UpdateCheckTask? = null,
    val adoption: AdoptionPrompt? = null,
    val adoptionBatch: AdoptionBatch? = null,
    /** Packages RuStore answered "no such app" for on the last check. */
    val missingFromSource: Set<String> = emptySet(),
    val lastUpdateCheck: UpdateCheckSummary? = null,
    val rootAvailable: Boolean? = null,
    val busy: Boolean = false,
    val searching: Boolean = false,
    /**
     * Why the last search has no results, when it failed. Told only by a snackbar, a search made
     * without a network left the screen saying "nothing found" for an app RuStore does have.
     */
    val searchError: String? = null,
    val detailsLoading: Boolean = false,
    val operation: String? = null,
    val downloadProgress: DownloadProgress? = null,
    val installQueue: List<InstallQueueItem> = emptyList(),
    val pendingUpdates: List<PendingUpdate> = emptyList(),
    val message: String? = null,
    val githubRepositories: List<GitHubRepository> = emptyList(),
    val githubActiveRepository: GitHubRepository? = null,
    val githubReleases: List<GitHubRelease> = emptyList(),
    val githubSelectedRelease: GitHubRelease? = null,
    val githubLoading: Boolean = false,
    /** GitHub catalogue entries matching the current search query. */
    val githubSearchResults: List<GitHubCatalogEntry> = emptyList(),
    val libraryCards: List<dev.wystore.data.library.LibraryCard> = emptyList(),
    val libraryUpdatedAtMillis: Long? = null,
    val libraryRefreshing: Boolean = false,
    val libraryError: String? = null,
    val fdroidResults: List<StoreApp> = emptyList(),
    val fdroidPicks: List<StoreApp> = emptyList(),
    val fdroidKnownPackages: Set<String> = emptySet(),
    val fdroidCategories: List<dev.wystore.data.fdroid.FDroidCategorySummary> = emptyList(),
    val fdroidCustomRepos: List<dev.wystore.data.fdroid.FDroidRepositoryConfig> = emptyList(),
    val fdroidLoading: Boolean = false,
    val fdroidError: String? = null,
    val knownRuStorePackages: Set<String> = emptySet(),
    val ruStoreNotFoundPackages: Set<String> = emptySet(),
    val githubApp: GitHubAppUiState = GitHubAppUiState(),
    val selfUpdate: SelfUpdateStatus = SelfUpdateStatus.Idle,
    /** The full review list is being fetched for the open app page. */
    val reviewsLoading: Boolean = false,
    /** Packages whose full review list has already been fetched in this session. */
    val fullReviewsLoaded: Set<String> = emptySet(),
    /** Packages left in an "update everything" run, in the order they will be installed. */
    /** Set while the "this is mobile data" question is on screen; see [StoreViewModel.askOnMeteredNetwork]. */
    val meteredDownloadPrompt: Boolean = false,
    /**
     * The queue row whose "the source could not confirm this file" question is on screen.
     *
     * Held here rather than on a screen because the row it belongs to shows up on Home, Search,
     * the app page, the library and the queue, and the question is the same one everywhere.
     */
    val unverifiedSource: UnverifiedSourcePrompt? = null,
    val whatsNew: WhatsNewPrompt? = null,
    val installAllRemaining: List<String> = emptyList(),
    /** The app whose confirmation dialog is up, if the queue is working through a batch. */
    val installAllCurrent: String? = null,
    /**
     * Catalogue icons for packages the queue is carrying.
     *
     * Queue rows hold no icon and an app that is not installed has none on the device either, so
     * "ready to install" showed a package name next to an empty square.
     */
    val packageIcons: Map<String, String> = emptyMap(),
    /** Icons lazily fetched for onboarding step 4 starter app categories. */
    val onboardingStarterIcons: Map<String, String> = emptyMap()
)

class StoreViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StoreRepository(application)
    val settingsRepository = dev.wystore.settings.SettingsRepository(application)
    private val source = RuStoreSource.getInstance(application)
    private val githubSource = GitHubReleaseSource(application)
    private val fdroidSource = dev.wystore.data.fdroid.FDroidSource.getInstance(application)
    private val shizukuInstaller = dev.wystore.updates.ShizukuInstaller(application)
    private var shizukuListenerHandle: AutoCloseable? = null
    private val installer = RootInstaller()
    private val queueRepository = QueueRepository.getInstance(application)
    private val selfUpdateChecker = SelfUpdateChecker(application)
    private val autoInstallStore = dev.wystore.updates.AutoInstallStore(application)
    private var queueReplacementJob: Job? = null

    /** The app an "update all" run is waiting on right now, or null when nothing is in flight. */
    private var installAllCurrent: String? = null

    /** Whether [installAllCurrent] has already been handed to Android's installer. */
    private var installAllHandedOver: Boolean = false
    private val catalogRepository = CatalogRepository.getInstance(application)
    private val notFoundCache = dev.wystore.data.StoreNotFoundCache(application)
    val queueCoordinator = dev.wystore.updates.QueueCoordinator(application)
    val offeredNext = queueCoordinator.offeredNext
    private val workManager = WorkManager.getInstance(application)

    /**
     * Held as fields on purpose.
     *
     * `getWorkInfosForUniqueWorkLiveData` builds a new LiveData on every call. Observing the
     * result of an inline call left nothing holding it, so it could be collected together with its
     * observer — and `onCleared` then removed the observer from a third, freshly built instance
     * that never had it. In practice the check card stayed on "queued" forever and the check
     * button, disabled while a check is active, never came back.
     */
    private val manualCheckWorkInfos =
        workManager.getWorkInfosForUniqueWorkLiveData(UpdateScheduler.MANUAL_CHECK_WORK_NAME)
    private val checkSummaryAnnouncer = dev.wystore.background.CheckSummaryAnnouncer()
    private val updateCheckObserver = Observer<List<WorkInfo>> { infos ->
        // REPLACE leaves the superseded runs in this list, so a run still in flight is what the UI
        // should follow; the newest finished one is the fallback.
        val activeInfo = infos.firstOrNull { !it.state.isFinished }
        val finishedInfos = infos.filter { it.state.isFinished }
        val info = activeInfo ?: finishedInfos.lastOrNull()
        if (info == null) {
            checkSummaryAnnouncer.onSnapshot(
                finishedIds = emptyList(),
                activeId = null,
                terminalId = null,
                terminalCancelled = false
            )
            return@Observer
        }
        val progress = info.progress
        val terminal = info.state in setOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.FAILED, WorkInfo.State.CANCELLED)
        val status = progress.getString("status") ?: when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "QUEUED"
            WorkInfo.State.RUNNING -> "CHECKING"
            WorkInfo.State.SUCCEEDED -> "COMPLETE"
            WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> "FAILED"
        }
        val detail = progress.getString("detail")
            ?: info.outputData.getString("detail")
            ?: if (info.state == WorkInfo.State.FAILED) string(R.string.vm_update_check_failed) else null
        val task = UpdateCheckTask(
            status = status,
            detail = detail,
            checked = progress.getInt("checked", info.outputData.getInt("checked", 0)),
            total = progress.getInt("total", info.outputData.getInt("total", 0)),
            updates = progress.getInt("updates", info.outputData.getInt("updates", 0)),
            active = !terminal,
            running = info.state == WorkInfo.State.RUNNING
        )
        _state.update { it.copy(updateCheckTask = task) }
        val shouldAnnounce = checkSummaryAnnouncer.onSnapshot(
            finishedIds = finishedInfos.map { it.id },
            activeId = activeInfo?.id,
            terminalId = if (terminal) info.id else null,
            terminalCancelled = info.state == WorkInfo.State.CANCELLED
        )
        if (shouldAnnounce) {
            refreshLibrary()
            detail?.let { summary -> _state.update { it.copy(message = summary) } }
        }
    }
    private fun localizedAppContext(): android.content.Context =
        dev.wystore.localization.AppLocaleController.localizedContext(
            getApplication(),
            repository.settings().language
        )

    /** Shorthand for the many user-facing messages this ViewModel puts into the snackbar. */
    private fun string(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        localizedAppContext().getString(id, *args)

    private val _state = MutableStateFlow(StoreUiState())
    val state: StateFlow<StoreUiState> = _state.asStateFlow()

    /**
     * The package the Activity should hand to the system installer next.
     *
     * Installing needs an Activity for Android's confirmation dialog, so the ViewModel asks rather
     * than installs. This is what makes "update everything" run through the whole list instead of
     * stopping after the first one.
     */
    private val _installRequest = MutableStateFlow<String?>(null)
    val installRequest: StateFlow<String?> = _installRequest.asStateFlow()
    private val batchDriver = InstallBatchDriver()
    private var batchGeneration = 0L
    private val automaticInstallPackages = mutableSetOf<String>()

    private val _navigationRequest = MutableStateFlow<String?>(null)
    val navigationRequest: StateFlow<String?> = _navigationRequest.asStateFlow()

    fun openLibraryFromNotification() {
        clearDetails()
        _navigationRequest.value = "library"
    }

    fun openGooglePlayUpdateSettings() {
        clearDetails()
        closeGitHubApp()
        _navigationRequest.value = "google_play_settings"
    }

    fun consumeNavigationRequest() {
        _navigationRequest.value = null
    }

    fun dismissReservedSourcePrompt() {
        _state.update { it.copy(reservedSourcePrompt = null) }
    }

    fun openReservedSourceSettings(target: dev.wystore.data.ReservedSourceTarget) {
        dismissReservedSourcePrompt()
        clearDetails()
        closeGitHubApp()
        _navigationRequest.value = when (target) {
            dev.wystore.data.ReservedSourceTarget.SOURCES -> "source_settings"
            dev.wystore.data.ReservedSourceTarget.ABOUT -> "about_settings"
        }
    }

    private fun showReservedSource(error: SourceError, backupFailed: Boolean = false): Boolean {
        val prompt = dev.wystore.data.ReservedSourcePrompt.from(error, backupFailed) ?: return false
        _state.update { it.copy(reservedSourcePrompt = prompt) }
        return true
    }

    private fun showReservedSource(error: Throwable, backupFailed: Boolean = false): Boolean =
        (error as? SourceFormatException)?.let { showReservedSource(it.error, backupFailed) } ?: false

    fun consumeInstallRequest() {
        _installRequest.value = null
    }

    /**
     * An install asked for by a notification's own button rather than from a screen.
     *
     * The pending list is filled by a flow, so opened cold from the shade the state is still empty
     * when the intent arrives and asking straight away would report the APK as missing. This waits
     * for the item to turn up instead, and gives up quietly if it never does.
     */
    fun requestInstallFromNotification(packageName: String?) {
        viewModelScope.launch {
            val pending = withTimeoutOrNull(NOTIFICATION_INSTALL_WAIT_MILLIS) {
                queueRepository.observePendingUpdates().first { list ->
                    if (packageName == null) list.isNotEmpty() else list.any { it.packageName == packageName }
                }
            } ?: return@launch
            _state.update { it.copy(pendingUpdates = pending) }
            // Through the queue, not straight at the Activity: a batch may already be working, and
            // Android confirms one install at a time - two dialogs at once loses one of them.
            if (packageName == null) updateAll() else requestInstall(packageName)
        }
    }

    override fun onCleared() {
        runCatching { shizukuListenerHandle?.close() }
        shizukuListenerHandle = null
        manualCheckWorkInfos.removeObserver(updateCheckObserver)
        super.onCleared()
    }

    private var searchJob: Job? = null
    private var suggestJob: Job? = null
    private var fdroidSearchJob: Job? = null
    private var fdroidCategoriesLoaded = false
    private var activeFDroidSearchCategory: String? = null
    private var lastFDroidSearchKey: Pair<String, String?>? = null
    private var versionHistoryJob: Job? = null
    private var versionHistoryLoadedAppId: Long? = null

    private fun currentLocaleTag(): String =
        dev.wystore.localization.AppLocaleController.effectiveLocaleTag(
            getApplication(),
            repository.settings().language
        )

    fun refreshShizukuStatus() {
        _state.update { it.copy(shizukuStatus = shizukuInstaller.snapshot()) }
    }

    fun requestShizukuPermission(): Boolean {
        val requested = shizukuInstaller.requestPermission()
        refreshShizukuStatus()
        return requested
    }

    fun setPreferredInstallMethod(method: dev.wystore.updates.PreferredInstallMethod) {
        val current = repository.settings()
        val isRoot = method == dev.wystore.updates.PreferredInstallMethod.ROOT
        saveSettings(
            current.copy(
                preferredInstallMethod = method,
                rootSilentInstallEnabled = isRoot,
                backgroundRootUpdates = isRoot
            )
        )
        when (method) {
            dev.wystore.updates.PreferredInstallMethod.SHIZUKU -> refreshShizukuStatus()
            dev.wystore.updates.PreferredInstallMethod.ROOT -> if (_state.value.rootAvailable == null) checkRoot()
            dev.wystore.updates.PreferredInstallMethod.STANDARD -> Unit
        }
    }

    fun setUpdateNotificationSoundEnabled(enabled: Boolean) {
        saveSettings(repository.settings().copy(updateNotificationSoundEnabled = enabled))
    }

    fun setDeltaPatchingEnabled(enabled: Boolean) {
        saveSettings(repository.settings().copy(deltaPatchingEnabled = enabled))
    }

    fun completeOnboarding() {
        saveSettings(repository.settings().copy(onboardingCompleted = true))
    }

    fun setFDroidEnabled(enabled: Boolean) {
        saveSettings(repository.settings().copy(fdroidEnabled = enabled))
        if (enabled) {
            loadFDroidCategories(forceRefresh = false)
        } else {
            fdroidSearchJob?.cancel()
            lastFDroidSearchKey = null
            fdroidCategoriesLoaded = false
            _state.update {
                it.copy(
                    fdroidResults = emptyList(),
                    fdroidPicks = emptyList(),
                    fdroidKnownPackages = emptySet(),
                    fdroidCategories = emptyList(),
                    fdroidLoading = false,
                    fdroidError = null
                )
            }
        }
    }

    fun setFDroidIzzyEnabled(enabled: Boolean) {
        saveSettings(repository.settings().copy(fdroidIzzyEnabled = enabled))
        lastFDroidSearchKey = null
        if (_state.value.settings.fdroidEnabled) {
            loadFDroidCategories(forceRefresh = true)
        }
    }

    fun addFDroidRepository(
        rawUrl: String,
        name: String? = null,
        fingerprint: String? = null
    ): Boolean {
        val created = runCatching {
            dev.wystore.data.fdroid.FDroidRepositories.createCustom(rawUrl, name, enabled = true, fingerprint = fingerprint)
        }.getOrElse { error ->
            _state.update {
                it.copy(message = error.message?.takeIf { msg -> msg.isNotBlank() } ?: string(R.string.vm_fdroid_repo_invalid))
            }
            return false
        }
        val current = repository.settings()
        val updated = current.fdroidRepositories.filterNot {
            it.baseUrl.equals(created.baseUrl, ignoreCase = true) || it.id == created.id
        } + created
        saveSettings(current.copy(fdroidRepositories = updated))
        lastFDroidSearchKey = null
        _state.update {
            it.copy(
                fdroidCustomRepos = updated,
                message = string(R.string.vm_fdroid_repo_added, created.name)
            )
        }
        if (current.fdroidEnabled) loadFDroidCategories(forceRefresh = true)
        return true
    }

    fun removeFDroidRepository(repoId: String) {
        val current = repository.settings()
        val updated = current.fdroidRepositories.filterNot { it.id == repoId }
        saveSettings(current.copy(fdroidRepositories = updated))
        lastFDroidSearchKey = null
        _state.update { it.copy(fdroidCustomRepos = updated) }
        viewModelScope.launch(Dispatchers.IO) { runCatching { fdroidSource.clearCache(repoId) } }
        if (current.fdroidEnabled) loadFDroidCategories(forceRefresh = true)
    }

    fun toggleFDroidRepository(repoId: String, enabled: Boolean) {
        val current = repository.settings()
        val updated = current.fdroidRepositories.map { repo ->
            if (repo.id == repoId) repo.copy(enabled = enabled) else repo
        }
        saveSettings(current.copy(fdroidRepositories = updated))
        lastFDroidSearchKey = null
        _state.update { it.copy(fdroidCustomRepos = updated) }
        if (current.fdroidEnabled) loadFDroidCategories(forceRefresh = true)
    }

    fun loadFDroidCategories(forceRefresh: Boolean = false) {
        if (forceRefresh) fdroidCategoriesLoaded = false
        if (fdroidCategoriesLoaded) return
        val settings = repository.settings()
        if (!settings.fdroidEnabled) return
        fdroidCategoriesLoaded = true
        val repos = repository.activeFDroidRepositories(settings)
        val locale = currentLocaleTag()
        val device = dev.wystore.data.fdroid.FDroidDeviceProfile.current()
        viewModelScope.launch {
            runCatching {
                val packages = fdroidSource.loadPackages(repos, forceRefresh)
                val cats = fdroidSource.categoriesFrom(packages)
                val picks = packages.values
                    .asSequence()
                    .filter { it.iconPaths.isNotEmpty() && it.localizedSummary(locale).isNotBlank() }
                    .sortedByDescending { it.lastUpdatedMillis }
                    .mapNotNull { pkg ->
                        val best = dev.wystore.data.fdroid.FDroidVersionPolicy.selectBestVersion(pkg.versions, device)
                            ?: return@mapNotNull null
                        pkg.toStoreApp(ManagedSource.FDROID, locale, best)
                    }
                    .take(FDROID_HOME_PICKS_LIMIT)
                    .toList()
                Triple(cats, picks, packages.keys.toSet())
            }
                .onSuccess { (cats, picks, knownPackages) ->
                    runCatching { catalogRepository.rememberIcons(picks) }
                    _state.update {
                        it.copy(
                            fdroidCategories = cats,
                            fdroidKnownPackages = knownPackages,
                            fdroidError = null
                        )
                    }
                    val decoratedPicks = picks.map(::decorateSources)
                    _state.update { it.copy(fdroidPicks = decoratedPicks) }
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    fdroidCategoriesLoaded = false
                    _state.update { it.copy(fdroidError = SourceTextResolver.describe(localizedAppContext(), error)) }
                }
        }
    }

    fun setSearchFDroidCategory(category: String?) {
        val normalized = category?.trim()?.takeIf { it.isNotEmpty() }
        val previousCategory = activeFDroidSearchCategory
        activeFDroidSearchCategory = normalized
        val activeSettings = repository.settings()
        val effectiveSources = activeSettings.searchSources.within(
            githubEnabled = activeSettings.githubEnabled,
            libraryEnabled = activeSettings.libraryEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        if (effectiveSources.includesFDroid && activeSettings.fdroidEnabled) {
            val currentKey = _state.value.query.trim() to normalized
            if (normalized == previousCategory && lastFDroidSearchKey == currentKey && _state.value.fdroidError == null) {
                return
            }
            searchFDroid(_state.value.query, normalized)
        } else {
            fdroidSearchJob?.cancel()
            lastFDroidSearchKey = null
            val current = _state.value
            if (current.fdroidResults.isNotEmpty() || current.fdroidLoading || current.fdroidError != null) {
                _state.update { it.copy(fdroidResults = emptyList(), fdroidLoading = false, fdroidError = null) }
            }
        }
    }

    fun searchFDroid(query: String, category: String? = null) {
        val trimmed = query.trim()
        val cat = category?.trim()?.takeIf { it.isNotEmpty() }
        fdroidSearchJob?.cancel()
        val settings = repository.settings()
        if (!settings.fdroidEnabled || (trimmed.isEmpty() && cat == null)) {
            lastFDroidSearchKey = if (settings.fdroidEnabled) ("" to null) else null
            val current = _state.value
            if (current.fdroidResults.isNotEmpty() || current.fdroidLoading || current.fdroidError != null) {
                _state.update { it.copy(fdroidResults = emptyList(), fdroidLoading = false, fdroidError = null) }
            }
            return
        }
        lastFDroidSearchKey = trimmed to cat
        val repos = repository.activeFDroidRepositories(settings)
        val locale = currentLocaleTag()
        val device = dev.wystore.data.fdroid.FDroidDeviceProfile.current()
        fdroidSearchJob = viewModelScope.launch {
            _state.update { it.copy(fdroidLoading = true, fdroidError = null) }
            runCatching {
                fdroidSource.search(trimmed, repos, category = cat, locale = locale).mapNotNull { pkg ->
                    val best = dev.wystore.data.fdroid.FDroidVersionPolicy.selectBestVersion(pkg.versions, device)
                        ?: return@mapNotNull null
                    decorateSources(pkg.toStoreApp(ManagedSource.FDROID, locale, best))
                }
            }.onSuccess { apps ->
                runCatching { catalogRepository.rememberIcons(apps) }
                _state.update { it.copy(fdroidResults = apps, fdroidLoading = false, fdroidError = null) }
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                lastFDroidSearchKey = null
                _state.update {
                    it.copy(
                        fdroidResults = emptyList(),
                        fdroidLoading = false,
                        fdroidError = SourceTextResolver.describe(localizedAppContext(), error)
                    )
                }
            }
        }
    }

    fun addCustomGitHubRepository(rawInput: String) {
        val repo = try {
            dev.wystore.data.GitHubRepositoryParser.parse(rawInput)
        } catch (error: SourceFormatException) {
            if (!showReservedSource(error.error)) {
                _state.update {
                    it.copy(message = SourceTextResolver.resolve(localizedAppContext(), error.error))
                }
            }
            return
        } catch (error: Exception) {
            _state.update {
                it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_github_bad_url))
            }
            return
        }
        repository.saveGithubRepository(repo)
        val updatedRepos = repository.githubRepositories()
        _state.update {
            it.copy(
                githubRepositories = updatedRepos,
                githubSearchResults = if (it.query.isBlank()) it.githubSearchResults
                else GitHubCatalog.search(it.query, updatedRepos),
                message = string(R.string.vm_github_repo_added, repo.displayName)
            )
        }
    }

    /** Cancels any pending suggestion lookup and clears visible search suggestions. */
    fun clearSearchSuggestions() {
        suggestJob?.cancel()
        suggestJob = null
        if (_state.value.searchSuggestions.isNotEmpty()) {
            _state.update { it.copy(searchSuggestions = emptyList()) }
        }
    }

    /**
     * Fetches debounced live search suggestions across RuStore, Wy Store Library, GitHub, and
     * cached F-Droid / IzzyOnDroid catalogues while the user is typing.
     * Failures in any single source are ignored silently because suggestions are optional assistance.
     */
    fun suggestSearch(query: String) {
        suggestJob?.cancel()
        suggestJob = null
        val snapshot = _state.value
        val activeSettings = snapshot.settings
        val effectiveSources = activeSettings.searchSources.within(
            githubEnabled = activeSettings.githubEnabled,
            libraryEnabled = activeSettings.libraryEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        val trimmed = query.trim()
        val hasActiveSources = dev.wystore.ui.search.SearchSuggestionPolicy.hasActiveSource(
            sources = effectiveSources,
            libraryEnabled = activeSettings.libraryEnabled,
            githubEnabled = activeSettings.githubEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        if (!dev.wystore.ui.search.SearchSuggestionPolicy.shouldFetch(trimmed, hasActiveSources)) {
            clearSearchSuggestions()
            return
        }
        val locale = currentLocaleTag()
        val libraryCards = if (effectiveSources.includesLibrary && activeSettings.libraryEnabled) {
            snapshot.libraryCards
        } else {
            emptyList()
        }
        val githubEnabled = effectiveSources.includesGitHub && activeSettings.githubEnabled
        val githubRepos = if (githubEnabled) snapshot.githubRepositories else emptyList()
        val fdroidRepos = if (effectiveSources.includesFDroid && activeSettings.fdroidEnabled) {
            repository.activeFDroidRepositories(activeSettings)
        } else {
            emptyList()
        }
        suggestJob = viewModelScope.launch {
            delay(dev.wystore.ui.search.SearchSuggestionPolicy.DEBOUNCE_MS)
            val libraryMatches = if (libraryCards.isEmpty()) {
                emptyList()
            } else {
                dev.wystore.data.library.LibraryCatalogPolicy
                    .search(dev.wystore.data.library.LibraryCatalog(cards = libraryCards), trimmed)
            }
            val githubMatches = if (!githubEnabled) {
                emptyList()
            } else {
                GitHubCatalog.search(trimmed, githubRepos)
            }
            coroutineScope {
                val ruStoreDeferred: kotlinx.coroutines.Deferred<List<dev.wystore.data.delta.RuStoreSuggestion>>? =
                    if (effectiveSources.includesRuStore) {
                        async(Dispatchers.IO) {
                            runCatching { source.searchSuggest(trimmed) }
                                .onFailure { if (it is CancellationException) throw it }
                                .getOrDefault(emptyList())
                        }
                    } else {
                        null
                    }
                val fdroidRaw = if (fdroidRepos.isEmpty()) {
                    emptyList()
                } else {
                    runCatching {
                        fdroidSource.searchCached(
                            query = trimmed,
                            repositories = fdroidRepos,
                            locale = locale,
                            limit = dev.wystore.ui.search.SearchSuggestionPolicy.MAX_SUGGESTIONS,
                            device = dev.wystore.data.fdroid.FDroidDeviceProfile.current()
                        )
                    }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                }
                if (ruStoreDeferred == null) {
                    ensureActive()
                    val localMerged = dev.wystore.ui.search.SearchSuggestionPolicy.mergeSuggestions(
                        query = trimmed,
                        ruStore = emptyList(),
                        library = libraryMatches,
                        github = githubMatches,
                        fdroid = fdroidRaw,
                        locale = locale
                    )
                    _state.update { it.copy(searchSuggestions = localMerged) }
                } else {
                    // Wait briefly for RuStore so fast responses appear in one stable render without
                    // flicker; if RuStore is slow or unreachable, show local/cached suggestions right
                    // away and merge RuStore in if it answers within the bounded window.
                    val quickRuStore = withTimeoutOrNull(
                        dev.wystore.ui.search.SearchSuggestionPolicy.RUSTORE_INITIAL_WAIT_MS
                    ) { ruStoreDeferred.await() }
                    ensureActive()
                    if (quickRuStore != null) {
                        val merged = dev.wystore.ui.search.SearchSuggestionPolicy.mergeSuggestions(
                            query = trimmed,
                            ruStore = quickRuStore,
                            library = libraryMatches,
                            github = githubMatches,
                            fdroid = fdroidRaw,
                            locale = locale
                        )
                        _state.update { it.copy(searchSuggestions = merged) }
                    } else {
                        val localOnly = dev.wystore.ui.search.SearchSuggestionPolicy.mergeSuggestions(
                            query = trimmed,
                            ruStore = emptyList(),
                            library = libraryMatches,
                            github = githubMatches,
                            fdroid = fdroidRaw,
                            locale = locale
                        )
                        if (localOnly.isNotEmpty()) {
                            _state.update { it.copy(searchSuggestions = localOnly) }
                        }
                        val remainingMs = (
                            dev.wystore.ui.search.SearchSuggestionPolicy.RUSTORE_MAX_WAIT_MS -
                                dev.wystore.ui.search.SearchSuggestionPolicy.RUSTORE_INITIAL_WAIT_MS
                            ).coerceAtLeast(1L)
                        val lateRuStore = withTimeoutOrNull(remainingMs) { ruStoreDeferred.await() }
                        ruStoreDeferred.cancel()
                        ensureActive()
                        val finalMerged = if (!lateRuStore.isNullOrEmpty()) {
                            dev.wystore.ui.search.SearchSuggestionPolicy.mergeSuggestions(
                                query = trimmed,
                                ruStore = lateRuStore,
                                library = libraryMatches,
                                github = githubMatches,
                                fdroid = fdroidRaw,
                                locale = locale
                            )
                        } else {
                            localOnly
                        }
                        _state.update { it.copy(searchSuggestions = finalMerged) }
                    }
                }
            }
        }
    }

    /**
     * Runs one search at a time.
     *
     * Each call used to start an independent coroutine that wrote its result whenever it happened
     * to finish, so a slow earlier query could land on top of a newer one. The previous request is
     * now cancelled, and only the newest may write state.
     */
    fun search(query: String) {
        val trimmed = query.trim()
        suggestJob?.cancel()
        suggestJob = null
        searchJob?.cancel()
        val activeSettings = repository.settings()
        val effectiveSources = activeSettings.searchSources.within(
            githubEnabled = activeSettings.githubEnabled,
            libraryEnabled = activeSettings.libraryEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        val fdroidCat = activeFDroidSearchCategory
        if (trimmed.isBlank()) {
            if (fdroidCat != null && effectiveSources.includesFDroid && activeSettings.fdroidEnabled) {
                searchFDroid("", fdroidCat)
            } else {
                fdroidSearchJob?.cancel()
                lastFDroidSearchKey = null
                _state.update {
                    it.copy(
                        fdroidResults = emptyList(),
                        fdroidLoading = false,
                        fdroidError = null
                    )
                }
            }
            _state.update {
                it.copy(
                    query = query,
                    searchSuggestions = emptyList(),
                    searching = false,
                    operation = null,
                    githubSearchResults = emptyList()
                )
            }
            return
        }
        if (effectiveSources.includesFDroid && activeSettings.fdroidEnabled) {
            searchFDroid(trimmed, fdroidCat)
        } else {
            fdroidSearchJob?.cancel()
            lastFDroidSearchKey = null
            _state.update { it.copy(fdroidResults = emptyList(), fdroidLoading = false, fdroidError = null) }
        }
        if (!effectiveSources.includesRuStore) {
            _state.update {
                it.copy(
                    query = trimmed,
                    searchSuggestions = emptyList(),
                    searching = false,
                    searchError = null,
                    operation = null,
                    search = null,
                    githubSearchResults = if (effectiveSources.includesGitHub) {
                        GitHubCatalog.search(trimmed, it.githubRepositories)
                    } else {
                        emptyList()
                    }
                )
            }
            return
        }
        searchJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    query = trimmed,
                    searchSuggestions = emptyList(),
                    searching = true,
                    searchError = null,
                    operation = string(R.string.vm_searching),
                    message = null,
                    // Local, so GitHub matches appear immediately rather than after the network.
                    githubSearchResults = GitHubCatalog.search(trimmed, it.githubRepositories)
                )
            }
            runCatching { source.search(trimmed) }
                .onSuccess { page ->
                    // Most apps queued by hand were found here, and a queue row has no icon of its
                    // own; search never wrote to the page cache the icons used to come from.
                    catalogRepository.rememberIcons(page.apps)
                    val promoted = withContext(Dispatchers.Default) {
                        SearchResultPolicy.promoteExactPackage(page, trimmed)
                    }
                    _state.update {
                        it.copy(
                            search = promoted,
                            searching = false,
                            operation = null,
                            knownRuStorePackages = (it.knownRuStorePackages + page.apps.map { app -> app.packageName }) - it.ruStoreNotFoundPackages
                        )
                    }
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _state.update {
                        it.copy(
                            searching = false,
                            operation = null,
                            // The results on screen belong to the query before this one.
                            search = null,
                            searchError = SourceTextResolver.describe(localizedAppContext(), error)
                                ?: string(R.string.vm_search_failed)
                        )
                    }
                }
        }
    }

    /**
     * Matches local/cached catalogues (GitHub, Library, F-Droid) without querying RuStore.
     */
    fun searchLocal(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            suggestJob?.cancel()
            suggestJob = null
        }
        searchJob?.cancel()
        val activeSettings = repository.settings()
        val effectiveSources = activeSettings.searchSources.within(
            githubEnabled = activeSettings.githubEnabled,
            libraryEnabled = activeSettings.libraryEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        val fdroidCat = activeFDroidSearchCategory
        if (effectiveSources.includesFDroid && activeSettings.fdroidEnabled && (trimmed.isNotBlank() || fdroidCat != null)) {
            searchFDroid(trimmed, fdroidCat)
        } else {
            fdroidSearchJob?.cancel()
            lastFDroidSearchKey = null
            _state.update { it.copy(fdroidResults = emptyList(), fdroidLoading = false, fdroidError = null) }
        }
        _state.update {
            it.copy(
                query = trimmed,
                searchSuggestions = if (trimmed.isEmpty()) emptyList() else it.searchSuggestions,
                searching = false,
                searchError = null,
                operation = null,
                search = null,
                githubSearchResults = if (trimmed.isBlank()) {
                    emptyList()
                } else {
                    GitHubCatalog.search(trimmed, it.githubRepositories)
                }
            )
        }
    }

    /**
     * Forgets the search: the query, its results and anything still being fetched for it.
     *
     * Clearing the field only emptied the field. The query stayed in the state, so the search pill
     * on Home went on showing it and the field filled up with it again on the next visit.
     */
    fun clearSearch() {
        suggestJob?.cancel()
        suggestJob = null
        searchJob?.cancel()
        val fdroidCat = activeFDroidSearchCategory
        val activeSettings = repository.settings()
        val effectiveSources = activeSettings.searchSources.within(
            githubEnabled = activeSettings.githubEnabled,
            libraryEnabled = activeSettings.libraryEnabled,
            fdroidEnabled = activeSettings.fdroidEnabled
        )
        val keepFDroidCategory = fdroidCat != null && effectiveSources.includesFDroid && activeSettings.fdroidEnabled
        if (!keepFDroidCategory) {
            fdroidSearchJob?.cancel()
            lastFDroidSearchKey = null
        }
        _state.update {
            it.copy(
                query = "",
                search = null,
                searchSuggestions = emptyList(),
                searching = false,
                searchError = null,
                operation = null,
                githubSearchResults = emptyList(),
                fdroidResults = if (keepFDroidCategory) it.fdroidResults else emptyList(),
                fdroidLoading = if (keepFDroidCategory) it.fdroidLoading else false,
                fdroidError = null
            )
        }
        if (keepFDroidCategory) searchFDroid("", fdroidCat)
    }

    /** Appends the next page of the current search. */
    fun searchMore() {
        val current = _state.value
        val page = current.search ?: return
        if (current.searching || current.query.isBlank()) return
        if (SearchResultPolicy.isExhausted(page)) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(searching = true, operation = string(R.string.vm_searching), message = null) }
            runCatching { source.search(current.query, page.page + 1) }
                .onSuccess { next ->
                    catalogRepository.rememberIcons(next.apps)
                    _state.update {
                        it.copy(
                            search = SearchResultPolicy.appendPage(page, next),
                            searching = false,
                            operation = null,
                            knownRuStorePackages = (it.knownRuStorePackages + next.apps.map { app -> app.packageName }) - it.ruStoreNotFoundPackages
                        )
                    }
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _state.update {
                        it.copy(
                            searching = false,
                            operation = null,
                            message = error.message ?: string(R.string.vm_search_more_failed)
                        )
                    }
                }
        }
    }



    private var sourceDetailsJob: Job? = null
    private var sourceChoiceJob: Job? = null
    private var replacementJob: Job? = null
    private var replacementOperation = 0L
    private var sourceRecoveryJob: Job? = null
    private var sourceRecoveryGeneration = 0L
    private var libraryCatalogLoaded = false
    private var libraryCatalogRefreshJob: Job? = null

    fun openDetails(packageName: String) = openDetailsFromSource(
        packageName,
        _state.value.managed.firstOrNull { it.packageName == packageName }?.source ?: ManagedSource.RUSTORE
    )

    fun openDetailsFromSource(packageName: String, preferred: ManagedSource) {
        sourceChoiceJob?.cancel()
        openDetailsPreview(packageName, preferred, hintLabel = null, hintIconUrl = null)
    }

    fun openDetailsFromSource(
        packageName: String,
        preferred: ManagedSource,
        label: String?,
        iconUrl: String?,
        allowSourceFallback: Boolean = false
    ) {
        sourceChoiceJob?.cancel()
        openDetailsPreview(
            packageName = packageName,
            preferred = preferred,
            hintLabel = label,
            hintIconUrl = iconUrl,
            allowSourceFallback = allowSourceFallback
        )
    }

    fun openAppDetails(app: StoreApp) {
        val state = _state.value
        val preferred = if (
            app.source == ManagedSource.RUSTORE &&
            (app.packageName in state.ruStoreNotFoundPackages || !app.installationAvailable)
        ) {
            fallbackSourceFor(app.packageName, state) ?: app.source
        } else {
            app.source
        }
        openDetailsFromSource(
            packageName = app.packageName,
            preferred = preferred,
            label = app.name,
            iconUrl = app.iconUrl,
            allowSourceFallback = preferred == ManagedSource.RUSTORE
        )
    }

    fun retryDetailsLoading() {
        val preview = _state.value.detailsPreview ?: return
        openDetailsFromSource(
            packageName = preview.packageName,
            preferred = preview.source,
            label = preview.label,
            iconUrl = preview.iconUrl
        )
    }

    private fun resolveDetailsPreview(
        packageName: String,
        preferred: ManagedSource,
        hintLabel: String?,
        hintIconUrl: String?
    ): dev.wystore.ui.details.DetailsLoadingPreview {
        val current = _state.value
        val installedApp = current.installed.firstOrNull { it.packageName == packageName }
        val managedApp = current.managed.firstOrNull { it.packageName == packageName }
        val pending = current.pendingUpdates.firstOrNull { it.packageName == packageName }
        val queued = current.installQueue.rowFor(packageName)
        val searchApp = current.search?.apps?.firstOrNull { it.packageName == packageName }
        val fdroidApp = current.fdroidResults.firstOrNull { it.packageName == packageName }
            ?: current.fdroidPicks.firstOrNull { it.packageName == packageName }
        val libraryCard = current.libraryCards.firstOrNull { it.packageName == packageName }
        val label = dev.wystore.ui.details.DetailsLoadingPolicy.resolveLabel(
            packageName = packageName,
            hintLabel,
            searchApp?.name,
            fdroidApp?.name,
            libraryCard?.title,
            installedApp?.label,
            managedApp?.label,
            pending?.label,
            queued?.label
        )
        val iconUrl = dev.wystore.ui.details.DetailsLoadingPolicy.resolveIconUrl(
            hintIconUrl,
            searchApp?.iconUrl,
            fdroidApp?.iconUrl,
            libraryCard?.iconUrl,
            current.packageIcons[packageName]
        )
        return dev.wystore.ui.details.DetailsLoadingPreview(
            packageName = packageName,
            label = label,
            iconUrl = iconUrl,
            source = preferred
        )
    }

    private data class LoadedDetails(val app: StoreApp, val source: ManagedSource, val hadLibraryError: Boolean = false)

    private suspend fun fetchDetailsForSource(packageName: String, source: ManagedSource): LoadedDetails {
        val libraryRead = if (source == ManagedSource.WY_STORE) {
            dev.wystore.data.library.WyStoreLibrarySource(getApplication()).details(packageName)
        } else {
            null
        }
        val app = when {
            libraryRead != null -> libraryRead.value
            source == ManagedSource.FDROID -> {
                val repos = repository.activeFDroidRepositories()
                val locale = currentLocaleTag()
                val pkg = fdroidSource.details(packageName, repos)
                    ?: throw SourceFormatException(SourceError.RUSTORE_NOT_FOUND, "Package not found in F-Droid")
                val best = dev.wystore.data.fdroid.FDroidVersionPolicy.selectBestVersion(
                    pkg.versions,
                    dev.wystore.data.fdroid.FDroidDeviceProfile.current()
                )
                pkg.toStoreApp(ManagedSource.FDROID, locale, best)
            }
            else -> catalogRepository.details(packageName)
        }
        return LoadedDetails(app = app, source = source, hadLibraryError = libraryRead?.error != null)
    }

    private fun openDetailsPreview(
        packageName: String,
        preferred: ManagedSource,
        hintLabel: String? = null,
        hintIconUrl: String? = null,
        allowSourceFallback: Boolean = false
    ) {
        dismissSourceReplacement()
        sourceDetailsJob?.cancel()
        versionHistoryJob?.cancel()
        versionHistoryJob = null
        versionHistoryLoadedAppId = null
        if (preferred == ManagedSource.GITHUB) {
            sourceChoices(packageName).filterIsInstance<dev.wystore.data.AppSourceChoice.GitHub>().firstOrNull()?.let {
                clearDetails(); openGitHubApp(dev.wystore.data.AppPages.entryFor(it.repository, packageName))
            }
            return
        }
        closeGitHubApp()
        val keepSelected = dev.wystore.ui.details.DetailsLoadingPolicy.shouldKeepSelectedWhileSwitching(
            currentSelectedPackage = _state.value.selected?.packageName,
            targetPackage = packageName
        )
        val preview = if (keepSelected) null else resolveDetailsPreview(packageName, preferred, hintLabel, hintIconUrl)
        // Publish loading card state synchronously before launching I/O so tapping any app icon
        // or row responds on the very next frame with explicit loading feedback.
        _state.update {
            it.copy(
                selected = if (keepSelected) it.selected else null,
                detailsPreview = preview,
                detailsLoading = true,
                versionHistory = emptyList(),
                versionHistoryLoading = false,
                operation = string(R.string.details_loading_card),
                message = null
            )
        }
        sourceDetailsJob = viewModelScope.launch {
            try {
                val loaded = try {
                    fetchDetailsForSource(packageName, preferred)
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    if (preferred == ManagedSource.RUSTORE) {
                        if (dev.wystore.data.QuickInstallSourcePolicy.isRuStoreNotFound(error)) {
                            recordRuStoreNotFound(packageName)
                        }
                        val fallback = if (allowSourceFallback) {
                            val current = _state.value
                            dev.wystore.data.QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                                error = error,
                                libraryEnabled = current.settings.libraryEnabled,
                                inLibrary = current.libraryCards.any { it.packageName == packageName },
                                fdroidEnabled = current.settings.fdroidEnabled,
                                inFDroid = isPackageInFDroid(current, packageName)
                            )
                        } else {
                            null
                        }
                        if (fallback != null) {
                            _state.update { state ->
                                val currentPreview = state.detailsPreview
                                if (currentPreview != null && currentPreview.packageName == packageName) {
                                    state.copy(detailsPreview = currentPreview.copy(source = fallback))
                                } else {
                                    state
                                }
                            }
                            fetchDetailsForSource(packageName, fallback)
                        } else {
                            throw error
                        }
                    } else {
                        throw error
                    }
                }
                if (loaded.source == ManagedSource.RUSTORE) {
                    clearRuStoreNotFound(packageName)
                }
                ensureActive()
                _state.update { state ->
                    if (state.detailsPreview?.packageName != packageName && state.selected?.packageName != packageName) {
                        state
                    } else {
                        state.copy(
                            selected = decorateSources(loaded.app),
                            detailsPreview = null,
                            detailsLoading = false,
                            operation = null,
                            message = if (loaded.hadLibraryError) string(R.string.vm_open_details_failed) else null,
                            knownRuStorePackages = if (loaded.source == ManagedSource.RUSTORE) state.knownRuStorePackages + packageName else state.knownRuStorePackages
                        )
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                val errorText = SourceTextResolver.describe(localizedAppContext(), error)
                    ?: string(R.string.vm_open_details_failed)
                _state.update { state ->
                    val currentPreview = state.detailsPreview
                    if (currentPreview != null && currentPreview.packageName == packageName) {
                        state.copy(
                            detailsPreview = currentPreview.copy(error = errorText),
                            detailsLoading = false,
                            operation = null
                        )
                    } else {
                        state.copy(
                            detailsLoading = false,
                            operation = null,
                            message = errorText
                        )
                    }
                }
            }
        }
    }

    private data class SourceMembershipSnapshot(
        val libraryEnabled: Boolean, val githubEnabled: Boolean, val fdroidEnabled: Boolean,
        val libraryCards: List<dev.wystore.data.library.LibraryCard>, val knownRuStorePackages: Set<String>,
        val ruStoreNotFoundPackages: Set<String>,
        val fdroidKnownPackages: Set<String>, val fdroidResults: List<StoreApp>,
        val managed: List<ManagedApp>, val githubRepositories: List<GitHubRepository>
    )
    private var membershipSnapshot: SourceMembershipSnapshot? = null
    private var membershipIndex: dev.wystore.data.SourceMembershipIndex? = null

    @Synchronized
    fun sourceMembershipIndex(state: StoreUiState = _state.value): dev.wystore.data.SourceMembershipIndex {
        val snapshot = SourceMembershipSnapshot(state.settings.libraryEnabled, state.settings.githubEnabled,
            state.settings.fdroidEnabled, state.libraryCards, state.knownRuStorePackages,
            state.ruStoreNotFoundPackages,
            state.fdroidKnownPackages, state.fdroidResults,
            state.managed, state.githubRepositories)
        if (snapshot != membershipSnapshot) {
            val fdroidPackages = if (snapshot.fdroidResults.isEmpty()) snapshot.fdroidKnownPackages
            else snapshot.fdroidKnownPackages + snapshot.fdroidResults.map { it.packageName }
            membershipIndex = dev.wystore.data.SourceMembershipIndex(snapshot.libraryEnabled, snapshot.githubEnabled,
                snapshot.libraryCards, snapshot.knownRuStorePackages - snapshot.ruStoreNotFoundPackages, snapshot.managed,
                if (snapshot.githubEnabled) dev.wystore.data.GitHubCatalog.entries(snapshot.githubRepositories)
                    .mapNotNull { it.packageName } else emptyList(),
                fdroidEnabled = snapshot.fdroidEnabled,
                fdroidPackages = fdroidPackages)
            membershipSnapshot = snapshot
        }
        return checkNotNull(membershipIndex)
    }

    fun decorateSources(app: StoreApp): StoreApp = app.copy(
        availableSources = sourceMembershipIndex().sourcesFor(app.packageName, app.availableSources))

    fun knownGitHubEntry(entry: GitHubCatalogEntry): GitHubCatalogEntry = if (entry.packageName != null) entry
        else entry.copy(packageName = dev.wystore.data.AppSourceKnowledge.packageFor(entry.repository, _state.value.managed))

    fun librarySearchResults(): List<StoreApp> = if (!_state.value.settings.libraryEnabled) emptyList() else
        dev.wystore.data.library.LibraryCatalogPolicy.search(dev.wystore.data.library.LibraryCatalog(_state.value.libraryCards), _state.value.query)
            .map { decorateSources(dev.wystore.data.library.LibraryCatalogPolicy.cardToApp(it,
                if (currentLocaleTag().startsWith("ru", ignoreCase = true)) "ru_RU" else "en_US")) }

    fun sourceChoices(packageName: String): List<dev.wystore.data.AppSourceChoice> = buildList {
        if (packageName == getApplication<Application>().packageName) return@buildList
        val state = _state.value
        val managed = state.managed.firstOrNull { it.packageName == packageName }
        if ((packageName in state.knownRuStorePackages && packageName !in state.ruStoreNotFoundPackages) ||
            managed?.source == ManagedSource.RUSTORE ||
            state.selected?.let { it.packageName == packageName && it.source == ManagedSource.RUSTORE } == true)
            add(dev.wystore.data.AppSourceChoice.RuStore(packageName))
        if (state.settings.libraryEnabled && state.libraryCards.any { it.packageName == packageName })
            add(dev.wystore.data.AppSourceChoice.Library(packageName))
        if (state.settings.fdroidEnabled &&
            (packageName in state.fdroidKnownPackages ||
                state.fdroidResults.any { it.packageName == packageName } ||
                managed?.source == ManagedSource.FDROID ||
                state.selected?.let { it.packageName == packageName && it.source == ManagedSource.FDROID } == true)
        ) {
            add(dev.wystore.data.AppSourceChoice.FDroid(packageName))
        }
        if (state.settings.githubEnabled) {
            val repo = sequenceOf(managed?.githubRepository, managed?.knownGithubRepository,
                dev.wystore.data.GitHubCatalog.entries(state.githubRepositories)
                    .firstOrNull { it.packageName == packageName }?.repository)
                .filterNotNull().firstOrNull { dev.wystore.data.ReservedGitHubRepository.error(it) == null }
            repo?.let { add(dev.wystore.data.AppSourceChoice.GitHub(it, packageName)) }
        }
    }

    fun selectAppSource(choice: dev.wystore.data.AppSourceChoice) {
        val pkg = choice.packageName ?: return
        dismissSourceReplacement()
        sourceChoiceJob?.cancel()
        sourceChoiceJob = viewModelScope.launch {
            try {
                when (dev.wystore.updates.SourceSelectionCoordinator(getApplication()).select(pkg, choice)) {
                    is dev.wystore.updates.SourceSwitchResult.Saved -> { refreshLibrary(); openDetailsPreview(pkg, choice.source) }
                    is dev.wystore.updates.SourceSwitchResult.VerificationRequired -> {
                        openDetailsPreview(pkg, choice.source)
                        requestSourceReplacement(choice, _state.value.installed.firstOrNull { it.packageName == pkg }?.label ?: pkg)
                    }
                    dev.wystore.updates.SourceSwitchResult.InstallInProgress -> _state.update { it.copy(message = string(R.string.source_switch_wait)) }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) { _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) } }
        }
    }

    private fun loadLibraryCatalog(forceRefresh: Boolean = false) {
        if (forceRefresh) libraryCatalogLoaded = false
        if (libraryCatalogLoaded) return
        libraryCatalogLoaded = true
        viewModelScope.launch {
            try {
                val repo = dev.wystore.data.library.LibraryRepository.getInstance(getApplication())
                val read = repo.catalog(forceRefresh)
                val indexCheckedAt = if (forceRefresh) {
                    runCatching { repo.index(forceRefresh = true) }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                        .getOrNull()?.checkedAtMillis
                } else {
                    null
                }
                val checkedAt = listOfNotNull(read.checkedAtMillis, indexCheckedAt).maxOrNull()
                    ?: repo.lastCheckedAtMillis()
                _state.update {
                    it.copy(
                        libraryCards = read.value.cards,
                        libraryUpdatedAtMillis = checkedAt,
                        libraryError = read.error?.let { "Wy Store: " + string(R.string.vm_open_details_failed) }
                    )
                }
                sourceMembershipIndex()
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                libraryCatalogLoaded = false
                _state.update { it.copy(libraryError = "Wy Store: " + string(R.string.vm_open_details_failed)) }
            }
        }
    }

    fun retryLibraryCatalog() { loadLibraryCatalog(forceRefresh = true) }

    fun refreshLibraryCatalog() {
        if (!_state.value.settings.libraryEnabled) return
        if (_state.value.libraryRefreshing || libraryCatalogRefreshJob?.isActive == true) return
        _state.update { it.copy(libraryRefreshing = true) }
        libraryCatalogRefreshJob = viewModelScope.launch {
            try {
                val repo = dev.wystore.data.library.LibraryRepository.getInstance(getApplication())
                val catalogRead = repo.catalog(forceRefresh = true)
                val indexResult = runCatching { repo.index(forceRefresh = true) }
                indexResult.exceptionOrNull()?.let {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                }
                val indexRead = indexResult.getOrNull()
                val updatedAt = listOfNotNull(catalogRead.checkedAtMillis, indexRead?.checkedAtMillis)
                    .maxOrNull()
                    ?: repo.lastCheckedAtMillis()
                val refreshError = catalogRead.error?.cause
                    ?: indexRead?.error?.cause
                    ?: indexResult.exceptionOrNull()
                libraryCatalogLoaded = true
                if (refreshError == null) {
                    val count = catalogRead.value.cards.size
                    _state.update {
                        it.copy(
                            libraryCards = catalogRead.value.cards,
                            libraryUpdatedAtMillis = updatedAt,
                            libraryRefreshing = false,
                            libraryError = null,
                            message = string(R.string.sources_library_refreshed, count)
                        )
                    }
                } else {
                    val errorText = SourceTextResolver.describe(localizedAppContext(), refreshError)
                        ?: string(R.string.sources_library_refresh_failed)
                    _state.update {
                        it.copy(
                            libraryCards = catalogRead.value.cards,
                            libraryUpdatedAtMillis = updatedAt,
                            libraryRefreshing = false,
                            libraryError = "Wy Store: $errorText",
                            message = errorText
                        )
                    }
                }
                sourceMembershipIndex()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(libraryRefreshing = false) }
                throw cancel
            } catch (error: Exception) {
                val errorText = SourceTextResolver.describe(localizedAppContext(), error)
                    ?: string(R.string.sources_library_refresh_failed)
                _state.update {
                    it.copy(
                        libraryRefreshing = false,
                        libraryError = "Wy Store: $errorText",
                        message = errorText
                    )
                }
            }
        }
    }

    fun quickInstallFromSource(
        packageName: String,
        selectedSource: ManagedSource,
        preferredLabel: String? = null
    ) {
        if (selectedSource == ManagedSource.GITHUB) { openDetailsFromSource(packageName, selectedSource); return }
        if (resumeOrStartExistingQueueItem(packageName)) return
        if (selectedSource == ManagedSource.FDROID) {
            viewModelScope.launch {
                try {
                    val managed = repository.managedApps().firstOrNull { it.packageName == packageName }
                    if (managed != null && managed.source != ManagedSource.FDROID) {
                        val choice = dev.wystore.data.AppSourceChoice.FDroid(packageName)
                        when (dev.wystore.updates.SourceSelectionCoordinator(getApplication()).select(packageName, choice)) {
                            is dev.wystore.updates.SourceSwitchResult.Saved -> refreshLibrary()
                            is dev.wystore.updates.SourceSwitchResult.VerificationRequired -> {
                                openDetailsFromSource(packageName, selectedSource)
                                requestSourceReplacement(choice, managed.label)
                                return@launch
                            }
                            dev.wystore.updates.SourceSwitchResult.InstallInProgress -> {
                                _state.update { it.copy(message = string(R.string.source_switch_wait)) }
                                return@launch
                            }
                        }
                    }
                    askOnMeteredNetwork {
                        clearTransientFailure(packageName)
                        val label = labelFor(packageName, preferredLabel)
                        ManualInstallScheduler.enqueue(
                            getApplication(),
                            packageName,
                            label,
                            repository.settings(),
                            source = ManagedSource.FDROID
                        )
                        _state.value = _state.value.copy(
                            message = if (label == packageName) string(R.string.vm_queued_generic)
                            else string(R.string.vm_queued_app, label)
                        )
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (error: Exception) {
                    _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) }
                }
            }
            return
        }
        if (selectedSource == ManagedSource.RUSTORE) {
            viewModelScope.launch {
                try {
                    val managed = repository.managedApps().firstOrNull { it.packageName == packageName }
                    if (managed != null && managed.source != selectedSource) {
                        val choice = dev.wystore.data.AppSourceChoice.RuStore(packageName)
                        when (dev.wystore.updates.SourceSelectionCoordinator(getApplication()).select(packageName, choice)) {
                            is dev.wystore.updates.SourceSwitchResult.Saved -> refreshLibrary()
                            is dev.wystore.updates.SourceSwitchResult.VerificationRequired -> {
                                openDetailsFromSource(packageName, selectedSource)
                                requestSourceReplacement(choice, managed.label)
                                return@launch
                            }
                            dev.wystore.updates.SourceSwitchResult.InstallInProgress -> {
                                _state.update { it.copy(message = string(R.string.source_switch_wait)) }; return@launch
                            }
                        }
                    }
                    quickInstallRuStore(packageName, preferredLabel)
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (error: Exception) { _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) } }
            }
            return
        }
        if (hasActiveQueueItem(packageName)) return
        askOnMeteredNetwork { viewModelScope.launch {
            try {
                clearTransientFailure(packageName)
                val app = dev.wystore.data.library.LibraryRepository.getInstance(getApplication()).index(forceRefresh = true)
                    .requireFresh().applications[packageName] ?: throw dev.wystore.data.library.LibraryApplicationMissing(packageName)
                val version = (dev.wystore.data.library.LibraryVariantPolicy.select(app,
                    dev.wystore.data.library.LibraryDeviceSpec.current(getApplication())) as? dev.wystore.data.library.LibrarySelection.Compatible)
                    ?.version ?: run { _state.update { it.copy(message = string(R.string.library_incompatible)) }; return@launch }
                val managed = repository.managedApps().firstOrNull { it.packageName == packageName }
                val installed = repository.installedAppFresh(packageName)
                if (managed?.source == ManagedSource.WY_STORE && installed != null &&
                    !dev.wystore.data.library.LibraryUpdatePolicy.isNewer(installed.versionCode, version)) {
                    refreshLibrary()
                    return@launch
                }
                if (managed?.source != ManagedSource.WY_STORE) {
                    val result = dev.wystore.updates.SourceSelectionCoordinator(getApplication()).select(packageName,
                        dev.wystore.data.AppSourceChoice.Library(packageName))
                    if (result !is dev.wystore.updates.SourceSwitchResult.Saved) {
                        openDetailsFromSource(packageName, ManagedSource.WY_STORE)
                        if (result is dev.wystore.updates.SourceSwitchResult.VerificationRequired)
                            requestSourceReplacement(dev.wystore.data.AppSourceChoice.Library(packageName), app.name)
                        else _state.update { it.copy(message = string(R.string.source_switch_wait)) }
                        return@launch
                    }
                }
                val row = queueRepository.enqueueLibraryUpdate(
                    app,
                    version.variantId,
                    priority = dev.wystore.updates.QueueOrigin.IMMEDIATE_USER_PRIORITY,
                    sourceRevision = repository.sourceRevision(packageName),
                    manual = true
                ) ?: return@launch
                val label = labelFor(packageName, preferredLabel ?: app.name)
                _state.update {
                    it.copy(
                        message = if (label == packageName) string(R.string.vm_queued_generic)
                        else string(R.string.vm_queued_app, label)
                    )
                }
                val shouldDisplace = row.state == QueueState.AVAILABLE.name &&
                    ManualInstallScheduler.hasLowerPriorityActiveTransfer(queueRepository, row.id)
                if (shouldDisplace) {
                    queueCoordinator.downloadNow(row.id)
                } else {
                    dev.wystore.background.TransferDispatcher.dispatch(getApplication(), row.id, label = row.label)
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) { _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) } }
        } }
    }

    fun beginSourceReplacement(app: StoreApp) {
        val choice = sourceChoices(app.packageName).firstOrNull { it.source == app.source } ?: return
        requestSourceReplacement(choice, app.name, forceReinstall = true)
    }

    fun beginSourceVerification(app: StoreApp) {
        val choice = sourceChoices(app.packageName).firstOrNull { it.source == app.source } ?: return
        requestSourceReplacement(choice, app.name)
    }

    private fun requestSourceReplacement(choice: dev.wystore.data.AppSourceChoice, label: String, forceReinstall: Boolean = false) {
        dismissSourceReplacement()
        _state.update { it.copy(sourceReplacement = SourceReplacementPrompt(++replacementOperation, choice, label, forceReinstall)) }
    }

    fun dismissSourceReplacement() {
        val prompt = _state.value.sourceReplacement
        replacementOperation++
        replacementJob?.cancel()
        replacementJob = null
        _state.update { it.copy(sourceReplacement = null) }
        prompt?.staged?.let { staged -> viewModelScope.launch {
            dev.wystore.updates.SourceSelectionGate.locked {
                val store = PendingReinstallStore(getApplication())
                store.read(staged.choice.packageName)?.takeIf { it.queueId == staged.queueId }?.let {
                    if (repository.installedAppFresh(it.removedPackageName) != null) store.clear(it.removedPackageName)
                }
            }
            dev.wystore.updates.SourceReplacementStager(getApplication()).discard(staged.queueId)
        } }
    }

    fun verifySourceReplacement() {
        val prompt = _state.value.sourceReplacement ?: return
        if (prompt.preparing || prompt.staged != null) return
        askOnMeteredNetwork {
            if (_state.value.sourceReplacement?.operation != prompt.operation) return@askOnMeteredNetwork
            replacementJob = viewModelScope.launch {
            _state.update { it.copy(sourceReplacement = prompt.copy(preparing = true)) }
            var staged: dev.wystore.updates.StagedSourceReplacement? = null
            var retained = false
            try {
                val pkg = requireNotNull(prompt.choice.packageName)
                val candidate = dev.wystore.updates.SourceReplacementStager(getApplication()).stage(prompt.choice, repository.sourceRevision(pkg))
                staged = candidate
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (_state.value.sourceReplacement?.operation != prompt.operation) return@launch
                val selected = if (prompt.forceReinstall) dev.wystore.updates.SourceSwitchResult.VerificationRequired(prompt.choice, candidate.sourceRevision)
                    else dev.wystore.updates.SourceSelectionCoordinator(getApplication()).selectVerified(pkg, prompt.choice, candidate.identity, candidate.queueId)
                if (selected is dev.wystore.updates.SourceSwitchResult.VerificationRequired) {
                    val installed = withContext(Dispatchers.IO) { repository.installedAppFresh(pkg) }
                        ?: throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.SOURCE_CHANGED)
                    if (_state.value.sourceReplacement?.operation != prompt.operation) return@launch
                    _state.update { it.copy(sourceReplacement = prompt.copy(staged = candidate,
                        consent = dev.wystore.data.SourceReplacementConsent(prompt.operation, candidate.sourceRevision, installed))) }
                    retained = true
                } else {
                    _state.update { it.copy(sourceReplacement = null) }
                    refreshLibrary()
                    if (selected is dev.wystore.updates.SourceSwitchResult.InstallInProgress)
                        _state.update { it.copy(message = string(R.string.source_switch_wait)) }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                if (_state.value.sourceReplacement?.operation == prompt.operation)
                    _state.update { it.copy(sourceReplacement = prompt, message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) }
            } finally {
                if (!retained) staged?.let { candidate -> withContext(kotlinx.coroutines.NonCancellable) {
                    dev.wystore.updates.SourceReplacementStager(getApplication()).discard(candidate.queueId)
                } }
            }
        } }
    }

    fun confirmSourceReplacement() {
        val prompt = _state.value.sourceReplacement ?: return
        val candidate = prompt.staged ?: return
        val consent = prompt.consent ?: return
        if (prompt.preparing) return
        replacementJob = viewModelScope.launch {
            _state.update { it.copy(sourceReplacement = prompt.copy(preparing = true)) }
            try {
                val row = dev.wystore.updates.SourceReplacementStager(getApplication()).validateBeforeRemoval(candidate.queueId)
                dev.wystore.updates.SourceSelectionGate.locked {
                    val installed = withContext(Dispatchers.IO) { repository.installedAppFresh(row.packageName) }
                    check(consent.isCurrent(_state.value.sourceReplacement?.operation, repository.sourceRevision(row.packageName), installed)) {
                        "Removal consent no longer matches the installed application"
                    }
                    val current = queueRepository.getEntityById(row.id)
                    check(current?.state == QueueState.READY_TO_INSTALL.name && current.sourceReplacement) { "Replacement is no longer ready" }
                    check(consent.isCurrent(_state.value.sourceReplacement?.operation, repository.sourceRevision(row.packageName), installed))
                    dev.wystore.updates.SourceSelectionCoordinator.requireCurrent(getApplication(), requireNotNull(current), pendingRemoval = true)
                    val pending = PendingReinstall(row.packageName, row.packageName, prompt.label, System.currentTimeMillis(),
                        queueId = row.id, requiresUpdateOwnership = Build.VERSION.SDK_INT >= 34, sourceRevision = row.sourceRevision)
                    PendingReinstallStore(getApplication()).save(pending)
                    _state.update { it.copy(sourceReplacement = null, sourceRemoval = pending) }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                if (_state.value.sourceReplacement?.operation == prompt.operation)
                    _state.update { it.copy(sourceReplacement = prompt, message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) }
            }
        }
    }

    fun sourceRemovalLaunched() { _state.update { it.copy(sourceRemoval = null) } }
    fun reportSourceRemovalFailure() { _state.update { it.copy(message = string(R.string.vm_open_details_failed)) } }

    fun sourceRemovalReturned(queueId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dev.wystore.updates.SourceSelectionGate.locked {
                val store = PendingReinstallStore(getApplication())
                val pending = store.readAll().firstOrNull { it.queueId == queueId } ?: return@locked
                if (store.read(pending.removedPackageName) == pending && repository.installedAppFresh(pending.removedPackageName) != null) {
                    store.clear(pending.removedPackageName)
                    _state.update { if (it.sourceReplacement?.staged?.queueId == queueId) it.copy(sourceReplacement = null) else it }
                }
            }
            refreshLibrary()
        }
    }

    fun retrySourceRecovery() { _state.value.sourceRecoveryFailure?.let(::restoreSourceRecovery) }

    fun cancelSourceRecovery() {
        val pending = _state.value.sourceRecoveryFailure ?: return
        sourceRecoveryGeneration++
        sourceRecoveryJob?.cancel()
        _state.update { it.copy(sourceRecoveryFailure = null, sourceRecoveryBusy = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val cleared = dev.wystore.updates.SourceSelectionGate.commit {
                val store = PendingReinstallStore(getApplication())
                if (store.read(pending.removedPackageName) != pending) return@commit false
                if (repository.installedAppFresh(pending.removedPackageName) == null) return@commit false
                store.clear(pending.removedPackageName)
                true
            }
            if (cleared) pending.queueId?.let { dev.wystore.updates.SourceReplacementStager(getApplication()).discard(it) }
        }
    }

    private fun restoreSourceRecovery(pending: PendingReinstall) {
        sourceRecoveryJob?.cancel()
        val generation = ++sourceRecoveryGeneration
        sourceRecoveryJob = viewModelScope.launch {
            _state.update { it.copy(sourceRecoveryBusy = true) }
            try {
                val staged = dev.wystore.updates.SourceReplacementStager(getApplication()).restore(requireNotNull(pending.queueId))
                val installed = withContext(Dispatchers.IO) { repository.installedAppFresh(pending.removedPackageName) } ?: return@launch
                if (withContext(Dispatchers.IO) { PendingReinstallStore(getApplication()).read(pending.removedPackageName) } != pending) return@launch
                val operation = ++replacementOperation
                _state.update { state ->
                    if (state.sourceReplacement != null) state.copy(sourceRecoveryFailure = pending)
                    else state.copy(sourceRecoveryFailure = null, sourceReplacement = SourceReplacementPrompt(operation,
                        staged.choice, pending.label, forceReinstall = true, staged = staged,
                        consent = dev.wystore.data.SourceReplacementConsent(operation, staged.sourceRevision, installed)))
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                _state.update { it.copy(sourceRecoveryFailure = pending,
                    message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_open_details_failed)) }
            } finally {
                if (sourceRecoveryGeneration == generation) _state.update { it.copy(sourceRecoveryBusy = false) }
            }
        }
    }

    /**
     * Fetches every review the source publishes for the open app.
     *
     * The app page embeds a fixed five, so "show more" had nothing to page through. The rest live
     * on a page of their own and are fetched only when the user asks for them.
     */
    fun loadAllReviews() {
        val app = _state.value.selected ?: return
        if (app.source != ManagedSource.RUSTORE) return
        if (_state.value.reviewsLoading || app.packageName in _state.value.fullReviewsLoaded) return
        _state.update { it.copy(reviewsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val fetched = runCatching { source.reviews(app.packageName) }
            _state.update { state ->
                val open = state.selected
                if (open == null || open.packageName != app.packageName || open.source != app.source) {
                    return@update state.copy(reviewsLoading = false)
                }
                val all = fetched.getOrNull()
                state.copy(
                    selected = if (all.isNullOrEmpty()) open else open.copy(
                        // The page's own five come first and are already on screen; the rest are
                        // appended so nothing the user is looking at jumps.
                        reviews = (open.reviews + all).distinctBy {
                            listOf(it.author, it.publishedAt, it.text)
                        }
                    ),
                    reviewsLoading = false,
                    fullReviewsLoaded = state.fullReviewsLoaded + app.packageName,
                    message = fetched.exceptionOrNull()
                        ?.let { SourceTextResolver.describe(localizedAppContext(), it) }
                        ?: state.message
                )
            }
        }
    }

    /**
     * Fetches previous version release notes lazily when the user expands "What's new" on a
     * RuStore app page. Repeated expansions for the same appId reuse the already-loaded list.
     */
    fun loadVersionHistory(app: StoreApp) {
        val appId = app.appId?.takeIf { it > 0L } ?: return
        if (app.source != ManagedSource.RUSTORE) return
        if (versionHistoryLoadedAppId == appId) return
        val open = _state.value.selected
        if (open != null && (open.packageName != app.packageName || open.source != ManagedSource.RUSTORE)) return
        versionHistoryJob?.cancel()
        versionHistoryLoadedAppId = appId
        _state.update { it.copy(versionHistoryLoading = true) }
        versionHistoryJob = viewModelScope.launch {
            val fetched = runCatching {
                withContext(Dispatchers.IO) {
                    source.versionHistory(appId)
                }
            }
            ensureActive()
            _state.update { state ->
                val current = state.selected
                if (current == null || current.packageName != app.packageName || current.appId != appId) {
                    return@update state.copy(versionHistoryLoading = false)
                }
                val entries = fetched.getOrNull()
                if (entries == null) {
                    versionHistoryLoadedAppId = null
                    state.copy(versionHistoryLoading = false)
                } else {
                    state.copy(
                        versionHistory = entries,
                        versionHistoryLoading = false
                    )
                }
            }
        }
    }

    fun clearDetails() {
        sourceChoiceJob?.cancel()
        dismissSourceReplacement()
        sourceDetailsJob?.cancel()
        versionHistoryJob?.cancel()
        versionHistoryJob = null
        versionHistoryLoadedAppId = null
        _state.update {
            it.copy(
                selected = null,
                detailsPreview = null,
                detailsLoading = false,
                operation = null,
                versionHistory = emptyList(),
                versionHistoryLoading = false
            )
        }
    }

    /**
     * Re-reads the device state. The package scan itself runs off the main thread: it is a full
     * `getInstalledPackages` with a label lookup and a certificate digest per app, and this used to
     * run inline on every resume and every broadcast.
     */
    private var libraryRefreshJob: Job? = null

    fun refreshLibrary(reportConfirmed: Boolean = false) {
        // Returning from Android's installer can race with its completion callback. An older
        // package scan must not overwrite the one requested after installation completed.
        libraryRefreshJob?.cancel()
        libraryRefreshJob = viewModelScope.launch {
            val previousInstalled = _state.value.installed
            val installed = withContext(Dispatchers.IO) {
                dev.wystore.data.invalidateInstalledApps()
                val fresh = repository.installedApps()
                dev.wystore.data.InstalledPackageLookup.reconcileSnapshot(
                    previous = previousInstalled,
                    fresh = fresh,
                    packageNameOf = { it.packageName },
                    probeStillInstalled = { repository.isInstalled(it) }
                )
            }
            val managed = withContext(Dispatchers.IO) {
                dev.wystore.data.GooglePlayUpdateMonitor(getApplication()).refresh(installed)
                repository.retainManagedInstalled(installed.mapTo(mutableSetOf()) { it.packageName })
            }
            val pending = _state.value.pendingUpdates
            val confirmedPackages = PendingUpdateCatalog.confirmedPackages(pending, installed)
            val confirmed = pending.filter { it.packageName in confirmedPackages }
            val handoff = dev.wystore.agent.AdbHandoff(getApplication())
            confirmed.forEach { update ->
                // An agent installed this over adb and confirms it itself. Finalising here deleted
                // the row under it, and the agent's confirmation came back "unknown queue id"; the
                // agent's own path does the same registration, so it is taken for both.
                val handedOff = withContext(Dispatchers.IO) { handoff.rowFor(update.packageName) }
                if (handedOff != null) {
                    withContext(Dispatchers.IO) { runCatching { handoff.confirm(handedOff) } }
                } else {
                    finalizePendingUpdate(update)
                }
            }
            val missing = withContext(Dispatchers.IO) {
                runCatching { dev.wystore.data.MissingFromSourceStore(getApplication()).read() }.getOrDefault(emptySet())
            }
            val cachedNotFound = withContext(Dispatchers.IO) {
                runCatching { notFoundCache.cachedPackages() }.getOrDefault(emptySet())
            }
            val combinedRuStoreNotFound = missing + cachedNotFound
            val currentSettings = repository.settings()
            val selfApp = withContext(Dispatchers.IO) {
                runCatching { repository.installedAppFresh(getApplication<Application>().packageName) }.getOrNull()
            }
            _state.value = _state.value.copy(
                installed = installed,
                selfInstalledApp = selfApp,
                installedLoaded = true,
                managed = managed,
                missingFromSource = missing,
                ruStoreNotFoundPackages = combinedRuStoreNotFound,
                knownRuStorePackages = _state.value.knownRuStorePackages - combinedRuStoreNotFound,
                settings = currentSettings,
                fdroidCustomRepos = currentSettings.fdroidRepositories,
                lastUpdateCheck = repository.lastUpdateCheck(),
                message = if (reportConfirmed && confirmed.isNotEmpty()) {
                    string(R.string.vm_installed, confirmed.last().label)
                } else {
                    _state.value.message
                }
            )
            refreshPendingUpdates()
        }
    }

    fun checkForUpdates(packageName: String? = null) {
        val workId = UpdateScheduler.checkNow(getApplication(), repository.settings(), packageName)
        checkSummaryAnnouncer.onManualCheckRequested(workId)
        if (packageName == null && _state.value.settings.libraryEnabled) {
            loadLibraryCatalog(forceRefresh = true)
        }
        _state.update {
            it.copy(
                updateCheckTask = UpdateCheckTask(
                    "QUEUED",
                    if (packageName == null) string(R.string.vm_check_queued_all) else string(R.string.vm_check_queued_one),
                    active = true
                ),
                message = null
            )
        }
    }

    fun checkRoot() = viewModelScope.launch {
        // Only reports. The root switches are left as the user set them: every root path asks su
        // again before acting and falls back to Android's dialog, see [RootSettingsGuard].
        _state.value = _state.value.copy(rootAvailable = installer.isAvailable())
    }

    /**
     * Removes an app: through root with no question asked when the user switched that on, through
     * Android's dialog otherwise.
     *
     * A root removal that does not go through - root taken away since, or pm refusing - falls back
     * to the dialog rather than doing nothing. Nothing needs refreshing here on success: the
     * package-removed broadcast that follows is what updates the library and finishes a pending
     * "remove and install again", whichever way the app was removed.
     */
    fun uninstall(packageName: String) {
        val app = getApplication<Application>()
        if (!repository.settings().rootSilentUninstallEnabled) {
            launchUninstall(app, packageName)
            return
        }
        viewModelScope.launch {
            val result = installer.uninstall(packageName)
            if (!result.success) launchUninstall(app, packageName)
        }
    }

    fun loadGitHubRepository(input: String) = viewModelScope.launch {
        runCatching { githubSource.parseRepository(input) }
            .onSuccess { repo ->
                repository.saveGithubRepository(repo)
                _state.value = _state.value.copy(
                    githubRepositories = repository.githubRepositories(),
                    githubSearchResults = GitHubCatalog.search(_state.value.query, repository.githubRepositories()),
                    githubActiveRepository = repo,
                    githubLoading = true,
                    githubReleases = emptyList(),
                    message = null
                )
                runCatching { githubSource.releases(repo) }
                    .onSuccess { releases -> _state.value = _state.value.copy(githubLoading = false, githubReleases = releases) }
                    .onFailure { error -> _state.value = _state.value.copy(githubLoading = false, message = error.message ?: string(R.string.vm_github_releases_failed)) }
            }
            .onFailure { error ->
                if (!showReservedSource(error)) _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_github_bad_url)) }
            }
    }

    /**
     * Opens the store-style page for a catalogue entry: repository metadata and releases are
     * fetched together so the page can show version, size and release notes like a store listing.
     */
    private var githubAppJob: Job? = null

    fun openGitHubApp(entry: GitHubCatalogEntry) {
        githubAppJob?.cancel()
        _state.update {
            it.copy(githubApp = GitHubAppUiState(entry = entry, loading = true), githubActiveRepository = entry.repository)
        }
        githubAppJob = viewModelScope.launch {
            val info = runCatching { githubSource.repositoryInfo(entry.repository) }
            val releases = runCatching { githubSource.releases(entry.repository) }
            // Optional: most projects publish these under fastlane metadata, many do not.
            val screenshots = runCatching { githubSource.screenshots(entry.repository) }
                .getOrDefault(emptyList())
            val failure = info.exceptionOrNull() ?: releases.exceptionOrNull()
            ensureActive()
            _state.update {
                if (it.githubApp.entry?.repository != entry.repository) {
                    it
                } else {
                    it.copy(
                        githubApp = it.githubApp.copy(
                            info = info.getOrNull()?.copy(screenshots = screenshots),
                            releases = releases.getOrDefault(emptyList()),
                            loading = false,
                            // Metadata alone failing is not fatal: releases are what the install needs.
                            error = if (releases.isFailure) {
                                failure?.message ?: string(R.string.vm_github_releases_failed)
                            } else null
                        ),
                        githubReleases = releases.getOrDefault(emptyList())
                    )
                }
            }
        }
    }

    fun retryGitHubApp() {
        _state.value.githubApp.entry?.let(::openGitHubApp)
    }

    fun closeGitHubApp() {
        githubAppJob?.cancel()
        githubAppJob = null
        dismissSourceReplacement()
        _state.update { it.copy(githubApp = GitHubAppUiState()) }
    }

    fun openGitHubRelease(release: GitHubRelease) {
        _state.value = _state.value.copy(githubSelectedRelease = release)
    }

    fun closeGitHubRelease() {
        _state.value = _state.value.copy(githubSelectedRelease = null)
    }

    fun removeGitHubRepository(repositoryToRemove: GitHubRepository) {
        repository.removeGithubRepository(repositoryToRemove)
        _state.value = _state.value.copy(
            githubRepositories = repository.githubRepositories(),
            githubActiveRepository = _state.value.githubActiveRepository?.takeUnless { it == repositoryToRemove },
            githubReleases = if (_state.value.githubActiveRepository == repositoryToRemove) emptyList() else _state.value.githubReleases
        )
    }

    fun installGitHubAsset(asset: GitHubAsset) {
        val repositorySource = _state.value.githubActiveRepository
        if (repositorySource == null) {
            _state.value = _state.value.copy(message = string(R.string.msg_github_open_repo_first))
            return
        }
        askOnMeteredNetwork {
            GitHubInstallScheduler.enqueue(getApplication(), asset, repositorySource, _state.value.githubSelectedRelease?.id)
            _state.value = _state.value.copy(message = string(R.string.vm_github_queued, asset.name))
        }
    }

    fun saveSettings(settings: StoreSettings) {
        val effective = RootSettingsGuard.apply(settings, repository.settings(), _state.value.rootAvailable)
        repository.saveSettings(effective)
        // The yes was given about one setting; changing it makes the yes meaningless either way.
        MeteredDownloadConsent.forget()
        viewModelScope.launch {
            settingsRepository.update { effective.toAppSettings() }
        }
        UpdateScheduler.schedule(getApplication(), effective)
        val announce = dev.wystore.settings.SettingsSaveAnnouncement
            .announces(_state.value.settings, effective)
        _state.value = _state.value.copy(
            settings = effective,
            message = if (announce) {
                string(R.string.msg_settings_saved)
            } else {
                null
            }
        )
    }

    /** The newest downloaded version of [packageName]; two can briefly exist while a newer one lands. */
    fun pendingUpdate(packageName: String): PendingUpdate? =
        _state.value.pendingUpdates.filter { it.packageName == packageName }.maxByOrNull { it.versionCode }

    fun installedApp(packageName: String): InstalledApp? = repository.installedApps().firstOrNull { it.packageName == packageName }

    /**
     * Throws away a downloaded APK the user does not want after all.
     *
     * The only thing offered on a "ready to install" row was Install, so downloading something by
     * mistake left it on the device with no way out except installing it.
     */
    fun discardPendingUpdate(packageName: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                queueRepository.remove(packageName)
                PendingUpdateNotifier(getApplication()).refresh()
            }
            val pending = withContext(Dispatchers.IO) { queueRepository.getPendingUpdates() }
            _state.update { it.copy(pendingUpdates = pending) }
        }
    }

    /**
     * Picks the queue up where background work left it - see [dev.wystore.background.QueueRecovery].
     * Called when the app comes to the front.
     */
    fun resumeQueue() {
        viewModelScope.launch { runCatching { dev.wystore.background.QueueRecovery.resume(getApplication()) } }
        // A dialog closed without an answer is released only once its grace has passed, and the
        // user who closed it is usually still here, looking at "waiting for Android". One more
        // look after the grace frees it without asking them to leave and come back. Cancelled
        // when the app leaves the front - a dialog then on top must not be taken away.
        stuckInstallWatch?.cancel()
        stuckInstallWatch = viewModelScope.launch {
            kotlinx.coroutines.delay(dev.wystore.updates.StuckInstallPolicy.GRACE_MILLIS + 1_000)
            runCatching { dev.wystore.background.QueueRecovery.resume(getApplication()) }
        }
    }

    /** The app left the front; see [resumeQueue]. */
    fun pauseQueue() {
        stuckInstallWatch?.cancel()
        stuckInstallWatch = null
    }

    private var stuckInstallWatch: kotlinx.coroutines.Job? = null

    fun refreshPendingUpdates() {
        viewModelScope.launch(Dispatchers.IO) {
            val pending = queueRepository.getPendingUpdates()
            _state.update { it.copy(pendingUpdates = pending) }
        }
    }

    fun reportInstallPermissionRequired(packageName: String? = null) {
        // Every other install in the batch would stop at the same permission, so the batch ends
        // rather than marching through the list raising the same message for each app.
        cancelInstallAll()
        // Recorded durably as well, so the install can resume after the user returns from Android
        // Settings even if the process was killed while they were away.
        if (packageName != null) {
            viewModelScope.launch { queueRepository.markAwaitingUnknownSources(packageName) }
        }
        _state.update { it.copy(message = string(R.string.msg_install_permission_required)) }
    }

    /** Packages parked waiting for install-from-unknown-sources, restored from the durable queue. */
    suspend fun packagesAwaitingUnknownSources(): List<String> =
        queueRepository.awaitingUnknownSources().map { it.packageName }

    suspend fun clearAwaitingUnknownSources(packageName: String) {
        queueRepository.clearAwaitingUnknownSources(packageName)
    }

    /**
     * The install never reached Android because another install held the install slot.
     *
     * The row is back to waiting, so the app it was queued behind must not keep waiting on it: the
     * package goes to the head of the batch and the batch stands down until the slot frees.
     */
    fun reportInstallDeferred(packageName: String) {
        installAllCurrent = null
        installAllHandedOver = false
        _state.update {
            it.copy(
                installAllCurrent = null,
                installAllRemaining = listOf(packageName) + it.installAllRemaining.filterNot { p -> p == packageName }
            )
        }
        publishQueue()
    }

    /**
     * The install was never handed over and never will be for this app - the archive did not
     * verify, or Android refused to take it. The rest of the batch is not its fault.
     */
    private fun abandonCurrentBatchInstall() {
        if (installAllCurrent == null) return
        installAllCurrent = null
        installAllHandedOver = false
        _state.update { it.copy(installAllCurrent = null) }
        publishQueue()
        startNextBatchInstall()
    }

    fun reportInstallStarted(packageName: String) {
        // By the time Android takes the install the ready row may be gone from the state, and the
        // message named the app by its package: "Confirm installation of ru.rutube.app".
        val label = pendingUpdate(packageName)?.label?.takeIf { it.isNotBlank() } ?: labelFor(packageName)
        _state.update { it.copy(message = string(R.string.msg_install_started, label)) }
    }

    fun reportInstallLaunchFailure(message: String) {
        abandonCurrentBatchInstall()
        _state.update { it.copy(message = message) }
    }

    /**
     * Drops a downloaded update whose verified identity was never persisted. Such an item cannot be
     * re-checked against what verification actually read at download time, so it is removed and the
     * user is told to download it again instead of being offered an unverifiable install.
     */
    fun discardUnverifiablePendingUpdate(packageName: String) {
        abandonCurrentBatchInstall()
        val label = pendingUpdate(packageName)?.label?.takeIf { it.isNotBlank() } ?: labelFor(packageName)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { queueRepository.remove(packageName) }
            withContext(Dispatchers.IO) { PendingUpdateNotifier(getApplication()).refresh() }
            val pending = withContext(Dispatchers.IO) { queueRepository.getPendingUpdates() }
            _state.update {
                it.copy(
                    pendingUpdates = pending,
                    message = string(
                        R.string.msg_install_needs_redownload,
                        label
                    )
                )
            }
        }
    }

    fun permissionSnapshot() = queueCoordinator.permissionSnapshot()

    fun startQueue() {
        askOnMeteredNetwork { viewModelScope.launch { queueCoordinator.startQueue() } }
    }

    /**
     * Acts on everything the queue holds, in order.
     *
     * "Update all" used to call [startQueue], which looks for the next item to *download*. Once the
     * updates were already downloaded — which is exactly when the button appears — there was
     * nothing to download and the button did nothing at all. Downloaded updates are installed one
     * after another; anything still waiting to be fetched starts fetching.
     */
    fun updateAll() {
        automaticInstallPackages.clear()
        // Added to what the batch is already carrying rather than replacing it: a batch running
        // when this is pressed would otherwise lose its remaining list and rebuild it from every
        // downloaded update - including the one whose dialog the user had just dismissed.
        _state.update { state ->
            val queued = state.installAllRemaining
            state.copy(
                installAllRemaining = queued + state.pendingUpdates
                    .map { it.packageName }
                    .filter { it !in queued && it != installAllCurrent }
            )
        }
        startNextBatchInstall()
        // Installing what is already downloaded costs nothing; only the fetching part is asked
        // about, and only when there is in fact something left to fetch.
        askOnMeteredNetwork {
            viewModelScope.launch { runCatching { queueCoordinator.startQueue() } }
        }
    }

    /**
     * Looks up catalogue icons for packages the queue mentions.
     *
     * Only the ones not resolved yet, and only from what the catalogue cache already holds: this
     * runs on every queue change and must not turn into a request per row.
     */
    /**
     * Icons for the downloaded-and-waiting rows.
     *
     * A GitHub release adopts the package name written inside its APK, which is in no catalogue
     * this app caches and belongs to nothing installed yet - so those rows were the only ones in
     * "ready to install" with an empty grey tile. The row still remembers which repository it came
     * from, and the repository has a picture.
     */
    private fun resolvePendingIcons(pending: List<PendingUpdate>) {
        resolveIcons(pending.map { update -> update.packageName })
        val fromGitHub = pending.mapNotNull { update ->
            val repository = update.githubRepository ?: return@mapNotNull null
            dev.wystore.data.GitHubCatalog.find(repository.displayName)
                ?.iconUrl
                ?.let { update.packageName to it }
        }
        if (fromGitHub.isEmpty()) return
        // Whatever the catalogue cache already knows wins; this only fills the gaps.
        _state.update { it.copy(packageIcons = fromGitHub.toMap() + it.packageIcons) }
    }

    /**
     * Packages already looked up, however that ended.
     *
     * This runs on every queue change, and a download reports progress twice a second: without it,
     * a package nothing has an icon for was looked up again on every one of those - and looked up
     * again forever, since the answer never changed.
     */
    private val iconLookupsAttempted = mutableSetOf<String>()

    private fun resolveIcons(packages: List<String>) {
        val known = _state.value.packageIcons
        val missing = packages.distinct()
            .filter { it.isNotBlank() && it !in known && it !in iconLookupsAttempted }
        if (missing.isEmpty()) return
        iconLookupsAttempted += missing
        viewModelScope.launch(Dispatchers.IO) {
            val found = missing.mapNotNull { packageName ->
                val icon = catalogRepository.cachedIcon(packageName)
                    ?: dev.wystore.data.GitHubCatalog.findByPlaceholder(packageName)?.iconUrl
                    ?: fetchIcon(packageName)
                icon?.let { packageName to it }
            }
            if (found.isEmpty()) return@launch
            _state.update { it.copy(packageIcons = it.packageIcons + found) }
        }
    }

    /**
     * The source's own picture for a package no cache knows.
     *
     * Every app in the catalogue has one, so a blank tile means nobody has asked yet rather than
     * that there is nothing to show. Asked once per package per run of the app, and remembered, so
     * this is a single request for a row that would otherwise stay blank for good.
     */
    private suspend fun fetchIcon(packageName: String): String? = try {
        val app = source.details(packageName, includeReviews = false)
        app.iconUrl?.takeIf { it.isNotBlank() }?.also { catalogRepository.rememberIcons(listOf(app)) }
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (_: Throwable) {
        null
    }

    /** Speed per downloading row, from the byte counts it reports; see [TransferRate]. */
    private val transferRates = mutableMapOf<String, TransferRate.Sample>()

    private fun updateTransferRates(rows: List<QueueItemSnapshot>) {
        val now = android.os.SystemClock.elapsedRealtime()
        val downloading = rows.filter { it.state == QueueState.DOWNLOADING && it.totalBytes > 0 }
        transferRates.keys.retainAll(downloading.mapTo(mutableSetOf()) { it.id })
        downloading.forEach { row ->
            transferRates[row.id] = TransferRate.next(transferRates[row.id], row.downloadedBytes, now)
        }
    }

    /** The queue as last read, kept so the cards can be redrawn when the batch moves on. */
    private var queueRows: List<QueueItemSnapshot> = emptyList()

    private fun queueItems(
        rows: List<QueueItemSnapshot>,
        statusOf: (QueueItemSnapshot) -> InstallQueueStatus
    ) = rows.map { item ->
        InstallQueueItem(
            id = item.id,
            packageName = item.packageName,
            label = item.label,
            status = statusOf(item),
            versionName = item.versionName,
            // Byte counters survive the transfer; showing them for DOWNLOADING and PAUSED keeps
            // the partial progress visible while paused without leaving a bar on finished items.
            progress = if (
                item.totalBytes > 0 &&
                (item.state == QueueState.DOWNLOADING || item.state == QueueState.PAUSED)
            ) DownloadProgress(
                downloadedBytes = item.downloadedBytes,
                totalBytes = item.totalBytes,
                artifactIndex = item.artifactIndex,
                artifactCount = item.artifactCount,
                bytesPerSecond = if (item.state == QueueState.DOWNLOADING) {
                    transferRates[item.id]?.bytesPerSecond ?: 0
                } else 0L,
                etaSeconds = if (item.state == QueueState.DOWNLOADING) {
                    transferRates[item.id]?.let { TransferRate.etaSeconds(it, item.totalBytes) }
                } else null
            ) else null,
            errorCode = item.errorCode,
            requiresUpdateOwnership = item.requiresUpdateOwnership,
            source = item.source,
            detail = item.errorDetail,
            githubRepository = item.githubRepository,
            awaitingConfirmation = item.state == QueueState.INSTALLING && item.id in confirmationDialogs,
            canShowDialogAgain = item.state == QueueState.INSTALLING && confirmationDialogs[item.id] != null,
            pauseReason = if (item.state == QueueState.PAUSED) {
                dev.wystore.updates.QueuePauseReasonPolicy.decode(item.errorDetail)
            } else null,
            updatedAt = item.updatedAt
        )
    }

    /** See [dev.wystore.updates.ConfirmationDialogs]; read when the cards are built. */
    private var confirmationDialogs: Map<String, android.content.Intent?> = emptyMap()

    /**
     * Brings back Android's dialog for an install waiting on it. Without the dialog - the app was
     * restarted behind it - or when Android will not open it again, the install is called off and
     * the row goes back to Install, which asks afresh.
     */
    fun showInstallDialogAgain(id: String) {
        viewModelScope.launch {
            val dialog = dev.wystore.updates.ConfirmationDialogs.dialogFor(id)
            val shown = dialog != null && runCatching {
                getApplication<Application>().startActivity(
                    android.content.Intent(dialog).addFlags(dev.wystore.updates.InstallResultReceiver.DIALOG_FLAGS)
                )
            }.isSuccess
            if (!shown) {
                runCatching { queueCoordinator.cancelAwaitingInstall(id) }
                return@launch
            }
            // Asked again just now: the grace before an unanswered dialog is given up on starts
            // over, or an answer given to this one could be cut off as if nobody had replied. Only
            // a session still marked as waiting - a silent install's mark is what tells it apart.
            withContext(Dispatchers.IO) {
                runCatching {
                    val dao = dev.wystore.data.local.WyStoreDatabase.getInstance(getApplication()).updateQueueDao
                    val waiting = dev.wystore.updates.InstallSessionWriter.SESSION_AWAITING_USER
                    if (dao.getSession(id)?.state == waiting) {
                        dao.updateSessionState(id, waiting, System.currentTimeMillis())
                    }
                }
            }
        }
    }

    /** Calls off an install waiting on Android's dialog; see [QueueCoordinator.cancelAwaitingInstall]. */
    fun cancelAwaitingInstall(id: String) {
        viewModelScope.launch { runCatching { queueCoordinator.cancelAwaitingInstall(id) } }
    }

    /**
     * What the cards show: the install the batch has just started already reads as installing.
     * The whole queue is kept: truncating hid older rows from Updates, Search and Details
     * entirely, so a failed item could become unreachable.
     */
    private fun publishQueue() {
        val starting = installAllCurrent?.takeUnless { installAllHandedOver }
        _state.update {
            it.copy(installQueue = queueItems(queueRows) { row -> row.state.toDisplayedStatus(row.packageName, starting) })
        }
    }

    /** Hands the Activity the next install of a batch, or drains silent Shizuku installs in order. */
    private fun startNextBatchInstall() {
        batchDriver.start(
            scope = viewModelScope,
            hasCurrent = { installAllCurrent != null },
            hasRemaining = { _state.value.installAllRemaining.isNotEmpty() },
            generation = { batchGeneration },
            step = ::startNextBatchInstallChecked
        )
    }

    /**
     * Runs one step of the install batch.
     *
     * Returns true when the package was handled directly (silent Shizuku install) and the driver
     * should immediately advance to the next remaining package; returns false when the batch is
     * empty, superseded, or handed off to the Activity's confirmation dialog.
     */
    private suspend fun startNextBatchInstallChecked(): Boolean {
        if (installAllCurrent != null) return false
        val generation = batchGeneration
        val stillPending = _state.value.pendingUpdates.mapTo(mutableSetOf()) { it.packageName }
        var remaining = _state.value.installAllRemaining
        val rejected = mutableSetOf<String>()
        var next = InstallBatchPolicy.next(remaining, stillPending)
        while (next != null && next in automaticInstallPackages) {
            val packageName = next
            val pending = _state.value.pendingUpdates.firstOrNull { it.packageName == packageName } ?: return false
            val permitted = automaticInstallAllowed(pending)
            if (generation != batchGeneration) return false
            if (permitted || packageName !in automaticInstallPackages) break
            automaticInstallPackages.remove(packageName)
            rejected += packageName
            remaining = remaining.filterNot { it == packageName }
            next = InstallBatchPolicy.next(remaining, stillPending)
        }
        if (generation != batchGeneration) return false
        _state.update {
            val latest = it.installAllRemaining.filterNot { packageName -> packageName in rejected }
            it.copy(installAllRemaining = if (next == null) latest.filter { packageName -> packageName in stillPending }
                else InstallBatchPolicy.remainingAfter(latest, next))
        }
        if (next == null) return false
        installAllCurrent = next
        installAllHandedOver = false
        _state.update { it.copy(installAllCurrent = next) }
        publishQueue()
        // Spent the moment the installer is asked. Cleared here rather than for the whole batch at
        // once, because the batch list itself lives in memory: whatever has not been offered yet
        // must still be there if the app is closed before its turn comes.
        runCatching { autoInstallStore.clear(next) }
        // The user already answered "all of them", so the per-item prompt is not asked again.
        viewModelScope.launch { runCatching { queueCoordinator.dismissOfferedNext() } }

        // When Root or Shizuku is the preferred install method and ready, attempt silent install
        // directly (following InstallModePolicy.fallbackChain) before falling back to Android's
        // confirmation dialog.
        val pendingItem = _state.value.pendingUpdates.firstOrNull { it.packageName == next }
        val activeSettings = repository.settings()
        val directModes = if (pendingItem != null) {
            InstallBatchPolicy.directInstallModes(
                preferred = activeSettings.preferredInstallMethod,
                rootSilentInstallEnabled = activeSettings.rootSilentInstallEnabled,
                requiresUpdateOwnership = pendingItem.requiresUpdateOwnership,
                requiresUserConfirmation = pendingItem.requiresUserConfirmation
            )
        } else {
            emptyList()
        }
        if (directModes.isNotEmpty()) {
            val backgroundInstaller = dev.wystore.updates.BackgroundInstaller(getApplication())
            val explicitRequest = next !in automaticInstallPackages
            for (mode in directModes) {
                val readyRowId = withContext(Dispatchers.IO) {
                    queueRepository.readyToInstallSnapshots()
                        .firstOrNull { it.packageName == next }
                        ?.id
                }
                if (generation != batchGeneration) return false
                if (readyRowId == null) {
                    // Row is no longer READY_TO_INSTALL (e.g., already installed, failed, or removed).
                    installAllCurrent = null
                    installAllHandedOver = false
                    _state.update { it.copy(installAllCurrent = null) }
                    publishQueue()
                    return true
                }
                val handled = when (mode) {
                    dev.wystore.updates.InstallMode.SILENT_ROOT -> withContext(Dispatchers.IO) {
                        try {
                            backgroundInstaller.installViaRoot(
                                queueId = readyRowId,
                                packageName = next,
                                explicitRequest = explicitRequest
                            )
                        } catch (c: kotlinx.coroutines.CancellationException) {
                            throw c
                        } catch (_: Throwable) {
                            false
                        }
                    }
                    dev.wystore.updates.InstallMode.SILENT_SHIZUKU -> {
                        val ready = withContext(Dispatchers.IO) { shizukuInstaller.awaitReady() }
                        if (generation != batchGeneration) return false
                        if (!ready) false else withContext(Dispatchers.IO) {
                            try {
                                backgroundInstaller.installViaShizuku(
                                    queueId = readyRowId,
                                    packageName = next,
                                    explicitRequest = explicitRequest
                                )
                            } catch (c: kotlinx.coroutines.CancellationException) {
                                throw c
                            } catch (_: Throwable) {
                                false
                            }
                        }
                    }
                    dev.wystore.updates.InstallMode.USER_CONFIRMATION -> false
                }
                if (generation != batchGeneration) return false
                if (handled) {
                    val rowState = withContext(Dispatchers.IO) {
                        queueRepository.getEntityById(readyRowId)?.state
                    }
                    if (generation != batchGeneration) return false
                    if (rowState == QueueState.INSTALLING.name) {
                        // Uncertain commit whose PackageInstaller session is still holding the
                        // install slot: hand over tracking to advanceBatchIfSettled until it ends.
                        installAllHandedOver = true
                        publishQueue()
                        return false
                    }
                    installAllCurrent = null
                    installAllHandedOver = false
                    _state.update { it.copy(installAllCurrent = null) }
                    publishQueue()
                    refreshLibrary(reportConfirmed = true)
                    return true
                }
            }
        }
        if (generation != batchGeneration) return false
        _installRequest.value = next
        return false
    }

    /**
     * A tap on "Install" for something already downloaded.
     *
     * It used to go straight to the Activity, so pressing Install on several cards in a row threw
     * several confirmation dialogs at Android at once and all but one were lost. Taps join the same
     * queue "update all" walks: one dialog at a time, and the next is handed over as soon as the
     * system is free again.
     */
    fun requestInstall(packageName: String) {
        if (packageName.isBlank()) return
        automaticInstallPackages.remove(packageName)
        if (packageName == installAllCurrent) return
        if (packageName in _state.value.installAllRemaining) {
            // Already in the batch, which may have stood down; move it to the head so the explicit
            // tap runs next instead of waiting behind queued updates.
            _state.update { it.copy(installAllRemaining = InstallBatchPolicy.prepend(it.installAllRemaining, packageName)) }
            startNextBatchInstall()
            return
        }
        // Only something actually downloaded joins the batch. Taking a package the queue does not
        // have would clear the whole list on the next turn, since a batch with nothing installable
        // in it is a finished batch - one stray tap would throw away every install queued behind.
        if (_state.value.pendingUpdates.none { it.packageName == packageName }) {
            _state.update { it.copy(message = string(R.string.msg_install_artifact_missing)) }
            return
        }
        _state.update { it.copy(installAllRemaining = InstallBatchPolicy.prepend(it.installAllRemaining, packageName)) }
        startNextBatchInstall()
    }

    /**
     * Moves the batch on once the app it is waiting for has settled.
     *
     * Driven by the queue rather than by the Activity's install callback: a session install reports
     * to [dev.wystore.updates.InstallResultReceiver], so that callback never fires for it and the
     * batch stopped after the first app.
     */
    private fun advanceBatchIfSettled(queue: List<InstallQueueItem>) {
        if (!batchDriver.shouldAdvanceOnQueueUpdate()) return
        val current = installAllCurrent ?: return
        val statuses = queue.filter { it.packageName == current }.map { it.status }
        if (InstallBatchPolicy.isHandedOver(statuses)) installAllHandedOver = true
        if (!InstallBatchPolicy.isSettled(statuses, installAllHandedOver)) return
        installAllCurrent = null
        installAllHandedOver = false
        _state.update { it.copy(installAllCurrent = null) }
        publishQueue()
        // The app that just settled may have asked to be installed again: a firmware that refuses
        // installer sessions puts it back with a standing request, meant for the system installer.
        // That request is read when the pending list changes - which can happen while this app is
        // still the batch's current one and is therefore skipped - so it is read again here.
        requestAutoInstalls(_state.value.pendingUpdates)
        startNextBatchInstall()
    }

    fun cancelInstallAll() {
        batchGeneration++
        automaticInstallPackages.clear()
        installAllCurrent = null
        installAllHandedOver = false
        _installRequest.value = null
        _state.update { it.copy(installAllRemaining = emptyList(), installAllCurrent = null) }
        publishQueue()
    }

    /**
     * Carries out the installs the download worker recorded for "install as soon as it is
     * downloaded".
     *
     * The download usually finishes with the app in the background, where Android's confirmation
     * dialog cannot be shown, so the worker only writes the request down. This is where it is
     * turned into an actual install, the next time the app is on screen.
     */
    private fun requestAutoInstalls(pending: List<PendingUpdate>) {
        if (_installRequest.value != null) return
        val requested = runCatching { autoInstallStore.requested() }.getOrDefault(emptySet())
        if (requested.isEmpty()) return
        viewModelScope.launch {
            val generation = batchGeneration
            val settings = withContext(Dispatchers.IO) { repository.settings() }
            val installedPackages = withContext(Dispatchers.IO) {
                repository.installedApps().mapTo(mutableSetOf()) { it.packageName }
            }
            if (!settings.autoInstallUpdates) {
                val staleUpdates = requested.filter { pkg ->
                    val ready = pending.firstOrNull { it.packageName == pkg }
                    pkg in installedPackages &&
                        ready?.immediateUserRequest != true &&
                        ready?.requiresUpdateOwnership != true &&
                        ready?.requiresUserConfirmation != true
                }
                if (staleUpdates.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        for (pkg in staleUpdates) {
                            runCatching { autoInstallStore.clear(pkg) }
                        }
                    }
                }
            }
            val effectiveRequested = runCatching { autoInstallStore.requested() }.getOrDefault(emptySet())
            if (generation != batchGeneration || effectiveRequested.isEmpty()) return@launch
            val candidates = InstallBatchPolicy.autoInstallAdditions(
                requested = effectiveRequested,
                pending = pending.map { it.packageName },
                alreadyQueued = _state.value.installAllRemaining,
                current = installAllCurrent
            )
            val allowed = mutableSetOf<String>()
            for (packageName in candidates) {
                val ready = pending.firstOrNull { it.packageName == packageName } ?: continue
                if (automaticInstallAllowed(ready)) allowed += packageName
            }
            if (generation != batchGeneration || allowed.isEmpty()) return@launch
            val latestPending = _state.value.pendingUpdates
            // A manual batch or another queue emission may have advanced while the device was
            // queried. Enrol only requests still pending and not already carried by that batch.
            val additions = InstallBatchPolicy.autoInstallAdditions(
                requested = allowed,
                pending = latestPending.map { it.packageName },
                alreadyQueued = _state.value.installAllRemaining,
                current = installAllCurrent
            )
            if (additions.isEmpty()) return@launch
            val immediatePackages = latestPending
                .filter { it.immediateUserRequest || it.packageName !in installedPackages }
                .mapTo(mutableSetOf()) { it.packageName }
            val ordered = InstallBatchPolicy.orderPendingForAutoInstall(additions, immediatePackages)
            val (immediateAdditions, regularAdditions) = ordered.partition { it in immediatePackages }
            automaticInstallPackages.addAll(ordered)
            _state.update { state ->
                val kept = state.installAllRemaining.filterNot { it in immediateAdditions }
                state.copy(installAllRemaining = immediateAdditions + kept + regularAdditions)
            }
            // The batch advances after each system installer result, including automatic offers.
            startNextBatchInstall()
        }
    }

    private suspend fun automaticInstallAllowed(pending: PendingUpdate): Boolean = withContext(Dispatchers.IO) {
        try {
            val settings = repository.settings()
            val installed = repository.installedAppFresh(pending.packageName)
            if (installed == null && pending.immediateUserRequest && settings.autoInstallNewApps) {
                return@withContext true
            }
            val managed = repository.observeGooglePlayUpdates(listOfNotNull(installed))
                .firstOrNull { it.packageName == pending.packageName }
            dev.wystore.updates.AutomaticInstallPolicy.mayOffer(managed, installed,
                settings, pending.userRequested, pending.requiresUpdateOwnership,
                pending.requiresUserConfirmation)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            // A failed package-manager read is not evidence that the app was removed. Keep the
            // durable request and its files, report why it stopped, and let a later attempt retry.
            dev.wystore.data.EventLog(getApplication()).record(
                packageName = pending.packageName,
                code = "AUTO_INSTALL_CHECK_FAILED",
                detail = "${error.javaClass.simpleName}: ${error.message}"
            )
            _state.update { it.copy(message = string(R.string.msg_install_reverify_failed)) }
            false
        }
    }

    /**
     * Looks for a newer Wy Store on its own public repository.
     *
     * The result is only a statement about versions; whether the build is installable is decided
     * later by the same signature check every other app goes through.
     */
    fun checkSelfUpdate() {
        _state.update { it.copy(selfUpdate = SelfUpdateStatus.Checking) }
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { selfUpdateChecker.check() }
            _state.update { it.copy(selfUpdate = status) }
        }
    }

    /** Queues the release found by [checkSelfUpdate] and starts the queue working on it. */
    fun installSelfUpdate() {
        val available = _state.value.selfUpdate as? SelfUpdateStatus.Available ?: return
        askOnMeteredNetwork {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    selfUpdateChecker.enqueue(available.release, userRequested = true)
                }
                queueCoordinator.startQueue()
                _state.update { it.copy(message = string(R.string.about_update_queued)) }
            }
        }
    }

    /**
     * The download the "this is mobile data" question is holding, or null when nothing is asked.
     *
     * Held rather than described: every caller phrases its own download differently, and the answer
     * has to start exactly what the button would have started.
     */
    private var meteredDownloadAction: (() -> Unit)? = null

    /**
     * Runs [start], or asks first when the connection charges for it and the settings say Wi-Fi.
     *
     * A transfer the user asked for has always run on whatever connection there was - waiting for
     * Wi-Fi turns "Install" into a row that sits in the queue - so the Wi-Fi-only setting was
     * quietly spent instead of honoured. Both can be true if the question is put.
     */
    private fun askOnMeteredNetwork(start: () -> Unit) {
        // Read rather than taken from the UI state: the state is refreshed by screens, and a
        // question about the network settings must be asked of the settings as they are now.
        val settings = repository.settings()
        if (!MeteredDownloadPolicy.requiresConsent(
                wifiOnly = settings.wifiOnly,
                allowMobileData = settings.allowMobileData,
                isMetered = isActiveNetworkMetered(getApplication()),
                allowedThisSession = MeteredDownloadConsent.isAllowedThisSession()
            )
        ) {
            start()
            return
        }
        meteredDownloadAction = start
        _state.update { it.copy(meteredDownloadPrompt = true) }
    }

    /**
     * "Download anyway". [always] is the checkbox: it moves the setting itself to "mobile data is
     * allowed", which is what makes background updates use it too. Without it the yes lasts as long
     * as the app is running.
     */
    fun confirmMeteredDownload(always: Boolean) {
        val start = meteredDownloadAction
        meteredDownloadAction = null
        _state.update { it.copy(meteredDownloadPrompt = false) }
        if (always) {
            saveSettings(repository.settings().copy(wifiOnly = false, allowMobileData = true))
        }
        MeteredDownloadConsent.allowForThisSession()
        start?.invoke()
    }

    /** "Not now": the download is not started, and the next one asks again. */
    fun cancelMeteredDownload() {
        meteredDownloadAction = null
        _state.update { it.copy(meteredDownloadPrompt = false) }
    }

    /**
     * Starts one row the user picked, taking the transfer slot from whatever holds it.
     *
     * This used to dispatch the row and nothing more. With another download running, the worker
     * found the slot taken and left the row waiting, so "Download now" on Updates and "Update" in
     * the library did nothing at all whenever the queue was busy.
     */
    fun queueDownload(id: String) {
        askOnMeteredNetwork { viewModelScope.launch { queueCoordinator.downloadNow(id) } }
    }

    fun queueSkip(id: String) {
        viewModelScope.launch { runCatching { queueCoordinator.skip(id) } }
    }

    /** Stops the transfer on this row and keeps its bytes. */
    fun queuePause(id: String) {
        viewModelScope.launch { runCatching { queueCoordinator.pause(id) } }
    }

    /** Carries this row on from the bytes it already has. */
    fun queueResume(id: String) {
        askOnMeteredNetwork {
            viewModelScope.launch { runCatching { queueCoordinator.resume(id) } }
        }
    }

    /**
     * Retries a stopped queue item. The consolidated error notification is rebuilt from what is
     * still failing, so acting on the notification makes it go away instead of leaving a stale
     * entry in the shade.
     */
    fun queueRetry(id: String) {
        askOnMeteredNetwork {
            viewModelScope.launch {
                queueCoordinator.retry(id)
                refreshErrorNotification()
            }
        }
    }

    /**
     * Drops a stopped row and whatever it downloaded.
     *
     * Skip and cancel both leave the row on the Updates screen as "canceled" with Retry as the only
     * offer, so an item the user had finished with stayed in the queue for good and its archive
     * stayed on disk with it.
     */
    fun queueDiscard(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { queueRepository.discard(id) }
            refreshErrorNotification()
        }
    }

    fun queueCancel(id: String) {
        viewModelScope.launch {
            // A row that moved on between the frame and the tap is not a reason to close the app.
            runCatching { queueCoordinator.cancel(id) }
            refreshErrorNotification()
        }
    }

    /**
     * Rebuilds the consolidated error notification from what is still failing.
     *
     * Acting on a failure inside the app has to make its notification go away; otherwise the shade
     * keeps advertising a problem the user has already dealt with.
     */
    private suspend fun refreshErrorNotification() {
        withContext(Dispatchers.IO) {
            runCatching {
                dev.wystore.background.NotificationCoordinator(getApplication())
                    .publishErrors(queueRepository.failedSnapshots())
            }
        }
    }

    fun queueAcceptNext(installer: dev.wystore.updates.UserConfirmedInstaller) {
        viewModelScope.launch {
            // The installer rethrows when the files are gone or no longer verify. The same call
            // from MainActivity reports that; this one let it out of the coroutine and crashed.
            runCatching { queueCoordinator.acceptNext(installer) }.onFailure { error ->
                reportInstallLaunchFailure(error.message ?: string(R.string.msg_install_launch_failed))
            }
        }
    }

    fun queueDismissOfferedNext() {
        viewModelScope.launch { queueCoordinator.dismissOfferedNext() }
    }

    fun handlePackageInstallResult(packageName: String, success: Boolean, message: String?) {
        viewModelScope.launch {
            val dao = dev.wystore.data.local.WyStoreDatabase.getInstance(getApplication()).updateQueueDao
            val rows = dao.getByPackage(packageName)
            val entity = rows.firstOrNull {
                it.state == QueueState.INSTALLING.name || it.state == QueueState.AWAITING_USER_CONFIRMATION.name
            } ?: rows.firstOrNull()
            if (entity != null) {
                queueCoordinator.onInstallResult(entity.id, success, message)
            }
        }
        val pending = pendingUpdate(packageName)
        val installed = repository.installedApps().firstOrNull { it.packageName == packageName }
        val confirmed = pending?.takeIf { success && InstalledUpdateMatcher.matches(it, installed) }
        if (confirmed != null) {
            finalizePendingUpdate(confirmed)
            refreshLibrary()
            _state.update { it.copy(message = string(R.string.vm_installed, confirmed.label)) }
        } else {
            refreshLibrary()
            val alreadyConfirmed = success && pending == null && installed != null &&
                repository.managedApps().any { it.packageName == packageName && it.pinnedDigests == installed.signingDigests }
            val detail = when {
                alreadyConfirmed -> string(R.string.vm_installed, installed.label)
                success -> string(R.string.vm_install_mismatch)
                else -> message
            }
            _state.update { it.copy(message = detail?.takeIf { text -> text.isNotBlank() } ?: string(R.string.vm_install_incomplete)) }
        }
    }

    private fun finalizePendingUpdate(confirmed: PendingUpdate) {
        val current = repository.managedApps().firstOrNull { it.packageName == confirmed.packageName }
        val now = System.currentTimeMillis()
        if (confirmed.packageName != getApplication<Application>().packageName) repository.saveManaged(
            ManagedApp(
                packageName = confirmed.packageName,
                label = confirmed.label,
                pinnedDigests = confirmed.signingDigests,
                // On, whatever the app was installed from. Adopting is asking Wy Store to look
                // after the app; starting it switched off meant a Google app was adopted and then
                // never checked, so its page never learned there was a version to move to.
                autoUpdate = current?.autoUpdate ?: true,
                forceWyStore = current?.forceWyStore ?: false,
                addedAt = current?.addedAt ?: now,
                lastUpdatedAt = now,
                source = confirmed.source,
                githubRepository = confirmed.githubRepository,
                githubReleaseId = confirmed.githubReleaseId
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            // Only what this install settled. Every row of the package went, so a newer version
            // already downloaded - or still downloading - was deleted under the user.
            queueRepository.removeSettled(confirmed.packageName, confirmed.versionCode)
            PendingUpdateNotifier(getApplication()).refresh()
        }
    }

    fun exportBackupJson(): String = repository.exportBackupJson()

    fun exportBackupToUri(uri: android.net.Uri) = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            val json = repository.exportBackupJson()
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
            } ?: error(string(R.string.vm_backup_write_failed))
        }.onSuccess {
            // Remembered, so every later change to the library reaches this file by itself. A copy
            // that is only as current as the last time someone thought to export is not a copy.
            BackupLocation(getApplication()).remember(uri)
            _state.update { it.copy(message = string(R.string.vm_backup_saved)) }
        }.onFailure { error ->
            _state.update { it.copy(message = error.message ?: string(R.string.vm_backup_export_failed)) }
        }
    }

    fun importBackupFromUri(uri: android.net.Uri, merge: Boolean = false) = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            val json = getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error(string(R.string.vm_backup_read_failed))
            repository.restoreBackupJson(json, merge)
        }.onSuccess { summary ->
            refreshLibrary()
            val restoredSettings = repository.settings()
            UpdateScheduler.schedule(getApplication(), restoredSettings)
            _state.update { it.copy(
                githubRepositories = repository.githubRepositories(),
                settings = restoredSettings,
                message = SentenceJoin.sentences(summary.message, restoreCaveat())
            ) }
        }.onFailure { error ->
            if (!showReservedSource(error, backupFailed = true)) _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_backup_import_failed)) }
        }
    }

    /**
     * What a backup cannot carry, said where the person is when they find out.
     *
     * A backup restores what the app knows. It cannot restore what Android granted the app that
     * wrote it: an exemption from battery optimisation belongs to an application id, and the whole
     * reason to be restoring is usually that the id changed. Without it the background check still
     * runs, but when the system feels like it rather than on the schedule the settings promise -
     * and nothing on screen would have said so.
     */
    private fun restoreCaveat(): String {
        val granted = runCatching { queueCoordinator.permissionSnapshot().batteryOptimizationsIgnored }
            .getOrDefault(true)
        return if (granted) "" else string(R.string.msg_backup_restore_battery)
    }

    fun restoreBackupJson(json: String, merge: Boolean = false) {
        runCatching { repository.restoreBackupJson(json, merge) }
            .onSuccess { summary ->
                refreshLibrary()
                val restoredSettings = repository.settings()
                UpdateScheduler.schedule(getApplication(), restoredSettings)
                _state.update { it.copy(
                    githubRepositories = repository.githubRepositories(),
                    settings = restoredSettings,
                    message = summary.message
                ) }
            }
            .onFailure { error ->
                if (!showReservedSource(error, backupFailed = true)) _state.update { it.copy(message = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_backup_restore_failed)) }
            }
    }

    /** Adopting goes through [beginAdoption], which looks up the source first. */
    fun stopManaging(app: InstalledApp) {
        repository.removeManaged(app.packageName)
        refreshLibrary()
    }

    /** Apps accepted together that still need a decision, shown one dialog at a time. */
    private val adoptionBacklog = ArrayDeque<InstalledApp>()
    private val adoptionRequests = dev.wystore.data.AdoptionRequestTracker()
    private var adoptionTransferJob: Job? = null

    private fun isCurrentAdoption(prompt: AdoptionPrompt): Boolean =
        adoptionRequests.isCurrent(prompt.requestId) && _state.value.adoption?.requestId == prompt.requestId

    /**
     * Looks up where updates for [app] could come from, then asks.
     *
     * The package name is asked for first, because the store carrying that exact package is an
     * identity rather than a resemblance. Only when neither RuStore nor the GitHub catalogue knows
     * the package is the name searched, and then the user picks from what came back.
     */
    fun beginAdoption(app: InstalledApp, keepMessage: Boolean = false) {
        if (app.packageName == getApplication<Application>().packageName) return
        adoptionTransferJob?.cancel()
        val requestId = adoptionRequests.begin()
        _state.update {
            it.copy(
                adoption = AdoptionPrompt(app = app, waiting = adoptionBacklog.size, requestId = requestId),
                // The batch summary is posted just before the first leftover dialog opens; clearing
                // the message here wiped it before the snackbar could show it.
                message = if (keepMessage) it.message else null
            )
        }
        viewModelScope.launch {
            val lookup = lookUpAdoption(app, searchByName = true)
            _state.update { state ->
                val prompt = state.adoption?.takeIf { it.requestId == requestId && adoptionRequests.isCurrent(requestId) }
                    ?: return@update state
                state.copy(
                    adoption = prompt.copy(loading = false, options = lookup.options, lookupFailed = lookup.failed)
                )
            }
        }
    }

    private data class AdoptionLookup(val options: List<AdoptionOption>, val failed: Boolean)

    private suspend fun lookUpAdoption(app: InstalledApp, searchByName: Boolean): AdoptionLookup {
        if (app.packageName == getApplication<Application>().packageName) return AdoptionLookup(emptyList(), false)
        val exactResult = withContext(Dispatchers.IO) {
            runCatching { source.details(app.packageName, includeReviews = false) }
        }
        val exact = exactResult.getOrNull()
        // "Not there" is an answer; anything else is a question RuStore did not answer. Read as
        // "not there", a dropped connection told the user an app could not be taken over at all.
        val failed = exactResult.exceptionOrNull()?.let { error ->
            !(error is SourceFormatException && error.error == SourceError.RUSTORE_NOT_FOUND)
        } ?: false
        val catalogEntry = GitHubCatalog.findByPackage(app.packageName)
        val byName = if (!searchByName || exact != null || catalogEntry != null) emptyList() else {
            withContext(Dispatchers.IO) {
                runCatching { source.search(app.label, 1).apps }.getOrDefault(emptyList())
            }
        }
        val accepted = exact?.let {
            runCatching {
                UnverifiedSourceStore(getApplication()).acceptedArchiveDigest(app.packageName, it.signatureHint)
            }.getOrNull()
        }
        return AdoptionLookup(AdoptionPolicy.options(app, exact, catalogEntry, byName, accepted), failed)
    }

    /**
     * Takes the option the user picked. Returns true when it is a replacement: the handover is
     * recorded and the caller opens Android's uninstall dialog; the install follows from the
     * package-removed receiver, because the app may not survive the trip through that dialog.
     */
    fun acceptAdoption(option: AdoptionOption): Boolean {
        val prompt = _state.value.adoption ?: return false
        if (prompt.githubChecking) return false
        if (option is AdoptionOption.GitHub) {
            dev.wystore.data.ReservedGitHubRepository.error(option.repository)?.let { error ->
                showReservedSource(error)
                return false
            }
        }
        val handover = dev.wystore.ui.components.ownershipHandover(getApplication(), prompt.app)
        if (option is AdoptionOption.Replace || !AdoptionPolicy.canTrackInPlace(handover)) {
            val requiresOwnership = Build.VERSION.SDK_INT >= 34
            if (requiresOwnership && !canTransferUpdates(prompt.app)) return false
            if (option is AdoptionOption.GitHub) {
                startGitHubAdoptionTransfer(prompt.app, option.repository)
                return false
            }
            val candidate = when (option) {
                is AdoptionOption.Replace -> option.candidate
                is AdoptionOption.RuStore -> option.candidate
                else -> return false
            }
            PendingReinstallStore(getApplication()).save(PendingReinstall(
                removedPackageName = prompt.app.packageName,
                installPackageName = candidate.packageName,
                label = candidate.label,
                startedAt = System.currentTimeMillis(),
                requiresUpdateOwnership = requiresOwnership
            ))
            showNextAdoption()
            return true
        }
        when (option) {
            is AdoptionOption.RuStore -> saveAdopted(prompt.app, ManagedSource.RUSTORE, null)
            is AdoptionOption.GitHub -> saveAdopted(prompt.app, ManagedSource.GITHUB, option.repository)
            is AdoptionOption.Replace -> return false
        }
        showNextAdoption()
        return false
    }

    private fun canTransferUpdates(app: InstalledApp): Boolean {
        if (app.packageName == getApplication<Application>().packageName) return false
        val handover = dev.wystore.ui.components.ownershipHandover(getApplication(), app)
        val warning = when (handover) {
            dev.wystore.data.OwnershipHandover.UNSUPPORTED_ANDROID -> R.string.ownership_unsupported_android
            dev.wystore.data.OwnershipHandover.UNSUPPORTED_INSTALLER -> R.string.ownership_unsupported_installer
            else -> null
        }
        if (warning != null) _state.update { it.copy(message = string(warning)) }
        return warning == null
    }

    /** Resolve the exact release before removal so a lookup failure cannot leave the app deleted. */
    private fun startGitHubAdoptionTransfer(app: InstalledApp, repo: GitHubRepository) {
        val prompt = _state.value.adoption ?: return
        dev.wystore.data.ReservedGitHubRepository.error(repo)?.let { error ->
            showReservedSource(error)
            return
        }
        if (prompt.app.packageName != app.packageName || prompt.githubChecking) return
        val handover = dev.wystore.ui.components.ownershipHandover(getApplication(), app)
        if (!AdoptionPolicy.canTrackInPlace(handover) && !canTransferUpdates(app)) return
        _state.update { it.copy(adoption = prompt.copy(githubChecking = true, githubError = null)) }
        adoptionTransferJob = viewModelScope.launch {
            try {
                val pattern = GitHubCatalog.find(repo.displayName)?.assetPattern()
                val release = GitHubReleasePolicy.selectRelease(githubSource.releases(repo), pattern)
                    ?: error(string(R.string.adopt_github_no_apk))
                val asset = GitHubReleasePolicy.preferredAsset(
                    GitHubReleasePolicy.apkAssets(release, pattern), Build.SUPPORTED_ABIS.toList(), Build.VERSION.SDK_INT
                ) ?: error(string(R.string.adopt_github_no_apk))
                // No writes or uninstall can outlive the exact prompt that authorized the lookup.
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (!isCurrentAdoption(prompt)) return@launch
                repository.saveGithubRepository(repo)
                _state.update { it.copy(githubRepositories = repository.githubRepositories()) }
                if (AdoptionPolicy.canTrackInPlace(handover)) {
                    saveAdopted(app, ManagedSource.GITHUB, repo)
                    adoptionTransferJob = null
                    showNextAdoption()
                } else {
                    recordGitHubTransfer(app, repo, asset, release.id)
                    adoptionTransferJob = null
                    showNextAdoption()
                    uninstall(app.packageName)
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isCurrentAdoption(prompt)) _state.update { state -> state.copy(
                    adoption = state.adoption?.copy(githubChecking = false,
                        githubError = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.vm_github_bad_url))
                ) }
            }
        }
    }

    private fun recordGitHubTransfer(app: InstalledApp, repo: GitHubRepository, asset: GitHubAsset, releaseId: Long?) {
        PendingReinstallStore(getApplication()).save(PendingReinstall(
            removedPackageName = app.packageName, installPackageName = app.packageName,
            label = app.label, startedAt = System.currentTimeMillis(), requiresUpdateOwnership = true,
            githubRepository = repo, githubAsset = asset, githubReleaseId = releaseId
        ))
    }

    fun confirmGitHubTransfer(asset: GitHubAsset, packageName: String): Boolean {
        val app = _state.value.installed.firstOrNull { it.packageName == packageName } ?: return false
        if (!canTransferUpdates(app)) return false
        val repo = _state.value.githubActiveRepository ?: return false
        recordGitHubTransfer(app, repo, asset, _state.value.githubApp.latestRelease?.id)
        return true
    }

    /**
     * Adopts the app with updates from a repository the user typed in.
     *
     * Only a repository that has an Android release is taken: one that publishes desktop builds
     * alone would leave an app that is "managed" and can never be updated.
     */
    fun adoptFromGitHub(input: String) {
        val prompt = _state.value.adoption ?: return
        if (prompt.githubChecking) return
        val repo = try {
            githubSource.parseRepository(input)
        } catch (error: SourceFormatException) {
            if (!showReservedSource(error.error)) _state.update { it.copy(adoption = prompt.copy(githubError = SourceTextResolver.resolve(localizedAppContext(), error.error))) }
            return
        }
        startGitHubAdoptionTransfer(prompt.app, repo)
    }

    fun dismissAdoption() = showNextAdoption()

    fun dismissAllAdoptions() {
        adoptionBacklog.clear()
        showNextAdoption()
    }

    /** Accepts an installed app as it is, with updates from [repository]; from a catalogue page. */
    fun adoptFromRepository(app: InstalledApp, repository: GitHubRepository) {
        if (saveAdopted(app, ManagedSource.GITHUB, repository)) {
            _state.update { it.copy(message = string(R.string.msg_adopted, app.label)) }
        }
    }

    private fun showNextAdoption(keepMessage: Boolean = false) {
        adoptionTransferJob?.cancel()
        adoptionTransferJob = null
        adoptionRequests.invalidate()
        val next = adoptionBacklog.removeFirstOrNull()
        if (next == null) _state.update { it.copy(adoption = null) } else beginAdoption(next, keepMessage)
    }

    /**
     * Accepts several apps at once.
     *
     * Each is looked up by its package only - never searched by name, which would be one more
     * request per app for an answer that needs a person anyway. An app whose package has exactly
     * one source is accepted from it on the spot; the rest (from Google, found nowhere, found in
     * two places, RuStore not answering) are asked about afterwards, one dialog at a time.
     */
    fun adoptMany(apps: List<InstalledApp>) {
        val eligible = apps.filterNot { it.packageName == getApplication<Application>().packageName }
        if (eligible.isEmpty() || _state.value.adoptionBatch != null) return
        _state.update { it.copy(adoptionBatch = AdoptionBatch(0, eligible.size), message = null) }
        viewModelScope.launch {
            var accepted = 0
            val undecided = mutableListOf<InstalledApp>()
            eligible.forEachIndexed { index, app ->
                val handover = dev.wystore.ui.components.ownershipHandover(getApplication(), app)
                val automatic = if (!AdoptionPolicy.canTrackInPlace(handover)) null else {
                    lookUpAdoption(app, searchByName = false)
                        .takeUnless { it.failed }
                        ?.let { AdoptionPolicy.automatic(it.options, handover) }
                }
                val saved = when (automatic) {
                    is AdoptionOption.RuStore -> saveAdopted(app, ManagedSource.RUSTORE, null, refresh = false)
                    is AdoptionOption.GitHub -> saveAdopted(app, ManagedSource.GITHUB, automatic.repository, refresh = false)
                    else -> false
                }
                if (saved) accepted++ else undecided += app
                _state.update { it.copy(adoptionBatch = AdoptionBatch(index + 1, eligible.size)) }
            }
            refreshLibrary()
            if (accepted > 0) {
                UpdateScheduler.schedule(getApplication(), repository.settings())
            }
            _state.update {
                it.copy(
                    adoptionBatch = null,
                    message = if (undecided.isEmpty()) {
                        string(R.string.adopt_batch_done, accepted)
                    } else {
                        string(R.string.adopt_batch_done_ask, accepted, undecided.size)
                    }
                )
            }
            adoptionBacklog.addAll(undecided)
            if (_state.value.adoption == null) showNextAdoption(keepMessage = true)
        }
    }

    private val starterIconCategoriesLoaded = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Loads icons for an onboarding step 4 starter category, reusing [CatalogRepository] cached
     * icons and section pages (`sourceSlugs`) before falling back to per-app detail lookups.
     */
    fun loadOnboardingStarterIcons(category: dev.wystore.ui.onboarding.OnboardingStarterCategory) {
        val inlineIcons = category.apps.mapNotNull { app ->
            app.iconUrl?.takeIf { it.isNotBlank() }?.let { app.packageName to it }
        }.toMap()
        if (inlineIcons.isNotEmpty()) {
            _state.update { it.copy(onboardingStarterIcons = it.onboardingStarterIcons + inlineIcons) }
        }
        val known = _state.value.onboardingStarterIcons
        val missingInitial = category.apps.map { it.packageName }.filterNot { it in known }
        if (missingInitial.isEmpty() || !starterIconCategoriesLoaded.add(category.id)) return

        viewModelScope.launch(Dispatchers.IO) {
            val needed = missingInitial.toMutableSet()
            try {
                val cachedBatch = mutableMapOf<String, String>()
                for (pkg in needed.toList()) {
                    val cached = catalogRepository.cachedIcon(pkg)?.takeIf { it.isNotBlank() }
                    if (cached != null) {
                        cachedBatch[pkg] = cached
                        needed.remove(pkg)
                    }
                }
                if (cachedBatch.isNotEmpty()) {
                    _state.update { it.copy(onboardingStarterIcons = it.onboardingStarterIcons + cachedBatch) }
                }
                if (needed.isEmpty() || category.source != ManagedSource.RUSTORE) return@launch

                val catalogBatch = mutableMapOf<String, String>()
                for (slug in category.sourceSlugs) {
                    if (needed.isEmpty()) break
                    for (pageNumber in 1..2) {
                        if (needed.isEmpty()) break
                        val page = try {
                            catalogRepository.catalog(slug, pageNumber).value
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            null
                        } ?: continue
                        for (storeApp in page.apps) {
                            val url = storeApp.iconUrl?.takeIf { it.isNotBlank() } ?: continue
                            if (needed.remove(storeApp.packageName)) {
                                catalogBatch[storeApp.packageName] = url
                            }
                        }
                    }
                }
                if (catalogBatch.isNotEmpty()) {
                    _state.update { it.copy(onboardingStarterIcons = it.onboardingStarterIcons + catalogBatch) }
                }
                if (needed.isEmpty()) return@launch

                for (pkg in needed.toList()) {
                    val url = fetchIcon(pkg) ?: continue
                    needed.remove(pkg)
                    _state.update { it.copy(onboardingStarterIcons = it.onboardingStarterIcons + (pkg to url)) }
                }
            } finally {
                if (needed.isNotEmpty()) {
                    starterIconCategoriesLoaded.remove(category.id)
                }
            }
        }
    }

    /**
     * Queues starter apps chosen on onboarding step 4, skipping anything already installed.
     */
    fun enqueueOnboardingStarterApps(apps: List<dev.wystore.ui.onboarding.OnboardingStarterApp>) {
        val installedPackages = _state.value.installed.mapTo(mutableSetOf()) { it.packageName }
        val eligible = apps
            .filterNot { it.packageName in installedPackages }
            .distinctBy { it.packageName }
        if (eligible.isEmpty()) return

        val starterIcons = _state.value.onboardingStarterIcons
        val knownIcons = eligible.mapNotNull { app ->
            val icon = starterIcons[app.packageName] ?: app.iconUrl
            icon?.takeIf { it.isNotBlank() }?.let { app.packageName to it }
        }.toMap()
        if (knownIcons.isNotEmpty()) {
            _state.update { it.copy(packageIcons = it.packageIcons + knownIcons) }
        }

        val settings = repository.settings()
        val standardApps = eligible.filterNot { it.source == ManagedSource.WY_STORE }
        val libraryApps = eligible.filter { it.source == ManagedSource.WY_STORE }

        for (app in standardApps) {
            ManualInstallScheduler.enqueue(
                getApplication(),
                app.packageName,
                app.displayName,
                settings,
                source = app.source
            )
        }

        if (libraryApps.isEmpty()) {
            _state.update {
                it.copy(message = string(R.string.onboarding_starter_queued, standardApps.size))
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val libraryRepo = dev.wystore.data.library.LibraryRepository.getInstance(getApplication())
            var libraryQueued = 0
            var libraryError: String? = null
            val index = try {
                libraryRepo.index(forceRefresh = false).value
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                try {
                    libraryRepo.index(forceRefresh = true).requireFresh()
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    libraryError = SourceTextResolver.describe(localizedAppContext(), error)
                        ?: string(R.string.vm_open_details_failed)
                    null
                }
            }

            if (index != null) {
                val device = dev.wystore.data.library.LibraryDeviceSpec.current(getApplication())
                for (app in libraryApps) {
                    try {
                        val libApp = index.applications[app.packageName]
                            ?: throw dev.wystore.data.library.LibraryApplicationMissing(app.packageName)
                        val version = (dev.wystore.data.library.LibraryVariantPolicy.select(libApp, device)
                            as? dev.wystore.data.library.LibrarySelection.Compatible)?.version
                        if (version == null) {
                            if (libraryError == null) libraryError = string(R.string.library_incompatible)
                            continue
                        }
                        val managed = repository.managedApps().firstOrNull { it.packageName == app.packageName }
                        if (managed?.source != ManagedSource.WY_STORE) {
                            val result = dev.wystore.updates.SourceSelectionCoordinator(getApplication()).select(
                                app.packageName,
                                dev.wystore.data.AppSourceChoice.Library(app.packageName)
                            )
                            if (result !is dev.wystore.updates.SourceSwitchResult.Saved) {
                                if (libraryError == null) libraryError = string(R.string.source_switch_wait)
                                continue
                            }
                        }
                        val row = queueRepository.enqueueLibraryUpdate(
                            libApp,
                            version.variantId,
                            priority = dev.wystore.updates.QueueOrigin.IMMEDIATE_USER_PRIORITY,
                            sourceRevision = repository.sourceRevision(app.packageName),
                            manual = true
                        )
                        if (row != null) {
                            dev.wystore.background.TransferDispatcher.dispatch(getApplication(), row.id, label = row.label)
                            libraryQueued++
                        }
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        if (libraryError == null) {
                            libraryError = SourceTextResolver.describe(localizedAppContext(), error)
                                ?: string(R.string.vm_open_details_failed)
                        }
                    }
                }
            }

            val totalQueued = standardApps.size + libraryQueued
            val message = when {
                totalQueued > 0 && libraryError == null ->
                    string(R.string.onboarding_starter_queued, totalQueued)
                totalQueued > 0 ->
                    "${string(R.string.onboarding_starter_queued, totalQueued)} · $libraryError"
                else -> libraryError
            }
            if (message != null) {
                _state.update { it.copy(message = message) }
            }
        }
    }

    /**
     * Adopts apps selected during onboarding directly in place without uninstalling and without
     * opening [AdoptionDialog]. Self, RuStore itself, and Google Play apps are never adopted here.
     */
    fun adoptOnboardingInPlace(apps: List<InstalledApp>) {
        val selfPackage = getApplication<Application>().packageName
        val rustorePkg = dev.wystore.ui.onboarding.OnboardingPolicy.RUSTORE_PACKAGE
        val eligible = apps
            .filterNot {
                it.packageName == selfPackage ||
                    it.packageName == rustorePkg ||
                    it.source == InstallSource.GOOGLE_PLAY
            }
            .distinctBy { it.packageName }
        if (eligible.isEmpty()) return

        val currentState = _state.value
        val settings = repository.settings()
        val savedUserRepos = repository.githubRepositories().toMutableSet()
        val githubEntries = if (settings.githubEnabled) {
            GitHubCatalog.entries(savedUserRepos.toList())
        } else {
            emptyList()
        }
        val libraryPackages = if (settings.libraryEnabled) {
            currentState.libraryCards.mapTo(mutableSetOf()) { it.packageName }
        } else {
            emptySet()
        }
        val fdroidPackages = if (settings.fdroidEnabled) {
            currentState.fdroidKnownPackages
        } else {
            emptySet()
        }

        var accepted = 0
        var savedAnyGithubRepo = false
        for (app in eligible) {
            val saved = when {
                app.installerPackageName == rustorePkg -> {
                    saveAdopted(app, ManagedSource.RUSTORE, null, refresh = false)
                }
                else -> {
                    val githubRepo = githubEntries
                        .firstOrNull { it.matchesPackage(app.packageName) }
                        ?.repository
                    when {
                        githubRepo != null -> {
                            val allowed = dev.wystore.data.ReservedGitHubRepository.error(githubRepo) == null
                            if (allowed && savedUserRepos.add(githubRepo)) {
                                repository.saveGithubRepository(githubRepo)
                                savedAnyGithubRepo = true
                            }
                            saveAdopted(app, ManagedSource.GITHUB, githubRepo, refresh = false)
                        }
                        app.packageName in libraryPackages -> {
                            saveAdopted(app, ManagedSource.WY_STORE, null, refresh = false)
                        }
                        app.packageName in fdroidPackages -> {
                            saveAdopted(app, ManagedSource.FDROID, null, refresh = false)
                        }
                        else -> {
                            saveAdopted(app, ManagedSource.RUSTORE, null, refresh = false)
                        }
                    }
                }
            }
            if (saved) accepted++
        }

        if (savedAnyGithubRepo) {
            _state.update { it.copy(githubRepositories = repository.githubRepositories()) }
        }
        refreshLibrary()
        if (accepted > 0) {
            UpdateScheduler.schedule(getApplication(), repository.settings())
            _state.update { it.copy(message = string(R.string.adopt_batch_done, accepted)) }
        }
    }

    /** Records [app] as managed from [source]; false when its signature could not be read. */
    private fun saveAdopted(
        app: InstalledApp,
        source: ManagedSource,
        githubRepository: GitHubRepository?,
        refresh: Boolean = true
    ): Boolean {
        if (app.packageName == getApplication<Application>().packageName) return false
        githubRepository?.let { repo ->
            dev.wystore.data.ReservedGitHubRepository.error(repo)?.let { error ->
                showReservedSource(error)
                return false
            }
        }
        if (app.signingDigests.isEmpty()) {
            _state.update { it.copy(message = string(R.string.vm_signature_read_failed)) }
            return false
        }
        repository.saveManaged(
            ManagedApp(
                app.packageName,
                app.label,
                app.signingDigests,
                autoUpdate = true,
                source = source,
                githubRepository = githubRepository
            )
        )
        if (refresh) {
            refreshLibrary()
            UpdateScheduler.schedule(getApplication(), repository.settings())
        }
        return true
    }

    /**
     * Records a handover that has to go through a removal: the app on screen is uninstalled and
     * the catalogue's copy of the same package takes its place.
     *
     * The same store the Google handover writes to, for the same reason - the caller then opens
     * Android's uninstall dialog, and the intent to install has to outlive the trip through it.
     * The caller opens that dialog; this only writes the note, so a cancelled removal installs
     * nothing.
     */
    fun confirmReplaceInstall(packageName: String, label: String): Boolean {
        val app = _state.value.installed.firstOrNull { it.packageName == packageName } ?: return false
        if (!canTransferUpdates(app)) return false
        PendingReinstallStore(getApplication()).save(
            PendingReinstall(
                removedPackageName = packageName,
                installPackageName = packageName,
                label = label,
                startedAt = System.currentTimeMillis(),
                requiresUpdateOwnership = true
            )
        )
        return true
    }

    /**
     * Records a handover that starts from a stopped queue row, so the same source is used again
     * once the app has been removed. The caller opens Android's uninstall dialog.
     */
    fun confirmReplaceFromQueue(item: InstallQueueItem, onPrepared: (Boolean) -> Unit) {
        if (item.source == ManagedSource.WY_STORE) {
            beginLibraryQueueReplacement(item)
            onPrepared(false)
            return
        }
        if (queueReplacementJob?.isActive == true) {
            onPrepared(false)
            return
        }
        queueReplacementJob = viewModelScope.launch {
            val prepared = try {
                withContext(Dispatchers.IO) {
                    val row = queueRepository.getEntityById(item.id)
                        ?: throw dev.wystore.data.TransferFailure(false,
                            dev.wystore.updates.model.QueueErrorCode.SOURCE_CHANGED)
                    val current = row.toSnapshot()
                    if (row.packageName != item.packageName || row.versionName != item.versionName ||
                        current.githubRepository != item.githubRepository ||
                        current.state.toInstallQueueStatus() != item.status || item.status.isInFlight
                    ) throw dev.wystore.data.TransferFailure(false,
                        dev.wystore.updates.model.QueueErrorCode.SOURCE_CHANGED)
                    val choices = dev.wystore.updates.GitHubAssetChoice(getApplication())
                    dev.wystore.updates.QueueReplacementPreparation.prepare(
                        expectedRow = row,
                        loadRow = { queueRepository.getEntityById(item.id) },
                        chosenId = { choices.chosen(item.id) },
                        exactSelection = { choices.exact(item.id) },
                        releases = { githubSource.releases(requireNotNull(current.githubRepository)) },
                        persistExact = { choices.rememberExact(item.id, it) },
                        savePending = {
                            PendingReinstallStore(getApplication()).save(PendingReinstall(
                                removedPackageName = row.packageName,
                                installPackageName = row.packageName,
                                label = row.label.ifBlank { row.packageName },
                                startedAt = System.currentTimeMillis(),
                                queueId = row.id,
                                requiresUpdateOwnership = Build.VERSION.SDK_INT >= 34
                            ))
                        }
                    )
                    true
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                val failure = dev.wystore.data.classifyThrowable(error)
                _state.update { it.copy(message = string(dev.wystore.updates.QueueErrorStrings.stringRes(failure.code))) }
                false
            }
            onPrepared(prepared)
        }
    }

    fun beginLibraryQueueReplacement(item: InstallQueueItem) {
        require(item.source == ManagedSource.WY_STORE)
        requestSourceReplacement(dev.wystore.data.AppSourceChoice.Library(item.packageName), item.label)
    }

    fun updateManaged(app: ManagedApp) {
        repository.saveManaged(app)
        refreshLibrary()
    }

    /**
     * "Check" pressed on one app's row.
     *
     * An app with auto-update off used to be refused outright here, which read as the button being
     * broken: the switch is about what happens unasked, and this is someone asking. The check runs,
     * and whatever it finds is offered to be downloaded and installed by hand - it is still never
     * fetched on its own.
     */
    fun checkManagedApp(app: ManagedApp) {
        if (hasActiveUpdateCheck()) {
            _state.update { it.copy(message = string(R.string.vm_check_already_running)) }
            return
        }
        checkForUpdates(app.packageName)
    }

    /**
     * Opens the page of an app from a list row: its catalogue page, or its repository's page.
     *
     * A GitHub app used to set the repository the GitHub tab lists without going there, so on the
     * phone a tap on such a row did nothing visible; queue and download cards opened nothing at
     * all. See [AppPages].
     */
    fun openAppPage(packageName: String, label: String = "", githubRepository: GitHubRepository? = null) {
        val managed = _state.value.managed.firstOrNull { it.packageName == packageName }
        val activeSource = pageSource(packageName)
        val cachedIcon = _state.value.packageIcons[packageName]
        val hintLabel = label.takeIf { it.isNotBlank() } ?: managed?.label
        if (githubRepository == null && (activeSource == ManagedSource.WY_STORE || activeSource == ManagedSource.FDROID)) {
            openDetailsFromSource(packageName, activeSource, hintLabel, cachedIcon)
            return
        }
        when (val page = AppPages.resolve(packageName, label, githubRepository, managed, _state.value.githubRepositories)) {
            is AppPage.Store -> openDetailsFromSource(
                packageName = page.packageName,
                preferred = managed?.source ?: ManagedSource.RUSTORE,
                label = hintLabel,
                iconUrl = cachedIcon
            )
            is AppPage.GitHub -> openGitHubApp(page.entry)
        }
    }

    private fun pageSource(packageName: String): ManagedSource? = queueRows.firstOrNull {
        it.packageName == packageName && it.state !in setOf(QueueState.INSTALLED, QueueState.CANCELED, QueueState.SKIPPED)
    }?.source ?: _state.value.managed.firstOrNull { it.packageName == packageName }?.source

    /**
     * Shows the source's notes for the version it offers, without leaving the list.
     *
     * RuStore's come from the app page the catalogue already caches for the session; a GitHub
     * app's from the release that is downloaded, or else the one an update would install.
     */
    fun showWhatsNew(packageName: String, label: String = "", githubRepository: GitHubRepository? = null) {
        val managed = _state.value.managed.firstOrNull { it.packageName == packageName }
        val page = AppPages.resolve(packageName, label, githubRepository, managed, _state.value.githubRepositories)
        val repository = (page as? AppPage.GitHub)?.entry?.repository
        val prompt = WhatsNewPrompt(
            packageName = packageName,
            label = label.ifBlank { managed?.label.orEmpty() }.ifBlank { packageName },
            githubRepository = repository
        )
        _state.update { it.copy(whatsNew = prompt) }
        viewModelScope.launch {
            val loaded = runCatching {
                when (page) {
                    is AppPage.Store -> (when (pageSource(page.packageName)) {
                        ManagedSource.WY_STORE ->
                            dev.wystore.data.library.WyStoreLibrarySource(getApplication()).details(page.packageName).requireFresh().changelog
                        ManagedSource.FDROID -> {
                            val repos = this@StoreViewModel.repository.activeFDroidRepositories()
                            val locale = currentLocaleTag()
                            val pkg = fdroidSource.details(page.packageName, repos)
                            val best = pkg?.let {
                                dev.wystore.data.fdroid.FDroidVersionPolicy.selectBestVersion(
                                    it.versions,
                                    dev.wystore.data.fdroid.FDroidDeviceProfile.current()
                                )
                            }
                            pkg?.toStoreApp(ManagedSource.FDROID, locale, best)?.changelog
                        }
                        else -> catalogRepository.details(page.packageName).changelog
                    }).let { changelog ->
                        prompt.copy(
                            loading = false,
                            versionName = changelog?.versionName,
                            publishedAt = changelog?.publishedAt,
                            notes = changelog?.notes?.takeIf { it.isNotBlank() }
                        )
                    }
                    is AppPage.GitHub -> {
                        val downloaded = _state.value.pendingUpdates.firstOrNull {
                            it.githubRepository == page.entry.repository || it.packageName == packageName
                        }?.githubReleaseId
                        val release = AppPages.releaseForNotes(
                            githubSource.releases(page.entry.repository),
                            downloadedReleaseId = downloaded,
                            assetPattern = page.entry.assetPattern()
                        )
                        prompt.copy(
                            loading = false,
                            versionName = release?.tagName?.let(AppPages::versionOfTag),
                            publishedAt = release?.publishedAt?.substringBefore("T"),
                            notes = release?.description?.takeIf { it.isNotBlank() },
                            markdown = true
                        )
                    }
                }
            }.getOrElse { error ->
                prompt.copy(
                    loading = false,
                    error = SourceTextResolver.describe(localizedAppContext(), error) ?: string(R.string.whats_new_failed)
                )
            }
            // Only into the window it was asked for: closed, or opened for another app meanwhile,
            // it is not this one any more.
            _state.update { state ->
                if (state.whatsNew?.packageName == packageName && state.whatsNew.loading) state.copy(whatsNew = loaded)
                else state
            }
        }
    }

    fun dismissWhatsNew() {
        _state.update { it.copy(whatsNew = null) }
    }

    /** From the "what's new" window to the app's whole page. */
    fun openWhatsNewPage() {
        val prompt = _state.value.whatsNew ?: return
        dismissWhatsNew()
        openAppPage(prompt.packageName, prompt.label, prompt.githubRepository)
    }

    fun installSelected() {
        _state.value.selected?.takeIf { it.installationAvailable }?.let {
            quickInstallFromSource(it.packageName, it.source, preferredLabel = it.name)
        }
    }

    /**
     * Takes the transfer slot for an app that is waiting in the queue.
     *
     * Addressed by package because that is all a catalogue row knows; the row it belongs to is
     * looked up here. Nothing happens for an app that is not queued - "download now" is an answer
     * to being in a queue, and [quickInstall] is what puts it there.
     */
    fun downloadNow(packageName: String) = withQueueRow(packageName) { id ->
        queueCoordinator.downloadNow(id)
    }

    /** Stops the transfer for this app and keeps the bytes it already has. */
    fun pauseDownload(packageName: String) = withQueueRow(packageName) { id ->
        queueCoordinator.pause(id)
    }

    /** Carries a paused transfer on from the bytes on disk. */
    fun resumeDownload(packageName: String) = withQueueRow(packageName) { id ->
        queueCoordinator.resume(id)
    }

    /**
     * Raises the question about a file the source would not vouch for.
     *
     * Addressed by package, like every other row action: whichever screen the tap came from, the
     * row is found here and the question is answered in one place.
     */
    fun askAboutUnverifiedSource(packageName: String) {
        val row = _state.value.installQueue.rowFor(packageName) ?: return
        if (!UnverifiedSourceConsent.isAnswerable(row.errorCode, row.detail)) return
        _state.update {
            it.copy(
                unverifiedSource = UnverifiedSourcePrompt(
                    packageName = row.packageName,
                    label = row.label.ifBlank { row.packageName },
                    queueId = row.id
                )
            )
        }
    }

    /**
     * The same question, asked about an app that is already installed.
     *
     * Nothing has to be fetched to see this one: the source states the fingerprint in its catalogue
     * and the phone knows the signature it installed under. The answer is what lets the app be
     * fetched at all - without it the check skips this app for good, because an update that cannot
     * install is not worth two hundred megabytes.
     */
    fun askAboutUnverifiedInstalled(packageName: String) {
        val app = _state.value.selected?.takeIf { it.packageName == packageName } ?: return
        val installed = _state.value.installed.firstOrNull { it.packageName == packageName } ?: return
        _state.update {
            it.copy(
                unverifiedSource = UnverifiedSourcePrompt(
                    packageName = packageName,
                    label = app.name.ifBlank { packageName },
                    advertisedDigest = app.signatureHint,
                    installedDigest = installed.signingDigests.firstOrNull()
                )
            )
        }
    }

    fun dismissUnverifiedSource() {
        _state.update { it.copy(unverifiedSource = null) }
    }

    /**
     * Records the answer and fetches the file again without that one check.
     *
     * The answer is written against the two fingerprints the refusal was about, not against the
     * app's version, so it covers the file it was given for and nothing else - see
     * [UnverifiedSourceStore].
     */
    fun confirmUnverifiedSource() {
        val prompt = _state.value.unverifiedSource ?: return
        _state.update { it.copy(unverifiedSource = null) }
        val store = UnverifiedSourceStore(getApplication())
        val queueId = prompt.queueId
        if (queueId == null) {
            // Answered from the app's page, before anything was fetched: what is accepted is the
            // signature the phone already carries, and the download is what the button promises.
            store.accept(prompt.packageName, prompt.advertisedDigest, prompt.installedDigest)
            quickInstall(prompt.packageName)
            return
        }
        viewModelScope.launch {
            runCatching {
                // The refusal is written down where the file is refused, so a row that failed under
                // a build that did not do that has nothing to accept yet. The download starts
                // either way rather than leaving a button that does nothing: it is refused again,
                // this time with both fingerprints recorded, and the question comes back answerable.
                store.accept(prompt.packageName)
                queueCoordinator.retry(queueId)
            }
        }
    }

    private fun withQueueRow(packageName: String, block: suspend (String) -> Unit) {
        // The row the card shows, not the first row for the package: an earlier, finished row
        // sorted ahead of the waiting one and took the tap, so the button did nothing.
        val id = _state.value.installQueue.rowFor(packageName)?.id
            ?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch { runCatching { block(id) } }
    }

    fun quickInstall(app: StoreApp) {
        val state = _state.value
        val preferred = dev.wystore.data.QuickInstallSourcePolicy.resolveInitialSource(
            packageName = app.packageName,
            explicitSource = app.source,
            selectedSource = state.selected?.takeIf { it.packageName == app.packageName }?.source,
            managedSource = state.managed.firstOrNull { it.packageName == app.packageName }?.source,
            searchSources = state.settings.searchSources,
            inRuStoreSearch = state.search?.apps?.any { it.packageName == app.packageName } == true,
            libraryEnabled = state.settings.libraryEnabled,
            inLibrary = state.libraryCards.any { it.packageName == app.packageName },
            fdroidEnabled = state.settings.fdroidEnabled,
            inFDroid = isPackageInFDroid(state, app.packageName),
            ruStoreUnavailable = app.packageName in state.ruStoreNotFoundPackages ||
                (app.source == ManagedSource.RUSTORE && !app.installationAvailable)
        )
        quickInstallFromSource(app.packageName, preferred, preferredLabel = app.name)
    }

    fun quickInstall(packageName: String) {
        val state = _state.value
        val preferred = dev.wystore.data.QuickInstallSourcePolicy.resolveInitialSource(
            packageName = packageName,
            explicitSource = null,
            selectedSource = state.selected?.takeIf { it.packageName == packageName }?.source,
            managedSource = state.managed.firstOrNull { it.packageName == packageName }?.source,
            searchSources = state.settings.searchSources,
            inRuStoreSearch = state.search?.apps?.any { it.packageName == packageName } == true,
            libraryEnabled = state.settings.libraryEnabled,
            inLibrary = state.libraryCards.any { it.packageName == packageName },
            fdroidEnabled = state.settings.fdroidEnabled,
            inFDroid = isPackageInFDroid(state, packageName),
            ruStoreUnavailable = packageName in state.ruStoreNotFoundPackages
        )
        when (preferred) {
            ManagedSource.WY_STORE, ManagedSource.FDROID, ManagedSource.RUSTORE ->
                quickInstallFromSource(packageName, preferred)
            ManagedSource.GITHUB -> openDetailsFromSource(packageName, preferred)
        }
    }

    private fun isPackageInFDroid(state: StoreUiState, packageName: String): Boolean =
        packageName in state.fdroidKnownPackages ||
            state.fdroidResults.any { it.packageName == packageName } ||
            state.fdroidPicks.any { it.packageName == packageName }

    private fun fallbackSourceFor(packageName: String, state: StoreUiState): ManagedSource? =
        dev.wystore.data.QuickInstallSourcePolicy.fallbackSource(
            libraryEnabled = state.settings.libraryEnabled,
            inLibrary = state.libraryCards.any { it.packageName == packageName },
            fdroidEnabled = state.settings.fdroidEnabled,
            inFDroid = isPackageInFDroid(state, packageName)
        )

    private suspend fun recordRuStoreNotFound(packageName: String) {
        withContext(Dispatchers.IO) {
            runCatching { notFoundCache.markNotFound(packageName) }
        }
        _state.update { state ->
            state.copy(
                ruStoreNotFoundPackages = state.ruStoreNotFoundPackages + packageName,
                knownRuStorePackages = state.knownRuStorePackages - packageName
            )
        }
    }

    private suspend fun clearRuStoreNotFound(packageName: String) {
        withContext(Dispatchers.IO) {
            runCatching { notFoundCache.clear(packageName) }
        }
        _state.update { state ->
            state.copy(
                ruStoreNotFoundPackages = state.ruStoreNotFoundPackages - packageName,
                knownRuStorePackages = state.knownRuStorePackages + packageName
            )
        }
    }

    private fun quickInstallRuStore(packageName: String, preferredLabel: String? = null) {
        if (resumeOrStartExistingQueueItem(packageName)) return
        viewModelScope.launch {
            val cachedNotFound = withContext(Dispatchers.IO) {
                runCatching { notFoundCache.isCachedNotFound(packageName) }.getOrDefault(false)
            }
            if (cachedNotFound || packageName in _state.value.ruStoreNotFoundPackages) {
                val fallback = fallbackSourceFor(packageName, _state.value)
                if (fallback != null) {
                    quickInstallFromSource(packageName, fallback, preferredLabel = preferredLabel)
                    return@launch
                }
            }

            // A search result or a catalogue row does not say which Android the app needs, and
            // RuStore search can also return dead/404 entries whose android_app_ver is missing.
            // Check details first so a 404/unavailable package falls back cleanly to Wy Store Library
            // or F-Droid instead of enqueueing a doomed RuStore download.
            val detailsResult = runCatching { catalogRepository.details(packageName) }
            val detailsError = detailsResult.exceptionOrNull()
            if (detailsError is kotlinx.coroutines.CancellationException) throw detailsError

            if (detailsError != null) {
                if (dev.wystore.data.QuickInstallSourcePolicy.isRuStoreNotFound(detailsError)) {
                    recordRuStoreNotFound(packageName)
                }
                val current = _state.value
                val fallback = dev.wystore.data.QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                    error = detailsError,
                    libraryEnabled = current.settings.libraryEnabled,
                    inLibrary = current.libraryCards.any { it.packageName == packageName },
                    fdroidEnabled = current.settings.fdroidEnabled,
                    inFDroid = isPackageInFDroid(current, packageName)
                )
                if (fallback != null) {
                    quickInstallFromSource(packageName, fallback, preferredLabel = preferredLabel)
                    return@launch
                }
                if (dev.wystore.data.QuickInstallSourcePolicy.isRuStoreNotFound(detailsError)) {
                    _state.update {
                        it.copy(
                            message = SourceTextResolver.describe(localizedAppContext(), detailsError)
                                ?: string(R.string.vm_open_details_failed)
                        )
                    }
                    return@launch
                }
            }

            val details = detailsResult.getOrNull()
            if (details != null) {
                clearRuStoreNotFound(packageName)
                if (!details.installationAvailable) {
                    val fallback = fallbackSourceFor(packageName, _state.value)
                    if (fallback != null) {
                        quickInstallFromSource(packageName, fallback, preferredLabel = preferredLabel)
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            message = details.installationUnavailableReason?.takeIf { reason -> reason.isNotBlank() }
                                ?: string(R.string.library_install_unavailable)
                        )
                    }
                    return@launch
                }
                val required = AndroidSdkCompatibility.requiredSdk(details)
                if (AndroidSdkCompatibility.tooOld(required, Build.VERSION.SDK_INT)) {
                    _state.update {
                        it.copy(
                            message = string(
                                R.string.details_incompatible,
                                AndroidSdkCompatibility.label(required!!),
                                AndroidSdkCompatibility.label(Build.VERSION.SDK_INT)
                            )
                        )
                    }
                    return@launch
                }
            }

            askOnMeteredNetwork {
                clearTransientFailure(packageName)
                val label = labelFor(packageName, preferredLabel ?: details?.name)
                ManualInstallScheduler.enqueue(getApplication(), packageName, label, repository.settings())
                _state.value = _state.value.copy(
                    message = if (label == packageName) string(R.string.vm_queued_generic)
                    else string(R.string.vm_queued_app, label)
                )
            }
        }
    }

    /**
     * The best name the app already knows for a package.
     *
     * Cards call in with a [StoreApp] or a package name, and that name is what ends up on the
     * queue row and on every "ready to install" card. Checks the clicked card hint, open details,
     * search results, localized Wy Store Library cards, F-Droid lists, installed/managed apps, and
     * pending updates so queue rows never fall back to raw package names when a real title exists.
     */
    private fun labelFor(packageName: String, preferredLabel: String? = null): String {
        val state = _state.value
        val libraryLocale = if (currentLocaleTag().startsWith("ru", ignoreCase = true)) "ru_RU" else "en_US"
        return dev.wystore.data.QuickInstallSourcePolicy.resolveLabel(
            packageName = packageName,
            locale = libraryLocale,
            preferredLabel = preferredLabel,
            selected = state.selected,
            searchApps = state.search?.apps.orEmpty(),
            libraryCards = state.libraryCards,
            fdroidResults = state.fdroidResults,
            fdroidPicks = state.fdroidPicks,
            installed = state.installed,
            managed = state.managed,
            pendingUpdates = state.pendingUpdates,
            queueLabel = state.installQueue.rowFor(packageName)?.label
        )
    }

    fun launchInstalledApp(packageName: String) {
        val app = getApplication<Application>()
        val packageManager = app.packageManager
        // A TV app often has only a leanback entry point, and a phone app only a regular one. Each
        // device asks for its own kind first and takes the other one only when there is nothing
        // else, so a phone opens exactly what it opened before.
        val onTv = dev.wystore.device.DeviceProfilePolicy.resolve(
            _state.value.settings.deviceType,
            dev.wystore.device.DeviceTraits.read(app)
        ) == dev.wystore.device.DeviceProfile.TV
        val regular = { packageManager.getLaunchIntentForPackage(packageName) }
        val leanback = { packageManager.getLeanbackLaunchIntentForPackage(packageName) }
        val intent = if (onTv) leanback() ?: regular() else regular() ?: leanback()
        if (intent == null) {
            // A frozen app has no entry point until it is unfrozen; saying it has none at all sent
            // people looking for a fault.
            val frozen = _state.value.installed.firstOrNull { it.packageName == packageName }?.frozen == true
            _state.update {
                it.copy(message = string(if (frozen) R.string.vm_app_frozen else R.string.vm_no_launch_activity))
            }
            return
        }
        runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            _state.update { state -> state.copy(message = string(R.string.vm_open_app_failed)) }
        }
    }

    private fun hasActiveUpdateCheck(): Boolean = _state.value.updateCheckTask?.active == true

    private fun clearTransientFailure(packageName: String) {
        queueRows = queueRows.filterNot {
            it.packageName == packageName &&
                dev.wystore.updates.ManualEnqueuePolicy.isTransientFailure(it.state)
        }
        _state.update { state ->
            state.copy(
                installQueue = state.installQueue.filterNot {
                    it.packageName == packageName &&
                        (it.status == InstallQueueStatus.FAILED || it.status == InstallQueueStatus.CANCELED)
                }
            )
        }
    }

    private fun hasActiveQueueItem(packageName: String): Boolean = _state.value.installQueue.any {
        it.packageName == packageName && it.status.occupiesQueue
    }

    /**
     * When [packageName] already has a QUEUED or PAUSED row, act on it immediately (promote / resume)
     * instead of silently ignoring the tap. Returns true when an active/paused/ready row handled the tap.
     */
    private fun resumeOrStartExistingQueueItem(packageName: String): Boolean {
        val existing = _state.value.installQueue.rowFor(packageName) ?: return false
        return when (existing.status) {
            InstallQueueStatus.QUEUED -> {
                if (existing.id.isNotBlank()) {
                    askOnMeteredNetwork {
                        viewModelScope.launch {
                            runCatching { queueRepository.markImmediateUserRequested(existing.id) }
                            queueCoordinator.downloadNow(existing.id)
                        }
                    }
                }
                true
            }
            InstallQueueStatus.PAUSED -> {
                if (existing.id.isNotBlank()) {
                    askOnMeteredNetwork {
                        viewModelScope.launch {
                            runCatching { queueRepository.markImmediateUserRequested(existing.id) }
                            runCatching { queueCoordinator.resume(existing.id) }
                        }
                    }
                }
                true
            }
            else -> existing.status.occupiesQueue
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    // Main.immediate collectors can emit during construction, so every backing field must
    // be initialized before subscriptions or notification-triggered startup begin.
    init {
        viewModelScope.launch {
            val pending = withContext(Dispatchers.IO) { PendingReinstallStore(application).readAll().firstOrNull {
                it.sourceRevision != null && repository.installedAppFresh(it.removedPackageName) != null
            } }
            pending?.let(::restoreSourceRecovery)
        }
        viewModelScope.launch {
            dev.wystore.updates.InstallCancellationEvents.cancelledPackages.collect { cancelledPackage ->
                val toClear = buildSet {
                    add(cancelledPackage)
                    addAll(automaticInstallPackages)
                    addAll(_state.value.installAllRemaining)
                    installAllCurrent?.let(::add)
                }
                cancelInstallAll()
                withContext(Dispatchers.IO) {
                    for (pkg in toClear) {
                        runCatching { autoInstallStore.clear(pkg) }
                    }
                }
            }
        }
        viewModelScope.launch {
            autoInstallStore.observeRequests().collect {
                requestAutoInstalls(_state.value.pendingUpdates)
            }
        }
        viewModelScope.launch {
            queueRepository.observePendingUpdates().collect { pending ->
                _state.update { it.copy(pendingUpdates = pending) }
                resolvePendingIcons(pending)
                requestAutoInstalls(pending)
            }
        }
        viewModelScope.launch {
            queueRepository.observeAll().collect { items ->
                val installedNow = items.any { item -> item.state == QueueState.INSTALLED &&
                    queueRows.none { previous -> previous.id == item.id && previous.state == QueueState.INSTALLED } }
                queueRows = items
                if (installedNow) refreshLibrary()
                updateTransferRates(items)
                // The batch reads the queue's own statuses; see toDisplayedStatus.
                val uiQueue = queueItems(items) { it.state.toInstallQueueStatus() }
                resolveIcons(uiQueue.map { row -> row.packageName })
                advanceBatchIfSettled(uiQueue)
                publishQueue()
                // A batch that stood down because the install slot was busy picks up again once it
                // frees. Only an install holds it: downloads have their own (see QueueSlots), and
                // counting them made every install wait for the last download of the round.
                // Waiting rows were counted once too, and with auto-download off a check leaves
                // those waiting for good, so every later Install tap was swallowed by requestInstall.
                if (installAllCurrent == null &&
                    _state.value.installAllRemaining.isNotEmpty() &&
                    uiQueue.none { row -> row.status == InstallQueueStatus.INSTALLING }
                ) {
                    startNextBatchInstall()
                }
            }
        }
        viewModelScope.launch {
            dev.wystore.updates.ConfirmationDialogs.waiting.collect { dialogs ->
                confirmationDialogs = dialogs
                publishQueue()
            }
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    settingsRepository.ensureOnboardingInitialized(
                        hasExistingUserHistory = repository.hasExistingUserHistory(),
                        isAppUpgrade = repository.isAppUpgrade()
                    )
                }
            }
            settingsRepository.settings.collect { appSettings ->
                _state.update {
                    it.copy(
                        settings = appSettings.toStoreSettings(),
                        fdroidCustomRepos = appSettings.fdroidRepositories,
                        onboardingInitialized = true
                    )
                }
                if (appSettings.libraryEnabled) loadLibraryCatalog() else libraryCatalogLoaded = false
                if (appSettings.fdroidEnabled) loadFDroidCategories() else fdroidCategoriesLoaded = false
            }
        }
        refreshShizukuStatus()
        shizukuListenerHandle = shizukuInstaller.registerListeners(
            onStatusChanged = { snapshot -> _state.update { it.copy(shizukuStatus = snapshot) } }
        )
                // The smart prompt is derived from durable queue states, so it survives process death.
        viewModelScope.launch { runCatching { queueCoordinator.restoreOfferedNext() } }
        // Installs the user declined are still downloaded and verified; they belong in the ready
        // list, not behind an error that offers to fetch them all over again.
        viewModelScope.launch { runCatching { queueRepository.restoreDeclinedInstalls() } }
        refreshLibrary()
        _state.update { it.copy(githubRepositories = repository.githubRepositories()) }
        UpdateScheduler.schedule(application, repository.settings())
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { UpdateScheduler.scheduleCatchUpIfOverdue(application, repository.settings()) }
        }
        manualCheckWorkInfos.observeForever(updateCheckObserver)
        // Root switches read as unavailable until su has answered, so it is asked only when one
        // of them is on; a root manager answers every probe with a prompt.
        repository.settings().let {
            if (it.backgroundRootUpdates || it.rootSilentUninstallEnabled ||
                it.preferredInstallMethod == dev.wystore.updates.PreferredInstallMethod.ROOT
            ) checkRoot()
        }
    }

    private companion object {

        /** Long enough for the queue to be read from disk after a cold start, short enough to fail. */
        const val NOTIFICATION_INSTALL_WAIT_MILLIS = 5_000L
        const val FDROID_HOME_PICKS_LIMIT = 12
    }
}
