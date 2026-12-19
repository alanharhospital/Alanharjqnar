package com.example.data.remote.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Primary assistant tier: a Cloudflare Workers AI gateway.
 *
 * This replaces the Firebase AI path for the bedside assistant. Firebase AI could not be made to
 * authenticate from an installed APK: it attaches an App Check token on every request, a
 * debug-signed install generates a *per-device* token, and the backend rejects the result. There is
 * no SDK option to skip the header, so the tier was unreachable in the field regardless of the model
 * id — the gateway removes that dependency entirely.
 *
 * ## Why a plain `HttpURLConnection`
 *
 * `java.net` and `org.json` are both on the platform, so this adds no Gradle dependency and no APK
 * weight — the same constraint the Groq tier is built under, and the reason the APK stays under its
 * size cap.
 *
 * ## Response shape
 *
 * The gateway is a Worker, and Workers AI can be wrapped several ways. Rather than hard-code one
 * shape and break on a redeploy, [extractText] accepts the shapes Workers AI and OpenAI-compatible
 * wrappers actually return, and fails loudly (in the log) if none match — a silent empty string would
 * look like a model refusal.
 */
class CloudflareWorkersAiProvider(
    private val endpoint: String = DEFAULT_ENDPOINT,
    /**
     * Timeouts sized for a generative model, not for a REST lookup.
     *
     * The previous 8 s connect / 20 s read cut the connection while Llama was still generating, which
     * surfaced as a timeout and pushed the assistant to the next tier. A generative call legitimately
     * spends 10–30 s producing a paragraph; the ceiling must sit above that, not below it.
     */
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
    private val logger: (String) -> Unit = {},
    /**
     * Where to go when the official domain answers with an edge challenge instead of the gateway.
     *
     * `null` disables the fallback. Defaulted to the Worker's own hostname, see
     * [LEGACY_WORKERS_DEV_HOST]'s KDoc for why this is not a mere convenience.
     */
    private val originSafeEndpoint: String? = ORIGIN_SAFE_ENDPOINT
) : AiCallableProvider {

    /**
     * Reports the real transport.
     *
     * This was temporarily `GEMINI` while `GeminiScientificAssistant.kt` — which switches over this
     * enum exhaustively — was still hash-locked and could not be updated in step. With that file now
     * editable, the borrowed label is gone and the answer badge names the engine that actually
     * answered.
     */
    override val providerType: AiProviderType = AiProviderType.CLOUDFLARE

    /**
     * The last transport failure, in the form the clinician's screen shows.
     *
     * `"Cloudflare Error: HTTP 522: <body>"` is actionable; `"no provider reachable"` is not.
     */
    @Volatile
    var lastError: String? = null
        private set

    /**
     * Why the *last* call failed, or null when it succeeded.
     *
     * `lastError` alone was a trap for the settings screen: it is never cleared, so a connection test
     * that failed once kept reporting that failure even after the gateway recovered, and the clinician
     * saw "down" for a working service. Neither value is state the test can derive for itself — the
     * failure is swallowed by `Result` and the success carries only the answer text — so the transport
     * reports them directly.
     */
    @Volatile
    var lastFailure: Throwable? = null
        private set

    private fun describe(e: Throwable): String {
        val root = generateSequence(e) { it.cause }.last()
        val message = root.message?.replace('\n', ' ')?.trim().orEmpty()
        return if (message.isBlank()) root.javaClass.simpleName
        else "${root.javaClass.simpleName}: ${message.take(180)}"
    }

    /** Human-readable name for logs. */
    val transportName: String = "Cloudflare Workers AI"

    /**
     * The URL a request actually went to, for the log.
     *
     * Worth a field rather than a log line inside the closure: when the fallback fires, the clinician's
     * Section 2 must say *which* address failed, or the next field report is again undiagnosable.
     */
    @Volatile
    private var lastUrlUsed: String? = null

    /**
     * True when the last successful answer came from [originSafeEndpoint] because the official domain
     * presented an edge challenge. Surfaced so a status screen can say "official domain blocked".
     */
    @Volatile
    var answeredViaOriginFallback: Boolean = false
        private set

    /**
     * The send that survives an edge challenge.
     *
     * ## Why this exists
     *
     * `https://ai.alanharhospital.com` answers `GET /health` with **HTTP 403 and
     * `<title>Just a moment...</title>`** — Cloudflare's managed challenge — measured from a GitHub
     * runner (run 49157974459). That challenge is served by the edge *instead of* the Worker, so the
     * gateway's own `available` flag cannot possibly report it: the Worker never ran. A phone therefore
     * cannot detect it any other way than by sending and reading what comes back, which is what this
     * function does.
     *
     * ## The contract it keeps
     *
     *  - A normal failure is NOT retried. Only the specific challenge signature is, so a 401, a 429 or
     *    a real 522 costs exactly one attempt.
     *  - The retry is bounded twice: it happens after the first attempt has *already* returned, so no
     *    timeout is added, and it is not attempted twice in a row.
     *  - It is reported, never silent. `answeredViaOriginFallback` says so, and [lastError] carries the
     *    challenge text until a request succeeds.
     */
    private fun send(url: String, payload: String): String {
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            // charset=utf-8 is explicit: the prompt body is Arabic, and a gateway that defaults to
            // latin-1 mangles the question before the model ever sees it.
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (status !in 200..299) {
                val challenge = status == 403 && isEdgeChallenge(body)
                if (challenge) error(EDGE_CHALLENGE_MARK + body.take(120))
                // PR-013 — two failures are account facts, not clinical ones, and Workers AI states them
                // in English inside the JSON. They are translated once, in GatewayFailureText, so the
                // clinician reads what happened and what still works instead of a provider stack string.
                val explained = GatewayFailureText.explain(body, isArabic = true)
                if (explained != null) error(explained)
                error("Cloudflare HTTP $status: ${body.take(200)}")
            }
            // A 200 that is not an answer is the subtlest failure in this layer, and its old message
            // ("returned no usable text") sent the reader to the network.
            //
            // The real cause is almost always a *content-type* mismatch: `GET /` on the gateway
            // content-negotiates, and a caller that omits `Accept` gets the status JSON or — if it
            // explicitly asks for HTML — the simulator page. Either way the transport succeeded and the
            // body is simply not a completion. Naming that distinction is what turns "check the
            // connection" into an actionable line.
            val text = extractText(body).trim()
            if (text.isBlank()) {
                val looksLikeHtml = body.trimStart().startsWith("<")
                val cause = if (looksLikeHtml) {
                    "the endpoint answered with HTML (the simulator page or an edge challenge), not a " +
                        "completion — check that the URL points at POST / with Accept: application/json"
                } else {
                    "the endpoint answered but no completion field (response/choices/result) was " +
                        "present — the envelope is not one this client understands"
                }
                error("Cloudflare returned no usable text: $cause. Body: ${body.take(200)}")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        withContext(Dispatchers.IO) {
            if (prompt.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Cloudflare: empty prompt."))
            }
            runCatching {
                // One field, as specified by the gateway contract. The system contract is folded into
                // the prompt rather than sent separately: the Worker reads `prompt` alone.
                val combined = if (systemPrompt.isNullOrBlank()) prompt else "$systemPrompt\n\n$prompt"
                val payload = JSONObject().put("prompt", combined).toString()

                lastUrlUsed = endpoint
                val primary = runCatching { send(endpoint, payload) }
                val primaryError = primary.exceptionOrNull()
                val challenged = (primaryError as? IllegalStateException)?.message
                    ?.startsWith(EDGE_CHALLENGE_MARK) == true

                val text = if (challenged && !originSafeEndpoint.isNullOrBlank() &&
                    originSafeEndpoint != endpoint
                ) {
                    // The official domain is presenting an edge challenge, so it never reached the
                    // Worker. Try the Worker's own hostname — same script, no challenge in front of it.
                    logger(
                        "Official domain presented an edge challenge; retrying against the Worker " +
                            "origin for this one request"
                    )
                    lastUrlUsed = originSafeEndpoint
                    send(originSafeEndpoint, payload).also { answeredViaOriginFallback = true }
                } else {
                    answeredViaOriginFallback = false
                    primary.getOrThrow()
                }
                text
            }.onSuccess {
                lastError = null
                lastFailure = null
            }.onFailure { e ->
                // Surfaced, not swallowed. The generic "no provider reachable" line made a field
                // failure impossible to act on: this string reaches Section 2 of the answer.
                val challenged = e is IllegalStateException &&
                    e.message?.startsWith(EDGE_CHALLENGE_MARK) == true
                lastError = if (challenged) {
                    // The single most confusing failure mode: the endpoint is UP and answering — with a
                    // bot challenge — so "check the connection" would send the reader to the wrong place.
                    "Cloudflare Error: the official domain answered with an edge challenge " +
                        "(HTTP 403, bot protection), not with the gateway. The app tried " +
                        "${originSafeEndpoint ?: "no fallback"}. Fix: exempt this path from the " +
                        "challenge (Cloudflare WAF custom rule or Access policy covering /health and the /v1 prefix), " +
                        "or keep the app on the Worker hostname."
                } else {
                    "Cloudflare Error: ${describe(e)} @ ${lastUrlUsed ?: endpoint}"
                }
                lastFailure = e
                logger("Cloudflare tier failed: ${lastError}")
            }
        }

    companion object {
        /**
         * The hospital's official gateway domain — the production endpoint.
         *
         * Replaced the `*.workers.dev` hostname on the owner's order (PR-003). Nothing was lost by
         * moving away from `workers.dev`: it is the same Cloudflare script, reachable under the
         * hospital's own name, which is what an official clinical service has to be.
         *
         * ## Why this is the *complete* path and not a base URL with a suffix
         *
         * An OpenAI-shaped path (`/v1/chat/completions`) cannot be assembled from a base URL plus
         * `"health"` — probing `<base>/health` would ask for `/v1/chat/completions/health` and get a
         * 404 that reads as "gateway down". Both full URLs are therefore published as constants, and
         * [HEALTH_CHECK_URL] is what the badge probe reads.
         */
        const val DEFAULT_ENDPOINT = "https://ai.alanharhospital.com/v1/chat/completions"

        /** The badge probe's endpoint. Separate constant, because the POST path is not a directory. */
        const val HEALTH_CHECK_URL = "https://ai.alanharhospital.com/health"

        /**
         * The Worker's original `*.workers.dev` hostname.
         *
         * Kept as the base of [ORIGIN_SAFE_ENDPOINT] and as a log label. It is **not** a general
         * failover target: the two hostnames front the same Cloudflare script, so retrying there on an
         * ordinary failure would double the wait for the same answer. It is used for exactly one
         * condition — an edge challenge — because in that case the request never reached the Worker at
         * all, so there is no second wait for the model, only a second TLS handshake.
         */
        const val LEGACY_WORKERS_DEV_HOST = "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev"

        /**
         * The same Worker, reachable without the hospital domain's edge policy.
         *
         * ## Why the app keeps this address at all
         *
         * `https://ai.alanharhospital.com` was measured in run 49157974459 answering `GET /health` with
         * **403 + "Just a moment..."** — a Cloudflare managed challenge, generated at the edge. A
         * challenge cannot be solved by this client: it is JavaScript plus a clearance cookie, and a
         * clinical app must not try. Without a fallback, every consult sent to the official domain
         * would fail, and the doctor's screen would show the red badge for a gateway that is perfectly
         * healthy one hostname away.
         *
         * So the primary is the official domain (as ordered), and this is the **one-attempt** fallback
         * used only when that domain answers with a challenge. Remove it the day the challenge is
         * exempted for `/health` and the `/v1` prefix — which is the correct fix, and the one the error
         * text
         * names.
         */
        const val ORIGIN_SAFE_ENDPOINT =
            "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/v1/chat/completions"

        /** Prefix carried in an exception message to mark "this was a challenge, not a failure". */
        internal const val EDGE_CHALLENGE_MARK = "EDGE_CHALLENGE:"

        /**
         * Recognises Cloudflare's challenge pages without matching on the word "cloudflare" alone.
         *
         * Two independent markers are required: the page title Cloudflare itself uses
         * ("Just a moment...") and one of the script hooks its challenge injects. A generic 403 from the
         * Worker (a bad route, a revoked key) must **not** be retried — it would fail identically at the
         * other hostname and cost a second round-trip for nothing.
         */
        fun isEdgeChallenge(body: String): Boolean {
            if (body.isBlank()) return false
            val lower = body.lowercase()
            val title = lower.contains("just a moment") || lower.contains("attention required")
            val hook = lower.contains("_cf_chl_opt") || lower.contains("cf-browser-verification") ||
                lower.contains("challenge-platform") || lower.contains("/cdn-cgi/challenge-platform")
            return title && hook
        }

        /**
         * Transport budgets, published so callers can size their own ceilings above them.
         *
         * Connect is 10 s, lowered from 30 s. The connect phase is DNS + TLS to Cloudflare's edge, which
         * completes in well under a second when the network works at all; 30 s only extended the time a
         * black-holed connection (captive portal, dead Wi-Fi) spent *before* the assistant could report
         * the failure. This is the budget that made a dead gateway feel like a frozen app, and lowering
         * it does not shorten the generation budget below, which is the one that must stay generous.
         */
        const val DEFAULT_CONNECT_TIMEOUT_MS: Int = 10_000

        /**
         * 40 s for a generative completion.
         *
         * The assistant's per-tier ceiling and the analyzer's per-attempt ceiling are both derived from
         * this value. When they were independent literals, one of them was always below the transport,
         * and the layer with the smaller number is the one that actually reports the failure.
         */
        const val DEFAULT_READ_TIMEOUT_MS: Int = 40_000

        /**
         * Pulls the model's answer out of whatever envelope the Worker returns.
         *
         * Tried in order: Workers AI's native `{response: "..."}`, the OpenAI-compatible
         * `{choices:[{message:{content:"..."}}]}`, a bare `{result: "..."}`, and finally a
         * top-level JSON string. Returning null rather than "" matters — the caller treats an
         * empty answer as a failure and advances to the next tier.
         */
        fun extractText(body: String): String {
            val trimmed = body.trim()
            if (trimmed.isEmpty()) return ""
            val json = runCatching { JSONObject(trimmed) }.getOrNull()
                ?: return trimmed // Plain-text worker response.

            json.optString("response").takeIf { it.isNotBlank() }?.let { return it }
            json.optJSONArray("choices")?.let { choices: JSONArray ->
                val first = choices.optJSONObject(0)
                first?.optJSONObject("message")?.optString("content")
                    ?.takeIf { it.isNotBlank() }?.let { return it }
                first?.optString("text")?.takeIf { it.isNotBlank() }?.let { return it }
            }
            json.optJSONObject("result")?.optString("response")
                ?.takeIf { it.isNotBlank() }?.let { return it }
            json.optString("result").takeIf { it.isNotBlank() && !it.startsWith("{") }?.let { return it }
            json.optString("text").takeIf { it.isNotBlank() }?.let { return it }
            json.optString("output").takeIf { it.isNotBlank() }?.let { return it }
            return ""
        }
    }
}
