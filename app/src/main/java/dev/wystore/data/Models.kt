package dev.wystore.data

import com.google.gson.annotations.SerializedName

enum class InstallSource {
    GOOGLE_PLAY,
    WY_STORE,
    OTHER
}

enum class ManagedSource {
    RUSTORE,
    GITHUB,
    WY_STORE,
    FDROID
}

data class StoreApp(
    val appId: Long?,
    val packageName: String,
    val name: String,
    val publisher: String,
    val categories: List<String>,
    val shortDescription: String,
    val fullDescription: String,
    val iconUrl: String?,
    val screenshots: List<String>,
    val rating: Double?,
    val ratingCount: Int?,
    val downloadsText: String?,
    val versionName: String,
    val versionCode: Long,
    val updatedAt: String?,
    val sizeBytes: Long,
    val minAndroidVersion: String?,
    val minSdkVersion: Int? = null,
    val signatureHint: String?,
    val sourceVersionId: Long?,
    val reviews: List<StoreReview> = emptyList(),
    val changelog: AppChangelog? = null,
    val source: ManagedSource = ManagedSource.RUSTORE,
    val availableSources: Set<ManagedSource> = setOf(source),
    val installationAvailable: Boolean = true,
    val installationUnavailableReason: String? = null,
    val upstreamUrl: String? = null,
    val sourcePageUrl: String? = null
)

/**
 * The "what's new" block from the source's app page: the notes for the version being offered.
 * Parsed from the same HTML already fetched for reviews, so it costs no extra request.
 */
data class AppChangelog(
    val versionName: String?,
    val publishedAt: String?,
    val notes: String
)

data class StoreReview(
    val author: String,
    val publishedAt: String?,
    val rating: Int?,
    val text: String,
    val likes: Int = 0,
    val dislikes: Int = 0,
    /** What the developer wrote back, which is often the answer to the complaint above it. */
    val developerResponse: String? = null,
    val developerRespondedAt: String? = null,
    val edited: Boolean = false
)

data class SearchPage(
    val apps: List<StoreApp>,
    val page: Int,
    val total: Int?
)

/** A RuStore catalog section, addressed by the slug in its `/catalog/<slug>` URL. */
data class StoreCategory(
    val slug: String,
    val title: String,
    val iconUrl: String? = null,
    /**
     * The section's name in the interface language, when the app has one for it.
     *
     * Wy Store's own sections had their names written into the code in Russian, so an English
     * interface showed a rail of Russian tiles. The source's sections arrive in Russian for the same
     * reason, and CategoryLabels names the ones the catalogue is known to publish; a section it
     * does not know keeps [title], which is whatever the catalogue published.
     */
    val titleRes: Int? = null
)

/**
 * One page of a catalog section. [hasMore] comes from the pager the source renders, so the UI can
 * tell "this section ends here" apart from "the next page has not been fetched yet".
 */
data class CatalogPage(
    val apps: List<StoreApp>,
    val page: Int,
    val lastPage: Int?
) {
    val hasMore: Boolean get() = lastPage != null && page < lastPage
}

data class DownloadArtifact(
    val url: String,
    val sizeBytes: Long,
    val sourceHash: String?
)

data class GitHubRepository(
    val owner: String,
    val name: String
) {
    val displayName: String get() = "$owner/$name"
    val url: String get() = "https://github.com/$owner/$name"
}

data class GitHubAsset(
    val id: Long,
    val name: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val digest: String?
)

data class GitHubRelease(
    val id: Long,
    val tagName: String,
    val title: String,
    val description: String,
    val publishedAt: String?,
    val prerelease: Boolean,
    val assets: List<GitHubAsset>,
    val supplementaryAssets: List<GitHubAsset> = emptyList()
)

