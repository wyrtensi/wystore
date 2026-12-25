package dev.wystore

import dev.wystore.updates.InstallMode
import dev.wystore.updates.PreferredInstallMethod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How "update all" walks its list.
 *
 * Installing needs Android's confirmation dialog one app at a time, so the batch has to know when
 * the current one is finished before offering the next. The first attempt hooked the Activity's
 * install callback, which never fires for session installs — those report to a BroadcastReceiver —
 * so the batch stopped after the first app. It follows the queue instead.
 */
class InstallBatchPolicyTest {

    @Test
    fun anInstallThatIsStillOnScreenIsNotSettled() {
        assertFalse(
            InstallBatchPolicy.isSettled(listOf(InstallQueueStatus.INSTALLING), handedOver = true)
        )
        // Downloaded and waiting for the dialog to appear: the handover has not happened yet.
        assertFalse(
            InstallBatchPolicy.isSettled(listOf(InstallQueueStatus.READY), handedOver = false)
        )
    }

    @Test
    fun anInstallThatEndedOneWayOrAnotherIsSettled() {
        assertTrue(
            InstallBatchPolicy.isSettled(listOf(InstallQueueStatus.COMPLETE), handedOver = true)
        )
        assertTrue(
            InstallBatchPolicy.isSettled(listOf(InstallQueueStatus.FAILED), handedOver = false)
        )
        assertTrue(InstallBatchPolicy.isSettled(emptyList(), handedOver = false))
    }

    @Test
    fun aDeclinedInstallCountsAsAnAnswer() {
        // Declining puts the row back to "downloaded, waiting", which is indistinguishable from the
        // state it was in before the dialog appeared. The handover is what tells them apart.
        assertTrue(
            InstallBatchPolicy.isSettled(listOf(InstallQueueStatus.READY), handedOver = true)
        )
    }

    @Test
    fun theHandoverIsTheMomentAndroidTakesTheApk() {
        assertTrue(InstallBatchPolicy.isHandedOver(listOf(InstallQueueStatus.INSTALLING)))
        assertFalse(InstallBatchPolicy.isHandedOver(listOf(InstallQueueStatus.READY)))
    }

    @Test
    fun theBatchTakesTheNextAppThatIsStillWaitingToBeInstalled() {
        val remaining = listOf("a.pkg", "b.pkg", "c.pkg")

        assertEquals("b.pkg", InstallBatchPolicy.next(remaining, setOf("b.pkg", "c.pkg")))
    }

    @Test
    fun anAppThatIsNoLongerWaitingIsSkippedRatherThanStallingTheBatch() {
        // "a.pkg" was installed from its own card while the batch was running.
        val remaining = listOf("a.pkg", "b.pkg")

        assertEquals("b.pkg", InstallBatchPolicy.next(remaining, setOf("b.pkg")))
        // "a.pkg" is dropped along with it: it is behind the one being taken, not ahead of it.
        assertEquals(emptyList<String>(), InstallBatchPolicy.remainingAfter(remaining, "b.pkg"))
    }

    @Test
    fun nothingLeftToInstallEndsTheBatch() {
        assertNull(InstallBatchPolicy.next(listOf("a.pkg"), emptySet()))
        assertNull(InstallBatchPolicy.next(emptyList(), setOf("a.pkg")))
        assertEquals(emptyList<String>(), InstallBatchPolicy.remainingAfter(listOf("a.pkg"), null))
    }

    /**
     * Adopting a dozen apps at once with "install once downloaded" on produced one confirmation
     * dialog and eleven silent downloads: every finished download after the first was dropped.
     */
    @Test
    fun everyDownloadThatAskedToBeInstalledJoinsTheBatch() {
        val additions = InstallBatchPolicy.autoInstallAdditions(
            requested = setOf("a.pkg", "b.pkg", "c.pkg"),
            pending = listOf("a.pkg", "b.pkg", "c.pkg"),
            alreadyQueued = emptyList(),
            current = null
        )

        assertEquals(listOf("a.pkg", "b.pkg", "c.pkg"), additions)
    }

