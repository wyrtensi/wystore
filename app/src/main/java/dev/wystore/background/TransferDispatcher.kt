package dev.wystore.background

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import dev.wystore.background.TransferNetworkPolicy.requireTransferNetwork
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import dev.wystore.data.StoreSettings
import java.util.concurrent.TimeUnit

object TransferDispatcher {
    enum class TransferMechanism {
        WORK_MANAGER_FOREGROUND,
        USER_INITIATED_JOB
    }

    const val EXTRA_LABEL = "transfer_label"

    fun downloadWorkName(queueId: String): String = "wystore:download:$queueId"

    fun determineMechanism(
        sdkInt: Int = Build.VERSION.SDK_INT,
        uidtSchedulingAllowed: Boolean = true,
        userInitiated: Boolean = true
    ): TransferMechanism {
        return if (userInitiated && sdkInt >= 34 && uidtSchedulingAllowed) {
            TransferMechanism.USER_INITIATED_JOB
        } else {
            TransferMechanism.WORK_MANAGER_FOREGROUND
        }
    }

    /**
     * Whether Android 14+ will immediately run a newly scheduled user-initiated data transfer job.
     *
     * `JobScheduler.schedule()` returns `RESULT_SUCCESS` even from the background, yet Android 14+
     * defers starting the UIDT job until the app returns to a visible window unless battery
     * optimizations are ignored. Checking process visibility and battery exemption here allows
     * [dispatch] to fall back to WorkManager so background batch downloads do not stall.
     *
     * Both [ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND] (100) and
     * [ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE] (200, e.g. split-screen /
     * multi-window) have a visible window. Do NOT replace the exact checks with
     * `importance <= IMPORTANCE_VISIBLE`: `IMPORTANCE_FOREGROUND_SERVICE` (125) lies numerically
     * between 100 and 200 and represents a background service with no visible window.
     */
    fun canScheduleUserInitiatedJob(
        importance: Int,
        isIgnoringBatteryOptimizations: Boolean
    ): Boolean = isIgnoringBatteryOptimizations || isForegroundImportance(importance)

    internal fun isForegroundImportance(importance: Int): Boolean =
        importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
            importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE

    internal fun currentProcessImportance(): Int = runCatching {
        val processInfo = ActivityManager.RunningAppProcessInfo().apply {
            importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE
        }
        ActivityManager.getMyMemoryState(processInfo)
        processInfo.importance
    }.getOrDefault(ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE)

    internal fun isProcessInForeground(): Boolean =
        isForegroundImportance(currentProcessImportance())

