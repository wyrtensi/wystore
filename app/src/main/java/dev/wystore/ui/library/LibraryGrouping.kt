package dev.wystore.ui.library

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.InstalledAppOwnership
import dev.wystore.data.InstallerNames
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import java.text.Collator
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

/** Sort field for the Apps tab and TV My Apps screen. */
enum class LibrarySortField {
    NAME,
    LAST_UPDATED;

    fun defaultDirection(): LibrarySortDirection = when (this) {
        NAME -> LibrarySortDirection.ASCENDING
        LAST_UPDATED -> LibrarySortDirection.DESCENDING
    }
}

/** Sort direction for [LibrarySortField]. */
enum class LibrarySortDirection {
    ASCENDING,
    DESCENDING;

    fun reversed(): LibrarySortDirection =
        if (this == ASCENDING) DESCENDING else ASCENDING
}

/**
 * Pure JVM compact date formatter for showing update timestamps on app rows when sorting by date.
 */
object LibraryDateFormatting {

    fun formatCompactDate(
        timeMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? {
        if (timeMillis <= 0L) return null
        val target = Calendar.getInstance(timeZone, locale).apply { timeInMillis = timeMillis }
        val now = Calendar.getInstance(timeZone, locale).apply { timeInMillis = nowMillis }
        val date = Date(timeMillis)
        val sameYear = target.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val sameDay = sameYear && target.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> DateFormat.getTimeInstance(DateFormat.SHORT, locale).apply {
                calendar.timeZone = timeZone
            }.format(date)
            sameYear -> SimpleDateFormat("d MMM", locale).apply {
                this.timeZone = timeZone
            }.format(date)
            else -> SimpleDateFormat("d MMM yyyy", locale).apply {
                this.timeZone = timeZone
            }.format(date)
        }
    }
}

/**
 * How the Apps tab filters and splits installed apps into accepted vs unaccepted groups.
 */
object LibraryGrouping {

    const val ADOPTED = "adopted"
    const val NOT_ADOPTED = "not_adopted"
    private const val PLAIN = "plain"

    /**
     * Clicking the active sort field reverses its direction; clicking a different field switches
     * to that field's default direction.
     */
    fun hasActiveControls(
        installer: LibraryInstallerFilter,
        adoption: LibraryAdoptionFilter,
        autoUpdate: LibraryAutoFilter,
        sortField: LibrarySortField,
        sortDirection: LibrarySortDirection
    ): Boolean = installer != LibraryInstallerFilter.All ||
        adoption != LibraryAdoptionFilter.ALL ||
        autoUpdate != LibraryAutoFilter.ALL ||
        sortField != LibrarySortField.NAME ||
        sortDirection != LibrarySortField.NAME.defaultDirection()

    fun toggleSort(
        currentField: LibrarySortField,
        currentDirection: LibrarySortDirection,
        clickedField: LibrarySortField
    ): Pair<LibrarySortField, LibrarySortDirection> =
        if (currentField == clickedField) {
            currentField to currentDirection.reversed()
        } else {
            clickedField to clickedField.defaultDirection()
        }

    /**
     * Sorts installed apps by [field] and [direction].
     *
     * For [LibrarySortField.LAST_UPDATED], apps with unknown timestamps (`lastUpdateTime <= 0L`)
     * always stay at the bottom in both directions and tie-break alphabetically A->Z.
     */
    fun sortApps(
        apps: List<InstalledApp>,
        field: LibrarySortField = LibrarySortField.NAME,
        direction: LibrarySortDirection = field.defaultDirection(),
        locale: Locale = Locale.getDefault()
    ): List<InstalledApp> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b ->
            compareApps(
                labelA = a.label,
                packageA = a.packageName,
                lastUpdateA = a.lastUpdateTime,
                labelB = b.label,
                packageB = b.packageName,
                lastUpdateB = b.lastUpdateTime,
                field = field,
                direction = direction,
                collator = collator
            )
        }
    }

    /**
     * Sorts installed apps alphabetically using locale-aware primary collation on the visible
     * label (falling back to the package name when blank), ignoring update timestamps and case.
     */
    fun sortAlphabetically(
        apps: List<InstalledApp>,
        locale: Locale = Locale.getDefault()
    ): List<InstalledApp> = sortApps(apps, LibrarySortField.NAME, LibrarySortDirection.ASCENDING, locale)

    /**
     * Sorts managed apps for TV parity using [installedByPackage] to resolve update timestamps.
     */
    fun sortManagedApps(
        apps: List<ManagedApp>,
        installedByPackage: Map<String, InstalledApp>,
        field: LibrarySortField = LibrarySortField.NAME,
        direction: LibrarySortDirection = field.defaultDirection(),
        locale: Locale = Locale.getDefault()
    ): List<ManagedApp> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b ->
            compareApps(
                labelA = a.label,
                packageA = a.packageName,
                lastUpdateA = installedByPackage[a.packageName]?.lastUpdateTime ?: 0L,
                labelB = b.label,
                packageB = b.packageName,
                lastUpdateB = installedByPackage[b.packageName]?.lastUpdateTime ?: 0L,
                field = field,
                direction = direction,
                collator = collator
            )
        }
    }

    private fun compareApps(
        labelA: String,
        packageA: String,
        lastUpdateA: Long,
        labelB: String,
        packageB: String,
        lastUpdateB: Long,
        field: LibrarySortField,
        direction: LibrarySortDirection,
        collator: Collator
    ): Int = when (field) {
        LibrarySortField.NAME -> {
            if (direction == LibrarySortDirection.DESCENDING) {
                compareByName(labelB, packageB, labelA, packageA, collator)
            } else {
                compareByName(labelA, packageA, labelB, packageB, collator)
            }
        }
        LibrarySortField.LAST_UPDATED -> {
            val aKnown = lastUpdateA > 0L
            val bKnown = lastUpdateB > 0L
            when {
                aKnown != bKnown -> if (aKnown) -1 else 1
                aKnown -> {
                    val byTime = if (direction == LibrarySortDirection.DESCENDING) {
                        lastUpdateB.compareTo(lastUpdateA)
                    } else {
                        lastUpdateA.compareTo(lastUpdateB)
                    }
                    if (byTime != 0) byTime else compareByName(labelA, packageA, labelB, packageB, collator)
                }
                else -> compareByName(labelA, packageA, labelB, packageB, collator)
            }
        }
    }

    private fun compareByName(
        labelA: String,
        packageA: String,
        labelB: String,
        packageB: String,
        collator: Collator
    ): Int {
        val nameA = labelA.ifBlank { packageA }
        val nameB = labelB.ifBlank { packageB }
        val byName = collator.compare(nameA, nameB)
        return if (byName != 0) byName else packageA.compareTo(packageB, ignoreCase = true)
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
