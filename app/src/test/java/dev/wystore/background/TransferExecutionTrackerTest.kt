package dev.wystore.background

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferExecutionTrackerTest {

    @After
    fun tearDown() {
        TransferExecutionTracker.clearForTests()
    }

    @Test
    fun tracksLifecycleByUniqueToken() {
        assertFalse(TransferExecutionTracker.isActive("row-1"))
        val token = TransferExecutionTracker.begin("row-1")
        assertTrue(TransferExecutionTracker.isActive("row-1"))
        assertTrue("row-1" in TransferExecutionTracker.activeIds())

        // Ending with a wrong token does not release the active execution.
        TransferExecutionTracker.end("row-1", token + 999L)
        assertTrue(TransferExecutionTracker.isActive("row-1"))

        TransferExecutionTracker.end("row-1", token)
        assertFalse(TransferExecutionTracker.isActive("row-1"))
    }

    @Test
    fun overlappingTokensOnSameRowStayActiveUntilAllEnd() {
        val first = TransferExecutionTracker.begin("row-1")
        val second = TransferExecutionTracker.begin("row-1")
        assertTrue(TransferExecutionTracker.isActive("row-1"))

        TransferExecutionTracker.end("row-1", first)
        assertTrue(TransferExecutionTracker.isActive("row-1"))

        TransferExecutionTracker.end("row-1", second)
        assertFalse(TransferExecutionTracker.isActive("row-1"))
    }
}
