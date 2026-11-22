package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.FIO2_FRACTION_OPEN
import com.example.domain.calculators.UnitConverters.FLOW_LMIN_LS
import com.example.domain.calculators.UnitConverters.HB_GDL_GL
import com.example.domain.calculators.UnitConverters.ML_PER_CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.PERCENT_UNIT
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.QUOTIENT_R
import com.example.domain.calculators.UnitConverters.YEARS_UNIT
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.formatValueForDisplay
import com.example.domain.calculators.UnitConverters.readRequired

internal object RespiratoryBatchBCalculators {

    val definitions: List<CalculatorDefinition> = listOf(
        // 41. Total Compliance (CT)
        CalculatorDefinition(
            id = "total_compliance",
            number = 41,
            abbreviation = "CT",
            nameEn = "Total Respiratory System Compliance (CT)",
            nameAr = "المطاوعة التنفسية الكلية (CT)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Combines lung compliance (CL) and chest wall compliance (Ccw) in series to compute total respiratory system compliance (CT).",
            purposeAr = "حساب المطاوعة التنفسية الكلية (CT) من مطاوعة الرئة (CL) ومطاوعة جدار الصدر (Ccw).",
            formulaEn = "1/CT = 1/CL + 1/Ccw; CT = (CL * Ccw) / (CL + Ccw) [mL/cmH2O]",
            formulaAr = "1/CT = 1/CL + 1/Ccw؛ إذن CT = (CL × Ccw) ÷ (CL + Ccw) [mL/cmH2O]",
            workedExampleEn = "CL = 200 mL/cmH2O, Ccw = 200 mL/cmH2O -> (200 * 200) / (200 + 200) = 100.0 mL/cmH2O.",
            workedExampleAr = "CL = 200، Ccw = 200 -> (200 × 200) ÷ 400 = 100.0 mL/cmH2O.",
            limitationsEn = "Assumes linear series elastance of lung and chest wall under passive static conditions with intact airway seal.",
            limitationsAr = "يفترض نموذج مرونة خطي متسلسل للرئة وجدار الصدر في ظروف سكونية سلبية دون تسريب.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials; Kacmarek RM et al., Egan's Fundamentals of Respiratory Care (reference to be verified).",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cl", "Lung Compliance (CL)", "مطاوعة الرئة (CL)", unitSpec = ML_PER_CMH2O_UNIT, minConventional = 0.0, maxConventional = 1000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("ccw", "Chest Wall Compliance (Ccw)", "مطاوعة جدار الصدر (Ccw)", unitSpec = ML_PER_CMH2O_UNIT, minConventional = 0.0, maxConventional = 1000.0, allowEqualityAtMin = false)
            )
        ),

