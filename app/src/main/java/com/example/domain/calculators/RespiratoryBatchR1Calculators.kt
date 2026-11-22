package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.BREATHS_MIN
import com.example.domain.calculators.UnitConverters.CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.CYLINDER_PRESSURE_PSI_KPA
import com.example.domain.calculators.UnitConverters.FLOW_LMIN_LS
import com.example.domain.calculators.UnitConverters.ML_PER_CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.L_PER_CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.CMH2O_PER_LS_UNIT
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.RATIO_E_PART_UNIT
import com.example.domain.calculators.UnitConverters.SECONDS_UNIT
import com.example.domain.calculators.UnitConverters.VOLUME_L
import com.example.domain.calculators.UnitConverters.VOLUME_ML
import com.example.domain.calculators.UnitConverters.formatDecimalTrimmed
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.formatValueForDisplay
import com.example.domain.calculators.UnitConverters.readOptional
import com.example.domain.calculators.UnitConverters.readRequired

internal object RespiratoryBatchR1Calculators {

    private const val TANK_FACTOR_E_L_PER_PSI = 0.28
    private const val TANK_FACTOR_HK_L_PER_PSI = 3.14

    val definitions: List<CalculatorDefinition> = listOf(
        // 27. Reused Static Compliance Card (delegates to RespiratoryAbgCalculators.computeStaticCompliance)
        CalculatorDefinition(
            id = "static_compliance",
            number = 27,
            abbreviation = "Cstat",
            nameEn = "Static Lung Compliance (Cstat)",
            nameAr = "المطاوعة الرئوية الساكنة (Cstat)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Isolated searchable view reusing existing Static Compliance calculation: VT / (Pplat - PEEP).",
            purposeAr = "بطاقة مستقلة قابلة للبحث تعيد استخدام حساب المطاوعة الساكنة الحالي: VT / (Pplat - PEEP).",
            formulaEn = "Cstat = VT [mL] / (Pplat - PEEP) [cmH2O]",
            formulaAr = "Cstat = الحجم المدي [مل] ÷ (ضغط الهضبة Pplat - PEEP)",
            workedExampleEn = "VT 420 mL, Pplat 24 cmH2O, PEEP 10 cmH2O -> 420 / (24 - 10) = 30.0 mL/cmH2O.",
            workedExampleAr = "VT 420، Pplat 24، PEEP 10 -> 30.0 mL/cmH2O.",
            limitationsEn = "Requires passive end-inspiratory breath hold and absence of auto-PEEP or circuit leak. Reuses existing compliance function.",
            limitationsAr = "يتطلب توقفاً شهيقياً سلبياً دون جهد عفوي أو تسريب في الدارة.",
            primaryReference = "Hess DR. Respiratory Mechanics in Mechanically Ventilated Patients. Respir Care 2014;59(11):1773-1794.",
            supportsUnitToggle = false,
            verified = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 3000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة (Pplat)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 100.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("peep", "Total PEEP", "إجمالي PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0)
            )
        ),

        // 28. Reused Dynamic Compliance Card (delegates to RespiratoryAbgCalculators.computeDynamicCompliance)
        CalculatorDefinition(
            id = "dynamic_compliance",
            number = 28,
            abbreviation = "Cdyn",
            nameEn = "Dynamic Lung Compliance (Cdyn)",
            nameAr = "المطاوعة الرئوية الديناميكية (Cdyn)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Isolated searchable view reusing existing Dynamic Compliance calculation: VT / (PIP - PEEP).",
            purposeAr = "بطاقة مستقلة قابلة للبحث تعيد استخدام حساب المطاوعة الديناميكية الحالي: VT / (PIP - PEEP).",
            formulaEn = "Cdyn = VT [mL] / (PIP - PEEP) [cmH2O]",
            formulaAr = "Cdyn = الحجم المدي [مل] ÷ (ضغط الذروة PIP - PEEP)",
            workedExampleEn = "VT 420 mL, PIP 30 cmH2O, PEEP 10 cmH2O -> 420 / (30 - 10) = 21.0 mL/cmH2O.",
            workedExampleAr = "VT 420، PIP 30، PEEP 10 -> 21.0 mL/cmH2O.",
            limitationsEn = "Reflects combined airway resistance and respiratory system elastance; sensitive to peak flow and circuit/ETT resistance. Reuses existing compliance function.",
            limitationsAr = "تعكس مجموع مقاومة المجرى الهوائي ومرونة الجهاز التنفسي، وتتأثر بتدفق الذروة وحجم الأنبوب.",
            primaryReference = "Hess DR. Respiratory Mechanics in Mechanically Ventilated Patients. Respir Care 2014;59(11):1773-1794.",
            supportsUnitToggle = false,
            verified = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 3000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pip", "Peak Inspiratory Pressure (PIP)", "ضغط الذروة الشهيقي (PIP)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 120.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("peep", "Total PEEP", "إجمالي PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0)
            )
        ),

        // 29 (R1 #1). Airway Resistance
        CalculatorDefinition(
            id = "airway_resistance",
            number = 29,
            abbreviation = "Raw",
            nameEn = "Airway Resistance (Raw)",
            nameAr = "مقاومة المجرى الهوائي (Raw)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Computes resistive pressure drop divided by constant inspiratory flow during volume-controlled ventilation.",
            purposeAr = "حساب مقاومة المجرى الهوائي بقسمة فرق الضغط (PIP - Pplat) على معدل التدفق الشهيقي الثابت.",
            formulaEn = "Raw = (PIP - Pplat) / Flow (L/s), where Flow (L/s) = Flow (L/min) / 60",
            formulaAr = "Raw = (PIP - Pplat) ÷ التدفق (لتر/ثانية)، حيث التدفق (لتر/ث) = التدفق (لتر/د) ÷ 60",
            workedExampleEn = "PIP = 35 cmH2O, Pplat = 25 cmH2O, Flow = 60 L/min (1.0 L/s) -> (35 - 25) / 1.0 = 10.0 cmH2O/L/s.",
            workedExampleAr = "PIP = 35، Pplat = 25، التدفق = 60 لتر/د (1.0 لتر/ث) -> 10.0 cmH2O/L/s.",
            limitationsEn = "Valid for constant-flow (square-wave) volume-control ventilation only with an end-inspiratory hold; invalid under decelerating-flow/pressure-control modes or active breathing.",
            limitationsAr = "صالح فقط لأنماط التهوية المضبوطة الحجم ذات التدفق الثابت (Square-Wave) مع توقف شهيقي؛ غير دقيق مع التدفق المتناقص أو الجهد التنفسي النشط.",
            primaryReference = "Hess DR, Respir Care 2014;59(11):1773-1794; Kacmarek RM et al., Egan's Fundamentals of Respiratory Care.",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pip", "Peak Inspiratory Pressure (PIP)", "ضغط الذروة الشهيقي (PIP)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 140.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة (Pplat)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 120.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("flow", "Constant Inspiratory Flow", "التدفق الشهيقي الثابت", unitSpec = FLOW_LMIN_LS, minConventional = 0.0, maxConventional = 240.0, allowEqualityAtMin = false)
            )
        ),

