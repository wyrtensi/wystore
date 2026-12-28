package dev.wystore.data.delta

import dev.wystore.data.SourceError
import dev.wystore.data.SourceFormatException
import dev.wystore.data.TransferFailure
import dev.wystore.data.library.LibraryHttpException
import dev.wystore.updates.model.QueueErrorCode
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class DeltaRetryAndSpacePolicyTest {

    @Test
    fun hasEnoughWorkSpaceChecksRequiredBytesUsingLargerOfDeclaredAndSourceSize() {
        val targetBytes = 40_002_850L
        val sourceBytes = 39_846_186L
        val required = RuStoreDeltaPatcher.requiredWorkSpaceBytes(targetBytes)

        assertTrue(
            DeltaPatchingPolicy.hasEnoughWorkSpace(
                declaredTargetBytes = targetBytes,
                sourceApkBytes = sourceBytes,
                availableSpaceBytes = required
            )
        )
        assertFalse(
            DeltaPatchingPolicy.hasEnoughWorkSpace(
                declaredTargetBytes = targetBytes,
                sourceApkBytes = sourceBytes,
                availableSpaceBytes = required - 1L
            )
        )
        assertFalse(
            DeltaPatchingPolicy.hasEnoughWorkSpace(
                declaredTargetBytes = targetBytes,
                sourceApkBytes = sourceBytes,
                availableSpaceBytes = 0L
            )
        )

        // Compressed split smaller than installed source APK must use source size as the floor.
        val compressedDeclared = 15_000_000L
        val largerSource = 60_000_000L
        val requiredForSource = RuStoreDeltaPatcher.requiredWorkSpaceBytes(largerSource)
        assertFalse(
            DeltaPatchingPolicy.hasEnoughWorkSpace(
                declaredTargetBytes = compressedDeclared,
                sourceApkBytes = largerSource,
                availableSpaceBytes = requiredForSource - 1L
            )
        )
        assertTrue(
            DeltaPatchingPolicy.hasEnoughWorkSpace(
                declaredTargetBytes = compressedDeclared,
                sourceApkBytes = largerSource,
                availableSpaceBytes = requiredForSource
            )
        )
    }

    @Test
    fun rethrowsTransientTransportErrorsWithinDeltaRetryBudgetAndFallsBackOnceExhausted() {
        val transientErrors = listOf(
            SocketTimeoutException("Read timed out"),
            UnknownHostException("Unable to resolve host"),
            ConnectException("Failed to connect"),
            SocketException("Connection reset"),
            SSLException("Connection closed by peer"),
            EOFException("Unexpected end of stream"),
            IOException("stream was reset: CANCEL"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub HTTP 503"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "Delta HTTP 502"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub HTTP 429"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub HTTP 408"),
            SourceFormatException(SourceError.GITHUB_RATE_LIMITED, "GitHub 403"),
            SourceFormatException(SourceError.GITHUB_UNAVAILABLE, "GitHub HTTP 500"),
            SourceFormatException(SourceError.RUSTORE_UNAVAILABLE, "RuStore 503"),
            TransferFailure(retryable = true, code = QueueErrorCode.NETWORK, detail = "transient"),
            LibraryHttpException(503)
        )

        for (error in transientErrors) {
            assertTrue(
                "Expected retry on attempt 0 for $error",
                DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(error, priorAttempts = 0)
            )
            assertTrue(
                "Expected retry on last retryable attempt for $error",
                DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                    error,
                    priorAttempts = DeltaPatchingPolicy.MAX_DELTA_TRANSPORT_RETRIES - 1
                )
            )
            assertFalse(
                "Expected fallback once delta retry budget is spent for $error",
                DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                    error,
                    priorAttempts = DeltaPatchingPolicy.MAX_DELTA_TRANSPORT_RETRIES
                )
            )
        }
    }

    @Test
    fun alwaysFallsBackForDeltaPatchExceptionsPermanentHttpErrorsDiskFullAndNonTransportErrors() {
        val fallbackErrors = listOf(
            DeltaPatchException(DeltaPatchError.INSUFFICIENT_SPACE, "No space"),
            DeltaPatchException(DeltaPatchError.DECOMPRESSION_FAILED, "Corrupt zstd frame"),
            DeltaPatchException(DeltaPatchError.PATCH_HASH_MISMATCH, "Hash mismatch"),
            DeltaPatchException(DeltaPatchError.FINAL_HASH_MISMATCH, "Final hash mismatch"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub HTTP 404"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "Delta HTTP 403"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub HTTP 410"),
            SourceFormatException(SourceError.DOWNLOAD_FAILED, "GitHub response without a body"),
            SourceFormatException(SourceError.ARTIFACT_INTEGRITY_MISMATCH, "SHA-256 mismatch"),
            SourceFormatException(SourceError.ARTIFACT_SIZE_MISMATCH, "Size mismatch"),
            SourceFormatException(SourceError.UNTRUSTED_HOST, "Redirected off allowlist"),
            SourceFormatException(SourceError.ARTIFACT_TOO_LARGE, "Too large"),
            IOException("write failed: ENOSPC (No space left on device)"),
            FileNotFoundException("/data/app/base.apk: open failed"),
            java.nio.file.FileSystemException("/cache/patch.zst"),
            TransferFailure(retryable = false, code = QueueErrorCode.SOURCE_CHANGED, detail = "missing"),
            LibraryHttpException(404),
            IllegalStateException("Unexpected parser failure"),
            OutOfMemoryError("Direct buffer memory")
        )

        for (error in fallbackErrors) {
            assertFalse(
                "Expected immediate full-APK fallback for $error",
                DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(error, priorAttempts = 0)
            )
        }
    }

    @Test
    fun alwaysRethrowsCancellationRegardlessOfAttemptCount() {
        assertTrue(
            DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                CancellationException("paused"),
                priorAttempts = DeltaPatchingPolicy.MAX_DELTA_TRANSPORT_RETRIES + 10
            )
        )
    }

    @Test
    fun negativePriorAttemptsFallsBackImmediately() {
        assertFalse(
            DeltaPatchingPolicy.shouldRethrowDeltaErrorForRetry(
                SocketTimeoutException("Read timed out"),
                priorAttempts = -1
            )
        )
    }
}