        // 42. Calculated resistive pressure at spontaneous flow
        CalculatorDefinition(
            id = "resistive_pressure_spontaneous_flow",
            number = 42,
            abbreviation = "P res",
            nameEn = "Calculated resistive pressure at spontaneous flow",
            nameAr = "الضغط المقاوم المحسوب عند تدفق التنفس التلقائي",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Scales the measured mechanical resistive pressure drop (PIP - Pplat) from machine flow (Vmach) to spontaneous flow (Vspon).",
            purposeAr = "حساب الضغط المقاوم عند التدفق التلقائي (Vspon) انطلاقاً من فرق الضغط (PIP - Pplat) ومعدل التدفق الآلي (Vmach).",
            formulaEn = "P = ((PIP - Pplat) / Vmach) * Vspon [cmH2O]",
            formulaAr = "P = ((PIP - Pplat) ÷ Vmach) × Vspon [cmH2O]",
            workedExampleEn = "PIP = 35 cmH2O, Pplat = 25 cmH2O, Vmach = 60 L/min, Vspon = 30 L/min -> ((35 - 25) / 60) * 30 = 5.0 cmH2O.",
            workedExampleAr = "PIP = 35، Pplat = 25، Vmach = 60، Vspon = 30 -> 5.0 cmH2O.",
            limitationsEn = "Assumes constant linear airway resistance across both flow rates and identical flow units for Vmach and Vspon.",
            limitationsAr = "يفترض ثبات مقاومة المجرى الهوائي الخطية بين التدفقين واستخدام وحدة تدفق متطابقة لكل من Vmach وVspon.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pip", "Peak Inspiratory Pressure (PIP)", "ضغط الذروة الشهيقي (PIP)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 150.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة (Pplat)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 150.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("vmach", "Machine Inspiratory Flow (Vmach)", "التدفق الشهيقي الآلي (Vmach)", unitSpec = FLOW_LMIN_LS, minConventional = 0.0, maxConventional = 240.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("vspon", "Spontaneous Flow (Vspon)", "التدفق التلقائي (Vspon)", unitSpec = FLOW_LMIN_LS, minConventional = 0.0, maxConventional = 240.0, allowEqualityAtMin = false)
            )
        ),

        // 43. Alveolar Gas Equation (PAO2)
        CalculatorDefinition(
            id = "pao2_alveolar_gas",
            number = 43,
            abbreviation = "PAO2",
            nameEn = "Alveolar Gas Equation (PAO2)",
            nameAr = "معادلة الغاز السنخي (PAO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates alveolar partial pressure of oxygen (PAO2) from explicitly entered FiO2, barometric pressure, water vapor pressure, PaCO2, and respiratory quotient R.",
            purposeAr = "حساب الضغط الجزئي للأكسجين السنخي (PAO2) من القيم المدخلة مباشرة دون أي قيم افتراضية مسبقة.",
            formulaEn = "PAO2 = FiO2 * (Pb - PH2O) - (PaCO2 / R); FiO2 entered as decimal fraction (e.g., 0.21 for 21%)",
            formulaAr = "PAO2 = FiO2 × (Pb - PH2O) - (PaCO2 ÷ R)؛ وتُدخل FiO2 ككسر عشري (مثل 0.21 لـ 21%)",
            workedExampleEn = "FiO2 = 0.21, Pb = 760 mmHg, PH2O = 47 mmHg, PaCO2 = 40 mmHg, R = 0.8 -> 99.73 mmHg.",
            workedExampleAr = "FiO2 = 0.21، Pb = 760، PH2O = 47، PaCO2 = 40، R = 0.8 -> 99.73 mmHg.",
            limitationsEn = "Follows aa_gradient decimal-fraction convention for FiO2 (0 < FiO2 <= 1, not percent). Simplified form omits the small inspired-expired volume difference term.",
            limitationsAr = "يتبع طريقة إدخال FiO2 ككسر عشري كما في حاسبة A-a (وليس كنسبة مئوية). تستخدم المعادلة الصيغة المبسطة لحساب PAO2.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials (alveolar gas equation).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("fio2", "FiO2 (decimal fraction, e.g. 0.21 = 21%)", "FiO2 (كسر عشري، مثل 0.21 = 21%)", unitSpec = FIO2_FRACTION_OPEN, minConventional = 0.0, maxConventional = 1.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pb", "Barometric Pressure (Pb)", "الضغط الجوي (Pb)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 2000.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("ph2o", "Water Vapor Pressure (PH2O)", "ضغط بخار الماء (PH2O)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 500.0),
                CalculatorInputFieldSpec("paco2", "Arterial PaCO2", "الضغط الشرياني PaCO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 300.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("r", "Respiratory Quotient (R)", "المعامل التنفسي (R)", unitSpec = QUOTIENT_R, minConventional = 0.0, maxConventional = 3.0, allowEqualityAtMin = false)
            )
        ),

        // 44. FiO2 from Two Sources
        CalculatorDefinition(
            id = "fio2_two_sources",
            number = 44,
            abbreviation = "Mix FiO2",
            nameEn = "Mixed FiO2 from Two Sources",
            nameAr = "حساب FiO2 عند مزج مصدرين",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Computes the resulting oxygen percentage from mixing two gas streams with known oxygen fractions and flow rates.",
            purposeAr = "حساب نسبة الأكسجين المئوية الناتجة عن مزج تياري غاز بنسب وتدفقات معروفة.",
            formulaEn = "FiO2% = ((F1 * Q1 + F2 * Q2) / (Q1 + Q2)) * 100",
            formulaAr = "FiO2% = ((F1 × Q1 + F2 × Q2) ÷ (Q1 + Q2)) × 100",
            workedExampleEn = "F1 = 1.0, Q1 = 4 L/min, F2 = 0.21, Q2 = 6 L/min -> (4.0 + 1.26) / 10 = 52.6 %.",
            workedExampleAr = "F1 = 1.0، Q1 = 4، F2 = 0.21، Q2 = 6 -> 52.6%.",
            limitationsEn = "Assumes ideal gas mixing with zero room-air entrainment outside the two entered flows.",
            limitationsAr = "يفترض مزجاً مثالياً للغازات دون سحب هواء إضافي من المحيط الخارجي.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("f1", "Source 1 O2 Fraction (F1, e.g. 1.0)", "كسر الأكسجين للمصدر 1 (F1)", unitSpec = FIO2_FRACTION_OPEN, minConventional = 0.0, maxConventional = 1.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("q1", "Source 1 Flow Rate (Q1)", "تدفق المصدر 1 (Q1)", unitSpec = FLOW_LMIN_LS, minConventional = 0.0, maxConventional = 240.0),
                CalculatorInputFieldSpec("f2", "Source 2 O2 Fraction (F2, e.g. 0.21)", "كسر الأكسجين للمصدر 2 (F2)", unitSpec = FIO2_FRACTION_OPEN, minConventional = 0.0, maxConventional = 1.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("q2", "Source 2 Flow Rate (Q2)", "تدفق المصدر 2 (Q2)", unitSpec = FLOW_LMIN_LS, minConventional = 0.0, maxConventional = 240.0)
            )
        ),

        // 45. FiO2 for Desired PaO2 (Proportional)
        CalculatorDefinition(
            id = "fio2_for_desired_pao2_proportional",
            number = 45,
            abbreviation = "FiO2 Prop",
            nameEn = "FiO2 for Desired PaO2 (Proportional Relation)",
            nameAr = "حساب FiO2 لقيمة PaO2 المطلوبة (علاقة تناسبية)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates proportional FiO2 under the assumption of a constant PaO2/FiO2 ratio.",
            purposeAr = "حساب قيمة FiO2 التناسبية بافتراض ثبات نسبة PaO2/FiO2.",
            formulaEn = "FiO2_new = FiO2_current * (PaO2_desired / PaO2_current)",
            formulaAr = "FiO2_new = FiO2_current × (PaO2_desired ÷ PaO2_current)",
            workedExampleEn = "FiO2_current = 0.40, PaO2_current = 60 mmHg, PaO2_desired = 90 mmHg -> 0.60 (60.0 %).",
            workedExampleAr = "FiO2 = 0.40، PaO2 الحالي 60، المطلوب 90 -> 0.60 (60.0%).",
            limitationsEn = "Assumes PaO2/FiO2 remains constant and ignores intrapulmonary shunt or V/Q changes. Rejects results exceeding 1.0 (100 %).",
            limitationsAr = "يفترض ثبات نسبة PaO2/FiO2؛ ويرفض أي نتيجة تتجاوز 1.0 (100%) دون تقليصها صامتاً.",
            primaryReference = "Cairo JM, Pilbeam's Mechanical Ventilation; Kacmarek RM et al., Egan's Fundamentals of Respiratory Care (reference to be verified).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("fio2_current", "Current FiO2 (decimal fraction, 0 < x <= 1)", "قيمة FiO2 الحالية (كسر عشري)", unitSpec = FIO2_FRACTION_OPEN, minConventional = 0.0, maxConventional = 1.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pao2_current", "Current PaO2", "قيمة PaO2 الحالية", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 800.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pao2_desired", "Desired PaO2 (Arithmetic Input)", "قيمة PaO2 المطلوبة حسابياً", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 800.0, allowEqualityAtMin = false)
            )
        ),

        // 46. FiO2 for Desired PaO2 (COPD Rule)
        CalculatorDefinition(
            id = "fio2_for_desired_pao2_copd_rule",
            number = 46,
            abbreviation = "FiO2 COPD",
            nameEn = "FiO2 for Desired PaO2 (COPD Rule)",
            nameAr = "تقدير FiO2 لقيمة PaO2 المطلوبة (قاعدة COPD)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Applies the approximate clinical rule of thumb estimating 3 mmHg increase in PaO2 per 1 % increase in FiO2 above 21 %.",
            purposeAr = "تطبيق قاعدة سريرية تقريبية تقدر زيادة PaO2 بنحو 3 mmHg لكل زيادة بمقدار 1% في FiO2 فوق 21%.",
            formulaEn = "FiO2% = 21 + (PaO2_desired [mmHg] - PaO2_room_air [mmHg]) / 3",
            formulaAr = "FiO2% = 21 + (PaO2 المطلوب [mmHg] - PaO2 على هواء الغرفة [mmHg]) ÷ 3",
            workedExampleEn = "Room-air PaO2 = 45 mmHg, Desired PaO2 = 60 mmHg -> 21 + (60 - 45) / 3 = 26.0 %.",
            workedExampleAr = "PaO2 على هواء الغرفة = 45، المطلوب = 60 -> 26.0%.",
            limitationsEn = "Approximate clinical rule of thumb only; rejects results below 21 % or above 100 % without clamping.",
            limitationsAr = "قاعدة سريرية تقريبية فقط؛ وترفض القيم أقل من 21% أو أعلى من 100% دون تعديل قسري.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            customResultLabelEn = "Approximate clinical rule of thumb",
            customResultLabelAr = "قاعدة سريرية تقريبية",
            inputs = listOf(
                CalculatorInputFieldSpec("pao2_room_air", "Room-Air PaO2", "قيمة PaO2 على هواء الغرفة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 300.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("pao2_desired", "Desired PaO2 (Arithmetic Input)", "قيمة PaO2 المطلوبة حسابياً", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 700.0, allowEqualityAtMin = false)
            )
        ),

        // 47. PaO2 by Age
        CalculatorDefinition(
            id = "pao2_by_age",
            number = 47,
            abbreviation = "PaO2(Age)",
            nameEn = "Age-Based PaO2 Linear Regression",
            nameAr = "حساب PaO2 المرجعي وفق العمر",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates a posture-specific adult room-air PaO2 regression reference value from age and supine or sitting position.",
            purposeAr = "حساب قيمة مرجعية لـ PaO2 عند البالغين من معادلة الانحدار حسب العمر والوضعية (استلقاء أو جلوس).",
            formulaEn = "Supine: 103.5 - (0.42 * age); Sitting: 104.2 - (0.27 * age) [mmHg]",
            formulaAr = "الاستلقاء: 103.5 - (0.42 × العمر)؛ الجلوس: 104.2 - (0.27 × العمر) [mmHg]",
            workedExampleEn = "Age = 60 yr: Supine -> 78.3 mmHg (10.44 kPa); Sitting -> 88.0 mmHg (11.73 kPa).",
            workedExampleAr = "العمر 60 سنة: استلقاء -> 78.3 mmHg؛ جلوس -> 88.0 mmHg.",
            limitationsEn = "Calculated reference value from the stated linear regression on room air at sea level; not an individual oxygenation goal or clinical boundary.",
            limitationsAr = "قيمة مرجعية محسوبة من معادلة الانحدار المذكورة على هواء الغرفة عند مستوى سطح البحر، وليست هدفاً علاجياً.",
            primaryReference = "reference to be verified",
            supportsUnitToggle = false,
            verified = false,
            isPureArithmeticRelation = true,
            customResultLabelEn = "Calculated reference value from the stated regression",
            customResultLabelAr = "قيمة مرجعية محسوبة من معادلة الانحدار المذكورة",
            inputs = listOf(
                CalculatorInputFieldSpec("age", "Age (years, 0 < age <= 120)", "العمر (بالسنوات، 0 < العمر <= 120)", unitSpec = YEARS_UNIT, minConventional = 0.0, maxConventional = 120.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec(
                    id = "position",
                    labelEn = "Body Position (Select Supine or Sitting)",
                    labelAr = "وضعية الجسم (اختر استلقاء أو جلوس)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("SUPINE", "Supine", "مستلقٍ (Supine)"),
                        ChoiceOption("SITTING", "Sitting", "جالس (Sitting)")
                    ),
                    defaultValue = ""
                )
            )
        ),

        // 48. End-Capillary Oxygen Content (CcO2)
        CalculatorDefinition(
            id = "cco2_end_capillary",
            number = 48,
            abbreviation = "CcO2",
            nameEn = "End-Capillary Oxygen Content (CcO2)",
            nameAr = "محتوى الأكسجين الشعيري النهائي (CcO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates pulmonary end-capillary blood oxygen content from hemoglobin, end-capillary saturation (ScO2), and PAO2.",
            purposeAr = "حساب محتوى الأكسجين في الدم الشعيري الرئوي النهائي من الهيموغلوبين وScO2 وPAO2.",
            formulaEn = "CcO2 = (1.34 * Hb [g/dL] * (ScO2 [%] / 100)) + (0.003 * PAO2 [mmHg]) [mL/dL]",
            formulaAr = "CcO2 = (1.34 × Hb × (ScO2 ÷ 100)) + (0.003 × PAO2) [mL/dL]",
            workedExampleEn = "Hb = 15 g/dL, ScO2 = 100 %, PAO2 = 100 mmHg -> 20.1 + 0.3 = 20.4 mL/dL.",
            workedExampleAr = "Hb = 15، ScO2 = 100%، PAO2 = 100 -> 20.4 mL/dL.",
            limitationsEn = "Assumes end-capillary PO2 equilibrates completely with alveolar PAO2, Hb oxygen capacity of 1.34 mL/g, and plasma solubility of 0.003 mL/(dL·mmHg).",
            limitationsAr = "يفترض تساوي الضغط الشعيري النهائي مع الضغط السنخي PAO2، ومعامل ارتباط 1.34، وذوبانية 0.003.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials (reference to be verified).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("hb", "Hemoglobin (Hb)", "الهيموغلوبين (Hb)", unitSpec = HB_GDL_GL, minConventional = 0.0, maxConventional = 35.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("sco2", "End-Capillary O2 Saturation (ScO2)", "تشبع الأكسجين الشعيري النهائي (ScO2)", unitSpec = PERCENT_UNIT, minConventional = 0.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("pao2", "Alveolar Oxygen Tension (PAO2)", "ضغط الأكسجين السنخي (PAO2)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 900.0)
            )
        ),

        // 49. Mixed Venous Oxygen Content (CvO2)
        CalculatorDefinition(
            id = "cvo2_mixed_venous",
            number = 49,
            abbreviation = "CvO2",
            nameEn = "Mixed Venous Oxygen Content (CvO2)",
            nameAr = "محتوى الأكسجين الوريدي المختلط (CvO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Calculates mixed venous blood oxygen content from hemoglobin, SvO2, and mixed venous PvO2.",
            purposeAr = "حساب محتوى الأكسجين في الدم الوريدي المختلط من الهيموغلوبين وSvO2 وPvO2.",
            formulaEn = "CvO2 = (1.34 * Hb [g/dL] * (SvO2 [%] / 100)) + (0.003 * PvO2 [mmHg]) [mL/dL]",
            formulaAr = "CvO2 = (1.34 × Hb × (SvO2 ÷ 100)) + (0.003 × PvO2) [mL/dL]",
            workedExampleEn = "Hb = 15 g/dL, SvO2 = 75 %, PvO2 = 40 mmHg -> 15.075 + 0.12 = 15.195 (display 15.2) mL/dL.",
            workedExampleAr = "Hb = 15، SvO2 = 75%، PvO2 = 40 -> 15.195 (تُعرض 15.2) mL/dL.",
            limitationsEn = "Assumes true pulmonary-artery mixed venous sampling, Hb capacity of 1.34 mL/g, and plasma solubility of 0.003 mL/(dL·mmHg).",
            limitationsAr = "يفترض عينة وريدية مختلطة من الشريان الرئوي ومعامل ارتباط 1.34 وذوبانية 0.003.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials (reference to be verified).",
            supportsUnitToggle = true,
            verified = false,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("hb", "Hemoglobin (Hb)", "الهيموغلوبين (Hb)", unitSpec = HB_GDL_GL, minConventional = 0.0, maxConventional = 35.0, allowEqualityAtMin = false),
                CalculatorInputFieldSpec("svo2", "Mixed Venous O2 Saturation (SvO2)", "تشبع الأكسجين الوريدي المختلط (SvO2)", unitSpec = PERCENT_UNIT, minConventional = 0.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("pvo2", "Mixed Venous Oxygen Tension (PvO2)", "ضغط الأكسجين الوريدي المختلط (PvO2)", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 900.0)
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
            "total_compliance" -> {
                val cl = req("cl")
                val ccw = req("ccw")
                if (errorsEn.isNotEmpty() || cl == null || ccw == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val denom = cl + ccw
                if (denom <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "CL + Ccw must be strictly greater than zero.",
                        "يجب أن يكون مجموع CL + Ccw أكبر من الصفر."
                    )
                }
                val ct = (cl * ccw) / denom
                if (ct <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated total compliance must be positive.",
                        "يجب أن تكون المطاوعة الكلية المحسوبة موجبة."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(ct, 1),
                        primaryUnit = "mL/cmH2O",
                        breakdownEn = listOf(
                            "1/CT = 1/${formatNumber(cl, 1)} + 1/${formatNumber(ccw, 1)} = ${formatNumber(1.0 / ct, 4)} cmH2O/mL",
                            "CT = (${formatNumber(cl, 1)} * ${formatNumber(ccw, 1)}) / (${formatNumber(cl, 1)} + ${formatNumber(ccw, 1)}) = ${formatNumber(ct, 1)} mL/cmH2O",
                            "Assumption: Linear series elastance of lung and chest wall under passive static conditions."
                        ),
                        breakdownAr = listOf(
                            "1/CT = 1/${formatNumber(cl, 1)} + 1/${formatNumber(ccw, 1)}",
                            "CT = ${formatNumber(ct, 1)} mL/cmH2O",
                            "الافتراض: نموذج مرونة خطي متسلسل للرئة وجدار الصدر في ظروف سكونية سلبية."
                        ),
                        interpretationEn = "Calculated arithmetic series total respiratory compliance (CT).",
                        interpretationAr = "القيمة الحسابية للمطاوعة التنفسية الكلية (CT) وفق النموذج المتسلسل."
                    )
                )
            }

            "resistive_pressure_spontaneous_flow" -> {
                val pip = req("pip")
                val pplat = req("pplat")
                val vMach = req("vmach")
                val vSpon = req("vspon")
                if (errorsEn.isNotEmpty() || pip == null || pplat == null || vMach == null || vSpon == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pip < pplat) {
                    return CalculatorEvaluation.ValidationError(
                        "Peak Inspiratory Pressure (PIP) must be >= Plateau Pressure (Pplat).",
                        "يجب أن يكون ضغط الذروة (PIP) مساوياً أو أكبر من ضغط الهضبة (Pplat)."
                    )
                }
                val pRes = ((pip - pplat) / vMach) * vSpon
                if (pRes < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated resistive pressure cannot be negative.",
                        "لا يمكن أن يكون الضغط المقاوم المحسوب سالباً."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pRes, 1),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf(
                            "Resistive drop at machine flow (PIP - Pplat) = ${formatNumber(pip - pplat, 1)} cmH2O",
                            "P = ((${formatNumber(pip, 1)} - ${formatNumber(pplat, 1)}) / ${formatNumber(vMach, 1)}) * ${formatNumber(vSpon, 1)} = ${formatNumber(pRes, 1)} cmH2O",
                            "Assumptions: Constant linear airway resistance; identical flow unit used for both Vmach and Vspon."
                        ),
                        breakdownAr = listOf(
                            "فرق الضغط المقاوم عند التدفق الآلي = ${formatNumber(pip - pplat, 1)} cmH2O",
                            "P = ${formatNumber(pRes, 1)} cmH2O",
                            "الافتراضات: ثبات مقاومة المجرى الهوائي الخطية، واستخدام نفس وحدة التدفق لكلا التدفقين."
                        ),
                        interpretationEn = "Calculated resistive pressure scaled linearly to spontaneous flow.",
                        interpretationAr = "الضغط المقاوم المحسوب خطياً عند تدفق التنفس التلقائي."
                    )
                )
            }

            "pao2_alveolar_gas" -> {
                val fio2 = req("fio2")
                val pb = req("pb")
                val ph2o = req("ph2o")
                val paco2 = req("paco2")
                val r = req("r")
                if (errorsEn.isNotEmpty() || fio2 == null || pb == null || ph2o == null || paco2 == null || r == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (ph2o >= pb) {
                    return CalculatorEvaluation.ValidationError(
                        "Water vapor pressure (PH2O) must be strictly less than barometric pressure (Pb).",
                        "يجب أن يكون ضغط بخار الماء (PH2O) أقل تماماً من الضغط الجوي (Pb)."
                    )
                }
                val pao2MmHg = fio2 * (pb - ph2o) - (paco2 / r)
                if (pao2MmHg < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated PAO2 is negative (${formatNumber(pao2MmHg, 2)} mmHg), which is physically impossible.",
                        "القيمة المحسوبة لضغط PAO2 سالبة، وهي غير ممكنة فيزيائياً."
                    )
                }
                val pao2Kpa = formatValueForDisplay(pao2MmHg, PRESSURE_MMHG_KPA, UnitSystem.SI)
                val (primaryVal, primaryUnit, secVal, secUnit) = if (unitSystem == UnitSystem.SI) {
                    listOf(formatNumber(pao2Kpa, 2), "kPa", formatNumber(pao2MmHg, 2), "mmHg")
                } else {
                    listOf(formatNumber(pao2MmHg, 2), "mmHg", formatNumber(pao2Kpa, 2), "kPa")
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = primaryVal,
                        primaryUnit = primaryUnit,
                        secondaryValueFormatted = secVal,
                        secondaryUnit = secUnit,
                        breakdownEn = listOf(
                            "FiO2 decimal fraction entered = ${formatNumber(fio2, 2)} (${formatNumber(fio2 * 100.0, 1)}%)",
                            "PIO2 = ${formatNumber(fio2, 2)} * (${formatNumber(pb, 1)} - ${formatNumber(ph2o, 1)}) = ${formatNumber(fio2 * (pb - ph2o), 2)} mmHg",
                            "PAO2 = ${formatNumber(pao2MmHg, 2)} mmHg (${formatNumber(pao2Kpa, 2)} kPa)",
                            "Assumptions: Simplified alveolar gas equation assuming steady-state R and decimal fraction FiO2 convention (matching A-a gradient)."
                        ),
                        breakdownAr = listOf(
                            "FiO2 المدخلة ككسر عشري = ${formatNumber(fio2, 2)} (${formatNumber(fio2 * 100.0, 1)}%)",
                            "PAO2 = ${formatNumber(pao2MmHg, 2)} mmHg (${formatNumber(pao2Kpa, 2)} kPa)",
                            "الافتراضات: الصيغة المبسطة لمعادلة الغاز السنخي مع ثبات R وإدخال FiO2 ككسر عشري."
                        ),
                        interpretationEn = "Calculated alveolar oxygen partial pressure (PAO2) from entered gas parameters.",
                        interpretationAr = "قيمة الضغط الجزئي للأكسجين السنخي المحسوبة من المعطيات المدخلة."
                    )
                )
            }

            "fio2_two_sources" -> {
                val f1 = req("f1")
                val q1 = req("q1")
                val f2 = req("f2")
                val q2 = req("q2")
                if (errorsEn.isNotEmpty() || f1 == null || q1 == null || f2 == null || q2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val qTotal = q1 + q2
                if (qTotal <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Total flow (Q1 + Q2) must be strictly greater than zero.",
                        "يجب أن يكون مجموع التدفقين (Q1 + Q2) أكبر من الصفر."
                    )
                }
                val fio2Frac = (f1 * q1 + f2 * q2) / qTotal
                if (fio2Frac < 0.0 || fio2Frac > 1.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Resulting FiO2 fraction (${formatNumber(fio2Frac, 3)}) is outside [0, 1].",
                        "الكسر الناتج لـ FiO2 خارج النطاق الفيزيائي [0, 1]."
                    )
                }
                val pct = fio2Frac * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "%",
                        secondaryValueFormatted = formatNumber(fio2Frac, 3),
                        secondaryUnit = "fraction",
                        breakdownEn = listOf(
                            "Total flow (Q1 + Q2) = ${formatNumber(qTotal, 1)} L/min",
                            "Mixed FiO2 = (${formatNumber(f1, 2)}*${formatNumber(q1, 1)} + ${formatNumber(f2, 2)}*${formatNumber(q2, 1)}) / ${formatNumber(qTotal, 1)} = ${formatNumber(pct, 1)} % (${formatNumber(fio2Frac, 3)} fraction)",
                            "Assumption: Ideal gas mixing with no room-air entrainment."
                        ),
                        breakdownAr = listOf(
                            "مجموع التدفق = ${formatNumber(qTotal, 1)} لتر/د",
                            "FiO2 الناتج = ${formatNumber(pct, 1)}% (${formatNumber(fio2Frac, 3)})",
                            "الافتراض: مزج مثالي للغازات دون سحب هواء من الغرفة."
                        ),
                        interpretationEn = "Calculated arithmetic oxygen percentage from two ideal gas sources.",
                        interpretationAr = "نسبة الأكسجين المئوية المحسوبة من مزج مصدرين مثاليين."
                    )
                )
            }

            "fio2_for_desired_pao2_proportional" -> {
                val fio2Cur = req("fio2_current")
                val pao2Cur = req("pao2_current")
                val pao2Des = req("pao2_desired")
                if (errorsEn.isNotEmpty() || fio2Cur == null || pao2Cur == null || pao2Des == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val fio2New = fio2Cur * (pao2Des / pao2Cur)
                if (fio2New > 1.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated FiO2 (${formatNumber(fio2New * 100.0, 1)} %) exceeds 100 % (fraction > 1.0), which is physically impossible at 1 atm.",
                        "قيمة FiO2 المحسوبة تتجاوز 100% (أكبر من 1.0)، وهو أمر غير ممكن فيزيائياً."
                    )
                }
                if (fio2New <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated FiO2 must be positive.",
                        "يجب أن تكون قيمة FiO2 المحسوبة موجبة."
                    )
                }
                val pUnit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
                val curDisp = formatValueForDisplay(pao2Cur, PRESSURE_MMHG_KPA, unitSystem)
                val desDisp = formatValueForDisplay(pao2Des, PRESSURE_MMHG_KPA, unitSystem)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(fio2New, 2),
                        primaryUnit = "fraction",
                        secondaryValueFormatted = formatNumber(fio2New * 100.0, 1),
                        secondaryUnit = "%",
                        breakdownEn = listOf(
                            "FiO2_new = ${formatNumber(fio2Cur, 2)} * (${formatNumber(desDisp, 2)} $pUnit / ${formatNumber(curDisp, 2)} $pUnit) = ${formatNumber(fio2New, 2)} (${formatNumber(fio2New * 100.0, 1)} %)",
                            "Assumption: PaO2/FiO2 ratio stays constant across the entered values."
                        ),
                        breakdownAr = listOf(
                            "FiO2 الجديد = ${formatNumber(fio2Cur, 2)} × (${formatNumber(desDisp, 2)} ÷ ${formatNumber(curDisp, 2)}) = ${formatNumber(fio2New, 2)} (${formatNumber(fio2New * 100.0, 1)}%)",
                            "الافتراض: بقاء نسبة PaO2/FiO2 ثابتة بين القيمتين."
                        ),
                        interpretationEn = "Proportional arithmetic FiO2 relation assuming constant PaO2/FiO2.",
                        interpretationAr = "علاقة تناسبية حسابية لـ FiO2 بافتراض ثبات نسبة PaO2/FiO2."
                    )
                )
            }

            "fio2_for_desired_pao2_copd_rule" -> {
                val pao2Room = req("pao2_room_air")
                val pao2Des = req("pao2_desired")
                if (errorsEn.isNotEmpty() || pao2Room == null || pao2Des == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val fio2Pct = 21.0 + (pao2Des - pao2Room) / 3.0
                if (fio2Pct < 21.0 || fio2Pct > 100.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated FiO2 (${formatNumber(fio2Pct, 1)} %) falls outside valid atmospheric oxygen range 21 %..100 %.",
                        "قيمة FiO2 المحسوبة (${formatNumber(fio2Pct, 1)}%) تقع خارج النطاق الممكن 21%..100%."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(fio2Pct, 1),
                        primaryUnit = "%",
                        secondaryValueFormatted = formatNumber(fio2Pct / 100.0, 2),
                        secondaryUnit = "fraction",
                        breakdownEn = listOf(
                            "Approximate clinical rule of thumb (dividing mmHg delta by 3):",
                            "FiO2% = 21 + (${formatNumber(pao2Des, 1)} mmHg - ${formatNumber(pao2Room, 1)} mmHg) / 3 = ${formatNumber(fio2Pct, 1)} %",
                            "Assumption: Approximate 3 mmHg rise in PaO2 per 1 % FiO2 increment above room air (21 %) in COPD."
                        ),
                        breakdownAr = listOf(
                            "قاعدة سريرية تقريبية (التحويل إلى mmHg ثم القسمة على 3):",
                            "FiO2% = 21 + (${formatNumber(pao2Des, 1)} - ${formatNumber(pao2Room, 1)}) ÷ 3 = ${formatNumber(fio2Pct, 1)}%",
                            "الافتراض: تقدير تقريبي لارتفاع PaO2 بنحو 3 mmHg لكل 1% زيادة في FiO2 فوق هواء الغرفة."
                        ),
                        interpretationEn = "Approximate clinical rule of thumb for COPD oxygen estimation (not an individualized prescription).",
                        interpretationAr = "قاعدة سريرية تقريبية لتقدير FiO2 في حالات COPD وليست وصفة علاجية فردية."
                    )
                )
            }

            "pao2_by_age" -> {
                val age = req("age")
                val pos = inputs["position"]?.trim().orEmpty()
                if (pos != "SUPINE" && pos != "SITTING") {
                    errorsEn += "Please select body position (Supine or Sitting)."
                    errorsAr += "يرجى اختيار وضعية الجسم (مستلقٍ أو جالس)."
                }
                if (errorsEn.isNotEmpty() || age == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val pao2MmHg = if (pos == "SUPINE") {
                    103.5 - (0.42 * age)
                } else {
                    104.2 - (0.27 * age)
                }
                if (pao2MmHg < 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Calculated regression value is negative, which is physically impossible.",
                        "القيمة المحسوبة من المعادلة سالبة، وهي غير ممكنة فيزيائياً."
                    )
                }
                val pao2Kpa = formatValueForDisplay(pao2MmHg, PRESSURE_MMHG_KPA, UnitSystem.SI)
                val equationUsed = if (pos == "SUPINE") {
                    "103.5 - (0.42 * ${formatNumber(age, 1)})"
                } else {
                    "104.2 - (0.27 * ${formatNumber(age, 1)})"
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pao2MmHg, 1),
                        primaryUnit = "mmHg",
                        secondaryValueFormatted = formatNumber(pao2Kpa, 2),
                        secondaryUnit = "kPa",
                        breakdownEn = listOf(
                            "Position: ${if (pos == "SUPINE") "Supine" else "Sitting"}",
                            "Regression: $equationUsed = ${formatNumber(pao2MmHg, 1)} mmHg (${formatNumber(pao2Kpa, 2)} kPa)",
                            "Assumption: Sea-level room-air adult linear regression; statistical reference value only, never a clinical goal."
                        ),
                        breakdownAr = listOf(
                            "الوضعية: ${if (pos == "SUPINE") "مستلقٍ" else "جالس"}",
                            "قيمة معادلة الانحدار: ${formatNumber(pao2MmHg, 1)} mmHg (${formatNumber(pao2Kpa, 2)} kPa)",
                            "الافتراض: معادلة انحدار خطية على هواء الغرفة عند مستوى سطح البحر؛ قيمة مرجعية فقط."
                        ),
                        interpretationEn = "Calculated reference value from the stated linear age-position regression.",
                        interpretationAr = "قيمة مرجعية محسوبة من معادلة الانحدار المذكورة حسب العمر والوضعية."
                    )
                )
            }

            "cco2_end_capillary" -> evaluateOxygenContent(
                hb = req("hb"),
                satPct = req("sco2"),
                po2MmHg = req("pao2"),
                satLabel = "ScO2",
                po2Label = "PAO2",
                assumptionEn = "Assumption: End-capillary PO2 taken equal to alveolar PAO2 (1.34 mL O2/g Hb, 0.003 solubility).",
                assumptionAr = "الافتراض: أُخذ الضغط الشعيري النهائي مساوياً للضغط السنخي PAO2 (مع 1.34 و0.003).",
                interpEn = "Calculated arithmetic end-capillary oxygen content (CcO2).",
                interpAr = "القيمة المحسوبة لمحتوى الأكسجين الشعيري النهائي (CcO2).",
                unitSystem = unitSystem,
                errorsEn = errorsEn,
                errorsAr = errorsAr
            )

            "cvo2_mixed_venous" -> evaluateOxygenContent(
                hb = req("hb"),
                satPct = req("svo2"),
                po2MmHg = req("pvo2"),
                satLabel = "SvO2",
                po2Label = "PvO2",
                assumptionEn = "Assumption: True pulmonary-artery mixed venous sample (1.34 mL O2/g Hb, 0.003 solubility).",
                assumptionAr = "الافتراض: عينة وريدية مختلطة حقيقية من الشريان الرئوي (مع 1.34 و0.003).",
                interpEn = "Calculated arithmetic mixed venous oxygen content (CvO2).",
                interpAr = "القيمة المحسوبة لمحتوى الأكسجين الوريدي المختلط (CvO2).",
                unitSystem = unitSystem,
                errorsEn = errorsEn,
                errorsAr = errorsAr
            )

            else -> null
        }
    }

    private fun evaluateOxygenContent(
        hb: Double?,
        satPct: Double?,
        po2MmHg: Double?,
        satLabel: String,
        po2Label: String,
        assumptionEn: String,
        assumptionAr: String,
        interpEn: String,
        interpAr: String,
        unitSystem: UnitSystem,
        errorsEn: MutableList<String>,
        errorsAr: MutableList<String>
    ): CalculatorEvaluation {
        if (errorsEn.isNotEmpty() || hb == null || satPct == null || po2MmHg == null) {
            return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
        }
        val bound = 1.34 * hb * (satPct / 100.0)
        val dissolved = 0.003 * po2MmHg
        val total = bound + dissolved
        if (total < 0.0) {
            return CalculatorEvaluation.ValidationError(
                "Calculated oxygen content cannot be negative.",
                "لا يمكن أن يكون محتوى الأكسجين المحسوب سالباً."
            )
        }
        val hbDisp = formatValueForDisplay(hb, HB_GDL_GL, unitSystem)
        val hbUnit = HB_GDL_GL.unitFor(unitSystem)
        val po2Disp = formatValueForDisplay(po2MmHg, PRESSURE_MMHG_KPA, unitSystem)
        val po2Unit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
        return CalculatorEvaluation.Success(
            CalculatorResult(
                primaryValueFormatted = formatNumber(total, 1),
                primaryUnit = "mL/dL",
                breakdownEn = listOf(
                    "Inputs: Hb ${formatNumber(hbDisp, 1)} $hbUnit, $satLabel ${formatNumber(satPct, 1)} %, $po2Label ${formatNumber(po2Disp, 1)} $po2Unit",
                    "Hb-bound O2 = ${formatNumber(bound, 3)} mL/dL; Dissolved O2 = ${formatNumber(dissolved, 3)} mL/dL",
                    "Exact arithmetic value = ${formatNumber(total, 3)} mL/dL (display ${formatNumber(total, 1)} mL/dL)",
                    assumptionEn
                ),
                breakdownAr = listOf(
                    "المدخلات: Hb ${formatNumber(hbDisp, 1)} $hbUnit، $satLabel ${formatNumber(satPct, 1)}%، $po2Label ${formatNumber(po2Disp, 1)} $po2Unit",
                    "القيمة الحسابية الدقيقة = ${formatNumber(total, 3)} mL/dL (تُعرض ${formatNumber(total, 1)} mL/dL)",
                    assumptionAr
                ),
                interpretationEn = interpEn,
                interpretationAr = interpAr
            )
        )
    }
}
