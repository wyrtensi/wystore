package dev.wystore.background

import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import dev.wystore.background.TransferNetworkPolicy.requireTransferNetwork
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.wystore.data.StoreSettings
import dev.wystore.data.classifyThrowable
import kotlinx.coroutines.TimeoutCancellationException
import java.util.concurrent.TimeUnit

object UpdateCheckPolicy {
    /**
     * Whether a check should look at this app at all.
     *
     * A check aimed at one package always looks at that package - it is a request for exactly it.
     * Otherwise the library's auto-update switch decides: off used to mean "not on a schedule, but
     * yes when someone presses check", which put a row in the queue for an app the user had taken
     * out of automatic updating. Nothing downloaded it, but it sat there being offered, which is
     * not what the switch says. [showExcludedUpdates] is for the person who does want to see those
     * - found and shown, never fetched on its own.
     */
    fun evaluateAppEligibility(
        isManualCheck: Boolean,
        targetPackageName: String?,
        appPackageName: String,
        autoCheckEnabledForApp: Boolean,
        showExcludedUpdates: Boolean = false,
        pausedByGooglePlay: Boolean = false
    ): Boolean {
        if (!isManualCheck && pausedByGooglePlay) return false
        if (targetPackageName != null) {
            return targetPackageName == appPackageName
        }
        if (autoCheckEnabledForApp) {
            return true
        }
        return showExcludedUpdates
    }

    /**
     * Whether a check that just found an update should also fetch it.
     *
     * This used to be a root-only path: without root the install needs Android's confirmation
     * dialog anyway, so downloading ahead of time looked like filling storage with files that
     * could not be installed unattended. In practice it meant pressing "check" found an update
     * and then stood still, and the download only began after a second trip to another screen.
     * A downloaded update still asks before installing - it just asks with the work already done.
     */
    fun shouldEnqueueDownload(
        autoDownloadEnabled: Boolean,
        rootBackgroundDownloadsEnabled: Boolean,
        isRootAvailable: Boolean
    ): Boolean {
        return autoDownloadEnabled || (rootBackgroundDownloadsEnabled && isRootAvailable)
    }

    /**
     * The network a check may run on.
     *
     * A periodic check is unattended traffic and keeps the Wi-Fi-only setting. A manual one is a
     * button someone just pressed: it used to inherit the same rule, so on mobile data the job sat
     * with an unsatisfied CONNECTIVITY constraint and the screen said "queued" for as long as the
     * phone stayed off Wi-Fi. What it fetches is a few kilobytes of version numbers; the setting is
     * there to protect downloads, and downloads still honour it.
     */
    fun checkRequiresUnmeteredNetwork(
        isManualCheck: Boolean,
        wifiOnly: Boolean,
        allowMobileData: Boolean
    ): Boolean = !isManualCheck && wifiOnly && !allowMobileData

    /**
     * Upper bound on WorkManager retries for a single check run.
     *
     * Without a cap, a device on a captive portal or non-validated network where every source
     * fails with a retryable error retries indefinitely on WorkManager's backoff even though the
     * next periodic window will come round anyway.
     */
    const val MAX_CHECK_RETRY_ATTEMPTS = 3

    /**
     * Whether the whole check is worth running again.
     *
     * Retrying used to follow from a single app: one package the source could not answer for sent
     * the entire check back through WorkManager's backoff, again and again, and an app the store
     * simply does not carry made that permanent. If anything at all was checked successfully, the
     * network and the source are evidently up, and running the same round again would fail on the
     * same app - the failures are counted and reported instead. Only a round where every attempt
     * failed for a reason that could pass looks like a check worth repeating, and only within
     * [MAX_CHECK_RETRY_ATTEMPTS] so an unreachable network never becomes an endless retry loop.
     */
    fun shouldRetryCheck(
        attempted: Int,
        retryableFailures: Int,
        runAttemptCount: Int = 0
    ): Boolean =
        attempted > 0 && retryableFailures == attempted && runAttemptCount < MAX_CHECK_RETRY_ATTEMPTS

