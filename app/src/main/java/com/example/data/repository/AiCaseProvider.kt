package com.example.data.repository

import com.example.data.remote.ai.CloudflareWorkersAiProvider
import com.example.data.remote.ai.ConsultLanguage
import com.example.data.remote.ai.LanguageMirror
import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.ResearchArticle
import org.json.JSONArray
import org.json.JSONObject

interface AiCaseProvider {
    val providerId: AiProviderId

    suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean,
        apiKey: String? = null,
        modelId: String? = null
    ): Result<ClinicalCaseAnalysisResult>

    suspend fun fetchAvailableModels(apiKey: String): Result<List<AiModelOption>>

    suspend fun testConnection(
        apiKey: String?,
        modelId: String?,
        isArabic: Boolean
    ): Result<String>
}

object ClinicalCasePromptAndParser {

    fun buildSystemPrompt(isArabic: Boolean): String {
        // The same rule the assistant obeys, so one product cannot answer in two languages. The
        // wording is quoted from LanguageMirror rather than restated: two Arabic sentences that say
        // the same thing drift apart the first time one is proofread.
        val langNote = LanguageMirror.directive(
            if (isArabic) ConsultLanguage.ARABIC else ConsultLanguage.ENGLISH
        )
        return """
            You are AL-ANHAR CLINICAL INTELLIGENCE, an evidence-based clinical knowledge-support assistant.
            MANDATORY CLINICAL SAFETY & ACCURACY RULES:
            1. This is educational clinical knowledge support ONLY. Never give a final or autonomous diagnosis.
            2. Never prescribe drugs, dosages, or individual ventilator orders/settings.
            3. Never invent or assume missing measurements, vitals, ABGs, or lab values.
            4. If available data is insufficient, explicitly mark the impression as preliminary/unconfirmed and list all missing items classified as ESSENTIAL, IMPORTANT, or OPTIONAL with why each matters.
            5. Clearly separate Established Medical Evidence, Published Guidelines, Research Findings, AI Educational Interpretation, and Missing Information.
            6. Only cite traceable references from the verified list provided or well-established major society guidelines (never fabricate DOIs/PMIDs or invent references).
            7. $langNote
            8. Respond ONLY with a valid raw JSON object (no markdown fences, no commentary) matching this exact schema:
            {
              "identifiedTopic": "string",
              "availableInformationSummary": "string",
              "establishedMedicalEvidence": "string",
              "publishedGuidelinesSummary": "string",
              "researchFindingsSummary": "string",
              "aiEducationalInterpretation": "string",
              "missingInformation": [{"fieldName": "string", "priority": "ESSENTIAL|IMPORTANT|OPTIONAL", "whyItMatters": "string"}],
              "assessmentChecklist": ["string"],
              "differentialDiagnoses": [{
                "conditionName": "string",
                "definition": "string",
                "supportingFeatures": ["string"],
                "featuresArguingAgainst": ["string"],
                "diagnosticCriteria": "string",
                "evaluationInvestigations": ["string"],
                "supportingReferences": ["string"]
              }],
              "relevantInvestigations": ["string"],
              "traceableReferences": ["string"]
            }
        """.trimIndent()
    }

    fun buildUserCasePrompt(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): String {
        val refContext = evidenceRefs.take(6).joinToString("\n") {
            "- ${it.title} (${it.journal}, ${it.publicationDate}) [DOI: ${it.doi.ifBlank { "N/A" }}, PMID: ${it.pmid.ifBlank { "N/A" }}]"
        }.ifBlank { "No external studies attached yet; cite only verified standard guidelines by exact society and year." }

        return """
            DE-IDENTIFIED CASE DATA ENTERED BY CLINICIAN:
            ${caseInput.buildDeidentifiedSummaryText(isArabic)}

            VERIFIED INDEXED STUDIES RETRIEVED FOR THIS CASE:
            $refContext
        """.trimIndent()
    }

    fun parseCaseAnalysisJson(
        rawText: String,
        providerId: AiProviderId,
        providerLabel: String
    ): ClinicalCaseAnalysisResult {
        val cleaned = stripMarkdownJsonFence(rawText)
        val json = runCatching { JSONObject(cleaned) }.getOrElse { ex ->
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: response was not valid JSON.",
                shortReasonAr = "${providerId.displayNameAr}: الاستجابة لم تكن بصيغة JSON صالحة.",
                cause = ex
            )
        }