data class InstalledApp(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val lastUpdateTime: Long,
    val source: InstallSource,
    val signingDigests: Set<String>,
    /**
     * The recorded installer, retained even when Android assigns updates to another package.
     */
    val installerPackageName: String? = null,
    /**
     * It came with the phone: its APK lives on a read-only partition, or Android itself is named as
     * the installer. Such apps have no installer, or "android", and read as installed by hand.
     */
    val preinstalled: Boolean = false,
    /**
     * Frozen by a profile manager such as Shelter: installed, but hidden until unfrozen, so it
     * cannot be opened. Updates still install over it - see InstalledPackageLookup.
     */
    val frozen: Boolean = false,
    /** Android 14+ can assign updates to a different package than the recorded installer. */
    val updateOwnerPackageName: String? = null
) {
    val updateResponsiblePackageName: String?
        get() = InstalledAppOwnership.responsiblePackageName(installerPackageName, updateOwnerPackageName)
}

data class ManagedApp(
    val packageName: String,
    val label: String,
    val pinnedDigests: Set<String>,
    val autoUpdate: Boolean = true,
    val forceWyStore: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long? = null,
    val source: ManagedSource? = ManagedSource.RUSTORE,
    val githubRepository: GitHubRepository? = null,
    val githubReleaseId: Long? = null,
    val googlePlayUpdateDetected: Boolean = false,
    val sourceRevision: Long = 0,
    val knownGithubRepository: GitHubRepository? = null
)

typealias QueueMode = dev.wystore.updates.model.QueueMode

data class StoreSettings(
    val wifiOnly: Boolean = true,
    /** Off by default: an update that waits for a charger is an update that never arrives. */
    val requiresCharging: Boolean = false,
    val allowMobileData: Boolean = false,
    val backgroundRootUpdates: Boolean = false,
    val updateIntervalHours: Long = 24,
    val queueMode: QueueMode = QueueMode.SMART_PROMPTS,
    val rootBackgroundDownloadsEnabled: Boolean = false,
    val rootSilentInstallEnabled: Boolean = false,
    val rootSilentUninstallEnabled: Boolean = false,
    val preferredInstallMethod: dev.wystore.updates.PreferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.STANDARD,
    val themeMode: dev.wystore.settings.ThemeMode = dev.wystore.settings.ThemeMode.SYSTEM,
    val uiScale: dev.wystore.settings.UiScale = dev.wystore.settings.UiScale.MEDIUM,
    val uiScalePercent: Int? = null,
    val textScalePercent: Int = dev.wystore.settings.UiScalePolicy.TEXT_SCALE_DEFAULT,
    val layoutDensity: dev.wystore.settings.LayoutDensity = dev.wystore.settings.LayoutDensity.AUTO,
    val deviceType: dev.wystore.settings.DeviceType = dev.wystore.settings.DeviceType.AUTO,
    val tvCatalog: dev.wystore.settings.TvCatalog = dev.wystore.settings.TvCatalog.TV,
    val language: dev.wystore.settings.AppLanguage = dev.wystore.settings.AppLanguage.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val accent: dev.wystore.settings.AccentPreset = dev.wystore.settings.AccentPreset.ORANGE,
    val seasonalThemeEnabled: Boolean = true,
    val githubEnabled: Boolean = true,
    val libraryEnabled: Boolean = true,
    val fdroidEnabled: Boolean = true,
    val fdroidIzzyEnabled: Boolean = false,
    val fdroidRepositories: List<dev.wystore.data.fdroid.FDroidRepositoryConfig> = emptyList(),
    val readyNotificationsEnabled: Boolean = true,
    val updateNotificationSoundEnabled: Boolean = false,
    val errorNotificationsEnabled: Boolean = true,
    val checkSummaryNotificationsEnabled: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: Int = 23,
    val quietHoursEnd: Int = 8,
    val respectBatterySaver: Boolean = true,
    val selfUpdateEnabled: Boolean = true,
    /** Update an app Wy Store installed without stopping on Android's dialog. */
    val silentUpdatesEnabled: Boolean = true,
    /** Download compact ZSTD delta patches when the source supports them, falling back to full APKs. */
    val deltaPatchingEnabled: Boolean = true,
    /** Fetch an update as soon as a check finds it, instead of waiting to be asked. */
    val autoDownloadUpdates: Boolean = true,
    /**
     * Whose sections the catalogue is browsed by.
     *
     * The source's own by default - they are the catalogue as its publisher files it, and they
     * cover everything in it. Wy Store's own are one switch away: assembled out of the source's and
     * filtered, so "Банки и платежи" is banks rather than banks and payday loans.
     */
    val sourceCategories: Boolean = true,
    /**
     * Whether a check looks at apps taken out of auto-updates at all.
     *
     * Off, and the switch means what it says: the app is not checked, nothing about it appears in
     * the queue, and it costs no request. On, the update is found and shown so it can be started by
     * hand - it is still never downloaded on its own, that is decided separately.
     */
    val showExcludedUpdates: Boolean = false,
    /** Which catalogues the search screen looks in; remembered between launches. */
    val searchSources: SearchSources = SearchSources.ALL,
    /** Hand a downloaded update straight to the installer instead of waiting for a tap. */
    val autoInstallUpdates: Boolean = true,
    /** The same for an app being installed for the first time. */
    val autoInstallNewApps: Boolean = true,
    val artifactRetentionDays: Int = 7,
    val artifactStorageLimitMb: Int = 2_048,
    val continueChecksAfterGooglePlayUpdate: Boolean = false,
    val onboardingCompleted: Boolean = false
) {
    fun effectiveUiScalePercent(): Int =
        dev.wystore.settings.UiScalePolicy.normalizeUiScalePercent(uiScalePercent, uiScale)

    fun effectiveTextScalePercent(): Int =
        dev.wystore.settings.UiScalePolicy.normalizeTextScalePercent(textScalePercent)
}

