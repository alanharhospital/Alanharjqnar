package com.example.domain.labs

/**
 * PR-004 — the laboratory side of the Case Analyzer's camera reader.
 *
 * This file is deliberately Android-free: it is compiled and executed by the headless suite
 * (`verification/LabScanReaderCheck.kt`) on every run, so a change in the catalog or in a unit
 * conversion is measured by assertions, not by a green Gradle build that never ran the parser.
 *
 * The catalog answers three questions per row: *given a line of text printed by a lab analyser, how
 * do I recognise this analyte, in which unit did it arrive, and what is the one field on
 * `ClinicalCaseInput` that owns it?* Nothing here writes to the case; [LabScanBinding] does that, and
 * only for rows the clinician has ticked.
 */

/** The nine laboratory groups of the Case Analyzer plus the arterial blood-gas block. */
enum class LabPanel {
    CBC,
    ELECTROLYTES,
    RENAL,
    LIVER,
    INFLAMMATORY,
    COAGULATION,
    CARDIAC,
    METABOLIC,
    ABG;

    val arabicTitle: String
        get() = when (this) {
            CBC -> "صورة الدم الكاملة"
            ELECTROLYTES -> "الشوارد والأملاح"
            RENAL -> "وظائف الكلى"
            LIVER -> "وظائف الكبد"
            INFLAMMATORY -> "مؤشرات الالتهاب"
            COAGULATION -> "التخثر"
            CARDIAC -> "المؤشرات القلبية"
            METABOLIC -> "الأيض والجلوكوز"
            ABG -> "غازات الدم الشرياني"
        }

    val englishTitle: String
        get() = when (this) {
            CBC -> "Complete Blood Count"
            ELECTROLYTES -> "Electrolytes"
            RENAL -> "Renal Function"
            LIVER -> "Liver Function"
            INFLAMMATORY -> "Inflammatory Markers"
            COAGULATION -> "Coagulation"
            CARDIAC -> "Cardiac Biomarkers"
            METABOLIC -> "Metabolic & Glucose"
            ABG -> "Arterial Blood Gas"
        }
}

/**
 * One numeric field of `ClinicalCaseInput`.
 *
 * [inputName] is the *production* property name. The headless stand-in
 * (`verification/StubModels.kt`) mirrors these names and the suite asserts that the mirror and this
 * enum agree — so a renamed production field fails the check instead of silently dropping values.
 */
