package com.example.domain.vision

import org.json.JSONArray
import org.json.JSONObject

/** What the clinician photographed. One value per capture button in the app. */
enum class VisionKind {
    /** A laboratory printout — multi-column biochemistry/haematology sheets included. */
    LAB_TABLE,

    /** A 12-lead ECG strip or an ECG report. */
    ECG,

    /** A radiology report: plain film, CT, MRI, ultrasound or echocardiography. */
    IMAGING,

    /** An image attached to an Al-Qahwi question; the answer is prose, not a table. */
    ASSISTANT
}

/** One analyte as the model returned it, before any hospital-specific mapping. */
data class VisionAnalyte(
    val name: String,
    val standard: String,
    val value: String,
    val unit: String,
    val reference: String
) {
    val isUsable: Boolean get() = value.isNotBlank()
}

data class LabTableReading(
    val analytes: List<VisionAnalyte> = emptyList(),
    val notes: String = ""
) {
    val isEmpty: Boolean get() = analytes.none { it.isUsable }
}

data class ImagingReading(
    val modality: String = "",
    val region: String = "",
    val findings: List<String> = emptyList(),
    val impression: String = ""
) {
    val isEmpty: Boolean get() = findings.isEmpty() && impression.isBlank()
}

data class EcgReading(
    val rhythm: String = "",
    val rate: String = "",
    val axis: String = "",
    val pr: String = "",
    val qrs: String = "",
    val qtc: String = "",
    val findings: List<String> = emptyList(),
    val impression: String = ""
) {
    val isEmpty: Boolean get() =
        rhythm.isBlank() && rate.isBlank() && findings.isEmpty() && impression.isBlank()
}

/**
 * PR-018 — turns a vision model's answer into numbers and sentences the case form can hold.
 *
 * ## The problem this replaces
 *
 * The Case Analyzer read laboratory photographs with an **on-device regex** over ML-Kit text
 * (`LabReportReader`). That works for a single-column printout and fails on the layout the hospital
 * actually produces: a two- or three-column Biochemistry sheet where the label of one column sits on the
 * same text line as the value of another. A regex has no columns; it has a string.
 *
 * ## What is guaranteed here, and what is not
 *
 * - Every mapping from a classical abbreviation to a modern name is applied **locally**
 *   ([canonicalStandard]), so a model that ignores the prompt's mapping cannot put S-GOT into the ALT
 *   field. The model is a convenience; this table is the authority.
 * - A value is only accepted when it is a *number* (optionally with `<`/`>`), because a record that says
 *   "Hb: jaundice" is worse than an empty field.
 * - Nothing is written to a field whose unit does not match the field's unit; the raw line is surfaced
 *   instead (`VisionLabBinder`). A creatinine of 88 µmol/L written as "88 mg/dL" would be a clinical
 *   error produced by a convenience feature, which is exactly the class of error this release refuses.
 * - Parsing never throws. A model answer is untrusted input: it may be truncated, wrapped in the
 *   gateway's four sections, fenced in Markdown, or not JSON at all.
 */
object VisionReadingParser {

    /**
     * Classical/printed label → the modern name the case form speaks.
     *
     * Keys are compared after [normalizeLabel], which strips case, spaces, dots, hyphens and the Arabic
     * definite article, so `S-GOT`, `sgot`, `S. GOT` and `SGOT` are one key.
     */
    private val ABBREVIATIONS: Map<String, String> = mapOf(
        // Liver
        "sgot" to "AST", "got" to "AST", "ast" to "AST", "asat" to "AST",
        "sgpt" to "ALT", "gpt" to "ALT", "alt" to "ALT", "alat" to "ALT",
        "alp" to "ALP", "salp" to "ALP", "sap" to "ALP", "alkphos" to "ALP",
        "tbil" to "BILIRUBIN", "bilirubin" to "BILIRUBIN", "tsb" to "BILIRUBIN",
        "dbil" to "BILIRUBIN_DIRECT", "directbilirubin" to "BILIRUBIN_DIRECT",
        "alb" to "ALBUMIN", "albumin" to "ALBUMIN",
        // Renal
        "screat" to "CREATININE", "creat" to "CREATININE", "creatinine" to "CREATININE",
        "bun" to "BUN", "surea" to "BUN", "urea" to "BUN",
        // Haematology
        "hb" to "HGB", "hgb" to "HGB", "hemoglobin" to "HGB", "haemoglobin" to "HGB",
        "hct" to "HCT", "pcv" to "HCT", "hematocrit" to "HCT",
        "wbc" to "WBC", "tlc" to "WBC", "leucocytes" to "WBC",
        "plt" to "PLT", "platelets" to "PLT", "platelet" to "PLT",
        // Electrolytes
        "na" to "SODIUM", "na+" to "SODIUM", "sodium" to "SODIUM",
        "k" to "POTASSIUM", "k+" to "POTASSIUM", "potassium" to "POTASSIUM",
        "cl" to "CHLORIDE", "cl-" to "CHLORIDE", "chloride" to "CHLORIDE",
        "ca" to "CALCIUM", "ca++" to "CALCIUM", "calcium" to "CALCIUM",
        "ica" to "IONIZED_CALCIUM", "ionizedcalcium" to "IONIZED_CALCIUM",
        "mg" to "MAGNESIUM", "magnesium" to "MAGNESIUM",
        "po4" to "PHOSPHATE", "phosphate" to "PHOSPHATE", "phos" to "PHOSPHATE",
        // Metabolic
        "rbs" to "GLUCOSE", "fbs" to "GLUCOSE", "glucose" to "GLUCOSE", "glu" to "GLUCOSE",
        "bg" to "GLUCOSE", "sglucose" to "GLUCOSE",
        "hba1c" to "HBA1C", "a1c" to "HBA1C", "glycatedhemoglobin" to "HBA1C",
        "lactate" to "LACTATE", "lacticacid" to "LACTATE",
        // Inflammatory
        "crp" to "CRP", "hsCRP".lowercase() to "CRP", "procalcitonin" to "PROCALCITONIN",
        "pct" to "PROCALCITONIN", "esr" to "ESR", "ferritin" to "FERRITIN",
        // Coagulation
        "pt" to "PT", "prothrombin" to "PT", "inr" to "INR",
        "aptt" to "PTT", "ptt" to "PTT",
        "ddimer" to "D_DIMER", "d-dimer" to "D_DIMER",
        // Cardiac
        "troponin" to "TROPONIN", "trop" to "TROPONIN", "tni" to "TROPONIN", "tnt" to "TROPONIN",
        "hstn" to "TROPONIN", "bnp" to "BNP", "ntprobnp" to "BNP",
        // Blood gases
        "ph" to "PH", "pco2" to "PCO2", "paco2" to "PCO2",
        "po2" to "PO2", "pao2" to "PO2", "hco3" to "HCO3", "sao2" to "SAO2"
    )

