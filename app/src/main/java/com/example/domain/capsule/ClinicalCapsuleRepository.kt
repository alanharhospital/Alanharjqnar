package com.example.domain.capsule

/**
 * Cache-first loading of a capsule, with the network as a refresh rather than a dependency.
 *
 * The clinician's phone is often offline. So the contract is:
 *
 * * a **fresh** cache (≤ 7 days) is served without touching the network at all;
 * * a **stale** cache is refreshed, and if the refresh fails the stale copy is still served — with
 *   [CapsuleLoad.Ready.warning] set and [CapsuleLoad.Ready.stale] true, so the screen can say
 *   "محفوظة منذ …" instead of pretending it is current;
 * * no cache and a failed refresh is [CapsuleLoad.Unavailable], with the specific reason.
 *
 * The two collaborators are interfaces because this file is compiled and executed by the headless
 * verification harness — the Android side supplies a `File` store and an OkHttp transport, and the
 * tests supply an in-memory pair without either.
 */
interface CapsuleStore {
    fun read(key: String): String?
    fun write(key: String, text: String): Boolean
    fun delete(key: String)
}

/** Raw transport result; classification is [CapsuleEndpoint]'s job, not the transport's. */
data class CapsuleRawResponse(
    val status: Int? = null,
    val body: String? = null,
    val transportError: String? = null
)

/**
 * Blocking on purpose. The Android implementation performs an OkHttp call and is invoked from
 * `Dispatchers.IO`; keeping this interface synchronous is what lets the whole load path — cache
 * hit, stale refresh, challenge page, 404, garbage body — run in this repository's headless
 * verification harness, which has no coroutine library on its classpath.
 */
interface CapsuleTransport {
    fun get(url: String): CapsuleRawResponse
}

enum class CapsuleOrigin { NETWORK, CACHE }

sealed interface CapsuleLoad {
    data class Ready(
        val capsule: ClinicalCapsule,
        val origin: CapsuleOrigin,
        val fetchedAtMillis: Long,
        val stale: Boolean,
        /** A refresh that failed while a usable copy existed. Never shown as a hard error. */
        val warning: CapsuleError? = null,
        val notes: List<String> = emptyList(),
        /**
         * True when this is the Worker's fallback (no published capsule reachable), not content that
         * anybody published. The screen says so; the cache is left alone.
         */
        val provisional: Boolean = false
    ) : CapsuleLoad

    data class Unavailable(val error: CapsuleError, val detail: String = "") : CapsuleLoad
}

class ClinicalCapsuleRepository(
    private val store: CapsuleStore,
    private val transport: CapsuleTransport,
    private val baseUrl: String = CapsuleEndpoint.OFFICIAL_BASE,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val maxAgeMillis: Long = CapsuleCache.MAX_AGE_MILLIS
) {

    /** The cached copy, if there is one that still parses. Never touches the network. */
    fun cached(key: String): CapsuleLoad.Ready? {
        val text = store.read(key) ?: return null
        val cached = CapsuleCache.decode(key, text) ?: return null
        val parsed = ClinicalCapsuleCodec.fromTree(cached.payloadTree)
        val capsule = (parsed as? CapsuleParse.Success)?.capsule ?: return null
        return CapsuleLoad.Ready(
            capsule = capsule,
            origin = CapsuleOrigin.CACHE,
            fetchedAtMillis = cached.fetchedAtMillis,
            stale = CapsuleCache.isStale(cached.fetchedAtMillis, now(), maxAgeMillis)
        )
    }

    fun load(key: String, forceRefresh: Boolean = false): CapsuleLoad {
        if (!CapsuleEndpoint.isValidKey(key)) return CapsuleLoad.Unavailable(CapsuleError.INVALID_KEY, key)

        val cached = cached(key)
        if (cached != null && !forceRefresh && !cached.stale) return cached

        val url = CapsuleEndpoint.url(key, baseUrl)
            ?: return CapsuleLoad.Unavailable(CapsuleError.INVALID_KEY, key)

        val raw = try {
            transport.get(url)
        } catch (error: Throwable) {
            // A transport that throws (cancellation aside) is an offline device, not a crash.
            CapsuleRawResponse(transportError = error.message ?: error::class.simpleName)
        }

        val classified = CapsuleEndpoint.classify(raw.status, raw.body, raw.transportError)
        return when (classified) {
            is CapsuleHttpOutcome.Failed -> cached?.copy(stale = true, warning = classified.error)
                ?: CapsuleLoad.Unavailable(classified.error, classified.detail)

            is CapsuleHttpOutcome.Received -> {
                val tree = try {
                    CapsuleJson.parse(classified.body)
                } catch (error: CapsuleJson.Malformed) {
                    return cached?.copy(stale = true, warning = CapsuleError.MALFORMED)
                        ?: CapsuleLoad.Unavailable(CapsuleError.MALFORMED, error.message ?: "invalid JSON")
                }
                when (val parsed = ClinicalCapsuleCodec.fromTree(tree)) {
                    is CapsuleParse.Failure -> {
                        val error = when (parsed.reason) {
                            CapsuleParseFailure.MALFORMED -> CapsuleError.MALFORMED
                            CapsuleParseFailure.UNSUPPORTED_SCHEMA -> CapsuleError.UNSUPPORTED_SCHEMA
                            CapsuleParseFailure.INCOMPLETE -> CapsuleError.INCOMPLETE
                        }
                        cached?.copy(stale = true, warning = error)
                            ?: CapsuleLoad.Unavailable(error, parsed.detail)
                    }

                    is CapsuleParse.Success -> {
                        if (parsed.capsule.review.isProvisional) {
                            // The Worker's fallback, not a published capsule. Two rules follow, and
                            // both matter more than the document itself:
                            //
                            //  * a stale *real* capsule beats a fresh fallback, so the cache wins when
                            //    it has one;
                            //  * the fallback is never written to the cache, because a seven-day copy
                            //    of "we could not reach the store" would outlive the outage and read
                            //    as published content tomorrow.
                            return cached?.copy(stale = true, warning = CapsuleError.PROVISIONAL)
                                ?: CapsuleLoad.Ready(
                                    capsule = parsed.capsule,
                                    origin = CapsuleOrigin.NETWORK,
                                    fetchedAtMillis = 0L,
                                    stale = false,
                                    warning = CapsuleError.PROVISIONAL,
                                    notes = parsed.notes,
                                    provisional = true
                                )
                        }
                        val fetchedAt = now()
                        // Only replace the cache once the new payload has provably parsed: a failed
                        // fetch must never destroy the copy that still works offline.
                        val written = store.write(key, CapsuleCache.encode(tree, fetchedAt))
                        CapsuleLoad.Ready(
                            capsule = parsed.capsule,
                            origin = CapsuleOrigin.NETWORK,
                            fetchedAtMillis = if (written) fetchedAt else 0L,
                            stale = false,
                            warning = null,
                            notes = parsed.notes
                        )
                    }
                }
            }
        }
    }
}
