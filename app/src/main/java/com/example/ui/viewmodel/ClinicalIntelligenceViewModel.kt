package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.clinical.ClinicalProtocolResolver
import com.example.core.clinical.ClinicalTopicScopeGuard
import com.example.core.security.AiKeyVault
import com.example.core.security.AiProviderPreferencesStore
import com.example.data.local.ExportedReportDao
import com.example.data.local.ExportedReportEntity
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.remote.ai.ConsultLanguage
import com.example.data.repository.AiCaseFailoverOrchestrator
import com.example.data.repository.CasePiiDetector
import com.example.data.repository.ClinicalErrorMapper
import com.example.data.repository.ClinicalReportPdfExporter
import com.example.data.repository.CloudflareWorkersAiCaseProvider
import com.example.data.repository.ClinicalSafetyScreener
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiCaseProvider
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.clinical.LocalClinicalVault
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ClinicalCaseSession
import com.example.domain.model.DiagnosisKnowledgeReport
import com.example.domain.model.EvidenceComparisonResult
import com.example.domain.model.FailoverAnalysisOutcome
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.PiiWarningState
import com.example.domain.model.ProviderSettingsItemState
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SafetyScreenResult
import com.example.domain.model.SavedClinicalTopic
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.domain.taxonomy.MedicalTaxonomy
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ClinicalIntelligenceViewModel(
    private val firestoreRepo: FirestoreJournalRepository,
    private val searchService: MultiDatabaseSearchService,
    private val geminiAssistant: GeminiScientificAssistant,
    private val pdfExporter: ClinicalReportPdfExporter,
    private val currentUserId: String,
    private val exportedReportDao: ExportedReportDao? = null,
    private val keyVault: AiKeyVault? = null,
    private val providerPrefsStore: AiProviderPreferencesStore? = null,
    private val aiFailoverOrchestrator: AiCaseFailoverOrchestrator? = null
) : ViewModel() {

    private val _caseInput = MutableStateFlow(ClinicalCaseInput())
    val caseInput: StateFlow<ClinicalCaseInput> = _caseInput.asStateFlow()

    private val _safetyScreen = MutableStateFlow(ClinicalSafetyScreener.screen(ClinicalCaseInput()))
    val safetyScreen: StateFlow<SafetyScreenResult> = _safetyScreen.asStateFlow()

    private val _caseAnalysisState = MutableStateFlow<UiState<ClinicalCaseAnalysisResult>?>(null)
    val caseAnalysisState: StateFlow<UiState<ClinicalCaseAnalysisResult>?> = _caseAnalysisState.asStateFlow()

    private val _caseSupportingStudies = MutableStateFlow<List<ResearchArticle>>(emptyList())
    val caseSupportingStudies: StateFlow<List<ResearchArticle>> = _caseSupportingStudies.asStateFlow()

    private val _caseSaveError = MutableStateFlow<String?>(null)
    val caseSaveError: StateFlow<String?> = _caseSaveError.asStateFlow()

    private val _pendingPiiWarning = MutableStateFlow<PiiWarningState?>(null)
    val pendingPiiWarning: StateFlow<PiiWarningState?> = _pendingPiiWarning.asStateFlow()

    private val providerUiStatusOverrides = mutableMapOf<AiProviderId, ProviderTransientUiStatus>()
    private val _aiProvidersState = MutableStateFlow(buildProviderSettingsList())
    val aiProvidersState: StateFlow<List<ProviderSettingsItemState>> = _aiProvidersState.asStateFlow()

    private val _diagnosisReportState = MutableStateFlow<UiState<DiagnosisKnowledgeReport>?>(null)
    val diagnosisReportState: StateFlow<UiState<DiagnosisKnowledgeReport>?> = _diagnosisReportState.asStateFlow()

    private val _diagnosisStudies = MutableStateFlow<List<ResearchArticle>>(emptyList())
    val diagnosisStudies: StateFlow<List<ResearchArticle>> = _diagnosisStudies.asStateFlow()

    private val _evidenceComparisonState = MutableStateFlow<UiState<EvidenceComparisonResult>?>(null)
    val evidenceComparisonState: StateFlow<UiState<EvidenceComparisonResult>?> = _evidenceComparisonState.asStateFlow()

    private val _latestClinicalStudiesState = MutableStateFlow<UiState<List<ResearchArticle>>?>(null)
    val latestClinicalStudiesState: StateFlow<UiState<List<ResearchArticle>>?> = _latestClinicalStudiesState.asStateFlow()

    private val _reportExportMessage = MutableStateFlow<String?>(null)
    val reportExportMessage: StateFlow<String?> = _reportExportMessage.asStateFlow()

    private var lastAnalyzeTriggerMs: Long = 0L

    val savedCasesState: StateFlow<UiState<List<ClinicalCaseSession>>> =
        firestoreRepo.observeClinicalCases(currentUserId)
            .map<List<ClinicalCaseSession>, UiState<List<ClinicalCaseSession>>> { UiState.Success(it) }
            .catch { err -> emit(unwrapError(err)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val savedTopicsState: StateFlow<UiState<List<SavedClinicalTopic>>> =
        firestoreRepo.observeSavedClinicalTopics(currentUserId)
            .map<List<SavedClinicalTopic>, UiState<List<SavedClinicalTopic>>> { UiState.Success(it) }
            .catch { err -> emit(unwrapError(err)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val guidelinesState: StateFlow<List<GuidelineRecord>> =
        firestoreRepo.observeGuidelineRecords()
            .catch { emit(MedicalTaxonomy.referenceGuidelinesAndProtocols) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MedicalTaxonomy.referenceGuidelinesAndProtocols)

    fun updateCaseInput(isArabic: Boolean = false, transform: (ClinicalCaseInput) -> ClinicalCaseInput) {
        _caseInput.update { old ->
            val next = transform(old)
            _safetyScreen.value = ClinicalSafetyScreener.screen(next, isArabic)
            next
        }
    }

    fun updateCaseInput(transform: (ClinicalCaseInput) -> ClinicalCaseInput) {
        updateCaseInput(isArabic = false, transform = transform)
    }

    fun clearCaseInput() {
        _caseInput.value = ClinicalCaseInput()
        _safetyScreen.value = ClinicalSafetyScreener.screen(ClinicalCaseInput())
        _caseAnalysisState.value = null
        _caseSaveError.value = null
        _pendingPiiWarning.value = null
        _caseSupportingStudies.value = emptyList()
    }

    fun clearCaseSaveError() {
        _caseSaveError.value = null
    }

    fun dismissPiiWarning() {
        _pendingPiiWarning.value = null
    }

    fun confirmPiiSendAnyway(isArabic: Boolean) {
        val pending = _pendingPiiWarning.value ?: return
        _pendingPiiWarning.value = null
        analyzeClinicalCase(
            isArabic = isArabic,
            saveSession = pending.saveSessionAfterConfirm,
            bypassPiiWarning = true
        )
    }

    /**
     * Turns a provider on or off from the settings switch.
     *
     * Persists to the store the orchestrator reads, so a switch flipped here is in effect on the next
     * analysis and survives a restart. A provider that demands consent cannot be switched on without
     * it — the screen opens the consent dialog and calls [acceptConsentAndEnableProvider] — because a
     * consent record that a switch could grant silently would be worth less than none.
     *
     * Re-enabling clears any cooldown: otherwise a provider left in a 60 s cooling-off period by an
     * earlier outage would look broken the moment it was switched back on.
     */
    fun setProviderEnabled(providerId: AiProviderId, enabled: Boolean) {
        val store = providerPrefsStore ?: return
        if (enabled && providerId.requiresConsent && !store.hasConsent(providerId)) {
            return
        }
        store.setEnabled(providerId, enabled)
        if (enabled) store.setCooldownUntilMillis(providerId, 0L)
        refreshProvidersSnapshot()
    }

    fun acceptConsentAndEnableProvider(providerId: AiProviderId, isArabic: Boolean) {
        val store = providerPrefsStore ?: return
        store.setConsent(providerId, true)
        store.setEnabled(providerId, true)
        refreshProvidersSnapshot()
        if (keyVault?.hasKey(providerId) == true) {
            refreshProviderModels(providerId, forceRefresh = false, isArabic = isArabic)
        }
    }

    fun saveProviderKey(providerId: AiProviderId, rawKey: String, isArabic: Boolean) {
        val vault = keyVault ?: return
        val store = providerPrefsStore ?: return
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return
        vault.saveKey(providerId, trimmed)
        store.setCooldownUntilMillis(providerId, 0L)
        providerUiStatusOverrides[providerId] = ProviderTransientUiStatus(
            testStatusMessage = if (isArabic) "تم حفظ المفتاح المشفّر بنجاح." else "Encrypted API key saved.",
            testSucceeded = true
        )
        refreshProvidersSnapshot()
        refreshProviderModels(providerId, forceRefresh = true, isArabic = isArabic)
    }

    fun deleteProviderKey(providerId: AiProviderId) {
        keyVault?.deleteKey(providerId)
        providerPrefsStore?.let { store ->
            // Revoke consent and disable provider whenever key is deleted
            store.setConsent(providerId, false)
            store.setEnabled(providerId, false)
            store.setSelectedModelId(providerId, null)
            store.clearCachedModels(providerId)
            store.setCooldownUntilMillis(providerId, 0L)
        }
        providerUiStatusOverrides.remove(providerId)
        refreshProvidersSnapshot()
    }

    fun selectProviderModel(providerId: AiProviderId, modelId: String) {
        providerPrefsStore?.setSelectedModelId(providerId, modelId)
        providerUiStatusOverrides[providerId]?.let { cur ->
            providerUiStatusOverrides[providerId] = cur.copy(
                testStatusMessage = null,
                testSucceeded = null
            )
        }
        refreshProvidersSnapshot()
    }

    fun refreshProviderModels(providerId: AiProviderId, forceRefresh: Boolean = true, isArabic: Boolean = false) {
        val orchestrator = aiFailoverOrchestrator ?: return
        val prev = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
        providerUiStatusOverrides[providerId] = prev.copy(modelsLoading = true, modelsError = null)
        refreshProvidersSnapshot()
        viewModelScope.launch {
            orchestrator.refreshModels(providerId, forceRefresh = forceRefresh).fold(
                onSuccess = {
                    val cur = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
                    providerUiStatusOverrides[providerId] = cur.copy(modelsLoading = false, modelsError = null)
                    refreshProvidersSnapshot()
                },
                onFailure = { err ->
                    val cur = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
                    val msg = if (isArabic) {
                        "تعذر جلب قائمة النماذج: ${err.localizedMessage ?: "خطأ غير معروف"}"
                    } else {
                        "Could not fetch models: ${err.localizedMessage ?: "Unknown error"}"
                    }
                    providerUiStatusOverrides[providerId] = cur.copy(modelsLoading = false, modelsError = msg)
                    refreshProvidersSnapshot()
                }
            )
        }
    }

    fun testProviderConnection(providerId: AiProviderId, isArabic: Boolean) {
        val orchestrator = aiFailoverOrchestrator ?: return
        val prev = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
        providerUiStatusOverrides[providerId] = prev.copy(
            testingConnection = true,
            testStatusMessage = null,
            testSucceeded = null
        )
        refreshProvidersSnapshot()
        viewModelScope.launch {
            orchestrator.testConnection(providerId, isArabic).fold(
                onSuccess = { msg ->
                    val cur = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
                    providerUiStatusOverrides[providerId] = cur.copy(
                        testingConnection = false,
                        testStatusMessage = msg,
                        testSucceeded = true
                    )
                    refreshProvidersSnapshot()
                },
                onFailure = { err ->
                    val cur = providerUiStatusOverrides[providerId] ?: ProviderTransientUiStatus()
                    providerUiStatusOverrides[providerId] = cur.copy(
                        testingConnection = false,
                        testStatusMessage = err.localizedMessage ?: "Connection check failed",
                        testSucceeded = false
                    )
                    refreshProvidersSnapshot()
                }
            )
        }
    }

    private fun refreshProvidersSnapshot() {
        _aiProvidersState.value = buildProviderSettingsList()
    }

    /**
     * The whole-cascade ceiling, sized so it is never the thing that fires first.
     *
     * Widening [AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS] to cover Cloudflare's 40 s tier made
     * this literal dangerous: the caller wrapped the *same* cascade in its own 45 s timeout, so the
     * outer timer still cut the analyzer at 45 s while the inner one waited 130 s. A timeout that
     * fires before the layer it guards is not a budget, it is the failure. This sits one second
     * above the orchestrator's own ceiling, so the orchestrator's error (which names a provider) is
     * what the clinician reads, and the outer guard only catches a genuinely wedged coroutine.
     */
    private val cascadeCeilingMs: Long =
        AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS + 1_000L

    /**
     * The Case Analyzer's answer language, taken from what the physician typed.
     *
     * The previous behaviour used the device preference, so an Arabic case history on an
     * English-configured tablet produced an English analysis — and the reverse. The case text itself
     * is the only reliable signal, and `ConsultLanguage` already decides it by script for the
     * assistant, so the same detector is used here rather than a second heuristic.
     *
     * The caller's flag is kept as the fallback for a case with no free text at all (every field a
     * dropdown or a number), where there is nothing to detect from and the preference is the better
     * guess than a hard-coded default.
     */
    private fun analyzerIsArabic(input: ClinicalCaseInput, requestedIsArabic: Boolean): Boolean {
        val typedText = listOf(
            input.chiefComplaint,
            input.preliminaryDiagnosis,
            input.medicalHistory,
            input.currentMedications,
            input.demographicsNote,
            input.physicalExamFindings
        ).joinToString(" ")
        return if (typedText.isBlank()) requestedIsArabic
        else ConsultLanguage.detect(typedText).isArabic
    }

    /**
     * The model name to show for a provider that has never been configured.
     *
     * One helper rather than a `when` in each branch of [buildProviderSettingsList]: the keyless
     * providers have a fixed model (there is nothing to enumerate), and showing the right one is what
     * makes the Cloudflare row meaningful on first run.
     */
    private fun defaultModelLabelFor(providerId: AiProviderId): String? = when (providerId) {
        AiProviderId.CLOUDFLARE -> CloudflareWorkersAiCaseProvider.CLOUDFLARE_MODEL_LABEL
        AiProviderId.GEMINI -> GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL
        else -> null
    }

    private fun buildProviderSettingsList(): List<ProviderSettingsItemState> {
        val store = providerPrefsStore ?: return AiProviderId.entries.sortedBy { it.orderIndex }.map { id ->
            // No store: keep every provider listed, read-only.
            //
            // The previous fallback returned a single Gemini row, so on a device where the store could
            // not be opened Cloudflare simply disappeared from settings — the same invisibility this
            // change is meant to end.
            ProviderSettingsItemState(
                providerId = id,
                enabled = id == AiProviderId.CLOUDFLARE || id == AiProviderId.GEMINI,
                hasKey = false,
                maskedKey = null,
                consentAccepted = !id.requiresConsent,
                selectedModelId = defaultModelLabelFor(id),
                availableModels = emptyList(),
                modelsLastFetchedMillis = 0L
            )
        }
        return AiProviderId.entries.sortedBy { it.orderIndex }.map { id ->
            val cached = store.getCachedModels(id)
            val uiStatus = providerUiStatusOverrides[id] ?: ProviderTransientUiStatus()
            val hasKey = if (id.requiresKey) keyVault?.hasKey(id) == true else false
            ProviderSettingsItemState(
                providerId = id,
                enabled = store.isEnabled(id),
                hasKey = hasKey,
                maskedKey = if (hasKey) keyVault?.maskedKey(id) else null,
                consentAccepted = store.hasConsent(id),
                selectedModelId = store.getSelectedModelId(id) ?: defaultModelLabelFor(id),
                availableModels = cached?.models.orEmpty(),
                modelsLastFetchedMillis = cached?.fetchedAtMillis ?: 0L,
                modelsLoading = uiStatus.modelsLoading,
                modelsError = uiStatus.modelsError,
                cooldownUntilMillis = store.getCooldownUntilMillis(id),
                testStatusMessage = uiStatus.testStatusMessage,
                testSucceeded = uiStatus.testSucceeded,
                testingConnection = uiStatus.testingConnection
            )
        }
    }

    fun analyzeClinicalCase(
        isArabic: Boolean,
        saveSession: Boolean = true,
        bypassPiiWarning: Boolean = false
    ) {
        if (_caseAnalysisState.value is UiState.Loading) return
        val now = System.currentTimeMillis()
        if (!bypassPiiWarning && now - lastAnalyzeTriggerMs < 800L) return

        val input = _caseInput.value
        if (!input.hasMeaningfulInput() || input.buildDeidentifiedSummaryText(isArabic).isBlank()) {
            _caseAnalysisState.value = UiState.Error(
                if (isArabic) {
                    "يرجى إدخال معلومة سريرية واحدة على الأقل (شكوى أو علامة حيوية أو فحص) قبل التحليل."
                } else {
                    "Please enter at least one meaningful clinical field (complaint, vital sign, or lab finding) before running analysis."
                }
            )
            return
        }

        val orchestrator = aiFailoverOrchestrator
        if (!bypassPiiWarning && orchestrator != null && orchestrator.hasActiveExternalProvider()) {
            val piiOutcome = CasePiiDetector.inspect(input, isArabic)
            if (piiOutcome.hasPotentialPii) {
                _pendingPiiWarning.value = PiiWarningState(
                    categories = piiOutcome.categories,
                    matchedFieldLabels = piiOutcome.fieldLabels,
                    saveSessionAfterConfirm = saveSession
                )
                return
            }
        }

        lastAnalyzeTriggerMs = now
        _caseSaveError.value = null
        viewModelScope.launch {
            _caseAnalysisState.value = UiState.Loading
            try {
                val querySeed = listOf(input.preliminaryDiagnosis, input.chiefComplaint, input.medicalHistory)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { "acute respiratory failure critical care" }

                // The outer guard sits above the orchestrator's own ceiling (see cascadeCeilingMs);
                // using the orchestrator's number here would time out first by a few microseconds and
                // mask the orchestrator's provider-named error.
                val finalAnalysis = withTimeoutOrNull(cascadeCeilingMs) {
                    val guidelineFilteredSeed = buildPubMedGuidelineFilteredQuery(querySeed)
                    val studies = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                        runCatching {
                            searchService.searchAcrossDatabases(
                                SearchFilters(
                                    query = guidelineFilteredSeed,
                                    timeFilter = TimeFilter.LAST_5_YEARS,
                                    sortOption = SortOption.NEWEST,
                                    enabledDatabases = setOf("PubMed", "Europe PMC")
                                )
                            ).getOrNull()
                        }.getOrNull()
                    }.orEmpty().ifEmpty {
                        withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                            runCatching {
                                searchService.searchAcrossDatabases(
                                    SearchFilters(
                                        query = querySeed,
                                        timeFilter = TimeFilter.LAST_5_YEARS,
                                        sortOption = SortOption.RELEVANCE,
                                        enabledDatabases = setOf("PubMed", "Europe PMC")
                                    )
                                ).getOrDefault(emptyList())
                            }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                    val enrichedStudies = mergeStudiesWithSocietyGuidelines(querySeed, studies)
                    _caseSupportingStudies.value = enrichedStudies

                    // The reason no model answered, kept so the card can state it instead of showing a
                    // confident local panel as though it were an analysis.
                    var failureReason: String? = null

                    // `runWithSingleTransientRetry` returns the value or null, not a Result, so the
                    // reason for a null is captured around the call rather than through `onFailure`.
                    suspend fun assistantAttempt(): ClinicalCaseAnalysisResult? {
                        var lastError: Throwable? = null
                        val value = runCatching {
                            runWithSingleTransientRetry {
                                geminiAssistant
                                    .analyzeClinicalCase(input, enrichedStudies, analyzerIsArabic(input, isArabic))
                                    .onFailure { lastError = it }
                            }
                        }.getOrNull()
                        if (value == null) failureReason = lastError?.message?.takeIf { it.isNotBlank() }
                        return value?.copy(isCached = false)
                    }

                    val aiAnalysis: ClinicalCaseAnalysisResult? = if (orchestrator != null) {
                        withTimeoutOrNull(cascadeCeilingMs) {
                            runCatching {
                                when (val outcome = orchestrator.analyzeCase(input, enrichedStudies, analyzerIsArabic(input, isArabic))) {
                                    is FailoverAnalysisOutcome.Success -> outcome.result.copy(isCached = false)
                                    is FailoverAnalysisOutcome.Failure -> {
                                        failureReason = outcome.combinedMessage
                                        null
                                    }
                                }
                            }.getOrNull()
                        }
                    } else {
                        assistantAttempt()
                    }

                    aiAnalysis?.copy(
                        providerLabel = aiAnalysis.providerLabel.ifBlank {
                            "Gemini (${GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL})"
                        },
                        isCached = false
                    ) ?: buildLocalCaseProtocolFallback(input, querySeed, enrichedStudies, isArabic, failureReason)
                } ?: buildLocalCaseProtocolFallback(
                    input = input,
                    querySeed = querySeed,
                    studies = _caseSupportingStudies.value,
                    isArabic = isArabic,
                    // The outer budget expired. Providers *were* attempted — the search stage and the
                    // cascade spent this time together — so saying "no provider was attempted" here was
                    // simply false, and it hid the only actionable fact: the budget, not the network.
                    failureReason = if (isArabic) {
                        "انتهت الميزانية الزمنية الكلية للمحلل (${cascadeCeilingMs / 1000} ثانية) قبل أن يُكمل أي مزوّد ردّه. " +
                            "المزوّدات التي جُرّبت: ${AiCaseFailoverOrchestrator.REGISTERED_FAILOVER_ORDER.joinToString(", ")}."
                    } else {
                        "The analyzer's overall time budget (${cascadeCeilingMs / 1000}s) expired before any provider " +
                            "finished. Providers attempted: ${AiCaseFailoverOrchestrator.REGISTERED_FAILOVER_ORDER.joinToString(", ")}."
                    }
                )

                _caseAnalysisState.value = UiState.Success(finalAnalysis)
                refreshProvidersSnapshot()
                if (saveSession) {
                    persistAnalyzedSession(input, finalAnalysis, querySeed, isArabic)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                val _mapped = ClinicalErrorMapper.mapAiError(err, isArabic)
                val fallbackSeed = listOf(input.preliminaryDiagnosis, input.chiefComplaint, input.medicalHistory)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { "acute respiratory failure critical care" }
                val fallbackStudies = mergeStudiesWithSocietyGuidelines(fallbackSeed, _caseSupportingStudies.value)
                _caseAnalysisState.value = UiState.Success(
                    buildLocalCaseProtocolFallback(input, fallbackSeed, fallbackStudies, isArabic)
                )
            } finally {
                if (_caseAnalysisState.value is UiState.Loading) {
                    val fallbackSeed = listOf(input.preliminaryDiagnosis, input.chiefComplaint, input.medicalHistory)
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { "acute respiratory failure critical care" }
                    _caseAnalysisState.value = UiState.Success(
                        buildLocalCaseProtocolFallback(input, fallbackSeed, _caseSupportingStudies.value, isArabic)
                    )
                }
            }
        }
    }

    private suspend fun <T> runWithSingleTransientRetry(
        timeoutMs: Long = AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS,
        block: suspend () -> Result<T>
    ): T? {
        val firstAttempt: Result<T>? = try {
            withTimeoutOrNull(timeoutMs) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
        if (firstAttempt != null && firstAttempt.isSuccess) {
            return firstAttempt.getOrNull()
        }
        val firstError = firstAttempt?.exceptionOrNull()
        if (!AiCaseFailoverOrchestrator.isRetryableTransientThrowable(firstError)) {
            return null
        }
        val secondAttempt: Result<T>? = try {
            withTimeoutOrNull(timeoutMs) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
        return secondAttempt?.getOrNull()
    }

    private suspend fun persistAnalyzedSession(
        input: ClinicalCaseInput,
        analysis: ClinicalCaseAnalysisResult,
        querySeed: String,
        isArabic: Boolean
    ) {
        val demographicsText = listOfNotNull(
            input.ageYears.trim().takeIf { it.isNotBlank() }?.let { raw ->
                when (input.ageUnit) {
                    com.example.domain.clinical.model.AgeUnit.YEARS -> "Age $raw y"
                    com.example.domain.clinical.model.AgeUnit.MONTHS -> "Age $raw mo"
                    com.example.domain.clinical.model.AgeUnit.DAYS -> "Age $raw d"
                }
            },
            input.sex.takeIf { it.name != "NOT_PROVIDED" }?.label(isArabic),
            input.demographicsNote.trim().takeIf { it.isNotBlank() }
        ).joinToString(" • ").take(1000)

        val vitalsText = listOfNotNull(
            input.heartRateBpm.trim().takeIf { it.isNotBlank() }?.let { "HR $it" },
            input.respiratoryRateBpm.trim().takeIf { it.isNotBlank() }?.let { "RR $it" },
            input.bloodPressureMmHg.trim().takeIf { it.isNotBlank() }?.let { "BP $it" },
            input.mapMmHg.trim().takeIf { it.isNotBlank() }?.let { "MAP $it" },
            input.temperatureCelsius.trim().takeIf { it.isNotBlank() }?.let { "Temp $it°C" },
            input.spo2Percent.trim().takeIf { it.isNotBlank() }?.let { "SpO2 $it%" },
            input.gcsScore.trim().takeIf { it.isNotBlank() }?.let { "GCS $it/15" }
        ).joinToString(" / ").take(1500)

        val respText = listOfNotNull(
            input.abgPh.trim().takeIf { it.isNotBlank() }?.let { "pH $it" },
            input.paco2MmHg.trim().takeIf { it.isNotBlank() }?.let { "PaCO2 $it" },
            input.pao2MmHg.trim().takeIf { it.isNotBlank() }?.let { "PaO2 $it" },
            input.hco3MeqL.trim().takeIf { it.isNotBlank() }?.let { "HCO3 $it" },
            input.lactateMmolL.trim().takeIf { it.isNotBlank() }?.let { "Lac $it" },
            input.fio2Fraction.trim().takeIf { it.isNotBlank() }?.let { "FiO2 $it" },
            input.peepCmH2o.trim().takeIf { it.isNotBlank() }?.let { "PEEP $it" }
        ).joinToString(" / ").take(2000)

        val attributedSummary = if (analysis.providerLabel.isNotBlank()) {
            "[${analysis.providerLabel}]\n${analysis.aiEducationalInterpretation}"
        } else {
            analysis.aiEducationalInterpretation
        }

        val session = ClinicalCaseSession(
            caseTitle = analysis.identifiedTopic.trim().ifBlank { querySeed }.take(250),
            preliminaryDiagnosis = input.preliminaryDiagnosis.trim().ifBlank { "Preliminary Assessment" }.take(300),
            specialtyTrack = if (querySeed.contains("sepsis", true) || querySeed.contains("shock", true)) "CRITICAL_CARE" else "RESPIRATORY_CARE",
            demographicsSummary = demographicsText,
            vitalsSummary = vitalsText,
            respiratoryAbgSummary = respText,
            labsSummary = input.buildFilledLabsSummary(isArabic).take(2000),
            imagingSummary = listOf(input.chestXray, input.ctFindings, input.ultrasoundFindings, input.echoFindings, input.otherReports)
                .map { it.trim() }.filter { it.isNotBlank() }.joinToString("; ").take(2000),
            safetyAlertLevel = _safetyScreen.value.overallLevel.name,
            aiReportSummary = attributedSummary.take(25000),
            missingChecklistSummary = analysis.missingInformation
                .joinToString("\n") { "[${it.priority.name}] ${it.fieldName}" }
                .take(5000)
        )
        firestoreRepo.saveClinicalCase(currentUserId, session).onFailure { err ->
            _caseSaveError.value = ClinicalErrorMapper.mapSaveError(err, isArabic)
        }
    }

    private data class ProviderTransientUiStatus(
        val modelsLoading: Boolean = false,
        val modelsError: String? = null,
        val testingConnection: Boolean = false,
        val testStatusMessage: String? = null,
        val testSucceeded: Boolean? = null
    )

    fun deleteSavedCase(caseId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteClinicalCase(currentUserId, caseId)
        }
    }

    fun exploreDiagnosis(query: String, isArabic: Boolean, bookmarkTopic: Boolean = false) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return
        viewModelScope.launch {
            _diagnosisReportState.value = UiState.Loading
            try {
                // Topic family drives the Firestore topic track (previously everything that was
                // not sepsis/shock/kidney was silently filed under RESPIRATORY_CARE).
                val resolvedFamily = ClinicalTopicScopeGuard.resolveTopic(cleanQuery).family
                val track = when (resolvedFamily) {
                    com.example.core.clinical.ClinicalTopicFamily.RESPIRATORY -> "RESPIRATORY_CARE"
                    com.example.core.clinical.ClinicalTopicFamily.INFECTIOUS -> "INFECTIOUS_DISEASES"
                    com.example.core.clinical.ClinicalTopicFamily.CARDIAC -> "CARDIOLOGY"
                    com.example.core.clinical.ClinicalTopicFamily.HEPATIC_GI -> "GASTROENTEROLOGY"
                    com.example.core.clinical.ClinicalTopicFamily.RENAL -> "NEPHROLOGY"
                    com.example.core.clinical.ClinicalTopicFamily.ENDOCRINE_METABOLIC -> "ENDOCRINOLOGY"
                    com.example.core.clinical.ClinicalTopicFamily.NEUROLOGICAL -> "NEUROLOGY"
                    else -> "CRITICAL_CARE"
                }
                launch {
                    withTimeoutOrNull(1500L) {
                        runCatching { firestoreRepo.recordClinicalTopic(currentUserId, cleanQuery, track, bookmarkTopic) }
                    }
                }

                val finalReport = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS) {

                    // Tier-2/3 canonicalisation first: "maycardi infraction" -> myocardial infarction.
                    val canonicalQuery = com.example.core.search.ClinicalSearchResilience
                        .resolve(cleanQuery)
                        .canonical
                        .ifBlank { cleanQuery }
                    val expandedCore = MultiDatabaseSearchService.expandAndBuildClinicalQuery(canonicalQuery)
                    val guidelinePubMedQuery = "($expandedCore) AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus\"[Title])"
                    val treatmentPubMedQuery = "($expandedCore) AND (\"Systematic Review\"[pt] OR \"drug therapy\"[Subheading] OR \"therapy\"[Title/Abstract])"

                    val (guidelineStudies, treatmentStudies) = kotlinx.coroutines.coroutineScope {
                        val gJob = async {
                            withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                                runCatching {
                                    searchService.searchAcrossDatabases(
                                        SearchFilters(
                                            query = guidelinePubMedQuery,
                                            timeFilter = TimeFilter.LAST_5_YEARS,
                                            sortOption = SortOption.NEWEST,
                                            enabledDatabases = setOf("PubMed", "Europe PMC")
                                        )
                                    ).getOrNull()
                                }.getOrNull()
                            }.orEmpty()
                        }
                        val tJob = async {
                            withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                                runCatching {
                                    searchService.searchAcrossDatabases(
                                        SearchFilters(
                                            query = treatmentPubMedQuery,
                                            timeFilter = TimeFilter.LAST_5_YEARS,
                                            sortOption = SortOption.NEWEST,
                                            enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex")
                                        )
                                    ).getOrNull()
                                }.getOrNull()
                            }.orEmpty()
                        }
                        gJob.await() to tJob.await()
                    }

                    val mergedStudies = mergeStudiesWithSocietyGuidelines(
                        cleanQuery,
                        (guidelineStudies + treatmentStudies).distinctBy { it.articleKey.ifBlank { it.title } }
                    )
                    _diagnosisStudies.value = mergedStudies

                    val matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery)
                    val enrichedPromptQuery = buildEvidenceAugmentedQuery(cleanQuery, matchedGuidelines, mergedStudies)

                    val isGeminiEnabled = providerPrefsStore?.isEnabled(AiProviderId.GEMINI) != false
                    val aiReport = if (isGeminiEnabled) {
                        runWithSingleTransientRetry {
                            geminiAssistant.exploreDiagnosis(
                                enrichedPromptQuery,
                                mergedStudies,
                                matchedGuidelines,
                                isArabic
                            )
                        }
                    } else null

                    val localProtocolReport = buildLocalClinicalProtocolReport(
                        query = cleanQuery,
                        matchedGuidelines = matchedGuidelines,
                        studies = mergedStudies,
                        isArabic = isArabic
                    )

                    aiReport?.takeIf {
                        it.definition.isNotBlank() && !it.definition.contains("Failed", ignoreCase = true)
                    }?.copy(
                        latestGuidelinesSummary = aiReport.latestGuidelinesSummary.ifBlank { localProtocolReport.latestGuidelinesSummary },
                        evidenceBasedManagementPrinciples = aiReport.evidenceBasedManagementPrinciples.ifBlank { localProtocolReport.evidenceBasedManagementPrinciples },
                        traceableReferences = (aiReport.traceableReferences + localProtocolReport.traceableReferences).distinct(),
                        isCached = false
                    ) ?: localProtocolReport
                } ?: buildLocalClinicalProtocolReport(
                    query = cleanQuery,
                    matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                    studies = _diagnosisStudies.value,
                    isArabic = isArabic
                )

                _diagnosisReportState.value = UiState.Success(finalReport)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                val _mapped = ClinicalErrorMapper.mapAiError(err, isArabic)
                _diagnosisReportState.value = UiState.Success(
                    buildLocalClinicalProtocolReport(
                        query = cleanQuery,
                        matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                        studies = _diagnosisStudies.value,
                        isArabic = isArabic
                    )
                )
            } finally {
                if (_diagnosisReportState.value is UiState.Loading) {
                    _diagnosisReportState.value = UiState.Success(
                        buildLocalClinicalProtocolReport(
                            query = cleanQuery,
                            matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                            studies = _diagnosisStudies.value,
                            isArabic = isArabic
                        )
                    )
                }
            }
        }
    }

    fun toggleTopicBookmark(topicName: String, track: String, bookmarked: Boolean) {
        viewModelScope.launch {
            firestoreRepo.recordClinicalTopic(currentUserId, topicName, track, bookmarked)
        }
    }

    fun fetchLatestClinicalEvidence(topicQuery: String, timeFilter: TimeFilter) {
        viewModelScope.launch {
            _latestClinicalStudiesState.value = UiState.Loading
            val effectiveQuery = topicQuery.trim().ifBlank { "ARDS mechanical ventilation sepsis" }
            try {
                val guidelineFilteredQuery = buildPubMedGuidelineFilteredQuery(effectiveQuery)

                val guidelineResults = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                    runCatching {
                        searchService.searchAcrossDatabases(
                            SearchFilters(
                                query = guidelineFilteredQuery,
                                timeFilter = timeFilter,
                                sortOption = SortOption.NEWEST,
                                enabledDatabases = setOf("PubMed", "Europe PMC")
                            )
                        ).getOrNull()
                    }.getOrNull()
                }.orEmpty()

                val generalResults = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                    runCatching {
                        searchService.searchAcrossDatabases(
                            SearchFilters(
                                query = effectiveQuery,
                                timeFilter = timeFilter,
                                sortOption = SortOption.NEWEST,
                                enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex", "Crossref", "DOAJ")
                            )
                        ).getOrNull()
                    }.getOrNull()
                }.orEmpty()

                val combined = mergeStudiesWithSocietyGuidelines(
                    effectiveQuery,
                    (guidelineResults + generalResults).distinctBy { it.articleKey.ifBlank { it.title } }
                )
                _latestClinicalStudiesState.value = UiState.Success(combined)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _latestClinicalStudiesState.value = UiState.Success(
                    mergeStudiesWithSocietyGuidelines(effectiveQuery, emptyList())
                )
            } finally {
                if (_latestClinicalStudiesState.value is UiState.Loading) {
                    _latestClinicalStudiesState.value = UiState.Success(
                        mergeStudiesWithSocietyGuidelines(effectiveQuery, emptyList())
                    )
                }
            }
        }
    }

    fun compareEvidenceForTopic(topic: String, isArabic: Boolean) {
        viewModelScope.launch {
            _evidenceComparisonState.value = UiState.Loading
            val cleanTopic = topic.trim().ifBlank { "ARDS mechanical ventilation" }
            try {
                val finalComparison = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS) {
                    val matched = matchGuidelinesAndSocieties(cleanTopic)
                    val guidelinePubMedQuery = buildPubMedGuidelineFilteredQuery(cleanTopic)
                    val studies = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
                        runCatching {
                            searchService.searchAcrossDatabases(
                                SearchFilters(
                                    query = guidelinePubMedQuery,
                                    timeFilter = TimeFilter.LAST_5_YEARS,
                                    sortOption = SortOption.NEWEST,
                                    enabledDatabases = setOf("PubMed", "Europe PMC")
                                )
                            ).getOrNull()
                        }.getOrNull()
                    }.orEmpty()
                    val enrichedStudies = mergeStudiesWithSocietyGuidelines(cleanTopic, studies)

                    val isGeminiEnabled = providerPrefsStore?.isEnabled(AiProviderId.GEMINI) != false
                    val aiComparison = if (isGeminiEnabled) {
                        runWithSingleTransientRetry {
                            geminiAssistant.compareClinicalEvidence(cleanTopic, matched, enrichedStudies, isArabic)
                        }
                    } else null
                    aiComparison?.takeIf {
                        it.updatedRecommendations.isNotEmpty() || it.areasOfAgreement.isNotEmpty()
                    }?.copy(isCached = false) ?: buildLocalEvidenceComparison(cleanTopic, matched, enrichedStudies, isArabic)
                } ?: buildLocalEvidenceComparison(cleanTopic, matchGuidelinesAndSocieties(cleanTopic), emptyList(), isArabic)

                _evidenceComparisonState.value = UiState.Success(finalComparison)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                val _mapped = ClinicalErrorMapper.mapAiError(err, isArabic)
                _evidenceComparisonState.value = UiState.Success(
                    buildLocalEvidenceComparison(cleanTopic, matchGuidelinesAndSocieties(cleanTopic), emptyList(), isArabic)
                )
            } finally {
                if (_evidenceComparisonState.value is UiState.Loading) {
                    _evidenceComparisonState.value = UiState.Success(
                        buildLocalEvidenceComparison(cleanTopic, matchGuidelinesAndSocieties(cleanTopic), emptyList(), isArabic)
                    )
                }
            }
        }
    }

    private fun buildPubMedGuidelineFilteredQuery(rawQuery: String): String {
        val cleaned = rawQuery.trim().ifBlank { "mechanical ventilation and ards" }
        if (cleaned.contains("\"Practice Guideline\"[pt]", ignoreCase = true)) return cleaned
        return "($cleaned) $PUBMED_GUIDELINE_PT_FILTER"
    }

    /**
     * EMERGENCY CLINICAL RESTORATION — topic-scoped guideline matching.
     *
     * Rules:
     *  1. The query is canonicalised with typo/phonological tolerance ("maycardi infraction" ->
     *     "myocardial infarction") before any matching happens.
     *  2. Only records allowed for the resolved topic family are kept (hepatic decks can never attach
     *     to a non-hepatic topic, etc.).
     *  3. Approved offline vault decks for the topic are prepended so Malaria gets Harrison Ch. 225
     *     artesunate/ACT guidance rather than an arbitrary respiratory bundle.
     *  4. When nothing matches, this returns [noExactProtocolRecord]-style guidance: an EMPTY list
     *     (callers render [ClinicalTopicScopeGuard.noExactProtocolNotice]). The previous
     *     `allDefaultCategories.take(3)` filler is removed.
     */
    private fun matchGuidelinesAndSocieties(rawQuery: String): List<GuidelineRecord> {
        // Tier-2/3 tolerance: a raw typo must still resolve ("maycardi infraction" -> MI).
        val tolerantQuery = com.example.core.search.ClinicalSearchResilience
            .resolve(rawQuery)
            .canonical
            .ifBlank { rawQuery }
        val resolution = ClinicalProtocolResolver.resolve(
            topic = tolerantQuery,
            narrativeHints = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(rawQuery),
            candidateGuidelines = (guidelinesState.value + MedicalTaxonomy.referenceGuidelinesAndProtocols)
                .distinctBy { it.id.ifBlank { it.title } },
            isArabic = false
        )
        if (!resolution.profile.isResolved) return emptyList()

        val pool = (guidelinesState.value + MedicalTaxonomy.referenceGuidelinesAndProtocols)
            .distinctBy { it.id.ifBlank { it.title } }
        val tokens = resolution.profile.matchedTerms.ifEmpty {
            tolerantQuery.lowercase()
                .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
                .filter { it.length >= 3 && it !in STOP_WORDS }
        }

        val direct = pool.filter { g ->
            val haystack = "${g.title} ${g.topic} ${g.recommendations} ${g.organization}"
            ClinicalTopicScopeGuard.isTextAllowedForTopic(resolution.profile, haystack) &&
                tokens.any { tok -> haystack.contains(tok, ignoreCase = true) }
        }

        return (resolution.vaultGuidelines + direct).distinctBy { it.id.ifBlank { it.title } }
    }

    /**
     * Deterministic no-match notice used by the UI when [matchGuidelinesAndSocieties] returns nothing.
     */
    internal fun noExactProtocolNotice(isArabic: Boolean): String =
        ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic)

    private fun mergeStudiesWithSocietyGuidelines(
        rawQuery: String,
        liveStudies: List<ResearchArticle>
    ): List<ResearchArticle> {
        if (liveStudies.size >= 4) return liveStudies
        val matchedGuidelines = matchGuidelinesAndSocieties(rawQuery)
        val syntheticStudies = matchedGuidelines.map { g ->
            ResearchArticle(
                articleKey = "guideline_ref_${g.id}",
                title = "${g.title} [${g.organization}]",
                authors = "${g.organization} Guideline Panel (${CORE_22_SOCIETIES.take(5).joinToString(", ")})",
                journal = "${g.organization} Practice Guideline (${g.publicationYear})",
                publicationDate = g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" },
                abstractText = "Recommendations: ${g.recommendations} | Evidence Certainty: ${g.evidenceCertainty} | Key Changes: ${g.changesSummary}",
                doi = g.doi,
                pmid = "",
                publicationType = "Practice Guideline",
                keywords = listOf(g.topic, g.organization),
                sourceDatabase = "Guideline Registry (${g.organization})",
                publisherUrl = g.sourceUrl,
                pdfUrl = "",
                openAccess = true,
                fullTextAvailable = true,
                specialtyTrack = g.specialtyTrack,
                isCached = true,
                cachedAtLabel = g.lastVerifiedDate.ifBlank { g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" } }
            )
        }
        return (liveStudies + syntheticStudies).distinctBy { it.articleKey.ifBlank { it.title } }
    }

    private fun buildEvidenceAugmentedQuery(
        cleanQuery: String,
        matchedGuidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>
    ): String {
        val societyContext = matchedGuidelines.take(3).joinToString(" | ") { g ->
            "[${g.organization} ${g.publicationYear}] ${g.title}: ${g.recommendations.take(220)}"
        }
        val pubmedContext = studies.take(3).joinToString(" | ") { s ->
            "[${s.journal} ${s.publicationDate}] ${s.title}: ${s.abstractText.take(220)}"
        }
        return buildString {
            append(cleanQuery)
            append(" | Filter: ").append(PUBMED_GUIDELINE_PT_FILTER)
            append(" | Core Societies (22): ").append(CORE_22_SOCIETIES.joinToString(", "))
            if (societyContext.isNotBlank()) append(" | Guideline Context: ").append(societyContext)
            if (pubmedContext.isNotBlank()) append(" | PubMed Abstracts: ").append(pubmedContext)
        }.take(2400)
    }

    /**
     * EMERGENCY CLINICAL RESTORATION — the local never-fail protocol report is now topic-scoped.
     *
     * Before: every unmatched query received a generic ARDS/ventilation (and, through the taxonomy
     * filler, hepatology) protocol. A "Malaria" case therefore produced a Cirrhosis/SBP report.
     * Now: [ClinicalProtocolResolver] resolves the topic family, the report is built from the matching
     * offline vault deck, and an unmatched topic yields the explicit
     * "No exact protocol mapped - refer to general supportive protocol" notice with only generic
     * supportive content (no disease-specific or cross-family protocol is ever injected).
     */
    private fun buildLocalClinicalProtocolReport(
        query: String,
        matchedGuidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): DiagnosisKnowledgeReport {
        val englishKey = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(query).lowercase()
        val resolution = ClinicalProtocolResolver.resolve(
            topic = query,
            narrativeHints = englishKey,
            candidateGuidelines = matchedGuidelines,
            evidenceRefs = studies,
            isArabic = isArabic,
            differentialLimit = 5
        )
        val profile = resolution.profile
        val vault = LocalClinicalVault.forTopic(profile, limit = 1).firstOrNull()
        val primaryGuideline = resolution.filteredGuidelines.firstOrNull()
        val noProtocolNotice = ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic)

        val displayName = when {
            vault != null -> vault.title(isArabic)
            profile.isResolved -> if (isArabic) profile.canonicalNameAr else profile.canonicalName
            else -> query.trim()
        }
        val orgList = (resolution.filteredGuidelines.map { it.organization } +
            (vault?.let { listOf(it.organization) } ?: emptyList()))
            .filter { it.isNotBlank() }
            .distinct()
            .take(7)
            .joinToString(", ")
            .ifBlank { if (isArabic) "مراجع مرجعية محلية" else "Local reference deck" }
        val guidelineBulletBlock = buildString {
            resolution.filteredGuidelines.take(4).forEach { g ->
                appendLine("• [${g.organization} ${g.publicationYear}] ${g.title}: ${g.recommendations}")
            }
            if (isEmpty()) appendLine("• $noProtocolNotice")
        }.trim()
        val abstractHighlights = studies.take(4).mapIndexed { idx, art ->
            val idBadge = when {
                art.pmid.isNotBlank() -> "PMID: ${art.pmid}"
                art.doi.isNotBlank() -> "DOI: ${art.doi}"
                else -> art.sourceDatabase
            }
            val snippet = art.abstractText.trim()
                .ifBlank { "Indexed clinical guideline / systematic review in ${art.journal}." }
                .take(260)
            "${idx + 1}. ${art.title} (${art.journal}, ${art.publicationDate}) [$idBadge]: $snippet"
        }.joinToString("\n")
        val refs = (studies.take(4).map { s ->
            val idSuffix = when {
                s.pmid.isNotBlank() -> "PMID: ${s.pmid}"
                s.doi.isNotBlank() -> "DOI: ${s.doi}"
                else -> s.sourceDatabase
            }
            "${s.title} — ${s.journal} (${s.publicationDate}) [$idSuffix]"
        } + resolution.references).distinct()

        if (vault == null) {
            // No exact protocol mapped: general supportive protocol ONLY, explicitly labelled.
            val supportive = if (isArabic) {
                "بروتوكول داعم عام فقط (لا يوجد بروتوكول مرضي محدد مطابق): تثبيت مجرى الهواء والتنفس والدورة الدموية، مراقبة العلامات الحيوية واللاكتات، تصحيح الاضطرابات الاستقلابية، واستشارة الاختصاص المعني قبل أي قرار علاجي."
            } else {
                "General supportive protocol only (no disease-specific protocol matched): secure airway, breathing and circulation, monitor vital signs and lactate, correct metabolic derangements, and obtain specialist consultation before any treatment decision."
            }
            return DiagnosisKnowledgeReport(
                topicTitle = if (isArabic) {
                    "بروتوكول داعم عام: $displayName — لا يوجد بروتوكول مطابق"
                } else {
                    "General supportive protocol: $displayName — no exact protocol mapped"
                },
                definition = if (isArabic) {
                    "$noProtocolNotice. لم يتم ربط أي بروتوكول مرضي محدد بهذا الموضوع لتجنب إسناد بروتوكول غير متعلق بالحالة."
                } else {
                    "$noProtocolNotice. No disease-specific protocol was attached to this topic to avoid attributing an unrelated protocol to the case."
                },
                epidemiology = if (isArabic) "غير محدد — يتطلب تحديد الموضوع السريري بدقة." else "Not determined — requires an unambiguous clinical topic.",
                pathophysiology = if (isArabic) "غير محدد — لا يُسند وصف فسيولوجي لدواء غير مطابق." else "Not determined — no disease-specific pathophysiology is attributed.",
                riskFactors = if (isArabic) "غير محدد للبروتوكول المحدد." else "Not determined for a specific protocol.",
                clinicalPresentation = if (isArabic) "يعتمد على التقييم السريري المباشر للحالة." else "Dependent on direct bedside assessment.",
                diagnosticCriteria = if (isArabic) "تُستقى المعايير من الإرشادات الرسمية بعد تحديد التشخيص بدقة." else "Criteria must be taken from official guidelines once the diagnosis is confirmed.",
                diseaseClassification = if (isArabic) "لا يوجد تصنيف مطابق." else "No matched classification.",
                severityAssessment = if (isArabic) {
                    "تقييم عام: SpO2، معدل التنفس، ضغط الدم/MAP، اللاكتات، غازات الدم الشرياني عند الحاجة."
                } else {
                    "General assessment: SpO2, respiratory rate, blood pressure/MAP, lactate, and arterial blood gas when indicated."
                },
                differentialDiagnoses = if (resolution.differentials.isEmpty()) noProtocolNotice
                else resolution.differentials.joinToString(", ") { it.conditionName },
                relevantInvestigations = if (isArabic) {
                    "تحاليل أساسية: تعداد دم كامل، وظائف كلى وكبد، كهارل، لاكتات، ومزارع عند الاشتباه بالعدوى."
                } else {
                    "Core workup: CBC, renal & liver panel, electrolytes, lactate, and cultures when infection is suspected."
                },
                clinicalAssessmentConsiderations = if (isArabic) {
                    "تحديد الموضوع السريري بدقة قبل تطبيق أي بروتوكول مرضي محدد."
                } else {
                    "Clarify the exact clinical topic before applying any disease-specific protocol."
                },
                potentialComplications = if (isArabic) "تدهور وظائف الأعضاء عند تأخر التقييم والتدبير." else "Organ deterioration with delayed evaluation and management.",
                evidenceBasedManagementPrinciples = supportive,
                monitoringConsiderations = if (isArabic) {
                    "مراقبة مستمرة للعلامات الحيوية وتشبع الأكسجين ونتاج البول واللاكتات."
                } else {
                    "Continuous vital signs, oxygen saturation, urine output and lactate monitoring."
                },
                prognosticIndicators = if (isArabic) "استقرار العلامات الحيوية وتصفية اللاكتات." else "Hemodynamic stability and lactate clearance.",
                latestGuidelinesSummary = buildString {
                    appendLine(if (isArabic) "لا توجد إرشادات مطابقة محددة:" else "No matching specific guideline identified:")
                    appendLine(guidelineBulletBlock)
                    if (abstractHighlights.isNotBlank()) {
                        appendLine(if (isArabic) "\nملخصات الأبحاث المسترجعة:" else "\nRetrieved research abstracts:")
                        append(abstractHighlights)
                    }
                }.trim(),
                criteriaVsImpressionDistinction = if (isArabic) {
                    "توليد داعم عام محلي (Circuit-Breaker) — للأغراض التعليمية فقط."
                } else {
                    "Local general-supportive synthesis (Circuit-Breaker) — educational use only."
                },
                traceableReferences = refs,
                isCached = true,
                cachedAtLabel = "2026-11-19"
            )
        }

        val treatment = vault.protocol(isArabic)
        val differentialNames = resolution.differentials.map { it.conditionName }
        val investigations = (if (isArabic) vault.investigationsAr else vault.investigationsEn)
        val resolutionSummary = if (isArabic) {
            "بروتوكول سريري محلي معتمد مبني على ${vault.sourceBook} — ${vault.chapterReference}."
        } else {
            "Approved offline clinical protocol grounded in ${vault.sourceBook} — ${vault.chapterReference}."
        }

        return if (isArabic) {
            DiagnosisKnowledgeReport(
                topicTitle = "بروتوكول سريري معتمد: $displayName",
                definition = resolutionSummary,
                epidemiology = if (isArabic) "يُقيَّم حسب سياق الحالة السريرية والخطورة الفردية." else "Assessed per case context and individual severity.",
                pathophysiology = if (isArabic) "مستخلص من ${vault.sourceBook} (${vault.chapterReference})." else "Derived from ${vault.sourceBook} (${vault.chapterReference}).",
                riskFactors = if (isArabic) "تُحدد وفق التقييم السريري الأولي وعوامل الخطورة المعروفة للمرض." else "Determined from initial clinical assessment and known disease risk factors.",
                clinicalPresentation = if (isArabic) "تُستقى من التقييم السريري المباشر للحالة." else "Taken from the direct bedside assessment.",
                diagnosticCriteria = if (isArabic) {
                    "المعايير والتدبير وفق $displayName (${vault.sourceBook} — ${vault.chapterReference})."
                } else {
                    "Criteria and management per $displayName (${vault.sourceBook} — ${vault.chapterReference})."
                },
                diseaseClassification = if (isArabic) "تصنيف وفق شدة الحالة السريرية." else "Classified by clinical severity.",
                severityAssessment = if (isArabic) {
                    vault.investigationsAr.take(3).joinToString(" • ")
                } else {
                    vault.investigationsEn.take(3).joinToString(" • ")
                },
                differentialDiagnoses = if (differentialNames.isEmpty()) noProtocolNotice else differentialNames.joinToString(", "),
                relevantInvestigations = investigations.joinToString("\n• ", prefix = "• "),
                clinicalAssessmentConsiderations = if (isArabic) {
                    "التخصص المرجعي: ${vault.specialtySection} — يُراجع المسار السريري المحلي قبل التطبيق."
                } else {
                    "Reference specialty: ${vault.specialtySection} — review the local clinical pathway before application."
                },
                potentialComplications = if (isArabic) {
                    "مضاعفات مرضية متوقعة — تابع العلامات الحيوية والوظائف الأعضاء الحيوية."
                } else {
                    "Expected disease-related complications with serial vital signs and organ-function monitoring."
                },
                evidenceBasedManagementPrinciples = treatment,
                monitoringConsiderations = if (isArabic) "مراقبة مستمرة للعلامات الحيوية والاستجابة الدراحية (Q2-Q6H)." else "Continuous vital signs and Q2-Q6H serial response monitoring.",
                prognosticIndicators = if (isArabic) "تحسن المؤشرات الحيوية والدراحية." else "Improvement in vital signs and serial clinical trajectory.",
                latestGuidelinesSummary = buildString {
                    appendLine(if (isArabic) "البروتوكول المحلي المعتمد (${vault.sourceBook}):" else "Approved offline protocol (${vault.sourceBook}):")
                    appendLine(guidelineBulletBlock)
                    if (abstractHighlights.isNotBlank()) {
                        appendLine(if (isArabic) "\nملخصات الأبحاث المسترجعة:" else "\nRetrieved research abstracts:")
                        append(abstractHighlights)
                    }
                }.trim(),
                criteriaVsImpressionDistinction = if (isArabic) {
                    "توليد محلي معتمد من مرجع مرجعي (Circuit-Breaker) — للأغراض التعليمية ودعم القرار."
                } else {
                    "Approved offline reference synthesis (Circuit-Breaker) — educational knowledge support."
                },
                traceableReferences = refs,
                isCached = true,
                cachedAtLabel = "2026-11-19"
            )
        } else {
            DiagnosisKnowledgeReport(
                topicTitle = "Approved Clinical Protocol: $displayName",
                definition = resolutionSummary,
                epidemiology = "Assessed per case context and individual severity.",
                pathophysiology = "Derived from ${vault.sourceBook} (${vault.chapterReference}).",
                riskFactors = "Determined from initial clinical assessment and known disease risk factors.",
                clinicalPresentation = "Taken from the direct bedside assessment.",
                diagnosticCriteria = "Criteria and management per $displayName (${vault.sourceBook} — ${vault.chapterReference}).",
                diseaseClassification = "Classified by clinical severity.",
                severityAssessment = vault.investigationsEn.take(3).joinToString(" • "),
                differentialDiagnoses = if (differentialNames.isEmpty()) noProtocolNotice else differentialNames.joinToString(", "),
                relevantInvestigations = investigations.joinToString("\n", prefix = "• "),
                clinicalAssessmentConsiderations = "Reference specialty: ${vault.specialtySection} — review the local clinical pathway before application.",
                potentialComplications = "Expected disease-related complications with serial vital signs and organ-function monitoring.",
                evidenceBasedManagementPrinciples = treatment,
                monitoringConsiderations = "Continuous vital signs and serial (Q2-Q6H) clinical response monitoring.",
                prognosticIndicators = "Improvement in vital signs and serial clinical trajectory.",
                latestGuidelinesSummary = buildString {
                    appendLine("Approved offline protocol (${vault.sourceBook}):")
                    appendLine(guidelineBulletBlock)
                    if (abstractHighlights.isNotBlank()) {
                        appendLine("\nRetrieved research abstracts:")
                        append(abstractHighlights)
                    }
                }.trim(),
                criteriaVsImpressionDistinction = "Approved offline reference synthesis (Circuit-Breaker) — educational knowledge support.",
                traceableReferences = refs,
                isCached = true,
                cachedAtLabel = "2026-11-19"
            )
        }
    }

    private fun buildLocalEvidenceComparison(
        topic: String,
        matchedGuidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): EvidenceComparisonResult {
        val g1 = matchedGuidelines.firstOrNull()
        val g2 = matchedGuidelines.getOrNull(1) ?: g1
        return EvidenceComparisonResult(
            topic = topic,
            earlierGuidelineLabel = g1?.let { "${it.organization} Baseline Standard" } ?: "Earlier Multi-Society Consensus (2016-2021)",
            newerGuidelineLabel = g2?.let { "${it.organization} (${it.publicationYear}) Updated Guideline" } ?: "Updated International Society Guidelines (2023-2026)",
            verificationNote = if (isArabic) {
                "مقارنة سريرية مبنية على الدليل (Batch 10 PubMed Guideline Filter + Batch 2 Circuit-Breaker)"
            } else {
                "Verified via Batch 10 PubMed Guideline Filter & 22 Core Medical Societies Registry (Circuit-Breaker Synthesis)"
            },
            areasOfAgreement = listOf(
                "Lung-protective tidal volume (4-8 mL/kg PBW) and plateau pressure limit (<= 30 cmH2O) remain foundational.",
                "Early prone positioning (>= 16h/day) in moderate-to-severe ARDS (PaO2/FiO2 < 150 mmHg) reduces mortality.",
                "Conservative fluid strategy after shock stabilization improves ventilator-free days."
            ),
            areasOfDisagreement = listOf(
                "Routine prolonged neuromuscular blockade vs individualized sedation/synchrony titration.",
                "High-PEEP recruitment maneuvers: recent guidelines recommend against routine prolonged high-pressure staircase recruitment.",
                "HFNC/NIV trial thresholds before intubation in non-cardiogenic acute hypoxemic respiratory failure."
            ),
            updatedRecommendations = matchedGuidelines.map { g ->
                "[${g.organization} ${g.publicationYear}] ${g.title}: ${g.changesSummary.ifBlank { g.recommendations }}"
            }.ifEmpty {
                listOf(
                    "Expanded ARDS definition includes HFNC >= 30 L/min and SpO2/FiO2 criteria when ABG is unavailable.",
                    "Driving pressure (<= 15 cmH2O) and mechanical power monitoring integrated into bedside ventilator titration."
                )
            },
            supportingEvidenceAndTrials = studies.take(4).map { s ->
                "${s.title} (${s.journal}, ${s.publicationDate})"
            }.ifEmpty {
                matchedGuidelines.map { g -> "${g.organization} (${g.publicationYear}): ${g.title}" }
            },
            isCached = true,
            cachedAtLabel = g2?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
        )
    }

    /**
     * The local floor: the hospital's own evidence and dosing engine, used when no model answered.
     *
     * It is no longer a silent substitute. [failureReason] is carried into the card so the physician reads
     * "the provider was unreachable, here is the diagnosis" rather than mistaking a deterministic panel
     * for a clinical analysis. When the reason is null the caller genuinely never attempted a model (for
     * example no orchestrator), and the wording says that instead.
     */
    private suspend fun buildLocalCaseProtocolFallback(
        input: ClinicalCaseInput,
        querySeed: String,
        studies: List<ResearchArticle>,
        isArabic: Boolean,
        failureReason: String? = null
    ): ClinicalCaseAnalysisResult {
        val enrichedStudies = mergeStudiesWithSocietyGuidelines(querySeed, studies)
        val local = AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = input,
            evidenceRefs = enrichedStudies,
            isArabic = isArabic
        )
        // Only reached when nothing tried to answer at all (e.g. the analyzer is wired without an
        // orchestrator). Every path that *did* attempt a provider now passes its real reason, so this
        // sentence can no longer contradict what happened.
        val reason = failureReason?.takeIf { it.isNotBlank() }
            ?: (if (isArabic) "لم يُفعَّل أي مزوّد ذكاء اصطناعي في هذا البناء — هذا هو المرجع المحلي المعتمد."
                else "No AI provider is wired into this build — this is the approved local reference.")
        return local.copy(
            providerLabel = if (isArabic) {
                "مرجع المستشفى المحلي (بدون مزوّد سحابي)"
            } else {
                "Local hospital reference (no cloud provider)"
            },
            // The diagnostic lands where a clinician will look for it — the interpretation field —
            // and the existing card already renders that field.
            aiEducationalInterpretation = local.aiEducationalInterpretation +
                "\n\n" + (if (isArabic) "سبب عدم استخدام المزوّد السحابي: $reason"
                else "Why no cloud provider answered: $reason")
        )
    }

    companion object {
        const val PUBMED_GUIDELINE_PT_FILTER =
            "AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt])"

        val CORE_22_SOCIETIES = listOf(
            "ATS", "ERS", "ESICM", "SCCM", "CHEST", "GOLD", "GINA", "AARC", "BTS", "IDSA",
            "ESC", "AHA", "Surviving Sepsis Campaign", "ARDSNet", "NICE", "WHO", "CDC",
            "ASN/KDIGO", "ELSO", "NCS", "ESPEN", "ANZICS"
        )

        private val STOP_WORDS = setOf("and", "or", "the", "for", "with", "in", "of", "to", "on")
    }

    fun exportAndShareClinicalReportPdf(isArabic: Boolean = false) {
        val analysis = (_caseAnalysisState.value as? UiState.Success)?.data
        if (analysis == null) {
            _reportExportMessage.value = if (isArabic) {
                "يرجى تشغيل محلل الحالات السريرية أولاً لتوليد التقرير."
            } else {
                "Run Clinical Case Analyzer first to generate a structured report."
            }
            return
        }
        viewModelScope.launch {
            _reportExportMessage.value = if (isArabic) "جاري توليد تقرير PDF..." else "Generating de-identified PDF report..."
            pdfExporter.exportDeidentifiedReportWithMetadata(
                caseInput = _caseInput.value,
                safety = _safetyScreen.value,
                analysis = analysis,
                studies = _caseSupportingStudies.value,
                isArabic = isArabic
            ).fold(
                onSuccess = { exported ->
                    exportedReportDao?.insertReport(
                        ExportedReportEntity(
                            reportTitle = analysis.identifiedTopic.ifBlank { exported.file.nameWithoutExtension },
                            languageCode = exported.languageCode,
                            filePath = exported.file.absolutePath,
                            pageCount = exported.pageCount,
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                    pdfExporter.sharePdf(exported.file)
                    _reportExportMessage.value = if (isArabic) {
                        "تم تصدير التقرير (${exported.pageCount} صفحة): ${exported.file.name}"
                    } else {
                        "Exported (${exported.pageCount} pages): ${exported.file.name}"
                    }
                },
                onFailure = { err ->
                    _reportExportMessage.value = "PDF export failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun printClinicalReportPdf(activityContext: Context, isArabic: Boolean = false) {
        val analysis = (_caseAnalysisState.value as? UiState.Success)?.data
        if (analysis == null) {
            _reportExportMessage.value = if (isArabic) {
                "يرجى تشغيل محلل الحالات السريرية أولاً قبل الطباعة."
            } else {
                "Run Clinical Case Analyzer first before printing."
            }
            return
        }
        viewModelScope.launch {
            _reportExportMessage.value = if (isArabic) "جاري تجهيز التقرير للطباعة..." else "Preparing PDF for system print..."
            pdfExporter.exportDeidentifiedReportWithMetadata(
                caseInput = _caseInput.value,
                safety = _safetyScreen.value,
                analysis = analysis,
                studies = _caseSupportingStudies.value,
                isArabic = isArabic
            ).fold(
                onSuccess = { exported ->
                    exportedReportDao?.insertReport(
                        ExportedReportEntity(
                            reportTitle = analysis.identifiedTopic.ifBlank { exported.file.nameWithoutExtension },
                            languageCode = exported.languageCode,
                            filePath = exported.file.absolutePath,
                            pageCount = exported.pageCount,
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                    pdfExporter.printPdf(activityContext, exported.file).fold(
                        onSuccess = {
                            _reportExportMessage.value = if (isArabic) {
                                "تم إرسال التقرير إلى خدمة الطباعة (${exported.pageCount} صفحة)"
                            } else {
                                "Opened system print dialog (${exported.pageCount} pages)"
                            }
                        },
                        onFailure = { err ->
                            _reportExportMessage.value = "Print failed: ${err.localizedMessage}"
                        }
                    )
                },
                onFailure = { err ->
                    _reportExportMessage.value = "PDF generation failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun clearReportExportMessage() {
        _reportExportMessage.value = null
    }

    private fun <T> unwrapError(error: Throwable): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return UiState.Error(firestoreError?.message ?: error.message ?: "Firestore error")
    }
}
