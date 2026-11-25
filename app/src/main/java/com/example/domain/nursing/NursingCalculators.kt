package com.example.domain.nursing

import kotlin.math.roundToInt

enum class UrineOutputCategory {
    NORMAL,
    OLIGURIA,
    ANURIA,
    INVALID
}

data class UrineOutputResult(
    val mlPerKgPerHour: Double,
    val category: UrineOutputCategory,
    val interpretation: String,
    val isValid: Boolean
)

enum class WhoBmiCategory {
    UNDERWEIGHT,
    NORMAL,
    OVERWEIGHT,
    OBESE_CLASS_I,
    OBESE_CLASS_II,
    OBESE_CLASS_III,
    INVALID
}

data class BmiResult(
    val bmi: Double,
    val category: WhoBmiCategory,
    val categoryLabel: String,
    val isValid: Boolean
)

data class FluidInputOutputResult(
    val totalIntakeMl: Double,
    val totalOutputMl: Double,
    val netBalanceMl: Double,
    val urineRateMlKgHr: Double?,
    val clinicalFlag: String
)

object NursingCalculators {

    /**
     * Calculates continuous IV infusion rate in mL/hr.
     * Returns 0.0 for negative, zero-time, NaN, or infinite inputs.
     */
    fun calculateIvFluidRate(totalVolumeMl: Double, timeHours: Double): Double {
        if (!totalVolumeMl.isFiniteNonNegative() || !timeHours.isFinitePositive()) {
            return 0.0
        }
        val rate = totalVolumeMl / timeHours
        return if (rate.isFinite() && rate >= 0.0) rate else 0.0
    }

    /**
     * Calculates gravity IV drip rate in drops/min (gtt/min).
     * Returns 0.0 for negative, zero, NaN, or infinite inputs.
     */
    fun calculateIvDripRate(
        volumeMl: Double,
        timeMinutes: Double,
        dropFactorGtt: Int
    ): Double {
        if (!volumeMl.isFiniteNonNegative() || !timeMinutes.isFinitePositive() || dropFactorGtt <= 0) {
            return 0.0
        }
        val dripRate = (volumeMl * dropFactorGtt.toDouble()) / timeMinutes
        return if (dripRate.isFinite() && dripRate >= 0.0) dripRate else 0.0
    }

    /**
     * Calculates total infusion duration as (hours, minutes).
     * Returns (0, 0) for negative, zero-rate, NaN, or infinite inputs.
     */
    fun calculateInfusionTime(
        volumeMl: Double,
        rateMlPerHour: Double
    ): Pair<Int, Int> {
        if (!volumeMl.isFiniteNonNegative() || !rateMlPerHour.isFinitePositive()) {
            return 0 to 0
        }
        val totalHours = volumeMl / rateMlPerHour
        if (!totalHours.isFinite() || totalHours < 0.0) {
            return 0 to 0
        }
        val totalMinutesDouble = totalHours * 60.0
        if (!totalMinutesDouble.isFinite() || totalMinutesDouble > Int.MAX_VALUE.toDouble()) {
            return 0 to 0
        }
        val totalMinutes = totalMinutesDouble.roundToInt().coerceAtLeast(0)
        return (totalMinutes / 60) to (totalMinutes % 60)
    }

    /**
     * Calculates hourly urine output in mL/kg/hr and classifies Normal, Oliguria, or Anuria.
     */
    fun calculateUrineOutput(
        outputMl: Double,
        weightKg: Double,
        hours: Double
    ): UrineOutputResult {
        if (!outputMl.isFiniteNonNegative() || !weightKg.isFinitePositive() || !hours.isFinitePositive()) {
            return UrineOutputResult(
                mlPerKgPerHour = 0.0,
                category = UrineOutputCategory.INVALID,
                interpretation = "Invalid input: volume must be >= 0 and weight/hours > 0.",
                isValid = false
            )
        }
        val mlPerKgHr = outputMl / (weightKg * hours)
        if (!mlPerKgHr.isFinite() || mlPerKgHr < 0.0) {
            return UrineOutputResult(
                mlPerKgPerHour = 0.0,
                category = UrineOutputCategory.INVALID,
                interpretation = "Calculation overflow or invalid measurement.",
                isValid = false
            )
        }
        return when {
            mlPerKgHr < 0.1 -> UrineOutputResult(
                mlPerKgPerHour = mlPerKgHr,
                category = UrineOutputCategory.ANURIA,
                interpretation = "Anuria (< 0.1 mL/kg/hr)",
                isValid = true
            )
            mlPerKgHr < 0.5 -> UrineOutputResult(
                mlPerKgPerHour = mlPerKgHr,
                category = UrineOutputCategory.OLIGURIA,
                interpretation = "Oliguria (< 0.5 mL/kg/hr)",
                isValid = true
            )
            else -> UrineOutputResult(
                mlPerKgPerHour = mlPerKgHr,
                category = UrineOutputCategory.NORMAL,
                interpretation = "Normal (>= 0.5 mL/kg/hr)",
                isValid = true
            )
        }
    }

