package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import com.example.ui.labs.rememberLabScanController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    /**
     * PR-021 — the same analysis, asked *with* the photograph the clinician attached.
     *
     * Defaulted so every existing host, preview and test keeps compiling; MainActivity routes it to
     * `ClinicalIntelligenceViewModel.analyzeCaseWithVision`, which compresses, uploads and maps the reply
     * into the very same state the text analysis fills — so the clinician never leaves this screen.
     */
    onAnalyzeCaseWithImage: (android.net.Uri) -> Unit = {},
    caseVisionBusy: Boolean = false,
    caseVisionNotice: String? = null,
    onDismissCaseVisionNotice: () -> Unit = {},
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
    /**
     * PR-020 — opens the production engine as the hospital's web console. Defaulted to a no-op so every
     * existing host (and every preview/test that constructs this screen) keeps compiling unchanged.
     */
    onOpenWebEngine: (() -> Unit)? = null,
    onOpenGuidelines: () -> Unit = DEFAULT_NOOP_OPEN_GUIDELINES,
    dualTrackResult: DualTrackClinicalResult? = null,
    selectedCandidateId: String? = null,
    onSelectCandidate: (String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    // The last question the assistant was asked, hoisted here so the surrounding chrome can mirror its
    // language. Updated only on submit, so the UI does not flip while the physician is still typing.
    var assistantQuestion by rememberSaveable { mutableStateOf("") }

    // Language mirrors the question, not the device.
    //
    // This was briefly pinned to `true` to stop the assistant rendering English on a device whose
    // preference was not "ar". That fixed the symptom and created the opposite bug: an English question
    // would still get Arabic chrome. It is now derived from what the physician actually typed, falling
    // back to the app preference only while the box is empty.
    val consultIsArabic = if (assistantQuestion.isBlank()) {
        strings.isArabic
    } else {
        com.example.data.remote.ai.ConsultLanguage.detect(assistantQuestion).isArabic
    }
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var diagnosisQuery by rememberSaveable { mutableStateOf("") }
    var quickQuery by rememberSaveable { mutableStateOf("") }
    var selectedSociety by rememberSaveable { mutableStateOf("ALL") }
    var selectedScope by rememberSaveable { mutableStateOf("ALL") }
    var evidenceTopicQuery by rememberSaveable { mutableStateOf("") }
    var caseScenarioDraft by rememberSaveable { mutableStateOf("") }
    var evidenceSelectedWindow by remember { mutableStateOf(TimeFilter.LAST_3_MONTHS) }
    val caseAnalyzerFormState = rememberCaseAnalyzerFormState()

    // PR-004 — the Case Analyzer's camera reader. Created HERE, above the LazyColumn, so the
    // activity-result launchers stay registered while the system camera is on screen; a launcher
    // inside a scrolling item is disposed with the item and the photograph comes back to nobody.
    val labScanController = rememberLabScanController(caseInput)
    val openLabPhoto: (Uri) -> Unit = { uri ->
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "image/jpeg")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        }
        Unit
    }

    // PR-018 — the cloud vision controller: lab tables, ECG, radiology, and the assistant's attachment.
    //
    // The binding is applied inside `onUpdateCaseInput`, which receives the case as it is *now*. That is
    // what makes "the clinician typed while the model was reading" safe: the photograph cannot overwrite
    // a value that arrived after the shutter.
    val visionController = com.example.ui.vision.rememberVisionCaptureController(
        caseInput = caseInput,
        isArabic = strings.isArabic,
        onApplied = { result ->
            // The binder read the case through `rememberUpdatedState` *after* the network call returned,
            // so the copy carries every keystroke typed while the model was reading — and the swap stays
            // inside the form's single update path, so the change is atomic.
            onUpdateCaseInput { _ -> result.input }
            if (result.filled.isNotEmpty() || result.rejected.isNotEmpty()) {
                caseAnalyzerFormState.expandD = true
            }
            if (result.reportBlock.isNotBlank()) {
                caseAnalyzerFormState.expandE = true
            }
        }
    )

    // PR-021 — the photograph that travels with the case. Hoisted here for the same reason as the two
    // controllers above: the camera and picker launchers must outlive the scroll position of the input card.
    val caseAttachment = com.example.ui.vision.rememberCaseImageAttachment(isArabic = strings.isArabic)

    // EXTENDED CLINICAL VAULTS — ACUTE_CHEST_PAIN_TRIAGE step-by-step algorithm.
    // Parsed once on Dispatchers.IO (loader = process singleton, in-memory cache afterwards).
    val vaultLoader = remember(context) {
        com.example.core.storage.ExtendedVaultLoader.getInstance(context.applicationContext)
    }
    var chestPainTree by remember {
        mutableStateOf<com.example.domain.clinical.model.ClinicalDecisionTree?>(null)
    }
    var showChestPainTree by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vaultLoader) {
        chestPainTree = withContext(Dispatchers.IO) {
            vaultLoader.getDecisionTree("ACUTE_CHEST_PAIN_TRIAGE")
        }
    }

    // Batch 2 — knowledge-graph differential ("confirmed clinical pathway") for the case narrative.
    // Graph traversal runs on Dispatchers.Default inside the engine; only the result is observed.
    val graphEngine = remember(vaultLoader) {
        com.example.core.clinical.ClinicalGraphRuntimeEngine.getInstance(vaultLoader)
    }
    var graphMatches by remember {
        mutableStateOf<List<com.example.domain.clinical.model.ClinicalGraphModel.GraphDiseaseMatch>>(emptyList())
    }
    var graphBridge by remember {
        mutableStateOf<com.example.domain.clinical.model.GraphTriageBridgeMapping?>(null)
    }
    // ---- Sprint 6 §2/§3: registration gate + Al-Qahwi assistant ----
    // The store is app-private SharedPreferences; nothing here writes to Room (v3 stays locked).
    val registrationStore = remember(context) {
        com.example.core.registration.ClinicianRegistrationStore(context.applicationContext)
    }
    var showRegistrationGate by rememberSaveable {
        mutableStateOf(
            com.example.core.registration.shouldShowRegistrationGate(
                isRegistered = registrationStore.isRegistered,
                emergencyBypassUsed = registrationStore.emergencyBypassUsed
            )
        )
    }
    // §3 — keyless Firebase Gemini -> REST Gemini -> Groq -> offline vault. The vault is built here rather
    // than passed down: the two constructors resolve the provisioned key from the manifest, and
    // this keeps `MainActivity` untouched (it is one of the 14 gate-protected files).
    //
    // Gemini leads because it needs no key at all, so a fresh install answers immediately; Groq is
    // the secondary and the terminal tier is the deterministic offline composer. The whole chain can
    // fail — a rotated key, 429, timeout, airplane mode — without the tab ever throwing or hanging.
    // ---- Grounding inputs: ingested textbooks + deposited studies ----
    // The textbook pool is read from assets once per process, off the main thread. A build with no
    // `assets/clinical_knowledge/` yields an empty pool and the assistant behaves exactly as before —
    // the feature is additive, and the reader never throws.
    LaunchedEffect(Unit) {
        if (!com.example.data.remote.ai.AssistantGroundingEnvelope.dynamicKnowledge().isEmpty) return@LaunchedEffect
        val pool = withContext(Dispatchers.IO) {
            com.example.data.remote.ai.DynamicKnowledgeAssetReader.load(context.applicationContext)
        }
        com.example.data.remote.ai.AssistantGroundingEnvelope.installDynamicKnowledge(pool)
    }
    // Studies the clinician already holds: this case's supporting literature plus the saved library.
    val depositedStudies = remember(caseSupportingStudies, libraryItems) {
        com.example.data.remote.ai.ResearchVaultGrounding.depositedStudies(
            hits = emptyList(),
            extraStudies = caseSupportingStudies.take(4).map { art ->
                com.example.data.remote.ai.ResearchVaultGrounding.study(
                    title = art.title,
                    journal = art.journal,
                    date = art.publicationDate,
                    design = art.publicationType,
                    finding = art.abstractText,
                    pmid = art.pmid,
                    doi = art.doi
                )
            }
        ) + libraryItems.take(2).map { item ->
            com.example.data.remote.ai.ResearchVaultGrounding.study(
                title = item.title,
                journal = item.journal,
                date = item.publicationDate,
                design = item.publicationType,
                finding = item.abstractText.take(300),
                pmid = item.pmid,
                doi = item.doi
            )
        }
    }
    val assistantGateway = remember(context, depositedStudies) {
        // Both production keys are seeded inside AiKeyVault from Kotlin constants, so nothing here
        // asks a clinician for a key and nothing reads .env (which the Secrets plugin folds into
        // generated Java). Order is the spec: Gemini primary, Groq secondary, vaults tertiary.
        val vault = com.example.core.security.AiKeyVault(context.applicationContext)
        com.example.data.remote.ai.HospitalAssistantGateway(
            // The order is owned by AssistantProviderChain so it can be tested headlessly:
            // keyless Firebase Gemini -> Groq -> offline vaults.
            networkProviders = com.example.data.remote.ai.AssistantProviderChain.networkProviders {
                vault.getKey(it)
            },
            // Without this the gateway falls back to a no-op logger and every AI failure becomes
            // invisible — which is exactly how a 100% Gemini failure rate stayed undiagnosed.
            // Warnings only: provider names and exception messages, never prompts or keys.
            logger = { message -> android.util.Log.w("AssistantCascade", message) },
            // The deposited studies for this question. A closure, not a snapshot: the vault is
            // re-queried per question so a newly deposited paper is citable on the next ask without
            // rebuilding the gateway.
            researchVaultProvider = { query ->
                val filtered = if (query.isBlank()) depositedStudies else depositedStudies.filter { study ->
                    val hay = (study.title + " " + study.journal + " " + study.finding).lowercase()
                    query.lowercase().split(' ').filter { it.length > 3 }.any { hay.contains(it) }
                }
                filtered.ifEmpty { depositedStudies }
            }
        )
    }
    // Grounding envelope: the syndrome currently bound to the case narrative, plus its CrCl tier.
    var assistantTherapeutics by remember {
        mutableStateOf<com.example.domain.clinical.model.BedsideTherapeutics?>(null)
    }
    val caseNarrative = remember(caseInput) {
        listOf(
            caseInput.chiefComplaint,
            caseInput.preliminaryDiagnosis,
            caseInput.physicalExamFindings,
            caseInput.medicalHistory
        ).filter { it.isNotBlank() }.joinToString(". ")
    }

    // Grounding envelope for the assistant: resolved once the bridge/graph settles, never on main.
    LaunchedEffect(graphBridge, caseNarrative) {
        val syndromeId = graphBridge?.syndromeId
        if (syndromeId.isNullOrBlank()) {
            assistantTherapeutics = null
        } else {
            assistantTherapeutics = withContext(Dispatchers.Default) {
                graphEngine.bedsideTherapeuticsForSyndrome(syndromeId, null, strings.isArabic)
            }
        }
    }

    LaunchedEffect(caseNarrative, graphEngine) {
        if (caseNarrative.trim().length < 6) {
            graphMatches = emptyList()
            graphBridge = null
        } else {
            val activeNodes = graphEngine.nodesForNarrative(caseNarrative).map { it.id }
            val matches = if (activeNodes.isEmpty()) {
                emptyList()
            } else {
                graphEngine.resolveDifferentialFromNodes(activeNodes)
            }
            graphMatches = matches
            graphBridge = matches.firstOrNull()?.let { match -> graphEngine.bridgeForNode("D_" + match.syndromeId) }
        }
    }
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
            "التشخيص التفريقي وقائمة التقييم",
            "مساعد القحوي الاصطناعي"
        )
    } else {
        listOf(
            "Dashboard",
            "Case Analyzer",
            "Diagnosis Explorer",
            "Evidence & Compare",
            "Differential & Checklist",
            "Al-Qahwi Assistant"
        )
    }

    val safeSubTab = selectedSubTab.coerceIn(0, subTabs.lastIndex)

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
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

        // BATCH 3: bedside drug cards for the analysed case (composable scope lives here;
        // LazyListScope.caseAnalyzerTabItems is not a composable function).
        val caseAnalysisResult = (caseAnalysisState as? UiState.Success)?.data
        val bedsideTherapeutics = rememberBedsideTherapeutics(
            context = context,
            caseInput = caseInput,
            analysis = caseAnalysisResult,
            isArabic = strings.isArabic
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Knowledge-graph differential is rendered ABOVE any statistical/AI inference, as the
            // "confirmed clinical pathway first" surface required by the directive.
            if (safeSubTab == 1 && graphMatches.isNotEmpty()) {
                item(key = "clinical_graph_differential") {
                    com.example.ui.components.GraphDifferentialPanel(
                        matches = graphMatches,
                        bridge = graphBridge,
                        isArabic = strings.isArabic,
                        onOpenTree = { treeId ->
                            selectedSubTab = 0
                            showChestPainTree = treeId.equals("ACUTE_CHEST_PAIN_TRIAGE", true)
                        },
                        onOpenCalculator = { onOpenCalculators() }
                    )
                }
            }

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
                    // With a photograph attached the same button runs the image pass; without one it runs
                    // the text analysis, so there is still exactly ONE analyze action on this screen.
                    onAnalyzeCase = {
                        val attached = caseAttachment.uri
                        if (attached != null) onAnalyzeCaseWithImage(attached) else onAnalyzeCase()
                    },
                    attachedImageUri = caseAttachment.uri,
                    attachmentBusy = caseAttachment.busy || caseVisionBusy,
                    attachmentNotice = caseAttachment.notice,
                    onCaptureCaseImage = { caseAttachment.capture() },
                    onPickCaseImage = { caseAttachment.pick() },
                    onClearCaseImage = { caseAttachment.clear() },
                    visionNotice = caseVisionNotice,
                    onDismissVisionNotice = onDismissCaseVisionNotice,
                    onExportReportPdf = onExportReportPdf,
                    onPrintReportPdf = onPrintReportPdf,
                    onOpenDifferentialTab = { selectedSubTab = 4 },
                    onExploreCaseReferences = { caseTopic ->
                        // Real identified topic ("Malaria"), not the raw complaint text.
                        val resolvedTopic = com.example.core.clinical.ClinicalProtocolResolver
                            .canonicalTopicName(caseTopic)
                        diagnosisQuery = resolvedTopic
                        onExploreDiagnosis(resolvedTopic, false)
                        selectedSubTab = 2
                    },
                    bedsideTherapeutics = bedsideTherapeutics,
                    labScanController = labScanController,
                    visionController = visionController,
                    onOpenLabPhoto = openLabPhoto,
                    onOpenCaseGuidelines = { caseTopic ->
                        // Stage the REAL identified topic (e.g. "Malaria") for the Guidelines
                        // registry, then navigate through the existing zero-arg route. The
                        // protected MainActivity signature is untouched.
                        com.example.core.clinical.ClinicalTopicHandoff.publish(
                            topic = com.example.core.clinical.ClinicalProtocolResolver
                                .canonicalTopicName(caseTopic),
                            specialtySection = com.example.core.clinical.ClinicalProtocolResolver
                                .specialtySectionFor(caseTopic),
                            requiresGuidelines = true
                        )
                        onOpenGuidelines()
                    },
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
                // Sprint 6 §3 — Al-Qahwi assistant. The tab is always visible; the consult is gated
                // inside the section, which renders its own lock banner and dialog.
                5 -> item(key = "clinical_alqahwi_assistant") {
                    com.example.ui.components.AlQahwiAssistantSection(
                        gateway = assistantGateway,
                        // PR-018 — the photograph the clinician attached, if any. The bytes live in the
                        // hoisted controller (its launchers must survive while the camera is open); the
                        // assistant owns the question and the answer.
                        attachedImage = visionController.attachment,
                        attachmentLabel = visionController.attachmentLabel,
                        imageBusy = visionController.busy,
                        onCaptureImage = { visionController.capture(com.example.domain.vision.VisionKind.ASSISTANT) },
                        onPickImage = { visionController.pick(com.example.domain.vision.VisionKind.ASSISTANT) },
                        onClearImage = { visionController.clearAttachment() },
                        // Closure, not an instance: the loader singleton must not be created during
                        // composition, and a Context-less one would poison it process-wide.
                        loaderProvider = { vaultLoader },
                        therapeutics = assistantTherapeutics,
                        isArabic = consultIsArabic,
                        onQuestionSubmitted = { assistantQuestion = it },
                        onNavigateToRegistration = { showRegistrationGate = true },
                        onOpenWebEngine = onOpenWebEngine
                    )
                }
            }

            // Offline stepwise triage: yes/no questions advancing to the resuscitative action.
            val triageTree = chestPainTree
            if (triageTree != null) {
                item(key = "clinical_chest_pain_triage") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.example.ui.components.DecisionTreeShortcutCard(
                            tree = triageTree,
                            isArabic = strings.isArabic,
                            expanded = showChestPainTree,
                            onToggle = { showChestPainTree = !showChestPainTree }
                        )
                        androidx.compose.animation.AnimatedVisibility(visible = showChestPainTree) {
                            com.example.ui.components.DecisionTreeStepper(
                                tree = triageTree,
                                isArabic = strings.isArabic
                            )
                        }
                    }
                }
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

    // PR-018 — the capture outcome, reported once, at screen level: a dialog inside a lazy item is
    // disposed the moment that item scrolls out of view, and this one must not vanish mid-read.
    com.example.ui.vision.VisionResultDialogs(controller = visionController, isArabic = strings.isArabic)

    // Sprint 6 §2 — registration gate overlay. Drawn above the scroll content so the red
    // emergency button is reachable without scrolling, and dismissed permanently once either
    // path is taken. This lives here rather than in MainActivity because that file is frozen.
    if (showRegistrationGate) {
        com.example.ui.components.ClinicianRegistrationOverlay(
            isArabic = strings.isArabic,
            onComplete = { showRegistrationGate = false },
            onEmergencyBypass = {
                showRegistrationGate = false
                // Zero-delay path: land on the Case Analyzer sub-tab, nothing else to tap.
                selectedSubTab = 1
            }
        )
    }
    }  // closes the Box that stacks the overlay above the scrolling content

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
fun ReportSectionBlock(
    title: String,
    body: String,
    /** Optional tag so the case card can assert the block is present. */
    modifier: Modifier = Modifier
) {
    if (body.isBlank()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
