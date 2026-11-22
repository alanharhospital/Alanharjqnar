package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.ALBUMIN_GDL_GL
import com.example.domain.calculators.UnitConverters.BREATHS_MIN
import com.example.domain.calculators.UnitConverters.BUN_MGDL_UREA_MMOLL
import com.example.domain.calculators.UnitConverters.CALCIUM_MGDL_MMOLL
import com.example.domain.calculators.UnitConverters.CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.ELECTROLYTE_MEQ_MMOL
import com.example.domain.calculators.UnitConverters.FIO2_FRACTION
import com.example.domain.calculators.UnitConverters.GLUCOSE_MGDL_MMOLL
import com.example.domain.calculators.UnitConverters.HB_GDL_GL
import com.example.domain.calculators.UnitConverters.HEIGHT_IN_CM
import com.example.domain.calculators.UnitConverters.OSM_UNIT
import com.example.domain.calculators.UnitConverters.PERCENT_UNIT
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.QUOTIENT_R
import com.example.domain.calculators.UnitConverters.VOLUME_ML
import com.example.domain.calculators.UnitConverters.YEARS_UNIT
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.formatValueForDisplay
import com.example.domain.calculators.UnitConverters.readOptional
import com.example.domain.calculators.UnitConverters.readRequired

internal object RespiratoryAbgCalculators {

    val definitions: List<CalculatorDefinition> = listOf(
        // 1. P/F Ratio
        CalculatorDefinition(
            id = "pf_ratio",
            number = 1,
            abbreviation = "P/F",
            nameEn = "PaO2/FiO2 (Horowitz) Ratio",
            nameAr = "نسبة الأكسجة (PaO2/FiO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Quantifies arterial oxygenation relative to inspired oxygen concentration for acute hypoxemia and ARDS severity stratification.",
            purposeAr = "قياس كفاءة الأكسجة الشريانية مقارنة بتركيز الأكسجين المستنشق لتصنيف شدة نقص الأكسجة ومتلازمة الضائقة التنفسية الحادة.",
            formulaEn = "P/F Ratio = PaO2 (mmHg) / FiO2 (fraction 0.21–1.00)",
            formulaAr = "نسبة الأكسجة = PaO2 (mmHg) ÷ FiO2 (كسر عشري 0.21–1.00)",
            workedExampleEn = "PaO2 = 60 mmHg (8.0 kPa), FiO2 = 0.60 -> 60 / 0.60 = 100.0 mmHg (severe hypoxemia threshold).",
            workedExampleAr = "PaO2 = 60 mmHg، وFiO2 = 0.60 -> 60 ÷ 0.60 = 100.0 mmHg.",
            limitationsEn = "Affected by PEEP level, cardiac output, intrapulmonary shunt, and barometric pressure. Berlin severity thresholds require PEEP/CPAP >= 5 cmH2O.",
            limitationsAr = "يتأثر بمستوى PEEP والنتاج القلبي؛ وتتطلب معايير برلين وجود PEEP/CPAP >= 5 cmH2O عند التقييم.",
            primaryReference = "ARDS Definition Task Force, JAMA 2012;307(23):2526-2533; Matthay MA et al., AJRCCM 2024.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pao2", "PaO2", "الضغط الجزئي للأكسجين PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين المستنشق FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0)
            )
        ),

