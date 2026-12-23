package dev.wystore.updates

import dev.wystore.updates.model.QueueAction
import dev.wystore.updates.model.QueueErrorCode
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState

object InstallReconciliationPolicy {
    const val STALE_INSTALLING_TIMEOUT_MILLIS = 15 * 60 * 1000L // 15 minutes

    /**
     * Shorter timeout for an INSTALLING row that has neither a live PackageInstaller session nor
     * an active in-process install attempt (e.g. a dropped legacy installer intent or a session
     * abandoned across process death).
     */
    const val STALE_NO_SESSION_INSTALLING_TIMEOUT_MILLIS = 2 * 60 * 1000L // 2 minutes

    enum class CallbackResult {
        SUCCESS,
        CANCELLED,
        FAILED
    }

    enum class ReturningInstallDecision {
        /** Install is still legitimately in progress or within confirmation grace. */
        LEAVE,

        /** The requested version is already installed on the device. */
        MARK_INSTALLED,

        /** An unanswered confirmation dialog passed its grace and should be released. */
        RELEASE_AWAITING_DIALOG,

        /** The row is stale with no live session/attempt and should return to READY (or fail if artifacts are gone). */
        RETURN_TO_READY_OR_TIMEOUT
    }

    fun reconcileCallback(
        result: CallbackResult,
        statusMessage: String? = null
    ): QueueAction {
        return when (result) {
            CallbackResult.SUCCESS -> QueueAction.InstallSucceeded
            CallbackResult.CANCELLED -> QueueAction.Cancel
            CallbackResult.FAILED -> QueueAction.InstallFailed(
                errorCode = QueueErrorCode.INSTALL_FAILED,
                // The typed code is what the UI renders; this stays the raw technical detail.
                errorDetail = statusMessage ?: "PackageInstaller reported failure"
            )
        }
    }

    fun reconcileObservedPackageChange(
        item: QueueItemSnapshot,
        newVersionCode: Long
    ): QueueAction? {
        val installInFlight = item.state == QueueState.INSTALLING ||
            item.state == QueueState.AWAITING_USER_CONFIRMATION
        return if (installInFlight && item.versionCode > 0L && newVersionCode >= item.versionCode) {
            QueueAction.InstallSucceeded
        } else {
            null
        }
    }

    fun isStaleInstalling(
        item: QueueItemSnapshot,
        updatedAt: Long,
        nowMillis: Long
    ): Boolean {
        return item.state == QueueState.INSTALLING && (nowMillis - updatedAt) > STALE_INSTALLING_TIMEOUT_MILLIS
    }

    fun reconcileStaleInstalling(
        item: QueueItemSnapshot,
        installedVersionCode: Long?
    ): QueueAction {
        return if (installedVersionCode != null && installedVersionCode >= item.versionCode) {
            QueueAction.InstallSucceeded
        } else {
            QueueAction.InstallFailed(
                errorCode = QueueErrorCode.TIMEOUT,
                errorDetail = "Install confirmation timed out"
            )
        }
    }

    /**
     * Decides what to do with an INSTALLING row when the user returns to Wy Store.
     *
     * Previously only rows with `SESSION_AWAITING_USER` past the 60s grace were ever inspected:
     * a completed install whose broadcast was missed or delayed stayed stuck in INSTALLING for
     * the full grace, and a row with no `install_sessions` entry (legacy installer or lost
     * session) stayed stuck in INSTALLING forever.
     */
    fun reconcileReturningInstalling(
        item: QueueItemSnapshot,
        installedVersionCode: Long?,
        installedUpdatedAt: Long?,
        rowUpdatedAt: Long,
        awaitingUserSince: Long?,
        nowMillis: Long,
        hasActiveAttempt: Boolean,
        hasLiveSession: Boolean
    ): ReturningInstallDecision {
        if (item.state != QueueState.INSTALLING) return ReturningInstallDecision.LEAVE

        val referenceTime = awaitingUserSince ?: rowUpdatedAt
        val versionMatched = item.versionCode > 0L &&
            installedVersionCode != null &&
            installedVersionCode >= item.versionCode
        val clearlyNewerVersion = item.versionCode > 0L &&
            installedVersionCode != null &&
            installedVersionCode > item.versionCode
        val updatedAfterRequest = installedUpdatedAt != null && installedUpdatedAt >= referenceTime

        // If the package on device is already at or above the requested version and was written
        // since the install started (or is strictly newer), reconcile immediately instead of
        // waiting out the 60s grace period.
        if (versionMatched && (clearlyNewerVersion || updatedAfterRequest)) {
            return ReturningInstallDecision.MARK_INSTALLED
        }

        if (awaitingUserSince != null) {
            return when (
                StuckInstallPolicy.decide(
                    expectedVersionCode = item.versionCode,
                    awaitingUserSince = awaitingUserSince,
                    now = nowMillis,
                    installedVersionCode = installedVersionCode
                )
            ) {
                StuckInstallPolicy.Outcome.LEAVE -> ReturningInstallDecision.LEAVE
                StuckInstallPolicy.Outcome.SUCCEEDED -> ReturningInstallDecision.MARK_INSTALLED
                StuckInstallPolicy.Outcome.RETURN_TO_READY -> ReturningInstallDecision.RELEASE_AWAITING_DIALOG
            }
        }

        if (isStaleInstalling(item, rowUpdatedAt, nowMillis)) {
            return if (versionMatched) {
                ReturningInstallDecision.MARK_INSTALLED
            } else {
                ReturningInstallDecision.RETURN_TO_READY_OR_TIMEOUT
            }
        }

        if (!hasActiveAttempt && !hasLiveSession &&
            (nowMillis - rowUpdatedAt) >= STALE_NO_SESSION_INSTALLING_TIMEOUT_MILLIS
        ) {
            return if (versionMatched) {
                ReturningInstallDecision.MARK_INSTALLED
            } else {
                ReturningInstallDecision.RETURN_TO_READY_OR_TIMEOUT
            }
        }

        return ReturningInstallDecision.LEAVE
    }

    fun checkSignatureCompatibility(
        installedDigests: Set<String>,
        updateDigests: Set<String>
    ): Boolean {
        if (installedDigests.isEmpty()) return true
        return installedDigests == updateDigests
    }
}