    /**
     * Stable fingerprint of every setting that shapes the periodic check work request.
     *
     * Used by [UpdateWorkScheduler.schedulePeriodicCheck] to distinguish cold starts and unrelated
     * preference saves (which must use [ExistingPeriodicWorkPolicy.KEEP] to avoid resetting the
     * periodic timer) from actual schedule or constraint changes (which need
     * [ExistingPeriodicWorkPolicy.UPDATE]).
     */
    fun periodicScheduleFingerprint(
        enabled: Boolean,
        intervalHours: Long,
        flexMinutes: Long,
        unmeteredOnly: Boolean,
        requiresCharging: Boolean,
        requiresBatteryNotLow: Boolean = true
    ): String {
        if (!enabled) return PERIODIC_DISABLED_FINGERPRINT
        return "v1|enabled=true|intervalH=$intervalHours|flexM=$flexMinutes|" +
            "unmetered=$unmeteredOnly|charging=$requiresCharging|batteryNotLow=$requiresBatteryNotLow"
    }

    /**
     * Picks [ExistingPeriodicWorkPolicy.KEEP] when the scheduled work already matches
     * [currentFingerprint] AND is still actively enqueued/running in WorkManager, and
     * [ExistingPeriodicWorkPolicy.UPDATE] when it is first scheduled, any schedule/network/power
     * constraint changed, or WorkManager lost/cancelled/pruned the periodic job.
     */
    fun periodicWorkPolicy(
        previousFingerprint: String?,
        currentFingerprint: String,
        hasActiveWork: Boolean = true
    ): ExistingPeriodicWorkPolicy =
        if (hasActiveWork && previousFingerprint == currentFingerprint) {
            ExistingPeriodicWorkPolicy.KEEP
        } else {
            ExistingPeriodicWorkPolicy.UPDATE
        }

    const val PERIODIC_DISABLED_FINGERPRINT = "v1|enabled=false"

    /** Minimum gap between automatic catch-up enqueues so repeated wake-ups do not thrash. */
    const val CATCHUP_COOLDOWN_MILLIS: Long = 30L * 60L * 1000L

    /**
     * Whether an overdue one-shot catch-up check should be enqueued.
     *
     * Inside Android Work Profiles (e.g. Shelter) or on battery-restricted devices, periodic jobs
     * can miss their window while the profile is paused. When the profile unlocks or the app next
     * starts, this decides whether a catch-up run is needed without spamming on every launch.
     */
    fun shouldScheduleCatchUp(
        managedAppCount: Int,
        selfUpdateEnabled: Boolean,
        intervalHours: Long,
        lastCheckFinishedAtMillis: Long?,
        lastCatchUpEnqueuedAtMillis: Long?,
        nowMillis: Long
    ): Boolean {
        if (!BackgroundPolicy.shouldSchedulePeriodicWork(managedAppCount, selfUpdateEnabled)) {
            return false
        }
        if (lastCatchUpEnqueuedAtMillis != null &&
            (nowMillis - lastCatchUpEnqueuedAtMillis) < CATCHUP_COOLDOWN_MILLIS
        ) {
            return false
        }
        if (lastCheckFinishedAtMillis == null) {
            return managedAppCount > 0
        }
        val intervalMillis = TimeUnit.HOURS.toMillis(intervalHours.coerceAtLeast(1L))
        return (nowMillis - lastCheckFinishedAtMillis) >= intervalMillis
    }

    /**
     * Whether a check may fetch what it just found for this app.
     *
     * "Auto-update" off is answered to the user in as many words: the check will not download or
     * install that app's updates. A check aimed at one package honoured it, but a check over the
     * whole library did not - it looked at every managed app, which is right, and then handed
     * everything it found to the downloader, which is not. An excluded app now gets its row in the
     * queue, so the update is still visible and can be started by hand, and nothing is fetched
     * behind the user's back.
     */
    fun mayDownloadAfterCheck(autoUpdateEnabledForApp: Boolean): Boolean = autoUpdateEnabledForApp

