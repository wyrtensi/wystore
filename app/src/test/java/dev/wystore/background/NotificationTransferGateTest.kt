package dev.wystore.background

import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTransferGateTest {

    @Test
    fun laggingProgressAfterCancelIsRejected() {
        val gate = NotificationTransferGate()
        val gen = gate.begin("row-1")
        assertTrue(gate.canPublish("row-1", QueueState.DOWNLOADING, gen))

        assertTrue(gate.end("row-1", gen))
        assertNull(gate.currentOwner())
        assertFalse(gate.canPublish("row-1", QueueState.DOWNLOADING, gen))
    }

    @Test
    fun staleWorkerFinallyCannotCancelNewerTransfer() {
        val gate = NotificationTransferGate()
        val genA = gate.begin("row-a")
        val genB = gate.begin("row-b")

        // Stale progress from row-a is dropped.
        assertFalse(gate.canPublish("row-a", QueueState.DOWNLOADING, genA))
        assertTrue(gate.canPublish("row-b", QueueState.DOWNLOADING, genB))

        // Stale cleanup from row-a must NOT cancel row-b's notification.
        assertFalse(gate.end("row-a", genA))
        assertTrue(gate.canPublish("row-b", QueueState.DOWNLOADING, genB))

        // Canceling by queueId for a non-active row also leaves row-b alone.
        assertFalse(gate.end(queueId = "row-a", generation = null))
        assertTrue(gate.canPublish("row-b", QueueState.DOWNLOADING, genB))

        // Active owner can cleanly end its own transfer.
        assertTrue(gate.end("row-b", genB))
        assertNull(gate.currentOwner())
    }

    @Test
    fun nonDownloadingStatesNeverPublishTransferProgress() {
        val gate = NotificationTransferGate()
        val gen = gate.begin("row-1")

        for (state in listOf(
            QueueState.AVAILABLE,
            QueueState.PAUSED,
            QueueState.VERIFYING,
            QueueState.READY_TO_INSTALL,
            QueueState.INSTALLING,
            QueueState.INSTALLED,
            QueueState.FAILED,
            QueueState.CANCELED
        )) {
            assertFalse("state $state must not post progress", gate.canPublish("row-1", state, gen))
            assertFalse("state $state must not post progress without gen", gate.canPublish("row-1", state, null))
        }
    }

    @Test
    fun unTrackedLegacyCallWorksWhenIdleOrMatchingOwner() {
        val gate = NotificationTransferGate()
        assertTrue(gate.canPublish("row-1", QueueState.DOWNLOADING, null))

        gate.begin("row-2")
        assertFalse(gate.canPublish("row-1", QueueState.DOWNLOADING, null))
        assertTrue(gate.canPublish("row-2", QueueState.DOWNLOADING, null))
    }
}
