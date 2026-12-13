package com.example.domain.labs

import com.example.domain.model.ClinicalCaseInput

/**
 * PR-004 — proposals, and the single place that writes a ticked proposal into the case.
 *
 * The reader never touches `ClinicalCaseInput`. This file does, one field at a time, for exactly the
 * rows the clinician accepted. Three guarantees, each asserted in the headless suite:
 *
 * 1. **Nothing is overwritten by default.** [defaultSelection] excludes every field that already has
 *    a value, so applying a scan to a case that already has a creatinine cannot silently replace it.
 *    Replacing is possible — the clinician ticks the row — but it is never the default.
 * 2. **Nothing else changes.** [apply] returns a copy in which every field outside the accepted set
 *    is byte-for-byte identical to the input.
 * 3. **Only the field's own unit is written.** Conversions happen in the reader; the string that
 *    lands in the case is already the number the field is labelled with.
 */

enum class LabScanConfidence(val rank: Int) {
    LOW(0),
    MEDIUM(1),
    HIGH(2)
}

enum class LabScanNoteKind {
    /** No unit was printed next to the value; the field's own unit was assumed. */
    NO_UNIT,

    /** The printed unit differs from the field's unit and was converted. */
    UNIT_CONVERTED,

    /** The value is inside the analyte's hard window but outside its usual range — look at the photo. */
    OUTSIDE_TYPICAL,

    /** The row was read from an alias (Hgb, SGPT, urea...), not the analyte's primary label. */
    LABEL_VARIANT
}

data class LabScanNote(val kind: LabScanNoteKind, val detail: String)

/** One row of the review table: what was printed, what it means, and how sure the reader is. */
data class LabProposal(
    val field: LabField,
    val lineNumber: Int,
    val rawLine: String,
    val matchedLabel: String,
    val printedValue: String,
    val printedUnit: String,
    /** Value expressed in [LabField.unit] — the number that will be written if accepted. */
    val value: Double,
    val displayValue: String,
    val confidence: LabScanConfidence,
    val notes: List<LabScanNote> = emptyList()
)

enum class LabScanRejectionReason {
    /** A label was found but no number followed it. */
    NO_VALUE,

    /** A number was found but it is impossible for this analyte — usually an OCR digit slip. */
    IMPLAUSIBLE_VALUE,

    /** The unit printed is not one this analyte is reported in (a number beside `g/dL` is not creatinine). */
    IMPLAUSIBLE_UNIT,

    /** The line named the variant this field must not capture (direct bilirubin, ratio, urine...). */
    EXCLUDED_VARIANT,

    /** The same field was read twice; the more confident row was kept. */
    DUPLICATE,

    /** The value was printed as a limit (`<0.01`), which is not a measurement. */
    COMPARISON_VALUE
}

data class LabScanRejection(
    val lineNumber: Int,
    val line: String,
    val reason: LabScanRejectionReason,
    val field: LabField? = null
)

data class LabScanResult(
    val proposals: List<LabProposal>,
    val rejections: List<LabScanRejection> = emptyList(),
    val unreadLineCount: Int = 0,
    val lineCount: Int = 0,
    val truncated: Boolean = false
) {
    val isEmpty: Boolean get() = proposals.isEmpty()

    fun proposalsIn(panel: LabPanel): List<LabProposal> = proposals.filter { it.field.panel == panel }

    /** Panels that produced at least one row, in catalog order. */
    val panels: List<LabPanel>
        get() = LabPanel.entries.filter { panel -> proposals.any { it.field.panel == panel } }

    fun count(reason: LabScanRejectionReason): Int = rejections.count { it.reason == reason }

    companion object {
        fun empty(): LabScanResult = LabScanResult(proposals = emptyList(), lineCount = 0)
    }
}

object LabScanBinding {

    /** What the case already holds for [field], trimmed. */
    fun currentValue(input: ClinicalCaseInput, field: LabField): String = when (field) {
        LabField.HB -> input.labHbGdL
        LabField.HEMATOCRIT -> input.labHematocritPct
        LabField.WBC -> input.labWbcKUl
        LabField.PLATELETS -> input.labPlateletsKUl
        LabField.SODIUM -> input.labSodiumMeqL
        LabField.POTASSIUM -> input.labPotassiumMeqL
        LabField.CHLORIDE -> input.labChlorideMeqL
        LabField.CALCIUM_TOTAL -> input.labCalciumMgDl
        LabField.CALCIUM_IONIZED -> input.labIonizedCalciumMmolL
        LabField.MAGNESIUM -> input.labMagnesiumMgDl
        LabField.PHOSPHATE -> input.labPhosphateMgDl
        LabField.CREATININE -> input.labCreatinineMgDl
        LabField.BUN -> input.labBunMgDl
        LabField.ALT -> input.labAltUL
        LabField.AST -> input.labAstUL
        LabField.ALP -> input.labAlpUL
        LabField.BILIRUBIN_TOTAL -> input.labBilirubinMgDl
        LabField.ALBUMIN -> input.labAlbuminGDl
        LabField.CRP -> input.labCrpMgL
        LabField.PROCALCITONIN -> input.labProcalcitoninNgMl
        LabField.ESR -> input.labEsrMmHr
        LabField.FERRITIN -> input.labFerritinNgMl
        LabField.PT -> input.labPtSec
        LabField.INR -> input.labInr
        LabField.APTT -> input.labApttSec
        LabField.D_DIMER -> input.labDdimerMgL
        LabField.TROPONIN -> input.labTroponinNgL
        LabField.BNP -> input.labBnpPgMl
        LabField.GLUCOSE -> input.labGlucoseMgDl
        LabField.HBA1C -> input.labHba1cPct
        LabField.PH -> input.abgPh
        LabField.PACO2 -> input.paco2MmHg
        LabField.PAO2 -> input.pao2MmHg
        LabField.HCO3 -> input.hco3MeqL
        LabField.LACTATE -> input.lactateMmolL
        LabField.SAO2 -> input.sao2Percent
    }.trim()

