package com.example.domain.clinical.model

import org.json.JSONObject
import java.util.Locale

/** One selectable criterion of a score (CURB-65, Wells DVT) with its point value. */
data class CalculatorCriterion(
    val code: String = "",
    val descAr: String,
    val descEn: String = "",
    val points: Int = 0
) {
    fun label(isArabic: Boolean, index: Int): String {
        // The curated vault is Arabic-first (Arabic lives in "desc"), so an English render must fall
        // back to the Arabic text rather than show an empty criterion.
        val base = if (isArabic) descAr.ifBlank { descEn } else descEn.ifBlank { descAr }
        val prefix = if (code.isNotBlank()) "$code. " else "${index + 1}. "
        val suffix = when {
            points > 0 -> " (+$points)"
            points < 0 -> " ($points)"
            else -> ""
        }
        return prefix + base + suffix
    }
}

/** One numeric / select input of a formula-based calculator (e.g. Cockcroft-Gault CrCl). */
data class CalculatorInputSpec(
    val field: String,
    val unit: String = "",
    val type: String = "number",
    val labelAr: String = "",
    val labelEn: String = ""
) {
    val isSelect: Boolean get() = type.equals("select", ignoreCase = true)
    val isDecimal: Boolean get() = type.equals("decimal", ignoreCase = true)

    fun label(isArabic: Boolean): String {
        if (isArabic && labelAr.isNotBlank()) return labelAr
        if (!isArabic && labelEn.isNotBlank()) return labelEn
        // Humanise the raw field name: serum_cr -> Serum Cr
        val humanised = field.split('_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { token -> token.replaceFirstChar { it.uppercase() } }
        val unitSuffix = if (unit.isNotBlank()) " ($unit)" else ""
        return "$humanised$unitSuffix"
    }

    companion object {
        /** Best-effort Arabic label for the known vault fields. */
        private val KNOWN_AR = mapOf(
            "age" to "العمر",
            "weight" to "الوزن",
            "serum_cr" to "كرياتينين المصل",
            "gender" to "الجنس",
            "height" to "الطول",
            "bun" to "اليوريا في الدم",
            "sodium" to "الصوديوم"
        )

        fun fromJson(json: JSONObject): CalculatorInputSpec {
            val field = json.firstString("field", "id", "name")
            return CalculatorInputSpec(
                field = field,
                unit = json.firstString("unit", "units"),
                type = json.firstString("type", default = "number").lowercase(Locale.ROOT),
                labelAr = json.firstString("labelAr", "label_ar").ifBlank { KNOWN_AR[field].orEmpty() },
                labelEn = json.firstString("labelEn", "label_en")
            )
        }
    }
}

/** One interpretation band, e.g. scoreRange "3-5" → ICU admission. */
data class CalculatorInterpretationBand(
    val scoreRange: String,
    val riskAr: String = "",
    val riskEn: String = "",
    val dispositionAr: String = "",
    val dispositionEn: String = "",
    /** Wells DVT uses "probability" instead of risk/disposition. */
    val probabilityAr: String = "",
    val probabilityEn: String = ""
) {
    fun describe(isArabic: Boolean): String {
        // Vault text is Arabic-first: fall back across both languages AND both schema shapes
        // (risk/disposition for CURB-65, probability for Wells) so a band is never blank.
        val risk = if (isArabic) {
            riskAr.ifBlank { probabilityAr }.ifBlank { riskEn }.ifBlank { probabilityEn }
        } else {
            riskEn.ifBlank { probabilityEn }.ifBlank { riskAr }.ifBlank { probabilityAr }
        }
        val disposition = if (isArabic) dispositionAr.ifBlank { dispositionEn } else dispositionEn.ifBlank { dispositionAr }
        return buildString {
            if (risk.isNotBlank()) append(risk)
            if (disposition.isNotBlank()) {
                if (isNotEmpty()) append(" — ")
                append(disposition)
            }
        }
    }

    /**
     * True when [score] falls inside this band. Handles the vault notation `0-1`, `2`, `3-5`,
     * `<= 0`, `>= 3`, and single values with stray whitespace.
     */
    fun matches(score: Int): Boolean {
        val raw = scoreRange.trim().replace("\u2212", "-").replace(" ", "")
        if (raw.isEmpty()) return false
        return when {
            raw.startsWith("<=") -> {
                val bound = raw.removePrefix("<=").toIntOrNull() ?: return false
                score <= bound
            }
            raw.startsWith(">=") -> {
                val bound = raw.removePrefix(">=").toIntOrNull() ?: return false
                score >= bound
            }
            raw.startsWith("<") -> {
                val bound = raw.removePrefix("<").toIntOrNull() ?: return false
                score < bound
            }
            raw.startsWith(">") -> {
                val bound = raw.removePrefix(">").toIntOrNull() ?: return false
                score > bound
            }
            raw.contains("-") -> {
                val parts = raw.split("-", limit = 2)
                val low = parts.getOrNull(0)?.toIntOrNull() ?: return false
                val high = parts.getOrNull(1)?.toIntOrNull() ?: return false
                score in low..high
            }
            else -> raw.toIntOrNull() == score
        }
    }
}

/**
 * EXTENDED CLINICAL VAULTS — a calculator/score definition from
 * `assets/clinical_vaults/clinical_calculators_engine_vault.json` → `calculators[]`.
 *
 * Two shapes coexist in the vault and both are supported:
 *  - `formula` + `inputs`  → Cockcroft-Gault CrCl
 *  - `criteria` + `interpretation` → CURB-65, Wells DVT
 */
data class ClinicalCalculatorModel(
    val calcId: String,
    val nameAr: String,
    val nameEn: String,
    val formula: String = "",
    val inputs: List<CalculatorInputSpec> = emptyList(),
    val criteria: List<CalculatorCriterion> = emptyList(),
    val interpretation: List<CalculatorInterpretationBand> = emptyList(),
    val linkedAction: String = ""
) {
    fun title(isArabic: Boolean): String = if (isArabic) nameAr.ifBlank { nameEn } else nameEn.ifBlank { nameAr }

    /** True when the score is checkbox-driven (every criterion is worth points /0 points). */
    val isCriteriaScore: Boolean get() = criteria.isNotEmpty()

    /** True when the calculator is a formula over numeric inputs. */
    val isFormulaCalculator: Boolean get() = !isCriteriaScore && inputs.isNotEmpty()

    /** Maximum achievable score (sum of positive points). */
    val maximumScore: Int get() = criteria.sumOf { if (it.points > 0) it.points else 0 }

    /** Minimum achievable score (sum of negative points). */
    val minimumScore: Int get() = criteria.sumOf { if (it.points < 0) it.points else 0 }

    /** Finds the interpretation band for [score]; null when nothing matches. */
    fun bandFor(score: Int): CalculatorInterpretationBand? = interpretation.firstOrNull { it.matches(score) }

    fun interpretationText(score: Int, isArabic: Boolean): String {
        val band = bandFor(score) ?: return ""
        val described = band.describe(isArabic)
        return described.ifBlank { if (isArabic) "الفئة: ${band.scoreRange}" else "Band: ${band.scoreRange}" }
    }

    /** Human-readable score line, e.g. "CURB_65_PNEUMONIA = 3 / 5". */
    fun scoreLabel(score: Int): String =
        "$calcId = $score" + if (maximumScore > 0) " / $maximumScore" else ""

    companion object {
        fun fromJson(json: JSONObject): ClinicalCalculatorModel {
            val criteriaJson = json.optJSONArray("criteria")
            val criteria = if (criteriaJson == null) emptyList() else buildList {
                for (index in 0 until criteriaJson.length()) {
                    val item = criteriaJson.optJSONObject(index) ?: continue
                    add(
                        CalculatorCriterion(
                            code = item.firstString("code"),
                            descAr = item.firstString("desc", "description", "descAr", "labelAr"),
                            // The curated vault stores Arabic in "desc"; keep an English field for
                            // future bilingual vaults without inventing content.
                            descEn = item.firstString("descEn", "descriptionEn", "labelEn"),
                            points = item.firstInt("points", "score", default = 1)
                        )
                    )
                }
            }

            val inputsJson = json.optJSONArray("inputs")
            val inputs = if (inputsJson == null) emptyList() else buildList {
                for (index in 0 until inputsJson.length()) {
                    val item = inputsJson.optJSONObject(index) ?: continue
                    add(CalculatorInputSpec.fromJson(item))
                }
            }

            val bandsJson = json.optJSONArray("interpretation")
            val bands = if (bandsJson == null) emptyList() else buildList {
                for (index in 0 until bandsJson.length()) {
                    val item = bandsJson.optJSONObject(index) ?: continue
                    add(
                        CalculatorInterpretationBand(
                            scoreRange = item.firstString("scoreRange", "score_range", "range"),
                            riskAr = item.firstString("risk", "riskAr"),
                            riskEn = item.firstString("riskEn"),
                            dispositionAr = item.firstString("disposition", "dispositionAr", "action"),
                            dispositionEn = item.firstString("dispositionEn"),
                            probabilityAr = item.firstString("probability", "probabilityAr"),
                            probabilityEn = item.firstString("probabilityEn")
                        )
                    )
                }
            }

            return ClinicalCalculatorModel(
                calcId = json.firstString("calcId", "calc_id", "id"),
                nameAr = json.firstString("nameAr", "name_ar"),
                nameEn = json.firstString("nameEn", "name_en"),
                formula = json.firstString("formula", "equation"),
                inputs = inputs,
                criteria = criteria,
                interpretation = bands,
                linkedAction = json.firstString("linkedAction", "linked_action", "action")
            )
        }
    }
}

/** Convenience: evaluates the checkbox sum of a criteria score. */
fun ClinicalCalculatorModel.sumOf(selectedIndices: Set<Int>): Int =
    criteria.mapIndexedNotNull { index, criterion -> if (index in selectedIndices) criterion.points else null }
        .sum()
