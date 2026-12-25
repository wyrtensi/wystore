package dev.wystore.updates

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
                if (row?.state == QueueState.CANCELED) row = null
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
                "deleteWorkingDir",
                "discardIfCanceled",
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
                if (row?.state == QueueState.CANCELED) row = null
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
            discardIfCanceled = { events += "discardIfCanceled" },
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
            discardIfCanceled = { if (row?.state == QueueState.CANCELED) row = null },
            refreshReadyNotification = { events += "refreshReadyNotification" },
            startNext = { events += "startNext" }
        )

        assertTrue(handled)
        assertNull(row)
        assertTrue("refreshReadyNotification" in events)
    }

    @Test
    fun rapidRestartDuringCancelUnwindPreservesRestartedRow() = runTest {
        var row: QueueItemSnapshot? = snapshot(state = QueueState.DOWNLOADING)
        var runnerActive = true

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
            deleteWorkingDir = {},
            discardIfCanceled = {
                if (row?.state == QueueState.CANCELED) row = null
            },
            refreshReadyNotification = {},
            startNext = {}
        )

        assertTrue(handled)
        assertEquals(QueueState.AVAILABLE, row?.state)
    }
}
