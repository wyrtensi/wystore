package dev.wystore.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import dev.wystore.data.VerifiedInstallPlan
import dev.wystore.updates.model.QueueErrorCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Current readiness of the Shizuku privileged service on this device. */
enum class ShizukuStatus {
    /** Shizuku manager is not installed and no compatible binder (such as Sui) is running. */
    NOT_INSTALLED,

    /** Shizuku is installed, or reports an unsupported pre-v11 server, and is not ready. */
    STOPPED,

    /** Shizuku binder is alive, but Wy Store has not been granted permission yet. */
    PERMISSION_REQUIRED,

    /** Shizuku binder is alive and permission is granted; silent installs can run immediately. */
    READY
}

/** Snapshot of Shizuku availability for UI status cards and policy checks. */
data class ShizukuSnapshot(
    val status: ShizukuStatus,
    val isInstalled: Boolean,
    val binderAlive: Boolean,
    val permissionGranted: Boolean,
    val serverUid: Int? = null,
    val serverVersion: Int? = null,
    val preV11: Boolean = false
) {
    val isReady: Boolean get() = status == ShizukuStatus.READY
}

/** Categorised reason why a Shizuku install or uninstall did not succeed. */
enum class ShizukuFailure {
    NOT_AVAILABLE,
    PERMISSION_DENIED,
    NO_ARTIFACTS,
    ARTIFACT_MISSING,
    SESSION_NOT_CREATED,
    WRITE_FAILED,
    COMMIT_FAILED,
    UPDATE_INCOMPATIBLE,
    DOWNGRADE,
    INCOMPATIBLE,
    STORAGE_FULL,
    INVALID_PACKAGE_NAME,
    USER_RESTRICTED,
    TIMED_OUT,
    BINDER_ERROR
}

/** Result of one Shizuku package-manager operation. */
data class ShizukuInstallOutcome(
    val success: Boolean,
    val output: String,
    val failure: ShizukuFailure? = null,
    val errorCode: QueueErrorCode? = null
) {
    /** True when the failure came from Shizuku itself rather than Android refusing the APK. */
    val shouldFallbackToStandardInstaller: Boolean
        get() = !success && failure in FALLBACK_FAILURES

    companion object {
        private val FALLBACK_FAILURES = setOf(
            ShizukuFailure.NOT_AVAILABLE,
            ShizukuFailure.PERMISSION_DENIED,
            ShizukuFailure.USER_RESTRICTED,
            ShizukuFailure.BINDER_ERROR,
            ShizukuFailure.TIMED_OUT,
            ShizukuFailure.SESSION_NOT_CREATED,
            ShizukuFailure.WRITE_FAILED
        )
    }
}

/**
 * Pure decision logic and `pm` argv builders / output parsers for [ShizukuInstaller].
 *
 * Kept free of Android framework state so every command line, status transition, and error mapping
 * can be verified directly on the JVM.
 */
object ShizukuInstallPolicy {

    const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    const val DEFAULT_PERMISSION_REQUEST_CODE = 0x5348
    const val DEFAULT_BINDER_WAIT_MILLIS = 2_500L
    const val SUI_BINDER_WAIT_MILLIS = 300L

    fun binderWaitTimeoutMillis(
        packageInstalled: Boolean,
        timeoutMillis: Long = DEFAULT_BINDER_WAIT_MILLIS
    ): Long {
        if (timeoutMillis <= 0L) return 0L
        return if (packageInstalled) timeoutMillis else minOf(timeoutMillis, SUI_BINDER_WAIT_MILLIS)
    }

    private const val UID_RANGE_PER_USER = 100_000
    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val SESSION_ID = Regex("""\[(\d+)]""")

    private val CONFLICT_TOKENS = listOf(
        "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
        "INSTALL_FAILED_SHARED_USER_INCOMPATIBLE",
        "INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES",
        "INSTALL_FAILED_DUPLICATE_PERMISSION"
    )
    private val DOWNGRADE_TOKENS = listOf("INSTALL_FAILED_VERSION_DOWNGRADE")
    private val STORAGE_TOKENS = listOf("INSTALL_FAILED_INSUFFICIENT_STORAGE")
    private val INCOMPATIBLE_TOKENS = listOf(
        "INSTALL_FAILED_OLDER_SDK",
        "INSTALL_FAILED_NO_MATCHING_ABIS",
        "INSTALL_FAILED_CPU_ABI_INCOMPATIBLE"
    )
    private val USER_RESTRICTED_TOKENS = listOf(
        "INSTALL_FAILED_USER_RESTRICTED",
        "INSTALL_FAILED_ABORTED",
        "SecurityException",
        "Permission denied"
    )

