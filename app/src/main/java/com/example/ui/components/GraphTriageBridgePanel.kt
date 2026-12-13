package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.ClinicalGraphModel
import com.example.domain.clinical.model.GraphTriageBridgeMapping

private val GraphAccent = Color(0xFF1F4E79)
private val GraphContainer = Color(0xFFEAF1F8)

/**
 * Graph-to-triage bridge.
 *
 * Renders the deterministic differential produced by `ClinicalGraphRuntimeEngine` and, for the top
 * match, exposes the curated jump targets from `graph_clinical_triage_bridge.json`:
 * the decision tree, the recommended calculator and the mandatory lab rules.
 *
 * Tapping a chip only reports the id upward — the host screen owns navigation, so this component
 * stays free of navigation dependencies (and stays unit-testable).
 */
    @OptIn(ExperimentalLayoutApi::class)
@Composable
fun GraphDifferentialPanel(
    matches: List<ClinicalGraphModel.GraphDiseaseMatch>,
    bridge: GraphTriageBridgeMapping?,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    onOpenTree: ((String) -> Unit)? = null,
    onOpenCalculator: ((String) -> Unit)? = null
) {
    if (matches.isEmpty()) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("graph_differential_panel"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, GraphAccent.copy(alpha = 0.30f)),
        colors = CardDefaults.cardColors(containerColor = GraphContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountTree,
                    contentDescription = null,
                    tint = GraphAccent,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "المسار السريري المؤكد (الرسم البياني)" else "Confirmed clinical pathway (knowledge graph)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = GraphAccent
                    )
                    Text(
                        text = if (isArabic) {
                            "استدلال حتمي بعبور العقد والحواف — لا إحصاء ولا شبكة"
                        } else {
                            "Deterministic node/edge traversal — no statistics, no network"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphAccent.copy(alpha = 0.8f)
                    )
                }
            }

            matches.take(3).forEachIndexed { index, match ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = if (index == 0) 0.95f else 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("graph_match_$index")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = match.nameEn.ifBlank { match.syndromeId },
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                fontWeight = if (index == 0) FontWeight.ExtraBold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${match.matchPercentage}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = GraphAccent
                            )
                        }
                        if (match.matchedConditions.isNotEmpty()) {
                            Text(
                                text = (if (isArabic) "العقد المطابقة: " else "Matched nodes: ") +
                                    match.matchedConditions.take(3).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (bridge != null && (bridge.primaryTreeId.isNotBlank() || bridge.recommendedCalculatorId.isNotBlank())) {
                Text(
                    text = if (isArabic) "جسر الربط التشغيلي" else "Operational triage bridge",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = GraphAccent
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bridge.primaryTreeId.isNotBlank()) {
                        AssistChip(
                            onClick = { onOpenTree?.invoke(bridge.primaryTreeId) },
                            label = {
                                Text(
                                    (if (isArabic) "شجرة القرار: " else "Decision tree: ") + bridge.primaryTreeId
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("graph_bridge_tree")
                        )
                    }
                    if (bridge.recommendedCalculatorId.isNotBlank()) {
                        AssistChip(
                            onClick = { onOpenCalculator?.invoke(bridge.recommendedCalculatorId) },
                            label = {
                                Text(
                                    (if (isArabic) "الحاسبة: " else "Calculator: ") + bridge.recommendedCalculatorId
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("graph_bridge_calculator")
                        )
                    }
                }
                if (bridge.mandatoryLabRules.isNotEmpty()) {
                    Text(
                        text = (if (isArabic) "تحاليل إلزامية: " else "Mandatory labs: ") +
                            bridge.mandatoryLabRules.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphAccent
                    )
                }
            }
        }
    }
}
