package dev.wystore.ui.tv

import dev.wystore.InstallQueueStatus
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.InstalledAppOwnership
import dev.wystore.data.InstallerNames
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreApp
import dev.wystore.isInFlight
import dev.wystore.ui.library.LibraryInstallerFilter

/** Counts of actionable package states shown in the TV Home hero and the Apps tab badge. */
data class TvUpdateSummary(
    val activeTransferCount: Int,
    val readyCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
    val totalBadgeCount: Int
) {
    val hasAttention: Boolean get() = totalBadgeCount > 0
}

/**
 * Pure aggregation of queue and pending-update counts for TV surfaces so the Home hero and top
 * navigation badge always agree on how many packages need attention.
 */
object TvUpdateSummaryPolicy {

    fun summarize(packages: TvPackageContext): TvUpdateSummary {
        val active = packages.activeQueue
        val inFlightPackages = active
            .filter { it.status.isInFlight }
            .mapTo(LinkedHashSet()) { it.packageName }
        val pausedPackages = active
            .filter { it.status == InstallQueueStatus.PAUSED && it.packageName !in inFlightPackages }
            .mapTo(LinkedHashSet()) { it.packageName }
        val readyPackages = buildSet {
            packages.pendingUpdates.forEach { if (it.packageName !in inFlightPackages) add(it.packageName) }
            active.forEach {
                if (it.status == InstallQueueStatus.READY && it.packageName !in inFlightPackages) {
                    add(it.packageName)
                }
            }
        }
        val failedPackages = active
            .filter {
                it.status == InstallQueueStatus.FAILED &&
                    it.packageName !in inFlightPackages &&
                    it.packageName !in pausedPackages &&
                    it.packageName !in readyPackages
            }
            .mapTo(LinkedHashSet()) { it.packageName }
        val allAttention = buildSet {
            packages.pendingUpdates.forEach { add(it.packageName) }
            active.forEach { add(it.packageName) }
        }
        return TvUpdateSummary(
            activeTransferCount = inFlightPackages.size,
            readyCount = readyPackages.size,
            pausedCount = pausedPackages.size,
            failedCount = failedPackages.size,
            totalBadgeCount = allAttention.size
        )
    }

    /** Formats a compact badge count for the TV top navigation tab. */
    fun formatBadgeCount(count: Int): String? = when {
        count <= 0 -> null
        count > 99 -> "99+"
        else -> count.toString()
    }
}

/** Source filter pills available in [TvSearchScreen]. */
enum class TvSearchSourceFilter {
    ALL,
    RUSTORE,
    WY_STORE,
    GITHUB,
    FDROID
}

/**
 * Pure filter rules for TV Search so disabled sources never appear as dead chips and switching
 * settings gracefully falls back to [TvSearchSourceFilter.ALL].
 */
object TvSearchFilterPolicy {

    fun availableFilters(
        libraryEnabled: Boolean,
        githubEnabled: Boolean,
        fdroidEnabled: Boolean
    ): List<TvSearchSourceFilter> = buildList {
        add(TvSearchSourceFilter.ALL)
        add(TvSearchSourceFilter.RUSTORE)
        if (libraryEnabled) add(TvSearchSourceFilter.WY_STORE)
        if (githubEnabled) add(TvSearchSourceFilter.GITHUB)
        if (fdroidEnabled) add(TvSearchSourceFilter.FDROID)
    }

    fun resolveActive(
        selected: TvSearchSourceFilter,
        available: List<TvSearchSourceFilter>
    ): TvSearchSourceFilter = if (selected in available) selected else TvSearchSourceFilter.ALL

    fun includesRuStore(filter: TvSearchSourceFilter): Boolean =
        filter == TvSearchSourceFilter.ALL || filter == TvSearchSourceFilter.RUSTORE

    fun includesLibrary(filter: TvSearchSourceFilter, libraryEnabled: Boolean): Boolean =
        libraryEnabled && (filter == TvSearchSourceFilter.ALL || filter == TvSearchSourceFilter.WY_STORE)

