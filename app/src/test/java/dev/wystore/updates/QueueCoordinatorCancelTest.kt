package dev.wystore.updates

import dev.wystore.background.UpdateDownloadWorker
import dev.wystore.data.ManagedSource
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueCoordinatorCancelTest {

    private fun snapshot(
        id: String = "row-1",
        state: QueueState,
        source: ManagedSource = ManagedSource.WY_STORE
    ) = QueueItemSnapshot(
        id = id,
        packageName = "com.contextlogic.wish",
        label = "Wish",
        versionName = "26.1.0",
        versionCode = 260100L,
        source = source,
        state = state,
        priority = QueueOrigin.IMMEDIATE_USER_PRIORITY,
        position = 0,
        downloadedBytes = 4_096L,
        totalBytes = 10_240L
    )

    @Test
    fun cancelDuringDownloadingMarksCanceledFirstStopsTransferClearsFilesAndDiscardsPhantom() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.DOWNLOADING)
        var runnerActive = true
        val events = mutableListOf<String>()

        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = { events += "endHandoff" },
            transitionToCanceled = {
                events += "transitionToCanceled"
                row = row?.copy(state = QueueState.CANCELED)
            },
            cancelTransfer = {
                events += "cancelTransfer"
                // Runner unwinds after one poll once cancelTransfer fires.
            },
            cancelTransferNotification = { events += "cancelNotification" },
            isTransferActive = { runnerActive },
            waitPoll = {
                events += "waitPoll"
                runnerActive = false
            },
            deleteWorkingDir = { events += "deleteWorkingDir" },
            discardIfCanceled = {
                events += "discardIfCanceled"
                if (row?.state == QueueState.CANCELED) {
                    row = null
                    true
                } else {
                    false
                }
            },
            refreshReadyNotification = { events += "refreshReadyNotification" },
            startNext = { events += "startNext" }
        )

        assertTrue(handled)
        assertNull("Canceled row must not stay as a phantom", row)
        assertEquals(
            listOf(
                "endHandoff",
                "transitionToCanceled",
                "cancelTransfer",
                "cancelNotification",
                "waitPoll",
                "discardIfCanceled",
                "deleteWorkingDir",
                "startNext"
            ),
            events
        )
    }

    @Test
    fun cancelDuringPausedClearsPartialFilesImmediatelyWithoutWaitingAndDiscardsRow() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.PAUSED)
        val events = mutableListOf<String>()

        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = { events += "endHandoff" },
            transitionToCanceled = {
                events += "transitionToCanceled"
                row = row?.copy(state = QueueState.CANCELED)
            },
            cancelTransfer = { events += "cancelTransfer" },
            cancelTransferNotification = { events += "cancelNotification" },
            isTransferActive = { false },
            waitPoll = { events += "waitPoll" },
            deleteWorkingDir = { events += "deleteWorkingDir" },
            discardIfCanceled = {
                events += "discardIfCanceled"
                if (row?.state == QueueState.CANCELED) {
                    row = null
                    true
                } else {
                    false
                }
            },
            refreshReadyNotification = { events += "refreshReadyNotification" },
            startNext = { events += "startNext" }
        )

        assertTrue(handled)
        assertNull(row)
        assertFalse("Paused cancel should not poll for a runner", "waitPoll" in events)
        assertTrue("Paused partial files must be deleted", "deleteWorkingDir" in events)
        assertTrue("Canceled row must be discarded", "discardIfCanceled" in events)
    }

    @Test
    fun cancelDuringInstallingIsNoOpReservedForAwaitingInstallRelease() = runTest {
        val row = snapshot(state = QueueState.INSTALLING)
        val events = mutableListOf<String>()

        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = { events += "endHandoff" },
            transitionToCanceled = { events += "transitionToCanceled" },
            cancelTransfer = { events += "cancelTransfer" },
            cancelTransferNotification = { events += "cancelNotification" },
            isTransferActive = { false },
            waitPoll = { events += "waitPoll" },
            deleteWorkingDir = { events += "deleteWorkingDir" },
            discardIfCanceled = {
                events += "discardIfCanceled"
                true
            },
            refreshReadyNotification = { events += "refreshReadyNotification" },
            startNext = { events += "startNext" }
        )

        assertFalse(handled)
        assertTrue(events.isEmpty())
    }

    @Test
    fun cancelDuringReadyRefreshesReadyNotification() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.READY_TO_INSTALL)
        val events = mutableListOf<String>()

        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = { events += "endHandoff" },
            transitionToCanceled = { row = row?.copy(state = QueueState.CANCELED) },
            cancelTransfer = { events += "cancelTransfer" },
            cancelTransferNotification = { events += "cancelNotification" },
            isTransferActive = { false },
            waitPoll = { events += "waitPoll" },
            deleteWorkingDir = { events += "deleteWorkingDir" },
            discardIfCanceled = {
                if (row?.state == QueueState.CANCELED) {
                    row = null
                    true
                } else {
                    false
                }
            },
            refreshReadyNotification = { events += "refreshReadyNotification" },
            startNext = { events += "startNext" }
        )

        assertTrue(handled)
        assertNull(row)
        assertTrue("refreshReadyNotification" in events)
    }

    @Test
    fun rapidRestartDuringCancelUnwindPreservesRestartedRowAndWorkingDir() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.DOWNLOADING)
        var runnerActive = true
        var deletedWorkingDir = false

        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = {},
            transitionToCanceled = { row = row?.copy(state = QueueState.CANCELED) },
            cancelTransfer = {},
            cancelTransferNotification = {},
            isTransferActive = { runnerActive },
            waitPoll = {
                runnerActive = false
                // User immediately tapped Install again while previous worker unwound.
                row = row?.copy(state = QueueState.AVAILABLE)
            },
            deleteWorkingDir = { deletedWorkingDir = true },
            discardIfCanceled = {
                if (row?.state == QueueState.CANCELED) {
                    row = null
                    true
                } else {
                    false
                }
            },
            refreshReadyNotification = {},
            startNext = {}
        )

        assertTrue(handled)
        assertEquals(QueueState.AVAILABLE, row?.state)
        assertFalse("Must not wipe download_<id> after a rapid re-tap restarted the row", deletedWorkingDir)
    }

    @Test
    fun slowUnwindDefersRowAndFileCleanupToWorkerSettleStopped() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.DOWNLOADING)
        val events = mutableListOf<String>()

        // Runner stays active past maxUnwindPolls: cancelRow must NOT delete DB row or working dir yet.
        val handled = QueueCoordinator.cancelRow(
            id = "row-1",
            getById = { row },
            endHandoff = { events += "endHandoff" },
            transitionToCanceled = {
                events += "transitionToCanceled"
                row = row?.copy(state = QueueState.CANCELED)
            },
            cancelTransfer = { events += "cancelTransfer" },
            cancelTransferNotification = { events += "cancelNotification" },
            isTransferActive = { true },
            waitPoll = { events += "waitPoll" },
            deleteWorkingDir = { events += "deleteWorkingDir" },
            discardIfCanceled = {
                events += "discardIfCanceled"
                row = null
                true
            },
            refreshReadyNotification = {},
            startNext = { events += "startNext" },
            maxUnwindPolls = 2
        )

        assertTrue(handled)
        assertEquals(QueueState.CANCELED, row?.state)
        assertFalse("Must not delete working dir while worker is still active", "deleteWorkingDir" in events)
        assertFalse("Must not discard row while worker is still active", "discardIfCanceled" in events)

        // When the slow worker finally unwinds, settleStopped deletes files and discards the CANCELED row.
        val settleEvents = mutableListOf<String>()
        UpdateDownloadWorker.settleStoppedWith(
            lookupState = { Result.success(row?.state) },
            releaseInterrupted = { settleEvents += "release" },
            deleteWorkingDir = { settleEvents += "deleteWorkingDir" },
            discardIfCanceled = {
                settleEvents += "discardIfCanceled"
                if (row?.state == QueueState.CANCELED) row = null
            }
        )

        assertNull("Slow-unwinding worker must clean up the CANCELED row", row)
        assertEquals(listOf("deleteWorkingDir", "discardIfCanceled"), settleEvents)
    }

    @Test
    fun settleStoppedDeletesOrphanedFilesWhenRowAlreadyDeletedAndPreservesFilesOnLookupError() = runTest {
        var deletedWhenNull = false
        UpdateDownloadWorker.settleStoppedWith(
            lookupState = { Result.success(null) },
            releaseInterrupted = { error("should not release") },
            deleteWorkingDir = { deletedWhenNull = true },
            discardIfCanceled = { error("should not discard") }
        )
        assertTrue("Deleted row must still clean up orphaned download_<id> files", deletedWhenNull)

        var deletedOnFailure = false
        UpdateDownloadWorker.settleStoppedWith(
            lookupState = { Result.failure(IllegalStateException("db read failed")) },
            releaseInterrupted = { error("should not release") },
            deleteWorkingDir = { deletedOnFailure = true },
            discardIfCanceled = { error("should not discard") }
        )
        assertFalse("Transient DB lookup failure must not wipe partial files", deletedOnFailure)
    }
}
