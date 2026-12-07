package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.core.i18n.AppStrings
import com.example.domain.calculators.MedicalCalculatorRegistry
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.MedicalInformation
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.i18n.LocalAppStrings
import com.example.data.repository.NursingCarePlanRepository
import com.example.domain.clinical.CaseDifferentialAnalysis
import com.example.domain.clinical.CaseDifferentialEngine
import com.example.domain.clinical.ClinicalGuidelinesBridge
import com.example.domain.clinical.DualTrackClinicalEngine
import com.example.domain.clinical.DualTrackClinicalResult
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ClinicalCaseSession
import com.example.domain.model.DiagnosisKnowledgeReport
import com.example.domain.model.EvidenceComparisonResult
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.LibraryItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.PiiWarningState
import com.example.domain.model.ResearchArticle
import androidx.compose.material3.AlertDialog
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.SafetyScreenResult
import com.example.domain.model.SavedClinicalTopic
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.domain.nursing.NursingCarePlan
import com.example.domain.registry.SourceRegistryLoader
import com.example.domain.taxonomy.MedicalTaxonomy
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.StatusPill
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.components.shareArticleText
import com.example.ui.guidelines.GuidelinesRegistryScreen
import com.example.ui.guidelines.GuidelinesRegistryViewModel
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.PureWhite
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg
import kotlinx.coroutines.Dispatchers

