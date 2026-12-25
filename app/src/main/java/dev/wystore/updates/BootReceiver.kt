package dev.wystore.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.wystore.data.StoreRepository
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.data.local.toSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Pure routing rules for [BootReceiver] so lifecycle broadcast decisions can be unit-tested
 * without Android framework receivers.
 */
object BootReceiverPolicy {
    fun shouldHandle(action: String?): Boolean = when (action) {
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_USER_UNLOCKED -> true
        else -> false
    }

    fun shouldReconcileStaleInstalling(action: String?): Boolean = when (action) {
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED -> true
        else -> false
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (!BootReceiverPolicy.shouldHandle(action)) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Runs off the main thread; UpdateWorkScheduler fingerprints the active schedule
                // and checks WorkManager liveness so missing jobs are recreated while active timers
                // are preserved. Also triggers a catch-up check if a paused work profile or reboot
                // left the periodic check overdue.
                runCatching {
                    val settings = StoreRepository(appContext).settings()
                    UpdateScheduler.schedule(appContext, settings)
                    UpdateScheduler.scheduleCatchUpIfOverdue(appContext, settings)
                }

                if (!BootReceiverPolicy.shouldReconcileStaleInstalling(action)) return@launch

                val database = WyStoreDatabase.getInstance(appContext)
                val installingItems = database.updateQueueDao.getAll()
                    .filter { it.state == QueueState.INSTALLING.name }
                if (installingItems.isEmpty()) return@launch

                val repository = QueueRepository.getInstance(appContext)
                val pm = appContext.packageManager
                for (entity in installingItems) {
                    val pkgInfo = dev.wystore.data.InstalledPackageLookup.packageInfo(pm, entity.packageName)

                    val installedVersion = pkgInfo?.longVersionCode

                    val action = InstallReconciliationPolicy.reconcileStaleInstalling(
                        item = entity.toSnapshot(),
                        installedVersionCode = installedVersion
                    )
                    repository.transition(entity.id, action)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
