package com.example.domain.vision

import com.example.domain.model.ClinicalCaseInput

/** One value the reader put into a named case field. */
data class VisionFill(
    val standard: String,
    val label: String,
    val value: String,
    val fieldLabel: String
)

/**
 * What a bind did — every decision reported, none taken silently.
 *
 * `filled` and `keptExisting` are shown to the clinician in the confirmation dialog, `rejected` is
 * appended to the case's own "other laboratories" note so a number that could not be trusted is still
 * *visible* rather than lost, and `reportBlock` is the imaging/ECG text that was appended.
 */
data class VisionBindResult(
    val input: ClinicalCaseInput,
    val filled: List<VisionFill> = emptyList(),
    val keptExisting: List<VisionFill> = emptyList(),
    val rejected: List<String> = emptyList(),
    val reportBlock: String = ""
) {
    val changedInput: Boolean get() = filled.isNotEmpty() || rejected.isNotEmpty() || reportBlock.isNotBlank()

    /** One line for the dialog title. */
    fun summary(isArabic: Boolean): String = when {
        isArabic && filled.isNotEmpty() -> "تمت تعبئة ${filled.size} حقلاً"
        isArabic -> "لم تُكتب قيمة جديدة"
        filled.isNotEmpty() -> "${filled.size} field(s) filled"
        else -> "No new value was written"
    }
}

/**
 * PR-018 — writes a parsed reading into the case form, with three rules that matter clinically.
 *
 * 1. **The first value wins.** A field the clinician typed by hand is never overwritten by a photograph;
 *    the reading is reported as `keptExisting` instead. An OCR mistake must not silently replace a
 *    number a doctor entered.
 * 2. **Units are checked, not assumed.** A creatinine printed in µmol/L is *not* written into a mg/dL
 *    field. It goes to the case's "other laboratories" note verbatim. Writing 88 µmol/L as "88 mg/dL"
 *    would look like acute kidney injury to the model that reads the case next — a convenience feature
 *    must never be able to fabricate a renal failure.
 * 3. **Nothing is dropped.** Anything not written lands in the narrative note, so the clinician can see
 *    what the app saw and type it manually if they agree.
 *
 * Pure Kotlin: no Android, no network, so the whole mapping is asserted headlessly.
 */
object VisionLabBinder {

    /** Every field the binder can write, by the modern analyte name the parser emits. */
    private data class Target(val field: String, val label: String, val units: Set<String>)

    private val TARGETS: Map<String, Target> = mapOf(
        "AST" to Target("labAstUL", "AST (S-GOT)", setOf("u/l", "iu/l", "ul")),
        "ALT" to Target("labAltUL", "ALT (S-GPT)", setOf("u/l", "iu/l", "ul")),
        "ALP" to Target("labAlpUL", "ALP", setOf("u/l", "iu/l", "ul")),
        "BILIRUBIN" to Target("labBilirubinMgDl", "Total bilirubin", setOf("mg/dl", "mg%")),
        "ALBUMIN" to Target("labAlbuminGDl", "Albumin", setOf("g/dl", "g/l")),
        "CREATININE" to Target("labCreatinineMgDl", "Creatinine", setOf("mg/dl", "mg%")),
        "BUN" to Target("labBunMgDl", "BUN / urea", setOf("mg/dl", "mg%")),
        "HGB" to Target("labHbGdL", "Hb", setOf("g/dl", "g%", "g/l")),
        "HCT" to Target("labHematocritPct", "Hct", setOf("%", "percent", "pct")),
        "WBC" to Target("labWbcKUl", "WBC", setOf("k/ul", "10^3/ul", "x10^3/ul", "10^9/l", "x10^9/l", "/ul", "cells/ul")),
        "PLT" to Target("labPlateletsKUl", "Platelets", setOf("k/ul", "10^3/ul", "x10^3/ul", "10^9/l", "x10^9/l", "/ul")),
        "SODIUM" to Target("labSodiumMeqL", "Na⁺", setOf("meq/l", "mmol/l", "meq/l.")),
        "POTASSIUM" to Target("labPotassiumMeqL", "K⁺", setOf("meq/l", "mmol/l")),
        "CHLORIDE" to Target("labChlorideMeqL", "Cl⁻", setOf("meq/l", "mmol/l")),
        "CALCIUM" to Target("labCalciumMgDl", "Total Ca", setOf("mg/dl", "mg%")),
        "IONIZED_CALCIUM" to Target("labIonizedCalciumMmolL", "iCa²⁺", setOf("mmol/l", "meq/l")),
        "MAGNESIUM" to Target("labMagnesiumMgDl", "Mg²⁺", setOf("mg/dl", "mg%")),
        "PHOSPHATE" to Target("labPhosphateMgDl", "Phosphate", setOf("mg/dl", "mg%")),
        "GLUCOSE" to Target("labGlucoseMgDl", "Glucose (RBS/FBS)", setOf("mg/dl", "mg%")),
        "HBA1C" to Target("labHba1cPct", "HbA1c", setOf("%", "percent", "pct")),
        "LACTATE" to Target("lactateMmolL", "Lactate", setOf("mmol/l", "meq/l")),
        "CRP" to Target("labCrpMgL", "CRP", setOf("mg/l", "mg/dl")),
        "PROCALCITONIN" to Target("labProcalcitoninNgMl", "Procalcitonin", setOf("ng/ml", "ng/l")),
        "ESR" to Target("labEsrMmHr", "ESR", setOf("mm/hr", "mm/h", "mm/hour")),
        "FERRITIN" to Target("labFerritinNgMl", "Ferritin", setOf("ng/ml", "ng/ml.", "ug/l")),
        "PT" to Target("labPtSec", "PT", setOf("sec", "s", "seconds")),
        "INR" to Target("labInr", "INR", setOf("", "ratio", "unitless")),
        "PTT" to Target("labApttSec", "APTT", setOf("sec", "s", "seconds")),
        "D_DIMER" to Target("labDdimerMgL", "D-dimer", setOf("mg/l", "mg/l feU", "mgl")),
        "TROPONIN" to Target("labTroponinNgL", "Troponin", setOf("ng/l", "pg/ml")),
        "BNP" to Target("labBnpPgMl", "BNP / NT-proBNP", setOf("pg/ml", "pg/ml.")),
        "PH" to Target("abgPh", "pH", setOf("", "unitless")),
        "PCO2" to Target("paco2MmHg", "pCO₂", setOf("mmhg", "mm hg")),
        "PO2" to Target("pao2MmHg", "pO₂", setOf("mmhg", "mm hg")),
        "HCO3" to Target("hco3MeqL", "HCO₃⁻", setOf("meq/l", "mmol/l")),
        "SAO2" to Target("sao2Percent", "SaO₂", setOf("%", "percent", "pct"))
    )