    /**
     * Resolves the user-facing status from live signals.
     *
     * A live binder wins over package installation checks because Sui exposes the Shizuku binder
     * on rooted devices without installing the Shizuku manager APK.
     */
    fun resolveStatus(
        packageInstalled: Boolean,
        binderAlive: Boolean,
        preV11: Boolean,
        permissionGranted: Boolean
    ): ShizukuStatus = when {
        binderAlive && !preV11 && permissionGranted -> ShizukuStatus.READY
        binderAlive && !preV11 -> ShizukuStatus.PERMISSION_REQUIRED
        binderAlive -> ShizukuStatus.STOPPED
        packageInstalled -> ShizukuStatus.STOPPED
        else -> ShizukuStatus.NOT_INSTALLED
    }

    fun userIdForUid(uid: Int): Int {
        require(uid >= 0) { "Rejected uid: $uid" }
        return uid / UID_RANGE_PER_USER
    }

    fun isValidPackageName(packageName: String): Boolean = packageName.matches(PACKAGE_NAME)

    fun createSessionArgs(
        update: Boolean,
        installerPackageName: String,
        sdkInt: Int,
        userId: Int = 0,
        requestUpdateOwnership: Boolean = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    ): List<String> {
        require(isValidPackageName(installerPackageName)) {
            "Rejected installer package name: $installerPackageName"
        }
        require(userId >= 0) { "Rejected user id: $userId" }
        return buildList {
            add("pm")
            add("install-create")
            add("--user")
            add(userId.toString())
            add("-i")
            add(installerPackageName)
            if (update) add("-r")
            if (requestUpdateOwnership && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add("--update-ownership")
            }
        }
    }

    /**
     * Some Android 14-16 vendor ROMs reject `--update-ownership` from shell uid 2000 even though
     * the flag is supported on AOSP. When `pm install-create` fails with an option or permission
     * error, retrying once without `--update-ownership` lets the silent install proceed.
     */
    fun shouldRetryCreateWithoutUpdateOwnership(output: String): Boolean {
        val text = output.trim()
        if (text.isEmpty()) return false
        return text.contains("update-ownership", ignoreCase = true) ||
            text.contains("Unknown option", ignoreCase = true) ||
            text.contains("IllegalArgumentException", ignoreCase = true) ||
            text.contains("SecurityException", ignoreCase = true)
    }

    fun stageSplitName(index: Int): String {
        require(index >= 0) { "Rejected split index: $index" }
        return if (index == 0) "base.apk" else "split_$index.apk"
    }

    fun stageWrites(files: List<File>, sessionId: Int): List<Pair<File, List<String>>> =
        files.mapIndexed { index, file ->
            file to writeSplitArgs(
                sizeBytes = file.length(),
                sessionId = sessionId,
                splitName = stageSplitName(index)
            )
        }

    fun writeSplitArgs(sizeBytes: Long, sessionId: Int, splitName: String): List<String> {
        require(sizeBytes > 0L) { "Rejected split size: $sizeBytes" }
        require(sessionId >= 0) { "Rejected session id: $sessionId" }
        require(splitName.isNotBlank() && !splitName.contains('/') && !splitName.contains('\\')) {
            "Rejected split name: $splitName"
        }
        return listOf(
            "pm",
            "install-write",
            "-S",
            sizeBytes.toString(),
            sessionId.toString(),
            splitName,
            "-"
        )
    }

    fun commitSessionArgs(sessionId: Int): List<String> {
        require(sessionId >= 0) { "Rejected session id: $sessionId" }
        return listOf("pm", "install-commit", sessionId.toString())
    }

    fun abandonSessionArgs(sessionId: Int): List<String> {
        require(sessionId >= 0) { "Rejected session id: $sessionId" }
        return listOf("pm", "install-abandon", sessionId.toString())
    }

    fun uninstallArgs(packageName: String, userId: Int = 0): List<String> {
        require(isValidPackageName(packageName)) { "Rejected package name: $packageName" }
        require(userId >= 0) { "Rejected user id: $userId" }
        return listOf("pm", "uninstall", "--user", userId.toString(), packageName)
    }

