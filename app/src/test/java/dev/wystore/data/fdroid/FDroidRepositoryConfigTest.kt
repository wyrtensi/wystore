package dev.wystore.data.fdroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FDroidRepositoryConfigTest {

    @Test
    fun defaultsIncludeOfficialEnabledAndIzzyOnDroidDisabled() {
        assertEquals(2, FDroidRepositories.DEFAULTS.size)
        assertTrue(FDroidRepositories.OFFICIAL.enabled)
        assertTrue(FDroidRepositories.OFFICIAL.builtIn)
        assertEquals("https://f-droid.org/repo", FDroidRepositories.OFFICIAL.baseUrl)
        assertEquals("https://f-droid.org/repo/index-v2.json", FDroidRepositories.OFFICIAL.indexV2Url)

        assertFalse(FDroidRepositories.IZZYONDROID.enabled)
        assertTrue(FDroidRepositories.IZZYONDROID.builtIn)
        assertEquals("https://apt.izzysoft.de/fdroid/repo", FDroidRepositories.IZZYONDROID.baseUrl)
        assertTrue(FDroidVersionPolicy.isValidSha256(FDroidRepositories.OFFICIAL.fingerprint))
        assertTrue(FDroidVersionPolicy.isValidSha256(FDroidRepositories.IZZYONDROID.fingerprint))
    }

    @Test
    fun normalizesValidHttpsFdroidReposAndBareUrls() {
        val official = FDroidRepositoryUrlPolicy.normalizeAndValidate("https://f-droid.org/repo/")
        assertEquals("https://f-droid.org/repo", official.baseUrl)
        assertNull(official.fingerprint)

        val strippedIndex = FDroidRepositoryUrlPolicy.normalizeAndValidate(
            "https://apt.izzysoft.de/fdroid/repo/index-v2.json"
        )
        assertEquals("https://apt.izzysoft.de/fdroid/repo", strippedIndex.baseUrl)

        val deepLink = FDroidRepositoryUrlPolicy.normalizeAndValidate(
            "fdroidrepos://f-droid.org/repo?fingerprint=${FDroidRepositories.OFFICIAL_FINGERPRINT.uppercase()}"
        )
        assertEquals("https://f-droid.org/repo", deepLink.baseUrl)
        assertEquals(FDroidRepositories.OFFICIAL_FINGERPRINT, deepLink.fingerprint)

        val bare = FDroidRepositoryUrlPolicy.normalizeAndValidate("apt.izzysoft.de/fdroid/repo/")
        assertEquals("https://apt.izzysoft.de/fdroid/repo", bare.baseUrl)
    }

    @Test
    fun rejectsUnsafeOrMalformedRepositoryUrls() {
        val invalid = listOf(
            "",
            "   ",
            "http://f-droid.org/repo",
            "ftp://f-droid.org/repo",
            "file:///etc/passwd",
            "https://user:pass@f-droid.org/repo",
            "https://f-droid.org/repo/../secret",
            "https://f-droid.org/repo with spaces",
            "not-a-url"
        )
        invalid.forEach { raw ->
            assertFalse("Expected rejection for $raw", FDroidRepositoryUrlPolicy.isValid(raw))
            assertThrows(FDroidInvalidRepoUrlException::class.java) {
                FDroidRepositoryUrlPolicy.normalizeAndValidate(raw)
            }
        }
    }

    @Test
    fun createCustomDerivesDeterministicIdAndDefaultNameAndMergesWithoutDuplicates() {
        val customA = FDroidRepositories.createCustom("https://repo.example.org/fdroid/repo/")
        val customB = FDroidRepositories.createCustom("repo.example.org/fdroid/repo/index-v2.json")
        assertEquals(customA.id, customB.id)
        assertEquals("repo.example.org", customA.name)
        assertFalse(customA.builtIn)

        val duplicateOfficial = FDroidRepositories.createCustom("https://f-droid.org/repo", name = "Duplicate")
        val merged = FDroidRepositories.mergeWithDefaults(
            custom = listOf(duplicateOfficial, customA),
            officialEnabled = true,
            izzyEnabled = true
        )
        assertEquals(3, merged.size)
        assertTrue(merged.first { it.id == FDroidRepositories.IZZYONDROID_ID }.enabled)
        assertEquals(1, merged.count { it.baseUrl == FDroidRepositories.OFFICIAL_URL })
    }

    @Test
    fun resolvesRelativeAssetPathsSafelyAndBlocksEscapes() {
        assertEquals(
            "https://f-droid.org/repo/org.example_1.apk",
            FDroidRepositoryUrlPolicy.resolveRelativeUrl("https://f-droid.org/repo/", "/org.example_1.apk")
        )
        assertEquals(
            "https://f-droid.org/repo/icons/org.example.png",
            FDroidRepositoryUrlPolicy.resolveRelativeUrl("https://f-droid.org/repo", "icons/org.example.png")
        )
        listOf(
            "",
            "../secret.apk",
            "/a/../b.apk",
            "https://evil.test/a.apk",
            "a\\b.apk",
            "a.apk?x=1",
            "icons/%2e%2e/secret.png",
            "icons/%2Fsecret.png",
            "icons/%5csecret.png"
        ).forEach { bad ->
            assertThrows(FDroidInvalidRepoUrlException::class.java) {
                FDroidRepositoryUrlPolicy.resolveRelativeUrl("https://f-droid.org/repo", bad)
            }
        }
    }
}