data class PendingUpdate(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val filePaths: List<String>,
    val signingDigests: Set<String>,
    val source: ManagedSource,
    val githubRepository: GitHubRepository? = null,
    val githubReleaseId: Long? = null,
    val downloadedAt: Long = System.currentTimeMillis(),
    /**
     * Whether a person asked for this file, rather than a background check finding it.
     *
     * It decides one thing at install time: whether the same version may be installed over itself.
     * Download time already knows - the queue row carries the priority - and the answer was
     * dropped on the way to the install, so a handover downloaded fine and then refused itself
     * with "nothing to update".
     */
    val userRequested: Boolean = false,
    /** Explicit single-app user install request prioritized ahead of queued updates. */
    val immediateUserRequest: Boolean = false,
    /** Android must confirm Wy Store as the update owner after installation. */
    val requiresUpdateOwnership: Boolean = false,
    /** A replacement must still offer Android's confirmation when automatic installation is off. */
    val requiresUserConfirmation: Boolean = false
) {
    /**
     * Unique among downloads, as the queue's (package, version, source) index is. The package name
     * alone is not: two downloaded versions of one app crashed every list keyed on it.
     */
    val listKey: String get() = "$packageName:$versionCode:${source.name}"
}

data class RuStoreCompatibility(
    @SerializedName(value = "apiVersionCode", alternate = ["usedVersionCode"])
    val apiVersionCode: Long = RuStoreApiCompatibilityPolicy.DEFAULT_VERSION_CODE,
    val verifiedVersionName: String? = null,
    val verifiedVersionCode: Long? = null,
    val verifiedAt: Long? = null
)

/** Why a check could not report an update for an app. */
enum class CheckProblemReason {
    /** The source did not answer for it, or answered with something unreadable. */
    UNREACHABLE,

    /**
     * The source has no such app. A settled answer, not a failure to reach anything - and the one
     * that decides whether waiting for it to work later is worth anything.
     */
    NOT_IN_SOURCE,

    /**
     * The source signs the app with a different certificate than the phone installed it under.
     * Android refuses to update over that whatever is downloaded, so there is nothing to offer -
     * which used to be indistinguishable from "this app is up to date".
     */
    SIGNATURE_CHANGED
}

data class UpdateCheckProblem(
    val packageName: String,
    val label: String,
    val reason: CheckProblemReason
)

