package com.example.domain.clinical.model

import kotlin.math.abs

/**
 * Age granularity for the case form.
 *
 * A neonate is dosed per *day*, an infant per *month*, and everyone else per *year*. Storing the
 * unit alongside the value (instead of forcing a fractional year at the UI boundary) keeps the
 * clinician's own precision intact and makes the rounding auditable at one place — [toYears].
 */
enum class AgeUnit { YEARS, MONTHS, DAYS }

/**
 * Paediatric renal function: Bedside Schwartz (2009) with a dynamic height estimate.
 *
 * Why this exists separately from `ClinicalDosageEngine.calculateCockcroftGaultCrCl`:
 * Cockcroft-Gault is undefined below 18 y — it needs an adult muscle mass and returns a negative
 * numerator once (140 - age) dominates. Using it on a 3-year-old is not "approximate", it is wrong.
 *
 * Pure functions only: no Android, no IO, so the headless verification suite can probe every
 * branch and the Case Analyzer can call it on any dispatcher.
 */
object PediatricRenalDosing {

    /** Below this age the bedside Schwartz equation replaces Cockcroft-Gault. */
    const val PEDIATRIC_AGE_LIMIT_YEARS: Double = 18.0

    /** Bedside Schwartz (2009) proportionality constant, k = 0.413. */
    const val SCHWARTZ_K: Double = 0.413

    /** Where the clearance number came from — rendered in the bedside card so the source is visible. */
    enum class ClearanceSource { BEDSIDE_SCHWARTZ, COCKCROFT_GAULT }

    data class RenalClearance(
        val crClMlPerMin: Double,
        val source: ClearanceSource,
        val ageYears: Double,
        val heightCm: Double,
        /** True when [heightCm] was derived from the age formula rather than measured. */
        val heightEstimated: Boolean,
        val isPediatric: Boolean,
        val isValid: Boolean,
        val note: String = ""
    ) {
        fun label(isArabic: Boolean): String = when {
            !isValid -> if (isArabic) "قيمة غير صحيحة" else "Invalid input"
            source == ClearanceSource.BEDSIDE_SCHWARTZ && isArabic ->
                "تصفية معادلة شوارتز السريرية (2009) — طول ${if (heightEstimated) "مُقدَّر" else "مقاس"}"
            source == ClearanceSource.BEDSIDE_SCHWARTZ ->
                "Bedside Schwartz (2009) eGFR — height ${if (heightEstimated) "estimated" else "measured"}"
            isArabic -> "تصفية كوكروفت-جولت"
            else -> "Cockcroft-Gault CrCl"
        }
    }

    /**
     * Converts [value] expressed in [unit] to fractional years.
     *
     * Months divide by 12; days divide by the mean calendar year (365.25 d), so a 30-day neonate
     * is 0.082 y rather than 0.083 y — the difference decides which side of the 1-year height
     * branch it lands on.
     */
    fun toYears(value: Double, unit: AgeUnit): Double {
        if (!value.isFinite() || value < 0.0) return 0.0
        return when (unit) {
            AgeUnit.YEARS -> value
            AgeUnit.MONTHS -> value / 12.0
            AgeUnit.DAYS -> value / 365.25
        }
    }

    /**
     * Height estimate used only when the clinician did not supply a measured height.
     *
     *  * < 1 year : 50 + (ageMonths x 2.0)  — tracks the 50th centile of infant length closely
     *               enough for the Schwartz denominator, which is linear in height.
     *  * 1-18 y   : (ageYears x 6) + 77      — the standard paediatric height approximation.
     *
     * The caller must surface that the value is estimated: a Schwartz eGFR computed on an assumed
     * height is a screening number, not a dosing number.
     */
    fun estimatedHeightCm(ageYears: Double): Double {
        if (!ageYears.isFinite() || ageYears < 0.0) return 0.0
        return if (ageYears < 1.0) {
            50.0 + (ageYears * 12.0) * 2.0
        } else {
            (ageYears * 6.0) + 77.0
        }
    }

