package dev.wystore.root

import dev.wystore.data.ArchiveIdentity
import dev.wystore.data.SigningVerifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RootInstallerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeApk(name: String, sizeBytes: Int): File =
        tempFolder.newFile(name).apply { writeBytes(ByteArray(sizeBytes) { (it and 0xFF).toByte() }) }

    @Test
    fun updateOwnershipRetryPolicyRecognizesRomRefusalsAndOmitsFlagOnRetry() {
        assertEquals(
            "pm install-create --user 0 -i app.wystore -r",
            RootInstaller.createSessionCommand(
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 35,
                requestUpdateOwnership = false
            )
        )
        assertTrue(RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership("Error: Unknown option: --update-ownership"))
        assertTrue(RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership("java.lang.SecurityException: update-ownership denied"))
        assertTrue(RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership("java.lang.IllegalArgumentException: invalid flag"))
        assertFalse(RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"))
        assertFalse(RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership(""))
    }

    @Test
    fun installRetriesCreateWithoutUpdateOwnershipWhenRomRejectsFlagOnAndroid14Plus() = runBlocking {
        val base = fakeApk("base.apk", 1024)
        val commands = mutableListOf<String>()
        var createCalls = 0

        val result = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = true,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            commands += command
            when {
                command.startsWith("pm install-create") -> {
                    createCalls++
                    if (createCalls == 1) {
                        RootResult(false, "Error: Unknown option: --update-ownership")
                    } else {
                        RootResult(true, "Success: created install session [404]")
                    }
                }
                command.startsWith("pm install-write") -> RootResult(true, "Success: streamed 1024 bytes")
                command == "pm install-commit 404" -> RootResult(true, "Success")
                else -> error("Unexpected command: $command")
            }
        }

        assertTrue(result.success)
        assertNull(result.failure)
        assertEquals(
            "pm install-create --user 0 -i app.wystore -r --update-ownership",
            commands[0]
        )
        assertEquals(
            "pm install-create --user 0 -i app.wystore -r",
            commands[1]
        )
        assertFalse(commands.any { it.startsWith("pm install-abandon") })
    }

    @Test
    fun installDoesNotRetryWithoutUpdateOwnershipOnStorageOrTimeoutFailure() = runBlocking {
        val base = fakeApk("base.apk", 512)
        val storageCommands = mutableListOf<String>()
        val storageResult = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = false,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            storageCommands += command
            RootResult(false, "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]")
        }
        assertFalse(storageResult.success)
        assertEquals(RootFailure.SESSION_NOT_CREATED, storageResult.failure)
        assertEquals(1, storageCommands.size)

        val timeoutCommands = mutableListOf<String>()
        val timeoutResult = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = false,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            timeoutCommands += command
            RootResult(false, "su timed out after 30s: Unknown option", RootFailure.TIMED_OUT)
        }
        assertFalse(timeoutResult.success)
        assertEquals(RootFailure.TIMED_OUT, timeoutResult.failure)
        assertEquals(1, timeoutCommands.size)
    }

    @Test
    fun commitStartedGuardNeverAbandonsAfterCommitDispatchedOnTimeoutFailureOrCancellation() = runBlocking {
        val base = fakeApk("base_commit.apk", 2048)

        // 1. Commit times out -> must NOT abandon live session
        val timeoutCommands = mutableListOf<String>()
        val timedOut = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = true,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            timeoutCommands += command
            when {
                command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [501]")
                command.startsWith("pm install-write") -> RootResult(true, "Success")
                command == "pm install-commit 501" -> RootResult(false, "su timed out after 120s", RootFailure.TIMED_OUT)
                else -> error("Unexpected command: $command")
            }
        }
        assertFalse(timedOut.success)
        assertEquals(RootFailure.TIMED_OUT, timedOut.failure)
        assertFalse(timeoutCommands.any { it.startsWith("pm install-abandon") })

        // 2. Commit returns failure -> must NOT abandon
        val failCommands = mutableListOf<String>()
        val refused = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = true,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            failCommands += command
            when {
                command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [502]")
                command.startsWith("pm install-write") -> RootResult(true, "Success")
                command == "pm install-commit 502" -> RootResult(false, "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]")
                else -> error("Unexpected command: $command")
            }
        }
        assertFalse(refused.success)
        assertFalse(failCommands.any { it.startsWith("pm install-abandon") })

        // 3. Cancellation during pm install-commit -> must NOT abandon
        val cancelCommands = mutableListOf<String>()
        val cancelled = runCatching {
            RootInstaller().installWithExecutor(
                files = listOf(base),
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 35,
                userId = 0
            ) { command, _, _ ->
                cancelCommands += command
                when {
                    command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [503]")
                    command.startsWith("pm install-write") -> RootResult(true, "Success")
                    command == "pm install-commit 503" -> throw CancellationException("cancelled mid-commit")
                    else -> error("Unexpected command: $command")
                }
            }
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertFalse(cancelCommands.any { it.startsWith("pm install-abandon") })
    }

    @Test
    fun preCommitFailureOrBeforeCommitAbortStillAbandonsSession() = runBlocking {
        val base = fakeApk("base_abort.apk", 1024)

        // 1. Write fails (both path and stdin) -> session MUST be abandoned
        val writeFailCommands = mutableListOf<String>()
        val writeFailed = RootInstaller().installWithExecutor(
            files = listOf(base),
            update = true,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, _, _ ->
            writeFailCommands += command
            when {
                command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [601]")
                command.startsWith("pm install-write") -> RootResult(false, "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]")
                command == "pm install-abandon 601" -> RootResult(true, "Success")
                else -> error("Unexpected command: $command")
            }
        }
        assertFalse(writeFailed.success)
        assertEquals(RootFailure.WRITE_FAILED, writeFailed.failure)
        assertTrue(writeFailCommands.contains("pm install-abandon 601"))

        // 2. beforeCommit throws (policy abort) -> session MUST be abandoned and commit never runs
        val abortCommands = mutableListOf<String>()
        val abortError = runCatching {
            RootInstaller().installWithExecutor(
                files = listOf(base),
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 35,
                userId = 0,
                beforeCommit = { throw IllegalStateException("policy disabled") }
            ) { command, _, _ ->
                abortCommands += command
                when {
                    command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [602]")
                    command.startsWith("pm install-write") -> RootResult(true, "Success")
                    command == "pm install-abandon 602" -> RootResult(true, "Success")
                    else -> error("Unexpected command: $command")
                }
            }
        }.exceptionOrNull()
        assertTrue(abortError is IllegalStateException)
        assertTrue(abortCommands.contains("pm install-abandon 602"))
        assertFalse(abortCommands.any { it.startsWith("pm install-commit") })
    }

    @Test
    fun mixedDeltaAndFullReorderedSplitPlanStagesBaseApkFirstWithStdinFallback() = runBlocking {
        val splitArm64 = fakeApk("delta_patched_0.apk", 3333)
        val fullBase = fakeApk("item_1_base.apk", 7777)
        val splitRu = fakeApk("delta_patched_2.apk", 1111)
        val cert = "a".repeat(64)

        val verified = SigningVerifier.buildVerifiedPlan(
            files = listOf(splitArm64, fullBase, splitRu),
            identities = listOf(
                ArchiveIdentity("com.example.split", "2.0", 20L, "config.arm64_v8a", setOf(cert)),
                ArchiveIdentity("com.example.split", "2.0", 20L, null, setOf(cert)),
                ArchiveIdentity("com.example.split", "2.0", 20L, "config.ru", setOf(cert))
            ),
            installed = null,
            expectedPackageName = "com.example.split"
        )
        assertTrue(verified.isValid)
        val plan = verified.plan!!
        assertEquals(fullBase.canonicalFile, plan.files[0])

        val stagedStdin = mutableListOf<Pair<String, File?>>()
        val result = RootInstaller().installWithExecutor(
            files = plan.files,
            update = true,
            installerPackageName = "app.wystore",
            sdkInt = 35,
            userId = 0
        ) { command, stdinFile, _ ->
            when {
                command.startsWith("pm install-create") -> RootResult(true, "Success: created install session [707]")
                command.startsWith("pm install-write") && stdinFile == null -> {
                    // Simulate SELinux path denial forcing stdin streaming fallback
                    RootResult(false, "Permission denied")
                }
                command.startsWith("pm install-write") && stdinFile != null -> {
                    stagedStdin += command to stdinFile
                    RootResult(true, "Success")
                }
                command == "pm install-commit 707" -> RootResult(true, "Success")
                else -> error("Unexpected command: $command")
            }
        }

        assertTrue(result.success)
        assertEquals(3, stagedStdin.size)
        assertEquals("pm install-write -S 7777 707 base.apk -" to fullBase.canonicalFile, stagedStdin[0])
        assertEquals("pm install-write -S 3333 707 split_1.apk -" to splitArm64.canonicalFile, stagedStdin[1])
        assertEquals("pm install-write -S 1111 707 split_2.apk -" to splitRu.canonicalFile, stagedStdin[2])
    }
}
