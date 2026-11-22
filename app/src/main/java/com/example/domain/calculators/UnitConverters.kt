package com.example.domain.calculators

import java.util.Locale
import kotlin.math.round

object UnitConverters {
    // Documented standard laboratory & physiological conversion factors
    // PaO2 / PaCO2: 1 mmHg = 0.133322 kPa (1 kPa = 7.50062 mmHg)
    val PRESSURE_MMHG_KPA = UnitConversionSpec(
        conventionalUnit = "mmHg",
        siUnit = "kPa",
        toConventional = { kpa -> kpa / 0.133322 },
        toSi = { mmHg -> mmHg * 0.133322 },
        conversionNote = "1 mmHg = 0.133322 kPa"
    )

    val PERCENT_UNIT = UnitConversionSpec(
        conventionalUnit = "%",
        siUnit = "%",
        conversionNote = "Percentage (0–100%)"
    )

    val FIO2_FRACTION = UnitConversionSpec(
        conventionalUnit = "fraction (0.21–1.0)",
        siUnit = "fraction (0.21–1.0)",
        conversionNote = "Inspired oxygen fraction (e.g., 0.21 to 1.00)"
    )

    val FIO2_FRACTION_OPEN = UnitConversionSpec(
        conventionalUnit = "fraction (0 < x <= 1.0)",
        siUnit = "fraction (0 < x <= 1.0)",
        conversionNote = "Decimal fraction (e.g., 0.21 for 21%; do not enter 21)"
    )

    val CMH2O_UNIT = UnitConversionSpec(
        conventionalUnit = "cmH2O",
        siUnit = "cmH2O",
        conversionNote = "Airway pressure in cmH2O"
    )

    val BREATHS_MIN = UnitConversionSpec(
        conventionalUnit = "breaths/min",
        siUnit = "breaths/min"
    )

    val BEATS_MIN = UnitConversionSpec(
        conventionalUnit = "bpm",
        siUnit = "bpm"
    )

    val VOLUME_ML = UnitConversionSpec(
        conventionalUnit = "mL",
        siUnit = "mL"
    )

    val QUOTIENT_R = UnitConversionSpec(
        conventionalUnit = "ratio",
        siUnit = "ratio"
    )

    // Hemoglobin: 1 g/dL = 10 g/L
    val HB_GDL_GL = UnitConversionSpec(
        conventionalUnit = "g/dL",
        siUnit = "g/L",
        toConventional = { gL -> gL / 10.0 },
        toSi = { gDl -> gDl * 10.0 },
        conversionNote = "1 g/dL = 10 g/L"
    )

    // Albumin: 1 g/dL = 10 g/L
    val ALBUMIN_GDL_GL = UnitConversionSpec(
        conventionalUnit = "g/dL",
        siUnit = "g/L",
        toConventional = { gL -> gL / 10.0 },
        toSi = { gDl -> gDl * 10.0 },
        conversionNote = "1 g/dL = 10 g/L"
    )

    // Electrolytes Na / K / Cl / HCO3: 1 mEq/L = 1 mmol/L
    val ELECTROLYTE_MEQ_MMOL = UnitConversionSpec(
        conventionalUnit = "mEq/L",
        siUnit = "mmol/L",
        conversionNote = "1 mEq/L = 1 mmol/L"
    )

    // Glucose: mg/dL = mmol/L * 18.016
    val GLUCOSE_MGDL_MMOLL = UnitConversionSpec(
        conventionalUnit = "mg/dL",
        siUnit = "mmol/L",
        toConventional = { mmol -> mmol * 18.016 },
        toSi = { mgDl -> mgDl / 18.016 },
        conversionNote = "1 mmol/L = 18.016 mg/dL"
    )

    // BUN (mg/dL) <-> Urea (mmol/L): 1 mmol/L = 2.801 mg/dL BUN
    val BUN_MGDL_UREA_MMOLL = UnitConversionSpec(
        conventionalUnit = "mg/dL (BUN)",
        siUnit = "mmol/L (Urea)",
        toConventional = { mmol -> mmol * 2.801 },
        toSi = { mgDl -> mgDl / 2.801 },
        conversionNote = "BUN (mg/dL) = Urea (mmol/L) × 2.801"
    )

