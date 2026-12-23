package dev.wystore.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDeviceSpecTest {

    @Test
    fun `mergeLocales preserves app priority adds system fallback and deduplicates normalized tags`() {
        val merged = LibraryDeviceSpec.mergeLocales(
            appLocales = listOf("en-us", " ", "und"),
            systemLocales = listOf("ru-RU", "EN_US", "de-DE", "zh-hans-cn")
        )
        assertEquals(listOf("en_US", "ru_RU", "de_DE", "zh_Hans_CN"), merged)
    }

    @Test
    fun `mergeLocales handles empty app or system lists cleanly`() {
        assertEquals(listOf("ru_RU"), LibraryDeviceSpec.mergeLocales(emptyList(), listOf("ru-RU")))
        assertEquals(listOf("en"), LibraryDeviceSpec.mergeLocales(listOf("EN"), emptyList()))
        assertTrue(LibraryDeviceSpec.mergeLocales(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `resolveDensityDpi prefers stable physical density over display-zoom override`() {
        assertEquals(480, LibraryDeviceSpec.resolveDensityDpi(stableDensityDpi = 480, currentDensityDpi = 411))
        assertEquals(420, LibraryDeviceSpec.resolveDensityDpi(stableDensityDpi = 0, currentDensityDpi = 420))
        assertEquals(420, LibraryDeviceSpec.resolveDensityDpi(stableDensityDpi = -1, currentDensityDpi = 420))
        assertEquals(0, LibraryDeviceSpec.resolveDensityDpi(stableDensityDpi = 0, currentDensityDpi = 0))
    }

    @Test
    fun `effectiveFeatures expands AOSP implied hardware transitively without forging absent hardware`() {
        val expanded = LibraryDeviceSpec.effectiveFeatures(
            setOf(
                LibraryDeviceSpec.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT,
                LibraryDeviceSpec.FEATURE_CAMERA_FRONT,
                LibraryDeviceSpec.FEATURE_LOCATION_GPS,
                LibraryDeviceSpec.FEATURE_BLUETOOTH_LE
            )
        )

        // Transitive touchscreen chain: distinct -> multitouch -> touchscreen -> faketouch.
        assertTrue(LibraryDeviceSpec.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_TOUCHSCREEN_MULTITOUCH in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_TOUCHSCREEN in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_FAKETOUCH in expanded)

        // Direct implied features.
        assertTrue(LibraryDeviceSpec.FEATURE_CAMERA_ANY in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_LOCATION in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_BLUETOOTH in expanded)

        // Must never forge absent hardware.
        assertFalse(LibraryDeviceSpec.FEATURE_CAMERA in expanded)
        assertFalse(LibraryDeviceSpec.FEATURE_LOCATION_NETWORK in expanded)
        assertFalse("android.hardware.nfc" in expanded)
        assertFalse("android.hardware.telephony" in expanded)
        assertFalse(LibraryDeviceSpec.FEATURE_LEANBACK in expanded)
    }

    @Test
    fun `effectiveFeatures covers rear camera network location and empty sets`() {
        val expanded = LibraryDeviceSpec.effectiveFeatures(
            setOf(LibraryDeviceSpec.FEATURE_CAMERA, LibraryDeviceSpec.FEATURE_LOCATION_NETWORK)
        )
        assertTrue(LibraryDeviceSpec.FEATURE_CAMERA_ANY in expanded)
        assertTrue(LibraryDeviceSpec.FEATURE_LOCATION in expanded)
        assertFalse(LibraryDeviceSpec.FEATURE_CAMERA_FRONT in expanded)
        assertFalse(LibraryDeviceSpec.FEATURE_LOCATION_GPS in expanded)
        assertTrue(LibraryDeviceSpec.effectiveFeatures(emptySet()).isEmpty())
    }

    @Test
    fun `summary formats modern Android 17 phone tablet and TV specs concisely`() {
        val phone = LibraryDeviceSpec(
            sdk = 37,
            abis = listOf("arm64-v8a"),
            density = 480,
            locales = listOf("ru_RU"),
            features = setOf(LibraryDeviceSpec.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT),
            glEsVersion = 0x00030002,
            smallestScreenWidthDp = 411
        )
        assertEquals("Phone", phone.formFactor)
        assertEquals(
            "Phone | SDK 37 | ABI [arm64-v8a] | 480dpi | locales [ru_RU] | GLES 3.2",
            phone.summary()
        )

        val tablet = phone.copy(smallestScreenWidthDp = 720, glEsVersion = 0)
        assertEquals("Tablet", tablet.formFactor)
        assertEquals(
            "Tablet | SDK 37 | ABI [arm64-v8a] | 480dpi | locales [ru_RU] | GLES unknown",
            tablet.summary()
        )

        val tv = tablet.copy(
            features = setOf(LibraryDeviceSpec.FEATURE_LEANBACK),
            abis = listOf("arm64-v8a", "armeabi-v7a"),
            density = 320,
            locales = listOf("ru_RU", "en_US"),
            glEsVersion = 0x00030000
        )
        assertEquals("TV", tv.formFactor)
        assertEquals(
            "TV | SDK 37 | ABI [arm64-v8a,armeabi-v7a] | 320dpi | locales [ru_RU,en_US] | GLES 3.0",
            tv.summary()
        )
    }
}