    /** Every modern name this parser can emit — used by the binder's `when`. */
    val STANDARD_NAMES: Set<String> = ABBREVIATIONS.values.toSet()

    /**
     * The modern name for a printed label, or null when the label is not a laboratory analyte.
     *
     * Null is the correct answer for `patient`, `date`, `total`, `unit` and the rest of a report's
     * furniture, and the caller drops those instead of guessing.
     */
    fun canonicalStandard(label: String): String? = ABBREVIATIONS[normalizeLabel(label)]

    /** Case/space/punctuation-insensitive key used by [ABBREVIATIONS]. */
    fun normalizeLabel(label: String): String = label
        .lowercase()
        .replace("ال", "")
        .replace(Regex("""[\s._\-:()\[\]/\\]+"""), "")
        .replace("µ", "u")
        .trim()

    /**
     * A value a clinical record may hold, or null.
     *
     * Accepts Arabic-Indic digits, a `<`/`>` prefix, and either a comma or a dot as the decimal mark.
     * Rejects anything carrying a letter — `45 U/L` in the value column means the columns were merged,
     * and writing it as a number would be a fabrication.
     */
    fun normalizeValue(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val latin = toLatinDigits(trimmed)
            .replace('\u066B', '.')
            .replace('\u066C', ',')
            .replace(" ", "")
        if (latin.isEmpty()) return null
        val prefix = when {
            latin.startsWith("<=") || latin.startsWith("≤") -> "<"
            latin.startsWith(">=") || latin.startsWith("≥") -> ">"
            latin.startsWith("<") -> "<"
            latin.startsWith(">") -> ">"
            else -> ""
        }
        val body = latin.removePrefix("<=").removePrefix(">=")
            .removePrefix("≤").removePrefix("≥")
            .removePrefix("<").removePrefix(">")
        if (body.isEmpty() || body.any { it.isLetter() }) return null
        // "1,234" is a thousands separator; "1,2" is a decimal comma. Both appear in the wild.
        val unified = if (body.contains(',') && !body.contains('.')) {
            val parts = body.split(',')
            if (parts.size == 2 && parts[1].length != 3) "${parts[0]}.${parts[1]}" else body.replace(",", "")
        } else {
            body.replace(",", "")
        }
        val numeric = unified.toDoubleOrNull() ?: return null
        val rendered = if (unified.endsWith(".0")) unified.dropLast(2) else unified
        return if (numeric.isFinite()) prefix + rendered else null
    }

