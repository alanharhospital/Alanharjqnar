package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.BEATS_MIN
import com.example.domain.calculators.UnitConverters.BILIRUBIN_MGDL_UMOL
import com.example.domain.calculators.UnitConverters.BREATHS_MIN
import com.example.domain.calculators.UnitConverters.BUN_MGDL_UREA_MMOLL
import com.example.domain.calculators.UnitConverters.CREATININE_MGDL_UMOL
import com.example.domain.calculators.UnitConverters.ELECTROLYTE_MEQ_MMOL
import com.example.domain.calculators.UnitConverters.FIO2_FRACTION
import com.example.domain.calculators.UnitConverters.HEIGHT_IN_CM
import com.example.domain.calculators.UnitConverters.MS_UNIT
import com.example.domain.calculators.UnitConverters.PERCENT_UNIT
import com.example.domain.calculators.UnitConverters.PLATELETS_K_UL_SI
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.TEMP_C_F
import com.example.domain.calculators.UnitConverters.VOLUME_ML
import com.example.domain.calculators.UnitConverters.WBC_K_UL_SI
import com.example.domain.calculators.UnitConverters.WEIGHT_KG
import com.example.domain.calculators.UnitConverters.YEARS_UNIT
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.readBoolean
import com.example.domain.calculators.UnitConverters.readOptional
import com.example.domain.calculators.UnitConverters.readRequired
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

internal object GeneralAndSeverityCalculators {

    val definitions: List<CalculatorDefinition> = listOf(
        // 17. Mean Arterial Pressure (MAP)
        CalculatorDefinition(
            id = "map",
            number = 17,
            abbreviation = "MAP",
            nameEn = "Mean Arterial Pressure (MAP)",
            nameAr = "متوسط الضغط الشرياني (MAP)",
            category = CalculatorCategory.GENERAL,
            purposeEn = "Approximates average arterial perfusion pressure across the cardiac cycle from systolic and diastolic cuff or arterial measurements.",
            purposeAr = "تقدير متوسط ضغط التروية الشرياني خلال الدورة القلبية من الضغط الانقباضي والانبساطي.",
            formulaEn = "MAP = (SBP + 2 × DBP) / 3",
            formulaAr = "MAP = (الضغط الانقباضي + 2 × الضغط الانبساطي) ÷ 3",
            workedExampleEn = "SBP = 120 mmHg, DBP = 75 mmHg -> (120 + 150) / 3 = 90.0 mmHg.",
            workedExampleAr = "الضغط 120/75 mmHg -> (120 + 150) ÷ 3 = 90.0 mmHg.",
            limitationsEn = "Assumes one-third systole and two-thirds diastole; during marked tachycardia, invasive arterial line tracing provides direct integrated MAP.",
            limitationsAr = "تفترض الصيغة ثلث انقباض وثلثي انبساط؛ وتقل دقتها عند تسرع القلب الشديد مقارنة بالقياس الشرياني المباشر.",
            primaryReference = "Guyton AC, Hall JE. Textbook of Medical Physiology.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("sbp", "Systolic BP (SBP)", "ضغط الدم الانقباضي", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 30.0, maxConventional = 320.0),
                CalculatorInputFieldSpec("dbp", "Diastolic BP (DBP)", "ضغط الدم الانبساطي", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 15.0, maxConventional = 220.0)
            )
        ),

