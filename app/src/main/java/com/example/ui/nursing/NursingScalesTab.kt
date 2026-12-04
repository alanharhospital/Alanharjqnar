package com.example.ui.nursing

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.domain.nursing.AldreteScoreInput
import com.example.domain.nursing.ApgarScoreInput
import com.example.domain.nursing.BarthelIndexInput
import com.example.domain.nursing.BpsPainInput
import com.example.domain.nursing.BradenRiskLevel
import com.example.domain.nursing.BradenScaleInput
import com.example.domain.nursing.FlaccPainInput
import com.example.domain.nursing.MorseAmbulatoryAid
import com.example.domain.nursing.MorseFallInput
import com.example.domain.nursing.MorseGait
import com.example.domain.nursing.MorseMentalStatus
import com.example.domain.nursing.MorseRiskLevel
import com.example.domain.nursing.NursingAssessmentScores
import com.example.domain.nursing.PainadInput
import com.example.domain.nursing.RoxRiskCategory
import com.example.domain.nursing.SbtOutcome
import com.example.domain.nursing.SbtTrialEvaluation
import com.example.domain.nursing.SilvermanAndersonScore
import com.example.domain.nursing.WoodDownesScore
import java.util.Locale

@Composable
fun NursingScalesTab(
    copy: NursingHubCopy,
    isArabic: Boolean
) {
    var activeGroup by rememberSaveable { mutableIntStateOf(0) } // 0 = Nursing Scales, 1 = Respiratory & ICU

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .animateContentSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeGroup == 0,
                    onClick = { activeGroup = 0 },
                    label = { Text(copy.nursingScalesCategory) }
                )
                FilterChip(
                    selected = activeGroup == 1,
                    onClick = { activeGroup = 1 },
                    label = { Text(copy.respiratoryCategory) }
                )
            }

            if (activeGroup == 0) {
                Text(copy.scalesHeader, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                BradenScaleCard(isArabic)
                MorseFallCard(isArabic)
                BarthelIndexCard(isArabic)
                FlaccPainCard(isArabic)
                BpsPainCard(isArabic)
                PainadCard(isArabic)
                AldreteCard(isArabic)
                ApgarCard(isArabic)
            } else {
                Text(copy.respiratoryToolsHeader, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                RsbiCard(isArabic)
                RoxIndexCard(isArabic)
                RassCard(isArabic)
                CamIcuCard(isArabic)
                SilvermanWoodDownesCard(isArabic)
                SbtChecklistCard(isArabic)
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ExpandableScaleCard(
    title: String,
    summaryBadge: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = Modifier.animateContentSize(),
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
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(summaryBadge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }
            if (expanded) {
                HorizontalDivider()
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoreChipRow(
    label: String,
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { opt ->
                FilterChip(
                    selected = selected == opt,
                    onClick = { onSelect(opt) },
                    label = { Text(opt.toString()) }
                )
            }
        }
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ScaleResultBannerWithInsert(
    isWarning: Boolean,
    lines: List<String>,
    isArabic: Boolean
) {
    val summaryText = remember(lines) { lines.joinToString(" — ") }
    var inserted by remember(summaryText) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ResultBanner(isWarning = isWarning, lines = lines)
        androidx.compose.material3.OutlinedButton(
            onClick = {
                com.example.ui.screens.ClinicalResultInsertionBridge.insertResult(summaryText)
                inserted = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (inserted) {
                    if (isArabic) "✓ تم إدراج النتيجة في SBAR / الحالة" else "✓ Inserted into SBAR / Case"
                } else {
                    if (isArabic) "إدراج النتيجة في SBAR / الحالة" else "Insert Result into SBAR / Case"
                },
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BradenScaleCard(isArabic: Boolean) {
    var sensory by rememberSaveable { mutableIntStateOf(3) }
    var moisture by rememberSaveable { mutableIntStateOf(3) }
    var activity by rememberSaveable { mutableIntStateOf(3) }
    var mobility by rememberSaveable { mutableIntStateOf(3) }
    var nutrition by rememberSaveable { mutableIntStateOf(3) }
    var friction by rememberSaveable { mutableIntStateOf(2) }
    val res = NursingAssessmentScores.evaluateBradenScale(
        BradenScaleInput(sensory, moisture, activity, mobility, nutrition, friction)
    )
    ExpandableScaleCard(
        title = if (isArabic) "مقياس برادن لقرح الفراش (Braden)" else "Braden Pressure Injury Scale",
        summaryBadge = "${res.totalScore}/23 • ${res.interpretation}",
        initiallyExpanded = true
    ) {
        val d14 = listOf(1, 2, 3, 4)
        ScoreChipRow("Sensory Perception (1-4)", d14, sensory) { sensory = it }
        ScoreChipRow("Moisture (1-4)", d14, moisture) { moisture = it }
        ScoreChipRow("Activity (1-4)", d14, activity) { activity = it }
        ScoreChipRow("Mobility (1-4)", d14, mobility) { mobility = it }
        ScoreChipRow("Nutrition (1-4)", d14, nutrition) { nutrition = it }
        ScoreChipRow("Friction & Shear (1-3)", listOf(1, 2, 3), friction) { friction = it }
        ScaleResultBannerWithInsert(
            isWarning = res.riskLevel == BradenRiskLevel.VERY_HIGH_RISK || res.riskLevel == BradenRiskLevel.HIGH_RISK,
            lines = listOf("Braden ${res.totalScore}/23", res.interpretation),
            isArabic = isArabic
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MorseFallCard(isArabic: Boolean) {
    var historyFall by rememberSaveable { mutableStateOf(false) }
    var secDx by rememberSaveable { mutableStateOf(false) }
    var aidIdx by rememberSaveable { mutableIntStateOf(0) }
    var ivLock by rememberSaveable { mutableStateOf(false) }
    var gaitIdx by rememberSaveable { mutableIntStateOf(0) }
    var mentalIdx by rememberSaveable { mutableIntStateOf(0) }
    val res = NursingAssessmentScores.evaluateMorseFallScale(
        MorseFallInput(
            historyOfFalling = historyFall,
            secondaryDiagnosis = secDx,
            ambulatoryAid = MorseAmbulatoryAid.entries[aidIdx],
            ivTherapyOrHeparinLock = ivLock,
            gait = MorseGait.entries[gaitIdx],
            mentalStatus = MorseMentalStatus.entries[mentalIdx]
        )
    )
    ExpandableScaleCard(
        title = if (isArabic) "مقياس مورس لخطر السقوط (Morse Fall)" else "Morse Fall Risk Scale",
        summaryBadge = "${res.totalScore}/125 • ${res.interpretation}"
    ) {
        ToggleLine("History of falling (+25)", historyFall) { historyFall = it }
        ToggleLine("Secondary diagnosis (+15)", secDx) { secDx = it }
        ToggleLine("IV therapy / Heparin lock (+20)", ivLock) { ivLock = it }
        Text("Ambulatory Aid", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MorseAmbulatoryAid.entries.forEachIndexed { i, item ->
                FilterChip(selected = aidIdx == i, onClick = { aidIdx = i }, label = { Text("${item.name} (+${item.points})") })
            }
        }
        Text("Gait", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MorseGait.entries.forEachIndexed { i, item ->
                FilterChip(selected = gaitIdx == i, onClick = { gaitIdx = i }, label = { Text("${item.name} (+${item.points})") })
            }
        }
        Text("Mental Status", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MorseMentalStatus.entries.forEachIndexed { i, item ->
                FilterChip(selected = mentalIdx == i, onClick = { mentalIdx = i }, label = { Text("${item.name} (+${item.points})") })
            }
        }
        ScaleResultBannerWithInsert(res.riskLevel == MorseRiskLevel.HIGH_RISK, listOf("Morse ${res.totalScore}/125", res.interpretation), isArabic)
    }
}

@Composable
private fun BarthelIndexCard(isArabic: Boolean) {
    var feeding by rememberSaveable { mutableIntStateOf(10) }
    var bathing by rememberSaveable { mutableIntStateOf(5) }
    var grooming by rememberSaveable { mutableIntStateOf(5) }
    var dressing by rememberSaveable { mutableIntStateOf(10) }
    var bowels by rememberSaveable { mutableIntStateOf(10) }
    var bladder by rememberSaveable { mutableIntStateOf(10) }
    var toilet by rememberSaveable { mutableIntStateOf(10) }
    var transfers by rememberSaveable { mutableIntStateOf(15) }
    var mobility by rememberSaveable { mutableIntStateOf(15) }
    var stairs by rememberSaveable { mutableIntStateOf(10) }
    val res = NursingAssessmentScores.evaluateBarthelIndex(
        BarthelIndexInput(feeding, bathing, grooming, dressing, bowels, bladder, toilet, transfers, mobility, stairs)
    )
    ExpandableScaleCard(
        title = if (isArabic) "مؤشر بارثيل للاستقلالية (Barthel ADL)" else "Barthel Index of ADL",
        summaryBadge = "${res.totalScore}/100 • ${res.interpretation}"
    ) {
        val s0510 = listOf(0, 5, 10)
        val s05 = listOf(0, 5)
        val s051015 = listOf(0, 5, 10, 15)
        ScoreChipRow("Feeding", s0510, feeding) { feeding = it }
        ScoreChipRow("Bathing", s05, bathing) { bathing = it }
        ScoreChipRow("Grooming", s05, grooming) { grooming = it }
        ScoreChipRow("Dressing", s0510, dressing) { dressing = it }
        ScoreChipRow("Bowels", s0510, bowels) { bowels = it }
        ScoreChipRow("Bladder", s0510, bladder) { bladder = it }
        ScoreChipRow("Toilet Use", s0510, toilet) { toilet = it }
        ScoreChipRow("Transfers", s051015, transfers) { transfers = it }
        ScoreChipRow("Mobility", s051015, mobility) { mobility = it }
        ScoreChipRow("Stairs", s0510, stairs) { stairs = it }
        ScaleResultBannerWithInsert(res.totalScore <= 20, listOf("Barthel ${res.totalScore}/100", res.interpretation), isArabic)
    }
}

@Composable
private fun FlaccPainCard(isArabic: Boolean) {
    var face by rememberSaveable { mutableIntStateOf(0) }
    var legs by rememberSaveable { mutableIntStateOf(0) }
    var activity by rememberSaveable { mutableIntStateOf(0) }
    var cry by rememberSaveable { mutableIntStateOf(0) }
    var consolability by rememberSaveable { mutableIntStateOf(0) }
    val res = NursingAssessmentScores.evaluateFlaccPain(FlaccPainInput(face, legs, activity, cry, consolability))
    ExpandableScaleCard(
        title = if (isArabic) "مقياس الألم FLACC" else "FLACC Behavioral Pain Scale",
        summaryBadge = res.interpretation
    ) {
        val opts = listOf(0, 1, 2)
        ScoreChipRow("Face (0-2)", opts, face) { face = it }
        ScoreChipRow("Legs (0-2)", opts, legs) { legs = it }
        ScoreChipRow("Activity (0-2)", opts, activity) { activity = it }
        ScoreChipRow("Cry (0-2)", opts, cry) { cry = it }
        ScoreChipRow("Consolability (0-2)", opts, consolability) { consolability = it }
        ScaleResultBannerWithInsert(res.totalScore >= 7, listOf(res.interpretation), isArabic)
    }
}

@Composable
private fun BpsPainCard(isArabic: Boolean) {
    var facial by rememberSaveable { mutableIntStateOf(1) }
    var limbs by rememberSaveable { mutableIntStateOf(1) }
    var vent by rememberSaveable { mutableIntStateOf(1) }
    val res = NursingAssessmentScores.evaluateBpsPain(BpsPainInput(facial, limbs, vent))
    ExpandableScaleCard(
        title = if (isArabic) "مقياس الألم السلوكي للمرضى المنومين (BPS)" else "Behavioral Pain Scale (BPS - ICU)",
        summaryBadge = res.interpretation
    ) {
        val opts = listOf(1, 2, 3, 4)
        ScoreChipRow("Facial Expression (1-4)", opts, facial) { facial = it }
        ScoreChipRow("Upper Limbs (1-4)", opts, limbs) { limbs = it }
        ScoreChipRow("Compliance with Ventilation (1-4)", opts, vent) { vent = it }
        ScaleResultBannerWithInsert(res.totalScore >= 6, listOf(res.interpretation), isArabic)
    }
}

@Composable
private fun PainadCard(isArabic: Boolean) {
    var breathing by rememberSaveable { mutableIntStateOf(0) }
    var vocal by rememberSaveable { mutableIntStateOf(0) }
    var face by rememberSaveable { mutableIntStateOf(0) }
    var body by rememberSaveable { mutableIntStateOf(0) }
    var consolability by rememberSaveable { mutableIntStateOf(0) }
    val res = NursingAssessmentScores.evaluatePainad(PainadInput(breathing, vocal, face, body, consolability))
    ExpandableScaleCard(
        title = if (isArabic) "مقياس PAINAD للألم لدى الخرف" else "PAINAD Dementia Pain Scale",
        summaryBadge = res.interpretation
    ) {
        val opts = listOf(0, 1, 2)
        ScoreChipRow("Breathing (0-2)", opts, breathing) { breathing = it }
        ScoreChipRow("Negative Vocalization (0-2)", opts, vocal) { vocal = it }
        ScoreChipRow("Facial Expression (0-2)", opts, face) { face = it }
        ScoreChipRow("Body Language (0-2)", opts, body) { body = it }
        ScoreChipRow("Consolability (0-2)", opts, consolability) { consolability = it }
        ScaleResultBannerWithInsert(res.totalScore >= 7, listOf(res.interpretation), isArabic)
    }
}

@Composable
private fun AldreteCard(isArabic: Boolean) {
    var activity by rememberSaveable { mutableIntStateOf(2) }
    var resp by rememberSaveable { mutableIntStateOf(2) }
    var circ by rememberSaveable { mutableIntStateOf(2) }
    var consc by rememberSaveable { mutableIntStateOf(2) }
    var oxy by rememberSaveable { mutableIntStateOf(2) }
    val res = NursingAssessmentScores.evaluateAldreteScore(AldreteScoreInput(activity, resp, circ, consc, oxy))
    ExpandableScaleCard(
        title = if (isArabic) "مقياس ألدريت للإفاقة (Aldrete PACU)" else "Modified Aldrete PACU Score",
        summaryBadge = res.interpretation
    ) {
        val opts = listOf(0, 1, 2)
        ScoreChipRow("Activity (0-2)", opts, activity) { activity = it }
        ScoreChipRow("Respiration (0-2)", opts, resp) { resp = it }
        ScoreChipRow("Circulation (0-2)", opts, circ) { circ = it }
        ScoreChipRow("Consciousness (0-2)", opts, consc) { consc = it }
        ScoreChipRow("Oxygenation (0-2)", opts, oxy) { oxy = it }
        ScaleResultBannerWithInsert(!res.dischargeReady, listOf(res.interpretation), isArabic)
    }
}

@Composable
private fun ApgarCard(isArabic: Boolean) {
    var app by rememberSaveable { mutableIntStateOf(2) }
    var pulse by rememberSaveable { mutableIntStateOf(2) }
    var grimace by rememberSaveable { mutableIntStateOf(2) }
    var activity by rememberSaveable { mutableIntStateOf(2) }
    var resp by rememberSaveable { mutableIntStateOf(2) }
    val res = NursingAssessmentScores.evaluateApgarScore(ApgarScoreInput(app, pulse, grimace, activity, resp))
    ExpandableScaleCard(
        title = if (isArabic) "مقياس أبغار لحديثي الولادة (APGAR)" else "APGAR Neonatal Score",
        summaryBadge = res.interpretation
    ) {
        val opts = listOf(0, 1, 2)
        ScoreChipRow("Appearance (0-2)", opts, app) { app = it }
        ScoreChipRow("Pulse (0-2)", opts, pulse) { pulse = it }
        ScoreChipRow("Grimace (0-2)", opts, grimace) { grimace = it }
        ScoreChipRow("Activity (0-2)", opts, activity) { activity = it }
        ScoreChipRow("Respiration (0-2)", opts, resp) { resp = it }
        ScaleResultBannerWithInsert(res.totalScore < 7, listOf(res.interpretation), isArabic)
    }
}

@Composable
private fun RsbiCard(isArabic: Boolean) {
    val focusManager = LocalFocusManager.current
    var rr by rememberSaveable { mutableStateOf("20") }
    var vtL by rememberSaveable { mutableStateOf("0.45") }
    val res = remember(rr, vtL) {
        NursingAssessmentScores.calculateRsbi(rr.toDoubleOrNull() ?: 0.0, vtL.toDoubleOrNull() ?: 0.0)
    }
    ExpandableScaleCard(
        title = if (isArabic) "مؤشر التنفس الضحل السريع (RSBI = f/Vt)" else "RSBI Weaning Predictor (f / Vt)",
        summaryBadge = if (res.isValid) "${String.format(Locale.US, "%.1f", res.rsbi)} • ${res.interpretation}" else "Enter RR & Vt",
        initiallyExpanded = true
    ) {
        NumericInputField(rr, { rr = it }, "Respiratory Rate (breaths/min)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(vtL, { vtL = it }, "Tidal Volume (Liters, e.g., 0.45)", ImeAction.Done, {}, { focusManager.clearFocus() })
        ScaleResultBannerWithInsert(!res.isValid || !res.weaningSuccessLikely, listOf("RSBI = ${String.format(Locale.US, "%.1f", res.rsbi)}", res.interpretation), isArabic)
    }
}

@Composable
private fun RoxIndexCard(isArabic: Boolean) {
    val focusManager = LocalFocusManager.current
    var spo2 by rememberSaveable { mutableStateOf("95") }
    var fio2 by rememberSaveable { mutableStateOf("0.50") }
    var rr by rememberSaveable { mutableStateOf("24") }
    val res = remember(spo2, fio2, rr) {
        NursingAssessmentScores.calculateRoxIndex(
            spo2.toDoubleOrNull() ?: 0.0,
            fio2.toDoubleOrNull() ?: 0.0,
            rr.toDoubleOrNull() ?: 0.0
        )
    }
    ExpandableScaleCard(
        title = if (isArabic) "مؤشر ROX لنجاح الأكسجين عالي التدفق (HFNC)" else "ROX Index for HFNC Therapy",
        summaryBadge = if (res.isValid) "${String.format(Locale.US, "%.2f", res.roxIndex)} • ${res.interpretation}" else "Enter SpO2, FiO2, RR"
    ) {
        NumericInputField(spo2, { spo2 = it }, "SpO2 (%)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(fio2, { fio2 = it }, "FiO2 (0.21 - 1.0)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(rr, { rr = it }, "Respiratory Rate (breaths/min)", ImeAction.Done, {}, { focusManager.clearFocus() })
        ScaleResultBannerWithInsert(
            isWarning = !res.isValid || res.category == RoxRiskCategory.HIGH_RISK_OF_FAILURE,
            lines = listOf("ROX = ${String.format(Locale.US, "%.2f", res.roxIndex)}", res.interpretation),
            isArabic = isArabic
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RassCard(isArabic: Boolean) {
    var score by rememberSaveable { mutableIntStateOf(0) }
    val res = NursingAssessmentScores.evaluateRass(score)
    ExpandableScaleCard(
        title = if (isArabic) "مقياس ريتشموند للتهيج والتخدير (RASS)" else "Richmond Agitation-Sedation Scale (RASS)",
        summaryBadge = res.label
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (-5..4).forEach { s ->
                FilterChip(
                    selected = score == s,
                    onClick = { score = s },
                    label = { Text(if (s > 0) "+$s" else "$s") }
                )
            }
        }
        ScaleResultBannerWithInsert(score <= -4 || score >= 3, listOf(res.label, res.description), isArabic)
    }
}

@Composable
private fun CamIcuCard(isArabic: Boolean) {
    var f1 by rememberSaveable { mutableStateOf(false) }
    var f2 by rememberSaveable { mutableStateOf(false) }
    var f3 by rememberSaveable { mutableStateOf(false) }
    var f4 by rememberSaveable { mutableStateOf(false) }
    val res = NursingAssessmentScores.evaluateCamIcu(f1, f2, f3, f4)
    ExpandableScaleCard(
        title = if (isArabic) "فحص هذيان العناية المركزة (CAM-ICU)" else "CAM-ICU Delirium Screening",
        summaryBadge = res.label
    ) {
        ToggleLine("Feature 1: Acute onset or fluctuating mental status", f1) { f1 = it }
        ToggleLine("Feature 2: Inattention (>= 3 ASE errors)", f2) { f2 = it }
        ToggleLine("Feature 3: Altered level of consciousness (RASS != 0)", f3) { f3 = it }
        ToggleLine("Feature 4: Disorganized thinking", f4) { f4 = it }
        ScaleResultBannerWithInsert(res.deliriumPositive, listOf(res.label, res.explanation), isArabic)
    }
}

@Composable
private fun SilvermanWoodDownesCard(isArabic: Boolean) {
    var s1 by rememberSaveable { mutableIntStateOf(0) }
    var s2 by rememberSaveable { mutableIntStateOf(0) }
    var s3 by rememberSaveable { mutableIntStateOf(0) }
    var s4 by rememberSaveable { mutableIntStateOf(0) }
    var s5 by rememberSaveable { mutableIntStateOf(0) }
    val silverman = SilvermanAndersonScore(s1, s2, s3, s4, s5)
    val wood = WoodDownesScore(s1, s2, s3, s4, s5)
    ExpandableScaleCard(
        title = if (isArabic) "مؤشرات الضائقة التنفسية للأطفال والوليد" else "Neonatal Silverman-Anderson & Pediatric Wood-Downes",
        summaryBadge = "Silverman ${silverman.totalScore}/10 • Wood-Downes ${wood.totalScore}/10"
    ) {
        val opts = listOf(0, 1, 2)
        ScoreChipRow("Upper Chest / Cyanosis (0-2)", opts, s1) { s1 = it }
        ScoreChipRow("Lower Retractions / Breath Sounds (0-2)", opts, s2) { s2 = it }
        ScoreChipRow("Xiphoid / Accessory Muscle (0-2)", opts, s3) { s3 = it }
        ScoreChipRow("Nasal Flaring / Wheezing (0-2)", opts, s4) { s4 = it }
        ScoreChipRow("Expiratory Grunt / Cerebral Function (0-2)", opts, s5) { s5 = it }
        ScaleResultBannerWithInsert(
            isWarning = silverman.totalScore >= 7 || wood.totalScore >= 8,
            lines = listOf(
                "Silverman-Anderson: ${silverman.severityLabel}",
                "Wood-Downes: ${wood.severityLabel}"
            ),
            isArabic = isArabic
        )
    }
}

@Composable
private fun SbtChecklistCard(isArabic: Boolean) {
    val focusManager = LocalFocusManager.current
    var fio2 by rememberSaveable { mutableStateOf("0.40") }
    var peep by rememberSaveable { mutableStateOf("5") }
    var hemoStable by rememberSaveable { mutableStateOf(true) }
    var mentationOk by rememberSaveable { mutableStateOf(true) }
    var rr by rememberSaveable { mutableStateOf("20") }
    var spo2 by rememberSaveable { mutableStateOf("96") }
    var hr by rememberSaveable { mutableStateOf("86") }
    var sbp by rememberSaveable { mutableStateOf("120") }
    var distress by rememberSaveable { mutableStateOf(false) }

    val eval = remember(fio2, peep, hemoStable, mentationOk, rr, spo2, hr, sbp, distress) {
        SbtTrialEvaluation(
            fio2Fraction = fio2.toDoubleOrNull() ?: 1.0,
            peepCmH2o = peep.toDoubleOrNull() ?: 20.0,
            hemodynamicallyStable = hemoStable,
            adequateMentationAndCough = mentationOk,
            respiratoryRateBpm = rr.toDoubleOrNull() ?: 0.0,
            spo2Percent = spo2.toDoubleOrNull() ?: 0.0,
            heartRateBpm = hr.toDoubleOrNull() ?: 0.0,
            systolicBpMmHg = sbp.toDoubleOrNull() ?: 0.0,
            signsOfDistressOrDiaphoresis = distress
        )
    }

    ExpandableScaleCard(
        title = if (isArabic) "قائمة فحص تجربة التنفس التلقائي (SBT)" else "Spontaneous Breathing Trial (SBT) Safety Checklist",
        summaryBadge = eval.outcome.name.replace('_', ' ')
    ) {
        NumericInputField(fio2, { fio2 = it }, "FiO2 (0.21 - 0.50)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(peep, { peep = it }, "PEEP (cmH2O <= 8)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(rr, { rr = it }, "Current RR (8 - 35 /min)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(spo2, { spo2 = it }, "Current SpO2 (% >= 90)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(hr, { hr = it }, "Heart Rate (45 - 140 bpm)", ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
        NumericInputField(sbp, { sbp = it }, "Systolic BP (90 - 180 mmHg)", ImeAction.Done, {}, { focusManager.clearFocus() })
        ToggleLine("Hemodynamically stable (off escalating pressors)", hemoStable) { hemoStable = it }
        ToggleLine("Adequate mentation & airway cough", mentationOk) { mentationOk = it }
        ToggleLine("Signs of distress / diaphoresis / paradox", distress) { distress = it }
        ScaleResultBannerWithInsert(
            isWarning = eval.outcome != SbtOutcome.READY_AND_TOLERATING,
            lines = buildList {
                add("SBT Status: ${eval.outcome.name.replace('_', ' ')}")
                if (!eval.readinessMet) {
                    add("Readiness criteria not met (requires FiO2 <= 0.50, PEEP <= 8, stable hemodynamics & cough).")
                }
                addAll(eval.safetyStopReasons)
            },
            isArabic = isArabic
        )
    }
}
