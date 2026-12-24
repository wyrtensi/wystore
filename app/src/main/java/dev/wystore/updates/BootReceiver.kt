package dev.wystore.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.wystore.data.StoreRepository
import dev.wystore.data.local.WyStoreDatabase
import dev.wystore.data.local.toSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Runs off the main thread; UpdateWorkScheduler fingerprints the active schedule
                // and uses KEEP when unchanged so a reboot does not reset the periodic timer.
                runCatching { UpdateScheduler.schedule(appContext, StoreRepository(appContext).settings()) }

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
