package com.example.ui.nursing

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.data.repository.NursingCarePlanRepository
import com.example.domain.nursing.NursingCarePlan
import com.example.domain.nursing.NursingProcessFacet
import com.example.ui.components.StatusPill
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.screens.ClinicalResultInsertionBridge
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NursingCarePlansTab(
    copy: NursingHubCopy,
    isArabic: Boolean
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val searchRequester = remember { BringIntoViewRequester() }
    val repo = remember(context) { NursingCarePlanRepository.getInstance(context.applicationContext) }
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFacetName by rememberSaveable { mutableStateOf(NursingProcessFacet.ALL.name) }
    val selectedFacet = NursingProcessFacet.entries.firstOrNull { it.name == selectedFacetName }
        ?: NursingProcessFacet.ALL

    var plans by remember { mutableStateOf<List<NursingCarePlan>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(searchQuery, selectedFacetName) {
        plans = repo.searchPlans(query = searchQuery, facet = selectedFacet, limit = 20)
        suggestions = if (searchQuery.trim().length >= 2) {
            repo.suggestTopics(searchQuery, limit = 6)
        } else {
            emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("nursing_care_plans_tab")
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = {
                    Text(
                        text = copy.carePlansSearchLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = if (isArabic) "مسح" else "Clear"
                            )
                        }
                    }
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .bringIntoViewOnFocus(searchRequester, scope)
                    .testTag("nursing_care_plans_search_input")
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (suggestions.isNotEmpty()) {
                item(key = "ncp_trie_suggestions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        suggestions.forEach { sug ->
                            FilterChip(
                                selected = searchQuery.equals(sug, ignoreCase = true),
                                onClick = { searchQuery = sug },
                                label = { Text(sug, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            item(key = "ncp_header_and_facets") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${copy.carePlansHeader} (${plans.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NursingProcessFacet.entries.forEach { facet ->
                            FilterChip(
                                selected = selectedFacet == facet,
                                onClick = { selectedFacetName = facet.name },
                                label = {
                                    Text(if (isArabic) facet.labelAr else facet.labelEn, maxLines = 1)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ncp_facet_${facet.name}")
                            )
                        }
                    }
                }
            }

            if (plans.isEmpty()) {
                item(key = "ncp_empty") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = refStrings.noMatchingPearlsLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(plans, key = { it.id }) { plan ->
                    NursingCarePlanCard(
                        plan = plan,
                        selectedFacet = selectedFacet,
                        copy = copy,
                        isArabic = isArabic
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NursingCarePlanCard(
    plan: NursingCarePlan,
    selectedFacet: NursingProcessFacet,
    copy: NursingHubCopy,
    isArabic: Boolean
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    var expanded by rememberSaveable(plan.id) { mutableStateOf(true) }
    var inserted by remember(plan.id) { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .testTag("ncp_card_${plan.id}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = refStrings.cachedClinicalContentBadge,
                    containerColor = PreprintAmberBg,
                    contentColor = PreprintAmber
                )
                StatusPill(
                    text = refStrings.formatCitationWithRange(
                        bookTitle = "Brunner & Suddarth's Nursing (15th Ed)",
                        pageRange = plan.page,
                        fallbackPage = 0
                    ),
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald,
                    icon = Icons.Filled.Verified
                )
                StatusPill(
                    text = "NANDA 5-Step",
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isArabic) plan.diseaseAr else plan.diseaseEn,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) plan.diseaseEn else plan.diseaseAr,
                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                if (selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.ASSESSMENT) {
                    NandaStepSection(
                        title = if (isArabic) "1. التقييم (Assessment)" else "1. Assessment",
                        items = plan.assessment
                    )
                }
                if (selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.DIAGNOSIS) {
                    NandaStepSection(
                        title = if (isArabic) "2. التشخيص التمريضي (NANDA Diagnosis)" else "2. NANDA Nursing Diagnosis",
                        items = plan.diagnosis
                    )
                }
                if (selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.PLANNING) {
                    NandaStepSection(
                        title = if (isArabic) "3. التخطيط والأهداف (Planning)" else "3. Planning & Outcomes",
                        items = plan.planning
                    )
                }
                if (selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.INTERVENTIONS) {
                    NandaStepSection(
                        title = if (isArabic) "4. التدخلات التمريضية (Interventions)" else "4. Nursing Interventions",
                        items = plan.interventions
                    )
                }
                if (selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.EVALUATION) {
                    NandaStepSection(
                        title = if (isArabic) "5. التقويم والنتائج (Evaluation)" else "5. Evaluation",
                        items = plan.evaluation
                    )
                }
                if ((selectedFacet == NursingProcessFacet.ALL || selectedFacet == NursingProcessFacet.RED_FLAGS) &&
                    plan.redFlags.isNotEmpty()
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = UrgentCrimsonBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = UrgentCrimson,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isArabic) "علامات الخطر الحرجة (Red Flags)" else "Critical Red Flags",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = UrgentCrimson
                                )
                            }
                            plan.redFlags.forEach { flag ->
                                Text(
                                    text = "⚠ $flag",
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        ClinicalResultInsertionBridge.insertResult(plan.buildSbarInsertSnippet(isArabic))
                        inserted = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("ncp_insert_sbar_${plan.id}")
                ) {
                    Text(
                        text = if (inserted) "✓ ${copy.insertedToSbarLabel}" else copy.insertCarePlanToSbarLabel,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun NandaStepSection(
    title: String,
    items: List<String>
) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        items.forEach { item ->
            Text(
                text = "• $item",
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