        val identifiedTopic = json.optString("identifiedTopic").trim()
        val interpretation = json.optString("aiEducationalInterpretation").trim()
        val availableSummary = json.optString("availableInformationSummary").trim()
        if (identifiedTopic.isEmpty() && interpretation.isEmpty() && availableSummary.isEmpty()) {
            throw AiProviderCallException(
                providerId = providerId,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "${providerId.displayNameEn}: empty clinical analysis payload.",
                shortReasonAr = "${providerId.displayNameAr}: أعاد المزوّد نتيجة تحليل فارغة."
            )
        }

        val missingArr = json.optJSONArray("missingInformation")
        val missingItems = mutableListOf<MissingInfoItem>()
        if (missingArr != null) {
            for (i in 0 until missingArr.length()) {
                val o = missingArr.optJSONObject(i) ?: continue
                val pri = enumValues<MissingPriority>()
                    .firstOrNull { it.name.equals(o.optString("priority"), ignoreCase = true) }
                    ?: MissingPriority.IMPORTANT
                missingItems.add(
                    MissingInfoItem(
                        fieldName = o.optString("fieldName"),
                        priority = pri,
                        whyItMatters = o.optString("whyItMatters")
                    )
                )
            }
        }

        val diffArr = json.optJSONArray("differentialDiagnoses")
        val diffs = mutableListOf<DifferentialDiagnosisItem>()
        if (diffArr != null) {
            for (i in 0 until diffArr.length()) {
                val o = diffArr.optJSONObject(i) ?: continue
                diffs.add(
                    DifferentialDiagnosisItem(
                        conditionName = o.optString("conditionName"),
                        definition = o.optString("definition"),
                        supportingFeatures = jsonArrayToList(o.optJSONArray("supportingFeatures")),
                        featuresArguingAgainst = jsonArrayToList(o.optJSONArray("featuresArguingAgainst")),
                        diagnosticCriteria = o.optString("diagnosticCriteria"),
                        evaluationInvestigations = jsonArrayToList(o.optJSONArray("evaluationInvestigations")),
                        supportingReferences = jsonArrayToList(o.optJSONArray("supportingReferences"))
                    )
                )
            }
        }

        return ClinicalCaseAnalysisResult(
            identifiedTopic = identifiedTopic.ifBlank { "Clinical Case Evaluation" },
            availableInformationSummary = availableSummary,
            establishedMedicalEvidence = json.optString("establishedMedicalEvidence"),
            publishedGuidelinesSummary = json.optString("publishedGuidelinesSummary"),
            researchFindingsSummary = json.optString("researchFindingsSummary"),
            aiEducationalInterpretation = interpretation,
            missingInformation = missingItems,
            assessmentChecklist = jsonArrayToList(json.optJSONArray("assessmentChecklist")),
            differentialDiagnoses = diffs,
            relevantInvestigations = jsonArrayToList(json.optJSONArray("relevantInvestigations")),
            traceableReferences = jsonArrayToList(json.optJSONArray("traceableReferences")),
            providerLabel = providerLabel
        )
    }

    private fun stripMarkdownJsonFence(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            val withoutStart = trimmed.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .trimStart()
            val endFence = withoutStart.lastIndexOf("```")
            if (endFence >= 0) {
                return withoutStart.substring(0, endFence).trim()
            }
        }
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }
}

/**
 * Compatibility adapter wrapping GeminiScientificAssistant without changing its behavior.
 */
