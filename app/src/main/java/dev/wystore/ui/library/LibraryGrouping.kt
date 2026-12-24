package dev.wystore.ui.library

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.InstalledAppOwnership
import dev.wystore.data.InstallerNames
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import java.text.Collator
import java.util.Locale

/**
 * Dynamic installer / origin filter for the Apps tab.
 *
 * Only filters with at least one matching app on the device are shown beside [All], so phones
 * with vendor stores (AppGallery, Galaxy Store, GetApps, ...) see those exact stores while devices
 * without them are not cluttered with empty chips.
 */
sealed class LibraryInstallerFilter {
    abstract val key: String

    data object All : LibraryInstallerFilter() {
        override val key: String = KEY_ALL
    }

    data object WyStore : LibraryInstallerFilter() {
        override val key: String = KEY_WY_STORE
    }

    data object RuStore : LibraryInstallerFilter() {
        override val key: String = KEY_RUSTORE
    }

    data object GooglePlay : LibraryInstallerFilter() {
        override val key: String = KEY_GOOGLE_PLAY
    }

    data object GitHub : LibraryInstallerFilter() {
        override val key: String = KEY_GITHUB
    }

    data object FDroid : LibraryInstallerFilter() {
        override val key: String = KEY_FDROID
    }

    data class Store(val label: String) : LibraryInstallerFilter() {
        override val key: String = "$KEY_STORE_PREFIX$label"
    }

    data object Manual : LibraryInstallerFilter() {
        override val key: String = KEY_MANUAL
    }

    data object Preinstalled : LibraryInstallerFilter() {
        override val key: String = KEY_PREINSTALLED
    }

    companion object {
        private const val KEY_ALL = "all"
        private const val KEY_WY_STORE = "wy_store"
        private const val KEY_RUSTORE = "rustore"
        private const val KEY_GOOGLE_PLAY = "google_play"
        private const val KEY_GITHUB = "github"
        private const val KEY_FDROID = "fdroid"
        private const val KEY_MANUAL = "manual"
        private const val KEY_PREINSTALLED = "preinstalled"
        private const val KEY_STORE_PREFIX = "store:"

        fun fromKey(key: String): LibraryInstallerFilter = when {
            key == KEY_ALL -> All
            key == KEY_WY_STORE -> WyStore
            key == KEY_RUSTORE -> RuStore
            key == KEY_GOOGLE_PLAY -> GooglePlay
            key == KEY_GITHUB -> GitHub
            key == KEY_FDROID -> FDroid
            key == KEY_MANUAL -> Manual
            key == KEY_PREINSTALLED -> Preinstalled
            key.startsWith(KEY_STORE_PREFIX) -> {
                val label = key.removePrefix(KEY_STORE_PREFIX)
                if (label.isNotBlank()) Store(label) else All
            }
            else -> All
        }
    }
}

/** Orthogonal adoption status filter for Row 2 of the Apps tab filter bar. */
enum class LibraryAdoptionFilter {
    ALL,
    ACCEPTED,
    NOT_ACCEPTED
}

/** Orthogonal auto-update status filter for Row 2 of the Apps tab filter bar. */
enum class LibraryAutoFilter {
    ALL,
    ON,
    OFF
}

/**
 * How the Apps tab filters and splits installed apps into accepted vs unaccepted groups.
 */
object LibraryGrouping {

    const val ADOPTED = "adopted"
    const val NOT_ADOPTED = "not_adopted"
    private const val PLAIN = "plain"