    fun includesGitHub(filter: TvSearchSourceFilter, githubEnabled: Boolean): Boolean =
        githubEnabled && (filter == TvSearchSourceFilter.ALL || filter == TvSearchSourceFilter.GITHUB)

    fun includesFDroid(filter: TvSearchSourceFilter, fdroidEnabled: Boolean): Boolean =
        fdroidEnabled && (filter == TvSearchSourceFilter.ALL || filter == TvSearchSourceFilter.FDROID)
}

/**
 * Dynamic installer filters for the TV Apps tab based on actual installers detected on the TV.
 *
 * Uses [InstallerNames] and [InstalledAppOwnership] so filter chips match the installer badges
 * shown on each managed row, rather than duplicating update source chips.
 */
object TvInstallerFilterPolicy {

    fun installerOf(
        installed: InstalledApp?,
        installerLabelResolver: (String) -> String? = { null }
    ): LibraryInstallerFilter? {
        if (installed == null) return null
        if (InstalledAppOwnership.showPreinstalledLabel(installed)) {
            return LibraryInstallerFilter.Preinstalled
        }
        val responsible = installed.updateResponsiblePackageName
        if (installed.updateOwnerPackageName.isNullOrBlank() &&
            InstallerNames.isPreinstalled(installed.installerPackageName, null)
        ) {
            return LibraryInstallerFilter.Preinstalled
        }
        val shortName = InstallerNames.short(responsible)
        if (shortName != null) {
            return when (shortName) {
                "Wy Store" -> LibraryInstallerFilter.WyStore
                "RuStore" -> LibraryInstallerFilter.RuStore
                "Google Play" -> LibraryInstallerFilter.GooglePlay
                "F-Droid" -> LibraryInstallerFilter.FDroid
                else -> LibraryInstallerFilter.Store(shortName)
            }
        }
        when (installed.source) {
            InstallSource.WY_STORE -> return LibraryInstallerFilter.WyStore
            InstallSource.GOOGLE_PLAY -> return LibraryInstallerFilter.GooglePlay
            InstallSource.OTHER -> Unit
        }
        if (InstallerNames.isManual(responsible)) {
            return LibraryInstallerFilter.Manual
        }
        val pkg = responsible ?: return LibraryInstallerFilter.Manual
        val resolvedLabel = installerLabelResolver(pkg)?.trim()?.takeIf { it.isNotEmpty() } ?: pkg
        return LibraryInstallerFilter.Store(resolvedLabel)
    }

    fun availableFilters(
        managed: List<ManagedApp>,
        installedByPackage: Map<String, InstalledApp>,
        installerLabelResolver: (String) -> String? = { null }
    ): List<LibraryInstallerFilter> {
        val detected = managed.mapNotNullTo(LinkedHashSet()) { app ->
            installerOf(installedByPackage[app.packageName], installerLabelResolver)
        }
        val sorted = detected.sortedWith(
            compareBy<LibraryInstallerFilter> { priority(it) }
                .thenBy { (it as? LibraryInstallerFilter.Store)?.label?.lowercase().orEmpty() }
                .thenBy { (it as? LibraryInstallerFilter.Store)?.label.orEmpty() }
        )
        return buildList(sorted.size + 1) {
            add(LibraryInstallerFilter.All)
            addAll(sorted)
        }
    }

    fun resolveActive(
        selected: LibraryInstallerFilter,
        available: List<LibraryInstallerFilter>
    ): LibraryInstallerFilter = if (selected in available) selected else LibraryInstallerFilter.All

    fun matches(
        installed: InstalledApp?,
        filter: LibraryInstallerFilter,
        installerLabelResolver: (String) -> String? = { null }
    ): Boolean {
        if (filter == LibraryInstallerFilter.All) return true
        return installerOf(installed, installerLabelResolver) == filter
    }

    private fun priority(filter: LibraryInstallerFilter): Int = when (filter) {
        LibraryInstallerFilter.All -> 0
        LibraryInstallerFilter.WyStore -> 1
        LibraryInstallerFilter.RuStore -> 2
        LibraryInstallerFilter.GooglePlay -> 3
        LibraryInstallerFilter.GitHub -> 4
        LibraryInstallerFilter.FDroid -> 5
        is LibraryInstallerFilter.Store -> 6
        LibraryInstallerFilter.Manual -> 7
        LibraryInstallerFilter.Preinstalled -> 8
    }
}

