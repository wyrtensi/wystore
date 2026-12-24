package dev.wystore.updates

import android.content.Context
import dev.wystore.data.ManagedSource
import dev.wystore.data.StoreSettings
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ManualInstallScheduler {
    const val WORK_NAME = "wy_store_manual_install_queue"
    const val KEY_PACKAGE = "package_name"
    const val KEY_LABEL = "label"
    const val PACKAGE_TAG_PREFIX = "wy_store_package:"

    /**
     * Starts a transfer the user asked for.
     *
     * The row is prepared rather than blindly created: a package whose previous attempt stopped
     * still has that row in the database, and the download step is only legal from AVAILABLE. This
     * used to enqueue on top of a FAILED row, so every later attempt threw on its first transition
     * and the user was told it was a network error.
     */
    fun enqueue(
        context: Context,
        packageName: String,
        label: String,
        settings: StoreSettings,
        requiresUpdateOwnership: Boolean = false,
        source: ManagedSource = ManagedSource.RUSTORE,
        priority: Int = QueueOrigin.IMMEDIATE_USER_PRIORITY
    ) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            enqueuePrepared(
                appContext,
                packageName,
                label,
                settings,
                requiresUpdateOwnership,
                source = source,
                priority = priority
            )
        }
    }

    /** Returns only after the replacement has a durable queue row and has been dispatched. */
    suspend fun enqueuePrepared(
        context: Context,
        packageName: String,
        label: String,
        settings: StoreSettings,
        requiresUpdateOwnership: Boolean = false,
        requiresUserConfirmation: Boolean = false,
        source: ManagedSource = ManagedSource.RUSTORE,
        priority: Int = QueueOrigin.IMMEDIATE_USER_PRIORITY
    ): String? {
        val appContext = context.applicationContext
        val repository = QueueRepository.getInstance(appContext)
        val queueEntity = repository.enqueueManualInstall(
            packageName = packageName,
            label = label,
            source = source,
            priority = priority,
            requiresUpdateOwnership = requiresUpdateOwnership,
            requiresUserConfirmation = requiresUserConfirmation
        ) ?: return null
        // Asked for from inside the app, so the app installs it - even on a row an agent once had.
        repository.endHandoff(queueEntity.id)
        val shouldDisplace = QueueOrigin.isImmediateUserRequest(queueEntity.priority) &&
            queueEntity.state == QueueState.AVAILABLE.name &&
            hasLowerPriorityActiveTransfer(repository, queueEntity.id)
        if (shouldDisplace) {
            QueueCoordinator(appContext).downloadNow(queueEntity.id)
        } else {
            PreparedInstallDispatcher.dispatch(appContext, queueEntity.id)
        }
        return queueEntity.id
    }

    /**
     * True when the transfer slot is currently occupied by another row whose priority is below
     * [QueueOrigin.IMMEDIATE_USER_PRIORITY], so an explicit single-app user install should
     * displace it (preserving its partial bytes on disk) rather than wait behind it.
     */
    internal suspend fun hasLowerPriorityActiveTransfer(
        repository: QueueRepository,
        excludeId: String
    ): Boolean {
        val activeIds = runCatching { repository.activeTransferIds() }
            .getOrDefault(emptyList())
            .filter { it != excludeId }
        if (activeIds.isEmpty()) return false
        return activeIds.all { activeId ->
            val active = runCatching { repository.getById(activeId) }.getOrNull()
            active != null && !QueueOrigin.isImmediateUserRequest(active.priority)
        }
    }
}