    internal fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext ?: context
        val powerManager = appContext.getSystemService(PowerManager::class.java)
            ?: appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) == true
    }.getOrDefault(false)

    private fun canScheduleUserInitiatedJob(context: Context): Boolean =
        canScheduleUserInitiatedJob(
            importance = currentProcessImportance(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(context)
        )

    internal fun buildWorkInputData(queueId: String, allowForeground: Boolean): Data =
        Data.Builder()
            .putString(UpdateDownloadWorker.KEY_QUEUE_ID, queueId)
            .putBoolean(UpdateDownloadWorker.KEY_ALLOW_FOREGROUND, allowForeground)
            .build()

    /**
     * The JobScheduler id of a user-initiated transfer, derived from the queue row.
     *
     * It used to be 8000 plus twelve bits of the row's hash - 4096 ids - so two rows shared an id
     * often enough that cancelling or skipping one tore down the other's running download. Thirty
     * bits make that practically impossible. WorkManager is not in the way: these jobs exist only
     * on Android 14 and later, where WorkManager schedules in a namespace of its own.
     */
    fun jobIdFor(queueId: String): Int = TRANSFER_JOB_ID_BASE + (queueId.hashCode() and 0x3fff_ffff)

    const val TRANSFER_JOB_ID_BASE = 1_000_000_000

    /**
     * Stops whichever mechanism is actually carrying this transfer. Cancelling only the queue row
     * leaves the worker running: it keeps writing progress onto a canceled item and can reschedule
     * itself, so both WorkManager and the JobScheduler entry have to be torn down here.
     */
    fun cancel(context: Context, queueId: String) {
        // Whatever went wrong before, a transfer the user starts again begins with a full budget.
        runCatching { TransferAttemptStore(context).clear(queueId) }
        cancelWorkManagerWork(context, queueId)
        cancelUserInitiatedJob(context, queueId)
    }

    /**
     * Tears down whichever mechanism is *not* about to carry this transfer.
     *
     * Both can hold the same row at once: a user-initiated job and a WorkManager attempt are
     * scheduled through different services, neither knows about the other, and a WorkManager retry
     * outlives the dispatch that created it. Two runners on one row then raced through the queue's
     * state machine, and the step the loser was refused came out on the card in English. Unlike
     * [cancel] this leaves the attempt budget alone: the transfer is not being stopped, it is being
     * handed to the other mechanism.
     */
    private fun handOver(context: Context, queueId: String, to: TransferMechanism) {
        when (to) {
            TransferMechanism.USER_INITIATED_JOB -> cancelWorkManagerWork(context, queueId)
            TransferMechanism.WORK_MANAGER_FOREGROUND -> cancelUserInitiatedJob(context, queueId)
        }
    }

    private fun cancelWorkManagerWork(context: Context, queueId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(downloadWorkName(queueId))
    }

    private fun cancelUserInitiatedJob(context: Context, queueId: String) {
        if (Build.VERSION.SDK_INT < 34) return
        runCatching { context.getSystemService(JobScheduler::class.java)?.cancel(jobIdFor(queueId)) }
    }

    /**
     * Starts a transfer the user is waiting for. Runs as soon as there is any connection, because
     * the user pressed a button and is watching.
     */
    fun dispatch(context: Context, queueId: String, label: String? = null) {
        val mechanism = determineMechanism(
            uidtSchedulingAllowed = canScheduleUserInitiatedJob(context)
        )
        if (mechanism == TransferMechanism.USER_INITIATED_JOB) {
            handOver(context, queueId, TransferMechanism.USER_INITIATED_JOB)
            val scheduled = tryScheduleUserInitiatedJob(context, queueId, label)
            if (scheduled) return
        }
        enqueueWorkManagerForeground(context, queueId)
    }

    /**
     * Starts a transfer nobody asked for, right now.
     *
     * Unattended downloads have to obey the settings that a user-initiated one may ignore: an
     * automatic update must not spend mobile data when the user asked for Wi-Fi only, and it can
     * wait for the charger. It also never uses the user-initiated job mechanism, which is reserved
     * for transfers the user actually initiated.
     */
    fun dispatchUnattended(context: Context, queueId: String, settings: StoreSettings) {
        val unmeteredOnly = !(settings.allowMobileData || !settings.wifiOnly)
        enqueueWorkManagerForeground(
            context = context,
            queueId = queueId,
            constraints = Constraints.Builder()
                .requireTransferNetwork(unmeteredOnly)
                .setRequiresCharging(settings.requiresCharging)
                .setRequiresBatteryNotLow(true)
                .build(),
            expedited = false,
            allowForeground = false
        )
    }

    fun enqueueWorkManagerForeground(
        context: Context,
        queueId: String,
        constraints: Constraints = Constraints.Builder()
            .requireTransferNetwork(unmeteredOnly = false)
            .build(),
        expedited: Boolean = true,
        allowForeground: Boolean = true
    ) {
        // enqueueUniqueWork(REPLACE) below already stands in for the WorkManager half of this;
        // the job scheduled by an earlier dispatch is the half nothing used to clear.
        handOver(context, queueId, TransferMechanism.WORK_MANAGER_FOREGROUND)

        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
            .setInputData(buildWorkInputData(queueId, allowForeground))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .apply { if (expedited) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            downloadWorkName(queueId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun tryScheduleUserInitiatedJob(
        context: Context,
        queueId: String,
        label: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        return try {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            val jobId = jobIdFor(queueId)
            val component = ComponentName(context, UserInitiatedTransferJobService::class.java)
            val extras = PersistableBundle().apply {
                putString(UpdateDownloadWorker.KEY_QUEUE_ID, queueId)
                DownloadForegroundInfoFactory.normalizeLabel(label)?.let {
                    putString(EXTRA_LABEL, it)
                }
            }
            val jobInfo = JobInfo.Builder(jobId, component)
                // Not NETWORK_TYPE_ANY, which also waits for a network Android has validated;
                // see TransferNetworkPolicy.
                .setRequiredNetwork(TransferNetworkPolicy.request(unmeteredOnly = false))
                .setUserInitiated(true)
                .setExtras(extras)
                .build()

            scheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS
        } catch (e: Exception) {
            false
        }
    }
}
