package dev.wystore.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsLoadingPolicyTest {

    @Test
    fun resolveLabelPicksFirstNonBlankCandidateAndFallsBackToPackageName() {
        assertEquals(
            "Telegram",
            DetailsLoadingPolicy.resolveLabel("org.telegram.messenger", "  ", "Telegram", "Other")
        )
        assertEquals(
            "org.telegram.messenger",
            DetailsLoadingPolicy.resolveLabel("org.telegram.messenger", null, "   ", "")
        )
    }

    @Test
    fun resolveIconUrlPicksFirstNonBlankUrl() {
        assertEquals(
            "https://example.com/icon.png",
            DetailsLoadingPolicy.resolveIconUrl(null, "", "  https://example.com/icon.png  ", "https://fallback.test/a.png")
        )
        assertNull(DetailsLoadingPolicy.resolveIconUrl(null, "  ", ""))
    }

    @Test
    fun shouldKeepSelectedOnlyWhenSwitchingSourceForSamePackage() {
        assertTrue(DetailsLoadingPolicy.shouldKeepSelectedWhileSwitching("ru.vk.store", "ru.vk.store"))
        assertFalse(DetailsLoadingPolicy.shouldKeepSelectedWhileSwitching("ru.vk.store", "com.other.app"))
        assertFalse(DetailsLoadingPolicy.shouldKeepSelectedWhileSwitching(null, "ru.vk.store"))
    }
}
