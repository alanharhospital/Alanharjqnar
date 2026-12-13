package com.example.ui.drugs

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.i18n.CachedContentBanner
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.core.i18n.HardenCacheStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.i18n.ReferenceClinicalStrings
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.core.pdf.ClinicalPdfExporter
import com.example.core.pdf.ClinicalPdfReportPayload
import com.example.core.pdf.ClinicalPdfSection
import com.example.core.security.ClinicalSecurityGuard
import com.example.domain.dosage.ClinicalDosageEngine
import com.example.domain.drugs.ClinicalSourceReference
import com.example.domain.drugs.DrugMonograph
import com.example.domain.drugs.PregnancyRiskTier
import com.example.domain.drugs.ReferenceAuthorityTier
import com.example.domain.drugs.ReferenceDrugVaultLoader
import com.example.domain.drugs.StructuredDrugVaultProfile
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun DrugCenterScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appStrings = LocalAppStrings.current
    val isArabic = appStrings.isArabic
    val languageCode = if (isArabic) "ar" else "en"
    val viewModel: DrugCenterViewModel = viewModel(
        factory = DrugCenterViewModel.Factory(context)
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = remember(languageCode) { DrugCenterStringsProvider.get(languageCode) }
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val searchScope = rememberCoroutineScope()
    val searchBringIntoViewRequester = remember { BringIntoViewRequester() }

    BackHandler {
        if (uiState.selectedDrugForSheet != null) {
            viewModel.closeDrugMonograph()
        } else {
            onBack()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = strings.hubTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.offlineZeroLatencyBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBack()
                        },
                        modifier = Modifier.testTag("drug_center_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.backContentDescription
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {}
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .animateContentSize()
        ) {
            // Compact Top Search & Ergonomic Horizontal Filter Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.onSearchQueryChange(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(searchBringIntoViewRequester)
                            .onFocusEvent { state ->
                                if (state.isFocused) {
                                    searchScope.launch {
                                        searchBringIntoViewRequester.bringIntoView()
                                    }
                                }
                            }
                            .testTag("drug_center_search_input"),
                        placeholder = {
                            Text(
                                text = strings.searchPlaceholder,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = strings.searchPlaceholder,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "${uiState.filteredDrugs.size} ${strings.totalMedicinesLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.onSearchQueryChange("")
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("drug_center_clear_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = strings.clearSearchContentDescription,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { focusManager.clearFocus() }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )

                    // Row 1: Compact Horizontal Strip for Primary Sections (All, ICU & Critical Care, Antimicrobials, General) + Clinical Risk Toggles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DrugCenterViewModel.PRIMARY_SECTIONS.forEach { sectionCode ->
                            val selected = uiState.selectedPrimarySection == sectionCode
                            val isIcuSection = sectionCode == "ICU_CRITICAL_CARE"
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.onPrimarySectionSelected(sectionCode)
                                },
                                leadingIcon = if (isIcuSection) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.MonitorHeart,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = strings.primarySectionLabel(sectionCode),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("drug_primary_section_chip_$sectionCode")
                            )
                        }

                        FilterChip(
                            selected = uiState.onlyHighAlert,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleHighAlertFilter()
                            },
                            label = {
                                Text(
                                    text = strings.highAlertFilterLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.testTag("drug_filter_high_alert")
                        )

                        FilterChip(
                            selected = uiState.onlyRenalAdjusted,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleRenalFilter()
                            },
                            label = {
                                Text(
                                    text = strings.renalDoseFilterLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("drug_filter_renal_dose")
                        )
                    }

                    // Row 2: 11 Granular ICU Subcategory Filters (shown ONLY when ICU_CRITICAL_CARE is selected)
                    if (uiState.selectedPrimarySection == "ICU_CRITICAL_CARE") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = uiState.selectedIcuSubcategory == null,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (uiState.selectedIcuSubcategory != null) {
                                        viewModel.onIcuSubcategorySelected(null)
                                    }
                                },
                                label = {
                                    Text(
                                        text = strings.icuAllSubcategoriesLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("drug_icu_sub_chip_ALL")
                            )

                            DrugCenterViewModel.ICU_SUBCATEGORIES.forEach { subCode ->
                                val isSubSelected = uiState.selectedIcuSubcategory == subCode
                                FilterChip(
                                    selected = isSubSelected,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.onIcuSubcategorySelected(subCode)
                                    },
                                    label = {
                                        Text(
                                            text = strings.icuSubcategoryLabel(subCode),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSubSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HospitalIndigoBg,
                                        selectedLabelColor = HospitalIndigo
                                    ),
                                    modifier = Modifier.testTag("drug_icu_sub_chip_$subCode")
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.filteredDrugs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalPharmacy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = strings.noResultsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.noResultsSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .testTag("drug_center_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 48.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = uiState.filteredDrugs,
                        key = { it.id },
                        contentType = { "drug_monograph_card" }
                    ) { drug ->
                        ClinicalDrugCard(
                            drug = drug,
                            strings = strings,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.openDrugMonograph(drug)
                            }
                        )
                    }

                    // Scrollable Medical Disclaimer Footer at the very end of the list (Zero Content Blocking)
                    item(key = "drug_center_scrollable_footer", contentType = "disclaimer_footer") {
                        Spacer(modifier = Modifier.height(4.dp))
                        DrugCenterPersistentDisclaimerFooter(
                            strings = strings,
                            modifier = Modifier.testTag("drug_center_persistent_footer")
                        )
                    }
                }
            }
        }
    }

    // ModalBottomSheet for full clinical monograph, interactive ICU pump calculator, and cross-source comparison
    val activeDrug = uiState.selectedDrugForSheet
    if (activeDrug != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeDrugMonograph() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            modifier = Modifier.testTag("drug_monograph_bottom_sheet")
        ) {
            DrugMonographBottomSheetContent(
                drug = activeDrug,
                strings = strings,
                onClose = { viewModel.closeDrugMonograph() }
            )
        }
    }
}

