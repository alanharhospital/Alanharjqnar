package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.FacetedClinicalSearchResult
import com.example.domain.model.ResearchArticle
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClinicalKnowledgeScopeSelectorRow(
    selectedScope: ClinicalKnowledgeScope,
    isArabic: Boolean,
    onSelectScope: (ClinicalKnowledgeScope) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    countsByScope: Map<ClinicalKnowledgeScope, Int> = emptyMap()
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    fun countSuffix(scope: ClinicalKnowledgeScope): String {
        val c = countsByScope[scope] ?: return ""
        return " ($c)"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.ALL,
            onClick = { onSelectScope(ClinicalKnowledgeScope.ALL) },
            label = { Text("${refStrings.allClinicalVaultChip}${countSuffix(ClinicalKnowledgeScope.ALL)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_all")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.DAVIDSON_VAULT,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.DAVIDSON_VAULT) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.DAVIDSON_VAULT
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.davidsonVaultChip}${countSuffix(ClinicalKnowledgeScope.DAVIDSON_VAULT)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_davidson_vault")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.HARRISON_VAULT,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.HARRISON_VAULT) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.HARRISON_VAULT
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.harrisonVaultChip}${countSuffix(ClinicalKnowledgeScope.HARRISON_VAULT)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_harrison_vault")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.mandellVaultChip}${countSuffix(ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_mandell_vault")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.neonatalVentilationVaultChip}${countSuffix(ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_neonatal_ventilation_vault")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.brunnerNursingVaultChip}${countSuffix(ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_brunner_nursing_vault")
        )
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS,
            onClick = {
                val next = if (selectedScope == ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS) {
                    ClinicalKnowledgeScope.ALL
                } else {
                    ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS
                }
                onSelectScope(next)
            },
            label = { Text("${refStrings.diagnosticTreatmentProtocolsChip}${countSuffix(ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS)}", maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_diagnostic_treatment")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClinicalFacetedFilterPanel(
    facets: ClinicalFacetFilter,
    searchResult: FacetedClinicalSearchResult,
    isArabic: Boolean,
    onUpdateFacets: (ClinicalFacetFilter) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    var expanded by rememberSaveable(testTagPrefix) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClinicalKnowledgeScopeSelectorRow(
            selectedScope = facets.scope,
            isArabic = isArabic,
            onSelectScope = { scope -> onUpdateFacets(facets.copy(scope = scope)) },
            testTagPrefix = testTagPrefix,
            countsByScope = searchResult.countsByScope
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = expanded || facets.activeFacetCount > 0,
                onClick = { expanded = !expanded },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.FilterAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    val activeBadge = if (facets.activeFacetCount > 0) " (${facets.activeFacetCount})" else ""
                    Text("${refStrings.facetedSearchToggleLabel}$activeBadge", maxLines = 1)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_facets_toggle")
            )

            if (facets.activeFacetCount > 0) {
                TextButton(
                    onClick = { onUpdateFacets(ClinicalFacetFilter()) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTagPrefix}_facets_reset")
                ) {
                    Text(refStrings.resetFacetsLabel)
                }
            }
        }

        if (expanded) {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = refStrings.facetSpecialtyLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ClinicalSpecialtyFacet.entries.forEach { spec ->
                            val count = searchResult.countsBySpecialty[spec] ?: 0
                            val label = if (isArabic) spec.labelAr else spec.labelEn
                            FilterChip(
                                selected = facets.specialty == spec,
                                onClick = {
                                    val next = if (facets.specialty == spec && spec != ClinicalSpecialtyFacet.ALL) {
                                        ClinicalSpecialtyFacet.ALL
                                    } else {
                                        spec
                                    }
                                    onUpdateFacets(facets.copy(specialty = next))
                                },
                                label = { Text("$label ($count)", maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("${testTagPrefix}_facet_spec_${spec.name}")
                            )
                        }
                    }

                    Text(
                        text = refStrings.facetCategoryLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = facets.categoryTag == null,
                            onClick = { onUpdateFacets(facets.copy(categoryTag = null)) },
                            label = { Text(refStrings.allCategoriesChip, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("${testTagPrefix}_facet_cat_ALL")
                        )
                        listOf(
                            ClinicalCategoryTag.TREATMENT,
                            ClinicalCategoryTag.DIAGNOSIS,
                            ClinicalCategoryTag.MANAGEMENT,
                            ClinicalCategoryTag.PROTOCOL,
                            ClinicalCategoryTag.DRUG,
                            ClinicalCategoryTag.PEARL
                        ).forEach { cat ->
                            val count = searchResult.countsByCategory[cat] ?: 0
                            val label = if (isArabic) cat.labelAr else cat.labelEn
                            FilterChip(
                                selected = facets.categoryTag == cat,
                                onClick = {
                                    val next = if (facets.categoryTag == cat) null else cat
                                    onUpdateFacets(facets.copy(categoryTag = next))
                                },
                                label = { Text("$label ($count)", maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("${testTagPrefix}_facet_cat_${cat.name}")
                            )
                        }
                    }

                    FilterChip(
                        selected = facets.hasRedFlagsOnly,
                        onClick = { onUpdateFacets(facets.copy(hasRedFlagsOnly = !facets.hasRedFlagsOnly)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = UrgentCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                "${refStrings.facetRedFlagsOnlyLabel} (${searchResult.redFlagsMatchCount})",
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_facet_red_flags")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClinicalKnowledgePearlCard(
    pearl: ClinicalKnowledgePearl,
    isArabic: Boolean,
    onOpenAsArticle: (ResearchArticle) -> Unit,
    modifier: Modifier = Modifier,
    onExplainWithAi: (() -> Unit)? = null
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    var expanded by rememberSaveable(pearl.id) { mutableStateOf(false) }

    val citationText = remember(pearl.cleanBookTitle, pearl.pageReference, pearl.page, isArabic) {
        refStrings.formatCitationWithRange(pearl.cleanBookTitle, pearl.pageReference, pearl.page)
    }
    val categoryColors = when (pearl.categoryTag) {
        ClinicalCategoryTag.TREATMENT, ClinicalCategoryTag.DRUG ->
            OpenAccessEmeraldBg to OpenAccessEmerald
        ClinicalCategoryTag.DIAGNOSIS, ClinicalCategoryTag.PROTOCOL ->
            HospitalIndigoBg to HospitalIndigo
        ClinicalCategoryTag.MANAGEMENT ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ClinicalCategoryTag.CALCULATOR, ClinicalCategoryTag.PEARL ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }
    val categoryLabel = if (isArabic) {
        "${pearl.categoryTag.labelAr} (${pearl.categoryTag.labelEn})"
    } else {
        pearl.categoryTag.labelEn
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .testTag("clinical_knowledge_card_${pearl.id.take(28)}"),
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
                if (pearl.isCached) {
                    StatusPill(
                        text = refStrings.cachedClinicalContentBadge,
                        containerColor = PreprintAmberBg,
                        contentColor = PreprintAmber
                    )
                }
                StatusPill(
                    text = citationText,
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald,
                    icon = Icons.Filled.Verified
                )
                StatusPill(
                    text = categoryLabel,
                    containerColor = categoryColors.first,
                    contentColor = categoryColors.second
                )
                if (pearl.redFlags.isNotEmpty()) {
                    StatusPill(
                        text = if (isArabic) "علامات خطر (${pearl.redFlags.size})" else "Red Flags (${pearl.redFlags.size})",
                        containerColor = UrgentCrimsonBg,
                        contentColor = UrgentCrimson,
                        icon = Icons.Filled.Warning
                    )
                }
            }

            Text(
                text = "${pearl.cleanBookTitle} • ${pearl.keyword}",
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (pearl.chapter.isNotBlank()) {
                Text(
                    text = pearl.chapter,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (pearl.diagnosticCriteria.isNotEmpty() || pearl.pharmacotherapy.isNotEmpty() || pearl.redFlags.isNotEmpty()) {
                if (expanded) {
                    if (pearl.diagnosticCriteria.isNotEmpty()) {
                        Text(
                            text = refStrings.diagnosticCriteriaHeader,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = HospitalIndigo
                        )
                        pearl.diagnosticCriteria.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (pearl.pharmacotherapy.isNotEmpty()) {
                        Text(
                            text = refStrings.pharmacotherapyHeader,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OpenAccessEmerald
                        )
                        pearl.pharmacotherapy.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (pearl.criticalPearls.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PreprintAmberBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = refStrings.criticalPearlHeader,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = PreprintAmber
                                )
                                Text(
                                    text = pearl.criticalPearls,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    if (pearl.redFlags.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = UrgentCrimsonBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = UrgentCrimson,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = refStrings.redFlagsHeader,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = UrgentCrimson
                                    )
                                }
                                pearl.redFlags.forEach { rf ->
                                    Text(
                                        text = "⚠ $rf",
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = pearl.summary,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = pearl.summary,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) {
                        refStrings.tapToCollapsePearl
                    } else {
                        val pageHint = when {
                            pearl.pageReference.isNotBlank() ->
                                if (isArabic) " (صـ ${pearl.pageReference})" else " (${pearl.pageReference})"
                            pearl.page > 0 ->
                                if (isArabic) " (صـ ${pearl.page})" else " (p. ${pearl.page})"
                            else -> ""
                        }
                        "${refStrings.tapToExpandPearl}$pageHint"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ClinicalMonoFamily,
                        textDirection = TextDirection.Content
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )

                TextButton(
                    onClick = { onOpenAsArticle(pearl.toResearchArticle()) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_clinical_pearl_${pearl.id.take(20)}")
                ) {
                    Text(
                        text = refStrings.openInReaderLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (onExplainWithAi != null) {
                InlineAiExplainButton(
                    onClick = onExplainWithAi,
                    isArabic = isArabic,
                    testTag = "inline_ai_explain_btn_${pearl.id.take(24)}",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
