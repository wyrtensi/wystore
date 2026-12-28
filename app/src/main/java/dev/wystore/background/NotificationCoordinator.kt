package dev.wystore.background

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.wystore.R
import dev.wystore.data.DownloadProgress
import dev.wystore.data.ManagedApp
import dev.wystore.localization.AppLocaleController
import dev.wystore.settings.AppSettings
import dev.wystore.settings.SettingsRepository
import dev.wystore.updates.QueueErrorStrings
import dev.wystore.updates.model.QueueItemSnapshot
import java.util.Calendar
import java.util.Locale

/**
 * Every notification Wy Store posts.
 *
 * The contract is one notification per category, never one per app: a bulk update of twenty apps
 * produces a single "ready" entry listing them, and repeating a background check that finds the
 * same updates re-posts that entry silently instead of alerting again. [NotificationPolicy] holds
 * the rules; this class only renders them.
 */
class NotificationCoordinator(
    private val context: Context,
    private val limiter: ProgressNotificationLimiter = ProgressNotificationLimiter(),
    private val settingsRepository: SettingsRepository = SettingsRepository(context),
    private val state: NotificationState = NotificationState(context),
    private val updateSoundEnabledReader: (AppSettings) -> Boolean = {
        it.updateNotificationSoundEnabled
    }
) {
    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    /**
     * The per-category switches in Settings are read here. They used to be persisted and then never
     * consulted, so turning a category off changed nothing.
     */
    private fun settings(): AppSettings = settingsRepository.currentSettings()

    private fun localizedContext(settings: AppSettings = settings()): Context =
        AppLocaleController.localizedContext(appContext, settings.language)

    private fun quietNow(settings: AppSettings, hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) =
        NotificationPolicy.isQuietHour(
            hourOfDay = hourOfDay,
            enabled = settings.quietHoursEnabled,
            startHour = settings.quietHoursStart,
            endHour = settings.quietHoursEnd
        )

    init {
        createChannels()
    }

    /**
     * Claims the single transfer notification slot for [queueId] and returns a generation token
     * passed to [showTransfer] and [cancelTransfer] so stale callbacks cannot re-post or cancel
     * a newer transfer's notification.
     */
    fun beginTransfer(queueId: String): Long = synchronized(COORDINATION_LOCK) {
        limiter.reset()
        transferGate.begin(queueId)
    }

    fun showTransfer(
        item: QueueItemSnapshot,
        downloadedBytes: Long = item.downloadedBytes,
        totalBytes: Long = item.totalBytes,
        speed: Long = 0,
        eta: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
        transferGeneration: Long? = null
    ) {
        synchronized(COORDINATION_LOCK) {
            if (!transferGate.canPublish(item.id, item.state, transferGeneration)) {
                return
            }
            val progress = DownloadProgress(
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                artifactIndex = 1,
                artifactCount = 1,
                bytesPerSecond = speed,
                etaSeconds = eta
            )
            if (!limiter.shouldPublish(progress, nowMillis, terminal = false)) {
                return
            }

            val localized = localizedContext()
            val percent = if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
            // Speed and time left were computed by the downloader, handed to this method, and then
            // dropped on the floor: the line said only how many megabytes had arrived.
            val contentText = if (totalBytes > 0) {
                val mbDownloaded = downloadedBytes / 1_048_576.0
                val mbTotal = totalBytes / 1_048_576.0
                listOfNotNull(
                    localized.getString(R.string.notif_downloading_progress, mbDownloaded, mbTotal, percent),
                    speed.takeIf { it > 0 }?.let { speedText(localized, it) }
                ).joinToString(" · ")
            } else {
                localized.getString(R.string.notif_downloading_indeterminate)
            }

            val openIntent = NotificationIntentFactory.createReadyPackagePendingIntent(
                context = appContext,
                packageName = item.packageName,
                queueId = item.id
            )

            val notification = NotificationCompat.Builder(appContext, CHANNEL_TRANSFERS)
                .setSmallIcon(R.drawable.ic_stat_wystore)
                .setLargeIcon(NotificationArt.iconFor(appContext, item.packageName))
                .setColor(accentColor())
                .setContentTitle(
                    DownloadForegroundInfoFactory.resolveContentTitle(
                        label = item.label,
                        formatWithLabel = { localized.getString(R.string.notif_downloading_title, it) },
                        genericTitle = { localized.getString(R.string.notif_downloading_title_generic) }
                    )
                )
                .setContentText(contentText)
                .setSubText(etaText(localized, eta))
                .setProgress(100, percent, totalBytes <= 0)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .stableTransferPresentation()
                .build()

            safeNotify(NOTIFICATION_ID_TRANSFER, notification)
        }
    }

    /**
     * The single "ready to install" entry.
     *
     * Passing an empty list removes it, which is how installing the last pending update clears the
     * shade; there is no per-package notification to leave behind any more.
     *
     * Silent by default ([NotificationPolicy.DEFAULT_UPDATE_NOTIFICATION_SOUND_ENABLED]); when
     * [soundEnabled] (or Settings) opts into sound, posts to [CHANNEL_READY_SOUND].
     */
    fun publishReady(
        items: List<QueueItemSnapshot>,
        soundEnabled: Boolean? = null
    ) = synchronized(COORDINATION_LOCK) {
        val settings = settings()
        val useSound = soundEnabled ?: updateSoundEnabledReader(settings)
        val digest = NotificationPolicy.digestOf(items.map { "${it.packageName}@${it.versionName}" })
        val previousDigest = state.lastDigest(NotificationState.CATEGORY_READY)
        val decision = NotificationPolicy.decideReady(
            categoryEnabled = settings.readyNotificationsEnabled,
            digest = digest,
            lastPublishedDigest = previousDigest,
            quietHours = quietNow(settings),
            soundEnabled = useSound
        )
        if (!decision.post) {
            notificationManager.cancel(NOTIFICATION_ID_READY_SUMMARY)
            state.clear(NotificationState.CATEGORY_READY)
            return
        }

        val localized = localizedContext(settings)
        val channelId = NotificationPolicy.readyChannelId(useSound)
        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_stat_wystore)
            .setColor(accentColor())
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(!decision.alert)

        if (digest == previousDigest) builder.setWhen(0L).setShowWhen(false)

        if (items.size == 1) {
            val single = items.first()
            builder
                .setContentIntent(
                    NotificationIntentFactory.createReadyPackagePendingIntent(
                        context = appContext,
                        packageName = single.packageName,
                        queueId = single.id
                    )
                )
                .setLargeIcon(NotificationArt.iconFor(appContext, single.packageName))
                .setContentTitle(localized.getString(R.string.notif_ready_title))
                .setContentText(
                    localized.getString(R.string.notif_ready_text, single.label, single.versionName)
                )
                // Expanded, the entry says why nothing has been installed yet, so the missing step
                // reads as Android's rule rather than as the store having stalled.
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        localized.getString(R.string.notif_ready_text, single.label, single.versionName) +
                            "\n" + localized.getString(R.string.notif_ready_hint)
                    )
                )
                .addAction(
                    R.drawable.ic_stat_wystore,
                    localized.getString(R.string.notif_action_install),
                    NotificationIntentFactory.createInstallPendingIntent(appContext, single.packageName)
                )
        } else {
            builder.setContentIntent(NotificationIntentFactory.createReadySummaryPendingIntent(appContext))
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle(localized.getString(R.string.notif_ready_summary_title))
            items.take(NotificationPolicy.MAX_LISTED_ITEMS).forEach { style.addLine("${it.label} ${it.versionName}") }
            if (items.size > NotificationPolicy.MAX_LISTED_ITEMS) {
                style.setSummaryText(
                    localized.getString(
                        R.string.notif_ready_summary_more,
                        items.size - NotificationPolicy.MAX_LISTED_ITEMS
                    )
                )
            }
            builder
                .setContentTitle(localized.getString(R.string.notif_ready_summary_title))
                .setContentText(localized.getString(R.string.notif_ready_summary_count, items.size))
                .setStyle(style)
                .addAction(
                    R.drawable.ic_stat_wystore,
                    localized.getString(R.string.notif_action_install_all),
                    NotificationIntentFactory.createInstallAllPendingIntent(appContext)
                )
        }

        if (safeNotify(NOTIFICATION_ID_READY_SUMMARY, builder.build())) {
            state.recordDigest(NotificationState.CATEGORY_READY, digest)
        }
    }

    /**
     * The single "updates available" entry used when background checks find updates while
     * automatic downloading is turned off.
     *
     * Passing an empty list removes the notification and clears its stored digest so future
     * discoveries alert again.
     */
    fun publishAvailableUpdates(
        items: List<QueueItemSnapshot>,
        soundEnabled: Boolean? = null
    ) = synchronized(COORDINATION_LOCK) {
        val settings = settings()
        val useSound = soundEnabled ?: updateSoundEnabledReader(settings)
        val digest = NotificationPolicy.digestOf(items.map { "${it.packageName}@${it.versionName}" })
        val previousDigest = state.lastDigest(NotificationState.CATEGORY_AVAILABLE)
        val decision = NotificationPolicy.decideReady(
            categoryEnabled = settings.readyNotificationsEnabled,
            digest = digest,
            lastPublishedDigest = previousDigest,
            quietHours = quietNow(settings),
            soundEnabled = useSound
        )
        if (!decision.post) {
            notificationManager.cancel(NOTIFICATION_ID_AVAILABLE_SUMMARY)
            state.clear(NotificationState.CATEGORY_AVAILABLE)
            return
        }

        val localized = localizedContext(settings)
        val channelId = NotificationPolicy.readyChannelId(useSound)
        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_stat_wystore)
            .setColor(accentColor())
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(NotificationIntentFactory.createReadySummaryPendingIntent(appContext))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(!decision.alert)

        if (digest == previousDigest) builder.setWhen(0L).setShowWhen(false)

        if (items.size == 1) {
            val single = items.first()
            builder
                .setLargeIcon(NotificationArt.iconFor(appContext, single.packageName))
                .setContentTitle(localized.getString(R.string.notif_available_title))
                .setContentText(
                    localized.getString(R.string.notif_available_text, single.label, single.versionName)
                )
        } else {
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle(localized.getString(R.string.notif_available_summary_title))
            items.take(NotificationPolicy.MAX_LISTED_ITEMS).forEach { style.addLine("${it.label} ${it.versionName}") }
            if (items.size > NotificationPolicy.MAX_LISTED_ITEMS) {
                style.setSummaryText(
                    localized.getString(
                        R.string.notif_ready_summary_more,
                        items.size - NotificationPolicy.MAX_LISTED_ITEMS
                    )
                )
            }
            builder
                .setContentTitle(localized.getString(R.string.notif_available_summary_title))
                .setContentText(localized.getString(R.string.notif_available_summary_count, items.size))
                .setStyle(style)
        }

        if (safeNotify(NOTIFICATION_ID_AVAILABLE_SUMMARY, builder.build())) {
            state.recordDigest(NotificationState.CATEGORY_AVAILABLE, digest)
        }
    }

    /**
     * The single "these failed" entry, rendered from whatever is currently stuck.
     *
     * The error switch in Settings used to control a method nothing called; a failed background
     * download was silent and the user only found out by opening the app.
     */
    fun publishErrors(items: List<QueueItemSnapshot>) = synchronized(COORDINATION_LOCK) {
        val settings = settings()
        val digest = NotificationPolicy.digestOf(items.map { "${it.packageName}@${it.errorCode?.name.orEmpty()}" })
        val previousDigest = state.lastDigest(NotificationState.CATEGORY_ERRORS)
        val decision = NotificationPolicy.decide(
            categoryEnabled = settings.errorNotificationsEnabled,
            digest = digest,
            lastPublishedDigest = previousDigest,
            quietHours = quietNow(settings)
        )
        if (!decision.post) {
            notificationManager.cancel(NOTIFICATION_ID_ERRORS)
            state.clear(NotificationState.CATEGORY_ERRORS)
            return
        }

        val localized = localizedContext(settings)
        val text = if (items.size == 1) {
            localized.getString(R.string.notif_errors_text_single, items.first().label)
        } else {
            localized.getString(R.string.notif_errors_text, items.size)
        }
        // Each line now carries the reason as well as the name. "3 apps need attention" told the
        // user only that something was wrong, and the reason was two taps away inside the app.
        val style = NotificationCompat.InboxStyle()
            .setBigContentTitle(localized.getString(R.string.notif_errors_title))
            .setSummaryText(localized.getString(R.string.notif_errors_fix_hint))
        items.take(NotificationPolicy.MAX_LISTED_ITEMS).forEach { style.addLine(errorLine(localized, it)) }
        if (items.size > NotificationPolicy.MAX_LISTED_ITEMS) {
            style.addLine(
                localized.getString(
                    R.string.notif_ready_summary_more,
                    items.size - NotificationPolicy.MAX_LISTED_ITEMS
                )
            )
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_wystore)
            .setColor(accentColor())
            .setLargeIcon(items.singleOrNull()?.let { NotificationArt.iconFor(appContext, it.packageName) })
            .setContentTitle(localized.getString(R.string.notif_errors_title))
            .setContentText(text)
            .setStyle(style)
            .setContentIntent(NotificationIntentFactory.createReadySummaryPendingIntent(appContext))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(!decision.alert)

        if (digest == previousDigest) builder.setWhen(0L).setShowWhen(false)
        val notification = builder.build()

        if (safeNotify(NOTIFICATION_ID_ERRORS, notification)) {
            state.recordDigest(NotificationState.CATEGORY_ERRORS, digest)
        }
    }

    /**
     * The outcome of a finished check. Silent by design: it belongs on a low-importance channel and
     * a background check that found nothing does not post at all.
     */
    fun showCheckSummary(manual: Boolean, updatesFound: Int, problems: Int) {
        synchronized(COORDINATION_LOCK) {
            val settings = settings()
            if (!NotificationPolicy.shouldReportCheck(
                    categoryEnabled = settings.checkSummaryNotificationsEnabled,
                    manual = manual,
                    updatesFound = updatesFound,
                    problems = problems
                )
            ) {
                return
            }

            val localized = localizedContext(settings)
            val text = when {
                problems > 0 -> localized.getString(R.string.notif_check_summary_problems, updatesFound, problems)
                updatesFound > 0 -> localized.getString(R.string.notif_check_summary_found, updatesFound)
                else -> localized.getString(R.string.notif_check_summary_uptodate)
            }

            val notification = NotificationCompat.Builder(appContext, CHANNEL_CHECKS)
                .setSmallIcon(R.drawable.ic_stat_wystore)
                .setColor(accentColor())
                .setContentTitle(localized.getString(R.string.notif_check_summary_title))
                .setContentText(text)
                .setContentIntent(NotificationIntentFactory.createReadySummaryPendingIntent(appContext))
                .setAutoCancel(true)
                .setSilent(true)
                .setWhen(0L)
                .setShowWhen(false)
                .build()

            safeNotify(NOTIFICATION_ID_CHECK_SUMMARY, notification)
        }
    }

    fun publishGooglePlayPause(items: List<ManagedApp>) = synchronized(COORDINATION_LOCK) {
        val settings = settings()
        val packages = items.mapTo(mutableSetOf()) { it.packageName }
        val currentDigest = NotificationPolicy.digestOf(packages)
        val notified = state.lastDigest(NotificationState.CATEGORY_GOOGLE_PLAY_PAUSE)
            .orEmpty().split('|').filterTo(mutableSetOf()) { it.isNotBlank() }
        val action = GooglePlayPauseNotificationPolicy.decide(settings.errorNotificationsEnabled, packages, notified)
        when (action) {
            PauseNotificationAction.CANCEL -> {
                notificationManager.cancel(NOTIFICATION_ID_GOOGLE_PLAY_PAUSE)
                return
            }
            PauseNotificationAction.KEEP -> {
                val active = notificationManager.activeNotifications
                    .firstOrNull { it.id == NOTIFICATION_ID_GOOGLE_PLAY_PAUSE } ?: return
                if (active.notification.extras.getString(EXTRA_GOOGLE_PLAY_PAUSE_DIGEST) == currentDigest) return
            }
            PauseNotificationAction.PUBLISH -> Unit
        }
        if (!notificationManager.areNotificationsEnabled() ||
            notificationManager.getNotificationChannel(CHANNEL_ERRORS)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val localized = localizedContext(settings)
        val names = items.sortedBy { it.packageName }.joinToString(", ") { it.label.ifBlank { it.packageName } }
        val text = localized.getString(R.string.google_play_pause_notification_text, names)
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_wystore)
            .setColor(accentColor())
            .setContentTitle(localized.getString(R.string.google_play_pause_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(NotificationIntentFactory.createLibraryPendingIntent(appContext))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(action == PauseNotificationAction.KEEP || quietNow(settings))
            .addExtras(Bundle().apply { putString(EXTRA_GOOGLE_PLAY_PAUSE_DIGEST, currentDigest) })
            .build()
        if (safeNotify(NOTIFICATION_ID_GOOGLE_PLAY_PAUSE, notification)) {
            state.recordDigest(NotificationState.CATEGORY_GOOGLE_PLAY_PAUSE,
                NotificationPolicy.digestOf(notified + packages))
        }
    }

    fun cancelReady() = synchronized(COORDINATION_LOCK) {
        notificationManager.cancel(NOTIFICATION_ID_READY_SUMMARY)
        state.clear(NotificationState.CATEGORY_READY)
    }

    fun cancelAvailable() = synchronized(COORDINATION_LOCK) {
        notificationManager.cancel(NOTIFICATION_ID_AVAILABLE_SUMMARY)
        state.clear(NotificationState.CATEGORY_AVAILABLE)
    }

    fun cancelErrors() = synchronized(COORDINATION_LOCK) {
        notificationManager.cancel(NOTIFICATION_ID_ERRORS)
        state.clear(NotificationState.CATEGORY_ERRORS)
    }

    fun cancelTransfer(queueId: String? = null, generation: Long? = null) = synchronized(COORDINATION_LOCK) {
        if (transferGate.end(queueId, generation)) {
            limiter.reset()
            notificationManager.cancel(NOTIFICATION_ID_TRANSFER)
        }
    }

    private fun speedText(localized: Context, bytesPerSecond: Long): String = if (bytesPerSecond < 1024 * 1024) {
        localized.getString(R.string.notif_speed_kb, bytesPerSecond / 1024)
    } else {
        val locale = localized.resources.configuration.locales[0] ?: Locale.getDefault()
        localized.getString(
            R.string.notif_speed_mb,
            // The user's locale, not the machine's: in a Russian notification "9.3 МБ/с" is wrong
            // where every other number on the screen is written "9,3".
            String.format(locale, "%.1f", bytesPerSecond / 1024.0 / 1024.0)
        )
    }

    private fun etaText(localized: Context, etaSeconds: Long?): String? = etaSeconds?.let {
        if (it < 60) {
            localized.getString(R.string.notif_eta_seconds, it)
        } else {
            localized.getString(R.string.notif_eta_minutes, it / 60)
        }
    }

    private fun errorLine(localized: Context, item: QueueItemSnapshot): String {
        val reason = item.errorCode?.let { localized.getString(QueueErrorStrings.stringRes(it)) }
            ?: item.errorDetail
            ?: return item.label
        return localized.getString(R.string.notif_error_line, item.label, reason)
    }

    /** The tint Android puts on the small icon and the app name; without it the entry is grey. */
    private fun accentColor(): Int = ContextCompat.getColor(appContext, R.color.notification_accent)

    private fun safeNotify(id: Int, notification: android.app.Notification): Boolean =
        try {
            notificationManager.notify(id, notification)
            true
        } catch (e: SecurityException) {
            // Permission denied on Android 13+; leave Room state unchanged
            android.util.Log.w("NotificationCoordinator", "Notification permission denied", e)
            false
        }

    private fun createChannels() {
        ensureChannels(appContext)
    }

    companion object {
        private const val EXTRA_GOOGLE_PLAY_PAUSE_DIGEST = "dev.wystore.google_play_pause_digest"

        /** Process-level serialization lock for channel setup, digest decisions, and transfer slot. */
        private val COORDINATION_LOCK = Any()
        private val transferGate = NotificationTransferGate()

        /**
         * Creates the channels this app posts to, from anywhere, without building a coordinator.
         *
         * They used to exist only as a side effect of constructing [NotificationCoordinator], and
         * a notification can be built without one: the download notification is assembled straight
         * from [DownloadForegroundInfoFactory], by a worker or by a job, in a process where no
         * coordinator has been made yet. Android 15 validates the channel when a user-initiated
         * job publishes its notification and kills the process when it is missing - from the
         * binder callback, so nothing around the call site can catch it.
         *
         * Cheap to call repeatedly: creating a channel that already exists leaves it alone.
         */
        fun ensureChannels(context: Context) = synchronized(COORDINATION_LOCK) {
            val appContext = context.applicationContext
            // On API 33+, LocaleManager already applies the per-app locale to applicationContext;
            // skip reading SettingsRepository synchronously so cold-start UIDT onStartJob does no
            // main-thread DataStore disk I/O.
            val language = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                SettingsRepository(appContext).currentSettings().language
            } else {
                dev.wystore.settings.AppLanguage.SYSTEM
            }
            val localized = AppLocaleController.localizedContext(appContext, language)
            val notificationManager =
                appContext.getSystemService(NotificationManager::class.java) ?: return
            runCatching {
                notificationManager.createNotificationChannelGroup(
                    NotificationChannelGroup(
                        GROUP_UPDATES,
                        localized.getString(R.string.channel_group_updates)
                    )
                )
                // Importance and sound are fixed when a channel is first created and the system
                // ignores later changes, so migrated channels carry new ids and obsolete ones go.
                LEGACY_CHANNELS.forEach {
                    runCatching { notificationManager.deleteNotificationChannel(it) }
                }
                notificationManager.createNotificationChannels(
                    listOf(
                        channel(
                            localized,
                            CHANNEL_CHECKS,
                            R.string.channel_checks,
                            R.string.channel_checks_description,
                            NotificationManager.IMPORTANCE_MIN,
                            silent = true
                        ),
                        channel(
                            localized,
                            CHANNEL_TRANSFERS,
                            R.string.channel_transfers,
                            R.string.channel_transfers_description,
                            NotificationManager.IMPORTANCE_LOW,
                            silent = true
                        ),
                        // Ready updates are silent by default (IMPORTANCE_LOW, no sound/vibration).
                        channel(
                            localized,
                            CHANNEL_READY,
                            R.string.channel_ready,
                            R.string.channel_ready_description,
                            NotificationManager.IMPORTANCE_LOW,
                            silent = true
                        ),
                        // Opt-in audible channel used when the user enables update notification sound.
                        channel(
                            localized,
                            CHANNEL_READY_SOUND,
                            R.string.channel_ready_sound,
                            R.string.channel_ready_sound_description,
                            NotificationManager.IMPORTANCE_DEFAULT,
                            silent = false
                        ),
                        // Errors are the one thing worth interrupting for, but not with a
                        // full-screen heads-up: DEFAULT rather than HIGH.
                        channel(
                            localized,
                            CHANNEL_ERRORS,
                            R.string.channel_errors,
                            R.string.channel_errors_description,
                            NotificationManager.IMPORTANCE_DEFAULT,
                            silent = false
                        )
                    )
                )
            }
            Unit
        }

        private fun channel(
            appContext: Context,
            id: String,
            nameRes: Int,
            descriptionRes: Int,
            importance: Int,
            silent: Boolean
        ) = NotificationChannel(id, appContext.getString(nameRes), importance).apply {
            description = appContext.getString(descriptionRes)
            group = GROUP_UPDATES
            setShowBadge(id == CHANNEL_READY || id == CHANNEL_READY_SOUND || id == CHANNEL_ERRORS)
            if (silent) {
                setSound(null, null)
                enableVibration(false)
            }
        }

        const val CHANNEL_CHECKS = "wy_store_update_checks_v3"
        const val CHANNEL_TRANSFERS = "wy_store_active_transfers_v3"
        const val CHANNEL_READY = "wy_store_ready_updates_v3"
        const val CHANNEL_READY_SOUND = "wy_store_ready_updates_v3_sound"
        const val CHANNEL_ERRORS = "wy_store_update_errors_v3"

        private val LEGACY_CHANNELS = listOf(
            "wy_store_update_checks",
            "wy_store_active_transfers",
            "wy_store_ready_updates",
            "wy_store_update_errors",
            "wy_store_update_checks_v2",
            "wy_store_active_transfers_v2",
            "wy_store_ready_updates_v2",
            "wy_store_update_errors_v2"
        )
        const val GROUP_UPDATES = "wy_store_group_updates"

        const val NOTIFICATION_ID_TRANSFER = 7001
        const val NOTIFICATION_ID_READY_SUMMARY = 7002
        const val NOTIFICATION_ID_ERRORS = 7003
        const val NOTIFICATION_ID_CHECK_SUMMARY = 7004
        const val NOTIFICATION_ID_GOOGLE_PLAY_PAUSE = 7006
        const val NOTIFICATION_ID_AVAILABLE_SUMMARY = 7007
    }
}
