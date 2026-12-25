package dev.wystore.ui.components

import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.ui.components.OperationProgressActionPolicy.CancelTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationProgressActionPolicyTest {

    private fun item(
        status: InstallQueueStatus,
        awaitingConfirmation: Boolean = false
    ) = InstallQueueItem(
        id = "row-1",
        packageName = "com.example.app",
        label = "Example",
        status = status,
        awaitingConfirmation = awaitingConfirmation
    )

    @Test
    fun activeAndPausedTransferStatesRouteCancelToDownloadHandler() {
        val downloadStates = listOf(
            InstallQueueStatus.DOWNLOADING,
            InstallQueueStatus.PAUSED,
            InstallQueueStatus.QUEUED,
            InstallQueueStatus.RESOLVING,
            InstallQueueStatus.VERIFYING
        )
        for (status in downloadStates) {
            assertEquals(
                "Expected DOWNLOAD cancel target for $status",
                CancelTarget.DOWNLOAD,
                OperationProgressActionPolicy.cancelTarget(item(status))
            )
        }
    }

    @Test
    fun awaitingConfirmationRoutesCancelStrictlyToInstallHandler() {
        val awaiting = item(InstallQueueStatus.INSTALLING, awaitingConfirmation = true)
        assertEquals(CancelTarget.AWAITING_INSTALL, OperationProgressActionPolicy.cancelTarget(awaiting))
        assertFalse(OperationProgressActionPolicy.showsPause(awaiting))
    }

    @Test
    fun nonCancellableStatesExposeNoTransferCancelAction() {
        val states = listOf(
            InstallQueueStatus.INSTALLING,
            InstallQueueStatus.READY,
            InstallQueueStatus.COMPLETE,
            InstallQueueStatus.CANCELED,
            InstallQueueStatus.FAILED
        )
        for (status in states) {
            assertEquals(
                "Expected NONE cancel target for $status",
                CancelTarget.NONE,
                OperationProgressActionPolicy.cancelTarget(item(status))
            )
        }
    }

    @Test
    fun pauseIsOfferedOnlyWhileDownloading() {
        assertTrue(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.DOWNLOADING)))
        assertFalse(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.PAUSED)))
        assertFalse(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.QUEUED)))
        assertFalse(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.RESOLVING)))
        assertFalse(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.VERIFYING)))
        assertFalse(OperationProgressActionPolicy.showsPause(item(InstallQueueStatus.INSTALLING, awaitingConfirmation = true)))
    }
}
