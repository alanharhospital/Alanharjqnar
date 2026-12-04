package com.example.ui.nursing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.pdf.ClinicalPdfExporter
import com.example.core.pdf.ClinicalPdfReportPayload
import com.example.core.pdf.ClinicalPdfSection
import com.example.domain.dosage.ClinicalDosageEngine
import com.example.domain.nursing.NursingCalculators
import com.example.ui.theme.ClinicalMonoFamily
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun FluidBalanceAndIvTab(copy: NursingHubCopy) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Fluid Balance I/O states
    var ivIntake by rememberSaveable { mutableStateOf("") }
    var oralIntake by rememberSaveable { mutableStateOf("") }
    var bloodOtherIntake by rememberSaveable { mutableStateOf("") }
    var urineOut by rememberSaveable { mutableStateOf("") }
    var drainsOut by rememberSaveable { mutableStateOf("") }
    var giLoss by rememberSaveable { mutableStateOf("") }
    var weightKg by rememberSaveable { mutableStateOf("") }
    var hoursWindow by rememberSaveable { mutableStateOf("24") }

    // IV Infusion & Drip states
    var ivVolume by rememberSaveable { mutableStateOf("") }
    var ivTimeHours by rememberSaveable { mutableStateOf("") }
    var ivTimeMinutes by rememberSaveable { mutableStateOf("") }
    var dropFactor by rememberSaveable { mutableStateOf("20") }
    var pumpRateInput by rememberSaveable { mutableStateOf("") }

    // Vasoactive Pump states
    var vasoDose by rememberSaveable { mutableStateOf("") }
    var vasoWeight by rememberSaveable { mutableStateOf("") }
    var vasoDrugMg by rememberSaveable { mutableStateOf("") }
    var vasoBagMl by rememberSaveable { mutableStateOf("250") }

    var pdfStatusMessage by rememberSaveable { mutableStateOf("") }
    var pendingPdfPayload by remember { mutableStateOf<ClinicalPdfReportPayload?>(null) }

    val createFluidPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val payload = pendingPdfPayload
        if (uri != null && payload != null) {
            val ok = ClinicalPdfExporter.exportToUri(context, uri, payload)
            pdfStatusMessage = if (ok) copy.pdfExportSuccessMessage else copy.pdfExportErrorMessage
        }
    }

    val ioResult = remember(ivIntake, oralIntake, bloodOtherIntake, urineOut, drainsOut, giLoss, weightKg, hoursWindow) {
        val hasAny = listOf(ivIntake, oralIntake, bloodOtherIntake, urineOut, drainsOut, giLoss).any { it.isNotBlank() }
        if (!hasAny) null else NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = ivIntake.toDoubleOrNull() ?: 0.0,
            oralFluidsMl = oralIntake.toDoubleOrNull() ?: 0.0,
            bloodOrOtherIntakeMl = bloodOtherIntake.toDoubleOrNull() ?: 0.0,
            urineOutputMl = urineOut.toDoubleOrNull() ?: 0.0,
            drainsOutputMl = drainsOut.toDoubleOrNull() ?: 0.0,
            gastrointestinalLossMl = giLoss.toDoubleOrNull() ?: 0.0,
            weightKg = weightKg.toDoubleOrNull(),
            hours = hoursWindow.toDoubleOrNull() ?: 24.0
        )
    }

    val ivRate = remember(ivVolume, ivTimeHours) {
        val v = ivVolume.toDoubleOrNull()
        val h = ivTimeHours.toDoubleOrNull()
        if (v != null && h != null) NursingCalculators.calculateIvFluidRate(v, h) else null
    }
    val dripRate = remember(ivVolume, ivTimeMinutes, dropFactor) {
        val v = ivVolume.toDoubleOrNull()
        val m = ivTimeMinutes.toDoubleOrNull()
        val df = dropFactor.toIntOrNull()
        if (v != null && m != null && df != null) NursingCalculators.calculateIvDripRate(v, m, df) else null
    }
    val durationPair = remember(ivVolume, pumpRateInput) {
        val v = ivVolume.toDoubleOrNull()
        val r = pumpRateInput.toDoubleOrNull()
        if (v != null && r != null) NursingCalculators.calculateInfusionTime(v, r) else null
    }
    val vasoResult = remember(vasoDose, vasoWeight, vasoDrugMg, vasoBagMl) {
        val d = vasoDose.toDoubleOrNull()
        val w = vasoWeight.toDoubleOrNull()
        val mg = vasoDrugMg.toDoubleOrNull()
        val ml = vasoBagMl.toDoubleOrNull()
        if (d != null && w != null && mg != null && ml != null) {
            ClinicalDosageEngine.calculateVasoactiveInfusionRate(d, w, mg, ml)
        } else {
            null
        }
    }

    fun buildFluidsPdfPayload(): ClinicalPdfReportPayload {
        val hasAlert = ioResult?.clinicalFlag?.let { it.contains("Oliguria") || it.contains("Anuria") } == true
        val warningText = if (hasAlert) ioResult?.clinicalFlag else null

        val ioLines = if (ioResult != null) {
            val sign = if (ioResult.netBalanceMl > 0) "+" else ""
            buildList {
                add("IV Infusions: ${ivIntake.ifBlank { "0" }} mL | Oral/Enteral: ${oralIntake.ifBlank { "0" }} mL | Blood/Other: ${bloodOtherIntake.ifBlank { "0" }} mL")
                add("Urine Output: ${urineOut.ifBlank { "0" }} mL | Drains: ${drainsOut.ifBlank { "0" }} mL | GI Loss: ${giLoss.ifBlank { "0" }} mL")
                add("${copy.totalIntakeLabel}: ${fmt1(ioResult.totalIntakeMl)} mL")
                add("${copy.totalOutputLabel}: ${fmt1(ioResult.totalOutputMl)} mL")
                add("${copy.netBalanceLabel}: $sign${fmt1(ioResult.netBalanceMl)} mL (Window: ${hoursWindow.ifBlank { "24" }} hrs)")
                ioResult.urineRateMlKgHr?.let {
                    add("${copy.urineRateLabel}: ${fmt2(it)} mL/kg/hr")
                }
                add("Clinical Interpretation: ${ioResult.clinicalFlag}")
            }
        } else {
            listOf("No active Fluid I/O values entered in current session.")
        }

        val ivLines = buildList {
            if (ivVolume.isNotBlank()) add("Volume: $ivVolume mL")
            ivRate?.let { add("${copy.infusionRateResultLabel}: ${fmt1(it)} mL/hr") }
            dripRate?.let { add("${copy.dripRateResultLabel}: ${fmt1(it)} gtt/min (Drop factor: $dropFactor gtt/mL)") }
            durationPair?.let { (h, m) -> add("${copy.infusionTimeResultLabel}: ${h}h ${m}m") }
            if (isEmpty()) add("No active gravity/pump IV flow parameters entered.")
        }

        val vasoLines = if (vasoResult != null) {
            if (vasoResult.isValid) {
                listOf(
                    "Ordered Dose: $vasoDose mcg/kg/min | Weight: $vasoWeight kg",
                    "Dilution: $vasoDrugMg mg in $vasoBagMl mL (${fmt1(vasoResult.concentrationMcgPerMl)} mcg/mL)",
                    "Calculated Pump Rate: ${fmt2(vasoResult.pumpRateMlPerHour)} mL/hr",
                    vasoResult.alertNote
                )
            } else {
                listOf(vasoResult.alertNote)
            }
        } else {
            listOf("No active vasoactive infusion pump parameters entered.")
        }

        return ClinicalPdfReportPayload(
            documentTitleAr = "تقرير توازن السوائل ومعدلات التسريب الوريدي",
            documentTitleEn = "Official Fluid I/O Balance & IV Infusion Report",
            categoryBadge = "FLUID BALANCE & NURSING REPORT",
            sections = listOf(
                ClinicalPdfSection(
                    sectionTitle = "Fluid Input & Output (I/O) Balance / توازن السوائل الداخل والخارج",
                    lines = ioLines
                ),
                ClinicalPdfSection(
                    sectionTitle = "IV Flow & Gravity Drip Calculations / حسابات التسريب والتنقيط الوريدي",
                    lines = ivLines
                ),
                ClinicalPdfSection(
                    sectionTitle = "Vasoactive Infusion Pump Calculation / حاسبة مضخة الأدوية الوعائية",
                    lines = vasoLines
                )
            ),
            warningBanner = warningText
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .animateContentSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Fluid Balance I/O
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
                    Text(copy.fluidBalanceTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(ivIntake, { ivIntake = it }, copy.ivIntakeLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(oralIntake, { oralIntake = it }, copy.oralIntakeLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(bloodOtherIntake, { bloodOtherIntake = it }, copy.bloodOtherIntakeLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(urineOut, { urineOut = it }, copy.urineOutputLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(drainsOut, { drainsOut = it }, copy.drainsOutputLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(giLoss, { giLoss = it }, copy.giLossLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(weightKg, { weightKg = it }, copy.weightKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(hoursWindow, { hoursWindow = it }, copy.durationHoursLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    if (ioResult != null) {
                        val isAlert = ioResult.clinicalFlag.contains("Oliguria") || ioResult.clinicalFlag.contains("Anuria")
                        ResultBanner(
                            isWarning = isAlert,
                            lines = buildList {
                                add("${copy.totalIntakeLabel}: ${fmt1(ioResult.totalIntakeMl)} mL")
                                add("${copy.totalOutputLabel}: ${fmt1(ioResult.totalOutputMl)} mL")
                                val sign = if (ioResult.netBalanceMl > 0) "+" else ""
                                add("${copy.netBalanceLabel}: $sign${fmt1(ioResult.netBalanceMl)} mL")
                                ioResult.urineRateMlKgHr?.let {
                                    add("${copy.urineRateLabel}: ${fmt2(it)} mL/kg/hr")
                                }
                                add(ioResult.clinicalFlag)
                            }
                        )
                    }
                }
            }

            // Card 2: IV Drip & Infusion Rate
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
                    Text(copy.ivInfusionTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(ivVolume, { ivVolume = it }, copy.volumeMlLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(ivTimeHours, { ivTimeHours = it }, copy.timeHoursLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(ivTimeMinutes, { ivTimeMinutes = it }, copy.timeMinutesLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(dropFactor, { dropFactor = it }, copy.dropFactorLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) }, isInteger = true)
                    NumericInputField(pumpRateInput, { pumpRateInput = it }, copy.rateMlHrLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    val ivLines = buildList {
                        ivRate?.let { add("${copy.infusionRateResultLabel}: ${fmt1(it)} mL/hr") }
                        dripRate?.let { add("${copy.dripRateResultLabel}: ${fmt1(it)} gtt/min") }
                        durationPair?.let { (h, m) -> add("${copy.infusionTimeResultLabel}: ${h}h ${m}m") }
                    }
                    if (ivLines.isNotEmpty()) {
                        ResultBanner(isWarning = false, lines = ivLines)
                    }
                }
            }

            // Card 3: Vasoactive Infusion Pump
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
                    Text(copy.vasoactiveTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(vasoDose, { vasoDose = it }, copy.doseMcgKgMinLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(vasoWeight, { vasoWeight = it }, copy.weightKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(vasoDrugMg, { vasoDrugMg = it }, copy.drugAmountMgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(vasoBagMl, { vasoBagMl = it }, copy.bagVolumeMlLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    if (vasoResult != null) {
                        ResultBanner(
                            isWarning = !vasoResult.isValid,
                            lines = if (vasoResult.isValid) {
                                listOf(
                                    "${copy.concentrationResultLabel}: ${fmt1(vasoResult.concentrationMcgPerMl)} mcg/mL",
                                    "${copy.pumpRateResultLabel}: ${fmt2(vasoResult.pumpRateMlPerHour)} mL/hr",
                                    vasoResult.alertNote
                                )
                            } else {
                                listOf(vasoResult.alertNote)
                            }
                        )
                    }
                }
            }

            // Export Fluid Balance & IV Infusion Calculations as Official PDF
            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    pendingPdfPayload = buildFluidsPdfPayload()
                    val fileName = ClinicalPdfExporter.buildSuggestedFileName("AlAnhar_Fluid_Infusion_Report")
                    createFluidPdfLauncher.launch(fileName)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fluids_export_pdf_btn")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(copy.exportCalculationsPdfButton, fontWeight = FontWeight.Bold)
            }

            if (pdfStatusMessage.isNotBlank()) {
                Text(
                    text = pdfStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("fluids_pdf_status_message")
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun ClinicalDosageAndRenalTab(copy: NursingHubCopy) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Pediatric Dose states
    var pedWeight by rememberSaveable { mutableStateOf("") }
    var pedDoseMgKg by rememberSaveable { mutableStateOf("") }
    var pedFreq by rememberSaveable { mutableStateOf("4") }
    var adultMaxMg by rememberSaveable { mutableStateOf("") }

    // Cockcroft-Gault states
    var crAge by rememberSaveable { mutableStateOf("") }
    var crWeight by rememberSaveable { mutableStateOf("") }
    var crScr by rememberSaveable { mutableStateOf("") }
    var crFemale by rememberSaveable { mutableStateOf(false) }

    // BSA & BMI states
    var bodyWeight by rememberSaveable { mutableStateOf("") }
    var bodyHeight by rememberSaveable { mutableStateOf("") }

    // Insulin Correction states
    var currentBg by rememberSaveable { mutableStateOf("") }
    var targetBg by rememberSaveable { mutableStateOf("120") }
    var isfValue by rememberSaveable { mutableStateOf("50") }

    var dosagePdfStatusMessage by rememberSaveable { mutableStateOf("") }
    var pendingDosagePdfPayload by remember { mutableStateOf<ClinicalPdfReportPayload?>(null) }

    val createDosagePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val payload = pendingDosagePdfPayload
        if (uri != null && payload != null) {
            val ok = ClinicalPdfExporter.exportToUri(context, uri, payload)
            dosagePdfStatusMessage = if (ok) copy.pdfExportSuccessMessage else copy.pdfExportErrorMessage
        }
    }

    val pedResult = remember(pedWeight, pedDoseMgKg, pedFreq, adultMaxMg) {
        val w = pedWeight.toDoubleOrNull()
        val d = pedDoseMgKg.toDoubleOrNull()
        val f = pedFreq.toIntOrNull()
        if (w != null && d != null && f != null) {
            ClinicalDosageEngine.calculatePediatricDose(w, d, f, adultMaxMg.toDoubleOrNull())
        } else null
    }
    val crResult = remember(crAge, crWeight, crScr, crFemale) {
        val a = crAge.toIntOrNull()
        val w = crWeight.toDoubleOrNull()
        val s = crScr.toDoubleOrNull()
        if (a != null && w != null && s != null) {
            ClinicalDosageEngine.calculateCockcroftGaultCrCl(a, w, s, crFemale)
        } else null
    }
    val bsaValue = remember(bodyWeight, bodyHeight) {
        val w = bodyWeight.toDoubleOrNull()
        val h = bodyHeight.toDoubleOrNull()
        if (w != null && h != null) ClinicalDosageEngine.calculateBsaMosteller(w, h) else null
    }
    val bmiResult = remember(bodyWeight, bodyHeight) {
        val w = bodyWeight.toDoubleOrNull()
        val h = bodyHeight.toDoubleOrNull()
        if (w != null && h != null) NursingCalculators.calculateBmi(w, h) else null
    }
    val insulinUnits = remember(currentBg, targetBg, isfValue) {
        val c = currentBg.toDoubleOrNull()
        val t = targetBg.toDoubleOrNull()
        val i = isfValue.toDoubleOrNull()
        if (c != null && t != null && i != null) NursingCalculators.calculateInsulinCorrection(c, t, i) else null
    }

    fun buildDosagePdfPayload(): ClinicalPdfReportPayload {
        val pedLines = if (pedResult != null) {
            if (pedResult.isValid) {
                listOf(
                    "Weight: $pedWeight kg | Ordered Dose: $pedDoseMgKg mg/kg/dose | Frequency: $pedFreq/day",
                    "${copy.singleDoseResultLabel}: ${fmt1(pedResult.singleDoseMg)} mg",
                    "${copy.dailyDoseResultLabel}: ${fmt1(pedResult.totalDailyDoseMg)} mg/day",
                    pedResult.alertNote
                )
            } else {
                listOf(pedResult.alertNote)
            }
        } else {
            listOf("No pediatric dosage parameters entered in current session.")
        }

        val crLines = if (crResult != null) {
            if (crResult.isValid) {
                listOf(
                    "Age: $crAge yrs | Weight: $crWeight kg | SCr: $crScr mg/dL | Female: $crFemale",
                    "${copy.crClResultLabel}: ${fmt1(crResult.crClMlPerMin)} mL/min",
                    "Renal Stage: ${crResult.ckdStage.label}"
                )
            } else {
                listOf(crResult.interpretation)
            }
        } else {
            listOf("No Cockcroft-Gault CrCl parameters entered.")
        }

        val anthropometricLines = buildList {
            if (bsaValue != null && bsaValue > 0.0) {
                add("${copy.bsaResultLabel}: ${fmt2(bsaValue)} m² (Weight: $bodyWeight kg, Height: $bodyHeight cm)")
            }
            if (bmiResult != null && bmiResult.isValid) {
                add("${copy.bmiResultLabel}: ${fmt1(bmiResult.bmi)} kg/m² (${bmiResult.categoryLabel})")
            }
            if (isEmpty()) add("No BSA / BMI parameters entered.")
        }

        val insulinLines = if (insulinUnits != null) {
            listOf(
                "Current BG: $currentBg mg/dL | Target BG: $targetBg mg/dL | ISF: $isfValue",
                "${copy.insulinUnitsResultLabel}: ${fmt1(insulinUnits)} units"
            )
        } else {
            listOf("No insulin correction parameters entered.")
        }

        val warningBanner = when {
            pedResult?.isCappedToAdultMax == true -> pedResult.alertNote
            crResult != null && crResult.isValid && crResult.crClMlPerMin < 30.0 ->
                "Renal Impairment Alert: CrCl ${fmt1(crResult.crClMlPerMin)} mL/min (${crResult.ckdStage.label})"
            else -> null
        }

        return ClinicalPdfReportPayload(
            documentTitleAr = "تقرير حسابات الجرعات السريرية ووظائف الكلى",
            documentTitleEn = "Official Clinical Dosage & Renal Clearance Report",
            categoryBadge = "CLINICAL DOSAGE & RENAL REPORT",
            sections = listOf(
                ClinicalPdfSection(
                    sectionTitle = "Pediatric Dosage & Adult Max Ceiling / حاسبة جرعات الأطفال",
                    lines = pedLines
                ),
                ClinicalPdfSection(
                    sectionTitle = "Cockcroft-Gault Creatinine Clearance / تصفية الكرياتينين ومراحل الكلى",
                    lines = crLines
                ),
                ClinicalPdfSection(
                    sectionTitle = "Mosteller BSA & WHO BMI / مساحة سطح الجسم ومؤشر كتلة الجسم",
                    lines = anthropometricLines
                ),
                ClinicalPdfSection(
                    sectionTitle = "Rapid Insulin Correction / معامل تصحيح الأنسولين السريع",
                    lines = insulinLines
                )
            ),
            warningBanner = warningBanner
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .animateContentSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Pediatric Dose Card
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
                    Text(copy.pediatricTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(pedWeight, { pedWeight = it }, copy.weightKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(pedDoseMgKg, { pedDoseMgKg = it }, copy.doseMgKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(pedFreq, { pedFreq = it }, copy.freqPerDayLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) }, isInteger = true)
                    NumericInputField(adultMaxMg, { adultMaxMg = it }, copy.adultMaxMgLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    if (pedResult != null) {
                        ResultBanner(
                            isWarning = !pedResult.isValid || pedResult.isCappedToAdultMax,
                            lines = if (pedResult.isValid) {
                                listOf(
                                    "${copy.singleDoseResultLabel}: ${fmt1(pedResult.singleDoseMg)} mg",
                                    "${copy.dailyDoseResultLabel}: ${fmt1(pedResult.totalDailyDoseMg)} mg/day",
                                    pedResult.alertNote
                                )
                            } else {
                                listOf(pedResult.alertNote)
                            }
                        )
                    }
                }
            }

            // CrCl Card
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
                    Text(copy.crClTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(crAge, { crAge = it }, copy.ageYearsLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) }, isInteger = true)
                    NumericInputField(crWeight, { crWeight = it }, copy.weightKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(crScr, { crScr = it }, copy.serumCreatinineLabel, ImeAction.Done, {}, { focusManager.clearFocus() })
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { crFemale = !crFemale }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(copy.femaleSexLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = crFemale, onCheckedChange = { crFemale = it })
                    }

                    if (crResult != null) {
                        ResultBanner(
                            isWarning = !crResult.isValid || crResult.crClMlPerMin < 30.0,
                            lines = if (crResult.isValid) {
                                listOf(
                                    "${copy.crClResultLabel}: ${fmt1(crResult.crClMlPerMin)} mL/min",
                                    crResult.ckdStage.label
                                )
                            } else {
                                listOf(crResult.interpretation)
                            }
                        )
                    }
                }
            }

            // BSA & BMI Card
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
                    Text(copy.bsaBmiTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(bodyWeight, { bodyWeight = it }, copy.weightKgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(bodyHeight, { bodyHeight = it }, copy.heightCmLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    val lines = buildList {
                        if (bsaValue != null && bsaValue > 0.0) {
                            add("${copy.bsaResultLabel}: ${fmt2(bsaValue)} m²")
                        }
                        if (bmiResult != null && bmiResult.isValid) {
                            add("${copy.bmiResultLabel}: ${fmt1(bmiResult.bmi)} kg/m² (${bmiResult.categoryLabel})")
                        }
                    }
                    if (lines.isNotEmpty()) {
                        ResultBanner(isWarning = false, lines = lines)
                    }
                }
            }

            // Insulin Correction Card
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
                    Text(copy.insulinTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    NumericInputField(currentBg, { currentBg = it }, copy.currentBgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(targetBg, { targetBg = it }, copy.targetBgLabel, ImeAction.Next, { focusManager.moveFocus(FocusDirection.Next) })
                    NumericInputField(isfValue, { isfValue = it }, copy.isfLabel, ImeAction.Done, {}, { focusManager.clearFocus() })

                    if (insulinUnits != null) {
                        ResultBanner(
                            isWarning = false,
                            lines = listOf("${copy.insulinUnitsResultLabel}: ${fmt1(insulinUnits)} units")
                        )
                    }
                }
            }

            // Export Clinical Dosage & Renal Calculations as Official PDF
            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    pendingDosagePdfPayload = buildDosagePdfPayload()
                    val fileName = ClinicalPdfExporter.buildSuggestedFileName("AlAnhar_Dosage_Renal_Report")
                    createDosagePdfLauncher.launch(fileName)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dosage_export_pdf_btn")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(copy.exportCalculationsPdfButton, fontWeight = FontWeight.Bold)
            }

            if (dosagePdfStatusMessage.isNotBlank()) {
                Text(
                    text = dosagePdfStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("dosage_pdf_status_message")
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NumericInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    imeAction: ImeAction,
    onNext: () -> Unit,
    onDone: () -> Unit = {},
    isInteger: Boolean = false
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, softWrap = true) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isInteger) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onNext() },
            onDone = { onDone() }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusEvent { state ->
                if (state.isFocused) {
                    scope.launch { bringIntoViewRequester.bringIntoView() }
                }
            }
    )
}

@Composable
internal fun ResultBanner(
    isWarning: Boolean,
    lines: List<String>
) {
    Card(
        modifier = Modifier.animateContentSize(),
        colors = CardDefaults.cardColors(
            containerColor = if (isWarning) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isWarning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = lines.firstOrNull().orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = ClinicalMonoFamily,
                            textDirection = TextDirection.Content
                        ),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        softWrap = true
                    )
                }
                lines.drop(1).forEach { line ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.2f))
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        softWrap = true
                    )
                }
            } else {
                lines.forEachIndexed { idx, line ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
                    }
                    Text(
                        text = line,
                        style = if (idx == 0) {
                            MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = ClinicalMonoFamily,
                                textDirection = TextDirection.Content
                            )
                        } else {
                            MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                        },
                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        softWrap = true
                    )
                }
            }
        }
    }
}

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)
private fun fmt2(value: Double): String = String.format(Locale.US, "%.2f", value)
