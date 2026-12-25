package dev.wystore.data.fdroid

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FDroidVersionPolicyTest {

    private fun version(
        code: Long,
        file: String = "/app_$code.apk",
        sha: String = code.toString().padStart(64, '0'),
        minSdk: Int? = 24,
        targetSdk: Int? = 34,
        maxSdk: Int? = null,
        nativeCode: List<String> = emptyList(),
        signers: Set<String> = emptySet()
    ) = FDroidVersion(
        versionCode = code,
        versionName = "1.0.$code",
        fileName = file,
        sha256 = sha,
        sizeBytes = 1024L,
        minSdk = minSdk,
        targetSdk = targetSdk,
        maxSdk = maxSdk,
        nativeCode = nativeCode,
        signerSha256 = signers
    )

    @Test
    fun filtersByMinSdkMaxSdkAbiAndValidSha256() {
        val device = FDroidDeviceProfile(sdkInt = 33, supportedAbis = listOf("arm64-v8a", "armeabi-v7a"))

        assertTrue(FDroidVersionPolicy.isCompatible(version(1, minSdk = 33, maxSdk = 33, nativeCode = listOf("arm64-v8a")), device))
        assertTrue(FDroidVersionPolicy.isCompatible(version(2, minSdk = 21, nativeCode = emptyList()), device))
        assertFalse(FDroidVersionPolicy.isCompatible(version(3, minSdk = 34), device))
        assertFalse(FDroidVersionPolicy.isCompatible(version(4, maxSdk = 32), device))
        assertFalse(FDroidVersionPolicy.isCompatible(version(5, nativeCode = listOf("x86_64")), device))
        assertFalse(FDroidVersionPolicy.isCompatible(version(6, sha = "short"), device))
        assertFalse(FDroidVersionPolicy.isCompatible(version(7, file = "/notes.txt"), device))
    }

    @Test
    fun selectsHighestCompatibleVersionCodeOverNewerIncompatibleVersion() {
        val device = FDroidDeviceProfile(sdkInt = 29, supportedAbis = listOf("armeabi-v7a"))
        val versions = listOf(
            version(300, minSdk = 31, nativeCode = listOf("armeabi-v7a")),
            version(250, minSdk = 26, nativeCode = listOf("arm64-v8a")),
            version(200, minSdk = 26, nativeCode = listOf("armeabi-v7a")),
            version(150, minSdk = 21, nativeCode = emptyList())
        )
        assertEquals(200L, FDroidVersionPolicy.selectBestVersion(versions, device)?.versionCode)
    }

    @Test
    fun prefersPrimaryAbiOverSecondaryAbiAndUniversalOnSameVersionCode() {
        val device = FDroidDeviceProfile(sdkInt = 34, supportedAbis = listOf("arm64-v8a", "armeabi-v7a"))
        val universal = version(100, sha = "a".repeat(64), nativeCode = emptyList())
        val arm32 = version(100, sha = "b".repeat(64), nativeCode = listOf("armeabi-v7a"))
        val arm64 = version(100, sha = "c".repeat(64), nativeCode = listOf("arm64-v8a"))

        assertEquals(arm64, FDroidVersionPolicy.selectBestVersion(listOf(universal, arm32, arm64), device))
        assertEquals(arm32, FDroidVersionPolicy.selectBestVersion(listOf(universal, arm32), device))
        assertEquals(universal, FDroidVersionPolicy.selectBestVersion(listOf(universal), device))
    }

    @Test
    fun updateDetectionChecksVersionCodeAndSignerContinuity() {
        val signerGood = "a".repeat(64)
        val signerOther = "b".repeat(64)
        val pkg = FDroidPackage(
            packageName = "org.example.app",
            repoId = FDroidRepositories.OFFICIAL_ID,
            repoName = "F-Droid",
            repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
            versions = listOf(
                version(20, signers = setOf(signerOther)),
                version(15, signers = setOf(signerGood)),
                version(10, signers = setOf(signerGood))
            )
        )
        val device = FDroidDeviceProfile(sdkInt = 34, supportedAbis = listOf("arm64-v8a"))
        val installed = InstalledApp(
            packageName = "org.example.app",
            label = "Example",
            versionName = "1.0",
            versionCode = 10,
            lastUpdateTime = 0,
            source = InstallSource.OTHER,
            signingDigests = setOf(signerGood)
        )

        val updates = FDroidVersionPolicy.findUpdates(mapOf(pkg.packageName to pkg), listOf(installed), device)
        assertEquals(1, updates.size)
        assertEquals(15L, updates.single().availableVersion.versionCode)

        // Already on 15 -> 20 has a mismatched signer, so no in-place update is offered.
        assertNull(FDroidVersionPolicy.findUpdate(pkg, 15, device, setOf(signerGood)))
    }

    @Test
    fun multiRepoSelectionRespectsSignerContinuityAndDeviceCompatibilityAcrossOfficialAndIzzy() {
        val fdroidSigner = "a".repeat(64)
        val upstreamSigner = "b".repeat(64)
        val deviceApi28 = FDroidDeviceProfile(sdkInt = 28, supportedAbis = listOf("armeabi-v7a"))
        val deviceApi34 = FDroidDeviceProfile(sdkInt = 34, supportedAbis = listOf("arm64-v8a"))

        val officialPkg = FDroidPackage(
            packageName = "org.example.dual",
            repoId = FDroidRepositories.OFFICIAL_ID,
            repoName = "F-Droid",
            repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
            versions = listOf(
                version(110, minSdk = 24, nativeCode = emptyList(), signers = setOf(fdroidSigner))
            )
        )
        val izzyPkg = FDroidPackage(
            packageName = "org.example.dual",
            repoId = FDroidRepositories.IZZYONDROID_ID,
            repoName = "IzzyOnDroid",
            repoBaseUrl = FDroidRepositories.IZZYONDROID_URL,
            versions = listOf(
                version(120, minSdk = 33, nativeCode = listOf("arm64-v8a"), signers = setOf(upstreamSigner))
            )
        )
        val candidates = listOf(izzyPkg, officialPkg)

        // Installed from F-Droid (fdroidSigner) on API 34: Izzy's newer v120 has upstreamSigner,
        // so cross-repo update detection MUST still find Official F-Droid's v110!
        val fdroidUpdate = FDroidVersionPolicy.findUpdateAcrossRepos(
            candidates = candidates,
            installedVersionCode = 100,
            device = deviceApi34,
            installedSigners = setOf(fdroidSigner)
        )
        assertEquals(FDroidRepositories.OFFICIAL_ID, fdroidUpdate?.pkg?.repoId)
        assertEquals(110L, fdroidUpdate?.availableVersion?.versionCode)

        // Installed from IzzyOnDroid (upstreamSigner) on API 34: gets Izzy's v120.
        val izzyUpdate = FDroidVersionPolicy.findUpdateAcrossRepos(
            candidates = candidates,
            installedVersionCode = 100,
            device = deviceApi34,
            installedSigners = setOf(upstreamSigner)
        )
        assertEquals(FDroidRepositories.IZZYONDROID_ID, izzyUpdate?.pkg?.repoId)
        assertEquals(120L, izzyUpdate?.availableVersion?.versionCode)

        // Fresh install on API 28 arm32: Izzy's v120 is incompatible (minSdk 33 + arm64), so
        // Official F-Droid's compatible v110 is selected instead of failing!
        val compatible = FDroidVersionPolicy.selectBestPackageAndVersion(candidates, deviceApi28)
        assertEquals(FDroidRepositories.OFFICIAL_ID, compatible?.first?.repoId)
        assertEquals(110L, compatible?.second?.versionCode)
    }

    @Test
    fun multipleCoSignersRequireExactSignerSetMatch() {
        val s1 = "1".repeat(64)
        val s2 = "2".repeat(64)
        val coSigned = version(10, signers = setOf(s1, s2)).copy(hasMultipleSigners = true)
        assertTrue(FDroidVersionPolicy.signerMatches(coSigned, setOf(s1, s2)))
        assertFalse(FDroidVersionPolicy.signerMatches(coSigned, setOf(s1)))
    }
}