    fun parseSessionId(output: String): Int? =
        SESSION_ID.find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it >= 0 }

    fun classifyCommitOutput(exitCode: Int, output: String): ShizukuInstallOutcome {
        val trimmed = output.trim()
        if (exitCode == 0 && trimmed.contains("Success", ignoreCase = true)) {
            return ShizukuInstallOutcome(success = true, output = trimmed)
        }
        val mapped = when {
            CONFLICT_TOKENS.any { trimmed.contains(it) } ->
                ShizukuFailure.UPDATE_INCOMPATIBLE to QueueErrorCode.INSTALL_CONFLICT
            DOWNGRADE_TOKENS.any { trimmed.contains(it) } ->
                ShizukuFailure.DOWNGRADE to QueueErrorCode.DOWNGRADE
            STORAGE_TOKENS.any { trimmed.contains(it) } ->
                ShizukuFailure.STORAGE_FULL to QueueErrorCode.STORAGE_FULL
            INCOMPATIBLE_TOKENS.any { trimmed.contains(it) } ->
                ShizukuFailure.INCOMPATIBLE to QueueErrorCode.INCOMPATIBLE
            USER_RESTRICTED_TOKENS.any { trimmed.contains(it, ignoreCase = true) } ->
                ShizukuFailure.USER_RESTRICTED to QueueErrorCode.INSTALL_FAILED
            else -> ShizukuFailure.COMMIT_FAILED to InstallRefusal.codeFor(null, trimmed)
        }
        return ShizukuInstallOutcome(
            success = false,
            output = trimmed,
            failure = mapped.first,
            errorCode = mapped.second
        )
    }

    fun classifyUninstallOutput(exitCode: Int, output: String): ShizukuInstallOutcome {
        val trimmed = output.trim()
        val ok = exitCode == 0 && trimmed.contains("Success", ignoreCase = true)
        return if (ok) {
            ShizukuInstallOutcome(success = true, output = trimmed)
        } else {
            ShizukuInstallOutcome(
                success = false,
                output = trimmed,
                failure = ShizukuFailure.COMMIT_FAILED,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
        }
    }
}

/**
 * Performs silent single-APK and split-APK installs through Shizuku.
 *
 * Uses the public `IShizukuService.newProcess` AIDL surface rather than hidden Android
 * `IPackageInstaller` bindings or reflection on private `Shizuku.newProcess`, keeping the path
 * stable across Android 9 through Android 17 (API 28-36). APK bytes are streamed over stdin into
 * `pm install-write -S <size> <session> <split> -` because shell uid 2000 cannot open files inside
 * Wy Store's private data directory directly.
 */
class ShizukuInstaller(context: Context) {

    private val appContext = context.applicationContext