    /**
     * Sorts installed apps alphabetically using locale-aware primary collation on the visible
     * label (falling back to the package name when blank), ignoring update timestamps and case.
     */
    fun sortAlphabetically(
        apps: List<InstalledApp>,
        locale: Locale = Locale.getDefault()
    ): List<InstalledApp> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b ->
            val nameA = a.label.ifBlank { a.packageName }
            val nameB = b.label.ifBlank { b.packageName }
            val byName = collator.compare(nameA, nameB)
            if (byName != 0) byName else a.packageName.compareTo(b.packageName, ignoreCase = true)
        }
    }

    data class Group(val key: String, val titled: Boolean, val apps: List<InstalledApp>)

    /**
     * Resolves who installed or manages [app] so Row 1 filters match the source/installer tag
     * shown on the app's row.
     */
    fun installerOf(
        app: InstalledApp,
        management: ManagedApp?,
        installerLabelResolver: (String) -> String? = { null }
    ): LibraryInstallerFilter {
        when (management?.source) {
            ManagedSource.WY_STORE -> return LibraryInstallerFilter.WyStore
            ManagedSource.RUSTORE -> return LibraryInstallerFilter.RuStore
            ManagedSource.GITHUB -> return LibraryInstallerFilter.GitHub
            ManagedSource.FDROID -> return LibraryInstallerFilter.FDroid
            null -> Unit
        }
        if (InstalledAppOwnership.showPreinstalledLabel(app)) {
            return LibraryInstallerFilter.Preinstalled
        }
        val responsible = app.updateResponsiblePackageName
        if (app.updateOwnerPackageName.isNullOrBlank() &&
            InstallerNames.isPreinstalled(app.installerPackageName, null)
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
        when (app.source) {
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

    /**
     * Returns [LibraryInstallerFilter.All] followed by only the installer filters that have at
     * least one matching app on this device, ordered in clean priority order.
     */
    fun availableInstallerFilters(
        installed: List<InstalledApp>,
        managedByPackage: Map<String, ManagedApp>,
        installerLabelResolver: (String) -> String? = { null }
    ): List<LibraryInstallerFilter> {
        val detected = installed.mapTo(LinkedHashSet()) { app ->
            installerOf(app, managedByPackage[app.packageName], installerLabelResolver)
        }
        val sorted = detected.sortedWith(
            compareBy<LibraryInstallerFilter> { filterPriority(it) }
                .thenBy { (it as? LibraryInstallerFilter.Store)?.label?.lowercase().orEmpty() }
                .thenBy { (it as? LibraryInstallerFilter.Store)?.label.orEmpty() }
        )
        return buildList(sorted.size + 1) {
            add(LibraryInstallerFilter.All)
            addAll(sorted)
        }
    }

    /** Falls back to [LibraryInstallerFilter.All] when the previously selected store disappears. */
    fun resolveActiveInstallerFilter(
        selected: LibraryInstallerFilter,
        available: List<LibraryInstallerFilter>
    ): LibraryInstallerFilter =
        if (selected in available) selected else LibraryInstallerFilter.All

    private fun filterPriority(filter: LibraryInstallerFilter): Int = when (filter) {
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

    /** Combines Row 1 ([installer]) and Row 2 ([adoption], [autoUpdate]) filters with AND logic. */
    fun matchesFilter(
        app: InstalledApp,
        management: ManagedApp?,
        installer: LibraryInstallerFilter = LibraryInstallerFilter.All,
        adoption: LibraryAdoptionFilter = LibraryAdoptionFilter.ALL,
        autoUpdate: LibraryAutoFilter = LibraryAutoFilter.ALL,
        installerLabelResolver: (String) -> String? = { null }
    ): Boolean {
        if (installer != LibraryInstallerFilter.All &&
            installerOf(app, management, installerLabelResolver) != installer
        ) {
            return false
        }
        val matchesAdoption = when (adoption) {
            LibraryAdoptionFilter.ALL -> true
            LibraryAdoptionFilter.ACCEPTED -> management != null
            LibraryAdoptionFilter.NOT_ACCEPTED -> management == null
        }
        if (!matchesAdoption) return false
        return when (autoUpdate) {
            LibraryAutoFilter.ALL -> true
            LibraryAutoFilter.ON -> management?.autoUpdate == true
            LibraryAutoFilter.OFF -> management != null && !management.autoUpdate
        }
    }

    /** Decides whether [app] belongs in the active legacy single-row filter [sort]. */
    fun matchesFilter(
        app: InstalledApp,
        management: ManagedApp?,
        sort: LibrarySort
    ): Boolean = when (sort) {
        LibrarySort.ALL -> true
        LibrarySort.NOT_ADOPTED -> management == null
        LibrarySort.RUSTORE -> management != null && management.source == ManagedSource.RUSTORE
        LibrarySort.WY_STORE ->
            management?.source == ManagedSource.WY_STORE || app.source == InstallSource.WY_STORE
        LibrarySort.GITHUB -> management != null && management.source == ManagedSource.GITHUB
        LibrarySort.FDROID -> management != null && management.source == ManagedSource.FDROID
        LibrarySort.OTHER ->
            (management == null && app.source != InstallSource.WY_STORE) ||
                (management != null && management.source == null)
        LibrarySort.AUTO_ON -> management?.autoUpdate == true
        LibrarySort.AUTO_OFF -> management != null && !management.autoUpdate
    }

    /** Splits [apps] into accepted/unaccepted groups for the active orthogonal filters. */
    fun groups(
        apps: List<InstalledApp>,
        adopted: Set<String>,
        adoption: LibraryAdoptionFilter,
        autoUpdate: LibraryAutoFilter,
        selecting: Boolean
    ): List<Group> {
        val (accepted, notAccepted) = apps.partition { it.packageName in adopted }
        return when {
            selecting -> listOf(Group(NOT_ADOPTED, titled = true, apps = notAccepted))
            adoption == LibraryAdoptionFilter.NOT_ACCEPTED ->
                listOf(Group(NOT_ADOPTED, titled = true, apps = notAccepted)).filter { it.apps.isNotEmpty() }
            adoption == LibraryAdoptionFilter.ALL && autoUpdate == LibraryAutoFilter.ALL -> listOf(
                Group(ADOPTED, titled = true, apps = accepted),
                Group(NOT_ADOPTED, titled = true, apps = notAccepted)
            ).filter { it.apps.isNotEmpty() }
            else -> listOf(Group(PLAIN, titled = false, apps = apps)).filter { it.apps.isNotEmpty() }
        }
    }

    /** [apps] in the screen's order; the order is kept inside each group. */
    fun groups(
        apps: List<InstalledApp>,
        adopted: Set<String>,
        sort: LibrarySort,
        selecting: Boolean
    ): List<Group> {
        val (accepted, notAccepted) = apps.partition { it.packageName in adopted }
        return when {
            selecting -> listOf(Group(NOT_ADOPTED, titled = true, apps = notAccepted))
            sort == LibrarySort.ALL -> listOf(
                Group(ADOPTED, titled = true, apps = accepted),
                Group(NOT_ADOPTED, titled = true, apps = notAccepted)
            ).filter { it.apps.isNotEmpty() }
            sort == LibrarySort.NOT_ADOPTED -> listOf(Group(NOT_ADOPTED, titled = true, apps = notAccepted))
                .filter { it.apps.isNotEmpty() }
            sort == LibrarySort.OTHER && accepted.isNotEmpty() && notAccepted.isNotEmpty() -> listOf(
                Group(ADOPTED, titled = true, apps = accepted),
                Group(NOT_ADOPTED, titled = true, apps = notAccepted)
            )
            else -> listOf(Group(PLAIN, titled = false, apps = apps)).filter { it.apps.isNotEmpty() }
        }
    }

    /** Why the list came out empty, which decides what the screen says. */
    enum class EmptyReason {
        /** The search found nothing: clearing it is the answer. */
        SEARCH,

        /** "Not accepted" with nothing left in it: every app is already looked after. */
        ALL_ACCEPTED,

        /** Another filter holds no apps; the search is not the reason. */
        FILTER
    }

    fun emptyReason(
        query: String,
        installer: LibraryInstallerFilter,
        adoption: LibraryAdoptionFilter,
        autoUpdate: LibraryAutoFilter
    ): EmptyReason = when {
        query.isNotBlank() -> EmptyReason.SEARCH
        installer == LibraryInstallerFilter.All &&
            adoption == LibraryAdoptionFilter.NOT_ACCEPTED &&
            autoUpdate == LibraryAutoFilter.ALL -> EmptyReason.ALL_ACCEPTED
        else -> EmptyReason.FILTER
    }

    fun emptyReason(query: String, sort: LibrarySort): EmptyReason = when {
        query.isNotBlank() -> EmptyReason.SEARCH
        sort == LibrarySort.NOT_ADOPTED -> EmptyReason.ALL_ACCEPTED
        else -> EmptyReason.FILTER
    }
}
