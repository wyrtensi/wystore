package dev.wystore.background

import dev.wystore.background.RunnerStopPolicy.Outcome
import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunnerStopPolicyTest {

    @Test
    fun rowStoppedByNobodyGoesBackInLine() {
        // The system stopped the job: nobody relabelled the row first.
        assertEquals(Outcome.RELEASE, RunnerStopPolicy.onStopped(QueueState.DOWNLOADING))
        assertEquals(Outcome.RELEASE, RunnerStopPolicy.onStopped(QueueState.VERIFYING))
        assertEquals(Outcome.RELEASE, RunnerStopPolicy.onStopped(QueueState.CHECKING))
    }

    @Test
    fun cancelledOrSkippedRowLosesItsFiles() {
        assertEquals(Outcome.DELETE_FILES, RunnerStopPolicy.onStopped(QueueState.CANCELED))
        assertEquals(Outcome.DELETE_FILES, RunnerStopPolicy.onStopped(QueueState.SKIPPED))
    }

    @Test
    fun pausedRowKeepsEverything() {
        assertEquals(Outcome.NOTHING, RunnerStopPolicy.onStopped(QueueState.PAUSED))
        assertEquals(Outcome.NOTHING, RunnerStopPolicy.onStopped(null))
    }

    @Test
    fun lateRunnerFailureIsIgnoredOnceRowMovedAwayFromTransfer() {
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(null))
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.CANCELED))
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.PAUSED))
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.SKIPPED))
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.INSTALLED))
        assertTrue(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.OFFER_NEXT))

        assertFalse(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.DOWNLOADING))
        assertFalse(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.AVAILABLE))
        assertFalse(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.CHECKING))
        assertFalse(RunnerStopPolicy.shouldIgnoreTransferFailure(QueueState.VERIFYING))
    }
}
