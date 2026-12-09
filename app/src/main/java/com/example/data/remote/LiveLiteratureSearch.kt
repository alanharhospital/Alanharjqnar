package com.example.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout

/** Minimal projection of a live result. Deliberately not [com.example.domain.model.ResearchArticle]. */
data class LiveArticle(
    val title: String,
    val authors: String,
    val journal: String,
    val date: String,
    val doi: String = "",
    val pmid: String = "",
    val url: String = ""
)

/** Outcome of a live lookup. Never carries a raw exception to the UI. */
sealed class LiveSearchState {
    data class Loaded(val articles: List<LiveArticle>) : LiveSearchState()
    /** Network down, timed out, or the breaker is open — show local vault cards instead. */
    data object Unavailable : LiveSearchState()
    data object Idle : LiveSearchState()
}

/**
 * Sprint 6 §1 — circuit breaker for the live chips.
 *
 * Three independent failure modes must be indistinguishable to the clinician: no connectivity, an
 * HTTP error, and a hung socket. So the call is wrapped in a hard timeout *and* a tripping breaker,
 * and every path returns [LiveSearchState.Unavailable] rather than throwing.
 *
 * The breaker exists because a ward tablet will otherwise retry a dead endpoint on every keystroke.
 * After [failureThreshold] consecutive failures we stop dialling for [cooldownMs] and answer instantly
 * from the local vaults — which is the correct priority at the bedside anyway.
 *
 * This class intentionally has **no** OkHttp, Firebase or Android imports: [fetch] is the only
 * transport it knows, so the state machine below is executable by the headless verification probe.
 * Production wiring lives in [LiveSearchFactory].
 */
class LiveLiteratureSearch(
    private val fetch: suspend (query: String, whoMsfMode: Boolean) -> List<LiveArticle>,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val failureThreshold: Int = 2,
    private val cooldownMs: Long = 90_000L,
    private val timeoutMs: Long = 8_000L
) {

    private var consecutiveFailures = 0
    private var openedAt: Long = 0L

    /** True while the breaker is open; the UI uses this to show the offline notice immediately. */
    fun isOpen(): Boolean {
        if (openedAt == 0L) return false
        if (clockMs() - openedAt >= cooldownMs) {
            // Cooldown elapsed: allow one probe through.
            openedAt = 0L
            consecutiveFailures = 0
            return false
        }
        return true
    }

    private fun recordSuccess() {
        consecutiveFailures = 0
        openedAt = 0L
    }

    private fun recordFailure() {
        consecutiveFailures += 1
        if (consecutiveFailures >= failureThreshold) {
            openedAt = clockMs()
        }
    }

    /** PubMed. No exception escapes: the contract is Loaded or Unavailable. */
    suspend fun searchPubMed(query: String): LiveSearchState = search(query, whoMsfMode = false)

    /**
     * WHO / MSF protocols.
     *
     * These are not indexed as guidelines in PubMed, so the transport steers the query at
     * WHO/MSF-attributed literature. The UI says exactly that: a hit is a *paper about* a WHO
     * guideline, not the guideline document, and we do not let the chip imply otherwise.
     */
    suspend fun searchWhoMsf(query: String): LiveSearchState = search(query, whoMsfMode = true)

    private suspend fun search(query: String, whoMsfMode: Boolean): LiveSearchState {
        val q = query.trim()
        if (q.length < 3) return LiveSearchState.Idle
        if (isOpen()) return LiveSearchState.Unavailable

        return try {
            val articles = withTimeout(timeoutMs) { fetch(q, whoMsfMode) }
            // An empty result is a *successful* call: the query simply has no hits. Tripping the
            // breaker for it would disable live search on every obscure-but-valid search term.
            recordSuccess()
            LiveSearchState.Loaded(articles)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordFailure()
            LiveSearchState.Unavailable
        }
    }
}
