package dev.wystore.background

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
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

    fun downloadWorkName(queueId: String): String = "wystore:download:$queueId"

    fun determineMechanism(
        sdkInt: Int = Build.VERSION.SDK_INT,
        uidtSchedulingAllowed: Boolean = true
    ): TransferMechanism {
        return if (sdkInt >= 34 && uidtSchedulingAllowed) {
            TransferMechanism.USER_INITIATED_JOB
        } else {
            TransferMechanism.WORK_MANAGER_FOREGROUND
        }
    }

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
    fun dispatch(context: Context, queueId: String) {
        val mechanism = determineMechanism()
        if (mechanism == TransferMechanism.USER_INITIATED_JOB) {
            handOver(context, queueId, TransferMechanism.USER_INITIATED_JOB)
            val scheduled = tryScheduleUserInitiatedJob(context, queueId)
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
            expedited = false
        )
    }

    fun enqueueWorkManagerForeground(
        context: Context,
        queueId: String,
        constraints: Constraints = Constraints.Builder()
            .requireTransferNetwork(unmeteredOnly = false)
            .build(),
        expedited: Boolean = true
    ) {
        // enqueueUniqueWork(REPLACE) below already stands in for the WorkManager half of this;
        // the job scheduled by an earlier dispatch is the half nothing used to clear.
        handOver(context, queueId, TransferMechanism.WORK_MANAGER_FOREGROUND)

        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
            .setInputData(
                Data.Builder()
                    .putString(UpdateDownloadWorker.KEY_QUEUE_ID, queueId)
                    .build()
            )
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

    private fun tryScheduleUserInitiatedJob(context: Context, queueId: String): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        return try {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            val jobId = jobIdFor(queueId)
            val component = ComponentName(context, UserInitiatedTransferJobService::class.java)
            val extras = PersistableBundle().apply {
                putString(UpdateDownloadWorker.KEY_QUEUE_ID, queueId)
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