/**
 * Formats the always-visible subtitle for collapsible "What's new" / release-notes panels without
 * leaving dangling separators when either version or date is omitted by the source.
 */
object TvChangelogSubtitlePolicy {
    fun format(
        versionName: String?,
        publishedAt: String?,
        formatVersion: (String) -> String
    ): String? {
        val versionPart = versionName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(formatVersion)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val datePart = publishedAt?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(versionPart, datePart)
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }
    }
}

/** Formats concise transfer speed and ETA metadata for TV download progress bars. */
object TvTransferMetaPolicy {
    fun format(
        downloaded: String,
        total: String,
        speed: String? = null,
        eta: String? = null
    ): String = listOfNotNull(
        "$downloaded / $total",
        speed?.trim()?.takeIf { it.isNotEmpty() },
        eta?.trim()?.takeIf { it.isNotEmpty() }
    ).joinToString(" · ")
}

/** Visual role of a TV focusable element so scale and border animation stay restrained and uniform. */
enum class TvFocusRole {
    CARD,
    CATEGORY_TILE,
    PILL,
    BUTTON,
    HERO_PANEL,
    COLLAPSIBLE,
    GROUP_ROW,
    SCREENSHOT,
    REVIEW_CARD
}

/**
 * Pure motion and focus-highlight constants for Android TV controls.
 *
 * Replaces jumpy 1.08x scaling and harsh blink/glow flashes with calm, shape-clipped border rings,
 * restrained tonal lifts, and gentle spring scales aligned with Wy Hub motion design.
 */
object TvFocusMotionPolicy {
    const val CARD_FOCUSED_SCALE = 1.045f
    const val TILE_FOCUSED_SCALE = 1.045f
    const val PILL_FOCUSED_SCALE = 1.035f
    const val BUTTON_FOCUSED_SCALE = 1.03f
    const val HERO_FOCUSED_SCALE = 1.015f
    const val COLLAPSIBLE_FOCUSED_SCALE = 1.01f
    const val GROUP_ROW_FOCUSED_SCALE = 1.0f
    const val SCREENSHOT_FOCUSED_SCALE = 1.04f
    const val REVIEW_FOCUSED_SCALE = 1.025f

    const val REST_BORDER_DP = 1f
    const val FOCUSED_BORDER_DP = 2.5f
    const val COLOR_ANIM_MS = 180

    const val FOCUSED_GLOW_ELEVATION_DP = 8f
    const val FOCUSED_GLOW_ALPHA_DARK = 0.16f
    const val FOCUSED_GLOW_ALPHA_LIGHT = 0.10f

    const val SETTINGS_FOCUSED_ALPHA = 0.18f
    const val SETTINGS_PRESSED_ALPHA = 0.12f
    const val SETTINGS_HOVERED_ALPHA = 0.10f
    const val SETTINGS_DRAGGED_ALPHA = 0.12f

    fun scaleFor(role: TvFocusRole, focused: Boolean): Float {
        if (!focused) return 1f
        return when (role) {
            TvFocusRole.CARD -> CARD_FOCUSED_SCALE
            TvFocusRole.CATEGORY_TILE -> TILE_FOCUSED_SCALE
            TvFocusRole.PILL -> PILL_FOCUSED_SCALE
            TvFocusRole.BUTTON -> BUTTON_FOCUSED_SCALE
            TvFocusRole.HERO_PANEL -> HERO_FOCUSED_SCALE
            TvFocusRole.COLLAPSIBLE -> COLLAPSIBLE_FOCUSED_SCALE
            TvFocusRole.GROUP_ROW -> GROUP_ROW_FOCUSED_SCALE
            TvFocusRole.SCREENSHOT -> SCREENSHOT_FOCUSED_SCALE
            TvFocusRole.REVIEW_CARD -> REVIEW_FOCUSED_SCALE
        }
    }

    fun borderWidthDp(focused: Boolean, hasRestBorder: Boolean = true): Float = when {
        focused -> FOCUSED_BORDER_DP
        hasRestBorder -> REST_BORDER_DP
        else -> 0f
    }

