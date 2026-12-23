package dev.wystore.data

/**
 * Which of the two catalogues a search looks in.
 *
 * The screen has always searched both and said so, but the two are not alike: RuStore is a request
 * over the network with a button to start it, and the GitHub list is bundled with the app and
 * needs nothing. Someone looking for an open-source client had to send a query to RuStore to see
 * it, and someone looking for a bank had a section of GitHub repositories in the way.
 */
enum class SearchSources {
    ALL,
    RUSTORE,
    GITHUB,
    WY_STORE,
    FDROID;

    val includesRuStore: Boolean get() = this == ALL || this == RUSTORE
    val includesGitHub: Boolean get() = this == ALL || this == GITHUB
    val includesLibrary: Boolean get() = this == ALL || this == WY_STORE
    val includesFDroid: Boolean get() = this == ALL || this == FDROID

    /**
     * What a search can actually look in. With an optional source switched off in settings, a saved
     * filter pointing only at that source falls back to RuStore instead of searching nowhere.
     */
    fun within(
        githubEnabled: Boolean,
        libraryEnabled: Boolean = true,
        fdroidEnabled: Boolean = true
    ): SearchSources = when {
        this == GITHUB && !githubEnabled -> RUSTORE
        this == WY_STORE && !libraryEnabled -> RUSTORE
        this == FDROID && !fdroidEnabled -> RUSTORE
        this == ALL && !githubEnabled && !libraryEnabled && !fdroidEnabled -> RUSTORE
        else -> this
    }
}