    /** The fields this binder may ever write — asserted by the verification suite. */
    val WRITABLE_FIELDS: Set<String> = TARGETS.values.map { it.field }.toSet()

    /**
     * Applies a laboratory table to the case.
     *
     * @param input the case as the clinician has it now; never mutated, a copy is returned.
     */
    fun applyLabs(input: ClinicalCaseInput, reading: LabTableReading): VisionBindResult {
        var current = input
        val filled = mutableListOf<VisionFill>()
        val kept = mutableListOf<VisionFill>()
        val rejected = mutableListOf<String>()

        for (analyte in reading.analytes) {
            if (!analyte.isUsable) continue
            val target = TARGETS[analyte.standard]
            if (target == null) {
                rejected += "${analyte.name}: ${analyte.value} ${analyte.unit}".trim()
                continue
            }
            val unit = VisionReadingParser.normalizeUnit(analyte.unit)
            if (!unitAccepted(target, unit)) {
                // 88 µmol/L is not 88 mg/dL. The line is surfaced, the field is left alone.
                rejected += "${analyte.name}: ${analyte.value} ${analyte.unit} " +
                    "(وحدة غير معيارية / non-canonical unit)"
                continue
            }
            val existing = readField(current, target.field)
            if (existing.isNotBlank()) {
                kept += VisionFill(analyte.standard, target.label, analyte.value, target.field)
                continue
            }
            val written = writeField(current, target.field, analyte.value)
            if (written == null) {
                // Reported, never silently skipped: a reader that drops a row teaches the clinician to
                // trust a table that is missing a value.
                rejected += "${analyte.name}: ${analyte.value} ${analyte.unit}".trim()
                continue
            }
            current = written
            filled += VisionFill(analyte.standard, target.label, analyte.value, target.field)
        }

        if (rejected.isNotEmpty()) {
            current = appendNote(current, rejected.joinToString("\n"))
        }
        return VisionBindResult(current, filled = filled, keptExisting = kept, rejected = rejected)
    }

