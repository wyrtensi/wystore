package dev.wystore.ui.library

import dev.wystore.BuildConfig
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp

/**
 * Pure summary and selection helper for bulk adoption (Issue #22).
 *
 * Before starting a multi-app adoption run, the UI presents one clear confirmation explaining
 * Google Play auto-update conflicts and Android < 14 in-place tracking so users are never caught
 * off guard by repetitive per-app prompts.
 */
object BulkAdoptionSummaryPolicy {

    const val ANDROID_14_API = 34

    data class Summary(
        val nonGooglePlayApps: List<InstalledApp>,
        val googlePlayApps: List<InstalledApp>,
        val isPreAndroid14: Boolean
    ) {
        val totalSelected: Int get() = nonGooglePlayApps.size + googlePlayApps.size
        val hasGooglePlayApps: Boolean get() = googlePlayApps.isNotEmpty()

        /**
         * Skip Google Play apps by default whenever non-Play apps are also selected, so bulk
         * adoption does not conflict with Google Play auto-updates unintentionally. When the user
         * intentionally selected only Google Play apps, default to keeping them checked.
         */
        val defaultIncludeGooglePlay: Boolean
            get() = nonGooglePlayApps.isEmpty() && googlePlayApps.isNotEmpty()

        fun effectiveSelection(includeGooglePlay: Boolean): List<InstalledApp> =
            if (includeGooglePlay) nonGooglePlayApps + googlePlayApps else nonGooglePlayApps
    }

    fun summarize(
        selectedApps: List<InstalledApp>,
        sdkInt: Int,
        selfPackageName: String = BuildConfig.APPLICATION_ID
    ): Summary {
        val eligible = selectedApps
            .filterNot { it.packageName == selfPackageName }
            .distinctBy { it.packageName }
        val (googlePlay, nonGooglePlay) = eligible.partition { it.source == InstallSource.GOOGLE_PLAY }
        return Summary(
            nonGooglePlayApps = nonGooglePlay,
            googlePlayApps = googlePlay,
            isPreAndroid14 = sdkInt < ANDROID_14_API
        )
    }
}
