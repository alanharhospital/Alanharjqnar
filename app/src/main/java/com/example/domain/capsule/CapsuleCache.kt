package com.example.domain.capsule

/**
 * The on-device copy of a capsule.
 *
 * The payload is stored **inside an envelope** rather than as the bare response body, for one
 * reason: after the fact there is no way to know when a bare JSON file arrived. `generated_at` is
 * when the bot made it (possibly weeks earlier, on a server), and the app's staleness decision is
 * about *when this phone last heard from the server*. Those are different questions, and conflating
 * them is how an offline device shows year-old guidance as today's.
 *
 * Files live under `cacheDir/capsules/` on purpose — not `filesDir`. The system may evict them under
 * storage pressure, which is the correct behaviour for a copy that can be re-fetched; the clinical
 * record itself never lives here.
 */
data class CachedCapsule(
    val key: String,
    val payloadTree: Any?,
    val fetchedAtMillis: Long,
    val cacheVersion: Int
)

object CapsuleCache {

    const val CURRENT_VERSION = 1

    /** A capsule larger than this is not a capsule; refusing it protects both memory and cacheDir. */
    const val MAX_BYTES = 4 * 1024 * 1024

    /** The bot runs weekly, so a week-old copy is exactly one publication cycle behind. */
    const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000

    private const val FIELD_VERSION = "cache_version"
    private const val FIELD_FETCHED_AT = "fetched_at"
    private const val FIELD_PAYLOAD = "payload"

    fun envelope(payloadTree: Any?, fetchedAtMillis: Long): Map<String, Any?> = linkedMapOf(
        FIELD_VERSION to CURRENT_VERSION,
        FIELD_FETCHED_AT to fetchedAtMillis,
        FIELD_PAYLOAD to payloadTree
    )

    fun encode(payloadTree: Any?, fetchedAtMillis: Long): String =
        CapsuleJson.write(envelope(payloadTree, fetchedAtMillis))

    /**
     * `null` covers every reason the file is unusable — truncated write, an eviction left a stub, a
     * file from a future cache format, or content that is not a capsule at all. The caller re-fetches;
     * it never has to distinguish.
     */
    fun decode(key: String, text: String): CachedCapsule? {
        if (text.length > MAX_BYTES) return null
        val root = try {
            CapsuleJson.asObject(CapsuleJson.parse(text))
        } catch (error: CapsuleJson.Malformed) {
            return null
        } ?: return null

        val version = CapsuleJson.asInt(root[FIELD_VERSION]) ?: return null
        if (version != CURRENT_VERSION) return null
        val fetchedAt = CapsuleJson.asLong(root[FIELD_FETCHED_AT]) ?: return null
        if (!root.containsKey(FIELD_PAYLOAD)) return null
        return CachedCapsule(
            key = key,
            payloadTree = root[FIELD_PAYLOAD],
            fetchedAtMillis = fetchedAt,
            cacheVersion = version
        )
    }

    /**
     * Packages a payload document (as JSON text) for storage, or `null` when it is not JSON.
     *
     * The repository usually already holds a parsed tree and uses [encode]; this entry point exists for
     * the two cases that hold the raw body — an importer, and the verification suite, which builds
     * cache files the same way the app does rather than hand-writing envelopes it hopes are valid.
     */
    fun packRaw(payloadJson: String, fetchedAtMillis: Long): String? {
        if (payloadJson.length > MAX_BYTES) return null
        val tree = try {
            CapsuleJson.parse(payloadJson)
        } catch (error: CapsuleJson.Malformed) {
            return null
        }
        return encode(tree, fetchedAtMillis)
    }

    fun isStale(fetchedAtMillis: Long, nowMillis: Long, maxAgeMillis: Long = MAX_AGE_MILLIS): Boolean {
        if (fetchedAtMillis <= 0L) return true
        // A clock that moved backwards (or a file from the future) must not pin the cache forever.
        if (fetchedAtMillis > nowMillis + MAX_AGE_MILLIS) return true
        return nowMillis - fetchedAtMillis > maxAgeMillis
    }
}