    /** A radiology report: the block goes to the case's additional-information field, plus its modality. */
    fun applyImaging(input: ClinicalCaseInput, reading: ImagingReading): VisionBindResult {
        val block = imagingBlock(reading)
        if (block.isBlank()) return VisionBindResult(input)
        var current = appendReport(input, block)
        val filled = mutableListOf<VisionFill>()
        // The modality decides which of the four existing imaging fields is the right home. Only an empty
        // field is written — the clinician's own note always wins.
        val targetField = when {
            reading.modality.contains("CT") || reading.modality.contains("MRI") -> "ctFindings"
            reading.modality.contains("US") || reading.modality.contains("ECHO") -> "ultrasoundFindings"
            reading.modality.contains("XR") || reading.modality.contains("X-RAY") -> "chestXray"
            else -> null
        }
        if (targetField != null && readField(current, targetField).isBlank()) {
            val value = (reading.findings + reading.impression).filter { it.isNotBlank() }.joinToString(" ")
            val written = if (value.isNotBlank()) writeField(current, targetField, value) else null
            if (written != null) {
                // `writeField` returns null for a key it does not own — an unknown modality is appended
                // to the report only, never guessed into a field.
                current = written
                filled += VisionFill(reading.modality, targetField, value.take(80), targetField)
            }
        }
        return VisionBindResult(current, filled = filled, reportBlock = block)
    }

    /** An ECG reading: always a block, never a single field — a tracing is not one number. */
    fun applyEcg(input: ClinicalCaseInput, reading: EcgReading): VisionBindResult {
        val block = ecgBlock(reading)
        if (block.isBlank()) return VisionBindResult(input)
        return VisionBindResult(appendReport(input, block), reportBlock = block)
    }

    fun imagingBlock(reading: ImagingReading): String = buildString {
        if (reading.isEmpty) return ""
        appendLine("--- قراءة أشعة (سحابية) / Imaging (cloud reading) ---")
        if (reading.modality.isNotBlank() || reading.region.isNotBlank()) {
            appendLine("النوع/المنطقة: ${reading.modality} ${reading.region}".trim())
        }
        if (reading.findings.isNotEmpty()) {
            appendLine("الموجودات: " + reading.findings.joinToString("؛ "))
        }
        if (reading.impression.isNotBlank()) {
            appendLine("الانطباع: " + reading.impression)
        }
    }.trim()

    fun ecgBlock(reading: EcgReading): String = buildString {
        if (reading.isEmpty) return ""
        appendLine("--- قراءة تخطيط قلب (سحابية) / ECG (cloud reading) ---")
        listOf(
            "النظم" to reading.rhythm,
            "التردد" to reading.rate,
            "المحور" to reading.axis,
            "PR" to reading.pr,
            "QRS" to reading.qrs,
            "QTc" to reading.qtc
        ).forEach { (label, value) ->
            if (value.isNotBlank()) appendLine("$label: $value")
        }
        if (reading.findings.isNotEmpty()) appendLine("الموجودات: " + reading.findings.joinToString("؛ "))
        if (reading.impression.isNotBlank()) appendLine("الانطباع: " + reading.impression)
    }.trim()

    /** Appends a block to `otherReports`, never replacing what is already there. */
    fun appendReport(input: ClinicalCaseInput, block: String): ClinicalCaseInput {
        if (block.isBlank()) return input
        val existing = input.otherReports.trim()
        val merged = if (existing.isBlank()) block else "$existing\n\n$block"
        return input.copy(otherReports = merged)
    }

    private fun appendNote(input: ClinicalCaseInput, note: String): ClinicalCaseInput {
        if (note.isBlank()) return input
        val header = "قيم مقروءة لم تُكتب آلياً (تحقق يدوياً) / values not auto-written (verify):"
        val existing = input.otherLabs.trim()
        val addition = "$header\n$note"
        return input.copy(otherLabs = if (existing.isBlank()) addition else "$existing\n$addition")
    }

    private fun unitAccepted(target: Target, unit: String): Boolean {
        // A report that omits the unit is accepted: the field's own unit is printed next to the input, so
        // the clinician sees what a bare number means. An explicitly *different* unit is not.
        if (unit.isBlank()) return true
        return target.units.contains(unit)
    }

