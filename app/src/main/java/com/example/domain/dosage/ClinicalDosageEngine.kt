package com.example.domain.dosage

import kotlin.math.sqrt

data class PediatricDoseResult(
    val singleDoseMg: Double,
    val totalDailyDoseMg: Double,
    val frequencyPerDay: Int,
    val isCappedToAdultMax: Boolean,
    val appliedMaxDoseMg: Double?,
    val alertNote: String,
    val isValid: Boolean
)

enum class CkdStage(val label: String) {
    STAGE_1_NORMAL_OR_HIGH("Stage 1 (>= 90 mL/min)"),
    STAGE_2_MILD_DECREASE("Stage 2 (60-89 mL/min)"),
    STAGE_3A_MILD_MODERATE("Stage 3a (45-59 mL/min)"),
    STAGE_3B_MODERATE_SEVERE("Stage 3b (30-44 mL/min)"),
    STAGE_4_SEVERE("Stage 4 (15-29 mL/min)"),
    STAGE_5_KIDNEY_FAILURE("Stage 5 (< 15 mL/min)"),
    INVALID("Invalid")
}

data class CrClResult(
    val crClMlPerMin: Double,
    val ckdStage: CkdStage,
    val interpretation: String,
    val isValid: Boolean
)

data class InfusionPumpResult(
    val concentrationMcgPerMl: Double,
    val pumpRateMlPerHour: Double,
    val totalDoseMcgPerMin: Double,
    val totalDoseMcgPerHour: Double,
    val alertNote: String,
    val isValid: Boolean
)

object ClinicalDosageEngine {

    /**
     * Calculates pediatric single and total daily dose (mg) with adult maximum safety interlock.
     * Guards against non-positive, non-finite, and out-of-range weight/dose/frequency inputs.
     */
    fun calculatePediatricDose(
        weightKg: Double,
        doseMgPerKg: Double,
        frequencyPerDay: Int,
        adultMaxDoseMg: Double? = null
    ): PediatricDoseResult {
        if (!weightKg.isFinitePositive() || weightKg > 500.0 ||
            !doseMgPerKg.isFinitePositive() ||
            frequencyPerDay !in 1..24 ||
            (adultMaxDoseMg != null && !adultMaxDoseMg.isFinitePositive())
        ) {
            return PediatricDoseResult(
                singleDoseMg = 0.0,
                totalDailyDoseMg = 0.0,
                frequencyPerDay = frequencyPerDay.coerceAtLeast(0),
                isCappedToAdultMax = false,
                appliedMaxDoseMg = adultMaxDoseMg?.takeIf { it.isFinitePositive() },
                alertNote = "Invalid input: weight (0-500 kg), dose/kg (> 0), frequency (1-24/day), and adult max (> 0) required.",
                isValid = false
            )
        }

        val rawSingleDose = weightKg * doseMgPerKg
        if (!rawSingleDose.isFinite() || rawSingleDose < 0.0) {
            return PediatricDoseResult(
                singleDoseMg = 0.0,
                totalDailyDoseMg = 0.0,
                frequencyPerDay = frequencyPerDay,
                isCappedToAdultMax = false,
                appliedMaxDoseMg = adultMaxDoseMg,
                alertNote = "Calculation overflow detected; dose reset to 0.0 mg.",
                isValid = false
            )
        }

        val wasCapped = adultMaxDoseMg != null && rawSingleDose > adultMaxDoseMg
        val effectiveSingleDose = if (wasCapped && adultMaxDoseMg != null) {
            adultMaxDoseMg
        } else {
            rawSingleDose
        }
        val totalDaily = effectiveSingleDose * frequencyPerDay.toDouble()

        if (!totalDaily.isFinite() || totalDaily < 0.0) {
            return PediatricDoseResult(
                singleDoseMg = 0.0,
                totalDailyDoseMg = 0.0,
                frequencyPerDay = frequencyPerDay,
                isCappedToAdultMax = wasCapped,
                appliedMaxDoseMg = adultMaxDoseMg,
                alertNote = "Daily total calculation overflow; verify dosing parameters.",
                isValid = false
            )
        }

        val note = if (wasCapped && adultMaxDoseMg != null) {
            "CRITICAL SAFETY INTERLOCK: Weight-based single dose exceeded adult max (${adultMaxDoseMg} mg) and was capped to adult maximum."
        } else {
            "Weight-based dose within configured parameters; verify against institutional formulary."
        }

        return PediatricDoseResult(
            singleDoseMg = effectiveSingleDose,
            totalDailyDoseMg = totalDaily,
            frequencyPerDay = frequencyPerDay,
            isCappedToAdultMax = wasCapped,
            appliedMaxDoseMg = adultMaxDoseMg,
            alertNote = note,
            isValid = true
        )
    }

