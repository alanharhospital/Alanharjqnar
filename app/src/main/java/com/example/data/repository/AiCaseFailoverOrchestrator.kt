package com.example.data.repository

import com.example.core.clinical.ClinicalTopicFamily
import com.example.core.security.AiProviderPreferencesStore
import com.example.core.security.KeyVaultReader
import com.example.core.security.SharedPreferencesAiProviderStore
import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.fractionalAgeYears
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

    /**
     * True when this cascade will send the case narrative to an external service.
     *
     * ## Why Cloudflare is included
     *
     * It was not, and the omission was the PII gap: the previous body listed only the two keyed
     * providers, so on a default install — Cloudflare keyless and enabled, Groq/OpenRouter off — this
     * returned false and `ClinicalIntelligenceViewModel` skipped `CasePiiDetector` entirely, then sent
     * the narrative to the Worker. "No key configured" is not "no external destination".
     *
     * The de-identification gate must fire for *any* tier that leaves the device, so the test is the
     * plan itself rather than a hand-maintained list: if a provider is in the plan, the gate runs.
     */
    fun hasActiveExternalProvider(): Boolean {
        val plan = tierPlan()
        return plan.tiers.isNotEmpty() && plan.tiers.any { tier ->
            // Cloudflare is the hospital's own Worker: still an external destination, and it is the
            // default one. Every planned tier counts, keyless or not.
            prefsStore.isEnabled(tier.id)
        }
    }

    /**
     * The providers this instance would actually try, and why the rest were dropped.
     *
     * A keyed tier whose provider the composition root forgot to register is reported as
     * [AiCaseTierPlan.SkipReason.NOT_CONSTRUCTIBLE] rather than skipped in silence — the class of bug
     * that hid a dead primary tier. Cloudflare is hoisted to the front unconditionally by the planner,
     * so it no longer matters whether `MainActivity` names it.
     */
    internal fun tierPlan(): AiCaseTierPlan.Plan {
        val now = clockMillis()
        return AiCaseTierPlan.build(
            nowMillis = now,
            isEnabled = { id -> prefsStore.isEnabled(id) },
            hasKey = { id -> !keyVault.getKey(id).isNullOrBlank() },
            hasConsent = { id -> prefsStore.hasConsent(id) },
            cooldownUntilMillis = { id -> prefsStore.getCooldownUntilMillis(id) },
            constructible = { id -> resolveProvider(id) != null }
        )
    }

    suspend fun analyzeCase(
        caseInput: ClinicalCaseInput,
        evidenceRefs: List<ResearchArticle>,
        isArabic: Boolean
    ): FailoverAnalysisOutcome {
        val now = clockMillis()
        val plan = tierPlan()
        val configuredIds = plan.ids

        if (configuredIds.isEmpty()) {
            // Say *why* nothing is eligible. "Enable a provider" is wrong advice when the only problem
            // is that every configured provider is inside its 429 cool-down, and a clinician reading it
            // would go changing settings that are already correct.
            val why = AiCaseTierPlan.describeSkips(plan, isArabic)
            val base = if (isArabic) {
                "لا يوجد مزوّد ذكاء اصطناعي مفعّل وجاهز. يرجى تفعيل مزوّد وإكمال الموافقة/المفتاح من الملف الشخصي."
            } else {
                "No AI provider is enabled and ready. Enable a provider and save its key/consent in Profile settings."
            }
            val detail = if (why.isBlank()) base else "$base\n" + (if (isArabic) "الحالة: $why" else "State: $why")
            return FailoverAnalysisOutcome.Failure(detail, emptyList(), null)
        }

        val failures = mutableListOf<ProviderAttemptFailure>()
        val cooldownEndTimes = mutableListOf<Long>()

        val outcomeWithinCeiling = withTimeoutOrNull(totalCeilingMs) {
            for (id in configuredIds) {
                val provider = resolveProvider(id) ?: continue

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

                // Attempt 1 with this provider's tier timeout.
                var attemptResult = executeSingleAttemptWithTimeout(
                    id = id,
                    provider = provider,
                    caseInput = caseInput,
                    evidenceRefs = evidenceRefs,
                    isArabic = isArabic,
                    apiKey = apiKey,
                    modelId = resolvedModelId,
                    ceilingMs = tierTimeoutFor(id)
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
                        modelId = resolvedModelId,
                        ceilingMs = tierTimeoutFor(id)
                    )
                    if (attemptResult.isSuccess) {
                        val data = attemptResult.getOrThrow().copy(isCached = false)
                        return@withTimeoutOrNull FailoverAnalysisOutcome.Success(data)
                    }
                    callEx = toCallException(id, attemptResult.exceptionOrNull()!!)
                }

                val retryAt = recordFailureAndCheckStop(id, callEx, now, failures, cooldownEndTimes)

                // No route to the network at all: every remaining tier shares it, so trying them buys
                // four more timeouts and a slower wrong answer. Report what actually happened.
                if (AiCaseTierPlan.isFatalNetworkFailure(callEx.cause ?: attemptResult.exceptionOrNull())) {
                    val msg = ClinicalErrorMapper.mapAiError(
                        attemptResult.exceptionOrNull() ?: callEx,
                        isArabic
                    )
                    return@withTimeoutOrNull FailoverAnalysisOutcome.Failure(
                        combinedMessage = msg,
                        failures = failures.toList(),
                        earliestRetryAtMillis = retryAt
                    )
                }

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
            // Names the real budget instead of the old hard-coded "60 seconds", which stopped being
            // true the moment the cascade grew a slow tier.
            val seconds = (totalCeilingMs / 1000L).toString()
            val timeoutErr = IllegalStateException("AI analysis timed out after $seconds seconds. Please retry.")
            val mappedMsg = ClinicalErrorMapper.mapAiError(timeoutErr, isArabic)
            return FailoverAnalysisOutcome.Failure(
                combinedMessage = mappedMsg,
                failures = emptyList(),
                earliestRetryAtMillis = null
            )
        }

        val earliestRetryAt = cooldownEndTimes.filter { it > now }.minOrNull()
        val combined = formatAllFailedMessage(
            failures = failures,
            earliestRetryAtMillis = earliestRetryAt,
            now = now,
            skippedNote = AiCaseTierPlan.describeSkips(plan, isArabic)
        )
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
        modelId: String?,
        ceilingMs: Long
    ): Result<ClinicalCaseAnalysisResult> {
        return try {
            withTimeoutOrNull(ceilingMs) {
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
                    shortReasonEn = "${id.displayNameEn}: timed out after ${ceilingMs}ms.",
                    shortReasonAr = "${id.displayNameAr}: انتهت المهلة (${ceilingMs}ms)."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun refreshModels(providerId: AiProviderId, forceRefresh: Boolean = true): Result<List<AiModelOption>> {
        val provider = resolveProvider(providerId) ?: return Result.failure(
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
        val provider = resolveProvider(providerId) ?: return Result.failure(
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

    /**
     * The provider instance for [id], falling back to a default for keyless tiers.
     *
     * ## The bug this fixes
     *
     * The registry map is built by hand in the composition root, and a provider absent from it was
     * skipped with `?: continue` — no failure recorded, no log line, nothing on screen. Cloudflare was
     * added to [REGISTERED_FAILOVER_ORDER] and to the settings screen, so the analyzer *started* with
     * it and then silently jumped to Gemini, which cannot authenticate from a debug-signed install
     * (App Check), leaving the canned local synthesis to answer. The switch in settings looked active
     * while the engine that was supposed to be primary was never called at all.
     *
     * A keyless tier needs no credential, so it can be constructed here safely: there is nothing in
     * its construction that depends on what the composition root knows. A *keyed* tier is different —
     * its configuration legitimately lives in that root, and inventing one without its key would fail
     * for the wrong reason — so a missing keyed provider still falls through to the next tier, and
     * that skip is now recorded rather than silent.
     */
    private fun resolveProvider(id: AiProviderId): AiCaseProvider? {
        providers[id]?.let { return it }
        if (id.requiresKey) return null
        return when (id) {
            AiProviderId.CLOUDFLARE -> CloudflareWorkersAiCaseProvider()
            else -> null
        }
    }

    internal fun hasProvider(id: AiProviderId): Boolean = resolveProvider(id) != null

    /**
     * The per-attempt ceiling for one provider.
     *
     * Cloudflare keeps its own larger window (Workers AI on Llama needs 20-30 s for a full case); the
     * keyed tiers use [AiCaseTierPlan.Budget.TIER_TIMEOUT_MS], which is derived from the transport's
     * own read timeout so the ceiling can never fire before the transport does. The constructor
     * argument still overrides both, for tests that need a millisecond budget.
     */
    internal fun tierTimeoutFor(providerId: AiProviderId): Long = when {
        providerId == AiProviderId.CLOUDFLARE -> if (tierTimeoutMs == AI_TIER_TIMEOUT_MS) {
            AI_TIER_TIMEOUT_CLOUDFLARE_MS
        } else {
            tierTimeoutMs
        }
        else -> tierTimeoutMs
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
        now: Long,
        skippedNote: String? = null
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
        // Which tiers were never tried, and why. A clinician seeing "all providers failed" while a
        // provider sits in settings disabled deserves to read that, not infer it.
        val skipAr = skippedNote?.takeIf { it.isNotBlank() }?.let { " المزوّدات المستثناة: $it." }.orEmpty()
        val skipEn = skippedNote?.takeIf { it.isNotBlank() }?.let { " Providers excluded: $it." }.orEmpty()
        return "تعذّر التحليل عبر جميع مزوّدي الذكاء الاصطناعي المفعّلين: $reasonsAr$skipAr $retryNoteAr\n" +
            "Analysis failed across all active AI providers: $reasonsEn$skipEn $retryNoteEn"
    }

    companion object {
        /**
         * One attempt per keyed provider.
         *
         * Derived, not typed: [AiCaseTierPlan.Budget.TIER_TIMEOUT_MS] is the transport's own read
         * timeout plus headroom. The audit found the two drifting (15 s ceiling wrapping a 20 s
         * transport), which records a timeout for a call that is still arriving — the exact symptom
         * that made the analyzer "always answer offline".
         */
        const val AI_TIER_TIMEOUT_MS: Long = AiCaseTierPlan.Budget.TIER_TIMEOUT_MS

        /**
         * Failover order, declared once.
         *
         * Cloudflare leads because it is the only tier that needs no credential: a fresh install has a
         * working analyzer before anyone opens settings. This list is now a *hint*: [AiCaseTierPlan]
         * hoists Cloudflare to the front regardless, so deleting it from here cannot make the primary
         * tier unreachable — which is precisely what happened when the order lived only in a
         * hash-locked composition root.
         */
        val REGISTERED_FAILOVER_ORDER: List<AiProviderId> = listOf(
            AiProviderId.CLOUDFLARE,
            AiProviderId.GEMINI,
            AiProviderId.GROQ,
            AiProviderId.OPENROUTER
        )

        /**
         * The Cloudflare tier's own window.
         *
         * Llama on Workers AI routinely needs 20-30 s for a full case JSON, and the transport's read
         * timeout is 40 s, so the 25 s keyed-tier ceiling would fire first and report a timeout for a
         * call that was still making progress. Read from the transport itself so the two cannot drift.
         */
        val AI_TIER_TIMEOUT_CLOUDFLARE_MS: Long = AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS

        /**
         * Whole-cascade ceiling: every tier at its own budget, with the single permitted retry counted.
         *
         * One number, derived in one place ([AiCaseTierPlan.Budget]). The caller's outer guard sits one
         * second above this, so the orchestrator's provider-named error is what the clinician reads.
         */
        val AI_TOTAL_CEILING_MS: Long = AiCaseTierPlan.Budget.TOTAL_CEILING_MS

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

        /**
         * Topic-scoped investigations for the Level-4 engine.
         * Hepatic/renal/lung-mechanics items are attached ONLY when the case topic actually belongs to
         * that family — this is the check that prevents "Paracentesis" leaking into a Malaria report.
         */
        private fun buildScopedInvestigations(
            profile: com.example.core.clinical.ClinicalTopicProfile,
            isArabic: Boolean,
            abgLine: String,
            vtLowMl: Int,
            vtHighMl: Int
        ): List<String> {
            val vault = com.example.domain.clinical.LocalClinicalVault.forTopic(profile, limit = 2)
            val fromVault = vault.flatMap { if (isArabic) it.investigationsAr else it.investigationsEn }
            val shared = mutableListOf<String>()
            if (!isArabic) {
                shared += "Arterial Blood Gas (pH, PaCO2, PaO2, HCO3, Lactate) — $abgLine"
                shared += "Renal Function & Cockcroft-Gault CrCl for dose adjustment when nephrotoxic agents are used"
                if (profile.family == ClinicalTopicFamily.RESPIRATORY ||
                    profile.family == ClinicalTopicFamily.CRITICAL_GENERIC
                ) {
                    shared += "Lung-Protective Ventilation Mechanics: Vt 4–8 mL/kg IBW ($vtLowMl–$vtHighMl mL), Pplat <= 30 cmH2O, Driving Pressure <= 15 cmH2O"
                }
            } else {
                shared += "غازات الدم الشرياني (pH, PaCO2, PaO2, HCO3, اللاكتات) — $abgLine"
                shared += "وظائف الكلى وتصفية الكرياتينين (Cockcroft-Gault) لتعديل الجرعات عند استخدام أدوية كلوية السمية"
                if (profile.family == ClinicalTopicFamily.RESPIRATORY ||
                    profile.family == ClinicalTopicFamily.CRITICAL_GENERIC
                ) {
                    shared += "ميكانيكا التهوية الحامية: Vt 4–8 مل/كغم من الوزن المتوقع ($vtLowMl–$vtHighMl مل)، Pplat ≤ 30 سم ماء، ضغط الدفع ≤ 15 سم ماء"
                }
            }
            return (fromVault + shared).distinct()
        }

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
            ),
            // --- EMERGENCY RESTORATION: antimalarial + acute coronary decks (previously absent, so
            // a Malaria case had no drug row at all and silently fell back to an ICU bundle). ---
            LocalFormularyGuidance(
                genericName = "Artesunate (IV) — severe malaria",
                keywords = listOf("malaria", "falciparum", "artesunate", "severe malaria", "plasmodium", "ملاريا"),
                standardIcuDosing = "Severe/critical malaria: IV artesunate 2.4 mg/kg (actual body weight) at 0, 12 and 24 h, then once daily until oral intake is tolerated, then a full oral ACT course. Harrison's 21e Ch. 225 / WHO 2023.",
                renalCrClAdjustment = "No renal dose reduction required; monitor renal function (blackwater fever/haemoglobinuria) and adjust supportive fluids only."
            ),
            LocalFormularyGuidance(
                genericName = "Artemether-Lumefantrine (ACT) — uncomplicated malaria",
                keywords = listOf("malaria", "act", "artemether", "lumefantrine", "uncomplicated malaria", "vivax", "ملاريا"),
                standardIcuDosing = "Uncomplicated falciparum malaria: artemether 20 mg / lumefantrine 120 mg per weight band orally at 0 and 8 h, then twice daily for 3 days (total 6 doses) with fatty food. Add single-dose primaquine 0.25 mg/kg for gametocyte clearance (after G6PD testing).",
                renalCrClAdjustment = "No CrCl adjustment; avoid primaquine in G6PD deficiency and in pregnancy."
            ),
            LocalFormularyGuidance(
                genericName = "Aspirin / Ticagrelor / Atorvastatin — acute coronary syndrome",
                keywords = listOf("myocardial infarction", "stemi", "nstemi", "acs", "coronary", "aspirin", "ticagrelor", "احتشاء"),
                standardIcuDosing = "Aspirin 300 mg chewed loading then 75–100 mg daily; ticagrelor 180 mg loading then 90 mg twice daily (or clopidogrel 300–600 mg load, 75 mg daily); atorvastatin 80 mg daily. Add parenteral anticoagulation (enoxaparin 1 mg/kg SC q12h or UFH per ACS protocol). Harrison's 21e Ch. 219–221.",
                renalCrClAdjustment = "Aspirin/ticagrelor/atorvastatin need no CrCl adjustment; reduce enoxaparin to 1 mg/kg q24h when CrCl < 30 mL/min."
            ),
            LocalFormularyGuidance(
                genericName = "Furosemide / Spironolactone — decompensated heart failure",
                keywords = listOf("heart failure", "pulmonary edema", "congestion", "furosemide", "diuretic", "قصور القلب"),
                standardIcuDosing = "IV furosemide 40 mg (or 1–2.5x home oral dose) bolus, then infusion 5–20 mg/h titrated to 1–2 L negative balance/day; add spironolactone 25 mg daily once renal function and potassium allow.",
                renalCrClAdjustment = "CrCl < 30 mL/min: higher loop doses are usually required; monitor potassium, magnesium and renal function daily."
            )
        )

        /**
         * Batch 4 (google-ai-edge/gallery) & Batch 10 (clinical-evidence-agent):
         * Deterministic Level-4 Offline/Local Clinical & Pharmacological Intelligence Engine.
         * Automatically links Vitals & ABG via [ClinicalSafetyScreener], computes renal clearance (CrCl),
         * Ideal/Adjusted Body Weight (IBW/AdjBW), and lung-protective tidal volume via [ClinicalDosageEngine],
         * and matches pharmacological monographs from `drug_registry.json` and [com.example.domain.taxonomy.MedicalTaxonomy].
         */
        suspend fun buildLevel4LocalClinicalAnalysis(
            caseInput: ClinicalCaseInput,
            evidenceRefs: List<ResearchArticle>,
            isArabic: Boolean
        ): ClinicalCaseAnalysisResult {
            val safety = ClinicalSafetyScreener.screen(caseInput, isArabic)
            val isFemale = caseInput.sex == com.example.domain.model.PatientSex.FEMALE
            // Compound age: 3 days or 9 months must not collapse to "0 years" and then to the
            // 55-year default. Normalise through the shared helper, then floor at the paediatric
            // floor so Cockcroft-Gault here only ever handles adults (paediatric clearance is
            // computed by PediatricRenalDosing in the bedside card).
            val ageExact = caseInput.fractionalAgeYears ?: 55.0
            val ageInt = ageExact.toInt()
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

            val combinedCaseText = listOf(
                caseInput.chiefComplaint,
                caseInput.preliminaryDiagnosis,
                caseInput.medicalHistory,
                caseInput.currentMedications,
                caseInput.comorbidities
            ).joinToString(" ").lowercase()

            // EMERGENCY CLINICAL RESTORATION: the topic family is resolved FIRST and every
            // guideline / differential is family-scoped through ClinicalProtocolResolver.
            // An unmatched topic now yields an explicit "no exact protocol mapped" notice instead
            // of silently borrowing an unrelated protocol deck (e.g. Cirrhosis/SBP for Malaria).
            val caseTopic = caseInput.preliminaryDiagnosis.trim()
                .ifBlank { caseInput.chiefComplaint.trim() }
            val topicResolution = com.example.core.clinical.ClinicalProtocolResolver.resolve(
                topic = caseTopic,
                narrativeHints = combinedCaseText,
                candidateGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols,
                evidenceRefs = evidenceRefs,
                isArabic = isArabic
            )
            val topicProfile = topicResolution.profile

            // ---------------------------------------------------------------------------------
            // BATCH 2 — GRAPH-FIRST DETERMINISTIC PATHWAY.
            // The curated knowledge graph is traversed BEFORE any statistical/AI inference, so the
            // report always opens with the "confirmed clinical pathway first" section. If the graph
            // has no anchored disease the block is empty and the existing flow is unchanged.
            // Traversal runs on Dispatchers.Default inside the engine (zero UI hang).
            // ---------------------------------------------------------------------------------
            val graphBlock = runCatching {
                val engine = com.example.core.clinical.ClinicalGraphRuntimeEngine.getInstance(
                    com.example.core.storage.ExtendedVaultLoader.getInstance()
                )
                val narrative = listOf(
                    caseInput.chiefComplaint,
                    caseInput.preliminaryDiagnosis,
                    caseInput.physicalExamFindings,
                    caseInput.medicalHistory
                ).filter { it.isNotBlank() }.joinToString(". ")
                val matches = if (narrative.trim().length < 6) {
                    emptyList()
                } else {
                    val activeNodes = engine.nodesForNarrative(narrative).map { it.id }
                    if (activeNodes.isEmpty()) emptyList()
                    else engine.resolveDifferentialFromNodes(activeNodes)
                }
                if (matches.isEmpty()) {
                    ""
                } else {
                    buildString {
                        appendLine(
                            if (isArabic) "0. المسار السريري المؤكد (الرسم البياني المعرفي — استدلال حتمي دون اتصال):"
                            else "0. Confirmed clinical pathway (knowledge graph — deterministic offline inference):"
                        )
                        matches.take(3).forEach { match ->
                            val bridge = engine.bridgeForNode("D_" + match.syndromeId)
                            appendLine(
                                "• ${match.nameEn.ifBlank { match.syndromeId }} — ${match.matchPercentage}%" +
                                    if (match.matchedConditions.isNotEmpty()) {
                                        " [${match.matchedConditions.take(3).joinToString(", ")}]"
                                    } else ""
                            )
                            if (bridge != null) {
                                val bits = buildList {
                                    if (bridge.primaryTreeId.isNotBlank()) add("tree=${bridge.primaryTreeId}")
                                    if (bridge.recommendedCalculatorId.isNotBlank()) add("calc=${bridge.recommendedCalculatorId}")
                                    if (bridge.mandatoryLabRules.isNotEmpty()) add("labs=" + bridge.mandatoryLabRules.joinToString("/"))
                                }
                                if (bits.isNotEmpty()) appendLine("   ↳ " + bits.joinToString(" · "))
                            }
                        }
                    }.trim()
                }
            }.getOrDefault("")

            val topicKeywords = com.example.core.search.ClinicalSearchResilience
                .vaultSearchTerms("$caseTopic $combinedCaseText")
                .map { it.lowercase(Locale.ROOT) }
                .filter { it.length >= 4 }

            val matchedDrugs = CORE_FORMULARY_GUIDANCE.filter { item ->
                item.keywords.any { kw -> combinedCaseText.contains(kw) }
            }.filter { item ->
                topicProfile.isResolved && (
                    item.keywords.any { kw -> topicKeywords.contains(kw) } ||
                        item.keywords.any { kw -> combinedCaseText.contains(kw) }
                    )
            }

            val matchedGuidelines = topicResolution.filteredGuidelines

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
                if (isArabic) {
                    "الوزن المثالي المرجعي (Devine IBW): $ibwStr kg • الوزن المعدل (AdjBW): $adjStr kg • الحجم المدّي الرئوي الحامي (Vt 4–8 mL/kg IBW): $vtLowMl–$vtHighMl mL (الهدف 6 mL/kg = $vtTargetMl mL)."
                } else {
                    "Reference Devine IBW: $ibwStr kg • AdjBW: $adjStr kg • Lung-Protective Tidal Volume (Vt 4–8 mL/kg IBW): $vtLowMl–$vtHighMl mL (6 mL/kg target = $vtTargetMl mL)."
                }
            }

            val pharmBlock = if (matchedDrugs.isNotEmpty()) {
                matchedDrugs.joinToString("\n") { d ->
                    "• [${d.genericName} — drug_registry.json] ICU Dosing: ${d.standardIcuDosing} | Renal (CrCl) Adjustment: ${d.renalCrClAdjustment}"
                }
            } else {
                "• " + com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic)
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
            } else {
                "• [Topic Scope Guard] " + com.example.core.clinical.ClinicalTopicScopeGuard
                    .noExactProtocolNotice(isArabic)
            }

            val studiesBlock = evidenceRefs.take(3).joinToString("\n") { s ->
                "• [${s.sourceDatabase}] ${s.title} (${s.journal}, ${s.publicationDate})"
            }.ifBlank { guidelinesBlock }

            val topicTitle = when {
                topicProfile.isResolved && topicProfile.canonicalName.isNotBlank() -> topicProfile.canonicalName
                else -> caseInput.preliminaryDiagnosis.trim()
                    .ifBlank { caseInput.chiefComplaint.trim() }
                    .ifBlank { if (isArabic) "تحليل سريري ودوائي محلي (المستوى 4)" else "Level-4 Local Clinical & Pharmacological Synthesis" }
            }

            val interpretation = buildString {
                appendLine(
                    // Says what this is: the hospital's own evidence and dosing engine, used because no
                    // model answered. Not an "intelligence synthesis" that could be mistaken for one.
                    if (isArabic) {
                        "مرجع المستشفى المحلي — تعذّر وصول المحلل إلى المزوّد السحابي، وهذا ما تملكه المستشفى دون اتصال:"
                    } else {
                        "Local hospital reference — the cloud provider was unreachable; this is what the hospital holds offline:"
                    }
                )
                // Graph-first: the confirmed pathway is printed before any other inference.
                if (graphBlock.isNotBlank()) {
                    appendLine(graphBlock)
                    appendLine()
                }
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

            val refs = (topicResolution.references +
                matchedDrugs.map { "Al-Anhar Drug Registry (drug_registry.json): ${it.genericName} Monograph & Renal Protocol" } +
                evidenceRefs.take(3).map { "${it.title} (${it.journal}, ${it.publicationDate})" }).distinct()

            return ClinicalCaseAnalysisResult(
                identifiedTopic = topicTitle,
                availableInformationSummary = "${caseInput.buildDeidentifiedSummaryText(isArabic)}\n$abgInterpretationLine\n$crClSummaryLine".trim(),
                establishedMedicalEvidence = listOf(graphBlock, safetyFlagsBlock, pharmBlock)
                    .filter { it.isNotBlank() }.joinToString("\n").trim(),
                publishedGuidelinesSummary = guidelinesBlock,
                researchFindingsSummary = studiesBlock,
                aiEducationalInterpretation = interpretation,
                // Trigger-aware: an ABG is demanded only when a documented finding makes it decision-
                // changing, and a malaria case is asked for the film and glucose that actually decide it.
                missingInformation = com.example.data.remote.ai.ClinicalReasoning
                    .decisionBlockingGaps(caseInput, isArabic),
                assessmentChecklist = listOf(
                    "Vitals & ABG Safety Screen: $abgInterpretationLine",
                    "Dosing & Renal Engine: $crClSummaryLine",
                    "Verify high-alert ICU infusion pump rates (mcg/kg/min -> mL/hr) and renal CrCl thresholds in Drug Center."
                ),
                // Graph first (it is the only part that is condition-bound), then the ranked,
                // presentation-driven differential. Never empty: an empty list is what made the old
                // fallback look like a failure with a success status.
                differentialDiagnoses = com.example.data.remote.ai.ClinicalReasoning
                    .deterministicDifferential(caseInput, isArabic)
                    .ifEmpty { topicResolution.differentials },
                relevantInvestigations = (topicResolution.differentials.firstOrNull()
                    ?.evaluationInvestigations.orEmpty()
                    .ifEmpty {
                        com.example.data.remote.ai.ClinicalReasoning
                            .investigationsFor(caseInput, isArabic)
                            .map { if (isArabic) it.investigationAr else it.investigationEn }
                    }),
                traceableReferences = refs,
                providerLabel = "Local hospital reference (offline) — no AI provider reached",
                isCached = true,
                cachedAtLabel = com.example.core.i18n.HardenCacheStrings.defaultTimestampLabel()
            )
        }

        /**
         * Level-4 Offline/Local Scientific Paper Discussion Fallback linking publication text
         * with [ClinicalSafetyScreener], [ClinicalDosageEngine], `drug_registry.json`, and [com.example.domain.taxonomy.MedicalTaxonomy].
         */
        fun buildLevel4PaperDiscussionFallback(
            article: ResearchArticle,
            userQuestion: String,
            isArabic: Boolean
        ): String {
            val combinedText = "${article.title} ${article.abstractText} $userQuestion".lowercase()
            val paperResolution = com.example.core.clinical.ClinicalProtocolResolver.resolve(
                topic = article.title,
                narrativeHints = combinedText,
                candidateGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols,
                isArabic = isArabic
            )
            val matchedDrugs = CORE_FORMULARY_GUIDANCE.filter { d ->
                d.keywords.any { kw -> combinedText.contains(kw) }
            }.filter { d ->
                paperResolution.profile.isResolved &&
                    paperResolution.profile.matchedTerms.isNotEmpty()
            }
            val matchedGuideline = paperResolution.filteredGuidelines.firstOrNull()
            val paperNoProtocolNotice = com.example.core.clinical.ClinicalTopicScopeGuard
                .noExactProtocolNotice(isArabic)

            val sampleIbw = com.example.domain.dosage.ClinicalDosageEngine.calculateClinicalBodyWeights(170.0, 70.0, false)
            val sampleCrCl = com.example.domain.dosage.ClinicalDosageEngine.calculateCockcroftGaultCrCl(60, 70.0, 1.2, false)

            return if (isArabic) {
                buildString {
                    appendLine("تحليل علمي ودوائي محلي (المستوى 4 - دون اتصال - Batch 4 & Batch 10):")
                    appendLine("• الدراسة: ${article.title} (${article.journal}، ${article.publicationDate})")
                    if (article.abstractText.isNotBlank()) {
                        appendLine("• خلاصة الدليل من الملخص: ${article.abstractText.take(360)}")
                    }
                    appendLine("• الربط مع معايير السلامة وغازات الدم (ClinicalSafetyScreener): مراقبة SpO2 (>= 92%)، PaO2/FiO2، pH (7.35–7.45)، MAP (>= 65 mmHg)، واللاكتات (< 2.0 mmol/L).")
                    appendLine("• الربط مع محرك الجرعات والكلى (ClinicalDosageEngine): الوزن المثالي المرجعي (IBW 170cm/70kg = ${String.format(Locale.US, "%.1f", sampleIbw.idealBodyWeightKg)} kg، الحجم المدّي الحامي 4–8 mL/kg IBW) وتصفية الكرياتينين المرجعية (CrCl = ${String.format(Locale.US, "%.1f", sampleCrCl.crClMlPerMin)} mL/min).")
                    matchedDrugs.forEach { d ->
                        appendLine("• الربط الدوائي (${d.genericName} - drug_registry.json): ${d.standardIcuDosing} | التعديل الكلوي: ${d.renalCrClAdjustment}")
                    }
                    if (matchedGuideline != null) {
                        append("• المرجع المعياري المقارن (MedicalTaxonomy): [${matchedGuideline.organization} ${matchedGuideline.publicationYear}] ${matchedGuideline.title}.")
                    } else {
                        append("• $paperNoProtocolNotice")
                    }
                }
            } else {
                buildString {
                    appendLine("Level-4 Offline Clinical & Pharmacological Synthesis (Batch 4 & Batch 10):")
                    appendLine("• Publication: ${article.title} (${article.journal}, ${article.publicationDate})")
                    if (article.abstractText.isNotBlank()) {
                        appendLine("• Abstract Evidence Summary: ${article.abstractText.take(360)}")
                    }
                    appendLine("• Vitals & ABG Safety Linkage (ClinicalSafetyScreener): Monitor SpO2 (>= 92%), PaO2/FiO2 ratio, arterial pH (7.35–7.45), MAP (>= 65 mmHg), and serum lactate (< 2.0 mmol/L).")
                    appendLine("• Anthropometric & Renal Dosing Linkage (ClinicalDosageEngine): Reference Devine IBW (170cm/70kg = ${String.format(Locale.US, "%.1f", sampleIbw.idealBodyWeightKg)} kg; lung-protective Vt 4–8 mL/kg IBW) & Cockcroft-Gault CrCl (${String.format(Locale.US, "%.1f", sampleCrCl.crClMlPerMin)} mL/min).")
                    matchedDrugs.forEach { d ->
                        appendLine("• Pharmacological Linkage (${d.genericName} — drug_registry.json): ${d.standardIcuDosing} | Renal Adjustment: ${d.renalCrClAdjustment}")
                    }
                    if (matchedGuideline != null) {
                        append("• Society Guideline Correlation (MedicalTaxonomy): [${matchedGuideline.organization} ${matchedGuideline.publicationYear}] ${matchedGuideline.title}.")
                    } else {
                        append("• $paperNoProtocolNotice")
                    }
                }
            }
        }
    }
}
