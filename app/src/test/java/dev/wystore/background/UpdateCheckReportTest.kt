package dev.wystore.background

import dev.wystore.data.CheckProblemReason
import dev.wystore.data.UpdateCheckProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * A check that finishes without saying anything reads as a check that never ran. These pin the
 * payload the ViewModel's observer actually reads.
 */
class UpdateCheckReportTest {

    @Test
    fun progressCarriesTheCountsTheCardDisplays() {
        val data = UpdateCheckReport.progress(checked = 3, total = 12, updates = 1)

        assertEquals(UpdateCheckReport.STATUS_CHECKING, data.getString(UpdateCheckReport.KEY_STATUS))
        assertEquals(3, data.getInt(UpdateCheckReport.KEY_CHECKED, -1))
        assertEquals(12, data.getInt(UpdateCheckReport.KEY_TOTAL, -1))
        assertEquals(1, data.getInt(UpdateCheckReport.KEY_UPDATES, -1))
    }

    @Test
    fun resultCarriesTheLineTheSnackbarShows() {
        val data = UpdateCheckReport.result(
            checked = 12,
            total = 12,
            updates = 2,
            detail = "Checked 12 apps, 2 updates"
        )

        assertEquals(UpdateCheckReport.STATUS_COMPLETE, data.getString(UpdateCheckReport.KEY_STATUS))
        assertEquals("Checked 12 apps, 2 updates", data.getString(UpdateCheckReport.KEY_DETAIL))
        assertEquals(12, data.getInt(UpdateCheckReport.KEY_CHECKED, -1))
        assertEquals(2, data.getInt(UpdateCheckReport.KEY_UPDATES, -1))
    }

    @Test
    fun aQuietLibraryIsReportedAsUpToDate() {
        assertEquals(CheckOutcome.UP_TO_DATE, UpdateCheckReport.outcome(updates = 0, problems = 0))
    }

    @Test
    fun updatesAreReportedWhenNothingWentWrong() {
        assertEquals(CheckOutcome.UPDATES_FOUND, UpdateCheckReport.outcome(updates = 2, problems = 0))
    }

    @Test
    fun unreachableAppsOutrankGoodNews() {
        // Half the library answering says nothing about the half that did not, so "2 updates" on
        // its own would read as a clean bill of health.
        assertEquals(CheckOutcome.PROBLEMS, UpdateCheckReport.outcome(updates = 2, problems = 1))
        assertEquals(CheckOutcome.PROBLEMS, UpdateCheckReport.outcome(updates = 0, problems = 3))
    }

    @Test
    fun declaredSignatureDifferencesAreNotReportedAsCheckProblems() {
        assertFalse(UpdateCheckReport.shouldReportProblem(CheckProblemReason.SIGNATURE_CHANGED))
        assertTrue(UpdateCheckReport.shouldReportProblem(CheckProblemReason.UNREACHABLE))
        assertTrue(UpdateCheckReport.shouldReportProblem(CheckProblemReason.NOT_IN_SOURCE))

        val filtered = UpdateCheckReport.filterReportedProblems(
            listOf(
                UpdateCheckProblem("ru.russianpost.android", "Russian Post", CheckProblemReason.SIGNATURE_CHANGED),
                UpdateCheckProblem("com.example.down", "Down App", CheckProblemReason.UNREACHABLE)
            )
        )
        assertEquals(listOf("com.example.down"), filtered.map { it.packageName })
    }

    @Test
    fun checkSummaryAnnouncerSuppressesStaleTerminalReplayOnStartup() {
        val announcer = CheckSummaryAnnouncer()
        val oldRun1 = UUID.randomUUID()
        val oldRun2 = UUID.randomUUID()

        assertFalse(
            announcer.onSnapshot(
                finishedIds = listOf(oldRun1, oldRun2),
                activeId = null,
                terminalId = oldRun2,
                terminalCancelled = false
            )
        )
        // Reordered replay of an older run from the same startup list must also stay silent.
        assertFalse(
            announcer.onSnapshot(
                finishedIds = listOf(oldRun2, oldRun1),
                activeId = null,
                terminalId = oldRun1,
                terminalCancelled = false
            )
        )
    }

    @Test
    fun checkSummaryAnnouncerAnnouncesCheckObservedActiveOnceAndIgnoresCancelled() {
        val announcer = CheckSummaryAnnouncer()
        val oldRun = UUID.randomUUID()
        val cancelledRun = UUID.randomUUID()
        val newRun = UUID.randomUUID()

        assertFalse(announcer.onSnapshot(listOf(oldRun), null, oldRun, terminalCancelled = false))
        announcer.onManualCheckRequested(cancelledRun)
        assertFalse(announcer.onSnapshot(listOf(oldRun), cancelledRun, null, terminalCancelled = false))
        assertFalse(announcer.onSnapshot(listOf(oldRun, cancelledRun), null, cancelledRun, terminalCancelled = true))

        announcer.onManualCheckRequested(newRun)
        assertFalse(announcer.onSnapshot(listOf(oldRun, cancelledRun), newRun, null, terminalCancelled = false))
        assertTrue(announcer.onSnapshot(listOf(oldRun, cancelledRun, newRun), null, newRun, terminalCancelled = false))
        assertFalse(announcer.onSnapshot(listOf(oldRun, cancelledRun, newRun), null, newRun, terminalCancelled = false))
    }

    @Test
    fun checkSummaryAnnouncerAnnouncesRapidFirstCheckOnFreshInstall() {
        val announcer = CheckSummaryAnnouncer()
        val fastRun = UUID.randomUUID()

        // Fresh install: WorkManager initially emits an empty list.
        assertFalse(announcer.onSnapshot(emptyList(), null, null, terminalCancelled = false))
        announcer.onManualCheckRequested(fastRun)
        assertTrue(announcer.onSnapshot(listOf(fastRun), null, fastRun, terminalCancelled = false))
        assertFalse(announcer.onSnapshot(listOf(fastRun), null, fastRun, terminalCancelled = false))
    }

    @Test
    fun checkSummaryAnnouncerAnnouncesFastRequestedCheckEvenBeforeInitialSnapshot() {
        val announcer = CheckSummaryAnnouncer()
        val fastRun = UUID.randomUUID()

        announcer.onManualCheckRequested(fastRun)
        assertTrue(announcer.onSnapshot(listOf(fastRun), null, fastRun, terminalCancelled = false))
    }
}
