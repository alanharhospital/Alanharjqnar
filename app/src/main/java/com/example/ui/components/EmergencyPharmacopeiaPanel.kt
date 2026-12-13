package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.EmergencyPharmacopeiaItem
import java.util.Locale

private val PharmaAccent = Color(0xFF0B6B5B)
private val PharmaContainer = Color(0xFFE9F6F2)
private val DangerAccent = Color(0xFF9A1B1B)
private val DangerContainer = Color(0xFFFDECEC)

/**
 * Emergency / ICU pharmacopeia browser with a live creatinine-clearance slider.
 *
 * The slider is the interactive CrCl selector required by the directive: every drug card recomputes
 * its renal bucket as the value changes, so a dose is never shown without its renal context.
 *
 * All values come from the offline vault; [adjustmentFor] is a pure local lookup so dragging the
 * slider never touches IO.
 */
    @OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmergencyPharmacopeiaPanel(
    drugs: List<EmergencyPharmacopeiaItem>,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    initialCrCl: Float = 60f
) {
    if (drugs.isEmpty()) return

    var crCl by remember { mutableStateOf(initialCrCl) }
    var selectedClass by remember { mutableStateOf("ALL") }
    var selectedDeck by remember { mutableStateOf("ALL") }
    val classes = remember(drugs) { drugs.map { it.drugClass }.distinct().sorted() }
    // Curated deck chips (directive section 5): All / Nelson paediatrics / Adult / Emergency-ICU.
    val visible = remember(drugs, selectedClass, selectedDeck) {
        drugs.filter { drug ->
            val classOk = selectedClass == "ALL" || drug.drugClass == selectedClass
            val deckOk = when (selectedDeck) {
                "ALL" -> true
                "PEDIATRICS" -> drug.hasPediatricDose
                "ADULT" -> drug.filterTags.contains("ADULT_MEDICINE")
                "EMERGENCY" -> drug.filterTags.contains("EMERGENCY_ICU")
                else -> true
            }
            classOk && deckOk
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {

        // ---- CrCl selector ----------------------------------------------------------------
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = PharmaContainer,
            border = BorderStroke(1.dp, PharmaAccent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pharma_crcl_selector")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocalPharmacy,
                        contentDescription = null,
                        tint = PharmaAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isArabic) "تصفية الكرياتينين (Cockcroft-Gault)" else "Creatinine clearance (Cockcroft-Gault)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = PharmaAccent,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${crCl.toInt()} mL/min",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.ExtraBold,
                        color = PharmaAccent,
                        modifier = Modifier.testTag("pharma_crcl_value")
                    )
                }
                Slider(
                    value = crCl,
                    onValueChange = { crCl = it },
                    valueRange = 5f..120f,
                    steps = 22,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pharma_crcl_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf(5, 15, 30, 50, 90, 120).forEach { anchor ->
                        TextButton(
                            onClick = { crCl = anchor.toFloat() },
                            modifier = Modifier.testTag("pharma_crcl_preset_$anchor")
                        ) {
                            Text("$anchor", style = MaterialTheme.typography.labelSmall, color = PharmaAccent)
                        }
                    }
                }
                Text(
                    text = if (isArabic) {
                        "اسحب لتحديث الجرعة المعدّلة لكل دواء فوراً. القيم من دستور أدوية الطوارئ المحلي."
                    } else {
                        "Drag to recompute every renal dose instantly. Values come from the offline pharmacopeia."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- Curated deck filter -----------------------------------------------------------
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("ALL", if (isArabic) "كل الأدوية 🌐" else "All Drugs 🌐", drugs.size),
                Triple("PEDIATRICS", if (isArabic) "نيلسون للأطفال 👶" else "Nelson Pediatrics 👶",
                    drugs.count { it.hasPediatricDose }),
                Triple("ADULT", if (isArabic) "طب البالغين 🩺" else "Adult Medicine 🩺", drugs.size),
                Triple("EMERGENCY", if (isArabic) "طوارئ / عناية مركزة 🚨" else "Emergency / ICU 🚨", drugs.size)
            ).forEach { (deckKey, deckLabel, deckCount) ->
                FilterChip(
                    selected = selectedDeck == deckKey,
                    onClick = { selectedDeck = deckKey },
                    label = { Text("$deckLabel ($deckCount)", maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pharma_deck_${deckKey.lowercase(Locale.ROOT)}")
                )
            }
        }

        // ---- Class filter ------------------------------------------------------------------
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedClass == "ALL",
                onClick = { selectedClass = "ALL" },
                label = { Text(if (isArabic) "الكل (${drugs.size})" else "All (${drugs.size})") },
                modifier = Modifier.testTag("pharma_class_all")
            )
            classes.forEach { drugClass ->
                FilterChip(
                    selected = selectedClass == drugClass,
                    onClick = { selectedClass = drugClass },
                    label = { Text(drugClass) },
                    modifier = Modifier.testTag("pharma_class_${drugClass.lowercase(Locale.ROOT)}")
                )
            }
        }

        visible.forEach { drug ->
            val band = remember(drug, crCl) { drug.renalAdjustmentFor(crCl.toDouble()) }
            EmergencyDrugCard(
                drug = drug,
                crCl = crCl.toDouble(),
                bandLabel = band?.let { if (isArabic) it.labelAr else it.labelEn }.orEmpty(),
                bandInstruction = band?.instruction.orEmpty(),
                isArabic = isArabic
            )
        }

        Text(
            text = if (isArabic) {
                "⚠️ مرجع سريري مساعد فقط — القرار النهائي للطبيب المعالج وصيدلي المستشفى."
            } else {
                "⚠️ Decision support only — the attending physician and hospital pharmacist retain final authority."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmergencyDrugCard(
    drug: EmergencyPharmacopeiaItem,
    crCl: Double,
    bandLabel: String,
    bandInstruction: String,
    isArabic: Boolean
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pharma_drug_${drug.drugId}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, PharmaAccent.copy(alpha = 0.3f)),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = drug.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PharmaAccent.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = drug.drugClass,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = PharmaAccent
                    )
                }
            }
            if (drug.tradeNames.isNotEmpty()) {
                Text(
                    text = drug.tradeNames.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Approved critical hospital stock: the pending-pharmacy warning was retired by the
            // pharmacy committee directive of 2026-12-05, so the card states approval instead.
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (drug.isApprovedCriticalStock) Color(0xFFE7F5EC) else DangerContainer,
                modifier = Modifier.testTag("pharma_approval_${drug.drugId.lowercase(Locale.ROOT)}")
            ) {
                Text(
                    text = if (drug.isApprovedCriticalStock) {
                        if (isArabic) "✔ مخزون حرج معتمد بالمستشفى" else "✔ Approved critical hospital stock"
                    } else if (isArabic) {
                        "مصدر: ملحق صيدلية المستشفى — يلزم توقيع لجنة الصيدلة"
                    } else {
                        "Source: hospital formulary supplement — pharmacy committee sign-off required"
                    },
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (drug.isApprovedCriticalStock) Color(0xFF1B6B3A) else DangerAccent
                )
            }

            LabeledPharmaLine(
                label = if (isArabic) "الجرعة الإسعافية" else "Emergency dose",
                value = drug.adultEmergencyDose,
                isArabic = isArabic
            )
            if (drug.infusionProtocol.isNotBlank()) {
                LabeledPharmaLine(
                    label = if (isArabic) "بروتوكول التسريب" else "Infusion protocol",
                    value = drug.infusionProtocol,
                    isArabic = isArabic
                )
            }

            HorizontalDivider(color = PharmaAccent.copy(alpha = 0.2f))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PharmaAccent.copy(alpha = 0.08f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pharma_renal_${drug.drugId}")
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isArabic) {
                            "تعديل كلوي عند CrCl ${crCl.toInt()} مل/د" + if (bandLabel.isNotBlank()) " — $bandLabel" else ""
                        } else {
                            "Renal adjustment at CrCl ${crCl.toInt()} mL/min" + if (bandLabel.isNotBlank()) " — $bandLabel" else ""
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = PharmaAccent
                    )
                    Text(
                        text = bandInstruction.ifBlank {
                            if (isArabic) "لا يوجد تعديل منشور لهذه الفئة"
                            else "No published adjustment for this band"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (drug.hasDialysisGuidance) {
                        Text(
                            text = (if (isArabic) "الغسيل (HD/CRRT): " else "Dialysis (HD/CRRT): ") + drug.dialysisDosingHd,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = PharmaAccent
                        )
                    }
                }
            }

            if (drug.blackBoxWarning.isNotBlank()) {
                OutlinedCard(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DangerAccent.copy(alpha = 0.4f)),
                    colors = CardDefaults.outlinedCardColors(containerColor = DangerContainer)
                ) {
                    Row(modifier = Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = DangerAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = drug.blackBoxWarning,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = DangerAccent
                        )
                    }
                }
            }

            if (drug.monitoringParameters.isNotEmpty()) {
                Text(
                    text = (if (isArabic) "المراقبة: " else "Monitoring: ") +
                        drug.monitoringParameters.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LabeledPharmaLine(label: String, value: String, isArabic: Boolean) {
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Compact self-test badge: shows the result of the headless 50-case regression run so a clinician or
 * QA engineer can see the engine's accuracy without leaving the app.
 */
@Composable
fun BenchmarkResultBadge(
    totalCases: Int,
    passedCases: Int,
    accuracyPercent: Double,
    contraindicationViolations: Int,
    mockLeaks: Int,
    durationMillis: Long,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val healthy = contraindicationViolations == 0 && mockLeaks == 0 && passedCases == totalCases
    val accent = if (healthy) PharmaAccent else DangerAccent
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("benchmark_result_badge")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isArabic) "التحقق الذاتي للحالات المرجعية" else "Reference-case self-test",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = if (isArabic) {
                    "نجح $passedCases من $totalCases (%.1f%%) · محظور مقترح: $contraindicationViolations · تسريب بروتوكول: $mockLeaks · ${durationMillis} مللي ثانية"
                        .format(accuracyPercent)
                } else {
                    "$passedCases/$totalCases passed (%.1f%%) · contraindicated: $contraindicationViolations · leaks: $mockLeaks · ${durationMillis} ms"
                        .format(accuracyPercent)
                },
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}
