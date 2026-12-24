package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import com.example.core.i18n.AppStrings
import com.example.domain.clinical.DualTrackClinicalResult
import com.example.domain.labs.LabPanel
import com.example.domain.labs.LabScanBinding
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.fractionalAgeYears
import com.example.domain.model.measuredHeightCm
import com.example.domain.model.LabGroupKey
import com.example.domain.model.LibraryItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.PatientSex
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.SafetyScreenResult
import com.example.domain.model.TriStateFinding
import com.example.domain.model.UiState
import com.example.ui.components.BedsideTherapeuticsCard
import com.example.ui.components.LabScanReaderCard
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.StatusPill
import com.example.ui.components.shareArticleText
import com.example.ui.labs.LabScanController
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg
import com.example.ui.vision.VisionCaptureController
import com.example.ui.vision.CaseAttachmentCard
import com.example.ui.vision.VisionImagingActions
import com.example.ui.vision.VisionLabTableCard
import com.example.ui.vision.VisionProgressLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
internal class CaseAnalyzerFormState(
    expandAInit: Boolean,
    expandBInit: Boolean,
    expandCInit: Boolean,
    expandDInit: Boolean,
    expandEInit: Boolean,
    val expandedLabGroups: SnapshotStateMap<LabGroupKey, Boolean>
) {
    var expandA by mutableStateOf(expandAInit)
    var expandB by mutableStateOf(expandBInit)
    var expandC by mutableStateOf(expandCInit)
    var expandD by mutableStateOf(expandDInit)
    var expandE by mutableStateOf(expandEInit)
}

@Composable
internal fun rememberCaseAnalyzerFormState(): CaseAnalyzerFormState {
    val expandA = rememberSaveable { mutableStateOf(true) }
    val expandB = rememberSaveable { mutableStateOf(true) }
    val expandC = rememberSaveable { mutableStateOf(true) }
    val expandD = rememberSaveable { mutableStateOf(false) }
    val expandE = rememberSaveable { mutableStateOf(false) }
    val labExpandSaver = remember {
        mapSaver(
            save = { map -> map.entries.associate { it.key.name to it.value } },
            restore = { saved ->
                mutableStateMapOf<LabGroupKey, Boolean>().apply {
                    LabGroupKey.entries.forEach { key ->
                        put(key, (saved[key.name] as? Boolean) ?: false)
                    }
                }
            }
        )
    }
    val expandedLabGroups = rememberSaveable(saver = labExpandSaver) {
        mutableStateMapOf<LabGroupKey, Boolean>().apply {
            LabGroupKey.entries.forEach { put(it, false) }
        }
    }
    val state = remember(expandedLabGroups) {
        CaseAnalyzerFormState(
            expandAInit = expandA.value,
            expandBInit = expandB.value,
            expandCInit = expandC.value,
            expandDInit = expandD.value,
            expandEInit = expandE.value,
            expandedLabGroups = expandedLabGroups
        )
    }
    LaunchedEffect(state.expandA) { expandA.value = state.expandA }
    LaunchedEffect(state.expandB) { expandB.value = state.expandB }
    LaunchedEffect(state.expandC) { expandC.value = state.expandC }
    LaunchedEffect(state.expandD) { expandD.value = state.expandD }
    LaunchedEffect(state.expandE) { expandE.value = state.expandE }
    return state
}

/**
 * Resolves the inline "Bedside Therapeutics & Renal Adjustment" payload for the current case.
 *
 * This MUST be a @Composable function: `LazyListScope.caseAnalyzerTabItems` is not a composable
 * scope, so the `remember`/`LaunchedEffect` that drive the lookup live here and the resolved value
 * is passed into the list builder as a plain parameter.
 *
 * CrCl is derived exactly the way the report pipeline derives it (parsed age + serum creatinine,
 * ideal body weight, Cockcroft-Gault), so the inline card can never band against a different value
 * than the report body quotes.
 */
