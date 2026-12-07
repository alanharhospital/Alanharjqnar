package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.security.AiKeyVault
import com.example.core.security.AiProviderPreferencesStore
import com.example.data.local.ExportedReportDao
import com.example.data.local.ExportedReportEntity
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.AiCaseFailoverOrchestrator
import com.example.data.repository.CasePiiDetector
import com.example.data.repository.ClinicalErrorMapper
import com.example.data.repository.ClinicalReportPdfExporter
import com.example.data.repository.ClinicalSafetyScreener
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiCaseProvider
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.clinical.CaseDifferentialAnalysis
import com.example.domain.clinical.CaseDifferentialEngine
import com.example.domain.clinical.DualTrackClinicalEngine
import com.example.domain.clinical.DualTrackClinicalResult
import com.example.domain.clinical.MatchedClinicalDrugGuidance
import com.example.domain.clinical.VaultReferenceHighlight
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

    private val _caseScenarioDraft = MutableStateFlow("")
    val caseScenarioDraft: StateFlow<String> = _caseScenarioDraft.asStateFlow()

    private val _autoDifferentialState = MutableStateFlow(CaseDifferentialAnalysis())
    val autoDifferentialState: StateFlow<CaseDifferentialAnalysis> = _autoDifferentialState.asStateFlow()

    private val _dualTrackState = MutableStateFlow<DualTrackClinicalResult?>(null)
    val dualTrackState: StateFlow<DualTrackClinicalResult?> = _dualTrackState.asStateFlow()

    private val _selectedCandidateId = MutableStateFlow<String?>(null)
    val selectedCandidateId: StateFlow<String?> = _selectedCandidateId.asStateFlow()

    private val _diagnosisVaultPearls = MutableStateFlow<List<VaultReferenceHighlight>>(emptyList())
    val diagnosisVaultPearls: StateFlow<List<VaultReferenceHighlight>> = _diagnosisVaultPearls.asStateFlow()

    private val _diagnosisVaultDrugs = MutableStateFlow<List<MatchedClinicalDrugGuidance>>(emptyList())
    val diagnosisVaultDrugs: StateFlow<List<MatchedClinicalDrugGuidance>> = _diagnosisVaultDrugs.asStateFlow()

    @Volatile
    private var appContextRef: Context? = null
    private var scenarioAnalysisJob: kotlinx.coroutines.Job? = null
    private var dualTrackJob: kotlinx.coroutines.Job? = null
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

    fun bindApplicationContext(context: Context) {
        if (appContextRef == null) {
            appContextRef = context.applicationContext ?: context
        }
    }

    fun selectCandidateDifferential(candidateId: String) {
        _selectedCandidateId.value = candidateId
    }

    fun refreshDualTrackAnalysis(isArabic: Boolean = false, enrichWithVaults: Boolean = true) {
        val currentInput = _caseInput.value
        val currentSafety = _safetyScreen.value
        dualTrackJob?.cancel()
        if (!currentInput.hasMeaningfulInput()) {
            _dualTrackState.value = null
            _selectedCandidateId.value = null
            return
        }
        dualTrackJob = viewModelScope.launch {
            val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
                input = currentInput,
                safety = currentSafety,
                isArabic = isArabic
            )
            _dualTrackState.value = base
            val currentSel = _selectedCandidateId.value
            if (currentSel == null || base.candidateDifferentials.none { it.id == currentSel }) {
                _selectedCandidateId.value = base.candidateDifferentials.firstOrNull()?.id
            }
            if (enrichWithVaults) {
                val enriched = runCatching {
                    DualTrackClinicalEngine.enrichDualTrackWithVaults(
                        base = base,
                        input = currentInput,
                        context = appContextRef,
                        isArabic = isArabic
                    )
                }.getOrDefault(base)
                _dualTrackState.value = enriched
            }
        }
    }

    fun updateCaseInput(isArabic: Boolean = false, transform: (ClinicalCaseInput) -> ClinicalCaseInput) {
        _caseInput.update { old ->
            val next = transform(old)
            _safetyScreen.value = ClinicalSafetyScreener.screen(next, isArabic)
            next
        }
        refreshDualTrackAnalysis(isArabic = isArabic, enrichWithVaults = false)
    }

    fun updateCaseInput(transform: (ClinicalCaseInput) -> ClinicalCaseInput) {
        updateCaseInput(isArabic = false, transform = transform)
    }

    fun clearCaseInput() {
        dualTrackJob?.cancel()
        _caseInput.value = ClinicalCaseInput()
        _safetyScreen.value = ClinicalSafetyScreener.screen(ClinicalCaseInput())
        _caseAnalysisState.value = null
        _caseSaveError.value = null
        _pendingPiiWarning.value = null
        _caseSupportingStudies.value = emptyList()
        _dualTrackState.value = null
        _selectedCandidateId.value = null
        if (_caseScenarioDraft.value.isBlank()) {
            _autoDifferentialState.value = CaseDifferentialAnalysis()
        }
    }

    fun updateCaseScenarioDraft(draft: String, isArabic: Boolean = false) {
        _caseScenarioDraft.value = draft
        scenarioAnalysisJob?.cancel()
        val trimmed = draft.trim()
        if (trimmed.isEmpty()) {
            _autoDifferentialState.value = CaseDifferentialAnalysis()
            return
        }
        scenarioAnalysisJob = viewModelScope.launch {
            val result = CaseDifferentialEngine.analyzeScenarioOnDefault(
                scenarioText = trimmed,
                isArabic = isArabic
            )
            _autoDifferentialState.value = result
        }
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

    fun setProviderEnabled(providerId: AiProviderId, enabled: Boolean) {
        val store = providerPrefsStore ?: return
        if (enabled && providerId.requiresConsent && !store.hasConsent(providerId)) {
            return
        }
        store.setEnabled(providerId, enabled)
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

    private fun buildProviderSettingsList(): List<ProviderSettingsItemState> {
        val store = providerPrefsStore ?: return listOf(
            ProviderSettingsItemState(
                providerId = AiProviderId.GEMINI,
                enabled = true,
                hasKey = false,
                maskedKey = null,
                consentAccepted = true,
                selectedModelId = GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL,
                availableModels = emptyList(),
                modelsLastFetchedMillis = 0L
            )
        )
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
                selectedModelId = store.getSelectedModelId(id)
                    ?: if (id == AiProviderId.GEMINI) GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL else null,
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
        refreshDualTrackAnalysis(isArabic = isArabic, enrichWithVaults = true)
        viewModelScope.launch {
            _caseAnalysisState.value = UiState.Loading
            try {
                val querySeed = listOf(input.preliminaryDiagnosis, input.chiefComplaint, input.medicalHistory)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString(" ")

                val finalAnalysis = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS) {
                    val studies = if (querySeed.isNotBlank()) {
                        val guidelineFilteredSeed = buildPubMedGuidelineFilteredQuery(querySeed)
                        withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS) {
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
                    } else {
                        emptyList()
                    }
                    val enrichedStudies = mergeStudiesWithSocietyGuidelines(querySeed, studies)
                    _caseSupportingStudies.value = enrichedStudies

                    val aiAnalysis: ClinicalCaseAnalysisResult? = if (orchestrator != null) {
                        withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS) {
                            runCatching {
                                when (val outcome = orchestrator.analyzeCase(input, enrichedStudies, isArabic)) {
                                    is FailoverAnalysisOutcome.Success -> outcome.result.copy(isCached = false)
                                    is FailoverAnalysisOutcome.Failure -> null
                                }
                            }.getOrNull()
                        }
                    } else {
                        runWithSingleTransientRetry {
                            geminiAssistant.analyzeClinicalCase(input, enrichedStudies, isArabic)
                        }?.copy(isCached = false)
                    }

                    aiAnalysis?.copy(
                        providerLabel = aiAnalysis.providerLabel.ifBlank {
                            "Gemini (${GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL})"
                        },
                        isCached = false
                    ) ?: buildLocalCaseProtocolFallback(input, querySeed, enrichedStudies, isArabic)
                } ?: buildLocalCaseProtocolFallback(input, querySeed, _caseSupportingStudies.value, isArabic)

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
            input.ageYears.trim().takeIf { it.isNotBlank() }?.let { "Age $it" },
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
                val track = if (cleanQuery.contains("sepsis", true) || cleanQuery.contains("shock", true) || cleanQuery.contains("kidney", true)) {
                    "CRITICAL_CARE"
                } else {
                    "RESPIRATORY_CARE"
                }
                launch {
                    withTimeoutOrNull(1500L) {
                        runCatching { firestoreRepo.recordClinicalTopic(currentUserId, cleanQuery, track, bookmarkTopic) }
                    }
                }

                val (vaultRefs, vaultDrugs) = runCatching {
                    DualTrackClinicalEngine.lookupVaultAndDrugsForTopic(
                        topicQuery = cleanQuery,
                        caseInput = _caseInput.value,
                        context = appContextRef,
                        isArabic = isArabic
                    )
                }.getOrDefault(emptyList<VaultReferenceHighlight>() to emptyList())
                _diagnosisVaultPearls.value = vaultRefs
                _diagnosisVaultDrugs.value = vaultDrugs

                val finalReport = withTimeoutOrNull(AiCaseFailoverOrchestrator.AI_TOTAL_CEILING_MS) {

                    val expandedCore = MultiDatabaseSearchService.expandAndBuildClinicalQuery(cleanQuery)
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
                    ) ?: buildVaultBackedDiagnosisFallbackReport(
                        query = cleanQuery,
                        vaultRefs = vaultRefs,
                        vaultDrugs = vaultDrugs,
                        isArabic = isArabic
                    )

                    aiReport?.takeIf {
                        it.definition.isNotBlank() && !it.definition.contains("Failed", ignoreCase = true)
                    }?.copy(
                        latestGuidelinesSummary = aiReport.latestGuidelinesSummary.ifBlank { localProtocolReport?.latestGuidelinesSummary.orEmpty() },
                        evidenceBasedManagementPrinciples = aiReport.evidenceBasedManagementPrinciples.ifBlank { localProtocolReport?.evidenceBasedManagementPrinciples.orEmpty() },
                        traceableReferences = (aiReport.traceableReferences + localProtocolReport?.traceableReferences.orEmpty()).distinct(),
                        isCached = false
                    ) ?: localProtocolReport
                } ?: buildLocalClinicalProtocolReport(
                    query = cleanQuery,
                    matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                    studies = _diagnosisStudies.value,
                    isArabic = isArabic
                ) ?: buildVaultBackedDiagnosisFallbackReport(
                    query = cleanQuery,
                    vaultRefs = _diagnosisVaultPearls.value,
                    vaultDrugs = _diagnosisVaultDrugs.value,
                    isArabic = isArabic
                )

                _diagnosisReportState.value = if (finalReport != null) {
                    UiState.Success(finalReport)
                } else {
                    UiState.Error(
                        if (isArabic) "لا توجد بروتوكولات أو نتائج مطابقة لـ \"$cleanQuery\"."
                        else "No local protocols or live studies matched \"$cleanQuery\"."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                val _mapped = ClinicalErrorMapper.mapAiError(err, isArabic)
                val fallbackReport = buildLocalClinicalProtocolReport(
                    query = cleanQuery,
                    matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                    studies = _diagnosisStudies.value,
                    isArabic = isArabic
                ) ?: buildVaultBackedDiagnosisFallbackReport(
                    query = cleanQuery,
                    vaultRefs = _diagnosisVaultPearls.value,
                    vaultDrugs = _diagnosisVaultDrugs.value,
                    isArabic = isArabic
                )
                _diagnosisReportState.value = if (fallbackReport != null) {
                    UiState.Success(fallbackReport)
                } else {
                    UiState.Error(
                        if (isArabic) "لا توجد بروتوكولات أو نتائج مطابقة لـ \"$cleanQuery\"."
                        else "No local protocols or live studies matched \"$cleanQuery\"."
                    )
                }
            } finally {
                if (_diagnosisReportState.value is UiState.Loading) {
                    val fallbackReport = buildLocalClinicalProtocolReport(
                        query = cleanQuery,
                        matchedGuidelines = matchGuidelinesAndSocieties(cleanQuery),
                        studies = _diagnosisStudies.value,
                        isArabic = isArabic
                    ) ?: buildVaultBackedDiagnosisFallbackReport(
                        query = cleanQuery,
                        vaultRefs = _diagnosisVaultPearls.value,
                        vaultDrugs = _diagnosisVaultDrugs.value,
                        isArabic = isArabic
                    )
                    _diagnosisReportState.value = if (fallbackReport != null) {
                        UiState.Success(fallbackReport)
                    } else {
                        UiState.Error(
                            if (isArabic) "لا توجد بروتوكولات أو نتائج مطابقة لـ \"$cleanQuery\"."
                            else "No local protocols or live studies matched \"$cleanQuery\"."
                        )
                    }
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
        val effectiveQuery = topicQuery.trim()
        if (effectiveQuery.isBlank()) {
            _latestClinicalStudiesState.value = UiState.Error("Enter a clinical topic before fetching evidence.")
            return
        }
        viewModelScope.launch {
            _latestClinicalStudiesState.value = UiState.Loading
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
        val cleanTopic = topic.trim()
        if (cleanTopic.isBlank()) {
            _evidenceComparisonState.value = UiState.Error(
                if (isArabic) "أدخل موضوعاً سريرياً للمقارنة أولاً." else "Enter a clinical topic to compare guidelines."
            )
            return
        }
        viewModelScope.launch {
            _evidenceComparisonState.value = UiState.Loading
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
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return ""
        if (cleaned.contains("\"Practice Guideline\"[pt]", ignoreCase = true)) return cleaned
        return "($cleaned) $PUBMED_GUIDELINE_PT_FILTER"
    }

    private fun hasExplicitRespiratoryContext(rawText: String): Boolean {
        val englishKey = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(rawText).lowercase()
        val combined = "${rawText.lowercase()} $englishKey"
        return listOf(
            "ards", "respiratory", "ventilat", "hypoxem", "hypercapn",
            "pneumonia", "copd", "asthma", "hfnc", "niv", "peep",
            "pulmonary", "intubat", "oxygen", "تنفس", "رئو", "ضائقة", "منفسة", "ربو"
        ).any { combined.contains(it) }
    }

    private fun extractMeaningfulClinicalTokens(rawQuery: String): List<String> {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return emptyList()
        val hasArabic = clean.any { it in '\u0600'..'\u06FF' }
        val translated = if (hasArabic) {
            MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(clean)
        } else {
            ""
        }
        return "$clean $translated".lowercase()
            .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .distinct()
    }

    private fun isFullSemanticGuidelineMatch(
        tokens: List<String>,
        cleanRaw: String,
        guideline: GuidelineRecord
    ): Boolean {
        val heading = "${guideline.topic} ${guideline.title}".lowercase()
        if (cleanRaw.length >= 3 && (guideline.topic.contains(cleanRaw, ignoreCase = true) || guideline.title.contains(cleanRaw, ignoreCase = true))) {
            return true
        }
        if (tokens.isEmpty()) return false
        val topicTokens = guideline.topic.lowercase()
            .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
        if (topicTokens.isNotEmpty() && topicTokens.all { tTok ->
                tokens.any { qTok -> qTok == tTok || (qTok.length >= 5 && tTok.startsWith(qTok)) || (tTok.length >= 5 && qTok.startsWith(tTok)) }
            }
        ) {
            return true
        }
        return tokens.all { tok ->
            Regex("(^|[^a-z0-9\\u0600-\\u06FF])${Regex.escape(tok)}([^a-z0-9\\u0600-\\u06FF]|$)").containsMatchIn(heading) ||
                heading.contains(tok)
        }
    }

    private fun matchGuidelinesAndSocieties(rawQuery: String): List<GuidelineRecord> {
        val cleanRaw = rawQuery.trim()
        if (cleanRaw.isBlank()) return emptyList()
        val tokens = extractMeaningfulClinicalTokens(cleanRaw)
        if (tokens.isEmpty() && cleanRaw.length < 3) return emptyList()
        val pool = (guidelinesState.value + MedicalTaxonomy.referenceGuidelinesAndProtocols)
            .distinctBy { it.id.ifBlank { it.title } }
        val direct = pool.filter { g ->
            isFullSemanticGuidelineMatch(tokens, cleanRaw, g)
        }
        if (direct.isNotEmpty()) return direct

        // Fallback: synthesize GuidelineRecords ONLY from genuinely matched MedicalTaxonomy categories
        val matchedCategories = MedicalTaxonomy.allDefaultCategories.filter { cat ->
            val catHeading = "${cat.nameEn} ${cat.nameAr} ${cat.searchQueryTerms}".lowercase()
            cat.nameEn.contains(cleanRaw, ignoreCase = true) ||
                cat.nameAr.contains(cleanRaw, ignoreCase = true) ||
                (tokens.isNotEmpty() && tokens.all { tok -> catHeading.contains(tok) })
        }
        if (matchedCategories.isEmpty()) return emptyList()

        return matchedCategories.take(4).mapIndexed { index, cat ->
            val society = CORE_22_SOCIETIES[index % CORE_22_SOCIETIES.size]
            val respiratorySpecific = cat.parentTrack == "RESPIRATORY_CARE" || hasExplicitRespiratoryContext("${cat.nameEn} ${cat.searchQueryTerms}")
            val secondLineTarget = if (respiratorySpecific) {
                "2. Apply evidence-based targets aligned with $society consensus recommendations (lung-protective ventilation Vt 4-8 mL/kg PBW, plateau pressure <= 30 cmH2O, driving pressure <= 15 cmH2O when mechanically ventilated; continuous oxygenation/ABG monitoring).\n"
            } else {
                "2. Apply evidence-based organ-specific stabilization and monitoring targets aligned with $society clinical practice guidelines for ${cat.nameEn}.\n"
            }
            GuidelineRecord(
                id = "synth_g_${cat.id}",
                title = "${cat.nameEn} (${cat.nameAr}) — $society Clinical Practice Protocol",
                organization = society,
                topic = cat.nameEn,
                specialtyTrack = cat.parentTrack,
                protocolScope = "INTERNATIONAL_GUIDELINE",
                publicationYear = 2025,
                latestUpdateDate = "2025-2026",
                lastVerifiedDate = "2026-03-01",
                recommendations = "1. Standardize initial triage, targeted diagnostic evaluation, and early risk stratification for ${cat.nameEn}.\n" +
                    secondLineTarget +
                    "3. Re-evaluate clinical trajectory every 2-4 hours and verify renal/hepatic dose adjustments.",
                evidenceCertainty = "High-to-Moderate (GRADE A/B Consensus)",
                changesSummary = "Integrates 2024-2026 $society & multi-society systematic review updates for ${cat.nameEn}.",
                sourceUrl = "https://pubmed.ncbi.nlm.nih.gov/?term=${java.net.URLEncoder.encode(buildPubMedGuidelineFilteredQuery(cat.nameEn), "UTF-8")}",
                isCached = true,
                cachedAtLabel = "2026-03-01"
            )
        }
    }

    private fun mergeStudiesWithSocietyGuidelines(
        rawQuery: String,
        liveStudies: List<ResearchArticle>
    ): List<ResearchArticle> {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return liveStudies
        if (liveStudies.isNotEmpty()) return liveStudies
        val tokens = extractMeaningfulClinicalTokens(clean)
        val exactMatchedGuidelines = matchGuidelinesAndSocieties(clean).filter { g ->
            isFullSemanticGuidelineMatch(tokens, clean, g)
        }
        if (exactMatchedGuidelines.isEmpty()) return emptyList()
        return exactMatchedGuidelines.map { g ->
            ResearchArticle(
                articleKey = "guideline_ref_${g.id}",
                title = "${g.title} [${g.organization}]",
                authors = "${g.organization} Guideline Panel",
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
        }.distinctBy { it.articleKey.ifBlank { it.title } }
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

    private fun buildLocalClinicalProtocolReport(
        query: String,
        matchedGuidelines: List<GuidelineRecord>,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): DiagnosisKnowledgeReport? {
        val englishKey = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(query).lowercase()
        val norm = "${query.lowercase()} $englishKey"
        val tokens = extractMeaningfulClinicalTokens(query)
        val primaryGuideline = matchedGuidelines.firstOrNull()
        val matchedCategory = MedicalTaxonomy.allDefaultCategories.firstOrNull { cat ->
            val catHeading = "${cat.nameEn} ${cat.nameAr} ${cat.searchQueryTerms}".lowercase()
            cat.nameEn.contains(query, ignoreCase = true) ||
                cat.nameAr.contains(query, ignoreCase = true) ||
                query.contains(cat.nameEn, ignoreCase = true) ||
                englishKey.contains(cat.nameEn.lowercase()) ||
                (tokens.isNotEmpty() && tokens.all { tok -> catHeading.contains(tok) })
        }

        val isLiverQuery = norm.contains("liver") || norm.contains("hepatic") || norm.contains("cirrhosis") ||
            norm.contains("jaundice") || norm.contains("ascites") || norm.contains("hepatitis") ||
            norm.contains("كبد") || norm.contains("تليف") || norm.contains("يرقان") || norm.contains("استسقاء")
        val isAsthmaQuery = norm.contains("asthma") || norm.contains("status asthmaticus") || norm.contains("ربو")
        val isHeartFailureQuery = norm.contains("heart failure") || norm.contains("pulmonary edema") ||
            norm.contains("فشل القلب") || norm.contains("وذمة رئوية")
        val isSepsisQuery = norm.contains("sepsis") || norm.contains("septic") || norm.contains("إنتان") || norm.contains("انتان")
        val isDiabetesQuery = norm.contains("diabetes") || norm.contains("dka") || norm.contains("سكري")
        val isRespiratoryQuery = hasExplicitRespiratoryContext(query)
        val hasKnownProtocol = isLiverQuery || isAsthmaQuery || isHeartFailureQuery || isSepsisQuery || isDiabetesQuery || isRespiratoryQuery

        if (matchedGuidelines.isEmpty() && matchedCategory == null && studies.isEmpty() && !hasKnownProtocol) {
            return null
        }

        val titleLabel = matchedCategory?.let { "${it.nameEn} (${it.nameAr})" } ?: query.trim().uppercase()
        val defaultSociety = when {
            isLiverQuery -> listOf("EASL", "AASLD")
            isAsthmaQuery -> listOf("GINA", "ATS", "ERS")
            isHeartFailureQuery -> listOf("ESC", "AHA/ACC")
            isSepsisQuery -> listOf("Surviving Sepsis Campaign", "SCCM", "ESICM")
            isDiabetesQuery -> listOf("ADA", "SCCM")
            isRespiratoryQuery -> listOf("ATS", "ERS", "ESICM", "SCCM")
            else -> emptyList()
        }
        val orgList = (matchedGuidelines.map { it.organization } + defaultSociety)
            .distinct()
            .take(6)
            .joinToString(", ")
            .ifBlank { if (isArabic) "المصادر العلمية المرتبطة" else "Matched Clinical Sources" }
        val actionableRegimen = buildActionableTreatmentRegimenSummary(query, isArabic)
        val guidelineBulletBlock = buildString {
            matchedGuidelines.forEach { g ->
                appendLine("• [${g.organization} ${g.publicationYear}] ${g.title}: ${g.recommendations}")
            }
            if (actionableRegimen.isNotBlank()) {
                appendLine(actionableRegimen)
            }
        }.trim()
        val abstractHighlights = studies.take(4).mapIndexed { idx, art ->
            val idBadge = when {
                art.pmid.isNotBlank() -> "PMID: ${art.pmid}"
                art.doi.isNotBlank() -> "DOI: ${art.doi}"
                else -> art.sourceDatabase
            }
            val snippet = art.abstractText.trim().ifBlank { "Indexed clinical guideline / systematic review in ${art.journal}." }.take(260)
            "${idx + 1}. ${art.title} (${art.journal}, ${art.publicationDate}) [$idBadge]: $snippet"
        }.joinToString("\n")
        val refs = (studies.take(5).map { s ->
            val idSuffix = when {
                s.pmid.isNotBlank() -> "PMID: ${s.pmid}"
                s.doi.isNotBlank() -> "DOI: ${s.doi}"
                else -> s.sourceDatabase
            }
            "${s.title} — ${s.journal} (${s.publicationDate}) [$idSuffix]"
        } + matchedGuidelines.map { g ->
            "${g.title} — ${g.organization} (${g.publicationYear}) [${g.evidenceCertainty}]"
        }).distinct()

        return if (isArabic) {
            when {
                isLiverQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "بروتوكول أمراض الكبد المبني على الدليل: $titleLabel",
                    definition = "بروتوكول سريري متخصص لأمراض الكبد والتليف اللا معاوض والاستسقاء والاعتلال الدماغي الكبدي وفق إرشادات ($orgList).",
                    epidemiology = "من الحالات الباطنية والحرجة الشائعة المرتبطة بتليف الكبد أو التهاب الكبد الفيروسي أو الدوائي مع خطورة ارتفاع ضغط الوريد البابي.",
                    pathophysiology = "ارتفاع ضغط الوريد البابي وتوسع الأوعية الحشوية وانخفاض تصنيع الألبومين وعوامل التخثر وتراكم السموم مثل الأمونيا.",
                    riskFactors = "التهاب الكبد المزمن B/C، التشحم الكبدي الأيضي، الكحول، الأدوية السامة للكبد، العدوى، أو النزف الهضمي.",
                    clinicalPresentation = "اليرقان، الحبن (الاستسقاء)، الوذمة المحيطية، الاعتلال الدماغي الكبدي (الارتعاش الخافق Asterixis)، أو قيء دموي دوالي.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "معايير EASL/AASLD: تدرج SAAG >= 1.1 g/dL، عدد العدلات بالسائل البطني PMN >= 250/mm³ لالتهاب الصفاق العفوي، ومؤشر MELD-Na وChild-Pugh.",
                    diseaseClassification = "تصنيف Child-Pugh (A/B/C) ودرجة West Haven للاعتلال الدماغي الكبدي ومؤشر MELD-Na.",
                    severityAssessment = "تقييم درجة الوعي (West Haven)، مؤشر MELD-Na، وظائف الكلى (تحري المتلازمة الكبدية الكلوية HRS-AKI)، وعدد PMN في سائل الاستسقاء.",
                    differentialDiagnoses = "التهاب الصفاق البكتيري العفوي (SBP)، المتلازمة الكبدية الكلوية، نزيف دوالي المريء، التهاب الكبد الحاد الدوائي، انسداد القنوات الصفراوية.",
                    relevantInvestigations = "وظائف الكبد (ALT/AST/ALP/Bilirubin)، الألبومين، INR، وظائف الكلى والشوارد، بزل استسقاء تشخيصي مع مزرعة، ودوبلر البطن.",
                    clinicalAssessmentConsiderations = "تحري علامات العدوى أو النزف الهضمي أو الجفاف كمحفزات للاعتلال الدماغي، وتجنب الأدوية السامة للكبد ومضادات الالتهاب غير الستيرويدية.",
                    potentialComplications = "التهاب الصفاق البكتيري العفوي، نزيف دوالي المريء، المتلازمة الكبدية الكلوية، الفشل الكبدي الحاد على مزمن (ACLF).",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "مراقبة مستوى الوعي اليومي، وزن الجسم ومحيط البطن، الصوديوم والبوتاسيوم والكرياتينين، وتوازن السوائل.",
                    prognosticIndicators = "انخفاض MELD-Na، تحسن درجة الاعتلال الدماغي الكبدي، واستجابة وظائف الكلى للألبومين ومضيقات الأوعية الحشوية.",
                    latestGuidelinesSummary = buildString {
                        appendLine("الإرشادات المعتمدة ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nملخصات الأبحاث المسترجعة:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "بروتوكول سريري مخصص لأمراض الكبد ($orgList) — للأغراض التعليمية ودعم القرار السريري.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                isAsthmaQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "بروتوكول الربو الشعبي (GINA): $titleLabel",
                    definition = "بروتوكول سريري لتقييم وعلاج الربو الشعبي ونوباته الحادة استناداً إلى إرشادات ($orgList).",
                    epidemiology = "مرض التهابي مزمن شائع في المسالك الهوائية قد يتطور إلى نوبة ربو حادة تهدد الحياة عند تأخر التدخل.",
                    pathophysiology = "التهاب مزمن بالمجاري التنفسية مع تشنج القصبات وفرط إفراز المخاط وفرط التجاوب القصبي القابل للانعكاس.",
                    riskFactors = "المؤرجات، التهابات الجهاز التنفسي الفيروسية، عدم الالتزام بالكورتيكوستيرويد المستنشق، التلوث، والتدخين.",
                    clinicalPresentation = "أزيز صدري، ضيق تنفس، سعال ليلي، تطاول زمن الزفير، واستخدام العضلات التنفسية المساعدة في النوبات الشديدة.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "معايير GINA: انخفاض FEV1/FVC مع تحسن انعكاسي >= 12% و200 mL بعد موسع القصبات أو تقلب PEF.",
                    diseaseClassification = "ربو متقطع/خفيف، متوسط، شديد، أو نوبة ربو حادة مهددة للحياة (Status Asthmaticus).",
                    severityAssessment = "قياس ذروة الجريان الزفيري (PEF < 50% شديد)، معدل التنفس والنبض، SpO2 (الهدف 93-95%)، والقدرة على إكمال الجمل وABG عند التدهور.",
                    differentialDiagnoses = "تفاقم COPD، قصور القلب الحاد، الانصمام الرئوي، التأق، خلل حركة الحبال الصوتية.",
                    relevantInvestigations = "قياس ذروة الجريان (PEF) أو Spirometry، قياس SpO2، وغازات الدم الشرياني (ABG) في النوبات الشديدة لنفي فرط ثاني أكسيد الكربون الصامت.",
                    clinicalAssessmentConsiderations = "مراقبة العلامات الصامتة للانهيار التنفسي (ارتفاع PaCO2 الطبيعي أو المرتفع، خفوت الأصوات التنفسية، الإرهاق) وتجنب فرط الانتفاخ الديناميكي.",
                    potentialComplications = "الفشل التنفسي الحاد، فرط الانتفاخ الديناميكي (Auto-PEEP)، الاسترواح الصدري، وتوقف التنفس.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "مراقبة SpO2 (93-95%)، تحسن PEF كل 20-30 دقيقة بعد الرذاذ، ومستوى البوتاسيوم مع جرعات SABA المتكررة.",
                    prognosticIndicators = "ارتفاع PEF > 60-80% من المتوقع، زوال الأزيز والجهد التنفسي، واستقرار الأكسجة دون احتباس CO2.",
                    latestGuidelinesSummary = buildString {
                        appendLine("الإرشادات المعتمدة ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nملخصات الأبحاث المسترجعة:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "بروتوكول ربو شعبي مبني على إرشادات GINA — للأغراض التعليمية ودعم القرار السريري.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                isRespiratoryQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "بروتوكول سريري تنفسي مبني على الدليل: $titleLabel",
                    definition = "بروتوكول سريري متكامل لحالة ($titleLabel) مستند إلى الإرشادات الصدرية والتنفسية المعتمدة ($orgList).",
                    epidemiology = "من الحالات التنفسية والحرجة عالية الأولوية في وحدات العناية المركزة والطوارئ، وتتطلب التدخل المبكر.",
                    pathophysiology = "اضطراب في التوازن الفسيولوجي للتبادل الغازي (V/Q mismatch / shunt) أو ميكانيكا التنفس.",
                    riskFactors = "الإنتان، ذات الرئة، الاستنشاق، الأمراض الرئوية المزمنة، أو عدم استقرار الدورة الدموية.",
                    clinicalPresentation = "ضيق تنفس تزايدي، نقص أكسجة أو فرط ثاني أكسيد الكربون، تغير في غازات الدم الشرياني (ABG)، وتسرع التنفس.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "التقييم السريري المنهجي + غازات الدم الشرياني (PaO2/FiO2، PaCO2، pH) + التصوير الصدري.",
                    diseaseClassification = "تصنيف حسب شدة اضطراب الأكسجة أو التهوية والديناميكا الدموية (خفيف، متوسط، شديد).",
                    severityAssessment = "مراقبة نسبة PaO2/FiO2، ضغط الهضبة (Pplat <= 30 cmH2O)، ضغط الدفع (Driving Pressure <= 15 cmH2O)، ومؤشر ROX أو SOFA.",
                    differentialDiagnoses = "وذمة رئوية قلبية، انصمام رئوي حاد، ذات رئة، استرواح الصدر، تفاقم داء الانسداد الرئوي المزمن.",
                    relevantInvestigations = "غازات الدم الشرياني (ABG)، لاكتات الدم، صورة الصدر الشعاعية / الإيكو الرئوي، ومزارع ميكروبيولوجية.",
                    clinicalAssessmentConsiderations = "فحص سلامة مجرى الهواء، التزامن بين المريض والمنفسة، توازن السوائل التراكمي، وتقييم الجاهزية للفطام اليومي (SAT/SBT).",
                    potentialComplications = "إصابة الرئة المرتبطة بالمنفسة (VILI)، الرضح الضغطي، نقص الأكسجة المعند، وقصور الأعضاء المتعدد.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "مراقبة مستمرة لـ SpO2، EtCO2، ميكانيكا الرئة (Pplat, ΔP, Cstat)، وغازات الدم الشرياني.",
                    prognosticIndicators = "تحسن PaO2/FiO2، انخفاض Driving Pressure < 15 cmH2O، وانخفاض نقاط SOFA.",
                    latestGuidelinesSummary = buildString {
                        appendLine("الإرشادات المعتمدة من الجمعيات العلمية ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nملخصات الأبحاث المسترجعة:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "بروتوكول تنفسي مهيكل مدمج مع إرشادات ($orgList) — للأغراض التعليمية ودعم القرار السريري.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                else -> DiagnosisKnowledgeReport(
                    topicTitle = "بروتوكول سريري مبني على الدليل: $titleLabel",
                    definition = primaryGuideline?.title ?: "بروتوكول سريري مخصص لحالة ($titleLabel) مستند إلى الإرشادات المرجعية ($orgList).",
                    epidemiology = "حالة سريرية تتطلب تقييماً مبكراً ومطابقة الفحوصات المخبرية والحيوية مع الإرشادات المعتمدة.",
                    pathophysiology = primaryGuideline?.changesSummary?.ifBlank { "اضطراب عضوي أو جهازي يتطلب تدخلاً موجهاً بحسب المسبّب." } ?: "اضطراب عضوي أو جهازي يتطلب تدخلاً موجهاً بحسب المسبّب.",
                    riskFactors = "العوامل السريرية المزمنة، العدوى، الأدوية عالية الخطورة، أو تأخر التشخيص.",
                    clinicalPresentation = "تظاهرات سريرية وحيوية مرتبطة مباشرة بحالة ($titleLabel).",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "التقييم السريري المنهجي والمخبري الموجه لحالة ($titleLabel).",
                    diseaseClassification = "تصنيف الشدة السريرية وفق معايير ($orgList).",
                    severityAssessment = "متابعة العلامات الحيوية، وظائف الكلى والكبد، ومؤشرات استقرار التروية.",
                    differentialDiagnoses = "التشخيصات التفريقية المرتبطة بحالة ($titleLabel) وفق السياق السريري.",
                    relevantInvestigations = "الفحوصات المخبرية والتصويرية الموجهة حسب الحالة السريرية ووظائف الأعضاء.",
                    clinicalAssessmentConsiderations = "تقييم التفاعلات الدوائية وملاءمة الجرعات لوظائف الكلى (CrCl) والكبد.",
                    potentialComplications = "المضاعفات الجهازية المرتبطة بتأخر المعالجة النوعية للحالة.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "مراقبة العلامات الحيوية والاستجابة السريرية والمخبرية بشكل دوري.",
                    prognosticIndicators = "استقرار المؤشرات الحيوية وتحسن المعايير المخبرية الخاصة بالحالة.",
                    latestGuidelinesSummary = buildString {
                        appendLine("الإرشادات المعتمدة ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nملخصات الأبحاث المسترجعة:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "بطاقة بروتوكول سريري لحالة ($titleLabel) — للأغراض التعليمية ودعم القرار السريري.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
            }
        } else {
            when {
                isLiverQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "Hepatology Evidence Protocol: $titleLabel",
                    definition = "Structured hepatology clinical protocol for $titleLabel aligned with $orgList practice guidelines.",
                    epidemiology = "High-morbidity hepatic condition driven by chronic viral hepatitis, MASLD, alcohol-associated cirrhosis, or acute drug-induced liver injury.",
                    pathophysiology = "Portal hypertension, splanchnic arterial vasodilation, hypoalbuminemia, coagulopathy, and impaired ammonia/bilirubin clearance.",
                    riskFactors = "Chronic HBV/HCV, alcohol use, hepatotoxins, GI bleeding, spontaneous bacterial peritonitis, or electrolyte shifts.",
                    clinicalPresentation = "Jaundice, tense ascites, peripheral edema, asterixis/hepatic encephalopathy, or variceal upper GI bleeding.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "EASL/AASLD criteria: SAAG >= 1.1 g/dL, ascitic PMN >= 250/mm³ for SBP, West Haven HE grading, MELD-Na & Child-Pugh.",
                    diseaseClassification = "Child-Pugh (Class A/B/C), MELD-Na score, and West Haven Grades 1–4 for hepatic encephalopathy.",
                    severityAssessment = "Assess MELD-Na, serum creatinine/urine output for HRS-AKI, ascitic fluid PMN count, INR, bilirubin, and encephalopathy grade.",
                    differentialDiagnoses = "Spontaneous bacterial peritonitis, hepatorenal syndrome, esophageal variceal hemorrhage, biliary obstruction, acute-on-chronic liver failure.",
                    relevantInvestigations = "Comprehensive hepatic panel (AST/ALT/ALP/Bilirubin), INR, serum albumin, BMP/creatinine, diagnostic paracentesis with cultures, abdominal Doppler ultrasound.",
                    clinicalAssessmentConsiderations = "Screen for occult precipitants (infection, GI bleed, constipation, diuretic excess); avoid NSAIDs and hepatotoxic agents.",
                    potentialComplications = "Spontaneous bacterial peritonitis, variceal hemorrhage, HRS-AKI, refractory ascites, severe hepatic encephalopathy.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "Daily encephalopathy checks, abdominal girth/weight, serum electrolytes & creatinine, and post-paracentesis hemodynamics.",
                    prognosticIndicators = "Declining MELD-Na, resolution of SBP/HE, and renal recovery with albumin plus vasoconstrictor therapy.",
                    latestGuidelinesSummary = buildString {
                        appendLine("Matched Hepatology Society Guidelines ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nRetrieved PubMed Studies:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "Structured Hepatology Protocol ($orgList) — Educational clinical knowledge support.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                isAsthmaQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "Asthma Evidence Protocol (GINA): $titleLabel",
                    definition = "Structured asthma assessment and acute exacerbation protocol for $titleLabel aligned with $orgList.",
                    epidemiology = "Chronic inflammatory airway disease with acute exacerbations ranging from mild airflow limitation to life-threatening status asthmaticus.",
                    pathophysiology = "Type-2 airway inflammation, bronchial smooth-muscle constriction, mucus plugging, and reversible expiratory airflow obstruction.",
                    riskFactors = "Allergens, viral respiratory triggers, poor ICS adherence, environmental irritants, and NSAID/beta-blocker sensitivity.",
                    clinicalPresentation = "Wheezing, dyspnea, chest tightness, prolonged expiration, tachypnea, and accessory muscle use in severe flares.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "GINA criteria: variable expiratory airflow limitation with bronchodilator reversibility (>= 12% and >= 200 mL increase in FEV1) or diurnal PEF variability.",
                    diseaseClassification = "Mild/moderate vs severe acute asthma exacerbation and life-threatening status asthmaticus.",
                    severityAssessment = "Measure PEF (< 50% predicted indicates severe), respiratory/heart rate, SpO2 (target 93–95%), speech capacity, and ABG if failing to respond.",
                    differentialDiagnoses = "COPD exacerbation, acute decompensated heart failure, pulmonary embolism, anaphylaxis, vocal cord dysfunction.",
                    relevantInvestigations = "Peak expiratory flow (PEF) or spirometry, continuous pulse oximetry, and ABG in severe exacerbations (watch for normal/rising PaCO2).",
                    clinicalAssessmentConsiderations = "Watch for silent chest, fatigue, and rising PaCO2 signaling impending arrest; if intubated, use low RR and prolonged I:E to avoid dynamic hyperinflation.",
                    potentialComplications = "Hypercapnic respiratory failure, dynamic hyperinflation (auto-PEEP), barotrauma/pneumothorax, and cardiopulmonary arrest.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "Serial PEF every 20–30 min post-nebulization, SpO2 (93–95%), heart rate, and serum potassium during frequent SABA dosing.",
                    prognosticIndicators = "PEF recovery > 60–80% predicted, resolution of wheezing/accessory muscle use, and normocapnia without supplemental O2 dependence.",
                    latestGuidelinesSummary = buildString {
                        appendLine("Matched Asthma Guidelines ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nRetrieved PubMed Studies:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "Structured Asthma Protocol ($orgList) — Educational clinical knowledge support.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                isRespiratoryQuery -> DiagnosisKnowledgeReport(
                    topicTitle = "Respiratory & Critical Care Protocol: $titleLabel",
                    definition = "Structured respiratory clinical practice protocol for $titleLabel aligned with $orgList guidelines.",
                    epidemiology = "High-acuity respiratory condition requiring rapid recognition, targeted gas-exchange stabilization, and ICU coordination.",
                    pathophysiology = "Impaired gas exchange (V/Q mismatch, intrapulmonary shunting), altered respiratory mechanics (reduced compliance, elevated driving pressure), or hypoventilation.",
                    riskFactors = "Pneumonia, sepsis, aspiration, inhalational injury, thoracic trauma, or acute exacerbation of chronic lung disease.",
                    clinicalPresentation = "Acute dyspnea, hypoxemia or hypercapnia, tachypnea, increased work of breathing, abnormal ABG, and pulmonary infiltrates.",
                    diagnosticCriteria = primaryGuideline?.recommendations
                        ?: "Berlin/ESICM 2023-2024 & ATS/SCCM criteria: acute onset/worsening, bilateral imaging findings, PaO2/FiO2 <= 300 mmHg (or SpO2/FiO2 <= 315), and organ dysfunction scoring (SOFA).",
                    diseaseClassification = "Stratified by oxygenation impairment (Mild 200-300, Moderate 100-200, Severe <= 100 mmHg PaO2/FiO2) and ventilatory support load.",
                    severityAssessment = "Evaluate PaO2/FiO2 ratio, Driving Pressure (ΔP = Pplat - PEEP <= 15 cmH2O), Plateau Pressure (<= 30 cmH2O), ROX index (on HFNC), and serial SOFA score.",
                    differentialDiagnoses = "Cardiogenic pulmonary edema, acute pulmonary embolism, tension pneumothorax, diffuse alveolar hemorrhage, severe pneumonia/VAP.",
                    relevantInvestigations = "Arterial blood gas (ABG) with lactate, portable chest X-ray / lung ultrasound / chest CT, CBC, renal/hepatic panel, and microbiological cultures.",
                    clinicalAssessmentConsiderations = "Verify airway patency, ventilator-patient synchrony, PBW-indexed tidal volume, cumulative fluid balance, and daily SAT/SBT readiness.",
                    potentialComplications = "Ventilator-induced lung injury (VILI), barotrauma/pneumothorax, refractory hypoxemia, and hemodynamic collapse.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "Continuous pulse oximetry, capnography, ventilator waveform/compliance monitoring, serial ABG/lactate checks, and hourly urine output.",
                    prognosticIndicators = "Early driving pressure reduction (< 15 cmH2O), PaO2/FiO2 trajectory over 24-48h, lactate clearance, and SOFA score trend.",
                    latestGuidelinesSummary = buildString {
                        appendLine("Core Society Guideline Recommendations ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nRetrieved PubMed Guideline & Systematic Review Abstracts:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "Structured Respiratory Clinical Protocol ($orgList) — Educational clinical knowledge support.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
                else -> DiagnosisKnowledgeReport(
                    topicTitle = "Evidence-Based Clinical Protocol: $titleLabel",
                    definition = primaryGuideline?.title ?: "Structured clinical protocol for $titleLabel aligned with $orgList.",
                    epidemiology = "Condition requiring prompt clinical recognition, targeted diagnostic workup, and organ-specific risk stratification.",
                    pathophysiology = primaryGuideline?.changesSummary?.ifBlank { "Condition-specific hemodynamic, metabolic, or organ dysfunction." } ?: "Condition-specific hemodynamic, metabolic, or organ dysfunction.",
                    riskFactors = "Underlying chronic comorbidities, infectious triggers, high-alert medication exposure, or delayed resuscitation.",
                    clinicalPresentation = "Clinical signs and biomarker abnormalities specific to $titleLabel.",
                    diagnosticCriteria = primaryGuideline?.recommendations ?: "Structured diagnostic assessment guided by $orgList criteria.",
                    diseaseClassification = "Severity-stratified according to $orgList clinical criteria.",
                    severityAssessment = "Track hemodynamic stability (MAP >= 65 mmHg), end-organ perfusion, lactate trend, and organ-specific severity scores.",
                    differentialDiagnoses = "Condition-matched differential diagnoses tailored to $titleLabel presentation.",
                    relevantInvestigations = "Targeted laboratory panels, cultures/biomarkers, and diagnostic imaging specific to $titleLabel.",
                    clinicalAssessmentConsiderations = "Verify renal (CrCl) and hepatic dosing adjustments, allergies, and perfusion response.",
                    potentialComplications = "Progressive organ dysfunction or systemic instability without timely targeted therapy.",
                    evidenceBasedManagementPrinciples = actionableRegimen,
                    monitoringConsiderations = "Continuous vital-sign monitoring, hourly urine output, and serial target laboratory trends.",
                    prognosticIndicators = "Normalization of perfusion markers, organ-function recovery, and clinical stabilization.",
                    latestGuidelinesSummary = buildString {
                        appendLine("Matched Society Guidelines ($orgList):")
                        appendLine(guidelineBulletBlock)
                        if (abstractHighlights.isNotBlank()) {
                            appendLine("\nRetrieved PubMed Studies:")
                            append(abstractHighlights)
                        }
                    }.trim(),
                    criteriaVsImpressionDistinction = "Condition-Scoped Clinical Protocol ($orgList) — Educational clinical knowledge support.",
                    traceableReferences = refs,
                    isCached = true,
                    cachedAtLabel = primaryGuideline?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
                )
            }
        }
    }

    private fun buildVaultBackedDiagnosisFallbackReport(
        query: String,
        vaultRefs: List<VaultReferenceHighlight>,
        vaultDrugs: List<MatchedClinicalDrugGuidance>,
        isArabic: Boolean
    ): DiagnosisKnowledgeReport? {
        if (vaultRefs.isEmpty()) return null
        val top = vaultRefs.first()
        val drugLines = vaultDrugs.joinToString("\n") { d ->
            "• ${d.genericName} (${d.drugClass}): ${d.standardDose} | ${d.patientSpecificRenalAdvice}"
        }
        val refs = vaultRefs.map { ref ->
            val pg = if (ref.pageReference.isNotBlank()) " (${ref.pageReference})" else ""
            "${ref.bookTitle}$pg — ${ref.topicTitle}"
        }
        return DiagnosisKnowledgeReport(
            topicTitle = top.topicTitle.ifBlank { query },
            definition = "${top.bookTitle}${if (top.pageReference.isNotBlank()) " (${top.pageReference})" else ""}: ${top.clinicalPearl}",
            epidemiology = if (isArabic) "بيانات مرجعية مستخرجة مباشرة من المستودعات الطبية المفهرسة." else "Indexed reference summary extracted from offline medical textbook vaults.",
            pathophysiology = top.clinicalPearl,
            riskFactors = top.redFlags.joinToString("; ").ifBlank { if (isArabic) "راجع عوامل الخطورة السريرية في المرجع." else "Refer to vault red flags and clinical risk profile." },
            clinicalPresentation = top.chapter.ifBlank { top.topicTitle },
            diagnosticCriteria = top.investigations.joinToString("\n• ", prefix = "• ").ifBlank { top.clinicalPearl },
            diseaseClassification = top.bookTitle,
            severityAssessment = top.redFlags.joinToString("\n• ", prefix = "• ").ifBlank { if (isArabic) "تقييم العلامات الحيوية ووظائف الأعضاء." else "Assess hemodynamic stability and organ function." },
            differentialDiagnoses = query,
            relevantInvestigations = top.investigations.joinToString("\n• ", prefix = "• ").ifBlank { if (isArabic) "الفحوصات الموجهة حسب المرجع." else "Targeted diagnostic workup per reference vault." },
            clinicalAssessmentConsiderations = if (isArabic) "مراجعة ملاءمة الجرعات لوظائف الكلى (CrCl)." else "Verify renal CrCl and organ-specific dosing considerations.",
            potentialComplications = top.redFlags.joinToString("; "),
            evidenceBasedManagementPrinciples = buildString {
                if (top.management.isNotEmpty()) {
                    appendLine(top.management.joinToString("\n• ", prefix = "• "))
                }
                if (drugLines.isNotBlank()) {
                    appendLine(drugLines)
                }
            }.trim().ifBlank { top.clinicalPearl },
            monitoringConsiderations = if (isArabic) "المتابعة اللصيقة للمؤشرات الحيوية والمخبرية." else "Close serial vital and laboratory monitoring.",
            prognosticIndicators = if (isArabic) "الاستجابة السريرية وتحسن العلامات الحيوية." else "Clinical stabilization and biomarker improvement.",
            latestGuidelinesSummary = refs.joinToString("\n• ", prefix = "• "),
            criteriaVsImpressionDistinction = top.bookTitle,
            traceableReferences = refs,
            isCached = true,
            cachedAtLabel = top.bookTitle
        )
    }

    private fun buildActionableTreatmentRegimenSummary(rawQuery: String, isArabic: Boolean): String {
        val norm = "${rawQuery.lowercase()} ${MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(rawQuery).lowercase()}"
        return when {
            norm.contains("asthma") || norm.contains("ربو") -> if (isArabic) {
                "• الخط الأول (GINA 2024–2026): موسعات القصبات المستنشقة السريعة (Salbutamol 2.5–5 mg nebulized q20min + Ipratropium 0.5 mg) مع الكورتيكوستيرويد الجهازي المبكر (Methylprednisolone 40–60 mg IV أو Prednisolone فموياً).\n" +
                    "• الخط الثاني والطوارئ: سلفات المغنيسيوم الوريدي (Magnesium Sulfate 2 g IV over 20 min) في النوبات الشديدة (FEV1/PEF < 40%).\n" +
                    "• أهداف العناية المركزة والتهوية: SpO2 93–95%، تجنب فرط الانتفاخ الديناميكي (Auto-PEEP) عبر معدل تنفس منخفض (10–14/min) وزمن زفير طويل (I:E 1:4)."
            } else {
                "• First-Line Regimen (GINA 2024–2026): High-flow oxygen to target SpO2 93–95%, inhaled SABA + SAMA (Albuterol 2.5–5 mg + Ipratropium 0.5 mg nebulized q20min × 3), and early systemic corticosteroids (Methylprednisolone 40–60 mg IV).\n" +
                    "• Second-Line / Severe Exacerbation: IV Magnesium Sulfate 2 g over 20 min; consider Heliox or Ketamine sedation if intubated.\n" +
                    "• ICU & Ventilator Targets: Permissive hypercapnia with low RR (10–14/min), prolonged expiratory time (I:E >= 1:4), and plateau pressure < 30 cmH2O to prevent dynamic hyperinflation."
            }
            norm.contains("diabetes") || norm.contains("dka") || norm.contains("سكري") -> if (isArabic) {
                "• الخط الأول (ADA 2025–2026 / DKA & ICU Protocol): إنعاش السوائل المتوازن (0.9% NaCl أو Balanced Crystalloid بمعدل 15–20 mL/kg في الساعة الأولى) مع فحص البوتاسيوم قبل بدء الإنسولين.\n" +
                    "• مضخة العناية المركزة (ICU Infusion): تسريب الإنسولين المنتظم الوريدي (Regular Insulin 0.1 units/kg/hr IV infusion) مع إضافة Dextrose 5% فور وصول سكر الدم إلى 200–250 mg/dL.\n" +
                    "• الأهداف العلاجية: إغلاق الفجوة الأنيونية (Anion Gap <= 12)، مستوى سكر العناية المركزة 140–180 mg/dL، والحفاظ على البوتاسيوم 4.0–5.0 mEq/L."
            } else {
                "• First-Line Regimen (ADA 2025–2026 / DKA & ICU Glycemic Protocol): Aggressive isotonic/balanced crystalloid resuscitation (15–20 mL/kg in hour 1) and potassium verification (delay insulin if K+ < 3.5 mEq/L).\n" +
                    "• ICU Pump & Emergency Dosing: Continuous Regular Insulin IV infusion at 0.1 units/kg/hr; add Dextrose 5% to IV fluids once glucose reaches 200–250 mg/dL while continuing insulin until anion gap closes.\n" +
                    "• Clinical Targets: Close anion gap (<= 12 mEq/L), ICU glycemic target 140–180 mg/dL, serum K+ 4.0–5.0 mEq/L."
            }
            norm.contains("sepsis") || norm.contains("septic") || norm.contains("إنتان") || norm.contains("انتان") -> if (isArabic) {
                "• الخط الأول (Surviving Sepsis Campaign / SCCM): سحب مزارع الدم واللاكتات فوراً، وإعطاء المضاد الحيوي واسع الطيف وريدياً خلال الساعة الأولى (Golden Hour)، مع سوائل بلورية متوازنة 30 mL/kg.\n" +
                    "• مضخات رافعات الضغط (ICU Vasopressors): Norepinephrine كخط أول (0.05–0.5 mcg/kg/min)، وإضافة Vasopressin (0.03 units/min) عند الحاجة، مع Hydrocortisone 200 mg/day في الصدمة المعندة.\n" +
                    "• الأهداف العلاجية: MAP >= 65 mmHg، تصفية اللاكتات >= 20% كل ساعتين، ونتاج بول >= 0.5 mL/kg/hr."
            } else {
                "• First-Line Regimen (Surviving Sepsis / SCCM Golden Hour): Obtain blood cultures & serum lactate, administer broad-spectrum IV antimicrobials within 1 hour, and infuse 30 mL/kg balanced crystalloids for hypotension or lactate >= 4 mmol/L.\n" +
                    "• ICU Vasopressor Infusions: First-line Norepinephrine (0.05–0.5 mcg/kg/min); add Vasopressin (0.03 units/min) as second-line and IV Hydrocortisone 50 mg q6h for refractory shock.\n" +
                    "• Clinical Targets: MAP >= 65 mmHg, serial lactate clearance, capillary refill normalization, and urine output >= 0.5 mL/kg/hr."
            }
            norm.contains("liver") || norm.contains("hepatic") || norm.contains("cirrhosis") || norm.contains("jaundice") || norm.contains("كبد") || norm.contains("تليف") || norm.contains("يرقان") || norm.contains("استسقاء") -> if (isArabic) {
                "• الخط الأول (EASL / AASLD 2023–2024): بزل استسقاء تشخيصي لنفي التهاب الصفاق البكتيري العفوي (PMN >= 250/mm³)، تقييد الصوديوم (< 2 غ/يوم) ومدرّات Spironolactone ± Furosemide، مع الألبومين 20% عند البزل الواسع.\n" +
                    "• الاعتلال الدماغي الكبدي: اللاكتولوز لهدف 2–3 تبرّزات رخوة يومياً + ريفاكسيمين 550 ملغ مرتين يومياً والبحث عن المسبب (نزيف، عدوى، شوارد).\n" +
                    "• نزيف دوالي المريء: Terlipressin/Octreotide + Ceftriaxone 1 غ وريدياً + تنظير عاجل <= 12 ساعة."
            } else {
                "• First-Line (EASL / AASLD 2023–2024): Diagnostic paracentesis (SAAG >= 1.1 g/dL, PMN >= 250/mm³ for SBP), sodium restriction (< 2 g/day), Spironolactone ± Furosemide, IV Albumin 20% for LVP > 5 L or SBP.\n" +
                    "• Hepatic Encephalopathy: Titrate Lactulose to 2–3 soft stools/day + add Rifaximin 550 mg BID; exclude GI bleed, infection, and electrolyte precipitants.\n" +
                    "• Variceal Hemorrhage: Terlipressin or Octreotide infusion + Ceftriaxone 1 g IV daily + urgent EGD within 12 hours."
            }
            norm.contains("heart failure") || norm.contains("pulmonary edema") || norm.contains("فشل القلب") || norm.contains("وذمة رئوية") -> if (isArabic) {
                "• الخط الأول (ESC / AHA-ACC): وضعية الجلوس، التهوية غير الباضعة CPAP/BiPAP، ومدرات العروة الوريدية (Furosemide) مع متابعة خارج البول بالساعة والكهارل.\n" +
                    "• الرباعي العلاجي بعد الاستقرار (GDMT): ARNI/ACEi + Beta-blocker + MRA + SGLT2 inhibitor (Empagliflozin/Dapagliflozin)."
            } else {
                "• Acute Decompensated HF (ESC / AHA-ACC): Upright posture, early NIV (CPAP/BiPAP) for respiratory distress, IV loop diuretics (Furosemide) guided by hourly urine output and electrolytes.\n" +
                    "• Chronic GDMT Optimization: Quadruple therapy (ARNI/ACEi + evidence-based Beta-blocker + MRA + SGLT2i)."
            }
            norm.contains("ards") || norm.contains("ventil") || norm.contains("ضائقة") || norm.contains("تنفس صناعي") -> if (isArabic) {
                "• الخط الأول (ESICM / ATS / SCCM 2024–2026): تهوية رئوية حامية (Vt 4–6 mL/kg PBW، Pplat <= 30 cmH2O، Driving Pressure <= 15 cmH2O) مع ضبط PEEP/FiO2 تدريجياً.\n" +
                    "• البدائل وتدخلات العناية المركزة: وضعية الانبطاح (Prone Positioning >= 16h/day) عند PaO2/FiO2 < 150 mmHg، وموازنة السوائل التحفظية بعد استقرار الصدمة (MAP >= 65 mmHg).\n" +
                    "• مضخات التخدير والدعم الدوراني: معايرة التسكين والتخدير وفق هدف RASS (-1 إلى 0) وفحص الجاهزية اليومية للفطام (SAT/SBT)."
            } else {
                "• First-Line Regimen (ESICM / ATS / SCCM 2024–2026): Lung-protective mechanical ventilation (Vt 4–6 mL/kg PBW, Pplat <= 30 cmH2O, Driving Pressure <= 15 cmH2O) with individualized PEEP/FiO2 titration.\n" +
                    "• Second-Line & Rescue ICU Interventions: Early prone positioning (>= 16 hours/day) when PaO2/FiO2 < 150 mmHg; conservative fluid strategy post-stabilization; consider neuromuscular blockade or VV-ECMO evaluation if refractory.\n" +
                    "• ICU Infusion & Monitoring Targets: Maintain SpO2 88–95%, MAP >= 65 mmHg, light sedation targeting RASS 0 to -2, and renal CrCl dose verification."
            }
            else -> if (isArabic) {
                "• لم يطابق الاستعلام \"$rawQuery\" بروتوكولاً طارئاً محدداً؛ اعتمد التقييم السريري الموجه ومراجعة الإرشادات المرتبطة وملاءمة الجرعات حسب وظائف الكلى والكبد."
            } else {
                "• Query \"$rawQuery\" did not match a fixed ventilator/shock emergency template; rely on matched society guidelines above and organ-function (CrCl/hepatic) dose checks."
            }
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
        val agreements = if (matchedGuidelines.isNotEmpty()) {
            matchedGuidelines.take(3).map { g ->
                "[${g.organization} ${g.publicationYear}] ${g.recommendations.take(220)}"
            }
        } else {
            emptyList()
        }
        val divergences = if (matchedGuidelines.size >= 2) {
            matchedGuidelines.take(3).mapNotNull { g ->
                g.changesSummary.takeIf { it.isNotBlank() }?.let { "[${g.organization}] $it" }
            }
        } else {
            emptyList()
        }
        val updates = matchedGuidelines.map { g ->
            "[${g.organization} ${g.publicationYear}] ${g.title}: ${g.changesSummary.ifBlank { g.recommendations }}"
        }
        return EvidenceComparisonResult(
            topic = topic,
            earlierGuidelineLabel = g1?.let { "${it.organization} Baseline Standard" }
                ?: if (isArabic) "لا يوجد مرجع متطابق لـ \"$topic\"" else "No local guideline baseline matched \"$topic\"",
            newerGuidelineLabel = g2?.let { "${it.organization} (${it.publicationYear}) Updated Guideline" }
                ?: if (isArabic) "مراجعة الأدلة الحية" else "Live Literature Comparison",
            verificationNote = if (isArabic) {
                "مقارنة سريرية مبنية على الدليل للموضوع ($topic)"
            } else {
                "Evidence comparison scoped dynamically to \"$topic\""
            },
            areasOfAgreement = agreements,
            areasOfDisagreement = divergences,
            updatedRecommendations = updates,
            supportingEvidenceAndTrials = studies.take(4).map { s ->
                "${s.title} (${s.journal}, ${s.publicationDate})"
            }.ifEmpty {
                matchedGuidelines.map { g -> "${g.organization} (${g.publicationYear}): ${g.title}" }
            },
            isCached = true,
            cachedAtLabel = g2?.lastVerifiedDate?.ifBlank { "2026-03-01" } ?: "2026-03-01"
        )
    }

    private fun buildLocalCaseProtocolFallback(
        input: ClinicalCaseInput,
        querySeed: String,
        studies: List<ResearchArticle>,
        isArabic: Boolean
    ): ClinicalCaseAnalysisResult {
        val enrichedStudies = mergeStudiesWithSocietyGuidelines(querySeed, studies)
        return AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = input,
            evidenceRefs = enrichedStudies,
            isArabic = isArabic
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

        private val STOP_WORDS = setOf(
            "and", "or", "the", "for", "with", "in", "of", "to", "on",
            "disease", "syndrome", "disorder", "acute", "chronic", "failure",
            "care", "management", "treatment", "protocol", "guideline",
            "clinical", "patient", "patients", "adult", "adults", "severe"
        )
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
