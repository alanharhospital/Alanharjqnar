package com.example.data.remote.ai

import com.example.domain.model.AiProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Groq chat-completions tier for the bedside assistant.
 *
 * Uses `HttpURLConnection` and `org.json` only — both are on the platform, so this adds no Gradle
 * dependency and no APK weight. The key is read from [keyProvider] on every call, never captured at
 * construction, so a key saved in the admin sheet takes effect without recreating the provider and
 * a revoked key stops being sent immediately.
 *
 * Everything is bounded: 30 s to connect, 35 s to read, one attempt, no retry loop. A retry belongs to
 * the failover engine above this class, not inside it.
 *
 * ## Why 8 s was wrong
 *
 * Both budgets were 8 s, which is below what a Groq completion needs on a congested Yemeni 4G link:
 * the socket gave up mid-generation and the cascade reported the failure as a dead tier. The cascade's
 * own ceiling (see `HospitalAssistantGateway.FALLBACK_CEILING_MS`) is what stops a hung tier — a
 * transport timeout is the wrong tool for that job, because it cannot tell "slow" from "gone".
 */
class GroqChatProvider(
    private val keyProvider: () -> String?,
    private val modelId: String = DEFAULT_MODEL,
    private val endpoint: String = "${AiProviderId.GROQ.baseUrl}/chat/completions",
    private val connectTimeoutMs: Int = 30_000,
    private val readTimeoutMs: Int = 35_000
) : AiCallableProvider {

    override val providerType: AiProviderType = AiProviderType.GROQ

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        withContext(Dispatchers.IO) {
            val key = keyProvider()?.trim().orEmpty()
            if (key.isEmpty()) {
                // Not an error worth surfacing: the engine moves to the next tier, and the last
                // tier is offline and always works.
                return@withContext Result.failure(IllegalStateException("Groq: no key available."))
            }
            runCatching {
                val payload = buildPayload(prompt, systemPrompt)
                val connection = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        .orEmpty()
                    if (status !in 200..299) {
                        error("Groq HTTP $status: ${body.take(180)}")
                    }
                    parseContent(body).also {
                        if (it.isBlank()) error("Groq returned an empty completion.")
                    }
                } finally {
                    runCatching { connection.disconnect() }
                }
            }
        }

    /** Exposed for the offline contract test: the payload shape must not drift silently. */
    fun buildPayload(prompt: String, systemPrompt: String?): String {
        val messages = JSONArray()
        if (!systemPrompt.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        return JSONObject()
            .put("model", modelId)
            .put("temperature", 0.1)
            .put("max_tokens", 900)
            .put("messages", messages)
            .toString()
    }

    /** Same JSON an OpenAI-compatible endpoint expects; kept as data for the contract test. */
    private fun payloadMap(prompt: String, systemPrompt: String?): Map<String, Any?> {
        val messages = buildList {
            if (!systemPrompt.isNullOrBlank()) add(mapOf("role" to "system", "content" to systemPrompt))
            add(mapOf("role" to "user", "content" to prompt))
        }
        return mapOf(
            "model" to modelId,
            "temperature" to 0.1,
            "max_tokens" to 900,
            "messages" to messages
        )
    }

    /** Extracts `choices[0].message.content`; tolerant of a missing field rather than throwing. */
    fun parseContent(rawJson: String): String {
        if (rawJson.isBlank()) return ""
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ""
        val choices = root.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""
        val message = choices.optJSONObject(0)?.optJSONObject("message") ?: return ""
        return message.optString("content").trim()
    }

    companion object {
        /** Stable free-tier model. Changing it is a one-line edit, not a dependency change. */
        const val DEFAULT_MODEL = "llama-3.3-70b-versatile"
    }
}

/**
 * Gemini tier for the assistant, delegating to the already-shipped Firebase AI client.
 *
 * It adapts the case-analysis surface rather than adding a new endpoint: one code path to the model
 * means one place where an outage, a quota error or a safety block can be handled.
 */
class GeminiAssistantCallableProvider(
    private val ask: suspend (String, String?) -> Result<String>
) : AiCallableProvider {

    override val providerType: AiProviderType = AiProviderType.GEMINI

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        runCatching { ask(prompt, systemPrompt).getOrThrow() }
}