    // Calcium: mg/dL = mmol/L * 4.008
    val CALCIUM_MGDL_MMOLL = UnitConversionSpec(
        conventionalUnit = "mg/dL",
        siUnit = "mmol/L",
        toConventional = { mmol -> mmol * 4.008 },
        toSi = { mgDl -> mgDl / 4.008 },
        conversionNote = "1 mmol/L = 4.008 mg/dL"
    )

    // Creatinine: umol/L = mg/dL * 88.4
    val CREATININE_MGDL_UMOL = UnitConversionSpec(
        conventionalUnit = "mg/dL",
        siUnit = "µmol/L",
        toConventional = { umol -> umol / 88.4 },
        toSi = { mgDl -> mgDl * 88.4 },
        conversionNote = "1 mg/dL = 88.4 µmol/L"
    )

    // Bilirubin: umol/L = mg/dL * 17.104
    val BILIRUBIN_MGDL_UMOL = UnitConversionSpec(
        conventionalUnit = "mg/dL",
        siUnit = "µmol/L",
        toConventional = { umol -> umol / 17.104 },
        toSi = { mgDl -> mgDl * 17.104 },
        conversionNote = "1 mg/dL = 17.104 µmol/L"
    )

    // Osmolality: mOsm/kg == mmol/kg
    val OSM_UNIT = UnitConversionSpec(
        conventionalUnit = "mOsm/kg",
        siUnit = "mmol/kg",
        conversionNote = "1 mOsm/kg = 1 mmol/kg"
    )

    // Height: cm (SI) <-> inches (Conventional optional, or cm in both? Wait: use cm in SI and inches in Conventional OR support cm in both?
    // Keeping PBW & BMI simple: Height in cm for SI, inches for Conventional? Better: specify cm in both or cm (SI) / in (Conventional)!
    // Wait: let's check clinical practice: height in cm in SI and cm or in — actually in BMI/PBW, let's do Weight kg (SI) / lb (Conv) and Height cm (SI) / in (Conv), or keep kg/cm in SI and lb/in in Conventional!)
    val HEIGHT_IN_CM = UnitConversionSpec(
        conventionalUnit = "cm",
        siUnit = "cm",
        conversionNote = "Standard clinical height in cm"
    )

    val WEIGHT_KG = UnitConversionSpec(
        conventionalUnit = "kg",
        siUnit = "kg",
        conversionNote = "Standard clinical weight in kg"
    )

    val TEMP_C_F = UnitConversionSpec(
        conventionalUnit = "°F",
        siUnit = "°C",
        toConventional = { celsius -> celsius * 9.0 / 5.0 + 32.0 },
        toSi = { fahrenheit -> (fahrenheit - 32.0) * 5.0 / 9.0 },
        conversionNote = "°C = (°F − 32) × 5/9"
    )

    // Note: Celsius directly for ABG / APACHE II if desired, or let °F/°C toggle work! Wait: in Temperature, °F conventional <-> °C SI works great when unitSpec = TEMP_C_F, as long as calculation converts input to °C via toSi!
    // Careful: `toConventional` in UnitConversionSpec means converting FROM SI TO Conventional! Let's double check!
    // Look at PRESSURE_MMHG_KPA:
    //   `toConventional = { kpa -> kpa / 0.133322 }` converts kPa -> mmHg!
    //   `toSi = { mmHg -> mmHg * 0.133322 }` converts mmHg -> kPa!
    // Look at TEMP_C_F:
    //   If user enters °F in Conventional (`unitSystem == CONVENTIONAL`), converting to Celsius (SI) uses `toSi(entered)`!
    //   If user enters °C in SI (`unitSystem == SI`), value is already °C!
    //   Conversely for all other labs above (like Glucose, BUN, Cr, Ca, Bilirubin, Pressure, Hb, Albumin):
    //   - `conventionalUnit` = mg/dL, mmHg, g/dL, etc.
    //   - `siUnit` = mmol/L, kPa, g/L, µmol/L, etc.
    //   - When user enters SI, calling `unitSpec.toConventional(entered)` converts SI -> Conventional!
    //   - And for TEMP_C_F, if formulas use °C, then for `unitSystem == CONVENTIONAL` (°F), `toSi(entered)` converts °F -> °C!
    // Let's keep a crystal-clear helper `readInConventional(raw, spec, unitSystem)` and `readTempCelsius(raw, unitSystem)` so there is NEVER any ambiguity!