class GeminiCaseProvider(
    private val assistant: GeminiScientificAssistant,
    private val geminiModelLabel: String = DEFAULT_GEMINI_MODEL_LABEL
) : AiCaseProvider {

    override val providerId: AiProviderId = AiProviderId.GEMINI

    override suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean,
        apiKey: String?,
        modelId: String?
    ): Result<ClinicalCaseAnalysisResult> {
        val res = assistant.analyzeClinicalCase(caseInput, evidenceRefs, isArabic)
        return res.fold(
            onSuccess = { analysis ->
                Result.success(analysis.copy(providerLabel = "Gemini ($geminiModelLabel)"))
            },
            onFailure = { err ->
                Result.failure(mapGeminiThrowable(err))
            }
        )
    }

    override suspend fun fetchAvailableModels(apiKey: String): Result<List<AiModelOption>> {
        return Result.success(
            listOf(AiModelOption(id = geminiModelLabel, displayName = geminiModelLabel, isFreeVerified = true))
        )
    }

    override suspend fun testConnection(
        apiKey: String?,
        modelId: String?,
        isArabic: Boolean
    ): Result<String> {
        val syntheticProbeArticle = ResearchArticle(
            articleKey = "synthetic_health_check",
            title = "Synthetic Connectivity Probe",
            authors = "Al-Anhar Journal System Check",
            journal = "Connectivity Test",
            publicationDate = "2026-01-01",
            abstractText = "System diagnostic probe containing zero patient data.",
            sourceDatabase = "System"
        )
        return assistant.discussResearchPaper(
            article = syntheticProbeArticle,
            history = emptyList(),
            userQuestion = "Reply with OK only.",
            isArabic = false
        ).fold(
            onSuccess = {
                Result.success(
                    if (isArabic) "Gemini ($geminiModelLabel): الاتصال يعمل بنجاح." else "Gemini ($geminiModelLabel): Connection OK."
                )
            },
            onFailure = { err -> Result.failure(mapGeminiThrowable(err)) }
        )
    }

    private fun mapGeminiThrowable(err: Throwable): AiProviderCallException {
        if (err is AiProviderCallException) return err
        val msg = generateSequence(err) { it.cause }
            .joinToString(" ") { it.message.orEmpty() }
            .lowercase()

        if ("http 400" in msg || "bad request" in msg || "invalid argument" in msg || "400" in msg && "invalid" in msg) {
            return AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.BAD_REQUEST_400,
                shortReasonEn = "Gemini: invalid request (400).",
                shortReasonAr = "Gemini: طلب غير صالح (400).",
                cause = err
            )
        }
        return when (ClinicalErrorMapper.classify(err)) {
            ClinicalErrorMapper.ErrorCategory.QUOTA_RATE_LIMIT -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.RATE_LIMIT_429,
                retryAfterSeconds = 60L,
                shortReasonEn = "Gemini: free limit reached (429).",
                shortReasonAr = "Gemini: تم الوصول إلى الحد المجاني (429).",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.SERVER_ERROR -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.SERVER_5XX,
                shortReasonEn = "Gemini: temporary server error (5xx).",
                shortReasonAr = "Gemini: خطأ مؤقت في الخادم (5xx).",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.LOCAL_TIMEOUT -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.TIMEOUT,
                shortReasonEn = "Gemini: request timed out.",
                shortReasonAr = "Gemini: انتهت مهلة الطلب.",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.NETWORK -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.NETWORK,
                shortReasonEn = "Gemini: network error or timeout.",
                shortReasonAr = "Gemini: خطأ في الشبكة أو انتهت المهلة.",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.APP_CHECK -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.APP_CHECK,
                shortReasonEn = "Gemini: App Check verification failed.",
                shortReasonAr = "Gemini: فشل تحقق App Check.",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.PERMISSION_AUTH -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.INVALID_KEY_401_403,
                shortReasonEn = "Gemini: authentication/access denied.",
                shortReasonAr = "Gemini: تم رفض المصادقة أو الوصول.",
                cause = err
            )
            ClinicalErrorMapper.ErrorCategory.UNKNOWN -> AiProviderCallException(
                providerId = AiProviderId.GEMINI,
                kind = AiFailureKind.CONTENT_OR_VALIDATION,
                shortReasonEn = "Gemini: content or response validation error.",
                shortReasonAr = "Gemini: خطأ في المحتوى أو التحقق من الاستجابة.",
                cause = err
            )
        }
    }

    companion object {
        const val DEFAULT_GEMINI_MODEL_LABEL = "gemini-3.8-flash"
    }
}

