package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ResearchArticle
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClinicalKnowledgeScopeSelectorRow(
    selectedScope: ClinicalKnowledgeScope,
    isArabic: Boolean,
    onSelectScope: (ClinicalKnowledgeScope) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = selectedScope == ClinicalKnowledgeScope.ALL,
            onClick = { onSelectScope(ClinicalKnowledgeScope.ALL) },
            label = { Text(refStrings.allClinicalVaultChip, maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_all")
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
            label = { Text(refStrings.harrisonVaultChip, maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_harrison_vault")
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
            label = { Text(refStrings.diagnosticTreatmentProtocolsChip, maxLines = 1) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_diagnostic_treatment")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClinicalKnowledgePearlCard(
    pearl: ClinicalKnowledgePearl,
    isArabic: Boolean,
    onOpenAsArticle: (ResearchArticle) -> Unit,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    var expanded by rememberSaveable(pearl.id) { mutableStateOf(false) }

    val citationText = remember(pearl.cleanBookTitle, pearl.page, isArabic) {
        refStrings.formatCitationBadge(pearl.cleanBookTitle, pearl.page)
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
            }

            Text(
                text = "${pearl.cleanBookTitle} • ${pearl.keyword}",
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = pearl.summary,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) {
                        refStrings.tapToCollapsePearl
                    } else {
                        val pageHint = if (pearl.page > 0) {
                            if (isArabic) " (صـ ${pearl.page})" else " (p. ${pearl.page})"
                        } else ""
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
        }
    }
}