    val WBC_K_UL_SI = UnitConversionSpec(
        conventionalUnit = "×10³/µL",
        siUnit = "×10⁹/L",
        conversionNote = "1 ×10³/µL = 1 ×10⁹/L"
    )

    val PLATELETS_K_UL_SI = UnitConversionSpec(
        conventionalUnit = "×10³/µL",
        siUnit = "×10⁹/L",
        conversionNote = "1 ×10³/µL = 1 ×10⁹/L"
    )

    val YEARS_UNIT = UnitConversionSpec("years", "years")
    val MS_UNIT = UnitConversionSpec("ms", "ms")

    // Flow: 1 L/s = 60 L/min
    val FLOW_LMIN_LS = UnitConversionSpec(
        conventionalUnit = "L/min",
        siUnit = "L/s",
        toConventional = { lPerSec -> lPerSec * 60.0 },
        toSi = { lPerMin -> lPerMin / 60.0 },
        conversionNote = "1 L/s = 60 L/min"
    )

    // Medical Gas Cylinder Pressure: 1 psi = 6.894757 kPa
    const val CYLINDER_PSI_TO_KPA = 6.894757
    val CYLINDER_PRESSURE_PSI_KPA = UnitConversionSpec(
        conventionalUnit = "psi",
        siUnit = "kPa",
        toConventional = { kpa -> kpa / CYLINDER_PSI_TO_KPA },
        toSi = { psi -> psi * CYLINDER_PSI_TO_KPA },
        conversionNote = "1 psi = 6.894757 kPa"
    )

    val VOLUME_L = UnitConversionSpec("L", "L")
    val SECONDS_UNIT = UnitConversionSpec("s", "s")
    val ML_PER_CMH2O_UNIT = UnitConversionSpec("mL/cmH2O", "mL/cmH2O")
    val L_PER_CMH2O_UNIT = UnitConversionSpec("L/cmH2O", "L/cmH2O")
    val CMH2O_PER_LS_UNIT = UnitConversionSpec("cmH2O/L/s", "cmH2O/L/s")
    val RATIO_E_PART_UNIT = UnitConversionSpec("E part (in 1:x)", "E part (in 1:x)")
    val L_PER_MIN_UNIT = UnitConversionSpec("L/min", "L/min")
    val OXYGEN_CONTENT_MLDL = UnitConversionSpec("mL/dL", "mL/dL")
    val MM_UNIT = UnitConversionSpec("mm", "mm")
    val LUMEN_FRACTION_UNIT = UnitConversionSpec("fraction (0 < f <= 1)", "fraction (0 < f <= 1)")

    fun parseNumber(raw: String?): Double? {
        val cleaned = raw?.trim()?.replace(',', '.') ?: return null
        if (cleaned.isEmpty()) return null
        val d = cleaned.toDoubleOrNull() ?: return null
        return if (d.isFinite()) d else null
    }

    fun convertInputValue(
        enteredValue: Double,
        spec: UnitConversionSpec?,
        system: UnitSystem
    ): Double {
        if (spec == null) return enteredValue
        return when (system) {
            UnitSystem.CONVENTIONAL -> enteredValue
            UnitSystem.SI -> spec.toConventional(enteredValue)
        }
    }

    fun formatValueForDisplay(
        conventionalValue: Double,
        spec: UnitConversionSpec?,
        system: UnitSystem
    ): Double {
        if (spec == null) return conventionalValue
        return when (system) {
            UnitSystem.CONVENTIONAL -> conventionalValue
            UnitSystem.SI -> spec.toSi(conventionalValue)
        }
    }

