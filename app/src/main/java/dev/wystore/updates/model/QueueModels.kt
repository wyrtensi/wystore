package dev.wystore.updates.model

import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedSource

enum class QueueMode {
    SMART_PROMPTS,
    MANUAL_ONE_BY_ONE
}

enum class QueueState {
    AVAILABLE,
    CHECKING,
    DOWNLOADING,

    /**
     * Stopped by the user, with its bytes kept.
     *
     * Not AVAILABLE: the queue starts the next AVAILABLE row on its own, and a paused download
     * that restarts itself is not paused. It waits for the button instead.
     */
    PAUSED,
    VERIFYING,
    READY_TO_INSTALL,
    AWAITING_UNKNOWN_SOURCES_PERMISSION,
    AWAITING_USER_CONFIRMATION,
    INSTALLING,
    INSTALLED,
    OFFER_NEXT,
    SKIPPED,
    CANCELED,
    FAILED
}

enum class QueueErrorCode {
    NETWORK,
    RATE_LIMITED,
    SOURCE_CHANGED,
    STORAGE_FULL,
    INTEGRITY,
    SIGNATURE,
    INCOMPATIBLE,
    PERMISSION,
    INSTALL_CANCELED,
    INSTALL_FAILED,

    /** Installation completed, but Android did not confirm Wy Store as the update owner. */
    UPDATE_OWNERSHIP_UNCONFIRMED,

    /**
     * Android refused because the same package is already on the phone signed with another key,
     * often in another profile where this one cannot see it. See [dev.wystore.updates.InstallRefusal].
     */
    INSTALL_CONFLICT,
    ARTIFACT_MISSING,
    TIMEOUT,
    /** A connection timeout, distinct from waiting for Android's install confirmation. */
    NETWORK_TIMEOUT,

    /**
     * The source carries an older build than the one on the phone, so nothing can be installed.
     * A check finding this discards its download in silence, because an app that is ahead of the
     * catalogue is not a problem; a download somebody asked for by hand ends up here instead of
     * vanishing without a word.
     */
    DOWNGRADE,

    /**
     * The app failed, not the network or the source. Reporting these as NETWORK sent users chasing
     * their connection over a bug: an illegal queue transition was shown as "network error".
     */
    INTERNAL
}

data class QueueItemSnapshot(
    val id: String,
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val source: ManagedSource,
    val state: QueueState,
    val priority: Int,
    val position: Int,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val errorCode: QueueErrorCode? = null,
    val errorDetail: String? = null,
    /** Set on GitHub rows: the package name is a placeholder until verification reads the real one. */
    val githubRepository: GitHubRepository? = null,
    val requiresUpdateOwnership: Boolean = false,
    val requiresUserConfirmation: Boolean = false,
    val artifactIndex: Int = 1,
    val artifactCount: Int = 1,
    val updatedAt: Long = 0L
)

sealed interface QueueAction {
    data object StartChecking : QueueAction

    data object StartDownload : QueueAction

    data class DownloadProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val artifactIndex: Int = 1,
        val artifactCount: Int = 1
    ) : QueueAction

    data object StartVerification : QueueAction

    data object Verified : QueueAction

    data object AwaitUnknownSourcesPermission : QueueAction

    data object UnknownSourcesPermissionGranted : QueueAction

    data object RequestInstallConfirmation : QueueAction

    data object StartInstall : QueueAction

    data object InstallSucceeded : QueueAction

    data class InstallFailed(
        val errorCode: QueueErrorCode = QueueErrorCode.INSTALL_FAILED,
        val errorDetail: String? = null
    ) : QueueAction

    data class Failed(
        val errorCode: QueueErrorCode,
        val errorDetail: String? = null
    ) : QueueAction

    data object Skip : QueueAction

    data object Cancel : QueueAction

    data object Retry : QueueAction

    /** Stop the transfer and keep what it has fetched, so it can go on later. */
    data object Pause : QueueAction

    /** Put a paused row back in line; the transfer picks up from the bytes on disk. */
    data object Resume : QueueAction

    data object OfferNext : QueueAction
}