@Composable
fun DrugCenterPersistentDisclaimerFooter(
    strings: DrugCenterStrings,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = strings.persistentDisclaimerText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun pregnancyColorsForTier(tier: PregnancyRiskTier): Pair<Color, Color> {
    return when (tier) {
        PregnancyRiskTier.LOW_A -> OpenAccessEmeraldBg to OpenAccessEmerald
        PregnancyRiskTier.MODERATE_B_C -> PreprintAmberBg to PreprintAmber
        PregnancyRiskTier.HIGH_D_X -> UrgentCrimsonBg to UrgentCrimson
    }
}

@Composable
private fun sectionBadgeColors(primarySection: String): Pair<Color, Color> {
    return when (primarySection.uppercase()) {
        "ICU_CRITICAL_CARE" -> HospitalIndigoBg to HospitalIndigo
        "ANTIMICROBIALS" -> OpenAccessEmeraldBg to OpenAccessEmerald
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClinicalDrugCard(
    drug: DrugMonograph,
    strings: DrugCenterStrings,
    onClick: () -> Unit
) {
    val isHighAlert = drug.isHighAlert
    val hasInfusionProtocol = drug.infusionProtocolSpec != null || drug.sourceComparisons.isNotEmpty()
    val hasDualSources = drug.sourceComparisons.size > 1
    val hasDiscrepancy = !drug.discrepancyNote.isNullOrBlank()
    val (secBg, secFg) = sectionBadgeColors(drug.primarySection)

    val structuredBadgeText = remember(drug.id, strings) {
        when (drug.primarySection.uppercase()) {
            "ICU_CRITICAL_CARE" -> strings.icuSubcategoryLabel(drug.icuSubcategory)
            "ANTIMICROBIALS" -> drug.generalSubcategory ?: strings.sectionAntimicrobialsLabel
            else -> drug.generalSubcategory ?: strings.sectionGeneralWardLabel
        }
    }

    val vaultProfile = remember(drug.id, drug.referenceSource) {
        ReferenceDrugVaultLoader.getStructuredProfileForDrug(drug)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .animateContentSize()
            .clickable(onClick = onClick)
            .testTag("drug_card_${drug.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(
            width = if (isHighAlert) 1.5.dp else 1.dp,
            color = if (isHighAlert) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (drug.nameAr.isNotBlank()) "${drug.genericName} • ${drug.nameAr}" else drug.genericName,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (drug.tradeNames.isNotEmpty()) {
                        Text(
                            text = drug.tradeNames.joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Structured Section / ICU Subcategory Badge
                Surface(
                    color = secBg,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, secFg.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("drug_card_section_badge_${drug.id}")
                ) {
                    Text(
                        text = structuredBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = secFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            val isArabic = LocalAppStrings.current.isArabic
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (drug.isCached) {
                    Surface(
                        color = PreprintAmberBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, PreprintAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("drug_card_cached_badge_${drug.id}")
                    ) {
                        Text(
                            text = if (isArabic) HardenCacheStrings.CACHED_BADGE_AR else HardenCacheStrings.CACHED_BADGE_EN,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = PreprintAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (isArabic && drug.drugClassAr.isNotBlank()) drug.drugClassAr else drug.drugClass,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (hasInfusionProtocol) {
                    Surface(
                        color = HospitalIndigoBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = if (hasDualSources) strings.dualSourceVerifiedBadge else strings.infusionReferenceBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = HospitalIndigo,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (hasDiscrepancy) {
                    Surface(
                        color = PreprintAmberBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, PreprintAmber)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CompareArrows,
                                contentDescription = null,
                                tint = PreprintAmber,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = strings.sourceDiscrepancyBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PreprintAmber
                            )
                        }
                    }
                }

                if (isHighAlert) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = strings.highAlertBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                if (drug.hasRenalWarning) {
                    Surface(
                        color = PreprintAmberBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, PreprintAmber.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = strings.renalDoseBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = PreprintAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Verified Source Book + Exact Page Citation Badge
            Surface(
                color = OpenAccessEmeraldBg.copy(alpha = 0.85f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, OpenAccessEmerald.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drug_card_citation_badge_${drug.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = OpenAccessEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = vaultProfile.citationBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = strings.standardDosageTitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val displayedDosage = if (isArabic && drug.adultDosageAr.isNotBlank()) {
                        drug.adultDosageAr
                    } else {
                        drug.adultDosage
                    }
                    Text(
                        text = displayedDosage,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = true,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val displayedDilution = if (isArabic) {
                        drug.dilutionLabelAr.ifBlank { drug.dilutionLabelEn }
                    } else {
                        drug.dilutionLabelEn.ifBlank { drug.dilutionLabelAr }
                    }
                    if (displayedDilution.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${strings.dilutionLabelTitle}: $displayedDilution",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold,
                            color = HospitalIndigo,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (drug.hasRenalWarning && !drug.renalAdjustment.isNullOrBlank()) {
                Surface(
                    color = PreprintAmberBg.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, PreprintAmber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drug_card_crcl50_alert_${drug.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = PreprintAmber,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "CrCl < 50 mL/min: ${drug.renalAdjustment}",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold,
                            color = PreprintAmber,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrugMonographBottomSheetContent(
    drug: DrugMonograph,
    strings: DrugCenterStrings,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val isArabic = LocalAppStrings.current.isArabic
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    val vaultProfile = remember(drug.id, drug.referenceSource) {
        ReferenceDrugVaultLoader.getStructuredProfileForDrug(drug)
    }
    val clipboardManager = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var copiedBannerVisible by remember(drug.id) { mutableStateOf(false) }
    var pdfStatusText by remember(drug.id) { mutableStateOf("") }
    var activeCalcSummaryLines by remember(drug.id) { mutableStateOf<List<String>>(emptyList()) }
    var activeCalcWarningLine by remember(drug.id) { mutableStateOf<String?>(null) }
    var pendingPdfPayload by remember(drug.id) { mutableStateOf<ClinicalPdfReportPayload?>(null) }

    val showInfusionCalculator = drug.primarySection.equals("ICU_CRITICAL_CARE", ignoreCase = true) ||
        drug.infusionProtocolSpec != null ||
        drug.sourceComparisons.isNotEmpty()

    val createMonographPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val payload = pendingPdfPayload
        if (uri != null && payload != null) {
            val ok = ClinicalPdfExporter.exportToUri(context, uri, payload)
            pdfStatusText = if (ok) strings.exportedMonographPdfMessage else strings.exportMonographPdfErrorMessage
        }
    }

    fun triggerMonographPdfExport() {
        val payload = buildDrugMonographPdfPayload(
            drug = drug,
            strings = strings,
            infusionCalculationLines = activeCalcSummaryLines,
            infusionCeilingWarning = activeCalcWarningLine
        )
        pendingPdfPayload = payload
        val fileName = ClinicalPdfExporter.buildSuggestedFileName(
            prefix = "AlAnhar_Monograph_Infusion",
            identifier = drug.genericName
        )
        createMonographPdfLauncher.launch(fileName)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .animateContentSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header block
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Medication,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (drug.nameAr.isNotBlank()) "${drug.genericName}\n${drug.nameAr}" else drug.genericName,
                    style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val classText = if (isArabic && drug.drugClassAr.isNotBlank()) {
                    "${drug.drugClassAr} • ${drug.drugClass}"
                } else {
                    drug.drugClass
                }
                Text(
                    text = "${drug.tradeNames.joinToString(", ")} — $classText",
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (drug.isCached) {
            CachedContentBanner(
                isArabic = isArabic,
                lastUpdated = drug.cachedAtLabel,
                testTag = "drug_monograph_cached_banner_${drug.id}"
            )
        }

        // Verified Citation Badge + Authority Hierarchy Badge in Monograph Sheet
        Surface(
            color = OpenAccessEmeraldBg.copy(alpha = 0.9f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, OpenAccessEmerald.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("monograph_verified_citation_banner")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = OpenAccessEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = vaultProfile.citationBadgeText,
                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald
                    )
                }
                val authorityText = when (vaultProfile.authorityTier) {
                    ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE -> refStrings.authorityTierHandbookBadge
                    ReferenceAuthorityTier.MARINO_ICU -> refStrings.authorityTierMarinoBadge
                    ReferenceAuthorityTier.SPECIALIZED_PHARMACOLOGY_GUIDE -> refStrings.authorityTierSpecializedBadge
                }
                Text(
                    text = authorityText,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // One-Click Copy Clinical Monograph (De-identified via ClinicalSecurityGuard)
        OutlinedButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                val safeSummary = drug.formatForClipboard()
                clipboardManager.setText(AnnotatedString(safeSummary))
                copiedBannerVisible = true
            },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("copy_drug_monograph_button")
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = strings.copyMonographButton,
                fontWeight = FontWeight.Bold
            )
        }

        // Official PDF Export Button for Drug Monograph & Infusion Calculation
        OutlinedButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                triggerMonographPdfExport()
            },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.5.dp, HospitalIndigo),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("export_drug_monograph_pdf_button")
        ) {
            Icon(
                imageVector = Icons.Default.PictureAsPdf,
                contentDescription = null,
                tint = HospitalIndigo,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = strings.exportMonographPdfButton,
                fontWeight = FontWeight.Bold,
                color = HospitalIndigo
            )
        }

        if (pdfStatusText.isNotBlank()) {
            Surface(
                color = OpenAccessEmeraldBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, OpenAccessEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exported_monograph_pdf_confirmation")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = OpenAccessEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = pdfStatusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald
                    )
                }
            }
        }

        if (copiedBannerVisible) {
            Surface(
                color = OpenAccessEmeraldBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, OpenAccessEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("copied_monograph_confirmation")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = OpenAccessEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.copiedMonographMessage,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald
                    )
                }
            }
        }

        // Black Box Warning Banner
        val blackBox = drug.blackBoxWarning
        if (!blackBox.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = strings.blackBoxHeader,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = blackBox,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        HorizontalDivider()

        // Interactive Weight-Based Live Dosage, Bolus & Continuous Infusion Calculator (All Drugs)
        WeightBasedLiveDosageCalculatorCard(
            drug = drug,
            profile = vaultProfile,
            refStrings = refStrings
        )

        // Structured ICU Drug Vault Profile Card
        StructuredDrugVaultProfileCard(
            profile = vaultProfile,
            refStrings = refStrings
        )

        HorizontalDivider()

        // Interactive ICU Infusion Pump Calculator & IBW/AdjBW Weight Engine
        if (showInfusionCalculator) {
            IcuInteractiveInfusionCalculatorCard(
                drug = drug,
                strings = strings,
                onCalculationSnapshotChanged = { lines, ceilingWarn ->
                    activeCalcSummaryLines = lines
                    activeCalcWarningLine = ceilingWarn
                },
                onExportPdfClicked = { triggerMonographPdfExport() }
            )
            HorizontalDivider()
        }

        // Cross-Source Scientific Reference Comparison Section (Ghourab 2016 vs. Hassan ICU)
        if (drug.sourceComparisons.isNotEmpty()) {
            IcuSourceComparisonSection(
                sources = drug.sourceComparisons,
                discrepancyNote = drug.discrepancyNote,
                strings = strings
            )
            HorizontalDivider()
        }

        val primaryAdultDoseText = buildString {
            if (isArabic && drug.adultDosageAr.isNotBlank()) {
                appendLine(drug.adultDosageAr)
                if (drug.adultDosage.isNotBlank() && drug.adultDosage != drug.adultDosageAr) {
                    appendLine(drug.adultDosage)
                }
            } else {
                appendLine(drug.adultDosage)
                if (drug.adultDosageAr.isNotBlank()) {
                    appendLine(drug.adultDosageAr)
                }
            }
        }.trim()

        MonographSectionCard(
            title = strings.standardDosageTitle,
            content = primaryAdultDoseText,
            accentColor = MaterialTheme.colorScheme.primary
        )

        val sheetDilutionText = buildString {
            if (isArabic && drug.dilutionLabelAr.isNotBlank()) appendLine(drug.dilutionLabelAr)
            if (drug.dilutionLabelEn.isNotBlank()) appendLine(drug.dilutionLabelEn)
            if (!isArabic && drug.dilutionLabelAr.isNotBlank()) appendLine(drug.dilutionLabelAr)
        }.trim()

        if (sheetDilutionText.isNotBlank()) {
            MonographSectionCard(
                title = strings.dilutionLabelTitle,
                content = sheetDilutionText,
                accentColor = HospitalIndigo
            )
        }

        MonographSectionCard(
            title = strings.pediatricDosageTitle,
            content = drug.pediatricDosage,
            accentColor = MaterialTheme.colorScheme.secondary
        )

        MonographSectionCard(
            title = strings.renalAdjustmentTitle,
            content = drug.renalAdjustment,
            accentColor = PreprintAmber
        )

        if (drug.renalAdjustments.isNotEmpty()) {
            Surface(
                color = PreprintAmberBg.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, PreprintAmber.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("monograph_crcl_stages_card_${drug.id}")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.crclStagesTitle,
                        style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = PreprintAmber
                    )
                    drug.renalAdjustments.forEach { stage ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PreprintAmber.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stage.crclStage,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = HospitalIndigo
                                )
                                val stageRec = if (isArabic && stage.recommendationAr.isNotBlank()) {
                                    "${stage.recommendationAr}\n${stage.recommendationEn}"
                                } else {
                                    listOf(stage.recommendationEn, stage.recommendationAr)
                                        .filter { it.isNotBlank() }
                                        .joinToString("\n")
                                }
                                Text(
                                    text = stageRec,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    val dialysisText = listOf(
                        if (isArabic) drug.dialysisNoteAr else drug.dialysisNoteEn,
                        if (isArabic) drug.dialysisNoteEn else drug.dialysisNoteAr
                    ).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    if (dialysisText.isNotBlank()) {
                        HorizontalDivider(color = PreprintAmber.copy(alpha = 0.3f))
                        Text(
                            text = strings.dialysisNoteTitle,
                            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.Bold,
                            color = PreprintAmber
                        )
                        Text(
                            text = dialysisText,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        val combinedIndications = if (isArabic && drug.indicationsAr.isNotEmpty()) {
            (drug.indicationsAr + drug.indications).distinct()
        } else {
            (drug.indications + drug.indicationsAr).distinct()
        }
        if (combinedIndications.isNotEmpty()) {
            MonographSectionCard(
                title = strings.administrationNotesTitle,
                content = combinedIndications.joinToString("\n• ", prefix = "• "),
                accentColor = MaterialTheme.colorScheme.primary
            )
        }

        if (drug.contraindications.isNotEmpty()) {
            MonographSectionCard(
                title = strings.contraindicationsTitle,
                content = drug.contraindications.joinToString("\n• ", prefix = "• "),
                accentColor = MaterialTheme.colorScheme.error
            )
        }

        if (drug.adverseEffects.isNotEmpty()) {
            MonographSectionCard(
                title = strings.adverseEffectsTitle,
                content = drug.adverseEffects.joinToString("\n• ", prefix = "• "),
                accentColor = MaterialTheme.colorScheme.secondary
            )
        }

        // Pregnancy & Lactation shown ONLY inside ModalBottomSheet and ONLY when verified
        if (drug.hasVerifiedPregnancyCategory) {
            val (pregBg, pregFg) = pregnancyColorsForTier(drug.pregnancyRiskTier)
            Surface(
                color = pregBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, pregFg),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("monograph_verified_pregnancy_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${strings.pregnancyLactationTitle}: Category ${drug.normalizedPregnancyCategory}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = pregFg
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = pregFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${strings.clinicalReferenceTitle}: ${drug.referenceSource}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${strings.clinicalReferenceTitle}: ${drug.referenceSource}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Mandatory disclaimer inside bottom sheet as well
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.persistentDisclaimerText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClose()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("close_drug_monograph_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = strings.closeSheetButton,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun IcuInteractiveInfusionCalculatorCard(
    drug: DrugMonograph,
    strings: DrugCenterStrings,
    onCalculationSnapshotChanged: (List<String>, String?) -> Unit = { _, _ -> },
    onExportPdfClicked: () -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val calcScope = rememberCoroutineScope()
    val weightBringRequester = remember { BringIntoViewRequester() }
    val heightBringRequester = remember { BringIntoViewRequester() }
    val doseBringRequester = remember { BringIntoViewRequester() }
    val concBringRequester = remember { BringIntoViewRequester() }

    val initialDilution = drug.infusionProtocolSpec?.standardDilutions?.firstOrNull()
    val initialConcValue = initialDilution?.finalConcentrationValue?.toString() ?: "100.0"
    val initialConcUnit = initialDilution?.finalConcentrationUnit?.ifBlank { "mcg/mL" } ?: "mcg/mL"
    val initialDoseUnit = drug.infusionProtocolSpec?.rateUnitOptions?.firstOrNull()
        ?: drug.dosingCalculatorSpec?.doseUnit?.ifBlank { "mcg/kg/min" }
        ?: "mcg/kg/min"
    val initialDoseVal = (drug.infusionProtocolSpec?.minRate
        ?: drug.dosingCalculatorSpec?.defaultDoseMin
        ?: 0.1).toString()

    var weightText by remember(drug.id) { mutableStateOf("70") }
    var showIbwCalculator by remember(drug.id) { mutableStateOf(false) }
    var heightCmText by remember(drug.id) { mutableStateOf("170") }
    var isFemale by remember(drug.id) { mutableStateOf(false) }

    var selectedDoseUnit by remember(drug.id) { mutableStateOf(initialDoseUnit) }
    var desiredDoseText by remember(drug.id) { mutableStateOf(initialDoseVal) }
    var concentrationText by remember(drug.id) { mutableStateOf(initialConcValue) }
    var selectedConcUnit by remember(drug.id) { mutableStateOf(initialConcUnit) }
    var copiedCalcVisible by remember(drug.id) { mutableStateOf(false) }

    val parsedWeight = weightText.toDoubleOrNull() ?: 0.0
    val parsedHeight = heightCmText.toDoubleOrNull() ?: 0.0
    val parsedDose = desiredDoseText.toDoubleOrNull() ?: 0.0
    val parsedConc = concentrationText.toDoubleOrNull() ?: 0.0

    val weightMetrics = remember(parsedHeight, parsedWeight, isFemale) {
        ClinicalDosageEngine.calculateClinicalBodyWeights(
            heightCm = parsedHeight,
            actualWeightKg = parsedWeight,
            isFemale = isFemale
        )
    }

    val infusionResult = remember(
        parsedDose,
        selectedDoseUnit,
        parsedWeight,
        parsedConc,
        selectedConcUnit,
        drug.id
    ) {
        ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = parsedDose,
            doseUnit = selectedDoseUnit,
            weightKg = parsedWeight,
            concentrationValue = parsedConc,
            concentrationUnit = selectedConcUnit,
            minReferenceDose = drug.infusionProtocolSpec?.minRate ?: drug.dosingCalculatorSpec?.defaultDoseMin,
            maxReferenceDose = drug.infusionProtocolSpec?.maxRate ?: drug.dosingCalculatorSpec?.defaultDoseMax
        )
    }

    LaunchedEffect(
        parsedWeight,
        parsedHeight,
        isFemale,
        parsedDose,
        selectedDoseUnit,
        parsedConc,
        selectedConcUnit,
        infusionResult,
        weightMetrics
    ) {
        val calcLines = buildList {
            add("Active Dosing Weight: ${String.format(Locale.US, "%.1f", parsedWeight)} kg")
            if (weightMetrics.isValid) {
                add(
                    "Devine Ideal Body Weight (IBW): ${
                        String.format(Locale.US, "%.1f", weightMetrics.idealBodyWeightKg)
                    } kg  •  Adjusted Body Weight (AdjBW): ${
                        String.format(Locale.US, "%.1f", weightMetrics.adjustedBodyWeightKg)
                    } kg"
                )
            }
            add("Target Dose: $parsedDose $selectedDoseUnit")
            add("Solution Concentration: $parsedConc $selectedConcUnit")
            add(
                "Calculated Pump Rate: ${
                    String.format(Locale.US, "%.2f", infusionResult.pumpRateMlPerHr)
                } mL/hr  •  Equivalent Macro-Drip (20 gtt/mL): ${
                    String.format(Locale.US, "%.1f", infusionResult.dropRateGttPerMin20)
                } gtt/min"
            )
        }
        val ceilingWarn = if (infusionResult.isAboveReferenceMax) {
            "CRITICAL CEILING ALERT: Entered dose ($parsedDose $selectedDoseUnit) exceeds reference maximum ceiling (${infusionResult.maxReferenceDose} $selectedDoseUnit)"
        } else null
        onCalculationSnapshotChanged(calcLines, ceilingWarn)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, HospitalIndigo),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("icu_interactive_infusion_calculator_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Calculate,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = strings.calcCardTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HospitalIndigo
                    )
                    Text(
                        text = strings.calcCardSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Quick Patient Weight Chips (50, 60, 70, 80, 90, 100 kg)
            Text(
                text = strings.calcQuickWeightLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(50, 60, 70, 80, 90, 100).forEach { kg ->
                    val isSelected = weightText.trim() == kg.toString()
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            weightText = kg.toString()
                        },
                        label = {
                            Text(
                                text = "${kg} kg",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("calc_quick_weight_chip_$kg")
                    )
                }
            }

            // Manual Weight Input + Toggle IBW/AdjBW Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = { Text(strings.calcWeightInputLabel) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Next) }
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewRequester(weightBringRequester)
                        .onFocusEvent { state ->
                            if (state.isFocused) {
                                calcScope.launch { weightBringRequester.bringIntoView() }
                            }
                        }
                        .testTag("calc_weight_input")
                )

                FilterChip(
                    selected = showIbwCalculator,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showIbwCalculator = !showIbwCalculator
                    },
                    label = {
                        Text(
                            text = "IBW / AdjBW",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("calc_toggle_ibw_button")
                )
            }

            // Optional Devine IBW & AdjBW Calculator Panel
            if (showIbwCalculator) {
                Surface(
                    color = HospitalIndigoBg.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calc_ibw_adjbw_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.calcToggleIbwSectionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = HospitalIndigo
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = heightCmText,
                                onValueChange = { heightCmText = it },
                                label = { Text(strings.calcHeightInputLabel) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Next) }
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(heightBringRequester)
                                    .onFocusEvent { state ->
                                        if (state.isFocused) {
                                            calcScope.launch { heightBringRequester.bringIntoView() }
                                        }
                                    }
                                    .testTag("calc_height_input")
                            )

                            FilterChip(
                                selected = !isFemale,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isFemale = false
                                },
                                label = { Text(strings.calcMaleLabel, style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("calc_sex_male_chip")
                            )

                            FilterChip(
                                selected = isFemale,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isFemale = true
                                },
                                label = { Text(strings.calcFemaleLabel, style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("calc_sex_female_chip")
                            )
                        }

                        if (weightMetrics.isValid) {
                            val ibwFormatted = String.format(Locale.US, "%.1f", weightMetrics.idealBodyWeightKg)
                            val adjBwFormatted = String.format(Locale.US, "%.1f", weightMetrics.adjustedBodyWeightKg)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "${strings.calcIbwResultLabel} $ibwFormatted kg",
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        fontWeight = FontWeight.Bold,
                                        softWrap = true
                                    )
                                    Text(
                                        text = "${strings.calcAdjBwResultLabel} $adjBwFormatted kg",
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        fontWeight = FontWeight.Bold,
                                        color = HospitalIndigo,
                                        softWrap = true
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            weightText = ibwFormatted
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("calc_apply_ibw_button")
                                    ) {
                                        Text(strings.calcUseIbwButton, style = MaterialTheme.typography.labelSmall)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            weightText = adjBwFormatted
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("calc_apply_adjbw_button")
                                    ) {
                                        Text(strings.calcUseAdjBwButton, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }

                            if (weightMetrics.isObesityAdjustmentRecommended) {
                                Text(
                                    text = strings.calcObesityFlagNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PreprintAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Reference Dilution Presets (if available for this drug)
            val presetDilutions = drug.infusionProtocolSpec?.standardDilutions.orEmpty()
            if (presetDilutions.isNotEmpty()) {
                Text(
                    text = strings.calcPresetDilutionsLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetDilutions.forEachIndexed { idx, option ->
                        val concVal = option.finalConcentrationValue
                        val concUnit = option.finalConcentrationUnit.ifBlank { "mcg/mL" }
                        if (concVal != null) {
                            val isPresetActive = concentrationText == concVal.toString() &&
                                selectedConcUnit.equals(concUnit, ignoreCase = true)
                            FilterChip(
                                selected = isPresetActive,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    concentrationText = concVal.toString()
                                    selectedConcUnit = concUnit
                                },
                                label = {
                                    Text(
                                        text = "${option.totalDrugAmount} / ${option.finalVolumeMl?.toInt() ?: 50}mL (${concVal} $concUnit)",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("calc_preset_dilution_$idx")
                            )
                        }
                    }
                }
            }

            // Dose Unit Selector Chips
            Text(
                text = strings.calcDoseUnitLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("mcg/kg/min", "mg/kg/hr", "units/kg/hr", "mcg/min", "mg/hr").forEach { unit ->
                    val isSelected = selectedDoseUnit.equals(unit, ignoreCase = true) ||
                        (unit == "units/kg/hr" && selectedDoseUnit.equals("IU/kg/hr", ignoreCase = true))
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedDoseUnit = unit
                        },
                        label = {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("calc_dose_unit_chip_$unit")
                    )
                }
            }

            // Desired Dose & Solution Concentration Inputs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = desiredDoseText,
                    onValueChange = { desiredDoseText = it },
                    label = {
                        Text(
                            text = "${strings.calcDesiredDoseLabel} ($selectedDoseUnit)",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            softWrap = true
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Next) }
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewRequester(doseBringRequester)
                        .onFocusEvent { state ->
                            if (state.isFocused) {
                                calcScope.launch { doseBringRequester.bringIntoView() }
                            }
                        }
                        .testTag("calc_desired_dose_input")
                )

                OutlinedTextField(
                    value = concentrationText,
                    onValueChange = { concentrationText = it },
                    label = {
                        Text(
                            text = "${strings.calcConcentrationLabel} ($selectedConcUnit)",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            softWrap = true
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewRequester(concBringRequester)
                        .onFocusEvent { state ->
                            if (state.isFocused) {
                                calcScope.launch { concBringRequester.bringIntoView() }
                            }
                        }
                        .testTag("calc_concentration_input")
                )
            }

            // Concentration Unit Chips (mcg/mL, mg/mL, IU/mL)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.calcConcentrationUnitLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
                listOf("mcg/mL", "mg/mL", "IU/mL").forEach { cUnit ->
                    val selected = selectedConcUnit.equals(cUnit, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedConcUnit = cUnit
                        },
                        label = {
                            Text(
                                text = cUnit,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("calc_conc_unit_chip_$cUnit")
                    )
                }
            }

            // Live Pump Rate Output Box
            val resultBg = if (infusionResult.isAboveReferenceMax) {
                UrgentCrimsonBg
            } else {
                HospitalIndigoBg
            }
            val resultFg = if (infusionResult.isAboveReferenceMax) {
                UrgentCrimson
            } else {
                HospitalIndigo
            }

            Surface(
                color = resultBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.5.dp, resultFg),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("calc_pump_rate_result_box")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = strings.calcPumpRateResultLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = resultFg
                    )
                    val formattedRate = if (infusionResult.isValid) {
                        String.format(Locale.US, "%.2f mL/hr", infusionResult.pumpRateMlPerHr)
                    } else {
                        "0.00 mL/hr"
                    }
                    val formattedDrops = if (infusionResult.isValid) {
                        String.format(Locale.US, "%.1f gtt/min", infusionResult.dropRateGttPerMin20)
                    } else {
                        "0.0 gtt/min"
                    }
                    Text(
                        text = formattedRate,
                        style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = resultFg,
                        softWrap = true,
                        modifier = Modifier.testTag("calc_pump_rate_value_text")
                    )
                    Text(
                        text = "${strings.calcDropRateResultLabel} $formattedDrops",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = true
                    )

                    if (infusionResult.isAboveReferenceMax) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag("calc_above_max_warning_banner")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = UrgentCrimson,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.calcAboveMaxWarningBanner,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = UrgentCrimson
                            )
                        }
                    }
                }
            }

            // Copy De-identified Infusion Calculation Summary Button
            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val summary = buildString {
                        appendLine("AL-ANHAR ICU INFUSION PUMP CALCULATION")
                        appendLine("Medication: ${drug.genericName} (${drug.id})")
                        appendLine("Dosing Weight: ${parsedWeight} kg")
                        appendLine("Target Dose: ${parsedDose} $selectedDoseUnit")
                        appendLine("Solution Concentration: ${parsedConc} $selectedConcUnit")
                        appendLine(
                            "Resulting Pump Rate: ${
                                String.format(
                                    Locale.US,
                                    "%.2f",
                                    infusionResult.pumpRateMlPerHr
                                )
                            } mL/hr"
                        )
                        if (infusionResult.isAboveReferenceMax) {
                            appendLine("ALERT: Dose exceeds reference ceiling (${infusionResult.maxReferenceDose} $selectedDoseUnit)")
                        }
                    }.trimEnd()
                    val safeSummary = ClinicalSecurityGuard.deIdentifyPatientText(summary)
                    clipboardManager.setText(AnnotatedString(safeSummary))
                    copiedCalcVisible = true
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("calc_copy_summary_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = strings.calcCopySummaryButton,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Export Official Monograph & Infusion Calculation PDF Button
            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onExportPdfClicked()
                },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.2.dp, HospitalIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("calc_export_pdf_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = strings.exportMonographPdfButton,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = HospitalIndigo
                )
            }

            if (copiedCalcVisible) {
                Text(
                    text = strings.calcCopiedSummaryMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = OpenAccessEmerald,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = strings.calcHelperDisclaimer,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun buildDrugMonographPdfPayload(
    drug: DrugMonograph,
    strings: DrugCenterStrings,
    infusionCalculationLines: List<String>,
    infusionCeilingWarning: String?
): ClinicalPdfReportPayload {
    val combinedWarning = buildList {
        if (!drug.blackBoxWarning.isNullOrBlank()) add("BLACK BOX / HIGH-ALERT: ${drug.blackBoxWarning}")
        if (!infusionCeilingWarning.isNullOrBlank()) add(infusionCeilingWarning)
        if (!drug.discrepancyNote.isNullOrBlank()) add("SOURCE DISCREPANCY: ${drug.discrepancyNote}")
    }.joinToString(" | ").ifBlank { null }

    val sections = mutableListOf<ClinicalPdfSection>()

    sections.add(
        ClinicalPdfSection(
            sectionTitle = "Medication Identification & Classification / التصنيف الدوائي والسريري",
            lines = buildList {
                add("Generic Name: ${drug.genericName} (${drug.id})")
                if (drug.tradeNames.isNotEmpty()) {
                    add("Trade / Brand Names: ${drug.tradeNames.joinToString(", ")}")
                }
                add("Primary Track: ${strings.primarySectionLabel(drug.primarySection)}")
                if (!drug.icuSubcategory.isNullOrBlank()) {
                    add("ICU Subcategory: ${strings.icuSubcategoryLabel(drug.icuSubcategory)}")
                }
                add("Therapeutic Class: ${drug.drugClass}")
                if (drug.hasVerifiedPregnancyCategory) {
                    add("Verified Pregnancy Category: Category ${drug.normalizedPregnancyCategory}")
                }
                add("Authoritative Reference: ${drug.referenceSource}")
            }
        )
    )

    if (infusionCalculationLines.isNotEmpty()) {
        sections.add(
            ClinicalPdfSection(
                sectionTitle = "Active ICU Infusion Pump & Weight Calculation / نتيجة حاسبة التسريب والوزن",
                lines = infusionCalculationLines
            )
        )
    }

    if (drug.sourceComparisons.isNotEmpty()) {
        val sourceLines = mutableListOf<String>()
        sourceLines.add(strings.ghourab70kgBaselineNote)
        if (!drug.discrepancyNote.isNullOrBlank()) {
            sourceLines.add("Discrepancy Alert: ${drug.discrepancyNote}")
        }
        drug.sourceComparisons.forEach { src ->
            sourceLines.add("[${src.sourceId}] ${src.sourceTitle}")
            if (src.preparationAndDilution.isNotBlank()) {
                sourceLines.add("  Preparation & Dilution: ${src.preparationAndDilution}")
            }
            if (src.finalConcentration.isNotBlank()) {
                sourceLines.add("  Final Concentration: ${src.finalConcentration}")
            }
            if (src.dosingRangeAndTitration.isNotBlank()) {
                sourceLines.add("  Dosing & Titration: ${src.dosingRangeAndTitration}")
            }
            if (src.maxDoseAndPrecautions.isNotBlank()) {
                sourceLines.add("  Max Dose & Precautions: ${src.maxDoseAndPrecautions}")
            }
        }
        sections.add(
            ClinicalPdfSection(
                sectionTitle = "ICU Reference Comparison (Ghourab 2016 vs. Hassan ICU) / مقارنة المراجع العلمية",
                lines = sourceLines
            )
        )
    }

    sections.add(
        ClinicalPdfSection(
            sectionTitle = "Dosing & Renal Adjustment Protocols / الجرعات وتعديل وظائف الكلى",
            lines = buildList {
                if (drug.nameAr.isNotBlank()) add("Arabic Name: ${drug.nameAr}")
                add("Adult Dosage: ${drug.adultDosage}")
                if (drug.adultDosageAr.isNotBlank()) add("الجرعة القياسية: ${drug.adultDosageAr}")
                if (drug.dilutionLabelEn.isNotBlank() || drug.dilutionLabelAr.isNotBlank()) {
                    add("IV Dilution: ${listOf(drug.dilutionLabelEn, drug.dilutionLabelAr).filter { it.isNotBlank() }.joinToString(" | ")}")
                }
                add("Pediatric Dosage: ${drug.pediatricDosage}")
                add("Renal Dose Adjustment: ${drug.renalAdjustment}")
                drug.renalAdjustments.forEach { stage ->
                    add("  • ${stage.crclStage}: ${stage.recommendationEn}${if (stage.recommendationAr.isNotBlank()) " / ${stage.recommendationAr}" else ""}")
                }
                if (drug.dialysisNoteEn.isNotBlank() || drug.dialysisNoteAr.isNotBlank()) {
                    add("Dialysis (HD / CRRT): ${listOf(drug.dialysisNoteEn, drug.dialysisNoteAr).filter { it.isNotBlank() }.joinToString(" | ")}")
                }
            }
        )
    )

    if (drug.indications.isNotEmpty() || drug.contraindications.isNotEmpty() || drug.adverseEffects.isNotEmpty()) {
        sections.add(
            ClinicalPdfSection(
                sectionTitle = "Indications, Contraindications & Adverse Effects / الاستطبابات والمحاذير",
                lines = buildList {
                    if (drug.indications.isNotEmpty()) {
                        add("Indications: ${drug.indications.joinToString("; ")}")
                    }
                    if (drug.contraindications.isNotEmpty()) {
                        add("Contraindications: ${drug.contraindications.joinToString("; ")}")
                    }
                    if (drug.adverseEffects.isNotEmpty()) {
                        add("Adverse Effects: ${drug.adverseEffects.joinToString("; ")}")
                    }
                }
            )
        )
    }

    sections.add(
        ClinicalPdfSection(
            sectionTitle = "Mandatory Clinical & Pharmacological Disclaimer / التنبيه الطبي والدوائي الإلزامي",
            lines = listOf(strings.persistentDisclaimerText)
        )
    )

    return ClinicalPdfReportPayload(
        documentTitleAr = "بطاقة الدواء السريرية وبروتوكول التسريب — ${drug.genericName}",
        documentTitleEn = "Official Clinical Monograph & Infusion Report — ${drug.genericName}",
        categoryBadge = "ICU INFUSION & DOSAGE REPORT",
        sections = sections,
        warningBanner = combinedWarning
    )
}

@Composable
private fun IcuSourceComparisonSection(
    sources: List<ClinicalSourceReference>,
    discrepancyNote: String?,
    strings: DrugCenterStrings
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("icu_source_comparison_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = strings.sourceComparisonSectionTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        // 70 kg baseline & non-automated reference documentation banner
        Surface(
            color = HospitalIndigoBg,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.ghourab70kgBaselineNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = HospitalIndigo,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Prominent Discrepancy Alert when sources differ
        if (!discrepancyNote.isNullOrBlank()) {
            Surface(
                color = PreprintAmberBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.5.dp, PreprintAmber),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("icu_source_discrepancy_banner")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CompareArrows,
                            contentDescription = null,
                            tint = PreprintAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.discrepancyAlertHeader,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = PreprintAmber
                        )
                    }
                    Text(
                        text = discrepancyNote,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Individual Reference Cards (Ghourab 2016 and Hassan ICU Infusion)
        sources.forEach { source ->
            val isGhourab = source.sourceId.uppercase().contains("GHOURAB")
            val badgeBg = if (isGhourab) HospitalIndigoBg else OpenAccessEmeraldBg
            val badgeFg = if (isGhourab) HospitalIndigo else OpenAccessEmerald

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("icu_source_card_${source.sourceId}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = source.sourceId,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    Text(
                        text = source.sourceTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (source.preparationAndDilution.isNotBlank()) {
                        SourceFieldRow(
                            label = strings.sourcePreparationLabel,
                            value = source.preparationAndDilution
                        )
                    }

                    if (source.finalConcentration.isNotBlank()) {
                        SourceFieldRow(
                            label = strings.sourceConcentrationLabel,
                            value = source.finalConcentration
                        )
                    }

                    if (source.dosingRangeAndTitration.isNotBlank()) {
                        SourceFieldRow(
                            label = strings.sourceDosingTitrationLabel,
                            value = source.dosingRangeAndTitration
                        )
                    }

                    if (source.maxDoseAndPrecautions.isNotBlank()) {
                        SourceFieldRow(
                            label = strings.sourcePrecautionsLabel,
                            value = source.maxDoseAndPrecautions
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceFieldRow(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MonographSectionCard(
    title: String,
    content: String,
    accentColor: Color
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = content,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = true
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun WeightBasedLiveDosageCalculatorCard(
    drug: DrugMonograph,
    profile: StructuredDrugVaultProfile,
    refStrings: ReferenceClinicalStrings
) {
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val calcScope = rememberCoroutineScope()
    val weightBringIntoView = remember { BringIntoViewRequester() }

    var patientWeightKgText by remember(drug.id) { mutableStateOf("70") }
    val parsedWeightKg = patientWeightKgText.replace(',', '.').toDoubleOrNull() ?: 0.0

    val liveDosage = remember(
        parsedWeightKg,
        profile.defaultStandardDoseMgPerKg,
        profile.defaultBolusDoseMgPerKg,
        profile.defaultInfusionMcgPerKgPerMin,
        profile.defaultConcentrationMcgPerMl
    ) {
        ClinicalDosageEngine.calculateWeightBasedLiveDosage(
            weightKg = parsedWeightKg,
            standardDoseMgPerKg = profile.defaultStandardDoseMgPerKg,
            bolusDoseMgPerKg = profile.defaultBolusDoseMgPerKg,
            infusionRateMcgPerKgPerMin = profile.defaultInfusionMcgPerKgPerMin,
            solutionConcentrationMcgPerMl = profile.defaultConcentrationMcgPerMl
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("weight_based_live_dosage_card_${drug.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Calculate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = refStrings.weightBasedDosageEngineTitle,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = refStrings.weightBasedDosageEngineSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Quick Patient Weight Presets (48.dp touch target via minimumInteractiveComponentSize)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(50, 60, 70, 80, 90, 100).forEach { kg ->
                    val isSelected = patientWeightKgText.trim() == kg.toString()
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            patientWeightKgText = kg.toString()
                        },
                        label = {
                            Text(
                                text = "$kg kg",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("live_dosage_weight_chip_$kg")
                    )
                }
            }

            OutlinedTextField(
                value = patientWeightKgText,
                onValueChange = { patientWeightKgText = it },
                label = {
                    Text(
                        text = refStrings.patientWeightKgLabel,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content)
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() }
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .bringIntoViewRequester(weightBringIntoView)
                    .onFocusEvent { state ->
                        if (state.isFocused) {
                            calcScope.launch { weightBringIntoView.bringIntoView() }
                        }
                    }
                    .testTag("live_dosage_weight_input")
            )

            // Live Computed Weight-Based Outputs
            Surface(
                color = HospitalIndigoBg.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_dosage_computed_panel")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val totalDoseStr = if (liveDosage.isValid) {
                        String.format(
                            Locale.US,
                            "%.1f mg (%.2f mg/kg × %.1f kg)",
                            liveDosage.totalStandardDoseMg,
                            profile.defaultStandardDoseMgPerKg,
                            liveDosage.weightKg
                        )
                    } else "0.0 mg"

                    val loadingBolusStr = if (liveDosage.isValid) {
                        String.format(
                            Locale.US,
                            "%.1f mg (%.2f mg/kg × %.1f kg)",
                            liveDosage.loadingBolusDoseMg,
                            profile.defaultBolusDoseMgPerKg,
                            liveDosage.weightKg
                        )
                    } else "0.0 mg"

                    val mlPerHrStr = if (liveDosage.isValid) {
                        String.format(Locale.US, "%.2f ml/hr", liveDosage.continuousInfusionMlPerHr)
                    } else "0.00 ml/hr"

                    val mgPerKgPerHrStr = if (liveDosage.isValid) {
                        String.format(Locale.US, "%.3f mg/kg/hr", liveDosage.continuousInfusionMgPerKgPerHr)
                    } else "0.000 mg/kg/hr"

                    val mcgPerKgPerMinStr = if (liveDosage.isValid) {
                        String.format(Locale.US, "%.2f mcg/kg/min", liveDosage.continuousInfusionMcgPerKgPerMin)
                    } else "0.00 mcg/kg/min"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = refStrings.computedTotalSingleDoseLabel,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = totalDoseStr,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = HospitalIndigo,
                            modifier = Modifier.testTag("live_dosage_total_dose_value")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = refStrings.computedLoadingBolusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = loadingBolusStr,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = OpenAccessEmerald,
                            modifier = Modifier.testTag("live_dosage_bolus_value")
                        )
                    }

                    HorizontalDivider(color = HospitalIndigo.copy(alpha = 0.25f))

                    Text(
                        text = refStrings.computedContinuousInfusionLabel,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = HospitalIndigo
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "${refStrings.rateMlPerHrLabel} $mlPerHrStr",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = HospitalIndigo,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("live_dosage_ml_hr_value")
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${refStrings.rateMgPerKgPerHrLabel} $mgPerKgPerHrStr",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("live_dosage_mg_kg_hr_value")
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${refStrings.rateMcgPerKgPerMinLabel} $mcgPerKgPerMinStr",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("live_dosage_mcg_kg_min_value")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredDrugVaultProfileCard(
    profile: StructuredDrugVaultProfile,
    refStrings: ReferenceClinicalStrings
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("structured_drug_vault_profile_${profile.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = refStrings.structuredProfileHeader,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            StructuredProfileFieldRow(
                label = refStrings.genericNameLabel,
                value = profile.genericName
            )

            if (profile.primaryIndications.isNotEmpty()) {
                StructuredProfileFieldRow(
                    label = refStrings.primaryIndicationsLabel,
                    value = profile.primaryIndications.joinToString(" • ")
                )
            }

            StructuredProfileFieldRow(
                label = refStrings.standardAndLoadingDoseLabel,
                value = profile.standardAndLoadingDose
            )

            StructuredProfileFieldRow(
                label = refStrings.infusionAndTitrationLabel,
                value = profile.infusionAndTitrationProtocol
            )

            if (profile.criticalWarnings.isNotEmpty()) {
                StructuredProfileFieldRow(
                    label = refStrings.criticalWarningsLabel,
                    value = profile.criticalWarnings.joinToString(" • "),
                    isWarning = true
                )
            }

            StructuredProfileFieldRow(
                label = refStrings.sourceCitationLabel,
                value = profile.citationBadgeText
            )
        }
    }
}

@Composable
private fun StructuredProfileFieldRow(
    label: String,
    value: String,
    isWarning: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
            fontWeight = FontWeight.Bold,
            color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
            color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            softWrap = true
        )
    }
}

