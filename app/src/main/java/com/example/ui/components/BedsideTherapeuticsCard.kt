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
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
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
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.domain.clinical.model.FormattedPharmaCard
import com.example.domain.clinical.model.TherapeuticsStatus
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.IcuTriageColors
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.PureWhite
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

/**
 * Inline "Bedside Therapeutics & Renal Adjustment" block for the Case Analyzer report.
 *
 * Everything here is pre-computed by the engine (`bedsideTherapeuticsForSyndrome`), which has
 * already banded each drug against the patient's Cockcroft-Gault CrCl. The composable renders and
 * nothing else: no IO, no recalculation, so it is safe to place inside a LazyList item.
 *
 * Three states are rendered distinctly, and none of them may look like the others:
 *  * BOUND        - the drug cards, with the active renal tier highlighted.
 *  * FORMULARY_GAP- the syndrome is real but the hospital formulary holds no matching drug.
 *  * NOT_BOUND    - we could not identify the syndrome, so we refuse to guess a deck.
 */
@Composable
fun BedsideTherapeuticsCard(
    therapeutics: BedsideTherapeutics,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val title = if (isArabic) {
        "⚡ الأدوية الإسعافية وتعديل الجرع الفوري"
    } else {
        "⚡ Bedside Therapeutics & Renal Adjustment"
    }
    val subtitle = if (therapeutics.isPediatricRenalEstimate) {
        if (isArabic) "الجرعات مُعدَّلة وفق تصفية معادلة شوارتز السريرية (2009) — مريض أقل من 18 سنة"
        else "Doses auto-adjusted against the bedside Schwartz (2009) eGFR — patient under 18 y"
    } else if (isArabic) {
        "الجرعات مُعدَّلة آلياً وفق تصفية الكرياتينين (Cockcroft-Gault) للمريض"
    } else {
        "Doses auto-adjusted against the patient's Cockcroft-Gault creatinine clearance"
    }

    Card(
        modifier = modifier.fillMaxWidth().testTag("case_bedside_therapeutics"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Medication,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MedicalNavy)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MedicalNavy.copy(alpha = 0.65f))
                }
            }

            when (therapeutics.status) {
                TherapeuticsStatus.BOUND -> {
                    therapeutics.cards.forEach { card ->
                        BedsideDrugRow(
                            card = card,
                            isArabic = isArabic,
                            tier = triageTierFor(card, therapeutics.patientCrCl)
                        )
                    }
                    if (therapeutics.cards.any { it.isRenalAdjusted }) {
                        Text(
                            text = if (isArabic) {
                                "الحزمة الكلوية المظللة هي المطبقة على قيمة التصفية المُدخلة — راجعها قبل الإعطاء."
                            } else {
                                "The highlighted renal tier is the one applied to this patient's CrCl — re-check before administration."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = HospitalIndigo
                        )
                    }
                }

                TherapeuticsStatus.SUPPORTIVE_PROTOCOL -> {
                    if (isArabic) {
                        Text(
                            "لا يوجد دواء خط أول لهذه المتلازمة — العلاج بروتوكول داعم مُعتمد:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MedicalNavy
                        )
                    } else {
                        Text(
                            "No first-line drug exists for this syndrome — the approved supportive protocol is:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MedicalNavy
                        )
                    }
                    therapeutics.supportiveProtocols.forEachIndexed { index, step ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = HospitalIndigo.copy(alpha = 0.06f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("case_supportive_protocol_${index + 1}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "${index + 1}. ${step.label(isArabic)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HospitalIndigo
                                )
                                if (step.detail(isArabic).isNotBlank()) {
                                    Text(
                                        text = step.detail(isArabic),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MedicalNavy.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }

                TherapeuticsStatus.FORMULARY_GAP -> {
                    GapNotice(
                        text = if (isArabic) {
                            "هذه المتلازمة مُعتمدة في المراجع، لكن دستور أدوية الطوارئ بالمستشفى لا يحتوي على دواء مطابق لها. " +
                                "راجع بطاقة هاريسون/مانديل أعلاه للبروتوكول الدوائي، ولا تُستبدل بدواء غير مطابق."
                        } else {
                            "This syndrome is in the approved references, but the hospital emergency formulary holds no matching drug. " +
                                "Refer to the Harrison/Mandell capsule above for the drug regimen; do not substitute an unrelated agent."
                        }
                    )
                }

                TherapeuticsStatus.NOT_BOUND -> {
                    GapNotice(
                        text = if (isArabic) {
                            "لم يتم ربط تشخيص الحالة بدستور الأدوية الإسعافية — لم يتم تخمين أي دواء. " +
                                "اختر التشخيص بدقة أكبر أو راجع قسم الدستور الدوائي يدوياً."
                        } else {
                            "The case diagnosis could not be bound to the emergency formulary — no drug was guessed. " +
                                "Refine the diagnosis or consult the pharmacopeia section manually."
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GapNotice(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = UrgentCrimsonBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = UrgentCrimson, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = UrgentCrimson)
        }
    }
}

/**
 * Triage tier for a bound drug (Sprint 5 §3.3).
 *
 * The classification reads the *drug class* and the patient's own renal tier, never a guess:
 *  - CRITICAL: vasopressors / inotropes / resuscitation infusions, or a patient whose clearance has
 *    collapsed to the lowest published band (dosage errors are least forgiving there).
 *  - URGENT:   first-hour antimicrobials and the time-critical agents (thrombolysis, antidotes).
 *  - STABLE:   everything else, which at the bedside means oral or routine ward therapy.
 */
enum class TriageTier { CRITICAL, URGENT, STABLE }

internal fun triageTierFor(card: FormattedPharmaCard, crCl: Double?): TriageTier {
    val cls = card.drugClass.uppercase()
    val critical = listOf("VASOPRESSOR", "VASOACTIVE", "INOTROPE", "THROMBOLYTIC", "ANTIARRHYTHMIC")
    val urgent = listOf("ANTIBIOTIC", "ANTIMALARIAL", "ANTIDOTE", "ANTIEPILEPTIC", "CORTICOSTEROID", "BRONCHODILATOR", "ELECTROLYTE")
    return when {
        critical.any { cls.contains(it) } -> TriageTier.CRITICAL
        crCl != null && crCl < 10.0 -> TriageTier.CRITICAL
        urgent.any { cls.contains(it) } -> TriageTier.URGENT
        else -> TriageTier.STABLE
    }
}

@Composable
private fun BedsideDrugRow(card: FormattedPharmaCard, isArabic: Boolean, tier: TriageTier = TriageTier.STABLE) {
    val accent = when (tier) {
        TriageTier.CRITICAL -> IcuTriageColors.Critical
        TriageTier.URGENT -> IcuTriageColors.Urgent
        TriageTier.STABLE -> IcuTriageColors.Stable
    }
    val accentBg = when (tier) {
        TriageTier.CRITICAL -> IcuTriageColors.CriticalContainer
        TriageTier.URGENT -> IcuTriageColors.UrgentContainer
        TriageTier.STABLE -> IcuTriageColors.StableContainer
    }
    val tierLabel = when (tier) {
        TriageTier.CRITICAL -> if (isArabic) "🔴 حرج" else "🔴 Critical"
        TriageTier.URGENT -> if (isArabic) "🟡 عاجل" else "🟡 Urgent"
        TriageTier.STABLE -> if (isArabic) "🟢 مستقر" else "🟢 Stable"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = HospitalIndigoBg,
        border = BorderStroke(2.dp, accent),
        modifier = Modifier.fillMaxWidth().testTag("bedside_drug_${card.drugId.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(shape = RoundedCornerShape(999.dp), color = accentBg) {
                Text(
                    text = tierLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = HospitalIndigo, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = card.headline(isArabic),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MedicalNavy
                )
            }
            if (card.drugClass.isNotBlank()) {
                Text(card.drugClass, style = MaterialTheme.typography.labelSmall, color = MedicalNavy.copy(alpha = 0.6f))
            }
            Text(
                text = (if (isArabic) "الجرعة: " else "Dose: ") + card.adultDose,
                style = MaterialTheme.typography.bodySmall,
                color = MedicalNavy
            )
            if (card.route.isNotBlank()) {
                Text(
                    text = (if (isArabic) "الطريق: " else "Route: ") + card.route,
                    style = MaterialTheme.typography.labelSmall,
                    color = MedicalNavy.copy(alpha = 0.7f)
                )
            }
            if (card.infusionProtocol.isNotBlank()) {
                Text(
                    text = (if (isArabic) "التسريب: " else "Infusion: ") + card.infusionProtocol,
                    style = MaterialTheme.typography.bodySmall,
                    color = MedicalNavy
                )
            }
            // Nelson weight-based paediatric dose — only when the monograph actually carries one.
            if (card.pediatricDose.isNotBlank()) {
                Text(
                    text = (if (isArabic) "جرعة الأطفال (نيلسون): " else "Paediatric dose (Nelson): ") + card.pediatricDose,
                    style = MaterialTheme.typography.bodySmall,
                    color = MedicalNavy.copy(alpha = 0.85f),
                    modifier = Modifier.testTag("bedside_peds_${card.drugId.lowercase()}")
                )
            }

            // The applied renal tier — highlighted so the prescriber sees the adjustment, not the label.
            if (card.appliedRenalBand.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (card.isRenalAdjusted) HospitalIndigo.copy(alpha = 0.14f) else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().testTag("bedside_renal_${card.drugId.lowercase()}")
                ) {
                    Row(modifier = Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Bloodtype, contentDescription = null, tint = HospitalIndigo, modifier = Modifier.size(14.dp))
                        Text(
                            text = card.renalLine(isArabic),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = HospitalIndigo
                        )
                    }
                }
            }

            // Dialysis warning only where it matters: CrCl below the 15 mL/min threshold.
            val crCl = card.patientCrCl
            if (crCl != null && crCl < 15.0 && card.dialysisProtocol.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Science, contentDescription = null, tint = UrgentCrimson, modifier = Modifier.size(14.dp))
                    Text(
                        text = (if (isArabic) "غسيل/CRRT: " else "HD/CRRT: ") + card.dialysisProtocol,
                        style = MaterialTheme.typography.labelSmall,
                        color = UrgentCrimson
                    )
                }
            }

            if (card.blackBoxWarning.isNotBlank()) {
                Text(
                    text = card.blackBoxWarning,
                    style = MaterialTheme.typography.labelSmall,
                    color = UrgentCrimson,
                    fontWeight = FontWeight.Medium
                )
            }
            if (card.monitoring.isNotEmpty()) {
                Text(
                    text = (if (isArabic) "المراقبة: " else "Monitor: ") + card.monitoring.take(3).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MedicalNavy.copy(alpha = 0.75f)
                )
            }
        }
    }
}