    /**
     * Bedside Schwartz (2009): eGFR = 0.413 x height(cm) / SCr(mg/dL).
     *
     * Returns null for a non-positive creatinine or height instead of guessing a number.
     */
    fun bedsideSchwartzEgfr(heightCm: Double, serumCreatinineMgDl: Double): Double? {
        if (!heightCm.isFinite() || heightCm <= 0.0 || heightCm > 250.0) return null
        if (!serumCreatinineMgDl.isFinite() || serumCreatinineMgDl <= 0.0 || serumCreatinineMgDl > 50.0) return null
        val egfr = (SCHWARTZ_K * heightCm) / serumCreatinineMgDl
        return if (egfr.isFinite() && egfr > 0.0) egfr else null
    }

    /**
     * Single entry point the Case Analyzer uses: picks Schwartz or Cockcroft-Gault from the age,
     * and reports which one fired.
     *
     * @param ageYears fractional years (already normalised through [toYears]).
     * @param heightCm measured height, or null to use [estimatedHeightCm].
     * @param adultWeightKg ideal body weight, required only on the adult branch.
     */
    fun resolveRenalClearance(
        ageYears: Double,
        heightCm: Double?,
        serumCreatinineMgDl: Double,
        isFemale: Boolean,
        adultWeightKg: Double = 0.0
    ): RenalClearance {
        if (!ageYears.isFinite() || ageYears <= 0.0 || ageYears > 130.0) {
            return RenalClearance(0.0, ClearanceSource.COCKCROFT_GAULT, ageYears, 0.0, false, false, false,
                "Age out of range (0-130 y)")
        }
        if (!serumCreatinineMgDl.isFinite() || serumCreatinineMgDl <= 0.0) {
            return RenalClearance(0.0, ClearanceSource.COCKCROFT_GAULT, ageYears, 0.0, false, false, false,
                "Serum creatinine missing or non-positive")
        }

        if (ageYears < PEDIATRIC_AGE_LIMIT_YEARS) {
            val estimated = heightCm == null || !heightCm.isFinite() || heightCm <= 0.0
            val height = if (estimated) estimatedHeightCm(ageYears) else heightCm!!
            val egfr = bedsideSchwartzEgfr(height, serumCreatinineMgDl)
            return RenalClearance(
                crClMlPerMin = egfr ?: 0.0,
                source = ClearanceSource.BEDSIDE_SCHWARTZ,
                ageYears = ageYears,
                heightCm = height,
                heightEstimated = estimated,
                isPediatric = true,
                isValid = egfr != null,
                note = if (egfr == null) "Height/creatinine out of physiological range" else ""
            )
        }

        // Adult branch: Cockcroft-Gault. Kept local so this object stays dependency-free.
        if (!adultWeightKg.isFinite() || adultWeightKg <= 0.0 || adultWeightKg > 500.0) {
            return RenalClearance(0.0, ClearanceSource.COCKCROFT_GAULT, ageYears, heightCm ?: 0.0, false, false, false,
                "Body weight required for Cockcroft-Gault")
        }
        val sexFactor = if (isFemale) 0.85 else 1.0
        val crCl = (((140.0 - ageYears) * adultWeightKg) / (72.0 * serumCreatinineMgDl)) * sexFactor
        return RenalClearance(
            crClMlPerMin = if (crCl.isFinite() && crCl > 0.0) crCl else 0.0,
            source = ClearanceSource.COCKCROFT_GAULT,
            ageYears = ageYears,
            heightCm = heightCm ?: 0.0,
            heightEstimated = false,
            isPediatric = false,
            isValid = crCl.isFinite() && crCl > 0.0
        )
    }

    /** Convenience: parse the legacy free-text `ageYears` field ("7", "0.5", "18") into years. */
    fun parseAgeYears(raw: String): Double? {
        val cleaned = raw.trim().replace(',', '.')
        if (cleaned.isEmpty()) return null
        val v = cleaned.toDoubleOrNull() ?: return null
        if (abs(v) > 130.0) return null
        return v
    }
}
