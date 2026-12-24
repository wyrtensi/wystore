package dev.wystore.updates

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueOriginTest {

    /** Rows a check created carry the background priority; nobody asked for those individually. */
    @Test
    fun aRowFoundByACheckIsNotAUserRequest() {
        assertFalse(QueueOrigin.isUserRequested(0))
    }

    /**
     * A tap on "hand updates to Wy Store" or "reinstall" enqueues at the user priority, and that is
     * what tells the verifier to let the version already installed through: installing it is the
     * point, because the install is what moves the installer of record.
     */
    @Test
    fun aRowSomebodyAskedForIsRecognised() {
        assertTrue(QueueOrigin.isUserRequested(QueueOrigin.USER_REQUESTED_PRIORITY))
        assertTrue(QueueOrigin.isUserRequested(QueueOrigin.USER_REQUESTED_PRIORITY + 5))
    }

    /**
     * Not fetching an excluded app when the check finds it only holds until the queue passes the
     * turn to itself: the row waits at AVAILABLE, and any other update finishing hands it the slot.
     */
    @Test
    fun anAppExcludedFromAutoUpdatesIsSteppedOverWhenTheQueueStartsItself() {
        assertFalse(
            QueueOrigin.mayStartUnattended(priority = 0, autoUpdateEnabledForApp = false)
        )
        assertTrue(
            QueueOrigin.mayStartUnattended(priority = 0, autoUpdateEnabledForApp = true)
        )
    }

    /**
     * Pressing "check" on one app's row asks for the answer, not for the download. The row it
     * produces is kept - the sweep for excluded apps steps around it - and still never started on
     * its own, which is the whole difference between the two levels.
     */
    @Test
    fun aRowTheUserAskedToSeeIsKeptButNotStarted() {
        assertTrue(QueueOrigin.isUserVisible(QueueOrigin.USER_VISIBLE_PRIORITY))
        assertFalse(QueueOrigin.isUserRequested(QueueOrigin.USER_VISIBLE_PRIORITY))
        assertFalse(
            QueueOrigin.mayStartUnattended(
                priority = QueueOrigin.USER_VISIBLE_PRIORITY,
                autoUpdateEnabledForApp = false
            )
        )
        // ...and a row nobody asked about at all is not kept either.
        assertFalse(QueueOrigin.isUserVisible(0))
        assertTrue(QueueOrigin.isUserVisible(QueueOrigin.USER_REQUESTED_PRIORITY))
    }

    /** The switch is about what happens unasked, and pressing "install" is asking. */
    @Test
    fun aRowSomebodyAskedForStartsWhateverTheSwitchSays() {
        assertTrue(
            QueueOrigin.mayStartUnattended(
                priority = QueueOrigin.USER_REQUESTED_PRIORITY,
                autoUpdateEnabledForApp = false
            )
        )
    }

    @Test
    fun immediateUserPriorityIsDistinctFromBatchUserPriority() {
        assertTrue(QueueOrigin.IMMEDIATE_USER_PRIORITY > QueueOrigin.USER_REQUESTED_PRIORITY)
        assertTrue(QueueOrigin.isImmediateUserRequest(QueueOrigin.IMMEDIATE_USER_PRIORITY))
        assertTrue(QueueOrigin.isUserRequested(QueueOrigin.IMMEDIATE_USER_PRIORITY))
        assertTrue(QueueOrigin.isUserVisible(QueueOrigin.IMMEDIATE_USER_PRIORITY))
        assertFalse(QueueOrigin.isImmediateUserRequest(QueueOrigin.USER_REQUESTED_PRIORITY))
        assertFalse(QueueOrigin.isImmediateUserRequest(QueueOrigin.USER_VISIBLE_PRIORITY))
        assertFalse(QueueOrigin.isImmediateUserRequest(0))
    }

    @Test
    fun backingOffRowYieldsOnlyToHigherPriorityWaitingUserRow() {
        assertTrue(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "bg",
                failedPriority = 0,
                waitingId = "user",
                waitingPriority = QueueOrigin.USER_REQUESTED_PRIORITY
            )
        )
        assertTrue(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "batch",
                failedPriority = QueueOrigin.USER_REQUESTED_PRIORITY,
                waitingId = "immediate",
                waitingPriority = QueueOrigin.IMMEDIATE_USER_PRIORITY
            )
        )
        assertFalse(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "bg",
                failedPriority = 0,
                waitingId = "other-bg",
                waitingPriority = QueueOrigin.USER_VISIBLE_PRIORITY
            )
        )
        assertFalse(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "same",
                failedPriority = 0,
                waitingId = "same",
                waitingPriority = QueueOrigin.IMMEDIATE_USER_PRIORITY
            )
        )
        assertFalse(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "user-a",
                failedPriority = QueueOrigin.USER_REQUESTED_PRIORITY,
                waitingId = "user-b",
                waitingPriority = QueueOrigin.USER_REQUESTED_PRIORITY
            )
        )
        assertFalse(
            QueueOrigin.shouldYieldBackoffToWaiting(
                failedId = "bg",
                failedPriority = 0,
                waitingId = null,
                waitingPriority = null
            )
        )
    }
}
