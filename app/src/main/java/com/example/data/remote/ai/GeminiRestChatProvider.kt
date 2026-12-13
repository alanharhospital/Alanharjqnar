package com.example.data.remote.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini `generateContent` tier — the primary agent of the dual cascade.
 *
 * REST over `HttpURLConnection` rather than the Firebase AI SDK: the SDK is gate-protected inside
 * `GeminiScientificAssistant.kt`, and this tier needs its own timeouts and its own key so the two
 * providers can fail independently. No Gradle dependency is added; `org.json` ships with Android.
 *
 * Timeouts follow the production spec: 8 s to connect, 18 s to read. A generation that outlives
 * those bounds is abandoned rather than allowed to hold the ward tablet.
 */
class GeminiRestChatProvider(
    private val keyProvider: () -> String?,
    private val modelId: String = DEFAULT_MODEL,
    private val endpoint: String = DEFAULT_ENDPOINT,
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS
) : AiCallableProvider {

    override val providerType: AiProviderType = AiProviderType.GEMINI

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        withContext(Dispatchers.IO) {
            val key = keyProvider()?.trim().orEmpty()
            if (key.isEmpty()) {
                // Not an error to surface: the engine advances to Groq, then to the offline vault.
                return@withContext Result.failure(IllegalStateException("Gemini: no key available."))
            }
            runCatching {
                val payload = buildPayload(prompt, systemPrompt)
                val connection = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    // Spec-pinned header name; the key never appears in a URL or a log line.
                    setRequestProperty("X-goog-api-key", key)
                }
                try {
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        .orEmpty()
                    if (status !in 200..299) {
                        error("Gemini HTTP $status: ${body.take(180)}")
                    }
                    parseContent(body).also {
                        if (it.isBlank()) error("Gemini returned an empty candidate.")
                    }
                } finally {
                    runCatching { connection.disconnect() }
                }
            }
        }

    /** Exposed for the contract test: the request shape must not drift silently. */
    fun buildPayload(prompt: String, systemPrompt: String?): String {
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        )
        val root = JSONObject().put("contents", contents)
        if (!systemPrompt.isNullOrBlank()) {
            root.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
        }
        // Low temperature: this surface answers from a supplied envelope, it does not brainstorm.
        root.put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 900))
        return root.toString()
    }

    /**
     * `candidates[0].content.parts[*].text`, concatenated.
     *
     * Gemini can return several parts, and can return a candidate with no `content` at all when a
     * safety filter fires. Both are handled without throwing: an empty string makes the engine treat
     * the tier as failed and fall through.
     */
    fun parseContent(rawJson: String): String {
        if (rawJson.isBlank()) return ""
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ""
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val text = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (text.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(text.trim())
            }
        }
        return sb.toString().trim()
    }

    /** True when a response was blocked by a safety filter rather than being an ordinary failure. */
    fun isSafetyBlocked(rawJson: String): Boolean {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return false
        val reason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        return reason.isNotBlank()
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-flash-lite-latest"
        const val DEFAULT_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 18_000
    }
}
