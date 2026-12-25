package dev.wystore.ui.updates

import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.ui.library.LibraryDateFormatting
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One app updated within the last 24 hours shown in the Updates recent-history dropdown. */
data class RecentUpdateEntry(
    val installedApp: InstalledApp,
    val packageName: String,
    val label: String,
    val versionName: String,
    val updatedAtMillis: Long,
    val source: ManagedSource?,
    val githubRepository: GitHubRepository?
)

/**
 * Pure JVM selection, newest-first sorting, and compact time formatting for the
 * "Updated in the last 24 hours" collapsible section on the Updates screen.
 */
object RecentUpdatesPolicy {

    const val WINDOW_MILLIS: Long = 24L * 60L * 60L * 1000L
    const val MAX_FUTURE_SKEW_MILLIS: Long = 5L * 60L * 1000L

    /**
     * Picks installed apps updated within [WINDOW_MILLIS] of [nowMillis], scoped to accepted
     * ([managed]) apps plus anything installed through Wy Store ([completedMeta] /
     * [selfInstalledApp]), sorted by most recent update timestamp first.
     */
    fun select(
        managed: List<ManagedApp>,
        installed: List<InstalledApp>,
        completedMeta: Map<String, Pair<ManagedSource?, GitHubRepository?>> = emptyMap(),
        selfInstalledApp: InstalledApp? = null,
        nowMillis: Long = System.currentTimeMillis(),
        ownPackageName: String? = null
    ): List<RecentUpdateEntry> {
        val managedByPackage = managed.associateBy { it.packageName }
        val candidates = if (selfInstalledApp != null && installed.none { it.packageName == selfInstalledApp.packageName }) {
            installed + selfInstalledApp
        } else {
            installed
        }
        return candidates.mapNotNull { app ->
            val managedApp = managedByPackage[app.packageName]
            val completed = completedMeta[app.packageName]
            val isSelf = (selfInstalledApp != null && app.packageName == selfInstalledApp.packageName) ||
                (ownPackageName != null && app.packageName == ownPackageName)
            val eligible = managedApp != null || completed != null || isSelf
            if (!eligible) return@mapNotNull null
            val updatedAt = app.lastUpdateTime
            if (updatedAt <= 0L) return@mapNotNull null
            val age = nowMillis - updatedAt
            if (age < -MAX_FUTURE_SKEW_MILLIS || age > WINDOW_MILLIS) return@mapNotNull null
            RecentUpdateEntry(
                installedApp = app,
                packageName = app.packageName,
                label = app.label.ifBlank { managedApp?.label.orEmpty().ifBlank { app.packageName } },
                versionName = app.versionName,
                updatedAtMillis = updatedAt,
                source = managedApp?.source ?: completed?.first,
                githubRepository = managedApp?.githubRepository ?: completed?.second
            )
        }.sortedWith(
            compareByDescending<RecentUpdateEntry> { it.updatedAtMillis }
                .thenBy { it.label.lowercase(Locale.ROOT) }
                .thenBy { it.packageName }
        )
    }

    /**
     * Formats an update timestamp inside the 24-hour window: short time ("01:10") when on the same
     * calendar day as [nowMillis], or compact date + time ("25 дек., 23:59") when yesterday.
     */
    fun formatUpdatedTime(
        timeMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? {
        if (timeMillis <= 0L) return null
        val target = Calendar.getInstance(timeZone, locale).apply { timeInMillis = timeMillis }
        val now = Calendar.getInstance(timeZone, locale).apply { timeInMillis = nowMillis }
        val timeText = DateFormat.getTimeInstance(DateFormat.SHORT, locale).apply {
            this.timeZone = timeZone
        }.format(Date(timeMillis))
        val sameDay = target.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        if (sameDay) return timeText
        val dateText = LibraryDateFormatting.formatCompactDate(
            timeMillis = timeMillis,
            nowMillis = nowMillis,
            locale = locale,
            timeZone = timeZone
        )
        return if (dateText != null) "$dateText, $timeText" else timeText
    }
}
