package dev.wystore.data

import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibraryCatalogPolicy

/**
 * Pure decision logic for multi-source quick-install resolution, RuStore-404 fallback, and
 * human-readable queue row label lookup.
 *
 * Kept free of Android framework dependencies so every branch can be verified directly in JVM
 * unit tests.
 */
object QuickInstallSourcePolicy {

    private val FALLBACK_SOURCE_ERRORS = setOf(
        SourceError.RUSTORE_NOT_FOUND,
        SourceError.RUSTORE_NO_DOWNLOAD_LINK,
        SourceError.RUSTORE_API_REJECTED,
        SourceError.RUSTORE_UNAVAILABLE,
        SourceError.RUSTORE_EMPTY_RESPONSE,
        SourceError.RUSTORE_RATE_LIMITED,
        SourceError.FORMAT_CHANGED,
        SourceError.WRONG_PACKAGE
    )

    /**
     * Picks the initial source for a quick-install action.
     *
     * When the caller passes the clicked [StoreApp]'s [explicitSource], that source is honored
     * directly unless it is an unavailable/cached-404 RuStore entry and another enabled source
     * carries [packageName]. When only a bare [packageName] is known, checks the open details
     * screen, managed ownership, active search filter, and enabled catalogues before falling back
     * to RuStore.
     */
    fun resolveInitialSource(
        packageName: String,
        explicitSource: ManagedSource?,
        selectedSource: ManagedSource?,
        managedSource: ManagedSource?,
        searchSources: SearchSources,
        inRuStoreSearch: Boolean,
        libraryEnabled: Boolean,
        inLibrary: Boolean,
        fdroidEnabled: Boolean,
        inFDroid: Boolean,
        ruStoreUnavailable: Boolean = false
    ): ManagedSource {
        val libraryAvailable = libraryEnabled && inLibrary
        val fdroidAvailable = fdroidEnabled && inFDroid
        val fallback = fallbackSource(
            libraryEnabled = libraryEnabled,
            inLibrary = inLibrary,
            fdroidEnabled = fdroidEnabled,
            inFDroid = inFDroid
        )

        if (explicitSource != null) {
            return if (explicitSource == ManagedSource.RUSTORE && ruStoreUnavailable && fallback != null) {
                fallback
            } else {
                explicitSource
            }
        }

        if (selectedSource != null) {
            return if (selectedSource == ManagedSource.RUSTORE && ruStoreUnavailable && managedSource != ManagedSource.RUSTORE && fallback != null) {
                fallback
            } else {
                selectedSource
            }
        }

        if (managedSource != null) {
            return managedSource
        }

        val ruStoreHasLiveHit = inRuStoreSearch && !ruStoreUnavailable

        return when {
            searchSources == SearchSources.WY_STORE && libraryAvailable -> ManagedSource.WY_STORE
            searchSources == SearchSources.FDROID && fdroidAvailable -> ManagedSource.FDROID
            fdroidAvailable && !ruStoreHasLiveHit && !libraryAvailable -> ManagedSource.FDROID
            libraryAvailable && !ruStoreHasLiveHit -> ManagedSource.WY_STORE
            fdroidAvailable && !ruStoreHasLiveHit -> ManagedSource.FDROID
            ruStoreUnavailable && fallback != null -> fallback
            else -> ManagedSource.RUSTORE
        }
    }

    /**
     * Best enabled non-RuStore installable source that carries the package.
     * Prefers Wy Store Library over F-Droid when both carry it.
     */
    fun fallbackSource(
        libraryEnabled: Boolean,
        inLibrary: Boolean,
        fdroidEnabled: Boolean,
        inFDroid: Boolean
    ): ManagedSource? = when {
        libraryEnabled && inLibrary -> ManagedSource.WY_STORE
        fdroidEnabled && inFDroid -> ManagedSource.FDROID
        else -> null
    }

    /**
     * True when [error] is a definitive RuStore not-found / missing-version answer (HTTP 404 or
     * `android_app_ver` missing) that should be recorded in [StoreNotFoundCache].
     */
    fun isRuStoreNotFound(error: Throwable): Boolean {
        if (error is SourceFormatException) {
            if (error.error == SourceError.RUSTORE_NOT_FOUND) return true
            if (error.error != SourceError.RUSTORE_API_REJECTED &&
                error.error != SourceError.RUSTORE_NO_DOWNLOAD_LINK &&
                error.error != SourceError.FORMAT_CHANGED
            ) {
                return false
            }
        }
        val msg = error.message.orEmpty()
        return msg.contains("android_app_ver", ignoreCase = true) ||
            msg.contains("RuStore HTTP 404", ignoreCase = true) ||
            msg.contains("HTTP 404", ignoreCase = true)
    }

    /**
     * True when a RuStore metadata failure should automatically fall back to another enabled
     * installable source (Wy Store Library / F-Droid) instead of enqueueing a doomed RuStore job.
     */
    fun isRuStoreFallbackEligible(error: Throwable): Boolean {
        if (isRuStoreNotFound(error)) return true
        return error is SourceFormatException && error.error in FALLBACK_SOURCE_ERRORS
    }

    /**
     * Resolves a fallback installable source after a RuStore lookup fails with [error].
     */
    fun fallbackAfterRuStoreFailure(
        error: Throwable,
        libraryEnabled: Boolean,
        inLibrary: Boolean,
        fdroidEnabled: Boolean,
        inFDroid: Boolean
    ): ManagedSource? {
        if (!isRuStoreFallbackEligible(error)) return null
        return fallbackSource(
            libraryEnabled = libraryEnabled,
            inLibrary = inLibrary,
            fdroidEnabled = fdroidEnabled,
            inFDroid = inFDroid
        )
    }

    /**
     * Resolves the best human-readable label for [packageName] across the clicked card hint,
     * active catalogues (including localized Wy Store Library cards and F-Droid picks), installed
     * and managed apps, and queue rows, falling back to [packageName] only when no better label
     * is known anywhere.
     */
    fun resolveLabel(
        packageName: String,
        locale: String,
        preferredLabel: String? = null,
        selected: StoreApp? = null,
        searchApps: List<StoreApp> = emptyList(),
        libraryCards: List<LibraryCard> = emptyList(),
        fdroidResults: List<StoreApp> = emptyList(),
        fdroidPicks: List<StoreApp> = emptyList(),
        installed: List<InstalledApp> = emptyList(),
        managed: List<ManagedApp> = emptyList(),
        pendingUpdates: List<PendingUpdate> = emptyList(),
        queueLabel: String? = null
    ): String {
        fun String?.useful(): String? = this?.trim()?.takeIf { it.isNotBlank() && it != packageName }

        preferredLabel.useful()?.let { return it }
        selected?.takeIf { it.packageName == packageName }?.name.useful()?.let { return it }
        searchApps.firstOrNull { it.packageName == packageName }?.name.useful()?.let { return it }
        libraryCards.firstOrNull { it.packageName == packageName }?.let { card ->
            LibraryCatalogPolicy.cardToApp(card, locale).name.useful()?.let { return it }
            card.title.useful()?.let { return it }
        }
        fdroidResults.firstOrNull { it.packageName == packageName }?.name.useful()?.let { return it }
        fdroidPicks.firstOrNull { it.packageName == packageName }?.name.useful()?.let { return it }
        installed.firstOrNull { it.packageName == packageName }?.label.useful()?.let { return it }
        managed.firstOrNull { it.packageName == packageName }?.label.useful()?.let { return it }
        pendingUpdates.firstOrNull { it.packageName == packageName }?.label.useful()?.let { return it }
        queueLabel.useful()?.let { return it }
        return packageName
    }
}
