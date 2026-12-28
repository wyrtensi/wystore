package dev.wystore.data.delta

import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.TransferFailure
import dev.wystore.data.classifyHttpFailure
import dev.wystore.data.library.LibraryDelta
import dev.wystore.data.library.LibraryHttpException
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileSystemException

/**
 * Pure decision logic governing when ZSTD delta patching is allowed, what native memory budget
 * the current device can safely spend on decompression, and which static library delta matches a
 * locally installed APK.
 */
object DeltaPatchingPolicy {

    const val MAX_WINDOW_LOG_64BIT = LibraryDelta.MAX_WINDOW_LOG
    const val MAX_WINDOW_LOG_CONSTRAINED = 27
    const val LOW_RAM_THRESHOLD_BYTES = 4L * 1024L * 1024L * 1024L
    const val MAX_BASE_APK_BYTES_32BIT = 48L * 1024L * 1024L
    const val MAX_BASE_APK_BYTES_LOW_RAM_64BIT = 128L * 1024L * 1024L
    const val MAX_BASE_APK_BYTES_64BIT = 512L * 1024L * 1024L
    const val IN_MEMORY_DICT_THRESHOLD_BYTES = 16L * 1024L * 1024L
    const val MAX_DELTA_TRANSPORT_RETRIES = 2

    private val HTTP_STATUS_REGEX = Regex("""\bHTTP\s+(\d{3})\b""", RegexOption.IGNORE_CASE)

    /**
     * Delta patching is only attempted when the user's [deltaPatchingEnabled] setting is on and
     * the transfer is an actual version upgrade (not a fresh install or same-version handover).
     */
    fun shouldAttemptDelta(
        deltaPatchingEnabled: Boolean,
        isUpgrade: Boolean
    ): Boolean = deltaPatchingEnabled && isUpgrade

    /**
     * Devices running a 32-bit process, flagged as low-RAM, or carrying less than 4 GiB of RAM
     * cannot safely allocate a 512 MiB-1 GiB ZSTD ring buffer without triggering an uncatchable
     * LMK kill.
     */
    fun isConstrainedDevice(
        is64Bit: Boolean,
        isLowRamDevice: Boolean,
        totalMemBytes: Long
    ): Boolean = !is64Bit || isLowRamDevice || totalMemBytes < LOW_RAM_THRESHOLD_BYTES

    fun maxAllowedWindowLog(
        is64Bit: Boolean,
        isLowRamDevice: Boolean,
        totalMemBytes: Long
    ): Int = if (isConstrainedDevice(is64Bit, isLowRamDevice, totalMemBytes)) {
        MAX_WINDOW_LOG_CONSTRAINED
    } else {
        MAX_WINDOW_LOG_64BIT
    }

    fun maxAllowedWindowBytes(windowLog: Int): Long =
        1L shl windowLog.coerceIn(LibraryDelta.MIN_WINDOW_LOG, MAX_WINDOW_LOG_64BIT)

    fun maxAllowedBaseApkBytes(
        is64Bit: Boolean,
        isLowRamDevice: Boolean,
        totalMemBytes: Long
    ): Long = when {
        !is64Bit -> MAX_BASE_APK_BYTES_32BIT
        isLowRamDevice || totalMemBytes < LOW_RAM_THRESHOLD_BYTES -> MAX_BASE_APK_BYTES_LOW_RAM_64BIT
        else -> MAX_BASE_APK_BYTES_64BIT
    }

    /**
     * `FileChannel.map` leaves a `MappedByteBuffer` alive until GC, pinning both 32-bit virtual
     * address space and unlinked `.normalized.tmp` disk blocks across batch updates. Never map on
     * 32-bit processes, and avoid mapping small dictionaries altogether.
     */
    fun shouldUseMappedDictionary(
        allowMappedDictionary: Boolean,
        normalizedBaseBytes: Long
    ): Boolean = allowMappedDictionary && normalizedBaseBytes > IN_MEMORY_DICT_THRESHOLD_BYTES

    fun isPatchWithinMemoryBudget(
        windowLog: Int,
        baseApkBytes: Long,
        is64Bit: Boolean,
        isLowRamDevice: Boolean,
        totalMemBytes: Long,
        frameWindowSizeBytes: Long? = null
    ): Boolean {
        val allowedWindowLog = maxAllowedWindowLog(is64Bit, isLowRamDevice, totalMemBytes)
        val allowedBaseBytes = maxAllowedBaseApkBytes(is64Bit, isLowRamDevice, totalMemBytes)
        if (windowLog !in LibraryDelta.MIN_WINDOW_LOG..allowedWindowLog) return false
        if (baseApkBytes !in 1L..allowedBaseBytes) return false
        if (frameWindowSizeBytes != null &&
            (frameWindowSizeBytes <= 0L || frameWindowSizeBytes > maxAllowedWindowBytes(allowedWindowLog))
        ) {
            return false
        }
        return true
    }

