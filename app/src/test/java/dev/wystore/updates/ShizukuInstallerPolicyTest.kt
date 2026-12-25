package dev.wystore.updates

import dev.wystore.updates.model.QueueErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuInstallerPolicyTest {

    @Test
    fun statusResolutionCoversNotInstalledStoppedPermissionAndReady() {
        assertEquals(
            ShizukuStatus.NOT_INSTALLED,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = false,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuStatus.STOPPED,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = true,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuStatus.STOPPED,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = true,
                binderAlive = true,
                preV11 = true,
                permissionGranted = true
            )
        )
        assertEquals(
            ShizukuStatus.PERMISSION_REQUIRED,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuStatus.READY,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = true
            )
        )
    }

    @Test
    fun suiBinderWithoutManagerPackageResolvesAsReadyOrPermissionRequired() {
        assertEquals(
            ShizukuStatus.READY,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = false,
                binderAlive = true,
                preV11 = false,
                permissionGranted = true
            )
        )
        assertEquals(
            ShizukuStatus.PERMISSION_REQUIRED,
            ShizukuInstallPolicy.resolveStatus(
                packageInstalled = false,
                binderAlive = true,
                preV11 = false,
                permissionGranted = false
            )
        )
    }

    @Test
    fun createSessionArgsMatchAndroidApiLevelsAndUpdateFlag() {
        assertEquals(
            listOf("pm", "install-create", "--user", "0", "-i", "app.wystore", "--update-ownership"),
            ShizukuInstallPolicy.createSessionArgs(
                update = false,
                installerPackageName = "app.wystore",
                sdkInt = 34
            )
        )
        assertEquals(
            listOf("pm", "install-create", "--user", "10", "-i", "app.wystore", "-r", "--update-ownership"),
            ShizukuInstallPolicy.createSessionArgs(
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 36,
                userId = 10
            )
        )
        assertEquals(
            listOf("pm", "install-create", "--user", "0", "-i", "app.wystore", "-r"),
            ShizukuInstallPolicy.createSessionArgs(
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 33
            )
        )
    }

    @Test
    fun splitWriteCommitAbandonAndUninstallArgsAreBuiltWithoutShellQuoting() {
        assertEquals(
            listOf("pm", "install-write", "-S", "123456", "42", "base.apk", "-"),
            ShizukuInstallPolicy.writeSplitArgs(123_456L, 42, "base.apk")
        )
        assertEquals(
            listOf("pm", "install-commit", "42"),
            ShizukuInstallPolicy.commitSessionArgs(42)
        )
        assertEquals(
            listOf("pm", "install-abandon", "42"),
            ShizukuInstallPolicy.abandonSessionArgs(42)
        )
        assertEquals(
            listOf("pm", "uninstall", "--user", "10", "ru.russianpost.android"),
            ShizukuInstallPolicy.uninstallArgs("ru.russianpost.android", userId = 10)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidInstallerPackageIsRejected() {
        ShizukuInstallPolicy.createSessionArgs(false, "app.wystore; rm -rf /", 34)
    }

    @Test(expected = IllegalArgumentException::class)
    fun splitNameWithPathTraversalIsRejected() {
        ShizukuInstallPolicy.writeSplitArgs(100L, 1, "../base.apk")
    }

    @Test
    fun parsesSessionIdFromPmOutput() {
        assertEquals(
            18349201,
            ShizukuInstallPolicy.parseSessionId("Success: created install session [18349201]\n")
        )
        assertNull(ShizukuInstallPolicy.parseSessionId("Failure [INSTALL_FAILED_INTERNAL_ERROR]"))
        assertNull(ShizukuInstallPolicy.parseSessionId(""))
    }

    @Test
    fun classifiesCommitSuccessAndAndroidRefusalCodesExplicitly() {
        val success = ShizukuInstallPolicy.classifyCommitOutput(0, "Success\n")
        assertTrue(success.success)
        assertNull(success.failure)
        assertNull(success.errorCode)

        val conflict = ShizukuInstallPolicy.classifyCommitOutput(
            1,
            "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package signatures do not match]"
        )
        assertFalse(conflict.success)
        assertEquals(ShizukuFailure.UPDATE_INCOMPATIBLE, conflict.failure)
        assertEquals(QueueErrorCode.INSTALL_CONFLICT, conflict.errorCode)
        assertFalse(conflict.shouldFallbackToStandardInstaller)

        val downgrade = ShizukuInstallPolicy.classifyCommitOutput(
            1,
            "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"
        )
        assertEquals(ShizukuFailure.DOWNGRADE, downgrade.failure)
        assertEquals(QueueErrorCode.DOWNGRADE, downgrade.errorCode)
        assertFalse(downgrade.shouldFallbackToStandardInstaller)

        val storage = ShizukuInstallPolicy.classifyCommitOutput(
            1,
            "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"
        )
        assertEquals(ShizukuFailure.STORAGE_FULL, storage.failure)
        assertEquals(QueueErrorCode.STORAGE_FULL, storage.errorCode)
        assertFalse(storage.shouldFallbackToStandardInstaller)

        val abi = ShizukuInstallPolicy.classifyCommitOutput(
            1,
            "Failure [INSTALL_FAILED_NO_MATCHING_ABIS: Failed to extract native libraries]"
        )
        assertEquals(ShizukuFailure.INCOMPATIBLE, abi.failure)
        assertEquals(QueueErrorCode.INCOMPATIBLE, abi.errorCode)
        assertFalse(abi.shouldFallbackToStandardInstaller)

        for (restrictedOutput in listOf(
            "Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]",
            "Failure [INSTALL_FAILED_ABORTED: User rejected permissions]",
            "java.lang.SecurityException: Shell does not have permission to access user 0",
            "Permission denied"
        )) {
            val restricted = ShizukuInstallPolicy.classifyCommitOutput(1, restrictedOutput)
            assertFalse(restricted.success)
            assertEquals(ShizukuFailure.USER_RESTRICTED, restricted.failure)
            assertTrue("Expected fallback for: $restrictedOutput", restricted.shouldFallbackToStandardInstaller)
        }
    }

    @Test
    fun updateOwnershipRetryPolicyRecognizesRomRefusalsAndOmitsFlagOnRetry() {
        assertEquals(
            listOf("pm", "install-create", "--user", "0", "-i", "app.wystore", "-r"),
            ShizukuInstallPolicy.createSessionArgs(
                update = true,
                installerPackageName = "app.wystore",
                sdkInt = 35,
                requestUpdateOwnership = false
            )
        )
        assertTrue(ShizukuInstallPolicy.shouldRetryCreateWithoutUpdateOwnership("Error: Unknown option: --update-ownership"))
        assertTrue(ShizukuInstallPolicy.shouldRetryCreateWithoutUpdateOwnership("java.lang.SecurityException: update-ownership denied"))
        assertFalse(ShizukuInstallPolicy.shouldRetryCreateWithoutUpdateOwnership("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"))
        assertFalse(ShizukuInstallPolicy.shouldRetryCreateWithoutUpdateOwnership(""))
    }

    @Test
    fun shizukuTransportFailuresSignalGracefulFallbackToStandardInstaller() {
        listOf(
            ShizukuFailure.NOT_AVAILABLE,
            ShizukuFailure.PERMISSION_DENIED,
            ShizukuFailure.BINDER_ERROR,
            ShizukuFailure.TIMED_OUT,
            ShizukuFailure.SESSION_NOT_CREATED,
            ShizukuFailure.WRITE_FAILED
        ).forEach { failure ->
            val outcome = ShizukuInstallOutcome(false, "error", failure, QueueErrorCode.INSTALL_FAILED)
            assertTrue("$failure should fall back", outcome.shouldFallbackToStandardInstaller)
        }
    }

    @Test
    fun binderWaitTimeoutUsesFullWindowWhenInstalledAndShortSuiWindowWhenAbsent() {
        assertEquals(
            ShizukuInstallPolicy.DEFAULT_BINDER_WAIT_MILLIS,
            ShizukuInstallPolicy.binderWaitTimeoutMillis(packageInstalled = true)
        )
        assertEquals(
            ShizukuInstallPolicy.SUI_BINDER_WAIT_MILLIS,
            ShizukuInstallPolicy.binderWaitTimeoutMillis(packageInstalled = false)
        )
        assertEquals(
            150L,
            ShizukuInstallPolicy.binderWaitTimeoutMillis(packageInstalled = false, timeoutMillis = 150L)
        )
        assertEquals(
            0L,
            ShizukuInstallPolicy.binderWaitTimeoutMillis(packageInstalled = true, timeoutMillis = 0L)
        )
    }
}
