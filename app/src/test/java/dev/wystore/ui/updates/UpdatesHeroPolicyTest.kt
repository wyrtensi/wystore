package dev.wystore.ui.updates

import dev.wystore.data.CheckProblemReason
import dev.wystore.data.UpdateCheckProblem
import dev.wystore.data.UpdateCheckSummary
import dev.wystore.ui.updates.UpdatesHeroPolicy.Headline
import dev.wystore.ui.updates.UpdatesHeroPolicy.IntroMode
import dev.wystore.updates.PreferredInstallMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesHeroPolicyTest {

    private fun headline(
        tracked: Int = 0, ready: Int = 0, waiting: Int = 0, problems: Int = 0, checking: Boolean = false
    ) = UpdatesHeroPolicy.headline(tracked, ready, waiting, problems, checking)

    @Test
    fun noAcceptedAppsMeansNoPanelEvenAfterACheckOfOne() {
        assertNull(headline(tracked = 0, problems = 0))
        assertNull(headline(tracked = 0, problems = 2))
    }

    @Test
    fun upToDateNeedsSomethingToBeUpToDate() {
        assertEquals(Headline.UP_TO_DATE, headline(tracked = 3))
    }

    @Test
    fun readyAndWaitingOutrankEverythingElse() {
        assertEquals(Headline.READY, headline(tracked = 3, ready = 1, waiting = 2, problems = 1, checking = true))
        assertEquals(Headline.WAITING, headline(tracked = 3, waiting = 2, problems = 1, checking = true))
        assertEquals(Headline.READY, headline(tracked = 0, ready = 1))
    }

    @Test
    fun aRunningCheckKeepsThePanelAndBeatsProblemsOfTheLastOne() {
        assertEquals(Headline.CHECKING, headline(tracked = 3, problems = 1, checking = true))
        assertEquals(Headline.CHECKING, headline(tracked = 0, checking = true))
    }

    @Test
    fun problemsAreReportedWhenNothingIsHappening() {
        assertEquals(Headline.PROBLEMS, headline(tracked = 3, problems = 2))
    }

    @Test
    fun emptyStateOnlyWhenThereIsNothingToList() {
        assertTrue(UpdatesHeroPolicy.showsEmptyState(tracked = 0, pending = 0, waiting = 0))
        assertFalse(UpdatesHeroPolicy.showsEmptyState(tracked = 1, pending = 0, waiting = 0))
        assertFalse(UpdatesHeroPolicy.showsEmptyState(tracked = 0, pending = 1, waiting = 0))
        assertFalse(UpdatesHeroPolicy.showsEmptyState(tracked = 0, pending = 0, waiting = 1))
    }

    @Test
    fun allCaughtUpShownOnlyWhenTrackedAppsHaveNoActiveWork() {
        assertTrue(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 5, pending = 0, waiting = 0, checking = false))
        assertFalse(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 0, pending = 0, waiting = 0, checking = false))
        assertFalse(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 5, pending = 1, waiting = 0, checking = false))
        assertFalse(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 5, pending = 0, waiting = 1, checking = false))
        assertFalse(UpdatesHeroPolicy.showsAllCaughtUp(tracked = 5, pending = 0, waiting = 0, checking = true))
    }

    @Test
    fun introModeReflectsInstallMethodAndLiveReadiness() {
        assertEquals(IntroMode.STANDARD, UpdatesHeroPolicy.introMode(PreferredInstallMethod.STANDARD))
        assertEquals(
            IntroMode.SHIZUKU_READY,
            UpdatesHeroPolicy.introMode(PreferredInstallMethod.SHIZUKU, shizukuReady = true)
        )
        assertEquals(
            IntroMode.SHIZUKU_FALLBACK,
            UpdatesHeroPolicy.introMode(PreferredInstallMethod.SHIZUKU, shizukuReady = false)
        )
        assertEquals(
            IntroMode.ROOT_READY,
            UpdatesHeroPolicy.introMode(PreferredInstallMethod.ROOT, rootAvailable = true)
        )
        assertEquals(
            IntroMode.ROOT_FALLBACK,
            UpdatesHeroPolicy.introMode(PreferredInstallMethod.ROOT, rootAvailable = false)
        )
    }

    @Test
    fun effectiveProblemCountIgnoresStaleSignatureChangedEntries() {
        val summary = UpdateCheckSummary(
            finishedAt = 1L,
            checked = 3,
            total = 3,
            updates = 0,
            problems = 2,
            manual = true,
            problemApps = listOf(
                UpdateCheckProblem("com.example.one", "One", CheckProblemReason.SIGNATURE_CHANGED),
                UpdateCheckProblem("com.example.two", "Two", CheckProblemReason.UNREACHABLE)
            )
        )
        assertEquals(1, UpdatesHeroPolicy.effectiveProblemCount(summary))
        assertEquals(0, UpdatesHeroPolicy.effectiveProblemCount(null))
    }
}
