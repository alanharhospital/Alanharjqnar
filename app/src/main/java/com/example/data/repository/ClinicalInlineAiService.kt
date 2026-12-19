package com.example.data.repository

import android.content.Context
import com.example.core.security.AiKeyVault
import com.example.core.security.AiProviderPreferencesStore
import com.example.core.security.KeyVaultReader
import com.example.core.security.SharedPreferencesAiProviderStore
import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ResearchArticle
import com.example.domain.model.RespiratoryCapsule
import com.example.domain.nursing.NursingCarePlan
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class InlineAiActionMode {
    SIMPLIFY,
    KEY_TAKEAWAYS,
    CRITICAL_WARNINGS,
    ARABIC_NURSING_PLAN
}

enum class InlineAiStage(
    val labelAr: String,
    val labelEn: String
) {
    GEMINI("Stage 1 • Gemini AI", "Stage 1 • Gemini AI"),
    GROQ("Stage 2 • Groq Cloud AI", "Stage 2 • Groq Cloud AI"),
    OPENROUTER("Stage 3 • OpenRouter AI", "Stage 3 • OpenRouter AI"),
    LOCAL_ENGINE("Stage 4 • المحرك السريري المحلي (دون اتصال)", "Stage 4 • Offline Clinical Engine")
}

data class InlineAiTarget(
    val id: String,
    val title: String,
    val sourceLabel: String,
    val categoryBadge: String,
    val contentBody: String,
    val keywords: List<String> = emptyList(),
    val diagnosticPoints: List<String> = emptyList(),
    val managementPoints: List<String> = emptyList(),
    val warningPoints: List<String> = emptyList(),
    val isResearchStudy: Boolean = false,
    val sourceArticle: ResearchArticle? = null
) {
    companion object {
        fun fromArticle(article: ResearchArticle): InlineAiTarget = InlineAiTarget(
            id = article.articleKey,
            title = article.title,
            sourceLabel = buildString {
                append(article.journal.ifBlank { article.sourceDatabase })
                if (article.publicationDate.isNotBlank()) append(" (${article.publicationDate})")
                if (article.pmid.isNotBlank()) append(" • PMID: ${article.pmid}")
                else if (article.doi.isNotBlank()) append(" • DOI: ${article.doi}")
            },
            categoryBadge = article.publicationType.ifBlank { "PubMed Study" },
            contentBody = article.abstractText,
            keywords = article.keywords,
            isResearchStudy = true,
            sourceArticle = article
        )

        fun fromPearl(pearl: ClinicalKnowledgePearl): InlineAiTarget = InlineAiTarget(
            id = pearl.id,
            title = "${pearl.cleanBookTitle} — ${pearl.keyword}",
            sourceLabel = if (pearl.pageReference.isNotBlank()) {
                "${pearl.cleanBookTitle} (${pearl.pageReference})"
            } else if (pearl.page > 0) {
                "${pearl.cleanBookTitle} (p. ${pearl.page})"
            } else {
                pearl.cleanBookTitle
            },
            categoryBadge = pearl.categoryTag.labelEn,
            contentBody = buildString {
                append(pearl.summary)
                if (pearl.criticalPearls.isNotBlank()) {
                    append("\nCritical Pearl: ").append(pearl.criticalPearls)
                }
            },
            keywords = listOfNotNull(pearl.keyword.takeIf { it.isNotBlank() }, pearl.chapter.takeIf { it.isNotBlank() }),
            diagnosticPoints = pearl.diagnosticCriteria,
            managementPoints = pearl.pharmacotherapy,
            warningPoints = pearl.redFlags,
            isResearchStudy = false
        )

        fun fromCapsule(capsule: RespiratoryCapsule): InlineAiTarget = InlineAiTarget(
            id = capsule.id,
            title = "${capsule.primaryTopicLabel} — ${capsule.cleanSourceBookTitle}",
            sourceLabel = "${capsule.cleanSourceBookTitle} (p. ${capsule.page})",
            categoryBadge = capsule.specialty.replace('_', ' '),
            contentBody = capsule.summary,
            keywords = capsule.topics,
            isResearchStudy = false
        )

        fun fromNursingPlan(plan: NursingCarePlan): InlineAiTarget = InlineAiTarget(
            id = plan.id,
            title = "${plan.diseaseAr} (${plan.diseaseEn})",
            sourceLabel = "${plan.referenceBook} (${plan.page})",
            categoryBadge = "Brunner NANDA 5-Step",
            contentBody = plan.buildSummaryForReader(),
            keywords = listOf(plan.diseaseEn, plan.diseaseAr),
            diagnosticPoints = plan.assessment + plan.diagnosis,
            managementPoints = plan.planning + plan.interventions + plan.evaluation,
            warningPoints = plan.redFlags,
            isResearchStudy = false
        )

        fun fromCalculator(item: UnifiedCalculatorItem): InlineAiTarget {
            val def = item.definition
            return InlineAiTarget(
                id = def.id,
                title = "${def.abbreviation}: ${def.nameEn} (${def.nameAr})",
                sourceLabel = def.primaryReference,
                categoryBadge = item.respiratoryCategory?.titleAr ?: def.category.titleAr,
                contentBody = buildString {
                    append("Formula: ").append(def.formulaEn)
                    if (item.clinicalImportanceAr.isNotBlank()) append("\nالأهمية السريرية: ").append(item.clinicalImportanceAr)
                    if (item.clinicalImportanceEn.isNotBlank()) append("\nClinical Purpose: ").append(item.clinicalImportanceEn)
                    if (item.normalRangeAr.isNotBlank()) append("\nالمدى الطبيعي: ").append(item.normalRangeAr)
                    if (def.limitationsEn.isNotBlank()) append("\nLimitations: ").append(def.limitationsEn)
                },
                keywords = listOf(def.abbreviation, def.nameEn, def.nameAr) + item.searchAliases,
                diagnosticPoints = listOfNotNull(
                    item.normalRangeAr.takeIf { it.isNotBlank() },
                    item.normalRangeEn.takeIf { it.isNotBlank() }
                ),
                managementPoints = listOfNotNull(
                    item.clinicalImportanceAr.takeIf { it.isNotBlank() },
                    def.workedExampleEn.takeIf { it.isNotBlank() }
                ),
                warningPoints = listOfNotNull(
                    def.limitationsAr.takeIf { it.isNotBlank() },
                    def.limitationsEn.takeIf { it.isNotBlank() }
                ),
                isResearchStudy = false
            )
        }
    }
}