    /**
     * Whether a check may ask WorkManager to expedite it.
     *
     * From API 31 an expedited request is a job the platform runs early and nothing else is
     * needed. Below that WorkManager can only deliver "early" by running the worker as a
     * foreground service, so it demands a notification from the worker before starting it - and
     * a worker that has none fails on the spot, which is what made the check button report
     * failure on every Android 9, 10 and 11 install.
     *
     * A check fetches a few kilobytes of version numbers. It does not deserve a permanent
     * notification, and it does not need one: as unique work with only a network constraint it
     * starts immediately anyway.
     */
    fun checkMayBeExpedited(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.S

    /**
     * Whether pressing "check" will end in installs, which is what lets the button say so.
     *
     * Both switches, not just the install one: a check that may not download has nothing to hand
     * to the installer, so a button promising to install would be lying on a phone where automatic
     * downloads are off.
     */
    fun checkWillInstallWhatItFinds(
        autoDownloadEnabled: Boolean,
        autoInstallEnabled: Boolean
    ): Boolean = autoDownloadEnabled && autoInstallEnabled

    fun shouldRetryWorker(error: Throwable): Boolean {
        if (error is TimeoutCancellationException) return true
        return try {
            val failure = classifyThrowable(error)
            failure.retryable
        } catch (e: Exception) {
            false
        }
    }
}

object UpdateWorkScheduler {
    const val PERIODIC_CHECK_WORK = "wystore:updates:periodic"
    const val CATCHUP_CHECK_WORK = "wystore:updates:catchup"

    /**
     * One name for every manual check.
     *
     * It used to carry the package, so each target produced a different unique work name — and the
     * ViewModel, which can only observe a fixed name, observed a third one that nothing enqueued.
     * The progress card therefore never left "queued" and the check button, disabled while a check
     * is active, stayed dead until the app was restarted. One name also matches the UI: there is
     * one button and one progress card, so one manual check at a time.
     */
    const val MANUAL_CHECK_WORK = "wystore:updates:manual"

    private const val SCHEDULE_PREFS = "wystore_work_schedule"
    private const val KEY_PERIODIC_FINGERPRINT = "periodic_schedule_fingerprint"
    private const val KEY_LAST_CATCHUP_ENQUEUED_AT = "last_catchup_enqueued_at"

    /**
     * Schedules — or unschedules — the recurring check.
     *
     * [managedAppCount] decides whether the job exists at all: an install with nothing adopted was
     * still waking the device every interval to iterate an empty list.
     *
     * Unconditional [ExistingPeriodicWorkPolicy.UPDATE] on every cold start, boot, and unrelated
     * settings save reset the periodic work timer and churned JobScheduler. Fingerprinting the
     * effective schedule lets unchanged calls use [ExistingPeriodicWorkPolicy.KEEP] while still
     * applying [ExistingPeriodicWorkPolicy.UPDATE] immediately whenever interval or network/power
     * rules change, or when WorkManager no longer has an active periodic job.
     */
    fun schedulePeriodicCheck(context: Context, settings: StoreSettings, managedAppCount: Int = 1) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(SCHEDULE_PREFS, Context.MODE_PRIVATE)
        val previousFingerprint = prefs.getString(KEY_PERIODIC_FINGERPRINT, null)
        val enabled = BackgroundPolicy.shouldSchedulePeriodicWork(managedAppCount, settings.selfUpdateEnabled)
        if (!enabled) {
            if (previousFingerprint != UpdateCheckPolicy.PERIODIC_DISABLED_FINGERPRINT) {
                WorkManager.getInstance(appContext).cancelUniqueWork(PERIODIC_CHECK_WORK)
                prefs.edit {
                    putString(KEY_PERIODIC_FINGERPRINT, UpdateCheckPolicy.PERIODIC_DISABLED_FINGERPRINT)
                }
            }
            return
        }

