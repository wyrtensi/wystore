package dev.wystore.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Pure intent-target description for opening app notification settings with a fallback for
 * Android TV builds and stripped Android 9-11 ROMs where the dedicated notification settings
 * activity may be absent or fail to launch.
 */
internal enum class NotificationSettingsTarget {
    APP_NOTIFICATIONS,
    APPLICATION_DETAILS
}

internal object NotificationSettingsIntents {
    const val ACTION_APP_NOTIFICATION_SETTINGS = "android.settings.APP_NOTIFICATION_SETTINGS"
    const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"

    /** Ordered list of settings targets to try when directing the user to notification settings. */
    fun targetOrder(): List<NotificationSettingsTarget> = listOf(
        NotificationSettingsTarget.APP_NOTIFICATIONS,
        NotificationSettingsTarget.APPLICATION_DETAILS
    )

    /** Action string corresponding to [target]. */
    fun actionFor(target: NotificationSettingsTarget): String = when (target) {
        NotificationSettingsTarget.APP_NOTIFICATIONS -> ACTION_APP_NOTIFICATION_SETTINGS
        NotificationSettingsTarget.APPLICATION_DETAILS -> ACTION_APPLICATION_DETAILS_SETTINGS
    }

    /** Picks the first target accepted by [attempt]; returns null if every target fails. */
    fun openFirstAvailable(attempt: (NotificationSettingsTarget) -> Boolean): NotificationSettingsTarget? =
        targetOrder().firstOrNull(attempt)

    /** Builds the Android [Intent] for [target] and [packageName]. */
    fun intentFor(target: NotificationSettingsTarget, packageName: String): Intent = when (target) {
        NotificationSettingsTarget.APP_NOTIFICATIONS ->
            Intent(actionFor(target)).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        NotificationSettingsTarget.APPLICATION_DETAILS ->
            Intent(actionFor(target)).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}

/**
 * Launches app notification settings for [packageName], falling back to application details when
 * the dedicated screen is unavailable or throws (for example on Android TV or stripped ROMs).
 */
internal fun openNotificationSettingsWithFallback(
    context: Context,
    packageName: String = context.packageName
): Boolean = NotificationSettingsIntents.openFirstAvailable { target ->
    runCatching {
        context.startActivity(NotificationSettingsIntents.intentFor(target, packageName))
    }.isSuccess
} != null