data class SynthesizedArabicNursingPlan(
    val assessmentItems: List<String> = emptyList(),
    val interventionItems: List<String> = emptyList(),
    val redFlagItems: List<String> = emptyList()
)

data class InlineAiResponse(
    val mode: InlineAiActionMode,
    val stageUsed: InlineAiStage,
    val providerDetail: String,
    val mainText: String,
    val nursingPlan: SynthesizedArabicNursingPlan? = null,
    val isOfflineEngine: Boolean = false
)

/**
 * 4-Stage Failover AI Service for in-line Discover card explanations and Arabic Nursing Care synthesis:
 * 1. Google Gemini (`GeminiScientificAssistant`)
 * 2. Groq Cloud (`OpenAiCompatibleAiProvider`)
 * 3. OpenRouter (`OpenAiCompatibleAiProvider`)
 * 4. Offline Local Clinical & Arabic Nursing Synthesis Engine (Zero-Hang, deterministic)
 */
class ClinicalInlineAiService(
    private val context: Context? = null,
    private val keyVault: KeyVaultReader? = context?.let { AiKeyVault(it.applicationContext) },
    private val prefsStore: AiProviderPreferencesStore? = context?.let { SharedPreferencesAiProviderStore(it.applicationContext) },
    private val stage1Gemini: (suspend (String, String, InlineAiTarget, Boolean) -> Result<String>)? = null,
    private val stage2Groq: (suspend (String, String) -> Result<String>)? = null,
    private val stage3OpenRouter: (suspend (String, String) -> Result<String>)? = null,
    private val tierTimeoutMs: Long = TIER_TIMEOUT_MS
) {

    suspend fun runAction(
        target: InlineAiTarget,
        mode: InlineAiActionMode,
        isArabic: Boolean
    ): InlineAiResponse = withContext(Dispatchers.Default) {
        val prompts = buildPrompts(target, mode, isArabic)
        val systemPrompt = prompts.first
        val userPrompt = prompts.second

        val cloudResult: Pair<InlineAiStage, String>? = withTimeoutOrNull(TOTAL_CEILING_MS) {
            tryGeminiStage(systemPrompt, userPrompt, target, isArabic)?.let { text ->
                return@withTimeoutOrNull InlineAiStage.GEMINI to text
            }
            tryOpenAiStage(
                stage = InlineAiStage.GROQ,
                providerId = AiProviderId.GROQ,
                defaultModel = DEFAULT_GROQ_MODEL,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                customInvoker = stage2Groq
            )?.let { text ->
                return@withTimeoutOrNull InlineAiStage.GROQ to text
            }
            tryOpenAiStage(
                stage = InlineAiStage.OPENROUTER,
                providerId = AiProviderId.OPENROUTER,
                defaultModel = DEFAULT_OPENROUTER_MODEL,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                customInvoker = stage3OpenRouter
            )?.let { text ->
                return@withTimeoutOrNull InlineAiStage.OPENROUTER to text
            }
            null
        }

        if (cloudResult != null) {
            val (stage, text) = cloudResult
            val parsedNursing = if (mode == InlineAiActionMode.ARABIC_NURSING_PLAN) {
                parseArabicNursingPlanFromText(text, target)
            } else {
                null
            }
            return@withContext InlineAiResponse(
                mode = mode,
                stageUsed = stage,
                providerDetail = if (isArabic) stage.labelAr else stage.labelEn,
                mainText = text,
                nursingPlan = parsedNursing,
                isOfflineEngine = false
            )
        }

        buildLevel4OfflineResponse(target, mode, isArabic)
    }

    private suspend fun tryGeminiStage(
        systemPrompt: String,
        userPrompt: String,
        target: InlineAiTarget,
        isArabic: Boolean
    ): String? {
        if (prefsStore != null && !prefsStore.isEnabled(AiProviderId.GEMINI)) {
            return null
        }
        return try {
            val result = withTimeoutOrNull(tierTimeoutMs) {
                if (stage1Gemini != null) {
                    stage1Gemini.invoke(systemPrompt, userPrompt, target, isArabic)
                } else {
                    val appCtx = context?.applicationContext ?: return@withTimeoutOrNull Result.failure(
                        IllegalStateException("No Android Context for Firebase AI")
                    )
                    if (FirebaseApp.getApps(appCtx).isEmpty()) {
                        return@withTimeoutOrNull Result.failure(IllegalStateException("FirebaseApp not initialized"))
                    }
                    val syntheticArticle = target.sourceArticle ?: ResearchArticle(
                        articleKey = target.id,
                        title = target.title,
                        authors = target.sourceLabel,
                        journal = target.sourceLabel,
                        publicationDate = "2026",
                        abstractText = target.contentBody,
                        keywords = target.keywords
                    )
                    GeminiScientificAssistant().discussResearchPaper(
                        article = syntheticArticle,
                        history = emptyList(),
                        userQuestion = "$systemPrompt\n\n$userPrompt",
                        isArabic = isArabic
                    )
                }
            }
            result?.getOrNull()?.trim()?.takeIf { it.length >= 24 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun tryOpenAiStage(
        stage: InlineAiStage,
        providerId: AiProviderId,
        defaultModel: String,
        systemPrompt: String,
        userPrompt: String,
        customInvoker: (suspend (String, String) -> Result<String>)?
    ): String? {
        return try {
            val result = withTimeoutOrNull(tierTimeoutMs) {
                if (customInvoker != null) {
                    return@withTimeoutOrNull customInvoker.invoke(systemPrompt, userPrompt)
                }
                val vault = keyVault ?: return@withTimeoutOrNull Result.failure(IllegalStateException("No key vault"))
                val prefs = prefsStore ?: return@withTimeoutOrNull Result.failure(IllegalStateException("No prefs"))
                if (prefs.getCooldownUntilMillis(providerId) > System.currentTimeMillis()) {
                    return@withTimeoutOrNull Result.failure(IllegalStateException("Provider in cooldown"))
                }
                val key = vault.getKey(providerId)?.trim().orEmpty()
                val allowed = !providerId.requiresConsent || prefs.hasConsent(providerId)
                if (key.isEmpty() || !allowed || !prefs.isEnabled(providerId)) {
                    return@withTimeoutOrNull Result.failure(IllegalStateException("Provider disabled or key missing"))
                }
                val model = prefs.getSelectedModelId(providerId)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: defaultModel
                OpenAiCompatibleAiProvider(providerId).generateTextCompletion(
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    apiKey = key,
                    modelId = model
                )
            }
            result?.getOrNull()?.trim()?.takeIf { it.length >= 24 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val TIER_TIMEOUT_MS = 10_000L
        private const val TOTAL_CEILING_MS = 30_000L
        // Retired by Groq on 2026-08-16 (404 model_not_found); the live production id is used instead.
        private const val DEFAULT_GROQ_MODEL = "openai/gpt-oss-120b"
        private const val DEFAULT_OPENROUTER_MODEL = "meta-llama/llama-3.3-70b-instruct:free"

        private val CLINICAL_THRESHOLD_REGEX = Regex(
            "(?:SpO2|PaO2/FiO2|P/F|MAP|pH|PaCO2|PaO2|FiO2|PEEP|Pplat|FEV1|PEFR|lactate|potassium|K\\+|Na\\+|Hb|creatinine|dose|mg/kg|mcg/kg|ml/kg|cmH2O|mmHg|mmol/L)[^.;\\n]{0,45}",
            RegexOption.IGNORE_CASE
        )

        internal fun buildPrompts(
            target: InlineAiTarget,
            mode: InlineAiActionMode,
            isArabic: Boolean
        ): Pair<String, String> {
            val langInstruction = if (mode == InlineAiActionMode.ARABIC_NURSING_PLAN || isArabic) {
                "Respond in clear, precise clinical Arabic with standard English medical terms/abbreviations in parentheses."
            } else {
                "Respond in clear, structured academic medical English."
            }

            val safetyRule = "EDUCATIONAL KNOWLEDGE SUPPORT ONLY. Never issue autonomous diagnosis or patient-specific prescription orders; frame doses and protocols strictly as textbook/study reference data."

            val systemPrompt = when (mode) {
                InlineAiActionMode.SIMPLIFY ->
                    "You are Al-Anhar Clinical AI Explainer. Explain this clinical entry simply and clearly for bedside clinicians and nursing/RT teams. $safetyRule $langInstruction"
                InlineAiActionMode.KEY_TAKEAWAYS ->
                    "You are Al-Anhar Clinical AI Explainer. Summarize the most practical clinical takeaways in concise bullet points. $safetyRule $langInstruction"
                InlineAiActionMode.CRITICAL_WARNINGS ->
                    "You are Al-Anhar Clinical AI Explainer. Extract all critical warnings, red flags, contraindications, and reference dose ranges mentioned in the source. $safetyRule $langInstruction"
                InlineAiActionMode.ARABIC_NURSING_PLAN ->
                    """
                    أنت خبير التمريض السريري المتقدم في مستشفى الأنهار التخصصي (مرجعية NANDA و Brunner & Suddarth).
                    حلّل الدراسة الحديثة المرفقة وأنشئ خطة رعاية تمريضية عملية باللغة العربية وفق الأقسام الثلاثة التالية حرفياً:
                    🔍 التقييم التمريضي (Assessment):
                    - (3-4 نقاط تقييم سريرية دقيقة مستخلصة من الدراسة)
                    💉 التدخلات التمريضية المباشرة (Nursing Interventions):
                    - (3-4 تدخلات تمريضية عملية وقابلة للتنفيذ بالمستشفى)
                    🚨 علامات الخطر والمراقبة السريرية (Red Flags):
                    - (3 علامات إنذار مبكر ومؤشرات مراقبة حرجة)
                    $safetyRule
                    """.trimIndent()
            }

            val structuredExtras = buildString {
                if (target.diagnosticPoints.isNotEmpty()) {
                    append("\nDiagnostic/Assessment Points: ").append(target.diagnosticPoints.joinToString("; "))
                }
                if (target.managementPoints.isNotEmpty()) {
                    append("\nManagement/Interventions: ").append(target.managementPoints.joinToString("; "))
                }
                if (target.warningPoints.isNotEmpty()) {
                    append("\nWarnings/Red Flags: ").append(target.warningPoints.joinToString("; "))
                }
            }

            val userPrompt = """
                TITLE: ${target.title}
                SOURCE: ${target.sourceLabel}
                CATEGORY: ${target.categoryBadge}
                KEYWORDS: ${target.keywords.joinToString(", ")}
                CONTENT:
                ${target.contentBody.take(2600)}
                $structuredExtras
            """.trimIndent()

            return systemPrompt to userPrompt
        }

        internal fun buildLevel4OfflineResponse(
            target: InlineAiTarget,
            mode: InlineAiActionMode,
            isArabic: Boolean
        ): InlineAiResponse {
            if (mode == InlineAiActionMode.ARABIC_NURSING_PLAN) {
                val plan = synthesizeOfflineArabicNursingPlan(target)
                val formattedText = buildString {
                    appendLine("🔍 التقييم التمريضي (Assessment):")
                    plan.assessmentItems.forEach { appendLine("• $it") }
                    appendLine()
                    appendLine("💉 التدخلات التمريضية المباشرة (Nursing Interventions):")
                    plan.interventionItems.forEach { appendLine("• $it") }
                    appendLine()
                    appendLine("🚨 علامات الخطر والمراقبة السريرية (Red Flags):")
                    plan.redFlagItems.forEach { appendLine("⚠ $it") }
                    appendLine()
                    append("ملاحظة تعليمية: مستخلصة آلياً من معطيات الدراسة المرجعية (${target.sourceLabel}) لدعم التثقيف التمريضي وتخضع لأوامر الطبيب المعالج.")
                }
                return InlineAiResponse(
                    mode = mode,
                    stageUsed = InlineAiStage.LOCAL_ENGINE,
                    providerDetail = if (isArabic) InlineAiStage.LOCAL_ENGINE.labelAr else InlineAiStage.LOCAL_ENGINE.labelEn,
                    mainText = formattedText,
                    nursingPlan = plan,
                    isOfflineEngine = true
                )
            }

            val bodySentences = target.contentBody
                .split(Regex("(?<=[.!?\\n])\\s+"))
                .map { it.trim() }
                .filter { it.length >= 16 }
            val extractedThresholds = CLINICAL_THRESHOLD_REGEX.findAll(target.contentBody)
                .map { it.value.trim() }
                .distinct()
                .take(5)
                .toList()

            val mainText = when (mode) {
                InlineAiActionMode.SIMPLIFY -> if (isArabic) {
                    buildString {
                        appendLine("📌 الشرح السريري المبسط — ${target.title}")
                        appendLine("المصدر: ${target.sourceLabel}")
                        appendLine()
                        val lead = bodySentences.take(3).joinToString(" ")
                            .ifBlank { target.contentBody.take(380) }
                        appendLine("• الخلاصة التنفيذية: $lead")
                        if (target.keywords.isNotEmpty()) {
                            appendLine("• المحاور السريرية الأساسية: ${target.keywords.take(5).joinToString(" • ")}")
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine("• أرقام ومؤشرات مرجعية مذكورة: ${extractedThresholds.joinToString(" | ")}")
                        }
                        append("• الاستخدام التعليمي: تهدف هذه النتيجة إلى توضيح الآلية السريرية والمعايير المرجعية للطاقم الطبي ولا تغني عن التقييم السريري المباشر.")
                    }
                } else {
                    buildString {
                        appendLine("📌 Simplified Clinical Explanation — ${target.title}")
                        appendLine("Source: ${target.sourceLabel}")
                        appendLine()
                        val lead = bodySentences.take(3).joinToString(" ")
                            .ifBlank { target.contentBody.take(380) }
                        appendLine("• Core Concept: $lead")
                        if (target.keywords.isNotEmpty()) {
                            appendLine("• Focus Domains: ${target.keywords.take(5).joinToString(" • ")}")
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine("• Referenced Parameters: ${extractedThresholds.joinToString(" | ")}")
                        }
                        append("• Educational Scope: Grounded in the indexed source text for clinical reference only.")
                    }
                }

                InlineAiActionMode.KEY_TAKEAWAYS -> if (isArabic) {
                    buildString {
                        appendLine("🎯 أهم النقاط والتوصيات العملية — ${target.title}")
                        appendLine("المصدر: ${target.sourceLabel}")
                        appendLine()
                        val points = (target.diagnosticPoints.take(2) + target.managementPoints.take(3) + bodySentences.take(4))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                            .take(5)
                        if (points.isNotEmpty()) {
                            points.forEachIndexed { idx, pt -> appendLine("${idx + 1}. $pt") }
                        } else {
                            appendLine("1. مراجعة النص المرجعي: ${target.contentBody.take(280)}")
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine()
                            append("مؤشرات عملية للمتابعة: ${extractedThresholds.joinToString(" • ")}")
                        }
                    }
                } else {
                    buildString {
                        appendLine("🎯 Key Practical Takeaways — ${target.title}")
                        appendLine("Source: ${target.sourceLabel}")
                        appendLine()
                        val points = (target.diagnosticPoints.take(2) + target.managementPoints.take(3) + bodySentences.take(4))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                            .take(5)
                        if (points.isNotEmpty()) {
                            points.forEachIndexed { idx, pt -> appendLine("${idx + 1}. $pt") }
                        } else {
                            appendLine("1. Source summary: ${target.contentBody.take(280)}")
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine()
                            append("Key Thresholds Referenced: ${extractedThresholds.joinToString(" • ")}")
                        }
                    }
                }

                InlineAiActionMode.CRITICAL_WARNINGS -> if (isArabic) {
                    buildString {
                        appendLine("⚠️ المحاذير وعلامات الخطر والجرعات المرجعية — ${target.title}")
                        appendLine("المصدر: ${target.sourceLabel}")
                        appendLine()
                        if (target.warningPoints.isNotEmpty()) {
                            appendLine("🚨 علامات الخطر والمحاذير الموثقة:")
                            target.warningPoints.forEach { appendLine("⚠ $it") }
                            appendLine()
                        }
                        val warningSentences = bodySentences.filter { s ->
                            val low = s.lowercase()
                            low.contains("warning") || low.contains("caution") || low.contains("avoid") ||
                                low.contains("contraindic") || low.contains("risk") || low.contains("mortality") ||
                                low.contains("toxicity") || low.contains("dose") || low.contains("mg/") ||
                                low.contains("mcg/") || low.contains("خطر") || low.contains("تجنب") || low.contains("جرع")
                        }.take(4)
                        if (warningSentences.isNotEmpty()) {
                            appendLine("💊 تفاصيل الجرعات والمحاذير المستخلصة من النص:")
                            warningSentences.forEach { appendLine("• $it") }
                            appendLine()
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine("📊 القيم الحدية المذكورة: ${extractedThresholds.joinToString(" | ")}")
                        }
                        if (target.warningPoints.isEmpty() && warningSentences.isEmpty() && extractedThresholds.isEmpty()) {
                            appendLine("• لم يرد ذكر جرعة رقمية صريحة في الملخص المفهرس؛ يُرجى التحقق من المرجع الكامل ومراقبة العلامات الحيوية (SpO2, MAP, RR) والاستجابة السريرية.")
                        }
                        append("تنبيه سلامة: الجرعات والمحاذير لأغراض التثقيف المرجعي فقط وتتطلب موافقة الطبيب المعالج وتعديلها لوظائف الكلى والكبد.")
                    }
                } else {
                    buildString {
                        appendLine("⚠️ Critical Warnings, Red Flags & Dosing — ${target.title}")
                        appendLine("Source: ${target.sourceLabel}")
                        appendLine()
                        if (target.warningPoints.isNotEmpty()) {
                            appendLine("🚨 Documented Red Flags:")
                            target.warningPoints.forEach { appendLine("⚠ $it") }
                            appendLine()
                        }
                        val warningSentences = bodySentences.filter { s ->
                            val low = s.lowercase()
                            low.contains("warning") || low.contains("caution") || low.contains("avoid") ||
                                low.contains("contraindic") || low.contains("risk") || low.contains("mortality") ||
                                low.contains("toxicity") || low.contains("dose") || low.contains("mg/") || low.contains("mcg/")
                        }.take(4)
                        if (warningSentences.isNotEmpty()) {
                            appendLine("💊 Extracted Safety & Dosing Details:")
                            warningSentences.forEach { appendLine("• $it") }
                            appendLine()
                        }
                        if (extractedThresholds.isNotEmpty()) {
                            appendLine("📊 Referenced Cutoffs: ${extractedThresholds.joinToString(" | ")}")
                        }
                        if (target.warningPoints.isEmpty() && warningSentences.isEmpty() && extractedThresholds.isEmpty()) {
                            appendLine("• No explicit dose thresholds were present in the indexed snippet; monitor core vitals (SpO2, MAP, RR) and verify full manuscript before clinical application.")
                        }
                        append("Safety Note: Reference values are strictly educational and require physician order verification.")
                    }
                }

                InlineAiActionMode.ARABIC_NURSING_PLAN -> ""
            }

            return InlineAiResponse(
                mode = mode,
                stageUsed = InlineAiStage.LOCAL_ENGINE,
                providerDetail = if (isArabic) InlineAiStage.LOCAL_ENGINE.labelAr else InlineAiStage.LOCAL_ENGINE.labelEn,
                mainText = mainText,
                nursingPlan = null,
                isOfflineEngine = true
            )
        }

        internal fun synthesizeOfflineArabicNursingPlan(target: InlineAiTarget): SynthesizedArabicNursingPlan {
            val combined = "${target.title} ${target.keywords.joinToString(" ")} ${target.contentBody}".lowercase()
            val titleSnippet = target.title.take(120)

            val assessments = mutableListOf<String>()
            val interventions = mutableListOf<String>()
            val redFlags = mutableListOf<String>()

            when {
                combined.contains("asthma") || combined.contains("bronchospasm") || combined.contains("bronchodilator") || combined.contains("ربو") -> {
                    assessments += "تقييم المجهود التنفسي، استخدام العضلات الإضافية، سماع الأزيز (Wheezing)، وقياس ذروة الجريان الزفيري (PEFR) وتشبع الأكسجين (SpO2) مقارنةً بمحاور الدراسة: $titleSnippet."
                    assessments += "متابعة تردد التنفس (RR)، معدل النبض، والقدرة على إكمال الجمل، مع رصد غازات الدم الشرياني (ABG) عند تفاقم ضيق التنفس."
                    interventions += "وضع المريض بوضعية الجلوس العالي (High-Fowler) لتوسيع القفص الصدري وتسهيل التهوية."
                    interventions += "إعطاء الأكسجين المعاير للحفاظ على SpO2 بين 93-95% (أو حسب بروتوكول القسم) وتجهيز موسعات القصبات الاستنشاقية الموصوفة طبياً مع التقييم قبل وبعد الجرعة."
                    interventions += "الحفاظ على ترطيب المريض ومتابعة خريطة التدبير الموصى بها في الدراسة (${target.sourceLabel}) وتوثيق استجابة المجرى الهوائي."
                    redFlags += "اختفاء الأزيز مع هدوء الصدر (Silent Chest) أو عجز المريض عن الكلام — علامة انسداد حرج وشيك."
                    redFlags += "ارتفاع PaCO2 نحو الطبيعي أو الأعلى لدى مريض لاهث (تعب عضلات التنفس) أو هبوط SpO2 < 90% رغم الأكسجين."
                    redFlags += "تخليط ذهني، نعاس، أو تباطؤ القلب (مؤشر توقف تنفسي وشيك يستدعي إبلاغ طبيب الطوارئ/العناية فوراً)."
                }

                combined.contains("pneumonia") || combined.contains("التهاب رئوي") || combined.contains("ذات الرئة") -> {
                    assessments += "تقييم العلامات الحيوية كل 2-4 ساعات (الحرارة، معدل التنفس، SpO2، الضغط الشرياني) وسماع الأصوات الرئوية وتوصيف لون وكمية القشع ضمن سياق الدراسة: $titleSnippet."
                    assessments += "رصد علامات الجفاف أو التبقع المحيطي ومستوى الوعي (تقييم معيار CURB-65 التمريضي)."
                    interventions += "رفع رأس السرير 30-45 درجة، تشجيع التنفس العميق والسعال الفعال أو تطبيق العلاج التنفسي الصدري عند اللزوم."
                    interventions += "سحب مزارع الدم والقشع قبل بدء المضادات الحيوية الموصوفة طبياً والالتزام بتوقيت الجرعات بدقة."
                    interventions += "تطبيق الأكسجين للحفاظ على الأكسجة المستهدفة وموازنة السوائل الواردة والخارجة."
                    redFlags += "تسارع التنفس الشديد RR >= 30/دقيقة أو هبوط SpO2 < 90% رغم زيادة FiO2."
                    redFlags += "هبوط الضغط الانقباضي < 90 mmHg أو ارتفاع اللاكتات (تطور إنتان مرافق)."
                    redFlags += "تشوش ذهني حاد أو انخفاض كمية البول < 0.5 مل/كغ/ساعة."
                }

                combined.contains("copd") || combined.contains("انسداد رئوي") || combined.contains("noninvasive") || combined.contains("niv") -> {
                    assessments += "مراقبة مستوى الوعي (رصد النعاس أو التثبيط الكربوني)، ومعدل التنفس، وغازات الدم الشرياني (pH, PaCO2, PaO2) المستعرضة في: $titleSnippet."
                    assessments += "تقييم تحمل المريض لقناع التهوية غير الباضعة (NIV/BiPAP) وفحص مناطق الضغط على جسر الأنف."
                    interventions += "إعطاء أكسجين مضبوط التراكيز عبر قناع Venturi لاستهداف SpO2 بين 88-92% وتجنب فرط الأكسجة."
                    interventions += "تطبيق جلسات الرذاذ الاستنشاقي بالهواء المضغوط عند اللزوم ومراقبة التزامن مع جهاز BiPAP."
                    interventions += "تثقيف المريض على تنفس الشفاه المزمومة وتوفير فترات راحة منظمة."
                    redFlags += "استمرار الحماض التنفسي pH < 7.25 رغم التهوية غير الباضعة."
                    redFlags += "تدهور الوعي، رفرفة اليدين (Asterixis)، أو عدم استقرار هيموديناميكي."
                    redFlags += "فشل التحسن خلال أول 1-2 ساعة من NIV (مؤشر استدعاء فريق التنبيب والعناية)."
                }

                combined.contains("pulmonary embolism") || combined.contains("embolism") || combined.contains("جلطة رئوية") -> {
                    assessments += "تقييم فوري للألم الصدري الجنبي، ضيق التنفس المفاجئ، تسرع القلب، وتشبع الأكسجين، بالإضافة لفحص الساقين بحثاً عن تورم أو احمرار غير متناظر ($titleSnippet)."
                    assessments += "مراقبة الضغط الشرياني والوريد الوداجي لتحري علامات إجهاد البطين الأيمن."
                    interventions += "الحفاظ على راحة المريض في الفراش مع رفع الرأس وتزويد الأكسجين لتحسين الأكسجة وتقليل جهد التنفس."
                    interventions += "تنفيذ بروتوكول مضادات التخثر الموصوفة طبياً بدقة ومراقبة زمن التخثر (aPTT / Anti-Xa) ومواضع البزل."
                    interventions += "منع تدليك الساقين وتطبيق الجوارب الضاغطة فقط إذا نصّ عليها بروتوكول الطبيب."
                    redFlags += "هبوط مفاجئ للضغط (SBP < 90 mmHg) أو غشي (علامة انصمام رئوي كتلي مهدد للحياة)."
                    redFlags += "نفث دموي غزير أو نزف حاد تحت مضادات التخثر."
                    redFlags += "تفاقم نقص الأكسجة السريع أو اضطراب النظم القلبي."
                }

                else -> {
                    val thresholdHint = CLINICAL_THRESHOLD_REGEX.findAll(target.contentBody)
                        .map { it.value.trim() }
                        .distinct()
                        .take(3)
                        .joinToString(" • ")
                    assessments += "تقييم العلامات الحيوية الشاملة (RR, SpO2, HR, BP, Temp) والأعراض السريرية الرئيسية المرتبطة بموضوع الدراسة: $titleSnippet."
                    assessments += if (thresholdHint.isNotBlank()) {
                        "متابعة المؤشرات والمعايير الحرجة المذكورة في الدراسة ($thresholdHint) وتوثيق خط الأساس التمريضي."
                    } else {
                        "تقييم التاريخ المرضي، مستوى الألم والوعي، ومخرجات الفحوصات المخبرية والتصويرية ذات الصلة."
                    }
                    if (target.keywords.isNotEmpty()) {
                        assessments += "مراقبة التغيرات الخاصة بمحاور: ${target.keywords.take(4).joinToString("، ")}."
                    }

                    interventions += "تطبيق التموضع السريري الآمن (رفع الرأس 30-45 درجة عند الحاجة التنفسية) ودعم الأكسجة والمجرى الهوائي حسب البروتوكول."
                    interventions += "تنفيذ الإجراءات التمريضية والعلاجات الدوائية الموصوفة طبياً بدقة استناداً لمستجدات الدراسة (${target.sourceLabel})."
                    interventions += "توثيق توازن السوائل الواردة والخارجة وتقديم التثقيف الصحي المبسط للمريض والأسرة حول علامات المتابعة."

                    redFlags += "انخفاض تشبع الأكسجين SpO2 < 90% أو زيادة حادة في الجهد التنفسي أو معدل التنفس."
                    redFlags += "عدم استقرار ديناميكي (هبوط الضغط الانقباضي < 90 mmHg أو MAP < 65 mmHg أو تسرع/تباطؤ قلب حاد)."
                    redFlags += "تغير مفاجئ في مستوى الوعي (GCS)، علامات نقص تروية، أو تفاعلات جانبية حادة للعلاج — إبلاغ الطبيب فوراً."
                }
            }

            return SynthesizedArabicNursingPlan(
                assessmentItems = assessments,
                interventionItems = interventions,
                redFlagItems = redFlags
            )
        }

        internal fun parseArabicNursingPlanFromText(
            rawText: String,
            target: InlineAiTarget
        ): SynthesizedArabicNursingPlan {
            val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val assessment = mutableListOf<String>()
            val interventions = mutableListOf<String>()
            val redFlags = mutableListOf<String>()

            var currentSection = 0
            for (line in lines) {
                val lower = line.lowercase()
                when {
                    line.contains("التقييم") || lower.contains("assessment") -> {
                        currentSection = 1
                        continue
                    }
                    line.contains("التدخلات") || lower.contains("intervention") -> {
                        currentSection = 2
                        continue
                    }
                    line.contains("علامات الخطر") || line.contains("المراقبة") || lower.contains("red flag") -> {
                        currentSection = 3
                        continue
                    }
                }
                val cleanBullet = line.trimStart('•', '-', '*', '⚠', '1', '2', '3', '4', '5', '.', ' ')
                    .trim()
                if (cleanBullet.length < 6) continue
                when (currentSection) {
                    1 -> assessment.add(cleanBullet)
                    2 -> interventions.add(cleanBullet)
                    3 -> redFlags.add(cleanBullet)
                }
            }

            val fallback = synthesizeOfflineArabicNursingPlan(target)
            return SynthesizedArabicNursingPlan(
                assessmentItems = assessment.ifEmpty { fallback.assessmentItems },
                interventionItems = interventions.ifEmpty { fallback.interventionItems },
                redFlagItems = redFlags.ifEmpty { fallback.redFlagItems }
            )
        }
    }
}