enum class LabField(
    val panel: LabPanel,
    val inputName: String,
    val englishLabel: String,
    val arabicLabel: String,
    val unit: String,
    val decimals: Int
) {
    // A. CBC
    HB(LabPanel.CBC, "labHbGdL", "Hb", "الهيموغلوبين", "g/dL", 1),
    HEMATOCRIT(LabPanel.CBC, "labHematocritPct", "Hct", "الهيماتوكريت", "%", 1),
    WBC(LabPanel.CBC, "labWbcKUl", "WBC", "كريات الدم البيضاء", "x10³/µL", 1),
    PLATELETS(LabPanel.CBC, "labPlateletsKUl", "Platelets", "الصفائح الدموية", "x10³/µL", 1),

    // B. Electrolytes
    SODIUM(LabPanel.ELECTROLYTES, "labSodiumMeqL", "Na⁺", "الصوديوم", "mEq/L", 1),
    POTASSIUM(LabPanel.ELECTROLYTES, "labPotassiumMeqL", "K⁺", "البوتاسيوم", "mEq/L", 1),
    CHLORIDE(LabPanel.ELECTROLYTES, "labChlorideMeqL", "Cl⁻", "الكلوريد", "mEq/L", 1),
    CALCIUM_TOTAL(LabPanel.ELECTROLYTES, "labCalciumMgDl", "Total Ca", "الكالسيوم الكلي", "mg/dL", 1),
    CALCIUM_IONIZED(LabPanel.ELECTROLYTES, "labIonizedCalciumMmolL", "iCa²⁺", "الكالسيوم المتأين", "mmol/L", 2),
    MAGNESIUM(LabPanel.ELECTROLYTES, "labMagnesiumMgDl", "Mg²⁺", "المغنيسيوم", "mg/dL", 1),
    PHOSPHATE(LabPanel.ELECTROLYTES, "labPhosphateMgDl", "Phosphate", "الفوسفات", "mg/dL", 1),

    // C. Renal
    CREATININE(LabPanel.RENAL, "labCreatinineMgDl", "Creatinine", "الكرياتينين", "mg/dL", 2),
    BUN(LabPanel.RENAL, "labBunMgDl", "BUN", "نيتروجين اليوريا", "mg/dL", 1),

    // D. Liver
    ALT(LabPanel.LIVER, "labAltUL", "ALT", "إنزيم ALT", "U/L", 1),
    AST(LabPanel.LIVER, "labAstUL", "AST", "إنزيم AST", "U/L", 1),
    ALP(LabPanel.LIVER, "labAlpUL", "ALP", "الفوسفاتاز القلوية", "U/L", 1),
    BILIRUBIN_TOTAL(LabPanel.LIVER, "labBilirubinMgDl", "Total bilirubin", "البيليروبين الكلي", "mg/dL", 2),
    ALBUMIN(LabPanel.LIVER, "labAlbuminGDl", "Albumin", "الألبومين", "g/dL", 1),

    // E. Inflammatory
    CRP(LabPanel.INFLAMMATORY, "labCrpMgL", "CRP", "بروتين سي التفاعلي", "mg/L", 1),
    PROCALCITONIN(LabPanel.INFLAMMATORY, "labProcalcitoninNgMl", "Procalcitonin", "البروكالسيتونين", "ng/mL", 2),
    ESR(LabPanel.INFLAMMATORY, "labEsrMmHr", "ESR", "سرعة الترسيب", "mm/hr", 1),
    FERRITIN(LabPanel.INFLAMMATORY, "labFerritinNgMl", "Ferritin", "الفيريتين", "ng/mL", 1),

    // F. Coagulation
    PT(LabPanel.COAGULATION, "labPtSec", "PT", "زمن البروثرومبين", "sec", 1),
    INR(LabPanel.COAGULATION, "labInr", "INR", "نسبة INR", "", 2),
    APTT(LabPanel.COAGULATION, "labApttSec", "aPTT", "زمن الثرومبوبلاستين", "sec", 1),
    D_DIMER(LabPanel.COAGULATION, "labDdimerMgL", "D-dimer", "دي-دايمر", "mg/L", 2),

    // G. Cardiac
    TROPONIN(LabPanel.CARDIAC, "labTroponinNgL", "Troponin", "التروبونين", "ng/L", 1),
    BNP(LabPanel.CARDIAC, "labBnpPgMl", "BNP", "الببتيد الدماغي المدر للصوديوم", "pg/mL", 1),

    // H. Metabolic
    GLUCOSE(LabPanel.METABOLIC, "labGlucoseMgDl", "Glucose", "الجلوكوز", "mg/dL", 1),
    HBA1C(LabPanel.METABOLIC, "labHba1cPct", "HbA1c", "الهيموغلوبين السكري", "%", 1),

    // I. Arterial blood gas (same camera, same review table)
    PH(LabPanel.ABG, "abgPh", "pH", "الأس الهيدروجيني", "", 2),
    PACO2(LabPanel.ABG, "paco2MmHg", "PaCO₂", "ضغط ثاني أكسيد الكربون", "mmHg", 1),
    PAO2(LabPanel.ABG, "pao2MmHg", "PaO₂", "ضغط الأكسجين", "mmHg", 1),
    HCO3(LabPanel.ABG, "hco3MeqL", "HCO₃⁻", "البيكربونات", "mEq/L", 1),
    LACTATE(LabPanel.ABG, "lactateMmolL", "Lactate", "اللاكتات", "mmol/L", 1),
    SAO2(LabPanel.ABG, "sao2Percent", "SaO₂", "تشبع الأكسجين", "%", 1);

    companion object {
        fun fromInputName(name: String): LabField? = entries.firstOrNull { it.inputName == name }
    }
}

/**
 * Unit symbols the parser knows, each one reachable from every spelling that appears on a real
 * printout (see [LabUnits.canonical]).
 */
