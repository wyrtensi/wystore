package dev.wystore.background

import androidx.work.Data
import androidx.work.workDataOf
import dev.wystore.data.CheckProblemReason
import dev.wystore.data.UpdateCheckProblem
import java.util.UUID

/** How a finished check should be summed up in one line. */
enum class CheckOutcome {
    UP_TO_DATE,
    UPDATES_FOUND,
    PROBLEMS
}

/**
 * What a check tells the screen it was started from.
 *
 * The worker used to publish nothing at all: no progress while it ran, and a bare
 * Result.success() when it finished. The ViewModel reads "detail" out of progress and then out of
 * output data, found neither, and so a manual check ended by silently removing its own progress
 * card - pressing "check" looked like pressing nothing.
 */
object UpdateCheckReport {

    const val KEY_STATUS = "status"
    const val KEY_DETAIL = "detail"
    const val KEY_CHECKED = "checked"
    const val KEY_TOTAL = "total"
    const val KEY_UPDATES = "updates"

    const val STATUS_CHECKING = "CHECKING"
    const val STATUS_COMPLETE = "COMPLETE"

    fun progress(checked: Int, total: Int, updates: Int, detail: String? = null): Data =
        workDataOf(
            KEY_STATUS to STATUS_CHECKING,
            KEY_CHECKED to checked,
            KEY_TOTAL to total,
            KEY_UPDATES to updates,
            KEY_DETAIL to detail
        )

    fun result(checked: Int, total: Int, updates: Int, detail: String): Data =
        workDataOf(
            KEY_STATUS to STATUS_COMPLETE,
            KEY_CHECKED to checked,
            KEY_TOTAL to total,
            KEY_UPDATES to updates,
            KEY_DETAIL to detail
        )

    /**
     * Problems come first: an update found in the half of the library that answered says nothing
     * about the half that did not, and reporting only the good half reads as a clean bill.
     */
    fun outcome(updates: Int, problems: Int): CheckOutcome = when {
        problems > 0 -> CheckOutcome.PROBLEMS
        updates > 0 -> CheckOutcome.UPDATES_FOUND
        else -> CheckOutcome.UP_TO_DATE
    }

    /**
     * Catalogue-declared signature differences are not check failures: sources manage their own
     * signing metadata, and actual installability is only determined from the downloaded APK.
     */
    fun shouldReportProblem(reason: CheckProblemReason): Boolean =
        reason != CheckProblemReason.SIGNATURE_CHANGED

    fun filterReportedProblems(problems: List<UpdateCheckProblem>): List<UpdateCheckProblem> =
        problems.filter { shouldReportProblem(it.reason) }
}

/**
 * Decides whether a terminal manual-check WorkInfo emission should surface as a snackbar.
 *
 * WorkManager replays finished unique work immediately when a new ViewModel starts after process
 * death or an app update. Announcing that historical check ("Checked 65 - 8 updates") long after
 * those updates were installed makes it look like a new check just found phantom updates. Only a
 * non-cancelled run observed active in this session or explicitly enqueued via
 * [onManualCheckRequested] is announced once on completion.
 */
class CheckSummaryAnnouncer {
    private var initialized = false
    private val seenTerminalIds = mutableSetOf<UUID>()
    private val requestedIds = mutableSetOf<UUID>()
    private val activeIds = mutableSetOf<UUID>()

    fun onManualCheckRequested(workId: UUID) {
        requestedIds += workId
    }

    /**
     * Evaluates one emission of `getWorkInfosForUniqueWorkLiveData`.
     *
     * @param finishedIds all finished WorkInfo IDs present in the snapshot (seeded on startup so
     *   unordered historical rows can never be announced later).
     * @param activeId the currently running/enqueued WorkInfo ID, if any.
     * @param terminalId the selected finished WorkInfo ID when [activeId] is null.
     * @param terminalCancelled true when [terminalId] ended in `WorkInfo.State.CANCELLED`.
     */
    fun onSnapshot(
        finishedIds: Collection<UUID>,
        activeId: UUID?,
        terminalId: UUID?,
        terminalCancelled: Boolean
    ): Boolean {
        if (!initialized) {
            initialized = true
            if (activeId != null) {
                seenTerminalIds += finishedIds
                activeIds += activeId
                return false
            }
            if (terminalId != null && !terminalCancelled && requestedIds.remove(terminalId)) {
                seenTerminalIds += finishedIds
                seenTerminalIds += terminalId
                return true
            }
            seenTerminalIds += finishedIds
            terminalId?.let { seenTerminalIds += it }
            return false
        }
        if (activeId != null) {
            activeIds += activeId
            return false
        }
        if (terminalId == null) return false
        if (terminalCancelled) {
            seenTerminalIds += terminalId
            activeIds.remove(terminalId)
            requestedIds.remove(terminalId)
            return false
        }
        if (!seenTerminalIds.add(terminalId)) return false
        val sawActive = activeIds.remove(terminalId)
        val wasRequested = requestedIds.remove(terminalId)
        return sawActive || wasRequested
    }
}