    /** Consulted on every queue change, so a package already in the batch must not join twice. */
    @Test
    fun anAppTheBatchIsAlreadyCarryingIsNotEnrolledAgain() {
        val additions = InstallBatchPolicy.autoInstallAdditions(
            requested = setOf("a.pkg", "b.pkg", "c.pkg"),
            pending = listOf("a.pkg", "b.pkg", "c.pkg"),
            alreadyQueued = listOf("c.pkg"),
            current = "a.pkg"
        )

        assertEquals(listOf("b.pkg"), additions)
    }

    @Test
    fun aDownloadNobodyAskedToInstallIsLeftAlone() {
        val additions = InstallBatchPolicy.autoInstallAdditions(
            requested = setOf("a.pkg"),
            pending = listOf("a.pkg", "b.pkg"),
            alreadyQueued = emptyList(),
            current = null
        )

        assertEquals(listOf("a.pkg"), additions)
    }

    /** The request outlives the download, so a package still downloading is not offered yet. */
    @Test
    fun anAppThatHasNotFinishedDownloadingIsNotOfferedYet() {
        val additions = InstallBatchPolicy.autoInstallAdditions(
            requested = setOf("a.pkg", "b.pkg"),
            pending = listOf("a.pkg"),
            alreadyQueued = emptyList(),
            current = null
        )

        assertEquals(listOf("a.pkg"), additions)
    }

    @Test
    fun theRestOfTheListSurvivesTheOneBeingInstalled() {
        assertEquals(
            listOf("c.pkg"),
            InstallBatchPolicy.remainingAfter(listOf("a.pkg", "b.pkg", "c.pkg"), "b.pkg")
        )
    }

    @Test
    fun prependMovesExplicitInstallToHeadWithoutDuplicates() {
        assertEquals(
            listOf("new.pkg", "a.pkg", "b.pkg"),
            InstallBatchPolicy.prepend(listOf("a.pkg", "b.pkg"), "new.pkg")
        )
        assertEquals(
            listOf("b.pkg", "a.pkg", "c.pkg"),
            InstallBatchPolicy.prepend(listOf("a.pkg", "b.pkg", "c.pkg"), "b.pkg")
        )
        assertEquals(
            listOf("only.pkg"),
            InstallBatchPolicy.prepend(emptyList(), "only.pkg")
        )
    }

