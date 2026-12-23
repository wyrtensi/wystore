package dev.wystore.data.library

import org.junit.Assert.*
import org.junit.Test

class LibraryVariantPolicyTest {
    @Test fun `base is first for root and session installers even when feed members are shuffled`() {
        val base = app()
        val split = LibraryMember("f".repeat(64), "split_config.arm64.apk", "split", "config.arm64")
        val source = base.copy(artifacts = base.artifacts + (split.artifact to
            LibraryArtifact("${split.artifact}.apk", split.artifact, 10, "https://example.test/split.apk")),
            variants = base.variants.map { it.copy(files = listOf(split) + it.files) })
        val result = selected(source)
        assertEquals(listOf("base", "split"), result.members.map { it.role })
        assertEquals(listOf("a".repeat(64), "f".repeat(64)), result.artifacts.map { it.sha256 })
    }

    private fun app() = LibraryJson.parseIndex(javaClass.getResource("/library/index.json")!!.readText())
        .applications.getValue("org.example.library")
    private fun device(abis: List<String> = listOf("arm64-v8a"), sdk: Int = 35) =
        LibraryDeviceSpec(sdk, abis, 480, listOf("ru_RU"), emptySet(), 0)
    private fun selected(app: LibraryApplication, device: LibraryDeviceSpec = device()) =
        (LibraryVariantPolicy.select(app, device) as LibrarySelection.Compatible).version

    @Test fun `older compatible cohort wins over unsupported newer default`() {
        val base = app()
        val newer = base.variants.single().copy(compatibility = base.variants.single().compatibility.copy(minSdk = 35))
        val older = newer.copy(id = "legacy", versionCode = 90,
            compatibility = newer.compatibility.copy(minSdk = 26, nativeAbis = setOf("armeabi-v7a")))
        assertEquals("legacy", selected(base.copy(variants = listOf(newer, older)),
            device(listOf("armeabi-v7a"), 28)).variantId)
    }

    @Test fun `equal older and newer metadata use native version only`() {
        val version = selected(app())
        assertFalse(LibraryUpdatePolicy.isNewer(100, version))
        assertFalse(LibraryUpdatePolicy.isNewer(101, version))
        assertTrue(LibraryUpdatePolicy.isNewer(99, version))
    }

    @Test fun `device density differs from sampled density without losing the complete set`() {
        val version = selected(app())
        assertEquals(listOf("base.apk"), version.members.map { it.originalName })
        assertEquals(100L, version.totalBytes)
        assertEquals("c".repeat(64), version.publicationHash)
    }

    @Test fun `x86 does not assume an ARM translation layer`() {
        assertTrue(LibraryVariantPolicy.select(app(), device(listOf("x86_64"))) is LibrarySelection.Unsupported)
        val javaOnly = app().let { base -> base.copy(variants = base.variants.map {
            it.copy(compatibility = it.compatibility.copy(nativeAbis = emptySet()))
        }) }
        assertEquals("modern", selected(javaOnly, device(listOf("x86_64"))).variantId)
    }

    @Test fun `missing features graphics and split dependencies refuse installation`() {
        val base = app()
        val c = base.variants.single().compatibility
        val incompatible = listOf(c.copy(requiredFeatures = setOf("android.hardware.camera")),
            c.copy(glEsVersion = 196608), c.copy(requiredSplitTypes = setOf("base__abi")),
            c.copy(usesSplits = setOf("missing.feature")))
        incompatible.forEach { bad ->
            assertTrue(LibraryVariantPolicy.select(base.copy(variants = listOf(base.variants.single().copy(
                compatibility = bad))), device()) is LibrarySelection.Unsupported)
        }
    }

    @Test fun `ranking prefers version then ABI locale density and stable id`() {
        val base = app(); val ru = base.variants.single()
        val en = ru.copy(id = "english", compatibility = ru.compatibility.copy(locale = "en_US", languages = setOf("en")))
        val dense = ru.copy(id = "density_match", compatibility = ru.compatibility.copy(density = 480))
        assertEquals("density_match", selected(base.copy(variants = listOf(en, ru, dense))).variantId)
        assertEquals("english", selected(base.copy(variants = listOf(en.copy(versionCode = 101), dense))).variantId)
        assertEquals("aaa", selected(base.copy(variants = listOf(ru.copy(id = "zzz"), ru.copy(id = "aaa")))).variantId)
    }

    @Test fun `signer metadata for another SDK is not a claim about this device`() {
        val base = app()
        val version = selected(base.copy(variants = base.variants.map { it.copy(certificateScopeSdk = 35) }))
        assertEquals(setOf("b".repeat(64)), version.preliminaryCertificates(35))
        assertTrue(version.preliminaryCertificates(34).isEmpty())
    }

    @Test fun `64-bit device prefers arm64 then falls back to 32-bit then universal`() {
        val base = app()
        val arm64 = base.variants.single().copy(id = "arm64", compatibility = base.variants.single().compatibility.copy(nativeAbis = setOf("arm64-v8a")))
        val arm32 = arm64.copy(id = "arm32", compatibility = arm64.compatibility.copy(nativeAbis = setOf("armeabi-v7a")))
        val universal = arm64.copy(id = "univ", compatibility = arm64.compatibility.copy(nativeAbis = emptySet()))
        val dualAbiPhone = device(abis = listOf("arm64-v8a", "armeabi-v7a"))

        assertEquals("arm64", selected(base.copy(variants = listOf(universal, arm32, arm64)), dualAbiPhone).variantId)
        assertEquals("arm32", selected(base.copy(variants = listOf(universal, arm32)), dualAbiPhone).variantId)
        assertEquals("univ", selected(base.copy(variants = listOf(universal)), dualAbiPhone).variantId)
        // Pure 64-bit phone (Pixel 7/8/9) cannot run 32-bit-only builds.
        assertTrue(LibraryVariantPolicy.select(base.copy(variants = listOf(arm32)), device(listOf("arm64-v8a"))) is LibrarySelection.Unsupported)
    }