        // 30 (R1 #2). Corrected Tidal Volume
        CalculatorDefinition(
            id = "corrected_tidal_volume",
            number = 30,
            abbreviation = "Vt corr",
            nameEn = "Corrected Tidal Volume (Tubing Compliance)",
            nameAr = "الحجم المدي المصحح (انضغاطية الدارة)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Subtracts compressible gas volume lost inside ventilator circuit tubing from measured tidal volume.",
            purposeAr = "طرح الحجم المضغوط المفقود داخل أنابيب دارة التنفس من الحجم المدي المقاس.",
            formulaEn = "Vt_corrected = Vt_measured - (Tubing Compliance [mL/cmH2O] * (P - PEEP)), using explicitly selected P = PIP or Pplat",
            formulaAr = "الحجم المصحح = الحجم المقاس - (مطاوعة الدارة × (الضغط المختار - PEEP))",
            workedExampleEn = "Vt_measured 500 mL, tubing factor 3 mL/cmH2O, PIP 30 cmH2O, PEEP 5 cmH2O -> 500 - (3 * 25) = 425.0 mL.",
            workedExampleAr = "Vt 500 مل، معامل الدارة 3، PIP 30، PEEP 5 -> 500 - 75 = 425.0 مل.",
            limitationsEn = "Modern ICU ventilators may automatically compensate circuit compliance; check ventilator display mode before applying manual arithmetic subtraction.",
            limitationsAr = "قد تقوم أجهزة التنفس الحديثة بالتعويض التلقائي لانضغاط الدارة؛ تحقق من إعدادات الجهاز قبل تطبيق الحساب اليدوي.",
            primaryReference = "Kacmarek RM et al., Egan's Fundamentals of Respiratory Care; Hess DR, Respir Care 2014.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_measured", "Measured Tidal Volume", "الحجم المدي المقاس", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 3000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("tubing_factor", "Tubing Compliance Factor", "معامل مطاوعة الدارة", unitSpec = ML_PER_CMH2O_UNIT, minConventional = 0.0, maxConventional = 30.0),
                CalculatorInputFieldSpec(
                    id = "pressure_type",
                    labelEn = "Circuit Pressure Reference (Select PIP or Pplat)",
                    labelAr = "الضغط المرجعي للدارة (اختر PIP أو Pplat)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("PIP", "PIP (Peak Inspiratory Pressure)", "PIP (ضغط الذروة)"),
                        ChoiceOption("PPLAT", "Pplat (Plateau Pressure)", "Pplat (ضغط الهضبة)")
                    ),
                    defaultValue = ""
                ),
                CalculatorInputFieldSpec("pressure_val", "Selected Pressure (PIP or Pplat)", "قيمة الضغط المختار", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 140.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("peep", "PEEP", "PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0)
            )
        ),

        // 31 (R1 #3). Inspiratory Flow (Square-Wave Assumption)
        CalculatorDefinition(
            id = "inspiratory_flow",
            number = 31,
            abbreviation = "Flow (Sq)",
            nameEn = "Inspiratory Flow (Square-Wave Assumption)",
            nameAr = "التدفق الشهيقي (افتراض الموجة المربعة)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Derives inspiratory time (Ti) from RR and I:E (1:x), then computes constant inspiratory flow in L/min and L/s.",
            purposeAr = "حساب زمن الشهيق من معدل التنفس ونسبة I:E (1:x)، ثم حساب التدفق الشهيقي الثابت.",
            formulaEn = "Ti (s) = (60 / RR) / (1 + x); Ti (min) = Ti (s) / 60; Flow (L/min) = Vt (L) / Ti (min)",
            formulaAr = "Ti (ث) = (60 ÷ RR) ÷ (1 + x)؛ التدفق (لتر/د) = الحجم (لتر) ÷ Ti (دقيقة)",
            workedExampleEn = "Vt 0.5 L, RR 12 breaths/min, I:E 1:3 (x=3) -> Ti = 1.25 s, Flow = 24.0 L/min (0.40 L/s).",
            workedExampleAr = "Vt 0.5 لتر، RR 12، I:E 1:3 -> Ti = 1.25 ث، التدفق = 24.0 لتر/د.",
            limitationsEn = "Assumes constant (square-wave) inspiratory flow with zero end-inspiratory pause; not exact for decelerating or sinusoidal flow waveforms.",
            limitationsAr = "يفترض تدفقاً شهيقياً ثابتاً (Square-Wave) بدون توقف شهيقي، ولا ينطبق حرفياً على التدفق المتناقص.",
            primaryReference = "Cairo JM, Pilbeam's Mechanical Ventilation: Physiological and Clinical Applications.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_l", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_L, minConventional = 0.01, maxConventional = 3.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("rr", "Respiratory Rate (RR)", "معدل التنفس (RR)", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 100.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("ie_x", "Expiratory Ratio x (in I:E = 1:x)", "معامل الزفير x (في النسبة 1:x)", unitSpec = RATIO_E_PART_UNIT, minConventional = 0.05, maxConventional = 20.0, allowEqualityAtMin = false)
            )
        ),