    /**
     * Calculates Body Mass Index (BMI) and WHO classification.
     * Guards against non-positive, zero, out-of-range, or non-finite dimensions.
     */
    fun calculateBmi(weightKg: Double, heightCm: Double): BmiResult {
        if (!weightKg.isFinitePositive() || !heightCm.isFinitePositive() ||
            weightKg > 1000.0 || heightCm > 300.0
        ) {
            return BmiResult(
                bmi = 0.0,
                category = WhoBmiCategory.INVALID,
                categoryLabel = "Invalid weight or height input",
                isValid = false
            )
        }
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        if (!bmi.isFinite() || bmi <= 0.0) {
            return BmiResult(
                bmi = 0.0,
                category = WhoBmiCategory.INVALID,
                categoryLabel = "Invalid BMI calculation",
                isValid = false
            )
        }
        val (category, label) = when {
            bmi < 18.5 -> WhoBmiCategory.UNDERWEIGHT to "Underweight"
            bmi < 25.0 -> WhoBmiCategory.NORMAL to "Normal weight"
            bmi < 30.0 -> WhoBmiCategory.OVERWEIGHT to "Overweight"
            bmi < 35.0 -> WhoBmiCategory.OBESE_CLASS_I to "Obesity Class I"
            bmi < 40.0 -> WhoBmiCategory.OBESE_CLASS_II to "Obesity Class II"
            else -> WhoBmiCategory.OBESE_CLASS_III to "Obesity Class III"
        }
        return BmiResult(
            bmi = bmi,
            category = category,
            categoryLabel = label,
            isValid = true
        )
    }

    /**
     * Calculates insulin correction units: (currentBG - targetBG) / ISF, clamped >= 0.0.
     * Returns 0.0 for negative BG/target, ISF <= 0, NaN, or infinite inputs.
     */
    fun calculateInsulinCorrection(
        currentBgMgDl: Double,
        targetBgMgDl: Double,
        isf: Double
    ): Double {
        if (!currentBgMgDl.isFiniteNonNegative() ||
            !targetBgMgDl.isFiniteNonNegative() ||
            !isf.isFinitePositive()
        ) {
            return 0.0
        }
        val units = (currentBgMgDl - targetBgMgDl) / isf
        return if (units.isFinite()) units.coerceAtLeast(0.0) else 0.0
    }

    /**
     * Calculates comprehensive fluid Input/Output (I/O) balance and optional hourly urine rate (mL/kg/hr).
     * Guards all inputs against negative, NaN, infinite, and zero-divisor values.
     */
    fun calculateFluidBalance(
        ivInfusionsMl: Double,
        oralFluidsMl: Double,
        bloodOrOtherIntakeMl: Double,
        urineOutputMl: Double,
        drainsOutputMl: Double,
        gastrointestinalLossMl: Double,
        weightKg: Double? = null,
        hours: Double = 24.0
    ): FluidInputOutputResult {
        val rawVolumes = listOf(
            ivInfusionsMl,
            oralFluidsMl,
            bloodOrOtherIntakeMl,
            urineOutputMl,
            drainsOutputMl,
            gastrointestinalLossMl
        )
        val hasInvalidVolume = rawVolumes.any { !it.isFiniteNonNegative() }

        val safeIv = ivInfusionsMl.safeNonNegative()
        val safeOral = oralFluidsMl.safeNonNegative()
        val safeBloodOther = bloodOrOtherIntakeMl.safeNonNegative()
        val safeUrine = urineOutputMl.safeNonNegative()
        val safeDrains = drainsOutputMl.safeNonNegative()
        val safeGi = gastrointestinalLossMl.safeNonNegative()

        val totalIntake = safeIv + safeOral + safeBloodOther
        val totalOutput = safeUrine + safeDrains + safeGi

        if (!totalIntake.isFinite() || !totalOutput.isFinite()) {
            return FluidInputOutputResult(
                totalIntakeMl = 0.0,
                totalOutputMl = 0.0,
                netBalanceMl = 0.0,
                urineRateMlKgHr = null,
                clinicalFlag = "Invalid fluid calculation: numeric overflow."
            )
        }

        val netBalance = totalIntake - totalOutput
        val hasInvalidWeight = weightKg != null && !weightKg.isFinitePositive()
        val hasInvalidHours = !hours.isFinitePositive()

        val urineRate = if (weightKg != null && weightKg.isFinitePositive() && hours.isFinitePositive()) {
            val rate = safeUrine / (weightKg * hours)
            if (rate.isFinite() && rate >= 0.0) rate else null
        } else {
            null
        }

        val balanceLabel = when {
            netBalance > 0.0 -> "Positive fluid balance (+${(netBalance * 10.0).roundToInt() / 10.0} mL)"
            netBalance < 0.0 -> "Negative fluid balance (${(netBalance * 10.0).roundToInt() / 10.0} mL)"
            else -> "Balanced fluid I/O (0.0 mL)"
        }

        val flag = when {
            hasInvalidVolume || hasInvalidWeight || hasInvalidHours ->
                "Invalid input guarded (negative/non-finite/zero parameter) — $balanceLabel"
            urineRate != null && urineRate < 0.1 ->
                "Anuria (< 0.1 mL/kg/hr) — $balanceLabel"
            urineRate != null && urineRate < 0.5 ->
                "Oliguria (< 0.5 mL/kg/hr) — $balanceLabel"
            urineRate != null ->
                "Normal urine output (>= 0.5 mL/kg/hr) — $balanceLabel"
            else -> balanceLabel
        }

        return FluidInputOutputResult(
            totalIntakeMl = totalIntake,
            totalOutputMl = totalOutput,
            netBalanceMl = netBalance,
            urineRateMlKgHr = urineRate,
            clinicalFlag = flag
        )
    }

    private fun Double.safeNonNegative(): Double = if (isFinite() && this >= 0.0) this else 0.0
    private fun Double.isFiniteNonNegative(): Boolean = isFinite() && this >= 0.0
    private fun Double.isFinitePositive(): Boolean = isFinite() && this > 0.0
}