        // 2. S/F Ratio
        CalculatorDefinition(
            id = "sf_ratio",
            number = 2,
            abbreviation = "S/F",
            nameEn = "SpO2/FiO2 Ratio",
            nameAr = "نسبة تشبع الأكسجين (SpO2/FiO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Non-invasive oxygenation surrogate when arterial blood gas PaO2 is unavailable.",
            purposeAr = "بديل غير غازي لتقييم الأكسجة عند عدم توفر غازات الدم الشريانية.",
            formulaEn = "S/F Ratio = SpO2 (%) / FiO2 (fraction 0.21–1.00)",
            formulaAr = "النسبة = SpO2 (%) ÷ FiO2 (كسر عشري 0.21–1.00)",
            workedExampleEn = "SpO2 = 92%, FiO2 = 0.40 -> 92 / 0.40 = 230.0 (Rice et al. threshold S/F <= 235 corresponds to P/F <= 200).",
            workedExampleAr = "SpO2 = 92%، وFiO2 = 0.40 -> 92 ÷ 0.40 = 230.0.",
            limitationsEn = "Unreliable when SpO2 > 97% due to the flat oxyhemoglobin dissociation plateau, dark skin pigmentation bias, poor perfusion, or dyshemoglobinemias.",
            limitationsAr = "تنخفض دقتها عند SpO2 > 97% بسبب تسطح منحنى تفكك الهيموغلوبين أو ضعف التروية المحيطية.",
            primaryReference = "Rice TW et al., Chest 2007;132(2):410-417; Global Definition of ARDS 2024.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("spo2", "SpO2", "تشبع الأكسجين SpO2", unitSpec = PERCENT_UNIT, minConventional = 20.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين المستنشق FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0)
            )
        ),

        // 3. A-a Gradient
        CalculatorDefinition(
            id = "aa_gradient",
            number = 3,
            abbreviation = "A-a",
            nameEn = "Alveolar-Arterial (A-a) Oxygen Gradient",
            nameAr = "التدرج السنخي الشرياني للأكسجين (A-a)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Estimates the difference between alveolar (PAO2) and arterial (PaO2) oxygen tension to differentiate hypoventilation from V/Q mismatch or shunt.",
            purposeAr = "حساب الفرق بين ضغط الأكسجين السنخي والشرياني لتمييز نقص التهوية عن اضطراب التهوية/التروية أو التحويلة الرئوية.",
            formulaEn = "PAO2 = FiO2 × (Patm − 47) − (PaCO2 / R); A-a Gradient = PAO2 − PaO2",
            formulaAr = "PAO2 = FiO2 × (Patm − 47) − (PaCO2 ÷ R)؛ والتدرج = PAO2 − PaO2",
            workedExampleEn = "FiO2 0.21, Patm 760 mmHg, PaCO2 40 mmHg, R 0.8, PaO2 95 mmHg -> PAO2 99.7 mmHg, A-a Gradient = 4.7 mmHg.",
            workedExampleAr = "FiO2 0.21، ضغط جوي 760 mmHg، PaCO2 40، معامل 0.8، PaO2 95 -> التدرج = 4.7 mmHg.",
            limitationsEn = "Widens physiologically with age (expected room-air upper estimate ≈ Age/4 + 4 mmHg) and increases non-linearly at higher FiO2.",
            limitationsAr = "يزداد طبيعياً مع التقدم بالعمر (~ العمر÷4 + 4) كما يتأثر بارتفاع FiO2.",
            primaryReference = "West JB, Respiratory Physiology: The Essentials; Wasserman K et al., Principles of Exercise Testing and Interpretation.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين المستنشق FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("pao2", "PaO2", "الضغط الشرياني للأكسجين PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("paco2", "PaCO2", "الضغط الشرياني لثاني أكسيد الكربون PaCO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 180.0),
                CalculatorInputFieldSpec("patm", "Barometric Pressure (Patm)", "الضغط الجوي (الافتراضي 760)", unitSpec = PRESSURE_MMHG_KPA, required = false, minConventional = 300.0, maxConventional = 900.0, defaultValue = "760"),
                CalculatorInputFieldSpec("rq", "Respiratory Quotient (R)", "المعامل التنفسي R (الافتراضي 0.8)", unitSpec = QUOTIENT_R, required = false, minConventional = 0.5, maxConventional = 1.2, defaultValue = "0.8"),
                CalculatorInputFieldSpec("age", "Age (Optional for Expected Normal)", "العمر (اختياري للمرجع الطبيعي)", type = CalculatorInputType.INTEGER, unitSpec = YEARS_UNIT, required = false, minConventional = 0.0, maxConventional = 120.0)
            )
        ),

        // 4. Oxygenation Index
        CalculatorDefinition(
            id = "oxygenation_index",
            number = 4,
            abbreviation = "OI",
            nameEn = "Oxygenation Index (OI)",
            nameAr = "مؤشر الأكسجة (OI)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Integrates FiO2, mean airway pressure (mPaw), and PaO2 to describe severity of hypoxemic respiratory failure during mechanical ventilation.",
            purposeAr = "يدمج FiO2 ومتوسط ضغط المجرى الهوائي (mPaw) وPaO2 لتقييم شدة الفشل التنفسي أثناء التهوية الميكانيكية.",
            formulaEn = "OI = (FiO2 × 100 × Mean Airway Pressure [cmH2O]) / PaO2 [mmHg]",
            formulaAr = "OI = (FiO2 × 100 × متوسط ضغط المجرى الهوائي) ÷ PaO2",
            workedExampleEn = "FiO2 = 0.80, Mean Airway Pressure = 15 cmH2O, PaO2 = 60 mmHg -> (80 × 15) / 60 = 20.0.",
            workedExampleAr = "FiO2 = 0.80، متوسط الضغط = 15 cmH2O، PaO2 = 60 mmHg -> المؤشر = 20.0.",
            limitationsEn = "Validated primarily in pediatric ARDS (PALICC) and neonatal hypoxemic failure; adult thresholds vary by ventilator mode and hemodynamic status.",
            limitationsAr = "دُرست عتباته أساساً في متلازمة الضائقة التنفسية لدى الأطفال وحديثي الولادة، وتختلف عند البالغين.",
            primaryReference = "Ortiz RM et al., J Pediatr 1987;110(6):934-939; PALICC Group, Pediatr Crit Care Med 2015.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("mpaw", "Mean Airway Pressure", "متوسط ضغط المجرى الهوائي", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 60.0),
                CalculatorInputFieldSpec("pao2", "PaO2", "الضغط الشرياني للأكسجين PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0)
            )
        ),

        // 5. ROX Index
        CalculatorDefinition(
            id = "rox_index",
            number = 5,
            abbreviation = "ROX",
            nameEn = "ROX Index",
            nameAr = "مؤشر ROX",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Describes respiratory oxygenation status during high-flow nasal cannula (HFNC) support using SpO2, FiO2, and respiratory rate.",
            purposeAr = "مؤشر وصفي لتقييم الاستجابة التنفسية أثناء الأكسجين عالي التدفق (HFNC) اعتماداً على SpO2 وFiO2 ومعدل التنفس.",
            formulaEn = "ROX = (SpO2 [%] / FiO2 [fraction]) / Respiratory Rate [breaths/min]",
            formulaAr = "ROX = (SpO2 ÷ FiO2 كسر عشري) ÷ معدل التنفس",
            workedExampleEn = "SpO2 = 92%, FiO2 = 0.50, RR = 20 breaths/min -> (92 / 0.50) / 20 = 9.20.",
            workedExampleAr = "SpO2 = 92%، FiO2 = 0.50، معدل التنفس = 20 -> (92 ÷ 0.50) ÷ 20 = 9.20.",
            limitationsEn = "Validated in hypoxemic pneumonia patients on HFNC (at 2, 6, and 12 hours); thresholds may differ in COPD, cardiogenic edema, or immunocompromised hosts.",
            limitationsAr = "تم التحقق منه أساساً في مرضى الالتهاب الرئوي ناقص الأكسجة على HFNC؛ وتختلف دلالته في الأمراض القلبية أو COPD.",
            primaryReference = "Roca O et al., Am J Respir Crit Care Med 2019;199(11):1368-1376.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("spo2", "SpO2", "تشبع الأكسجين SpO2", unitSpec = PERCENT_UNIT, minConventional = 20.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("fio2", "FiO2", "نسبة الأكسجين FiO2", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("rr", "Respiratory Rate", "معدل التنفس", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 90.0)
            )
        ),

        // 6. RSBI
        CalculatorDefinition(
            id = "rsbi",
            number = 6,
            abbreviation = "RSBI",
            nameEn = "Rapid Shallow Breathing Index (Tobin)",
            nameAr = "مؤشر التنفس السطحي السريع (RSBI)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Calculates the frequency-to-tidal-volume ratio (f/VT) measured during an unassisted spontaneous breathing trial.",
            purposeAr = "حساب نسبة معدل التنفس إلى الحجم المدي (f/VT) أثناء اختبار التنفس التلقائي.",
            formulaEn = "RSBI = Respiratory Rate [breaths/min] / Tidal Volume [L] (where Vt [L] = Vt [mL] / 1000)",
            formulaAr = "RSBI = معدل التنفس ÷ الحجم المدي باللتر (الحجم بالمل ÷ 1000)",
            workedExampleEn = "RR = 22 breaths/min, Tidal Volume = 450 mL (0.45 L) -> 22 / 0.45 = 48.9 breaths/min/L.",
            workedExampleAr = "معدل التنفس = 22، الحجم المدي = 450 mL (0.45 L) -> 48.9 نفس/دقيقة/لتر.",
            limitationsEn = "Measured ideally with zero/minimal pressure support; ongoing pressure support, small endotracheal tubes, or pain/anxiety alter the value.",
            limitationsAr = "يتأثر بمستوى ضغط الدعم التنفسي أو ضيق الأنبوب الرغامي أو الألم والقلق.",
            primaryReference = "Yang KL, Tobin MJ. N Engl J Med 1991;324(21):1445-1450.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("rr", "Respiratory Rate (f)", "معدل التنفس (f)", unitSpec = BREATHS_MIN, minConventional = 1.0, maxConventional = 90.0),
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, minConventional = 50.0, maxConventional = 2000.0)
            )
        ),

        // 7. Predicted Body Weight (PBW)
        CalculatorDefinition(
            id = "pbw",
            number = 7,
            abbreviation = "PBW",
            nameEn = "Predicted Body Weight (Devine / ARDSNet)",
            nameAr = "الوزن الجسمي المتوقع (PBW)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Computes sex- and height-based predicted body weight proportional to lung volume rather than actual body weight.",
            purposeAr = "حساب الوزن المتوقع المعتمد على الطول والجنس والمرتبط بحجم الرئة الفسيولوجي.",
            formulaEn = "Male: 50 + 0.91 × (Height [cm] − 152.4); Female: 45.5 + 0.91 × (Height [cm] − 152.4)",
            formulaAr = "الذكور: 50 + 0.91 × (الطول سم − 152.4)؛ الإناث: 45.5 + 0.91 × (الطول سم − 152.4)",
            workedExampleEn = "Male, Height = 175 cm -> 50 + 0.91 × (175 − 152.4) = 70.6 kg (arithmetic 6 mL/kg = 423 mL).",
            workedExampleAr = "ذكر بطول 175 سم -> 50 + 0.91 × 22.6 = 70.6 كغ.",
            limitationsEn = "Empirical adult formula less accurate at height extremes (< 152 cm / < 5 ft) and not validated for pediatric patients.",
            limitationsAr = "صيغة للبالغين تقل دقتها في القامات القصيرة جداً (< 152 سم) ولا تُستخدم للأطفال.",
            primaryReference = "Devine BJ, Drug Intell Clin Pharm 1974;8:650-655; ARDS Network, N Engl J Med 2000;342:1301-1308.",
            supportsUnitToggle = false,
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
                CalculatorInputFieldSpec("height_cm", "Standing / Supine Height", "الطول", unitSpec = HEIGHT_IN_CM, minConventional = 120.0, maxConventional = 230.0)
            )
        ),

        // 8. Driving Pressure
        CalculatorDefinition(
            id = "driving_pressure",
            number = 8,
            abbreviation = "ΔP",
            nameEn = "Respiratory System Driving Pressure",
            nameAr = "ضغط الدفع التنفسي (Driving Pressure)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Measures cyclic parenchymal pressure strain across the respiratory system during controlled mechanical ventilation.",
            purposeAr = "قياس فرق الضغط الدوري على النسيج الرئوي أثناء التهوية الميكانيكية المضبوطة.",
            formulaEn = "ΔP = Plateau Pressure (Pplat) − PEEP [cmH2O]",
            formulaAr = "ضغط الدفع = ضغط الهضبة (Pplat) − الضغط الزفيري (PEEP)",
            workedExampleEn = "Pplat = 26 cmH2O, PEEP = 12 cmH2O -> ΔP = 14.0 cmH2O.",
            workedExampleAr = "Pplat = 26، PEEP = 12 -> ΔP = 14.0 cmH2O.",
            limitationsEn = "Requires passive inspiration with an end-inspiratory hold and no auto-PEEP; chest-wall stiffness elevates Pplat without increasing transpulmonary ΔP.",
            limitationsAr = "يتطلب شروط تنفس مضبوط دون جهد تنفسي نشط ودون احتباس هوائي (Auto-PEEP) وقد يتأثر بصلابة جدار الصدر.",
            primaryReference = "Amato MBP et al., N Engl J Med 2015;372(8):747-755.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة (Pplat)", unitSpec = CMH2O_UNIT, minConventional = 2.0, maxConventional = 80.0),
                CalculatorInputFieldSpec("peep", "Total PEEP", "إجمالي PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 40.0)
            )
        ),

        // 9. Static & Dynamic Compliance
        CalculatorDefinition(
            id = "compliance",
            number = 9,
            abbreviation = "Cstat/Cdyn",
            nameEn = "Static & Dynamic Lung Compliance",
            nameAr = "المطاوعة الرئوية الساكنة والديناميكية",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Quantifies total respiratory system distensibility (Cstat) and combined resistance-elastance behavior (Cdyn).",
            purposeAr = "تقييم قابلية تمدد الجهاز التنفسي الساكنة (Cstat) والديناميكية (Cdyn).",
            formulaEn = "Cstat = VT [mL] / (Pplat − PEEP); Cdyn = VT [mL] / (PIP − PEEP)",
            formulaAr = "Cstat = الحجم المدي ÷ (Pplat − PEEP)؛ Cdyn = الحجم المدي ÷ (PIP − PEEP)",
            workedExampleEn = "VT 420 mL, Pplat 24, PIP 30, PEEP 10 cmH2O -> Cstat = 30.0 mL/cmH2O; Cdyn = 21.0 mL/cmH2O.",
            workedExampleAr = "VT 420، Pplat 24، PIP 30، PEEP 10 -> Cstat = 30.0 و Cdyn = 21.0 mL/cmH2O.",
            limitationsEn = "Accuracy depends on passive breath-hold measurements, absence of intrinsic PEEP, and intact circuit seal.",
            limitationsAr = "تعتمد الدقة على قياس ضغط الهضبة دون تسريب في الدارة أو جهد عفوي أو Auto-PEEP.",
            primaryReference = "Hess DR. Respiratory Mechanics in Mechanically Ventilated Patients. Respir Care 2014;59(11):1773-1794.",
            supportsUnitToggle = false,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_ml", "Tidal Volume (VT)", "الحجم المدي (VT)", unitSpec = VOLUME_ML, minConventional = 50.0, maxConventional = 2000.0),
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة (Pplat)", unitSpec = CMH2O_UNIT, minConventional = 2.0, maxConventional = 80.0),
                CalculatorInputFieldSpec("pip", "Peak Inspiratory Pressure (PIP)", "ضغط الذروة الشهيقي (PIP)", unitSpec = CMH2O_UNIT, minConventional = 2.0, maxConventional = 120.0),
                CalculatorInputFieldSpec("peep", "Total PEEP", "إجمالي PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 40.0)
            )
        ),

        // 10. Arterial Oxygen Content (CaO2)
        CalculatorDefinition(
            id = "cao2",
            number = 10,
            abbreviation = "CaO2",
            nameEn = "Arterial Oxygen Content (CaO2)",
            nameAr = "محتوى الأكسجين الشرياني (CaO2)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Calculates total oxygen carried per deciliter of arterial blood (hemoglobin-bound plus dissolved oxygen).",
            purposeAr = "حساب كمية الأكسجين الكلية المحمولة في الدم الشرياني (المرتبط بالهيموغلوبين والذائب في البلازما).",
            formulaEn = "CaO2 = (1.34 × Hb [g/dL] × SaO2 [fraction]) + (0.003 × PaO2 [mmHg])",
            formulaAr = "CaO2 = (1.34 × Hb × نسبة SaO2) + (0.003 × PaO2)",
            workedExampleEn = "Hb 14.0 g/dL, SaO2 98%, PaO2 95 mmHg -> (1.34 × 14 × 0.98) + (0.003 × 95) = 18.67 mL O2/dL.",
            workedExampleAr = "Hb 14، SaO2 98%، PaO2 95 -> الناتج = 18.67 mL O2/dL.",
            limitationsEn = "Does not reflect tissue oxygen delivery (DO2 = CaO2 × Cardiac Output × 10) or carboxyhemoglobin/methemoglobin interference unless functional SaO2 is measured via co-oximetry.",
            limitationsAr = "لا يقيس إيصال الأكسجين للأنسجة (DO2) ولا يكشف أول أكسيد الكربون دون جهاز قياس Co-oximetry.",
            primaryReference = "West JB. Respiratory Physiology: The Essentials; Pittman RN, Regulation of Tissue Oxygenation, 2011.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("hb", "Hemoglobin (Hb)", "الهيموغلوبين (Hb)", unitSpec = HB_GDL_GL, minConventional = 1.0, maxConventional = 25.0),
                CalculatorInputFieldSpec("sao2", "Arterial Oxygen Saturation (SaO2)", "تشبع الأكسجين الشرياني (SaO2)", unitSpec = PERCENT_UNIT, minConventional = 20.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("pao2", "PaO2", "الضغط الشرياني للأكسجين PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0)
            )
        ),

        // 11. Anion Gap & Albumin-Corrected Anion Gap
        CalculatorDefinition(
            id = "anion_gap",
            number = 11,
            abbreviation = "AG",
            nameEn = "Serum Anion Gap & Albumin-Corrected AG",
            nameAr = "الفجوة الأنيونية والمصححة بالألبومين",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Differentiates high-anion-gap from non-anion-gap metabolic acidosis and adjusts for hypoalbuminemia.",
            purposeAr = "تحديد الحماض الاستقلابي مرتفع الفجوة الأنيونية وتصحيحه عند انخفاض الألبومين.",
            formulaEn = "AG = Na − (Cl + HCO3); Corrected AG (Figge) = AG + 2.5 × (4.0 − Albumin [g/dL])",
            formulaAr = "الفجوة = Na − (Cl + HCO3)؛ المصححة = AG + 2.5 × (4.0 − الألبومين g/dL)",
            workedExampleEn = "Na 140, Cl 100, HCO3 16, Albumin 2.0 g/dL -> Uncorrected AG = 24.0; Corrected AG = 29.0 mEq/L.",
            workedExampleAr = "Na 140، Cl 100، HCO3 16، ألبومين 2.0 -> الفجوة 24.0 والمصححة 29.0 mEq/L.",
            limitationsEn = "Reference ranges vary slightly across ion-selective electrode analyzers (~8–12 mEq/L without K). Severe hyperlipidemia or bromide/iodide interference may distort Cl or AG.",
            limitationsAr = "تختلف القيم المرجعية قليلاً حسب جهاز المختبر؛ وتؤثر اضطرابات الشحوم الشديدة أو الهاليدات على قراءة الكلور.",
            primaryReference = "Emmett M, Narins RG, Medicine 1977;56:38-54; Figge J et al., Crit Care Med 1998;26(11):1807-1810.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("na", "Sodium (Na+)", "الصوديوم (Na+)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 90.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("cl", "Chloride (Cl−)", "الكلور (Cl−)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 50.0, maxConventional = 160.0),
                CalculatorInputFieldSpec("hco3", "Bicarbonate (HCO3−)", "البيكربونات (HCO3−)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 1.0, maxConventional = 70.0),
                CalculatorInputFieldSpec("albumin", "Serum Albumin (Optional)", "الألبومين (اختياري للتصحيح)", unitSpec = ALBUMIN_GDL_GL, required = false, minConventional = 0.5, maxConventional = 7.0)
            )
        ),

        // 12. Delta-Delta Ratio & Delta Gap
        CalculatorDefinition(
            id = "delta_delta",
            number = 12,
            abbreviation = "Δ/Δ",
            nameEn = "Delta-Delta Ratio & Delta Gap",
            nameAr = "نسبة دلتا-دلتا وفجوة دلتا",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Screens for concurrent metabolic acid-base disorders alongside high-anion-gap metabolic acidosis.",
            purposeAr = "الكشف عن الاضطرابات الاستقلابية المرافقة في حالات الحماض الاستقلابي مرتفع الفجوة الأنيونية.",
            formulaEn = "ΔAG = AG − 12; ΔHCO3 = 24 − HCO3; Delta-Delta Ratio = ΔAG / ΔHCO3; Delta Gap = ΔAG − ΔHCO3",
            formulaAr = "ΔAG = AG − 12؛ ΔHCO3 = 24 − HCO3؛ النسبة = ΔAG ÷ ΔHCO3",
            workedExampleEn = "Na 140, Cl 102, HCO3 14 -> AG = 24, ΔAG = 12, ΔHCO3 = 10 -> Ratio = 1.20 (Delta Gap = +2.0).",
            workedExampleAr = "Na 140، Cl 102، HCO3 14 -> AG = 24، نسبة دلتا-دلتا = 1.20.",
            limitationsEn = "Assumes baseline AG of 12 and HCO3 of 24 mEq/L and a 1:1 buffering stoichiometry; lactate and ketoacids have slightly different intracellular buffering ratios.",
            limitationsAr = "يفترض قيماً قاعدية 12 و24 mEq/L؛ كما يختلف معامل التخزين المؤقت قليلاً بين حمض اللبن والأجسام الكيتونية.",
            primaryReference = "Wrenn K, Ann Emerg Med 1990;19(11):1310-1313; Rastegar A, J Am Soc Nephrol 2007;18(9):2429-2431.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("na", "Sodium (Na+)", "الصوديوم (Na+)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 90.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("cl", "Chloride (Cl−)", "الكلور (Cl−)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 50.0, maxConventional = 160.0),
                CalculatorInputFieldSpec("hco3", "Bicarbonate (HCO3−)", "البيكربونات (HCO3−)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 1.0, maxConventional = 70.0),
                CalculatorInputFieldSpec("albumin", "Serum Albumin (Optional)", "الألبومين (اختياري)", unitSpec = ALBUMIN_GDL_GL, required = false, minConventional = 0.5, maxConventional = 7.0)
            )
        ),

        // 13. Winter's Formula
        CalculatorDefinition(
            id = "winters_formula",
            number = 13,
            abbreviation = "Winter",
            nameEn = "Winter's Formula (Metabolic Acidosis Compensation)",
            nameAr = "معادلة وينتر (المعاوضة التنفسية للحماض)",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Predicts expected arterial PaCO2 from respiratory compensation in simple metabolic acidosis.",
            purposeAr = "تقدير قيمة PaCO2 المتوقعة من المعاوضة التنفسية في الحماض الاستقلابي البسيط.",
            formulaEn = "Expected PaCO2 (mmHg) = (1.5 × HCO3 [mEq/L]) + 8 ± 2",
            formulaAr = "PaCO2 المتوقع = (1.5 × البيكربونات) + 8 ± 2 mmHg",
            workedExampleEn = "HCO3 = 12 mEq/L -> Expected PaCO2 = (1.5 × 12) + 8 = 26.0 mmHg (expected range 24.0–28.0 mmHg).",
            workedExampleAr = "HCO3 = 12 mEq/L -> المتوقع = 26.0 mmHg (المدى 24.0–28.0 mmHg).",
            limitationsEn = "Applies specifically to metabolic acidosis after respiratory steady state (~12–24h); less accurate in severe chronic acidemia or mixed primary disorders.",
            limitationsAr = "تُطبق في الحماض الاستقلابي بعد ثبات المعاوضة التنفسية (12–24 ساعة)، ولا تغني عن تقييم الرقم الهيدروجيني pH.",
            primaryReference = "Albert MS, Dell RB, Winters RW. Ann Intern Med 1967;66(2):312-322.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("hco3", "Bicarbonate (HCO3−)", "البيكربونات (HCO3−)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 1.0, maxConventional = 60.0),
                CalculatorInputFieldSpec("actual_paco2", "Measured PaCO2 (Optional)", "قيمة PaCO2 المقاسة (اختياري)", unitSpec = PRESSURE_MMHG_KPA, required = false, minConventional = 5.0, maxConventional = 180.0)
            )
        ),

        // 14. Sodium Correction for Hyperglycemia
        CalculatorDefinition(
            id = "corrected_sodium",
            number = 14,
            abbreviation = "Corr Na",
            nameEn = "Corrected Sodium for Hyperglycemia",
            nameAr = "تصحيح الصوديوم لارتفاع سكر الدم",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Estimates dilutional hyponatremia caused by osmotic water shift during marked hyperglycemia (Katz & Hillier factors).",
            purposeAr = "تقدير قيمة الصوديوم المصححة لتأثير الانتقال الأسموزي للماء أثناء ارتفاع سكر الدم.",
            formulaEn = "Katz: Na + 1.6 × ((Glucose − 100)/100); Hillier: Na + 2.4 × ((Glucose − 100)/100) [mg/dL]",
            formulaAr = "كاتز: Na + 1.6 × ((الغلوكوز − 100)÷100)؛ هيليير: بمعامل 2.4",
            workedExampleEn = "Measured Na = 130 mEq/L, Glucose = 500 mg/dL -> Katz = 136.4 mEq/L; Hillier = 139.6 mEq/L.",
            workedExampleAr = "Na = 130، السكر = 500 mg/dL -> كاتز 136.4 وهيليير 139.6 mmol/L.",
            limitationsEn = "Correction factor of 1.6 applies best around moderate hyperglycemia, whereas 2.4 is often cited when glucose > 400 mg/dL; interpret alongside serum osmolality.",
            limitationsAr = "معامل 1.6 مناسب للارتفاع المتوسط، بينما يزداد الانحراف إلى 2.4 عند سكر > 400 mg/dL.",
            primaryReference = "Katz MA, N Engl J Med 1973;289:843-844; Hillier TA et al., Am J Med 1999;106(4):399-403.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("na", "Measured Sodium (Na+)", "الصوديوم المقاس (Na+)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 90.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("glucose", "Serum Glucose", "سكر الدم", unitSpec = GLUCOSE_MGDL_MMOLL, minConventional = 20.0, maxConventional = 2500.0)
            )
        ),

        // 15. Albumin-Corrected Calcium
        CalculatorDefinition(
            id = "corrected_calcium",
            number = 15,
            abbreviation = "Corr Ca",
            nameEn = "Albumin-Corrected Serum Calcium",
            nameAr = "الكالسيوم المصحح بالألبومين",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Adjusts total serum calcium for altered albumin binding in hypoalbuminemic or hyperalbuminemic states.",
            purposeAr = "تعديل قراءة الكالسيوم الكلي لتعويض تغيرات الألبومين المصلي.",
            formulaEn = "Corrected Ca (mg/dL) = Measured Ca + 0.8 × (4.0 − Albumin [g/dL])",
            formulaAr = "الكالسيوم المصحح (mg/dL) = المقاس + 0.8 × (4.0 − الألبومين g/dL)",
            workedExampleEn = "Measured Ca = 7.6 mg/dL, Albumin = 2.0 g/dL -> 7.6 + 0.8 × (4.0 − 2.0) = 9.20 mg/dL.",
            workedExampleAr = "الكالسيوم 7.6، الألبومين 2.0 -> 7.6 + 1.6 = 9.20 mg/dL.",
            limitationsEn = "Payne formula correlates poorly in critically ill patients with acid-base disturbances; direct ionized calcium (iCa) is preferred when clinically indicated.",
            limitationsAr = "تقل دقة المعادلة في مرضى العناية الحرجة مع اضطرابات الحموضة، ويفضل قياس الكالسيوم المتأين (iCa) مباشرة.",
            primaryReference = "Payne RB et al., Br Med J 1973;4(5893):643-646.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ca", "Measured Total Calcium", "الكالسيوم الكلي المقاس", unitSpec = CALCIUM_MGDL_MMOLL, minConventional = 2.0, maxConventional = 25.0),
                CalculatorInputFieldSpec("albumin", "Serum Albumin", "الألبومين المصلي", unitSpec = ALBUMIN_GDL_GL, minConventional = 0.5, maxConventional = 7.0)
            )
        ),

        // 16. Serum Osmolality & Osmolar Gap
        CalculatorDefinition(
            id = "serum_osmolality",
            number = 16,
            abbreviation = "Osm/Gap",
            nameEn = "Calculated Serum Osmolality & Osmolar Gap",
            nameAr = "الأسمولالية المصلية والفجوة الأسمولالية",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            purposeEn = "Estimates serum osmolality and, when measured osmolality is supplied, computes the osmolar gap to screen for unmeasured osmoles.",
            purposeAr = "تقدير الأسمولالية المصلية وحساب الفجوة الأسمولالية عند إدخال القراءة المخبرية المقاسة.",
            formulaEn = "Calc Osm = (2 × Na) + (Glucose [mg/dL] / 18) + (BUN [mg/dL] / 2.8); Gap = Measured − Calculated",
            formulaAr = "الأسمولالية = (2 × الصوديوم) + (الغلوكوز÷18) + (BUN÷2.8)؛ الفجوة = المقاس − المحسوب",
            workedExampleEn = "Na 140, Glucose 180 mg/dL, BUN 28 mg/dL -> 280 + 10 + 10 = 300.0 mOsm/kg.",
            workedExampleAr = "Na 140، سكر 180، BUN 28 -> الأسمولالية المحسوبة = 300.0 mOsm/kg.",
            limitationsEn = "Assumes absence of ethanol unless separately accounted for; normal osmolar gap typically < 10 mOsm/kg (variability exists between laboratories).",
            limitationsAr = "يفترض غياب الإيثانول ما لم يُحسب مستقلاً؛ وتُفسر الفجوة ضمن السياق السريري والسمّي.",
            primaryReference = "Smithline N, Gardner KD, JAMA 1976;236(14):1594-1597; Kraut JA, Xing SX, Am J Kidney Dis 2008.",
            supportsUnitToggle = true,
            inputs = listOf(
                CalculatorInputFieldSpec("na", "Sodium (Na+)", "الصوديوم (Na+)", unitSpec = ELECTROLYTE_MEQ_MMOL, minConventional = 90.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("glucose", "Serum Glucose", "سكر الدم", unitSpec = GLUCOSE_MGDL_MMOLL, minConventional = 10.0, maxConventional = 2500.0),
                CalculatorInputFieldSpec("bun", "BUN / Urea", "نيتروجين اليوريا (BUN / Urea)", unitSpec = BUN_MGDL_UREA_MMOLL, minConventional = 0.5, maxConventional = 300.0),
                CalculatorInputFieldSpec("measured_osm", "Measured Osmolality (Optional)", "الأسمولالية المقاسة (اختياري)", unitSpec = OSM_UNIT, required = false, minConventional = 180.0, maxConventional = 600.0)
            )
        )
    )

    internal fun computeStaticCompliance(vtMl: Double, pplat: Double, peep: Double): Double =
        vtMl / (pplat - peep)

    internal fun computeDynamicCompliance(vtMl: Double, pip: Double, peep: Double): Double =
        vtMl / (pip - peep)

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
            "pf_ratio" -> {
                val pao2 = req("pao2")
                val fio2 = req("fio2")
                if (errorsEn.isNotEmpty() || pao2 == null || fio2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val pf = pao2 / fio2
                val interpEn = when {
                    pf <= 100.0 -> "P/F <= 100 mmHg: Matches severe hypoxemia range (Berlin Severe ARDS oxygenation stratum when PEEP >= 5 cmH2O)."
                    pf <= 200.0 -> "P/F 101–200 mmHg: Matches moderate hypoxemia range (Berlin Moderate ARDS oxygenation stratum)."
                    pf <= 300.0 -> "P/F 201–300 mmHg: Matches mild hypoxemia range (Berlin Mild ARDS oxygenation stratum)."
                    else -> "P/F > 300 mmHg: Above ARDS hypoxemia threshold (normal ~400–500 mmHg on room air)."
                }
                val interpAr = when {
                    pf <= 100.0 -> "P/F <= 100 mmHg: يقع ضمن نطاق نقص الأكسجة الشديد وفق تصنيف برلين (مع PEEP >= 5 cmH2O)."
                    pf <= 200.0 -> "P/F بين 101 و200 mmHg: يقع ضمن نطاق نقص الأكسجة المتوسط."
                    pf <= 300.0 -> "P/F بين 201 و300 mmHg: يقع ضمن نطاق نقص الأكسجة الخفيف."
                    else -> "P/F > 300 mmHg: أعلى من عتبة متلازمة الضائقة التنفسية الحادة."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pf, 1),
                        primaryUnit = "mmHg",
                        breakdownEn = listOf("PaO2 used: ${formatNumber(pao2, 1)} mmHg", "FiO2: ${formatNumber(fio2, 2)}"),
                        breakdownAr = listOf("PaO2 المحول: ${formatNumber(pao2, 1)} mmHg", "FiO2: ${formatNumber(fio2, 2)}"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "sf_ratio" -> {
                val spo2 = req("spo2")
                val fio2 = req("fio2")
                if (errorsEn.isNotEmpty() || spo2 == null || fio2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val sf = spo2 / fio2
                val caveatEn = if (spo2 > 97.0) " Note: SpO2 > 97% limits S/F correlation because of the flat dissociation curve." else ""
                val caveatAr = if (spo2 > 97.0) " تنبيه: تقل دقة النسبة عند SpO2 > 97%." else ""
                val interpEn = when {
                    sf <= 235.0 -> "S/F <= 235 (Rice et al. correlates broadly with P/F <= 200 mmHg).$caveatEn"
                    sf <= 315.0 -> "S/F 236–315 (Rice et al. correlates broadly with P/F 201–300 mmHg).$caveatEn"
                    else -> "S/F > 315 (above the standard S/F 315 hypoxemia surrogate cutoff).$caveatEn"
                }
                val interpAr = when {
                    sf <= 235.0 -> "S/F <= 235 (يرتبط إحصائياً بنسبة P/F <= 200 mmHg).$caveatAr"
                    sf <= 315.0 -> "S/F بين 236 و315 (يرتبط إحصائياً بنسبة P/F بين 201 و300 mmHg).$caveatAr"
                    else -> "S/F > 315 (أعلى من عتبة S/F المرجعية).$caveatAr"
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(sf, 1),
                        primaryUnit = "ratio",
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "aa_gradient" -> {
                val fio2 = req("fio2")
                val pao2 = req("pao2")
                val paco2 = req("paco2")
                val patm = opt("patm") ?: 760.0
                val rq = opt("rq") ?: 0.8
                val age = opt("age")
                if (errorsEn.isNotEmpty() || fio2 == null || pao2 == null || paco2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (patm <= 47.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Barometric pressure must exceed water vapor pressure (47 mmHg).",
                        "يجب أن يتجاوز الضغط الجوي ضغط بخار الماء (47 mmHg)."
                    )
                }
                val pAlveolar = fio2 * (patm - 47.0) - (paco2 / rq)
                val aaMmHg = pAlveolar - pao2
                val aaDisp = formatValueForDisplay(aaMmHg, PRESSURE_MMHG_KPA, unitSystem)
                val unit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
                val expectedMax = age?.let { (it / 4.0) + 4.0 }
                val bkEn = mutableListOf(
                    "Alveolar PAO2: ${formatNumber(pAlveolar, 1)} mmHg",
                    "Arterial PaO2: ${formatNumber(pao2, 1)} mmHg"
                )
                val bkAr = mutableListOf(
                    "الضغط السنخي PAO2: ${formatNumber(pAlveolar, 1)} mmHg",
                    "الضغط الشرياني PaO2: ${formatNumber(pao2, 1)} mmHg"
                )
                if (expectedMax != null) {
                    bkEn += "Age-expected room-air upper estimate (Age/4 + 4): ${formatNumber(expectedMax, 1)} mmHg"
                    bkAr += "التقدير الطبيعي المتوقع حسب العمر (على هواء الغرفة): ${formatNumber(expectedMax, 1)} mmHg"
                }
                val (interpEn, interpAr) = when {
                    aaMmHg < 0.0 -> "Negative A-a gradient reflects likely measurement timing mismatch, hyperventilation overshoot, or FiO2 entry discrepancy." to "القيمة السالبة قد تشير إلى عدم تطابق توقيت العينة أو دقة قيمة FiO2 المدخلة."
                    expectedMax != null && aaMmHg > expectedMax -> "Elevated A-a gradient above age-expected estimate, consistent with impaired gas exchange (V/Q mismatch, shunt, or diffusion defect)." to "ارتفاع في التدرج السنخي الشرياني فوق المتوقع للعمر، مما يتوافق مع اضطراب التبادل الغازي."
                    aaMmHg > 20.0 -> "Widened A-a gradient (elevated compared with young-adult room-air baseline < 15–20 mmHg), consistent with V/Q mismatch, shunt, or diffusion limitation." to "اتساع في التدرج السنخي الشرياني يشير عادةً إلى خلل التهوية/التروية أو التحويلة الرئوية."
                    else -> "A-a gradient within typical resting room-air physiologic range." to "التدرج ضمن النطاق الفسيولوجي الاعتيادي على هواء الغرفة."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(aaDisp, 1),
                        primaryUnit = unit,
                        breakdownEn = bkEn,
                        breakdownAr = bkAr,
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "oxygenation_index" -> {
                val fio2 = req("fio2")
                val mpaw = req("mpaw")
                val pao2 = req("pao2")
                if (errorsEn.isNotEmpty() || fio2 == null || mpaw == null || pao2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val oi = (fio2 * 100.0 * mpaw) / pao2
                val (interpEn, interpAr) = when {
                    oi < 4.0 -> "OI < 4: Mild oxygenation impairment in PALICC pediatric ARDS stratification." to "مؤشر < 4: درجة خفيفة في تصنيف الأكسجة."
                    oi < 8.0 -> "OI 4 to < 8: Mild-to-moderate PALICC oxygenation stratum." to "مؤشر 4 إلى أقل من 8: نطاق خفيف إلى متوسط."
                    oi < 16.0 -> "OI 8 to < 16: Moderate PALICC oxygenation stratum." to "مؤشر 8 إلى أقل من 16: نطاق متوسط."
                    else -> "OI >= 16: Severe oxygenation impairment stratum (higher respiratory support intensity relative to PaO2)." to "مؤشر >= 16: شدة عالية في اختلال الأكسجة."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(oi, 1),
                        primaryUnit = "index",
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "rox_index" -> {
                val spo2 = req("spo2")
                val fio2 = req("fio2")
                val rr = req("rr")
                if (errorsEn.isNotEmpty() || spo2 == null || fio2 == null || rr == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val rox = (spo2 / fio2) / rr
                val (interpEn, interpAr) = when {
                    rox >= 4.88 -> "ROX >= 4.88: Associated in Roca et al. (2019) with lower likelihood of HFNC failure when assessed at 2, 6, and 12 hours." to "ROX >= 4.88: ارتبط في دراسة Roca 2019 باحتمالية أقل لفشل الأكسجين عالي التدفق عند التقييم التسلسلي."
                    rox < 2.85 -> "ROX < 2.85: Below the 2-hour high-risk cutoff cited by Roca et al. (2019) for HFNC failure; warrants close clinical reassessment." to "ROX < 2.85: دون عتبة الساعتين المرتبطة بزيادة خطر فشل HFNC ويستدعي إعادة تقييم سريري دقيق."
                    else -> "ROX 2.85–4.87: Indeterminate / transitional zone; trend serially with respiratory mechanics and clinical status." to "ROX بين 2.85 و4.87: منطقة بينية تستدعي المتابعة التسلسلية للحالة السريرية."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(rox, 2),
                        primaryUnit = "index",
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "rsbi" -> {
                val rr = req("rr")
                val vtMl = req("vt_ml")
                if (errorsEn.isNotEmpty() || rr == null || vtMl == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val vtL = vtMl / 1000.0
                val rsbi = rr / vtL
                val (interpEn, interpAr) = if (rsbi <= 105.0) {
                    "RSBI <= 105 breaths/min/L: Historically associated with higher spontaneous breathing trial tolerance in Yang & Tobin (1991)." to
                        "RSBI <= 105: يرتبط تاريخياً باحتمالية أعلى لتحمل اختبار التنفس التلقائي (دراسة Yang & Tobin 1991)."
                } else {
                    "RSBI > 105 breaths/min/L: Rapid shallow breathing pattern associated with reduced unassisted breathing trial tolerance." to
                        "RSBI > 105: نمط تنفس سطحي سريع يرتبط بانخفاض احتمالية تحمل التنفس التلقائي دون دعم."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(rsbi, 1),
                        primaryUnit = "breaths/min/L",
                        breakdownEn = listOf("Tidal volume in liters: ${formatNumber(vtL, 3)} L"),
                        breakdownAr = listOf("الحجم المدي باللتر: ${formatNumber(vtL, 3)} لتر"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "pbw" -> {
                val sex = inputs["sex"]?.trim().orEmpty().ifBlank { "M" }
                val heightCm = req("height_cm")
                if (errorsEn.isNotEmpty() || heightCm == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val base = if (sex == "F") 45.5 else 50.0
                val pbw = base + 0.91 * (heightCm - 152.4)
                if (pbw <= 0.0) {
                    return CalculatorEvaluation.ValidationError(
                        "Computed PBW is non-positive; Devine adult formula is not valid at this height.",
                        "الناتج غير صالح؛ معادلة ديفين للبالغين غير مناسبة لهذا الطول."
                    )
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pbw, 1),
                        primaryUnit = "kg",
                        breakdownEn = listOf(
                            "4 mL/kg PBW reference arithmetic: ${formatNumber(pbw * 4.0, 0)} mL",
                            "6 mL/kg PBW reference arithmetic: ${formatNumber(pbw * 6.0, 0)} mL",
                            "8 mL/kg PBW reference arithmetic: ${formatNumber(pbw * 8.0, 0)} mL"
                        ),
                        breakdownAr = listOf(
                            "مرجع حسابي 4 مل/كغ: ${formatNumber(pbw * 4.0, 0)} مل",
                            "مرجع حسابي 6 مل/كغ: ${formatNumber(pbw * 6.0, 0)} مل",
                            "مرجع حسابي 8 مل/كغ: ${formatNumber(pbw * 8.0, 0)} مل"
                        ),
                        interpretationEn = "Calculated adult Predicted Body Weight from sex and height. Reference mL/kg numbers above are pure weight-scaling arithmetic for educational review, not an individualized ventilator prescription.",
                        interpretationAr = "الوزن الجسمي المتوقع المحسوب من الطول والجنس. الأرقام المرجعية بالمليلتر/كغ حسابات قياسية تعليمية وليست وصفة تهوية فردية."
                    )
                )
            }

            "driving_pressure" -> {
                val pplat = req("pplat")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || pplat == null || peep == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pplat < peep) {
                    return CalculatorEvaluation.ValidationError(
                        "Plateau pressure (Pplat) must be greater than or equal to PEEP.",
                        "يجب أن يكون ضغط الهضبة (Pplat) مساوياً أو أكبر من PEEP."
                    )
                }
                val dp = pplat - peep
                val (interpEn, interpAr) = if (dp < 15.0) {
                    "Driving pressure < 15 cmH2O: Below the 15 cmH2O threshold associated with lower mortality in Amato et al. (2015)." to
                        "ضغط الدفع < 15 cmH2O: دون عتبة 15 cmH2O المذكورة في دراسة Amato (2015)."
                } else {
                    "Driving pressure >= 15 cmH2O: Elevated cyclic parenchymal pressure delta compared with Amato et al. (2015) threshold." to
                        "ضغط الدفع >= 15 cmH2O: ارتفاع في فرق الضغط الدوري مقارنة بالعتبة المرجعية (15 cmH2O)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(dp, 1),
                        primaryUnit = "cmH2O",
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "compliance" -> {
                val vtMl = req("vt_ml")
                val pplat = req("pplat")
                val pip = req("pip")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || vtMl == null || pplat == null || pip == null || peep == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                if (pplat <= peep || pip <= peep) {
                    return CalculatorEvaluation.ValidationError(
                        "Both Pplat and PIP must be strictly greater than PEEP to avoid zero/negative pressure delta.",
                        "يجب أن يكون كل من Pplat وPIP أكبر من PEEP لتجنب القسمة على صفر أو قيمة سالبة."
                    )
                }
                if (pip < pplat) {
                    return CalculatorEvaluation.ValidationError(
                        "Peak Inspiratory Pressure (PIP) cannot be lower than Plateau Pressure (Pplat).",
                        "لا يمكن أن يكون ضغط الذروة (PIP) أقل من ضغط الهضبة (Pplat)."
                    )
                }
                val cstat = computeStaticCompliance(vtMl, pplat, peep)
                val cdyn = computeDynamicCompliance(vtMl, pip, peep)
                val resistiveDelta = pip - pplat
                val (interpEn, interpAr) = when {
                    cstat < 30.0 -> "Reduced static compliance (< 30 mL/cmH2O); PIP−Pplat gradient = ${formatNumber(resistiveDelta, 1)} cmH2O." to
                        "انخفاض في المطاوعة الساكنة (< 30 mL/cmH2O)؛ فرق PIP−Pplat = ${formatNumber(resistiveDelta, 1)} cmH2O."
                    cstat < 50.0 -> "Moderately reduced static compliance (30–49 mL/cmH2O); PIP−Pplat gradient = ${formatNumber(resistiveDelta, 1)} cmH2O." to
                        "انخفاض متوسط في المطاوعة الساكنة (30–49 mL/cmH2O)."
                    else -> "Static compliance >= 50 mL/cmH2O (within typical ventilated adult reference range 50–80 mL/cmH2O)." to
                        "المطاوعة الساكنة >= 50 mL/cmH2O (ضمن النطاق المرجعي المعتاد للبالغين 50–80)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(cstat, 1),
                        primaryUnit = "mL/cmH2O (Cstat)",
                        secondaryValueFormatted = formatNumber(cdyn, 1),
                        secondaryUnit = "mL/cmH2O (Cdyn)",
                        breakdownEn = listOf(
                            "Static Compliance (Cstat): ${formatNumber(cstat, 1)} mL/cmH2O",
                            "Dynamic Compliance (Cdyn): ${formatNumber(cdyn, 1)} mL/cmH2O",
                            "Airway Resistive Gradient (PIP − Pplat): ${formatNumber(resistiveDelta, 1)} cmH2O"
                        ),
                        breakdownAr = listOf(
                            "المطاوعة الساكنة (Cstat): ${formatNumber(cstat, 1)} mL/cmH2O",
                            "المطاوعة الديناميكية (Cdyn): ${formatNumber(cdyn, 1)} mL/cmH2O",
                            "تدرج مقاومة المجرى (PIP − Pplat): ${formatNumber(resistiveDelta, 1)} cmH2O"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "cao2" -> {
                val hb = req("hb")
                val sao2 = req("sao2")
                val pao2 = req("pao2")
                if (errorsEn.isNotEmpty() || hb == null || sao2 == null || pao2 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val bound = 1.34 * hb * (sao2 / 100.0)
                val dissolved = 0.003 * pao2
                val cao2 = bound + dissolved
                val (interpEn, interpAr) = when {
                    cao2 < 14.0 -> "Low arterial oxygen content (< 14 mL O2/dL), reflecting reduced hemoglobin, arterial desaturation, or both." to
                        "انخفاض محتوى الأكسجين الشرياني (< 14 mL O2/dL) نتيجة نقص الهيموغلوبين أو نقص التشبع."
                    cao2 <= 21.0 -> "Arterial oxygen content within typical adult physiologic range (~16–20 mL O2/dL depending on Hb)." to
                        "محتوى الأكسجين الشرياني ضمن المدى الفسيولوجي المعتاد (~16–20 mL O2/dL)."
                    else -> "Elevated arterial oxygen content (> 21 mL O2/dL), typically seen with erythrocytosis/elevated hemoglobin." to
                        "ارتفاع محتوى الأكسجين الشرياني (> 21 mL O2/dL)، يرتبط عادةً بارتفاع الهيموغلوبين."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(cao2, 2),
                        primaryUnit = "mL O2/dL",
                        breakdownEn = listOf(
                            "Hb-bound O2: ${formatNumber(bound, 2)} mL O2/dL",
                            "Dissolved O2: ${formatNumber(dissolved, 2)} mL O2/dL"
                        ),
                        breakdownAr = listOf(
                            "الأكسجين المرتبط بالهيموغلوبين: ${formatNumber(bound, 2)} mL O2/dL",
                            "الأكسجين الذائب: ${formatNumber(dissolved, 2)} mL O2/dL"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "anion_gap" -> {
                val na = req("na")
                val cl = req("cl")
                val hco3 = req("hco3")
                val alb = opt("albumin")
                if (errorsEn.isNotEmpty() || na == null || cl == null || hco3 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val ag = na - (cl + hco3)
                val agCorr = alb?.let { ag + 2.5 * (4.0 - it) }
                val effectiveAg = agCorr ?: ag
                val unit = ELECTROLYTE_MEQ_MMOL.unitFor(unitSystem)
                val bkEn = mutableListOf("Uncorrected Anion Gap: ${formatNumber(ag, 1)} $unit")
                val bkAr = mutableListOf("الفجوة الأنيونية غير المصححة: ${formatNumber(ag, 1)} $unit")
                if (agCorr != null) {
                    bkEn += "Albumin-Corrected AG (Figge): ${formatNumber(agCorr, 1)} $unit"
                    bkAr += "الفجوة المصححة بالألبومين: ${formatNumber(agCorr, 1)} $unit"
                }
                val (interpEn, interpAr) = when {
                    effectiveAg > 12.0 -> "Elevated anion gap (> 12 $unit), consistent with increased unmeasured anions (high-AG metabolic acidosis pattern)." to
                        "ارتفاع الفجوة الأنيونية (> 12 $unit)، يتماشى مع وجود أنيونات غير مقاسة (حماض استقلابي مرتفع الفجوة)."
                    effectiveAg < 3.0 -> "Markedly low anion gap (< 3 $unit); consider hypoalbuminemia, laboratory error, paraproteinemia, or unmeasured cations." to
                        "انخفاض ملحوظ في الفجوة الأنيونية (< 3 $unit)؛ راجع الألبومين أو تداخل مخبري."
                    else -> "Anion gap within typical reference range (~8–12 $unit)." to
                        "الفجوة الأنيونية ضمن النطاق المرجعي المعتاد (~8–12 $unit)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(effectiveAg, 1),
                        primaryUnit = unit,
                        secondaryValueFormatted = if (agCorr != null) formatNumber(ag, 1) else "",
                        secondaryUnit = if (agCorr != null) "$unit (raw)" else "",
                        breakdownEn = bkEn,
                        breakdownAr = bkAr,
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "delta_delta" -> {
                val na = req("na")
                val cl = req("cl")
                val hco3 = req("hco3")
                val alb = opt("albumin")
                if (errorsEn.isNotEmpty() || na == null || cl == null || hco3 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val rawAg = na - (cl + hco3)
                val ag = alb?.let { rawAg + 2.5 * (4.0 - it) } ?: rawAg
                val deltaAg = ag - 12.0
                val deltaHco3 = 24.0 - hco3
                val deltaGap = deltaAg - deltaHco3
                val unit = ELECTROLYTE_MEQ_MMOL.unitFor(unitSystem)
                if (deltaHco3 <= 0.0) {
                    return CalculatorEvaluation.Success(
                        CalculatorResult(
                            primaryValueFormatted = formatNumber(deltaGap, 1),
                            primaryUnit = "$unit (Delta Gap)",
                            breakdownEn = listOf(
                                "Anion Gap used: ${formatNumber(ag, 1)} $unit",
                                "ΔAG = ${formatNumber(deltaAg, 1)}, ΔHCO3 = ${formatNumber(deltaHco3, 1)} (ratio undefined when HCO3 >= 24)"
                            ),
                            breakdownAr = listOf(
                                "الفجوة المستخدمة: ${formatNumber(ag, 1)} $unit",
                                "ΔAG = ${formatNumber(deltaAg, 1)}، ΔHCO3 = ${formatNumber(deltaHco3, 1)} (النسبة غير معرفة عند HCO3 >= 24)"
                            ),
                            interpretationEn = if (deltaGap > 6.0) {
                                "Positive Delta Gap (> +6 $unit) with HCO3 >= 24 suggests concurrent metabolic alkalosis alongside elevated AG."
                            } else {
                                "HCO3 is >= 24 $unit so Delta-Delta ratio denominator is <= 0; interpret Delta Gap alongside ABG pH and PaCO2."
                            },
                            interpretationAr = "قيمة البيكربونات >= 24 $unit؛ يُفسَّر فرق دلتا مع غازات الدم الشرياني."
                        )
                    )
                }
                val ratio = deltaAg / deltaHco3
                val (interpEn, interpAr) = when {
                    ratio < 0.4 -> "Ratio < 0.4: Hyperchloremic non-anion-gap metabolic acidosis pattern." to
                        "النسبة < 0.4: يتماشى مع حماض استقلابي طبيعي الفجوة (فرط الكلور)."
                    ratio < 1.0 -> "Ratio 0.4–0.99: Combined high-anion-gap and non-anion-gap metabolic acidosis pattern." to
                        "النسبة بين 0.4 و0.99: احتمال تشارك حماض مرتفع الفجوة مع حماض طبيعي الفجوة."
                    ratio <= 2.0 -> "Ratio 1.0–2.0: Typical range for uncomplicated high-anion-gap metabolic acidosis." to
                        "النسبة بين 1.0 و2.0: النطاق المعتاد لحماض استقلابي مرتفع الفجوة غير مختلط."
                    else -> "Ratio > 2.0: Concurrent metabolic alkalosis or chronic respiratory acidosis with baseline elevated HCO3." to
                        "النسبة > 2.0: يشير إلى قلاء استقلابي مرافق أو احتباس CO2 مزمن."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(ratio, 2),
                        primaryUnit = "ratio",
                        secondaryValueFormatted = formatNumber(deltaGap, 1),
                        secondaryUnit = "$unit (Delta Gap)",
                        breakdownEn = listOf(
                            "AG used: ${formatNumber(ag, 1)} $unit",
                            "ΔAG (AG − 12): ${formatNumber(deltaAg, 1)} $unit",
                            "ΔHCO3 (24 − HCO3): ${formatNumber(deltaHco3, 1)} $unit"
                        ),
                        breakdownAr = listOf(
                            "الفجوة الأنيونية: ${formatNumber(ag, 1)} $unit",
                            "ΔAG (AG − 12): ${formatNumber(deltaAg, 1)} $unit",
                            "ΔHCO3 (24 − HCO3): ${formatNumber(deltaHco3, 1)} $unit"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "winters_formula" -> {
                val hco3 = req("hco3")
                val actualPaco2 = opt("actual_paco2")
                if (errorsEn.isNotEmpty() || hco3 == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val expected = 1.5 * hco3 + 8.0
                val low = (expected - 2.0).coerceAtLeast(5.0)
                val high = expected + 2.0
                val expectedDisp = formatValueForDisplay(expected, PRESSURE_MMHG_KPA, unitSystem)
                val lowDisp = formatValueForDisplay(low, PRESSURE_MMHG_KPA, unitSystem)
                val highDisp = formatValueForDisplay(high, PRESSURE_MMHG_KPA, unitSystem)
                val unit = PRESSURE_MMHG_KPA.unitFor(unitSystem)
                val (interpEn, interpAr) = when {
                    actualPaco2 == null -> "Expected compensatory PaCO2 range: ${formatNumber(lowDisp, 1)}–${formatNumber(highDisp, 1)} $unit." to
                        "المدى المتوقع للمعاوضة التنفسية: ${formatNumber(lowDisp, 1)}–${formatNumber(highDisp, 1)} $unit."
                    actualPaco2 > high -> "Measured PaCO2 exceeds Winter's upper bound (${formatNumber(highDisp, 1)} $unit), consistent with concomitant respiratory acidosis." to
                        "قيمة PaCO2 المقاسة أعلى من المدى المتوقع (${formatNumber(highDisp, 1)} $unit)، مما يشير إلى حماض تنفسي مرافق."
                    actualPaco2 < low -> "Measured PaCO2 is below Winter's lower bound (${formatNumber(lowDisp, 1)} $unit), consistent with concomitant respiratory alkalosis." to
                        "قيمة PaCO2 المقاسة أدنى من المدى المتوقع (${formatNumber(lowDisp, 1)} $unit)، مما يشير إلى قلاء تنفسي مرافق."
                    else -> "Measured PaCO2 lies within Winter's expected compensation range (${formatNumber(lowDisp, 1)}–${formatNumber(highDisp, 1)} $unit)." to
                        "قيمة PaCO2 المقاسة ضمن مدى المعاوضة التنفسية المتوقع."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(expectedDisp, 1),
                        primaryUnit = unit,
                        breakdownEn = listOf("Expected range (±2 mmHg): ${formatNumber(lowDisp, 1)}–${formatNumber(highDisp, 1)} $unit"),
                        breakdownAr = listOf("المدى المتوقع (±2 mmHg): ${formatNumber(lowDisp, 1)}–${formatNumber(highDisp, 1)} $unit"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "corrected_sodium" -> {
                val na = req("na")
                val glucose = req("glucose")
                if (errorsEn.isNotEmpty() || na == null || glucose == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val excessFactor = (glucose - 100.0) / 100.0
                val katz = if (glucose > 100.0) na + 1.6 * excessFactor else na
                val hillier = if (glucose > 100.0) na + 2.4 * excessFactor else na
                val unit = ELECTROLYTE_MEQ_MMOL.unitFor(unitSystem)
                val (interpEn, interpAr) = if (glucose <= 100.0) {
                    "Glucose <= 100 mg/dL (5.55 mmol/L): No hyperglycemia osmotic correction needed." to
                        "السكر <= 100 mg/dL: لا يلزم تصحيح أسموزي لارتفاع السكر."
                } else {
                    "Katz (1.6 factor): ${formatNumber(katz, 1)} $unit; Hillier (2.4 factor): ${formatNumber(hillier, 1)} $unit. Corrected Na > 145 suggests hypertonic dehydration." to
                        "حسب كاتز (1.6): ${formatNumber(katz, 1)} $unit؛ وحسب هيليير (2.4): ${formatNumber(hillier, 1)} $unit."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(katz, 1),
                        primaryUnit = "$unit (Katz)",
                        secondaryValueFormatted = formatNumber(hillier, 1),
                        secondaryUnit = "$unit (Hillier)",
                        breakdownEn = listOf(
                            "Glucose in mg/dL: ${formatNumber(glucose, 0)} mg/dL",
                            "Katz (1.6 per 100 mg/dL > 100): ${formatNumber(katz, 1)} $unit",
                            "Hillier (2.4 per 100 mg/dL > 100): ${formatNumber(hillier, 1)} $unit"
                        ),
                        breakdownAr = listOf(
                            "الغلوكوز بوحدة mg/dL: ${formatNumber(glucose, 0)} mg/dL",
                            "معادلة كاتز (1.6): ${formatNumber(katz, 1)} $unit",
                            "معادلة هيليير (2.4): ${formatNumber(hillier, 1)} $unit"
                        ),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "corrected_calcium" -> {
                val ca = req("ca")
                val alb = req("albumin")
                if (errorsEn.isNotEmpty() || ca == null || alb == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val corrCa = ca + 0.8 * (4.0 - alb)
                val corrDisp = formatValueForDisplay(corrCa, CALCIUM_MGDL_MMOLL, unitSystem)
                val unit = CALCIUM_MGDL_MMOLL.unitFor(unitSystem)
                val (interpEn, interpAr) = when {
                    corrCa < 8.5 -> "Corrected calcium < 8.5 mg/dL (2.12 mmol/L): Consistent with hypocalcemia (confirm with ionized Ca if acid-base shifts or critical illness present)." to
                        "الكالسيوم المصحح < 8.5 mg/dL: يتوافق مع نقص الكالسيوم (يفضل تأكيده بالكالسيوم المتأين)."
                    corrCa > 10.5 -> "Corrected calcium > 10.5 mg/dL (2.62 mmol/L): Consistent with hypercalcemia." to
                        "الكالسيوم المصحح > 10.5 mg/dL: يتوافق مع فرط الكالسيوم."
                    else -> "Corrected calcium within typical adult reference range (8.5–10.5 mg/dL / 2.12–2.62 mmol/L)." to
                        "الكالسيوم المصحح ضمن المدى المرجعي المعتاد (8.5–10.5 mg/dL)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(corrDisp, 2),
                        primaryUnit = unit,
                        breakdownEn = listOf("Albumin used: ${formatNumber(alb, 2)} g/dL"),
                        breakdownAr = listOf("الألبومين: ${formatNumber(alb, 2)} g/dL"),
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            "serum_osmolality" -> {
                val na = req("na")
                val glucose = req("glucose")
                val bun = req("bun")
                val measured = opt("measured_osm")
                if (errorsEn.isNotEmpty() || na == null || glucose == null || bun == null) {
                    return CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))
                }
                val calcOsm = (2.0 * na) + (glucose / 18.0) + (bun / 2.8)
                val gap = measured?.let { it - calcOsm }
                val unit = OSM_UNIT.unitFor(unitSystem)
                val bkEn = mutableListOf(
                    "2 × Na contribution: ${formatNumber(2.0 * na, 1)} $unit",
                    "Glucose/18 contribution: ${formatNumber(glucose / 18.0, 1)} $unit",
                    "BUN/2.8 contribution: ${formatNumber(bun / 2.8, 1)} $unit"
                )
                val bkAr = mutableListOf(
                    "مساهمة الصوديوم (2×Na): ${formatNumber(2.0 * na, 1)} $unit",
                    "مساهمة الغلوكوز: ${formatNumber(glucose / 18.0, 1)} $unit",
                    "مساهمة اليوريا: ${formatNumber(bun / 2.8, 1)} $unit"
                )
                if (gap != null) {
                    bkEn += "Osmolar Gap (Measured − Calculated): ${formatNumber(gap, 1)} $unit"
                    bkAr += "الفجوة الأسمولالية (المقاس − المحسوب): ${formatNumber(gap, 1)} $unit"
                }
                val (interpEn, interpAr) = when {
                    gap != null && gap >= 10.0 -> "Elevated osmolar gap (>= 10 $unit); consider unmeasured low-molecular-weight osmoles (e.g., alcohols/glycols) within clinical context." to
                        "ارتفاع الفجوة الأسمولالية (>= 10 $unit)؛ يشير إلى وجود مواد أسموزية غير مقاسة."
                    calcOsm < 275.0 -> "Calculated serum osmolality < 275 $unit (hypo-osmolar range)." to
                        "الأسمولالية المحسوبة < 275 $unit (نطاق منخفض الأسمولالية)."
                    calcOsm > 295.0 -> "Calculated serum osmolality > 295 $unit (hyperosmolar range)." to
                        "الأسمولالية المحسوبة > 295 $unit (نطاق مرتفع الأسمولالية)."
                    else -> "Calculated serum osmolality within typical reference range (275–295 $unit)." to
                        "الأسمولالية المحسوبة ضمن النطاق المرجعي المعتاد (275–295 $unit)."
                }
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(calcOsm, 1),
                        primaryUnit = unit,
                        secondaryValueFormatted = gap?.let { formatNumber(it, 1) } ?: "",
                        secondaryUnit = if (gap != null) "$unit (Gap)" else "",
                        breakdownEn = bkEn,
                        breakdownAr = bkAr,
                        interpretationEn = interpEn,
                        interpretationAr = interpAr
                    )
                )
            }

            else -> null
        }
    }
}