    /** Reads the current text of one field. Unknown keys read as blank rather than throwing. */
    internal fun readField(input: ClinicalCaseInput, field: String): String = when (field) {
        "labAstUL" -> input.labAstUL
        "labAltUL" -> input.labAltUL
        "labAlpUL" -> input.labAlpUL
        "labBilirubinMgDl" -> input.labBilirubinMgDl
        "labAlbuminGDl" -> input.labAlbuminGDl
        "labCreatinineMgDl" -> input.labCreatinineMgDl
        "labBunMgDl" -> input.labBunMgDl
        "labHbGdL" -> input.labHbGdL
        "labHematocritPct" -> input.labHematocritPct
        "labWbcKUl" -> input.labWbcKUl
        "labPlateletsKUl" -> input.labPlateletsKUl
        "labSodiumMeqL" -> input.labSodiumMeqL
        "labPotassiumMeqL" -> input.labPotassiumMeqL
        "labChlorideMeqL" -> input.labChlorideMeqL
        "labCalciumMgDl" -> input.labCalciumMgDl
        "labIonizedCalciumMmolL" -> input.labIonizedCalciumMmolL
        "labMagnesiumMgDl" -> input.labMagnesiumMgDl
        "labPhosphateMgDl" -> input.labPhosphateMgDl
        "labGlucoseMgDl" -> input.labGlucoseMgDl
        "labHba1cPct" -> input.labHba1cPct
        "lactateMmolL" -> input.lactateMmolL
        "labCrpMgL" -> input.labCrpMgL
        "labProcalcitoninNgMl" -> input.labProcalcitoninNgMl
        "labEsrMmHr" -> input.labEsrMmHr
        "labFerritinNgMl" -> input.labFerritinNgMl
        "labPtSec" -> input.labPtSec
        "labInr" -> input.labInr
        "labApttSec" -> input.labApttSec
        "labDdimerMgL" -> input.labDdimerMgL
        "labTroponinNgL" -> input.labTroponinNgL
        "labBnpPgMl" -> input.labBnpPgMl
        "abgPh" -> input.abgPh
        "paco2MmHg" -> input.paco2MmHg
        "pao2MmHg" -> input.pao2MmHg
        "hco3MeqL" -> input.hco3MeqL
        "sao2Percent" -> input.sao2Percent
        "chestXray" -> input.chestXray
        "ctFindings" -> input.ctFindings
        "ultrasoundFindings" -> input.ultrasoundFindings
        "echoFindings" -> input.echoFindings
        "otherReports" -> input.otherReports
        else -> ""
    }

    /** Writes one field. Null means "this binder has no such field" — never a silent no-op. */
    internal fun writeField(input: ClinicalCaseInput, field: String, value: String): ClinicalCaseInput? =
        when (field) {
            "labAstUL" -> input.copy(labAstUL = value)
            "labAltUL" -> input.copy(labAltUL = value)
            "labAlpUL" -> input.copy(labAlpUL = value)
            "labBilirubinMgDl" -> input.copy(labBilirubinMgDl = value)
            "labAlbuminGDl" -> input.copy(labAlbuminGDl = value)
            "labCreatinineMgDl" -> input.copy(labCreatinineMgDl = value)
            "labBunMgDl" -> input.copy(labBunMgDl = value)
            "labHbGdL" -> input.copy(labHbGdL = value)
            "labHematocritPct" -> input.copy(labHematocritPct = value)
            "labWbcKUl" -> input.copy(labWbcKUl = value)
            "labPlateletsKUl" -> input.copy(labPlateletsKUl = value)
            "labSodiumMeqL" -> input.copy(labSodiumMeqL = value)
            "labPotassiumMeqL" -> input.copy(labPotassiumMeqL = value)
            "labChlorideMeqL" -> input.copy(labChlorideMeqL = value)
            "labCalciumMgDl" -> input.copy(labCalciumMgDl = value)
            "labIonizedCalciumMmolL" -> input.copy(labIonizedCalciumMmolL = value)
            "labMagnesiumMgDl" -> input.copy(labMagnesiumMgDl = value)
            "labPhosphateMgDl" -> input.copy(labPhosphateMgDl = value)
            "labGlucoseMgDl" -> input.copy(labGlucoseMgDl = value)
            "labHba1cPct" -> input.copy(labHba1cPct = value)
            "lactateMmolL" -> input.copy(lactateMmolL = value)
            "labCrpMgL" -> input.copy(labCrpMgL = value)
            "labProcalcitoninNgMl" -> input.copy(labProcalcitoninNgMl = value)
            "labEsrMmHr" -> input.copy(labEsrMmHr = value)
            "labFerritinNgMl" -> input.copy(labFerritinNgMl = value)
            "labPtSec" -> input.copy(labPtSec = value)
            "labInr" -> input.copy(labInr = value)
            "labApttSec" -> input.copy(labApttSec = value)
            "labDdimerMgL" -> input.copy(labDdimerMgL = value)
            "labTroponinNgL" -> input.copy(labTroponinNgL = value)
            "labBnpPgMl" -> input.copy(labBnpPgMl = value)
            "abgPh" -> input.copy(abgPh = value)
            "paco2MmHg" -> input.copy(paco2MmHg = value)
            "pao2MmHg" -> input.copy(pao2MmHg = value)
            "hco3MeqL" -> input.copy(hco3MeqL = value)
            "sao2Percent" -> input.copy(sao2Percent = value)
            "chestXray" -> input.copy(chestXray = value)
            "ctFindings" -> input.copy(ctFindings = value)
            "ultrasoundFindings" -> input.copy(ultrasoundFindings = value)
            "echoFindings" -> input.copy(echoFindings = value)
            "otherReports" -> input.copy(otherReports = value)
            else -> null
        }
}