enum class LabUnit(val symbol: String, val key: String) {
    G_PER_DL("g/dL", "g/dl"),
    G_PER_L("g/L", "g/l"),
    PERCENT("%", "%"),
    X103_UL("x10³/µL", "x103/ul"),
    X109_L("x10⁹/L", "x109/l"),
    PER_UL("/µL", "/ul"),
    MMOL_L("mmol/L", "mmol/l"),
    UMOL_L("µmol/L", "umol/l"),
    MG_PER_DL("mg/dL", "mg/dl"),
    MG_PER_L("mg/L", "mg/l"),
    NG_PER_ML("ng/mL", "ng/ml"),
    NG_PER_L("ng/L", "ng/l"),
    PG_PER_ML("pg/mL", "pg/ml"),
    UG_PER_ML("µg/mL", "ug/ml"),
    UG_PER_L("µg/L", "ug/l"),
    U_PER_L("U/L", "u/l"),
    UKAT_PER_L("µkat/L", "ukat/l"),
    SEC("sec", "sec"),
    RATIO("ratio", "ratio"),
    MM_PER_HR("mm/hr", "mm/hr"),
    MMOL_PER_MOL("mmol/mol", "mmol/mol"),
    MMHG("mmHg", "mmhg");

    companion object {
        fun fromKey(key: String): LabUnit? = entries.firstOrNull { it.key == key }

        fun fromSymbol(symbol: String): LabUnit? =
            LabUnits.canonical(symbol)?.let { fromKey(it) }
    }
}

/**
 * An affine unit conversion: `target = raw * scale + offset`.
 *
 * Offset exists for exactly one real case — HbA1c reported on an IFCC analyser in mmol/mol, which is
 * `0.09148 * IFCC + 2.152` on the NGSP percent scale. Everything else is a pure scale, and a scale of
 * 1.0 means "this unit already *is* the field's unit".
 */
data class UnitConversion(
    val scale: Double,
    val offset: Double = 0.0,
    /** Shown to the clinician when the number on screen is not the number on the paper. */
    val fromSymbol: String = ""
) {
    fun apply(raw: Double): Double = raw * scale + offset
}

/**
 * One recognised analyte.
 *
 * [labels] are matched case-insensitively with a non-alphanumeric boundary on both sides, so `phos`
 * cannot fire inside `phosphatase` and `hb` cannot fire inside `hba1c`. The boundary rule is the first
 * guard; the plausibility window is the second.
 *
 * [rejectIfContains] exists for values an analyser prints on adjacent lines — total vs direct
 * bilirubin, albumin vs the albumin/creatinine ratio. A line naming the excluded variant must produce
 * **no** proposal rather than a wrong one.
 */
data class LabAnalyte(
    val field: LabField,
    val labels: List<String>,
    /** unit-as-printed (canonicalised by [LabUnits.canonical]) -> conversion into [LabField.unit] */
    val units: Map<LabUnit, UnitConversion>,
    /** Values outside this window are never proposed; the line is reported as rejected instead. */
    val hardMin: Double,
    val hardMax: Double,
    /** Values outside this window are proposed but flagged "verify" — anchors OCR digits to a range. */
    val typicalMin: Double,
    val typicalMax: Double,
    val rejectIfContains: List<String> = emptyList(),
    /** Extra note shown whenever this analyte is read from a differently-named label (e.g. urea). */
    val labelNote: String? = null,
    /**
     * `true` when the label alone is too weak to stand on (a bare `pct` is a percent as often as it is
     * procalcitonin). Such a row is only proposed when the printed unit agrees with the analyte.
     */
    val requiresUnit: Boolean = false,
    /**
     * Conversions that apply only when a *specific* label matched — urea vs BUN is the only real case,
     * and it is the one that must not be papered over: 1 mg/dL urea is 0.467 mg/dL BUN, not 1.
     */
    val alternateUnits: Map<String, Map<LabUnit, UnitConversion>> = emptyMap()
) {
    /** The conversion to use for [matchedLabel] and [unit], or `null` when the unit is unknown here. */
    fun conversionFor(matchedLabel: String, unit: LabUnit?): UnitConversion? {
        val table = alternateUnits[matchedLabel] ?: units
        if (unit == null) {
            // No unit printed: the field's own unit is the only safe assumption, and when the analyte
            // has exactly one conversion that conversion *is* the field's unit.
            val own = LabUnit.fromKey(LabUnits.canonical(field.unit) ?: "")?.let { units[it] }
            if (own != null) return own
            return table.values.singleOrNull()
        }
        return table[unit]
    }
}