/**
 * Cloudflare Workers AI as a first-class, keyless provider for the Case Analyzer and the settings list.
 *
 * ## Why it builds its own request
 *
 * An earlier version delegated to `GeminiScientificAssistant.analyzeClinicalCase`, which runs the whole
 * cascade — Gemini first. Selecting "Cloudflare" in settings would then still have tried Gemini first,
 * so the switch would have been a label rather than a choice. This class therefore talks to the gateway
 * directly and lets the orchestrator do the failing over: Cloudflare is primary, and Gemini/Groq/
 * OpenRouter are the providers it fails over *to*. That is the only arrangement in which "activate as
 * primary" means what it says.
 *
 * It reuses [ClinicalCasePromptAndParser] for the prompt and the parse, so the analyzer's schema and
 * safety contract are the same ones every other provider gets.
 *
 * No API key, no consent, no model choice: it is the hospital's own endpoint.
 */
class CloudflareWorkersAiCaseProvider(
    /**
     * Its own transport instance, so a connection test and a live analysis cannot read each other's
     * failure state — [CloudflareWorkersAiProvider.lastError] is per-instance and per-call.
     */
    private val transport: CloudflareWorkersAiProvider = CloudflareWorkersAiProvider()
) : AiCaseProvider {

    override val providerId: AiProviderId = AiProviderId.CLOUDFLARE

    override suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean,
        apiKey: String?,
        modelId: String?
    ): Result<ClinicalCaseAnalysisResult> {
        val systemPrompt = ClinicalCasePromptAndParser.buildSystemPrompt(isArabic)
        val userPrompt = ClinicalCasePromptAndParser.buildUserCasePrompt(caseInput, evidenceRefs, isArabic)
        return transport.generate(prompt = userPrompt, systemPrompt = systemPrompt).mapCatching { raw ->
            ClinicalCasePromptAndParser.parseCaseAnalysisJson(
                rawText = raw,
                providerId = AiProviderId.CLOUDFLARE,
                providerLabel = PROVIDER_LABEL
            ).copy(providerLabel = PROVIDER_LABEL)
        }
    }

    override suspend fun fetchAvailableModels(apiKey: String): Result<List<AiModelOption>> =
        // A Worker exposes one model behind one endpoint; there is nothing to enumerate, and asking
        // would be a round trip that can only fail. The label is what the settings row shows.
        Result.success(
            listOf(AiModelOption(id = CLOUDFLARE_MODEL_LABEL, displayName = CLOUDFLARE_MODEL_LABEL))
        )

    /**
     * Presses the same button the assistant presses: one real completion through the gateway.
     *
     * A cheaper probe (HTTP 200 on a HEAD, or a fixed string) would go green while the gateway was
     * returning an error envelope, which is exactly the failure this button exists to catch. The
     * transport already rejects a 200 whose body yields no usable text and records why in
     * [CloudflareWorkersAiProvider.lastFailure], so a failure here is the gateway's own words.
     */
    override suspend fun testConnection(
        apiKey: String?,
        modelId: String?,
        isArabic: Boolean
    ): Result<String> =
        transport.generate(prompt = "Reply with the single word: ready").fold(
            onSuccess = {
                Result.success(
                    if (isArabic) "متصل — البوابة ردّت فعلياً من Llama 3.3 70B"
                    else "Connected — the gateway returned a live completion from Llama 3.3 70B"
                )
            },
            onFailure = { _ ->
                // `lastFailure` is the raw cause and is cleared on success, so a recovered gateway
                // reports recovered instead of replaying an old outage.
                Result.failure(transport.lastFailure ?: IllegalStateException(transport.lastError))
            }
        )

    companion object {
        /** Shown in the settings row; the Worker serves one model, so there is nothing to choose. */
        const val CLOUDFLARE_MODEL_LABEL = "Llama 3.3 70B (Workers AI)"

        /** The name that ends up on the analysis card. */
        const val PROVIDER_LABEL = "Cloudflare Workers AI (Llama 3.3 70B)"

        /**
         * How long the orchestrator must let one attempt run.
         *
         * Equal to the transport's read timeout, not a guess: the orchestrator cancels the coroutine
         * when its own ceiling expires, so a ceiling below the read timeout reports a timeout for a
         * request that was still streaming — the exact symptom that made the analyzer look offline
         * while the gateway was healthy.
         */
        val TIER_TIMEOUT_MS: Long = CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS.toLong()
    }
}