        // 18. BMI & BSA
        CalculatorDefinition(
            id = "bmi_bsa",
            number = 18,
            abbreviation = "BMI/BSA",
            nameEn = "Body Mass Index (BMI) & Body Surface Area (BSA)",
            nameAr = "مؤشر كتلة الجسم ومساحة سطح الجسم",
            category = CalculatorCategory.GENERAL,
            purposeEn = "Computes Quetelet BMI and Mosteller Body Surface Area from measured height and weight.",
            purposeAr = "حساب مؤشر كتلة الجسم (BMI) ومساحة سطح الجسم وفق معادلة موستيلر.",
            formulaEn = "BMI = Weight [kg] / (Height [m])²; BSA (Mosteller) = √((Height [cm] × Weight [kg]) / 3600)",
            formulaAr = "BMI = الوزن ÷ (الطول بالمتر)²؛ مساحة سطح الجسم = الجذر التربيعي لـ ((الطول سم × الوزن كغ) ÷ 3600)",
            workedExampleEn = "Weight = 70 kg, Height = 175 cm -> BMI = 22.9 kg/m²; BSA = 1.84 m².",
            workedExampleAr = "الوزن 70 كغ، الطول 175 سم -> BMI = 22.9 kg/m² و BSA = 1.84 m².",
            limitationsEn = "BMI does not distinguish muscle mass from adiposity or fluid overload (edema/ascites); Mosteller BSA assumes standard body proportionality.",
            limitationsAr = "لا يميز BMI بين الكتلة العضلية والدهون أو احتباس السوائل في العناية المركزة.",
            primaryReference = "WHO Obesity Classification 2000; Mosteller RD, N Engl J Med 1987;317(17):1098.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("weight_kg", "Actual Body Weight", "الوزن الفعلي", unitSpec = WEIGHT_KG, minConventional = 2.0, maxConventional = 400.0),
                CalculatorInputFieldSpec("height_cm", "Height", "الطول", unitSpec = HEIGHT_IN_CM, minConventional = 40.0, maxConventional = 250.0)
            )
        ),

        // 19. Glasgow Coma Scale (GCS)
        CalculatorDefinition(
            id = "gcs",
            number = 19,
            abbreviation = "GCS",
            nameEn = "Glasgow Coma Scale (GCS)",
            nameAr = "مقياس غلاسكو للغيبوبة (GCS)",
            category = CalculatorCategory.GENERAL,
            purposeEn = "Standardized bedside scoring of eye opening, verbal response, and motor response.",
            purposeAr = "تقييم معياري للاستجابة العينية واللفظية والحركية لتوصيف درجة الوعي.",
            formulaEn = "Total GCS = Eye (1–4) + Verbal (1–5) + Motor (1–6) [Range 3–15]",
            formulaAr = "المجموع = العين (1–4) + الكلام (1–5) + الحركة (1–6) [المدى 3–15]",
            workedExampleEn = "E3 (to voice) + V4 (confused) + M6 (obeys commands) = 13/15.",
            workedExampleAr = "العين 3 + الكلام 4 + الحركة 6 = 13/15.",
            limitationsEn = "Endotracheal intubation, tracheostomy, facial/orbital trauma, aphasia, or sedation/paralysis limit component assessment (record component profile E/V/M).",
            limitationsAr = "يتأثر التقييم بوجود أنبوب رغامي أو تخدير أو حبسة كلامية أو رضوض الوجه، لذا تُسجَّل المكونات الثلاثة منفصلة.",
            primaryReference = "Teasdale G, Jennett B. Lancet 1974;2(7872):81-84.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "eye",
                    labelEn = "Eye Opening (E)",
                    labelAr = "فتح العينين (E)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("4", "4 — Spontaneous", "4 — تلقائي"),
                        ChoiceOption("3", "3 — To speech / sound", "3 — استجابة للصوت"),
                        ChoiceOption("2", "2 — To pressure / pain", "2 — استجابة للألم"),
                        ChoiceOption("1", "1 — None", "1 — لا يستجيب")
                    ),
                    defaultValue = "4"
                ),
                CalculatorInputFieldSpec(
                    id = "verbal",
                    labelEn = "Verbal Response (V)",
                    labelAr = "الاستجابة اللفظية (V)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("5", "5 — Oriented", "5 — مدرك وموجه"),
                        ChoiceOption("4", "4 — Confused", "4 — مشوش"),
                        ChoiceOption("3", "3 — Words (inappropriate)", "3 — كلمات غير مترابطة"),
                        ChoiceOption("2", "2 — Sounds (incomprehensible)", "2 — أصوات غير مفهومة"),
                        ChoiceOption("1", "1 — None / Intubated", "1 — لا يوجد / أنبوب رغامي")
                    ),
                    defaultValue = "5"
                ),
                CalculatorInputFieldSpec(
                    id = "motor",
                    labelEn = "Motor Response (M)",
                    labelAr = "الاستجابة الحركية (M)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("6", "6 — Obeys commands", "6 — يطيع الأوامر"),
                        ChoiceOption("5", "5 — Localizes stimulus", "5 — يحدد موضع الألم"),
                        ChoiceOption("4", "4 — Normal flexion / withdrawal", "4 — سحب طبيعي للألم"),
                        ChoiceOption("3", "3 — Abnormal flexion (decorticate)", "3 — انثناء غير طبيعي"),
                        ChoiceOption("2", "2 — Extension (decerebrate)", "2 — بسط غير طبيعي"),
                        ChoiceOption("1", "1 — None", "1 — لا يستجيب")
                    ),
                    defaultValue = "6"
                )
            )
        ),

        // 20. Cockcroft-Gault Creatinine Clearance
        CalculatorDefinition(
            id = "cockcroft_gault",
            number = 20,
            abbreviation = "CrCl",
            nameEn = "Cockcroft-Gault Estimated Creatinine Clearance",
            nameAr = "تصفية الكرياتينين وفق كوكروفت-غولت",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Estimates creatinine clearance (mL/min) from age, weight, sex, and steady-state serum creatinine.",
            purposeAr = "تقدير تصفية الكرياتينين (مل/دقيقة) اعتماداً على العمر والوزن والجنس والكرياتينين المصلي.",
            formulaEn = "CrCl = ((140 − Age) × Weight [kg]) / (72 × SCr [mg/dL]) × (0.85 if Female)",
            formulaAr = "CrCl = ((140 − العمر) × الوزن) ÷ (72 × الكرياتينين mg/dL) × (0.85 للإناث)",
            workedExampleEn = "Male, Age 60 yr, Weight 72 kg, SCr 1.0 mg/dL -> ((140 − 60) × 72) / 72 = 80.0 mL/min.",
            workedExampleAr = "ذكر، العمر 60 سنة، الوزن 72 كغ، الكرياتينين 1.0 mg/dL -> 80.0 mL/min.",
            limitationsEn = "Unreliable in acute kidney injury (non-steady-state creatinine), severe obesity, edema/ascites, sarcopenia, or pregnancy; outputs physiological clearance only without dosing instructions.",
            limitationsAr = "تقل دقته في القصور الكلوي الحاد غير المستقر أو السمنة المفرطة أو الوذمات الشديدة؛ والنتيجة للتقدير الفسيولوجي فقط دون أوامر دوائية.",
            primaryReference = "Cockcroft DW, Gault MH. Nephron 1976;16(1):31-41.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "sex",
                    labelEn = "Biological Sex",
                    labelAr = "الجنس",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("M", "Male", "ذكر"),
                        ChoiceOption("F", "Female", "أنثى")
                    ),
                    defaultValue = "M"
                ),
                CalculatorInputFieldSpec("age", "Age", "العمر", type = CalculatorInputType.INTEGER, unitSpec = YEARS_UNIT, minConventional = 18.0, maxConventional = 120.0),
                CalculatorInputFieldSpec("weight_kg", "Weight", "الوزن", unitSpec = WEIGHT_KG, minConventional = 20.0, maxConventional = 350.0),
                CalculatorInputFieldSpec("scr", "Serum Creatinine (SCr)", "كرياتينين المصل", unitSpec = CREATININE_MGDL_UMOL, minConventional = 0.2, maxConventional = 30.0)
            )
        ),

        // 21. CKD-EPI 2021 eGFR
        CalculatorDefinition(
            id = "ckd_epi_2021",
            number = 21,
            abbreviation = "eGFR",
            nameEn = "CKD-EPI 2021 Race-Free eGFR (Creatinine)",
            nameAr = "معدل الترشيح الكبيبي المقدر CKD-EPI 2021",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Estimates standardized glomerular filtration rate (mL/min/1.73 m²) using the 2021 race-free CKD-EPI equation.",
            purposeAr = "تقدير معدل الترشيح الكبيبي المعياري بصيغة CKD-EPI 2021 الخالية من معامل العرق.",
            formulaEn = "eGFR = 142 × min(SCr/κ, 1)^α × max(SCr/κ, 1)^−1.200 × 0.9938^Age × (1.012 if Female); Female κ=0.7, α=−0.241; Male κ=0.9, α=−0.302",
            formulaAr = "صيغة CKD-EPI 2021 المرجعية للكرياتينين المصل بدون معامل العرق.",
            workedExampleEn = "Male, Age 50 yr, SCr 1.0 mg/dL (88.4 µmol/L) -> 91.7 mL/min/1.73 m².",
            workedExampleAr = "ذكر، العمر 50 سنة، الكرياتينين 1.0 mg/dL -> 91.7 mL/min/1.73 m².",
            limitationsEn = "Validated in adults (>= 18 yr) with stable serum creatinine; inaccurate in acute kidney injury, extreme muscle mass, amputations, or pregnancy.",
            limitationsAr = "تُستخدم للبالغين مع ثبات الكرياتينين المصلي، ولا تصلح لتقدير التصفية أثناء القصور الكلوي الحاد المتغير.",
            primaryReference = "Inker LA et al., N Engl J Med 2021;385(19):1737-1749.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "sex",
                    labelEn = "Biological Sex",
                    labelAr = "الجنس",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("M", "Male", "ذكر"),
                        ChoiceOption("F", "Female", "أنثى")
                    ),
                    defaultValue = "M"
                ),
                CalculatorInputFieldSpec("age", "Age", "العمر", type = CalculatorInputType.INTEGER, unitSpec = YEARS_UNIT, minConventional = 18.0, maxConventional = 120.0),
                CalculatorInputFieldSpec("scr", "Serum Creatinine (SCr)", "كرياتينين المصل", unitSpec = CREATININE_MGDL_UMOL, minConventional = 0.2, maxConventional = 30.0)
            )
        ),

        // 22. CURB-65
        CalculatorDefinition(
            id = "curb65",
            number = 22,
            abbreviation = "CURB-65",
            nameEn = "CURB-65 Community-Acquired Pneumonia Severity Score",
            nameAr = "مقياس CURB-65 لشدة الالتهاب الرئوي",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Stratifies 30-day mortality risk in adults with community-acquired pneumonia using 5 objective clinical criteria.",
            purposeAr = "تصنيف درجة الشدة السريرية للالتهاب الرئوي المكتسب من المجتمع بناءً على 5 معايير.",
            formulaEn = "1 point each: Confusion; BUN > 19 mg/dL (Urea > 7 mmol/L); RR >= 30; SBP < 90 or DBP <= 60 mmHg; Age >= 65 yr",
            formulaAr = "نقطة لكل معيار: تخليط ذهني؛ BUN > 19 (يوريا > 7)؛ معدل تنفس >= 30؛ انقباضي < 90 أو انبساطي <= 60؛ عمر >= 65",
            workedExampleEn = "Alert, BUN 24 mg/dL (+1), RR 32 (+1), BP 115/70 (0), Age 70 (+1) -> CURB-65 = 3/5 (High-severity stratum).",
            workedExampleAr = "وعي سليم، BUN 24 (+1)، معدل التنفس 32 (+1)، الضغط 115/70، العمر 70 (+1) -> المجموع 3/5.",
            limitationsEn = "Underestimates risk in younger adults with severe hypoxemia or multilobar involvement; never replaces pulse oximetry, sepsis evaluation, or bedside clinical judgment.",
            limitationsAr = "قد يقلل من تقدير الخطورة لدى صغار السن المصابين بنقص أكسجة شديد؛ ولا يغني عن تقييم الأكسجة والإنتان.",
            primaryReference = "Lim WS et al., Thorax 2003;58(5):377-382; ATS/IDSA CAP Guidelines 2019.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("confusion", "New-Onset Confusion", "تخليط ذهني حديث", type = CalculatorInputType.BOOLEAN, defaultValue = "false"),
                CalculatorInputFieldSpec("bun", "BUN / Urea", "نيتروجين اليوريا (BUN / Urea)", unitSpec = BUN_MGDL_UREA_MMOLL, minConventional = 1.0, maxConventional = 300.0),
                CalculatorInputFieldSpec("rr", "Respiratory Rate", "معدل التنفس", unitSpec = BREATHS_MIN, minConventional = 4.0, maxConventional = 90.0),
                CalculatorInputFieldSpec("sbp", "Systolic BP (SBP)", "الضغط الانقباضي", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 30.0, maxConventional = 300.0),
                CalculatorInputFieldSpec("dbp", "Diastolic BP (DBP)", "الضغط الانبساطي", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 15.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("age", "Age", "العمر", type = CalculatorInputType.INTEGER, unitSpec = YEARS_UNIT, minConventional = 18.0, maxConventional = 120.0)
            )
        ),

        // 23. qSOFA
        CalculatorDefinition(
            id = "qsofa",
            number = 23,
            abbreviation = "qSOFA",
            nameEn = "Quick SOFA (qSOFA) Bedside Screen",
            nameAr = "مقياس التقييم السريع لفشل الأعضاء (qSOFA)",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Three-item bedside screen identifying adults with suspected infection at higher risk for poor sepsis outcomes.",
            purposeAr = "فحص سريري سريع من 3 بنود لرصد حالات الاشتباه بالإنتان ذات الخطورة المرتفعة.",
            formulaEn = "1 point each: Respiratory Rate >= 22 breaths/min; Altered Mentation (GCS < 15); Systolic BP <= 100 mmHg",
            formulaAr = "نقطة لكل بند: معدل التنفس >= 22؛ تغير الوعي (GCS < 15)؛ الضغط الانقباضي <= 100 mmHg",
            workedExampleEn = "RR 24 (+1), SBP 96 mmHg (+1), GCS 15 (0) -> qSOFA = 2/3.",
            workedExampleAr = "معدل التنفس 24 (+1)، الضغط الانقباضي 96 (+1)، وعي كامل (0) -> 2/3.",
            limitationsEn = "Low sensitivity for early sepsis; Surviving Sepsis Campaign (2021) advises against relying on qSOFA alone as a single sepsis screening rule-out tool.",
            limitationsAr = "حساسيته منخفضة لرصد الإنتان المبكر؛ وتوصي إرشادات Surviving Sepsis 2021 بعدم الاكتفاء به منفرداً لاستبعاد الإنتان.",
            primaryReference = "Singer M et al., JAMA 2016;315(8):801-810; Evans L et al., Intensive Care Med 2021.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("rr", "Respiratory Rate", "معدل التنفس", unitSpec = BREATHS_MIN, minConventional = 4.0, maxConventional = 90.0),
                CalculatorInputFieldSpec("sbp", "Systolic BP (SBP)", "الضغط الانقباضي", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 30.0, maxConventional = 300.0),
                CalculatorInputFieldSpec("altered_mentation", "Altered Mentation (GCS < 15)", "اضطراب الوعي (GCS < 15)", type = CalculatorInputType.BOOLEAN, defaultValue = "false")
            )
        ),

        // 24. Corrected QT (QTc)
        CalculatorDefinition(
            id = "qtc",
            number = 24,
            abbreviation = "QTc",
            nameEn = "Corrected QT Interval (Bazett & Fridericia)",
            nameAr = "فترة QT المصححة (بازيت وفريديريشيا)",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Adjusts measured ECG QT interval for heart rate using both Bazett and Fridericia formulas.",
            purposeAr = "تصحيح فترة QT في تخطيط القلب بالنسبة لمعدل ضربات القلب بمعادلتي بازيت وفريديريشيا.",
            formulaEn = "RR = 60 / HR [sec]; Bazett = QT / √RR; Fridericia = QT / ∛RR",
            formulaAr = "RR = 60 ÷ النبض؛ بازيت = QT ÷ √RR؛ فريديريشيا = QT ÷ ∛RR",
            workedExampleEn = "QT = 360 ms, HR = 100 bpm (RR = 0.60 s) -> Bazett = 464.8 ms; Fridericia = 426.8 ms.",
            workedExampleAr = "QT = 360 ms، النبض 100 -> بازيت = 464.8 ms وفريديريشيا = 426.8 ms.",
            limitationsEn = "Bazett overcorrects at high heart rates (> 100 bpm) and undercorrects at low rates (< 60 bpm); Fridericia is more rate-stable. Wide QRS / bundle branch block require dedicated measurement adjustments.",
            limitationsAr = "تميل معادلة بازيت للمبالغة عند تسرع القلب (> 100)، بينما تكون فريديريشيا أكثر استقراراً؛ وتلزم مراعاة اتساع QRS.",
            primaryReference = "Bazett HC, Heart 1920;7:353-370; Fridericia LS, Acta Med Scand 1920;53:469-486.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("qt_ms", "Measured QT Interval", "فترة QT المقاسة", unitSpec = MS_UNIT, minConventional = 150.0, maxConventional = 900.0),
                CalculatorInputFieldSpec("hr", "Heart Rate", "معدل ضربات القلب", unitSpec = BEATS_MIN, minConventional = 20.0, maxConventional = 260.0)
            )
        ),

        // 25. APACHE II Score
        CalculatorDefinition(
            id = "apache_ii",
            number = 25,
            abbreviation = "APACHE II",
            nameEn = "APACHE II ICU Severity Score",
            nameAr = "مقياس شدة العناية المركزة APACHE II",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Computes Acute Physiology and Chronic Health Evaluation II (0–71) from the worst initial 24-hour ICU physiological parameters, age, and chronic health status.",
            purposeAr = "حساب مقياس APACHE II (من 0 إلى 71) من المتغيرات الفسيولوجية الاثني عشر والعمر والحالة المزمنة.",
            formulaEn = "APACHE II = Acute Physiology Score (12 variables, 0–60) + Age Points (0–6) + Chronic Health Points (0, 2, or 5)",
            formulaAr = "APACHE II = مجموع نقاط الفسيولوجيا الحادة (12 متغيراً) + نقاط العمر + نقاط الأمراض المزمنة",
            workedExampleEn = "All normal physiology (APS 0), Age 68 (+5), Non-operative chronic organ insufficiency (+5) -> APACHE II = 10.",
            workedExampleAr = "قيم طبيعية (0)، العمر 68 (+5)، مرض مزمن غير جراحي (+5) -> المجموع 10.",
            limitationsEn = "Originally calibrated on 1979–1982 ICU cohorts and not validated as a standalone triage or individual prognosis determinant.",
            limitationsAr = "تمت معايرته أصلاً على مجموعات عناية مركزة تاريخية ولا يُستخدم وحده لتحديد مصير فردي.",
            primaryReference = "Knaus WA et al., Crit Care Med 1985;13(10):818-829.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("temp", "Temperature", "درجة الحرارة", unitSpec = TEMP_C_F, minConventional = 77.0, maxConventional = 113.0),
                CalculatorInputFieldSpec("map", "Mean Arterial Pressure", "متوسط الضغط الشرياني MAP", unitSpec = UnitConversionSpec("mmHg", "mmHg"), minConventional = 20.0, maxConventional = 250.0),
                CalculatorInputFieldSpec("hr", "Heart Rate", "معدل النبض", unitSpec = BEATS_MIN, minConventional = 15.0, maxConventional = 260.0),
                CalculatorInputFieldSpec("rr", "Respiratory Rate", "معدل التنفس", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 90.0),
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("pao2", "PaO2", "الضغط الشرياني للأكسجين PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("paco2", "PaCO2 (used when FiO2 >= 0.50)", "PaCO2 (يُستخدم عند FiO2 >= 0.50)", unitSpec = PRESSURE_MMHG_KPA, required = false, minConventional = 5.0, maxConventional = 180.0, defaultValue = "40"),
                CalculatorInputFieldSpec("ph", "Arterial pH", "الرقم الهيدروجيني الشرياني pH", unitSpec = UnitConversionSpec("pH", "pH"), minConventional = 6.5, maxConventional = 8.0),
                CalculatorInputFieldSpec("na", "Serum Sodium (Na+)", "الصوديوم", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 90.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("k", "Serum Potassium (K+)", "البوتاسيوم", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 1.0, maxConventional = 12.0),
                CalculatorInputFieldSpec("scr", "Serum Creatinine", "الكرياتينين", unitSpec = CREATININE_MGDL_UMOL, minConventional = 0.2, maxConventional = 30.0),
                CalculatorInputFieldSpec("arf", "Acute Renal Failure (doubles creatinine points)", "قصور كلوي حاد (يضاعف نقاط الكرياتينين)", type = CalculatorInputType.BOOLEAN, defaultValue = "false"),
                CalculatorInputFieldSpec("hct", "Hematocrit (%)", "الهيماتوكريت (%)", unitSpec = PERCENT_UNIT, minConventional = 5.0, maxConventional = 80.0),
                CalculatorInputFieldSpec("wbc", "White Blood Cells (WBC)", "كريات الدم البيضاء", unitSpec = WBC_K_UL_SI, minConventional = 0.1, maxConventional = 300.0),
                CalculatorInputFieldSpec("gcs", "Glasgow Coma Scale (3–15)", "مقياس غلاسكو للغيبوبة (3–15)", type = CalculatorInputType.INTEGER, unitSpec = UnitConversionSpec("pts", "pts"), minConventional = 3.0, maxConventional = 15.0),
                CalculatorInputFieldSpec("age", "Age", "العمر", type = CalculatorInputType.INTEGER, unitSpec = YEARS_UNIT, minConventional = 16.0, maxConventional = 120.0),
                CalculatorInputFieldSpec(
                    id = "chronic",
                    labelEn = "Severe Chronic Organ Insufficiency / Immunocompromise",
                    labelAr = "قصور أعضاء مزمن شديد / تثبيط مناعة",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("NONE", "None (0 pts)", "لا يوجد (0 نقطة)"),
                        ChoiceOption("ELECTIVE_POSTOP", "Elective postoperative (+2 pts)", "بعد جراحة اختيارية (+2)"),
                        ChoiceOption("NONOP_OR_EMERG", "Non-operative or emergency postop (+5 pts)", "غير جراحي أو طارئ (+5)")
                    ),
                    defaultValue = "NONE"
                )
            )
        ),

        // 26. SOFA Score
        CalculatorDefinition(
            id = "sofa",
            number = 26,
            abbreviation = "SOFA",
            nameEn = "Sequential Organ Failure Assessment (SOFA)",
            nameAr = "مقياس تقييم فشل الأعضاء التسلسلي (SOFA)",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            purposeEn = "Quantifies organ dysfunction across 6 systems (Respiration, Coagulation, Liver, Cardiovascular, CNS, Renal; 0–24 points).",
            purposeAr = "تقدير درجة خلل الأعضاء عبر 6 أجهزة حيوية (التنفس، التخثر، الكبد، القلب والأوعية، الجهاز العصبي، الكلى؛ من 0 إلى 24).",
            formulaEn = "Total SOFA = Sum of 6 organ subscores (0–4 each): Respiration + Coagulation + Liver + Cardiovascular + CNS + Renal",
            formulaAr = "SOFA الكلي = مجموع النقاط الفرعية للأجهزة الستة (0–4 لكل جهاز)",
            workedExampleEn = "P/F 180 on resp support (3), Plt 90 (2), Bili 1.5 (1), MAP 65 (1), GCS 14 (1), Cr 1.4 (1) -> Total SOFA = 9/24.",
            workedExampleAr = "P/F 180 مع دعم تنفسي (3)، صفائح 90 (2)، بيليروبين 1.5 (1)، MAP 65 (1)، GCS 14 (1)، كرياتينين 1.4 (1) -> المجموع 9/24.",
            limitationsEn = "Designed to track organ dysfunction trends sequentially over ICU stay; cardiovascular support selector captures published score tiers only and never implies vasoactive drug choices or doses.",
            limitationsAr = "صُمم لمتابعة تطور خلل الأعضاء تسلسلياً، ويمثل اختيار الدعم القلبي الوعائي فئات المقياس المنشورة فقط دون أي توصية دوائية.",
            primaryReference = "Vincent JL et al., Intensive Care Med 1996;22(7):707-710; Singer M et al., JAMA 2016.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pao2", "PaO2", "PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("fio2", "FiO2", "FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("resp_support", "On Respiratory Support (required for resp scores 3–4)", "وجود دعم تنفسي (مطلوب لنقاط 3–4)", type = CalculatorInputType.BOOLEAN, defaultValue = "false"),
                CalculatorInputFieldSpec("platelets", "Platelets", "الصفائح الدموية", unitSpec = PLATELETS_K_UL_SI, minConventional = 1.0, maxConventional = 2000.0),
                CalculatorInputFieldSpec("bilirubin", "Total Bilirubin", "البيليروبين الكلي", unitSpec = BILIRUBIN_MGDL_UMOL, minConventional = 0.05, maxConventional = 60.0),
                CalculatorInputFieldSpec(
                    id = "cv_tier",
                    labelEn = "Cardiovascular Score Stratum (Vincent 1996)",
                    labelAr = "فئة المقياس القلبي الوعائي (Vincent 1996)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "Score 0 — MAP >= 70 mmHg, no vasoactive support", "0 — MAP >= 70 بدون دعم"),
                        ChoiceOption("1", "Score 1 — MAP < 70 mmHg", "1 — MAP < 70 mmHg"),
                        ChoiceOption("2", "Score 2 — Published SOFA Tier 2 (low vasoactive support category)", "2 — الفئة 2 المنشورة للدعم الوعائي"),
                        ChoiceOption("3", "Score 3 — Published SOFA Tier 3 (intermediate vasoactive category)", "3 — الفئة 3 المنشورة للدعم الوعائي"),
                        ChoiceOption("4", "Score 4 — Published SOFA Tier 4 (high vasoactive category)", "4 — الفئة 4 المنشورة للدعم الوعائي")
                    ),
                    defaultValue = "0"
                ),
                CalculatorInputFieldSpec("gcs", "Glasgow Coma Scale (3–15)", "مقياس غلاسكو للغيبوبة (3–15)", type = CalculatorInputType.INTEGER, unitSpec = UnitConversionSpec("pts", "pts"), minConventional = 3.0, maxConventional = 15.0),
                CalculatorInputFieldSpec("scr", "Serum Creatinine", "كرياتينين المصل", unitSpec = CREATININE_MGDL_UMOL, minConventional = 0.2, maxConventional = 30.0),
                CalculatorInputFieldSpec("urine_24h", "24h Urine Output (Optional)", "كمية البول خلال 24 ساعة (اختياري)", unitSpec = VOLUME_ML, required = false, minConventional = 0.0, maxConventional = 15000.0)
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
            "map" -> {
                val sbp = req("sbp")
                val dbp = req("dbp")
                if (errorsEn.isNotEmpty() || sbp == null || dbp == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (sbp < dbp) {
                    return CalculatorEvaluation.ValidationError(
                        "Systolic BP must be greater than or equal to Diastolic BP.",
                        "يجب أن يكون الضغط الانقباضي مساوياً أو أكبر من الضغط الانبساطي."
                    )
                }
                val mapVal = (sbp + 2.0 * dbp) / 3.0
                val pulsePressure = sbp - dbp
                val (interpEn, interpAr) = when {
                    mapVal < 65.0 -> "MAP < 65 mmHg: Below the commonly cited 65 mmHg adult organ perfusion threshold." to
                        "متوسط الضغط < 65 mmHg: دون العتبة الشائعة لتروية الأعضاء عند البالغين."
                    mapVal > 110.0 -> "MAP > 110 mmHg: Elevated mean arterial pressure." to
                        "متوسط الضغط > 110 mmHg: ارتفاع في متوسط الضغط الشرياني."
                    else -> "MAP 65–110 mmHg (Pulse pressure: ${formatNumber(pulsePressure, 0)} mmHg)." to
                        "متوسط الضغط ضمن النطاق 65–110 mmHg (ضغط النبض: ${formatNumber(pulsePressure, 0)} mmHg)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(mapVal, 1),
                        primaryUnit = "mmHg",
                        breakdownEn = listOf("Pulse pressure (SBP − DBP): ${formatNumber(pulsePressure, 0)} mmHg"),
                        breakdownAr = listOf("ضغط النبض (الانقباضي − الانبساطي): ${formatNumber(pulsePressure, 0)} mmHg"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "bmi_bsa" -> {
                val weight = req("weight_kg")
                val heightCm = req("height_cm")
                if (errorsEn.isNotEmpty() || weight == null || heightCm == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val heightM = heightCm / 100.0
                val bmi = weight / (heightM * heightM)
                val bsa = sqrt((heightCm * weight) / 3600.0)
                val (interpEn, interpAr) = when {
                    bmi < 18.5 -> "BMI < 18.5 kg/m² (WHO underweight stratum)." to "مؤشر كتلة الجسم < 18.5 kg/m² (نقص وزن وفق منظمة الصحة العالمية)."
                    bmi < 25.0 -> "BMI 18.5–24.9 kg/m² (WHO normal weight range)." to "مؤشر كتلة الجسم 18.5–24.9 kg/m² (المدى الطبيعي)."
                    bmi < 30.0 -> "BMI 25.0–29.9 kg/m² (WHO overweight stratum)." to "مؤشر كتلة الجسم 25.0–29.9 kg/m² (زيادة وزن)."
                    bmi < 35.0 -> "BMI 30.0–34.9 kg/m² (WHO Obesity Class I)." to "مؤشر كتلة الجسم 30.0–34.9 kg/m² (سمنة درجة أولى)."
                    bmi < 40.0 -> "BMI 35.0–39.9 kg/m² (WHO Obesity Class II)." to "مؤشر كتلة الجسم 35.0–39.9 kg/m² (سمنة درجة ثانية)."
                    else -> "BMI >= 40.0 kg/m² (WHO Obesity Class III)." to "مؤشر كتلة الجسم >= 40.0 kg/m² (سمنة درجة ثالثة)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(bmi, 1),
                        primaryUnit = "kg/m² (BMI)",
                        secondaryValueFormatted = formatNumber(bsa, 2),
                        secondaryUnit = "m² (BSA)",
                        breakdownEn = listOf("BMI: ${formatNumber(bmi, 1)} kg/m²", "Mosteller BSA: ${formatNumber(bsa, 2)} m²"),
                        breakdownAr = listOf("مؤشر كتلة الجسم: ${formatNumber(bmi, 1)} kg/m²", "مساحة سطح الجسم (Mosteller): ${formatNumber(bsa, 2)} m²"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "gcs" -> {
                val e = inputs["eye"]?.toIntOrNull()?.coerceIn(1, 4) ?: 4
                val v = inputs["verbal"]?.toIntOrNull()?.coerceIn(1, 5) ?: 5
                val m = inputs["motor"]?.toIntOrNull()?.coerceIn(1, 6) ?: 6
                val total = e + v + m
                val (interpEn, interpAr) = when {
                    total <= 8 -> "GCS $total/15 (E${e}V${v}M${m}): Severe neurological impairment stratum (<= 8)." to
                        "مجموع $total/15 (E${e}V${v}M${m}): درجة شديدة من تدني الوعي (<= 8)."
                    total <= 12 -> "GCS $total/15 (E${e}V${v}M${m}): Moderate neurological impairment stratum (9–12)." to
                        "مجموع $total/15 (E${e}V${v}M${m}): درجة متوسطة من تدني الوعي (9–12)."
                    total <= 14 -> "GCS $total/15 (E${e}V${v}M${m}): Mild impairment stratum (13–14)." to
                        "مجموع $total/15 (E${e}V${v}M${m}): درجة خفيفة من تدني الوعي (13–14)."
                    else -> "GCS 15/15 (E4V5M6): Fully alert and oriented on tested scales." to
                        "مجموع 15/15 (E4V5M6): وعي وتجاوب كامل في البنود المختبرة."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "$total",
                        primaryUnit = "/ 15",
                        breakdownEn = listOf("Profile: E$e V$v M$m"),
                        breakdownAr = listOf("التفصيل: E$e V$v M$m"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "cockcroft_gault" -> {
                val sex = inputs["sex"]?.trim().orEmpty().ifBlank { "M" }
                val age = req("age")
                val weight = req("weight_kg")
                val scr = req("scr")
                if (errorsEn.isNotEmpty() || age == null || weight == null || scr == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                var crCl = ((140.0 - age) * weight) / (72.0 * scr)
                if (sex == "F") crCl *= 0.85
                val (interpEn, interpAr) = when {
                    crCl < 15.0 -> "Estimated CrCl < 15 mL/min (severely reduced filtration estimate)." to "تصفية مقدرة < 15 mL/min (انخفاض شديد جداً)."
                    crCl < 30.0 -> "Estimated CrCl 15–29 mL/min (markedly reduced filtration estimate)." to "تصفية مقدرة بين 15 و29 mL/min (انخفاض ملحوظ)."
                    crCl < 60.0 -> "Estimated CrCl 30–59 mL/min (moderately reduced filtration estimate)." to "تصفية مقدرة بين 30 و59 mL/min (انخفاض متوسط)."
                    crCl < 90.0 -> "Estimated CrCl 60–89 mL/min (mildly reduced relative to young adult reference)." to "تصفية مقدرة بين 60 و89 mL/min."
                    else -> "Estimated CrCl >= 90 mL/min." to "تصفية مقدرة >= 90 mL/min."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(crCl, 1),
                        primaryUnit = "mL/min",
                        breakdownEn = listOf("Serum Cr used: ${formatNumber(scr, 2)} mg/dL"),
                        breakdownAr = listOf("الكرياتينين المحول: ${formatNumber(scr, 2)} mg/dL"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "ckd_epi_2021" -> {
                val sex = inputs["sex"]?.trim().orEmpty().ifBlank { "M" }
                val age = req("age")
                val scr = req("scr")
                if (errorsEn.isNotEmpty() || age == null || scr == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val isFemale = sex == "F"
                val kappa = if (isFemale) 0.7 else 0.9
                val alpha = if (isFemale) -0.241 else -0.302
                val sexMult = if (isFemale) 1.012 else 1.0
                val ratio = scr / kappa
                val egfr = 142.0 *
                    min(ratio, 1.0).pow(alpha) *
                    max(ratio, 1.0).pow(-1.200) *
                    0.9938.pow(age) *
                    sexMult
                val (interpEn, interpAr) = when {
                    egfr < 15.0 -> "KDIGO GFR category G5 (< 15 mL/min/1.73 m²) if persistent >= 3 months." to "تصنيف KDIGO G5 (< 15) في حال الاستمرار المزمن."
                    egfr < 30.0 -> "KDIGO GFR category G4 (15–29 mL/min/1.73 m²) if persistent." to "تصنيف KDIGO G4 (15–29)."
                    egfr < 45.0 -> "KDIGO GFR category G3b (30–44 mL/min/1.73 m²)." to "تصنيف KDIGO G3b (30–44)."
                    egfr < 60.0 -> "KDIGO GFR category G3a (45–59 mL/min/1.73 m²)." to "تصنيف KDIGO G3a (45–59)."
                    egfr < 90.0 -> "KDIGO GFR category G2 (60–89 mL/min/1.73 m²)." to "تصنيف KDIGO G2 (60–89)."
                    else -> "KDIGO GFR category G1 (>= 90 mL/min/1.73 m²)." to "تصنيف KDIGO G1 (>= 90)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(egfr, 1),
                        primaryUnit = "mL/min/1.73 m²",
                        breakdownEn = listOf("Serum Cr used: ${formatNumber(scr, 2)} mg/dL (2021 race-free CKD-EPI)"),
                        breakdownAr = listOf("الكرياتينين المحول: ${formatNumber(scr, 2)} mg/dL (معادلة 2021)"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "curb65" -> {
                val confusion = readBoolean(inputs, "confusion")
                val bun = req("bun")
                val rr = req("rr")
                val sbp = req("sbp")
                val dbp = req("dbp")
                val age = req("age")
                if (errorsEn.isNotEmpty() || bun == null || rr == null || sbp == null || dbp == null || age == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (sbp < dbp) {
                    return CalculatorEvaluation.ValidationError(
                        "Systolic BP must be >= Diastolic BP.",
                        "يجب أن يكون الضغط الانقباضي أكبر أو يساوي الانبساطي."
                    )
                }
                val ureaMmol = bun / 2.801
                val bunMet = if (unitSystem == UnitSystem.SI) ureaMmol > 7.0 else bun > 19.0
                val rrMet = rr >= 30.0
                val bpMet = sbp < 90.0 || dbp <= 60.0
                val ageMet = age >= 65.0
                val score = listOf(confusion, bunMet, rrMet, bpMet, ageMet).count { it }
                val (interpEn, interpAr) = when (score) {
                    0, 1 -> "CURB-65 $score/5: Lower 30-day mortality risk stratum in Lim et al. (2003); interpret with oxygenation and clinical status." to
                        "الدرجة $score/5: الفئة المنخفضة الخطورة إحصائياً في دراسة Lim 2003؛ يُفسر مع الأكسجة والحالة السريرية."
                    2 -> "CURB-65 2/5: Moderate 30-day mortality risk stratum in Lim et al. (2003)." to
                        "الدرجة 2/5: الفئة متوسطة الخطورة في مقياس CURB-65."
                    else -> "CURB-65 $score/5: High-severity pneumonia risk stratum (scores 3–5 in Lim et al. 2003)." to
                        "الدرجة $score/5: الفئة عالية الشدة في مقياس CURB-65."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "$score",
                        primaryUnit = "/ 5",
                        breakdownEn = listOf(
                            "C (Confusion): ${if (confusion) "+1" else "0"}",
                            "U (BUN > 19 / Urea > 7): ${if (bunMet) "+1" else "0"}",
                            "R (RR >= 30): ${if (rrMet) "+1" else "0"}",
                            "B (SBP < 90 or DBP <= 60): ${if (bpMet) "+1" else "0"}",
                            "65 (Age >= 65): ${if (ageMet) "+1" else "0"}"
                        ),
                        breakdownAr = listOf(
                            "التخليط الذهني: ${if (confusion) "+1" else "0"}",
                            "اليوريا (> 19 mg/dL / > 7 mmol/L): ${if (bunMet) "+1" else "0"}",
                            "معدل التنفس >= 30: ${if (rrMet) "+1" else "0"}",
                            "انخفاض الضغط: ${if (bpMet) "+1" else "0"}",
                            "العمر >= 65: ${if (ageMet) "+1" else "0"}"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "qsofa" -> {
                val rr = req("rr")
                val sbp = req("sbp")
                val altered = readBoolean(inputs, "altered_mentation")
                if (errorsEn.isNotEmpty() || rr == null || sbp == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val rrMet = rr >= 22.0
                val sbpMet = sbp <= 100.0
                val score = listOf(rrMet, sbpMet, altered).count { it }
                val (interpEn, interpAr) = if (score >= 2) {
                    "qSOFA $score/3 (>= 2): Meets Sepsis-3 bedside risk threshold associated with higher risk of poor ICU outcomes in suspected infection." to
                        "qSOFA $score/3 (>= 2): يستوفي عتبة الخطورة السريرية في معايير Sepsis-3 ويستدعي تقييم أعمق لخلل الأعضاء."
                } else {
                    "qSOFA $score/3 (< 2): Below qSOFA high-risk threshold; does NOT rule out early sepsis or organ dysfunction." to
                        "qSOFA $score/3 (< 2): دون العتبة المرتفعة، ولا يستبعد وجود إنتان مبكر."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "$score",
                        primaryUnit = "/ 3",
                        breakdownEn = listOf(
                            "RR >= 22: ${if (rrMet) "+1" else "0"}",
                            "SBP <= 100: ${if (sbpMet) "+1" else "0"}",
                            "Altered mentation: ${if (altered) "+1" else "0"}"
                        ),
                        breakdownAr = listOf(
                            "معدل التنفس >= 22: ${if (rrMet) "+1" else "0"}",
                            "الانقباضي <= 100: ${if (sbpMet) "+1" else "0"}",
                            "تغير الوعي: ${if (altered) "+1" else "0"}"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "qtc" -> {
                val qt = req("qt_ms")
                val hr = req("hr")
                if (errorsEn.isNotEmpty() || qt == null || hr == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val rrSec = 60.0 / hr
                val bazett = qt / sqrt(rrSec)
                val fridericia = qt / cbrt(rrSec)
                val (interpEn, interpAr) = when {
                    fridericia >= 500.0 || bazett >= 500.0 -> "Markedly prolonged QTc (>= 500 ms by at least one formula); note Bazett overestimates during tachycardia." to
                        "استطالة ملحوظة في QTc (>= 500 ms) في إحدى المعادلتين على الأقل."
                    fridericia >= 470.0 || bazett >= 470.0 -> "Borderline/prolonged QTc (>= 470 ms); review baseline ECG, QRS width, and electrolytes." to
                        "استطالة حدية/واضحة في QTc (>= 470 ms)؛ راجع التخطيط القاعدي والشوارد."
                    else -> "QTc intervals below 470 ms (standard upper reference ~450 ms male / ~460 ms female)." to
                        "قيم QTc دون 470 ms (المرجعي الاعتيادي ~450 للذكور و~460 للإناث)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(bazett, 0),
                        primaryUnit = "ms (Bazett)",
                        secondaryValueFormatted = formatNumber(fridericia, 0),
                        secondaryUnit = "ms (Fridericia)",
                        breakdownEn = listOf(
                            "RR interval: ${formatNumber(rrSec, 3)} s",
                            "Bazett QTc: ${formatNumber(bazett, 1)} ms",
                            "Fridericia QTc: ${formatNumber(fridericia, 1)} ms"
                        ),
                        breakdownAr = listOf(
                            "فترة RR: ${formatNumber(rrSec, 3)} ثانية",
                            "بازيت QTc: ${formatNumber(bazett, 1)} ms",
                            "فريديريشيا QTc: ${formatNumber(fridericia, 1)} ms"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "apache_ii" -> {
                val tempF = req("temp")
                val map = req("map")
                val hr = req("hr")
                val rr = req("rr")
                val fio2 = req("fio2")
                val pao2 = req("pao2")
                val paco2 = opt("paco2") ?: 40.0
                val ph = req("ph")
                val na = req("na")
                val k = req("k")
                val scr = req("scr")
                val arf = readBoolean(inputs, "arf")
                val hct = req("hct")
                val wbc = req("wbc")
                val gcs = req("gcs")
                val age = req("age")
                val chronicChoice = inputs["chronic"]?.trim().orEmpty().ifBlank { "NONE" }

                if (errorsEn.isNotEmpty() || tempF == null || map == null || hr == null || rr == null ||
                    fio2 == null || pao2 == null || ph == null || na == null || k == null ||
                    scr == null || hct == null || wbc == null || gcs == null || age == null
                ) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }

                val tempC = TEMP_C_F.toSi(tempF)
                val tempPts = when {
                    tempC >= 41.0 -> 4
                    tempC >= 39.0 -> 3
                    tempC >= 38.5 -> 1
                    tempC >= 36.0 -> 0
                    tempC >= 34.0 -> 1
                    tempC >= 32.0 -> 2
                    tempC >= 30.0 -> 3
                    else -> 4
                }
                val mapPts = when {
                    map >= 160.0 -> 4
                    map >= 130.0 -> 3
                    map >= 110.0 -> 2
                    map >= 70.0 -> 0
                    map >= 50.0 -> 2
                    else -> 4
                }
                val hrPts = when {
                    hr >= 180.0 -> 4
                    hr >= 140.0 -> 3
                    hr >= 110.0 -> 2
                    hr >= 70.0 -> 0
                    hr >= 55.0 -> 2
                    hr >= 40.0 -> 3
                    else -> 4
                }
                val rrPts = when {
                    rr >= 50.0 -> 4
                    rr >= 35.0 -> 3
                    rr >= 25.0 -> 1
                    rr >= 12.0 -> 0
                    rr >= 10.0 -> 1
                    rr >= 6.0 -> 2
                    else -> 4
                }
                val aaGrad = (fio2 * 713.0) - (paco2 / 0.8) - pao2
                val oxyPts = if (fio2 >= 0.50) {
                    when {
                        aaGrad >= 500.0 -> 4
                        aaGrad >= 350.0 -> 3
                        aaGrad >= 200.0 -> 2
                        else -> 0
                    }
                } else {
                    when {
                        pao2 > 70.0 -> 0
                        pao2 >= 61.0 -> 1
                        pao2 >= 55.0 -> 3
                        else -> 4
                    }
                }
                val phPts = when {
                    ph >= 7.70 -> 4
                    ph >= 7.60 -> 3
                    ph >= 7.50 -> 1
                    ph >= 7.33 -> 0
                    ph >= 7.25 -> 2
                    ph >= 7.15 -> 3
                    else -> 4
                }
                val naPts = when {
                    na >= 180.0 -> 4
                    na >= 160.0 -> 3
                    na >= 155.0 -> 2
                    na >= 150.0 -> 1
                    na >= 130.0 -> 0
                    na >= 120.0 -> 2
                    na >= 111.0 -> 3
                    else -> 4
                }
                val kPts = when {
                    k >= 7.0 -> 4
                    k >= 6.0 -> 3
                    k >= 5.5 -> 1
                    k >= 3.5 -> 0
                    k >= 3.0 -> 1
                    k >= 2.5 -> 2
                    else -> 4
                }
                val baseCrPts = when {
                    scr >= 3.5 -> 4
                    scr >= 2.0 -> 3
                    scr >= 1.5 -> 2
                    scr >= 0.6 -> 0
                    else -> 2
                }
                val crPts = if (arf) baseCrPts * 2 else baseCrPts
                val hctPts = when {
                    hct >= 60.0 -> 4
                    hct >= 50.0 -> 2
                    hct >= 46.0 -> 1
                    hct >= 30.0 -> 0
                    hct >= 20.0 -> 2
                    else -> 4
                }
                val wbcPts = when {
                    wbc >= 40.0 -> 4
                    wbc >= 20.0 -> 2
                    wbc >= 15.0 -> 1
                    wbc >= 3.0 -> 0
                    wbc >= 1.0 -> 2
                    else -> 4
                }
                val gcsPts = (15 - gcs.toInt().coerceIn(3, 15))
                val aps = tempPts + mapPts + hrPts + rrPts + oxyPts + phPts + naPts + kPts + crPts + hctPts + wbcPts + gcsPts
                val agePts = when {
                    age >= 75.0 -> 6
                    age >= 65.0 -> 5
                    age >= 55.0 -> 3
                    age >= 45.0 -> 2
                    else -> 0
                }
                val chronicPts = when (chronicChoice) {
                    "ELECTIVE_POSTOP" -> 2
                    "NONOP_OR_EMERG" -> 5
                    else -> 0
                }
                val total = aps + agePts + chronicPts
                val (interpEn, interpAr) = when {
                    total >= 25 -> "APACHE II = $total/71: High acute physiological derangement stratum (>= 25)." to
                        "APACHE II = $total/71: درجة عالية من الاضطراب الفسيولوجي الحاد (>= 25)."
                    total >= 15 -> "APACHE II = $total/71: Moderate-to-high ICU severity stratum (15–24)." to
                        "APACHE II = $total/71: درجة شدة متوسطة إلى مرتفعة (15–24)."
                    else -> "APACHE II = $total/71: Lower acute physiology score stratum (< 15)." to
                        "APACHE II = $total/71: درجة شدة فسيولوجية منخفضة نسبياً (< 15)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "$total",
                        primaryUnit = "/ 71",
                        breakdownEn = listOf(
                            "Acute Physiology Score (APS): $aps (Temp $tempPts, MAP $mapPts, HR $hrPts, RR $rrPts, Oxy $oxyPts, pH $phPts, Na $naPts, K $kPts, Cr $crPts, Hct $hctPts, WBC $wbcPts, GCS $gcsPts)",
                            "Age points: $agePts",
                            "Chronic Health points: $chronicPts"
                        ),
                        breakdownAr = listOf(
                            "نقاط الفسيولوجيا الحادة (APS): $aps",
                            "نقاط العمر: $agePts",
                            "نقاط الأمراض المزمنة: $chronicPts"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "sofa" -> {
                val pao2 = req("pao2")
                val fio2 = req("fio2")
                val respSupport = readBoolean(inputs, "resp_support")
                val plt = req("platelets")
                val bili = req("bilirubin")
                val cvScore = inputs["cv_tier"]?.toIntOrNull()?.coerceIn(0, 4) ?: 0
                val gcs = req("gcs")
                val scr = req("scr")
                val urine = opt("urine_24h")
                if (errorsEn.isNotEmpty() || pao2 == null || fio2 == null || plt == null ||
                    bili == null || gcs == null || scr == null
                ) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val pf = pao2 / fio2
                val respScore = when {
                    pf < 100.0 && respSupport -> 4
                    pf < 200.0 && respSupport -> 3
                    pf < 300.0 -> 2
                    pf < 400.0 -> 1
                    else -> 0
                }
                val coagScore = when {
                    plt < 20.0 -> 4
                    plt < 50.0 -> 3
                    plt < 100.0 -> 2
                    plt < 150.0 -> 1
                    else -> 0
                }
                val liverScore = when {
                    bili >= 12.0 -> 4
                    bili >= 6.0 -> 3
                    bili >= 2.0 -> 2
                    bili >= 1.2 -> 1
                    else -> 0
                }
                val gcsInt = gcs.toInt().coerceIn(3, 15)
                val cnsScore = when {
                    gcsInt < 6 -> 4
                    gcsInt <= 9 -> 3
                    gcsInt <= 12 -> 2
                    gcsInt <= 14 -> 1
                    else -> 0
                }
                val crScore = when {
                    scr >= 5.0 -> 4
                    scr >= 3.5 -> 3
                    scr >= 2.0 -> 2
                    scr >= 1.2 -> 1
                    else -> 0
                }
                val urineScore = when {
                    urine == null -> 0
                    urine < 200.0 -> 4
                    urine < 500.0 -> 3
                    else -> 0
                }
                val renalScore = max(crScore, urineScore)
                val total = respScore + coagScore + liverScore + cvScore + cnsScore + renalScore
                val (interpEn, interpAr) = when {
                    total >= 12 -> "SOFA = $total/24: Severe multi-organ dysfunction stratum (>= 12)." to
                        "SOFA = $total/24: فشل أعضاء متعدد شديد (>= 12)."
                    total >= 6 -> "SOFA = $total/24: Moderate multi-organ dysfunction stratum (6–11)." to
                        "SOFA = $total/24: خلل أعضاء متوسط الشدة (6–11)."
                    total >= 2 -> "SOFA = $total/24: An acute SOFA increase >= 2 points from baseline defines sepsis-related organ dysfunction (Sepsis-3)." to
                        "SOFA = $total/24: الزيادة الحادة بمقدار >= نقطتين عن القاعدة تُعرّف خلل الأعضاء المرتبط بالإنتان (Sepsis-3)."
                    else -> "SOFA = $total/24: Minimal organ dysfunction points (0–1)." to
                        "SOFA = $total/24: نقاط خلل أعضاء دنيا (0–1)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "$total",
                        primaryUnit = "/ 24",
                        breakdownEn = listOf(
                            "Respiration (P/F ${formatNumber(pf, 0)}): $respScore",
                            "Coagulation (Platelets): $coagScore",
                            "Liver (Bilirubin): $liverScore",
                            "Cardiovascular: $cvScore",
                            "CNS (GCS $gcsInt): $cnsScore",
                            "Renal: $renalScore"
                        ),
                        breakdownAr = listOf(
                            "التنفس (P/F ${formatNumber(pf, 0)}): $respScore",
                            "التخثر (الصفائح): $coagScore",
                            "الكبد (البيليروبين): $liverScore",
                            "القلب والأوعية: $cvScore",
                            "الجهاز العصبي (GCS $gcsInt): $cnsScore",
                            "الكلى: $renalScore"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            else -> null
        }
    }
}