    @Test
    fun orderPendingForAutoInstallPrioritizesImmediatePackagesPreservingRelativeOrder() {
        val ordered = InstallBatchPolicy.orderPendingForAutoInstall(
            additions = listOf("upd.1", "new.1", "upd.2", "new.2", "upd.3"),
            immediatePackages = setOf("new.1", "new.2")
        )
        assertEquals(listOf("new.1", "new.2", "upd.1", "upd.2", "upd.3"), ordered)
        assertEquals(
            listOf("upd.1", "upd.2"),
            InstallBatchPolicy.orderPendingForAutoInstall(listOf("upd.1", "upd.2"), emptySet())
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun silentBatchDrainsAllRemainingPackagesWithoutStallingAfterFirst() = runTest {
        val driver = InstallBatchDriver()
        val remaining = ArrayDeque(listOf("a.pkg", "b.pkg", "c.pkg"))
        var current: String? = null
        val installed = mutableListOf<String>()
        var observedShouldAdvanceDuringStep: Boolean? = null

        driver.start(
            scope = this,
            hasCurrent = { current != null },
            hasRemaining = { remaining.isNotEmpty() },
            generation = { 0L },
            step = {
                val next = remaining.removeFirstOrNull() ?: return@start false
                current = next
                observedShouldAdvanceDuringStep = driver.shouldAdvanceOnQueueUpdate()
                installed += next
                current = null
                true
            }
        )
        advanceUntilIdle()

        assertEquals(listOf("a.pkg", "b.pkg", "c.pkg"), installed)
        assertTrue(remaining.isEmpty())
        assertNull(current)
        assertEquals(false, observedShouldAdvanceDuringStep)
        assertTrue(driver.shouldAdvanceOnQueueUpdate())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun silentBatchStopsLoopWhenItemFallsBackToUserDialog() = runTest {
        val driver = InstallBatchDriver()
        val remaining = ArrayDeque(listOf("a.pkg", "b.pkg", "c.pkg"))
        var current: String? = null
        val silentInstalled = mutableListOf<String>()
        val dialogRequested = mutableListOf<String>()

        driver.start(
            scope = this,
            hasCurrent = { current != null },
            hasRemaining = { remaining.isNotEmpty() },
            generation = { 0L },
            step = {
                val next = remaining.removeFirstOrNull() ?: return@start false
                current = next
                if (next == "a.pkg") {
                    silentInstalled += next
                    current = null
                    true
                } else {
                    dialogRequested += next
                    false
                }
            }
        )
        advanceUntilIdle()

        assertEquals(listOf("a.pkg"), silentInstalled)
        assertEquals(listOf("b.pkg"), dialogRequested)
        assertEquals("b.pkg", current)
        assertEquals(listOf("c.pkg"), remaining.toList())
        assertTrue(driver.shouldAdvanceOnQueueUpdate())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun supersededBatchResumesNewQueueAfterCancelledStepFinishes() = runTest {
        val driver = InstallBatchDriver()
        val remaining = ArrayDeque(listOf("old.1", "old.2"))
        var current: String? = null
        var generation = 0L
        val oldStepGate = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()

        fun kick() {
            driver.start(
                scope = this,
                hasCurrent = { current != null },
                hasRemaining = { remaining.isNotEmpty() },
                generation = { generation },
                step = {
                    val stepGen = generation
                    val next = remaining.removeFirstOrNull() ?: return@start false
                    current = next
                    started += next
                    if (next == "old.1") {
                        oldStepGate.await()
                    }
                    if (stepGen != generation) return@start false
                    current = null
                    true
                }
            )
        }

        kick()
        advanceUntilIdle()
        assertEquals(listOf("old.1"), started)
        assertFalse(driver.shouldAdvanceOnQueueUpdate())

        // Cancel the in-flight batch and immediately queue a new package while old.1 is still running.
        generation++
        current = null
        remaining.clear()
        remaining.addLast("new.1")
        kick()

        // Once old.1 unwinds, the driver must automatically launch new.1 without stalling.
        oldStepGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("old.1", "new.1"), started)
        assertTrue(remaining.isEmpty())
        assertNull(current)
        assertTrue(driver.shouldAdvanceOnQueueUpdate())
    }

    @Test
    fun directInstallModesFollowPreferredBackendAndLegacyRootFlag() {
        assertEquals(
            emptyList<InstallMode>(),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.STANDARD,
                rootSilentInstallEnabled = false,
                requiresUpdateOwnership = false,
                requiresUserConfirmation = false
            )
        )
        assertEquals(
            listOf(InstallMode.SILENT_SHIZUKU),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.SHIZUKU,
                rootSilentInstallEnabled = false,
                requiresUpdateOwnership = false,
                requiresUserConfirmation = false
            )
        )
        assertEquals(
            listOf(InstallMode.SILENT_ROOT, InstallMode.SILENT_SHIZUKU),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.ROOT,
                rootSilentInstallEnabled = true,
                requiresUpdateOwnership = false,
                requiresUserConfirmation = false
            )
        )
        assertEquals(
            listOf(InstallMode.SILENT_ROOT, InstallMode.SILENT_SHIZUKU),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.STANDARD,
                rootSilentInstallEnabled = true,
                requiresUpdateOwnership = false,
                requiresUserConfirmation = false
            )
        )
        assertEquals(
            emptyList<InstallMode>(),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.ROOT,
                rootSilentInstallEnabled = true,
                requiresUpdateOwnership = true,
                requiresUserConfirmation = false
            )
        )
        assertEquals(
            emptyList<InstallMode>(),
            InstallBatchPolicy.directInstallModes(
                preferred = PreferredInstallMethod.SHIZUKU,
                rootSilentInstallEnabled = false,
                requiresUpdateOwnership = false,
                requiresUserConfirmation = true
            )
        )
    }
}