/**
 * The last check, as numbers. The sentence describing it is made when it is shown: written down
 * at check time, it stayed in the language the app had then, under a screen in another one.
 */
data class UpdateCheckSummary(
    val finishedAt: Long,
    val checked: Int,
    val total: Int,
    val updates: Int,
    val problems: Int,
    val manual: Boolean,
    /**
     * Which apps, and why.
     *
     * The card used to show a bare count. "2 problems" is not something anyone can act on: it does
     * not say which apps, and it does not say whether they are unreachable right now or cannot be
     * updated from here at all.
     */
    val problemApps: List<UpdateCheckProblem> = emptyList()
)

/**
 * The settings with every choice this build knows, the default standing in for any it does not.
 *
 * Gson reads an enum constant it has no entry for as null, behind a non-null type: a backup from a
 * newer build naming an accent, theme or language this one lacks restored as null, and saving it
 * threw. The casts to the nullable type are what see that null.
 */
fun StoreSettings.withKnownChoices(): StoreSettings {
    val defaults = StoreSettings()
    val resolvedInstallMethod =
        (preferredInstallMethod as dev.wystore.updates.PreferredInstallMethod?)
            ?: dev.wystore.updates.InstallModePolicy.fromFlags(rootSilentInstallEnabled)
    val resolvedFDroidRepos =
        (fdroidRepositories as List<dev.wystore.data.fdroid.FDroidRepositoryConfig>?)
            ?: defaults.fdroidRepositories
    val resolvedUiScale = (uiScale as dev.wystore.settings.UiScale?) ?: defaults.uiScale
    val resolvedUiScalePercent = uiScalePercent?.let {
        dev.wystore.settings.UiScalePolicy.normalizeUiScalePercent(it, resolvedUiScale)
    }
    val resolvedTextScalePercent =
        dev.wystore.settings.UiScalePolicy.normalizeTextScalePercent(textScalePercent)
    return copy(
        queueMode = (queueMode as QueueMode?) ?: defaults.queueMode,
        preferredInstallMethod = resolvedInstallMethod,
        rootSilentInstallEnabled = rootSilentInstallEnabled ||
            resolvedInstallMethod == dev.wystore.updates.PreferredInstallMethod.ROOT,
        themeMode = (themeMode as dev.wystore.settings.ThemeMode?) ?: defaults.themeMode,
        uiScale = resolvedUiScale,
        uiScalePercent = resolvedUiScalePercent,
        textScalePercent = resolvedTextScalePercent,
        layoutDensity = (layoutDensity as dev.wystore.settings.LayoutDensity?) ?: defaults.layoutDensity,
        deviceType = (deviceType as dev.wystore.settings.DeviceType?) ?: defaults.deviceType,
        tvCatalog = (tvCatalog as dev.wystore.settings.TvCatalog?) ?: defaults.tvCatalog,
        language = (language as dev.wystore.settings.AppLanguage?) ?: defaults.language,
        accent = (accent as dev.wystore.settings.AccentPreset?) ?: defaults.accent,
        searchSources = (searchSources as SearchSources?) ?: defaults.searchSources,
        fdroidRepositories = resolvedFDroidRepos
    )
}

data class WyStoreBackup(
    val version: Int = 3,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: StoreSettings = StoreSettings(),
    val ruStoreCompatibility: RuStoreCompatibility = RuStoreCompatibility(),
    val managedApps: List<ManagedApp> = emptyList(),
    val githubRepositories: List<GitHubRepository> = emptyList()
)

data class BackupRestoreSummary(
    val managedAppsCount: Int,
    val githubRepositoriesCount: Int,
    val message: String
)

/**
 * A source did not behave as the client expects.
 *
 * [error] is what the UI renders and what [classifyThrowable] switches on; [message] stays an
 * untranslated technical detail for logs and for the bug report a user might paste.
 */
class SourceFormatException(
    val error: SourceError,
    message: String
) : IllegalStateException(message)
