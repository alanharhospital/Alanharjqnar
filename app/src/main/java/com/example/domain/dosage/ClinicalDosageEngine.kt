package com.example.domain.dosage

import java.util.Locale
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

data class BodyWeightMetricsResult(
    val actualWeightKg: Double,
    val heightCm: Double,
    val isFemale: Boolean,
    val idealBodyWeightKg: Double,
    val adjustedBodyWeightKg: Double,
    val isObesityAdjustmentRecommended: Boolean,
    val recommendedDosingWeightKg: Double,
    val alertNote: String,
    val isValid: Boolean
)

data class MultiUnitInfusionResult(
    val desiredDose: Double,
    val doseUnit: String,
    val weightKg: Double,
    val concentrationValue: Double,
    val concentrationUnit: String,
    val pumpRateMlPerHr: Double,
    val dropRateGttPerMin20: Double,
    val totalHourlyDoseInConcentrationUnit: Double,
    val isWeightBased: Boolean,
    val isAboveReferenceMax: Boolean,
    val isBelowReferenceMin: Boolean,
    val minReferenceDose: Double?,
    val maxReferenceDose: Double?,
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
            interpretation = "Estimated CrCl: ${String.format(Locale.US, "%.1f", crCl)} mL/min (${stage.label})",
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

    /**
     * Calculates adult Ideal Body Weight (Devine formula) and Adjusted Body Weight (AdjBW):
     * - Male IBW = 50.0 + 0.91 * (heightCm - 152.4)
     * - Female IBW = 45.5 + 0.91 * (heightCm - 152.4)
     * - AdjBW = IBW + 0.4 * (actualWeightKg - IBW)
     * Enforces safe-anything bounds for height (100-260 cm) and actual weight (2-500 kg).
     */
    fun calculateClinicalBodyWeights(
        heightCm: Double,
        actualWeightKg: Double,
        isFemale: Boolean
    ): BodyWeightMetricsResult {
        if (!heightCm.isFinitePositive() || heightCm < 100.0 || heightCm > 260.0 ||
            !actualWeightKg.isFinitePositive() || actualWeightKg < 2.0 || actualWeightKg > 500.0
        ) {
            return BodyWeightMetricsResult(
                actualWeightKg = 0.0,
                heightCm = 0.0,
                isFemale = isFemale,
                idealBodyWeightKg = 0.0,
                adjustedBodyWeightKg = 0.0,
                isObesityAdjustmentRecommended = false,
                recommendedDosingWeightKg = 0.0,
                alertNote = "Invalid input: height (100-260 cm) and actual weight (2-500 kg) required.",
                isValid = false
            )
        }

        val baseKg = if (isFemale) 45.5 else 50.0
        val rawIbw = baseKg + 0.91 * (heightCm - 152.4)
        if (!rawIbw.isFinitePositive()) {
            return BodyWeightMetricsResult(
                actualWeightKg = actualWeightKg,
                heightCm = heightCm,
                isFemale = isFemale,
                idealBodyWeightKg = 0.0,
                adjustedBodyWeightKg = 0.0,
                isObesityAdjustmentRecommended = false,
                recommendedDosingWeightKg = actualWeightKg,
                alertNote = "Height below adult Devine formula threshold.",
                isValid = false
            )
        }

        val adjBw = rawIbw + 0.4 * (actualWeightKg - rawIbw)
        val isObese = actualWeightKg > (1.2 * rawIbw)
        val recommendedWeight = if (isObese) adjBw else actualWeightKg
        val note = if (isObese) {
            "Actual weight exceeds 120% of IBW; Adjusted Body Weight (AdjBW) recommended for hydrophilic/adjusted dosing."
        } else {
            "Actual weight is within 120% of Devine Ideal Body Weight (IBW)."
        }

        return BodyWeightMetricsResult(
            actualWeightKg = actualWeightKg,
            heightCm = heightCm,
            isFemale = isFemale,
            idealBodyWeightKg = rawIbw,
            adjustedBodyWeightKg = adjBw.coerceAtLeast(1.0),
            isObesityAdjustmentRecommended = isObese,
            recommendedDosingWeightKg = recommendedWeight.coerceAtLeast(1.0),
            alertNote = note,
            isValid = true
        )
    }

    /**
     * Multi-unit continuous IV infusion pump rate calculator supporting both weight-based
     * ("mcg/kg/min", "mg/kg/hr", "mcg/kg/hr", "units/kg/hr", "IU/kg/hr") and fixed-rate
     * ("mcg/min", "mg/hr", "mg/min", "units/hr", "IU/hr") dosing across solution concentrations
     * ("mcg/mL", "mg/mL", "units/mL", "IU/mL").
     */
    fun calculateMultiUnitInfusionRate(
        desiredDose: Double,
        doseUnit: String,
        weightKg: Double,
        concentrationValue: Double,
        concentrationUnit: String,
        minReferenceDose: Double? = null,
        maxReferenceDose: Double? = null
    ): MultiUnitInfusionResult {
        val normDoseUnit = doseUnit.trim().lowercase(Locale.ROOT)
        val normConcUnit = concentrationUnit.trim().lowercase(Locale.ROOT)
        val isWeightBased = normDoseUnit.contains("/kg")

        if (!desiredDose.isFinitePositive() ||
            !concentrationValue.isFinitePositive() ||
            (isWeightBased && (!weightKg.isFinitePositive() || weightKg > 500.0))
        ) {
            return MultiUnitInfusionResult(
                desiredDose = 0.0,
                doseUnit = doseUnit,
                weightKg = weightKg.coerceAtLeast(0.0),
                concentrationValue = 0.0,
                concentrationUnit = concentrationUnit,
                pumpRateMlPerHr = 0.0,
                dropRateGttPerMin20 = 0.0,
                totalHourlyDoseInConcentrationUnit = 0.0,
                isWeightBased = isWeightBased,
                isAboveReferenceMax = false,
                isBelowReferenceMin = false,
                minReferenceDose = minReferenceDose,
                maxReferenceDose = maxReferenceDose,
                alertNote = "Invalid input: positive dose, concentration, and valid patient weight (0-500 kg) required.",
                isValid = false
            )
        }

        val effectiveWeight = if (isWeightBased) weightKg else 1.0

        // Step 1: Calculate hourly dose in base units (mcg/hr for mass, units/hr for activity)
        val isActivityDose = normDoseUnit.startsWith("unit") || normDoseUnit.startsWith("iu")
        val isActivityConc = normConcUnit.startsWith("unit") || normConcUnit.startsWith("iu")

        val totalHourlyInConcUnit: Double = if (isActivityDose || isActivityConc) {
            val perHourUnits = when (normDoseUnit) {
                "units/kg/hr", "iu/kg/hr", "u/kg/hr" -> desiredDose * effectiveWeight
                "units/kg/min", "iu/kg/min" -> desiredDose * effectiveWeight * 60.0
                "units/hr", "iu/hr", "u/hr" -> desiredDose
                "units/min", "iu/min" -> desiredDose * 60.0
                else -> desiredDose * (if (isWeightBased) effectiveWeight else 1.0)
            }
            perHourUnits
        } else {
            // Mass units: convert to mcg/hr first
            val totalMcgPerHr = when (normDoseUnit) {
                "mcg/kg/min" -> desiredDose * effectiveWeight * 60.0
                "mcg/kg/hr" -> desiredDose * effectiveWeight
                "mg/kg/hr" -> desiredDose * effectiveWeight * 1000.0
                "mg/kg/min" -> desiredDose * effectiveWeight * 60.0 * 1000.0
                "mcg/min" -> desiredDose * 60.0
                "mcg/hr" -> desiredDose
                "mg/hr" -> desiredDose * 1000.0
                "mg/min" -> desiredDose * 60.0 * 1000.0
                else -> return MultiUnitInfusionResult(
                    desiredDose = desiredDose,
                    doseUnit = doseUnit,
                    weightKg = weightKg,
                    concentrationValue = concentrationValue,
                    concentrationUnit = concentrationUnit,
                    pumpRateMlPerHr = 0.0,
                    dropRateGttPerMin20 = 0.0,
                    totalHourlyDoseInConcentrationUnit = 0.0,
                    isWeightBased = isWeightBased,
                    isAboveReferenceMax = false,
                    isBelowReferenceMin = false,
                    minReferenceDose = minReferenceDose,
                    maxReferenceDose = maxReferenceDose,
                    alertNote = "Unsupported dose unit: $doseUnit",
                    isValid = false
                )
            }
            when (normConcUnit) {
                "mg/ml" -> totalMcgPerHr / 1000.0
                "mcg/ml" -> totalMcgPerHr
                else -> totalMcgPerHr
            }
        }

        if (!totalHourlyInConcUnit.isFinitePositive()) {
            return MultiUnitInfusionResult(
                desiredDose = desiredDose,
                doseUnit = doseUnit,
                weightKg = weightKg,
                concentrationValue = concentrationValue,
                concentrationUnit = concentrationUnit,
                pumpRateMlPerHr = 0.0,
                dropRateGttPerMin20 = 0.0,
                totalHourlyDoseInConcentrationUnit = 0.0,
                isWeightBased = isWeightBased,
                isAboveReferenceMax = false,
                isBelowReferenceMin = false,
                minReferenceDose = minReferenceDose,
                maxReferenceDose = maxReferenceDose,
                alertNote = "Hourly dose calculation out of bounds.",
                isValid = false
            )
        }

        val pumpRateMlPerHr = totalHourlyInConcUnit / concentrationValue
        val dropRateGttPerMin20 = (pumpRateMlPerHr * 20.0) / 60.0

        if (!pumpRateMlPerHr.isFinitePositive() || !dropRateGttPerMin20.isFiniteNonNegative()) {
            return MultiUnitInfusionResult(
                desiredDose = desiredDose,
                doseUnit = doseUnit,
                weightKg = weightKg,
                concentrationValue = concentrationValue,
                concentrationUnit = concentrationUnit,
                pumpRateMlPerHr = 0.0,
                dropRateGttPerMin20 = 0.0,
                totalHourlyDoseInConcentrationUnit = 0.0,
                isWeightBased = isWeightBased,
                isAboveReferenceMax = false,
                isBelowReferenceMin = false,
                minReferenceDose = minReferenceDose,
                maxReferenceDose = maxReferenceDose,
                alertNote = "Pump rate calculation overflow.",
                isValid = false
            )
        }

        val isAboveMax = maxReferenceDose != null && maxReferenceDose.isFinitePositive() && desiredDose > maxReferenceDose
        val isBelowMin = minReferenceDose != null && minReferenceDose.isFinitePositive() && desiredDose < minReferenceDose

        val alertNote = when {
            isAboveMax -> "CRITICAL WARNING: Entered dose ($desiredDose $doseUnit) exceeds reference ceiling ($maxReferenceDose $doseUnit)."
            isBelowMin -> "Notice: Entered dose ($desiredDose $doseUnit) is below typical starting reference ($minReferenceDose $doseUnit)."
            else -> "Calculated pump rate within reference parameters; verify pump programming independently."
        }

        return MultiUnitInfusionResult(
            desiredDose = desiredDose,
            doseUnit = doseUnit,
            weightKg = weightKg,
            concentrationValue = concentrationValue,
            concentrationUnit = concentrationUnit,
            pumpRateMlPerHr = pumpRateMlPerHr,
            dropRateGttPerMin20 = dropRateGttPerMin20,
            totalHourlyDoseInConcentrationUnit = totalHourlyInConcUnit,
            isWeightBased = isWeightBased,
            isAboveReferenceMax = isAboveMax,
            isBelowReferenceMin = isBelowMin,
            minReferenceDose = minReferenceDose,
            maxReferenceDose = maxReferenceDose,
            alertNote = alertNote,
            isValid = true
        )
    }

    /**
     * Unified weight-based live dosage, bolus/loading dose, and continuous infusion engine.
     * Given patient weight in kg, computes:
     * - totalStandardDoseMg (weightKg * standardDoseMgPerKg)
     * - loadingBolusDoseMg (weightKg * bolusDoseMgPerKg)
     * - continuousInfusionMlPerHr, continuousInfusionMgPerKgPerHr, continuousInfusionMcgPerKgPerMin
     */
    fun calculateWeightBasedLiveDosage(
        weightKg: Double,
        standardDoseMgPerKg: Double = 1.0,
        bolusDoseMgPerKg: Double = 0.5,
        infusionRateMcgPerKgPerMin: Double = 0.5,
        solutionConcentrationMcgPerMl: Double = 100.0
    ): WeightBasedLiveDosageResult {
        if (!weightKg.isFinitePositive() || weightKg > 500.0 ||
            !standardDoseMgPerKg.isFiniteNonNegative() ||
            !bolusDoseMgPerKg.isFiniteNonNegative() ||
            !infusionRateMcgPerKgPerMin.isFiniteNonNegative() ||
            !solutionConcentrationMcgPerMl.isFinitePositive()
        ) {
            return WeightBasedLiveDosageResult(
                weightKg = 0.0,
                totalStandardDoseMg = 0.0,
                loadingBolusDoseMg = 0.0,
                continuousInfusionMlPerHr = 0.0,
                continuousInfusionMgPerKgPerHr = 0.0,
                continuousInfusionMcgPerKgPerMin = 0.0,
                isValid = false
            )
        }

        val totalStandardMg = weightKg * standardDoseMgPerKg
        val loadingBolusMg = weightKg * bolusDoseMgPerKg
        val mgPerKgPerHr = (infusionRateMcgPerKgPerMin * 60.0) / 1000.0
        val totalMcgPerHr = infusionRateMcgPerKgPerMin * weightKg * 60.0
        val mlPerHr = totalMcgPerHr / solutionConcentrationMcgPerMl

        return WeightBasedLiveDosageResult(
            weightKg = weightKg,
            totalStandardDoseMg = totalStandardMg,
            loadingBolusDoseMg = loadingBolusMg,
            continuousInfusionMlPerHr = mlPerHr,
            continuousInfusionMgPerKgPerHr = mgPerKgPerHr,
            continuousInfusionMcgPerKgPerMin = infusionRateMcgPerKgPerMin,
            isValid = true
        )
    }

    private fun Double.isFiniteNonNegative(): Boolean = isFinite() && this >= 0.0
    private fun Double.isFinitePositive(): Boolean = isFinite() && this > 0.0
}

data class WeightBasedLiveDosageResult(
    val weightKg: Double,
    val totalStandardDoseMg: Double,
    val loadingBolusDoseMg: Double,
    val continuousInfusionMlPerHr: Double,
    val continuousInfusionMgPerKgPerHr: Double,
    val continuousInfusionMcgPerKgPerMin: Double,
    val isValid: Boolean
)