    /**
     * Cockcroft-Gault Creatinine Clearance:
     * CrCl = ((140 - ageYears) * weightKg) / (72 * serumCreatinineMgDl) * (0.85 if female)
     */
    fun calculateCockcroftGaultCrCl(
        ageYears: Int,
        weightKg: Double,
        serumCreatinineMgDl: Double,
        isFemale: Boolean
    ): CrClResult {
        if (ageYears !in 1..130 ||
            !weightKg.isFinitePositive() || weightKg > 500.0 ||
            !serumCreatinineMgDl.isFinitePositive() || serumCreatinineMgDl > 50.0
        ) {
            return CrClResult(
                crClMlPerMin = 0.0,
                ckdStage = CkdStage.INVALID,
                interpretation = "Invalid input: age (1-130 yr), weight (0-500 kg), and SCr (0-50 mg/dL) required.",
                isValid = false
            )
        }

        val sexFactor = if (isFemale) 0.85 else 1.0
        val denominator = 72.0 * serumCreatinineMgDl
        if (!denominator.isFinitePositive()) {
            return CrClResult(
                crClMlPerMin = 0.0,
                ckdStage = CkdStage.INVALID,
                interpretation = "Invalid serum creatinine denominator.",
                isValid = false
            )
        }

        val crCl = (((140 - ageYears).toDouble() * weightKg) / denominator) * sexFactor
        if (!crCl.isFinite() || crCl < 0.0) {
            return CrClResult(
                crClMlPerMin = 0.0,
                ckdStage = CkdStage.INVALID,
                interpretation = "CrCl calculation out of range.",
                isValid = false
            )
        }

        val stage = when {
            crCl >= 90.0 -> CkdStage.STAGE_1_NORMAL_OR_HIGH
            crCl >= 60.0 -> CkdStage.STAGE_2_MILD_DECREASE
            crCl >= 45.0 -> CkdStage.STAGE_3A_MILD_MODERATE
            crCl >= 30.0 -> CkdStage.STAGE_3B_MODERATE_SEVERE
            crCl >= 15.0 -> CkdStage.STAGE_4_SEVERE
            else -> CkdStage.STAGE_5_KIDNEY_FAILURE
        }

        return CrClResult(
            crClMlPerMin = crCl,
            ckdStage = stage,
            interpretation = "Estimated CrCl: ${String.format(java.util.Locale.US, "%.1f", crCl)} mL/min (${stage.label})",
            isValid = true
        )
    }

    /**
     * Mosteller Body Surface Area (m^2): sqrt((weightKg * heightCm) / 3600).
     * Returns 0.0 for non-positive, non-finite, or out-of-range dimensions.
     */
    fun calculateBsaMosteller(weightKg: Double, heightCm: Double): Double {
        if (!weightKg.isFinitePositive() || weightKg > 1000.0 ||
            !heightCm.isFinitePositive() || heightCm > 300.0
        ) {
            return 0.0
        }
        val inner = (weightKg * heightCm) / 3600.0
        if (!inner.isFinitePositive()) {
            return 0.0
        }
        val bsa = sqrt(inner)
        return if (bsa.isFinite() && bsa > 0.0) bsa else 0.0
    }

    /**
     * Vasoactive continuous infusion pump rate calculator:
     * - concentration (mcg/mL) = (drugAmountMg * 1000) / bagVolumeMl
     * - pump rate (mL/hr) = (doseMcgPerKgPerMin * weightKg * 60) / concentration
     */
    fun calculateVasoactiveInfusionRate(
        doseMcgPerKgPerMin: Double,
        weightKg: Double,
        drugAmountMg: Double,
        bagVolumeMl: Double
    ): InfusionPumpResult {
        if (!doseMcgPerKgPerMin.isFiniteNonNegative() ||
            !weightKg.isFinitePositive() || weightKg > 500.0 ||
            !drugAmountMg.isFinitePositive() ||
            !bagVolumeMl.isFinitePositive()
        ) {
            return InfusionPumpResult(
                concentrationMcgPerMl = 0.0,
                pumpRateMlPerHour = 0.0,
                totalDoseMcgPerMin = 0.0,
                totalDoseMcgPerHour = 0.0,
                alertNote = "Invalid input: dose >= 0, weight (0-500 kg), drug amount (mg > 0), and bag volume (mL > 0) required.",
                isValid = false
            )
        }

        val concentrationMcgPerMl = (drugAmountMg * 1000.0) / bagVolumeMl
        val totalMcgPerMin = doseMcgPerKgPerMin * weightKg
        val totalMcgPerHour = totalMcgPerMin * 60.0

        if (!concentrationMcgPerMl.isFinitePositive() ||
            !totalMcgPerMin.isFiniteNonNegative() ||
            !totalMcgPerHour.isFiniteNonNegative()
        ) {
            return InfusionPumpResult(
                concentrationMcgPerMl = 0.0,
                pumpRateMlPerHour = 0.0,
                totalDoseMcgPerMin = 0.0,
                totalDoseMcgPerHour = 0.0,
                alertNote = "Invalid concentration or total dose calculation.",
                isValid = false
            )
        }

        val pumpRateMlPerHour = totalMcgPerHour / concentrationMcgPerMl
        if (!pumpRateMlPerHour.isFiniteNonNegative()) {
            return InfusionPumpResult(
                concentrationMcgPerMl = 0.0,
                pumpRateMlPerHour = 0.0,
                totalDoseMcgPerMin = 0.0,
                totalDoseMcgPerHour = 0.0,
                alertNote = "Pump rate calculation overflow.",
                isValid = false
            )
        }

        val alert = "High-alert vasoactive infusion calculation: independent double-check required prior to pump programming."
        return InfusionPumpResult(
            concentrationMcgPerMl = concentrationMcgPerMl,
            pumpRateMlPerHour = pumpRateMlPerHour,
            totalDoseMcgPerMin = totalMcgPerMin,
            totalDoseMcgPerHour = totalMcgPerHour,
            alertNote = alert,
            isValid = true
        )
    }

    private fun Double.isFiniteNonNegative(): Boolean = isFinite() && this >= 0.0
    private fun Double.isFinitePositive(): Boolean = isFinite() && this > 0.0
}