@Composable
internal fun rememberBedsideTherapeutics(
    context: Context,
    caseInput: ClinicalCaseInput,
    analysis: ClinicalCaseAnalysisResult?,
    isArabic: Boolean
): com.example.domain.clinical.model.BedsideTherapeutics? {
    val engine = remember(context) {
        com.example.core.clinical.ClinicalGraphRuntimeEngine.getInstance(
            com.example.core.storage.ExtendedVaultLoader.getInstance(context.applicationContext)
        )
    }
    val state = remember { mutableStateOf<com.example.domain.clinical.model.BedsideTherapeutics?>(null) }

    // BATCH 4 — paediatric branch. Below 18 y Cockcroft-Gault is undefined, so the bedside
    // Schwartz (2009) equation is used with the patient's measured height, or with the age-based
    // estimate when the height field was left blank (the card states which one fired).
    val renal = remember(analysis, caseInput) {
        runCatching {
            val ageYears = caseInput.fractionalAgeYears
            val scr = caseInput.labCreatinineMgDl.trim().replace(',', '.').toDoubleOrNull()
            if (ageYears != null && ageYears > 0.0 && ageYears <= 130.0 && scr != null && scr > 0.0) {
                val isFemale = caseInput.sex == PatientSex.FEMALE
                val weights = com.example.domain.dosage.ClinicalDosageEngine.calculateClinicalBodyWeights(
                    heightCm = caseInput.measuredHeightCm ?: if (isFemale) 162.0 else 172.0,
                    actualWeightKg = if (isFemale) 65.0 else 72.0,
                    isFemale = isFemale
                )
                val ibw = if (weights.isValid) weights.idealBodyWeightKg else if (isFemale) 65.0 else 72.0
                com.example.domain.clinical.model.PediatricRenalDosing.resolveRenalClearance(
                    ageYears = ageYears,
                    heightCm = caseInput.measuredHeightCm,
                    serumCreatinineMgDl = scr,
                    isFemale = isFemale,
                    adultWeightKg = ibw
                ).takeIf { it.isValid }
            } else null
        }.getOrNull()
    }
    val crCl = renal?.crClMlPerMin
    val isPedsRenal = renal?.let { it.isPediatric } ?: false

    LaunchedEffect(analysis?.identifiedTopic, crCl, isArabic, isPedsRenal) {
        val topic = analysis?.identifiedTopic
            ?.substringBefore(" — ")
            ?.substringBefore("(")
            ?.trim()
        state.value = if (analysis == null || topic.isNullOrBlank()) {
            null
        } else {
            engine.bedsideTherapeuticsForTopic(topic, crCl, isArabic, isPedsRenal)
        }
    }
    return state.value
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.caseAnalyzerTabItems(
    strings: AppStrings,
    context: Context,
    formState: CaseAnalyzerFormState,
    caseInput: ClinicalCaseInput,
    safetyScreen: SafetyScreenResult,
    caseAnalysisState: UiState<ClinicalCaseAnalysisResult>?,
    caseSaveError: String?,
    supportingStudies: List<ResearchArticle>,
    libraryItems: List<LibraryItem>,
    onUpdateCaseInput: ((ClinicalCaseInput) -> ClinicalCaseInput) -> Unit,
    onClearCaseInput: () -> Unit,
    onClearCaseSaveError: () -> Unit,
    onAnalyzeCase: () -> Unit,
    onExportReportPdf: () -> Unit,
    onPrintReportPdf: () -> Unit,
    onOpenDifferentialTab: () -> Unit,
    /** EMERGENCY INTEGRATION: opens the evidence explorer filtered on the REAL identified topic. */
    onExploreCaseReferences: (String) -> Unit = {},
    /** Opens the Guidelines registry filtered on the case topic (e.g. Infectious Diseases / malaria). */
    onOpenCaseGuidelines: (String) -> Unit = {},
    /** BATCH 3: bedside drug cards already resolved + CrCl-banded by the host composable. */
    bedsideTherapeutics: com.example.domain.clinical.model.BedsideTherapeutics? = null,
    /**
     * PR-004: the camera reader. Hoisted in the hosting screen (the launchers must survive while the
     * system camera is open), passed down so the card can sit at the top of the laboratory section.
     * `null` keeps the tab usable from previews and tests that do not host activity results.
     */
    labScanController: LabScanController? = null,
    /**
     * PR-018 — the cloud vision capture buttons (lab table, ECG, radiology).
     *
     * Hoisted in the hosting screen for the same reason the on-device scanner is: the activity-result
     * launchers must stay registered while the system camera is on screen. `null` keeps previews and
     * tests that do not host activity results compiling and usable.
     */
    visionController: VisionCaptureController? = null,
    /**
     * PR-021 — the photograph that travels with *this* case (a radiograph, a lab sheet, a report).
     *
     * Distinct from [visionController]: that one reads an image and binds values into the form, while this
     * one is an attachment the case analyzer's own analysis is asked with. It is drawn inside the case input
     * area, next to the Analyze button, because the clinician must be able to see what is about to be sent.
     */
    attachedImageUri: Uri? = null,
    attachmentBusy: Boolean = false,
    attachmentNotice: String? = null,
    onCaptureCaseImage: () -> Unit = {},
    onPickCaseImage: () -> Unit = {},
    onClearCaseImage: () -> Unit = {},
    /** The sentence shown when the image pass fell back to the text analyzer, if it did. */
    visionNotice: String? = null,
    onDismissVisionNotice: () -> Unit = {},
    onOpenLabPhoto: (Uri) -> Unit = {},
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    dualTrackResult: DualTrackClinicalResult? = null,
    selectedCandidateId: String? = null,
    onSelectCandidate: (String) -> Unit = {},
    onOpenInDiagnosisExplorer: (String) -> Unit = {},
    onOpenGlobalGuidelines: (String) -> Unit = {}
) {
    val bookmarkedMap = libraryItems.associateBy { it.articleKey }
    val labCounts = caseInput.labGroupFilledCounts()
    val isAnalyzing = caseAnalysisState is UiState.Loading

    val canAnalyze = !isAnalyzing && caseInput.hasMeaningfulInput()
        // 1. Zero-PII Privacy Banner
        item(key = "case_privacy_banner") {
            val pendingCalcResults = ClinicalResultInsertionBridge.pendingResults.value
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Card(colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = HospitalIndigo)
                        Text(
                            text = strings.privacyNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = HospitalIndigo
                        )
                    }
                }
                if (pendingCalcResults.isNotEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = OpenAccessEmeraldBg)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (strings.isArabic)
                                    "نتائج حاسبات/مقاييس جاهزة للإدراج (${pendingCalcResults.size})"
                                else
                                    "Calculator/Scale results ready to insert (${pendingCalcResults.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = OpenAccessEmerald,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    val consumed = ClinicalResultInsertionBridge.consumeAll()
                                    if (consumed.isNotEmpty()) {
                                        val block = consumed.joinToString("\n") { "• $it" }
                                        onUpdateCaseInput { current ->
                                            val merged = if (current.physicalExamFindings.isBlank()) block else "${current.physicalExamFindings.trim()}\n$block"
                                            current.copy(physicalExamFindings = merged)
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("case_apply_inserted_calc_btn")
                            ) {
                                Text(if (strings.isArabic) "إدراج في الحالة" else "Insert into Case")
                            }
                        }
                    }
                }
            }
        }

        // 2. Fixed-key Real-time Clinical Safety Banner slot (never shifts section indices on first digit!)
        item(key = "case_safety_banner") {
            if (safetyScreen.overallLevel != SafetyAlertLevel.NORMAL) {
                val bg = if (safetyScreen.overallLevel == SafetyAlertLevel.URGENT) UrgentCrimsonBg else PreprintAmberBg
                val fg = if (safetyScreen.overallLevel == SafetyAlertLevel.URGENT) UrgentCrimson else PreprintAmber
                Card(colors = CardDefaults.cardColors(containerColor = bg)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = fg)
                            Text(
                                text = strings.urgentSafetyTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = fg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(text = strings.urgentSafetyAdvice, style = MaterialTheme.typography.bodySmall, color = fg)
                        safetyScreen.flags.forEach { flag ->
                            Text(
                                text = "• ${flag.parameter} (${flag.observedValue}): ${flag.clinicalConcern}",
                                style = MaterialTheme.typography.labelMedium,
                                color = fg
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(0.dp))
            }
        }

        // 3. Fixed-key Non-blocking Plausibility Warning slot
        item(key = "case_plausibility_banner") {
            if (safetyScreen.plausibilityWarnings.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.testTag("case_plausibility_warnings")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (strings.isArabic) "تنبيه غير مانع للتحقق من القيم المدخلة" else "Non-Blocking Input Plausibility Check",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        safetyScreen.plausibilityWarnings.forEach { warn ->
                            Text(
                                text = "• $warn",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(0.dp))
            }
        }

        // Section A: Basic Patient Info (Optional, De-identified)
        item(key = "case_section_a") {
            CollapsibleCaseSection(
                title = if (strings.isArabic) "أ. المعلومات الأساسية للمريض (اختيارية ومجهولة الهوية)" else "A. Basic Patient Information (Optional, De-Identified)",
                expanded = formState.expandA,
                onToggle = { formState.expandA = !formState.expandA }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.ageYears,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(ageYears = v) } },
                        label = if (strings.isArabic) "العمر" else "Age",
                        unit = when (caseInput.ageUnit) {
                            com.example.domain.clinical.model.AgeUnit.YEARS -> if (strings.isArabic) "سنة" else "yrs"
                            com.example.domain.clinical.model.AgeUnit.MONTHS -> if (strings.isArabic) "شهر" else "mo"
                            com.example.domain.clinical.model.AgeUnit.DAYS -> if (strings.isArabic) "يوم" else "d"
                        },
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_age_input"
                    )
                    StableCaseField(
                        value = caseInput.demographicsNote,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(demographicsNote = v) } },
                        label = if (strings.isArabic) "سياق سريري ديموغرافي" else "Clinical Context",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1.3f)
                    )
                }

                // Sex selector (Not provided / Male / Female)
                Text(
                    text = if (strings.isArabic) "الجنس (اختياري)" else "Sex (Optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PatientSex.entries.forEach { sexOption ->
                        FilterChip(
                            selected = caseInput.sex == sexOption,
                            onClick = { onUpdateCaseInput { it.copy(sex = sexOption) } },
                            label = { Text(sexOption.label(strings.isArabic)) },
                            modifier = Modifier.testTag("case_sex_${sexOption.name.lowercase()}")
                        )
                    }
                }

                // Compound paediatric age selector: a neonate is entered in days, an infant in
                // months. The value is normalised to fractional years at one place
                // (ClinicalCaseInput.fractionalAgeYears) so no reader has to guess the unit.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        com.example.domain.clinical.model.AgeUnit.YEARS to (if (strings.isArabic) "سنوات" else "Years"),
                        com.example.domain.clinical.model.AgeUnit.MONTHS to (if (strings.isArabic) "أشهر" else "Months"),
                        com.example.domain.clinical.model.AgeUnit.DAYS to (if (strings.isArabic) "أيام" else "Days")
                    ).forEach { (unitOption, labelText) ->
                        FilterChip(
                            selected = caseInput.ageUnit == unitOption,
                            onClick = { onUpdateCaseInput { it.copy(ageUnit = unitOption) } },
                            label = { Text(labelText, maxLines = 1) },
                            modifier = Modifier.testTag("case_age_unit_${unitOption.name.lowercase()}")
                        )
                    }
                }

                StableCaseField(
                    value = caseInput.heightCm,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(heightCm = v) } },
                    label = if (strings.isArabic) {
                        "الطول (سم) — اختياري؛ يُقدَّر آلياً للأطفال دون 18 سنة"
                    } else {
                        "Height (cm) — optional; estimated automatically below 18 y"
                    },
                    unit = "cm",
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "case_height_input"
                )

                StableCaseField(
                    value = caseInput.chiefComplaint,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(chiefComplaint = v) } },
                    label = if (strings.isArabic) "الشكوى الرئيسية" else "Chief Complaint",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "case_chief_complaint"
                )
                StableCaseField(
                    value = caseInput.preliminaryDiagnosis,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(preliminaryDiagnosis = v) } },
                    label = if (strings.isArabic) "التشخيص / الانطباع المبدئي" else "Preliminary Diagnosis / Impression",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "case_prelim_dx"
                )
                StableCaseField(
                    value = caseInput.medicalHistory,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(medicalHistory = v) } },
                    label = if (strings.isArabic) "التاريخ المرضي" else "Medical History",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
                StableCaseField(
                    value = caseInput.comorbidities,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(comorbidities = v) } },
                    label = if (strings.isArabic) "الأمراض المصاحبة" else "Comorbidities",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
                StableCaseField(
                    value = caseInput.currentMedications,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(currentMedications = v) } },
                    label = if (strings.isArabic) "الأدوية الحالية" else "Current Medications",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "case_medications_input"
                )

                // Tri-State clinical screening fields (distinct Not provided / Not assessed / Negative)
                TriStateSelectorRow(
                    title = if (strings.isArabic) "حساسية الأدوية" else "Drug Allergies",
                    selected = caseInput.allergyStatus,
                    isArabic = strings.isArabic,
                    onSelect = { s -> onUpdateCaseInput { it.copy(allergyStatus = s) } }
                )
                TriStateSelectorRow(
                    title = if (strings.isArabic) "التدخين / التعرض الاستنشاقي" else "Smoking / Inhalational Exposure",
                    selected = caseInput.smokingStatus,
                    isArabic = strings.isArabic,
                    onSelect = { s -> onUpdateCaseInput { it.copy(smokingStatus = s) } }
                )
                TriStateSelectorRow(
                    title = if (strings.isArabic) "مضادات التخثر الحالية" else "Active Anticoagulation",
                    selected = caseInput.anticoagulationStatus,
                    isArabic = strings.isArabic,
                    onSelect = { s -> onUpdateCaseInput { it.copy(anticoagulationStatus = s) } }
                )
                TriStateSelectorRow(
                    title = if (strings.isArabic) "الحمل" else "Pregnancy Status",
                    selected = caseInput.pregnancyStatus,
                    isArabic = strings.isArabic,
                    onSelect = { s -> onUpdateCaseInput { it.copy(pregnancyStatus = s) } }
                )
            }
        }

        // Section B: Clinical Assessment & Vital Signs
        item(key = "case_section_b") {
            CollapsibleCaseSection(
                title = if (strings.isArabic) "ب. التقييم السريري والعلامات الحيوية" else "B. Clinical Assessment & Vital Signs",
                expanded = formState.expandB,
                onToggle = { formState.expandB = !formState.expandB }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.heartRateBpm,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(heartRateBpm = v) } },
                        label = "HR",
                        unit = "bpm",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_hr_input"
                    )
                    StableCaseField(
                        value = caseInput.respiratoryRateBpm,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(respiratoryRateBpm = v) } },
                        label = "RR",
                        unit = "/min",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.spo2Percent,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(spo2Percent = v) } },
                        label = "SpO2",
                        unit = "%",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_spo2_input"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.bloodPressureMmHg,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(bloodPressureMmHg = v) } },
                        label = "BP",
                        unit = "mmHg",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.mapMmHg,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(mapMmHg = v) } },
                        label = "MAP",
                        unit = "mmHg",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_map_input"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.temperatureCelsius,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(temperatureCelsius = v) } },
                        label = "Temp",
                        unit = "°C",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_temp_input"
                    )
                    StableCaseField(
                        value = caseInput.gcsScore,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(gcsScore = v) } },
                        label = "GCS (3–15)",
                        unit = "/15",
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f),
                        testTag = "case_gcs_input"
                    )
                }
                StableCaseField(
                    value = caseInput.consciousnessLevel,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(consciousnessLevel = v) } },
                    label = if (strings.isArabic) "مستوى الوعي / AVPU" else "Consciousness / Neuro Note (AVPU)",
                    imeAction = ImeAction.Next,
                    modifier = Modifier.fillMaxWidth()
                )
                StableCaseField(
                    value = caseInput.physicalExamFindings,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(physicalExamFindings = v) } },
                    label = if (strings.isArabic) "نتائج الفحص السريري" else "Physical Examination Findings",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Section C: Respiratory, ABG & Ventilator Assessment
        item(key = "case_section_c") {
            CollapsibleCaseSection(
                title = if (strings.isArabic) "ج. التقييم التنفسي وغازات الدم الشرياني (ABG)" else "C. Respiratory, ABG & Ventilator Assessment",
                expanded = formState.expandC,
                onToggle = { formState.expandC = !formState.expandC }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.abgPh,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(abgPh = v) } },
                        label = "pH",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.paco2MmHg,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(paco2MmHg = v) } },
                        label = "PaCO2",
                        unit = "mmHg",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.pao2MmHg,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(pao2MmHg = v) } },
                        label = "PaO2",
                        unit = "mmHg",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.hco3MeqL,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(hco3MeqL = v) } },
                        label = "HCO3-",
                        unit = "mEq/L",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.sao2Percent,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(sao2Percent = v) } },
                        label = "SaO2",
                        unit = "%",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.lactateMmolL,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(lactateMmolL = v) } },
                        label = "Lactate",
                        unit = "mmol/L",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.fio2Fraction,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(fio2Fraction = v) } },
                        label = "FiO2",
                        unit = "0.21–1.0",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.peepCmH2o,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(peepCmH2o = v) } },
                        label = "PEEP",
                        unit = "cmH2O",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.tidalVolumeMl,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(tidalVolumeMl = v) } },
                        label = "Vt",
                        unit = "mL",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StableCaseField(
                        value = caseInput.ventilatorMode,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(ventilatorMode = v) } },
                        label = if (strings.isArabic) "نمط التنفس" else "Vent Mode",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                    StableCaseField(
                        value = caseInput.airwayStatus,
                        onValueChange = { v -> onUpdateCaseInput { it.copy(airwayStatus = v) } },
                        label = if (strings.isArabic) "مجرى الهواء" else "Airway Status",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.weight(1f)
                    )
                }
                StableCaseField(
                    value = caseInput.oxygenDeliveryMethod,
                    onValueChange = { v -> onUpdateCaseInput { it.copy(oxygenDeliveryMethod = v) } },
                    label = if (strings.isArabic) "وسيلة توصيل الأكسجين (HFNC, NIV, ETT...)" else "Oxygen Delivery Method (NC, Mask, HFNC, NIV, ETT)",
                    imeAction = ImeAction.Done,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Section D: Laboratory Investigations — 9 Collapsible Groups (collapsed by default)
        item(key = "case_section_d") {
            val totalFilledLabs = labCounts.values.sum()
            CollapsibleCaseSection(
                title = if (strings.isArabic) {
                    "د. الفحوصات المخبرية (9 مجموعات${if (totalFilledLabs > 0) " • $totalFilledLabs مدخل" else ""})"
                } else {
                    "D. Laboratory Investigations (9 Groups${if (totalFilledLabs > 0) " • $totalFilledLabs filled" else ""})"
                },
                expanded = formState.expandD,
                onToggle = { formState.expandD = !formState.expandD }
            ) {
                // PR-018 — the cloud table reader is the PRIMARY path: it reads the multi-column sheets
                // the on-device regex cannot (see VisionReadingParser). The on-device card below stays as
                // the offline fallback, so a ward with no signal keeps a way to scan at all.
                visionController?.let { controller ->
                    VisionLabTableCard(controller = controller, isArabic = strings.isArabic)
                    VisionProgressLine(controller = controller, isArabic = strings.isArabic)
                }

                // PR-004 (deprecated as the primary path by PR-018) — the on-device camera reader:
                // photograph the report, review the proposals, then apply. It never writes without a tick.
                labScanController?.let { controller ->
                    LabScanReaderCard(
                        controller = controller,
                        caseInput = caseInput,
                        isArabic = strings.isArabic,
                        onApply = { result, accepted ->
                            onUpdateCaseInput { current ->
                                LabScanBinding.apply(current, result, accepted)
                            }
                            // Open the groups that just received a value, so the clinician sees where
                            // each number landed instead of hunting through nine collapsed accordions.
                            formState.expandD = true
                            result.proposals.forEach { proposal ->
                                proposal.field.panel.labGroupKey()?.let { group ->
                                    formState.expandedLabGroups[group] = true
                                }
                            }
                        },
                        onViewPhoto = onOpenLabPhoto
                    )
                }

                // 1. CBC
                LabGroupAccordion(
                    title = if (strings.isArabic) "1. صورة الدم الكاملة (CBC)" else "1. Complete Blood Count (CBC)",
                    filledCount = labCounts[LabGroupKey.CBC] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.CBC] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.CBC] = !(formState.expandedLabGroups[LabGroupKey.CBC] ?: false) },
                    testTag = "lab_group_cbc"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labHbGdL, { v -> onUpdateCaseInput { it.copy(labHbGdL = v) } }, "Hb", unit = "g/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labHematocritPct, { v -> onUpdateCaseInput { it.copy(labHematocritPct = v) } }, "Hct", unit = "%", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labWbcKUl, { v -> onUpdateCaseInput { it.copy(labWbcKUl = v) } }, "WBC", unit = "x10³/µL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labPlateletsKUl, { v -> onUpdateCaseInput { it.copy(labPlateletsKUl = v) } }, "Platelets", unit = "x10³/µL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    StableCaseField(caseInput.cbc, { v -> onUpdateCaseInput { it.copy(cbc = v) } }, if (strings.isArabic) "ملاحظة CBC" else "CBC Additional Note", singleLine = false, modifier = Modifier.fillMaxWidth())
                }

                // 2. Electrolytes
                LabGroupAccordion(
                    title = if (strings.isArabic) "2. الشوارد والأملاح (Electrolytes)" else "2. Electrolytes",
                    filledCount = labCounts[LabGroupKey.ELECTROLYTES] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.ELECTROLYTES] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.ELECTROLYTES] = !(formState.expandedLabGroups[LabGroupKey.ELECTROLYTES] ?: false) },
                    testTag = "lab_group_electrolytes"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labSodiumMeqL, { v -> onUpdateCaseInput { it.copy(labSodiumMeqL = v) } }, "Na+", unit = "mEq/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labPotassiumMeqL, { v -> onUpdateCaseInput { it.copy(labPotassiumMeqL = v) } }, "K+", unit = "mEq/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labChlorideMeqL, { v -> onUpdateCaseInput { it.copy(labChlorideMeqL = v) } }, "Cl-", unit = "mEq/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labCalciumMgDl, { v -> onUpdateCaseInput { it.copy(labCalciumMgDl = v) } }, "Ca", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labIonizedCalciumMmolL, { v -> onUpdateCaseInput { it.copy(labIonizedCalciumMmolL = v) } }, "iCa2+", unit = "mmol/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labMagnesiumMgDl, { v -> onUpdateCaseInput { it.copy(labMagnesiumMgDl = v) } }, "Mg2+", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labPhosphateMgDl, { v -> onUpdateCaseInput { it.copy(labPhosphateMgDl = v) } }, "Phosphate", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    StableCaseField(caseInput.electrolytes, { v -> onUpdateCaseInput { it.copy(electrolytes = v) } }, if (strings.isArabic) "ملاحظة الشوارد" else "Electrolytes Note", singleLine = false, modifier = Modifier.fillMaxWidth())
                }

                // 3. Renal Function
                LabGroupAccordion(
                    title = if (strings.isArabic) "3. وظائف الكلى (Renal Function)" else "3. Renal Function",
                    filledCount = labCounts[LabGroupKey.RENAL] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.RENAL] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.RENAL] = !(formState.expandedLabGroups[LabGroupKey.RENAL] ?: false) },
                    testTag = "lab_group_renal"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labCreatinineMgDl, { v -> onUpdateCaseInput { it.copy(labCreatinineMgDl = v) } }, "Creatinine", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labBunMgDl, { v -> onUpdateCaseInput { it.copy(labBunMgDl = v) } }, "BUN", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    StableCaseField(caseInput.renalFunction, { v -> onUpdateCaseInput { it.copy(renalFunction = v) } }, if (strings.isArabic) "ملاحظة وظائف الكلى" else "Renal Additional Note", singleLine = false, modifier = Modifier.fillMaxWidth())
                }

                // 4. Liver Function
                LabGroupAccordion(
                    title = if (strings.isArabic) "4. وظائف الكبد (Liver Panel)" else "4. Liver Function",
                    filledCount = labCounts[LabGroupKey.LIVER] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.LIVER] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.LIVER] = !(formState.expandedLabGroups[LabGroupKey.LIVER] ?: false) },
                    testTag = "lab_group_liver"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labAltUL, { v -> onUpdateCaseInput { it.copy(labAltUL = v) } }, "ALT", unit = "U/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labAstUL, { v -> onUpdateCaseInput { it.copy(labAstUL = v) } }, "AST", unit = "U/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labAlpUL, { v -> onUpdateCaseInput { it.copy(labAlpUL = v) } }, "ALP", unit = "U/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labBilirubinMgDl, { v -> onUpdateCaseInput { it.copy(labBilirubinMgDl = v) } }, "Total Bili", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labAlbuminGDl, { v -> onUpdateCaseInput { it.copy(labAlbuminGDl = v) } }, "Albumin", unit = "g/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    StableCaseField(caseInput.liverFunction, { v -> onUpdateCaseInput { it.copy(liverFunction = v) } }, if (strings.isArabic) "ملاحظة وظائف الكبد" else "Liver Note", singleLine = false, modifier = Modifier.fillMaxWidth())
                }

                // 5. Inflammatory & Infection
                LabGroupAccordion(
                    title = if (strings.isArabic) "5. مؤشرات الالتهاب والعدوى" else "5. Inflammatory & Infection Markers",
                    filledCount = labCounts[LabGroupKey.INFLAMMATORY] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.INFLAMMATORY] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.INFLAMMATORY] = !(formState.expandedLabGroups[LabGroupKey.INFLAMMATORY] ?: false) },
                    testTag = "lab_group_inflammatory"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labCrpMgL, { v -> onUpdateCaseInput { it.copy(labCrpMgL = v) } }, "CRP", unit = "mg/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labProcalcitoninNgMl, { v -> onUpdateCaseInput { it.copy(labProcalcitoninNgMl = v) } }, "PCT", unit = "ng/mL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labEsrMmHr, { v -> onUpdateCaseInput { it.copy(labEsrMmHr = v) } }, "ESR", unit = "mm/hr", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labFerritinNgMl, { v -> onUpdateCaseInput { it.copy(labFerritinNgMl = v) } }, "Ferritin", unit = "ng/mL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    StableCaseField(caseInput.inflammatoryMarkers, { v -> onUpdateCaseInput { it.copy(inflammatoryMarkers = v) } }, if (strings.isArabic) "ملاحظة الالتهاب" else "Inflammatory Note", singleLine = false, modifier = Modifier.fillMaxWidth())
                }

                // 6. Coagulation
                LabGroupAccordion(
                    title = if (strings.isArabic) "6. اختبارات التخثر (Coagulation)" else "6. Coagulation Profile",
                    filledCount = labCounts[LabGroupKey.COAGULATION] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.COAGULATION] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.COAGULATION] = !(formState.expandedLabGroups[LabGroupKey.COAGULATION] ?: false) },
                    testTag = "lab_group_coagulation"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labPtSec, { v -> onUpdateCaseInput { it.copy(labPtSec = v) } }, "PT", unit = "sec", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labInr, { v -> onUpdateCaseInput { it.copy(labInr = v) } }, "INR", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labApttSec, { v -> onUpdateCaseInput { it.copy(labApttSec = v) } }, "aPTT", unit = "sec", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labDdimerMgL, { v -> onUpdateCaseInput { it.copy(labDdimerMgL = v) } }, "D-dimer", unit = "mg/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                }

                // 7. Cardiac Biomarkers
                LabGroupAccordion(
                    title = if (strings.isArabic) "7. المؤشرات القلبية (Cardiac)" else "7. Cardiac Biomarkers",
                    filledCount = labCounts[LabGroupKey.CARDIAC] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.CARDIAC] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.CARDIAC] = !(formState.expandedLabGroups[LabGroupKey.CARDIAC] ?: false) },
                    testTag = "lab_group_cardiac"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labTroponinNgL, { v -> onUpdateCaseInput { it.copy(labTroponinNgL = v) } }, "Troponin", unit = "ng/L", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labBnpPgMl, { v -> onUpdateCaseInput { it.copy(labBnpPgMl = v) } }, "BNP / NT-proBNP", unit = "pg/mL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                }

                // 8. Metabolic / Glucose
                LabGroupAccordion(
                    title = if (strings.isArabic) "8. الأيض والجلوكوز (Metabolic)" else "8. Metabolic & Glucose",
                    filledCount = labCounts[LabGroupKey.METABOLIC] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.METABOLIC] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.METABOLIC] = !(formState.expandedLabGroups[LabGroupKey.METABOLIC] ?: false) },
                    testTag = "lab_group_metabolic"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StableCaseField(caseInput.labGlucoseMgDl, { v -> onUpdateCaseInput { it.copy(labGlucoseMgDl = v) } }, "Glucose", unit = "mg/dL", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                        StableCaseField(caseInput.labHba1cPct, { v -> onUpdateCaseInput { it.copy(labHba1cPct = v) } }, "HbA1c", unit = "%", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    }
                }

                // 9. Microbiology & Other
                LabGroupAccordion(
                    title = if (strings.isArabic) "9. الميكروبيولوجيا والزرع وفحوصات أخرى" else "9. Microbiology, Cultures & Other Labs",
                    filledCount = labCounts[LabGroupKey.MICROBIOLOGY] ?: 0,
                    expanded = formState.expandedLabGroups[LabGroupKey.MICROBIOLOGY] == true,
                    onToggle = { formState.expandedLabGroups[LabGroupKey.MICROBIOLOGY] = !(formState.expandedLabGroups[LabGroupKey.MICROBIOLOGY] ?: false) },
                    testTag = "lab_group_microbiology"
                ) {
                    StableCaseField(caseInput.labBloodCulture, { v -> onUpdateCaseInput { it.copy(labBloodCulture = v) } }, if (strings.isArabic) "زرع الدم" else "Blood Culture", singleLine = false, modifier = Modifier.fillMaxWidth())
                    StableCaseField(caseInput.labSputumCulture, { v -> onUpdateCaseInput { it.copy(labSputumCulture = v) } }, if (strings.isArabic) "زرع البلغم / التنفسي" else "Respiratory / Sputum Culture", singleLine = false, modifier = Modifier.fillMaxWidth())
                    StableCaseField(caseInput.labUrineCulture, { v -> onUpdateCaseInput { it.copy(labUrineCulture = v) } }, if (strings.isArabic) "زرع البول" else "Urine Culture", singleLine = false, modifier = Modifier.fillMaxWidth())
                    StableCaseField(caseInput.microbiology, { v -> onUpdateCaseInput { it.copy(microbiology = v) } }, if (strings.isArabic) "ملاحظات الميكروبيولوجيا" else "Microbiology Summary", singleLine = false, modifier = Modifier.fillMaxWidth())
                    StableCaseField(caseInput.otherLabs, { v -> onUpdateCaseInput { it.copy(otherLabs = v) } }, if (strings.isArabic) "فحوصات أخرى" else "Other Laboratory Investigations", singleLine = false, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Section E: Imaging & Additional Info
        item(key = "case_section_e") {
            CollapsibleCaseSection(
                title = if (strings.isArabic) "هـ. الأشعة والتقارير الإضافية" else "E. Imaging & Additional Information",
                expanded = formState.expandE,
                onToggle = { formState.expandE = !formState.expandE }
            ) {
                // PR-018 — two dedicated capture actions, as ordered: a 12-lead ECG and a radiology
                // report. Each has its own prompt and its own parser; the reading is appended to the
                // case's additional-information field (and to the modality field when it is empty).
                visionController?.let { controller ->
                    VisionImagingActions(controller = controller, isArabic = strings.isArabic)
                    VisionProgressLine(controller = controller, isArabic = strings.isArabic)
                }
                StableCaseField(caseInput.chestXray, { v -> onUpdateCaseInput { it.copy(chestXray = v) } }, if (strings.isArabic) "الأشعة السينية للصدر (CXR)" else "Chest X-ray Findings", singleLine = false, modifier = Modifier.fillMaxWidth())
                StableCaseField(caseInput.ctFindings, { v -> onUpdateCaseInput { it.copy(ctFindings = v) } }, if (strings.isArabic) "نتائج الأشعة المقطعية (CT)" else "CT Findings", singleLine = false, modifier = Modifier.fillMaxWidth())
                StableCaseField(caseInput.ultrasoundFindings, { v -> onUpdateCaseInput { it.copy(ultrasoundFindings = v) } }, if (strings.isArabic) "الموجات فوق الصوتية (US)" else "Lung / Clinical Ultrasound", singleLine = false, modifier = Modifier.fillMaxWidth())
                StableCaseField(caseInput.echoFindings, { v -> onUpdateCaseInput { it.copy(echoFindings = v) } }, if (strings.isArabic) "تخطيط صدى القلب (Echo)" else "Echocardiogram Findings", singleLine = false, modifier = Modifier.fillMaxWidth())
                StableCaseField(caseInput.otherReports, { v -> onUpdateCaseInput { it.copy(otherReports = v) } }, if (strings.isArabic) "تقارير إضافية" else "Other Reports", singleLine = false, imeAction = ImeAction.Done, modifier = Modifier.fillMaxWidth())
            }
        }

        // PR-021 — the photograph, inline, immediately above the button that sends it.
        item(key = "case_attachment") {
            CaseAttachmentCard(
                uri = attachedImageUri,
                busy = attachmentBusy || isAnalyzing,
                isArabic = strings.isArabic,
                onCapture = onCaptureCaseImage,
                onPick = onPickCaseImage,
                onRemove = onClearCaseImage,
                notice = attachmentNotice
            )
        }

        // Analyze & Clear Buttons
        item(key = "case_actions_row") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onAnalyzeCase,
                    enabled = canAnalyze,
                    modifier = Modifier.weight(1f).testTag("case_analyze_btn")
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (strings.isArabic) "جاري التحليل..." else "Analyzing...")
                    } else {
                        Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        // The label says what will happen: with a photograph, the image is read too.
                        Text(
                            when {
                                strings.isArabic && attachedImageUri != null -> "تحليل الحالة + الصورة"
                                strings.isArabic -> "تحليل الحالة علمياً"
                                attachedImageUri != null -> "Analyze Case + Image"
                                else -> "Analyze Case"
                            }
                        )
                    }
                }
                OutlinedButton(
                    onClick = onClearCaseInput,
                    enabled = !isAnalyzing,
                    modifier = Modifier.testTag("case_clear_btn")
                ) {
                    Text(if (strings.isArabic) "مسح" else "Clear")
                }
            }
        }

        // PR-021 — the image pass's notice, in place: the analysis still ran, from the case sheet.
        item(key = "case_vision_notice") {
            if (!visionNotice.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.testTag("case_vision_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = visionNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissVisionNotice) {
                            Text(if (strings.isArabic) "إغلاق" else "Dismiss")
                        }
                    }
                }
            }
        }

        // Save Error Banner (explicitly surfaces Firestore save failures without clearing AI output)
        item(key = "case_save_error") {
            if (!caseSaveError.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.testTag("case_save_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = caseSaveError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearCaseSaveError) {
                            Text(if (strings.isArabic) "إغلاق" else "Dismiss")
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(0.dp))
            }
        }

        // Dual-Track Clinical Reasoning Interactive Module (Track 1 + Track 2)
        item(key = "case_dual_track_reasoning") {
            if (dualTrackResult != null) {
                DualTrackClinicalSection(
                    strings = strings,
                    result = dualTrackResult,
                    selectedCandidateId = selectedCandidateId,
                    onSelectCandidate = onSelectCandidate,
                    onOpenInDiagnosisExplorer = onOpenInDiagnosisExplorer,
                    onOpenGlobalGuidelines = onOpenGlobalGuidelines
                )
            } else {
                Spacer(modifier = Modifier.height(0.dp))
            }
        }

        // Case Analysis Result
        when (caseAnalysisState) {
            null -> Unit
            is UiState.Loading -> {
                item(key = "case_result_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item(key = "case_result_error") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.testTag("case_analysis_error_card")
                    ) {
                        Text(
                            text = caseAnalysisState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                val res = caseAnalysisState.data
                item(key = "case_result_success") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (res.isCached) {
                                com.example.core.i18n.CachedContentBanner(
                                    isArabic = strings.isArabic,
                                    lastUpdated = res.cachedAtLabel,
                                    onRetry = onAnalyzeCase,
                                    testTag = "case_cached_fallback_banner"
                                )
                            }
                            Text(
                                text = res.identifiedTopic,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                softWrap = true
                            )
                            if (res.providerLabel.isNotBlank()) {
                                Text(
                                    text = if (strings.isArabic) "تم التحليل عبر: ${res.providerLabel}" else "Generated by: ${res.providerLabel}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = ClinicalMonoFamily,
                                        textDirection = TextDirection.Content
                                    ),
                                    color = MaterialTheme.colorScheme.secondary,
                                    softWrap = true,
                                    modifier = Modifier.testTag("case_provider_attribution")
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onExportReportPdf,
                                    modifier = Modifier.weight(1f).testTag("case_export_pdf_btn")
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (strings.isArabic) "تصدير PDF" else "Export PDF")
                                }
                                OutlinedButton(
                                    onClick = onPrintReportPdf,
                                    modifier = Modifier.testTag("case_print_pdf_btn")
                                ) {
                                    Icon(Icons.Filled.Print, contentDescription = if (strings.isArabic) "طباعة التقرير" else "Print Report", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (strings.isArabic) "طباعة" else "Print")
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenDifferentialTab,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "التشخيص التفريقي (${res.differentialDiagnoses.size})" else "Differential Diagnoses (${res.differentialDiagnoses.size})")
                            }
                            // The identified topic (e.g. "Malaria") — never the raw complaint text —
                            // is what drives the evidence search and the guideline deep link.
                            val caseTopic = res.identifiedTopic
                                .substringBefore(" — ")
                                .substringBefore("(")
                                .trim()
                            OutlinedButton(
                                onClick = { onExploreCaseReferences(caseTopic) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("case_explore_references_btn")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (strings.isArabic) "🔍 استكشاف المراجع والأبحاث للحالة"
                                    else "🔍 Explore References & Research for This Case"
                                )
                            }
                            OutlinedButton(
                                onClick = { onOpenCaseGuidelines(caseTopic) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("case_open_guidelines_btn")
                            ) {
                                Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (strings.isArabic) "فتح الإرشادات والبروتوكولات المطابقة"
                                    else "Open Matching Guidelines & Protocols"
                                )
                            }
                            ReportSectionBlock(
                                title = if (strings.isArabic) "ملخص البيانات المتوفرة" else "Available Clinical Data Summary",
                                body = res.availableInformationSummary
                            )
                            ReportSectionBlock(
                                title = if (strings.isArabic) "الدليل الطبي الراسخ" else "Established Medical Evidence",
                                body = res.establishedMedicalEvidence
                            )
                            // Ranked reasoning: why each diagnosis sits where it does. Rendered above
                            // the detail blocks because the order is the clinical judgement.
                            if (res.rankedDifferentialRationale.isNotEmpty()) {
                                ReportSectionBlock(
                                    title = if (strings.isArabic) "لماذا هذا الترتيب التشخيصي" else "Why the Differential Is Ranked This Way",
                                    body = res.rankedDifferentialRationale.joinToString("\n") { "• $it" },
                                    modifier = Modifier.testTag("case_ranked_rationale")
                                )
                            }
                            // Reference doses, attributed. Worded as reference doses with the renal caveat
                            // and monitoring beside them, never as an order for this patient.
                            if (res.protocolDoses.isNotEmpty()) {
                                ReportSectionBlock(
                                    title = if (strings.isArabic) {
                                        "الجرعات المرجعية المعتمدة (هاريسون / سجل الأدوية) — للمراجعة لا كأمر علاجي"
                                    } else {
                                        "Approved Reference Doses (Harrison's / hospital formulary) — for review, not an order"
                                    },
                                    body = res.protocolDoses.joinToString("\n") { it.render(strings.isArabic) },
                                    modifier = Modifier.testTag("case_protocol_doses")
                                )
                            }
                            // BATCH 3: actionable emergency drugs + renal adjustment, directly below
                            // the evidence so the prescriber does not have to leave the report.
                            bedsideTherapeutics?.let { bedside ->
                                BedsideTherapeuticsCard(
                                    therapeutics = bedside,
                                    isArabic = strings.isArabic,
                                    modifier = Modifier.testTag("case_bedside_section")
                                )
                            }
                            ReportSectionBlock(
                                title = if (strings.isArabic) "ملخص الإرشادات المنشورة" else "Published Guidelines Summary",
                                body = res.publishedGuidelinesSummary
                            )
                            ReportSectionBlock(
                                title = if (strings.isArabic) "نتائج الأبحاث الحديثة" else "Recent Research Findings",
                                body = res.researchFindingsSummary
                            )
                            Card(colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (strings.isArabic) "التفسير التعليمي المدعوم بالذكاء الاصطناعي" else "AI-Assisted Educational Interpretation (Distinct from Published Guidelines)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = HospitalIndigo,
                                        fontWeight = FontWeight.Bold,
                                        softWrap = true
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = res.aiEducationalInterpretation,
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        color = HospitalIndigo,
                                        softWrap = true
                                    )
                                }
                            }
                            if (res.missingInformation.isNotEmpty()) {
                                Text(
                                    text = if (strings.isArabic) "البيانات السريرية المفقودة" else "Missing Clinical Information Detector",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                res.missingInformation.forEach { miss ->
                                    val (bg, fg) = when (miss.priority) {
                                        MissingPriority.ESSENTIAL -> UrgentCrimsonBg to UrgentCrimson
                                        MissingPriority.IMPORTANT -> PreprintAmberBg to PreprintAmber
                                        MissingPriority.OPTIONAL -> OpenAccessEmeraldBg to OpenAccessEmerald
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StatusPill(miss.priority.name, bg, fg)
                                        Text(
                                            text = "${miss.fieldName}: ${miss.whyItMatters}",
                                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                            modifier = Modifier.weight(1f),
                                            softWrap = true
                                        )
                                    }
                                }
                            }
                            if (res.traceableReferences.isNotEmpty()) {
                                Text(
                                    text = if (strings.isArabic) "المراجع العلمية الموثقة" else "Traceable Scientific References",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                res.traceableReferences.forEach { ref ->
                                    Text(
                                        text = "• $ref",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        softWrap = true
                                    )
                                }
                            }
                            // PR-022 — the live research links. Tappable, labelled by provenance, and
                            // drawn separately from the citation list so a reader can see which is a book
                            // and which is a link (or a generated live search) before they tap it.
                            if (res.liveResearchLinks.isNotEmpty()) {
                                val uriHandler = LocalUriHandler.current
                                Text(
                                    text = if (strings.isArabic) {
                                        "أبحاث حديثة وروابط حيّة موثّقة"
                                    } else {
                                        "Recent research and live verified links"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.testTag("case_live_research")
                                )
                                res.liveResearchLinks.forEach { link ->
                                    val isSearch = link.source.equals("search", ignoreCase = true)
                                    TextButton(
                                        onClick = { runCatching { uriHandler.openUri(link.url) } },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("case_live_research_link")
                                    ) {
                                        Text(
                                            text = "${if (isSearch) "🔎" else "🔗"} ${link.title}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                textDirection = TextDirection.Content
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                items(
                    items = supportingStudies.take(5),
                    key = { "case_study_${it.articleKey}" },
                    contentType = { "supporting_study_card" }
                ) { article ->
                    val lib = bookmarkedMap[article.articleKey]
                    ResearchArticleCard(
                        article = article,
                        isBookmarked = lib?.bookmarked == true,
                        onClick = { onOpenArticle(article) },
                        onToggleBookmark = { onToggleArticleBookmark(article, lib) },
                        onShare = { shareArticleText(context, article) }
                    )
                }
            }
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StableCaseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    testTag: String? = null
) {
    val focusManager = LocalFocusManager.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    var tfv by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    LaunchedEffect(value) {
        if (tfv.text != value) {
            tfv = TextFieldValue(text = value, selection = TextRange(value.length))
        }
    }

    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier

    OutlinedTextField(
        value = tfv,
        onValueChange = { nextTfv ->
            tfv = nextTfv
            if (nextTfv.text != value) {
                onValueChange(nextTfv.text)
            }
        },
        label = { Text(label) },
        suffix = unit?.let { u ->
            { Text(u, style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content)) }
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (singleLine) imeAction else ImeAction.Default
        ),
        keyboardActions = KeyboardActions(
            onNext = {
                if (!focusManager.moveFocus(FocusDirection.Down)) {
                    focusManager.moveFocus(FocusDirection.Next)
                }
            },
            onDone = { focusManager.clearFocus() }
        ),
        modifier = taggedModifier
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusEvent { focusState ->
                if (focusState.isFocused) {
                    scope.launch {
                        bringIntoViewRequester.bringIntoView()
                    }
                }
            }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriStateSelectorRow(
    title: String,
    selected: TriStateFinding,
    isArabic: Boolean,
    onSelect: (TriStateFinding) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TriStateFinding.entries.forEach { state ->
                FilterChip(
                    selected = selected == state,
                    onClick = { onSelect(state) },
                    label = { Text(state.label(isArabic)) }
                )
            }
        }
    }
}

@Composable
private fun LabGroupAccordion(
    title: String,
    filledCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (filledCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = filledCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (filledCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse group" else "Expand group"
                )
            }
            if (expanded) {
                content()
            }
        }
    }
}

/**
 * PR-004 — the reader reports in [LabPanel] terms (nine laboratory groups plus the blood gas), while
 * the form's accordions are keyed by [LabGroupKey]. This mapping is the only place the two meet;
 * blood gas has no laboratory accordion, so it maps to `null` and stays where it was typed.
 */
private fun LabPanel.labGroupKey(): LabGroupKey? = when (this) {
    LabPanel.CBC -> LabGroupKey.CBC
    LabPanel.ELECTROLYTES -> LabGroupKey.ELECTROLYTES
    LabPanel.RENAL -> LabGroupKey.RENAL
    LabPanel.LIVER -> LabGroupKey.LIVER
    LabPanel.INFLAMMATORY -> LabGroupKey.INFLAMMATORY
    LabPanel.COAGULATION -> LabGroupKey.COAGULATION
    LabPanel.CARDIAC -> LabGroupKey.CARDIAC
    LabPanel.METABOLIC -> LabGroupKey.METABOLIC
    LabPanel.ABG -> null
}
