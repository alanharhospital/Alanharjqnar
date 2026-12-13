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
    private val logger: (String) -> Unit = {}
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

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        withContext(Dispatchers.IO) {
            if (prompt.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Cloudflare: empty prompt."))
            }
            runCatching {
                // One field, as specified by the gateway contract. The system contract is folded into
                // the prompt rather than sent separately: the Worker reads `prompt` only.
                val combined = if (systemPrompt.isNullOrBlank()) prompt else "$systemPrompt\n\n$prompt"
                val payload = JSONObject().put("prompt", combined).toString()

                val connection = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    doOutput = true
                    // charset=utf-8 is explicit: the prompt body is Arabic, and a gateway that
                    // defaults to latin-1 mangles the question before the model ever sees it.
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    // UTF-8 on both directions, stated explicitly rather than left to the platform
                    // default, because an Arabic prompt or answer is the common case here.
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        .orEmpty()
                    if (status !in 200..299) {
                        error("Cloudflare HTTP $status: ${body.take(200)}")
                    }
                    // A 200 that is not an answer is the subtlest failure in this layer, and its old
                    // message ("returned no usable text") sent the reader to the network.
                    //
                    // The real cause is almost always a *content-type* mismatch: `GET /` on the
                    // gateway content-negotiates, and a caller that omits `Accept` gets the status
                    // JSON or — if it explicitly asks for HTML — the simulator page. Either way the
                    // transport succeeded and the body is simply not a completion. Naming that
                    // distinction here is what turns "check the connection" into an actionable line.
                    val text = extractText(body).trim()
                    if (text.isBlank()) {
                        val looksLikeHtml = body.trimStart().startsWith("<")
                        val cause = if (looksLikeHtml) {
                            "the endpoint answered with HTML (the simulator page), not a completion — " +
                                "check that the URL points at POST / with Accept: application/json"
                        } else {
                            "the endpoint answered but no completion field (response/choices/result) " +
                                "was present — the envelope is not one this client understands"
                        }
                        error("Cloudflare returned no usable text: $cause. Body: ${body.take(200)}")
                    }
                    text
                } finally {
                    connection.disconnect()
                }
            }.onSuccess {
                lastError = null
                lastFailure = null
            }.onFailure { e ->
                // Surfaced, not swallowed. The generic "no provider reachable" line made a field
                // failure impossible to act on: this string reaches Section 2 of the answer.
                lastError = "Cloudflare Error: ${describe(e)}"
                lastFailure = e
                logger("Cloudflare tier failed: ${describe(e)}")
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
         * Kept only so the fallback can be named in a log line; it is **not** called. The two hostnames
         * front the same Cloudflare script, so there is nothing to fail over *to*: retrying there would
         * double the wait for the same answer, and the 8 s tier ceiling leaves no room for that.
         */
        const val LEGACY_WORKERS_DEV_HOST = "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev"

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