    @Test fun `maxSdk guard rejects newer devices and falls back to compatible variant`() {
        val base = app()
        val capped = base.variants.single().copy(id = "capped", versionCode = 120,
            compatibility = base.variants.single().compatibility.copy(maxSdk = 33))
        val unrestricted = base.variants.single().copy(id = "open", versionCode = 100)

        assertEquals("open", selected(base.copy(variants = listOf(capped, unrestricted)), device(sdk = 35)).variantId)
        assertEquals("capped", selected(base.copy(variants = listOf(capped, unrestricted)), device(sdk = 33)).variantId)
        val unsupported = LibraryVariantPolicy.select(base.copy(variants = listOf(capped)), device(sdk = 35))
        assertEquals(setOf(LibraryIncompatibility.ANDROID), (unsupported as LibrarySelection.Unsupported).reasons)
    }

    @Test fun `bundled language splits are matched when primary locale differs`() {
        val base = app()
        val v = base.variants.single()
        val enOnly = v.copy(id = "en_only", compatibility = v.compatibility.copy(locale = "en_US", languages = setOf("en")))
        val multiLang = v.copy(id = "multi", compatibility = v.compatibility.copy(locale = "fr_FR", languages = setOf("fr", "de")))
        val germanDevice = LibraryDeviceSpec(35, listOf("arm64-v8a"), 420, listOf("de-DE", "en-US"), emptySet(), 0)

        assertEquals("multi", selected(base.copy(variants = listOf(enOnly, multiLang)), germanDevice).variantId)
    }

    @Test fun `equal density distance prefers crisper higher density`() {
        val base = app()
        val v = base.variants.single()
        val lowDpi = v.copy(id = "a_low", compatibility = v.compatibility.copy(density = 320))
        val highDpi = v.copy(id = "z_high", compatibility = v.compatibility.copy(density = 480))
        val device400 = LibraryDeviceSpec(35, listOf("arm64-v8a"), 400, listOf("ru_RU"), emptySet(), 0)

        assertEquals("z_high", selected(base.copy(variants = listOf(lowDpi, highDpi)), device400).variantId)
    }

    @Test fun `tv device prefers leanback variant and touchscreen implies faketouch`() {
        val base = app()
        val v = base.variants.single()
        val phone = v.copy(id = "phone", compatibility = v.compatibility.copy(requiredFeatures = setOf(LibraryDeviceSpec.FEATURE_FAKETOUCH)))
        val tv = v.copy(id = "tv_leanback", compatibility = v.compatibility.copy(requiredFeatures = setOf(LibraryDeviceSpec.FEATURE_LEANBACK)))

        val tvDevice = LibraryDeviceSpec(35, listOf("arm64-v8a"), 320, listOf("ru_RU"),
            setOf(LibraryDeviceSpec.FEATURE_LEANBACK, LibraryDeviceSpec.FEATURE_FAKETOUCH), 0)
        assertTrue(tvDevice.isTv)
        assertFalse(tvDevice.isTablet)
        assertEquals("tv_leanback", selected(base.copy(variants = listOf(phone, tv)), tvDevice).variantId)

        // Phone with touchscreen satisfies faketouch implicitly even if faketouch is omitted.
        val phoneDevice = LibraryDeviceSpec(35, listOf("arm64-v8a"), 420, listOf("ru_RU"),
            setOf(LibraryDeviceSpec.FEATURE_TOUCHSCREEN), 0, smallestScreenWidthDp = 411)
        assertFalse(phoneDevice.isTv)
        assertFalse(phoneDevice.isTablet)
        assertEquals("phone", selected(base.copy(variants = listOf(phone, tv)), phoneDevice).variantId)

        val tabletDevice = phoneDevice.copy(smallestScreenWidthDp = 720)
        assertTrue(tabletDevice.isTablet)
    }

    @Test fun `combined incompatibility reasons are all reported and update policy checks signers`() {
        val base = app()
        val bad = base.variants.single().copy(
            compatibility = base.variants.single().compatibility.copy(minSdk = 36, nativeAbis = setOf("x86_64"))
        )
        val result = LibraryVariantPolicy.select(base.copy(variants = listOf(bad)), device(listOf("arm64-v8a"), sdk = 30))
        assertEquals(
            setOf(LibraryIncompatibility.ANDROID, LibraryIncompatibility.ABI),
            (result as LibrarySelection.Unsupported).reasons
        )

        val version = selected(base)
        assertTrue(LibraryUpdatePolicy.canUpdateInPlace(99, setOf("b".repeat(64)), version, 35))
        assertFalse(LibraryUpdatePolicy.canUpdateInPlace(99, setOf("c".repeat(64)), version, 35))
        assertFalse(LibraryUpdatePolicy.canUpdateInPlace(100, setOf("b".repeat(64)), version, 35))
    }
}
