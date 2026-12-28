package dev.wystore.background

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import dev.wystore.data.classifyThrowable
import dev.wystore.data.local.QueueBusyException
import dev.wystore.data.logInternalFailure
import dev.wystore.updates.QueueRepository
import dev.wystore.updates.UnverifiedSourceConsent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs a queued transfer as an Android 14+ user-initiated data-transfer job.
 *
 * Two rules the platform enforces here: a UIDT job must publish a notification shortly after it
 * starts, or the system stops it; and each job must be independently cancellable, because one
 * service instance can be handed several jobs over its lifetime.
 */
class UserInitiatedTransferJobService : JobService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private class ActiveTransfer(
        val job: Job,
        val stoppedBySystem: AtomicBoolean = AtomicBoolean(false)
    )

    /**
     * One cancellable job per running transfer. The previous version cancelled a single
     * service-wide scope in [onStopJob], which killed the scope permanently: after the first
     * interrupted transfer every rescheduled job started and then did nothing, leaving its queue
     * item stuck in DOWNLOADING.
     */
    private val runningJobs = ConcurrentHashMap<Int, ActiveTransfer>()

    override fun onStartJob(params: JobParameters?): Boolean {
        val queueId = params?.extras?.getString(UpdateDownloadWorker.KEY_QUEUE_ID)
        if (queueId.isNullOrBlank()) return false

        // Android 14+ requires a UIDT job to attach a notification promptly after onStartJob().
        // Call setNotification() synchronously on the main thread before hopping to
        // Dispatchers.IO / Room so slow startup or DB open cannot trigger a timeout;
        // DownloadForegroundInfoFactory.createForegroundInfo ensures channels exist first.
        val initialLabel = DownloadForegroundInfoFactory.normalizeLabel(
            params.extras.getString(TransferDispatcher.EXTRA_LABEL)
        )
        publishJobNotification(params, initialLabel)

        val repository = QueueRepository.getInstance(applicationContext)
        val attempts = TransferAttemptStore(applicationContext)
        val stoppedBySystem = AtomicBoolean(false)
        lateinit var active: ActiveTransfer
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            try {
                val item = repository.getById(queueId)
                val resolvedLabel = DownloadForegroundInfoFactory.normalizeLabel(item?.label)
                if (item != null && (resolvedLabel != initialLabel || item.packageName.isNotBlank())) {
                    publishJobNotification(
                        params = params,
                        label = resolvedLabel ?: initialLabel,
                        packageName = item.packageName.takeIf { it.isNotBlank() }
                    )
                }

                val priorAttempts = runCatching { attempts.attempts(queueId) }.getOrDefault(0)
                UpdateDownloadWorker.TransferExecutor(applicationContext, repository)
                    .execute(queueId, priorAttempts = priorAttempts)
                attempts.clear(queueId)
                // The transfer slot is free; whatever is queued behind can have it. This is the
                // path Android 14 and later actually take, so without it nothing passed the turn on.
                QueuePump.startNext(applicationContext)
                jobFinished(params, false)
            } catch (cancellation: CancellationException) {
                UpdateDownloadWorker.settleStopped(applicationContext, repository, queueId)
                // Self-cancellation (for instance, progress reporting noticed the row was paused
                // or removed before JobScheduler.cancel arrived) does not invoke onStopJob, so
                // JobScheduler would otherwise keep the job and its wakelock alive until timeout.
                if (!stoppedBySystem.get()) {
                    runCatching { jobFinished(params, false) }
                }
                throw cancellation
            } catch (busy: QueueBusyException) {
                // Another item holds the single transfer slot. This row stays AVAILABLE and is
                // started by whoever finishes; being second in line is not a failure, and marking
                // it as one is what put "Wy Store itself failed" on a perfectly ordinary queue.
                jobFinished(params, false)
            } catch (error: Throwable) {
                if (!currentCoroutineContext().isActive) {
                    UpdateDownloadWorker.settleStopped(applicationContext, repository, queueId)
                    if (!stoppedBySystem.get()) {
                        runCatching { jobFinished(params, false) }
                    }
                    currentCoroutineContext().ensureActive()
                }
                val currentState = runCatching { repository.getById(queueId)?.state }.getOrNull()
                if (RunnerStopPolicy.shouldIgnoreTransferFailure(currentState)) {
                    UpdateDownloadWorker.settleStopped(applicationContext, repository, queueId)
                    if (currentState == null) {
                        runCatching { File(applicationContext.cacheDir, "download_$queueId").deleteRecursively() }
                    }
                    if (!stoppedBySystem.get()) {
                        runCatching { jobFinished(params, false) }
                    }
                    return@launch
                }
                val failure = classifyThrowable(error)
                logInternalFailure(queueId, failure, error)
                // JobScheduler carries no run count, so nothing here used to stop asking to be run
                // again: a download that could not succeed rescheduled itself for ever, waking the
                // device on JobScheduler's backoff until something else cleared the queue.
                val attempt = runCatching { attempts.record(queueId) }.getOrDefault(1)
                val retry = TransferRetryPolicy.shouldReschedule(failure.retryable, attempt)
                if (retry) {
                    // The executor left the item mid-flight; park it so the rescheduled run can
                    // legally start a fresh download instead of throwing on its first transition.
                    // Only yield to a strictly higher-priority user-requested row waiting in
                    // AVAILABLE so backoff cannot starve explicit downloads without racing itself.
                    runCatching { repository.resetForRetry(queueId, failure.code, failure.detail, preserveProgress = true) }
                    runCatching { QueuePump.startHigherPriorityIfWaiting(applicationContext, queueId) }
                } else {
                    runCatching { repository.markFailed(queueId, failure.code, failure.detail) }
                    runCatching { attempts.clear(queueId) }
                    if (!UnverifiedSourceConsent.isAnswerable(failure.code, failure.detail)) {
                        runCatching { File(applicationContext.cacheDir, "download_$queueId").deleteRecursively() }
                    }
                    runCatching {
                        NotificationCoordinator(applicationContext)
                            .publishErrors(repository.failedSnapshots())
                    }
                    QueuePump.startNext(applicationContext)
                }
                jobFinished(params, retry)
            } finally {
                runningJobs.remove(params.jobId, active)
            }
        }
        active = ActiveTransfer(job, stoppedBySystem)
        runningJobs.put(params.jobId, active)?.let { previous ->
            previous.stoppedBySystem.set(true)
            previous.job.cancel()
        }
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: return false
        val active = runningJobs.remove(jobId) ?: return false
        active.stoppedBySystem.set(true)
        active.job.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            params.stopReason == JobParameters.STOP_REASON_CANCELLED_BY_APP
        ) {
            return false
        }
        return true
    }

    override fun onDestroy() {
        runningJobs.values.forEach { active ->
            active.stoppedBySystem.set(true)
            active.job.cancel()
        }
        runningJobs.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun publishJobNotification(
        params: JobParameters,
        label: String?,
        packageName: String? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        runCatching {
            val info = DownloadForegroundInfoFactory.createForegroundInfo(
                context = applicationContext,
                label = label,
                packageName = packageName
            )
            setNotification(
                params,
                info.notificationId,
                info.notification,
                JobService.JOB_END_NOTIFICATION_POLICY_REMOVE
            )
        }
    }
}
