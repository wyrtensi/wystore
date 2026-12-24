package dev.wystore.ui.tv

import dev.wystore.InstallQueueStatus
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.InstalledAppOwnership
import dev.wystore.data.InstallerNames
import dev.wystore.data.ManagedApp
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