    fun isConflict(input: ClinicalCaseInput, proposal: LabProposal): Boolean =
        currentValue(input, proposal.field).isNotEmpty()

    fun conflicts(input: ClinicalCaseInput, result: LabScanResult): List<LabProposal> =
        result.proposals.filter { isConflict(input, it) }

    /**
     * The fields ticked when the review table first appears.
     *
     * A blank field with a plausible reading is accepted. A field that already holds a value is **not**,
     * and neither is a row the reader itself flags as outside the usual range — the clinician has to
     * look at that one.
     */
    fun defaultSelection(input: ClinicalCaseInput, result: LabScanResult): Set<LabField> =
        result.proposals
            .filter { !isConflict(input, it) }
            .filter { it.confidence != LabScanConfidence.LOW }
            .map { it.field }
            .toSet()

    /** Applies [accepted] proposals. Fields not in the set are returned exactly as they came in. */
    fun apply(
        input: ClinicalCaseInput,
        result: LabScanResult,
        accepted: Set<LabField>
    ): ClinicalCaseInput {
        var out = input
        for (proposal in result.proposals) {
            if (proposal.field !in accepted) continue
            out = out.with(proposal.field, proposal.displayValue)
        }
        return out
    }

    private fun ClinicalCaseInput.with(field: LabField, value: String): ClinicalCaseInput = when (field) {
        LabField.HB -> copy(labHbGdL = value)
        LabField.HEMATOCRIT -> copy(labHematocritPct = value)
        LabField.WBC -> copy(labWbcKUl = value)
        LabField.PLATELETS -> copy(labPlateletsKUl = value)
        LabField.SODIUM -> copy(labSodiumMeqL = value)
        LabField.POTASSIUM -> copy(labPotassiumMeqL = value)
        LabField.CHLORIDE -> copy(labChlorideMeqL = value)
        LabField.CALCIUM_TOTAL -> copy(labCalciumMgDl = value)
        LabField.CALCIUM_IONIZED -> copy(labIonizedCalciumMmolL = value)
        LabField.MAGNESIUM -> copy(labMagnesiumMgDl = value)
        LabField.PHOSPHATE -> copy(labPhosphateMgDl = value)
        LabField.CREATININE -> copy(labCreatinineMgDl = value)
        LabField.BUN -> copy(labBunMgDl = value)
        LabField.ALT -> copy(labAltUL = value)
        LabField.AST -> copy(labAstUL = value)
        LabField.ALP -> copy(labAlpUL = value)
        LabField.BILIRUBIN_TOTAL -> copy(labBilirubinMgDl = value)
        LabField.ALBUMIN -> copy(labAlbuminGDl = value)
        LabField.CRP -> copy(labCrpMgL = value)
        LabField.PROCALCITONIN -> copy(labProcalcitoninNgMl = value)
        LabField.ESR -> copy(labEsrMmHr = value)
        LabField.FERRITIN -> copy(labFerritinNgMl = value)
        LabField.PT -> copy(labPtSec = value)
        LabField.INR -> copy(labInr = value)
        LabField.APTT -> copy(labApttSec = value)
        LabField.D_DIMER -> copy(labDdimerMgL = value)
        LabField.TROPONIN -> copy(labTroponinNgL = value)
        LabField.BNP -> copy(labBnpPgMl = value)
        LabField.GLUCOSE -> copy(labGlucoseMgDl = value)
        LabField.HBA1C -> copy(labHba1cPct = value)
        LabField.PH -> copy(abgPh = value)
        LabField.PACO2 -> copy(paco2MmHg = value)
        LabField.PAO2 -> copy(pao2MmHg = value)
        LabField.HCO3 -> copy(hco3MeqL = value)
        LabField.LACTATE -> copy(lactateMmolL = value)
        LabField.SAO2 -> copy(sao2Percent = value)
    }
}
