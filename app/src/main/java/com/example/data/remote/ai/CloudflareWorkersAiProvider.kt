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
     * **`null` by default since PR-014**, and that default is the point: the production app now has a
     * single hostname, so no network path can reach `*.workers.dev` even when the edge misbehaves. The
     * parameter remains so the challenge machinery can be exercised by a test with an injected host,
     * and so an owner who decides to reintroduce a fallback has a named place to pass one — a decision
     * on the record, not a default buried in a constant.
     */
    private val originSafeEndpoint: String? = null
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
                val payload = groundedPayload(prompt, systemPrompt)

                lastUrlUsed = endpoint
                val primary = runCatching { send(endpoint, payload) }
                val primaryError = primary.exceptionOrNull()
                val challenged = (primaryError as? IllegalStateException)?.message
                    ?.startsWith(EDGE_CHALLENGE_MARK) == true

                val text = if (challenged && endpoint == ASK_ENDPOINT) {
                    // Same domain, same Worker handler, same body — only the path differs, and this one
                    // sits inside the zone's existing exemption. One attempt, and it says so.
                    logger(
                        "The edge challenged $ASK_ENDPOINT; retrying the same envelope on " +
                            "$COMPAT_ENDPOINT (same Worker handler)"
                    )
                    lastUrlUsed = COMPAT_ENDPOINT
                    answeredViaOriginFallback = false
                    send(COMPAT_ENDPOINT, payload)
                } else if (challenged && !originSafeEndpoint.isNullOrBlank() &&
                    originSafeEndpoint != endpoint
                ) {
                    // Only reachable when a caller injected `originSafeEndpoint` explicitly (a test, or a
                    // deliberate future decision). Production passes nothing: one hostname, one path.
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
                        "(HTTP 403, bot protection), not with the gateway. " +
                        (originSafeEndpoint?.let { "It then tried $it. " }
                            ?: "There is no fallback hostname by design (PR-014). ") +
                        "Fix: exempt this path from the challenge — Cloudflare WAF custom rule covering " +
                        "/health and the /v1 prefix (`.github/workflows/waf-exception.yml` applies it)."
                } else {
                    "Cloudflare Error: ${describe(e)} @ ${lastUrlUsed ?: endpoint}"
                }
                lastFailure = e
                logger("Cloudflare tier failed: ${lastError}")
            }
        }

    /**
     * The clean path: the physician's question, alone, in the portal's envelope.
     *
     * Used when the hospital holds no approved evidence for the question. Nothing is prepended and no
     * local deck is spliced in, so the gateway answers from its own constitution exactly as it does for
     * a browser — which is the behaviour the owner asked the app to match. A failure here is reported
     * on the same fields the grounded path uses, so the cascade shows the real reason rather than a
     * generic outage line.
     */
    override suspend fun generateFromCleanQuestion(question: String): Result<String> =
        withContext(Dispatchers.IO) {
            if (question.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Cloudflare: empty question."))
            }
            runCatching {
                val payload = cleanQuestionPayload(question)
                lastUrlUsed = ASK_ENDPOINT
                logger("Cloudflare clean-question request: POST $ASK_ENDPOINT")
                sendWithPortalFallback(payload)
            }.onSuccess {
                lastError = null
                lastFailure = null
            }.onFailure { e ->
                lastError = "Cloudflare Error: ${describe(e)} @ ${lastUrlUsed ?: ASK_ENDPOINT}"
                lastFailure = e
                logger("Cloudflare clean-question tier failed: $lastError")
            }
        }

    /**
     * `POST /ask`, and — if and only if the edge answers with its challenge page — the same body once
     * against [COMPAT_ENDPOINT].
     *
     * Deliberately narrow: a 403 that is *not* a challenge, a 429, a 5xx or a timeout costs exactly one
     * request, because retrying those on another path would produce the same failure and hide the cause.
     */
    private fun sendWithPortalFallback(payload: String): String {
        val primary = runCatching { send(ASK_ENDPOINT, payload) }
        val error = primary.exceptionOrNull()
        val challenged = error is IllegalStateException &&
            error.message?.startsWith(EDGE_CHALLENGE_MARK) == true
        if (!challenged) return primary.getOrThrow()
        logger(
            "The edge challenged $ASK_ENDPOINT; retrying the same question on $COMPAT_ENDPOINT " +
                "(same Worker handler)"
        )
        lastUrlUsed = COMPAT_ENDPOINT
        return send(COMPAT_ENDPOINT, payload)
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
        const val DEFAULT_ENDPOINT = "https://ai.alanharhospital.com/ask"

        /**
         * The web portal's own request contract — the same path the browser simulator posts to.
         *
         * `DEFAULT_ENDPOINT` is this constant. It moved from `/v1/chat/completions` to `/ask` because
         * the owner's requirement is that the app and the portal ask the gateway the same question in
         * the same envelope; both paths are served by the same handler (`POST_PATHS` in `gateway.js`),
         * so nothing was given up — the app now names the path the hospital publishes.
         */
        const val ASK_ENDPOINT = DEFAULT_ENDPOINT

        /**
         * The OpenAI-shaped alias of the SAME Worker handler.
         *
         * ## Why a second path exists at all, after `/ask` became the primary
         *
         * The two paths are one handler (`POST_PATHS` in `gateway.js`): same body, same answer, same
         * four sections. What differs is the **edge**. The zone's challenge-exception rule exempts
         * `/health` and `/v1/`; whether it also exempts `/ask` is an account-side policy this repository
         * cannot read, and the token available to it cannot write that rule either (`10000
         * Authentication error`, run `50549516341`). Posting to a path the edge challenges would have
         * turned a correct change into a dead primary tier.
         *
         * So: `/ask` first — the path the portal publishes and the owner asked for — and this alias
         * **only** when the edge answers `/ask` with its challenge page. Never a second hostname: same
         * domain, same handler, one attempt, reported in the log.
         */
        const val COMPAT_ENDPOINT = "https://ai.alanharhospital.com/v1/chat/completions"

        /** The field the portal sends for a bare question. */
        const val QUESTION_FIELD = "question"

        /**
         * The bare-question envelope: exactly what the portal posts.
         *
         * Published as a function so the contract is assertable in a headless suite rather than only
         * by reading the transport.
         */
        fun cleanQuestionPayload(question: String): String =
            JSONObject().put(QUESTION_FIELD, question).toString()

        /**
         * The grounded envelope: one string, because the Worker reads `prompt` alone.
         *
         * The system contract is folded in rather than sent as a separate `system` field — the gateway
         * owns its own constitution and ignores client system messages, so a second channel would be
         * a promise this transport cannot keep.
         */
        fun groundedPayload(prompt: String, systemPrompt: String?): String {
            val combined = if (systemPrompt.isNullOrBlank()) prompt else "$systemPrompt\n\n$prompt"
            return JSONObject().put("prompt", combined).toString()
        }

        /** The badge probe's endpoint. Separate constant, because the POST path is not a directory. */
        const val HEALTH_CHECK_URL = "https://ai.alanharhospital.com/health"

        /**
         * The fallback hostname, which is now **none** (PR-014).
         *
         * ## What changed, and why the old reasoning no longer decides
         *
         * PR-003 introduced a one-attempt retry against the Worker's `*.workers.dev` hostname, on the
         * record that the official domain had once answered `/health` with a managed challenge
         * ("Just a moment…", run 49157974459). That was a workaround, and it carried a real cost: a
         * third-party-looking hostname stayed inside the clinical APK, it was printed in the settings
         * sheet, and it was reachable from the case-analyzer path (`GeminiScientificAssistant`).
         *
         * The correct fix was always at the edge — the WAF exception for `/health` and the `/v1` prefix,
         * which `.github/workflows/waf-exception.yml` now applies and `waf-exception.mjs` verifies. This
         * release therefore removes the hostname rather than keeping a second door open: a challenge is
         * **reported** with the exact rule that fixes it, and no clinical request ever leaves for a
         * hostname the hospital does not own.
         *
         * `null` — and asserted by `cf.challenge.never.retries.another.host` in the contract suite.
         */
        val ORIGIN_SAFE_ENDPOINT: String? = null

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
