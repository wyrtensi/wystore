package dev.wystore.background

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import dev.wystore.R
import dev.wystore.data.DownloadProgress
import dev.wystore.localization.AppLocaleController
import dev.wystore.settings.AppLanguage
import dev.wystore.settings.SettingsRepository

object DownloadForegroundInfoFactory {
    /**
     * Normalizes a transfer label so blank or whitespace-only values fall back to the generic
     * downloading title instead of producing strings like `"Downloading "`.
     */
    fun normalizeLabel(label: String?): String? =
        label?.trim()?.takeIf { it.isNotEmpty() }

    internal fun resolveContentTitle(
        label: String?,
        formatWithLabel: (String) -> String,
        genericTitle: () -> String
    ): String {
        val normalized = normalizeLabel(label)
        return if (normalized != null) {
            formatWithLabel(normalized)
        } else {
            genericTitle()
        }
    }

    /**
     * @param label the app being fetched, or null when the notification has to exist before the
     * queue row behind it has been read - WorkManager asks for one before the worker starts.
     */
    fun createForegroundInfo(
        context: Context,
        label: String?,
        progress: DownloadProgress? = null,
        packageName: String? = null
    ): ForegroundInfo {
        // On API 33+, LocaleManager already applies the per-app locale to applicationContext;
        // avoid a cold-start runBlocking DataStore read on the main thread inside UIDT onStartJob.
        val language = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            SettingsRepository(context).currentSettings().language
        } else {
            AppLanguage.SYSTEM
        }
        val localized = AppLocaleController.localizedContext(context, language)
        val percent = progress?.let { (it.fraction * 100).toInt().coerceIn(0, 100) }
        val contentText = if (progress != null && progress.totalBytes > 0) {
            val mbDownloaded = progress.downloadedBytes / 1_048_576.0
            val mbTotal = progress.totalBytes / 1_048_576.0
            localized.getString(R.string.notif_downloading_progress, mbDownloaded, mbTotal, percent ?: 0)
        } else {
            localized.getString(R.string.notif_downloading_indeterminate)
        }

        // The channel has to exist before the notification is handed to anyone. Android 15
        // validates it when a user-initiated job publishes one and kills the process if it is
        // missing - and the throw arrives asynchronously, on the binder callback, where no
        // try/catch around this code can catch it. It is missing whenever nothing has built a
        // NotificationCoordinator in this process yet, which is exactly the case when a job or a
        // worker starts one cold.
        NotificationCoordinator.ensureChannels(context)

        val notification = NotificationCompat.Builder(context, NotificationCoordinator.CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_stat_wystore)
            // The same face as the progress notification this one is replaced by, so the entry does
            // not change appearance the moment the first bytes arrive.
            .setLargeIcon(packageName?.let { NotificationArt.iconFor(context, it) })
            .setColor(ContextCompat.getColor(context, R.color.notification_accent))
            .setContentTitle(
                resolveContentTitle(
                    label = label,
                    formatWithLabel = { localized.getString(R.string.notif_downloading_title, it) },
                    genericTitle = { localized.getString(R.string.notif_downloading_title_generic) }
                )
            )
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, percent ?: 0, progress == null || progress.totalBytes <= 0)
            .setOngoing(true)
            .stableTransferPresentation()
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NotificationCoordinator.NOTIFICATION_ID_TRANSFER,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NotificationCoordinator.NOTIFICATION_ID_TRANSFER, notification)
        }
    }
}
