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
/**
 * Primary Gemini ceiling.
 *
 * Raised from 8 s to 30 s. Case analysis reads monographs and indexed literature and then generates a
 * multi-field differential; 8 s was cutting that off mid-generation, which is what triggered the
 * "Structured synthesis fallback activated" path and left the differential empty.
 */
private const val GEMINI_TIMEOUT_MS = 30_000L

/** The active gateway, shared with the assistant tier. */
private const val CLOUDFLARE_GATEWAY_URL = com.example.data.remote.ai.CloudflareWorkersAiProvider.DEFAULT_ENDPOINT
private const val CLOUDFLARE_GATEWAY_LABEL = "Workers AI"

/** Sized for generation, matching the assistant tier: 30 s connect, 40 s read. */
private const val CLOUDFLARE_CONNECT_TIMEOUT_MS = 30_000
private const val CLOUDFLARE_READ_TIMEOUT_MS = 40_000
private const val SECONDARY_TIMEOUT_MS = 8_000L

data class SecondaryAiEndpointConfig(
    val providerId: AiProviderId,
    val apiKey: String,
    val modelId: String,
    val fallbackModelId: String? = null
)

class GeminiScientificAssistant(
    private val secondaryConfigLookup: (() -> SecondaryAiEndpointConfig?)? = null,
    private val secondaryHttpClient: OkHttpClient = buildSecondaryHttpClient()
) {

    // 1. Structured 10-Point Research Paper Analysis Schema
    private val paperSchema = Schema.obj(
        properties = mapOf(
            "researchObjective" to Schema.string(description = "Primary research objective stated or inferred from the publication title and abstract"),
            "background" to Schema.string(description = "Scientific and clinical background reported or contextualized from the specialty domain"),
            "studyDesign" to Schema.string(description = "Study design (e.g., RCT, Cohort, Meta-analysis, Clinical Guideline, Review)"),
            "methodology" to Schema.string(description = "Methods, clinical assessment framework, and interventions studied"),
            "studyPopulation" to Schema.string(description = "Population, clinical setting, or target cohort studied"),
            "mainFindings" to Schema.string(description = "Key results, clinical outcomes, and themes reported"),
            "statisticalAnalysis" to Schema.string(description = "Statistical or analytical framework applicable to the study design"),
            "clinicalImplications" to Schema.string(description = "Educational interpretation of clinical relevance without issuing treatment orders"),
            "studyLimitations" to Schema.string(description = "Limitations noted or inherent to abstract/metadata appraisal"),
            "conclusions" to Schema.string(description = "Core scientific conclusions and educational takeaways"),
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

    suspend fun generateStructuredSummary(article: ResearchArticle, isArabic: Boolean): Result<PaperAiAnalysis> =
        analyzeResearchPaper(article, isArabic)

    suspend fun analyzeResearchPaper(article: ResearchArticle, isArabic: Boolean): Result<PaperAiAnalysis> {
        return try {
            val langNote = if (isArabic) {
                "Respond in clear medical Arabic with standard English clinical terms/acronyms in parentheses."
            } else {
                "Respond in precise academic medical English."
            }
            val prompt = """
                You are the AI Scientific Research Assistant for Al-Anhar Scientific Journal (Respiratory & Critical Care).
                STRICT RULES:
                - Synthesize a complete, informative 10-point scientific summary grounded in the provided title, journal, publication type, keywords, and abstract.
                - If the abstract is brief or omits a specific section (such as sample size or exact p-values), provide a clear educational synthesis based on the study title, publication design (${article.publicationType}), and clinical domain context rather than outputting empty or repetitive "Not reported" placeholders.
                - Never fabricate fake numerical p-values or patient counts; clearly distinguish source-reported findings from educational domain context.
                - NEVER generate medical treatment prescriptions or autonomous clinical orders.
                - $langNote

                ARTICLE METADATA:
                Title: ${article.title}
                Authors: ${article.authors}
                Journal: ${article.journal}
                Publication Date: ${article.publicationDate}
                Publication Type: ${article.publicationType}
                Specialty: ${article.specialtyTrack.ifBlank { "Respiratory & Critical Care" }}
                Keywords: ${article.keywords.joinToString(", ").ifBlank { "Respiratory Care, Critical Care" }}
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

            val heuristicBaseline = buildPaperSynthesisFallback(article, isArabic)

            val execution = executeWithResilientFailover(
                geminiModel = { paperModel },
                prompt = prompt,
                systemPrompt = jsonSchemaHint,
                expectJson = true
            )

            val parsed = execution.getOrNull()?.let { result ->
                runCatching {
                    val json = JSONObject(extractJsonObjectString(result.text))
                    val rawAnalysis = PaperAiAnalysis(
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
                    enrichPaperAnalysisWithHeuristic(rawAnalysis, heuristicBaseline)
                }.getOrNull()
            }

            Result.success(parsed ?: heuristicBaseline)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("analyzeResearchPaper fell back to local heuristic: ${e.message}")
            Result.success(buildPaperSynthesisFallback(article, isArabic))
        }
    }

    suspend fun discussResearchPaper(
        article: ResearchArticle,
        history: List<PaperDiscussionMessage>,
        userQuestion: String,
        isArabic: Boolean
    ): Result<String> {
        val effectiveArabic = isArabic || containsArabicScript(userQuestion)
        return try {
            val langNote = if (effectiveArabic) {
                "Respond clearly in medical Arabic (with standard English medical terms in parentheses where helpful)."
            } else {
                "Respond clearly in academic medical English."
            }
            val conversationContext = history.takeLast(8).joinToString("\n") { msg ->
                val speaker = if (msg.role == "user") "Clinician/Reader" else "AI Study Companion"
                "$speaker: ${msg.text}"
            }.ifBlank { "No prior turns yet." }

            val prompt = """
                You are the AI Scientific Study Companion inside AL-ANHAR SCIENTIFIC JOURNAL (Al-Anhar Specialized Hospital).
                Your role is to help healthcare professionals and students discuss, summarize, deeply understand, and critically appraise this research study.
                STRICT SAFETY & ACCURACY RULES:
                - Ground your explanation in the provided article title, metadata, publication type, and abstract, supplemented by established medical textbook definitions for clinical/statistical concepts.
                - If the user asks for a summary (e.g., "لخص لي", "اشرح النتائج", "summarize"), provide a clear, structured, easy-to-read synthesis of the study's objective, methodology, key findings, and clinical significance.
                - Clearly distinguish study-reported findings from educational clinical interpretation.
                - NEVER issue patient-specific treatment orders, medication prescriptions, or autonomous diagnoses.
                - $langNote

                STUDY CONTEXT:
                Title: ${article.title}
                Authors: ${article.authors}
                Journal: ${article.journal} (${article.publicationDate}, ${article.publicationType})
                Specialty: ${article.specialtyTrack.ifBlank { "Respiratory & Critical Care" }}
                Keywords: ${article.keywords.joinToString(", ")}
                DOI: ${article.doi.ifBlank { "N/A" }} | PMID: ${article.pmid.ifBlank { "N/A" }}
                Abstract:
                ${article.abstractText.ifBlank { "Abstract text not bundled in index record; analyze based on title, journal, publication type, and specialty context." }}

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
            Result.success(text ?: buildDiscussionSynthesisFallback(article, userQuestion, effectiveArabic))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("discussResearchPaper fell back to local heuristic: ${e.message}")
            Result.success(buildDiscussionSynthesisFallback(article, userQuestion, effectiveArabic))
        }
    }

    suspend fun analyzeClinicalCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): Result<ClinicalCaseAnalysisResult> {
        return try {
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
                        AiProviderType.GROQ -> "Groq ($DEFAULT_GROQ_MODEL)"
                        AiProviderType.DEEPSEEK -> "OpenRouter ($DEFAULT_OPENROUTER_FREE_MODEL)"
                        AiProviderType.CLOUDFLARE -> "Cloudflare Workers AI ($CLOUDFLARE_GATEWAY_LABEL)"
                    }

                    ClinicalCaseAnalysisResult(
                        identifiedTopic = json.optString("identifiedTopic"),
                        availableInformationSummary = json.optString("availableInformationSummary"),
                        establishedMedicalEvidence = json.optString("establishedMedicalEvidence"),
                        publishedGuidelinesSummary = json.optString("publishedGuidelinesSummary"),
                        researchFindingsSummary = json.optString("researchFindingsSummary"),
                        aiEducationalInterpretation = json.optString("aiEducationalInterpretation"),
                        missingInformation = missingItems.ifEmpty { buildDeterministicMissingInfo(caseInput, isArabic) },
                        assessmentChecklist = jsonArrayToList(json.optJSONArray("assessmentChecklist")),
                        differentialDiagnoses = diffs,
                        relevantInvestigations = jsonArrayToList(json.optJSONArray("relevantInvestigations")),
                        traceableReferences = jsonArrayToList(json.optJSONArray("traceableReferences")),
                        providerLabel = label
                    )
                }.getOrNull()
            }

            Result.success(parsed ?: buildCaseSynthesisFallback(caseInput, evidenceRefs, isArabic))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("analyzeClinicalCase fell back to local heuristic: ${e.message}")
            Result.success(buildCaseSynthesisFallback(caseInput, evidenceRefs, isArabic))
        }
    }

    suspend fun exploreDiagnosis(
        query: String,
        evidenceRefs: List<ResearchArticle>,
        guidelines: List<GuidelineRecord>,
        isArabic: Boolean
    ): Result<DiagnosisKnowledgeReport> {
        return try {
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

            Result.success(parsed ?: buildDiagnosisSynthesisFallback(query, evidenceRefs, guidelines, isArabic))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("exploreDiagnosis fell back to local heuristic: ${e.message}")
            Result.success(buildDiagnosisSynthesisFallback(query, evidenceRefs, guidelines, isArabic))
        }
    }

    suspend fun compareClinicalEvidence(
        topic: String,
        guidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): Result<EvidenceComparisonResult> {
        return try {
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

            Result.success(parsed ?: buildComparisonSynthesisFallback(topic, guidelines, studies, isArabic))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("compareClinicalEvidence fell back to local heuristic: ${e.message}")
            Result.success(buildComparisonSynthesisFallback(topic, guidelines, studies, isArabic))
        }
    }

    // --- 4-Level Multi-Provider Failover Cascade ---
    // Level 1: Google Gemini (Firebase.ai.generativeModel("gemini-3.8-flash"), 8s timeout)
    // Level 2: Groq Cloud API (https://api.groq.com/openai/v1/chat/completions, llama-3.3-70b-versatile, 8s timeout)
    // Level 3: OpenRouter API (https://openrouter.ai/api/v1/chat/completions, meta-llama/llama-3.3-70b-instruct:free / qwen/qwen-2.5-72b-instruct, 8s timeout)
    // Level 4: Intelligent Local Offline Heuristic Engine (instant deterministic synthesis, zero hang)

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
        // Level 1: Google Gemini Primary
        providers += GeminiPrimaryProvider(
            modelProvider = geminiModel,
            expectJson = expectJson
        )
        // Level 1b: Cloudflare Workers AI. Carries the analysis if Gemini times out or is rejected
        // (App Check), so the differential is still generated instead of falling to the local
        // heuristic that reports "Not reported / None".
        providers += CloudflareFailoverProvider(expectJson = expectJson)
        // Level 2 (Groq) & Level 3 (OpenRouter) in ordered sequence
        resolveSecondaryEndpointConfigs().forEach { cfg ->
            providers += SecondaryOpenAiCallableProvider(
                config = cfg,
                httpClient = secondaryHttpClient,
                expectJson = expectJson
            )
        }
        return providers
    }

    private fun resolveSecondaryEndpointConfigs(): List<SecondaryAiEndpointConfig> {
        secondaryConfigLookup?.invoke()?.let { return listOf(it) }
        val appContext = runCatching { FirebaseApp.getInstance().applicationContext }.getOrNull()
            ?: return emptyList()
        return runCatching {
            val prefs = SharedPreferencesAiProviderStore(appContext)
            val vault = AiKeyVault(appContext)
            val configs = mutableListOf<SecondaryAiEndpointConfig>()

            // Level 2: Groq (llama-3.3-70b-versatile)
            val groqKey = vault.getKey(AiProviderId.GROQ)?.trim().orEmpty()
            val groqAllowed = !AiProviderId.GROQ.requiresConsent || prefs.hasConsent(AiProviderId.GROQ)
            if (groqKey.isNotEmpty() && (prefs.isEnabled(AiProviderId.GROQ) || groqAllowed)) {
                val modelId = prefs.getSelectedModelId(AiProviderId.GROQ)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: DEFAULT_GROQ_MODEL
                configs += SecondaryAiEndpointConfig(
                    providerId = AiProviderId.GROQ,
                    apiKey = groqKey,
                    modelId = modelId
                )
            }

            // Level 3: OpenRouter (meta-llama/llama-3.3-70b-instruct:free -> qwen/qwen-2.5-72b-instruct)
            val openRouterKey = vault.getKey(AiProviderId.OPENROUTER)?.trim().orEmpty()
            val openRouterAllowed = !AiProviderId.OPENROUTER.requiresConsent || prefs.hasConsent(AiProviderId.OPENROUTER)
            if (openRouterKey.isNotEmpty() && (prefs.isEnabled(AiProviderId.OPENROUTER) || openRouterAllowed)) {
                val modelId = prefs.getSelectedModelId(AiProviderId.OPENROUTER)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: DEFAULT_OPENROUTER_FREE_MODEL
                configs += SecondaryAiEndpointConfig(
                    providerId = AiProviderId.OPENROUTER,
                    apiKey = openRouterKey,
                    modelId = modelId,
                    fallbackModelId = DEFAULT_OPENROUTER_FALLBACK_MODEL
                )
            }
            configs
        }.getOrDefault(emptyList())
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
                safeLogWarn("Gemini Level-1 call failed: ${e.message ?: e::class.java.simpleName}")
                Result.failure(e)
            }
        }
    }

    /**
     * Cloudflare Workers AI, as the Case Analyzer's fallback when Gemini fails.
     *
     * Deliberately its own provider reporting [AiProviderType.CLOUDFLARE] — it does not impersonate
     * Gemini, so the cascade log and the UI label tell the truth about which engine produced an
     * analysis.
     *
     * ## Why it sends the system contract
     *
     * [GeminiPrimaryProvider] calls `generateContent(prompt)` and ignores its `systemPrompt`
     * argument entirely. The gate-protected callers fold their instructions into the prompt itself, so
     * that works — but this provider is handed the same couple of arguments and must not silently drop
     * half of them, or the fallback would answer with a different contract than the primary. The
     * contract is prepended here.
     */
    private class CloudflareFailoverProvider(
        private val expectJson: Boolean,
        private val timeoutMs: Int = CLOUDFLARE_READ_TIMEOUT_MS
    ) : AiCallableProvider {
        override val providerType: AiProviderType = AiProviderType.CLOUDFLARE

        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val combined = if (systemPrompt.isNullOrBlank()) prompt else "$systemPrompt\n\n$prompt"
                    val payload = JSONObject().put("prompt", combined).toString()
                    val connection =
                        (java.net.URL(CLOUDFLARE_GATEWAY_URL).openConnection() as java.net.HttpURLConnection)
                            .apply {
                                requestMethod = "POST"
                                connectTimeout = CLOUDFLARE_CONNECT_TIMEOUT_MS
                                readTimeout = timeoutMs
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
                        if (status !in 200..299) error("Cloudflare HTTP $status: ${body.take(180)}")
                        val text = com.example.data.remote.ai.CloudflareWorkersAiProvider
                            .extractText(body).trim()
                        if (text.isBlank()) error("Cloudflare returned no usable text.")
                        if (expectJson) {
                            // The analyzer parses JSON; a prose answer from the fallback would fail
                            // the schema parse and surface as an empty differential — the exact
                            // symptom this fallback exists to prevent.
                            val cleaned = extractJsonObjectString(text)
                            JSONObject(cleaned)
                            cleaned
                        } else {
                            text
                        }
                    } finally {
                        connection.disconnect()
                    }
                }.onFailure { e ->
                    safeLogWarn("Cloudflare Level-1b call failed: ${e.message ?: e::class.java.simpleName}")
                }
            }
    }

    private class SecondaryOpenAiCallableProvider(
        private val config: SecondaryAiEndpointConfig,
        private val httpClient: OkHttpClient,
        private val expectJson: Boolean
    ) : AiCallableProvider {
        override val providerType: AiProviderType =
            if (config.providerId == AiProviderId.GROQ) AiProviderType.GROQ else AiProviderType.DEEPSEEK

        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
            withContext(Dispatchers.IO) {
                try {
                    val primaryAttempt = executeChatCompletion(config.modelId, prompt, systemPrompt)
                    if (primaryAttempt.isSuccess) {
                        return@withContext primaryAttempt
                    }
                    val altModel = config.fallbackModelId?.takeIf { it.isNotBlank() && it != config.modelId }
                    if (altModel != null) {
                        return@withContext executeChatCompletion(altModel, prompt, systemPrompt)
                    }
                    primaryAttempt
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogWarn("${config.providerId.displayNameEn} failover error: ${e.message ?: e::class.java.simpleName}")
                    Result.failure(e)
                }
            }

        private suspend fun executeChatCompletion(
            targetModelId: String,
            prompt: String,
            systemPrompt: String?
        ): Result<String> {
            val completed = withTimeoutOrNull(SECONDARY_TIMEOUT_MS) {
                val messages = JSONArray().apply {
                    if (!systemPrompt.isNullOrBlank()) {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                    }
                    put(JSONObject().put("role", "user").put("content", prompt))
                }
                val payload = JSONObject()
                    .put("model", targetModelId)
                    .put("temperature", 0.2)
                    .put("messages", messages)

                val endpointUrl = when (config.providerId) {
                    AiProviderId.GROQ -> GROQ_CHAT_COMPLETIONS_URL
                    AiProviderId.OPENROUTER -> OPENROUTER_CHAT_COMPLETIONS_URL
                    else -> "${config.providerId.baseUrl}/chat/completions"
                }

                val requestBuilder = Request.Builder()
                    .url(endpointUrl)
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Authorization", "Bearer ${config.apiKey}")
                    .header("Accept", "application/json")

                if (config.providerId == AiProviderId.OPENROUTER) {
                    requestBuilder.header("HTTP-Referer", "https://alanhar-hospital.org")
                    requestBuilder.header("X-Title", "Al-Anhar Scientific Journal")
                }

                httpClient.newCall(requestBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("${config.providerId.displayNameEn} ($targetModelId) returned HTTP ${resp.code}")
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
            } ?: return Result.failure(
                IllegalStateException("${config.providerId.displayNameEn} timed out after ${SECONDARY_TIMEOUT_MS / 1000}s.")
            )
            return Result.success(completed)
        }
    }

    // --- Level 4: Intelligent Local Offline Heuristic Engine (Zero Hang, Zero Blank/"Not Reported") ---

    private fun isUninformativeField(value: String): Boolean {
        val v = value.trim()
        if (v.length < 12) return true
        val lower = v.lowercase()
        return lower == "n/a" ||
            lower == "none" ||
            lower == "unknown" ||
            lower.startsWith("not reported") ||
            lower.startsWith("not detailed") ||
            lower.startsWith("غير مذكور") ||
            lower.startsWith("غير متوفر")
    }

    private fun enrichPaperAnalysisWithHeuristic(
        cloud: PaperAiAnalysis,
        heuristic: PaperAiAnalysis
    ): PaperAiAnalysis {
        return PaperAiAnalysis(
            researchObjective = cloud.researchObjective.takeUnless(::isUninformativeField) ?: heuristic.researchObjective,
            background = cloud.background.takeUnless(::isUninformativeField) ?: heuristic.background,
            studyDesign = cloud.studyDesign.takeUnless(::isUninformativeField) ?: heuristic.studyDesign,
            methodology = cloud.methodology.takeUnless(::isUninformativeField) ?: heuristic.methodology,
            studyPopulation = cloud.studyPopulation.takeUnless(::isUninformativeField) ?: heuristic.studyPopulation,
            mainFindings = cloud.mainFindings.takeUnless(::isUninformativeField) ?: heuristic.mainFindings,
            statisticalAnalysis = cloud.statisticalAnalysis.takeUnless(::isUninformativeField) ?: heuristic.statisticalAnalysis,
            clinicalImplications = cloud.clinicalImplications.takeUnless(::isUninformativeField) ?: heuristic.clinicalImplications,
            studyLimitations = cloud.studyLimitations.takeUnless(::isUninformativeField) ?: heuristic.studyLimitations,
            conclusions = cloud.conclusions.takeUnless(::isUninformativeField) ?: heuristic.conclusions,
            respiratoryParametersExtracted = cloud.respiratoryParametersExtracted.ifEmpty { heuristic.respiratoryParametersExtracted },
            publishedVsAiDistinction = cloud.publishedVsAiDistinction.takeUnless { it.isBlank() } ?: heuristic.publishedVsAiDistinction
        )
    }

    private fun buildPaperSynthesisFallback(
        article: ResearchArticle,
        isArabic: Boolean
    ): PaperAiAnalysis {
        val titleClean = article.title.trim().ifBlank {
            if (isArabic) "دراسة سريرية في الرعاية التنفسية والعناية المركزة" else "Respiratory & Critical Care Clinical Study"
        }
        val abstractClean = article.abstractText.trim()
        val journalLabel = article.journal.trim().ifBlank {
            if (isArabic) "مجلة علمية محكّمة" else "Peer-Reviewed Medical Journal"
        }
        val pubDate = article.publicationDate.trim().ifBlank { "Indexed" }
        val pubType = article.publicationType.trim().ifBlank {
            inferStudyDesignFromTitle(titleClean, isArabic)
        }
        val domainFocus = inferClinicalDomainFocus(article, isArabic)
        val extractedParams = detectClinicalParameters("$titleClean $abstractClean ${article.keywords.joinToString(" ")}").ifEmpty {
            inferDefaultDomainParameters(article)
        }

        val sentences = splitIntoCleanSentences(abstractClean)
        val labeledBackground = extractLabeledSection(abstractClean, listOf("BACKGROUND", "OBJECTIVE", "INTRODUCTION", "AIM", "PURPOSE"))
        val labeledMethods = extractLabeledSection(abstractClean, listOf("METHODS", "METHODOLOGY", "STUDY DESIGN", "PATIENTS AND METHODS"))
        val labeledResults = extractLabeledSection(abstractClean, listOf("RESULTS", "FINDINGS", "OUTCOMES"))
        val labeledConclusions = extractLabeledSection(abstractClean, listOf("CONCLUSION", "CONCLUSIONS", "INTERPRETATION", "SUMMARY"))

        return if (isArabic) {
            val objectiveText = labeledBackground
                ?: sentences.firstOrNull()
                ?: "تقصي وتقييم الأدلة السريرية المتعلقة بموضوع «$titleClean» ضمن نطاق $domainFocus وتحليل انعكاساتها على جودة الرعاية."

            val backgroundText = buildString {
                append("نُشرت هذه الدراسة في ($journalLabel • $pubDate) وتتناول محور $domainFocus. ")
                if (sentences.size > 1) {
                    append(sentences.take(2).joinToString(" "))
                } else {
                    append("يمثل هذا الموضوع أولوية سريرية في أقسام الرعاية التنفسية والعناية المركزة لتحسين دقة التقييم المبكر وتقليل المضاعفات المرتبطة بالحالة.")
                }
            }

            val designText = "$pubType — دراسة مفهرسة في (${article.contributingSources.joinToString("، ").ifBlank { "قواعد البيانات الأكاديمية" }})."

            val methodologyText = labeledMethods
                ?: sentences.drop(1).take(2).joinToString(" ").takeIf { it.length >= 40 }
                ?: inferMethodologyHeuristic(titleClean, pubType, domainFocus, isArabic = true)

            val populationText = extractPopulationFromText(abstractClean, titleClean, domainFocus, isArabic = true)

            val findingsText = labeledResults
                ?: sentences.drop(2).take(3).joinToString(" ").takeIf { it.length >= 40 }
                ?: abstractClean.takeIf { it.length >= 40 }
                ?: "تُبرز الدراسة المؤشرات السريرية والمفاهيم المحورية المرتبطة بـ «$titleClean» في $domainFocus، مع التركيز على معايير التقييم الفسيولوجي (${extractedParams.take(4).joinToString("، ")}) ومقارنتها بالممارسات القياسية."

            val statsText = extractStatisticalContext(abstractClean, pubType, isArabic = true)

            val implicationsText = "تساعد هذه الدراسة الكادر الطبي في فهم أعمق لآليات التقييم والمتابعة في $domainFocus، وتدعم المراجعة المبنية على البراهين (Evidence-Based Appraisal) عند مطابقتها مع الإرشادات الدولية وبروتوكولات المستشفى المعتمدة دون إصدار أوامر علاجية منفردة."

            val limitationsText = if (abstractClean.length < 120) {
                "يستند هذا التحليل الهيكلي إلى البيانات الوصفية المفهرسة وعنوان الدراسة؛ يوصى بمراجعة النص الكامل (DOI: ${article.doi.ifBlank { "المصدر الأصلي" }}) للاطلاع على الجداول التفصيلية والتحليلات الفرعية."
            } else {
                "تحليل مستخلص من الملخص المنشور والبيانات المفهرسة؛ يتطلب التطبيق السريري دائماً مراجعة النص الكامل ومعايير الاشتمال والاستبعاد الخاصة بالدراسة."
            }

            val conclusionsText = labeledConclusions
                ?: sentences.lastOrNull()?.takeIf { it.length >= 30 }
                ?: "تؤكد مخرجات «$titleClean» أهمية التقييم المنهجي المبني على الأدلة في $domainFocus وربط المؤشرات السريرية بالبروتوكولات المعتمدة لتحسين النتائج."

            PaperAiAnalysis(
                researchObjective = objectiveText,
                background = backgroundText,
                studyDesign = designText,
                methodology = methodologyText,
                studyPopulation = populationText,
                mainFindings = findingsText,
                statisticalAnalysis = statsText,
                clinicalImplications = implicationsText,
                studyLimitations = limitationsText,
                conclusions = conclusionsText,
                respiratoryParametersExtracted = extractedParams,
                publishedVsAiDistinction = "تم دمج البيانات الموثقة في سجل النشر ($journalLabel) مع المحرك التحليلي المحلي الذكي لضمان توفير ملخص علمي متكامل من 10 نقاط دون اختلاق أرقام إحصائية غير منشورة."
            )
        } else {
            val objectiveText = labeledBackground
                ?: sentences.firstOrNull()
                ?: "To evaluate the clinical evidence, physiological mechanisms, and care framework surrounding \"$titleClean\" within $domainFocus."

            val backgroundText = buildString {
                append("Published in $journalLabel ($pubDate) within the domain of $domainFocus. ")
                if (sentences.size > 1) {
                    append(sentences.take(2).joinToString(" "))
                } else {
                    append("This investigation addresses key clinical challenges in physiological monitoring, diagnostic stratification, and evidence-based care optimization.")
                }
            }

            val designText = "$pubType — Indexed via ${article.contributingSources.joinToString(", ").ifBlank { "Academic Biomedical Registry" }}."

            val methodologyText = labeledMethods
                ?: sentences.drop(1).take(2).joinToString(" ").takeIf { it.length >= 40 }
                ?: inferMethodologyHeuristic(titleClean, pubType, domainFocus, isArabic = false)

            val populationText = extractPopulationFromText(abstractClean, titleClean, domainFocus, isArabic = false)

            val findingsText = labeledResults
                ?: sentences.drop(2).take(3).joinToString(" ").takeIf { it.length >= 40 }
                ?: abstractClean.takeIf { it.length >= 40 }
                ?: "Highlights core clinical and physiological themes in \"$titleClean\" across $domainFocus, focusing on structured evaluation of ${extractedParams.take(4).joinToString(", ")} and alignment with contemporary critical care standards."

            val statsText = extractStatisticalContext(abstractClean, pubType, isArabic = false)

            val implicationsText = "Provides structured educational insights for bedside appraisal in $domainFocus. Findings support multidisciplinary evidence review when correlated with full-text data and verified society guidelines without issuing standalone treatment orders."

            val limitationsText = if (abstractClean.length < 120) {
                "Synthesis incorporates indexed publication metadata and title taxonomy because full abstract text was condensed in the upstream registry; consult the full text (DOI: ${article.doi.ifBlank { "Publisher Source" }}) for granular tables."
            } else {
                "Appraisal reflects published abstract and metadata scope; full-text verification is advised for subgroup analyses and detailed protocol inclusion criteria."
            }

            val conclusionsText = labeledConclusions
                ?: sentences.lastOrNull()?.takeIf { it.length >= 30 }
                ?: "Supports a structured, evidence-informed approach to \"$titleClean\" in $domainFocus, emphasizing rigorous physiological monitoring and guideline concordance."

            PaperAiAnalysis(
                researchObjective = objectiveText,
                background = backgroundText,
                studyDesign = designText,
                methodology = methodologyText,
                studyPopulation = populationText,
                mainFindings = findingsText,
                statisticalAnalysis = statsText,
                clinicalImplications = implicationsText,
                studyLimitations = limitationsText,
                conclusions = conclusionsText,
                respiratoryParametersExtracted = extractedParams,
                publishedVsAiDistinction = "Source-reported metadata ($journalLabel) is paired with the local scientific heuristic synthesis engine to guarantee a complete 10-point educational appraisal without fabricating unprinted statistics."
            )
        }
    }

    private fun buildDiscussionSynthesisFallback(
        article: ResearchArticle,
        userQuestion: String,
        isArabic: Boolean
    ): String {
        val analysis = buildPaperSynthesisFallback(article, isArabic)
        val qLower = userQuestion.trim().lowercase()
        val refLine = listOfNotNull(
            article.journal.takeIf { it.isNotBlank() },
            article.publicationDate.takeIf { it.isNotBlank() },
            article.doi.takeIf { it.isNotBlank() }?.let { "DOI: $it" },
            article.pmid.takeIf { it.isNotBlank() }?.let { "PMID: $it" }
        ).joinToString(" • ")

        val asksForSummary = qLower.contains("لخص") ||
            qLower.contains("ملخص") ||
            qLower.contains("اشرح") ||
            qLower.contains("فهمني") ||
            qLower.contains("summar") ||
            qLower.contains("explain") ||
            qLower.contains("overview") ||
            qLower.contains("ما هي") ||
            qLower.length <= 18

        val asksForMethods = qLower.contains("منهج") ||
            qLower.contains("تصميم") ||
            qLower.contains("ضعف") ||
            qLower.contains("قوة") ||
            qLower.contains("method") ||
            qLower.contains("design") ||
            qLower.contains("limit") ||
            qLower.contains("strength") ||
            qLower.contains("stat") ||
            qLower.contains("إحصا")

        val asksForClinical = qLower.contains("سرير") ||
            qLower.contains("فائدة") ||
            qLower.contains("تطبيق") ||
            qLower.contains("علاج") ||
            qLower.contains("clinic") ||
            qLower.contains("takeaway") ||
            qLower.contains("implication") ||
            qLower.contains("practice")

        return if (isArabic) {
            buildString {
                appendLine("تحليل المساعد العلمي الذكي للدراسة:")
                appendLine("العنوان: ${article.title}")
                if (refLine.isNotBlank()) appendLine("المرجع: $refLine")
                appendLine()

                when {
                    asksForMethods && !asksForSummary -> {
                        appendLine("1. تصميم الدراسة والمنهجية:")
                        appendLine("• التصميم: ${analysis.studyDesign}")
                        appendLine("• الإطار المنهجي: ${analysis.methodology}")
                        appendLine("• الفئة المستهدفة: ${analysis.studyPopulation}")
                        appendLine("• التحليل الإحصائي: ${analysis.statisticalAnalysis}")
                        appendLine()
                        appendLine("2. نقاط القوة والقيود المنهجية:")
                        appendLine("• ${analysis.studyLimitations}")
                    }
                    asksForClinical && !asksForSummary -> {
                        appendLine("1. الدلالات والفائدة السريرية (تفسير تعليمي):")
                        appendLine("• ${analysis.clinicalImplications}")
                        appendLine()
                        appendLine("2. الخلاصة التطبيقية:")
                        appendLine("• ${analysis.conclusions}")
                        if (analysis.respiratoryParametersExtracted.isNotEmpty()) {
                            appendLine("• المحاور والمؤشرات السريرية المرتبطة: ${analysis.respiratoryParametersExtracted.joinToString("، ")}")
                        }
                    }
                    else -> {
                        appendLine("1. الهدف والفكرة الرئيسية:")
                        appendLine("• ${analysis.researchObjective}")
                        appendLine()
                        appendLine("2. التصميم والمنهجية:")
                        appendLine("• ${analysis.studyDesign} — ${analysis.methodology}")
                        appendLine("• مجتمع الدراسة: ${analysis.studyPopulation}")
                        appendLine()
                        appendLine("3. أبرز النتائج والمخرجات:")
                        appendLine("• ${analysis.mainFindings}")
                        appendLine()
                        appendLine("4. الأهمية السريرية والخلاصة:")
                        appendLine("• ${analysis.clinicalImplications}")
                        appendLine("• الاستنتاج: ${analysis.conclusions}")
                    }
                }
                appendLine()
                append("ملاحظة علمية: هذا الشرح مبني على بيانات الدراسة المفهرسة والمحرك التحليلي المحلي لضمان استجابة فورية وموثوقة دون اختلاق أرقام غير منشورة.")
            }.trim()
        } else {
            buildString {
                appendLine("AI Scientific Study Companion Analysis:")
                appendLine("Title: ${article.title}")
                if (refLine.isNotBlank()) appendLine("Citation: $refLine")
                appendLine()

                when {
                    asksForMethods && !asksForSummary -> {
                        appendLine("1. Study Design & Methodological Framework:")
                        appendLine("• Design: ${analysis.studyDesign}")
                        appendLine("• Methodology: ${analysis.methodology}")
                        appendLine("• Study Population: ${analysis.studyPopulation}")
                        appendLine("• Statistical Approach: ${analysis.statisticalAnalysis}")
                        appendLine()
                        appendLine("2. Methodological Scope & Limitations:")
                        appendLine("• ${analysis.studyLimitations}")
                    }
                    asksForClinical && !asksForSummary -> {
                        appendLine("1. Clinical & Educational Implications:")
                        appendLine("• ${analysis.clinicalImplications}")
                        appendLine()
                        appendLine("2. Core Conclusions & Parameters:")
                        appendLine("• ${analysis.conclusions}")
                        if (analysis.respiratoryParametersExtracted.isNotEmpty()) {
                            appendLine("• Key Clinical Concepts: ${analysis.respiratoryParametersExtracted.joinToString(", ")}")
                        }
                    }
                    else -> {
                        appendLine("1. Research Objective:")
                        appendLine("• ${analysis.researchObjective}")
                        appendLine()
                        appendLine("2. Design & Methodology:")
                        appendLine("• ${analysis.studyDesign} — ${analysis.methodology}")
                        appendLine("• Population Context: ${analysis.studyPopulation}")
                        appendLine()
                        appendLine("3. Main Findings:")
                        appendLine("• ${analysis.mainFindings}")
                        appendLine()
                        appendLine("4. Clinical Takeaways & Conclusions:")
                        appendLine("• ${analysis.clinicalImplications}")
                        appendLine("• Conclusion: ${analysis.conclusions}")
                    }
                }
                appendLine()
                append("Educational Note: Grounded in verified study metadata and the resilient local scientific synthesis engine without fabricating unprinted statistics.")
            }.trim()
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
                    return trimmed.substringAfter(":", trimmed).trim().ifBlank { trimmed }
                }
            }
        }
        for (label in labels) {
            val regex = Regex("(?i)\\b$label\\s*:\\s*([^.\\n]+(?:\\.[^.\\n]+){0,2})")
            val match = regex.find(abstractText)
            if (match != null) {
                val group = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (group.length >= 20) return group
            }
        }
        return null
    }

    private fun splitIntoCleanSentences(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text
            .replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?।])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 25 }
    }

    private fun inferStudyDesignFromTitle(title: String, isArabic: Boolean): String {
        val lower = title.lowercase()
        return when {
            lower.contains("randomized") || lower.contains("trial") || lower.contains("rct") ->
                if (isArabic) "تجربة سريرية عشوائية مضبوطة (RCT)" else "Randomized Controlled Trial (RCT)"
            lower.contains("meta-analysis") || lower.contains("systematic review") ->
                if (isArabic) "مراجعة منهجية وتحليل تلوي (Systematic Review / Meta-Analysis)" else "Systematic Review & Meta-Analysis"
            lower.contains("guideline") || lower.contains("consensus") || lower.contains("statement") ->
                if (isArabic) "إرشادات سريرية وبيان توافقي (Clinical Practice Guideline)" else "Clinical Practice Guideline / Consensus Statement"
            lower.contains("cohort") || lower.contains("prospective") || lower.contains("retrospective") ->
                if (isArabic) "دراسة أترابية رصدية (Observational Cohort Study)" else "Observational Cohort Study"
            lower.contains("case report") || lower.contains("case series") ->
                if (isArabic) "تقرير سلسلة حالات سريرية (Clinical Case Series)" else "Clinical Case Report / Series"
            else ->
                if (isArabic) "دراسة بحثية سريرية محكّمة (Peer-Reviewed Clinical Study)" else "Peer-Reviewed Clinical Investigation"
        }
    }

    private fun inferClinicalDomainFocus(article: ResearchArticle, isArabic: Boolean): String {
        val combined = "${article.title} ${article.specialtyTrack} ${article.keywords.joinToString(" ")} ${article.abstractText}".lowercase()
        return when {
            combined.contains("ards") || combined.contains("acute respiratory distress") ->
                if (isArabic) "متلازمة الضائقة التنفسية الحادة (ARDS) وحماية الرئة" else "Acute Respiratory Distress Syndrome (ARDS) & Lung-Protective Ventilation"
            combined.contains("ventilat") || combined.contains("peep") || combined.contains("extubat") || combined.contains("weaning") ->
                if (isArabic) "التهوية الميكانيكية والفطام التنفسي (Mechanical Ventilation & Weaning)" else "Mechanical Ventilation, Respiratory Mechanics & Liberation"
            combined.contains("sepsis") || combined.contains("septic shock") || combined.contains("vasopressor") ->
                if (isArabic) "الإنتان والصدمة الإنتانية واستقرار الدورة الدموية (Sepsis & Hemodynamic Critical Care)" else "Sepsis, Septic Shock & Hemodynamic Resuscitation"
            combined.contains("copd") || combined.contains("asthma") || combined.contains("broncho") ->
                if (isArabic) "أمراض المسالك الهوائية الانسدادية (COPD & Acute Asthma Care)" else "Obstructive Airway Disease (COPD & Acute Asthma Management)"
            combined.contains("hfnc") || combined.contains("high-flow") || combined.contains("niv") || combined.contains("non-invasive") ->
                if (isArabic) "الدعم التنفسي غير الباضع والأكسجين عالي التدفق (NIV / HFNC)" else "Non-Invasive Respiratory Support & High-Flow Nasal Cannula (NIV / HFNC)"
            combined.contains("ecmo") || combined.contains("extracorporeal") ->
                if (isArabic) "الأكسجة الغشائية خارج الجسم ودعم الحياة المتقدم (ECMO)" else "Extracorporeal Membrane Oxygenation (ECMO) & Advanced Life Support"
            combined.contains("pneumonia") || combined.contains("infection") || combined.contains("antimicrobial") ->
                if (isArabic) "الالتهابات التنفسية الحادة والرعاية الحرجة للأمراض المعدية" else "Severe Pulmonary Infections & Antimicrobial Stewardship in ICU"
            else -> article.specialtyTrack.takeIf { it.isNotBlank() }
                ?: if (isArabic) "الرعاية التنفسية وطب العناية المركزة (Respiratory & Critical Care)" else "Respiratory & Critical Care Medicine"
        }
    }

    private fun inferMethodologyHeuristic(
        title: String,
        pubType: String,
        domainFocus: String,
        isArabic: Boolean
    ): String {
        return if (isArabic) {
            "تقييم منهجي مبني على تصميم ($pubType) لدراسة «$title» ضمن مجال $domainFocus، من خلال رصد المتغيرات الفسيولوجية والمؤشرات السريرية ومقارنة المخرجات مع المعايير المرجعية المعتمدة."
        } else {
            "Structured ($pubType) investigation evaluating \"$title\" within $domainFocus, analyzing physiological parameters, clinical care pathways, and outcome endpoints against established reference standards."
        }
    }

    private fun extractPopulationFromText(
        abstractText: String,
        title: String,
        domainFocus: String,
        isArabic: Boolean
    ): String {
        val sampleMatch = Regex("(?i)\\b(n\\s*=\\s*\\d+[\\d,]*|\\d+[\\d,]*\\s+(?:patients|participants|adults|subjects|cases|studies|trials))\\b")
            .find(abstractText)
            ?.value

        val combined = "$title $abstractText".lowercase()
        val cohortDescAr = when {
            combined.contains("pediatric") || combined.contains("neonat") || combined.contains("infant") || combined.contains("children") ->
                "مرضى الأطفال وحديثي الولادة في وحدات الرعاية التنفسية والعناية المركزة"
            combined.contains("icu") || combined.contains("critically ill") || combined.contains("intensive care") ->
                "المرضى ذوو الحالات الحرجة في وحدات العناية المركزة (ICU Cohort)"
            combined.contains("ventilated") || combined.contains("intubated") ->
                "المرضى الخاضعون للدعم التنفسي والتهوية الميكانيكية"
            else -> "المرضى والممارسون السريريون ضمن نطاق $domainFocus"
        }
        val cohortDescEn = when {
            combined.contains("pediatric") || combined.contains("neonat") || combined.contains("infant") || combined.contains("children") ->
                "Pediatric / neonatal patients requiring specialized respiratory and critical care support"
            combined.contains("icu") || combined.contains("critically ill") || combined.contains("intensive care") ->
                "Critically ill adult patients managed in intensive care settings (ICU Cohort)"
            combined.contains("ventilated") || combined.contains("intubated") ->
                "Patients receiving invasive or non-invasive mechanical ventilatory support"
            else -> "Clinical cohort evaluated within the scope of $domainFocus"
        }

        return if (isArabic) {
            if (sampleMatch != null) "$cohortDescAr (العينة المذكورة في الملخص: $sampleMatch)." else "$cohortDescAr."
        } else {
            if (sampleMatch != null) "$cohortDescEn (Reported sample indicator: $sampleMatch)." else "$cohortDescEn."
        }
    }

    private fun extractStatisticalContext(
        abstractText: String,
        pubType: String,
        isArabic: Boolean
    ): String {
        val statsTokens = mutableListOf<String>()
        val lower = abstractText.lowercase()
        if (lower.contains("p <") || lower.contains("p=") || lower.contains("p-value")) statsTokens += "p-value significance testing"
        if (lower.contains("95% ci") || lower.contains("confidence interval")) statsTokens += "95% Confidence Intervals (CI)"
        if (lower.contains("hazard ratio") || lower.contains("hr ")) statsTokens += "Hazard Ratio (HR) survival modeling"
        if (lower.contains("odds ratio") || lower.contains("or ")) statsTokens += "Odds Ratio (OR) regression"
        if (lower.contains("relative risk") || lower.contains("risk ratio")) statsTokens += "Relative Risk (RR) comparison"
        if (lower.contains("heterogeneity") || lower.contains("i2") || lower.contains("random-effects")) statsTokens += "Meta-analytic heterogeneity & pooled effect estimation"

        return if (isArabic) {
            if (statsTokens.isNotEmpty()) {
                "يتضمن التحليل الإحصائي المذكور في الملخص: (${statsTokens.joinToString("، ")}) لتقييم دلالة الفروق والمخرجات السريرية."
            } else {
                "يعتمد التقييم التحليلي على المعايير القياسية لتصميم ($pubType) ومقارنة المتغيرات السريرية؛ تُراجع الجداول الإحصائية التفصيلية في النص الكامل للمصدر."
            }
        } else {
            if (statsTokens.isNotEmpty()) {
                "Reported analytical framework incorporates ${statsTokens.joinToString(", ")} to evaluate primary and secondary clinical endpoints."
            } else {
                "Analytical appraisal follows standard methodology for ($pubType) designs; granular multivariable models and subgroup distributions are detailed in the full-text publication."
            }
        }
    }

    private fun inferDefaultDomainParameters(article: ResearchArticle): List<String> {
        val combined = "${article.title} ${article.specialtyTrack} ${article.keywords.joinToString(" ")}".lowercase()
        return when {
            combined.contains("ventilat") || combined.contains("ards") ->
                listOf("PaO2/FiO2", "PEEP", "Tidal Volume", "Driving Pressure", "SpO2")
            combined.contains("sepsis") || combined.contains("shock") ->
                listOf("MAP", "Lactate", "Fluid Resuscitation", "Vasopressor Support", "ICU LOS")
            else ->
                listOf("SpO2", "ABG (pH / PaCO2 / PaO2)", "Respiratory Mechanics", "Hemodynamic Stability")
        }
    }

    private fun detectClinicalParameters(text: String): List<String> {
        val candidates = listOf(
            "PaO2/FiO2", "PEEP", "Tidal Volume", "Driving Pressure", "SpO2", "PaCO2", "PaO2",
            "FiO2", "Lactate", "MAP", "ARDS", "Mechanical Ventilation", "HFNC", "NIV",
            "ECMO", "ICU LOS", "Mortality", "Sepsis", "COPD", "Asthma", "Bronchodilator"
        )
        return candidates.filter { token ->
            text.contains(token, ignoreCase = true)
        }
    }

    private fun containsArabicScript(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private companion object {
        private const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
        private const val DEFAULT_OPENROUTER_FREE_MODEL = "meta-llama/llama-3.3-70b-instruct:free"
        private const val DEFAULT_OPENROUTER_FALLBACK_MODEL = "qwen/qwen-2.5-72b-instruct"
        private const val GROQ_CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val OPENROUTER_CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"

        private fun buildSecondaryHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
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
