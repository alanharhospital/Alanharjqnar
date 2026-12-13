package com.example.data.repository

import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ResearchArticle
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible client for free external providers (Groq & OpenRouter).
 * Security & transport guarantees:
 * - HTTPS only
 * - 30-second connect/read/write/call timeouts
 * - 2 MB maximum response size cap
 * - Zero logging of API keys, case payloads, or AI responses
 * - Zero hardcoded model names; runtime /models fetch + strict zero-pricing filter for OpenRouter
 */
class OpenAiCompatibleAiProvider(
    override val providerId: AiProviderId,
    private val httpClient: OkHttpClient = buildDefaultClient(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : AiCaseProvider {

    init {
        require(providerId == AiProviderId.GROQ || providerId == AiProviderId.OPENROUTER) {
            "OpenAiCompatibleAiProvider only supports GROQ or OPENROUTER"
        }
        require(providerId.baseUrl.startsWith("https://")) {
            "Only HTTPS endpoints are permitted for AI providers"
        }
    }

    override suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean,
        apiKey: String?,
        modelId: String?
    ): Result<ClinicalCaseAnalysisResult> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey?.trim().orEmpty()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.INVALID_KEY_401_403,
                    shortReasonEn = "${providerId.displayNameEn}: API key missing.",
                    shortReasonAr = "${providerId.displayNameAr}: مفتاح API غير موجود."
                )
            )
        }
        val cleanModel = modelId?.trim().orEmpty()
        if (cleanModel.isEmpty()) {
            return@withContext Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.CONTENT_OR_VALIDATION,
                    shortReasonEn = "${providerId.displayNameEn}: no model selected or fetched.",
                    shortReasonAr = "${providerId.displayNameAr}: لم يتم جلب أو اختيار نموذج متاح."
                )
            )
        }

        val payload = JSONObject()
            .put("model", cleanModel)
            .put("temperature", 0.2)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", ClinicalCasePromptAndParser.buildSystemPrompt(isArabic))
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "content",
                                ClinicalCasePromptAndParser.buildUserCasePrompt(caseInput, evidenceRefs, isArabic)
                            )
                    )
            )

        runCatching {
            val responseBody = executePostJson("${providerId.baseUrl}/chat/completions", cleanKey, payload)
            val contentText = extractAssistantMessageContent(responseBody)
            ClinicalCasePromptAndParser.parseCaseAnalysisJson(
                rawText = contentText,
                providerId = providerId,
                providerLabel = "${providerId.displayNameEn} • $cleanModel"
            )
        }
    }

    suspend fun generateTextCompletion(
        systemPrompt: String,
        userPrompt: String,
        apiKey: String?,
        modelId: String?,
        temperature: Double = 0.25,
        maxTokens: Int = 950
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey?.trim().orEmpty()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.INVALID_KEY_401_403,
                    shortReasonEn = "${providerId.displayNameEn}: API key missing.",
                    shortReasonAr = "${providerId.displayNameAr}: مفتاح API غير موجود."
                )
            )
        }
        val cleanModel = modelId?.trim().orEmpty()
        if (cleanModel.isEmpty()) {
            return@withContext Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.CONTENT_OR_VALIDATION,
                    shortReasonEn = "${providerId.displayNameEn}: no model selected or fetched.",
                    shortReasonAr = "${providerId.displayNameAr}: لم يتم جلب أو اختيار نموذج متاح."
                )
            )
        }

        val payload = JSONObject()
            .put("model", cleanModel)
            .put("temperature", temperature)
            .put("max_tokens", maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )

        runCatching {
            val responseBody = executePostJson("${providerId.baseUrl}/chat/completions", cleanKey, payload)
            extractAssistantMessageContent(responseBody)
        }
    }

    override suspend fun fetchAvailableModels(apiKey: String): Result<List<AiModelOption>> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext Result.failure(
                    AiProviderCallException(
                        providerId = providerId,
                        kind = AiFailureKind.INVALID_KEY_401_403,
                        shortReasonEn = "${providerId.displayNameEn}: API key missing.",
                        shortReasonAr = "${providerId.displayNameAr}: مفتاح API غير موجود."
                    )
                )
            }
            runCatching {
                val body = executeGet("${providerId.baseUrl}/models", cleanKey)
                val parsed = parseModelsCatalog(providerId, body)
                if (parsed.isEmpty()) {
                    throw AiProviderCallException(
                        providerId = providerId,
                        kind = AiFailureKind.CONTENT_OR_VALIDATION,
                        shortReasonEn = "${providerId.displayNameEn}: no eligible free chat models returned by /models.",
                        shortReasonAr = "${providerId.displayNameAr}: لم يُعِد /models نماذج مجانية مؤهلة."
                    )
                }
                parsed
            }
        }

    override suspend fun testConnection(
        apiKey: String?,
        modelId: String?,
        isArabic: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey?.trim().orEmpty()
        val requestedModel = modelId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanKey.isEmpty()) {
            val modelSuffix = requestedModel?.let { " ($it)" } ?: " (no model selected)"
            val modelSuffixAr = requestedModel?.let { " ($it)" } ?: " (لم يُختر نموذج)"
            return@withContext Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.INVALID_KEY_401_403,
                    shortReasonEn = "${providerId.displayNameEn}$modelSuffix: enter and save an API key first.",
                    shortReasonAr = "${providerId.displayNameAr}$modelSuffixAr: أدخل مفتاح API واحفظه أولاً."
                )
            )
        }
        runCatching {
            val targetModel = requestedModel ?: run {
                val fetched = try {
                    fetchAvailableModels(cleanKey).getOrThrow()
                } catch (ex: AiProviderCallException) {
                    throw withTestModelId(ex, "auto")
                }
                pickDeterministicDefaultModel(fetched)?.id
                    ?: throw AiProviderCallException(
                        providerId = providerId,
                        kind = AiFailureKind.CONTENT_OR_VALIDATION,
                        shortReasonEn = "${providerId.displayNameEn} (auto): no free models available.",
                        shortReasonAr = "${providerId.displayNameAr} (auto): لا توجد نماذج مجانية متاحة."
                    )
            }

            // Fixed synthetic probe — never includes user case data
            val payloadJson = buildTestConnectionPayloadJson(targetModel)

            val responseBody = try {
                executePostRawJson("${providerId.baseUrl}/chat/completions", cleanKey, payloadJson)
            } catch (ex: AiProviderCallException) {
                throw withTestModelId(ex, targetModel)
            }
            parseTestConnectionResponse(responseBody, targetModel, isArabic)
        }
    }

    internal fun buildTestConnectionPayloadJson(targetModel: String): String {
        val payloadMap: Map<String, Any?> = mapOf(
            "model" to targetModel,
            "temperature" to 0.0,
            "max_tokens" to TEST_CONNECTION_MAX_TOKENS,
            "messages" to listOf(
                mapOf(
                    "role" to "system",
                    "content" to "Connectivity diagnostic check. Reply with OK only."
                ),
                mapOf(
                    "role" to "user",
                    "content" to "OK"
                )
            )
        )
        return testJsonAdapter.toJson(payloadMap)
    }

    internal fun parseTestConnectionResponse(
        rawJson: String,
        modelId: String,
        isArabic: Boolean
    ): String {
        val root = runCatching {
            if (rawJson.isBlank()) null else testJsonAdapter.fromJson(rawJson)
        }.getOrElse { ex ->
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: malformed provider JSON envelope ($modelId).",
                shortReasonAr = "${providerId.displayNameAr}: استجابة المزود ليست JSON صالحاً ($modelId).",
                cause = ex
            )
        } ?: throw AiProviderCallException(
            providerId = providerId,
            kind = AiFailureKind.CONTENT_OR_VALIDATION,
            shortReasonEn = "${providerId.displayNameEn}: malformed provider JSON envelope ($modelId).",
            shortReasonAr = "${providerId.displayNameAr}: استجابة المزود ليست JSON صالحاً ($modelId)."
        )

        val choices = root["choices"] as? List<*>
        val firstChoice = choices?.firstOrNull() as? Map<*, *>
        val message = firstChoice?.get("message") as? Map<*, *>
        val content = message?.get("content")
        val extracted = when (content) {
            is String -> content
            is List<*> -> buildString {
                for (item in content) {
                    val part = item as? Map<*, *>
                    append((part?.get("text") as? String).orEmpty())
                }
            }
            else -> ""
        }.trim()

        if (extracted.isNotEmpty()) {
            return if (isArabic) {
                "${providerId.displayNameAr} ($modelId): الاتصال ناجح."
            } else {
                "${providerId.displayNameEn} ($modelId): Connection OK."
            }
        }

        val finishReason = (firstChoice?.get("finish_reason") as? String)?.trim().orEmpty()
        val hasReasoning = (message?.get("reasoning") as? String)?.isNotBlank() == true ||
            (message?.get("reasoning_content") as? String)?.isNotBlank() == true

        if (finishReason.equals("length", ignoreCase = true)) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: model $modelId used its token budget before answering (finish_reason=length).",
                shortReasonAr = "${providerId.displayNameAr}: استهلك النموذج $modelId حد الرموز قبل الإجابة (finish_reason=length)."
            )
        }

        val enReason = if (hasReasoning) {
            "${providerId.displayNameEn}: empty completion message ($modelId, reasoning only)."
        } else {
            "${providerId.displayNameEn}: empty completion message ($modelId)."
        }
        val arReason = if (hasReasoning) {
            "${providerId.displayNameAr}: أعاد المزود رسالة فارغة ($modelId، تفكير فقط)."
        } else {
            "${providerId.displayNameAr}: أعاد المزود رسالة فارغة ($modelId)."
        }
        throw AiProviderCallException(
            providerId = providerId,
            kind = AiFailureKind.CONTENT_OR_VALIDATION,
            shortReasonEn = enReason,
            shortReasonAr = arReason
        )
    }

    private fun withTestModelId(ex: AiProviderCallException, modelId: String): AiProviderCallException {
        val reasonEn = if (modelId in ex.shortReasonEn) {
            ex.shortReasonEn
        } else {
            "${ex.shortReasonEn.removeSuffix(".")} ($modelId)."
        }
        val reasonAr = if (modelId in ex.shortReasonAr) {
            ex.shortReasonAr
        } else {
            "${ex.shortReasonAr.removeSuffix(".")} ($modelId)."
        }
        return AiProviderCallException(
            providerId = ex.providerId,
            kind = ex.kind,
            retryAfterSeconds = ex.retryAfterSeconds,
            shortReasonEn = reasonEn,
            shortReasonAr = reasonAr,
            cause = ex.cause ?: ex
        )
    }

    private fun executeGet(url: String, apiKey: String): String {
        require(url.startsWith("https://")) { "HTTPS is required" }
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
        if (providerId == AiProviderId.OPENROUTER) {
            reqBuilder.header("X-Title", "Al-Anhar Scientific Journal")
        }
        return executeCall(reqBuilder.build())
    }

    private fun executePostJson(url: String, apiKey: String, jsonBody: JSONObject): String =
        executePostRawJson(url, apiKey, jsonBody.toString())

    private fun executePostRawJson(url: String, apiKey: String, rawJsonBody: String): String {
        require(url.startsWith("https://")) { "HTTPS is required" }
        val body = rawJsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val reqBuilder = Request.Builder()
            .url(url)
            .post(body)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
        if (providerId == AiProviderId.OPENROUTER) {
            reqBuilder.header("X-Title", "Al-Anhar Scientific Journal")
        }
        return executeCall(reqBuilder.build())
    }

    private fun executeCall(request: Request): String {
        val response: Response = try {
            httpClient.newCall(request).execute()
        } catch (e: SocketTimeoutException) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.TIMEOUT,
                shortReasonEn = "${providerId.displayNameEn}: request timed out (30s).",
                shortReasonAr = "${providerId.displayNameAr}: انتهت مهلة الطلب (30 ثانية).",
                cause = e
            )
        } catch (e: InterruptedIOException) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.TIMEOUT,
                shortReasonEn = "${providerId.displayNameEn}: request timed out (30s).",
                shortReasonAr = "${providerId.displayNameAr}: انتهت مهلة الطلب (30 ثانية).",
                cause = e
            )
        } catch (e: UnknownHostException) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.NETWORK,
                shortReasonEn = "${providerId.displayNameEn}: network unavailable.",
                shortReasonAr = "${providerId.displayNameAr}: تعذر الاتصال بالشبكة.",
                cause = e
            )
        } catch (e: ConnectException) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.NETWORK,
                shortReasonEn = "${providerId.displayNameEn}: connection failed.",
                shortReasonAr = "${providerId.displayNameAr}: فشل الاتصال بالخادم.",
                cause = e
            )
        } catch (e: IOException) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.NETWORK,
                shortReasonEn = "${providerId.displayNameEn}: network I/O error.",
                shortReasonAr = "${providerId.displayNameAr}: خطأ في اتصال الشبكة.",
                cause = e
            )
        }

        return response.use { resp ->
            val code = resp.code
            if (!resp.isSuccessful) {
                val retryAfterSec = if (code == 429) parseRetryAfterSeconds(resp.header("Retry-After"), clockMillis()) else null
                throw mapHttpError(code, retryAfterSec)
            }
            readBodyCapped(resp)
        }
    }

    private fun mapHttpError(code: Int, retryAfterSec: Long?): AiProviderCallException {
        return when (code) {
            429 -> AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.RATE_LIMIT_429,
                retryAfterSeconds = retryAfterSec,
                shortReasonEn = "${providerId.displayNameEn}: rate limit/quota reached (429).",
                shortReasonAr = "${providerId.displayNameAr}: تم بلوغ حد الاستخدام المجاني (429)."
            )
            in 500..599 -> AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.SERVER_5XX,
                shortReasonEn = "${providerId.displayNameEn}: server error ($code).",
                shortReasonAr = "${providerId.displayNameAr}: خطأ في الخادم ($code)."
            )
            401, 403 -> AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.INVALID_KEY_401_403,
                shortReasonEn = "${providerId.displayNameEn}: invalid or unauthorized API key ($code).",
                shortReasonAr = "${providerId.displayNameAr}: مفتاح API غير صالح أو غير مصرح به ($code)."
            )
            400, 404, 422 -> AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.BAD_REQUEST_400,
                shortReasonEn = "${providerId.displayNameEn}: request rejected ($code).",
                shortReasonAr = "${providerId.displayNameAr}: رفض الخادم الطلب ($code)."
            )
            else -> AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: unexpected HTTP $code.",
                shortReasonAr = "${providerId.displayNameAr}: استجابة HTTP غير متوقعة ($code)."
            )
        }
    }

    private fun readBodyCapped(resp: Response): String {
        val body = resp.body ?: throw AiProviderCallException(
            providerId = providerId,
            kind = AiFailureKind.CONTENT_OR_VALIDATION,
            shortReasonEn = "${providerId.displayNameEn}: empty response body.",
            shortReasonAr = "${providerId.displayNameAr}: جسم الاستجابة فارغ."
        )
        val contentLength = body.contentLength()
        if (contentLength > MAX_RESPONSE_BYTES) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: response exceeded 2 MB safety cap.",
                shortReasonAr = "${providerId.displayNameAr}: تجاوزت الاستجابة حد 2 ميجابايت."
            )
        }
        val stream = body.byteStream()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_RESPONSE_BYTES) {
                throw AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.CONTENT_OR_VALIDATION,
                    shortReasonEn = "${providerId.displayNameEn}: response exceeded 2 MB safety cap.",
                    shortReasonAr = "${providerId.displayNameAr}: تجاوزت الاستجابة حد 2 ميجابايت."
                )
            }
            out.write(buffer, 0, read)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun extractAssistantMessageContent(rawJson: String): String {
        val root = runCatching { JSONObject(rawJson) }.getOrElse { ex ->
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: malformed provider JSON envelope.",
                shortReasonAr = "${providerId.displayNameAr}: استجابة المزود ليست JSON صالحاً.",
                cause = ex
            )
        }
        val choices = root.optJSONArray("choices")
        val firstChoice = choices?.optJSONObject(0)
        val message = firstChoice?.optJSONObject("message")
        val content = message?.opt("content")
        val extracted = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i)
                    append(part?.optString("text").orEmpty())
                }
            }
            else -> ""
        }.trim()
        if (extracted.isEmpty()) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: empty completion message.",
                shortReasonAr = "${providerId.displayNameAr}: أعاد المزود رسالة فارغة."
            )
        }
        return extracted
    }

    companion object {
        /**
         * The transport ceiling: 20 s.
         *
         * Must stay **below** the analyzer's per-tier ceiling
         * ([com.example.data.repository.AiCaseTierPlan.Budget.TIER_TIMEOUT_MS], 25 s). At 30 s this was
         * above it, so the coroutine cancelled at 25 s and every slow-but-healthy generation was
         * recorded as a timeout — audit finding #3, one layer below where it was noticed.
         */
        const val TIMEOUT_SECONDS = com.example.data.repository.AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS / 1000L
        const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L
        // Reasoning models spend tokens before content
        private const val TEST_CONNECTION_MAX_TOKENS = 512

        private val testMoshi: Moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        private val testJsonAdapter = testMoshi.adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )

        fun buildDefaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        fun parseRetryAfterSeconds(headerValue: String?, nowMillis: Long): Long? {
            val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            trimmed.toLongOrNull()?.let { sec ->
                return sec.coerceAtLeast(1L)
            }
            return runCatching {
                val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                val date = fmt.parse(trimmed) ?: return@runCatching null
                val deltaSec = ((date.time - nowMillis + 999L) / 1000L)
                deltaSec.coerceAtLeast(1L)
            }.getOrNull()
        }

        fun parseModelsCatalog(providerId: AiProviderId, rawJson: String): List<AiModelOption> {
            val root = JSONObject(rawJson)
            val data = root.optJSONArray("data") ?: return emptyList()
            val results = mutableListOf<AiModelOption>()
            val seen = HashSet<String>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                if (id.isEmpty() || !seen.add(id)) continue

                if (item.has("active") && !item.optBoolean("active", true)) continue

                if (providerId == AiProviderId.OPENROUTER) {
                    val pricing = item.optJSONObject("pricing") ?: continue
                    val promptPrice = parseZeroSafePrice(pricing.opt("prompt"))
                    val completionPrice = parseZeroSafePrice(pricing.opt("completion"))
                    if (promptPrice == null || completionPrice == null) continue
                    if (promptPrice != 0.0 || completionPrice != 0.0) continue
                }

                val name = item.optString("name").trim().ifBlank { id }
                results.add(
                    AiModelOption(
                        id = id,
                        displayName = name,
                        isFreeVerified = true
                    )
                )
            }
            return results.sortedBy { it.id.lowercase(Locale.US) }
        }

        private fun parseZeroSafePrice(raw: Any?): Double? {
            val str = when (raw) {
                is Number -> raw.toDouble().toString()
                is String -> raw.trim()
                else -> return null
            }
            if (str.isEmpty()) return null
            val num = str.toDoubleOrNull() ?: return null
            if (num.isNaN() || num.isInfinite() || num < 0.0) return null
            return num
        }

        fun pickDeterministicDefaultModel(models: List<AiModelOption>): AiModelOption? {
            if (models.isEmpty()) return null
            val nonAudio = models.filterNot {
                val lower = it.id.lowercase(Locale.US)
                "whisper" in lower || "tts" in lower || "guard" in lower || "embed" in lower
            }
            val pool = nonAudio.ifEmpty { models }
            return pool.sortedBy { it.id.lowercase(Locale.US) }.firstOrNull()
        }
    }
}
