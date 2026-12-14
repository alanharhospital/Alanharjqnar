package com.example.domain.capsule

/**
 * Where a capsule comes from, and how to read what came back.
 *
 * Two things live here that would otherwise be scattered through the repository:
 *
 * * **URL construction with a key allowlist.** The key is interpolated into a path, so an arbitrary
 *   string is a path-injection. Only `[a-z0-9_-]{1,40}` keys are accepted, and the seven published
 *   keys are the ones the UI offers.
 * * **Response classification.** A capsule endpoint on the hospital's own domain can answer with a
 *   Cloudflare challenge page (HTML, HTTP 403), a KV miss (404), a Worker without the KV binding
 *   (503), or JSON. Those are four different sentences for the reader, and none of them is "error".
 */
object CapsuleEndpoint {

    /** The official domain. The Worker behind it serves `/health`, `/v1/…` and now `/capsules/…`. */
    const val OFFICIAL_BASE = "https://ai.alanharhospital.com"

    /** The seven keys the weekly bot publishes. Anything else is a typo, not a disease. */
    val PUBLISHED_KEYS: List<String> = listOf(
        "hypertension",
        "diabetes",
        "asthma",
        "pneumonia",
        "tuberculosis",
        "malaria",
        "cholera"
    )

    private val KEY_PATTERN = Regex("[a-z0-9_-]{1,40}")

    fun isValidKey(key: String): Boolean = KEY_PATTERN.matches(key)

    fun url(key: String, base: String = OFFICIAL_BASE): String? {
        if (!isValidKey(key)) return null
        val trimmedBase = base.trimEnd('/')
        if (trimmedBase.isBlank()) return null
        return "$trimmedBase/capsules/$key"
    }

    fun classify(status: Int?, body: String?, transportError: String?): CapsuleHttpOutcome {
        if (transportError != null || status == null) {
            return CapsuleHttpOutcome.Failed(CapsuleError.OFFLINE, transportError ?: "no response")
        }
        val payload = body.orEmpty()
        return when {
            status == 404 -> CapsuleHttpOutcome.Failed(CapsuleError.NOT_PUBLISHED, "HTTP 404")
            status == 403 || looksLikeChallenge(payload) ->
                CapsuleHttpOutcome.Failed(CapsuleError.CHALLENGE, "HTTP $status, challenge page")
            status in 500..599 -> CapsuleHttpOutcome.Failed(CapsuleError.SERVER_ERROR, "HTTP $status")
            status in 200..299 -> {
                val trimmed = payload.trimStart()
                when {
                    trimmed.isEmpty() -> CapsuleHttpOutcome.Failed(CapsuleError.SERVER_ERROR, "empty body")
                    trimmed.startsWith("<") -> CapsuleHttpOutcome.Failed(CapsuleError.CHALLENGE, "HTML instead of JSON")
                    !trimmed.startsWith("{") -> CapsuleHttpOutcome.Failed(CapsuleError.MALFORMED, "not a JSON object")
                    else -> CapsuleHttpOutcome.Received(payload)
                }
            }
            else -> CapsuleHttpOutcome.Failed(CapsuleError.SERVER_ERROR, "HTTP $status")
        }
    }

    /** Cloudflare's interstitial, in the two shapes it takes (managed challenge, JS challenge). */
    private fun looksLikeChallenge(body: String): Boolean {
        if (body.isBlank() || !body.trimStart().startsWith("<")) return false
        val sample = body.take(4096).lowercase()
        return sample.contains("just a moment") ||
            sample.contains("cf-mitigated") ||
            sample.contains("cf_chl_opt") ||
            sample.contains("enable javascript and cookies")
    }
}

sealed interface CapsuleHttpOutcome {
    data class Received(val body: String) : CapsuleHttpOutcome
    data class Failed(val error: CapsuleError, val detail: String) : CapsuleHttpOutcome
}

/**
 * Every way a capsule can be unavailable, as a value rather than an exception.
 *
 * The UI has a different sentence for each — "no connection, showing the saved copy" is not
 * "the server does not publish this disease yet", and neither is "the hospital's WAF is still
 * challenging this path", which is an administrator's problem and should read like one.
 */
enum class CapsuleError {
    /** No network, DNS failure, TLS failure, timeout. */
    OFFLINE,

    /** Cloudflare answered with its challenge page instead of the capsule. */
    CHALLENGE,

    /** The endpoint is reachable but has no value for this key. */
    NOT_PUBLISHED,

    /** 5xx from the Worker (often "no KV binding configured"). */
    SERVER_ERROR,

    /** 2xx whose body is not JSON. */
    MALFORMED,

    /** JSON, but a schema version this build does not understand. */
    UNSUPPORTED_SCHEMA,

    /** JSON that parses but is not a capsule. */
    INCOMPLETE,

    /** The caller asked for a key that is not a legal disease key. */
    INVALID_KEY,

    /**
     * The Worker answered 200 with its provisional document (PR-009): the route is alive, the store is
     * empty. Not an error state for the reader — a warning attached to a usable screen.
     */
    PROVISIONAL
}