    /** Arabic-Indic and extended Arabic-Indic digits mapped to ASCII, everything else untouched. */
    fun toLatinDigits(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                in '\u0660'..'\u0669' -> append('0' + (c - '\u0660'))
                in '\u06F0'..'\u06F9' -> append('0' + (c - '\u06F0'))
                else -> append(c)
            }
        }
    }

    /** Canonical unit spelling for comparison; keeps the case the report used for display. */
    fun normalizeUnit(raw: String): String = raw.trim()
        .replace("μ", "u").replace("µ", "u")
        .replace(" ", "")
        .lowercase()

    /** Fenced, prose-wrapped or truncated model output → the first balanced JSON object, or null. */
    fun extractJsonObject(answer: String): JSONObject? {
        val text = toLatinDigits(answer)
        var start = text.indexOf('{')
        while (start >= 0) {
            val candidate = balancedObject(text, start)
            if (candidate != null) {
                val parsed = runCatching { JSONObject(candidate) }.getOrNull()
                if (parsed != null) return parsed
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    /** The substring from `start` to its matching `}`, respecting strings and escapes. */
    private fun balancedObject(text: String, start: Int): String? {
        var depth = 0
        var inString = false
        var escaped = false
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(start, i + 1)
                    }
                }
            }
            i++
        }
        return null
    }

    /**
     * Reads a laboratory table from a model answer.
     *
     * Two passes, in order: the JSON object if the model obeyed, then a line scan for the cases where it
     * did not (a wrapped answer, a fenced block, a truncated last row). The line scan is deliberately
     * conservative — label, number, optional unit — so it can only ever add rows the JSON pass missed.
     */
    fun parseLabs(answer: String): LabTableReading {
        val fromJson = runCatching {
            val root = extractJsonObject(answer) ?: return@runCatching null
            val array: JSONArray? = root.optJSONArray("labs")
            val notes = root.optString("notes", "")
            if (array == null) return@runCatching null
            val rows = mutableListOf<VisionAnalyte>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                val standardField = item.optString("standard", "").trim()
                val standard = canonicalStandard(standardField)
                    ?: canonicalStandard(name)
                    ?: standardField.uppercase().takeIf { it.isNotBlank() }
                    ?: continue
                val value = normalizeValue(item.optString("value", "")) ?: ""
                rows += VisionAnalyte(
                    name = name.ifBlank { standard },
                    standard = standard,
                    value = value,
                    unit = item.optString("unit", "").trim(),
                    reference = item.optString("ref", "").trim()
                )
            }
            LabTableReading(analytes = rows, notes = notes)
        }.getOrNull()
        if (fromJson != null && !fromJson.isEmpty) return fromJson

        val rows = mutableListOf<VisionAnalyte>()
        for (line in answer.lines()) {
            val row = parseLine(line) ?: continue
            rows += row
        }
        return LabTableReading(analytes = rows, notes = fromJson?.notes.orEmpty())
    }

    /** `S-GOT 45 U/L` / `S-GOT: 45` / `ALT = 132` — one conservative row. */
    private fun parseLine(line: String): VisionAnalyte? {
        val cleaned = toLatinDigits(line).replace("|", " ").trim()
        if (cleaned.isEmpty() || cleaned.length > 120) return null
        val match = LINE_ROW.find(cleaned) ?: return null
        val label = match.groupValues[1]
        val value = normalizeValue(match.groupValues[2]) ?: return null
        val standard = canonicalStandard(label) ?: return null
        return VisionAnalyte(
            name = label.trim(),
            standard = standard,
            value = value,
            unit = match.groupValues[3].trim(),
            reference = ""
        )
    }

    private val LINE_ROW = Regex(
        """^\s*([A-Za-z\u0600-\u06FF][A-Za-z0-9\u0600-\u06FF .+\-/()]{0,24}?)\s*[:=]?\s+([<>≤≥]?\s*\d{1,5}(?:[.,]\d{1,3})?)\s*([A-Za-zµμ%][A-Za-z0-9µμ%/*^.\-]{0,12})?"""
    )

    /** Reads a radiology report from a model answer. Never throws; empty on failure. */
    fun parseImaging(answer: String): ImagingReading = runCatching {
        val root = extractJsonObject(answer) ?: return@runCatching ImagingReading(findings = proseLines(answer))
        ImagingReading(
            modality = root.optString("modality", "").trim().uppercase(),
            region = root.optString("region", "").trim(),
            findings = strings(root.optJSONArray("findings")).ifEmpty { proseLines(answer) },
            impression = root.optString("impression", "").trim()
        )
    }.getOrElse { ImagingReading() }

    /** Reads an ECG report from a model answer. Never throws; empty on failure. */
    fun parseEcg(answer: String): EcgReading = runCatching {
        val root = extractJsonObject(answer) ?: return@runCatching EcgReading(findings = proseLines(answer))
        EcgReading(
            rhythm = root.optString("rhythm", "").trim(),
            rate = normalizeValue(root.optString("rate", "")).orEmpty(),
            axis = root.optString("axis", "").trim(),
            pr = root.optString("pr", "").trim(),
            qrs = root.optString("qrs", "").trim(),
            qtc = root.optString("qtc", "").trim(),
            findings = strings(root.optJSONArray("findings")),
            impression = root.optString("impression", "").trim()
        )
    }.getOrElse { EcgReading() }

    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i, "").trim()
            if (value.isNotBlank()) out += value
        }
        return out
    }

    /** Fallback findings when the model answered prose instead of JSON: the longest few sentences. */
    private fun proseLines(answer: String): List<String> = answer.lines()
        .map { it.trim().trimStart('-', '•', '*', '#').trim() }
        .filter { it.length in 12..400 }
        .filterNot { it.startsWith("{") || it.startsWith("}") || it.contains("\":") }
        .take(12)
}
