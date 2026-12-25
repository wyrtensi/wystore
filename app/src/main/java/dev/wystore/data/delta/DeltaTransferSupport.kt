package dev.wystore.data.delta

import dev.wystore.data.DownloadProgress
import dev.wystore.data.PartialDownloadIdentity
import dev.wystore.data.ResumePolicy
import dev.wystore.data.RustoreUrlPolicy
import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.library.LibraryArtifact
import dev.wystore.data.library.LibraryDelta
import dev.wystore.data.library.LibraryFileIntegrity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal data class PlannedRuStoreOption(
    val index: Int,
    val option: RuStoreDownloadOption,
    val sourceApk: File?,
    val useDelta: Boolean,
    val plannedBytes: Long
)

internal data class RuStorePlannedTransfer(
    val options: List<PlannedRuStoreOption>,
    val plannedTotalBytes: Long
) {
    val hasAnyMatchedDelta: Boolean
        get() = options.any { it.useDelta }
}

internal data class PlannedLibraryArtifact(
    val index: Int,
    val artifact: LibraryArtifact,
    val matchedDelta: Pair<LibraryDelta, File>?,
    val plannedBytes: Long
)

internal data class LibraryPlannedTransfer(
    val artifacts: List<PlannedLibraryArtifact>,
    val plannedTotalBytes: Long
)

/**
 * Tracks cumulative downloaded bytes, dynamically adjusted planned total bytes, live transfer
 * speed, and ETA across multi-split delta and fallback downloads.
 */