    fun veilAlpha(isDark: Boolean, focused: Boolean, pressed: Boolean): Float = when {
        pressed -> if (isDark) 0.12f else 0.09f
        focused -> if (isDark) 0.06f else 0.05f
        else -> 0f
    }

    fun glowAlpha(isDark: Boolean): Float =
        if (isDark) FOCUSED_GLOW_ALPHA_DARK else FOCUSED_GLOW_ALPHA_LIGHT

    fun shimmerBandAlpha(isDark: Boolean): Float = if (isDark) 0.10f else 0.08f

    /**
     * Tactile veil spec for TV Settings rows so D-pad focus uses a clear primary-tinted veil
     * readable from across a room while keeping smooth, shape-clipped non-blinking transitions.
     */
    fun settingsTactileVeilSpec(): dev.wystore.ui.components.TactileVeilSpec =
        dev.wystore.ui.components.TactileVeilSpec(
            pressedAlpha = SETTINGS_PRESSED_ALPHA,
            draggedAlpha = SETTINGS_DRAGGED_ALPHA,
            focusedAlpha = SETTINGS_FOCUSED_ALPHA,
            hoveredAlpha = SETTINGS_HOVERED_ALPHA,
            enterDurationMs = 115,
            exitDurationMs = 220
        )
}

/**
 * Snapshot captured immediately when a user activates an app card on TV so the details surface
 * opens right away with the known icon, title, and source while full metadata loads.
 */
data class TvCardOpeningPreview(
    val packageName: String,
    val name: String,
    val iconUrl: String? = null,
    val publisher: String = "",
    val category: String? = null,
    val source: ManagedSource? = null,
    val forPhone: Boolean = false
)

/** Pure visibility and cleanup rules for the immediate TV card-loading state. */
object TvCardOpeningPolicy {

    fun fromStoreApp(app: StoreApp, forPhone: Boolean = false): TvCardOpeningPreview = TvCardOpeningPreview(
        packageName = app.packageName,
        name = app.name.ifBlank { app.packageName },
        iconUrl = app.iconUrl,
        publisher = app.publisher,
        category = app.primaryCategory(),
        source = app.source,
        forPhone = forPhone
    )

    fun fromManagedApp(app: ManagedApp, iconUrl: String? = null): TvCardOpeningPreview = TvCardOpeningPreview(
        packageName = app.packageName,
        name = app.label.ifBlank { app.packageName },
        iconUrl = iconUrl,
        source = app.source
    )

    fun shouldShowLoadingCard(
        preview: TvCardOpeningPreview?,
        detailsLoading: Boolean,
        hasSelectedApp: Boolean,
        hasGitHubPage: Boolean
    ): Boolean = preview != null && detailsLoading && !hasSelectedApp && !hasGitHubPage

    fun resolveRetainedPreview(
        current: TvCardOpeningPreview?,
        detailsLoading: Boolean,
        hasSelectedApp: Boolean,
        hasGitHubPage: Boolean
    ): TvCardOpeningPreview? = when {
        current == null -> null
        hasSelectedApp || hasGitHubPage -> null
        !detailsLoading -> null
        else -> current
    }
}

/**
 * Layout rules for the Wy Hub 3+1 TV top navigation bar: three primary destinations inside the
 * frosted pill capsule (Home, Search, Apps) paired with a separate circular Settings button.
 */
object TvNavBarPolicy {
    const val PRIMARY_TAB_COUNT = 3
    const val SETTINGS_ORDINAL = 3

    fun isPrimaryTab(ordinal: Int): Boolean = ordinal in 0 until PRIMARY_TAB_COUNT

    fun selectedPrimaryIndex(ordinal: Int): Int? = ordinal.takeIf(::isPrimaryTab)

    fun isSettingsSelected(ordinal: Int): Boolean = ordinal == SETTINGS_ORDINAL

    fun shouldSelectSettingsOnFocus(
        currentOrdinal: Int,
        navBarReady: Boolean
    ): Boolean = navBarReady && currentOrdinal != SETTINGS_ORDINAL
}
