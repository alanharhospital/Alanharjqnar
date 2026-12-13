package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChildCare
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
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.EmergencyPharmacopeiaItem
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy

/**
 * The Nelson paediatrics deck (Tab 2 reference card).
 *
 * Renders only monographs that actually carry a weight-based paediatric dose, so the list can
 * never imply a paediatric indication for a drug that has none. Doses are quoted exactly as the
 * shipped asset holds them — this composable does no arithmetic and no IO.
 */
@Composable
fun PediatricDosingDeck(
    drugs: List<EmergencyPharmacopeiaItem>,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    if (drugs.isEmpty()) return
    Card(
        modifier = modifier.fillMaxWidth().testTag("nelson_dosing_deck"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.ChildCare,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isArabic) "جرعات الأطفال الوزنية (نيلسون)" else "Paediatric weight-based dosing (Nelson)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MedicalNavy
                    )
                    Text(
                        text = if (isArabic) {
                            "${drugs.size} دواءً • يُستدعى تلقائياً مع معادلة شوارتز لمن هم دون 18 سنة"
                        } else {
                            "${drugs.size} drugs • paired with bedside Schwartz below 18 y"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MedicalNavy.copy(alpha = 0.65f)
                    )
                }
            }

            drugs.forEach { drug ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HospitalIndigo.copy(alpha = 0.06f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nelson_drug_${drug.drugId.lowercase()}")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = drug.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MedicalNavy
                        )
                        Text(
                            text = drug.pediatricDose,
                            style = MaterialTheme.typography.bodySmall,
                            color = MedicalNavy.copy(alpha = 0.85f)
                        )
                        if (drug.route.isNotBlank()) {
                            Text(
                                text = (if (isArabic) "الطريق: " else "Route: ") + drug.route,
                                style = MaterialTheme.typography.labelSmall,
                                color = MedicalNavy.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }

            Text(
                text = if (isArabic) {
                    "⚠️ مرجع سريري مساعد فقط — القرار النهائي للطبيب المعالج وصيدلي المستشفى."
                } else {
                    "⚠️ Decision support only — the attending physician and hospital pharmacist retain final authority."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MedicalNavy.copy(alpha = 0.6f)
            )
        }
    }
}
