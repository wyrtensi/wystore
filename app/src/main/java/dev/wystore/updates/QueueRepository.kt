package dev.wystore.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.withTransaction
import dev.wystore.data.GitHubRepository
import dev.wystore.data.EventLog
import dev.wystore.data.ManagedSource
import dev.wystore.data.ArchiveIdentity
import dev.wystore.data.PendingUpdate
import dev.wystore.data.VerifiedInstallPlan
import dev.wystore.data.local.UpdateArtifactEntity
import dev.wystore.data.local.UpdateQueueDao
import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.data.local.toSnapshot
import dev.wystore.updates.model.QueueAction
import dev.wystore.updates.model.QueueErrorCode
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class QueueRepository(
    private val context: Context,
    private val database: WyStoreDatabase = WyStoreDatabase.getInstance(context),
    private val cleanupPolicy: ArtifactCleanupPolicy = ArtifactCleanupPolicy()
) {
    private val dao: UpdateQueueDao get() = database.updateQueueDao
    private val rootDirectory = File(context.filesDir, "pending_updates")

    init {
        rootDirectory.mkdirs()
    }

    fun observeAll(): Flow<List<QueueItemSnapshot>> =
        dao.observeAll().map { entities ->
            entities.map { it.toSnapshot() }
        }.distinctUntilChanged()

    fun observePendingUpdates(): Flow<List<PendingUpdate>> =
        dao.observeAll().map { entities ->
            withContext(Dispatchers.IO) {
                entities.filter { it.state in INSTALLABLE_STATES }
                    .mapNotNull { entity -> entityToPendingUpdate(entity) }
            }
        }.distinctUntilChanged()

    suspend fun getPendingUpdates(): List<PendingUpdate> = withContext(Dispatchers.IO) {
        dao.getAll()
            .filter { it.state in INSTALLABLE_STATES }
            .mapNotNull { entityToPendingUpdate(it) }
    }

    /**
     * Items parked waiting for the user to grant install-from-unknown-sources. This lives in the
     * database rather than an Activity field so the install can be resumed after the user comes
     * back from Android Settings, even if the process was killed while they were away.
     */
    suspend fun awaitingUnknownSources(): List<PendingUpdate> = withContext(Dispatchers.IO) {
        dao.getAll()
            .filter { it.state == QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION.name }
            .mapNotNull { entityToPendingUpdate(it) }
    }

    suspend fun markAwaitingUnknownSources(packageName: String) = withContext(Dispatchers.IO) {
        val entity = dao.getByPackage(packageName)
            .firstOrNull { it.state == QueueState.READY_TO_INSTALL.name } ?: return@withContext
        transition(entity.id, QueueAction.AwaitUnknownSourcesPermission)
        Unit
    }

    /**
     * Called once the permission is actually held. The row goes back to READY_TO_INSTALL so the
     * normal install path can re-run its own verification from a known state.
     */
    suspend fun clearAwaitingUnknownSources(packageName: String) = withContext(Dispatchers.IO) {
        val entity = dao.getByPackage(packageName)
            .firstOrNull { it.state == QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION.name }
            ?: return@withContext
        resetReadyToInstall(entity.id)
        Unit
    }

    suspend fun transition(id: String, action: QueueAction): QueueItemSnapshot =
        if (action == QueueAction.StartInstall) SourceSelectionGate.locked {
            val row = dao.getById(id) ?: error("Install request was removed")
            SourceSelectionCoordinator.requireCurrent(context, row)
            transitionUnchecked(id, action)
        } else transitionUnchecked(id, action)

    suspend fun claimRootInstall(id: String, token: String): Boolean = SourceSelectionGate.locked {
        val row = dao.getById(id) ?: return@locked false
        if (row.state != QueueState.AWAITING_USER_CONFIRMATION.name) return@locked false
        if (dao.getSession(id) != null) return@locked false
        SourceSelectionCoordinator.requireCurrent(context, row)
        dao.insertOrReplaceSession(dev.wystore.data.local.InstallSessionEntity(id, row.packageName, -1, token, RootInstallJournal.CLAIMED))
        try {
            transitionUnchecked(id, QueueAction.StartInstall)
            true
        } catch (busy: dev.wystore.data.local.QueueBusyException) {
            dao.deleteSession(id)
            false
        } catch (error: Throwable) {
            dao.deleteSession(id)
            throw error
        }
    }

    suspend fun claimShizukuInstall(id: String, token: String): Boolean = SourceSelectionGate.locked {
        val row = dao.getById(id) ?: return@locked false
        if (row.state != QueueState.AWAITING_USER_CONFIRMATION.name) return@locked false
        if (row.requiresUserConfirmation || row.requiresUpdateOwnership || row.sourceReplacement) {
            return@locked false
        }
        if (dao.getSession(id) != null) return@locked false
        SourceSelectionCoordinator.requireCurrent(context, row)
        dao.insertOrReplaceSession(
            dev.wystore.data.local.InstallSessionEntity(
                id,
                row.packageName,
                -1,
                token,
                ShizukuInstallJournal.CLAIMED
            )
        )
        try {
            transitionUnchecked(id, QueueAction.StartInstall)
            true
        } catch (busy: dev.wystore.data.local.QueueBusyException) {
            dao.deleteSession(id)
            false
        } catch (error: Throwable) {
            dao.deleteSession(id)
            throw error
        }
    }

    private suspend fun transitionUnchecked(id: String, action: QueueAction): QueueItemSnapshot = withContext(Dispatchers.IO) {
        if (action == QueueAction.InstallSucceeded) {
            return@withContext reconcileInstallResult(id, success = true)
                ?: throw IllegalArgumentException("Queue item not found: $id")
        }
        val entity = dao.getById(id) ?: throw IllegalArgumentException("Queue item not found: $id")
        val currentSnapshot = entity.toSnapshot()
        val nextSnapshot = QueueReducer.reduce(currentSnapshot, action)
        val updatedEntity = entity.copy(
            state = nextSnapshot.state.name,
            priority = nextSnapshot.priority,
            position = nextSnapshot.position,
            downloadedBytes = nextSnapshot.downloadedBytes,
            totalBytes = nextSnapshot.totalBytes,
            errorCode = nextSnapshot.errorCode?.name,
            errorDetail = nextSnapshot.errorDetail,
            updatedAt = System.currentTimeMillis()
        )
        if (QueueSlots.entersSlot(from = entity.state, to = nextSnapshot.state.name)) {
            dao.transitionToActive(id, nextSnapshot.state.name)
        } else {
            dao.update(updatedEntity)
        }
        nextSnapshot
    }

    /** Persist the explicit handover requirement before a scheduler can dispatch this row. */
    suspend fun requireUpdateOwnership(id: String) = withContext(Dispatchers.IO) {
        if (dao.requireUpdateOwnership(id, System.currentTimeMillis()) != 1) {
            throw IllegalArgumentException("Queue item not found: $id")
        }
    }

    /**
     * Puts a transfer that was stopped without anyone deciding so back in line, keeping the bytes
     * it had fetched. Does nothing to a row that has already moved on - paused, cancelled, skipped
     * or finished - so a user's decision made just before the stop stands.
     */
    suspend fun releaseInterrupted(id: String): Boolean = withContext(Dispatchers.IO) {
        dao.claimForTransfer(
            id = id,
            allowedFrom = QueueRecoveryPolicy.INTERRUPTIBLE_STATES.mapTo(mutableSetOf()) { it.name },
            targetState = QueueState.AVAILABLE.name
        )
    }

    /**
     * Takes the row for the transfer that is about to run, or answers false when it is not this
     * runner's to take.
     *
     * False means the row is already being carried - by the other scheduling mechanism, or by an
     * attempt that has not finished unwinding - or that it is no longer waiting to be fetched. It
     * is not a failure: the runner that lost simply has nothing to do, and the row must not be
     * touched by it. [dev.wystore.data.local.QueueBusyException] still comes through, because a
     * different row holding the one transfer slot is a different answer.
     */
    suspend fun claimForDownload(id: String): Boolean = withContext(Dispatchers.IO) {
        val claimed = dao.claimForTransfer(
            id = id,
            allowedFrom = setOf(QueueState.AVAILABLE.name, QueueState.CHECKING.name),
            targetState = QueueState.DOWNLOADING.name
        )
        if (claimed) {
            dao.getById(id)?.packageName?.let { packageName ->
                discardStoppedForPackage(packageName, keepId = id)
            }
        }
        claimed
    }

    /**
     * Writes how far the transfer has got, and answers false when the row is not downloading any
     * more.
     *
     * Progress used to go through the reducer, which throws on a row that has moved on - so a user
     * pausing a download, or anything else changing the row mid-transfer, turned the next progress
     * tick into an internal failure. The answer replaces the throw: the runner is being told it no
     * longer owns this row and should stop.
     */
    suspend fun recordProgress(
        id: String,
        downloadedBytes: Long,
        totalBytes: Long,
        artifactIndex: Int = 1,
        artifactCount: Int = 1
    ): Boolean = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext false
        if (entity.state != QueueState.DOWNLOADING.name) return@withContext false
        val next = QueueReducer.reduce(
            entity.toSnapshot(),
            QueueAction.DownloadProgress(downloadedBytes, totalBytes, artifactIndex, artifactCount)
        )
        dao.update(
            entity.copy(
                downloadedBytes = next.downloadedBytes,
                totalBytes = next.totalBytes,
                artifactIndex = next.artifactIndex,
                artifactCount = next.artifactCount,
                errorCode = null,
                errorDetail = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        true
    }

    /**
     * Moves a downloading/queued/checking row into [QueueState.PAUSED] with an explicit [reason],
     * keeping its downloaded byte counters intact for resume.
     */
    suspend fun pause(
        id: String,
        reason: QueuePauseReason = QueuePauseReason.USER
    ): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        database.withTransaction {
            val entity = dao.getById(id) ?: return@withTransaction null
            val current = runCatching { QueueState.valueOf(entity.state) }.getOrNull()
            if (current !in setOf(QueueState.DOWNLOADING, QueueState.CHECKING, QueueState.AVAILABLE)) {
                return@withTransaction entity.toSnapshot()
            }
            val paused = entity.copy(
                state = QueueState.PAUSED.name,
                errorCode = null,
                errorDetail = QueuePauseReasonPolicy.encode(reason),
                updatedAt = System.currentTimeMillis()
            )
            dao.update(paused)
            paused.toSnapshot()
        }
    }

    /**
     * Moves a paused row back to [QueueState.AVAILABLE], clearing the pause marker while preserving
     * downloaded byte counters so the UI and resumed transfer continue cleanly from disk.
     */
    suspend fun resume(id: String): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        database.withTransaction {
            val entity = dao.getById(id) ?: return@withTransaction null
            if (entity.state != QueueState.PAUSED.name) return@withTransaction entity.toSnapshot()
            val resumed = entity.copy(
                state = QueueState.AVAILABLE.name,
                errorCode = null,
                errorDetail = null,
                updatedAt = System.currentTimeMillis()
            )
            dao.update(resumed)
            resumed.toSnapshot()
        }
    }

    /**
     * Parks a retryable failure back in AVAILABLE while keeping the diagnosis visible.
     *
     * WorkManager reruns [dev.wystore.background.UpdateDownloadWorker.doWork] from the top, and its
     * first move is StartDownload, which the reducer only accepts from AVAILABLE or CHECKING.
     * Leaving the row in FAILED would make every retry throw on its first transition.
     */
    suspend fun resetForRetry(
        id: String,
        errorCode: QueueErrorCode?,
        errorDetail: String?,
        preserveProgress: Boolean = false
    ): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        if (errorCode != null) {
            runCatching { EventLog(context).record(entity.packageName, errorCode.name, errorDetail) }
        }
        val reset = entity.copy(
            state = QueueState.AVAILABLE.name,
            downloadedBytes = if (preserveProgress) entity.downloadedBytes else 0L,
            totalBytes = if (preserveProgress) entity.totalBytes else 0L,
            errorCode = errorCode?.name,
            errorDetail = errorDetail,
            updatedAt = System.currentTimeMillis()
        )
        dao.update(reset)
        reset.toSnapshot()
    }

    /**
     * Records a terminal failure. Unlike [transition] this tolerates a row that is already in a
     * terminal state, so a late worker callback cannot crash on an illegal transition.
     */
    suspend fun markFailed(
        id: String,
        errorCode: QueueErrorCode,
        errorDetail: String?
    ): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        endHandoff(id)
        val failed = entity.copy(
            state = QueueState.FAILED.name,
            errorCode = errorCode.name,
            errorDetail = errorDetail,
            updatedAt = System.currentTimeMillis()
        )
        dao.update(failed)
        // Kept for the diagnostics report: the row itself is gone the moment it is retried or
        // cleared, and Logcat is not somewhere the person reporting a problem can reach.
        runCatching { EventLog(context).record(entity.packageName, errorCode.name, errorDetail) }
        failed.toSnapshot()
    }

    /**
     * Applies [action] only when the row is in one of [allowedFrom]. Used on the install path, where
     * the same step can be reached twice (a resumed Activity, a redelivered broadcast) and throwing
     * on the second attempt would abort a perfectly good install.
     */
    suspend fun transitionIfIn(
        id: String,
        allowedFrom: Set<QueueState>,
        action: QueueAction
    ): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        val current = runCatching { QueueState.valueOf(entity.state) }.getOrNull()
        if (current !in allowedFrom) return@withContext entity.toSnapshot()
        transition(id, action)
    }

    /**
     * Like [transitionIfIn], but answers "not now" instead of throwing when the single transfer
     * slot is taken. An install that has to wait for a download to finish is an ordinary thing to
     * happen; treating it as a failure is what put "Wy Store itself failed" on a working queue.
     */
    suspend fun transitionIfFree(
        id: String,
        allowedFrom: Set<QueueState>,
        action: QueueAction
    ): Boolean = try {
        val result = transitionIfIn(id, allowedFrom, action)
        if (action == QueueAction.StartInstall) result?.state == QueueState.INSTALLING else true
    } catch (busy: dev.wystore.data.local.QueueBusyException) {
        false
    }

    /**
     * Records the outcome of a PackageInstaller callback without depending on the row already being
     * INSTALLING. Callbacks arrive after process death, after a reboot, and for sessions this app no
     * longer tracks, so the outcome is written directly instead of being pushed through the reducer.
     */
    suspend fun reconcileInstallResult(
        id: String,
        success: Boolean,
        errorCode: QueueErrorCode = QueueErrorCode.INSTALL_FAILED,
        errorDetail: String? = null
    ): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        val cleanupFiles = mutableListOf<String>()
        val cleanupArtifactDirs = mutableListOf<String>()
        val cleanupDownloadDirs = mutableListOf<String>()
        val result = database.withTransaction {
            // Whatever answered, no dialog is waiting for this row any more.
            ConfirmationDialogs.closed(id)
            val entity = dao.getById(id) ?: return@withTransaction null
            // An app that installed stays installed. A failure arriving after the success - the late
            // report of a session called off, or a cancel that lost the race with Android's answer -
            // turned the row into an error about an app that was on the phone.
            if (!success && entity.state == QueueState.INSTALLED.name) return@withTransaction entity.toSnapshot()
            // However it ended, an install was attempted for this row here, not by an agent.
            endHandoff(id)

            // Saying "not now" to Android's dialog is not a failed download. The verified APK is still
            // on disk, so the row goes back to waiting rather than to an error whose only offered
            // action is fetching the same two hundred megabytes again.
            if (!success && errorCode == QueueErrorCode.INSTALL_CANCELED) {
                val ready = resetReadyToInstall(id)
                if (ready?.state == QueueState.READY_TO_INSTALL) {
                    dao.deleteSession(id)
                    return@withTransaction ready
                }
            }
            // INSTALLED is terminal. Parking a finished install in OFFER_NEXT left a row nothing ever
            // moved on, and every screen that reads the queue kept treating the app as busy.
            val target = if (success) QueueState.INSTALLED else QueueState.FAILED
            val succeeded = if (success) {
                OwnershipTransferResult.successfulInstall(
                    current = entity.toSnapshot(),
                    sdkInt = Build.VERSION.SDK_INT,
                    wyStorePackageName = context.packageName,
                    updateOwnerPackageName = if (entity.requiresUpdateOwnership) updateOwnerPackageName(entity.packageName) else null
                )
            } else null
            // An install that Android refused never passes through markFailed, so without this the one
            // failure a user is most likely to be asking about was the one missing from the report.
            if (!success) {
                runCatching { EventLog(context).record(entity.packageName, errorCode.name, errorDetail) }
            }
            val updated = entity.copy(
                state = target.name,
                errorCode = if (success) succeeded?.errorCode?.name else errorCode.name,
                errorDetail = if (success) succeeded?.errorDetail else errorDetail,
                updatedAt = System.currentTimeMillis()
            )
            dao.update(updated)
            dao.deleteSession(id)
            // The APK has been consumed. It used to sit in private storage until some later download
            // happened to run the cleanup pass, so a phone that installed everything and then stopped
            // fetching kept every archive it had ever installed. The row stays - screens read it to
            // show the install finished - only the file goes. A declined install is the case above:
            // that one keeps its archive, so saying "not now" does not cost the download again.
            if (success) {
                cleanupFiles += dao.getArtifactsForQueue(id).map { it.path }
                dao.deleteArtifactsForQueue(id)
                cleanupArtifactDirs += id
                for (stale in StaleStoppedRowsPolicy.stoppedForPackage(dao.getByPackage(entity.packageName), keepId = id)) {
                    cleanupFiles += dao.getArtifactsForQueue(stale.id).map { it.path }
                    dao.deleteArtifactsForQueue(stale.id)
                    dao.deleteById(stale.id)
                    cleanupArtifactDirs += stale.id
                    cleanupDownloadDirs += stale.id
                }
            }
            updated.toSnapshot()
        }
        cleanupFiles.forEach { path -> runCatching { File(path).delete() } }
        cleanupArtifactDirs.forEach { dirId -> runCatching { File(rootDirectory, dirId).deleteRecursively() } }
        cleanupDownloadDirs.forEach { dirId -> runCatching { File(context.cacheDir, "download_$dirId").deleteRecursively() } }
        result
    }

    private fun updateOwnerPackageName(packageName: String): String? {
        if (Build.VERSION.SDK_INT < 34) return null
        return try {
            context.packageManager.getInstallSourceInfo(packageName).updateOwnerPackageName
        } catch (_: PackageManager.NameNotFoundException) {
            // Android cannot confirm ownership for a package it cannot find; keep the handover warning.
            null
        } catch (_: SecurityException) {
            // An inaccessible install source is unknown ownership, never a successful transfer.
            null
        }
    }

    /**
     * Puts a downloaded item back into READY_TO_INSTALL after a handover to Android failed. The
     * artifacts are still verified and on disk, so the item must stay installable.
     */
    suspend fun resetReadyToInstall(id: String): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        if (dao.getArtifactsForQueue(id).none { File(it.path).isFile }) return@withContext entity.toSnapshot()
        val updated = entity.copy(
            state = QueueState.READY_TO_INSTALL.name,
            errorCode = null,
            errorDetail = null,
            updatedAt = System.currentTimeMillis()
        )
        dao.update(updated)
        dao.deleteSession(id)
        updated.toSnapshot()
    }

    /**
     * When the most recent install finished, or null when none has.
     *
     * OFFER_NEXT is included for rows written before installs became terminal; those are finished
     * installs too.
     */
    suspend fun lastFinishedInstallAt(): Long? = withContext(Dispatchers.IO) {
        dao.getAll()
            .filter { it.state == QueueState.INSTALLED.name || it.state == QueueState.OFFER_NEXT.name }
            .maxOfOrNull { it.updatedAt }
    }

    /**
     * Puts rows the user declined back into "downloaded, waiting for you".
     *
     * A declined install used to be recorded as an error, and rows written that way are still in
     * the database. Their verified APKs are on disk, so the only thing the error achieved was
     * offering to download all of it again.
     */
    suspend fun restoreDeclinedInstalls(): Int = withContext(Dispatchers.IO) {
        dao.getAll()
            .filter { it.errorCode == QueueErrorCode.INSTALL_CANCELED.name }
            .filter { it.state == QueueState.FAILED.name || it.state == QueueState.CANCELED.name }
            .count { entity -> resetReadyToInstall(entity.id)?.state == QueueState.READY_TO_INSTALL }
    }

    /** Every item whose verified artifacts are on disk, for the consolidated ready notification. */
    suspend fun readyToInstallSnapshots(): List<QueueItemSnapshot> = withContext(Dispatchers.IO) {
        dao.getAll()
            .filter { it.state == QueueState.READY_TO_INSTALL.name }
            .filter { entity -> dao.getArtifactsForQueue(entity.id).any { File(it.path).isFile } }
            .map { it.toSnapshot() }
    }

    /** Every row as it stands, for the diagnostics report. */
    suspend fun snapshotAll(): List<QueueItemSnapshot> = withContext(Dispatchers.IO) {
        dao.getAll().map { it.toSnapshot() }
    }

    /**
     * Items that stopped with an error and are still waiting for the user to do something about
     * them. Drives the single consolidated error notification.
     */
    suspend fun failedSnapshots(): List<QueueItemSnapshot> = withContext(Dispatchers.IO) {
        val all = dao.getAll()
        val supersededIds = StaleStoppedRowsPolicy.selectSupersededFailed(all)
            .mapTo(HashSet()) { it.id }
        all.filter { it.state == QueueState.FAILED.name && it.id !in supersededIds }
            .map { it.toSnapshot() }
    }

    /** Files persisted for a queue item that still exist on disk. */
    suspend fun verifiedArtifactFilesFor(queueId: String): List<File> = withContext(Dispatchers.IO) {
        val row = dao.getById(queueId) ?: error("Install request was removed")
        QueueArtifactIntegrity.requireMatches(row, dao.getArtifactsForQueue(queueId))
    }

    suspend fun artifactFilesFor(queueId: String): List<File> = withContext(Dispatchers.IO) {
        dao.getArtifactsForQueue(queueId)
            .map { File(it.path) }
            .filter { it.isFile && it.length() > 0L }
    }

    suspend fun observeAllOnce(): List<QueueItemSnapshot> = withContext(Dispatchers.IO) {
        dao.getAll().map { it.toSnapshot() }
    }

    suspend fun getById(id: String): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        dao.getById(id)?.toSnapshot()
    }

    suspend fun getEntityById(id: String): UpdateQueueEntity? = withContext(Dispatchers.IO) {
        dao.getById(id)
    }

    /**
     * Ids of the items holding the transfer slot - empty when the next download is free to start.
     * An install in progress is not among them: it has a slot of its own (see [QueueSlots]).
     */
    suspend fun activeTransferIds(): List<String> = withContext(Dispatchers.IO) {
        dao.getActive(QueueSlots.states(QueueSlots.Slot.TRANSFER)).map { it.id }
    }

    suspend fun nextEligible(): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        dao.nextEligible()?.toSnapshot()
    }

    /**
     * Records that everything waiting was asked for.
     *
     * "Start" is a request for the queue, not for its first row. Only that row was dispatched as a
     * user request; the ones behind it were left carrying the background priority, so the pump
     * applied the unattended constraints to them and a queue started by hand could stop dead
     * waiting for Wi-Fi or a charger the user had not been told about.
     */
    /**
     * Drops the agent's claim on a row (see [dev.wystore.agent.AdbHandoff]). A claim left behind
     * made every later download of the same row - the queue reuses rows per package - stop at
     * READY_TO_INSTALL waiting for an agent that was long gone.
     */
    fun endHandoff(id: String) {
        runCatching { dev.wystore.agent.AdbHandoff(context).unmark(id) }
    }

    suspend fun markWaitingAsUserRequested() = withContext(Dispatchers.IO) {
        dao.raiseWaitingPriority(QueueOrigin.USER_REQUESTED_PRIORITY, System.currentTimeMillis())
    }

    /**
     * The same for one row a button was pressed for. "Download now", "Retry" and "Install next"
     * left the row at the priority a background check gave it, so a row that found the slot taken
     * was later started as an unattended download - waiting for Wi-Fi and a charger - or never, for
     * an app excluded from auto-updates.
     */
    suspend fun markUserRequested(id: String) = withContext(Dispatchers.IO) {
        dao.raisePriority(id, QueueOrigin.USER_REQUESTED_PRIORITY, System.currentTimeMillis())
    }

    suspend fun markImmediateUserRequested(id: String) = withContext(Dispatchers.IO) {
        dao.raisePriority(id, QueueOrigin.IMMEDIATE_USER_PRIORITY, System.currentTimeMillis())
    }

    /**
     * The next waiting row [allow] accepts, in the queue's own order.
     *
     * For starting the queue without being asked: [nextEligible] answers "what is next", which is
     * the right question for a button someone pressed and the wrong one for the queue passing the
     * turn to itself - an app the user excluded from auto-updates has to be stepped over there.
     */
    suspend fun nextEligible(allow: (QueueItemSnapshot) -> Boolean): QueueItemSnapshot? =
        withContext(Dispatchers.IO) {
            dao.eligible(ELIGIBLE_LOOKAHEAD).asSequence().map { it.toSnapshot() }.firstOrNull(allow)
        }

    /**
     * What the queue should offer next: something already downloaded before something that still
     * has to be fetched.
     */
    suspend fun nextToOffer(): QueueItemSnapshot? = withContext(Dispatchers.IO) {
        (dao.nextInstallable() ?: dao.nextEligible())?.toSnapshot()
    }

    /**
     * Persists a finished, verified download: the APK files move into private storage and the
     * identity that [dev.wystore.data.SigningVerifier] read out of them is written onto the queue
     * row in the same transaction. Install time re-reads the APKs and compares against exactly
     * these digests, so a row that reaches READY_TO_INSTALL without them can never be installed.
     */
    suspend fun saveVerifiedArtifacts(
        queueId: String,
        identity: ArchiveIdentity,
        files: List<File>,
        sourceHash: String? = null,
        sourceHashes: List<String>? = null,
        expectedSourceRevision: Long? = null
    ): List<UpdateArtifactEntity> = withContext(Dispatchers.IO) { SourceSelectionGate.locked {
        val current = dao.getById(queueId) ?: error("Verified request was removed")
        SourceSelectionCoordinator.requireCurrent(context, current)
        if (expectedSourceRevision != null && current.sourceRevision != expectedSourceRevision) {
            throw dev.wystore.data.TransferFailure(false, QueueErrorCode.SOURCE_CHANGED)
        }
        require(identity.signingDigests.isNotEmpty()) { "Verified identity carries no signing digest" }
        require(identity.packageName.isNotBlank()) { "Verified identity carries no package name" }
        require(files.isNotEmpty()) { "Verified APK set is empty" }
        require(sourceHashes == null || sourceHashes.size == files.size) { "Wrong per-artifact hash count" }
        val targetDir = File(rootDirectory, queueId).apply { mkdirs() }
        val copied = files.mapIndexed { index, file ->
            val dest = File(targetDir, "artifact_$index.apk")
            if (file.canonicalFile != dest.canonicalFile) {
                file.copyTo(dest, overwrite = true)
            }
            UpdateArtifactEntity(
                queueId = queueId,
                path = dest.absolutePath,
                size = dest.length(),
                sourceHash = sourceHashes?.get(index) ?: sourceHash,
                createdAt = System.currentTimeMillis(),
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        val obsolete = dao.saveVerifiedArtifacts(
            queueId = queueId,
            packageName = identity.packageName,
            versionName = identity.versionName,
            versionCode = identity.versionCode,
            signingDigests = identity.signingDigests.joinToString(","),
            artifacts = copied
        )
        val keptPaths = copied.map { it.path }.toSet()
        for (path in obsolete) {
            if (path !in keptPaths) File(path).delete()
        }
        copied
    } }

    /**
     * Records the name the source publishes for an app.
     *
     * A manual install knows only a package name for an app the device does not have, and that is
     * what every queue row and every "ready to install" card then showed. The download step learns
     * the real name on its way past the source, so it is written down there.
     */
    suspend fun updateLabel(id: String, label: String) = withContext(Dispatchers.IO) {
        if (label.isBlank()) return@withContext
        val entity = dao.getById(id) ?: return@withContext
        if (entity.label == label) return@withContext
        dao.update(entity.copy(label = label, updatedAt = System.currentTimeMillis()))
    }

    suspend fun markAccessed(id: String) = withContext(Dispatchers.IO) {
        dao.updateQueueArtifactsLastAccessed(id, System.currentTimeMillis())
    }

    /**
     * Applies the user's retention and storage-quota settings.
     *
     * [cleanup] was implemented and unit-tested but never called from production, so the retention
     * and storage-limit settings had no effect and downloaded APKs accumulated indefinitely in
     * private storage. This is the production entry point.
     */
    suspend fun cleanupWithSettings(settings: dev.wystore.data.StoreSettings): List<String> = cleanup(
        now = System.currentTimeMillis(),
        quotaBytes = settings.artifactStorageLimitMb.coerceAtLeast(0).toLong() * 1024L * 1024L,
        retentionMillis = settings.artifactRetentionDays.coerceAtLeast(0).toLong() * 24L * 60L * 60L * 1000L
    )

    suspend fun cleanup(
        now: Long,
        quotaBytes: Long,
        retentionMillis: Long
    ): List<String> = withContext(Dispatchers.IO) {
        val allEntities = dao.getAll()
        val allArtifacts = dao.getAllArtifacts()
        val candidates = allEntities.mapNotNull { entity ->
            val artifacts = allArtifacts.filter { it.queueId == entity.id }
            if (artifacts.isEmpty()) return@mapNotNull null
            val state = runCatching { QueueState.valueOf(entity.state) }.getOrDefault(QueueState.AVAILABLE)
            val totalSize = artifacts.sumOf { it.size }
            val lastAccessed = artifacts.maxOfOrNull { it.lastAccessedAt } ?: entity.updatedAt
            ArtifactCleanupCandidate(
                id = entity.id,
                packageName = entity.packageName,
                versionCode = entity.versionCode,
                sizeBytes = totalSize,
                state = state,
                lastAccessedAt = lastAccessed,
                isCurrent = state == QueueState.READY_TO_INSTALL
            )
        }
        val toEvict = cleanupPolicy.select(candidates, now, quotaBytes, retentionMillis)
        val evictedPaths = mutableListOf<String>()
        for (candidate in toEvict) {
            val artifacts = dao.getArtifactsForQueue(candidate.id)
            dao.deleteById(candidate.id)
            for (art in artifacts) {
                val file = File(art.path)
                if (file.exists()) {
                    file.delete()
                    evictedPaths.add(art.path)
                }
            }
            File(rootDirectory, candidate.id).deleteRecursively()
        }
        evictedPaths
    }

    suspend fun enqueueReadyUpdate(
        plan: VerifiedInstallPlan,
        label: String,
        source: ManagedSource,
        githubRepository: GitHubRepository? = null,
        githubReleaseId: Long? = null,
        sourceReplacement: Boolean = false,
        sourceRevision: Long = 0,
        sourceHashes: List<String>? = null,
        libraryRequestJson: String? = null
    ): PendingUpdate = withContext(Dispatchers.IO) {
        require(plan.files.isNotEmpty() && plan.files.all { it.isFile && it.length() > 0L }) {
            "A verified APK is no longer on disk"
        }
        val identity = plan.identity
        require(sourceHashes == null || sourceHashes.size == plan.files.size)
        val found = dao.find(identity.packageName, identity.versionCode, source.name)
        if (sourceReplacement && found != null) discard(found.id)
        val existing = if (sourceReplacement) null else found
        val queueId = existing?.id ?: UUID.randomUUID().toString()
        val targetDir = File(rootDirectory, queueId)
        if (!targetDir.exists()) {
            require(targetDir.mkdirs()) { "Could not create the artifact directory" }
        }
        val copiedFiles = try {
            plan.files.mapIndexed { index, sourceFile ->
                File(targetDir, "artifact_$index.apk").also { dest -> sourceFile.copyTo(dest, overwrite = true) }
            }
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            throw e
        }
        val entity = UpdateQueueEntity(
            id = queueId,
            packageName = identity.packageName,
            label = label,
            versionName = identity.versionName,
            versionCode = identity.versionCode,
            source = source.name,
            state = QueueState.READY_TO_INSTALL.name,
            priority = if (sourceReplacement) 10 else 0,
            position = 0,
            signingDigests = identity.signingDigests.joinToString(","),
            githubRepositoryOwner = githubRepository?.owner,
            githubRepositoryName = githubRepository?.name,
            githubReleaseId = githubReleaseId,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            sourceReplacement = sourceReplacement,
            sourceRevision = sourceRevision,
            libraryRequestJson = libraryRequestJson,
            requiresUserConfirmation = sourceReplacement
        )
        dao.upsertAtomic(entity)
        val artifacts = copiedFiles.mapIndexed { index, file ->
            UpdateArtifactEntity(
                queueId = queueId,
                path = file.absolutePath,
                size = file.length(),
                sourceHash = sourceHashes?.get(index),
                createdAt = System.currentTimeMillis(),
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        dao.insertArtifacts(artifacts)

        // Clean up older ready updates for this same package
        val otherItems = if (sourceReplacement) emptyList() else dao.getByPackage(identity.packageName).filter { it.id != queueId }
        for (old in otherItems) {
            val oldArtifacts = dao.getArtifactsForQueue(old.id)
            dao.deleteById(old.id)
            for (art in oldArtifacts) {
                File(art.path).delete()
            }
            File(rootDirectory, old.id).deleteRecursively()
        }

        PendingUpdate(
            packageName = identity.packageName,
            label = label,
            versionName = identity.versionName,
            versionCode = identity.versionCode,
            filePaths = copiedFiles.map { it.absolutePath },
            signingDigests = identity.signingDigests,
            source = source,
            githubRepository = githubRepository,
            githubReleaseId = githubReleaseId,
            downloadedAt = entity.createdAt,
            userRequested = QueueOrigin.isUserRequested(entity.priority),
            immediateUserRequest = QueueOrigin.isImmediateUserRequest(entity.priority)
        )
    }

    suspend fun enqueueAvailableUpdate(entity: UpdateQueueEntity): UpdateQueueEntity = withContext(Dispatchers.IO) {
        dao.upsertAtomic(entity)
        entity
    }

    suspend fun enqueueLibraryUpdate(
        app: dev.wystore.data.library.LibraryApplication,
        variantId: String,
        priority: Int = 0,
        sourceRevision: Long = 0,
        manual: Boolean = false,
        requiresUserConfirmation: Boolean = false
    ): UpdateQueueEntity? = withContext(Dispatchers.IO) {
        SourceSelectionGate.locked {
            val sourceRepository = dev.wystore.data.StoreRepository(context)
            val selected = sourceRepository.managedApps().firstOrNull { it.packageName == app.packageName }
            if (!dev.wystore.data.SourceRequestPolicy.isCurrent(selected, ManagedSource.WY_STORE, sourceRevision,
                    lastKnownRevision = sourceRepository.sourceRevision(app.packageName))) {
                throw dev.wystore.data.TransferFailure(false, QueueErrorCode.SOURCE_CHANGED)
            }
            database.withTransaction {
                val version = dev.wystore.data.library.LibraryVariantPolicy.resolve(app, app.variants.single { it.id == variantId })
                val existing = CheckedUpdateRow.existing(
                    rows = dao.getByPackage(app.packageName),
                    versionCode = version.versionCode,
                    source = ManagedSource.WY_STORE.name,
                    githubReleaseId = null,
                    versionName = version.versionName
                )
                if (existing != null && existing.sourceRevision != sourceRevision) {
                    if (dev.wystore.data.SourceRequestPolicy.blocksSwitch(listOf(QueueState.valueOf(existing.state)),
                            listOfNotNull(dao.getSession(existing.id)?.state)) || !InstallSessionWriter(context).abandon(existing.id)) {
                        throw dev.wystore.data.TransferFailure(false, QueueErrorCode.SOURCE_CHANGED)
                    }
                    dev.wystore.background.TransferDispatcher.cancel(context, existing.id)
                    discard(existing.id)
                } else if (!manual && existing != null && LibraryQueueRequestPolicy.retainPinned(existing.libraryRequestJson,
                        existing.sourceRevision, sourceRevision, QueueState.valueOf(existing.state), manual = false)) {
                    return@withTransaction existing
                }
                val row = if (manual) enqueueManualInstall(app.packageName, app.name, ManagedSource.WY_STORE,
                    priority = priority, requiresUserConfirmation = requiresUserConfirmation)
                else enqueueAvailableUpdate(app.packageName, app.name, version.versionName, version.versionCode,
                    ManagedSource.WY_STORE, priority)
                row?.let {
                    if (LibraryQueueRequestPolicy.retainPinned(it.libraryRequestJson, it.sourceRevision, sourceRevision,
                            QueueState.valueOf(it.state), manual)) it
                    else updateLibraryRequest(it.id, app, variantId, sourceRevision)
                }
            }
        }
    }

    suspend fun updateLibraryRequest(
        id: String, app: dev.wystore.data.library.LibraryApplication, variantId: String, sourceRevision: Long
    ): UpdateQueueEntity = withContext(Dispatchers.IO) {
        database.withTransaction {
            val current = dao.getById(id) ?: error("Library request was removed")
            require(current.packageName == app.packageName && current.source == ManagedSource.WY_STORE.name)
            val next = current.copy(label = app.name, sourceRevision = sourceRevision,
                libraryRequestJson = dev.wystore.data.library.LibraryRequestCodec.encode(app, variantId, sourceRevision),
                updatedAt = System.currentTimeMillis())
            dao.update(next)
            next
        }
    }

    suspend fun enqueueAvailableUpdate(
        packageName: String,
        label: String,
        versionName: String,
        versionCode: Long,
        source: ManagedSource,
        priority: Int = 0,
        githubRepository: GitHubRepository? = null,
        githubReleaseId: Long? = null
    ): UpdateQueueEntity = withContext(Dispatchers.IO) {
        // A row a person started by hand knows only the package: the version is read from the
        // source during the download and written onto the row when verification succeeds. Until
        // then it is zero, and looking the row up by version could not find it - so a check that
        // ran while such a row was waiting, or after it had been refused, opened a second row for
        // the same app and fetched the same file all over again.
        val existing = CheckedUpdateRow.existing(
            rows = dao.getByPackage(packageName),
            versionCode = versionCode,
            source = source.name,
            githubReleaseId = githubReleaseId,
            versionName = versionName
        )
        val entity = CheckedUpdateRow.merge(
            existing = existing,
            newId = UUID.randomUUID().toString(),
            packageName = packageName,
            label = label,
            versionName = versionName,
            versionCode = versionCode,
            source = source.name,
            priority = priority,
            githubRepositoryOwner = githubRepository?.owner,
            githubRepositoryName = githubRepository?.name,
            githubReleaseId = githubReleaseId,
            now = System.currentTimeMillis()
        )
        val prepared = entity.copy(sourceRevision = dev.wystore.data.StoreRepository(context).sourceRevision(packageName))
        database.withTransaction {
            // CheckedUpdateRow excludes terminal INSTALLED/OFFER_NEXT rows so a fresh check row
            // never inherits a finished manual install's priority = 10. Clear any terminal row
            // occupying the same unique (packageName, versionCode, source) key before upserting.
            val conflicting = dao.find(prepared.packageName, prepared.versionCode, prepared.source)
            if (conflicting != null && conflicting.id != prepared.id &&
                (conflicting.state == QueueState.INSTALLED.name || conflicting.state == QueueState.OFFER_NEXT.name)
            ) {
                dao.deleteById(conflicting.id)
            }
            dao.upsertAtomic(prepared)
        }
        val persisted = dao.getById(prepared.id)
            ?: dao.find(prepared.packageName, prepared.versionCode, prepared.source)
            ?: prepared
        if (persisted.state !in StaleStoppedRowsPolicy.STOPPED_STATES) {
            discardStoppedForPackage(persisted.packageName, keepId = persisted.id)
        }
        persisted
    }

    /** Keeps only the latest queued release of the store itself, including after delayed checks. */
    suspend fun enqueueSelfUpdate(
        packageName: String,
        label: String,
        versionName: String,
        versionCode: Long,
        source: ManagedSource,
        githubRepository: GitHubRepository,
        githubReleaseId: Long,
        userRequested: Boolean = false
    ): UpdateQueueEntity = withContext(Dispatchers.IO) {
        require(packageName == context.packageName && source == ManagedSource.GITHUB &&
            githubRepository.owner.equals("wyrtensi", true) && githubRepository.name.equals("wystore", true))
        val revision = dev.wystore.data.StoreRepository(context).sourceRevision(packageName)
        val requestedPriority = dev.wystore.selfupdate.SelfUpdateChecker.enqueuePriority(userRequested)
        val removed = mutableListOf<Pair<String, List<String>>>()
        val selected = database.withTransaction {
            val rows = dao.getByPackage(packageName)
            val newer = rows.filter(SupersededDownloads::isSelfUpdate)
                .filter { dev.wystore.selfupdate.SelfUpdateVersion.isNewer(it.versionName, versionName) }
                .maxWithOrNull { a, b ->
                    dev.wystore.selfupdate.SelfUpdateVersion.compare(
                        checkNotNull(dev.wystore.selfupdate.SelfUpdateVersion.parse(a.versionName)),
                        checkNotNull(dev.wystore.selfupdate.SelfUpdateVersion.parse(b.versionName))
                    )
                }
            val row = if (newer != null) {
                if (requestedPriority > newer.priority) {
                    newer.copy(
                        priority = requestedPriority,
                        updatedAt = System.currentTimeMillis()
                    ).also { dao.update(it) }
                } else {
                    newer
                }
            } else {
                CheckedUpdateRow.merge(
                    existing = CheckedUpdateRow.existing(
                        rows = rows.filter(SupersededDownloads::isSelfUpdate),
                        versionCode = versionCode,
                        source = source.name,
                        githubReleaseId = githubReleaseId,
                        versionName = versionName
                    ),
                    newId = UUID.randomUUID().toString(),
                    packageName = packageName,
                    label = label,
                    versionName = versionName,
                    versionCode = versionCode,
                    source = source.name,
                    priority = requestedPriority,
                    githubRepositoryOwner = githubRepository.owner,
                    githubRepositoryName = githubRepository.name,
                    githubReleaseId = githubReleaseId,
                    now = System.currentTimeMillis()
                ).copy(sourceRevision = revision).also { dao.upsertAtomic(it) }
            }
            removeObsoleteSelfUpdates(dao.getByPackage(packageName), row.id, removed)
            checkNotNull(dao.getById(row.id))
        }
        finishSelfUpdateCleanup(removed)
        selected
    }

    /** Called inside a database transaction so a transfer or install cannot claim a removed row. */
    private suspend fun removeObsoleteSelfUpdates(
        rows: List<UpdateQueueEntity>, keepId: String?, removed: MutableList<Pair<String, List<String>>>
    ) {
        val self = rows.filter(SupersededDownloads::isSelfUpdate)
        for (old in SupersededDownloads.superseded(self, keepId)) {
            if (dao.getSession(old.id) != null) continue
            val newer = self.filter { it.id != old.id &&
                dev.wystore.selfupdate.SelfUpdateVersion.isNewer(it.versionName, old.versionName) }
                .maxWithOrNull { a, b ->
                    dev.wystore.selfupdate.SelfUpdateVersion.compare(
                        checkNotNull(dev.wystore.selfupdate.SelfUpdateVersion.parse(a.versionName)),
                        checkNotNull(dev.wystore.selfupdate.SelfUpdateVersion.parse(b.versionName))
                    )
                } ?: continue
            val current = dao.getById(newer.id) ?: continue
            dao.update(current.copy(
                priority = maxOf(current.priority, old.priority),
                requiresUpdateOwnership = current.requiresUpdateOwnership || old.requiresUpdateOwnership,
                requiresUserConfirmation = current.requiresUserConfirmation || old.requiresUserConfirmation
            ))
            removed += old.id to dao.getArtifactsForQueue(old.id).map { it.path }
            dao.deleteById(old.id)
        }
    }

    private fun finishSelfUpdateCleanup(removed: List<Pair<String, List<String>>>) {
        for ((id, paths) in removed) {
            dev.wystore.background.TransferDispatcher.cancel(context, id)
            paths.forEach { File(it).delete() }
            File(rootDirectory, id).deleteRecursively()
        }
    }

    private suspend fun discardObsoleteSelfUpdates(keepId: String? = null) {
        val removed = mutableListOf<Pair<String, List<String>>>()
        database.withTransaction { removeObsoleteSelfUpdates(dao.getByPackage(context.packageName), keepId, removed) }
        finishSelfUpdateCleanup(removed)
    }

    /**
     * Prepares the queue for a manual install or update of [packageName].
     *
     * Returns the row a transfer can legally start from, or null when the queue is already handling
     * the package. A stopped row is reused rather than left behind: enqueueing on top of a FAILED
     * row made the worker's first transition throw, which is why an app that had failed once could
     * never be installed again from its card.
     */
    suspend fun enqueueManualInstall(
        packageName: String,
        label: String,
        source: ManagedSource,
        priority: Int = 10,
        requiresUpdateOwnership: Boolean = false,
        requiresUserConfirmation: Boolean = false
    ): UpdateQueueEntity? = withContext(Dispatchers.IO) {
        val cleanupIds = mutableListOf<String>()
        val cleanupFiles = mutableListOf<String>()
        val result = database.withTransaction {
            val allPackageRows = dao.getByPackage(packageName)
            val initialRows = allPackageRows.filter { it.source == source.name }
            // An orphaned in-flight row left behind by a killed runner must not block a fresh
            // manual tap on Update/Install. Release it back to AVAILABLE before checking policy.
            val rows = initialRows.map { row ->
                val state = runCatching { QueueState.valueOf(row.state) }.getOrNull()
                if (state in QueueRecoveryPolicy.INTERRUPTIBLE_STATES &&
                    !dev.wystore.background.TransferExecutionTracker.isActive(row.id)
                ) {
                    row.copy(
                        state = QueueState.AVAILABLE.name,
                        errorCode = null,
                        errorDetail = null,
                        updatedAt = System.currentTimeMillis()
                    ).also { dao.update(it) }
                } else {
                    row
                }
            }
            val states = rows.mapNotNull { runCatching { QueueState.valueOf(it.state) }.getOrNull() }
            if (ManualEnqueuePolicy.decide(states) == ManualEnqueueAction.IGNORE) {
                // An explicit handover must adopt the existing work before its uninstall intent is
                // cleared. Ordinary taps still leave an active or downloaded row alone.
                val adopted = if (requiresUpdateOwnership || requiresUserConfirmation) {
                    rows.firstOrNull { runCatching { QueueState.valueOf(it.state) }.getOrNull() in ACTIVE_OR_READY }
                        ?.let { existing ->
                            dao.update(QueueRequestRetention.merge(existing.copy(
                                requiresUpdateOwnership = requiresUpdateOwnership,
                                requiresUserConfirmation = requiresUserConfirmation,
                                updatedAt = System.currentTimeMillis()
                            ), existing))
                            dao.getById(existing.id)
                        }
                } else null
                for (stale in StaleStoppedRowsPolicy.stoppedForPackage(dao.getByPackage(packageName), keepId = adopted?.id)) {
                    cleanupFiles += dao.getArtifactsForQueue(stale.id).map { it.path }
                    cleanupIds += stale.id
                    dao.deleteArtifactsForQueue(stale.id)
                    dao.deleteById(stale.id)
                }
                return@withTransaction adopted
            }

            val target = rows.maxByOrNull { it.versionCode }
            val preservePausedProgress = target?.state == QueueState.PAUSED.name
            val prepared = QueueRequestRetention.merge(if (target == null) {
                UpdateQueueEntity(
                    id = UUID.randomUUID().toString(),
                    packageName = packageName,
                    label = label,
                    versionName = "",
                    versionCode = 0,
                    source = source.name,
                    state = QueueState.AVAILABLE.name,
                    priority = priority,
                    position = 0
                )
            } else {
                target.copy(
                    // A label the user can read. Manual installs know only the package name at this
                    // point for an app that is not installed, so a better one is kept if it is there.
                    label = label.takeIf { it.isNotBlank() && it != packageName } ?: target.label,
                    state = QueueState.AVAILABLE.name,
                    priority = priority,
                    downloadedBytes = if (preservePausedProgress) target.downloadedBytes else 0L,
                    totalBytes = if (preservePausedProgress) target.totalBytes else 0L,
                    errorCode = null,
                    errorDetail = null,
                    // A new request: the install it leads to is judged against when it was made (see
                    // InstalledUpdateMatcher), not against when this row first appeared.
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            }.copy(requiresUpdateOwnership = requiresUpdateOwnership,
                requiresUserConfirmation = requiresUserConfirmation,
                sourceRevision = dev.wystore.data.StoreRepository(context).sourceRevision(packageName)), target)
            if (target == null) dao.insertOrReplace(prepared) else dao.update(prepared)

            // Prior FAILED / CANCELED / SKIPPED rows across ALL sources for this package must be
            // cleared so an earlier failed or canceled attempt (e.g. RuStore HTTP 404 before
            // falling back to Wy Store Library or F-Droid) never lingers beside the new install.
            val staleIds = StaleStoppedRowsPolicy.stoppedForPackage(allPackageRows, keepId = prepared.id)
                .mapTo(mutableSetOf()) { it.id }
            allPackageRows.filter { it.id != prepared.id }
                .filter { row ->
                    val state = runCatching { QueueState.valueOf(row.state) }.getOrNull()
                    if (row.id in staleIds || ManualEnqueuePolicy.isTransientFailure(state)) {
                        true
                    } else {
                        row.source == source.name &&
                            state !in ACTIVE_OR_READY &&
                            dao.getArtifactsForQueue(row.id).none { artifact -> File(artifact.path).isFile }
                    }
                }
                .forEach { stale ->
                    cleanupFiles += dao.getArtifactsForQueue(stale.id).map { it.path }
                    cleanupIds += stale.id
                    dao.deleteArtifactsForQueue(stale.id)
                    dao.deleteById(stale.id)
                }

            prepared
        }
        cleanupFiles.forEach { path -> runCatching { File(path).delete() } }
        cleanupIds.forEach { staleId ->
            runCatching { File(rootDirectory, staleId).deleteRecursively() }
            runCatching { File(context.cacheDir, "download_$staleId").deleteRecursively() }
        }
        result
    }

    /**
     * Drops one row and whatever it downloaded.
     *
     * For an outcome that is not a failure and not an install: an archive that turns out to be no
     * newer than what is on the phone leaves nothing to do, so leaving the row behind means a red
     * card about an app that is perfectly up to date, plus its APK sitting on disk.
     */
    suspend fun discard(id: String) = withContext(Dispatchers.IO) {
        val artifacts = dao.getArtifactsForQueue(id)
        dao.deleteById(id)
        for (artifact in artifacts) {
            File(artifact.path).delete()
        }
        File(rootDirectory, id).deleteRecursively()
    }

    /** A late explicit install request must not be erased by an earlier automatic check. */
    suspend fun discardAutomatic(id: String): Boolean = withContext(Dispatchers.IO) {
        database.withTransaction {
            val entity = dao.getById(id) ?: return@withTransaction false
            if (QueueOrigin.isUserRequested(entity.priority)) return@withTransaction false
            discard(id)
            true
        }
    }

    /**
     * Drops the rows of [packageName] that an install of [installedVersionCode] has made pointless:
     * not newer than it, and not being worked on.
     */
    suspend fun removeSettled(packageName: String, installedVersionCode: Long) = withContext(Dispatchers.IO) {
        dao.getByPackage(packageName)
            .filter { QueueRowSettlement.isSettled(it.state, it.versionCode, installedVersionCode, it.errorCode) }
            .forEach { discard(it.id) }
    }

    /**
     * Drops [id] and its downloaded/verified artifacts only if the row is still [QueueState.CANCELED].
     * A rapid re-tap that moved the row back to AVAILABLE/DOWNLOADING is left untouched.
     */
    suspend fun discardIfCanceled(id: String): Boolean = withContext(Dispatchers.IO) {
        val removed = database.withTransaction {
            val entity = dao.getById(id) ?: return@withTransaction null
            if (entity.state != QueueState.CANCELED.name) return@withTransaction null
            val paths = dao.getArtifactsForQueue(id).map { it.path }
            dao.deleteById(id)
            paths
        } ?: return@withContext false
        for (path in removed) {
            runCatching { File(path).delete() }
        }
        runCatching { File(rootDirectory, id).deleteRecursively() }
        runCatching { File(context.cacheDir, "download_$id").deleteRecursively() }
        true
    }

    /**
     * Discards non-active stopped (`FAILED`, `CANCELED`, `SKIPPED`) rows for [packageName] across
     * all sources except [keepId], removing any leftover artifacts and partial download dirs.
     */
    suspend fun discardStoppedForPackage(packageName: String, keepId: String? = null): Int = withContext(Dispatchers.IO) {
        val stale = StaleStoppedRowsPolicy.stoppedForPackage(dao.getByPackage(packageName), keepId)
        for (row in stale) {
            discard(row.id)
            runCatching { File(context.cacheDir, "download_${row.id}").deleteRecursively() }
        }
        stale.size
    }

    /** Prunes superseded `FAILED` and `CANCELED`/`SKIPPED` rows left behind across all packages. */
    suspend fun discardStaleStoppedRows(): Int = withContext(Dispatchers.IO) {
        val stale = StaleStoppedRowsPolicy.selectStaleForRecovery(dao.getAll())
        for (row in stale) {
            discard(row.id)
            runCatching { File(context.cacheDir, "download_${row.id}").deleteRecursively() }
        }
        stale.size
    }

    /**
     * Drops the downloads of [packageName] a newer one has made pointless - see
     * [SupersededDownloads]. [keepId] is the row the caller is still working on.
     */
    suspend fun discardSuperseded(packageName: String, keepId: String? = null) = withContext(Dispatchers.IO) {
        SupersededDownloads.superseded(dao.getByPackage(packageName).filterNot(SupersededDownloads::isSelfUpdate), keepId).forEach { discard(it.id) }
        if (keepId != null) discardStoppedForPackage(packageName, keepId)
        if (packageName == context.packageName) discardObsoleteSelfUpdates(keepId)
    }

    /**
     * Drops downloads the installed app has caught up with - see [OutdatedDownloadPolicy]. Returns
     * whether anything went, so the caller knows the ready notification needs redrawing.
     */
    suspend fun discardOutdated(
        packageName: String? = null,
        installedVersionOf: (String) -> Long?
    ): Boolean = withContext(Dispatchers.IO) {
        val rows = if (packageName != null) dao.getByPackage(packageName) else dao.getAll()
        val outdated = rows.filter { row ->
            OutdatedDownloadPolicy.isOutdated(
                state = row.state,
                rowVersionCode = row.versionCode,
                installedVersionCode = installedVersionOf(row.packageName),
                userRequested = QueueOrigin.isUserRequested(row.priority)
            )
        }
        outdated.forEach { discard(it.id) }
        outdated.isNotEmpty()
    }

    /** The same for every package, for the duplicates written before downloads replaced each other. */
    suspend fun discardAllSuperseded() = withContext(Dispatchers.IO) {
        SupersededDownloads.superseded(dao.getAll().filterNot(SupersededDownloads::isSelfUpdate)).forEach { discard(it.id) }
        discardObsoleteSelfUpdates()
    }

    suspend fun remove(packageName: String) = withContext(Dispatchers.IO) {
        val items = dao.getByPackage(packageName)
        for (item in items) {
            val artifacts = dao.getArtifactsForQueue(item.id)
            dao.deleteById(item.id)
            for (art in artifacts) {
                File(art.path).delete()
            }
            File(rootDirectory, item.id).deleteRecursively()
        }
    }

    suspend fun hasPending(packageName: String): Boolean = withContext(Dispatchers.IO) {
        dao.getByPackage(packageName).any { it.state == QueueState.READY_TO_INSTALL.name }
    }

    suspend fun hasPending(repository: GitHubRepository, releaseId: Long?): Boolean = withContext(Dispatchers.IO) {
        dao.getAll().any {
            it.state == QueueState.READY_TO_INSTALL.name &&
                it.githubRepositoryOwner == repository.owner &&
                it.githubRepositoryName == repository.name &&
                it.githubReleaseId == releaseId
        }
    }

    private suspend fun entityToPendingUpdate(entity: UpdateQueueEntity): PendingUpdate? {
        val artifacts = dao.getArtifactsForQueue(entity.id)
        val validFiles = artifacts.map { File(it.path) }.filter { it.isFile && it.length() > 0L }
        if (validFiles.isEmpty()) return null
        val source = ManagedSource.valueOf(entity.source)
        val repo = if (entity.githubRepositoryOwner != null && entity.githubRepositoryName != null) {
            GitHubRepository(owner = entity.githubRepositoryOwner, name = entity.githubRepositoryName)
        } else null
        val digests = entity.signingDigests.split(",").filter { it.isNotBlank() }.toSet()
        return PendingUpdate(
            packageName = entity.packageName,
            label = entity.label,
            versionName = entity.versionName,
            versionCode = entity.versionCode,
            filePaths = validFiles.map { it.absolutePath },
            signingDigests = digests,
            source = source,
            githubRepository = repo,
            githubReleaseId = entity.githubReleaseId,
            downloadedAt = entity.createdAt,
            userRequested = QueueOrigin.isUserRequested(entity.priority),
            immediateUserRequest = QueueOrigin.isImmediateUserRequest(entity.priority),
            requiresUpdateOwnership = entity.requiresUpdateOwnership,
            requiresUserConfirmation = entity.requiresUserConfirmation
        )
    }

    companion object {
        /**
         * How far ahead the queue looks when it has to step over rows. Deep enough for a whole
         * round of updates, shallow enough that a stalled queue does not read the entire table.
         */
        private const val ELIGIBLE_LOOKAHEAD = 100

        private val ACTIVE_OR_READY = setOf(
            QueueState.CHECKING,
            QueueState.DOWNLOADING,
            QueueState.VERIFYING,
            QueueState.INSTALLING,
            QueueState.READY_TO_INSTALL,
            QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION,
            QueueState.AWAITING_USER_CONFIRMATION
        )

        /** States in which verified artifacts are on disk and the item can still be installed. */
        private val INSTALLABLE_STATES = setOf(
            QueueState.READY_TO_INSTALL.name,
            QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION.name,
            QueueState.AWAITING_USER_CONFIRMATION.name
        )

        @Volatile
        private var instance: QueueRepository? = null

        fun getInstance(context: Context): QueueRepository =
            instance ?: synchronized(this) {
                instance ?: QueueRepository(context.applicationContext).also { instance = it }
            }
    }
}
