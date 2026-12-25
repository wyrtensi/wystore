package dev.wystore.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules that stop Wy Store from spamming.
 *
 * Before these existed, a bulk update posted one notification per app plus a group summary, and
 * every four-hourly background check re-announced the same pending updates.
 */
class NotificationPolicyTest {

    @Test
    fun aQuietWindowThatCrossesMidnightCoversBothSidesOfIt() {
        val quiet = { hour: Int -> NotificationPolicy.isQuietHour(hour, enabled = true, startHour = 23, endHour = 8) }

        assertTrue(quiet(23))
        assertTrue(quiet(0))
        assertTrue(quiet(7))
        assertFalse(quiet(8))
        assertFalse(quiet(12))
        assertFalse(quiet(22))
    }

    @Test
    fun aDaytimeWindowDoesNotWrap() {
        val quiet = { hour: Int -> NotificationPolicy.isQuietHour(hour, enabled = true, startHour = 9, endHour = 18) }

        assertFalse(quiet(8))
        assertTrue(quiet(9))
        assertTrue(quiet(17))
        assertFalse(quiet(18))
        assertFalse(quiet(23))
    }

    @Test
    fun quietHoursOffMeansNeverQuiet() {
        (0..23).forEach { hour ->
            assertFalse(NotificationPolicy.isQuietHour(hour, enabled = false, startHour = 0, endHour = 23))
        }
    }

    @Test
    fun anEmptyWindowCannotSilenceTheAppForever() {
        // Start == end would otherwise be read as "the whole day", leaving the user with an app
        // that never makes a sound and no obvious way to tell why.
        (0..23).forEach { hour ->
            assertFalse(NotificationPolicy.isQuietHour(hour, enabled = true, startHour = 3, endHour = 3))
        }
    }

    @Test
    fun theDigestIgnoresOrderAndDuplicates() {
        val a = NotificationPolicy.digestOf(listOf("one", "two", "three"))
        val b = NotificationPolicy.digestOf(listOf("three", "one", "two", "one"))

        assertEquals(a, b)
    }

    @Test
    fun blankEntriesDoNotChangeTheDigest() {
        assertEquals(
            NotificationPolicy.digestOf(listOf("one")),
            NotificationPolicy.digestOf(listOf("one", "", "   "))
        )
    }

    @Test
    fun aChangedSetAlerts() {
        val decision = NotificationPolicy.decide(
            categoryEnabled = true,
            digest = "a|b",
            lastPublishedDigest = "a",
            quietHours = false
        )

        assertTrue(decision.post)
        assertTrue(decision.alert)
    }

    @Test
    fun repeatingTheSameSetPostsSilently() {
        // The shade entry has to stay accurate, but a periodic check finding the same three
        // updates must not buzz every time it runs.
        val decision = NotificationPolicy.decide(
            categoryEnabled = true,
            digest = "a|b",
            lastPublishedDigest = "a|b",
            quietHours = false
        )

        assertTrue(decision.post)
        assertFalse(decision.alert)
    }

    @Test
    fun quietHoursPostWithoutAlerting() {
        val decision = NotificationPolicy.decide(
            categoryEnabled = true,
            digest = "a|b",
            lastPublishedDigest = null,
            quietHours = true
        )

        assertTrue(decision.post)
        assertFalse(decision.alert)
    }

    @Test
    fun aDisabledCategoryPostsNothing() {
        val decision = NotificationPolicy.decide(
            categoryEnabled = false,
            digest = "a",
            lastPublishedDigest = null,
            quietHours = false
        )

        assertFalse(decision.post)
        assertFalse(decision.alert)
    }

    @Test
    fun anEmptySetRemovesTheNotification() {
        val decision = NotificationPolicy.decide(
            categoryEnabled = true,
            digest = "",
            lastPublishedDigest = "a",
            quietHours = false
        )

        assertFalse(decision.post)
    }

    @Test
    fun aBackgroundCheckThatFoundNothingSaysNothing() {
        assertFalse(
            NotificationPolicy.shouldReportCheck(
                categoryEnabled = true,
                manual = false,
                updatesFound = 0,
                problems = 0
            )
        )
    }

    @Test
    fun aManualCheckAlwaysReportsBack() {
        // The user pressed the button and is waiting for an answer, so this ignores the category
        // switch, which governs unattended background reports.
        assertTrue(
            NotificationPolicy.shouldReportCheck(
                categoryEnabled = false,
                manual = true,
                updatesFound = 0,
                problems = 0
            )
        )
    }