    fun isInstalled(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageInfo(
                ShizukuInstallPolicy.SHIZUKU_MANAGER_PACKAGE,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(ShizukuInstallPolicy.SHIZUKU_MANAGER_PACKAGE, 0)
        }
        true
    }.getOrDefault(false)

    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean {
        if (!isBinderAlive()) return false
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return false
        return runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isReady(): Boolean = snapshot().isReady

    /**
     * Waits briefly for the Shizuku binder to arrive on a cold-started process before reporting
     * readiness. Returns immediately when already ready; otherwise registers a sticky binder
     * listener and waits up to [timeoutMillis] when Shizuku / Shizuku Next is installed, or a
     * short window for Sui when the manager APK is absent.
     */
    suspend fun awaitReady(
        timeoutMillis: Long = ShizukuInstallPolicy.DEFAULT_BINDER_WAIT_MILLIS
    ): Boolean {
        if (isReady()) return true
        val effectiveTimeout = ShizukuInstallPolicy.binderWaitTimeoutMillis(
            packageInstalled = isInstalled(),
            timeoutMillis = timeoutMillis
        )
        if (effectiveTimeout <= 0L) return isReady()
        val binderArrived = CompletableDeferred<Unit>()
        val listener = Shizuku.OnBinderReceivedListener { binderArrived.complete(Unit) }
        return try {
            addBinderReceivedListener(listener, sticky = true)
            if (isBinderAlive()) {
                binderArrived.complete(Unit)
            }
            withTimeoutOrNull(effectiveTimeout) {
                binderArrived.await()
            }
            isReady()
        } finally {
            removeBinderReceivedListener(listener)
        }
    }

    fun snapshot(): ShizukuSnapshot {
        val installed = isInstalled()
        val alive = isBinderAlive()
        val preV11 = if (alive) runCatching { Shizuku.isPreV11() }.getOrDefault(true) else false
        val granted = if (alive && !preV11) {
            runCatching {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }
        val uid = if (alive && !preV11) runCatching { Shizuku.getUid() }.getOrNull() else null
        val version = if (alive && !preV11) runCatching { Shizuku.getVersion() }.getOrNull() else null
        val status = ShizukuInstallPolicy.resolveStatus(
            packageInstalled = installed,
            binderAlive = alive,
            preV11 = preV11,
            permissionGranted = granted
        )
        return ShizukuSnapshot(
            status = status,
            isInstalled = installed,
            binderAlive = alive,
            permissionGranted = granted,
            serverUid = uid,
            serverVersion = version,
            preV11 = preV11
        )
    }

    /** Asks Shizuku to show its permission dialog. Returns false when Shizuku cannot be reached. */
    fun requestPermission(
        requestCode: Int = ShizukuInstallPolicy.DEFAULT_PERMISSION_REQUEST_CODE
    ): Boolean {
        if (!isBinderAlive()) return false
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return false
        return runCatching {
            Shizuku.requestPermission(requestCode)
            true
        }.getOrDefault(false)
    }

    fun addBinderReceivedListener(
        listener: Shizuku.OnBinderReceivedListener,
        sticky: Boolean = true
    ) {
        runCatching {
            if (sticky) Shizuku.addBinderReceivedListenerSticky(listener)
            else Shizuku.addBinderReceivedListener(listener)
        }
    }

    fun removeBinderReceivedListener(listener: Shizuku.OnBinderReceivedListener) {
        runCatching { Shizuku.removeBinderReceivedListener(listener) }
    }

    fun addBinderDeadListener(listener: Shizuku.OnBinderDeadListener) {
        runCatching { Shizuku.addBinderDeadListener(listener) }
    }

    fun removeBinderDeadListener(listener: Shizuku.OnBinderDeadListener) {
        runCatching { Shizuku.removeBinderDeadListener(listener) }
    }

    fun addPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
    }

    fun removePermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    /**
     * Subscribes to Shizuku binder and permission lifecycle events and returns a handle that
     * unregisters all listeners on [AutoCloseable.close].
     */
    fun registerListeners(
        requestCode: Int = ShizukuInstallPolicy.DEFAULT_PERMISSION_REQUEST_CODE,
        onStatusChanged: (ShizukuSnapshot) -> Unit,
        onPermissionResult: (granted: Boolean) -> Unit = {}
    ): AutoCloseable {
        val received = Shizuku.OnBinderReceivedListener { onStatusChanged(snapshot()) }
        val dead = Shizuku.OnBinderDeadListener { onStatusChanged(snapshot()) }
        val permission = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
            if (code == requestCode) {
                val granted = grantResult == PackageManager.PERMISSION_GRANTED
                onPermissionResult(granted)
                onStatusChanged(snapshot())
            }
        }
        addBinderReceivedListener(received, sticky = true)
        addBinderDeadListener(dead)
        addPermissionResultListener(permission)
        return AutoCloseable {
            removeBinderReceivedListener(received)
            removeBinderDeadListener(dead)
            removePermissionResultListener(permission)
        }
    }