        val unmeteredOnly = UpdateCheckPolicy.checkRequiresUnmeteredNetwork(
            isManualCheck = false,
            wifiOnly = settings.wifiOnly,
            allowMobileData = settings.allowMobileData
        )
        val interval = settings.updateIntervalHours.coerceAtLeast(1)
        val flexMinutes = BackgroundPolicy.flexMinutesFor(interval)
        val requiresBatteryNotLow = settings.respectBatterySaver
        val fingerprint = UpdateCheckPolicy.periodicScheduleFingerprint(
            enabled = true,
            intervalHours = interval,
            flexMinutes = flexMinutes,
            unmeteredOnly = unmeteredOnly,
            requiresCharging = settings.requiresCharging,
            requiresBatteryNotLow = requiresBatteryNotLow
        )
        val hasActiveWork = if (Looper.myLooper() != Looper.getMainLooper()) {
            runCatching {
                val infos = WorkManager.getInstance(appContext)
                    .getWorkInfosForUniqueWork(PERIODIC_CHECK_WORK)
                    .get(1, TimeUnit.SECONDS)
                infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
            }.getOrDefault(true)
        } else {
            true
        }
        val policy = UpdateCheckPolicy.periodicWorkPolicy(
            previousFingerprint = previousFingerprint,
            currentFingerprint = fingerprint,
            hasActiveWork = hasActiveWork
        )

        val constraints = Constraints.Builder()
            .requireTransferNetwork(unmeteredOnly)
            .setRequiresCharging(settings.requiresCharging)
            .setRequiresBatteryNotLow(requiresBatteryNotLow)
            .build()

        // A flex window lets the system fold this into a wake-up it was going to make anyway
        // instead of starting a radio session of its own on a fixed schedule.
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
            interval, TimeUnit.HOURS,
            flexMinutes, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            PERIODIC_CHECK_WORK,
            policy,
            request
        )
        if (previousFingerprint != fingerprint) {
            prefs.edit { putString(KEY_PERIODIC_FINGERPRINT, fingerprint) }
        }
    }

    /**
     * Enqueues a one-shot background catch-up check when the last check is overdue (for example,
     * after a paused work profile is unlocked or a battery-restricted device wakes up).
     */
    fun scheduleCatchUpIfOverdue(
        context: Context,
        settings: StoreSettings,
        managedAppCount: Int,
        lastCheckFinishedAtMillis: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(SCHEDULE_PREFS, Context.MODE_PRIVATE)
        val lastCatchUp = if (prefs.contains(KEY_LAST_CATCHUP_ENQUEUED_AT)) {
            prefs.getLong(KEY_LAST_CATCHUP_ENQUEUED_AT, 0L)
        } else {
            null
        }
        if (!UpdateCheckPolicy.shouldScheduleCatchUp(
                managedAppCount = managedAppCount,
                selfUpdateEnabled = settings.selfUpdateEnabled,
                intervalHours = settings.updateIntervalHours,
                lastCheckFinishedAtMillis = lastCheckFinishedAtMillis,
                lastCatchUpEnqueuedAtMillis = lastCatchUp,
                nowMillis = nowMillis
            )
        ) {
            return false
        }

        val unmeteredOnly = UpdateCheckPolicy.checkRequiresUnmeteredNetwork(
            isManualCheck = false,
            wifiOnly = settings.wifiOnly,
            allowMobileData = settings.allowMobileData
        )
        val constraints = Constraints.Builder()
            .requireTransferNetwork(unmeteredOnly)
            .setRequiresCharging(settings.requiresCharging)
            .setRequiresBatteryNotLow(settings.respectBatterySaver)
            .build()

        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(
                Data.Builder()
                    .putBoolean(UpdateCheckWorker.KEY_MANUAL_CHECK, false)
                    .build()
            )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            CATCHUP_CHECK_WORK,
            ExistingWorkPolicy.KEEP,
            request
        )
        prefs.edit { putLong(KEY_LAST_CATCHUP_ENQUEUED_AT, nowMillis) }
        return true
    }

    fun checkPackageNow(context: Context, settings: StoreSettings, packageName: String?): java.util.UUID {
        val unmeteredOnly = UpdateCheckPolicy.checkRequiresUnmeteredNetwork(
            isManualCheck = true,
            wifiOnly = settings.wifiOnly,
            allowMobileData = settings.allowMobileData
        )
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(
                Data.Builder()
                    .putBoolean(UpdateCheckWorker.KEY_MANUAL_CHECK, true)
                    .putString(UpdateCheckWorker.KEY_PACKAGE, packageName)
                    .build()
            )
            .setConstraints(Constraints.Builder().requireTransferNetwork(unmeteredOnly).build())
            .apply {
                if (UpdateCheckPolicy.checkMayBeExpedited()) {
                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
            }
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            MANUAL_CHECK_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
        return request.id
    }
}