internal class CumulativeTransferProgress(
    initialTotalBytes: Long,
    private val clockNanos: () -> Long = System::nanoTime
) {
    var plannedTotalBytes: Long = initialTotalBytes.coerceAtLeast(0L)
        private set

    var completedBytes: Long = 0L
        private set

    private var lastSpeedSampleBytes: Long = 0L
    private var lastSpeedSampleAtNanos: Long = clockNanos()
    private var lastSpeedBytesPerSecond: Long = 0L

    /**
     * Resets the speed sampling baseline to [currentTotalDownloaded] without crediting already
     * present or previously patched bytes on disk as network throughput.
     */
    fun resetSpeedBaseline(currentTotalDownloaded: Long = completedBytes) {
        lastSpeedSampleBytes = currentTotalDownloaded.coerceAtLeast(0L)
        lastSpeedSampleAtNanos = clockNanos()
    }

    /**
     * Adjusts [plannedTotalBytes] when a split falls back from a smaller delta payload to a full
     * artifact download, and resets the speed baseline to [completedBytes].
     */
    fun adjustForFallback(oldItemPlannedBytes: Long, newItemPlannedBytes: Long) {
        val deltaDiff = newItemPlannedBytes.coerceAtLeast(0L) - oldItemPlannedBytes.coerceAtLeast(0L)
        plannedTotalBytes = (plannedTotalBytes + deltaDiff)
            .coerceAtLeast(completedBytes + newItemPlannedBytes.coerceAtLeast(0L))
        lastSpeedSampleBytes = completedBytes
        lastSpeedSampleAtNanos = clockNanos()
    }

    /**
     * Maps per-item streamed delta bytes into a cumulative [DownloadProgress] with live speed and
     * ETA matching [dev.wystore.data.SecureArtifactDownloader] cadence.
     */
    fun onDeltaStreamProgress(
        itemDownloadedBytes: Long,
        artifactIndex: Int,
        artifactCount: Int
    ): DownloadProgress {
        val downloaded = (completedBytes + itemDownloadedBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        val effectiveTotal = maxOf(plannedTotalBytes, downloaded)
        val now = clockNanos()
        val elapsedNanos = (now - lastSpeedSampleAtNanos).coerceAtLeast(1L)
        val deltaBytes = (downloaded - lastSpeedSampleBytes).coerceAtLeast(0L)

        val sampledSpeed = if (deltaBytes > 0L && elapsedNanos >= MIN_SPEED_SAMPLE_NANOS) {
            (deltaBytes * NANOS_PER_SECOND / elapsedNanos).coerceAtLeast(0L)
        } else if (deltaBytes > 0L && lastSpeedBytesPerSecond == 0L) {
            (deltaBytes * NANOS_PER_SECOND / elapsedNanos).coerceAtLeast(0L)
        } else {
            lastSpeedBytesPerSecond
        }
        if (deltaBytes > 0L && elapsedNanos >= MIN_SPEED_SAMPLE_NANOS) {
            lastSpeedBytesPerSecond = sampledSpeed
            lastSpeedSampleAtNanos = now
            lastSpeedSampleBytes = downloaded
        } else if (deltaBytes > 0L && lastSpeedBytesPerSecond == 0L) {
            lastSpeedBytesPerSecond = sampledSpeed
            lastSpeedSampleAtNanos = now
            lastSpeedSampleBytes = downloaded
        }

        val eta = computeEtaSeconds(
            downloadedBytes = downloaded,
            totalBytes = effectiveTotal,
            bytesPerSecond = sampledSpeed
        )
        return DownloadProgress(
            downloadedBytes = downloaded,
            totalBytes = effectiveTotal,
            artifactIndex = artifactIndex,
            artifactCount = artifactCount,
            bytesPerSecond = sampledSpeed,
            etaSeconds = eta
        )
    }

    /**
     * Maps single-item [DownloadProgress] from [dev.wystore.data.SecureArtifactDownloader] into
     * cumulative multi-split progress while preserving live speed and recomputing ETA over the
     * remaining total transfer.
     */
    fun onDownloaderProgress(
        itemProgress: DownloadProgress,
        artifactIndex: Int,
        artifactCount: Int
    ): DownloadProgress {
        val downloaded = (completedBytes + itemProgress.downloadedBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        val effectiveTotal = maxOf(plannedTotalBytes, downloaded)
        val speed = if (itemProgress.bytesPerSecond > 0L) {
            lastSpeedBytesPerSecond = itemProgress.bytesPerSecond
            itemProgress.bytesPerSecond
        } else {
            0L
        }
        val eta = computeEtaSeconds(
            downloadedBytes = downloaded,
            totalBytes = effectiveTotal,
            bytesPerSecond = speed
        )
        return DownloadProgress(
            downloadedBytes = downloaded,
            totalBytes = effectiveTotal,
            artifactIndex = artifactIndex,
            artifactCount = artifactCount,
            bytesPerSecond = speed,
            etaSeconds = eta
        )
    }

    /**
     * Marks an item (freshly downloaded/patched or reused on retry) as completed and returns a
     * cumulative [DownloadProgress] snapshot reflecting the updated totals.
     */
    fun markItemCompleted(
        actualItemBytes: Long,
        artifactIndex: Int,
        artifactCount: Int,
        preserveSpeed: Boolean = false
    ): DownloadProgress {
        completedBytes += actualItemBytes.coerceAtLeast(0L)
        plannedTotalBytes = maxOf(plannedTotalBytes, completedBytes)
        lastSpeedSampleBytes = completedBytes
        lastSpeedSampleAtNanos = clockNanos()
        val speed = if (preserveSpeed) lastSpeedBytesPerSecond else 0L
        val eta = if (plannedTotalBytes > 0L && completedBytes >= plannedTotalBytes) {
            0L
        } else {
            computeEtaSeconds(completedBytes, plannedTotalBytes, speed)
        }
        return DownloadProgress(
            downloadedBytes = completedBytes,
            totalBytes = plannedTotalBytes,
            artifactIndex = artifactIndex,
            artifactCount = artifactCount,
            bytesPerSecond = speed,
            etaSeconds = eta
        )
    }

    companion object {
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val MIN_SPEED_SAMPLE_NANOS = 10_000_000L

        fun computeEtaSeconds(
            downloadedBytes: Long,
            totalBytes: Long,
            bytesPerSecond: Long
        ): Long? = when {
            totalBytes > 0L && downloadedBytes >= totalBytes -> 0L
            bytesPerSecond > 0L && totalBytes > 0L ->
                ((totalBytes - downloadedBytes).coerceAtLeast(0L) + bytesPerSecond - 1L) / bytesPerSecond
            else -> null
        }
    }
}

internal object DeltaTransferSupport {
    const val MAX_DELTA_FILE_BYTES = 1_073_741_824L
    const val DELTA_PROGRESS_INTERVAL_NANOS = 500_000_000L
    private val CONTENT_RANGE_REGEX = Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""", RegexOption.IGNORE_CASE)

    /**
     * Strictly validates RFC 9110 `Content-Range` for a resumed byte-range response starting at
     * [expectedStart] and continuing to the end of [expectedTotalSize] when known.
     */
    internal fun isValidPartialContentRange(
        contentRangeHeader: String?,
        expectedStart: Long,
        expectedTotalSize: Long
    ): Boolean {
        if (contentRangeHeader.isNullOrBlank()) return false
        val match = CONTENT_RANGE_REGEX.matchEntire(contentRangeHeader.trim()) ?: return false
        val start = match.groupValues[1].toLongOrNull() ?: return false
        val end = match.groupValues[2].toLongOrNull() ?: return false
        val totalStr = match.groupValues[3]
        if (start != expectedStart || end < start) return false
        if (expectedTotalSize > 0L) {
            if (totalStr != "*") {
                val total = totalStr.toLongOrNull() ?: return false
                if (total != expectedTotalSize) return false
            }
            if (end != expectedTotalSize - 1L) return false
        } else if (totalStr != "*") {
            val total = totalStr.toLongOrNull() ?: return false
            if (end >= total) return false
        }
        return true
    }

    /**
     * Pre-matches every RuStore download option against locally installed APKs so the worker knows
     * the exact cumulative byte total before the first byte is transferred.
     */
    fun planRuStoreDownloads(
        options: List<RuStoreDownloadOption>,
        baseApkFile: File?,
        installedByNormHash: Map<String, File>,
        maxBaseApkBytes: Long,
        matcher: (RuStoreDownloadOption, Int, File?, Map<String, File>) -> File?
    ): RuStorePlannedTransfer {
        val totalOptions = options.size
        val planned = options.mapIndexed { index, option ->
            val sourceApk = matcher(option, totalOptions, baseApkFile, installedByNormHash)
            val delta = option.deltaInfo
            val sig = option.signatureBlockInfo
            val useDelta = option.hasUsableZstdDelta() &&
                delta != null &&
                sig != null &&
                sourceApk != null &&
                sourceApk.length() in 1L..maxBaseApkBytes
            val plannedBytes = if (useDelta) {
                delta!!.size + sig!!.size
            } else {
                option.fileInfo.size.coerceAtLeast(0L)
            }
            PlannedRuStoreOption(
                index = index,
                option = option,
                sourceApk = sourceApk,
                useDelta = useDelta,
                plannedBytes = plannedBytes
            )
        }
        return RuStorePlannedTransfer(
            options = planned,
            plannedTotalBytes = planned.sumOf { it.plannedBytes }
        )
    }

    /**
     * Pre-selects usable static deltas for every Wy Store Library artifact so progress reflects the
     * actual planned transfer size rather than full unpatched APK totals.
     */
    fun planLibraryDownloads(
        artifacts: List<LibraryArtifact>,
        deltas: List<LibraryDelta>,
        installedByNormSha256: Map<String, File>,
        maxWindowLog: Int,
        maxBaseApkBytes: Long
    ): LibraryPlannedTransfer {
        val planned = artifacts.mapIndexed { index, artifact ->
            val matchedDelta = if (installedByNormSha256.isNotEmpty()) {
                DeltaPatchingPolicy.selectLibraryDelta(
                    deltas = deltas,
                    targetArtifactSha256 = artifact.sha256,
                    targetArtifactSize = artifact.size,
                    installedByNormSha256 = installedByNormSha256,
                    maxWindowLog = maxWindowLog,
                    maxBaseApkBytes = maxBaseApkBytes
                )
            } else {
                null
            }
            PlannedLibraryArtifact(
                index = index,
                artifact = artifact,
                matchedDelta = matchedDelta,
                plannedBytes = matchedDelta?.first?.totalDownloadBytes ?: artifact.size.coerceAtLeast(0L)
            )
        }
        return LibraryPlannedTransfer(
            artifacts = planned,
            plannedTotalBytes = planned.sumOf { it.plannedBytes }
        )
    }

    /**
     * Returns true when an already-patched RuStore split on disk matches the expected final XXH64
     * and can be reused directly on retry/resume.
     */
    fun canReusePatchedRuStoreApk(
        patchedApk: File,
        expectedFinalApkHash: String?
    ): Boolean {
        val expected = expectedFinalApkHash?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (!patchedApk.isFile || patchedApk.length() <= 0L) return false
        val actual = runCatching { XxHash64.hash(patchedApk) }.getOrNull() ?: return false
        return actual.equals(expected, ignoreCase = true)
    }

    /**
     * Returns true when an already-patched Wy Store Library split on disk matches both expected
     * size and SHA-256 and can be reused directly on retry/resume.
     */
    fun canReusePatchedLibraryApk(
        patchedOut: File,
        expectedSize: Long,
        expectedSha256: String
    ): Boolean {
        if (expectedSize <= 0L || expectedSha256.isBlank()) return false
        if (!patchedOut.isFile || patchedOut.length() != expectedSize) return false
        val actualSha = runCatching { LibraryFileIntegrity.sha256(patchedOut) }.getOrNull() ?: return false
        return actualSha.equals(expectedSha256.trim(), ignoreCase = true)
    }

    /** Formats a single aggregated telemetry detail string per app. */
    fun formatDeltaAppliedDetail(
        patchedSplits: Int,
        totalSplits: Int,
        savedBytes: Long
    ): String = "splits=$patchedSplits/$totalSplits, saved=${savedBytes.coerceAtLeast(0L)}"

    /**
     * Downloads a RuStore delta or signature-block artifact with identity-checked HTTP `Range`
     * resume (`206 Partial Content` vs `200 OK`) and already-fetched reuse.
     */
    suspend fun downloadTrustedDeltaFile(
        client: OkHttpClient,
        url: String,
        expectedSize: Long,
        destination: File,
        onBaseline: (Long) -> Unit = {},
        onProgress: suspend (Long) -> Unit = {},
        urlValidator: (String) -> Boolean = RustoreUrlPolicy::isTrustedMedia,
        clockNanos: () -> Long = System::nanoTime
    ) {
        if (!urlValidator(url)) {
            throw SourceFormatException(
                SourceError.UNTRUSTED_HOST,
                "Untrusted delta artifact URL"
            )
        }
        if (expectedSize < 0L || expectedSize > MAX_DELTA_FILE_BYTES) {
            throw SourceFormatException(
                SourceError.ARTIFACT_TOO_LARGE,
                "Delta artifact size $expectedSize"
            )
        }
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, "${destination.name}.part")
        val marker = File(destination.parentFile, "${destination.name}.id")
        val knownSize = expectedSize > 0L

        if (knownSize && alreadyFetched(destination, marker, url, expectedSize)) {
            onBaseline(expectedSize)
            onProgress(expectedSize)
            return
        }
        destination.delete()

        var allowResume = true
        while (true) {
            val resumeFrom = if (allowResume && knownSize) {
                discardForeignPartial(temporary, marker, url, expectedSize)
                val resumable = ResumePolicy.resumableBytes(temporary.length(), expectedSize)
                if (resumable == 0L) temporary.delete()
                resumable
            } else {
                temporary.delete()
                marker.delete()
                0L
            }

            val request = Request.Builder().url(url).apply {
                if (resumeFrom > 0L) header("Range", "bytes=$resumeFrom-")
            }.build()
            val call = client.newCall(request)
            val completionHook = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            var retryFromZero = false
            try {
                currentCoroutineContext().ensureActive()
                call.execute().use { response ->
                    if (response.code == 416 && resumeFrom > 0L) {
                        temporary.delete()
                        marker.delete()
                        if (allowResume) {
                            allowResume = false
                            retryFromZero = true
                            return@use
                        }
                    }
                    if (!response.isSuccessful) {
                        throw SourceFormatException(
                            SourceError.DOWNLOAD_FAILED,
                            "Delta HTTP ${response.code}"
                        )
                    }
                    if (resumeFrom > 0L && response.code == 206) {
                        val contentRange = response.header("Content-Range")
                        if (!isValidPartialContentRange(contentRange, resumeFrom, expectedSize)) {
                            temporary.delete()
                            marker.delete()
                            if (allowResume) {
                                allowResume = false
                                retryFromZero = true
                                return@use
                            }
                            throw SourceFormatException(
                                SourceError.ARTIFACT_SIZE_MISMATCH,
                                "Delta invalid Content-Range: $contentRange"
                            )
                        }
                    }
                    val resumed = resumeFrom > 0L && response.code == 206
                    if (resumeFrom > 0L && !resumed) {
                        temporary.delete()
                    }
                    val alreadyOnDisk = if (resumed) resumeFrom else 0L
                    val body = response.body ?: throw SourceFormatException(
                        SourceError.DOWNLOAD_FAILED,
                        "Delta response without body"
                    )
                    val declared = body.contentLength()
                    if (knownSize) {
                        val expectedBody = expectedSize - alreadyOnDisk
                        if (declared >= 0L && declared != expectedBody) {
                            throw SourceFormatException(
                                SourceError.ARTIFACT_SIZE_MISMATCH,
                                "Delta declared $declared, expected $expectedBody"
                            )
                        }
                    } else if (declared > MAX_DELTA_FILE_BYTES) {
                        throw SourceFormatException(
                            SourceError.ARTIFACT_TOO_LARGE,
                            "Delta declared $declared bytes"
                        )
                    }

                    if (knownSize) {
                        rememberPartial(marker, url, expectedSize)
                    } else {
                        marker.delete()
                    }
                    onBaseline(alreadyOnDisk)
                    body.byteStream().use { input ->
                        FileOutputStream(temporary, resumed).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = alreadyOnDisk
                            var lastReportAt = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_DELTA_FILE_BYTES) {
                                    throw SourceFormatException(
                                        SourceError.ARTIFACT_TOO_LARGE,
                                        "Delta exceeded $MAX_DELTA_FILE_BYTES bytes"
                                    )
                                }
                                output.write(buffer, 0, count)
                                val now = clockNanos()
                                if (lastReportAt == 0L ||
                                    now - lastReportAt >= DELTA_PROGRESS_INTERVAL_NANOS ||
                                    (knownSize && total == expectedSize)
                                ) {
                                    onProgress(total)
                                    lastReportAt = now
                                }
                            }
                            currentCoroutineContext().ensureActive()
                            if (knownSize) {
                                if (total != expectedSize) {
                                    throw SourceFormatException(
                                        SourceError.ARTIFACT_SIZE_MISMATCH,
                                        "Delta got $total, expected $expectedSize"
                                    )
                                }
                            } else if (total <= 0L || (declared > 0L && total != declared)) {
                                throw SourceFormatException(
                                    SourceError.ARTIFACT_SIZE_MISMATCH,
                                    "Delta got $total, declared $declared"
                                )
                            }
                            if (lastReportAt == 0L || (!knownSize && total > 0L)) {
                                onProgress(total)
                            }
                        }
                    }
                }
                if (retryFromZero) continue
                if (destination.exists()) destination.delete()
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
                return
            } catch (cancellation: CancellationException) {
                destination.delete()
                throw cancellation
            } catch (io: IOException) {
                destination.delete()
                currentCoroutineContext().ensureActive()
                throw io
            } catch (error: Throwable) {
                destination.delete()
                if (ResumePolicy.discardsPartialFile(error)) {
                    temporary.delete()
                    marker.delete()
                }
                throw error
            } finally {
                completionHook?.dispose()
            }
        }
    }

    private fun alreadyFetched(destination: File, marker: File, url: String, expectedBytes: Long): Boolean {
        if (!destination.isFile || destination.length() != expectedBytes) return false
        val stored = runCatching { marker.takeIf { it.isFile }?.readText() }.getOrNull()
        return PartialDownloadIdentity.matches(stored, url, expectedBytes)
    }

    private fun discardForeignPartial(temporary: File, marker: File, url: String, expectedBytes: Long) {
        if (!temporary.exists()) return
        val stored = runCatching { marker.takeIf { it.isFile }?.readText() }.getOrNull()
        if (!PartialDownloadIdentity.matches(stored, url, expectedBytes)) {
            temporary.delete()
            marker.delete()
        }
    }

    private fun rememberPartial(marker: File, url: String, expectedBytes: Long) {
        runCatching { marker.writeText(PartialDownloadIdentity.marker(url, expectedBytes)) }
    }
}
