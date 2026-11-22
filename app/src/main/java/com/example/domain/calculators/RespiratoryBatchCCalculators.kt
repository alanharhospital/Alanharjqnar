package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.FIO2_FRACTION_OPEN
import com.example.domain.calculators.UnitConverters.LUMEN_FRACTION_UNIT
import com.example.domain.calculators.UnitConverters.L_PER_MIN_UNIT
import com.example.domain.calculators.UnitConverters.MM_UNIT
import com.example.domain.calculators.UnitConverters.OXYGEN_CONTENT_MLDL
import com.example.domain.calculators.UnitConverters.PERCENT_UNIT
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.YEARS_UNIT
import com.example.domain.calculators.UnitConverters.formatDecimalTrimmed
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.formatValueForDisplay
import com.example.domain.calculators.UnitConverters.readRequired

internal object RespiratoryBatchCCalculators {

    val definitions: List<CalculatorDefinition> = listOf(
        // 50. Oxygen Consumption (VO2) via Fick Principle
        CalculatorDefinition(
            id = "vo2_fick",
            number = 50,
            abbreviation = "VO2",
            nameEn = "Oxygen Consumption (VO2, Fick Relation)",
            nameAr = "استهلاك الأكسجين (VO2 - علاقة فيك)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates whole-body oxygen consumption (VO2) from cardiac output and the arterial-to-mixed-venous oxygen content difference.",
            purposeAr = "حساب استهلاك الأكسجين الكلي (VO2) من النتاج القلبي والفرق بين محتوى الأكسجين الشرياني والوريدي المختلط.",
            formulaEn = "VO2 (mL/min) = CO (L/min) * (CaO2 - CvO2 [mL/dL]) * 10",
            formulaAr = "VO2 (مل/د) = CO (لتر/د) × (CaO2 - CvO2 [مل/ديسيلتر]) × 10",
            workedExampleEn = "CO = 5 L/min, CaO2 = 20 mL/dL, CvO2 = 15 mL/dL -> 5 * 5 * 10 = 250.0 mL/min.",
            workedExampleAr = "CO = 5 لتر/د، CaO2 = 20، CvO2 = 15 -> 250.0 مل/د.",
            limitationsEn = "Fick principle relation; assumes steady-state oxygen exchange with CaO2 >= CvO2 >= 0, and factor 10 converts mL/dL to mL/L.",
            limitationsAr = "علاقة مبدأ فيك؛ تفترض حالة توازن مستقر مع CaO2 >= CvO2 >= 0، والمعامل 10 يحوّل مليلتر/ديسيلتر إلى مليلتر/لتر.",
            primaryReference = "Fick A; West JB, Respiratory Physiology: The Essentials.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("co", "Cardiac Output (CO)", "النتاج القلبي (CO)", unitSpec = L_PER_MIN_UNIT, minConventional = 0.0, maxConventional = 40.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("cao2", "Arterial Oxygen Content (CaO2)", "محتوى الأكسجين الشرياني (CaO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 40.0, allowEqualityAtMin = true),
                CalculatorInputFieldSpec("cvo2", "Mixed Venous Oxygen Content (CvO2)", "محتوى الأكسجين الوريدي المختلط (CvO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 40.0, allowEqualityAtMin = true)
            )
        ),

        // 51. Oxygen Extraction Ratio (O2ER)
        CalculatorDefinition(
            id = "o2_extraction_ratio",
            number = 51,
            abbreviation = "O2ER",
            nameEn = "Oxygen Extraction Ratio (O2ER)",
            nameAr = "نسبة استخلاص الأكسجين (O2ER)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates the percentage of arterial oxygen content extracted across the systemic circulation.",
            purposeAr = "حساب نسبة الأكسجين المستخلص في الدوران الجهازي مقارنةً بمحتوى الأكسجين الشرياني.",
            formulaEn = "O2ER (%) = ((CaO2 - CvO2) / CaO2) * 100",
            formulaAr = "O2ER (%) = ((CaO2 - CvO2) ÷ CaO2) × 100",
            workedExampleEn = "CaO2 = 20 mL/dL, CvO2 = 15 mL/dL -> ((20 - 15) / 20) * 100 = 25.0 %.",
            workedExampleAr = "CaO2 = 20، CvO2 = 15 -> 25.0%.",
            limitationsEn = "Assumes matched arterial and true mixed-venous samples with CaO2 > 0 and 0 <= CvO2 <= CaO2.",
            limitationsAr = "يفترض عينتين متزامنتين شريانية ووريدية مختلطة حقيقية مع CaO2 > 0 و 0 <= CvO2 <= CaO2.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials; Lumb AB, Nunn's Applied Respiratory Physiology.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cao2", "Arterial Oxygen Content (CaO2)", "محتوى الأكسجين الشرياني (CaO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 40.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("cvo2", "Mixed Venous Oxygen Content (CvO2)", "محتوى الأكسجين الوريدي المختلط (CvO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 40.0, allowEqualityAtMin = true)
            )
        ),