        // 32 (R1 #4). Mean Airway Pressure (mPaw)
        CalculatorDefinition(
            id = "mean_airway_pressure",
            number = 32,
            abbreviation = "mPaw",
            nameEn = "Mean Airway Pressure (mPaw)",
            nameAr = "متوسط ضغط المجرى الهوائي (mPaw)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Calculates geometric mean airway pressure across a ventilator cycle for constant-flow or square-pressure waveforms.",
            purposeAr = "حساب متوسط ضغط المجرى الهوائي عبر الدورة التنفسية لنمط التدفق الثابت أو الضغط المربع.",
            formulaEn = "Constant flow: 0.5 * (PIP - PEEP) * (Ti / Ttot) + PEEP; Square pressure: (PIP - PEEP) * (Ti / Ttot) + PEEP",
            formulaAr = "التدفق الثابت: 0.5 × (PIP - PEEP) × (Ti ÷ Ttot) + PEEP؛ الضغط المربع: (PIP - PEEP) × (Ti ÷ Ttot) + PEEP",
            workedExampleEn = "PIP 30, PEEP 5, Ti 1 s, Ttot 4 s -> Constant flow = 8.125 cmH2O; Square pressure = 11.25 cmH2O.",
            workedExampleAr = "PIP 30، PEEP 5، Ti 1 ث، Ttot 4 ث -> التدفق الثابت 8.125، الضغط المربع 11.25 cmH2O.",
            limitationsEn = "Geometric approximation assuming linear pressure rise (constant flow) or instantaneous step rise (square pressure) without resistive/expiratory-phase area corrections.",
            limitationsAr = "تقريب هندسي يفترض صعوداً خطياً أو مربعاً مثالياً للضغط دون احتساب تغيرات المقاومة أو الزفير غير الخطي.",
            primaryReference = "Primiano FP Jr et al., Crit Care Med 1982; Chatburn RL in Pilbeam's Mechanical Ventilation / Egan's Fundamentals.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "waveform",
                    labelEn = "Pressure Waveform (Select One)",
                    labelAr = "نمط موجة الضغط (اختر واحداً)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("CONSTANT_FLOW", "Constant flow (triangle, k = 0.5)", "تدفق ثابت (مثلثي k = 0.5)"),
                        ChoiceOption("SQUARE_PRESSURE", "Square pressure (rectangular, k = 1.0)", "ضغط مربع (k = 1.0)")
                    ),
                    defaultValue = ""
                ),
                CalculatorInputFieldSpec("pip", "Peak Inspiratory Pressure (PIP)", "ضغط الذروة (PIP)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 140.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("peep", "PEEP", "PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0),
                CalculatorInputFieldSpec("ti_sec", "Inspiratory Time (Ti)", "زمن الشهيق (Ti)", unitSpec = SECONDS_UNIT, minConventional = 0.05, maxConventional = 30.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("ttot_sec", "Total Cycle Time (Ttot)", "الزمن الكلي للدورة (Ttot)", unitSpec = SECONDS_UNIT, minConventional = 0.1, maxConventional = 60.0, allowEqualityAtMin = false)
            )
        ),

        // 33 (R1 #5). Minute Ventilation during IMV
        CalculatorDefinition(
            id = "imv_minute_ventilation",
            number = 33,
            abbreviation = "IMV VE",
            nameEn = "Minute Ventilation During IMV",
            nameAr = "التهوية الدقيقة أثناء التهوية المتقطعة (IMV)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Sums mandatory machine minute ventilation and spontaneous patient minute ventilation during IMV/SIMV.",
            purposeAr = "جمع التهوية الدقيقة للأنفاس المضبوطة والأنفاس التلقائية أثناء التهوية الإلزامية المتقطعة.",
            formulaEn = "VE_total (L/min) = (Set Rate * Set Vt [L]) + (Spontaneous Rate * Spontaneous Vt [L])",
            formulaAr = "التهوية الكلية = (معدل الجهاز × حجم الجهاز) + (المعدل التلقائي × الحجم التلقائي)",
            workedExampleEn = "(8 * 0.6 L) + (6 * 0.3 L) = 4.8 + 1.8 = 6.6 L/min.",
            workedExampleAr = "(8 × 0.6) + (6 × 0.3) = 4.8 + 1.8 = 6.6 لتر/د.",
            limitationsEn = "Requires measured spontaneous tidal volumes entered explicitly; does not adjust for anatomical dead space (VD).",
            limitationsAr = "يتطلب إدخال الحجم التلقائي الفعلي صراحةً؛ ولا يطرح الحيز الميت التشريحي.",
            primaryReference = "Kacmarek RM et al., Egan's Fundamentals of Respiratory Care (IMV total minute ventilation).",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("set_rate", "Mandatory Set Rate", "معدل الأنفاس المضبوط", unitSpec = BREATHS_MIN, minConventional = 0.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("set_vt_l", "Mandatory Set Tidal Volume", "الحجم المدي المضبوط", unitSpec = VOLUME_L, minConventional = 0.0, maxConventional = 3.0),
                CalculatorInputFieldSpec("spont_rate", "Spontaneous Breath Rate", "معدل الأنفاس التلقائي", unitSpec = BREATHS_MIN, minConventional = 0.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("spont_vt_l", "Spontaneous Tidal Volume", "الحجم المدي التلقائي", unitSpec = VOLUME_L, minConventional = 0.0, maxConventional = 3.0)
            )
        ),

        // 34 (R1 #6). Expired and Alveolar Minute Ventilation
        CalculatorDefinition(
            id = "expired_alveolar_ventilation",
            number = 34,
            abbreviation = "VE / VA",
            nameEn = "Expired & Alveolar Minute Ventilation",
            nameAr = "التهوية الدقيقة الزفيرية والسنخية (VE / VA)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Calculates total expired minute ventilation (VE) and effective alveolar ventilation (VA) after subtracting dead space.",
            purposeAr = "حساب التهوية الدقيقة الكلية (VE) والتهوية السنخية الفعالة (VA) بعد طرح الحيز الميت.",
            formulaEn = "VE (L/min) = (Vt [mL] * RR) / 1000; VA (L/min) = ((Vt [mL] - VD [mL]) * RR) / 1000",
            formulaAr = "VE = (الحجم المدي × معدل التنفس) ÷ 1000؛ VA = ((الحجم المدي - الحيز الميت) × معدل التنفس) ÷ 1000",
            workedExampleEn = "Vt 500 mL, RR 12, VD 150 mL -> VE = 6.0 L/min; VA = 4.2 L/min.",
            workedExampleAr = "Vt 500، RR 12، VD 150 -> VE = 6.0 لتر/د؛ VA = 4.2 لتر/د.",
            limitationsEn = "Assumes uniform breath size and accurate dead space (anatomic + alveolar/apparatus VD) estimate.",
            limitationsAr = "يفترض ثبات الحجم المدي ودقة تقدير الحيز الميت الكلي (التشريحي والسنخي).",
            primaryReference = "West JB, Respiratory Physiology: The Essentials; Lumb AB, Nunn's Applied Respiratory Physiology.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 3000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("rr", "Respiratory Rate (RR)", "معدل التنفس (RR)", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 100.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("vd_ml", "Dead Space Volume (VD)", "حجم الحيز الميت (VD)", unitSpec = VOLUME_ML, minConventional = 0.0, maxConventional = 2500.0)
            )
        ),

        // 35 (R1 #7). Rate for a Desired PaCO2 (Arithmetic Relation)
        CalculatorDefinition(
            id = "desired_paco2_rate",
            number = 35,
            abbreviation = "RR-PaCO2",
            nameEn = "Rate for Desired PaCO2 (Arithmetic Relation)",
            nameAr = "علاقة معدل التنفس وضغط PaCO2 المطلوب",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Inverse-proportional arithmetic relation between respiratory rate and PaCO2 assuming constant Vt, dead space, and VCO2.",
            purposeAr = "علاقة تناسب عكسي حسابية بين معدل التنفس وPaCO2 بافتراض ثبات الحجم المدي والحيز الميت وإنتاج CO2.",
            formulaEn = "Desired Rate = (Current Rate * Current PaCO2) / Desired PaCO2",
            formulaAr = "المعدل الحسابي = (المعدل الحالي × PaCO2 الحالي) ÷ PaCO2 المستهدف حسابياً",
            workedExampleEn = "Current Rate 12, Current PaCO2 60 mmHg, Desired PaCO2 40 mmHg -> (12 * 60) / 40 = 18.0 breaths/min.",
            workedExampleAr = "المعدل 12، PaCO2 الحالي 60، المطلوب 40 -> (12 × 60) ÷ 40 = 18.0 نفس/د.",
            limitationsEn = "Assumes constant tidal volume (Vt), constant physiologic dead space (VD), constant CO2 production (VCO2), and absence of auto-PEEP. Arithmetic relation only — not an individualized ventilator-setting order.",
            limitationsAr = "يفترض ثبات الحجم المدي والحيز الميت وإنتاج CO2 وغياب احتباس الهواء؛ علاقة حسابية بحتة وليست توصية لضبط الجهاز.",
            primaryReference = "Kacmarek RM et al., Egan's Fundamentals of Respiratory Care; Cairo JM, Pilbeam's Mechanical Ventilation.",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("current_rate", "Current Respiratory Rate", "معدل التنفس الحالي", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 100.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("current_paco2", "Current PaCO2", "قيمة PaCO2 الحالية", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 200.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("desired_paco2", "Desired PaCO2 (Arithmetic Target)", "قيمة PaCO2 في المعادلة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 200.0, allowEqualityAtMin = false)
            )
        ),

        // 36 (R1 #8). I:E Ratio
        CalculatorDefinition(
            id = "ie_ratio",
            number = 36,
            abbreviation = "I:E",
            nameEn = "Inspiratory-to-Expiratory (I:E) Ratio",
            nameAr = "نسبة الشهيق إلى الزفير (I:E)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Computes I:E ratio (1 : Te/Ti) either directly from Ti and Te or from RR and Ti.",
            purposeAr = "حساب نسبة الشهيق إلى الزفير إما من (Ti وTe) أو من (معدل التنفس RR وTi).",
            formulaEn = "From Ti & Te: 1 : (Te / Ti); From RR & Ti: Ttot = 60 / RR, Te = Ttot - Ti, Ratio = 1 : (Te / Ti)",
            formulaAr = "من Ti وTe: 1 : (Te ÷ Ti)؛ من RR وTi: Ttot = 60 ÷ RR ثم Te = Ttot - Ti",
            workedExampleEn = "RR = 12 breaths/min, Ti = 1 s -> Ttot = 5.0 s, Te = 4.0 s, I:E Ratio = 1 : 4.0.",
            workedExampleAr = "RR = 12، Ti = 1 ث -> الزمن الكلي 5.0 ث، زمن الزفير 4.0 ث، النسبة = 1 : 4.0.",
            limitationsEn = "Requires positive expiratory time (Te > 0); does not detect intrinsic auto-PEEP when expiratory time constants exceed Te.",
            limitationsAr = "يشترط كون زمن الزفير أكبر من الصفر (Te > 0)؛ ولا يقيس احتباس الهواء الداخلي.",
            primaryReference = "Cairo JM, Pilbeam's Mechanical Ventilation; Kacmarek RM et al., Egan's Fundamentals of Respiratory Care.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "mode",
                    labelEn = "Input Method (Select One)",
                    labelAr = "طريقة الإدخال (اختر واحدة)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("TI_TE", "From Ti and Te", "من زمن الشهيق Ti والزفير Te"),
                        ChoiceOption("RR_TI", "From RR and Ti", "من معدل التنفس RR وزمن الشهيق Ti")
                    ),
                    defaultValue = ""
                ),
                CalculatorInputFieldSpec("rr", "Respiratory Rate (RR)", "معدل التنفس (RR)", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 100.0, allowEqualityAtMin = false, visibleWhen = "mode" to "RR_TI"),
                CalculatorInputFieldSpec("ti_sec", "Inspiratory Time (Ti)", "زمن الشهيق (Ti)", unitSpec = SECONDS_UNIT, minConventional = 0.05, maxConventional = 30.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("te_sec", "Expiratory Time (Te)", "زمن الزفير (Te)", unitSpec = SECONDS_UNIT, minConventional = 0.05, maxConventional = 59.0, allowEqualityAtMin = false, visibleWhen = "mode" to "TI_TE")
            )
        ),

        // 37 (R1 #9). Time Constant (tau)
        CalculatorDefinition(
            id = "time_constant",
            number = 37,
            abbreviation = "τ (RC)",
            nameEn = "Respiratory Time Constant (τ)",
            nameAr = "الثابت الزمني التنفسي (τ)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Calculates the product of airway resistance and respiratory compliance (τ = Raw * C), plus mathematical exponential-emptying milestones.",
            purposeAr = "حساب الثابت الزمني بضرب مقاومة المجرى الهوائي في المطاوعة (τ = Raw × C) مع نسب التفريغ الأسّي الرياضية.",
            formulaEn = "Time Constant τ (s) = Resistance [cmH2O/L/s] * Compliance [L/cmH2O]",
            formulaAr = "الثابت الزمني (ثانية) = المقاومة [cmH2O/L/s] × المطاوعة [L/cmH2O]",
            workedExampleEn = "Resistance = 10 cmH2O/L/s, Compliance = 0.05 L/cmH2O -> τ = 0.50 s (1τ=63%, 2τ=86%, 3τ=95%, 4τ=98%, 5τ=99%).",
            workedExampleAr = "المقاومة 10، المطاوعة 0.05 -> 0.50 ثانية (1τ=63%، 2τ=86%، 3τ=95%، 4τ=98%، 5τ=99%).",
            limitationsEn = "Single-compartment linear RC model; lung heterogeneity and flow limitation alter regional emptying times. Compliance must be entered in L/cmH2O (e.g., 50 mL/cmH2O = 0.05 L/cmH2O).",
            limitationsAr = "نموذج خطي أحادي الحجرة؛ كما يجب إدخال المطاوعة بوحدة L/cmH2O (مثلاً 50 مل/cmH2O = 0.05 لتر/cmH2O).",
            primaryReference = "Otis AB et al., J Appl Physiol 1956;8(4):427-443; Hess DR, Respir Care 2014;59(11):1773-1794.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("resistance", "Airway Resistance (Raw)", "مقاومة المجرى الهوائي (Raw)", unitSpec = CMH2O_PER_LS_UNIT, minConventional = 0.1, maxConventional = 150.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("compliance_l", "Compliance (L/cmH2O)", "المطاوعة (L/cmH2O)", unitSpec = L_PER_CMH2O_UNIT, minConventional = 0.001, maxConventional = 0.50, allowEqualityAtMin = false)
            )
        ),

        // 38 (R1 #10). Lung Volumes & Capacities
        CalculatorDefinition(
            id = "lung_volumes_capacities",
            number = 38,
            abbreviation = "IC/FRC/VC/TLC",
            nameEn = "Lung Volumes & Capacities",
            nameAr = "حجوم وسعات الرئة (IC / FRC / VC / TLC)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Sums entered lung volume components to derive IC, FRC, VC, and TLC strictly when all required components of each capacity are provided.",
            purposeAr = "جمع مكونات حجوم الرئة المدخلة لحساب السعات (IC وFRC وVC وTLC) فقط عند توفر كافة مكونات كل سعة.",
            formulaEn = "IC = VT + IRV; FRC = ERV + RV; VC = IRV + VT + ERV; TLC = VC + RV",
            formulaAr = "IC = VT + IRV؛ FRC = ERV + RV؛ VC = IRV + VT + ERV؛ TLC = VC + RV",
            workedExampleEn = "VT 500, IRV 3000, ERV 1100, RV 1200 mL -> IC 3500, FRC 2300, VC 4600, TLC 5800 mL.",
            workedExampleAr = "VT 500، IRV 3000، ERV 1100، RV 1200 -> IC 3500، FRC 2300، VC 4600، TLC 5800 مل.",
            limitationsEn = "Only capacities whose complete components are entered are computed; unentered components are never treated as zero.",
            limitationsAr = "تُحسب السعات التي أُدخلت جميع مكوناتها فقط، ولا يُعامل أي حقل فارغ كصفر أبداً.",
            primaryReference = "Miller MR et al. (ATS/ERS Task Force), Eur Respir J 2005;26(2):319-338; Wanger J et al., Eur Respir J 2005;26:511-522.",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, required = false, minConventional = 1.0, maxConventional = 3000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("irv_ml", "Inspiratory Reserve Volume (IRV)", "الحجم الاحتياطي الشهيقي (IRV)", unitSpec = VOLUME_ML, required = false, minConventional = 1.0, maxConventional = 7000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("erv_ml", "Expiratory Reserve Volume (ERV)", "الحجم الاحتياطي الزفيري (ERV)", unitSpec = VOLUME_ML, required = false, minConventional = 1.0, maxConventional = 5000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("rv_ml", "Residual Volume (RV)", "الحجم المتبقي (RV)", unitSpec = VOLUME_ML, required = false, minConventional = 1.0, maxConventional = 6000.0, allowEqualityAtMin = false)
            )
        ),

        // 39 (R1 #11). Oxygen Duration, E Cylinder
        CalculatorDefinition(
            id = "o2_cylinder_e",
            number = 39,
            abbreviation = "O2 E-Tank",
            nameEn = "Oxygen Cylinder Duration (Size E)",
            nameAr = "مدة أسطوانة الأكسجين (حجم E)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Estimates raw remaining runtime in minutes for a Size E oxygen cylinder using standard factor 0.28 L/psi without subtracting any reserve.",
            purposeAr = "تقدير المدة الحسابية لأسطوانة الأكسجين حجم E بالدقائق باستخدام المعامل التقريبي 0.28 L/psi دون احتساب احتياطي تلقائي.",
            formulaEn = "Duration (min) = (Gauge Pressure [psi] * 0.28 L/psi) / Flow [L/min] (1 psi = 6.894757 kPa)",
            formulaAr = "المدة (دقيقة) = (الضغط [psi] × 0.28) ÷ التدفق [لتر/د] (1 psi = 6.894757 kPa)",
            workedExampleEn = "2000 psi at 2 L/min -> (2000 * 0.28) / 2 = 280.0 min (4 h 40 min).",
            workedExampleAr = "2000 psi عند تدفق 2 لتر/د -> (2000 × 0.28) ÷ 2 = 280.0 دقيقة.",
            limitationsEn = "Tank conversion factor (0.28 L/psi) is an approximation; no automatic safety reserve is deducted. Always apply local transport reserve policy.",
            limitationsAr = "معامل الأسطوانة (0.28 L/psi) قيمة تقريبية، ولا يتم خصم أي ضغط احتياطي تلقائياً؛ التزم ببروتوكول النقل المحلي.",
            primaryReference = "Kacmarek RM et al., Egan's Fundamentals of Respiratory Care (medical gas cylinder factors, approx. 0.28 L/psi for E cylinder).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pressure", "Cylinder Gauge Pressure", "ضغط الأسطوانة المقاس", unitSpec = CYLINDER_PRESSURE_PSI_KPA, minConventional = 1.0, maxConventional = 4000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("flow", "Oxygen Flow Rate", "معدل تدفق الأكسجين", unitSpec = FLOW_LMIN_LS, minConventional = 0.1, maxConventional = 100.0, allowEqualityAtMin = false)
            )
        ),

        // 40 (R1 #12). Oxygen Duration, H/K Cylinder
        CalculatorDefinition(
            id = "o2_cylinder_hk",
            number = 40,
            abbreviation = "O2 H/K-Tank",
            nameEn = "Oxygen Cylinder Duration (Size H / K)",
            nameAr = "مدة أسطوانة الأكسجين (حجم H / K)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Estimates raw remaining runtime in minutes for a Size H or K oxygen cylinder using standard factor 3.14 L/psi without subtracting any reserve.",
            purposeAr = "تقدير المدة الحسابية لأسطوانة الأكسجين حجم H أو K بالدقائق باستخدام المعامل التقريبي 3.14 L/psi دون احتساب احتياطي تلقائي.",
            formulaEn = "Duration (min) = (Gauge Pressure [psi] * 3.14 L/psi) / Flow [L/min] (1 psi = 6.894757 kPa)",
            formulaAr = "المدة (دقيقة) = (الضغط [psi] × 3.14) ÷ التدفق [لتر/د] (1 psi = 6.894757 kPa)",
            workedExampleEn = "2200 psi at 10 L/min -> (2200 * 3.14) / 10 = 690.8 min (11 h 31 min).",
            workedExampleAr = "2200 psi عند تدفق 10 لتر/د -> (2200 × 3.14) ÷ 10 = 690.8 دقيقة.",
            limitationsEn = "Tank conversion factor (3.14 L/psi) is an approximation; no automatic safety reserve is deducted. Always apply local cylinder replacement protocol.",
            limitationsAr = "معامل الأسطوانة (3.14 L/psi) قيمة تقريبية، ولا يتم خصم أي احتياطي تلقائياً؛ التزم ببروتوكول استبدال الأسطوانات المحلي.",
            primaryReference = "Kacmarek RM et al., Egan's Fundamentals of Respiratory Care (medical gas cylinder factors, approx. 3.14 L/psi for H/K cylinder).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pressure", "Cylinder Gauge Pressure", "ضغط الأسطوانة المقاس", unitSpec = CYLINDER_PRESSURE_PSI_KPA, minConventional = 1.0, maxConventional = 4000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("flow", "Oxygen Flow Rate", "معدل تدفق الأكسجين", unitSpec = FLOW_LMIN_LS, minConventional = 0.1, maxConventional = 100.0, allowEqualityAtMin = false)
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
        fun opt(key: String): Double? = readOptional(inputs, fieldMap.getValue(key), unitSystem, errorsEn, errorsAr)

        return when (id) {
            "static_compliance" -> {
                val vtMl = req("vt_ml")
                val pplat = req("pplat")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || vtMl == null || pplat == null || peep == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pplat <= peep) {
                    return CalculatorEvaluation.ValidationError(
                        "Plateau pressure (Pplat) must be strictly greater than PEEP (zero/negative divisor rejected).",
                        "يجب أن يكون ضغط الهضبة (Pplat) أكبر تماماً من PEEP."
                    )
                }
                val cstat = RespiratoryAbgCalculators.computeStaticCompliance(vtMl, pplat, peep)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(cstat, 1),
                        primaryUnit = "mL/cmH2O",
                        breakdownEn = listOf(
                            "Pplat - PEEP = ${formatNumber(pplat - peep, 1)} cmH2O",
                            "Cstat = ${formatNumber(vtMl, 0)} / ${formatNumber(pplat - peep, 1)} = ${formatNumber(cstat, 1)} mL/cmH2O"
                        ),
                        breakdownAr = listOf(
                            "Pplat - PEEP = ${formatNumber(pplat - peep, 1)} cmH2O",
                            "Cstat = ${formatNumber(vtMl, 0)} ÷ ${formatNumber(pplat - peep, 1)} = ${formatNumber(cstat, 1)} mL/cmH2O"
                        ),
                        interpretationEn = "Static respiratory system compliance computed via existing compliance function.",
                        interpretationAr = "تم حساب المطاوعة الساكنة باستخدام دالة المطاوعة الحالية."
                    )
                )
            }

            "dynamic_compliance" -> {
                val vtMl = req("vt_ml")
                val pip = req("pip")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || vtMl == null || pip == null || peep == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pip <= peep) {
                    return CalculatorEvaluation.ValidationError(
                        "Peak inspiratory pressure (PIP) must be strictly greater than PEEP (zero/negative divisor rejected).",
                        "يجب أن يكون ضغط الذروة (PIP) أكبر تماماً من PEEP."
                    )
                }
                val cdyn = RespiratoryAbgCalculators.computeDynamicCompliance(vtMl, pip, peep)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(cdyn, 1),
                        primaryUnit = "mL/cmH2O",
                        breakdownEn = listOf(
                            "PIP - PEEP = ${formatNumber(pip - peep, 1)} cmH2O",
                            "Cdyn = ${formatNumber(vtMl, 0)} / ${formatNumber(pip - peep, 1)} = ${formatNumber(cdyn, 1)} mL/cmH2O"
                        ),
                        breakdownAr = listOf(
                            "PIP - PEEP = ${formatNumber(pip - peep, 1)} cmH2O",
                            "Cdyn = ${formatNumber(vtMl, 0)} ÷ ${formatNumber(pip - peep, 1)} = ${formatNumber(cdyn, 1)} mL/cmH2O"
                        ),
                        interpretationEn = "Dynamic respiratory system compliance computed via existing compliance function.",
                        interpretationAr = "تم حساب المطاوعة الديناميكية باستخدام دالة المطاوعة الحالية."
                    )
                )
            }

            "airway_resistance" -> {
                val pip = req("pip")
                val pplat = req("pplat")
                val flowLMin = req("flow")
                if (errorsEn.isNotEmpty() || pip == null || pplat == null || flowLMin == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pip < pplat) {
                    return CalculatorEvaluation.ValidationError(
                        "Peak Inspiratory Pressure (PIP) must be >= Plateau Pressure (Pplat).",
                        "يجب أن يكون ضغط الذروة (PIP) أكبر من أو مساوياً لضغط الهضبة (Pplat)."
                    )
                }
                val flowLs = flowLMin / 60.0
                if (flowLs <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Inspiratory flow must be > 0.",
                        "يجب أن يكون التدفق الشهيقي أكبر من الصفر."
                    )
                }
                val raw = (pip - pplat) / flowLs
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(raw, 1),
                        primaryUnit = "cmH2O/L/s",
                        breakdownEn = listOf(
                            "Flow = ${formatNumber(flowLMin, 1)} L/min = ${formatDecimalTrimmed(flowLs, 3, 2)} L/s",
                            "Resistive pressure (PIP - Pplat) = ${formatNumber(pip - pplat, 1)} cmH2O",
                            "Raw = ${formatNumber(pip - pplat, 1)} / ${formatDecimalTrimmed(flowLs, 3, 2)} = ${formatNumber(raw, 1)} cmH2O/L/s"
                        ),
                        breakdownAr = listOf(
                            "التدفق = ${formatNumber(flowLMin, 1)} لتر/د = ${formatDecimalTrimmed(flowLs, 3, 2)} لتر/ث",
                            "فرق الضغط المقاوم (PIP - Pplat) = ${formatNumber(pip - pplat, 1)} cmH2O",
                            "Raw = ${formatNumber(raw, 1)} cmH2O/L/s"
                        ),
                        interpretationEn = "Arithmetic value valid for constant-flow (square-wave) volume-control ventilation only.",
                        interpretationAr = "قيمة حسابية صالحة فقط لتهوية التحكم بالحجم ذات التدفق الثابت (Square-Wave)."
                    )
                )
            }

            "corrected_tidal_volume" -> {
                val pType = inputs["pressure_type"]?.trim().orEmpty()
                if (pType != "PIP" && pType != "PPLAT") {
                    errorsEn += "Please explicitly select pressure reference (PIP or Pplat)."
                    errorsAr += "يرجى اختيار الضغط المرجعي صراحةً (PIP أو Pplat)."
                }
                val vtMeasured = req("vt_measured")
                val tubingFactor = req("tubing_factor")
                val pVal = req("pressure_val")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || vtMeasured == null || tubingFactor == null || pVal == null || peep == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pVal < peep) {
                    return CalculatorEvaluation.ValidationError(
                        "Selected $pType must be >= PEEP.",
                        "يجب أن يكون الضغط المختار ($pType) مساوياً أو أكبر من PEEP."
                    )
                }
                val compressed = tubingFactor * (pVal - peep)
                val corrected = vtMeasured - compressed
                if (corrected <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated compressed volume ($compressed mL) exceeds or equals measured tidal volume.",
                        "الحجم المضغوط المحسوب يتجاوز أو يساوي الحجم المدي المقاس."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(corrected, 1),
                        primaryUnit = "mL",
                        breakdownEn = listOf(
                            "Pressure choice used: $pType = ${formatNumber(pVal, 1)} cmH2O",
                            "Delta pressure ($pType - PEEP) = ${formatNumber(pVal - peep, 1)} cmH2O",
                            "Compressed tubing volume = ${formatNumber(tubingFactor, 1)} * ${formatNumber(pVal - peep, 1)} = ${formatNumber(compressed, 1)} mL",
                            "Corrected Vt = ${formatNumber(vtMeasured, 1)} - ${formatNumber(compressed, 1)} = ${formatNumber(corrected, 1)} mL"
                        ),
                        breakdownAr = listOf(
                            "الضغط المختار: $pType = ${formatNumber(pVal, 1)} cmH2O",
                            "فرق الضغط = ${formatNumber(pVal - peep, 1)} cmH2O",
                            "الحجم المضغوط المفقود = ${formatNumber(compressed, 1)} مل",
                            "الحجم المدي المصحح = ${formatNumber(corrected, 1)} مل"
                        ),
                        interpretationEn = "Corrected volume after subtracting compressible circuit volume using $pType.",
                        interpretationAr = "الحجم المدي المصحح بعد طرح الحجم المضغوط داخل الدارة باستخدام $pType."
                    )
                )
            }

            "inspiratory_flow" -> {
                val vtL = req("vt_l")
                val rr = req("rr")
                val ieX = req("ie_x")
                if (errorsEn.isNotEmpty() || vtL == null || rr == null || ieX == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val ttot = 60.0 / rr
                val tiSec = ttot / (1.0 + ieX)
                val tiMin = tiSec / 60.0
                val flowLMin = vtL / tiMin
                val flowLs = vtL / tiSec
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(flowLMin, 1),
                        primaryUnit = "L/min",
                        secondaryValueFormatted = formatDecimalTrimmed(tiSec, 2, 2),
                        secondaryUnit = "s (Ti)",
                        breakdownEn = listOf(
                            "Total cycle time Ttot = 60 / ${formatDecimalTrimmed(rr, 1, 0)} = ${formatDecimalTrimmed(ttot, 2, 2)} s",
                            "Inspiratory time Ti = ${formatDecimalTrimmed(ttot, 2, 2)} / (1 + ${formatDecimalTrimmed(ieX, 2, 1)}) = ${formatDecimalTrimmed(tiSec, 2, 2)} s (${formatNumber(tiMin, 4)} min)",
                            "Constant flow = ${formatDecimalTrimmed(vtL, 3, 1)} L / ${formatNumber(tiMin, 4)} min = ${formatNumber(flowLMin, 1)} L/min (${formatDecimalTrimmed(flowLs, 2, 2)} L/s)"
                        ),
                        breakdownAr = listOf(
                            "الزمن الكلي Ttot = ${formatDecimalTrimmed(ttot, 2, 2)} ث",
                            "زمن الشهيق Ti = ${formatDecimalTrimmed(tiSec, 2, 2)} ث (${formatNumber(tiMin, 4)} د)",
                            "التدفق (افتراض الموجة المربعة الثابتة) = ${formatNumber(flowLMin, 1)} لتر/د (${formatDecimalTrimmed(flowLs, 2, 2)} لتر/ث)"
                        ),
                        interpretationEn = "Computed under the constant (square-wave) inspiratory flow assumption with no inspiratory pause.",
                        interpretationAr = "محسوب بافتراض موجة التدفق الثابتة (Square-Wave) دون فترة توقف شهيقي."
                    )
                )
            }

            "mean_airway_pressure" -> {
                val waveform = inputs["waveform"]?.trim().orEmpty()
                if (waveform != "CONSTANT_FLOW" && waveform != "SQUARE_PRESSURE") {
                    errorsEn += "Please select a pressure waveform (Constant flow or Square pressure)."
                    errorsAr += "يرجى اختيار نمط موجة الضغط (تدفق ثابت أو ضغط مربع)."
                }
                val pip = req("pip")
                val peep = req("peep")
                val tiSec = req("ti_sec")
                val ttotSec = req("ttot_sec")
                if (errorsEn.isNotEmpty() || pip == null || peep == null || tiSec == null || ttotSec == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pip < peep) {
                    return CalculatorEvaluation.ValidationError(
                        "PIP must be >= PEEP.",
                        "يجب أن يكون PIP أكبر من أو مساوياً لـ PEEP."
                    )
                }
                if (tiSec > ttotSec) {
                    return CalculatorEvaluation.ValidationError(
                        "Inspiratory time (Ti) cannot exceed total cycle time (Ttot).",
                        "لا يمكن أن يتجاوز زمن الشهيق (Ti) الزمن الكلي للدورة (Ttot)."
                    )
                }
                val k = if (waveform == "CONSTANT_FLOW") 0.5 else 1.0
                val mPaw = k * (pip - peep) * (tiSec / ttotSec) + peep
                val kLabel = if (waveform == "CONSTANT_FLOW") "0.5 (constant flow)" else "1.0 (square pressure)"
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(mPaw, 3, 2),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf(
                            "Waveform factor k = $kLabel",
                            "Duty cycle (Ti / Ttot) = ${formatDecimalTrimmed(tiSec, 2, 1)} / ${formatDecimalTrimmed(ttotSec, 2, 1)} = ${formatDecimalTrimmed(tiSec / ttotSec, 3, 2)}",
                            "mPaw = $k * (${formatNumber(pip, 1)} - ${formatNumber(peep, 1)}) * ${formatDecimalTrimmed(tiSec / ttotSec, 3, 2)} + ${formatNumber(peep, 1)} = ${formatDecimalTrimmed(mPaw, 3, 2)} cmH2O"
                        ),
                        breakdownAr = listOf(
                            "معامل الموجة k = $k",
                            "نسبة الشهيق (Ti ÷ Ttot) = ${formatDecimalTrimmed(tiSec / ttotSec, 3, 2)}",
                            "متوسط ضغط المجرى الهوائي mPaw = ${formatDecimalTrimmed(mPaw, 3, 2)} cmH2O"
                        ),
                        interpretationEn = "Arithmetic geometric Mean Airway Pressure (mPaw) for selected $waveform waveform.",
                        interpretationAr = "متوسط ضغط المجرى الهوائي (mPaw) المحسوب هندسياً لنمط الموجة المختار."
                    )
                )
            }

            "imv_minute_ventilation" -> {
                val setRate = req("set_rate")
                val setVtL = req("set_vt_l")
                val spontRate = req("spont_rate")
                val spontVtL = req("spont_vt_l")
                if (errorsEn.isNotEmpty() || setRate == null || setVtL == null || spontRate == null || spontVtL == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (setRate == 0.0 && spontRate == 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "At least one of set rate or spontaneous rate must be > 0.",
                        "يجب أن يكون أحد المعدلين (المضبوط أو التلقائي) أكبر من الصفر."
                    )
                }
                if ((setRate > 0.0 && setVtL <= 0.0) || (spontRate > 0.0 && spontVtL <= 0.0)) {
                    return CalculatorEvaluation.ValidationError(
                        "Tidal volume must be > 0 when the corresponding breath rate is > 0.",
                        "يجب أن يكون الحجم المدي أكبر من الصفر عندما يكون معدل التنفس المقابل أكبر من الصفر."
                    )
                }
                val mandatoryVe = setRate * setVtL
                val spontVe = spontRate * spontVtL
                val totalVe = mandatoryVe + spontVe
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(totalVe, 2, 1),
                        primaryUnit = "L/min",
                        breakdownEn = listOf(
                            "Mandatory VE = ${formatDecimalTrimmed(setRate, 1, 0)} * ${formatDecimalTrimmed(setVtL, 2, 1)} = ${formatDecimalTrimmed(mandatoryVe, 2, 1)} L/min",
                            "Spontaneous VE = ${formatDecimalTrimmed(spontRate, 1, 0)} * ${formatDecimalTrimmed(spontVtL, 2, 1)} = ${formatDecimalTrimmed(spontVe, 2, 1)} L/min",
                            "Total IMV VE = ${formatDecimalTrimmed(mandatoryVe, 2, 1)} + ${formatDecimalTrimmed(spontVe, 2, 1)} = ${formatDecimalTrimmed(totalVe, 2, 1)} L/min"
                        ),
                        breakdownAr = listOf(
                            "التهوية الإلزامية = ${formatDecimalTrimmed(mandatoryVe, 2, 1)} لتر/د",
                            "التهوية التلقائية = ${formatDecimalTrimmed(spontVe, 2, 1)} لتر/د",
                            "إجمالي التهوية الدقيقة = ${formatDecimalTrimmed(totalVe, 2, 1)} لتر/د"
                        ),
                        interpretationEn = "Sum of mandatory and spontaneous minute ventilation components.",
                        interpretationAr = "مجموع التهوية الدقيقة للأنفاس المضبوطة والأنفاس التلقائية."
                    )
                )
            }

            "expired_alveolar_ventilation" -> {
                val vtMl = req("vt_ml")
                val rr = req("rr")
                val vdMl = req("vd_ml")
                if (errorsEn.isNotEmpty() || vtMl == null || rr == null || vdMl == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (vdMl >= vtMl) {
                    return CalculatorEvaluation.ValidationError(
                        "Dead space (VD) must be strictly less than tidal volume (VT).",
                        "يجب أن يكون حجم الحيز الميت (VD) أصغر تماماً من الحجم المدي (VT)."
                    )
                }
                val veLMin = (vtMl * rr) / 1000.0
                val vaLMin = ((vtMl - vdMl) * rr) / 1000.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(veLMin, 2, 1),
                        primaryUnit = "L/min (VE)",
                        secondaryValueFormatted = formatDecimalTrimmed(vaLMin, 2, 1),
                        secondaryUnit = "L/min (VA)",
                        breakdownEn = listOf(
                            "VE = (${formatNumber(vtMl, 0)} * ${formatDecimalTrimmed(rr, 1, 0)}) / 1000 = ${formatDecimalTrimmed(veLMin, 2, 1)} L/min",
                            "Effective alveolar Vt (VT - VD) = ${formatNumber(vtMl - vdMl, 0)} mL",
                            "VA = (${formatNumber(vtMl - vdMl, 0)} * ${formatDecimalTrimmed(rr, 1, 0)}) / 1000 = ${formatDecimalTrimmed(vaLMin, 2, 1)} L/min"
                        ),
                        breakdownAr = listOf(
                            "التهوية الدقيقة VE = ${formatDecimalTrimmed(veLMin, 2, 1)} لتر/د",
                            "الحجم السنخي لكل نفس (VT - VD) = ${formatNumber(vtMl - vdMl, 0)} مل",
                            "التهوية السنخية VA = ${formatDecimalTrimmed(vaLMin, 2, 1)} لتر/د"
                        ),
                        interpretationEn = "Arithmetic expired and alveolar minute ventilation for the entered VT, RR, and VD.",
                        interpretationAr = "حساب التهوية الدقيقة الكلية والتهوية السنخية للقيم المدخلة."
                    )
                )
            }

            "desired_paco2_rate" -> {
                val currentRate = req("current_rate")
                val currentPaco2 = req("current_paco2")
                val desiredPaco2 = req("desired_paco2")
                if (errorsEn.isNotEmpty() || currentRate == null || currentPaco2 == null || desiredPaco2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val newRate = (currentRate * currentPaco2) / desiredPaco2
                val curDisp = formatValueForDisplay(currentPaco2, PRESSURE_MMHG_KPA, unitSystem)
                val desDisp = formatValueForDisplay(desiredPaco2, PRESSURE_MMHG_KPA, unitSystem)
                val pUnit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(newRate, 1, 0),
                        primaryUnit = "breaths/min",
                        breakdownEn = listOf(
                            "Rate = (${formatDecimalTrimmed(currentRate, 1, 0)} * ${formatDecimalTrimmed(curDisp, 1, 1)} $pUnit) / ${formatDecimalTrimmed(desDisp, 1, 1)} $pUnit = ${formatDecimalTrimmed(newRate, 2, 1)} breaths/min",
                            "Assumption: constant Vt, constant dead space (VD), and constant CO2 production (VCO2)."
                        ),
                        breakdownAr = listOf(
                            "المعدل الحسابي = (${formatDecimalTrimmed(currentRate, 1, 0)} × ${formatDecimalTrimmed(curDisp, 1, 1)}) ÷ ${formatDecimalTrimmed(desDisp, 1, 1)} = ${formatDecimalTrimmed(newRate, 2, 1)} نفس/د",
                            "الافتراض: ثبات الحجم المدي والحيز الميت وإنتاج CO2."
                        ),
                        interpretationEn = "Pure inverse-proportional arithmetic relation assuming constant Vt, dead space, and CO2 production. Not a treatment recommendation.",
                        interpretationAr = "علاقة تناسب عكسي بحتة بافتراض ثبات Vt والحيز الميت وإنتاج CO2 وليست توصية علاجية."
                    )
                )
            }

            "ie_ratio" -> {
                val mode = inputs["mode"]?.trim().orEmpty()
                if (mode != "TI_TE" && mode != "RR_TI") {
                    errorsEn += "Please select an input method (From Ti and Te, or From RR and Ti)."
                    errorsAr += "يرجى اختيار طريقة الإدخال (من Ti وTe أو من RR وTi)."
                }
                val ti = req("ti_sec")
                var te: Double? = null
                var rrComputed: Double? = null
                var ttotComputed: Double? = null
                when (mode) {
                    "TI_TE" -> {
                        val teInput = req("te_sec")
                        if (teInput != null) {
                            te = teInput
                            if (ti != null) {
                                ttotComputed = ti + teInput
                                rrComputed = 60.0 / ttotComputed
                            }
                        }
                    }
                    "RR_TI" -> {
                        val rrInput = req("rr")
                        if (rrInput != null && ti != null) {
                            ttotComputed = 60.0 / rrInput
                            val teCalc = ttotComputed - ti
                            if (teCalc <= 0.0) {
                                return CalculatorEvaluation.ValidationError(
                                    "Calculated expiratory time Te = ${formatNumber(teCalc, 2)} s (<= 0). Reject: Ti equals or exceeds total cycle time (60/RR).",
                                    "زمن الزفير المحسوب Te <= 0 (زمن الشهيق يساوي أو يتجاوز الزمن الكلي للدورة)."
                                )
                            }
                            te = teCalc
                            rrComputed = rrInput
                        }
                    }
                }
                if (errorsEn.isNotEmpty() || ti == null || te == null || ttotComputed == null || rrComputed == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val eRatio = te / ti
                val dutyPct = (ti / ttotComputed) * 100.0
                val formattedRatio = "1:${formatDecimalTrimmed(eRatio, 2, 0)}"
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formattedRatio,
                        primaryUnit = "I:E ratio",
                        secondaryValueFormatted = "${formatDecimalTrimmed(te, 2, 1)} s",
                        secondaryUnit = "Te (Ttot ${formatDecimalTrimmed(ttotComputed, 2, 1)} s)",
                        breakdownEn = listOf(
                            "Ti = ${formatDecimalTrimmed(ti, 2, 1)} s, Te = ${formatDecimalTrimmed(te, 2, 1)} s, Ttot = ${formatDecimalTrimmed(ttotComputed, 2, 1)} s",
                            "Implied/entered RR = ${formatDecimalTrimmed(rrComputed, 1, 0)} breaths/min; Inspiratory duty cycle = ${formatNumber(dutyPct, 1)}%",
                            "I:E = 1 : (${formatDecimalTrimmed(te, 2, 1)} / ${formatDecimalTrimmed(ti, 2, 1)}) = $formattedRatio"
                        ),
                        breakdownAr = listOf(
                            "Ti = ${formatDecimalTrimmed(ti, 2, 1)} ث، Te = ${formatDecimalTrimmed(te, 2, 1)} ث، Ttot = ${formatDecimalTrimmed(ttotComputed, 2, 1)} ث",
                            "نسبة الشهيق = ${formatNumber(dutyPct, 1)}%",
                            "نسبة I:E = $formattedRatio"
                        ),
                        interpretationEn = if (eRatio < 1.0) {
                            "Inverse I:E timing (Ti > Te, Te > 0); monitor expiratory completeness."
                        } else {
                            "Arithmetic I:E timing relation with positive expiratory duration (Te > 0)."
                        },
                        interpretationAr = if (eRatio < 1.0) {
                            "نسبة I:E معكوسة (زمن الشهيق أطول من الزفير مع بقاء Te > 0)."
                        } else {
                            "نسبة توقيت I:E حسابية مع زمن زفير موجب (Te > 0)."
                        }
                    )
                )
            }

            "time_constant" -> {
                val raw = req("resistance")
                val compL = req("compliance_l")
                if (errorsEn.isNotEmpty() || raw == null || compL == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val tau = raw * compL
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatDecimalTrimmed(tau, 2, 1),
                        primaryUnit = "seconds (τ)",
                        breakdownEn = listOf(
                            "τ = ${formatDecimalTrimmed(raw, 1, 0)} cmH2O/L/s * ${formatDecimalTrimmed(compL, 3, 2)} L/cmH2O = ${formatDecimalTrimmed(tau, 3, 2)} s",
                            "Mathematical property (exponential emptying, 1 - e^-n):",
                            "1τ (${formatDecimalTrimmed(tau * 1, 2, 2)} s): ~63% | 2τ (${formatDecimalTrimmed(tau * 2, 2, 2)} s): ~86% | 3τ (${formatDecimalTrimmed(tau * 3, 2, 2)} s): ~95%",
                            "4τ (${formatDecimalTrimmed(tau * 4, 2, 2)} s): ~98% | 5τ (${formatDecimalTrimmed(tau * 5, 2, 2)} s): ~99%"
                        ),
                        breakdownAr = listOf(
                            "τ = ${formatDecimalTrimmed(raw, 1, 0)} × ${formatDecimalTrimmed(compL, 3, 2)} = ${formatDecimalTrimmed(tau, 3, 2)} ثانية",
                            "خاصية رياضية للتفريغ الأسي (1 - e^-n):",
                            "1τ: ~63% | 2τ: ~86% | 3τ: ~95% | 4τ: ~98% | 5τ: ~99%"
                        ),
                        interpretationEn = "Single-compartment RC time constant; exponential percentages (63%, 86%, 95%, 98%, 99%) reflect mathematical first-order decay.",
                        interpretationAr = "الثابت الزمني أحادي الحجرة؛ نسب التفريغ (63، 86، 95، 98، 99%) تمثل خاصية رياضية للاقتران الأسّي."
                    )
                )
            }

            "lung_volumes_capacities" -> {
                val vt = opt("vt_ml")
                val irv = opt("irv_ml")
                val erv = opt("erv_ml")
                val rv = opt("rv_ml")
                if (errorsEn.isNotEmpty()) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val ic = if (vt != null && irv != null) vt + irv else null
                val frc = if (erv != null && rv != null) erv + rv else null
                val vc = if (irv != null && vt != null && erv != null) irv + vt + erv else null
                val tlc = if (vc != null && rv != null) vc + rv else null

                if (ic == null && frc == null && vc == null && tlc == null) {
                    return CalculatorEvaluation.ValidationError(
                        "Enter all components for at least one capacity: IC (VT+IRV), FRC (ERV+RV), VC (IRV+VT+ERV), or TLC (all 4). Missing inputs are never treated as 0.",
                        "أدخل كافة مكونات سعة واحدة على الأقل: IC (VT+IRV) أو FRC (ERV+RV) أو VC (IRV+VT+ERV) أو TLC (الأربعة كاملة)."
                    )
                }

                val bkEn = mutableListOf<String>()
                val bkAr = mutableListOf<String>()
                bkEn += if (ic != null) "IC (VT + IRV) = ${formatNumber(ic, 0)} mL" else "IC: not computed (requires both VT and IRV)"
                bkEn += if (frc != null) "FRC (ERV + RV) = ${formatNumber(frc, 0)} mL" else "FRC: not computed (requires both ERV and RV)"
                bkEn += if (vc != null) "VC (IRV + VT + ERV) = ${formatNumber(vc, 0)} mL" else "VC: not computed (requires IRV, VT, and ERV)"
                bkEn += if (tlc != null) "TLC (VC + RV) = ${formatNumber(tlc, 0)} mL" else "TLC: not computed (requires IRV, VT, ERV, and RV)"

                bkAr += if (ic != null) "IC (VT + IRV) = ${formatNumber(ic, 0)} مل" else "IC: لم تُحسب (تتطلب VT وIRV)"
                bkAr += if (frc != null) "FRC (ERV + RV) = ${formatNumber(frc, 0)} مل" else "FRC: لم تُحسب (تتطلب ERV وRV)"
                bkAr += if (vc != null) "VC (IRV + VT + ERV) = ${formatNumber(vc, 0)} مل" else "VC: لم تُحسب (تتطلب IRV وVT وERV)"
                bkAr += if (tlc != null) "TLC (VC + RV) = ${formatNumber(tlc, 0)} مل" else "TLC: لم تُحسب (تتطلب جميع المكونات الأربعة)"

                val (primaryVal, primaryUnit) = when {
                    tlc != null -> formatNumber(tlc, 0) to "mL (TLC)"
                    vc != null -> formatNumber(vc, 0) to "mL (VC)"
                    ic != null -> formatNumber(ic, 0) to "mL (IC)"
                    else -> formatNumber(frc!!, 0) to "mL (FRC)"
                }
                val secondaryPair = when {
                    tlc != null && vc != null -> formatNumber(vc, 0) to "mL (VC) | IC ${formatNumber(ic!!, 0)} | FRC ${formatNumber(frc!!, 0)}"
                    vc != null && ic != null -> formatNumber(ic, 0) to "mL (IC)"
                    else -> "" to ""
                }

                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = primaryVal,
                        primaryUnit = primaryUnit,
                        secondaryValueFormatted = secondaryPair.first,
                        secondaryUnit = secondaryPair.second,
                        breakdownEn = bkEn,
                        breakdownAr = bkAr,
                        interpretationEn = "Computed only capacities whose required component volumes were all explicitly entered.",
                        interpretationAr = "تم حساب السعات التي أُدخلت كافة مكوناتها فقط دون افتراض أي قيمة مفقودة كصفر."
                    )
                )
            }

            "o2_cylinder_e" -> evaluateCylinder(
                pressurePsi = req("pressure"),
                flowLMin = req("flow"),
                tankFactor = TANK_FACTOR_E_L_PER_PSI,
                cylinderLabel = "E",
                unitSystem = unitSystem,
                errorsEn = errorsEn,
                errorsAr = errorsAr
            )

            "o2_cylinder_hk" -> evaluateCylinder(
                pressurePsi = req("pressure"),
                flowLMin = req("flow"),
                tankFactor = TANK_FACTOR_HK_L_PER_PSI,
                cylinderLabel = "H/K",
                unitSystem = unitSystem,
                errorsEn = errorsEn,
                errorsAr = errorsAr
            )

            else -> null
        }
    }

    private fun evaluateCylinder(
        pressurePsi: Double?,
        flowLMin: Double?,
        tankFactor: Double,
        cylinderLabel: String,
        unitSystem: UnitSystem,
        errorsEn: MutableList<String>,
        errorsAr: MutableList<String>
    ): CalculatorEvaluation {
        if (errorsEn.isNotEmpty() || pressurePsi == null || flowLMin == null) {
            return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
        }
        val durationMin = (pressurePsi * tankFactor) / flowLMin
        val hrs = (durationMin / 60.0).toInt()
        val remMin = (durationMin % 60.0).toInt()
        val pressureKpa = CYLINDER_PRESSURE_PSI_KPA.toSi(pressurePsi)
        val flowLs = FLOW_LMIN_LS.toSi(flowLMin)
        val pNote = if (unitSystem == UnitSystem.SI) {
            "${formatNumber(pressureKpa, 1)} kPa (= ${formatNumber(pressurePsi, 1)} psi)"
        } else {
            "${formatNumber(pressurePsi, 1)} psi (= ${formatNumber(pressureKpa, 1)} kPa)"
        }
        return CalculatorEvaluation.Success(
            CalculatorResult(
                primaryValueFormatted = formatNumber(durationMin, 1),
                primaryUnit = "min (~${hrs}h ${remMin}m)",
                breakdownEn = listOf(
                    "Cylinder Size $cylinderLabel approximate tank factor: $tankFactor L/psi",
                    "Gauge pressure entered: $pNote",
                    "Flow entered: ${formatNumber(flowLMin, 1)} L/min (${formatDecimalTrimmed(flowLs, 3, 2)} L/s)",
                    "Raw duration = (${formatNumber(pressurePsi, 1)} * $tankFactor) / ${formatNumber(flowLMin, 1)} = ${formatNumber(durationMin, 1)} min (no reserve deducted)"
                ),
                breakdownAr = listOf(
                    "معامل الأسطوانة حجم $cylinderLabel التقريبي: $tankFactor L/psi",
                    "الضغط: $pNote",
                    "التدفق: ${formatNumber(flowLMin, 1)} لتر/د",
                    "المدة الحسابية الخام = ${formatNumber(durationMin, 1)} دقيقة (دون خصم احتياطي تلقائي)"
                ),
                interpretationEn = "Approximate raw cylinder duration using tank factor $tankFactor L/psi with zero safety reserve deducted. Tank factors are approximations.",
                interpretationAr = "المدة الحسابية التقريبية باستخدام المعامل $tankFactor L/psi دون خصم احتياطي أمان؛ المعاملات تقريبية."
            )
        )
    }
}