    /**
     * Estimates target APK size for temporary disk-space checks. RuStore `.zip`-wrapped splits
     * report compressed transfer sizes smaller than the uncompressed APK on disk, so taking the
     * maximum of the declared target size and the installed source APK avoids underestimating
     * required workspace.
     */
    fun estimatedTargetSizeBytes(
        declaredTargetBytes: Long,
        sourceApkBytes: Long
    ): Long = maxOf(declaredTargetBytes.coerceAtLeast(0L), sourceApkBytes.coerceAtLeast(0L))

    /**
     * Checks whether [availableSpaceBytes] can accommodate normalizing the base APK, applying the
     * delta patch, and reattaching the signing block before downloading any `.zst` or signing
     * block assets.
     */
    fun hasEnoughWorkSpace(
        declaredTargetBytes: Long,
        sourceApkBytes: Long,
        availableSpaceBytes: Long
    ): Boolean {
        val estimatedTarget = estimatedTargetSizeBytes(declaredTargetBytes, sourceApkBytes)
        return availableSpaceBytes >= RuStoreDeltaPatcher.requiredWorkSpaceBytes(estimatedTarget)
    }

    /**
     * Decides whether a failure thrown during delta transfer should be rethrown to the runner
     * (WorkManager / UIDT) so the transfer retries and resumes the small delta via HTTP `Range`,
     * instead of immediately discarding the partial delta and downloading the full APK.
     *
     * Retries are capped at [MAX_DELTA_TRANSPORT_RETRIES] so persistent delta-host issues still
     * fall back cleanly to the full APK before the transfer exhausts its overall retry budget.
     * Patch/verification errors ([DeltaPatchException]), permanent HTTP 4xx errors (such as 404),
     * integrity/size mismatches, disk-full `ENOSPC`, and local filesystem failures always fall back
     * immediately.
     */
    fun shouldRethrowDeltaErrorForRetry(error: Throwable, priorAttempts: Int): Boolean {
        if (error is CancellationException) return true
        if (priorAttempts !in 0 until MAX_DELTA_TRANSPORT_RETRIES) return false
        if (error is DeltaPatchException) return false

        return when (error) {
            is TransferFailure -> error.retryable
            is LibraryHttpException -> classifyHttpFailure(error.status).retryable
            is SourceFormatException -> when (error.error) {
                SourceError.GITHUB_RATE_LIMITED,
                SourceError.GITHUB_UNAVAILABLE,
                SourceError.RUSTORE_RATE_LIMITED,
                SourceError.RUSTORE_UNAVAILABLE,
                SourceError.RUSTORE_EMPTY_RESPONSE -> true
                SourceError.DOWNLOAD_FAILED -> {
                    val status = HTTP_STATUS_REGEX.find(error.message.orEmpty())
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.toIntOrNull()
                    status != null && classifyHttpFailure(status).retryable
                }
                else -> false
            }
            is FileNotFoundException,
            is FileSystemException -> false
            is IOException -> {
                val message = error.message.orEmpty()
                !message.contains("No space left on device", ignoreCase = true) &&
                    !message.contains("ENOSPC", ignoreCase = true)
            }
            else -> false
        }
    }

    /**
     * Selects the smallest usable static ZSTD delta targeting [targetArtifactSha256] whose
     * normalized source SHA-256 matches one of the locally installed readable APK files in
     * [installedByNormSha256].
     */
    fun selectLibraryDelta(
        deltas: List<LibraryDelta>,
        targetArtifactSha256: String,
        targetArtifactSize: Long,
        installedByNormSha256: Map<String, File>,
        maxWindowLog: Int = LibraryDelta.MAX_WINDOW_LOG,
        maxBaseApkBytes: Long = Long.MAX_VALUE
    ): Pair<LibraryDelta, File>? {
        if (deltas.isEmpty() || installedByNormSha256.isEmpty()) return null
        val targetHash = targetArtifactSha256.trim().lowercase()
        val matched = deltas
            .filter { delta ->
                delta.toArtifact.equals(targetHash, ignoreCase = true) &&
                    delta.isUsable(targetArtifactSize, maxWindowLog = maxWindowLog)
            }
            .sortedBy { it.totalDownloadBytes }
        for (delta in matched) {
            val sourceFile = installedByNormSha256[delta.fromNormSha256.lowercase()]
                ?.takeIf { it.isFile && it.canRead() && it.length() in 1L..maxBaseApkBytes }
            if (sourceFile != null) {
                return delta to sourceFile
            }
        }
        return null
    }
}
