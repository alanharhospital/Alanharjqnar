package com.example.domain.labs

/**
 * PR-004 — the analyte table.
 *
 * Every row is a claim about a printed line: *these labels name this field*, *these units are the ones
 * it arrives in*, *these are the bounds outside which a number is a mis-read rather than a result*.
 * The headless suite checks the claims that can be checked mechanically: each field's own unit must
 * convert to itself with scale 1.0, every conversion must survive a round trip inside tolerance, no
 * two analytes may claim the same label, and every plausibility window must sit strictly inside the
 * hard window.
 *
 * The windows are wide on purpose. A troponin of 40 000 ng/L is a real result in a real MI; a "Hb" of
 * 980 is an OCR artefact. The reader must survive the first and refuse the second.
 */
object LabAnalyteCatalog {

    /** Built once; the reader is called on the UI thread only to prepare, never to parse hot loops. */
    val ALL: List<LabAnalyte> = listOf(
        LabAnalyte(
            field = LabField.HB,
            labels = listOf("hb", "hgb", "hemoglobin", "haemoglobin", "هيموغلوبين", "خضاب"),
            units = mapOf(
                LabUnit.G_PER_DL to same(LabUnit.G_PER_DL),
                LabUnit.G_PER_L to convert(0.1, "g/L")
            ),
            hardMin = 1.0, hardMax = 25.0, typicalMin = 4.0, typicalMax = 20.0
        ),
        LabAnalyte(
            field = LabField.HEMATOCRIT,
            labels = listOf("hct", "hematocrit", "haematocrit", "pcv", "هيماتوكريت"),
            units = mapOf(
                LabUnit.PERCENT to same(LabUnit.PERCENT),
                // A fraction (0.42) is a legitimate L/L haematocrit; the window catches it.
                LabUnit.RATIO to convert(100.0, "L/L")
            ),
            hardMin = 5.0, hardMax = 75.0, typicalMin = 12.0, typicalMax = 65.0
        ),
        LabAnalyte(
            field = LabField.WBC,
            labels = listOf("wbc", "white blood cells", "white cell count", "leukocytes", "tlc", "كريات الدم البيضاء"),
            units = mapOf(
                LabUnit.X103_UL to same(LabUnit.X103_UL),
                // 10^9/L and 10^3/uL are the same number; "G/L" beside a count means 10^9/L.
                LabUnit.X109_L to same(LabUnit.X109_L),
                LabUnit.G_PER_L to same(LabUnit.X109_L),
                LabUnit.PER_UL to convert(0.001, "/µL")
            ),
            hardMin = 0.05, hardMax = 400.0, typicalMin = 0.3, typicalMax = 90.0
        ),
        LabAnalyte(
            field = LabField.PLATELETS,
            labels = listOf("plt", "platelets", "platelet count", "thrombocytes", "الصفائح الدموية", "صفائح"),
            units = mapOf(
                LabUnit.X103_UL to same(LabUnit.X103_UL),
                LabUnit.X109_L to same(LabUnit.X109_L),
                LabUnit.G_PER_L to same(LabUnit.X109_L),
                LabUnit.PER_UL to convert(0.001, "/µL")
            ),
            hardMin = 1.0, hardMax = 2000.0, typicalMin = 10.0, typicalMax = 900.0
        ),
        LabAnalyte(
            field = LabField.SODIUM,
            labels = listOf("na", "na+", "sodium", "الصوديوم", "صوديوم"),
            units = mapOf(LabUnit.MMOL_L to same(LabUnit.MMOL_L)),
            hardMin = 90.0, hardMax = 200.0, typicalMin = 110.0, typicalMax = 175.0
        ),
        LabAnalyte(
            field = LabField.POTASSIUM,
            labels = listOf("k", "k+", "potassium", "البوتاسيوم", "بوتاسيوم"),
            units = mapOf(LabUnit.MMOL_L to same(LabUnit.MMOL_L)),
            hardMin = 0.8, hardMax = 10.5, typicalMin = 1.8, typicalMax = 8.0
        ),
        LabAnalyte(
            field = LabField.CHLORIDE,
            labels = listOf("cl", "cl-", "chloride", "الكلوريد"),
            units = mapOf(LabUnit.MMOL_L to same(LabUnit.MMOL_L)),
            hardMin = 50.0, hardMax = 150.0, typicalMin = 75.0, typicalMax = 135.0
        ),
        LabAnalyte(
            field = LabField.CALCIUM_TOTAL,
            labels = listOf("ca", "ca2+", "calcium", "total calcium", "الكالسيوم", "كالسيوم"),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                LabUnit.MMOL_L to convert(4.008, "mmol/L")
            ),
            hardMin = 2.0, hardMax = 20.0, typicalMin = 5.0, typicalMax = 15.0,
            rejectIfContains = listOf("ionized", "ionised", "free", "متأين")
        ),
        LabAnalyte(
            field = LabField.CALCIUM_IONIZED,
            labels = listOf(
                "ica", "ica2+", "ionized calcium", "ionised calcium", "free calcium",
                "ca++", "ca2++", "الكالسيوم المتأين"
            ),
            units = mapOf(
                LabUnit.MMOL_L to same(LabUnit.MMOL_L),
                LabUnit.MG_PER_DL to convert(0.2495, "mg/dL")
            ),
            hardMin = 0.2, hardMax = 3.0, typicalMin = 0.6, typicalMax = 1.8
        ),
        LabAnalyte(
            field = LabField.MAGNESIUM,
            labels = listOf("mg2+", "magnesium", "المغنيسيوم", "مغنيسيوم"),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                LabUnit.MMOL_L to convert(2.43, "mmol/L")
            ),
            hardMin = 0.4, hardMax = 12.0, typicalMin = 1.0, typicalMax = 6.0
        ),
        LabAnalyte(
            field = LabField.PHOSPHATE,
            labels = listOf("po4", "phosphate", "phosphorus", "phos", "الفوسفات", "فوسفات"),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                LabUnit.MMOL_L to convert(3.097, "mmol/L")
            ),
            hardMin = 0.3, hardMax = 25.0, typicalMin = 1.0, typicalMax = 12.0
        ),
        LabAnalyte(
            field = LabField.CREATININE,
            labels = listOf("creatinine", "crea", "cr", "scr", "الكرياتينين", "كرياتينين"),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                // 1 mg/dL = 88.4 µmol/L.
                LabUnit.UMOL_L to convert(1.0 / 88.4, "µmol/L")
            ),
            hardMin = 0.1, hardMax = 20.0, typicalMin = 0.25, typicalMax = 12.0,
            rejectIfContains = listOf("clearance", "ratio", "/creat")
        ),
        LabAnalyte(
            field = LabField.BUN,
            labels = listOf("bun", "urea nitrogen", "urea", "اليوريا", "يوريا"),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                // mmol/L of *urea* -> mg/dL of BUN: 1 mmol/L urea = 2.8 mg/dL BUN.
                LabUnit.MMOL_L to convert(2.8, "mmol/L urea")
            ),
            // Urea is a different molecule from BUN, and the conversion is 2.14, not 1.
            alternateUnits = mapOf(
                "urea" to mapOf(
                    LabUnit.MG_PER_DL to convert(1.0 / 2.14, "mg/dL urea"),
                    LabUnit.MMOL_L to convert(2.8, "mmol/L urea")
                ),
                "اليوريا" to mapOf(
                    LabUnit.MG_PER_DL to convert(1.0 / 2.14, "mg/dL urea"),
                    LabUnit.MMOL_L to convert(2.8, "mmol/L urea")
                ),
                "يوريا" to mapOf(
                    LabUnit.MG_PER_DL to convert(1.0 / 2.14, "mg/dL urea"),
                    LabUnit.MMOL_L to convert(2.8, "mmol/L urea")
                )
            ),
            hardMin = 1.0, hardMax = 300.0, typicalMin = 5.0, typicalMax = 150.0
        ),
        LabAnalyte(
            field = LabField.ALT,
            labels = listOf("alt", "sgpt", "alanine aminotransferase", "alanine transaminase", "إنزيم alt"),
            units = mapOf(
                LabUnit.U_PER_L to same(LabUnit.U_PER_L),
                LabUnit.UKAT_PER_L to convert(60.0, "µkat/L")
            ),
            hardMin = 1.0, hardMax = 20000.0, typicalMin = 3.0, typicalMax = 8000.0
        ),
        LabAnalyte(
            field = LabField.AST,
            labels = listOf("ast", "sgot", "aspartate aminotransferase", "aspartate transaminase", "إنزيم ast"),
            units = mapOf(
                LabUnit.U_PER_L to same(LabUnit.U_PER_L),
                LabUnit.UKAT_PER_L to convert(60.0, "µkat/L")
            ),
            hardMin = 1.0, hardMax = 30000.0, typicalMin = 3.0, typicalMax = 10000.0
        ),
        LabAnalyte(
            field = LabField.ALP,
            labels = listOf("alp", "alk phos", "alkaline phosphatase", "الفوسفاتاز القلوية"),
            units = mapOf(
                LabUnit.U_PER_L to same(LabUnit.U_PER_L),
                LabUnit.UKAT_PER_L to convert(60.0, "µkat/L")
            ),
            hardMin = 5.0, hardMax = 5000.0, typicalMin = 20.0, typicalMax = 2000.0
        ),
        LabAnalyte(
            field = LabField.BILIRUBIN_TOTAL,
            labels = listOf(
                "total bilirubin", "bilirubin total", "bilirubin", "t bilirubin", "tbili",
                "البيليروبين الكلي", "بيليروبين"
            ),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                // 1 mg/dL = 17.1 µmol/L.
                LabUnit.UMOL_L to convert(1.0 / 17.1, "µmol/L")
            ),
            hardMin = 0.05, hardMax = 60.0, typicalMin = 0.1, typicalMax = 35.0,
            rejectIfContains = listOf("direct", "conjugated", "indirect", "unconjugated", "مباشر")
        ),
        LabAnalyte(
            field = LabField.ALBUMIN,
            labels = listOf("albumin", "alb", "الألبومين"),
            units = mapOf(
                LabUnit.G_PER_DL to same(LabUnit.G_PER_DL),
                LabUnit.G_PER_L to convert(0.1, "g/L")
            ),
            hardMin = 0.5, hardMax = 7.0, typicalMin = 1.2, typicalMax = 5.8,
            rejectIfContains = listOf("ratio", "/creat", "urine", "microalbumin")
        ),
        LabAnalyte(
            field = LabField.CRP,
            labels = listOf("crp", "c reactive protein", "c-reactive protein", "hs-crp", "hs crp", "بروتين سي التفاعلي"),
            units = mapOf(
                LabUnit.MG_PER_L to same(LabUnit.MG_PER_L),
                LabUnit.MG_PER_DL to convert(10.0, "mg/dL")
            ),
            hardMin = 0.1, hardMax = 900.0, typicalMin = 0.5, typicalMax = 600.0
        ),
        LabAnalyte(
            field = LabField.PROCALCITONIN,
            labels = listOf("procalcitonin", "pct", "البروكالسيتونين"),
            units = mapOf(LabUnit.NG_PER_ML to same(LabUnit.NG_PER_ML)),
            hardMin = 0.01, hardMax = 1200.0, typicalMin = 0.02, typicalMax = 500.0,
            requiresUnit = true
        ),
        LabAnalyte(
            field = LabField.ESR,
            labels = listOf("esr", "sed rate", "sedimentation", "سرعة الترسيب"),
            units = mapOf(LabUnit.MM_PER_HR to same(LabUnit.MM_PER_HR)),
            hardMin = 1.0, hardMax = 160.0, typicalMin = 2.0, typicalMax = 140.0
        ),
        LabAnalyte(
            field = LabField.FERRITIN,
            labels = listOf("ferritin", "الفيريتين"),
            units = mapOf(
                LabUnit.NG_PER_ML to same(LabUnit.NG_PER_ML),
                // 1 ng/mL = 1 µg/L.
                LabUnit.UG_PER_L to same(LabUnit.UG_PER_L)
            ),
            hardMin = 0.2, hardMax = 60000.0, typicalMin = 1.0, typicalMax = 40000.0
        ),
        LabAnalyte(
            field = LabField.PT,
            labels = listOf("pt", "prothrombin time", "prothrombin", "زمن البروثرومبين"),
            units = mapOf(LabUnit.SEC to same(LabUnit.SEC)),
            hardMin = 5.0, hardMax = 200.0, typicalMin = 8.0, typicalMax = 140.0,
            rejectIfContains = listOf("aptt", "ptt", "inr")
        ),
        LabAnalyte(
            field = LabField.INR,
            labels = listOf("inr", "international normalized ratio", "international normalised ratio", "نسبة inr"),
            units = mapOf(LabUnit.RATIO to same(LabUnit.RATIO)),
            hardMin = 0.5, hardMax = 20.0, typicalMin = 0.7, typicalMax = 12.0
        ),
        LabAnalyte(
            field = LabField.APTT,
            labels = listOf("aptt", "ptt", "activated partial thromboplastin time", "زمن الثرومبوبلاستين"),
            units = mapOf(LabUnit.SEC to same(LabUnit.SEC)),
            hardMin = 8.0, hardMax = 300.0, typicalMin = 15.0, typicalMax = 200.0
        ),
        LabAnalyte(
            field = LabField.D_DIMER,
            labels = listOf("d-dimer", "d dimer", "ddimer", "دي-دايمر"),
            units = mapOf(
                LabUnit.MG_PER_L to same(LabUnit.MG_PER_L),
                // 1 µg/mL FEU = 1 mg/L FEU; 1 ng/mL FEU = 0.001 mg/L FEU.
                LabUnit.UG_PER_ML to convert(1.0, "µg/mL FEU"),
                LabUnit.NG_PER_ML to convert(0.001, "ng/mL FEU")
            ),
            hardMin = 0.05, hardMax = 200.0, typicalMin = 0.1, typicalMax = 120.0
        ),
        LabAnalyte(
            field = LabField.TROPONIN,
            labels = listOf("troponin", "trop", "hs-trop", "hs troponin", "troponin i", "troponin t", "التروبونين"),
            units = mapOf(
                LabUnit.NG_PER_L to same(LabUnit.NG_PER_L),
                LabUnit.NG_PER_ML to convert(1000.0, "ng/mL"),
                LabUnit.UG_PER_L to convert(1000.0, "µg/L")
            ),
            hardMin = 0.5, hardMax = 200000.0, typicalMin = 1.0, typicalMax = 100000.0
        ),
        LabAnalyte(
            field = LabField.BNP,
            labels = listOf("bnp", "nt-probnp", "nt probnp", "pro-bnp", "الببتيد الدماغي"),
            units = mapOf(
                LabUnit.PG_PER_ML to same(LabUnit.PG_PER_ML),
                // 1 ng/L = 1 pg/mL.
                LabUnit.NG_PER_L to same(LabUnit.NG_PER_L)
            ),
            hardMin = 1.0, hardMax = 200000.0, typicalMin = 5.0, typicalMax = 120000.0
        ),
        LabAnalyte(
            field = LabField.GLUCOSE,
            labels = listOf(
                "glucose", "blood glucose", "fasting glucose", "fbs", "rbs", "glu", "fbg", "sugar",
                "الجلوكوز", "سكر الدم", "سكر"
            ),
            units = mapOf(
                LabUnit.MG_PER_DL to same(LabUnit.MG_PER_DL),
                // 1 mmol/L = 18.0182 mg/dL.
                LabUnit.MMOL_L to convert(18.0182, "mmol/L")
            ),
            hardMin = 5.0, hardMax = 1800.0, typicalMin = 15.0, typicalMax = 1200.0,
            rejectIfContains = listOf("urine", "csf", "ratio", "بالبول")
        ),
        LabAnalyte(
            field = LabField.HBA1C,
            labels = listOf("hba1c", "a1c", "glycated hemoglobin", "glycosylated hemoglobin", "الهيموغلوبين السكري"),
            units = mapOf(
                LabUnit.PERCENT to same(LabUnit.PERCENT),
                // NGSP % = 0.09148 * IFCC(mmol/mol) + 2.152.
                LabUnit.MMOL_PER_MOL to UnitConversion(0.09148, 2.152, "mmol/mol (IFCC)")
            ),
            hardMin = 2.0, hardMax = 22.0, typicalMin = 3.5, typicalMax = 19.0
        ),
        LabAnalyte(
            field = LabField.PH,
            labels = listOf("ph", "ph arterial", "arterial ph", "الأس الهيدروجيني"),
            units = mapOf(LabUnit.RATIO to same(LabUnit.RATIO)),
            hardMin = 6.5, hardMax = 8.0, typicalMin = 6.85, typicalMax = 7.75,
            rejectIfContains = listOf("urine", "urinary", "بالبول")
        ),
        LabAnalyte(
            field = LabField.PACO2,
            labels = listOf("paco2", "pco2", "pa co2", "partial pressure co2", "ضغط ثاني أكسيد الكربون"),
            units = mapOf(LabUnit.MMHG to same(LabUnit.MMHG)),
            hardMin = 5.0, hardMax = 200.0, typicalMin = 10.0, typicalMax = 140.0,
            rejectIfContains = listOf("etco2", "venous", "بالوريد")
        ),
        LabAnalyte(
            field = LabField.PAO2,
            labels = listOf("pao2", "po2", "pa o2", "partial pressure o2", "ضغط الأكسجين"),
            units = mapOf(LabUnit.MMHG to same(LabUnit.MMHG)),
            hardMin = 10.0, hardMax = 700.0, typicalMin = 25.0, typicalMax = 550.0,
            rejectIfContains = listOf("sao2", "saturation", "venous", "تشبع")
        ),
        LabAnalyte(
            field = LabField.HCO3,
            labels = listOf("hco3", "hco3-", "bicarbonate", "bicarb", "البيكربونات", "بيكربونات"),
            units = mapOf(LabUnit.MMOL_L to same(LabUnit.MMOL_L)),
            hardMin = 2.0, hardMax = 60.0, typicalMin = 5.0, typicalMax = 45.0
        ),
        LabAnalyte(
            field = LabField.LACTATE,
            labels = listOf("lactate", "lactic acid", "اللاكتات", "لاكتات"),
            units = mapOf(
                LabUnit.MMOL_L to same(LabUnit.MMOL_L),
                LabUnit.MG_PER_DL to convert(0.111, "mg/dL")
            ),
            hardMin = 0.2, hardMax = 40.0, typicalMin = 0.4, typicalMax = 30.0
        ),
        LabAnalyte(
            field = LabField.SAO2,
            labels = listOf("sao2", "o2 saturation", "oxygen saturation", "sat o2", "تشبع الأكسجين"),
            units = mapOf(LabUnit.PERCENT to same(LabUnit.PERCENT)),
            hardMin = 20.0, hardMax = 100.0, typicalMin = 40.0, typicalMax = 100.0,
            // Fractional saturations (0.94) are a legit printout, but a fraction is indistinguishable
            // from a mis-read integer here; they are not proposed rather than proposed as 0.94 %.
            rejectIfContains = listOf("p50", "venous")
        )
    )

    /** Analyte for a field, or `null` when the catalog does not cover it. */
    fun forField(field: LabField): LabAnalyte? = ALL.firstOrNull { it.field == field }

    /** Every label in the catalog, longest first — the reader matches in this order. */
    val labelsByLength: List<Pair<String, LabAnalyte>> =
        ALL.flatMap { analyte -> analyte.labels.map { it to analyte } }
            .sortedByDescending { it.first.length }

    private fun same(unit: LabUnit): UnitConversion = UnitConversion(1.0, 0.0, unit.symbol)

    private fun convert(scale: Double, from: String): UnitConversion = UnitConversion(scale, 0.0, from)
}