        // 52. Air-to-Oxygen Entrainment Ratio & Total Flow
        CalculatorDefinition(
            id = "o2_air_entrainment_ratio",
            number = 52,
            abbreviation = "Air:O2",
            nameEn = "Air-to-Oxygen Entrainment Ratio & Total Flow",
            nameAr = "نسبة سحب الهواء إلى الأكسجين والتدفق الكلي",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Calculates the arithmetic air-to-oxygen entrainment ratio and total delivered gas flow from entered FiO2 (%) and source oxygen flow.",
            purposeAr = "حساب نسبة سحب الهواء المحيط إلى الأكسجين والتدفق الكلي الناتج من FiO2 (%) وتدفق الأكسجين المدخلين.",
            formulaEn = "Air:O2 ratio = (100 - FiO2%) / (FiO2% - 21); Total flow = O2_flow * (1 + ratio)",
            formulaAr = "نسبة الهواء إلى الأكسجين = (100 - FiO2%) ÷ (FiO2% - 21)؛ التدفق الكلي = تدفق O2 × (1 + النسبة)",
            workedExampleEn = "FiO2 = 40 %, O2 flow = 6 L/min -> ratio 3.16 : 1 (60/19), total flow = 24.9 L/min.",
            workedExampleAr = "FiO2 = 40%، تدفق O2 = 6 لتر/د -> النسبة 3.16 : 1، التدفق الكلي 24.9 لتر/د.",
            limitationsEn = "Assumes complete mixing of 100 % oxygen and room air at 21 % without downstream backpressure.",
            limitationsAr = "يفترض مزجاً تاماً بين أكسجين 100% وهواء الغرفة 21% دون مقاومة راجعة.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "fio2_pct",
                    labelEn = "Delivered Oxygen Percentage (FiO2 %, 21 < x <= 100)",
                    labelAr = "نسبة الأكسجين المئوية (FiO2%، 21 < x <= 100)",
                    unitSpec = PERCENT_UNIT,
                    minConventional = 21.0,
                    maxConventional = 100.0,
                    allowEqualityAtMin = false,
                    allowEqualityAtMax = true
                ),
                CalculatorInputFieldSpec(
                    id = "o2_flow",
                    labelEn = "Source Oxygen Flow (L/min)",
                    labelAr = "تدفق مصدر الأكسجين (لتر/د)",
                    unitSpec = L_PER_MIN_UNIT,
                    minConventional = 0.0,
                    maxConventional = 120.0,
                    allowEqualityAtMin = false
                )
            )
        ),

        // 53. Gas Partial Pressure from a Dry Gas Fraction
        CalculatorDefinition(
            id = "dry_gas_partial_pressure",
            number = 53,
            abbreviation = "PGas",
            nameEn = "Gas partial pressure from a dry gas fraction",
            nameAr = "الضغط الجزئي لغاز من كسره الجاف",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates wet-gas partial pressure from an explicitly entered dry gas fraction, barometric pressure, and water vapor pressure.",
            purposeAr = "حساب الضغط الجزئي للغاز من الكسر الجاف المدخل والضغط الجوي وضغط بخار الماء.",
            formulaEn = "PGas = F_dry * (Pb - PH2O); F_dry entered as decimal fraction (0 < F <= 1, matching #43)",
            formulaAr = "PGas = F_dry × (Pb - PH2O)؛ وتُدخل F_dry ككسر عشري (0 < F <= 1)",
            workedExampleEn = "F_dry = 0.21, Pb = 760 mmHg, PH2O = 47 mmHg -> 0.21 * 713 = 149.73 mmHg.",
            workedExampleAr = "F_dry = 0.21، Pb = 760، PH2O = 47 -> 149.73 mmHg.",
            limitationsEn = "Assumes gas is saturated with water vapor at the entered PH2O; F_dry uses decimal fraction convention (0 < F <= 1).",
            limitationsAr = "يفترض إشباع الغاز ببخار الماء عند قيمة PH2O المدخلة؛ وتُدخل F_dry ككسر عشري.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials (Dalton's law partial pressure).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("f_dry", "Dry Gas Fraction (F_dry, e.g. 0.21 = 21%)", "كسر الغاز الجاف (F_dry، مثل 0.21 = 21%)", unitSpec = FIO2_FRACTION_OPEN, minConventional = 0.0, maxConventional = 1.0, allowEqualityAtMin = false, allowEqualityAtMax = true),
                CalculatorInputFieldSpec("pb", "Barometric Pressure (Pb)", "الضغط الجوي (Pb)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 2000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("ph2o", "Water Vapor Pressure (PH2O)", "ضغط بخار الماء (PH2O)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 500.0, allowEqualityAtMin = true)
            )
        ),

        // 54. PaCO2 to Dissolved CO2 (Carbonic Acid Equivalent)
        CalculatorDefinition(
            id = "pco2_to_dissolved_co2",
            number = 54,
            abbreviation = "dCO2",
            nameEn = "PaCO2 to Dissolved CO2 (Carbonic Acid Equivalent)",
            nameAr = "تحويل PaCO2 إلى CO2 المذاب (مكافئ حمض الكربونيك)",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = null,
            purposeEn = "Converts arterial or partial PCO2 into dissolved CO2 (carbonic acid equivalent) concentration in mmol/L.",
            purposeAr = "تحويل ضغط ثاني أكسيد الكربون PCO2 إلى تركيز CO2 المذاب (مكافئ حمض الكربونيك) بوحدة مليمول/لتر.",
            formulaEn = "Dissolved CO2 (mmol/L) = 0.03 * PCO2 (mmHg)",
            formulaAr = "CO2 المذاب (مليمول/لتر) = 0.03 × PCO2 (mmHg)",
            workedExampleEn = "PCO2 = 40 mmHg -> 0.03 * 40 = 1.2 mmol/L.",
            workedExampleAr = "PCO2 = 40 mmHg -> 1.2 مليمول/لتر.",
            limitationsEn = "Assumes plasma CO2 solubility coefficient of 0.03 mmol/L per mmHg at 37 C.",
            limitationsAr = "يفترض معامل ذوبانية CO2 في البلازما 0.03 مليمول/لتر لكل mmHg عند 37 درجة مئوية.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pco2", "Partial Pressure of CO2 (PCO2)", "الضغط الجزئي PCO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 300.0, allowEqualityAtMin = false)
            )
        ),

        // 55. Intrapulmonary Shunt Fraction (Qs/Qt)
        CalculatorDefinition(
            id = "shunt_fraction",
            number = 55,
            abbreviation = "Qs/Qt",
            nameEn = "Physiologic Shunt Fraction (Qs/Qt)",
            nameAr = "كسر التحويلة الرئوية (Qs/Qt)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates physiologic shunt fraction from end-capillary, arterial, and mixed-venous oxygen contents.",
            purposeAr = "حساب كسر التحويلة الرئوية من محتوى الأكسجين الشعيري النهائي والشرياني والوريدي المختلط.",
            formulaEn = "Qs/Qt = (CcO2 - CaO2) / (CcO2 - CvO2)",
            formulaAr = "Qs/Qt = (CcO2 - CaO2) ÷ (CcO2 - CvO2)",
            workedExampleEn = "CcO2 = 20.4, CaO2 = 19.4, CvO2 = 15.4 mL/dL -> 1.0 / 5.0 = 0.200 (20.0 %).",
            workedExampleAr = "CcO2 = 20.4، CaO2 = 19.4، CvO2 = 15.4 -> 0.200 (20.0%).",
            limitationsEn = "Assumes all three oxygen contents share identical units and sampling time point; rejects results outside 0..1 without clamping.",
            limitationsAr = "يفترض توحيد الوحدة والزمن للعينات الثلاث، ويرفض أي نتيجة خارج [0, 1] دون تعديل قسري.",
            primaryReference = "Berggren SM; West JB, Respiratory Physiology: The Essentials.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cco2", "End-Capillary Oxygen Content (CcO2)", "محتوى الأكسجين الشعيري النهائي (CcO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 45.0, allowEqualityAtMin = true),
                CalculatorInputFieldSpec("cao2", "Arterial Oxygen Content (CaO2)", "محتوى الأكسجين الشرياني (CaO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 45.0, allowEqualityAtMin = true),
                CalculatorInputFieldSpec("cvo2", "Mixed Venous Oxygen Content (CvO2)", "محتوى الأكسجين الوريدي المختلط (CvO2)", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.0, maxConventional = 45.0, allowEqualityAtMin = true)
            )
        ),

        // 56. Calculated Tube Internal Diameter from a Stated Age Relation
        CalculatorDefinition(
            id = "pediatric_ett_internal_diameter",
            number = 56,
            abbreviation = "ETT ID",
            nameEn = "Calculated tube internal diameter from a stated age relation",
            nameAr = "القطر الداخلي المحسوب للأنبوب من علاقة العمر المذكورة",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Calculates an approximate arithmetic tube internal diameter value from age for uncuffed or cuffed airway equations.",
            purposeAr = "حساب قيمة تقريبية للقطر الداخلي للأنبوب من العمر وفق معادلتي الأنبوب ببالون وبدون بالون.",
            formulaEn = "Uncuffed: ID_mm = (age / 4) + 4; Cuffed: ID_mm = (age / 4) + 3.5 (valid for 2 <= age <= 12 years)",
            formulaAr = "بدون بالون: القطر (مم) = (العمر ÷ 4) + 4؛ ببالون: القطر (مم) = (العمر ÷ 4) + 3.5 (النطاق 2 إلى 12 سنة)",
            workedExampleEn = "Age = 8 years -> Uncuffed = 6.0 mm; Cuffed = 5.5 mm.",
            workedExampleAr = "العمر 8 سنوات -> بدون بالون 6.0 مم؛ ببالون 5.5 مم.",
            limitationsEn = "Approximate relation, not an instruction for an individual patient; verification is the practitioner's responsibility. Stated range: 2 <= age <= 12 years.",
            limitationsAr = "علاقة تقريبية وليست تعليمة لمريض بعينه؛ ويقع التحقق على عاتق الممارس الصحي. النطاق المذكور: 2 إلى 12 سنة.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            customResultLabelEn = "Approximate relation, not an instruction for an individual patient",
            customResultLabelAr = "علاقة تقريبية، وليست تعليمة لمريض بعينه",
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "age",
                    labelEn = "Age (years, 2 to 12)",
                    labelAr = "العمر (بالسنوات، من 2 إلى 12)",
                    unitSpec = YEARS_UNIT,
                    minConventional = 2.0,
                    maxConventional = 12.0,
                    allowEqualityAtMin = true,
                    allowEqualityAtMax = true
                ),
                CalculatorInputFieldSpec(
                    id = "tube_type",
                    labelEn = "Tube Variant (Select Uncuffed or Cuffed)",
                    labelAr = "نوع الأنبوب (اختر بدون بالون أو ببالون)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("UNCUFFED", "Uncuffed: (age / 4) + 4", "بدون بالون: (العمر ÷ 4) + 4"),
                        ChoiceOption("CUFFED", "Cuffed: (age / 4) + 3.5", "ببالون: (العمر ÷ 4) + 3.5")
                    ),
                    defaultValue = ""
                )
            )
        ),

        // 57. Suction Catheter Outer Diameter & French Size
        CalculatorDefinition(
            id = "suction_catheter_outer_diameter",
            number = 57,
            abbreviation = "Catheter OD",
            nameEn = "Suction Catheter Outer Diameter & French Relation",
            nameAr = "القطر الخارجي لقثطرة الشفط ومقياس فرنش (Fr)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Calculates arithmetic outer diameter in millimeters and equivalent French gauge from ETT internal diameter and lumen fraction.",
            purposeAr = "حساب القطر الخارجي بالمليمتر ومقياس فرنش المكافئ من القطر الداخلي للأنبوب وكسر اللمعة المدخلين.",
            formulaEn = "OD_mm = fraction * ETT_ID_mm; French = OD_mm * 3 (stated ETT ID range: 2 to 10 mm)",
            formulaAr = "القطر الخارجي (مم) = الكسر × القطر الداخلي للأنبوب (مم)؛ فرنش = القطر الخارجي × 3 (النطاق: 2 إلى 10 مم)",
            workedExampleEn = "ETT ID = 7.0 mm, fraction = 0.5 -> OD = 3.5 mm, 10.5 Fr.",
            workedExampleAr = "القطر الداخلي 7.0 مم، الكسر 0.5 -> القطر الخارجي 3.5 مم، 10.5 Fr.",
            limitationsEn = "Approximate relation, not an instruction for an individual patient; verification is the practitioner's responsibility. Assumes 1 Fr = 1/3 mm within 2 <= ETT ID <= 10 mm and 0 < fraction <= 1.",
            limitationsAr = "علاقة تقريبية وليست تعليمة لمريض بعينه؛ ويقع التحقق على عاتق الممارس الصحي. يفترض 1 Fr = 1/3 مم ضمن النطاق 2..10 مم.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            customResultLabelEn = "Approximate relation, not an instruction for an individual patient",
            customResultLabelAr = "علاقة تقريبية، وليست تعليمة لمريض بعينه",
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "ett_id_mm",
                    labelEn = "ETT Internal Diameter (mm, 2 to 10)",
                    labelAr = "القطر الداخلي للأنبوب الرغامي (مم، 2 إلى 10)",
                    unitSpec = MM_UNIT,
                    minConventional = 2.0,
                    maxConventional = 10.0,
                    allowEqualityAtMin = true,
                    allowEqualityAtMax = true
                ),
                CalculatorInputFieldSpec(
                    id = "lumen_fraction",
                    labelEn = "Fraction of Tube Lumen (0 < f <= 1)",
                    labelAr = "كسر لمعة الأنبوب (0 < f <= 1)",
                    unitSpec = LUMEN_FRACTION_UNIT,
                    minConventional = 0.0,
                    maxConventional = 1.0,
                    allowEqualityAtMin = false,
                    allowEqualityAtMax = true
                )
            )
        )
    )

    fun evaluate(
        id: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem
    ): CalculatorEvaluation? {
        val def = definitions.firstOrNull { it.id == id } ?: return null
        val fieldMap = def.inputs.associateBy { it.id }
        val errorsEn = mutableListOf<String>()
        val errorsAr = mutableListOf<String>()

        fun req(key: String): Double? = readRequired(inputs, fieldMap.getValue(key), unitSystem, errorsEn, errorsAr)

        return when (id) {
            "vo2_fick" -> {
                val co = req("co")
                val cao2 = req("cao2")
                val cvo2 = req("cvo2")
                if (errorsEn.isNotEmpty() || co == null || cao2 == null || cvo2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (cvo2 > cao2) {
                    return CalculatorEvaluation.ValidationError(
                        "CvO2 cannot exceed CaO2 (negative oxygen consumption rejected).",
                        "لا يمكن أن يتجاوز CvO2 قيمة CaO2 (يُرفض الاستهلاك السالب)."
                    )
                }
                val avDiff = cao2 - cvo2
                val vo2 = co * avDiff * 10.0
                if (vo2 < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated VO2 cannot be negative.",
                        "لا يمكن أن يكون استهلاك الأكسجين المحسوب سالباً."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(vo2, 1),
                        primaryUnit = "mL/min",
                        secondaryValueFormatted = formatNumber(avDiff, 2),
                        secondaryUnit = "mL/dL (CaO2 - CvO2)",
                        breakdownEn = listOf(
                            "C(a-v)O2 = ${formatNumber(cao2, 2)} - ${formatNumber(cvo2, 2)} = ${formatNumber(avDiff, 2)} mL/dL",
                            "VO2 = ${formatNumber(co, 2)} L/min * ${formatNumber(avDiff, 2)} mL/dL * 10 = ${formatNumber(vo2, 1)} mL/min",
                            "Assumption: Fick principle; the factor 10 converts mL/dL to mL/L."
                        ),
                        breakdownAr = listOf(
                            "الفرق الشرياني الوريدي = ${formatNumber(avDiff, 2)} mL/dL",
                            "VO2 = ${formatNumber(vo2, 1)} مل/د",
                            "الافتراض: مبدأ فيك، والمعامل 10 يحوّل من mL/dL إلى mL/L."
                        ),
                        interpretationEn = "Calculated arithmetic Fick oxygen consumption (VO2).",
                        interpretationAr = "القيمة المحسوبة لاستهلاك الأكسجين وفق مبدأ فيك."
                    )
                )
            }

            "o2_extraction_ratio" -> {
                val cao2 = req("cao2")
                val cvo2 = req("cvo2")
                if (errorsEn.isNotEmpty() || cao2 == null || cvo2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (cvo2 > cao2) {
                    return CalculatorEvaluation.ValidationError(
                        "CvO2 cannot exceed CaO2 (negative extraction ratio rejected).",
                        "لا يمكن أن يتجاوز CvO2 قيمة CaO2 (تُرفض نسبة الاستخلاص السالبة)."
                    )
                }
                val fraction = (cao2 - cvo2) / cao2
                if (fraction < 0.0 || fraction > 1.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated O2ER fraction must stay within [0, 1].",
                        "يجب أن يقع كسر استخلاص الأكسجين ضمن النطاق [0, 1]."
                    )
                }
                val pct = fraction * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "%",
                        secondaryValueFormatted = formatNumber(fraction, 3),
                        secondaryUnit = "fraction",
                        breakdownEn = listOf(
                            "O2ER = (${formatNumber(cao2 - cvo2, 2)} / ${formatNumber(cao2, 2)}) * 100 = ${formatNumber(pct, 1)} %",
                            "Assumption: Arterial and mixed-venous oxygen contents measured in matched mL/dL units at the same time point."
                        ),
                        breakdownAr = listOf(
                            "O2ER = (${formatNumber(cao2 - cvo2, 2)} ÷ ${formatNumber(cao2, 2)}) × 100 = ${formatNumber(pct, 1)}%",
                            "الافتراض: قياس المحتوى الشرياني والوريدي المختلط بوحدة mL/dL في التوقيت نفسه."
                        ),
                        interpretationEn = "Calculated arithmetic oxygen extraction ratio (O2ER).",
                        interpretationAr = "نسبة استخلاص الأكسجين المحسوبة (O2ER)."
                    )
                )
            }

            "o2_air_entrainment_ratio" -> {
                val fio2Pct = req("fio2_pct")
                val o2Flow = req("o2_flow")
                if (errorsEn.isNotEmpty() || fio2Pct == null || o2Flow == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val denom = fio2Pct - 21.0
                if (denom <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "FiO2% must be strictly greater than 21 % to avoid division by zero.",
                        "يجب أن تكون FiO2% أكبر تماماً من 21% لتفادي القسمة على صفر."
                    )
                }
                val ratio = (100.0 - fio2Pct) / denom
                if (ratio < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated entrainment ratio cannot be negative.",
                        "لا يمكن أن تكون نسبة السحب سالبة."
                    )
                }
                val totalFlow = o2Flow * (1.0 + ratio)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "${formatNumber(ratio, 2)} : 1",
                        primaryUnit = "Air:O2 ratio",
                        secondaryValueFormatted = formatNumber(totalFlow, 1),
                        secondaryUnit = "L/min (total flow)",
                        breakdownEn = listOf(
                            "Air:O2 ratio = (100 - ${formatNumber(fio2Pct, 1)}) / (${formatNumber(fio2Pct, 1)} - 21) = ${formatNumber(ratio, 2)} : 1",
                            "Total flow = ${formatNumber(o2Flow, 1)} * (1 + ${formatNumber(ratio, 4)}) = ${formatNumber(totalFlow, 1)} L/min",
                            "Assumption: complete mixing of 100 % oxygen and room air at 21 %."
                        ),
                        breakdownAr = listOf(
                            "نسبة الهواء إلى الأكسجين = ${formatNumber(ratio, 2)} : 1",
                            "التدفق الكلي = ${formatNumber(totalFlow, 1)} لتر/د",
                            "الافتراض: مزج تام بين أكسجين 100% وهواء الغرفة بنسبة 21%."
                        ),
                        interpretationEn = "Calculated air-to-oxygen entrainment ratio and total flow.",
                        interpretationAr = "نسبة سحب الهواء إلى الأكسجين والتدفق الكلي المحسوب."
                    )
                )
            }

            "dry_gas_partial_pressure" -> {
                val fDry = req("f_dry")
                val pb = req("pb")
                val ph2o = req("ph2o")
                if (errorsEn.isNotEmpty() || fDry == null || pb == null || ph2o == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (ph2o >= pb) {
                    return CalculatorEvaluation.ValidationError(
                        "Water vapor pressure (PH2O) must be strictly less than barometric pressure (Pb).",
                        "يجب أن يكون ضغط بخار الماء (PH2O) أقل تماماً من الضغط الجوي (Pb)."
                    )
                }
                val pGasMmHg = fDry * (pb - ph2o)
                if (pGasMmHg < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated partial pressure cannot be negative.",
                        "لا يمكن أن يكون الضغط الجزئي المحسوب سالباً."
                    )
                }
                val pGasKpa = formatValueForDisplay(pGasMmHg, PRESSURE_MMHG_KPA, UnitSystem.SI)
                val (primaryVal, primaryUnit, secVal, secUnit) = if (unitSystem == UnitSystem.SI) {
                    listOf(formatNumber(pGasKpa, 2), "kPa", formatNumber(pGasMmHg, 2), "mmHg")
                } else {
                    listOf(formatNumber(pGasMmHg, 2), "mmHg", formatNumber(pGasKpa, 2), "kPa")
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = primaryVal,
                        primaryUnit = primaryUnit,
                        secondaryValueFormatted = secVal,
                        secondaryUnit = secUnit,
                        breakdownEn = listOf(
                            "PGas = ${formatNumber(fDry, 2)} * (${formatNumber(pb, 2)} - ${formatNumber(ph2o, 2)}) = ${formatNumber(pGasMmHg, 2)} mmHg (${formatNumber(pGasKpa, 2)} kPa)",
                            "Assumption: gas is saturated with water vapor at the entered PH2O (F_dry uses decimal fraction 0 < F <= 1 matching #43)."
                        ),
                        breakdownAr = listOf(
                            "PGas = ${formatNumber(fDry, 2)} × (${formatNumber(pb, 2)} - ${formatNumber(ph2o, 2)}) = ${formatNumber(pGasMmHg, 2)} mmHg (${formatNumber(pGasKpa, 2)} kPa)",
                            "الافتراض: الغاز مشبع ببخار الماء عند قيمة PH2O المدخلة مع إدخال F_dry ككسر عشري."
                        ),
                        interpretationEn = "Calculated wet-gas partial pressure from dry gas fraction.",
                        interpretationAr = "الضغط الجزئي المحسوب للغاز من الكسر الجاف المدخل."
                    )
                )
            }

            "pco2_to_dissolved_co2" -> {
                val pco2MmHg = req("pco2")
                if (errorsEn.isNotEmpty() || pco2MmHg == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val dissolved = 0.03 * pco2MmHg
                if (dissolved <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated dissolved CO2 must be positive.",
                        "يجب أن يكون تركيز CO2 المذاب المحسوب موجباً."
                    )
                }
                val pUnit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
                val pDisp = formatValueForDisplay(pco2MmHg, PRESSURE_MMHG_KPA, unitSystem)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(dissolved, 2, 1),
                        primaryUnit = "mmol/L",
                        breakdownEn = listOf(
                            "PCO2 = ${formatNumber(pDisp, 2)} $pUnit (${formatNumber(pco2MmHg, 2)} mmHg)",
                            "Dissolved CO2 = 0.03 * ${formatNumber(pco2MmHg, 2)} mmHg = ${formatDecimalTrimmed(dissolved, 2, 1)} mmol/L",
                            "Assumption: solubility coefficient 0.03 mmol/L per mmHg at 37 C."
                        ),
                        breakdownAr = listOf(
                            "PCO2 = ${formatNumber(pDisp, 2)} $pUnit (${formatNumber(pco2MmHg, 2)} mmHg)",
                            "CO2 المذاب = 0.03 × ${formatNumber(pco2MmHg, 2)} = ${formatDecimalTrimmed(dissolved, 2, 1)} مليمول/لتر",
                            "الافتراض: معامل ذوبانية 0.03 مليمول/لتر لكل mmHg عند 37 درجة مئوية."
                        ),
                        interpretationEn = "Calculated dissolved CO2 (carbonic acid equivalent) from PCO2.",
                        interpretationAr = "تركيز CO2 المذاب (مكافئ حمض الكربونيك) المحسوب من PCO2."
                    )
                )
            }

            "shunt_fraction" -> {
                val cco2 = req("cco2")
                val cao2 = req("cao2")
                val cvo2 = req("cvo2")
                if (errorsEn.isNotEmpty() || cco2 == null || cao2 == null || cvo2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val denom = cco2 - cvo2
                if (denom <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Denominator (CcO2 - CvO2) must be strictly positive (zero or negative denominator rejected).",
                        "يجب أن يكون المقام (CcO2 - CvO2) موجباً تماماً (يرفض المقام الصفري أو السالب)."
                    )
                }
                if (cao2 > cco2) {
                    return CalculatorEvaluation.ValidationError(
                        "CaO2 cannot exceed CcO2 (negative shunt fraction rejected without clamping).",
                        "لا يمكن أن يتجاوز CaO2 قيمة CcO2 (يرفض الكسر السالب دون تعديل قسري)."
                    )
                }
                val shuntFraction = (cco2 - cao2) / denom
                if (shuntFraction < 0.0 || shuntFraction > 1.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated shunt fraction (${formatNumber(shuntFraction, 3)}) lies outside [0, 1] because CaO2 < CvO2; result is not clamped.",
                        "كسر التحويلة المحسوب (${formatNumber(shuntFraction, 3)}) يقع خارج النطاق [0, 1] لأن CaO2 < CvO2؛ ولا يتم تقليصه قسرياً."
                    )
                }
                val pct = shuntFraction * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(shuntFraction, 3),
                        primaryUnit = "fraction",
                        secondaryValueFormatted = formatNumber(pct, 1),
                        secondaryUnit = "%",
                        breakdownEn = listOf(
                            "Numerator (CcO2 - CaO2) = ${formatNumber(cco2 - cao2, 2)} mL/dL",
                            "Denominator (CcO2 - CvO2) = ${formatNumber(denom, 2)} mL/dL",
                            "Qs/Qt = ${formatNumber(shuntFraction, 3)} (${formatNumber(pct, 1)} %)",
                            "Assumption: all three contents use the same units and the same time point."
                        ),
                        breakdownAr = listOf(
                            "البسط (CcO2 - CaO2) = ${formatNumber(cco2 - cao2, 2)}، المقام (CcO2 - CvO2) = ${formatNumber(denom, 2)}",
                            "Qs/Qt = ${formatNumber(shuntFraction, 3)} (${formatNumber(pct, 1)}%)",
                            "الافتراض: استخدام الوحدة والتوقيت نفسيهما للمحتويات الثلاثة."
                        ),
                        interpretationEn = "Calculated arithmetic shunt fraction (Qs/Qt).",
                        interpretationAr = "كسر التحويلة الرئوية المحسوب (Qs/Qt)."
                    )
                )
            }

            "pediatric_ett_internal_diameter" -> {
                val age = req("age")
                val tubeType = inputs["tube_type"]?.trim().orEmpty()
                if (tubeType != "UNCUFFED" && tubeType != "CUFFED") {
                    errorsEn += "Please select tube variant (Uncuffed or Cuffed)."
                    errorsAr += "يرجى اختيار نوع الأنبوب (بدون بالون أو ببالون)."
                }
                if (errorsEn.isNotEmpty() || age == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val constant = if (tubeType == "UNCUFFED") 4.0 else 3.5
                val idMm = (age / 4.0) + constant
                if (idMm <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated internal diameter must be positive.",
                        "يجب أن يكون القطر الداخلي المحسوب موجباً."
                    )
                }
                val eqEn = if (tubeType == "UNCUFFED") "Uncuffed: (${formatDecimalTrimmed(age, 2, 0)} / 4) + 4" else "Cuffed: (${formatDecimalTrimmed(age, 2, 0)} / 4) + 3.5"
                val eqAr = if (tubeType == "UNCUFFED") "بدون بالون: (${formatDecimalTrimmed(age, 2, 0)} ÷ 4) + 4" else "ببالون: (${formatDecimalTrimmed(age, 2, 0)} ÷ 4) + 3.5"
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(idMm, 1),
                        primaryUnit = "mm ID",
                        breakdownEn = listOf(
                            "$eqEn = ${formatNumber(idMm, 1)} mm",
                            "Assumption: linear age relation restricted strictly to 2 <= age <= 12 years.",
                            "Disclaimer: approximate relation, not an instruction for an individual patient, verification is the practitioner's responsibility."
                        ),
                        breakdownAr = listOf(
                            "$eqAr = ${formatNumber(idMm, 1)} مم",
                            "الافتراض: علاقة عمرية خطية محصورة ضمن 2 <= العمر <= 12 سنة.",
                            "تنويه: علاقة تقريبية وليست تعليمة لمريض بعينه؛ التحقق مسؤولية الممارس الصحي."
                        ),
                        interpretationEn = "Calculated tube internal diameter from the stated age relation (approximate relation only).",
                        interpretationAr = "القطر الداخلي المحسوب من علاقة العمر المذكورة (علاقة تقريبية فقط)."
                    )
                )
            }

            "suction_catheter_outer_diameter" -> {
                val ettIdMm = req("ett_id_mm")
                val lumenFraction = req("lumen_fraction")
                if (errorsEn.isNotEmpty() || ettIdMm == null || lumenFraction == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val odMm = lumenFraction * ettIdMm
                val french = odMm * 3.0
                if (odMm <= 0.0 || french <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated outer diameter and French size must be positive.",
                        "يجب أن يكون القطر الخارجي ومقياس فرنش المحسوبان موجبين."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(odMm, 2, 1),
                        primaryUnit = "mm OD",
                        secondaryValueFormatted = formatDecimalTrimmed(french, 2, 1),
                        secondaryUnit = "Fr",
                        breakdownEn = listOf(
                            "OD_mm = ${formatDecimalTrimmed(lumenFraction, 2, 1)} * ${formatDecimalTrimmed(ettIdMm, 2, 1)} = ${formatDecimalTrimmed(odMm, 2, 1)} mm",
                            "French = ${formatDecimalTrimmed(odMm, 2, 1)} * 3 = ${formatDecimalTrimmed(french, 2, 1)} Fr",
                            "Assumption: 1 Fr = 1/3 mm within stated ETT ID range 2..10 mm and 0 < fraction <= 1.",
                            "Disclaimer: approximate relation, not an instruction for an individual patient, verification is the practitioner's responsibility."
                        ),
                        breakdownAr = listOf(
                            "القطر الخارجي = ${formatDecimalTrimmed(lumenFraction, 2, 1)} × ${formatDecimalTrimmed(ettIdMm, 2, 1)} = ${formatDecimalTrimmed(odMm, 2, 1)} مم",
                            "مقياس فرنش = ${formatDecimalTrimmed(odMm, 2, 1)} × 3 = ${formatDecimalTrimmed(french, 2, 1)} Fr",
                            "الافتراض: 1 Fr = 1/3 مم ضمن النطاق 2..10 مم.",
                            "تنويه: علاقة تقريبية وليست تعليمة لمريض بعينه؛ التحقق مسؤولية الممارس الصحي."
                        ),
                        interpretationEn = "Calculated outer diameter and French gauge from the stated lumen fraction relation (approximate relation only).",
                        interpretationAr = "القطر الخارجي ومقياس فرنش المحسوبان من العلاقة المذكورة (علاقة تقريبية فقط)."
                    )
                )
            }

            else -> null
        }
    }
}