    /**
     * Installs single or split APKs from [plan] through Shizuku, setting [installerPackageName]
     * as the installer of record and abandoning the staged session on any failure or cancellation.
     */
    suspend fun install(
        plan: VerifiedInstallPlan,
        update: Boolean,
        installerPackageName: String = appContext.packageName,
        onSessionCreated: suspend (Int) -> Unit = {},
        beforeCommit: suspend (Int) -> Unit = {}
    ): ShizukuInstallOutcome = withContext(Dispatchers.IO) {
        val files = plan.files
        if (files.isEmpty()) {
            return@withContext ShizukuInstallOutcome(
                success = false,
                output = "No APK files in the plan",
                failure = ShizukuFailure.NO_ARTIFACTS,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
        }
        if (files.any { !it.isFile || it.length() <= 0L }) {
            return@withContext ShizukuInstallOutcome(
                success = false,
                output = "A verified APK is no longer on disk",
                failure = ShizukuFailure.ARTIFACT_MISSING,
                errorCode = QueueErrorCode.INTEGRITY
            )
        }
        val service = requireReadyService() ?: return@withContext unavailableOutcome()

        val userId = ShizukuInstallPolicy.userIdForUid(android.os.Process.myUid())
        val initialCreateArgs = ShizukuInstallPolicy.createSessionArgs(
            update = update,
            installerPackageName = installerPackageName,
            sdkInt = Build.VERSION.SDK_INT,
            userId = userId
        )
        var create = runProcess(service, initialCreateArgs, timeoutSeconds = CONTROL_TIMEOUT_SECONDS)
        if (!create.finished) {
            return@withContext create.toFailureOutcome(ShizukuFailure.SESSION_NOT_CREATED)
        }
        var sessionId = ShizukuInstallPolicy.parseSessionId(create.output)
        if (sessionId == null &&
            initialCreateArgs.contains("--update-ownership") &&
            ShizukuInstallPolicy.shouldRetryCreateWithoutUpdateOwnership(create.output)
        ) {
            val fallbackArgs = ShizukuInstallPolicy.createSessionArgs(
                update = update,
                installerPackageName = installerPackageName,
                sdkInt = Build.VERSION.SDK_INT,
                userId = userId,
                requestUpdateOwnership = false
            )
            create = runProcess(service, fallbackArgs, timeoutSeconds = CONTROL_TIMEOUT_SECONDS)
            if (!create.finished) {
                return@withContext create.toFailureOutcome(ShizukuFailure.SESSION_NOT_CREATED)
            }
            sessionId = ShizukuInstallPolicy.parseSessionId(create.output)
        }
        val activeSessionId = sessionId
            ?: return@withContext ShizukuInstallOutcome(
                success = false,
                output = create.output,
                failure = ShizukuFailure.SESSION_NOT_CREATED,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )

        var commitStarted = false
        try {
            onSessionCreated(activeSessionId)
            for ((file, writeArgs) in ShizukuInstallPolicy.stageWrites(files, activeSessionId)) {
                currentCoroutineContext().ensureActive()
                val write = runProcess(
                    service = service,
                    args = writeArgs,
                    stdinFile = file,
                    timeoutSeconds = WRITE_TIMEOUT_SECONDS
                )
                if (!write.finished) {
                    return@withContext write.toFailureOutcome(ShizukuFailure.WRITE_FAILED)
                }
                if (write.exitCode != 0) {
                    return@withContext ShizukuInstallOutcome(
                        success = false,
                        output = write.output,
                        failure = ShizukuFailure.WRITE_FAILED,
                        errorCode = InstallRefusal.codeFor(null, write.output)
                    )
                }
            }
            beforeCommit(activeSessionId)
            commitStarted = true
            val commit = runProcess(
                service = service,
                args = ShizukuInstallPolicy.commitSessionArgs(activeSessionId),
                timeoutSeconds = COMMIT_TIMEOUT_SECONDS
            )
            if (!commit.finished) {
                return@withContext commit.toFailureOutcome(ShizukuFailure.COMMIT_FAILED)
            }
            ShizukuInstallPolicy.classifyCommitOutput(commit.exitCode, commit.output)
        } finally {
            // Only abandon a session if we failed or were cancelled BEFORE dispatching commit.
            // Once commit has been handed to PackageInstaller, a timeout or binder drop must NOT
            // abandon a live installation that Android is still finishing in the background.
            if (!commitStarted) {
                withContext(NonCancellable) {
                    runCatching {
                        runProcess(
                            service = service,
                            args = ShizukuInstallPolicy.abandonSessionArgs(activeSessionId),
                            timeoutSeconds = CONTROL_TIMEOUT_SECONDS
                        )
                    }
                }
            }
        }
    }

    suspend fun abandon(sessionId: Int): ShizukuInstallOutcome = withContext(Dispatchers.IO) {
        val service = requireReadyService() ?: return@withContext unavailableOutcome()
        val result = runProcess(
            service = service,
            args = ShizukuInstallPolicy.abandonSessionArgs(sessionId),
            timeoutSeconds = CONTROL_TIMEOUT_SECONDS
        )
        if (!result.finished) return@withContext result.toFailureOutcome(ShizukuFailure.BINDER_ERROR)
        ShizukuInstallOutcome(success = result.exitCode == 0, output = result.output)
    }

    suspend fun uninstall(packageName: String): ShizukuInstallOutcome = withContext(Dispatchers.IO) {
        if (!ShizukuInstallPolicy.isValidPackageName(packageName)) {
            return@withContext ShizukuInstallOutcome(
                success = false,
                output = "Rejected package name: $packageName",
                failure = ShizukuFailure.INVALID_PACKAGE_NAME,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
        }
        val service = requireReadyService() ?: return@withContext unavailableOutcome()
        val userId = ShizukuInstallPolicy.userIdForUid(android.os.Process.myUid())
        val result = runProcess(
            service = service,
            args = ShizukuInstallPolicy.uninstallArgs(packageName, userId),
            timeoutSeconds = CONTROL_TIMEOUT_SECONDS
        )
        if (!result.finished) return@withContext result.toFailureOutcome(ShizukuFailure.COMMIT_FAILED)
        ShizukuInstallPolicy.classifyUninstallOutput(result.exitCode, result.output)
    }

    private fun requireReadyService(): IShizukuService? {
        if (!isReady()) return null
        val binder = runCatching { Shizuku.getBinder() }.getOrNull() ?: return null
        return runCatching { IShizukuService.Stub.asInterface(binder) }.getOrNull()
    }

    private fun unavailableOutcome(): ShizukuInstallOutcome {
        val snap = snapshot()
        return if (snap.status == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuInstallOutcome(
                success = false,
                output = "Shizuku permission is required",
                failure = ShizukuFailure.PERMISSION_DENIED,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
        } else {
            ShizukuInstallOutcome(
                success = false,
                output = "Shizuku service is not running",
                failure = ShizukuFailure.NOT_AVAILABLE,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
        }
    }

    private data class ProcessResult(
        val finished: Boolean,
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean = false,
        val binderError: Boolean = false
    ) {
        fun toFailureOutcome(defaultFailure: ShizukuFailure): ShizukuInstallOutcome = when {
            timedOut -> ShizukuInstallOutcome(
                success = false,
                output = output,
                failure = ShizukuFailure.TIMED_OUT,
                errorCode = QueueErrorCode.TIMEOUT
            )
            binderError -> ShizukuInstallOutcome(
                success = false,
                output = output,
                failure = ShizukuFailure.BINDER_ERROR,
                errorCode = QueueErrorCode.INSTALL_FAILED
            )
            else -> ShizukuInstallOutcome(
                success = false,
                output = output,
                failure = defaultFailure,
                errorCode = InstallRefusal.codeFor(null, output)
            )
        }
    }

    private suspend fun runProcess(
        service: IShizukuService,
        args: List<String>,
        stdinFile: File? = null,
        timeoutSeconds: Long
    ): ProcessResult {
        val remote: IRemoteProcess = try {
            service.newProcess(args.toTypedArray(), null, null)
                ?: return ProcessResult(
                    finished = false,
                    exitCode = -1,
                    output = "Shizuku returned a null process",
                    binderError = true
                )
        } catch (c: CancellationException) {
            throw c
        } catch (error: Throwable) {
            return ProcessResult(
                finished = false,
                exitCode = -1,
                output = error.message ?: error::class.java.simpleName,
                binderError = true
            )
        }

        val stdoutBuffer = StringBuilder()
        val stderrBuffer = StringBuilder()
        var stdoutReader: Thread? = null
        var stderrReader: Thread? = null

        return try {
            val stdoutPfd = runCatching { remote.inputStream }.getOrNull()
            val stderrPfd = runCatching { remote.errorStream }.getOrNull()
            stdoutReader = stdoutPfd?.let { startDrainThread(it, stdoutBuffer, "shizuku-stdout") }
            stderrReader = stderrPfd?.let { startDrainThread(it, stderrBuffer, "shizuku-stderr") }

            val stdinPfd = runCatching { remote.outputStream }.getOrNull()
            if (stdinFile != null && stdinPfd == null) {
                runCatching { remote.destroy() }
                stdoutReader?.join(DRAIN_JOIN_MILLIS)
                stderrReader?.join(DRAIN_JOIN_MILLIS)
                return ProcessResult(
                    finished = false,
                    exitCode = -1,
                    output = combineOutput(stdoutBuffer, stderrBuffer)
                        .ifBlank { "Shizuku remote process has no stdin stream" },
                    binderError = true
                )
            }
            var stdinWriteError: java.io.IOException? = null
            if (stdinPfd != null) {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(stdinPfd).use { out ->
                        if (stdinFile != null) {
                            stdinFile.inputStream().use { input ->
                                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    out.write(buffer, 0, count)
                                }
                                out.flush()
                            }
                        }
                    }
                } catch (io: java.io.IOException) {
                    // When `pm install-write` rejects an APK early (for example storage full or an
                    // invalid session), it closes stdin and prints the real reason on stderr. Wait
                    // briefly for the process exit and stderr drain instead of turning EPIPE into a
                    // generic binder error.
                    stdinWriteError = io
                }
            }

            val waitSeconds = if (stdinWriteError != null) {
                minOf(timeoutSeconds, EARLY_EXIT_WAIT_SECONDS)
            } else {
                timeoutSeconds
            }
            val completed = remote.waitForTimeout(waitSeconds, TimeUnit.SECONDS.toString())
            if (!completed) {
                runCatching { remote.destroy() }
                stdoutReader?.join(DRAIN_JOIN_MILLIS)
                stderrReader?.join(DRAIN_JOIN_MILLIS)
                val captured = combineOutput(stdoutBuffer, stderrBuffer)
                if (stdinWriteError != null) {
                    return ProcessResult(
                        finished = false,
                        exitCode = -1,
                        output = captured.ifBlank { stdinWriteError.message ?: "Stdin write failed" },
                        binderError = true
                    )
                }
                return ProcessResult(
                    finished = false,
                    exitCode = -1,
                    output = captured.ifBlank { "Shizuku command timed out after ${timeoutSeconds}s" },
                    timedOut = true
                )
            }
            stdoutReader?.join(DRAIN_JOIN_MILLIS)
            stderrReader?.join(DRAIN_JOIN_MILLIS)
            val exitCode = remote.exitValue()
            if (stdinWriteError != null && exitCode == 0) {
                return ProcessResult(
                    finished = false,
                    exitCode = -1,
                    output = combineOutput(stdoutBuffer, stderrBuffer)
                        .ifBlank { stdinWriteError.message ?: "Stdin stream interrupted" },
                    binderError = true
                )
            }
            ProcessResult(
                finished = true,
                exitCode = exitCode,
                output = combineOutput(stdoutBuffer, stderrBuffer)
            )
        } catch (c: CancellationException) {
            runCatching { remote.destroy() }
            throw c
        } catch (error: Throwable) {
            runCatching { remote.destroy() }
            stdoutReader?.join(DRAIN_JOIN_MILLIS)
            stderrReader?.join(DRAIN_JOIN_MILLIS)
            ProcessResult(
                finished = false,
                exitCode = -1,
                output = combineOutput(stdoutBuffer, stderrBuffer)
                    .ifBlank { error.message ?: error::class.java.simpleName },
                binderError = true
            )
        }
    }

    private fun startDrainThread(
        pfd: ParcelFileDescriptor,
        target: StringBuilder,
        name: String
    ): Thread = Thread({
        runCatching {
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
                readBounded(stream, target, MAX_OUTPUT_CHARS)
            }
        }
    }, name).apply {
        isDaemon = true
        start()
    }

    private fun readBounded(stream: InputStream, target: StringBuilder, limit: Int) {
        val reader = stream.bufferedReader()
        val chunk = CharArray(1024)
        while (true) {
            val count = reader.read(chunk)
            if (count < 0) break
            val remaining = limit - target.length
            if (remaining > 0) {
                target.append(chunk, 0, minOf(count, remaining))
            }
        }
    }

    private fun combineOutput(stdout: StringBuilder, stderr: StringBuilder): String {
        val out = stdout.toString().trim()
        val err = stderr.toString().trim()
        return when {
            out.isNotEmpty() && err.isNotEmpty() -> "$out\n$err".take(MAX_OUTPUT_CHARS)
            out.isNotEmpty() -> out
            else -> err
        }
    }

    private companion object {
        const val CONTROL_TIMEOUT_SECONDS = 30L
        const val EARLY_EXIT_WAIT_SECONDS = 5L
        const val WRITE_TIMEOUT_SECONDS = 120L
        const val COMMIT_TIMEOUT_SECONDS = 120L
        const val DRAIN_JOIN_MILLIS = 1_500L
        const val STREAM_BUFFER_BYTES = 64 * 1024
        const val MAX_OUTPUT_CHARS = 4_000
    }
}
