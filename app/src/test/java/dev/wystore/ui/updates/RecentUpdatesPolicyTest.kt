package dev.wystore.ui.updates

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class RecentUpdatesPolicyTest {

    private val now = 1_798_230_000_000L // arbitrary fixed epoch ms

    private fun installed(
        pkg: String,
        label: String,
        updatedAt: Long,
        version: String = "1.0"
    ) = InstalledApp(
        packageName = pkg,
        label = label,
        versionName = version,
        versionCode = 10L,
        lastUpdateTime = updatedAt,
        source = InstallSource.OTHER,
        signingDigests = setOf("abc")
    )

    private fun managed(pkg: String, label: String, source: ManagedSource = ManagedSource.RUSTORE) =
        ManagedApp(
            packageName = pkg,
            label = label,
            pinnedDigests = setOf("abc"),
            source = source
        )

    @Test
    fun selectsOnlyManagedOrCompletedOrSelfWithin24HoursSortedNewestFirst() {
        val oneHourAgo = now - 1L * 60 * 60 * 1000
        val twoHoursAgo = now - 2L * 60 * 60 * 1000
        val exactBoundary = now - RecentUpdatesPolicy.WINDOW_MILLIS
        val olderThan24h = now - RecentUpdatesPolicy.WINDOW_MILLIS - 1L

        val result = RecentUpdatesPolicy.select(
            managed = listOf(
                managed("pkg.older", "Older"),
                managed("pkg.two", "Two Hours"),
                managed("pkg.boundary", "Boundary"),
                managed("pkg.expired", "Expired"),
                managed("pkg.future", "Future Clock")
            ),
            installed = listOf(
                installed("pkg.boundary", "Boundary", exactBoundary, "1.0"),
                installed("pkg.expired", "Expired", olderThan24h, "1.0"),
                installed("pkg.future", "Future Clock", now + 60L * 60 * 1000, "1.0"),
                installed("pkg.unaccepted", "Play Only", oneHourAgo, "9.9"),
                installed("pkg.two", "Two Hours", twoHoursAgo, "2.0"),
                installed("pkg.completed", "Fresh Install", now - 30 * 60 * 1000, "3.0"),
                installed("pkg.unknown", "Unknown Time", 0L, "1.0")
            ),
            completedMeta = mapOf("pkg.completed" to (ManagedSource.WY_STORE to null)),
            selfInstalledApp = installed("app.wystore", "Wy Store", oneHourAgo, "0.8.2"),
            nowMillis = now,
            ownPackageName = "app.wystore"
        )

        assertEquals(
            listOf("pkg.completed", "app.wystore", "pkg.two", "pkg.boundary"),
            result.map { it.packageName }
        )
        assertEquals(ManagedSource.WY_STORE, result.first().source)
    }

    @Test
    fun excludesUnacceptedThirdPartyAppsEvenWhenUpdatedMinutesAgo() {
        val result = RecentUpdatesPolicy.select(
            managed = listOf(managed("pkg.accepted", "Accepted")),
            installed = listOf(
                installed("pkg.accepted", "Accepted", now - 60_000L),
                installed("pkg.unaccepted", "Unaccepted", now - 10_000L)
            ),
            nowMillis = now
        )

        assertEquals(listOf("pkg.accepted"), result.map { it.packageName })
    }

    @Test
    fun tieBreaksEqualTimestampsAlphabetically() {
        val ts = now - 5_000L
        val result = RecentUpdatesPolicy.select(
            managed = listOf(managed("pkg.b", "Beta"), managed("pkg.a", "Alpha")),
            installed = listOf(
                installed("pkg.b", "Beta", ts),
                installed("pkg.a", "Alpha", ts)
            ),
            nowMillis = now
        )

        assertEquals(listOf("pkg.a", "pkg.b"), result.map { it.packageName })
    }

    @Test
    fun formatUpdatedTimeShowsShortTimeSameDayAndDatePlusTimeYesterday() {
        val tz = TimeZone.getTimeZone("UTC")
        val nowCal = Calendar.getInstance(tz, Locale.US).apply {
            set(2026, Calendar.DECEMBER, 26, 1, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val sameDayCal = Calendar.getInstance(tz, Locale.US).apply {
            set(2026, Calendar.DECEMBER, 26, 1, 10, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val yesterdayCal = Calendar.getInstance(tz, Locale.US).apply {
            set(2026, Calendar.DECEMBER, 25, 23, 59, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val sameDay = RecentUpdatesPolicy.formatUpdatedTime(
            timeMillis = sameDayCal.timeInMillis,
            nowMillis = nowCal.timeInMillis,
            locale = Locale("ru"),
            timeZone = tz
        )
        val yesterday = RecentUpdatesPolicy.formatUpdatedTime(
            timeMillis = yesterdayCal.timeInMillis,
            nowMillis = nowCal.timeInMillis,
            locale = Locale("ru"),
            timeZone = tz
        )

        assertEquals("01:10", sameDay)
        assertNotNull(yesterday)
        assertTrue(yesterday!!.contains("25"))
        assertTrue(yesterday.contains("23:59"))
        assertNull(RecentUpdatesPolicy.formatUpdatedTime(0L, nowCal.timeInMillis))
    }
}
