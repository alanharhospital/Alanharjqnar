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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiCaseFailoverOrchestrator(
    private val providers: Map<AiProviderId, AiCaseProvider>,
    private val keyVault: KeyVaultReader,
    private val prefsStore: AiProviderPreferencesStore,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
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
                            return FailoverAnalysisOutcome.Failure(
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

            // Exactly ONE attempt per provider per user action
            val attemptResult = provider.analyzeCase(
                caseInput = caseInput,
                evidenceRefs = evidenceRefs,
                isArabic = isArabic,
                apiKey = apiKey,
                modelId = resolvedModelId
            )

            if (attemptResult.isSuccess) {
                val data = attemptResult.getOrThrow()
                return FailoverAnalysisOutcome.Success(data)
            }

            val err = attemptResult.exceptionOrNull()!!
            val callEx = toCallException(id, err)
            val retryAt = recordFailureAndCheckStop(id, callEx, now, failures, cooldownEndTimes)

            if (!callEx.kind.shouldFailOver) {
                return FailoverAnalysisOutcome.Failure(
                    combinedMessage = formatSingleDirectError(callEx, isArabic),
                    failures = failures.toList(),
                    earliestRetryAtMillis = retryAt
                )
            }
        }

        val earliestRetryAt = cooldownEndTimes.filter { it > now }.minOrNull()
        val combined = formatAllFailedMessage(failures, earliestRetryAt, now)
        return FailoverAnalysisOutcome.Failure(
            combinedMessage = combined,
            failures = failures.toList(),
            earliestRetryAtMillis = earliestRetryAt
        )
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
        const val DEFAULT_COOLDOWN_SECONDS = 60L
    }
}
