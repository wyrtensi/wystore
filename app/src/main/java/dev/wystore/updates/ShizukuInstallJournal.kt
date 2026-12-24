package dev.wystore.updates

import android.content.Context
import dev.wystore.data.local.InstallSessionEntity
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.updates.model.QueueState

/**
 * Shizuku commits via a remote `pm` process with no app broadcast callback, so journal every
 * session boundary before a surviving commit (including self-updates that kill this process)
 * can finish.
 */
class ShizukuInstallJournal private constructor(
    private val context: Context,
    val queueId: String,
    private val token: String,
    private val ownsAttempt: Boolean
) {
    private val dao = WyStoreDatabase.getInstance(context).updateQueueDao

    @Volatile
    private var committedSessionId: Int? = null

    @Volatile
    var committedAtMillis: Long? = null
        private set

    suspend fun sessionCreated(sessionId: Int) = record(sessionId, PREPARED)

    suspend fun beforeCommit(sessionId: Int) {
        val now = record(sessionId, COMMITTED)
        committedSessionId = sessionId
        committedAtMillis = now
    }

    /** True when [beforeCommit] ran and Android's PackageInstaller still holds that session. */
    fun isCommittedSessionActive(): Boolean {
        val sessionId = committedSessionId ?: return false
        return runCatching {
            context.packageManager.packageInstaller.getSessionInfo(sessionId) != null
        }.getOrDefault(false)
    }

    /** Deletes this attempt's session row when falling back or aborting before commit. */
    suspend fun clearSession() = SourceSelectionGate.locked {
        val current = dao.getSession(queueId)
        if (current != null && current.callbackToken == token) {
            dao.deleteSession(queueId)
        }
    }

    private suspend fun record(sessionId: Int, stage: String): Long = SourceSelectionGate.locked {
        val row = dao.getById(queueId) ?: error("Shizuku install request was removed")
        val previous = dao.getSession(queueId) ?: error("Shizuku installation claim was removed")
        check(previous.callbackToken == token && InstallAttemptTracker.isActive(queueId, token))
        check(
            (stage == PREPARED && previous.state == CLAIMED) ||
                (stage == COMMITTED && previous.state == PREPARED && previous.sessionId == sessionId)
        )
        check(
            row.state == QueueState.INSTALLING.name &&
                !row.requiresUserConfirmation &&
                !row.requiresUpdateOwnership &&
                !row.sourceReplacement
        )
        SourceSelectionCoordinator.requireCurrent(context, row)
        val now = System.currentTimeMillis()
        dao.insertOrReplaceSession(
            InstallSessionEntity(queueId, row.packageName, sessionId, token, stage, updatedAt = now)
        )
        now
    }

    fun close() {
        if (ownsAttempt) {
            InstallAttemptTracker.end(queueId, token)
        }
    }

    companion object {
        const val CLAIMED = "SHIZUKU_CLAIMED"
        const val PREPARED = "SHIZUKU_PREPARED"
        const val COMMITTED = "SHIZUKU_COMMITTED"

        suspend fun claim(
            context: Context,
            queueId: String,
            attemptToken: String? = null
        ): ShizukuInstallJournal? {
            val ownsAttempt = attemptToken == null
            val token = if (attemptToken != null) {
                if (!InstallAttemptTracker.isActive(queueId, attemptToken)) return null
                attemptToken
            } else {
                InstallAttemptTracker.begin(queueId) ?: return null
            }
            try {
                if (QueueRepository.getInstance(context).claimShizukuInstall(queueId, token)) {
                    return ShizukuInstallJournal(context.applicationContext, queueId, token, ownsAttempt)
                }
                if (ownsAttempt) InstallAttemptTracker.end(queueId, token)
                return null
            } catch (error: Throwable) {
                if (ownsAttempt) InstallAttemptTracker.end(queueId, token)
                throw error
            }
        }
    }
}
