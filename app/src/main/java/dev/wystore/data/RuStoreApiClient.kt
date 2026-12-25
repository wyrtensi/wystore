package dev.wystore.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Sends the `ruStoreVerCode` header the source expects.
 *
 * Uses the latest verified code synced daily from GitHub ([RuStoreVersionSync]) when available,
 * falling back to the baked-in constant in [RuStoreApiCompatibilityPolicy]. If RuStore rejects the
 * header with 417/419, forces one immediate refresh from GitHub before giving up.
 */
class RuStoreApiClient(
    private val client: OkHttpClient,
    private val versionProvider: (forceRefresh: Boolean) -> Long? = { null }
) {

    /**
     * [request] builds the call for one version code; the catalogue header is added here, per
     * [RuStoreCatalogPolicy], so no call site can forget it or send it from a phone.
     */
    fun execute(
        catalogues: List<RuStoreCatalogPolicy.Catalog> = listOf(RuStoreCatalogPolicy.Catalog.PHONE),
        request: (Long) -> Request.Builder
    ): Response = RuStoreCatalogPolicy.execute(
        catalogues = catalogues,
        request = { catalog ->
            val initialCandidates = RuStoreApiCompatibilityPolicy.candidates(versionProvider(false))
            val attempt = RuStoreApiCompatibilityPolicy.execute(
                candidates = initialCandidates,
                request = { versionCode ->
                    val call = with(RuStoreCatalogPolicy) { request(versionCode).forCatalog(catalog) }
                    client.newCall(call.build()).execute()
                },
                statusCode = { it.code },
                discard = Response::close
            )
            if (attempt.accepted) return@execute attempt.value
            val refreshed = versionProvider(true)
            if (refreshed == null || refreshed in initialCandidates) return@execute attempt.value
            attempt.value.close()
            RuStoreApiCompatibilityPolicy.execute(
                candidates = listOf(refreshed),
                request = { versionCode ->
                    val call = with(RuStoreCatalogPolicy) { request(versionCode).forCatalog(catalog) }
                    client.newCall(call.build()).execute()
                },
                statusCode = { it.code },
                discard = Response::close
            ).value
        },
        statusCode = { it.code },
        discard = Response::close
    )

    /**
     * Coroutine-cancellable counterpart to [execute] that runs each HTTP call through
     * [withCancellableCall] so cancellation aborts hung sockets immediately (both while awaiting
     * HTTP headers and while [block] reads the response body).
     */
    suspend fun <T> executeCancellable(
        catalogues: List<RuStoreCatalogPolicy.Catalog> = listOf(RuStoreCatalogPolicy.Catalog.PHONE),
        request: (Long) -> Request.Builder,
        block: suspend (Response) -> T
    ): T {
        require(catalogues.isNotEmpty()) { "At least one catalogue is required" }
        catalogues.forEachIndexed { catalogIndex, catalog ->
            currentCoroutineContext().ensureActive()
            val isLastCatalog = catalogIndex == catalogues.lastIndex
            val initialCandidates = RuStoreApiCompatibilityPolicy.candidates(versionProvider(false))
            when (
                val initial = executeCandidatesCancellable(
                    catalog = catalog,
                    candidates = initialCandidates,
                    isLastCatalog = isLastCatalog,
                    allowVersionRefresh = true,
                    seenCandidates = initialCandidates,
                    request = request,
                    block = block
                )
            ) {
                is AttemptOutcome.Done -> return initial.value
                is AttemptOutcome.NextCatalog -> return@forEachIndexed
                is AttemptOutcome.RetryWithRefreshed -> {
                    when (
                        val refreshed = executeCandidatesCancellable(
                            catalog = catalog,
                            candidates = listOf(initial.versionCode),
                            isLastCatalog = isLastCatalog,
                            allowVersionRefresh = false,
                            seenCandidates = initialCandidates + initial.versionCode,
                            request = request,
                            block = block
                        )
                    ) {
                        is AttemptOutcome.Done -> return refreshed.value
                        is AttemptOutcome.NextCatalog -> return@forEachIndexed
                        is AttemptOutcome.RetryWithRefreshed ->
                            error("RuStore API compatibility attempts ended unexpectedly")
                    }
                }
            }
        }
        error("RuStore catalogue attempts ended unexpectedly")
    }

    private suspend fun <T> executeCandidatesCancellable(
        catalog: RuStoreCatalogPolicy.Catalog,
        candidates: List<Long>,
        isLastCatalog: Boolean,
        allowVersionRefresh: Boolean,
        seenCandidates: List<Long>,
        request: (Long) -> Request.Builder,
        block: suspend (Response) -> T
    ): AttemptOutcome<T> {
        require(candidates.isNotEmpty()) { "At least one RuStore API version candidate is required" }
        candidates.forEachIndexed { candidateIndex, versionCode ->
            repeat(RuStoreApiCompatibilityPolicy.ATTEMPTS_PER_CANDIDATE) { attemptIndex ->
                currentCoroutineContext().ensureActive()
                val isLastAttempt = candidateIndex == candidates.lastIndex &&
                    attemptIndex == RuStoreApiCompatibilityPolicy.ATTEMPTS_PER_CANDIDATE - 1
                val builtRequest = with(RuStoreCatalogPolicy) { request(versionCode).forCatalog(catalog) }.build()
                val outcome = withCancellableCall(client.newCall(builtRequest)) { response ->
                    val code = response.code
                    val rejected = code == 417 || code == 419
                    if (rejected) {
                        if (!isLastAttempt) {
                            return@withCancellableCall null
                        }
                        if (allowVersionRefresh) {
                            val refreshed = versionProvider(true)
                            if (refreshed != null && refreshed !in seenCandidates) {
                                return@withCancellableCall AttemptOutcome.RetryWithRefreshed(refreshed)
                            }
                        }
                        return@withCancellableCall AttemptOutcome.Done(block(response))
                    }
                    if (code == 404 && !isLastCatalog) {
                        return@withCancellableCall AttemptOutcome.NextCatalog
                    }
                    AttemptOutcome.Done(block(response))
                }
                if (outcome != null) return outcome
            }
        }
        error("RuStore API compatibility attempts ended unexpectedly")
    }

    private sealed interface AttemptOutcome<out T> {
        data class Done<T>(val value: T) : AttemptOutcome<T>
        data object NextCatalog : AttemptOutcome<Nothing>
        data class RetryWithRefreshed(val versionCode: Long) : AttemptOutcome<Nothing>
    }
}