    fun readRequired(
        inputs: Map<String, String>,
        field: CalculatorInputFieldSpec,
        system: UnitSystem,
        errorsEn: MutableList<String>,
        errorsAr: MutableList<String>
    ): Double? {
        val raw = inputs[field.id]
        val parsed = parseNumber(raw)
        if (parsed == null) {
            errorsEn += "${field.labelEn} is required."
            errorsAr += "حقل ${field.labelAr} مطلوب."
            return null
        }
        val conventional = convertInputValue(parsed, field.unitSpec, system)
        val unitLabel = field.unitSpec?.unitFor(system).orEmpty()
        field.minConventional?.let { minC ->
            val tooLow = if (field.allowEqualityAtMin) conventional < minC else conventional <= minC
            if (tooLow) {
                val minDisp = formatNumber(formatValueForDisplay(minC, field.unitSpec, system), 2)
                errorsEn += "${field.labelEn} must be ${if (field.allowEqualityAtMin) ">=" else ">"} $minDisp $unitLabel."
                errorsAr += "قيمة ${field.labelAr} غير منطقية (يجب أن تكون ${if (field.allowEqualityAtMin) "≥" else ">"} $minDisp $unitLabel)."
                return null
            }
        }
        field.maxConventional?.let { maxC ->
            val tooHigh = if (field.allowEqualityAtMax) conventional > maxC else conventional >= maxC
            if (tooHigh) {
                val maxDisp = formatNumber(formatValueForDisplay(maxC, field.unitSpec, system), 2)
                errorsEn += "${field.labelEn} must be ${if (field.allowEqualityAtMax) "<=" else "<"} $maxDisp $unitLabel."
                errorsAr += "قيمة ${field.labelAr} غير منطقية (يجب أن تكون ${if (field.allowEqualityAtMax) "≤" else "<"} $maxDisp $unitLabel)."
                return null
            }
        }
        return conventional
    }

    fun readOptional(
        inputs: Map<String, String>,
        field: CalculatorInputFieldSpec,
        system: UnitSystem,
        errorsEn: MutableList<String>,
        errorsAr: MutableList<String>
    ): Double? {
        val raw = inputs[field.id]?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val parsed = parseNumber(raw)
        if (parsed == null) {
            errorsEn += "${field.labelEn} must be a valid number."
            errorsAr += "يجب أن تكون قيمة ${field.labelAr} رقماً صحيحاً."
            return null
        }
        val conventional = convertInputValue(parsed, field.unitSpec, system)
        val unitLabel = field.unitSpec?.unitFor(system).orEmpty()
        field.minConventional?.let { minC ->
            val tooLow = if (field.allowEqualityAtMin) conventional < minC else conventional <= minC
            if (tooLow) {
                val minDisp = formatNumber(formatValueForDisplay(minC, field.unitSpec, system), 2)
                errorsEn += "${field.labelEn} must be ${if (field.allowEqualityAtMin) ">=" else ">"} $minDisp $unitLabel."
                errorsAr += "قيمة ${field.labelAr} غير منطقية."
                return null
            }
        }
        field.maxConventional?.let { maxC ->
            val tooHigh = if (field.allowEqualityAtMax) conventional > maxC else conventional >= maxC
            if (tooHigh) {
                val maxDisp = formatNumber(formatValueForDisplay(maxC, field.unitSpec, system), 2)
                errorsEn += "${field.labelEn} must be ${if (field.allowEqualityAtMax) "<=" else "<"} $maxDisp $unitLabel."
                errorsAr += "قيمة ${field.labelAr} غير منطقية."
                return null
            }
        }
        return conventional
    }

    fun readBoolean(inputs: Map<String, String>, id: String): Boolean {
        return inputs[id]?.trim()?.lowercase(Locale.ROOT) == "true"
    }

    fun formatNumber(value: Double, decimals: Int = 1): String {
        if (!value.isFinite()) return "—"
        val factor = when (decimals) {
            0 -> 1.0
            1 -> 10.0
            2 -> 100.0
            else -> 1000.0
        }
        val rounded = round(value * factor) / factor
        return if (decimals == 0) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.${decimals}f", rounded)
        }
    }

    fun formatDecimalTrimmed(value: Double, maxDecimals: Int = 3, minDecimals: Int = 1): String {
        if (!value.isFinite()) return "—"
        val raw = formatNumber(value, maxDecimals)
        if (!raw.contains('.') || minDecimals >= maxDecimals) return raw
        val parts = raw.split('.')
        var frac = parts[1]
        while (frac.length > minDecimals && frac.endsWith('0')) {
            frac = frac.dropLast(1)
        }
        return if (frac.isEmpty()) parts[0] else "${parts[0]}.$frac"
    }
}