private val DEFAULT_NOOP_OPEN_GUIDELINES: () -> Unit = {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicalIntelligenceScreen(
    caseInput: ClinicalCaseInput,
    safetyScreen: SafetyScreenResult,
    caseAnalysisState: UiState<ClinicalCaseAnalysisResult>?,
    caseSaveError: String? = null,
    caseSupportingStudies: List<ResearchArticle>,
    diagnosisReportState: UiState<DiagnosisKnowledgeReport>?,
    diagnosisStudies: List<ResearchArticle>,
    evidenceComparisonState: UiState<EvidenceComparisonResult>?,
    latestClinicalStudiesState: UiState<List<ResearchArticle>>?,
    savedCasesState: UiState<List<ClinicalCaseSession>>,
    savedTopicsState: UiState<List<SavedClinicalTopic>>,
    guidelines: List<GuidelineRecord>,
    libraryItems: List<LibraryItem>,
    reportExportMessage: String?,
    pendingPiiWarning: PiiWarningState? = null,
    onUpdateCaseInput: ((ClinicalCaseInput) -> ClinicalCaseInput) -> Unit,
    onClearCaseInput: () -> Unit,
    onClearCaseSaveError: () -> Unit = {},
    onAnalyzeCase: () -> Unit,
    onDismissPiiWarning: () -> Unit = {},
    onConfirmPiiSendAnyway: () -> Unit = {},
    onDeleteSavedCase: (String) -> Unit,
    onExploreDiagnosis: (String, Boolean) -> Unit,
    onToggleTopicBookmark: (String, String, Boolean) -> Unit,
    onFetchLatestEvidence: (String, TimeFilter) -> Unit,
    onCompareEvidence: (String) -> Unit,
    onExportReportPdf: () -> Unit,
    onPrintReportPdf: () -> Unit = {},
    onClearExportMessage: () -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onOpenCalculators: () -> Unit = {},
    onOpenGuidelines: () -> Unit = DEFAULT_NOOP_OPEN_GUIDELINES,
    dualTrackResult: DualTrackClinicalResult? = null,
    selectedCandidateId: String? = null,
    onSelectCandidate: (String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var diagnosisQuery by rememberSaveable { mutableStateOf("") }
    var quickQuery by rememberSaveable { mutableStateOf("") }
    var selectedSociety by rememberSaveable { mutableStateOf("ALL") }
    var selectedScope by rememberSaveable { mutableStateOf("ALL") }
    var evidenceTopicQuery by rememberSaveable { mutableStateOf("") }
    var caseScenarioDraft by rememberSaveable { mutableStateOf("") }
    var evidenceSelectedWindow by remember { mutableStateOf(TimeFilter.LAST_3_MONTHS) }
    val caseAnalyzerFormState = rememberCaseAnalyzerFormState()

    var loadedNursingPlans by remember { mutableStateOf<List<NursingCarePlan>>(emptyList()) }
    var autoDifferential by remember { mutableStateOf(CaseDifferentialAnalysis()) }
    var localDualTrack by remember { mutableStateOf<DualTrackClinicalResult?>(null) }
    var localSelectedCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeGuidelinesModalQuery by rememberSaveable { mutableStateOf<String?>(null) }

    val effectiveScenarioText = remember(caseScenarioDraft, caseInput) {
        caseScenarioDraft.ifBlank { CaseDifferentialEngine.buildScenarioTextFromCaseInput(caseInput) }
    }

    LaunchedEffect(caseInput, safetyScreen, strings.isArabic, dualTrackResult) {
        if (dualTrackResult != null) return@LaunchedEffect
        if (!caseInput.hasMeaningfulInput()) {
            localDualTrack = null
            localSelectedCandidateId = null
            return@LaunchedEffect
        }
        val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = caseInput,
            safety = safetyScreen,
            isArabic = strings.isArabic
        )
        localDualTrack = base
        val currentSel = localSelectedCandidateId
        if (currentSel == null || base.candidateDifferentials.none { it.id == currentSel }) {
            localSelectedCandidateId = base.candidateDifferentials.firstOrNull()?.id
        }
        val enriched = DualTrackClinicalEngine.enrichDualTrackWithVaults(
            base = base,
            input = caseInput,
            context = context.applicationContext,
            isArabic = strings.isArabic
        )
        localDualTrack = enriched
    }

    val effectiveDualTrack = dualTrackResult ?: localDualTrack
    val effectiveSelectedCandidateId = (selectedCandidateId ?: localSelectedCandidateId)
        ?.takeIf { id -> effectiveDualTrack?.candidateDifferentials?.any { it.id == id } == true }
        ?: effectiveDualTrack?.candidateDifferentials?.firstOrNull()?.id

    val openInDiagnosisExplorer: (String) -> Unit = { topicQuery ->
        val clean = topicQuery.trim()
        if (clean.isNotEmpty()) {
            diagnosisQuery = clean
            onExploreDiagnosis(clean, false)
            selectedSubTab = 2
        }
    }

    val openGlobalGuidelines: (String) -> Unit = { topicQuery ->
        val clean = topicQuery.trim().ifBlank { caseInput.preliminaryDiagnosis.trim() }
        if (clean.isNotEmpty()) {
            ClinicalGuidelinesBridge.publishQuery(clean)
        }
        if (onOpenGuidelines !== DEFAULT_NOOP_OPEN_GUIDELINES) {
            onOpenGuidelines()
        } else {
            activeGuidelinesModalQuery = clean
        }
    }

    LaunchedEffect(effectiveScenarioText, strings.isArabic) {
        val clean = effectiveScenarioText.trim()
        if (clean.isEmpty()) {
            autoDifferential = CaseDifferentialAnalysis()
        } else {
            if (loadedNursingPlans.isEmpty()) {
                loadedNursingPlans = runCatching {
                    NursingCarePlanRepository.getInstance(context.applicationContext).getAllPlans()
                }.getOrDefault(emptyList())
            }
            autoDifferential = CaseDifferentialEngine.analyzeScenarioOnDefault(
                scenarioText = clean,
                nursingPlans = loadedNursingPlans,
                isArabic = strings.isArabic
            )
        }
    }

    val subTabs = if (strings.isArabic) {
        listOf(
            "اللوحة السريرية",
            "محلل الحالات",
            "مستكشف التشخيص",
            "أحدث الأدلة والمقارنة",
            "التشخيص التفريقي وقائمة التقييم"
        )
    } else {
        listOf(
            "Dashboard",
            "Case Analyzer",
            "Diagnosis Explorer",
            "Evidence & Compare",
            "Differential & Checklist"
        )
    }

    val safeSubTab = selectedSubTab.coerceIn(0, subTabs.lastIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets()
    ) {
        ScrollableTabRow(
            selectedTabIndex = safeSubTab,
            edgePadding = 12.dp
        ) {
            subTabs.forEachIndexed { idx, label ->
                Tab(
                    selected = safeSubTab == idx,
                    onClick = { selectedSubTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("clinical_subtab_$idx")
                )
            }
        }

        if (!reportExportMessage.isNullOrBlank()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = reportExportMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearExportMessage) {
                        Text(if (strings.isArabic) "إغلاق" else "Dismiss")
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (safeSubTab) {
                0 -> clinicalDashboardTabItems(
                    strings = strings,
                    quickQuery = quickQuery,
                    onQuickQueryChange = { quickQuery = it },
                    caseScenarioDraft = caseScenarioDraft,
                    onCaseScenarioDraftChange = { caseScenarioDraft = it },
                    autoDifferential = autoDifferential,
                    savedCasesState = savedCasesState,
                    savedTopicsState = savedTopicsState,
                    onSearchDiagnosis = { query ->
                        diagnosisQuery = query
                        onExploreDiagnosis(query, false)
                        selectedSubTab = 2
                    },
                    onOpenCaseAnalyzer = { selectedSubTab = 1 },
                    onOpenGuidelines = {
                        openGlobalGuidelines(quickQuery.ifBlank { caseInput.preliminaryDiagnosis })
                    },
                    onOpenLatestEvidence = { selectedSubTab = 3 },
                    onOpenCalculators = onOpenCalculators,
                    onDeleteSavedCase = onDeleteSavedCase,
                    onToggleTopicBookmark = onToggleTopicBookmark
                )
                1 -> caseAnalyzerTabItems(
                    strings = strings,
                    context = context,
                    formState = caseAnalyzerFormState,
                    caseInput = caseInput,
                    safetyScreen = safetyScreen,
                    caseAnalysisState = caseAnalysisState,
                    caseSaveError = caseSaveError,
                    supportingStudies = caseSupportingStudies,
                    libraryItems = libraryItems,
                    onUpdateCaseInput = onUpdateCaseInput,
                    onClearCaseInput = onClearCaseInput,
                    onClearCaseSaveError = onClearCaseSaveError,
                    onAnalyzeCase = onAnalyzeCase,
                    onExportReportPdf = onExportReportPdf,
                    onPrintReportPdf = onPrintReportPdf,
                    onOpenDifferentialTab = { selectedSubTab = 4 },
                    onOpenArticle = onOpenArticle,
                    onToggleArticleBookmark = onToggleArticleBookmark,
                    dualTrackResult = effectiveDualTrack,
                    selectedCandidateId = effectiveSelectedCandidateId,
                    onSelectCandidate = { candId ->
                        localSelectedCandidateId = candId
                        onSelectCandidate(candId)
                    },
                    onOpenInDiagnosisExplorer = openInDiagnosisExplorer,
                    onOpenGlobalGuidelines = openGlobalGuidelines
                )
                2 -> diagnosisExplorerTabItems(
                    strings = strings,
                    context = context,
                    query = diagnosisQuery,
                    onQueryChange = { diagnosisQuery = it },
                    diagnosisReportState = diagnosisReportState,
                    diagnosisStudies = diagnosisStudies,
                    libraryItems = libraryItems,
                    onExplore = { bookmark -> onExploreDiagnosis(diagnosisQuery, bookmark) },
                    onOpenArticle = onOpenArticle,
                    onToggleArticleBookmark = onToggleArticleBookmark,
                    caseInput = caseInput,
                    onOpenGlobalGuidelines = openGlobalGuidelines
                )
                3 -> latestEvidenceAndComparisonTabItems(
                    strings = strings,
                    context = context,
                    topicQuery = evidenceTopicQuery,
                    onTopicQueryChange = { evidenceTopicQuery = it },
                    selectedWindow = evidenceSelectedWindow,
                    onSelectWindow = { evidenceSelectedWindow = it },
                    latestStudiesState = latestClinicalStudiesState,
                    evidenceComparisonState = evidenceComparisonState,
                    libraryItems = libraryItems,
                    onFetchEvidence = onFetchLatestEvidence,
                    onCompareEvidence = onCompareEvidence,
                    onOpenArticle = onOpenArticle,
                    onToggleArticleBookmark = onToggleArticleBookmark,
                    caseScenarioDraft = caseScenarioDraft,
                    onCaseScenarioDraftChange = { caseScenarioDraft = it },
                    autoDifferential = autoDifferential,
                    onExploreDifferentialReference = { refQuery ->
                        diagnosisQuery = refQuery
                        onExploreDiagnosis(refQuery, false)
                        selectedSubTab = 2
                    }
                )
                4 -> differentialAndChecklistTabItems(
                    strings = strings,
                    caseAnalysisState = caseAnalysisState,
                    onGoToCaseAnalyzer = { selectedSubTab = 1 },
                    onExportReportPdf = onExportReportPdf,
                    onPrintReportPdf = onPrintReportPdf,
                    dualTrackResult = effectiveDualTrack,
                    onOpenInDiagnosisExplorer = openInDiagnosisExplorer,
                    onOpenGlobalGuidelines = openGlobalGuidelines
                )
            }

            item(key = "clinical_copyright_footer") {
                Spacer(Modifier.height(4.dp))
                CopyrightFooter(
                    compact = true,
                    testTag = "clinical_copyright_footer"
                )
            }
        }
    }

    if (pendingPiiWarning != null) {
        AlertDialog(
            onDismissRequest = onDismissPiiWarning,
            title = {
                Text(
                    text = if (strings.isArabic) {
                        "تنبيه خصوصية قبل الإرسال لمزوّد خارجي"
                    } else {
                        "Privacy Check Before External AI Send"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val cats = pendingPiiWarning.categories.joinToString(", ") { it.label(strings.isArabic) }
                    val fields = pendingPiiWarning.matchedFieldLabels.joinToString(", ")
                    Text(
                        text = if (strings.isArabic) {
                            "قد يحتوي النص على معرّفات ($cats) في: $fields. لن يتم تعديل النص تلقائياً؛ يمكنك العودة للتعديل قبل الإرسال."
                        } else {
                            "The case text appears to contain possible identifiers ($cats) in: $fields. Your text is never altered automatically; you can go back and edit it."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = if (strings.isArabic) {
                            "ملاحظة: هذا الفحص الآلي مساعِد فقط وليس ضماناً لإخفاء الهوية."
                        } else {
                            "Note: Automated pattern detection is NOT a guarantee of anonymity."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmPiiSendAnyway,
                    modifier = Modifier.testTag("pii_send_anyway_btn")
                ) {
                    Text(if (strings.isArabic) "إرسال على أي حال" else "Send Anyway")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onDismissPiiWarning,
                    modifier = Modifier.testTag("pii_edit_case_btn")
                ) {
                    Text(if (strings.isArabic) "تعديل الحالة" else "Edit Case")
                }
            }
        )
    }

    val modalGuidelinesQuery = activeGuidelinesModalQuery
    if (modalGuidelinesQuery != null) {
        val modalViewModel = remember(context.applicationContext) {
            GuidelinesRegistryViewModel(
                loader = { SourceRegistryLoader.loadFromAssets(context.applicationContext) },
                asyncDispatcher = Dispatchers.IO
            )
        }
        val modalUiState by modalViewModel.uiState.collectAsState()
        LaunchedEffect(modalGuidelinesQuery) {
            val consumed = ClinicalGuidelinesBridge.consumeQuery()
            val targetQuery = (consumed ?: modalGuidelinesQuery).trim()
            if (targetQuery.isNotEmpty() && targetQuery != modalUiState.query) {
                modalViewModel.updateQuery(targetQuery)
            }
        }
        Dialog(
            onDismissRequest = { activeGuidelinesModalQuery = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BackHandler {
                activeGuidelinesModalQuery = null
            }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = if (strings.isArabic) {
                                    "البروتوكولات والإرشادات العالمية"
                                } else {
                                    "Global Guidelines & Protocols"
                                },
                                maxLines = 1
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = { activeGuidelinesModalQuery = null },
                                modifier = Modifier.testTag("guidelines_modal_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = if (strings.isArabic) "إغلاق" else "Close"
                                )
                            }
                        }
                    )
                }
            ) { innerPadding ->
                GuidelinesRegistryScreen(
                    uiState = modalUiState,
                    onQueryChange = modalViewModel::updateQuery,
                    onFilterChange = modalViewModel::selectFilter,
                    onResetFilters = modalViewModel::clearFilters,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.clinicalDashboardTabItems(
    strings: AppStrings,
    quickQuery: String,
    onQuickQueryChange: (String) -> Unit,
    caseScenarioDraft: String,
    onCaseScenarioDraftChange: (String) -> Unit,
    autoDifferential: CaseDifferentialAnalysis,
    savedCasesState: UiState<List<ClinicalCaseSession>>,
    savedTopicsState: UiState<List<SavedClinicalTopic>>,
    onSearchDiagnosis: (String) -> Unit,
    onOpenCaseAnalyzer: () -> Unit,
    onOpenGuidelines: () -> Unit,
    onOpenLatestEvidence: () -> Unit,
    onOpenCalculators: () -> Unit,
    onDeleteSavedCase: (String) -> Unit,
    onToggleTopicBookmark: (String, String, Boolean) -> Unit
) {
    val savedCases = (savedCasesState as? UiState.Success)?.data.orEmpty()
    val savedTopics = (savedTopicsState as? UiState.Success)?.data.orEmpty()
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_clinical_intel),
                    contentDescription = strings.clinicalTitle,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(MedicalNavy.copy(alpha = 0.92f), MedicalNavy.copy(alpha = 0.74f))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column {
                        Text(
                            text = strings.clinicalTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.clinicalSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // Clinical Knowledge-Support Disclaimer
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PreprintAmberBg)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = PreprintAmber)
                    Text(
                        text = strings.clinicalDisclaimer,
                        style = MaterialTheme.typography.bodySmall,
                        color = PreprintAmber
                    )
                }
            }
        }

        // Quick Search Diagnosis
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (strings.isArabic) "استكشاف تشخيص أو حالة تنفسية / حرجة" else "Explore a Diagnosis or Clinical Condition",
                        style = MaterialTheme.typography.titleSmall
                    )
                    OutlinedTextField(
                        value = quickQuery,
                        onValueChange = onQuickQueryChange,
                        label = {
                            Text(if (strings.isArabic) "مثال: Liver Cirrhosis, Sepsis, ARDS..." else "e.g., Liver Cirrhosis, Sepsis, COPD Exacerbation")
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.fillMaxWidth().testTag("clinical_dash_search_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (quickQuery.isNotBlank()) onSearchDiagnosis(quickQuery) },
                            enabled = quickQuery.trim().isNotBlank(),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("clinical_dash_explore_btn")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "استكشاف التشخيص" else "Explore Diagnosis")
                        }
                        OutlinedButton(
                            onClick = onOpenCaseAnalyzer,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("clinical_dash_case_btn")
                        ) {
                            Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "وصف حالة سريرية" else "Analyze Case")
                        }
                    }
                }
            }
        }

        // Case Scenario Auto-Differential Engine (Bilingual Keywords -> Differential -> Harrison/Davidson + Brunner NANDA)
        item(key = "dashboard_case_scenario_auto_diff") {
            CaseScenarioAutoDifferentialCard(
                strings = strings,
                scenarioDraft = caseScenarioDraft,
                onScenarioDraftChange = onCaseScenarioDraftChange,
                analysis = autoDifferential,
                onExploreReference = onSearchDiagnosis,
                testTagPrefix = "dashboard_scenario"
            )
        }

        // Separate Respiratory Care vs Critical Care Clinical Knowledge Sections
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.respiratoryCare,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        MedicalTaxonomy.protocolTopicsRespiratory.take(5).forEach { topic ->
                            Text(
                                text = "• $topic",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSearchDiagnosis(topic) }
                                    .padding(vertical = 3.dp)
                            )
                        }
                    }
                }
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.criticalCare,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        MedicalTaxonomy.protocolTopicsCriticalCare.take(5).forEach { topic ->
                            Text(
                                text = "• $topic",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSearchDiagnosis(topic) }
                                    .padding(vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Quick Module Links + Centralized Guidelines Pointer
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onOpenGuidelines,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clinical_dash_protocols_btn")
                    ) {
                        Icon(Icons.Filled.LocalLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "البروتوكولات" else "Protocols")
                    }
                    OutlinedButton(
                        onClick = onOpenLatestEvidence,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "أحدث الأدلة" else "Latest Evidence")
                    }
                    OutlinedButton(
                        onClick = onOpenCalculators,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clinical_dash_calculators_btn")
                    ) {
                        val toolCount = MedicalCalculatorRegistry.allCalculators.size
                        Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "الحاسبات ($toolCount)" else "Calculators ($toolCount)")
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clinical_guidelines_centralized_banner"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (strings.isArabic) {
                                    "الإرشادات والبروتوكولات المركزية"
                                } else {
                                    "Centralized Guidelines & Protocols"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (strings.isArabic) {
                                    "جميع الإرشادات السريرية ومصادر البروتوكولات موحّدة في تبويب الإرشادات الرئيسي."
                                } else {
                                    "All Guidelines & Protocols are centralized in the main Guidelines tab."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Saved & Recently Viewed Clinical Topics
        if (savedTopics.isNotEmpty()) {
            item {
                Text(
                    text = if (strings.isArabic) "المواضيع السريرية المحفوظة والمشاهدة حديثاً" else "Saved & Recently Viewed Clinical Topics",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    savedTopics.take(10).forEach { topic ->
                        FilterChip(
                            selected = topic.bookmarked,
                            onClick = { onSearchDiagnosis(topic.topicName) },
                            label = { Text(topic.topicName) },
                            leadingIcon = {
                                IconButton(
                                    onClick = { onToggleTopicBookmark(topic.topicName, topic.specialtyTrack, !topic.bookmarked) },
                                    modifier = Modifier.size(18.dp)
                                ) {
                                    Icon(Icons.Filled.Bookmark, contentDescription = "Toggle bookmark", modifier = Modifier.size(16.dp))
                                }
                            }
                        )
                    }
                }
            }
        }

        // Saved De-identified Case Sessions
        item {
            Text(
                text = if (strings.isArabic) "جلسات الحالات المحفوظة (مجهولة الهوية)" else "Saved De-Identified Clinical Case Sessions",
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (savedCases.isEmpty()) {
            item {
                Card {
                    Text(
                        text = if (strings.isArabic) "لا توجد جلسات حالات محفوظة بعد. استخدم محلل الحالات لإنشاء تقييم علمي جديد."
                        else "No saved clinical case sessions yet. Use Case Analyzer to run an evidence-based educational assessment.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(savedCases, key = { it.id }) { session ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.caseTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${session.preliminaryDiagnosis} • Safety: ${session.safetyAlertLevel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (session.aiReportSummary.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = session.aiReportSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2
                                )
                            }
                        }
                        IconButton(
                            onClick = { onDeleteSavedCase(session.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete case session")
                        }
                    }
                }
            }
        }
}

@Composable
internal fun CollapsibleCaseSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse section" else "Expand section"
                )
            }
            if (expanded) {
                content()
            }
        }
    }
}

@Composable
fun ReportSectionBlock(title: String, body: String) {
    if (body.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
