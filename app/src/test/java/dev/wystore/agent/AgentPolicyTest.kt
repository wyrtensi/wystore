package dev.wystore.agent

import com.google.gson.JsonParser
import dev.wystore.data.GitHubRepository
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.updates.model.QueueErrorCode
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPolicyTest {

    @Test
    fun onlyShellAndRootMayCall() {
        assertTrue(AgentPolicy.isAllowedCaller(2000))
        assertTrue(AgentPolicy.isAllowedCaller(0))
        assertFalse(AgentPolicy.isAllowedCaller(10234))
        assertFalse(AgentPolicy.isAllowedCaller(1000))
    }

    @Test
    fun packageListIsSplitTrimmedAndDeduplicated() {
        val parsed = AgentPolicy.parsePackages(" ru.one , ru.two\nru.one  ru.three ")
        assertEquals(listOf("ru.one", "ru.two", "ru.three"), parsed.valid)
        assertEquals(emptyList<String>(), parsed.invalid)
    }

    @Test
    fun invalidNamesAreReportedNotQueued() {
        val parsed = AgentPolicy.parsePackages("ru.ok,../etc,noDot,")
        assertEquals(listOf("ru.ok"), parsed.valid)
        assertEquals(listOf("../etc", "noDot"), parsed.invalid)
    }

    @Test
    fun aListLongerThanTheLimitIsCut() {
        val names = (1..AgentPolicy.MAX_PACKAGES + 5).joinToString(",") { "ru.app$it" }
        val parsed = AgentPolicy.parsePackages(names)
        assertEquals(AgentPolicy.MAX_PACKAGES, parsed.valid.size)
        assertEquals(5, parsed.overLimit.size)
    }

    @Test
    fun parseInstallRequestsHandlesPlainPackagesAsAuto() {
        val parsed = AgentPolicy.parseInstallRequests(" ru.one , ru.two\nru.one  ru.three ")
        assertEquals(
            listOf(
                AgentPolicy.InstallRequest("ru.one", AgentPolicy.RequestedSource.AUTO, packageName = "ru.one"),
                AgentPolicy.InstallRequest("ru.two", AgentPolicy.RequestedSource.AUTO, packageName = "ru.two"),
                AgentPolicy.InstallRequest("ru.three", AgentPolicy.RequestedSource.AUTO, packageName = "ru.three")
            ),
            parsed.valid
        )
        assertEquals(emptyList<String>(), parsed.invalid)
        assertEquals(emptyList<String>(), parsed.overLimit)
        assertNull(parsed.invalidSource)
    }

    @Test
    fun parseInstallRequestsHandlesAllSourcePrefixesCaseInsensitively() {
        val parsed = AgentPolicy.parseInstallRequests(
            listOf(
                "RuStore:ru.one",
                "wystore:com.example.lib",
                "LIBRARY:com.example.lib",
                "library:com.example.other",
                "FDroid:org.fdroid.fdroid",
                "GitHub:amnezia-vpn/amnezia-client",
                "github:org.amnezia.vpn",
                "github:2dust/v2rayNG",
                "github:https://github.com/TeamNewPipe/NewPipe",
                "AUTO:ru.auto.app"
            ).joinToString(",")
        )
        assertEquals(emptyList<String>(), parsed.invalid)
        assertEquals(8, parsed.valid.size)
        assertEquals(AgentPolicy.RequestedSource.RUSTORE, parsed.valid[0].source)
        assertEquals("ru.one", parsed.valid[0].packageName)

        assertEquals(AgentPolicy.RequestedSource.WY_STORE, parsed.valid[1].source)
        assertEquals("com.example.lib", parsed.valid[1].packageName)

        assertEquals(AgentPolicy.RequestedSource.WY_STORE, parsed.valid[2].source)
        assertEquals("com.example.other", parsed.valid[2].packageName)

        assertEquals(AgentPolicy.RequestedSource.FDROID, parsed.valid[3].source)
        assertEquals("org.fdroid.fdroid", parsed.valid[3].packageName)

        assertEquals(AgentPolicy.RequestedSource.GITHUB, parsed.valid[4].source)
        assertEquals(GitHubRepository("amnezia-vpn", "amnezia-client"), parsed.valid[4].githubRepository)

        assertEquals(AgentPolicy.RequestedSource.GITHUB, parsed.valid[5].source)
        assertEquals(GitHubRepository("2dust", "v2rayNG"), parsed.valid[5].githubRepository)

        assertEquals(AgentPolicy.RequestedSource.GITHUB, parsed.valid[6].source)
        assertEquals(GitHubRepository("TeamNewPipe", "NewPipe"), parsed.valid[6].githubRepository)

        assertEquals(AgentPolicy.RequestedSource.AUTO, parsed.valid[7].source)
        assertEquals("ru.auto.app", parsed.valid[7].packageName)
    }

    @Test
    fun parseInstallRequestsResolvesCuratedGitHubPackageName() {
        val parsed = AgentPolicy.parseInstallRequests("github:org.amnezia.vpn")
        assertEquals(emptyList<String>(), parsed.invalid)
        assertEquals(1, parsed.valid.size)
        val item = parsed.valid[0]
        assertEquals(AgentPolicy.RequestedSource.GITHUB, item.source)
        assertEquals("org.amnezia.vpn", item.packageName)
        assertEquals(GitHubRepository("amnezia-vpn", "amnezia-client"), item.githubRepository)
    }

    @Test
    fun parseInstallRequestsAppliesDefaultExtraSourceAndAllowsPerItemOverride() {
        val parsed = AgentPolicy.parseInstallRequests(
            "com.lib.one,fdroid:org.fdroid.fdroid,github:2dust/v2rayNG",
            defaultSourceArg = "library"
        )
        assertEquals(emptyList<String>(), parsed.invalid)
        assertEquals(3, parsed.valid.size)
        assertEquals(AgentPolicy.RequestedSource.WY_STORE, parsed.valid[0].source)
        assertEquals("com.lib.one", parsed.valid[0].packageName)
        assertEquals(AgentPolicy.RequestedSource.FDROID, parsed.valid[1].source)
        assertEquals("org.fdroid.fdroid", parsed.valid[1].packageName)
        assertEquals(AgentPolicy.RequestedSource.GITHUB, parsed.valid[2].source)
        assertEquals(GitHubRepository("2dust", "v2rayNG"), parsed.valid[2].githubRepository)

        val githubDefault = AgentPolicy.parseInstallRequests(
            "2dust/v2rayNG,https://github.com/TeamNewPipe/NewPipe,org.amnezia.vpn",
            defaultSourceArg = "github"
        )
        assertEquals(emptyList<String>(), githubDefault.invalid)
        assertEquals(3, githubDefault.valid.size)
        assertEquals(GitHubRepository("2dust", "v2rayNG"), githubDefault.valid[0].githubRepository)
        assertEquals(GitHubRepository("TeamNewPipe", "NewPipe"), githubDefault.valid[1].githubRepository)
        assertEquals(GitHubRepository("amnezia-vpn", "amnezia-client"), githubDefault.valid[2].githubRepository)
        assertEquals("org.amnezia.vpn", githubDefault.valid[2].packageName)
    }

    @Test
    fun parseInstallRequestsRejectsInvalidSourcesTargetsAndReservedRepos() {
        val parsed = AgentPolicy.parseInstallRequests(
            listOf(
                "ru.ok",
                "unknown:ru.bad",
                ":ru.missingprefix",
                "wystore:",
                "wystore:owner/repo",
                "fdroid:noDot",
                "rustore:../etc",
                "github:com.not.in.curated.catalog",
                "github:wyrtensi/wystore",
                "github:wyrtensi/wystore-library",
                "owner/repo"
            ).joinToString(",")
        )
        assertEquals(listOf("ru.ok"), parsed.valid.map { it.target })
        assertEquals(
            listOf(
                "unknown:ru.bad",
                ":ru.missingprefix",
                "wystore:",
                "wystore:owner/repo",
                "fdroid:noDot",
                "rustore:../etc",
                "github:com.not.in.curated.catalog",
                "github:wyrtensi/wystore",
                "github:wyrtensi/wystore-library",
                "owner/repo"
            ),
            parsed.invalid
        )

        val badDefault = AgentPolicy.parseInstallRequests("ru.one,wystore:ru.two", defaultSourceArg = "bogus")
        assertEquals("bogus", badDefault.invalidSource)
        assertEquals(listOf("ru.one"), badDefault.invalid)
        assertEquals(listOf("ru.two"), badDefault.valid.map { it.target })
    }

    @Test
    fun parseInstallRequestsEnforcesMaxPackageLimit() {
        val names = (1..AgentPolicy.MAX_PACKAGES + 4).joinToString(",") { "wystore:com.app$it" }
        val parsed = AgentPolicy.parseInstallRequests(names)
        assertEquals(AgentPolicy.MAX_PACKAGES, parsed.valid.size)
        assertEquals(4, parsed.overLimit.size)
        assertEquals("wystore:com.app${AgentPolicy.MAX_PACKAGES + 1}", parsed.overLimit.first())
    }

    @Test
    fun installIsConfirmedOnlyForTheVerifiedSignatureAndVersion() {
        val digests = setOf("aa", "bb")
        assertTrue(AgentPolicy.confirmsInstall(20, digests, installedVersionCode = 20, installedDigests = digests))
        assertTrue(AgentPolicy.confirmsInstall(20, digests, installedVersionCode = 21, installedDigests = digests))
        assertFalse(AgentPolicy.confirmsInstall(20, digests, installedVersionCode = 19, installedDigests = digests))
        assertFalse(AgentPolicy.confirmsInstall(20, digests, installedVersionCode = 20, installedDigests = setOf("aa")))
        assertFalse(AgentPolicy.confirmsInstall(20, digests, installedVersionCode = null, installedDigests = emptySet()))
        // A row without a verified identity cannot vouch for anything.
        assertFalse(AgentPolicy.confirmsInstall(20, emptySet(), installedVersionCode = 20, installedDigests = emptySet()))
    }

    @Test
    fun statusCarriesWhatTheAgentNeeds() {
        val row = QueueItemSnapshot(
            id = "q1", packageName = "ru.one", label = "One", versionName = "2.0", versionCode = 20,
            source = ManagedSource.RUSTORE, state = QueueState.FAILED, priority = 10, position = 0,
            downloadedBytes = 5, totalBytes = 10, errorCode = QueueErrorCode.NETWORK, errorDetail = "HTTP 500"
        )
        val json = JsonParser.parseString(
            AgentPolicy.statusJson(listOf(AgentPolicy.RowStatus(row, listOf(123L, 45L))))
        ).asJsonObject
        val item = json.getAsJsonArray("rows")[0].asJsonObject
        assertEquals("q1", item["id"].asString)
        assertEquals("ru.one", item["package"].asString)
        assertEquals("RUSTORE", item["source"].asString)
        assertFalse(item.has("githubRepository"))
        assertEquals("FAILED", item["state"].asString)
        assertEquals("NETWORK", item["error"].asString)
        assertEquals("HTTP 500", item["detail"].asString)
        assertEquals(20L, item["versionCode"].asLong)
        val artifacts = item.getAsJsonArray("artifacts")
        assertEquals(2, artifacts.size())
        assertEquals("content://app.wystore.agent/artifact/q1/1", artifacts[1].asJsonObject["uri"].asString)
        assertEquals(45L, artifacts[1].asJsonObject["size"].asLong)
    }

    @Test
    fun statusIncludesSourceAndGitHubRepositoryForAllSources() {
        val libraryRow = QueueItemSnapshot(
            id = "q-lib", packageName = "com.example.lib", label = "Lib App", versionName = "1.2", versionCode = 12,
            source = ManagedSource.WY_STORE, state = QueueState.READY_TO_INSTALL, priority = 10, position = 0
        )
        val fdroidRow = QueueItemSnapshot(
            id = "q-fd", packageName = "org.fdroid.fdroid", label = "F-Droid", versionName = "1.20", versionCode = 120,
            source = ManagedSource.FDROID, state = QueueState.DOWNLOADING, priority = 10, position = 1
        )
        val githubRow = QueueItemSnapshot(
            id = "q-gh", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "4.8", versionCode = 48,
            source = ManagedSource.GITHUB, state = QueueState.READY_TO_INSTALL, priority = 10, position = 2,
            githubRepository = GitHubRepository("amnezia-vpn", "amnezia-client")
        )
        val rows = JsonParser.parseString(
            AgentPolicy.statusJson(
                listOf(
                    AgentPolicy.RowStatus(libraryRow, listOf(100L, 50L)),
                    AgentPolicy.RowStatus(fdroidRow, emptyList()),
                    AgentPolicy.RowStatus(githubRow, listOf(200L))
                )
            )
        ).asJsonObject.getAsJsonArray("rows")

        val libJson = rows[0].asJsonObject
        assertEquals("WY_STORE", libJson["source"].asString)
        assertFalse(libJson.has("githubRepository"))

        val fdJson = rows[1].asJsonObject
        assertEquals("FDROID", fdJson["source"].asString)
        assertFalse(fdJson.has("githubRepository"))

        val ghJson = rows[2].asJsonObject
        assertEquals("GITHUB", ghJson["source"].asString)
        assertEquals("amnezia-vpn/amnezia-client", ghJson["githubRepository"].asString)
    }

    @Test
    fun preferredManagedSourceForAutoPreservesEnabledManagedSource() {
        val libraryManaged = ManagedApp(
            packageName = "org.telegram.messenger",
            label = "Telegram",
            pinnedDigests = setOf("aa"),
            source = ManagedSource.WY_STORE,
            sourceRevision = 2L
        )
        assertEquals(
            ManagedSource.WY_STORE,
            AgentPolicy.preferredManagedSourceForAuto(
                managed = libraryManaged,
                libraryEnabled = true,
                fdroidEnabled = true,
                githubEnabled = true
            )
        )
        assertNull(
            AgentPolicy.preferredManagedSourceForAuto(
                managed = libraryManaged,
                libraryEnabled = false,
                fdroidEnabled = true,
                githubEnabled = true
            )
        )

        val fdroidManaged = ManagedApp(
            packageName = "org.fdroid.fdroid",
            label = "F-Droid",
            pinnedDigests = setOf("bb"),
            source = ManagedSource.FDROID
        )
        assertEquals(
            ManagedSource.FDROID,
            AgentPolicy.preferredManagedSourceForAuto(
                managed = fdroidManaged,
                libraryEnabled = true,
                fdroidEnabled = true,
                githubEnabled = true
            )
        )
        assertNull(
            AgentPolicy.preferredManagedSourceForAuto(
                managed = fdroidManaged,
                libraryEnabled = true,
                fdroidEnabled = false,
                githubEnabled = true
            )
        )

        val githubManaged = ManagedApp(
            packageName = "org.amnezia.vpn",
            label = "AmneziaVPN",
            pinnedDigests = setOf("cc"),
            source = ManagedSource.GITHUB,
            githubRepository = GitHubRepository("amnezia-vpn", "amnezia-client")
        )
        assertEquals(
            ManagedSource.GITHUB,
            AgentPolicy.preferredManagedSourceForAuto(
                managed = githubManaged,
                libraryEnabled = true,
                fdroidEnabled = true,
                githubEnabled = true
            )
        )
        assertNull(
            AgentPolicy.preferredManagedSourceForAuto(
                managed = githubManaged,
                libraryEnabled = true,
                fdroidEnabled = true,
                githubEnabled = false
            )
        )
        assertNull(
            AgentPolicy.preferredManagedSourceForAuto(
                managed = null,
                libraryEnabled = true,
                fdroidEnabled = true,
                githubEnabled = true
            )
        )
    }

    @Test
    fun resolveGitHubExpectedPackageNameUsesCuratedPackageForOwnerRepoTargets() {
        assertEquals(
            "org.amnezia.vpn",
            AgentPolicy.resolveGitHubExpectedPackageName(
                repository = GitHubRepository("amnezia-vpn", "amnezia-client"),
                requestedPackageName = null
            )
        )
        assertEquals(
            "org.amnezia.vpn",
            AgentPolicy.resolveGitHubExpectedPackageName(
                repository = GitHubRepository("amnezia-vpn", "amnezia-client"),
                requestedPackageName = "org.amnezia.vpn"
            )
        )
        assertEquals(
            "io.homeassistant.companion.android.minimal",
            AgentPolicy.resolveGitHubExpectedPackageName(
                repository = GitHubRepository("home-assistant", "android"),
                requestedPackageName = "io.homeassistant.companion.android"
            )
        )
        assertNull(
            AgentPolicy.resolveGitHubExpectedPackageName(
                repository = GitHubRepository("example-org", "custom-app"),
                requestedPackageName = null
            )
        )
    }

    @Test
    fun selectReusableGitHubRowPrefersBusyThenWaitingAndSkipsTerminalRows() {
        val repo = GitHubRepository("amnezia-vpn", "amnezia-client")
        val failed = QueueItemSnapshot(
            id = "q-fail", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "",
            versionCode = 10, source = ManagedSource.GITHUB, state = QueueState.FAILED,
            priority = 0, position = 0, githubRepository = repo, updatedAt = 500L
        )
        val installed = QueueItemSnapshot(
            id = "q-done", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "4.8",
            versionCode = 48, source = ManagedSource.GITHUB, state = QueueState.INSTALLED,
            priority = 10, position = 0, githubRepository = repo, updatedAt = 600L
        )
        assertNull(AgentPolicy.selectReusableGitHubRow(listOf(failed, installed)))

        val available = QueueItemSnapshot(
            id = "q-avail", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "",
            versionCode = 999L, source = ManagedSource.GITHUB, state = QueueState.AVAILABLE,
            priority = 0, position = 0, githubRepository = repo, updatedAt = 300L
        )
        val paused = QueueItemSnapshot(
            id = "q-paused", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "",
            versionCode = 999L, source = ManagedSource.GITHUB, state = QueueState.PAUSED,
            priority = 10, position = 0, githubRepository = repo, updatedAt = 400L
        )
        assertEquals("q-paused", AgentPolicy.selectReusableGitHubRow(listOf(failed, available, paused))?.id)
        assertEquals("q-avail", AgentPolicy.selectReusableGitHubRow(listOf(failed, available))?.id)

        val ready = QueueItemSnapshot(
            id = "q-ready", packageName = "org.amnezia.vpn", label = "AmneziaVPN", versionName = "4.9",
            versionCode = 49, source = ManagedSource.GITHUB, state = QueueState.READY_TO_INSTALL,
            priority = 10, position = 0, githubRepository = repo, updatedAt = 200L
        )
        assertEquals("q-ready", AgentPolicy.selectReusableGitHubRow(listOf(available, paused, ready))?.id)
    }
}