object LabUnits {
    /**
     * Folds the dozen ways analysers and OCR print a unit into one canonical symbol.
     *
     * `µ`/`μ` are unified to `u`, `×` and `*` to `x`, `^` is dropped, spaces and inner punctuation
     * are dropped. `null` means "not a unit we know", which the reader treats as *no unit printed*
     * rather than as an error — refusing a value because the printer dropped "mg/dL" would be worse
     * than proposing it with a "verify" flag.
     */
    fun canonical(raw: String): String? {
        if (raw.isBlank()) return null
        val s = raw.lowercase()
            .map { SUPERSCRIPTS[it] ?: it }
            .joinToString("")
            .replace('\u03bc', 'u')   // Greek mu
            .replace('\u00b5', 'u')   // micro sign
            .replace('\u00d7', 'x')   // multiplication sign
            .replace("*", "x")
            .replace("^", "")
            .replace(" ", "")
            .replace("\u00a0", "")
            .trim()
            .trimEnd('.', ',', ';', ':', ')', ']', '|')
            .removeSurrounding("(", ")")
            .removeSuffix("feu")
            .removeSuffix("ddu")
        SPELLINGS[s]?.let { return it }
        // "10 3/ul", "10-3/ul", "x10_3/ul": collapse the exponent separator.
        SPELLINGS[s.replace("-", "").replace("_", "")]?.let { return it }
        return SPELLINGS[s.replace('\\', '/')]
    }

    /** Superscript digits and signs an OCR pass may return verbatim ("x10³/µL"). */
    private val SUPERSCRIPTS: Map<Char, Char> = mapOf(
        '\u00b2' to '2', '\u00b3' to '3', '\u00b9' to '1', '\u2070' to '0',
        '\u2074' to '4', '\u2075' to '5', '\u2076' to '6', '\u2077' to '7',
        '\u2078' to '8', '\u2079' to '9'
    )

    /** Spelling -> canonical key ([LabUnit.key]). */
    private val SPELLINGS: Map<String, String> = buildMap {
        fun alias(unit: LabUnit, vararg spellings: String) {
            put(unit.key, unit.key)
            spellings.forEach { put(it, unit.key) }
        }
        alias(LabUnit.G_PER_DL, "g/dl", "gm/dl", "g%", "g/100ml", "g/100mls")
        alias(LabUnit.G_PER_L, "g/l", "gm/l", "g/liter")
        // "G/L" printed beside a cell count means 10^9/L, and each analyte decides that for itself:
        // the canonical keys stay distinct, the *meaning* is per-analyte.
        alias(LabUnit.PERCENT, "pct", "percent")
        alias(LabUnit.X103_UL, "thou/ul", "kx103/ul")
        alias(LabUnit.PER_UL, "cells/ul", "/mm3", "/cmm", "per/ul", "cell/mm3", "cells/mm3")
        alias(LabUnit.MMOL_L, "mmol/liter", "meq/l", "meq/liter", "meq", "mmol")
        alias(LabUnit.UMOL_L, "mcmol/l", "mcmol/liter", "umol/liter")
        alias(LabUnit.MG_PER_DL, "mg%", "mg/100ml")
        alias(LabUnit.MG_PER_L, "mg/liter")
        alias(LabUnit.NG_PER_ML, "ng/milliliter")
        alias(LabUnit.NG_PER_L, "ng/liter")
        alias(LabUnit.PG_PER_ML, "pg/milliliter")
        alias(LabUnit.UG_PER_L, "mcg/l")
        alias(LabUnit.UG_PER_ML, "ug/ml", "mcg/ml")
        alias(LabUnit.U_PER_L, "iu/l", "units/l", "ui/l")
        alias(LabUnit.UKAT_PER_L, "ukat/liter", "mckat/l")
        alias(LabUnit.SEC, "s", "seconds", "second", "sec.")
        alias(LabUnit.RATIO, "index")
        alias(LabUnit.MM_PER_HR, "mm/h", "mmhr", "mm/1hr", "mm/hour")
        alias(LabUnit.MMOL_PER_MOL, "mmol/mole")
        alias(LabUnit.MMHG, "mm hg", "torr")
    }
}
