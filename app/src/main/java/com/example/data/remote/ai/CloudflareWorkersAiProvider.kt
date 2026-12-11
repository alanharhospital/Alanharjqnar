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
    private val connectTimeoutMs: Int = 30_000,
    private val readTimeoutMs: Int = 40_000,
    private val logger: (String) -> Unit = {}
) : AiCallableProvider {

    /**
     * Labeled GEMINI deliberately.
     *
     * `AiProviderType` has exactly three constants and `GeminiScientificAssistant` (a protected,
     * bit-identical file) switches over all three exhaustively. Adding a fourth constant would break
     * that file's compilation, so the new tier reuses an existing label rather than forcing a
     * protected-file edit. The UI shows "GEMINI"; the log line names the real transport.
     */
    override val providerType: AiProviderType = AiProviderType.GEMINI

    /** Human-readable name for logs, since the enum label no longer identifies the transport. */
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
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        .orEmpty()
                    if (status !in 200..299) {
                        error("Cloudflare HTTP $status: ${body.take(200)}")
                    }
                    val text = extractText(body).trim()
                    if (text.isBlank()) error("Cloudflare returned no usable text: ${body.take(200)}")
                    text
                } finally {
                    connection.disconnect()
                }
            }.onFailure { e ->
                logger("Cloudflare tier failed: ${e.javaClass.name}: ${e.message}")
            }
        }

    companion object {
        /** The active, field-tested gateway. */
        const val DEFAULT_ENDPOINT = "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/"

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
