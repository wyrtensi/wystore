package dev.wystore.ui.updates

import dev.wystore.data.CheckProblemReason
import dev.wystore.data.UpdateCheckSummary
import dev.wystore.updates.PreferredInstallMethod

/**
 * Decision logic for the Updates screen hero, intro note, and empty states.
 *
 * Kept out of composables so every transition between checking, ready updates, queued work,
 * all-caught-up, and empty tracked lists is covered by JVM unit tests.
 */
object UpdatesHeroPolicy {

    enum class Headline { READY, WAITING, PROBLEMS, CHECKING, UP_TO_DATE }

    /** Which install-method explanation the Updates screen shows under its hero panel. */
    enum class IntroMode {
        STANDARD,
        SHIZUKU_READY,
        SHIZUKU_FALLBACK,
        ROOT_READY,
        ROOT_FALLBACK
    }

    /**
     * The panel's headline, or null when the panel should not be shown at all.
     *
     * [tracked] is the accepted apps; [checking] is a check that is running now, which still gets
     * its panel because it is the only place that says how far the check has got.
     */
    fun headline(
        tracked: Int,
        ready: Int,
        waiting: Int,
        problems: Int,
        checking: Boolean
    ): Headline? = when {
        ready > 0 -> Headline.READY
        waiting > 0 -> Headline.WAITING
        checking -> Headline.CHECKING
        tracked == 0 -> null
        problems > 0 -> Headline.PROBLEMS
        else -> Headline.UP_TO_DATE
    }

    /**
     * Counts actionable check problems, ignoring stale catalogue-declared signature hints saved by
     * earlier builds.
     */
    fun effectiveProblemCount(summary: UpdateCheckSummary?): Int {
        if (summary == null) return 0
        if (summary.problemApps.isEmpty()) return summary.problems
        return summary.problemApps.count { it.reason != CheckProblemReason.SIGNATURE_CHANGED }
    }

    /** The no-apps empty state is shown when nothing is tracked and nothing is queued or ready. */
    fun showsEmptyState(tracked: Int, pending: Int, waiting: Int): Boolean =
        tracked == 0 && pending == 0 && waiting == 0

    /**
     * Calm all-caught-up state shown below the hero when tracked apps exist and there are no
     * pending updates, active queue items, or running checks.
     */
    fun showsAllCaughtUp(
        tracked: Int,
        pending: Int,
        waiting: Int,
        checking: Boolean
    ): Boolean = tracked > 0 && pending == 0 && waiting == 0 && !checking

    /** Selects the intro note copy matching the active install method and backend readiness. */
    fun introMode(
        preferredInstallMethod: PreferredInstallMethod,
        shizukuReady: Boolean = false,
        rootAvailable: Boolean = false
    ): IntroMode = when (preferredInstallMethod) {
        PreferredInstallMethod.STANDARD -> IntroMode.STANDARD
        PreferredInstallMethod.SHIZUKU ->
            if (shizukuReady) IntroMode.SHIZUKU_READY else IntroMode.SHIZUKU_FALLBACK
        PreferredInstallMethod.ROOT ->
            if (rootAvailable) IntroMode.ROOT_READY else IntroMode.ROOT_FALLBACK
    }
}
