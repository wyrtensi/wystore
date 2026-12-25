package dev.wystore.ui.details

import dev.wystore.data.ManagedSource

/**
 * Immediate lightweight preview shown the instant a user taps an app icon or row, before the
 * remote store page finishes loading.
 */
data class DetailsLoadingPreview(
    val packageName: String,
    val label: String,
    val iconUrl: String? = null,
    val source: ManagedSource = ManagedSource.RUSTORE,
    val error: String? = null
)

/**
 * Pure decision logic for resolving instant card-loading previews and deciding whether to keep
 * the currently open details page visible during an in-place source switch.
 */
object DetailsLoadingPolicy {

    /**
     * Picks the best human-readable title already known locally so the loading card never shows
     * a raw package ID when an app name is already on screen.
     */
    fun resolveLabel(packageName: String, vararg candidates: String?): String =
        candidates.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }
            ?: packageName

    /** Picks the first non-blank icon URL already cached in memory. */
    fun resolveIconUrl(vararg candidates: String?): String? =
        candidates.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }

    /**
     * When the user switches source chips inside an already-open card for the same package, keep
     * the existing card visible with an inline loading indicator instead of replacing it with a
     * skeleton screen. For any different package, show the instant loading card immediately.
     */
    fun shouldKeepSelectedWhileSwitching(
        currentSelectedPackage: String?,
        targetPackage: String
    ): Boolean = currentSelectedPackage != null && currentSelectedPackage == targetPackage
}
