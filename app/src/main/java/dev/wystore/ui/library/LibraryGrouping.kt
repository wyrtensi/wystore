package dev.wystore.ui.library

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource

/**
 * How the Apps tab filters and splits installed apps into accepted vs unaccepted groups.
 */
object LibraryGrouping {

    const val ADOPTED = "adopted"
    const val NOT_ADOPTED = "not_adopted"
    private const val PLAIN = "plain"

    data class Group(val key: String, val titled: Boolean, val apps: List<InstalledApp>)

    /** Decides whether [app] belongs in the active source or status filter [sort]. */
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

    fun emptyReason(query: String, sort: LibrarySort): EmptyReason = when {
        query.isNotBlank() -> EmptyReason.SEARCH
        sort == LibrarySort.NOT_ADOPTED -> EmptyReason.ALL_ACCEPTED
        else -> EmptyReason.FILTER
    }
}
