package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.i18n.ReferenceClinicalStrings
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.clinical.model.ClinicalCalculatorModel
import com.example.ui.components.VaultCalculatorPanel
import com.example.data.repository.RespiratoryVaultRepository
import com.example.domain.calculators.CalculatorCategory
import com.example.domain.calculators.CalculatorDefinition
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.CalculatorHistoryEntry
import com.example.domain.calculators.CalculatorInputFieldSpec
import com.example.domain.calculators.CalculatorInputType
import com.example.domain.calculators.CalculatorSubGroup
import com.example.domain.calculators.ExtractedReferenceFormulaEntry
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.ReferenceCalculatorVault
import com.example.domain.calculators.RespiratoryVaultCategory
import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.calculators.UnitSystem
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.NoExtractImeContainer
import com.example.ui.components.StatusPill
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.drugs.DrugCenterScreen
import com.example.ui.nursing.NursingHubScreen
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorsScreen(
    unitSystemName: String,
    favoriteIds: Set<String>,
    history: List<CalculatorHistoryEntry>,
    onBack: () -> Unit,
    onSetUnitSystem: (UnitSystem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRecordHistory: (CalculatorHistoryEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isArabic = strings.isArabic
    val unitSystem = if (unitSystemName == UnitSystem.SI.name) UnitSystem.SI else UnitSystem.CONVENTIONAL

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf("ALL") }
    var selectedCalculatorId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedCalculatorId by rememberSaveable { mutableStateOf<String?>(null) }
    var showHistoryDialog by rememberSaveable { mutableStateOf(false) }
    var showNursingHub by rememberSaveable { mutableStateOf(false) }
    var showDrugCenter by rememberSaveable { mutableStateOf(false) }
    var extractedReferenceFormulas by remember {
        mutableStateOf<List<ExtractedReferenceFormulaEntry>>(emptyList())
    }
    var unifiedCatalog by remember {
        mutableStateOf(RespiratoryVaultRepository.buildUnifiedCatalog(emptyList()))
    }

    LaunchedEffect(Unit) {
        extractedReferenceFormulas = ReferenceCalculatorVault.loadFromAssetsOnIo(context)
        unifiedCatalog = RespiratoryVaultRepository.loadUnifiedCatalog(context)
    }

    // EXTENDED CLINICAL VAULTS ("Calculators & Pharmacology" tab): CURB-65, Wells DVT and
    // Cockcroft-Gault are served from assets/clinical_vaults/clinical_calculators_engine_vault.json.
    // Parsing runs on Dispatchers.IO inside the loader and is cached in memory by the process
    // singleton, so selecting the tab again is an O(1) read (zero UI hang).
    val vaultLoader = remember(context) { ExtendedVaultLoader.getInstance(context.applicationContext) }
    // null while the IO parse is still running, then the parsed list (never re-parsed).
    val vaultCalculatorsState = remember { mutableStateOf<List<ClinicalCalculatorModel>?>(null) }
    LaunchedEffect(vaultLoader) {
        vaultCalculatorsState.value = vaultLoader.getAllCalculators()
    }

    // Sprint 5 — bedside nursing & clinical scales index (59 curated external references).
    // Separate from the computed scales above: this list carries no scoring logic.
    val bedsideScalesState = remember {
        mutableStateOf<List<com.example.domain.clinical.model.BedsideScaleRef>>(emptyList())
    }
    LaunchedEffect(vaultLoader) {
        bedsideScalesState.value = vaultLoader.readBedsideScalesIndex()
    }

    // Batch 2 — unified emergency pharmacopeia + the headless 50-case self-test result.
    // Both run on Dispatchers.Default/IO inside the engine; the tab only renders the result.
    val graphEngine = remember(vaultLoader) {
        com.example.core.clinical.ClinicalGraphRuntimeEngine.getInstance(vaultLoader)
    }
    val pharmacopeiaState = remember {
        mutableStateOf<List<com.example.domain.clinical.model.EmergencyPharmacopeiaItem>?>(null)
    }
    val benchmarkState = remember {
        mutableStateOf<com.example.domain.clinical.model.BenchmarkTestResult?>(null)
    }
    LaunchedEffect(graphEngine) {
        pharmacopeiaState.value = graphEngine.allEmergencyDrugs()
        benchmarkState.value = graphEngine.runBenchmarkSelfTest()
    }

    if (showNursingHub) {
        NursingHubScreen(onBack = { showNursingHub = false })
        return
    }
    if (showDrugCenter) {
        DrugCenterScreen(onBack = { showDrugCenter = false })
        return
    }

    val activeItem = remember(selectedCalculatorId, unifiedCatalog) {
        selectedCalculatorId?.let { id ->
            unifiedCatalog.firstOrNull { it.definition.id == id }
        }
    }
    val activeCalculator = activeItem?.definition

    val filteredItems = remember(searchQuery, selectedFilter, favoriteIds, extractedReferenceFormulas, unifiedCatalog) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        unifiedCatalog.filter { item ->
            val calc = item.definition
            val matchesFilter = when {
                selectedFilter == "ALL" -> true
                selectedFilter == "FAVORITES" -> calc.id in favoriteIds
                // 4th curated tab: the Clinical Vault deck owns its own renderer, so the
                // registry-backed list must stay empty for it. (from the branch line)
                selectedFilter == "CLINICAL_VAULT" -> false
                selectedFilter == "REFERENCE_FORMULAS" -> ReferenceCalculatorVault.isReferenceFormulaCalculator(
                    calculatorId = calc.id,
                    entries = extractedReferenceFormulas
                )
                selectedFilter.startsWith("RESP_CAT_") -> {
                    val key = selectedFilter.removePrefix("RESP_CAT_")
                    item.respiratoryCategory?.key == key
                }
                else -> calc.category.name == selectedFilter
            }
            val matchesQuery = q.isBlank() ||
                calc.nameEn.lowercase(Locale.ROOT).contains(q) ||
                calc.nameAr.lowercase(Locale.ROOT).contains(q) ||
                calc.abbreviation.lowercase(Locale.ROOT).contains(q) ||
                calc.purposeEn.lowercase(Locale.ROOT).contains(q) ||
                calc.purposeAr.lowercase(Locale.ROOT).contains(q) ||
                calc.formulaEn.lowercase(Locale.ROOT).contains(q) ||
                calc.formulaAr.lowercase(Locale.ROOT).contains(q) ||
                item.clinicalImportanceAr.lowercase(Locale.ROOT).contains(q) ||
                item.outputUnit.lowercase(Locale.ROOT).contains(q) ||
                item.searchAliases.any { it.lowercase(Locale.ROOT).contains(q) } ||
                (item.respiratoryCategory?.titleAr?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (item.respiratoryCategory?.titleEn?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (calc.subGroup?.titleEn?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (calc.subGroup?.titleAr?.lowercase(Locale.ROOT)?.contains(q) == true)
            matchesFilter && matchesQuery
        }
    }

    val groupedCalculators = remember(filteredItems, selectedFilter) {
        if (selectedFilter.startsWith("RESP_CAT_")) {
            val respCat = RespiratoryVaultCategory.fromKey(selectedFilter.removePrefix("RESP_CAT_"))
            if (filteredItems.isEmpty() || respCat == null) {
                emptyList()
            } else {
                listOf((respCat.titleAr to respCat.titleEn) to filteredItems)
            }
        } else {
            CalculatorCategory.entries.mapNotNull { cat ->
                val items = filteredItems.filter { it.definition.category == cat }
                if (items.isEmpty()) null else (cat.titleAr to cat.titleEn) to items
            }
        }
    }
    val totalToolCount = unifiedCatalog.size

    NoExtractImeContainer {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets()
    ) {
        val isTabletWide = maxWidth >= 760.dp

        if (!isTabletWide && activeCalculator != null) {
            BackHandler { selectedCalculatorId = null }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (!isTabletWide && activeCalculator != null) {
                                    selectedCalculatorId = null
                                } else {
                                    onBack()
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("calculators_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (isArabic) "رجوع" else "Back"
                            )
                        }
                    },
                    title = {
                        Column {
                            val titleText = if (!isTabletWide && activeCalculator != null) {
                                if (isArabic) activeCalculator.nameAr else activeCalculator.nameEn
                            } else {
                                if (isArabic) "الحاسبات الطبية السريرية" else "Clinical Medical Calculators"
                            }
                            Text(
                                text = titleText,
                                style = if (!isTabletWide && activeCalculator != null) {
                                    MaterialTheme.typography.titleSmall
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isArabic) "$totalToolCount حاسبة علمية • تعمل بالكامل دون إنترنت"
                                else "$totalToolCount Evidence-Based Tools • 100% Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showHistoryDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("calculators_history_btn")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (history.isNotEmpty()) {
                                        Badge { Text(history.size.toString()) }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = if (isArabic) "سجل الحسابات" else "Calculation History"
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            if (isTabletWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    CalculatorCatalogPane(
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(),
                        strings = strings,
                        unitSystem = unitSystem,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        selectedFilter = selectedFilter,
                        onSelectFilter = { selectedFilter = it },
                        favoriteIds = favoriteIds,
                        totalCatalogCount = totalToolCount,
                        groupedCalculators = groupedCalculators,
                        extractedReferenceFormulas = extractedReferenceFormulas,
                        vaultCalculators = vaultCalculatorsState.value,
                        bedsideScales = bedsideScalesState.value,
                        pharmacopeia = pharmacopeiaState.value,
                        benchmarkResult = benchmarkState.value,
                        selectedCalculatorId = activeCalculator?.id,
                        expandedCalculatorId = null,
                        isTabletWide = true,
                        onSetUnitSystem = onSetUnitSystem,
                        onSelectCalculator = { selectedCalculatorId = it.id },
                        onToggleExpandCalculator = { selectedCalculatorId = it.id },
                        onToggleFavorite = onToggleFavorite,
                        onRecordHistory = onRecordHistory,
                        onOpenNursingHub = { showNursingHub = true },
                        onOpenDrugCenter = { showDrugCenter = true },
                        showFooterAtBottom = true
                    )
                    HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                    Box(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                    ) {
                        val shownItem = activeItem ?: filteredItems.firstOrNull() ?: unifiedCatalog.first()
                        val shownCalc = shownItem.definition
                        key(shownCalc.id) {
                            CalculatorWorkspacePane(
                                calculator = shownCalc,
                                unifiedItem = shownItem,
                                strings = strings,
                                unitSystem = unitSystem,
                                isFavorite = shownCalc.id in favoriteIds,
                                onSetUnitSystem = onSetUnitSystem,
                                onToggleFavorite = { onToggleFavorite(shownCalc.id) },
                                onRecordHistory = onRecordHistory,
                                showFooterAtBottom = false
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    if (activeCalculator == null) {
                        CalculatorCatalogPane(
                            modifier = Modifier.fillMaxSize(),
                            strings = strings,
                            unitSystem = unitSystem,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            selectedFilter = selectedFilter,
                            onSelectFilter = { selectedFilter = it },
                            favoriteIds = favoriteIds,
                            totalCatalogCount = totalToolCount,
                            groupedCalculators = groupedCalculators,
                            extractedReferenceFormulas = extractedReferenceFormulas,
                            vaultCalculators = vaultCalculatorsState.value,
                            bedsideScales = bedsideScalesState.value,
                            pharmacopeia = pharmacopeiaState.value,
                            benchmarkResult = benchmarkState.value,
                            selectedCalculatorId = null,
                            expandedCalculatorId = expandedCalculatorId,
                            isTabletWide = false,
                            onSetUnitSystem = onSetUnitSystem,
                            onSelectCalculator = { selectedCalculatorId = it.id },
                            onToggleExpandCalculator = { calc ->
                                expandedCalculatorId = if (expandedCalculatorId == calc.id) null else calc.id
                            },
                            onToggleFavorite = onToggleFavorite,
                            onRecordHistory = onRecordHistory,
                            onOpenNursingHub = { showNursingHub = true },
                            onOpenDrugCenter = { showDrugCenter = true },
                            showFooterAtBottom = true
                        )
                    } else {
                        key(activeCalculator.id) {
                            CalculatorWorkspacePane(
                                calculator = activeCalculator,
                                unifiedItem = activeItem,
                                strings = strings,
                                unitSystem = unitSystem,
                                isFavorite = activeCalculator.id in favoriteIds,
                                onSetUnitSystem = onSetUnitSystem,
                                onToggleFavorite = { onToggleFavorite(activeCalculator.id) },
                                onRecordHistory = onRecordHistory,
                                showFooterAtBottom = true
                            )
                        }
                    }
                }
            }
        }
    }
    }

    if (showHistoryDialog) {
        val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = {
                Text(
                    if (isArabic) "آخر 20 عملية حسابية (دون بيانات مرضى)"
                    else "Recent 20 Calculations (De-Identified)"
                )
            },
            text = {
                if (history.isEmpty()) {
                    Text(
                        text = if (isArabic) "لا توجد عمليات حسابية محفوظة بعد."
                        else "No saved calculations yet. Computed results appear here automatically.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        history.forEach { entry ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCalculatorId = entry.calculatorId
                                        showHistoryDialog = false
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${entry.abbreviation} • ${if (isArabic) entry.nameAr else entry.nameEn}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                            softWrap = true
                                        )
                                        Text(
                                            text = entry.unitSystem,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = entry.resultSummary,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        softWrap = true
                                    )
                                    Text(
                                        text = dateFmt.format(Date(entry.timestampMillis)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            },
            dismissButton = {
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text(
                            text = if (isArabic) "مسح السجل" else "Clear History",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun CalculatorCatalogPane(
    modifier: Modifier,
    strings: AppStrings,
    unitSystem: UnitSystem,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedFilter: String,
    onSelectFilter: (String) -> Unit,
    favoriteIds: Set<String>,
    totalCatalogCount: Int,
    groupedCalculators: List<Pair<Pair<String, String>, List<UnifiedCalculatorItem>>>,
    extractedReferenceFormulas: List<ExtractedReferenceFormulaEntry>,
    vaultCalculators: List<ClinicalCalculatorModel>? = null,
    bedsideScales: List<com.example.domain.clinical.model.BedsideScaleRef> = emptyList(),
    pharmacopeia: List<com.example.domain.clinical.model.EmergencyPharmacopeiaItem>? = null,
    benchmarkResult: com.example.domain.clinical.model.BenchmarkTestResult? = null,
    selectedCalculatorId: String?,
    expandedCalculatorId: String?,
    isTabletWide: Boolean,
    onSetUnitSystem: (UnitSystem) -> Unit,
    onSelectCalculator: (CalculatorDefinition) -> Unit,
    onToggleExpandCalculator: (CalculatorDefinition) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRecordHistory: (CalculatorHistoryEntry) -> Unit,
    onOpenNursingHub: () -> Unit,
    onOpenDrugCenter: () -> Unit,
    showFooterAtBottom: Boolean
) {
    val isArabic = strings.isArabic
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    val focusManager = LocalFocusManager.current
    var showExtractedReferenceSnippets by rememberSaveable { mutableStateOf(false) }
    var inlineActiveCalcId by rememberSaveable { mutableStateOf("static_compliance") }
    var inlineInputValues by remember(inlineActiveCalcId) {
        val def = RespiratoryVaultRepository.getDefinitionById(inlineActiveCalcId)
        val initialMap = def?.inputs?.associate { field ->
            val sampleDefault = when (inlineActiveCalcId to field.id) {
                "static_compliance" to "vt_ml" -> "450"
                "static_compliance" to "pplat" -> "22"
                "static_compliance" to "peep" -> "7"
                "dynamic_compliance" to "vt_ml" -> "450"
                "dynamic_compliance" to "pip" -> "30"
                "dynamic_compliance" to "peep" -> "7"
                "driving_pressure" to "pplat" -> "24"
                "driving_pressure" to "peep" -> "10"
                "pf_ratio" to "pao2" -> "80"
                "pf_ratio" to "fio2" -> "0.50"
                "oxygenation_index" to "fio2" -> "0.60"
                "oxygenation_index" to "mpaw" -> "15"
                "oxygenation_index" to "pao2" -> "75"
                "anion_gap" to "na" -> "140"
                "anion_gap" to "cl" -> "102"
                "anion_gap" to "hco3" -> "18"
                "anion_gap" to "albumin" -> "4.0"
                "map" to "sbp" -> "120"
                "map" to "dbp" -> "75"
                "aa_gradient" to "fio2" -> "0.21"
                "aa_gradient" to "pao2" -> "85"
                "aa_gradient" to "paco2" -> "40"
                "aa_gradient" to "patm" -> "760"
                "aa_gradient" to "rq" -> "0.8"
                "serum_osmolality" to "na" -> "140"
                "serum_osmolality" to "glucose" -> "100"
                "serum_osmolality" to "bun" -> "14"
                "serum_osmolality" to "measured_osm" -> "295"
                else -> field.defaultValue
            }
            field.id to sampleDefault
        }.orEmpty()
        mutableStateOf(initialMap)
    }

    val keyFormulas = remember {
        ReferenceCalculatorVault.keyInteractiveCalculatorIds.mapNotNull { id ->
            RespiratoryVaultRepository.getDefinitionById(id)
        }
    }

    val filteredReferenceSnippets = remember(extractedReferenceFormulas, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            extractedReferenceFormulas.take(40)
        } else {
            extractedReferenceFormulas.filter { entry ->
                entry.cleanBookTitle.lowercase(Locale.ROOT).contains(q) ||
                    entry.formulaOrExcerpt.lowercase(Locale.ROOT).contains(q) ||
                    entry.keywords.any { it.lowercase(Locale.ROOT).contains(q) }
            }.take(40)
        }
    }

    val searchBringRequester = remember { BringIntoViewRequester() }
    val searchScope = rememberCoroutineScope()

    Column(
        modifier = modifier
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                label = {
                    Text(
                        if (isArabic) "ابحث بالاسم أو الاختصار (مثل RSBI, Cstat, P/F, OI, A-a...)"
                        else "Search by name or abbreviation (e.g., RSBI, Cstat, Raw, P/F, OI, A-a)"
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Clear, contentDescription = if (isArabic) "مسح" else "Clear")
                        }
                    }
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = noExtractKeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { focusManager.clearFocus() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .bringIntoViewOnFocus(searchBringRequester, searchScope)
                    .testTag("calculators_search_input")
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Offline & Unit System Header Controls
            item(key = "calc_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    UnitSystemSegmentedSelector(
                        unitSystem = unitSystem,
                        isArabic = isArabic,
                        onSetUnitSystem = onSetUnitSystem
                    )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFilter == "ALL",
                            onClick = { onSelectFilter("ALL") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("calculators_filter_all"),
                            label = {
                                Text(if (isArabic) "الكل ($totalCatalogCount)" else "All ($totalCatalogCount)")
                            }
                        )
                    }
                    items(RespiratoryVaultCategory.entries) { respCat ->
                        val filterKey = "RESP_CAT_${respCat.key}"
                        FilterChip(
                            selected = selectedFilter == filterKey,
                            onClick = { onSelectFilter(filterKey) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("resp_cat_chip_${respCat.key}"),
                            label = { Text(if (isArabic) respCat.shortChipAr else respCat.shortChipEn) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedFilter == "FAVORITES",
                            onClick = { onSelectFilter("FAVORITES") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            leadingIcon = {
                                Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(if (isArabic) "المفضلة (${favoriteIds.size})" else "Favorites (${favoriteIds.size})")
                            }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedFilter == "REFERENCE_FORMULAS",
                            onClick = { onSelectFilter("REFERENCE_FORMULAS") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("calculators_filter_reference_formulas"),
                            leadingIcon = {
                                Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(refStrings.referenceFormulasCategoryChip)
                            }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedFilter == "CLINICAL_VAULT",
                            onClick = { onSelectFilter("CLINICAL_VAULT") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("calculators_filter_clinical_vault"),
                            leadingIcon = {
                                Icon(Icons.Filled.LocalPharmacy, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(
                                    if (isArabic) "الحاسبات والبروتوكولات السريرية"
                                    else "Calculators & Pharmacology"
                                )
                            }
                        )
                    }
                    items(CalculatorCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedFilter == cat.name,
                            onClick = { onSelectFilter(cat.name) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            label = { Text(if (isArabic) cat.titleAr else cat.titleEn) }
                        )
                    }
                }
            }
        }

        if (bedsideScales.isNotEmpty()) {
            item(key = "bedside_scales_index_card") {
                com.example.ui.components.BedsideScalesIndexSection(
                    scales = bedsideScales,
                    isArabic = isArabic,
                    nativeScaleNames = com.example.domain.calculators.MedicalCalculatorRegistry
                        .byCategory(com.example.domain.calculators.CalculatorCategory.BEDSIDE_NURSING)
                        .map { if (isArabic) it.nameAr else it.nameEn }
                )
            }
        }


        // Verified Reference Formula Vault (Static/Dynamic Compliance, Driving Pressure, P/F, OI, MAP, A-a, Osmolar Gap + alanhar_calculators.json)
        if (searchQuery.isBlank() && (selectedFilter == "ALL" || selectedFilter == "REFERENCE_FORMULAS")) {
        item(key = "verified_reference_formula_vault_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .testTag("reference_formula_vault_card"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = refStrings.referenceFormulaVaultTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = refStrings.referenceFormulaVaultSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (extractedReferenceFormulas.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "${extractedReferenceFormulas.size} ${refStrings.extractedFormulasCountBadge}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = refStrings.keyInteractiveFormulasHeader,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        keyFormulas.forEach { calc ->
                            val citation = remember(calc.id) {
                                ReferenceCalculatorVault.getCitationForCalculator(calc.id)
                            }
                            val isInlineActive = inlineActiveCalcId == calc.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("key_ref_calc_chip_${calc.id}")
                                    .clickable {
                                        inlineActiveCalcId = calc.id
                                    },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (isInlineActive) 1.5.dp else 1.dp,
                                    color = if (isInlineActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isInlineActive || selectedCalculatorId == calc.id) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${calc.abbreviation} • ${if (isArabic) calc.nameAr else calc.nameEn}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { onSelectCalculator(calc) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("open_full_ref_calc_${calc.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Calculate,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = refStrings.openInteractiveCalculatorLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isArabic) calc.formulaAr else calc.formulaEn,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    VerifiedBookCitationPill(
                                        badgeText = citation.badgeFor(isArabic),
                                        testTag = "key_ref_citation_badge_${calc.id}"
                                    )

                                    // Inline Interactive Live Input Fields when this key formula card is active
                                    if (isInlineActive) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 4.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                        Text(
                                            text = refStrings.inlineLiveCalculationHeader,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        calc.inputs.forEachIndexed { idx, field ->
                                            val isLastInlineField = idx == calc.inputs.lastIndex
                                            val fieldLabel = if (isArabic) field.labelAr else field.labelEn
                                            val fieldUnit = field.unitSpec?.unitFor(unitSystem).orEmpty()
                                            val labelWithUnit = if (fieldUnit.isNotBlank()) "$fieldLabel ($fieldUnit)" else fieldLabel
                                            val inlineBringRequester = remember(calc.id, field.id) { BringIntoViewRequester() }
                                            val inlineFieldScope = rememberCoroutineScope()
                                            OutlinedTextField(
                                                value = inlineInputValues[field.id].orEmpty(),
                                                onValueChange = { newVal ->
                                                    inlineInputValues = inlineInputValues.toMutableMap().apply {
                                                        put(field.id, newVal)
                                                    }
                                                },
                                                label = {
                                                    Text(
                                                        text = labelWithUnit,
                                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content)
                                                    )
                                                },
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                                singleLine = true,
                                                shape = RoundedCornerShape(12.dp),
                                                keyboardOptions = noExtractKeyboardOptions(
                                                    keyboardType = if (field.type == CalculatorInputType.INTEGER) KeyboardType.Number else KeyboardType.Decimal,
                                                    imeAction = if (isLastInlineField) ImeAction.Done else ImeAction.Next
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (isLastInlineField) {
                                                            focusManager.clearFocus()
                                                        } else if (!focusManager.moveFocus(FocusDirection.Down)) {
                                                            focusManager.moveFocus(FocusDirection.Next)
                                                        }
                                                    },
                                                    onDone = { focusManager.clearFocus() }
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .bringIntoViewOnFocus(inlineBringRequester, inlineFieldScope)
                                                    .testTag("inline_ref_calc_input_${calc.id}_${field.id}")
                                            )
                                        }

                                        val inlineEvaluation = remember(calc.id, inlineInputValues, unitSystem) {
                                            RespiratoryVaultRepository.evaluateAny(calc.id, inlineInputValues, unitSystem)
                                        }
                                        when (inlineEvaluation) {
                                            is CalculatorEvaluation.Success -> {
                                                val res = inlineEvaluation.result
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("inline_ref_calc_result_${calc.id}")
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            text = "${res.primaryValueFormatted} ${res.primaryUnit}",
                                                            style = MaterialTheme.typography.titleMedium.copy(
                                                                fontFamily = ClinicalMonoFamily,
                                                                textDirection = TextDirection.Content
                                                            ),
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                                        )
                                                        val interp = if (isArabic) res.interpretationAr else res.interpretationEn
                                                        if (interp.isNotBlank()) {
                                                            Text(
                                                                text = interp,
                                                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            is CalculatorEvaluation.ValidationError -> {
                                                Text(
                                                    text = if (isArabic) inlineEvaluation.messageAr else inlineEvaluation.messageEn,
                                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val isReferenceFilterActive = selectedFilter == "REFERENCE_FORMULAS"
                    val effectiveShowSnippets = showExtractedReferenceSnippets || isReferenceFilterActive

                    if (extractedReferenceFormulas.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showExtractedReferenceSnippets = !showExtractedReferenceSnippets },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_extracted_ref_formulas_btn")
                        ) {
                            Icon(
                                imageVector = if (showExtractedReferenceSnippets) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showExtractedReferenceSnippets) {
                                    refStrings.hideExtractedFormulasLabel
                                } else {
                                    "${refStrings.browseExtractedFormulasLabel} (${filteredReferenceSnippets.size})"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (effectiveShowSnippets && filteredReferenceSnippets.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            filteredReferenceSnippets.forEach { snippet ->
                                val linkedCalc = remember(snippet.linkedCalculatorId) {
                                    snippet.linkedCalculatorId?.let { RespiratoryVaultRepository.getDefinitionById(it) }
                                }
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("extracted_formula_card_${snippet.id}"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        VerifiedBookCitationPill(
                                            badgeText = snippet.badgeFor(isArabic),
                                            testTag = "extracted_formula_citation_${snippet.id}"
                                        )
                                        Text(
                                            text = if (snippet.isExplicitFormula) {
                                                refStrings.formulaSnippetLabel
                                            } else {
                                                refStrings.textbookExcerptLabel
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = snippet.formulaOrExcerpt,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = if (snippet.isExplicitFormula) ClinicalMonoFamily else MaterialTheme.typography.bodySmall.fontFamily,
                                                textDirection = TextDirection.Content
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (linkedCalc != null) {
                                            OutlinedButton(
                                                onClick = { onSelectCalculator(linkedCalc) },
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("open_linked_calc_btn_${snippet.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Calculate,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "${refStrings.openInteractiveCalculatorLabel}: ${linkedCalc.abbreviation}",
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // Nursing & Respiratory Care Hub Entry Point + Drug Center
        if (searchQuery.isBlank() && selectedFilter == "ALL") {
        item(key = "nursing_hub_entry_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("open_nursing_hub_from_calculators")
                    .clickable { onOpenNursingHub() },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Calculate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) "مركز التمريض والرعاية التنفسية (SBAR • I/O • الجرعات)" else "Nursing & Respiratory Care Hub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = if (isArabic) "مناوبة SBAR، توازن السوائل، جرعات الأطفال والكلى، ومقاييس ICU" else "SBAR Handover, Fluid I/O, Pediatric/CrCl Dosage & ICU Scales",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // Offline Clinical Drug Center Entry Point
        item(key = "drug_center_entry_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("open_drug_center_from_calculators")
                    .clickable { onOpenDrugCenter() },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Medication,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) "مركز الأدوية السريري (بحث فوري • دون اتصال)" else "Offline Clinical Drug Center",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = if (isArabic) "أدوية الطوارئ والعناية المركزة والمضادات الحيوية وتعديلات الكلى (WHO / MSF)" else "Essential ICU, Emergency & Antimicrobial Monographs with Renal CrCl Alerts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }
        }

        // Plain Educational Disclaimer
        item(key = "calc_disclaimer") {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isArabic) {
                            "تنويه تعليمي: توفر هذه الحاسبات قيماً فسيولوجية وحسابات مرجعية دون اتصال لتيسير الفهم العلمي، ولا تقدم وصفات دوائية أو إعدادات تهوية فردية أو قرارات علاجية."
                        } else {
                            "Educational Disclaimer: These offline calculators compute published physiological formulas and score strata only. They do not provide individual treatment advice, drug dosing, or ventilator setting prescriptions."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // ---- 4th curated tab: "Calculators & Pharmacology" (Clinical Vault deck) ----------------
        // CURB-65 and Wells DVT render their vault criteria with live scoring; CrCl keeps the
        // project's Cockcroft-Gault engine as the single dosing authority.
        if (selectedFilter == "CLINICAL_VAULT") {
            if (vaultCalculators == null) {
                item(key = "vault_calc_loading") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .testTag("vault_calculators_loading")
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (isArabic) "جارٍ تحضير الحاسبات السريرية..." else "Preparing clinical calculators...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Local alias so the nullable parameter is smart-cast-free and obviously stable.
                val loadedVaultCalculators: List<ClinicalCalculatorModel> = vaultCalculators
                val vaultQuery = searchQuery.trim().lowercase(Locale.ROOT)
                val visibleVaultCalculators = loadedVaultCalculators.filter { calc ->
                    vaultQuery.isBlank() ||
                        calc.nameEn.lowercase(Locale.ROOT).contains(vaultQuery) ||
                        calc.nameAr.lowercase(Locale.ROOT).contains(vaultQuery) ||
                        calc.calcId.lowercase(Locale.ROOT).contains(vaultQuery)
                }
                // Emergency pharmacopeia (ICU) with the live CrCl selector.
                pharmacopeia?.takeIf { it.isNotEmpty() }?.let { drugs ->
                    item(key = "pharma_section_header") {
                        Text(
                            text = if (isArabic) {
                                "دستور أدوية الطوارئ والعناية المركزة — تعديل الجرعة الكلوي"
                            } else {
                                "Emergency & ICU pharmacopeia — renal dose adjustment"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("pharma_section_header")
                        )
                    }
                    item(key = "pharma_panel") {
                        com.example.ui.components.EmergencyPharmacopeiaPanel(
                            drugs = drugs,
                            isArabic = isArabic
                        )
                    }
                }
                benchmarkResult?.let { result ->
                    item(key = "benchmark_badge") {
                        com.example.ui.components.BenchmarkResultBadge(
                            totalCases = result.totalCases,
                            passedCases = result.passedCases,
                            accuracyPercent = result.diagnosisAccuracyPercent,
                            contraindicationViolations = result.contraindicationViolations,
                            mockLeaks = result.mockLeaks,
                            durationMillis = result.durationMillis,
                            isArabic = isArabic
                        )
                    }
                }

                item(key = "vault_calc_header") {
                    Text(
                        text = if (isArabic) {
                            "حاسبات مرجع كَرَنت السريرية (دون اتصال)"
                        } else {
                            "CURB-65 · Wells DVT · CrCl (offline clinical vault)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("vault_calculators_header")
                    )
                }
                if (visibleVaultCalculators.isEmpty()) {
                    item(key = "vault_calc_empty") {
                        Text(
                            text = if (isArabic) "لا توجد حاسبات سريرية مطابقة للبحث."
                            else "No clinical-vault calculators match your search.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                visibleVaultCalculators.forEach { calc ->
                    item(key = "vault_calc_${calc.calcId}") {
                        VaultCalculatorPanel(
                            calculator = calc,
                            isArabic = isArabic,
                            formulaEvaluator = { inputs ->
                                fun num(key: String): Double? =
                                    inputs[key]
                                        ?.replace(',', '.')
                                        ?.replace('\u066B', '.')   // Arabic decimal separator
                                        ?.trim()
                                        ?.toDoubleOrNull()

                                val age = num("age")
                                val weight = num("weight")
                                val cr = num("serum_cr")
                                val female = inputs["gender"]?.equals("F", true) == true
                                if (age == null || weight == null || cr == null || cr <= 0.0) {
                                    if (isArabic) "أكمل كل المدخلات بقيم صحيحة" else "Complete all inputs with valid values"
                                } else {
                                    val crCl = com.example.domain.dosage.ClinicalDosageEngine
                                        .calculateCockcroftGaultCrCl(
                                            ageYears = age.toInt(),
                                            weightKg = weight,
                                            serumCreatinineMgDl = cr,
                                            isFemale = female
                                        )
                                    if (crCl.isValid) {
                                        "${String.format(Locale.US, "%.1f", crCl.crClMlPerMin)} mL/min (${crCl.ckdStage.label})"
                                    } else if (isArabic) {
                                        "قيمة غير مقبولة سريرياً - تحقق من العمر والوزن والكرياتينين"
                                    } else {
                                        "Value outside the clinically valid range - check age, weight and creatinine"
                                    }
                                }
                            }
                        )
                    }
                }
            }
        } else if (groupedCalculators.isEmpty()) {
            item(key = "calc_empty") {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Text(
                        text = if (isArabic) "لا توجد حاسبات مطابقة للبحث." else "No calculators match your current filter.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            val isRespCategoryFilter = selectedFilter.startsWith("RESP_CAT_")
            groupedCalculators.forEach { (categoryTitles, list) ->
                val (categoryAr, categoryEn) = categoryTitles
                item(key = "cat_hdr_${categoryEn}") {
                    Text(
                        text = if (isArabic) categoryAr else categoryEn,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                val subGrouped: List<Pair<CalculatorSubGroup?, List<UnifiedCalculatorItem>>> = if (isRespCategoryFilter) {
                    listOf(null to list)
                } else {
                    buildList {
                        CalculatorSubGroup.entries.forEach { sg ->
                            val sgItems = list.filter { it.definition.subGroup == sg }
                            if (sgItems.isNotEmpty()) add(sg to sgItems)
                        }
                        val ungrouped = list.filter { it.definition.subGroup == null }
                        if (ungrouped.isNotEmpty()) add(null to ungrouped)
                    }
                }

                subGrouped.forEach { (subGroup, subList) ->
                    if (subGroup != null) {
                        item(key = "subgrp_hdr_${categoryEn}_${subGroup.name}") {
                            Text(
                                text = if (isArabic) subGroup.titleAr else subGroup.titleEn,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(top = 4.dp, bottom = 2.dp)
                                    .testTag("calc_subgrp_hdr_${subGroup.name}")
                            )
                        }
                    }
                    items(subList, key = { "calc_${it.definition.id}" }) { item ->
                        val calc = item.definition
                        val isFav = calc.id in favoriteIds
                        val isSelected = calc.id == selectedCalculatorId
                        val isExpanded = !isTabletWide && calc.id == expandedCalculatorId
                        CollapsibleUnifiedCalculatorCard(
                            item = item,
                            isArabic = isArabic,
                            refStrings = refStrings,
                            unitSystem = unitSystem,
                            isFavorite = isFav,
                            isSelected = isSelected,
                            isExpanded = isExpanded,
                            isTabletWide = isTabletWide,
                            onSetUnitSystem = onSetUnitSystem,
                            onHeaderClick = {
                                if (isTabletWide) onSelectCalculator(calc) else onToggleExpandCalculator(calc)
                            },
                            onOpenWorkspace = { onSelectCalculator(calc) },
                            onToggleFavorite = { onToggleFavorite(calc.id) },
                            onRecordHistory = onRecordHistory
                        )
                    }
                }
            }
        }

        if (showFooterAtBottom) {
            item(key = "calculators_copyright_footer") {
                Spacer(Modifier.height(6.dp))
                CalculatorsScrollFooter()
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollapsibleUnifiedCalculatorCard(
    item: UnifiedCalculatorItem,
    isArabic: Boolean,
    refStrings: ReferenceClinicalStrings,
    unitSystem: UnitSystem,
    isFavorite: Boolean,
    isSelected: Boolean,
    isExpanded: Boolean,
    isTabletWide: Boolean,
    onSetUnitSystem: (UnitSystem) -> Unit,
    onHeaderClick: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRecordHistory: (CalculatorHistoryEntry) -> Unit
) {
    val calc = item.definition
    val focusManager = LocalFocusManager.current
    val citationBadge = remember(calc.id) {
        ReferenceCalculatorVault.getCitationForCalculator(calc.id)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .minimumInteractiveComponentSize()
            .testTag("calc_card_${calc.id}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isExpanded || isSelected) 1.5.dp else 1.dp,
            color = if (isExpanded || isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Collapsed Header Row (Always Visible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onHeaderClick),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SurfaceBadgeNumber(number = calc.number, abbreviation = calc.abbreviation)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isArabic) calc.nameAr else calc.nameEn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = true
                    )
                    if (!calc.verified) {
                        Box(modifier = Modifier.testTag("calc_pending_badge_${calc.id}")) {
                            StatusPill(
                                text = "Pending owner verification / بانتظار تحقق المالك",
                                containerColor = PreprintAmberBg,
                                contentColor = PreprintAmber
                            )
                        }
                    }
                    val normalRangeText = if (isArabic) item.normalRangeAr else item.normalRangeEn
                    if (item.outputUnit.isNotBlank() || normalRangeText.isNotBlank()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (item.outputUnit.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = "${refStrings.unitLabelPrefix} ${item.outputUnit}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (normalRangeText.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = "${refStrings.normalRangePrefix} $normalRangeText",
                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    VerifiedBookCitationPill(
                        badgeText = citationBadge.badgeFor(isArabic),
                        testTag = "calc_citation_badge_${calc.id}"
                    )
                    val formulaPreview = if (isArabic) calc.formulaAr else calc.formulaEn
                    Text(
                        text = formulaPreview.ifBlank { if (isArabic) calc.purposeAr else calc.purposeEn },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (formulaPreview.isNotBlank()) ClinicalMonoFamily else MaterialTheme.typography.bodySmall.fontFamily,
                            textDirection = TextDirection.Content
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (isArabic) "مفضلة" else "Favorite",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isTabletWide) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (isExpanded) {
                                if (isArabic) "طي الحاسبة" else "Collapse"
                            } else {
                                if (isArabic) "توسيع الحاسبة" else "Expand"
                            },
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Expanded Interactive Calculator Body (Phone Mode)
            if (isExpanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val inputValues = remember(calc.id) {
                    mutableStateMapOf<String, String>().apply {
                        putAll(buildInitialCalculatorInputs(calc))
                    }
                }
                var evaluation by remember(calc.id, unitSystem) { mutableStateOf<CalculatorEvaluation?>(null) }

                val snapshotInputs = inputValues.toMap()
                LaunchedEffect(calc.id, unitSystem, snapshotInputs) {
                    if (calc.isPureArithmeticRelation) {
                        val hasAnyEntered = snapshotInputs.values.any { it.isNotBlank() }
                        evaluation = if (hasAnyEntered) {
                            RespiratoryVaultRepository.evaluateAny(
                                calculatorId = calc.id,
                                inputs = snapshotInputs,
                                unitSystem = unitSystem
                            )
                        } else {
                            null
                        }
                    }
                }

                if (calc.supportsUnitToggle) {
                    UnitSystemSegmentedSelector(
                        unitSystem = unitSystem,
                        isArabic = isArabic,
                        onSetUnitSystem = onSetUnitSystem
                    )
                }

                val visibleInputs = calc.inputs.filter { spec ->
                    val cond = spec.visibleWhen
                    cond == null || inputValues[cond.first] == cond.second
                }
                val lastTextInputIndex = visibleInputs.indexOfLast {
                    it.type == CalculatorInputType.DECIMAL || it.type == CalculatorInputType.INTEGER
                }
                visibleInputs.forEachIndexed { idx, spec ->
                    val isLastTextInput = idx == lastTextInputIndex
                    key(calc.id, spec.id) {
                        CalculatorFieldInput(
                            spec = spec,
                            value = inputValues[spec.id].orEmpty(),
                            unitSystem = unitSystem,
                            isArabic = isArabic,
                            imeAction = if (isLastTextInput) ImeAction.Done else ImeAction.Next,
                            onNext = {
                                if (isLastTextInput) {
                                    focusManager.clearFocus()
                                } else if (!focusManager.moveFocus(FocusDirection.Down)) {
                                    focusManager.moveFocus(FocusDirection.Next)
                                }
                            },
                            onDone = { focusManager.clearFocus() },
                            onValueChange = { next -> inputValues[spec.id] = next }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            val eval = RespiratoryVaultRepository.evaluateAny(
                                calculatorId = calc.id,
                                inputs = inputValues.toMap(),
                                unitSystem = unitSystem
                            )
                            evaluation = eval
                            if (eval is CalculatorEvaluation.Success) {
                                val res = eval.result
                                val summary = buildString {
                                    append("${res.primaryValueFormatted} ${res.primaryUnit}")
                                    if (res.secondaryValueFormatted.isNotBlank()) {
                                        append(" | ${res.secondaryValueFormatted} ${res.secondaryUnit}")
                                    }
                                }
                                onRecordHistory(
                                    CalculatorHistoryEntry(
                                        calculatorId = calc.id,
                                        abbreviation = calc.abbreviation,
                                        nameEn = calc.nameEn,
                                        nameAr = calc.nameAr,
                                        resultSummary = summary,
                                        unitSystem = unitSystem.name,
                                        timestampMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("calc_calculate_btn")
                    ) {
                        Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(refStrings.calculateButtonShort)
                    }
                    OutlinedButton(
                        onClick = {
                            calc.inputs.forEach { spec ->
                                if ((spec.type == CalculatorInputType.CHOICE || spec.type == CalculatorInputType.BOOLEAN) &&
                                    spec.defaultValue.isNotBlank()
                                ) {
                                    inputValues[spec.id] = spec.defaultValue
                                } else {
                                    inputValues.remove(spec.id)
                                }
                            }
                            evaluation = null
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(if (isArabic) "مسح" else "Reset")
                    }
                }

                when (val eval = evaluation) {
                    is CalculatorEvaluation.ValidationError -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.fillMaxWidth().testTag("calc_error_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                Text(
                                    text = if (isArabic) eval.messageAr else eval.messageEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    is CalculatorEvaluation.Success -> {
                        val r = eval.result
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth().testTag("calc_result_card")
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = r.primaryValueFormatted,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = r.primaryUnit,
                                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (r.secondaryValueFormatted.isNotBlank()) {
                                    Text(
                                        text = "${r.secondaryValueFormatted} ${r.secondaryUnit}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = ClinicalMonoFamily,
                                            textDirection = TextDirection.Content
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                val breakdown = if (isArabic) r.breakdownAr else r.breakdownEn
                                if (breakdown.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                                    breakdown.forEach { line ->
                                        Text(
                                            text = "• $line",
                                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                                Text(
                                    text = if (isArabic) r.interpretationAr else r.interpretationEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    null -> Unit
                }

                val importanceText = if (isArabic) {
                    item.clinicalImportanceAr.ifBlank { calc.purposeAr }
                } else {
                    item.clinicalImportanceEn.ifBlank {
                        if (item.clinicalImportanceAr.isNotBlank()) item.clinicalImportanceAr else calc.purposeEn
                    }
                }
                if (importanceText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("calc_clinical_importance_${calc.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = refStrings.clinicalImportanceHeader,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = importanceText,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onOpenWorkspace,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_workspace_btn_${calc.id}")
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(refStrings.fullWorkspaceLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun VerifiedBookCitationPill(
    badgeText: String,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Verified,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                softWrap = true
            )
        }
    }
}

@Composable
private fun SurfaceBadgeNumber(number: Int, abbreviation: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "#$number",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = ClinicalMonoFamily,
                    textDirection = TextDirection.Content
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = abbreviation,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                softWrap = true
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalculatorWorkspacePane(
    calculator: CalculatorDefinition,
    unifiedItem: UnifiedCalculatorItem?,
    strings: AppStrings,
    unitSystem: UnitSystem,
    isFavorite: Boolean,
    onSetUnitSystem: (UnitSystem) -> Unit,
    onToggleFavorite: () -> Unit,
    onRecordHistory: (CalculatorHistoryEntry) -> Unit,
    showFooterAtBottom: Boolean
) {
    val isArabic = strings.isArabic
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    val focusManager = LocalFocusManager.current

    val inputValues = remember(calculator.id) {
        mutableStateMapOf<String, String>().apply {
            putAll(buildInitialCalculatorInputs(calculator))
        }
    }
    var evaluation by remember(calculator.id, unitSystem) { mutableStateOf<CalculatorEvaluation?>(null) }
    var showMetadataDetails by remember(calculator.id) { mutableStateOf(true) }

    val snapshotInputs = inputValues.toMap()
    LaunchedEffect(calculator.id, unitSystem, snapshotInputs) {
        if (calculator.isPureArithmeticRelation) {
            val hasAnyEntered = snapshotInputs.values.any { it.isNotBlank() }
            evaluation = if (hasAnyEntered) {
                RespiratoryVaultRepository.evaluateAny(
                    calculatorId = calculator.id,
                    inputs = snapshotInputs,
                    unitSystem = unitSystem
                )
            } else {
                null
            }
        }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(calculator.id) {
        focusManager.clearFocus()
        scrollState.scrollTo(0)
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // Header Card
        val workspaceCitation = remember(calculator.id) {
            ReferenceCalculatorVault.getCitationForCalculator(calculator.id)
        }
        Card(
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "#${calculator.number} • ${calculator.abbreviation}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = Icons.Filled.Calculate
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (isArabic) "تثبيت في المفضلة" else "Pin to favorites",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!calculator.verified) {
                    Box(modifier = Modifier.testTag("workspace_pending_badge_${calculator.id}")) {
                        StatusPill(
                            text = "Pending owner verification / بانتظار تحقق المالك",
                            containerColor = PreprintAmberBg,
                            contentColor = PreprintAmber
                        )
                    }
                }
                VerifiedBookCitationPill(
                    badgeText = workspaceCitation.badgeFor(isArabic),
                    testTag = "workspace_citation_badge_${calculator.id}"
                )
                Text(
                    text = if (isArabic) calculator.nameAr else calculator.nameEn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isArabic) calculator.purposeAr else calculator.purposeEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val wsImportance = unifiedItem?.let { item ->
                    if (isArabic) item.clinicalImportanceAr else item.clinicalImportanceEn.ifBlank { item.clinicalImportanceAr }
                }.orEmpty()
                if (wsImportance.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = refStrings.clinicalImportanceHeader,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = wsImportance,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        if (calculator.supportsUnitToggle) {
            UnitSystemSegmentedSelector(
                unitSystem = unitSystem,
                isArabic = isArabic,
                onSetUnitSystem = onSetUnitSystem
            )
        }

        // Inputs Card
        Card(
            modifier = Modifier.animateContentSize(),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isArabic) "المدخلات الفسيولوجية والمخبرية" else "Clinical & Physiological Inputs",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val visibleInputs = calculator.inputs.filter { spec ->
                    val cond = spec.visibleWhen
                    cond == null || inputValues[cond.first] == cond.second
                }
                val lastTextInputIndex = visibleInputs.indexOfLast {
                    it.type == CalculatorInputType.DECIMAL || it.type == CalculatorInputType.INTEGER
                }
                visibleInputs.forEachIndexed { idx, spec ->
                    val isLastTextInput = idx == lastTextInputIndex
                    key(calculator.id, spec.id) {
                        CalculatorFieldInput(
                            spec = spec,
                            value = inputValues[spec.id].orEmpty(),
                            unitSystem = unitSystem,
                            isArabic = isArabic,
                            imeAction = if (isLastTextInput) ImeAction.Done else ImeAction.Next,
                            onNext = {
                                if (isLastTextInput) {
                                    focusManager.clearFocus()
                                } else if (!focusManager.moveFocus(FocusDirection.Down)) {
                                    focusManager.moveFocus(FocusDirection.Next)
                                }
                            },
                            onDone = { focusManager.clearFocus() },
                            onValueChange = { next -> inputValues[spec.id] = next }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            val eval = RespiratoryVaultRepository.evaluateAny(
                                calculatorId = calculator.id,
                                inputs = inputValues.toMap(),
                                unitSystem = unitSystem
                            )
                            evaluation = eval
                            if (eval is CalculatorEvaluation.Success) {
                                val res = eval.result
                                val summary = buildString {
                                    append("${res.primaryValueFormatted} ${res.primaryUnit}")
                                    if (res.secondaryValueFormatted.isNotBlank()) {
                                        append(" | ${res.secondaryValueFormatted} ${res.secondaryUnit}")
                                    }
                                }
                                onRecordHistory(
                                    CalculatorHistoryEntry(
                                        calculatorId = calculator.id,
                                        abbreviation = calculator.abbreviation,
                                        nameEn = calculator.nameEn,
                                        nameAr = calculator.nameAr,
                                        resultSummary = summary,
                                        unitSystem = unitSystem.name,
                                        timestampMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_calculate_btn")
                    ) {
                        Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "احسب النتيجة" else "Calculate")
                    }
                    OutlinedButton(
                        onClick = {
                            calculator.inputs.forEach { spec ->
                                if ((spec.type == CalculatorInputType.CHOICE || spec.type == CalculatorInputType.BOOLEAN) &&
                                    spec.defaultValue.isNotBlank()
                                ) {
                                    inputValues[spec.id] = spec.defaultValue
                                } else {
                                    inputValues.remove(spec.id)
                                }
                            }
                            evaluation = null
                        }
                    ) {
                        Text(if (isArabic) "مسح" else "Reset")
                    }
                }
            }
        }

        // Evaluation Output
        when (val eval = evaluation) {
            is CalculatorEvaluation.ValidationError -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.testTag("calc_error_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(
                            text = if (isArabic) eval.messageAr else eval.messageEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                            softWrap = true
                        )
                    }
                }
            }

            is CalculatorEvaluation.Success -> {
                val r = eval.result
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.testTag("calc_result_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val resultHeader = when {
                            calculator.customResultLabelEn.isNotBlank() || calculator.customResultLabelAr.isNotBlank() ->
                                if (isArabic) calculator.customResultLabelAr.ifBlank { calculator.customResultLabelEn }
                                else calculator.customResultLabelEn.ifBlank { calculator.customResultLabelAr }
                            calculator.isPureArithmeticRelation ->
                                if (isArabic) "القيمة المحسوبة (علاقة حسابية)" else "Calculated value (arithmetic relation)"
                            else ->
                                if (isArabic) "النتيجة المحسوبة" else "Calculated Result"
                        }
                        Text(
                            text = resultHeader,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            softWrap = true
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = r.primaryValueFormatted,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = ClinicalMonoFamily,
                                    textDirection = TextDirection.Content
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                softWrap = true
                            )
                            Text(
                                text = r.primaryUnit,
                                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f, fill = false),
                                softWrap = true
                            )
                        }
                        if (r.secondaryValueFormatted.isNotBlank()) {
                            Text(
                                text = "${r.secondaryValueFormatted} ${r.secondaryUnit}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = ClinicalMonoFamily,
                                    textDirection = TextDirection.Content
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                softWrap = true
                            )
                        }
                        val breakdown = if (isArabic) r.breakdownAr else r.breakdownEn
                        if (breakdown.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                            breakdown.forEach { line ->
                                Text(
                                    text = "• $line",
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    softWrap = true
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                        Text(
                            text = if (isArabic) r.interpretationAr else r.interpretationEn,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            softWrap = true
                        )

                        var insertedConfirm by remember(calculator.id, r.primaryValueFormatted) { mutableStateOf(false) }
                        val insertionSummary = remember(calculator.id, r.primaryValueFormatted, r.secondaryValueFormatted, isArabic) {
                            buildString {
                                append("[${calculator.abbreviation}] ${if (isArabic) calculator.nameAr else calculator.nameEn}: ")
                                append("${r.primaryValueFormatted} ${r.primaryUnit}".trim())
                                if (r.secondaryValueFormatted.isNotBlank()) {
                                    append(" (${r.secondaryValueFormatted} ${r.secondaryUnit})".trimEnd())
                                }
                                append(" — ")
                                append(if (isArabic) r.interpretationAr else r.interpretationEn)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                ClinicalResultInsertionBridge.insertResult(insertionSummary)
                                insertedConfirm = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("insert_calc_result_sbar_case_btn")
                        ) {
                            Text(
                                text = if (insertedConfirm) {
                                    if (isArabic) "✓ تم إدراج النتيجة في SBAR / محلل الحالة" else "✓ Inserted into SBAR / Case Analyzer"
                                } else {
                                    if (isArabic) "إدراج النتيجة في SBAR / الحالة" else "Insert Result into SBAR / Case"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            null -> Unit
        }

        // Fixed Practitioner Verification Disclaimer
        Card(
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Text(
                text = if (isArabic) {
                    "إخلاء مسؤولية التحقق: جميع النتائج تمثل علاقات حسابية بحتة، ويقع التحقق منها على عاتق الممارس الصحي وفق البروتوكول المحلي المعتمد."
                } else {
                    "Verification Disclaimer: These values represent pure arithmetic relations only; verification is the practitioner's responsibility under local clinical protocol."
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(12.dp)
            )
        }

        // Full Published Metadata Card (Formula, Worked Example, Limitations, Reference, Review Date)
        Card(
            modifier = Modifier.animateContentSize(),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { showMetadataDetails = !showMetadataDetails },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isArabic) "المعادلة والمثال المرجعي والقيود والمصادر" else "Formula, Worked Example, Limitations & Reference",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showMetadataDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                }

                if (showMetadataDetails) {
                    HorizontalDivider()
                    MetadataRow(
                        title = if (isArabic) "التوثيق المرجعي المعتمد (الكتاب ورقم الصفحة)" else "Verified Book & Page Citation",
                        body = workspaceCitation.badgeFor(isArabic)
                    )
                    MetadataRow(
                        title = if (isArabic) "المعادلة العلمية" else "Published Formula",
                        body = if (isArabic) calculator.formulaAr else calculator.formulaEn,
                        monospace = true
                    )
                    MetadataRow(
                        title = if (isArabic) "مثال تطبيقي" else "Worked Example",
                        body = if (isArabic) calculator.workedExampleAr else calculator.workedExampleEn
                    )
                    MetadataRow(
                        title = if (isArabic) "القيود والمحددات" else "Limitations & Clinical Caveats",
                        body = if (isArabic) calculator.limitationsAr else calculator.limitationsEn
                    )
                    MetadataRow(
                        title = if (isArabic) "المرجع العلمي الأصلي" else "Primary Reference",
                        body = calculator.primaryReference
                    )
                    if (calculator.secondaryReference.isNotBlank()) {
                        MetadataRow(
                            title = if (isArabic) "مرجع ثانوي" else "Secondary Reference",
                            body = calculator.secondaryReference
                        )
                    }
                    MetadataRow(
                        title = if (isArabic) "تاريخ آخر مراجعة" else "Last Reviewed",
                        body = calculator.lastReviewedDate,
                        monospace = true
                    )
                }
            }
        }

        if (showFooterAtBottom) {
            Spacer(Modifier.height(4.dp))
            CalculatorsScrollFooter()
        }
        }
    }
}

@Composable
private fun CalculatorsScrollFooter() {
    CopyrightFooter(
        compact = true,
        testTag = "calculators_copyright_footer"
    )
}

@Composable
private fun MetadataRow(title: String, body: String, monospace: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            softWrap = true
        )
        Text(
            text = body,
            style = if (monospace) {
                MaterialTheme.typography.bodySmall.copy(
                    fontFamily = ClinicalMonoFamily,
                    textDirection = TextDirection.Content
                )
            } else {
                MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
            },
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = true
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun CalculatorFieldInput(
    spec: CalculatorInputFieldSpec,
    value: String,
    unitSystem: UnitSystem,
    isArabic: Boolean,
    imeAction: ImeAction,
    onNext: () -> Unit,
    onDone: () -> Unit,
    onValueChange: (String) -> Unit
) {
    val label = if (isArabic) spec.labelAr else spec.labelEn
    val unitLabel = spec.unitSpec?.unitFor(unitSystem).orEmpty()

    when (spec.type) {
        CalculatorInputType.BOOLEAN -> {
            val checked = value == "true"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onValueChange((!checked).toString()) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = checked,
                    onCheckedChange = { onValueChange(it.toString()) }
                )
            }
        }

        CalculatorInputType.CHOICE -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    spec.choices.forEach { opt ->
                        val effectiveSelection = if (spec.defaultValue.isNotBlank()) {
                            value.ifBlank { spec.defaultValue }
                        } else {
                            value
                        }
                        FilterChip(
                            selected = effectiveSelection == opt.value,
                            onClick = { onValueChange(opt.value) },
                            label = { Text(if (isArabic) opt.labelAr else opt.labelEn) }
                        )
                    }
                }
            }
        }

        CalculatorInputType.DECIMAL, CalculatorInputType.INTEGER -> {
            val bringIntoViewRequester = remember(spec.id) { BringIntoViewRequester() }
            val coroutineScope = rememberCoroutineScope()
            val placeholderHint = remember(spec.id, unitSystem) {
                if (spec.defaultValue.isNotBlank() && spec.unitSpec != null) {
                    val base = spec.defaultValue.toDoubleOrNull()
                    if (base != null && unitSystem == UnitSystem.SI) {
                        val siVal = spec.unitSpec.toSi(base)
                        if (isArabic) "الافتراضي ≈ ${String.format(Locale.US, "%.1f", siVal)}"
                        else "Default ≈ ${String.format(Locale.US, "%.1f", siVal)}"
                    } else {
                        if (isArabic) "الافتراضي ${spec.defaultValue}" else "Default ${spec.defaultValue}"
                    }
                } else {
                    ""
                }
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = {
                    val reqSuffix = if (!spec.required) {
                        if (isArabic) " (اختياري)" else " (optional)"
                    } else {
                        ""
                    }
                    Text("$label$reqSuffix")
                },
                placeholder = if (placeholderHint.isNotBlank()) {
                    { Text(placeholderHint, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)) }
                } else null,
                suffix = if (unitLabel.isNotBlank()) {
                    { Text(unitLabel, style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content)) }
                } else null,
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                singleLine = true,
                keyboardOptions = noExtractKeyboardOptions(
                    keyboardType = if (spec.type == CalculatorInputType.INTEGER) KeyboardType.Number else KeyboardType.Decimal,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onNext() },
                    onDone = { onDone() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus(bringIntoViewRequester, coroutineScope)
                    .testTag("calc_input_${spec.id}")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitSystemSegmentedSelector(
    unitSystem: UnitSystem,
    isArabic: Boolean,
    onSetUnitSystem: (UnitSystem) -> Unit
) {
    val options = UnitSystem.entries
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calculators_unit_toggle")
    ) {
        options.forEachIndexed { index, sys ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                selected = unitSystem == sys,
                onClick = { onSetUnitSystem(sys) },
                label = { Text(if (isArabic) sys.labelAr else sys.labelEn) }
            )
        }
    }
}

object ClinicalResultInsertionBridge {
    private val _pendingResults = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    val pendingResults: kotlinx.coroutines.flow.StateFlow<List<String>> = _pendingResults

    fun insertResult(summary: String) {
        val clean = summary.trim()
        if (clean.isEmpty()) return
        val current = _pendingResults.value
        if (clean !in current) {
            _pendingResults.value = current + clean
        }
    }

    fun consumeAll(): List<String> {
        val current = _pendingResults.value
        _pendingResults.value = emptyList()
        return current
    }
}

internal fun buildInitialCalculatorInputs(calculator: CalculatorDefinition): Map<String, String> {
    return buildMap {
        calculator.inputs.forEach { spec ->
            if ((spec.type == CalculatorInputType.CHOICE || spec.type == CalculatorInputType.BOOLEAN) &&
                spec.defaultValue.isNotBlank()
            ) {
                put(spec.id, spec.defaultValue)
            }
        }
    }
}