    @Test
    fun aBackgroundCheckReportsFindingsAndProblems() {
        assertTrue(
            NotificationPolicy.shouldReportCheck(
                categoryEnabled = true, manual = false, updatesFound = 2, problems = 0
            )
        )
        assertTrue(
            NotificationPolicy.shouldReportCheck(
                categoryEnabled = true, manual = false, updatesFound = 0, problems = 1
            )
        )
    }

    @Test
    fun readyUpdatesAreSilentByDefaultAndOptIntoSound() {
        assertFalse(NotificationPolicy.DEFAULT_UPDATE_NOTIFICATION_SOUND_ENABLED)
        assertEquals(NotificationCoordinator.CHANNEL_READY, NotificationPolicy.readyChannelId())
        assertEquals(NotificationCoordinator.CHANNEL_READY, NotificationPolicy.readyChannelId(soundEnabled = false))
        assertEquals(NotificationCoordinator.CHANNEL_READY_SOUND, NotificationPolicy.readyChannelId(soundEnabled = true))

        val silentDefault = NotificationPolicy.decideReady(
            categoryEnabled = true,
            digest = "app@2.0",
            lastPublishedDigest = null,
            quietHours = false
        )
        assertTrue(silentDefault.post)
        assertFalse(silentDefault.alert)

        val optInSound = NotificationPolicy.decideReady(
            categoryEnabled = true,
            digest = "app@2.0",
            lastPublishedDigest = null,
            quietHours = false,
            soundEnabled = true
        )
        assertTrue(optInSound.post)
        assertTrue(optInSound.alert)

        // Quiet hours still silence opt-in sound.
        val quietOptIn = NotificationPolicy.decideReady(
            categoryEnabled = true,
            digest = "app@2.0",
            lastPublishedDigest = null,
            quietHours = true,
            soundEnabled = true
        )
        assertTrue(quietOptIn.post)
        assertFalse(quietOptIn.alert)

        // Same digest with sound enabled does not re-alert.
        val repeatedOptIn = NotificationPolicy.decideReady(
            categoryEnabled = true,
            digest = "app@2.0",
            lastPublishedDigest = "app@2.0",
            quietHours = false,
            soundEnabled = true
        )
        assertTrue(repeatedOptIn.post)
        assertFalse(repeatedOptIn.alert)
    }

    @Test
    fun availableUpdateCategoryAndNotificationIdAreDistinct() {
        val categories = setOf(
            NotificationState.CATEGORY_READY,
            NotificationState.CATEGORY_AVAILABLE,
            NotificationState.CATEGORY_ERRORS,
            NotificationState.CATEGORY_GOOGLE_PLAY_PAUSE
        )
        assertEquals(4, categories.size)
        assertEquals("available", NotificationState.CATEGORY_AVAILABLE)

        val ids = setOf(
            NotificationCoordinator.NOTIFICATION_ID_TRANSFER,
            NotificationCoordinator.NOTIFICATION_ID_READY_SUMMARY,
            NotificationCoordinator.NOTIFICATION_ID_ERRORS,
            NotificationCoordinator.NOTIFICATION_ID_CHECK_SUMMARY,
            NotificationCoordinator.NOTIFICATION_ID_GOOGLE_PLAY_PAUSE,
            NotificationCoordinator.NOTIFICATION_ID_AVAILABLE_SUMMARY
        )
        assertEquals(6, ids.size)
        assertEquals(7007, NotificationCoordinator.NOTIFICATION_ID_AVAILABLE_SUMMARY)
    }

    @Test
    fun availableUpdateNotificationSuppressesWhenEmptyOrDisabled() {
        val emptyDecision = NotificationPolicy.decideReady(
            categoryEnabled = true,
            digest = NotificationPolicy.digestOf(emptyList()),
            lastPublishedDigest = "pkg@2.0",
            quietHours = false,
            soundEnabled = true
        )
        assertFalse(emptyDecision.post)
        assertFalse(emptyDecision.alert)

        val disabledDecision = NotificationPolicy.decideReady(
            categoryEnabled = false,
            digest = NotificationPolicy.digestOf(listOf("pkg@2.0")),
            lastPublishedDigest = null,
            quietHours = false,
            soundEnabled = true
        )
        assertFalse(disabledDecision.post)
        assertFalse(disabledDecision.alert)
    }
}
