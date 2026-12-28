package dev.wystore.updates

import android.content.Context
import android.content.Intent
import dev.wystore.data.InstalledPackageLookup
import dev.wystore.data.local.toSnapshot
import dev.wystore.updates.model.QueueState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface PackageChangeDecision {
    data object Ignore : PackageChangeDecision
    data class Installed(val packageName: String) : PackageChangeDecision
    data class Removed(val packageName: String) : PackageChangeDecision
}

/**
 * Reconciles Wy Store's queue and managed-app records when Android broadcasts a package change.
 *
 * Since Android 8 (API 26) implicit `ACTION_PACKAGE_*` broadcasts are never delivered to
 * manifest-declared receivers, so this logic is driven by [dev.wystore.WyStoreApplication]'s
 * process-lifetime dynamically registered receiver via [classify] and [reconcileInstalledPackage].
 */
object PackageChangedReceiver {
    // Android sends both ACTION_PACKAGE_ADDED (with EXTRA_REPLACING = true) and
    // ACTION_PACKAGE_REPLACED back-to-back on an update; serializing reconciliation keeps
    // those two broadcasts from racing on the same queue rows and notifications.
    private val reconcileMutex = Mutex()

    fun classify(
        action: String?,
        packageName: String?,
        replacing: Boolean
    ): PackageChangeDecision {
        val targetPackage = packageName?.takeIf { it.isNotBlank() } ?: return PackageChangeDecision.Ignore
        if (InstalledPackageLookup.isTransientReplacementRemoval(action, replacing)) {
            return PackageChangeDecision.Ignore
        }
        return when (action) {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REPLACED -> PackageChangeDecision.Installed(targetPackage)
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_FULLY_REMOVED -> PackageChangeDecision.Removed(targetPackage)
            else -> PackageChangeDecision.Ignore
        }
    }

    internal fun isRegistrationCandidate(
        state: String,
        signingDigests: String,
        rowVersionCode: Long,
        installedVersionCode: Long
    ): Boolean {
        val installInFlight = state == QueueState.INSTALLING.name ||
            state == QueueState.AWAITING_USER_CONFIRMATION.name
        return installInFlight &&
            signingDigests.isNotBlank() &&
            rowVersionCode > 0L &&
            rowVersionCode <= installedVersionCode
    }

    suspend fun reconcileInstalledPackage(context: Context, packageName: String) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        reconcileMutex.withLock {
            try {
                val dao = dev.wystore.data.local.WyStoreDatabase.getInstance(appContext).updateQueueDao
                val queueEntities = dao.getByPackage(packageName)
                // Always drop the in-process package cache so any live UI sees the change, then
                // stop early when Wy Store has no queue rows for this package: unrelated installs
                // from other stores must not wake NotificationCoordinator or QueuePump.
                runCatching { dev.wystore.data.invalidateInstalledApps() }
                if (queueEntities.isEmpty()) return@withLock

                val repository = QueueRepository.getInstance(appContext)
                val packageManager = appContext.packageManager
                val packageInfo = InstalledPackageLookup.packageInfo(packageManager, packageName) ?: return@withLock

                val installedVersionCode = packageInfo.longVersionCode
                // An agent installed this over adb from a row it was handed. The row waits at
                // READY_TO_INSTALL, which nothing below reconciles, so it is confirmed here - only
                // if what landed is the file that row verified.
                val handoff = dev.wystore.agent.AdbHandoff(appContext)
                queueEntities
                    .filter { handoff.isHandedOff(it.id) && it.state == QueueState.READY_TO_INSTALL.name }
                    .forEach { runCatching { handoff.confirm(it.id) } }
                // "The package is now on the device" is the one event that always fires, whichever
                // installer path ran and whether or not Wy Store was in the foreground. Registering
                // here is what makes an installed app eligible for later update checks; doing it
                // only from the install callback missed every race with this receiver.
                // Only a row that verified a file can vouch for what landed: every install Wy Store
                // makes comes after verification. The first row used to be taken, and a row still
                // downloading has no digests, so an app installed from elsewhere meanwhile was
                // adopted with its own signature pinned.
                queueEntities
                    .filter {
                        isRegistrationCandidate(
                            state = it.state,
                            signingDigests = it.signingDigests,
                            rowVersionCode = it.versionCode,
                            installedVersionCode = installedVersionCode
                        )
                    }
                    .maxByOrNull { it.versionCode }
                    ?.let { entity -> runCatching { InstalledAppRegistrar.register(appContext, entity) } }
                for (entity in queueEntities) {
                    val snapshot = entity.toSnapshot()
                    val reconcileAction = InstallReconciliationPolicy.reconcileObservedPackageChange(
                        item = snapshot,
                        newVersionCode = installedVersionCode
                    )
                    if (reconcileAction != null) {
                        // The install result receiver fires for the same install and may have
                        // closed the row first; the refused step must not kill the process.
                        runCatching { repository.transition(entity.id, reconcileAction) }
                    }
                }
                // Drop superseded waiting/ready downloads while preserving just-installed INSTALLED
                // rows (needed by UI badges, BackgroundInstaller post-commit checks, and
                // RecentUpdatesPolicy) and user-requested same-version ownership handovers.
                runCatching { repository.discardOutdated(packageName) { installedVersionCode } }
                runCatching { PendingUpdateNotifier(appContext).refresh() }
                val notifier = dev.wystore.background.NotificationCoordinator(appContext)
                runCatching { notifier.publishErrors(repository.failedSnapshots()) }
                runCatching { dev.wystore.background.QueuePump.startNext(appContext) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                android.util.Log.w("PackageChangedReceiver", "Could not reconcile package change for $packageName", error)
            }
        }
    }
}
