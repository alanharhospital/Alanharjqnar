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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
        viewModelScope.launch {
            _caseAnalysisState.value = UiState.Loading
            try {
                val querySeed = listOf(input.preliminaryDiagnosis, input.chiefComplaint, input.medicalHistory)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { "acute respiratory failure critical care" }

                val studies = searchService.searchAcrossDatabases(
                    SearchFilters(
                        query = querySeed,
                        timeFilter = TimeFilter.LAST_5_YEARS,
                        sortOption = SortOption.RELEVANCE,
                        enabledDatabases = setOf("PubMed", "Europe PMC")
                    )
                ).getOrDefault(emptyList())
                _caseSupportingStudies.value = studies

                if (orchestrator != null) {
                    when (val outcome = orchestrator.analyzeCase(input, studies, isArabic)) {
                        is FailoverAnalysisOutcome.Success -> {
                            val analysis = outcome.result
                            _caseAnalysisState.value = UiState.Success(analysis)
                            refreshProvidersSnapshot()
                            if (saveSession) {
                                persistAnalyzedSession(input, analysis, querySeed, isArabic)
                            }
                        }
                        is FailoverAnalysisOutcome.Failure -> {
                            refreshProvidersSnapshot()
                            // Never save failed attempts to Firestore
                            _caseAnalysisState.value = UiState.Error(outcome.combinedMessage)
                        }
                    }
                } else {
                    val result = geminiAssistant.analyzeClinicalCase(input, studies, isArabic)
                    result.fold(
                        onSuccess = { raw ->
                            val analysis = raw.copy(
                                providerLabel = raw.providerLabel.ifBlank {
                                    "Gemini (${GeminiCaseProvider.DEFAULT_GEMINI_MODEL_LABEL})"
                                }
                            )
                            _caseAnalysisState.value = UiState.Success(analysis)
                            if (saveSession) {
                                persistAnalyzedSession(input, analysis, querySeed, isArabic)
                            }
                        },
                        onFailure = { err ->
                            _caseAnalysisState.value = UiState.Error(ClinicalErrorMapper.mapAiError(err, isArabic))
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _caseAnalysisState.value = UiState.Error(ClinicalErrorMapper.mapAiError(e, isArabic))
            } finally {
                if (_caseAnalysisState.value is UiState.Loading) {
                    _caseAnalysisState.value = UiState.Error(
                        if (isArabic) "انتهت مهلة تحليل الحالة السريرية؛ يرجى المحاولة مرة أخرى."
                        else "Clinical case analysis timed out; please try again."
                    )
                }
            }
        }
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
        if (query.isBlank()) return
        viewModelScope.launch {
            _diagnosisReportState.value = UiState.Loading
            val track = if (query.contains("sepsis", true) || query.contains("shock", true) || query.contains("kidney", true)) {
                "CRITICAL_CARE"
            } else {
                "RESPIRATORY_CARE"
            }
            firestoreRepo.recordClinicalTopic(currentUserId, query.trim(), track, bookmarkTopic)

            val studies = searchService.searchAcrossDatabases(
                SearchFilters(
                    query = query.trim(),
                    timeFilter = TimeFilter.LAST_5_YEARS,
                    sortOption = SortOption.NEWEST,
                    enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex")
                )
            ).getOrDefault(emptyList())
            _diagnosisStudies.value = studies

            val matchedGuidelines = guidelinesState.value.filter {
                it.topic.contains(query.trim(), true) || it.title.contains(query.trim(), true)
            }
            val res = geminiAssistant.exploreDiagnosis(query.trim(), studies, matchedGuidelines, isArabic)
            _diagnosisReportState.value = res.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { err -> UiState.Error(ClinicalErrorMapper.mapAiError(err, isArabic)) }
            )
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
            val result = searchService.searchAcrossDatabases(
                SearchFilters(
                    query = topicQuery.ifBlank { "ARDS mechanical ventilation sepsis" },
                    timeFilter = timeFilter,
                    sortOption = SortOption.NEWEST,
                    enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex", "Crossref", "DOAJ")
                )
            )
            _latestClinicalStudiesState.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "Evidence fetch failed") }
            )
        }
    }

    fun compareEvidenceForTopic(topic: String, isArabic: Boolean) {
        viewModelScope.launch {
            _evidenceComparisonState.value = UiState.Loading
            val matched = guidelinesState.value.filter {
                it.topic.contains(topic, true) || it.title.contains(topic, true)
            }
            val studies = searchService.searchAcrossDatabases(
                SearchFilters(
                    query = "$topic randomized controlled trial guideline",
                    timeFilter = TimeFilter.LAST_5_YEARS,
                    enabledDatabases = setOf("PubMed", "Europe PMC")
                )
            ).getOrDefault(emptyList())

            val result = geminiAssistant.compareClinicalEvidence(topic, matched, studies, isArabic)
            _evidenceComparisonState.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { err -> UiState.Error(ClinicalErrorMapper.mapAiError(err, isArabic)) }
            )
        }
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
