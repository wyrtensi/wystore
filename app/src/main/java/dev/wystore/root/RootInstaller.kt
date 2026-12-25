package dev.wystore.root

import android.os.Build
import dev.wystore.data.VerifiedInstallPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Why a root operation did not work, where the reason is Wy Store's own rather than the shell's.
 *
 * The raw [RootResult.output] is whatever `pm` printed and is technical by nature; these are the
 * cases the app decides for itself, and they need to be renderable in the user's language.
 */
enum class RootFailure {
    NO_ARTIFACTS,
    ARTIFACT_MISSING,
    SESSION_NOT_CREATED,
    WRITE_FAILED,
    INVALID_PACKAGE_NAME,
    TIMED_OUT,
    ROOT_UNAVAILABLE
}

data class RootResult(
    val success: Boolean,
    val output: String,
    val failure: RootFailure? = null
)

object RootShellPolicy {
    private val SESSION_ID = Regex("""\[(\d+)]""")

    /** An `id` run through su that did not print uid=0 ran as the app, whatever it exited with. */
    fun grantsRoot(idOutput: String): Boolean =
        Regex("""(^|\s)uid=0\(""").containsMatchIn(idOutput)

    /** Parses a non-negative `PackageInstaller` session ID from `pm install-create` output. */
    fun parseSessionId(output: String): Int? =
        SESSION_ID.find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it >= 0 }

    /**
     * Expands entries from [pathEnv] into explicit `<dir>/su` candidates right after `"su"` so a
     * denied stub binary earlier on PATH cannot shadow a Magisk/KernelSU `su` placed in a dynamic
     * tmpfs directory (such as `/debug_ramdisk` or `/dev/<random>`) later on PATH.
     */
    fun candidatesWithPath(candidates: List<String>, pathEnv: String?): List<String> {
        val pathEntries = pathEnv.orEmpty()
            .split(File.pathSeparatorChar, ':')
            .map { it.trim().trimEnd('/') }
            .filter { it.startsWith("/") }
            .map { "$it/su" }
        return buildList {
            val first = candidates.firstOrNull()
            if (first != null) add(first)
            addAll(pathEntries)
            addAll(candidates)
        }.distinct()
    }

    /**
     * Some Android 14-16 vendor ROMs reject `--update-ownership` even from uid 0 / shell `pm`.
     * When `pm install-create` fails with an option or permission error, retrying once without
     * `--update-ownership` lets the silent root install proceed.
     */
    fun shouldRetryCreateWithoutUpdateOwnership(output: String): Boolean {
        val text = output.trim()
        if (text.isEmpty()) return false
        return text.contains("update-ownership", ignoreCase = true) ||
            text.contains("Unknown option", ignoreCase = true) ||
            text.contains("IllegalArgumentException", ignoreCase = true) ||
            text.contains("SecurityException", ignoreCase = true)
    }

    /**
     * Whether a failed path-based `pm install-write` should be retried by streaming the APK bytes
     * over stdin (`pm install-write -S <size> <session> <split> -`).
     *
     * On Magisk Android 16/17 with isolated mount namespaces or strict SELinux MCS categories on
     * `/data/user/0/<pkg>/...`, `pm` may be unable to open the app's private file by path even as
     * uid 0, whereas streaming bytes from the app process over stdin always bypasses path/SELinux
     * access checks.
     */
    fun shouldRetryWriteViaStdin(result: RootResult): Boolean {
        if (result.success) return false
        if (result.failure == RootFailure.TIMED_OUT || result.failure == RootFailure.ROOT_UNAVAILABLE) {
            return false
        }
        return true
    }

    /**
     * Tries [candidates] (starting with [cached], if present) until one actually executes `id`
     * with uid=0. Returning only a verified path stops a broken or denied `su` binary earlier on
     * PATH from shadowing a working Magisk/KernelSU binary later in the list.
     */
    fun probeCandidates(
        cached: String?,
        candidates: List<String>,
        runId: (String) -> RootResult?
    ): Pair<String, RootResult>? {
        val ordered = buildList {
            if (cached != null) add(cached)
            addAll(candidates)
        }.distinct()
        for (candidate in ordered) {
            val result = runId(candidate) ?: continue
            if (result.success && grantsRoot(result.output)) {
                return candidate to result
            }
        }
        return null
    }
}

