package com.example.data.repository

import android.util.Log
import com.example.core.security.AiKeyVault
import com.example.core.security.SharedPreferencesAiProviderStore
import com.example.data.remote.ai.AiCallableProvider
import com.example.data.remote.ai.AiFailoverEngine
import com.example.data.remote.ai.AiProviderType
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.DiagnosisKnowledgeReport
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.EvidenceComparisonResult
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.PaperAiAnalysis
import com.example.domain.model.PaperDiscussionMessage
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SafetyAlertLevel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiSciAssistant"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val GEMINI_TIMEOUT_MS = 12_000L
private const val SECONDARY_TIMEOUT_MS = 12_000L

data class SecondaryAiEndpointConfig(
    val providerId: AiProviderId,
    val apiKey: String,
    val modelId: String
)

class GeminiScientificAssistant(
    private val secondaryConfigLookup: (() -> SecondaryAiEndpointConfig?)? = null,
    private val secondaryHttpClient: OkHttpClient = buildSecondaryHttpClient()
) {

    // 1. Structured 10-Point Research Paper Analysis Schema
    private val paperSchema = Schema.obj(
        properties = mapOf(
            "researchObjective" to Schema.string(description = "Primary research objective stated in the paper"),
            "background" to Schema.string(description = "Scientific and clinical background reported"),
            "studyDesign" to Schema.string(description = "Study design (e.g., RCT, Cohort, Meta-analysis)"),
            "methodology" to Schema.string(description = "Methods and interventions studied"),
            "studyPopulation" to Schema.string(description = "Population, sample size, or setting if reported; state Not reported in abstract if absent"),
            "mainFindings" to Schema.string(description = "Key results and measurements actually reported"),
            "statisticalAnalysis" to Schema.string(description = "Statistical methods or metrics reported, or state Not detailed in abstract"),
            "clinicalImplications" to Schema.string(description = "Educational interpretation of clinical relevance without issuing treatment orders"),
            "studyLimitations" to Schema.string(description = "Limitations noted or inherent to abstract-only review"),
            "conclusions" to Schema.string(description = "Conclusions reported by the authors"),
            "respiratoryParametersExtracted" to Schema.array(
                items = Schema.string(),
                description = "Respiratory/ICU parameters found (e.g. PaO2/FiO2, PEEP, Tidal Volume, Ventilator settings, Respiratory Mechanics, ICU LOS, Mortality)"
            ),
            "publishedVsAiDistinction" to Schema.string(description = "Clear statement distinguishing source-reported findings from AI educational interpretation")
        )
    )

    private val paperModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = paperSchema
            }
        )
    }

    // 2. Structured Clinical Case Analyzer + Missing Information + Differential Schema
    private val caseSchema = Schema.obj(
        properties = mapOf(
            "identifiedTopic" to Schema.string(description = "Primary respiratory or critical care topic identified"),
            "availableInformationSummary" to Schema.string(description = "Structured summary strictly of the information provided by the clinician; never invent missing measurements"),
            "establishedMedicalEvidence" to Schema.string(description = "A. Established medical textbook/consensus evidence relevant to this presentation"),
            "publishedGuidelinesSummary" to Schema.string(description = "B. Summary of relevant published international guidelines (ATS/ERS/SCCM/ESICM/GOLD/GINA)"),
            "researchFindingsSummary" to Schema.string(description = "C. Findings from the provided indexed research references"),
            "aiEducationalInterpretation" to Schema.string(description = "D. AI-generated educational synthesis only; NO prescriptions, drug dosages, ventilator orders, or autonomous diagnosis"),
            "missingInformation" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fieldName" to Schema.string(),
                        "priority" to Schema.enumeration(listOf("ESSENTIAL", "IMPORTANT", "OPTIONAL")),
                        "whyItMatters" to Schema.string()
                    )
                ),
                description = "E. Structured missing clinical information detector"
            ),
            "assessmentChecklist" to Schema.array(
                items = Schema.string(),
                description = "Actionable clinical assessment checklist items for the healthcare team"
            ),
            "differentialDiagnoses" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "conditionName" to Schema.string(),
                        "definition" to Schema.string(),
                        "supportingFeatures" to Schema.array(items = Schema.string()),
                        "featuresArguingAgainst" to Schema.array(items = Schema.string()),
                        "diagnosticCriteria" to Schema.string(),
                        "evaluationInvestigations" to Schema.array(items = Schema.string()),
                        "supportingReferences" to Schema.array(items = Schema.string())
                    )
                ),
                description = "Possibilities for professional evaluation, explicitly NOT confirmed diagnoses"
            ),
            "relevantInvestigations" to Schema.array(items = Schema.string()),
            "traceableReferences" to Schema.array(items = Schema.string())
        )
    )

    private val caseModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = caseSchema
            }
        )
    }

    // 3. 17-Point Diagnosis Explorer Schema
    private val diagnosisSchema = Schema.obj(
        properties = mapOf(
            "topicTitle" to Schema.string(),
            "criteriaVsImpressionDistinction" to Schema.string(description = "Clear distinction between established diagnostic criteria and preliminary clinical impressions"),
            "definition" to Schema.string(),
            "epidemiology" to Schema.string(),
            "pathophysiology" to Schema.string(),
            "riskFactors" to Schema.string(),
            "clinicalPresentation" to Schema.string(),
            "diagnosticCriteria" to Schema.string(),
            "diseaseClassification" to Schema.string(),
            "severityAssessment" to Schema.string(),
            "differentialDiagnoses" to Schema.string(),
            "relevantInvestigations" to Schema.string(),
            "clinicalAssessmentConsiderations" to Schema.string(),
            "potentialComplications" to Schema.string(),
            "evidenceBasedManagementPrinciples" to Schema.string(description = "High-level evidence-based principles only; no individualized prescriptions or orders"),
            "monitoringConsiderations" to Schema.string(),
            "prognosticIndicators" to Schema.string(),
            "latestGuidelinesSummary" to Schema.string(),
            "traceableReferences" to Schema.array(items = Schema.string())
        )
    )

    private val diagnosisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = diagnosisSchema
            }
        )
    }

    // 4. Evidence Comparison Schema
    private val comparisonSchema = Schema.obj(
        properties = mapOf(
            "topic" to Schema.string(),
            "earlierGuidelineLabel" to Schema.string(),
            "newerGuidelineLabel" to Schema.string(),
            "verificationNote" to Schema.string(),
            "areasOfAgreement" to Schema.array(items = Schema.string()),
            "areasOfDisagreement" to Schema.array(items = Schema.string()),
            "updatedRecommendations" to Schema.array(items = Schema.string()),
            "supportingEvidenceAndTrials" to Schema.array(items = Schema.string())
        )
    )

    private val comparisonModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = comparisonSchema
            }
        )
    }

    private val discussionModel by lazy {
        Firebase.ai.generativeModel(modelName = MODEL_NAME)
    }

    suspend fun analyzeResearchPaper(article: ResearchArticle, isArabic: Boolean): Result<PaperAiAnalysis> {
        val langNote = if (isArabic) {
            "Respond in clear medical Arabic with standard English clinical terms/acronyms in parentheses."
        } else {
            "Respond in precise academic medical English."
        }
        val prompt = """
            You are the AI Scientific Research Assistant for Al-Anhar Scientific Journal (Respiratory & Critical Care).
            STRICT RULES:
            - Extract ONLY information actually reported in the provided title, metadata, and abstract.
            - If a detail (e.g., statistical p-value, sample size, ventilator parameter) is not in the provided text, explicitly state "Not reported in provided abstract/metadata".
            - Clearly distinguish published findings from AI educational interpretation.
            - NEVER generate medical treatment recommendations from an isolated research paper.
            - $langNote

            ARTICLE METADATA:
            Title: ${article.title}
            Authors: ${article.authors}
            Journal: ${article.journal}
            Publication Date: ${article.publicationDate}
            Publication Type: ${article.publicationType}
            DOI: ${article.doi.ifBlank { "N/A" }}
            PMID: ${article.pmid.ifBlank { "N/A" }}
            Source: ${article.contributingSources.joinToString(", ")}
            Abstract:
            ${article.abstractText}
        """.trimIndent()

        val jsonSchemaHint = """
            Return valid raw JSON only (no markdown fences) matching keys:
            researchObjective, background, studyDesign, methodology, studyPopulation, mainFindings,
            statisticalAnalysis, clinicalImplications, studyLimitations, conclusions,
            respiratoryParametersExtracted (string array), publishedVsAiDistinction.
        """.trimIndent()

        val execution = executeWithResilientFailover(
            geminiModel = { paperModel },
            prompt = prompt,
            systemPrompt = jsonSchemaHint,
            expectJson = true
        )

        val parsed = execution.getOrNull()?.let { result ->
            runCatching {
                val json = JSONObject(extractJsonObjectString(result.text))
                PaperAiAnalysis(
                    researchObjective = json.optString("researchObjective"),
                    background = json.optString("background"),
                    studyDesign = json.optString("studyDesign"),
                    methodology = json.optString("methodology"),
                    studyPopulation = json.optString("studyPopulation"),
                    mainFindings = json.optString("mainFindings"),
                    statisticalAnalysis = json.optString("statisticalAnalysis"),
                    clinicalImplications = json.optString("clinicalImplications"),
                    studyLimitations = json.optString("studyLimitations"),
                    conclusions = json.optString("conclusions"),
                    respiratoryParametersExtracted = jsonArrayToList(json.optJSONArray("respiratoryParametersExtracted")),
                    publishedVsAiDistinction = json.optString("publishedVsAiDistinction")
                )
            }.getOrNull()
        }

        return Result.success(parsed ?: buildPaperSynthesisFallback(article, isArabic))
    }

    suspend fun discussResearchPaper(
        article: ResearchArticle,
        history: List<PaperDiscussionMessage>,
        userQuestion: String,
        isArabic: Boolean
    ): Result<String> {
        val langNote = if (isArabic) {
            "Respond clearly in medical Arabic (with standard English medical terms in parentheses where helpful)."
        } else {
            "Respond clearly in academic medical English."
        }
        val conversationContext = history.takeLast(8).joinToString("\n") { msg ->
            val speaker = if (msg.role == "user") "Clinician/Reader" else "Gemini Assistant"
            "$speaker: ${msg.text}"
        }.ifBlank { "No prior turns yet." }

        val prompt = """
            You are Gemini, the AI Scientific Study Companion inside AL-ANHAR SCIENTIFIC JOURNAL (Al-Anhar Specialized Hospital).
            Your role is to help healthcare professionals and students discuss, deeply understand, and critically appraise this research study.
            STRICT SAFETY & ACCURACY RULES:
            - Ground your explanation strictly in the provided article metadata and abstract, plus general established textbook definitions when explaining statistical/clinical terms.
            - If the user asks about a detail not reported in the abstract (e.g., subgroup p-values, exact protocol dosing not in abstract), state clearly that it is not reported in the available abstract.
            - Clearly distinguish study-reported findings from educational interpretation.
            - NEVER issue patient-specific treatment orders, medication prescriptions, or autonomous diagnoses.
            - $langNote

            STUDY CONTEXT:
            Title: ${article.title}
            Authors: ${article.authors}
            Journal: ${article.journal} (${article.publicationDate}, ${article.publicationType})
            DOI: ${article.doi.ifBlank { "N/A" }} | PMID: ${article.pmid.ifBlank { "N/A" }}
            Abstract:
            ${article.abstractText.ifBlank { "No abstract provided." }}

            RECENT DISCUSSION HISTORY:
            $conversationContext

            USER'S QUESTION:
            $userQuestion
        """.trimIndent()

        val execution = executeWithResilientFailover(
            geminiModel = { discussionModel },
            prompt = prompt,
            systemPrompt = langNote,
            expectJson = false
        )

        val text = execution.getOrNull()?.text?.trim()?.takeIf { it.isNotBlank() }
        return Result.success(text ?: buildDiscussionSynthesisFallback(article, userQuestion, isArabic))
    }

    suspend fun analyzeClinicalCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): Result<ClinicalCaseAnalysisResult> {
        val langNote = if (isArabic) {
            "Write output in professional Arabic medical terminology with English clinical acronyms."
        } else {
            "Write output in professional clinical English."
        }
        val refContext = evidenceRefs.take(6).joinToString("\n") {
            "- ${it.title} (${it.journal}, ${it.publicationDate}) [DOI: ${it.doi.ifBlank { "N/A" }}, PMID: ${it.pmid.ifBlank { "N/A" }}]"
        }.ifBlank { "No external studies attached yet; cite only verified standard guidelines by exact society and year." }

        val prompt = """
            You are AL-ANHAR CLINICAL INTELLIGENCE, an evidence-based clinical knowledge-support assistant.
            MANDATORY CLINICAL SAFETY & ACCURACY RULES:
            1. Never autonomously diagnose a patient. Never prescribe drugs, dosages, or ventilator orders.
            2. Never invent or assume missing measurements, vitals, ABGs, or lab values.
            3. If available data is insufficient, explicitly mark the impression as preliminary/unconfirmed and list all missing items classified as ESSENTIAL, IMPORTANT, or OPTIONAL with why each matters.
            4. Clearly separate Established Medical Evidence, Published Guidelines, Research Findings, AI Educational Interpretation, and Missing Information.
            5. Only cite traceable references from the verified list below or well-established major society guidelines (never fabricate DOIs/PMIDs).
            6. $langNote

            DE-IDENTIFIED CASE DATA ENTERED BY CLINICIAN:
            ${caseInput.buildDeidentifiedSummaryText(isArabic)}

            VERIFIED INDEXED STUDIES RETRIEVED FOR THIS CASE:
            $refContext
        """.trimIndent()

        val execution = executeWithResilientFailover(
            geminiModel = { caseModel },
            prompt = prompt,
            systemPrompt = ClinicalCasePromptAndParser.buildSystemPrompt(isArabic),
            expectJson = true
        )

        val parsed = execution.getOrNull()?.let { result ->
            runCatching {
                val json = JSONObject(extractJsonObjectString(result.text))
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

                val label = when (result.providerUsed) {
                    AiProviderType.GEMINI -> "Gemini ($MODEL_NAME)"
                    AiProviderType.GROQ -> "Groq Failover"
                    AiProviderType.DEEPSEEK -> "DeepSeek Failover"
                }

                ClinicalCaseAnalysisResult(
                    identifiedTopic = json.optString("identifiedTopic"),
                    availableInformationSummary = json.optString("availableInformationSummary"),
                    establishedMedicalEvidence = json.optString("establishedMedicalEvidence"),
                    publishedGuidelinesSummary = json.optString("publishedGuidelinesSummary"),
                    researchFindingsSummary = json.optString("researchFindingsSummary"),
                    aiEducationalInterpretation = json.optString("aiEducationalInterpretation"),
                    missingInformation = missingItems,
                    assessmentChecklist = jsonArrayToList(json.optJSONArray("assessmentChecklist")),
                    differentialDiagnoses = diffs,
                    relevantInvestigations = jsonArrayToList(json.optJSONArray("relevantInvestigations")),
                    traceableReferences = jsonArrayToList(json.optJSONArray("traceableReferences")),
                    providerLabel = label
                )
            }.getOrNull()
        }

        return Result.success(parsed ?: buildCaseSynthesisFallback(caseInput, evidenceRefs, isArabic))
    }

    suspend fun exploreDiagnosis(
        query: String,
        evidenceRefs: List<ResearchArticle>,
        guidelines: List<GuidelineRecord>,
        isArabic: Boolean
    ): Result<DiagnosisKnowledgeReport> {
        val langNote = if (isArabic) {
            "Respond in clear Arabic clinical language with standard English terms in parentheses."
        } else {
            "Respond in structured academic medical English."
        }
        val refContext = evidenceRefs.take(5).joinToString("\n") {
            "- ${it.title} (${it.journal}, ${it.publicationDate}) [DOI: ${it.doi}, PMID: ${it.pmid}]"
        }
        val guideContext = guidelines.take(4).joinToString("\n") {
            "- ${it.organization} (${it.publicationYear}): ${it.title} — ${it.recommendations}"
        }

        val prompt = """
            Generate a structured 17-point educational clinical knowledge report for the respiratory or critical care topic/diagnosis: "$query".
            RULES:
            - Clearly distinguish established diagnostic criteria from preliminary clinical impressions.
            - Provide general evidence-based management principles ONLY — NO individualized drug dosages, prescriptions, or patient-specific ventilator orders.
            - Never fabricate references or DOIs.
            - $langNote

            VERIFIED GUIDELINES CONTEXT:
            $guideContext

            VERIFIED RECENT STUDIES:
            $refContext
        """.trimIndent()

        val schemaHint = """
            Return valid raw JSON only (no markdown fences) with keys:
            topicTitle, criteriaVsImpressionDistinction, definition, epidemiology, pathophysiology,
            riskFactors, clinicalPresentation, diagnosticCriteria, diseaseClassification, severityAssessment,
            differentialDiagnoses, relevantInvestigations, clinicalAssessmentConsiderations,
            potentialComplications, evidenceBasedManagementPrinciples, monitoringConsiderations,
            prognosticIndicators, latestGuidelinesSummary, traceableReferences (string array).
        """.trimIndent()

        val execution = executeWithResilientFailover(
            geminiModel = { diagnosisModel },
            prompt = prompt,
            systemPrompt = schemaHint,
            expectJson = true
        )

        val parsed = execution.getOrNull()?.let { result ->
            runCatching {
                val json = JSONObject(extractJsonObjectString(result.text))
                DiagnosisKnowledgeReport(
                    topicTitle = json.optString("topicTitle"),
                    criteriaVsImpressionDistinction = json.optString("criteriaVsImpressionDistinction"),
                    definition = json.optString("definition"),
                    epidemiology = json.optString("epidemiology"),
                    pathophysiology = json.optString("pathophysiology"),
                    riskFactors = json.optString("riskFactors"),
                    clinicalPresentation = json.optString("clinicalPresentation"),
                    diagnosticCriteria = json.optString("diagnosticCriteria"),
                    diseaseClassification = json.optString("diseaseClassification"),
                    severityAssessment = json.optString("severityAssessment"),
                    differentialDiagnoses = json.optString("differentialDiagnoses"),
                    relevantInvestigations = json.optString("relevantInvestigations"),
                    clinicalAssessmentConsiderations = json.optString("clinicalAssessmentConsiderations"),
                    potentialComplications = json.optString("potentialComplications"),
                    evidenceBasedManagementPrinciples = json.optString("evidenceBasedManagementPrinciples"),
                    monitoringConsiderations = json.optString("monitoringConsiderations"),
                    prognosticIndicators = json.optString("prognosticIndicators"),
                    latestGuidelinesSummary = json.optString("latestGuidelinesSummary"),
                    traceableReferences = jsonArrayToList(json.optJSONArray("traceableReferences"))
                )
            }.getOrNull()
        }

        return Result.success(parsed ?: buildDiagnosisSynthesisFallback(query, evidenceRefs, guidelines, isArabic))
    }

    suspend fun compareClinicalEvidence(
        topic: String,
        guidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): Result<EvidenceComparisonResult> {
        val langNote = if (isArabic) "Respond in Arabic medical terminology." else "Respond in precise medical English."
        val guideStr = guidelines.joinToString("\n") {
            "- [${it.organization}, ${it.publicationYear}, updated ${it.latestUpdateDate}, verified ${it.lastVerifiedDate}] ${it.title}. Prev: ${it.previousVersionSummary}. Changes: ${it.changesSummary}. Recs: ${it.recommendations}"
        }
        val studyStr = studies.take(6).joinToString("\n") {
            "- ${it.title} (${it.journal}, ${it.publicationDate}, ${it.publicationType}, DOI: ${it.doi})"
        }
        val prompt = """
            Compare published clinical guidelines and research evidence for: "$topic".
            RULES:
            - Never invent changes between guidelines.
            - If no verified newer guideline update exists in the provided context, explicitly state that no newer verified update was identified.
            - $langNote

            VERIFIED GUIDELINE VERSIONS:
            $guideStr

            INDEXED STUDIES:
            $studyStr
        """.trimIndent()

        val schemaHint = """
            Return valid raw JSON only (no markdown fences) with keys:
            topic, earlierGuidelineLabel, newerGuidelineLabel, verificationNote,
            areasOfAgreement (array), areasOfDisagreement (array),
            updatedRecommendations (array), supportingEvidenceAndTrials (array).
        """.trimIndent()

        val execution = executeWithResilientFailover(
            geminiModel = { comparisonModel },
            prompt = prompt,
            systemPrompt = schemaHint,
            expectJson = true
        )

        val parsed = execution.getOrNull()?.let { result ->
            runCatching {
                val json = JSONObject(extractJsonObjectString(result.text))
                EvidenceComparisonResult(
                    topic = json.optString("topic"),
                    earlierGuidelineLabel = json.optString("earlierGuidelineLabel"),
                    newerGuidelineLabel = json.optString("newerGuidelineLabel"),
                    verificationNote = json.optString("verificationNote"),
                    areasOfAgreement = jsonArrayToList(json.optJSONArray("areasOfAgreement")),
                    areasOfDisagreement = jsonArrayToList(json.optJSONArray("areasOfDisagreement")),
                    updatedRecommendations = jsonArrayToList(json.optJSONArray("updatedRecommendations")),
                    supportingEvidenceAndTrials = jsonArrayToList(json.optJSONArray("supportingEvidenceAndTrials"))
                )
            }.getOrNull()
        }

        return Result.success(parsed ?: buildComparisonSynthesisFallback(topic, guidelines, studies, isArabic))
    }

    private suspend fun executeWithResilientFailover(
        geminiModel: () -> GenerativeModel,
        prompt: String,
        systemPrompt: String?,
        expectJson: Boolean
    ) = AiFailoverEngine(
        providers = buildOrderedProviders(geminiModel, expectJson),
        logger = { message -> safeLogWarn(message) }
    ).executeWithFailover(prompt = prompt, systemPrompt = systemPrompt)

    private fun buildOrderedProviders(
        geminiModel: () -> GenerativeModel,
        expectJson: Boolean
    ): List<AiCallableProvider> {
        val providers = mutableListOf<AiCallableProvider>()
        providers += GeminiPrimaryProvider(
            modelProvider = geminiModel,
            expectJson = expectJson
        )
        resolveSecondaryEndpointConfig()?.let { cfg ->
            providers += SecondaryOpenAiCallableProvider(
                config = cfg,
                httpClient = secondaryHttpClient,
                expectJson = expectJson
            )
        }
        return providers
    }

    private fun resolveSecondaryEndpointConfig(): SecondaryAiEndpointConfig? {
        secondaryConfigLookup?.invoke()?.let { return it }
        val appContext = runCatching { FirebaseApp.getInstance().applicationContext }.getOrNull() ?: return null
        return runCatching {
            val prefs = SharedPreferencesAiProviderStore(appContext)
            val vault = AiKeyVault(appContext)
            for (candidate in listOf(AiProviderId.GROQ, AiProviderId.OPENROUTER)) {
                if (prefs.isEnabled(candidate) && (!candidate.requiresConsent || prefs.hasConsent(candidate))) {
                    val key = vault.getKey(candidate)?.trim().orEmpty()
                    if (key.isNotEmpty()) {
                        val modelId = prefs.getSelectedModelId(candidate)?.trim()?.takeIf { it.isNotEmpty() }
                            ?: if (candidate == AiProviderId.GROQ) DEFAULT_GROQ_MODEL else DEFAULT_OPENROUTER_FREE_MODEL
                        return@runCatching SecondaryAiEndpointConfig(
                            providerId = candidate,
                            apiKey = key,
                            modelId = modelId
                        )
                    }
                }
            }
            null
        }.getOrNull()
    }

    private inner class GeminiPrimaryProvider(
        private val modelProvider: () -> GenerativeModel,
        private val expectJson: Boolean
    ) : AiCallableProvider {
        override val providerType: AiProviderType = AiProviderType.GEMINI

        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
            return try {
                val response = withTimeoutOrNull(GEMINI_TIMEOUT_MS) {
                    modelProvider().generateContent(prompt)
                } ?: return Result.failure(
                    IllegalStateException("Gemini request timed out after ${GEMINI_TIMEOUT_MS / 1000}s.")
                )

                val rawText = response.text?.trim().orEmpty()
                if (rawText.isBlank()) {
                    return Result.failure(IllegalStateException("Gemini returned a blank response."))
                }
                if (expectJson) {
                    val cleaned = extractJsonObjectString(rawText)
                    JSONObject(cleaned) // Validate JSON before accepting
                    return Result.success(cleaned)
                }
                Result.success(rawText)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogWarn("Gemini primary call failed: ${e.message ?: e::class.java.simpleName}")
                Result.failure(e)
            }
        }
    }

    private class SecondaryOpenAiCallableProvider(
        private val config: SecondaryAiEndpointConfig,
        private val httpClient: OkHttpClient,
        private val expectJson: Boolean
    ) : AiCallableProvider {
        override val providerType: AiProviderType = AiProviderType.GROQ

        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
            withContext(Dispatchers.IO) {
                try {
                    val completed = withTimeoutOrNull(SECONDARY_TIMEOUT_MS) {
                        val messages = JSONArray().apply {
                            if (!systemPrompt.isNullOrBlank()) {
                                put(JSONObject().put("role", "system").put("content", systemPrompt))
                            }
                            put(JSONObject().put("role", "user").put("content", prompt))
                        }
                        val payload = JSONObject()
                            .put("model", config.modelId)
                            .put("temperature", 0.2)
                            .put("messages", messages)

                        val request = Request.Builder()
                            .url("${config.providerId.baseUrl}/chat/completions")
                            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                            .header("Authorization", "Bearer ${config.apiKey}")
                            .header("Accept", "application/json")
                            .build()

                        httpClient.newCall(request).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                error("${config.providerId.displayNameEn} returned HTTP ${resp.code}")
                            }
                            val body = resp.body?.string().orEmpty()
                            if (body.isBlank()) error("Empty secondary HTTP response body")
                            val root = JSONObject(body)
                            val content = root.optJSONArray("choices")
                                ?.optJSONObject(0)
                                ?.optJSONObject("message")
                                ?.optString("content")
                                ?.trim()
                                .orEmpty()
                            if (content.isBlank()) error("Blank assistant completion content")
                            if (expectJson) {
                                val cleaned = extractJsonObjectString(content)
                                JSONObject(cleaned)
                                cleaned
                            } else {
                                content
                            }
                        }
                    } ?: return@withContext Result.failure(
                        IllegalStateException("Secondary provider timed out after ${SECONDARY_TIMEOUT_MS / 1000}s.")
                    )

                    Result.success(completed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogWarn("Secondary provider failover error: ${e.message ?: e::class.java.simpleName}")
                    Result.failure(e)
                }
            }
    }

    // --- Deterministic Structured Clinical Knowledge Fallbacks (Zero Hang, Zero Hallucination) ---

    private fun buildPaperSynthesisFallback(
        article: ResearchArticle,
        isArabic: Boolean
    ): PaperAiAnalysis {
        val abstractClean = article.abstractText.trim()
        val notReported = if (isArabic) {
            "غير مذكور في الملخص أو البيانات المتاحة"
        } else {
            "Not reported in provided abstract/metadata"
        }
        val methodsSnippet = extractLabeledSection(abstractClean, listOf("METHODS", "METHODOLOGY")) ?: notReported
        val resultsSnippet = extractLabeledSection(abstractClean, listOf("RESULTS", "FINDINGS"))
            ?: abstractClean.take(450).ifBlank { notReported }
        val conclusionSnippet = extractLabeledSection(abstractClean, listOf("CONCLUSION", "CONCLUSIONS"))
            ?: abstractClean.takeLast(320).takeIf { abstractClean.length > 320 }
            ?: abstractClean.ifBlank { notReported }
        val backgroundSnippet = extractLabeledSection(abstractClean, listOf("BACKGROUND", "OBJECTIVE", "INTRODUCTION"))
            ?: "${article.journal} (${article.publicationDate}, ${article.publicationType})"

        val extractedParams = detectClinicalParameters("${article.title} $abstractClean")

        return if (isArabic) {
            PaperAiAnalysis(
                researchObjective = "تقييم موضوع الدراسة: ${article.title}",
                background = backgroundSnippet,
                studyDesign = article.publicationType.ifBlank { "دراسة علمية مفهرسة" },
                methodology = methodsSnippet,
                studyPopulation = notReported,
                mainFindings = resultsSnippet,
                statisticalAnalysis = notReported,
                clinicalImplications = "ملخص تعليمي مستخرج مباشرة من بيانات النشر المتاحة لعدم توفر استجابة السحابة الفورية؛ يتطلب الأمر مراجعة النص الكامل والربط السريري دون إصدار أوامر علاجية.",
                studyLimitations = "تحليل احتياطي معتمد على الملخص والبيانات الوصفية المتوفرة فقط دون استنتاج أرقام غير منشورة.",
                conclusions = conclusionSnippet,
                respiratoryParametersExtracted = extractedParams,
                publishedVsAiDistinction = "تم فصل البيانات المنشورة في الملخص بوضوح عن الملاحظة التعليمية المولّدة محلياً أثناء وضع التعافي."
            )
        } else {
            PaperAiAnalysis(
                researchObjective = "Structured appraisal of: ${article.title}",
                background = backgroundSnippet,
                studyDesign = article.publicationType.ifBlank { "Indexed Scientific Publication" },
                methodology = methodsSnippet,
                studyPopulation = notReported,
                mainFindings = resultsSnippet,
                statisticalAnalysis = notReported,
                clinicalImplications = "Educational synthesis built directly from verified publication metadata and abstract while cloud AI was unavailable; correlate with full-text review rather than isolated treatment decisions.",
                studyLimitations = "Fallback synthesis limited strictly to provided title, metadata, and abstract without extrapolating unprinted data.",
                conclusions = conclusionSnippet,
                respiratoryParametersExtracted = extractedParams,
                publishedVsAiDistinction = "Source-reported publication fields are separated explicitly from this local educational synthesis fallback."
            )
        }
    }

    private fun buildDiscussionSynthesisFallback(
        article: ResearchArticle,
        userQuestion: String,
        isArabic: Boolean
    ): String {
        val refLine = listOfNotNull(
            article.journal.takeIf { it.isNotBlank() },
            article.publicationDate.takeIf { it.isNotBlank() },
            article.doi.takeIf { it.isNotBlank() }?.let { "DOI: $it" },
            article.pmid.takeIf { it.isNotBlank() }?.let { "PMID: $it" }
        ).joinToString(" • ")

        val abstractSnippet = article.abstractText.trim().take(700).ifBlank {
            if (isArabic) "لا يتوفر نص ملخص مفصل في السجل الحالي." else "Detailed abstract text is not present in the current record."
        }

        return if (isArabic) {
            """
            ملخص تعليمي مبني على المصدر (وضع التعافي التلقائي)
            السؤال المطروح: $userQuestion

            البيانات المنشورة في الدراسة:
            - العنوان: ${article.title}
            - المرجع: $refLine
            - نوع النشر: ${article.publicationType}
            - الملخص المتاح: $abstractSnippet

            توضيح تعليمي:
            تغطي الإجابة الحالية النقاط الموثقة فقط في العنوان والبيانات الوصفية والملخص أثناء تعذر الوصول السريع لنموذج السحابة. أي تفاصيل فرعية غير مذكورة في الملخص المتاح تُعد غير منشورة هنا وتستلزم فتح النص الكامل للمصدر.
            """.trimIndent()
        } else {
            """
            Source-Grounded Study Companion (Resilient Fallback)
            Question: $userQuestion

            Published Study Record:
            - Title: ${article.title}
            - Citation: $refLine
            - Publication Type: ${article.publicationType}
            - Available Abstract: $abstractSnippet

            Educational Note:
            Cloud AI timed out or returned an error, so this response strictly surfaces verified metadata and abstract content without inventing statistics, dosing, or unprinted subgroup details.
            """.trimIndent()
        }
    }

    private fun buildCaseSynthesisFallback(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): ClinicalCaseAnalysisResult {
        val safety = ClinicalSafetyScreener.screen(caseInput, isArabic)
        val summaryText = caseInput.buildDeidentifiedSummaryText(isArabic)
        val topic = caseInput.preliminaryDiagnosis.trim()
            .ifBlank { caseInput.chiefComplaint.trim() }
            .ifBlank { if (isArabic) "تقييم سريري تنفسي / عناية مركزة" else "Respiratory & Critical Care Evaluation" }

        val missing = buildDeterministicMissingInfo(caseInput, isArabic)
        val refs = evidenceRefs.take(5).map {
            val ids = listOfNotNull(
                it.doi.takeIf { d -> d.isNotBlank() }?.let { d -> "DOI: $d" },
                it.pmid.takeIf { p -> p.isNotBlank() }?.let { p -> "PMID: $p" }
            ).joinToString(", ")
            if (ids.isNotBlank()) "${it.title} (${it.journal}, ${it.publicationDate}) [$ids]" else "${it.title} (${it.journal}, ${it.publicationDate})"
        }

        val safetyLine = when (safety.overallLevel) {
            SafetyAlertLevel.URGENT -> if (isArabic) {
                "تنبيه سلامة عاجل (${safety.flags.size} مؤشرات): ${safety.escalationMessage}"
            } else {
                "Urgent physiological flags detected (${safety.flags.size}): ${safety.escalationMessage}"
            }
            SafetyAlertLevel.CAUTION -> if (isArabic) {
                "ملاحظة مراقبة سريرية (${safety.flags.size} مؤشرات): ${safety.escalationMessage}"
            } else {
                "Clinical caution flags detected (${safety.flags.size}): ${safety.escalationMessage}"
            }
            SafetyAlertLevel.NORMAL -> if (isArabic) {
                "عدم وجود تنبيهات حرجة من القيم المُدخلة؛ استمر في استكمال البيانات الناقصة."
            } else {
                "No urgent threshold breaches detected in entered values; continue completing missing clinical context."
            }
        }

        return if (isArabic) {
            ClinicalCaseAnalysisResult(
                identifiedTopic = topic,
                availableInformationSummary = summaryText.ifBlank { "لم يتم إدخال قياسات سريرية مكتملة." },
                establishedMedicalEvidence = "التقييم المبدئي يرتكز على استقرار مجرى الهواء والتنفس والدورة الدموية ومطابقة غازات الدم الشرياني والعلامات الحيوية مع الإرشادات المعتمدة.",
                publishedGuidelinesSummary = "راجع الإرشادات الدولية الموثقة (ATS / ERS / SCCM / ESICM / GOLD / GINA) في قسم الإرشادات والبروتوكولات للتحقق من المعايير القياسية.",
                researchFindingsSummary = if (refs.isNotEmpty()) {
                    "تم ربط ${refs.size} دراسات حديثة مفهرسة كمرجعية معرفية متتبعة."
                } else {
                    "لم تُرفق دراسات خارجية في هذه الجلسة؛ لم يتم اختلاق أي مراجع."
                },
                aiEducationalInterpretation = "تم تفعيل وضع التوليد الاحتياطي المنظم بعد تعذر الاستجابة السحابية الفورية. $safetyLine هذا الملخص تعليمي فقط ولا يصدر تشخيصاً مستقلاً أو أوامر دوائية أو إعدادات تنفس صناعي.",
                missingInformation = missing,
                assessmentChecklist = listOf(
                    "مراجعة تشبع الأكسجين (SpO2) وغازات الدم الشرياني (ABG)",
                    "تقييم العلامات الحيوية ومعدل التنفس ومؤشر الضغط الشرياني الوسطي (MAP)",
                    "مطابقة التصوير الصدري والتحاليل المخبرية قبل أي قرار سريري"
                ),
                differentialDiagnoses = emptyList(),
                relevantInvestigations = listOf("ABG / Lactate", "Chest Imaging (CXR / CT)", "CBC, Renal & Electrolytes, Inflammatory Markers"),
                traceableReferences = refs,
                providerLabel = "Resilient Clinical Synthesis Fallback"
            )
        } else {
            ClinicalCaseAnalysisResult(
                identifiedTopic = topic,
                availableInformationSummary = summaryText.ifBlank { "No completed clinical measurements entered." },
                establishedMedicalEvidence = "Structured clinical evaluation prioritizes airway, oxygenation, ventilation mechanics, hemodynamic perfusion, and verified acid-base assessment.",
                publishedGuidelinesSummary = "Consult verified international society guidelines (ATS, ERS, SCCM, ESICM, GOLD, GINA) in the Guidelines & Protocols registry for formal criteria.",
                researchFindingsSummary = if (refs.isNotEmpty()) {
                    "${refs.size} indexed research references retrieved and listed below without extrapolating unprinted outcomes."
                } else {
                    "No external studies attached in this session; no references were fabricated."
                },
                aiEducationalInterpretation = "Structured synthesis fallback activated after cloud AI timeout or server error. $safetyLine Educational reference only; no autonomous diagnosis, medication orders, or ventilator prescriptions are issued.",
                missingInformation = missing,
                assessmentChecklist = listOf(
                    "Verify oxygenation saturation (SpO2) and arterial blood gas (ABG) panel",
                    "Confirm vital signs, respiratory rate, and mean arterial pressure (MAP)",
                    "Correlate chest imaging and core laboratory trends with bedside clinical team"
                ),
                differentialDiagnoses = emptyList(),
                relevantInvestigations = listOf("ABG & Lactate", "Chest X-ray / Thoracic CT", "CBC, CMP, Coagulation & Infection Markers"),
                traceableReferences = refs,
                providerLabel = "Resilient Clinical Synthesis Fallback"
            )
        }
    }

    private fun buildDiagnosisSynthesisFallback(
        query: String,
        evidenceRefs: List<ResearchArticle>,
        guidelines: List<GuidelineRecord>,
        isArabic: Boolean
    ): DiagnosisKnowledgeReport {
        val guideText = guidelines.take(4).joinToString("\n") {
            "- ${it.organization} (${it.publicationYear}): ${it.title} — ${it.recommendations}"
        }.ifBlank {
            if (isArabic) "راجع سجل الإرشادات المرجعية داخل التطبيق." else "Refer to the Guidelines & Protocols registry for society criteria."
        }
        val refs = evidenceRefs.take(5).map {
            "${it.title} (${it.journal}, ${it.publicationDate}) [DOI: ${it.doi.ifBlank { "N/A" }}]"
        }
        val pendingCloudNote = if (isArabic) {
            "ملخص تعليمي احتياطي لعدم توفر استجابة السحابة الفورية؛ يرجى مراجعة المصادر والملخصات المرجعية للتحقق الكامل."
        } else {
            "Structured reference synthesis fallback used while cloud AI was unavailable; verify criteria against primary guidelines."
        }

        return DiagnosisKnowledgeReport(
            topicTitle = query.trim(),
            criteriaVsImpressionDistinction = if (isArabic) {
                "انطباع مبدئي تعليمي فقط — المعايير التشخيصية المعتمدة تُستقى من الإرشادات الرسمية والتقييم السريري المباشر."
            } else {
                "Preliminary educational overview only — definitive diagnostic criteria require formal society definitions and direct clinical evaluation."
            },
            definition = pendingCloudNote,
            epidemiology = pendingCloudNote,
            pathophysiology = pendingCloudNote,
            riskFactors = pendingCloudNote,
            clinicalPresentation = pendingCloudNote,
            diagnosticCriteria = guideText,
            diseaseClassification = pendingCloudNote,
            severityAssessment = pendingCloudNote,
            differentialDiagnoses = pendingCloudNote,
            relevantInvestigations = pendingCloudNote,
            clinicalAssessmentConsiderations = pendingCloudNote,
            potentialComplications = pendingCloudNote,
            evidenceBasedManagementPrinciples = if (isArabic) {
                "مبادئ عامة مستندة إلى الأدلة فقط؛ دون أي جرعات دوائية أو أوامر علاجية فردية."
            } else {
                "High-level evidence-based clinical principles only; no individualized drug dosages or orders."
            },
            monitoringConsiderations = pendingCloudNote,
            prognosticIndicators = pendingCloudNote,
            latestGuidelinesSummary = guideText,
            traceableReferences = refs
        )
    }

    private fun buildComparisonSynthesisFallback(
        topic: String,
        guidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): EvidenceComparisonResult {
        val sortedGuides = guidelines.sortedBy { it.publicationYear }
        val earlierLabel = sortedGuides.firstOrNull()?.let { "${it.organization} (${it.publicationYear})" }
            ?: if (isArabic) "لا توجد نسخة أقدم محددة" else "No earlier guideline record matched"
        val newerLabel = sortedGuides.lastOrNull()?.takeIf { sortedGuides.size > 1 }?.let { "${it.organization} (${it.publicationYear})" }
            ?: if (isArabic) "لم يتم تحديد تحديث أحدث موثق في السياق الحالي" else "No verified newer guideline update identified in current context"

        val studyRefs = studies.take(6).map {
            "${it.title} (${it.journal}, ${it.publicationDate}, DOI: ${it.doi.ifBlank { "N/A" }})"
        }
        val agreement = sortedGuides.mapNotNull { it.recommendations.takeIf { r -> r.isNotBlank() } }
        val updates = sortedGuides.mapNotNull { it.changesSummary.takeIf { c -> c.isNotBlank() } }

        return EvidenceComparisonResult(
            topic = topic,
            earlierGuidelineLabel = earlierLabel,
            newerGuidelineLabel = newerLabel,
            verificationNote = if (isArabic) {
                "تجميع احتياطي مباشر من السجلات المتوفرة دون اختلاق فروقات بين الإصدارات."
            } else {
                "Direct structured synthesis from available verified records without inventing differences."
            },
            areasOfAgreement = agreement,
            areasOfDisagreement = emptyList(),
            updatedRecommendations = updates,
            supportingEvidenceAndTrials = studyRefs
        )
    }

    private fun buildDeterministicMissingInfo(
        input: ClinicalCaseInput,
        isArabic: Boolean
    ): List<MissingInfoItem> {
        val missing = mutableListOf<MissingInfoItem>()
        if (input.spo2Percent.isBlank()) {
            missing += MissingInfoItem(
                fieldName = if (isArabic) "تشبع الأكسجين (SpO2)" else "Oxygen Saturation (SpO2)",
                priority = MissingPriority.ESSENTIAL,
                whyItMatters = if (isArabic) "أساسي لتقييم نقص الأكسجة الفوري" else "Essential for immediate hypoxemia screening"
            )
        }
        if (input.abgPh.isBlank() || input.paco2MmHg.isBlank() || input.pao2MmHg.isBlank()) {
            missing += MissingInfoItem(
                fieldName = if (isArabic) "غازات الدم الشرياني (ABG: pH / PaCO2 / PaO2)" else "Arterial Blood Gas (pH / PaCO2 / PaO2)",
                priority = MissingPriority.ESSENTIAL,
                whyItMatters = if (isArabic) "يحدد التوازن الحمضي القاعدي وكفاءة التهوية" else "Clarifies acid-base balance and ventilatory adequacy"
            )
        }
        if (input.bloodPressureMmHg.isBlank() && input.mapMmHg.isBlank()) {
            missing += MissingInfoItem(
                fieldName = if (isArabic) "ضغط الدم / MAP" else "Blood Pressure / MAP",
                priority = MissingPriority.ESSENTIAL,
                whyItMatters = if (isArabic) "ضروري لتقييم التروية والدورة الدموية" else "Required to evaluate hemodynamic perfusion stability"
            )
        }
        if (input.chestXray.isBlank() && input.ctFindings.isBlank()) {
            missing += MissingInfoItem(
                fieldName = if (isArabic) "تصوير الصدر (أشعة سينية أو مقطعية)" else "Chest Imaging (CXR / CT)",
                priority = MissingPriority.IMPORTANT,
                whyItMatters = if (isArabic) "يساعد في تحديد الارتشاحات أو الانصباب أو الاسترواح" else "Helps distinguish parenchymal infiltrates, effusion, or pneumothorax"
            )
        }
        if (input.lactateMmolL.isBlank()) {
            missing += MissingInfoItem(
                fieldName = if (isArabic) "لاكتات الدم (Lactate)" else "Serum Lactate",
                priority = MissingPriority.IMPORTANT,
                whyItMatters = if (isArabic) "مؤشر مهم لنقص تروية الأنسجة أو الإنتان" else "Supports hypoperfusion and sepsis risk evaluation"
            )
        }
        return missing
    }

    private fun extractLabeledSection(abstractText: String, labels: List<String>): String? {
        if (abstractText.isBlank()) return null
        val paragraphs = abstractText.split(Regex("\\n+"))
        for (para in paragraphs) {
            val trimmed = para.trim()
            for (label in labels) {
                if (trimmed.startsWith("$label:", ignoreCase = true)) {
                    return trimmed
                }
            }
        }
        return null
    }

    private fun detectClinicalParameters(text: String): List<String> {
        val candidates = listOf(
            "PaO2/FiO2", "PEEP", "Tidal Volume", "SpO2", "PaCO2", "PaO2",
            "FiO2", "Lactate", "ARDS", "Mechanical Ventilation", "HFNC", "NIV",
            "ECMO", "ICU LOS", "Mortality", "Sepsis"
        )
        return candidates.filter { token ->
            text.contains(token, ignoreCase = true)
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private companion object {
        private const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
        private const val DEFAULT_OPENROUTER_FREE_MODEL = "meta-llama/llama-3.3-70b-instruct:free"

        private fun buildSecondaryHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        private fun safeLogWarn(message: String) {
            try {
                Log.w(TAG, message)
            } catch (_: Throwable) {
                System.err.println("$TAG: $message")
            }
        }

        private fun extractJsonObjectString(raw: String): String {
            val trimmed = raw.trim()
            val noFence = if (trimmed.startsWith("```")) {
                val startTrimmed = trimmed.removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .trimStart()
                val endIdx = startTrimmed.lastIndexOf("```")
                if (endIdx >= 0) startTrimmed.substring(0, endIdx).trim() else startTrimmed
            } else {
                trimmed
            }
            val firstBrace = noFence.indexOf('{')
            val lastBrace = noFence.lastIndexOf('}')
            return if (firstBrace >= 0 && lastBrace > firstBrace) {
                noFence.substring(firstBrace, lastBrace + 1)
            } else {
                noFence
            }
        }
    }
}
