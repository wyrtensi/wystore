package dev.wystore.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationSettingsIntentsTest {

    @Test
    fun targetOrderTriesNotificationSettingsThenApplicationDetails() {
        val order = NotificationSettingsIntents.targetOrder()
        assertEquals(
            listOf(
                NotificationSettingsTarget.APP_NOTIFICATIONS,
                NotificationSettingsTarget.APPLICATION_DETAILS
            ),
            order
        )
        assertEquals(
            listOf(
                "android.settings.APP_NOTIFICATION_SETTINGS",
                "android.settings.APPLICATION_DETAILS_SETTINGS"
            ),
            order.map(NotificationSettingsIntents::actionFor)
        )
    }

    @Test
    fun openFirstAvailableStopsWhenPrimarySucceeds() {
        val attempted = mutableListOf<NotificationSettingsTarget>()

        val result = NotificationSettingsIntents.openFirstAvailable { target ->
            attempted += target
            target == NotificationSettingsTarget.APP_NOTIFICATIONS
        }

        assertEquals(NotificationSettingsTarget.APP_NOTIFICATIONS, result)
        assertEquals(listOf(NotificationSettingsTarget.APP_NOTIFICATIONS), attempted)
    }

    @Test
    fun openFirstAvailableFallsBackToApplicationDetailsWhenPrimaryFails() {
        val attempted = mutableListOf<NotificationSettingsTarget>()

        val result = NotificationSettingsIntents.openFirstAvailable { target ->
            attempted += target
            target == NotificationSettingsTarget.APPLICATION_DETAILS
        }

        assertEquals(NotificationSettingsTarget.APPLICATION_DETAILS, result)
        assertEquals(
            listOf(
                NotificationSettingsTarget.APP_NOTIFICATIONS,
                NotificationSettingsTarget.APPLICATION_DETAILS
            ),
            attempted
        )
    }

    @Test
    fun openFirstAvailableReturnsNullWhenAllTargetsFail() {
        val attempted = mutableListOf<NotificationSettingsTarget>()

        val result = NotificationSettingsIntents.openFirstAvailable { target ->
            attempted += target
            false
        }

        assertNull(result)
        assertEquals(NotificationSettingsIntents.targetOrder(), attempted)
    }
}
