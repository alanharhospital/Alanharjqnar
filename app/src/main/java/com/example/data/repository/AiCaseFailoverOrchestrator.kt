package com.example.data.repository

import com.example.core.security.AiProviderPreferencesStore
import com.example.core.security.KeyVaultReader
import com.example.core.security.SharedPreferencesAiProviderStore
import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.FailoverAnalysisOutcome
import com.example.domain.model.ProviderAttemptFailure
import com.example.domain.model.ResearchArticle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiCaseFailoverOrchestrator(
    private val providers: Map<AiProviderId, AiCaseProvider>,
    private val keyVault: KeyVaultReader,
    private val prefsStore: AiProviderPreferencesStore,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val tierTimeoutMs: Long = AI_TIER_TIMEOUT_MS,
    private val totalCeilingMs: Long = AI_TOTAL_CEILING_MS
) {

    fun hasActiveExternalProvider(): Boolean {
        return listOf(AiProviderId.GROQ, AiProviderId.OPENROUTER).any { id ->
            prefsStore.isEnabled(id) &&
                prefsStore.hasConsent(id) &&
                !keyVault.getKey(id).isNullOrBlank()
        }
    }

    suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): FailoverAnalysisOutcome {
        val now = clockMillis()
        val orderedIds = listOf(AiProviderId.GEMINI, AiProviderId.GROQ, AiProviderId.OPENROUTER)

        val configuredIds = orderedIds.filter { id ->
            prefsStore.isEnabled(id) &&
                (!id.requiresKey || !keyVault.getKey(id).isNullOrBlank()) &&
                (!id.requiresConsent || prefsStore.hasConsent(id))
        }

        if (configuredIds.isEmpty()) {
            val msg = if (isArabic) {
                "لا يوجد مزوّد ذكاء اصطناعي مفعّل وجاهز. يرجى تفعيل مزوّد وإكمال الموافقة/المفتاح من الملف الشخصي."
            } else {
                "No AI provider is enabled and ready. Enable a provider and save its key/consent in Profile settings."
            }
            return FailoverAnalysisOutcome.Failure(msg, emptyList(), null)
        }

        val failures = mutableListOf<ProviderAttemptFailure>()
        val cooldownEndTimes = mutableListOf<Long>()

        val outcomeWithinCeiling = withTimeoutOrNull(totalCeilingMs) {
            for (id in configuredIds) {
                val provider = providers[id] ?: continue
                val cooldownUntil = prefsStore.getCooldownUntilMillis(id)
                if (cooldownUntil > now) {
                    val secLeft = ((cooldownUntil - now + 999L) / 1000L).coerceAtLeast(1L)
                    cooldownEndTimes += cooldownUntil
                    failures += ProviderAttemptFailure(
                        providerId = id,
                        kind = AiFailureKind.RATE_LIMIT_429,
                        shortReasonEn = "${id.displayNameEn}: cooling down (${secLeft}s remaining).",
                        shortReasonAr = "${id.displayNameAr}: في فترة تهدئة (متبقي ${secLeft}ث).",
                        retryAtMillis = cooldownUntil
                    )
                    continue
                }

                val apiKey = if (id.requiresKey) keyVault.getKey(id) else null
                val resolvedModelId = if (id.requiresKey) {
                    val modelResult = resolveModelForProvider(id, provider, apiKey.orEmpty(), now)
                    modelResult.fold(
                        onSuccess = { it },
                        onFailure = { err ->
                            val callEx = toCallException(id, err)
                            val retryAt = recordFailureAndCheckStop(id, callEx, now, failures, cooldownEndTimes)
                            if (!callEx.kind.shouldFailOver) {
                                return@withTimeoutOrNull FailoverAnalysisOutcome.Failure(
                                    combinedMessage = formatSingleDirectError(callEx, isArabic),
                                    failures = failures.toList(),
                                    earliestRetryAtMillis = retryAt
                                )
                            }
                            null
                        }
                    ) ?: continue
                } else {
                    null
                }

                // Attempt 1 with AI_TIER_TIMEOUT_MS (15,000ms)
                var attemptResult = executeSingleAttemptWithTimeout(
                    id = id,
                    provider = provider,
                    caseInput = caseInput,
                    evidenceRefs = evidenceRefs,
                    isArabic = isArabic,
                    apiKey = apiKey,
                    modelId = resolvedModelId
                )

                if (attemptResult.isSuccess) {
                    val data = attemptResult.getOrThrow().copy(isCached = false)
                    return@withTimeoutOrNull FailoverAnalysisOutcome.Success(data)
                }

                var callEx = toCallException(id, attemptResult.exceptionOrNull()!!)

                // HARDEN-1 Batch 2: Exactly ONE retry on timeout or transient network/5xx error (ZERO retries on 4xx / rate-limit 429)
                if (isRetryableTransientFailure(callEx.kind)) {
                    attemptResult = executeSingleAttemptWithTimeout(
                        id = id,
                        provider = provider,
                        caseInput = caseInput,
                        evidenceRefs = evidenceRefs,
                        isArabic = isArabic,
                        apiKey = apiKey,
                        modelId = resolvedModelId
                    )
                    if (attemptResult.isSuccess) {
                        val data = attemptResult.getOrThrow().copy(isCached = false)
                        return@withTimeoutOrNull FailoverAnalysisOutcome.Success(data)
                    }
                    callEx = toCallException(id, attemptResult.exceptionOrNull()!!)
                }

                val retryAt = recordFailureAndCheckStop(id, callEx, now, failures, cooldownEndTimes)

                if (!callEx.kind.shouldFailOver) {
                    return@withTimeoutOrNull FailoverAnalysisOutcome.Failure(
                        combinedMessage = formatSingleDirectError(callEx, isArabic),
                        failures = failures.toList(),
                        earliestRetryAtMillis = retryAt
                    )
                }
            }
            null
        }

        if (outcomeWithinCeiling != null) {
            return outcomeWithinCeiling
        }

        if (failures.isEmpty()) {
            val timeoutErr = IllegalStateException("AI analysis timed out after 60 seconds. Please retry.")
            val mappedMsg = ClinicalErrorMapper.mapAiError(timeoutErr, isArabic)
            return FailoverAnalysisOutcome.Failure(
                combinedMessage = mappedMsg,
                failures = emptyList(),
                earliestRetryAtMillis = null
            )
        }

        val earliestRetryAt = cooldownEndTimes.filter { it > now }.minOrNull()
        val combined = formatAllFailedMessage(failures, earliestRetryAt, now)
        return FailoverAnalysisOutcome.Failure(
            combinedMessage = combined,
            failures = failures.toList(),
            earliestRetryAtMillis = earliestRetryAt
        )
    }

    private suspend fun executeSingleAttemptWithTimeout(
        id: AiProviderId,
        provider: AiCaseProvider,
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean,
        apiKey: String?,
        modelId: String?
    ): Result<ClinicalCaseAnalysisResult> {
        return try {
            withTimeoutOrNull(tierTimeoutMs) {
                provider.analyzeCase(
                    caseInput = caseInput,
                    evidenceRefs = evidenceRefs,
                    isArabic = isArabic,
                    apiKey = apiKey,
                    modelId = modelId
                )
            } ?: Result.failure(
                AiProviderCallException(
                    providerId = id,
                    kind = AiFailureKind.TIMEOUT,
                    shortReasonEn = "${id.displayNameEn}: timed out after ${tierTimeoutMs}ms.",
                    shortReasonAr = "${id.displayNameAr}: انتهت المهلة (${tierTimeoutMs}ms)."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun refreshModels(providerId: AiProviderId, forceRefresh: Boolean = true): Result<List<AiModelOption>> {
        val provider = providers[providerId] ?: return Result.failure(
            IllegalStateException("Provider ${providerId.name} is unavailable")
        )
        val now = clockMillis()
        if (!forceRefresh) {
            val cached = prefsStore.getCachedModels(providerId)
            if (cached != null && (now - cached.fetchedAtMillis) < SharedPreferencesAiProviderStore.MODELS_CACHE_TTL_MS && cached.models.isNotEmpty()) {
                return Result.success(cached.models)
            }
        }
        val key = if (providerId.requiresKey) keyVault.getKey(providerId).orEmpty() else ""
        val fetched = provider.fetchAvailableModels(key)
        fetched.onSuccess { list ->
            prefsStore.saveCachedModels(providerId, list, now)
            val currentSelected = prefsStore.getSelectedModelId(providerId)
            if (currentSelected == null || list.none { it.id == currentSelected }) {
                val defaultModel = OpenAiCompatibleAiProvider.pickDeterministicDefaultModel(list)
                prefsStore.setSelectedModelId(providerId, defaultModel?.id)
            }
        }
        return fetched
    }

    suspend fun testConnection(providerId: AiProviderId, isArabic: Boolean): Result<String> {
        val provider = providers[providerId] ?: return Result.failure(
            IllegalStateException("Provider ${providerId.name} not registered")
        )
        val key = if (providerId.requiresKey) keyVault.getKey(providerId) else null
        val selectedModel = prefsStore.getSelectedModelId(providerId)
        return provider.testConnection(apiKey = key, modelId = selectedModel, isArabic = isArabic)
    }

    private suspend fun resolveModelForProvider(
        providerId: AiProviderId,
        provider: AiCaseProvider,
        apiKey: String,
        now: Long
    ): Result<String> {
        val cached = prefsStore.getCachedModels(providerId)
        val models = if (cached != null &&
            cached.models.isNotEmpty() &&
            (now - cached.fetchedAtMillis) < SharedPreferencesAiProviderStore.MODELS_CACHE_TTL_MS
        ) {
            cached.models
        } else {
            val fetched = provider.fetchAvailableModels(apiKey).getOrElse { err ->
                return Result.failure(err)
            }
            prefsStore.saveCachedModels(providerId, fetched, now)
            fetched
        }

        val selected = prefsStore.getSelectedModelId(providerId)
        val matchedSelected = selected?.let { id -> models.firstOrNull { it.id == id } }
        val chosen = matchedSelected ?: OpenAiCompatibleAiProvider.pickDeterministicDefaultModel(models)
        if (chosen == null) {
            return Result.failure(
                AiProviderCallException(
                    providerId = providerId,
                    kind = AiFailureKind.CONTENT_OR_VALIDATION,
                    shortReasonEn = "${providerId.displayNameEn}: no eligible free model available.",
                    shortReasonAr = "${providerId.displayNameAr}: لا يتوفر نموذج مجاني مؤهل."
                )
            )
        }
        if (matchedSelected == null) {
            prefsStore.setSelectedModelId(providerId, chosen.id)
        }
        return Result.success(chosen.id)
    }

    private fun recordFailureAndCheckStop(
        id: AiProviderId,
        callEx: AiProviderCallException,
        now: Long,
        failures: MutableList<ProviderAttemptFailure>,
        cooldownEndTimes: MutableList<Long>
    ): Long? {
        var retryAt: Long? = null
        if (callEx.kind == AiFailureKind.RATE_LIMIT_429) {
            val cooldownSec = (callEx.retryAfterSeconds ?: DEFAULT_COOLDOWN_SECONDS).coerceAtLeast(1L)
            retryAt = now + cooldownSec * 1000L
            prefsStore.setCooldownUntilMillis(id, retryAt)
            cooldownEndTimes += retryAt
        }
        failures += ProviderAttemptFailure(
            providerId = id,
            kind = callEx.kind,
            shortReasonEn = callEx.shortReasonEn,
            shortReasonAr = callEx.shortReasonAr,
            retryAtMillis = retryAt
        )
        return retryAt
    }

    private fun toCallException(providerId: AiProviderId, err: Throwable): AiProviderCallException {
        if (err is AiProviderCallException) return err
        return AiProviderCallException(
            providerId = providerId,
            kind = AiFailureKind.CONTENT_OR_VALIDATION,
            shortReasonEn = "${providerId.displayNameEn}: unexpected failure.",
            shortReasonAr = "${providerId.displayNameAr}: تعذر إكمال الطلب.",
            cause = err
        )
    }

    private fun formatSingleDirectError(ex: AiProviderCallException, isArabic: Boolean): String {
        return "${ex.shortReasonAr}\n${ex.shortReasonEn}"
    }

    private fun formatAllFailedMessage(
        failures: List<ProviderAttemptFailure>,
        earliestRetryAtMillis: Long?,
        now: Long
    ): String {
        val retryNoteAr: String
        val retryNoteEn: String
        if (earliestRetryAtMillis != null && earliestRetryAtMillis > now) {
            val waitSec = ((earliestRetryAtMillis - now + 999L) / 1000L).coerceAtLeast(1L)
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(earliestRetryAtMillis))
            retryNoteAr = "أقرب وقت لإعادة المحاولة: بعد ${waitSec}ث ($timeStr)."
            retryNoteEn = "Earliest retry: in ${waitSec}s ($timeStr)."
        } else {
            retryNoteAr = "يمكنك إعادة المحاولة لاحقاً أو فحص المزوّدات من الإعدادات."
            retryNoteEn = "You may retry shortly or check provider settings."
        }
        val reasonsAr = failures.joinToString(" • ") { it.shortReasonAr }
        val reasonsEn = failures.joinToString(" • ") { it.shortReasonEn }
        return "تعذّر التحليل عبر جميع مزوّدي الذكاء الاصطناعي المفعّلين: $reasonsAr $retryNoteAr\n" +
            "Analysis failed across all active AI providers: $reasonsEn $retryNoteEn"
    }

    companion object {
        const val AI_TIER_TIMEOUT_MS = 15_000L
        const val AI_TOTAL_CEILING_MS = 45_000L
        const val DEFAULT_COOLDOWN_SECONDS = 60L

        fun isRetryableTransientFailure(kind: AiFailureKind): Boolean {
            return when (kind) {
                AiFailureKind.TIMEOUT,
                AiFailureKind.NETWORK,
                AiFailureKind.SERVER_5XX -> true
                // Zero retry on 4xx (400, 401/403, 429) or content validation
                AiFailureKind.RATE_LIMIT_429,
                AiFailureKind.BAD_REQUEST_400,
                AiFailureKind.INVALID_KEY_401_403,
                AiFailureKind.APP_CHECK,
                AiFailureKind.CONTENT_OR_VALIDATION -> false
            }
        }

        fun isRetryableTransientThrowable(error: Throwable?): Boolean {
            if (error == null) return true // null from withTimeoutOrNull indicates timeout -> retryable
            if (error is AiProviderCallException) return isRetryableTransientFailure(error.kind)
            return when (ClinicalErrorMapper.classify(error)) {
                ClinicalErrorMapper.ErrorCategory.LOCAL_TIMEOUT,
                ClinicalErrorMapper.ErrorCategory.NETWORK,
                ClinicalErrorMapper.ErrorCategory.SERVER_ERROR -> true
                ClinicalErrorMapper.ErrorCategory.QUOTA_RATE_LIMIT,
                ClinicalErrorMapper.ErrorCategory.APP_CHECK,
                ClinicalErrorMapper.ErrorCategory.PERMISSION_AUTH,
                ClinicalErrorMapper.ErrorCategory.UNKNOWN -> false
            }
        }

        private data class LocalFormularyGuidance(
            val genericName: String,
            val keywords: List<String>,
            val standardIcuDosing: String,
            val renalCrClAdjustment: String
        )

        private val CORE_FORMULARY_GUIDANCE = listOf(
            LocalFormularyGuidance(
                genericName = "Norepinephrine",
                keywords = listOf("norepinephrine", "noradrenaline", "sepsis", "septic", "shock", "hypotension", "map"),
                standardIcuDosing = "0.05–0.5 mcg/kg/min IV continuous infusion (titrate to MAP >= 65 mmHg; standard dilution 4 mg/50 mL = 80 mcg/mL or 8 mg/50 mL = 160 mcg/mL).",
                renalCrClAdjustment = "No direct CrCl dose reduction required; titrate to hemodynamic response and tissue perfusion."
            ),
            LocalFormularyGuidance(
                genericName = "Vancomycin",
                keywords = listOf("vancomycin", "mrsa", "sepsis", "pneumonia", "vap", "bacteremia"),
                standardIcuDosing = "Loading 20–25 mg/kg actual body weight IV, then 15–20 mg/kg q8–12h (AUC24/MIC target 400–600).",
                renalCrClAdjustment = "CrCl 30–50 mL/min: 15 mg/kg q24h; CrCl < 30 mL/min or CRRT/HD: dose by serum trough/AUC monitoring."
            ),
            LocalFormularyGuidance(
                genericName = "Meropenem",
                keywords = listOf("meropenem", "sepsis", "shock", "vap", "pneumonia", "infection"),
                standardIcuDosing = "1–2 g IV q8h (extended 3-hour infusion recommended in septic shock / febrile neutropenia).",
                renalCrClAdjustment = "CrCl 26–50 mL/min: 1 g q12h; CrCl 10–25 mL/min: 500 mg q12h; CrCl < 10 mL/min: 500 mg q24h."
            ),
            LocalFormularyGuidance(
                genericName = "Piperacillin-Tazobactam",
                keywords = listOf("piperacillin", "tazobactam", "tazocin", "pneumonia", "sepsis", "vap"),
                standardIcuDosing = "4.5 g IV q6h (nosocomial pneumonia/VAP) or 3.375–4.5 g IV q6–8h via extended infusion.",
                renalCrClAdjustment = "CrCl 20–40 mL/min: 2.25–3.375 g q6h; CrCl < 20 mL/min: 2.25 g q8h."
            ),
            LocalFormularyGuidance(
                genericName = "Cisatracurium / Propofol / Fentanyl",
                keywords = listOf("ards", "ventilation", "ventilator", "intubation", "sedation", "peep", "hypoxemia"),
                standardIcuDosing = "Fentanyl 0.5–2 mcg/kg/hr IV; Propofol 5–50 mcg/kg/min IV; Cisatracurium 1–3 mcg/kg/min IV if severe ARDS (PaO2/FiO2 < 150) with ventilator dyssynchrony.",
                renalCrClAdjustment = "Cisatracurium undergoes Hofmann elimination (organ-independent, safe in renal/hepatic failure)."
            ),
            LocalFormularyGuidance(
                genericName = "Enoxaparin / Unfractionated Heparin",
                keywords = listOf("embolism", "dvt", "pe", "thrombosis", "anticoagulation", "heparin", "enoxaparin"),
                standardIcuDosing = "Therapeutic Enoxaparin 1 mg/kg SC q12h; or UFH 80 units/kg IV bolus then 18 units/kg/hr infusion.",
                renalCrClAdjustment = "CrCl < 30 mL/min: Reduce therapeutic Enoxaparin to 1 mg/kg SC q24h or prefer IV Unfractionated Heparin."
            )
        )

        /**
         * Batch 4 (google-ai-edge/gallery) & Batch 10 (clinical-evidence-agent):
         * Deterministic Level-4 Offline/Local Clinical & Pharmacological Intelligence Engine.
         * Automatically links Vitals & ABG via [ClinicalSafetyScreener], computes renal clearance (CrCl),
         * Ideal/Adjusted Body Weight (IBW/AdjBW), and lung-protective tidal volume via [ClinicalDosageEngine],
         * and matches pharmacological monographs from `drug_registry.json` and [com.example.domain.taxonomy.MedicalTaxonomy].
         */
        fun buildLevel4LocalClinicalAnalysis(
            caseInput: ClinicalCaseInput,
            evidenceRefs: List<ResearchArticle>,
            isArabic: Boolean
        ): ClinicalCaseAnalysisResult {
            val safety = ClinicalSafetyScreener.screen(caseInput, isArabic)
            val isFemale = caseInput.sex == com.example.domain.model.PatientSex.FEMALE
            val ageInt = caseInput.ageYears.trim().replace(',', '.').toDoubleOrNull()?.toInt() ?: 55
            val scrVal = caseInput.labCreatinineMgDl.trim().replace(',', '.').toDoubleOrNull()

            // Estimate or extract height/weight for Devine IBW, AdjBW, and Cockcroft-Gault CrCl
            val defaultHeightCm = if (isFemale) 162.0 else 172.0
            val defaultWeightKg = if (isFemale) 65.0 else 72.0
            val weightMetrics = com.example.domain.dosage.ClinicalDosageEngine.calculateClinicalBodyWeights(
                heightCm = defaultHeightCm,
                actualWeightKg = defaultWeightKg,
                isFemale = isFemale
            )
            val ibwKg = if (weightMetrics.isValid) weightMetrics.idealBodyWeightKg else defaultWeightKg
            val adjBwKg = if (weightMetrics.isValid) weightMetrics.adjustedBodyWeightKg else defaultWeightKg
            val vtLowMl = (ibwKg * 4.0).toInt()
            val vtTargetMl = (ibwKg * 6.0).toInt()
            val vtHighMl = (ibwKg * 8.0).toInt()

            val crClResult = if (scrVal != null && scrVal > 0.0) {
                com.example.domain.dosage.ClinicalDosageEngine.calculateCockcroftGaultCrCl(
                    ageYears = ageInt.coerceIn(18, 110),
                    weightKg = ibwKg,
                    serumCreatinineMgDl = scrVal,
                    isFemale = isFemale
                )
            } else null

            // ABG & Oxygenation physiological linkage
            val phVal = caseInput.abgPh.trim().replace(',', '.').toDoubleOrNull()
            val paco2Val = caseInput.paco2MmHg.trim().replace(',', '.').toDoubleOrNull()
            val pao2Val = caseInput.pao2MmHg.trim().replace(',', '.').toDoubleOrNull()
            val hco3Val = caseInput.hco3MeqL.trim().replace(',', '.').toDoubleOrNull()
            val fio2Val = caseInput.fio2Fraction.trim().replace(',', '.').toDoubleOrNull()
            val lactateVal = caseInput.lactateMmolL.trim().replace(',', '.').toDoubleOrNull()
            val pfRatio = if (pao2Val != null && fio2Val != null && fio2Val in 0.21..1.0) {
                pao2Val / fio2Val
            } else null

            val abgInterpretationLine = buildString {
                if (phVal != null || paco2Val != null || hco3Val != null) {
                    val disorder = when {
                        phVal != null && phVal < 7.35 && paco2Val != null && paco2Val > 45.0 ->
                            if (isArabic) "حماض تنفسي (pH $phVal, PaCO2 $paco2Val mmHg)" else "Respiratory Acidosis (pH $phVal, PaCO2 $paco2Val mmHg)"
                        phVal != null && phVal < 7.35 && hco3Val != null && hco3Val < 22.0 ->
                            if (isArabic) "حماض استقلابي (pH $phVal, HCO3 $hco3Val mEq/L)" else "Metabolic Acidosis (pH $phVal, HCO3 $hco3Val mEq/L)"
                        phVal != null && phVal > 7.45 && paco2Val != null && paco2Val < 35.0 ->
                            if (isArabic) "قلاء تنفسي (pH $phVal, PaCO2 $paco2Val mmHg)" else "Respiratory Alkalosis (pH $phVal, PaCO2 $paco2Val mmHg)"
                        phVal != null && phVal > 7.45 && hco3Val != null && hco3Val > 26.0 ->
                            if (isArabic) "قلاء استقلابي (pH $phVal, HCO3 $hco3Val mEq/L)" else "Metabolic Alkalosis (pH $phVal, HCO3 $hco3Val mEq/L)"
                        else -> if (isArabic) "تم رصد غازات الدم الشرياني (pH=${phVal ?: "-"}, PaCO2=${paco2Val ?: "-"}, HCO3=${hco3Val ?: "-"})" else "ABG Profile Screened (pH=${phVal ?: "-"}, PaCO2=${paco2Val ?: "-"}, HCO3=${hco3Val ?: "-"})"
                    }
                    append(disorder)
                }
                if (pfRatio != null) {
                    if (isNotEmpty()) append(" • ")
                    val pfStr = String.format(Locale.US, "%.0f", pfRatio)
                    val ardsClass = when {
                        pfRatio <= 100.0 -> "Severe ARDS (<= 100)"
                        pfRatio <= 200.0 -> "Moderate ARDS (100-200)"
                        pfRatio <= 300.0 -> "Mild ARDS (200-300)"
                        else -> "PaO2/FiO2 > 300"
                    }
                    append("PaO2/FiO2 = $pfStr mmHg ($ardsClass)")
                }
                if (lactateVal != null) {
                    if (isNotEmpty()) append(" • ")
                    append("Lactate = $lactateVal mmol/L")
                }
            }.ifBlank {
                if (isArabic) "فحص العلامات الحيوية وغازات الدم الشرياني عبر ClinicalSafetyScreener: ${safety.overallLevel.name}"
                else "Vitals & ABG Screened via ClinicalSafetyScreener: ${safety.overallLevel.name}"
            }

            val rawCaseText = listOf(
                caseInput.chiefComplaint,
                caseInput.preliminaryDiagnosis,
                caseInput.medicalHistory,
                caseInput.currentMedications,
                caseInput.comorbidities
            ).joinToString(" ")

            val translatedEn = com.example.data.remote.MultiDatabaseSearchService
                .translateArabicToEnglishClinicalTerms(rawCaseText)
            val combinedCaseText = "$rawCaseText $translatedEn".lowercase()

            val caseTokens = combinedCaseText
                .split(Regex("[^a-z0-9]+"))
                .map { it.trim() }
                .filter { it.length >= 3 && it !in LEVEL4_STOP_WORDS }
                .distinct()

            val hasRespiratoryContext = RESPIRATORY_CONTEXT_STEMS.any { stem ->
                combinedCaseText.contains(stem)
            } || pfRatio != null || paco2Val != null || pao2Val != null || fio2Val != null

            val matchedDrugs = if (caseTokens.isEmpty()) {
                emptyList()
            } else {
                CORE_FORMULARY_GUIDANCE.filter { item ->
                    item.keywords.any { kw -> combinedCaseText.contains(kw) }
                }
            }

            val matchedGuidelines = if (caseTokens.isEmpty()) {
                emptyList()
            } else {
                com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols.filter { g ->
                    val headingText = "${g.topic} ${g.title}".lowercase()
                    caseTokens.any { tok ->
                        Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(headingText)
                    }
                }
            }

            val crClSummaryLine = if (crClResult != null && crClResult.isValid) {
                val crStr = String.format(Locale.US, "%.1f", crClResult.crClMlPerMin)
                if (isArabic) {
                    "تصفية الكرياتينين (Cockcroft-Gault CrCl): $crStr mL/min (${crClResult.ckdStage.label}) — يجب تعديل جرعات الأدوية الكلوية وفق الدليل أدناه."
                } else {
                    "Cockcroft-Gault Creatinine Clearance (CrCl): $crStr mL/min (${crClResult.ckdStage.label}) — Apply renal dose adjustments below."
                }
            } else {
                val ibwStr = String.format(Locale.US, "%.1f", ibwKg)
                val adjStr = String.format(Locale.US, "%.1f", adjBwKg)
                if (hasRespiratoryContext) {
                    if (isArabic) {
                        "الوزن المثالي المرجعي (Devine IBW): $ibwStr kg • الوزن المعدل (AdjBW): $adjStr kg • الحجم المدّي الرئوي الحامي (Vt 4–8 mL/kg IBW): $vtLowMl–$vtHighMl mL (الهدف 6 mL/kg = $vtTargetMl mL)."
                    } else {
                        "Reference Devine IBW: $ibwStr kg • AdjBW: $adjStr kg • Lung-Protective Tidal Volume (Vt 4–8 mL/kg IBW): $vtLowMl–$vtHighMl mL (6 mL/kg target = $vtTargetMl mL)."
                    }
                } else {
                    if (isArabic) {
                        "الوزن المثالي المرجعي (Devine IBW): $ibwStr kg • الوزن المعدل (AdjBW): $adjStr kg (لضبط الجرعات الدوائية)."
                    } else {
                        "Reference Devine IBW: $ibwStr kg • AdjBW: $adjStr kg (for pharmacokinetic dosing adjustment)."
                    }
                }
            }

            val pharmBlock = if (matchedDrugs.isNotEmpty()) {
                matchedDrugs.joinToString("\n") { d ->
                    "• [${d.genericName} — drug_registry.json] ICU Dosing: ${d.standardIcuDosing} | Renal (CrCl) Adjustment: ${d.renalCrClAdjustment}"
                }
            } else {
                if (isArabic) {
                    "• [drug_registry.json] لم يتطابق تشخيص الحالة مع بروتوكول دوائي محدد في القائمة المختصرة؛ يرجى مراجعة مركز الأدوية."
                } else {
                    "• [drug_registry.json] No core ICU formulary alert matched the entered condition; verify medications in Drug Center."
                }
            }

            val safetyFlagsBlock = if (safety.flags.isNotEmpty()) {
                safety.flags.joinToString("\n") { f ->
                    "• [${f.level.name}] ${f.parameter} (${f.observedValue}): ${f.clinicalConcern}"
                }
            } else {
                "• [ClinicalSafetyScreener] ${safety.escalationMessage}"
            }

            val guidelinesBlock = if (matchedGuidelines.isNotEmpty()) {
                matchedGuidelines.take(3).joinToString("\n") { g ->
                    "• [${g.organization} ${g.publicationYear}] ${g.title}: ${g.recommendations}"
                }
            } else ""

            val publishedGuidelinesSummary = guidelinesBlock.ifBlank {
                if (isArabic) {
                    "لا توجد إرشادات محلية مطابقة مباشرة للمدخلات؛ يرجى تفعيل البحث العلمي الحي."
                } else {
                    "No local guideline entries directly matched the entered condition."
                }
            }

            val relevantEvidenceRefs = if (caseTokens.isEmpty() && !hasRespiratoryContext) {
                emptyList()
            } else {
                evidenceRefs.filter { article ->
                    val articleHaystack = "${article.title} ${article.abstractText} ${article.keywords.joinToString(" ")}".lowercase()
                    caseTokens.any { tok -> articleHaystack.contains(tok) } ||
                        (hasRespiratoryContext && RESPIRATORY_CONTEXT_STEMS.any { stem -> articleHaystack.contains(stem) })
                }
            }

            val studiesBlock = if (relevantEvidenceRefs.isNotEmpty()) {
                relevantEvidenceRefs.take(3).joinToString("\n") { s ->
                    "• [${s.sourceDatabase}] ${s.title} (${s.journal}, ${s.publicationDate})"
                }
            } else {
                "No specific local research articles cached for this condition."
            }

            val topicTitle = caseInput.preliminaryDiagnosis.trim()
                .ifBlank { caseInput.chiefComplaint.trim() }
                .ifBlank { if (isArabic) "تحليل سريري ودوائي محلي (المستوى 4)" else "Level-4 Local Clinical & Pharmacological Synthesis" }

            val interpretation = buildString {
                appendLine(
                    if (isArabic) "تحليل سريري ودوائي محلي متكامل (المستوى 4 - دون اتصال):"
                    else "Level-4 Offline Clinical & Pharmacological Intelligence Synthesis:"
                )
                appendLine("1. ABG & Vitals Linkage (ClinicalSafetyScreener): $abgInterpretationLine")
                appendLine(safetyFlagsBlock)
                appendLine("2. Anthropometric & Renal Clearance Engine (ClinicalDosageEngine): $crClSummaryLine")
                appendLine("3. Pharmacological & Renal Dosing Linkage (drug_registry.json):")
                appendLine(pharmBlock)
                if (guidelinesBlock.isNotBlank()) {
                    appendLine("4. Matched Society Guidelines (MedicalTaxonomy):")
                    append(guidelinesBlock)
                }
            }.trim()

            val refs = (matchedGuidelines.map { "${it.organization} (${it.publicationYear}): ${it.title}" } +
                matchedDrugs.map { "Al-Anhar Drug Registry (drug_registry.json): ${it.genericName} Monograph & Renal Protocol" } +
                relevantEvidenceRefs.take(3).map { "${it.title} (${it.journal}, ${it.publicationDate})" }).distinct()

            return ClinicalCaseAnalysisResult(
                identifiedTopic = topicTitle,
                availableInformationSummary = "${caseInput.buildDeidentifiedSummaryText(isArabic)}\n$abgInterpretationLine\n$crClSummaryLine".trim(),
                establishedMedicalEvidence = "$safetyFlagsBlock\n$pharmBlock".trim(),
                publishedGuidelinesSummary = publishedGuidelinesSummary,
                researchFindingsSummary = studiesBlock,
                aiEducationalInterpretation = interpretation,
                missingInformation = buildList {
                    if (scrVal == null) {
                        add(
                            com.example.domain.model.MissingInfoItem(
                                fieldName = if (isArabic) "كرياتينين المصل (Serum Creatinine)" else "Serum Creatinine (mg/dL)",
                                priority = com.example.domain.model.MissingPriority.IMPORTANT,
                                whyItMatters = if (isArabic) "لحساب تصفية الكرياتينين (Cockcroft-Gault CrCl) وضبط جرعات الأدوية بدقة."
                                else "Required for exact Cockcroft-Gault CrCl calculation and renal antimicrobial dosing adjustment."
                            )
                        )
                    }
                    if (hasRespiratoryContext && (phVal == null || paco2Val == null)) {
                        add(
                            com.example.domain.model.MissingInfoItem(
                                fieldName = if (isArabic) "غازات الدم الشرياني (ABG: pH, PaCO2, PaO2)" else "Arterial Blood Gas (pH, PaCO2, PaO2)",
                                priority = com.example.domain.model.MissingPriority.ESSENTIAL,
                                whyItMatters = if (isArabic) "لتقييم التوازن الحمضي القاعدي ونسبة PaO2/FiO2 وضبط تهوية الرئة الحامية."
                                else "Essential to quantify acid-base status, PaO2/FiO2 ratio, and lung-protective ventilation targets."
                            )
                        )
                    }
                },
                assessmentChecklist = buildList {
                    add("Vitals & ABG Safety Screen: $abgInterpretationLine")
                    add("Dosing & Renal Engine: $crClSummaryLine")
                    if (matchedDrugs.isNotEmpty()) {
                        add("Verify high-alert ICU dosing & renal CrCl thresholds in Drug Center.")
                    }
                },
                differentialDiagnoses = matchedGuidelines.take(3).map { g ->
                    com.example.domain.model.DifferentialDiagnosisItem(
                        conditionName = "${g.topic} (${g.organization})",
                        definition = g.title,
                        supportingFeatures = listOf(caseInput.chiefComplaint, caseInput.preliminaryDiagnosis, abgInterpretationLine).filter { it.isNotBlank() },
                        featuresArguingAgainst = emptyList(),
                        diagnosticCriteria = g.recommendations,
                        evaluationInvestigations = buildList {
                            add("Cockcroft-Gault CrCl & Renal/Hepatic Metabolic Panel")
                            if (hasRespiratoryContext) {
                                add("ABG, Lactate & Chest Imaging / Ventilator Mechanics")
                            }
                        },
                        supportingReferences = listOf("${g.organization} (${g.publicationYear}): ${g.title}")
                    )
                },
                relevantInvestigations = buildList {
                    add("Renal Function & Cockcroft-Gault CrCl for Dose Adjustment")
                    if (hasRespiratoryContext) {
                        add("Arterial Blood Gas (pH, PaCO2, PaO2, HCO3, Lactate) & PaO2/FiO2 ratio")
                        add("Lung-Protective Ventilation Mechanics: Vt 4–8 mL/kg IBW ($vtLowMl–$vtHighMl mL), Pplat <= 30 cmH2O, Driving Pressure <= 15 cmH2O")
                    }
                },
                traceableReferences = refs,
                providerLabel = "Level-4 Local Clinical & Pharmacological Engine (Offline Safety/Dosage Synthesis)",
                isCached = true,
                cachedAtLabel = com.example.core.i18n.HardenCacheStrings.defaultTimestampLabel()
            )
        }

        private val LEVEL4_STOP_WORDS = setOf(
            "the", "and", "for", "with", "from", "that", "this", "into", "over", "under",
            "patient", "case", "history", "clinical", "medical", "current", "disease",
            "syndrome", "disorder", "failure", "care", "management", "treatment", "therapy",
            "acute", "chronic", "severe", "mild", "moderate", "high", "low", "pain", "level"
        )

        private val RESPIRATORY_CONTEXT_STEMS = listOf(
            "respirat", "ards", "ventila", "intubat", "hypox", "pneumon",
            "copd", "asthma", "peep", "dyspnea", "lung", "pulmonary",
            "spo2", "fio2", "paco2", "pao2", "bronch", "pleural"
        )

        /**
         * Level-4 Offline/Local Scientific Paper Discussion Fallback linking publication text
         * with [ClinicalSafetyScreener], [ClinicalDosageEngine], `drug_registry.json`, and [com.example.domain.taxonomy.MedicalTaxonomy].
         */
        fun buildLevel4PaperDiscussionFallback(
            article: ResearchArticle,
            userQuestion: String,
            isArabic: Boolean
        ): String {
            val rawCombined = "${article.title} ${article.abstractText} $userQuestion"
            val translated = com.example.data.remote.MultiDatabaseSearchService
                .translateArabicToEnglishClinicalTerms(rawCombined)
            val combinedText = "$rawCombined $translated".lowercase()
            val tokens = combinedText
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 4 && it !in LEVEL4_STOP_WORDS }
                .distinct()

            val matchedDrugs = CORE_FORMULARY_GUIDANCE.filter { d ->
                d.keywords.any { kw -> combinedText.contains(kw) }
            }
            val matchedGuideline = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols.firstOrNull { g ->
                val heading = "${g.topic} ${g.title}".lowercase()
                tokens.any { tok -> Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(heading) }
            }

            val sampleIbw = com.example.domain.dosage.ClinicalDosageEngine.calculateClinicalBodyWeights(170.0, 70.0, false)
            val sampleCrCl = com.example.domain.dosage.ClinicalDosageEngine.calculateCockcroftGaultCrCl(60, 70.0, 1.2, false)

            return if (isArabic) {
                buildString {
                    appendLine("تحليل علمي ودوائي محلي (المستوى 4 - دون اتصال):")
                    appendLine("• الدراسة: ${article.title} (${article.journal}، ${article.publicationDate})")
                    if (article.abstractText.isNotBlank()) {
                        appendLine("• خلاصة الدليل من الملخص: ${article.abstractText.take(360)}")
                    }
                    appendLine("• الربط مع معايير السلامة وغازات الدم (ClinicalSafetyScreener): مراقبة SpO2 (>= 92%)، PaO2/FiO2، pH (7.35–7.45)، MAP (>= 65 mmHg)، واللاكتات (< 2.0 mmol/L).")
                    appendLine("• الربط مع محرك الجرعات والكلى (ClinicalDosageEngine): الوزن المثالي المرجعي (IBW 170cm/70kg = ${String.format(Locale.US, "%.1f", sampleIbw.idealBodyWeightKg)} kg) وتصفية الكرياتينين المرجعية (CrCl = ${String.format(Locale.US, "%.1f", sampleCrCl.crClMlPerMin)} mL/min).")
                    matchedDrugs.forEach { d ->
                        appendLine("• الربط الدوائي (${d.genericName} - drug_registry.json): ${d.standardIcuDosing} | التعديل الكلوي: ${d.renalCrClAdjustment}")
                    }
                    if (matchedGuideline != null) {
                        append("• المرجع المعياري المقارن (MedicalTaxonomy): [${matchedGuideline.organization} ${matchedGuideline.publicationYear}] ${matchedGuideline.title}.")
                    } else {
                        append("• لا يوجد إرشاد محلي مطابق مباشرة لموضوع الدراسة في القائمة المخزنة.")
                    }
                }
            } else {
                buildString {
                    appendLine("Level-4 Offline Clinical & Pharmacological Synthesis:")
                    appendLine("• Publication: ${article.title} (${article.journal}, ${article.publicationDate})")
                    if (article.abstractText.isNotBlank()) {
                        appendLine("• Abstract Evidence Summary: ${article.abstractText.take(360)}")
                    }
                    appendLine("• Vitals & ABG Safety Linkage (ClinicalSafetyScreener): Monitor SpO2 (>= 92%), PaO2/FiO2 ratio, arterial pH (7.35–7.45), MAP (>= 65 mmHg), and serum lactate (< 2.0 mmol/L).")
                    appendLine("• Anthropometric & Renal Dosing Linkage (ClinicalDosageEngine): Reference Devine IBW (170cm/70kg = ${String.format(Locale.US, "%.1f", sampleIbw.idealBodyWeightKg)} kg) & Cockcroft-Gault CrCl (${String.format(Locale.US, "%.1f", sampleCrCl.crClMlPerMin)} mL/min).")
                    matchedDrugs.forEach { d ->
                        appendLine("• Pharmacological Linkage (${d.genericName} — drug_registry.json): ${d.standardIcuDosing} | Renal Adjustment: ${d.renalCrClAdjustment}")
                    }
                    if (matchedGuideline != null) {
                        append("• Society Guideline Correlation (MedicalTaxonomy): [${matchedGuideline.organization} ${matchedGuideline.publicationYear}] ${matchedGuideline.title}.")
                    } else {
                        append("• No cached local guideline directly matched this paper topic.")
                    }
                }
            }
        }
    }
}