class RootInstaller {
    /**
     * Whether any su binary both starts and actually grants uid 0.
     *
     * A root manager asks the user on the first su call, so this is also what makes Wy Store show
     * up in its list at all. Only a candidate that returns uid=0 is cached as [resolved]; a stub
     * or denied binary earlier on PATH never blocks later candidates from being tried.
     */
    suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        val candidates = RootShellPolicy.candidatesWithPath(CANDIDATES, System.getenv("PATH"))
        val probed = RootShellPolicy.probeCandidates(
            cached = resolved,
            candidates = candidates,
            runId = { path -> runWithPath(path, "id", timeoutSeconds = PROBE_TIMEOUT_SECONDS) }
        )
        if (probed != null) {
            resolved = probed.first
            true
        } else {
            resolved = null
            false
        }
    }

    /**
     * Installs [plan] through `pm` as root, recording [installerPackageName] - Wy Store itself - as
     * the installer of record.
     */
    suspend fun install(
        plan: VerifiedInstallPlan,
        update: Boolean,
        installerPackageName: String,
        onSessionCreated: suspend (Int) -> Unit = {},
        beforeCommit: suspend (Int) -> Unit = {}
    ): RootResult = installWithExecutor(
        files = plan.files,
        update = update,
        installerPackageName = installerPackageName,
        sdkInt = Build.VERSION.SDK_INT,
        userId = userIdForUid(android.os.Process.myUid()),
        onSessionCreated = onSessionCreated,
        beforeCommit = beforeCommit,
        runCommand = ::execute
    )

    internal suspend fun installWithExecutor(
        files: List<File>,
        update: Boolean,
        installerPackageName: String,
        sdkInt: Int,
        userId: Int,
        onSessionCreated: suspend (Int) -> Unit = {},
        beforeCommit: suspend (Int) -> Unit = {},
        runCommand: suspend (command: String, stdinFile: File?, timeoutSeconds: Long) -> RootResult
    ): RootResult = withContext(Dispatchers.IO) {
        if (files.isEmpty()) {
            return@withContext RootResult(false, "No APK files in the plan", RootFailure.NO_ARTIFACTS)
        }
        if (files.any { !it.isFile || it.length() <= 0L }) {
            return@withContext RootResult(false, "A verified APK is no longer on disk", RootFailure.ARTIFACT_MISSING)
        }
        val initialCreateCommand = createSessionCommand(
            update = update,
            installerPackageName = installerPackageName,
            sdkInt = sdkInt,
            userId = userId
        )
        var create = runCommand(initialCreateCommand, null, CONTROL_TIMEOUT_SECONDS)
        var sessionId = RootShellPolicy.parseSessionId(create.output)
        if (sessionId == null &&
            create.failure != RootFailure.TIMED_OUT &&
            create.failure != RootFailure.ROOT_UNAVAILABLE &&
            initialCreateCommand.contains("--update-ownership") &&
            RootShellPolicy.shouldRetryCreateWithoutUpdateOwnership(create.output)
        ) {
            val fallbackCommand = createSessionCommand(
                update = update,
                installerPackageName = installerPackageName,
                sdkInt = sdkInt,
                userId = userId,
                requestUpdateOwnership = false
            )
            create = runCommand(fallbackCommand, null, CONTROL_TIMEOUT_SECONDS)
            sessionId = RootShellPolicy.parseSessionId(create.output)
        }
        val activeSessionId = sessionId
            ?: return@withContext RootResult(
                success = false,
                output = create.output,
                failure = create.failure ?: RootFailure.SESSION_NOT_CREATED
            )
        var commitStarted = false
        try {
            onSessionCreated(activeSessionId)
            for ((index, file) in files.withIndex()) {
                currentCoroutineContext().ensureActive()
                val split = if (index == 0) "base.apk" else "split_$index.apk"
                val pathCommand =
                    "pm install-write -S ${file.length()} $activeSessionId $split ${shellQuote(file.absolutePath)}"
                var write = runCommand(pathCommand, null, INSTALL_TIMEOUT_SECONDS)
                if (!write.success && RootShellPolicy.shouldRetryWriteViaStdin(write)) {
                    val stdinCommand = writeSplitStdinCommand(file.length(), activeSessionId, split)
                    write = runCommand(stdinCommand, file, INSTALL_TIMEOUT_SECONDS)
                }
                if (!write.success) {
                    return@withContext RootResult(
                        success = false,
                        output = write.output,
                        failure = write.failure ?: RootFailure.WRITE_FAILED
                    )
                }
            }
            beforeCommit(activeSessionId)
            commitStarted = true
            val commit = runCommand("pm install-commit $activeSessionId", null, INSTALL_TIMEOUT_SECONDS)
            val succeeded = commit.success && commit.output.contains("Success", true)
            RootResult(
                success = succeeded,
                output = commit.output,
                failure = if (succeeded) null else commit.failure
            )
        } finally {
            // Only abandon a session if we failed or were cancelled BEFORE dispatching commit.
            // Once `pm install-commit` has been handed to PackageInstaller, a timeout or
            // cancellation must NOT abandon a live installation that Android is still finishing.
            if (!commitStarted) {
                withContext(NonCancellable) {
                    runCatching {
                        runCommand("pm install-abandon $activeSessionId", null, CONTROL_TIMEOUT_SECONDS)
                    }
                }
            }
        }
    }

    suspend fun abandon(sessionId: Int): RootResult {
        require(sessionId >= 0)
        return execute("pm install-abandon $sessionId", timeoutSeconds = CONTROL_TIMEOUT_SECONDS)
    }

    suspend fun uninstall(packageName: String): RootResult = withContext(Dispatchers.IO) {
        if (!packageName.matches(PACKAGE_NAME)) {
            return@withContext RootResult(false, "Rejected package name: $packageName", RootFailure.INVALID_PACKAGE_NAME)
        }
        val result = execute(
            uninstallCommand(packageName, userIdForUid(android.os.Process.myUid())),
            timeoutSeconds = CONTROL_TIMEOUT_SECONDS
        )
        result.copy(success = result.success && result.output.contains("Success", ignoreCase = true))
    }

    private suspend fun execute(
        command: String,
        stdinFile: File? = null,
        timeoutSeconds: Long = INSTALL_TIMEOUT_SECONDS
    ): RootResult = withContext(Dispatchers.IO) {
        val candidates = RootShellPolicy.candidatesWithPath(CANDIDATES, System.getenv("PATH"))
        val path = resolved ?: run {
            val probed = RootShellPolicy.probeCandidates(
                cached = null,
                candidates = candidates,
                runId = { candidate -> runWithPath(candidate, "id", timeoutSeconds = PROBE_TIMEOUT_SECONDS) }
            ) ?: return@withContext RootResult(false, "su not found or root denied", RootFailure.ROOT_UNAVAILABLE)
            resolved = probed.first
            probed.first
        }
        val result = runWithPath(path, command, stdinFile = stdinFile, timeoutSeconds = timeoutSeconds)
        if (result != null) return@withContext result
        // The cached binary disappeared or failed to spawn; clear and re-probe once.
        resolved = null
        val reprobed = RootShellPolicy.probeCandidates(
            cached = null,
            candidates = candidates,
            runId = { candidate -> runWithPath(candidate, "id", timeoutSeconds = PROBE_TIMEOUT_SECONDS) }
        ) ?: return@withContext RootResult(false, "su not found", RootFailure.ROOT_UNAVAILABLE)
        resolved = reprobed.first
        runWithPath(reprobed.first, command, stdinFile = stdinFile, timeoutSeconds = timeoutSeconds)
            ?: RootResult(false, "su not found", RootFailure.ROOT_UNAVAILABLE)
    }

    private fun runWithPath(
        path: String,
        command: String,
        stdinFile: File? = null,
        timeoutSeconds: Long
    ): RootResult? {
        val process = runCatching { spawn(path, command) }.getOrNull() ?: return null
        val outputBuffer = StringBuilder()
        var reader: Thread? = null
        return try {
            // Drain merged stdout/stderr concurrently so verbose su/pm output cannot fill the OS
            // pipe buffer and deadlock waitFor().
            reader = startDrainThread(process.inputStream, outputBuffer)
            var stdinWriteError: java.io.IOException? = null
            try {
                process.outputStream.use { stdin ->
                    if (stdinFile != null) {
                        stdinFile.inputStream().use { input ->
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                stdin.write(buffer, 0, count)
                            }
                            stdin.flush()
                        }
                    }
                }
            } catch (io: java.io.IOException) {
                // When `pm install-write` rejects an APK early (for example storage full or an
                // invalid session), it closes stdin and prints the real reason on stderr. Wait
                // briefly for the process exit and output drain instead of turning EPIPE into
                // ROOT_UNAVAILABLE.
                if (stdinFile != null) {
                    stdinWriteError = io
                }
            }
            val waitSeconds = if (stdinWriteError != null) {
                minOf(timeoutSeconds, EARLY_EXIT_WAIT_SECONDS)
            } else {
                timeoutSeconds
            }
            val finished = process.waitFor(waitSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
                reader.join(DRAIN_JOIN_MILLIS)
                val captured = outputBuffer.toString().trim()
                if (stdinWriteError != null) {
                    return RootResult(
                        success = false,
                        output = captured.ifBlank { stdinWriteError.message ?: "Stdin write failed" },
                        failure = RootFailure.WRITE_FAILED
                    )
                }
                val detail = if (captured.isNotEmpty()) {
                    "su timed out after ${timeoutSeconds}s: $captured".take(MAX_OUTPUT_CHARS)
                } else {
                    "su timed out after ${timeoutSeconds}s"
                }
                return RootResult(false, detail, RootFailure.TIMED_OUT)
            }
            reader.join(DRAIN_JOIN_MILLIS)
            val output = outputBuffer.toString().take(MAX_OUTPUT_CHARS)
            val exitVal = process.exitValue()
            android.util.Log.d("WyStoreRoot", "su ($path) exited with value $exitVal, output: $output")
            if (stdinWriteError != null && exitVal == 0) {
                return RootResult(
                    success = false,
                    output = output.ifBlank { stdinWriteError.message ?: "Stdin stream interrupted" },
                    failure = RootFailure.WRITE_FAILED
                )
            }
            RootResult(exitVal == 0, output)
        } catch (c: CancellationException) {
            process.destroyForcibly()
            throw c
        } catch (error: Throwable) {
            process.destroyForcibly()
            reader?.join(DRAIN_JOIN_MILLIS)
            android.util.Log.e("WyStoreRoot", "Root execution error ($path)", error)
            RootResult(
                success = false,
                output = outputBuffer.toString().trim().ifBlank { error.message.orEmpty() },
                failure = RootFailure.ROOT_UNAVAILABLE
            )
        }
    }

    private fun startDrainThread(stream: InputStream, target: StringBuilder): Thread = Thread({
        runCatching {
            stream.bufferedReader().use { reader ->
                val chunk = CharArray(1024)
                while (true) {
                    val count = reader.read(chunk)
                    if (count < 0) break
                    val remaining = MAX_OUTPUT_CHARS - target.length
                    if (remaining > 0) {
                        target.append(chunk, 0, minOf(count, remaining))
                    }
                }
            }
        }
    }, "wystore-root-stdout").apply {
        isDaemon = true
        start()
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun spawn(path: String, command: String): Process =
        ProcessBuilder(path, "-c", command).redirectErrorStream(true).start()

    companion object {
        /**
         * The `pm install-create` line for one install.
         *
         * Without `-i` a root install has no installer of record: Android then lets no store update
         * the app quietly, and Wy Store's own pages call an app it has just installed "installed
         * manually" and offer to take its updates over. `--update-ownership` claims those updates
         * the way the dialog path does with `setRequestUpdateOwnership`; `pm` before Android 14
         * does not know the flag and refuses to create the session if it is given.
         */
        fun createSessionCommand(
            update: Boolean,
            installerPackageName: String,
            sdkInt: Int,
            userId: Int = 0,
            requestUpdateOwnership: Boolean = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ): String {
            require(installerPackageName.matches(PACKAGE_NAME)) { "Rejected installer package name: $installerPackageName" }
            require(userId >= 0) { "Rejected user id: $userId" }
            return buildList {
                add("pm install-create --user $userId -i $installerPackageName")
                if (update) add("-r")
                if (requestUpdateOwnership && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    add("--update-ownership")
                }
            }.joinToString(" ")
        }

        fun writeSplitStdinCommand(sizeBytes: Long, sessionId: Int, splitName: String): String {
            require(sizeBytes > 0L) { "Rejected split size: $sizeBytes" }
            require(sessionId >= 0) { "Rejected session id: $sessionId" }
            require(splitName.matches(SPLIT_NAME)) { "Rejected split name: $splitName" }
            return "pm install-write -S $sizeBytes $sessionId $splitName -"
        }

        fun uninstallCommand(packageName: String, userId: Int): String {
            require(packageName.matches(PACKAGE_NAME)) { "Rejected package name: $packageName" }
            require(userId >= 0) { "Rejected user id: $userId" }
            return "pm uninstall --user $userId '$packageName'"
        }

        fun userIdForUid(uid: Int): Int {
            require(uid >= 0) { "Rejected uid: $uid" }
            return uid / UID_RANGE_PER_USER
        }

        // A root shell runs as uid 0, so its default user is not necessarily this app's profile.
        // Android allocates each user's UIDs in this range; UserHandle.getIdentifier is hidden:
        // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/android/os/UserHandle.java
        private const val UID_RANGE_PER_USER = 100_000
        private const val PROBE_TIMEOUT_SECONDS = 15L
        private const val CONTROL_TIMEOUT_SECONDS = 30L
        private const val EARLY_EXIT_WAIT_SECONDS = 5L
        private const val INSTALL_TIMEOUT_SECONDS = 120L
        private const val DRAIN_JOIN_MILLIS = 1_500L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val MAX_OUTPUT_CHARS = 4_000

        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        private val SPLIT_NAME = Regex("[A-Za-z0-9._-]+")

        /** Where an su binary is actually found, in the order worth trying. */
        val CANDIDATES = listOf(
            "su",
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/debug_ramdisk/su",
            "/vendor/bin/su",
            "/product/bin/su",
            "/system_ext/bin/su",
            "/odm/bin/su",
            "/data/adb/magisk/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su"
        )

        /** Shared across instances: the path does not change while the app is running. */
        @Volatile
        private var resolved: String? = null
    }
}
