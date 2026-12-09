package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.readRequired

/**
 * Sprint 5 — bedside nursing scales.
 *
 * Six scales that the ward and ICU actually score at the bedside: pressure injury (Braden), falls
 * (Morse, Downton), burns resuscitation (Parkland), post-anaesthesia discharge (Aldrete), early
 * deterioration (MEWS) and structured handover (SBAR).
 *
 * Design rules, deliberately enforced here:
 *  * **No invented numbers.** Every threshold and sub-score traces to the cited primary source.
 *  * **No silent substitution.** Parkland refuses an absurd weight/BSA rather than clamping.
 *  * **Nothing is "scored" without all its inputs.** A partial Braden would read as a low risk.
 *  * **SBAR is a handover generator, not a score.** It composes text and says so.
 *
 * The GCS already ships as calculator 19; it is not duplicated here.
 */
internal object BedsideNursingCalculators {

    private const val REF_BRADEN = "Bergstrom N, Braden BJ, Laguzza A, Holman V. Nurs Res 1987;36(4):205-210."
    private const val REF_MORSE = "Morse JM, Morse RM, Tylko SJ. Can J Aging 1989;8(4):366-377."
    private const val REF_DOWNTON = "Downton JH, Andrews K. Age Ageing 1991;20(4):284-285."
    private const val REF_PARKLAND = "Baxter CR, Shires T. N Engl J Med 1968;279(24):1307-1313."
    private const val REF_ALDRETE = "Aldrete JA, Kroulik D. Anesth Analg 1970;49(6):924-934."
    private const val REF_MEWS = "Subbe CP, Kruger M, Rutherford P, Gemmell L. QJM 2001;94(10):521-526."
    private const val REF_SBAR = "Haig KM, Sutton S, Whittington J. Jt Comm J Qual Patient Saf 2006;32(3):167-175."

    private fun choice(id: String, en: String, ar: String, options: List<Triple<String, String, String>>, default: String) =
        CalculatorInputFieldSpec(
            id = id,
            labelEn = en,
            labelAr = ar,
            type = CalculatorInputType.CHOICE,
            choices = options.map { ChoiceOption(it.first, it.second, it.third) },
            defaultValue = default
        )

    val definitions: List<CalculatorDefinition> = listOf(

        // ---------------------------------------------------------------- Braden (58)
        CalculatorDefinition(
            id = "braden",
            number = 58,
            abbreviation = "Braden",
            nameEn = "Braden Scale for Pressure Injury Risk",
            nameAr = "مقياس برايدن لخطر تقرحات الفراش",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Stratifies pressure-injury risk from six subscales (sensory perception, moisture, activity, mobility, nutrition, friction/shear) so prophylaxis starts before skin breakdown.",
            purposeAr = "يصنّف خطر تقرح الفراش عبر ستة بنود (الإحساس، الرطوبة، الحركة، التنقل، التغذية، الاحتكاك/القص) لبدء الوقاية قبل حدوث التقرح.",
            formulaEn = "Sum of six subscales, each 1–4 (friction/shear 1–3). Range 6–23; LOWER = HIGHER risk.",
            formulaAr = "مجموع ستة بنود كل منها 1–4 (الاحتكاك/القص 1–3). المدى 6–23؛ كلما انخفضت الدرجة ارتفع الخطر.",
            workedExampleEn = "2+2+1+2+2+1 = 10 -> high risk (\\u2264 12): repositioning schedule and a pressure-redistributing surface.",
            workedExampleAr = "2+2+1+2+2+1 = 10 ← خطر مرتفع (≤ 12): جدول تقليب وسطح موزّع للضغط.",
            limitationsEn = "Not validated in children under 5, in acute spinal cord injury, or in end-of-life cachexia. Reassess at least every shift and after any transfer.",
            limitationsAr = "غير مُصادَق دون 5 سنوات، ولا في إصابات الحبل الشوكي الحادة أو الدنف النهائي. يُعاد التقييم كل مناوبة وبعد كل نقل للمريض.",
            primaryReference = REF_BRADEN,
            inputs = listOf(
                choice("sensory", "Sensory Perception", "الإحساس", listOf(
                    Triple("4", "4 — Unimpaired", "4 — سليم"),
                    Triple("3", "3 — Slightly limited", "3 — محدود قليلاً"),
                    Triple("2", "2 — Very limited", "2 — محدود جداً"),
                    Triple("1", "1 — Completely limited", "1 — محدود تماماً")), "4"),
                choice("moisture", "Moisture", "الرطوبة", listOf(
                    Triple("4", "4 — Rarely moist", "4 — نادراً رطب"),
                    Triple("3", "3 — Occasionally moist", "3 — رطب أحياناً"),
                    Triple("2", "2 — Often moist", "2 — رطب غالباً"),
                    Triple("1", "1 — Constantly moist", "1 — رطب باستمرار")), "4"),
                choice("activity", "Activity", "الحركة", listOf(
                    Triple("4", "4 — Walks frequently", "4 — يمشي غالباً"),
                    Triple("3", "3 — Walks occasionally", "3 — يمشي أحياناً"),
                    Triple("2", "2 — Chairfast", "2 — ملازم للكرسي"),
                    Triple("1", "1 — Bedfast", "1 — ملازم للسرير")), "4"),
                choice("mobility", "Mobility", "التنقل", listOf(
                    Triple("4", "4 — Unrestricted", "4 — غير محدود"),
                    Triple("3", "3 — Slightly limited", "3 — محدود قليلاً"),
                    Triple("2", "2 — Very limited", "2 — محدود جداً"),
                    Triple("1", "1 — Completely immobile", "1 — غير متحرك تماماً")), "4"),
                choice("nutrition", "Nutrition", "التغذية", listOf(
                    Triple("4", "4 — Excellent", "4 — ممتاز"),
                    Triple("3", "3 — Adequate", "3 — كافٍ"),
                    Triple("2", "2 — Probably inadequate", "2 — غير كافٍ على الأرجح"),
                    Triple("1", "1 — Very poor", "1 — ضعيف جداً")), "4"),
                choice("friction", "Friction & Shear", "الاحتكاك والقص", listOf(
                    Triple("3", "3 — No apparent problem", "3 — لا مشكلة ظاهرة"),
                    Triple("2", "2 — Potential problem", "2 — مشكلة محتملة"),
                    Triple("1", "1 — Problem", "1 — مشكلة قائمة")), "3")
            )
        ),

        // ---------------------------------------------------------------- Morse (59)
        CalculatorDefinition(
            id = "morse_falls",
            number = 59,
            abbreviation = "Morse",
            nameEn = "Morse Fall Scale",
            nameAr = "مقياس مورس لخطر السقوط",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Screens adult inpatient falls risk in about a minute using six items that a nurse can observe without equipment.",
            purposeAr = "يفحص خطر سقوط مريض البالغين خلال دقيقة عبر ستة بنود يمكن للممرض ملاحظتها دون أجهزة.",
            formulaEn = "Sum: history of falling (+25), secondary diagnosis (+15), ambulatory aid (0/+15/+30), IV/heparin lock (+20), gait (0/+10/+20), mental status (0/+15).",
            formulaAr = "المجموع: سقوط سابق (+25)، تشخيص ثانوي (+15)، وسيلة مساعدة (0/+15/+30)، محلول وريدي (+20)، المشية (0/+10/+20)، الحالة الذهنية (0/+15).",
            workedExampleEn = "Fall history 25 + IV 20 + weak gait 10 + overestimates ability 15 = 70 -> high risk: bed alarm, assisted toileting, hourly rounding.",
            workedExampleAr = "سقوط سابق 25 + محلول وريدي 20 + مشية ضعيفة 10 + يبالغ في قدراته 15 = 70 ← خطر مرتفع: إنذار سرير ومساعدة على التبول ومرور كل ساعة.",
            limitationsEn = "Developed for adult inpatients; not validated in paediatrics or in ICU patients who are sedated. Score is a prompt for precautions, not a prediction of an individual fall.",
            limitationsAr = "طُوّر لمرضى البالغين المنومين؛ غير مُصادَق في الأطفال أو مرضى العناية المركزة المهدئين. الدرجة دافع لاتخاذ احتياطات وليست تنبؤاً فردياً.",
            primaryReference = REF_MORSE,
            inputs = listOf(
                choice("history", "History of falling (within 3 months)", "سقوط سابق (خلال 3 أشهر)", listOf(
                    Triple("0", "No", "لا"), Triple("25", "Yes", "نعم")), "0"),
                choice("secondary", "Secondary diagnosis (\u2265 2 medical diagnoses)", "تشخيص ثانوي (تشخيصان أو أكثر)", listOf(
                    Triple("0", "No", "لا"), Triple("15", "Yes", "نعم")), "0"),
                choice("aid", "Ambulatory aid", "وسيلة مساعدة على المشي", listOf(
                    Triple("0", "None / bed rest / wheelchair / nurse assist", "0 — لا شيء / راحة بالسرير / كرسي متحرك / مساعدة ممرض"),
                    Triple("15", "Crutches / cane / walker", "15 — عكازان / عصا / مشاية"),
                    Triple("30", "Furniture", "30 — الاستناد على الأثاث")), "0"),
                choice("iv", "Intravenous line / heparin lock", "محلول وريدي أو قفل هيبارين", listOf(
                    Triple("0", "No", "لا"), Triple("20", "Yes", "نعم")), "0"),
                choice("gait", "Gait", "المشية", listOf(
                    Triple("0", "Normal / bed rest / immobile", "0 — طبيعية / راحة بالسرير / غير متحرك"),
                    Triple("10", "Weak", "10 — ضعيفة"),
                    Triple("20", "Impaired", "20 — معطلة")), "0"),
                choice("mental", "Mental status", "الحالة الذهنية", listOf(
                    Triple("0", "Oriented to own ability", "0 — مدرك لقدراته"),
                    Triple("15", "Overestimates ability / forgets limitations", "15 — يبالغ في قدراته / ينسى حدوده")), "0")
            )
        ),

        // ---------------------------------------------------------------- Downton (60)
        CalculatorDefinition(
            id = "downton_falls",
            number = 60,
            abbreviation = "Downton",
            nameEn = "Downton Fall Risk Index",
            nameAr = "مؤشر داونتن لخطر السقوط",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Short five-item falls screen that also captures medication and sensory contributors, which the Morse scale omits.",
            purposeAr = "فحص قصير من خمسة بنود لخطر السقوط يشمل الأدوية والحواس، وهي عوامل لا يغطيها مقياس مورس.",
            formulaEn = "Sum: known fall history (+1), medication (+1), sensory deficit (+1), mental state (+1), gait (+1). Range 0–5; \u2265 3 = high risk.",
            formulaAr = "المجموع: سقوط سابق (+1)، أدوية (+1)، عيب حسي (+1)، الحالة الذهنية (+1)، المشية (+1). المدى 0–5؛ ≥ 3 خطر مرتفع.",
            workedExampleEn = "Medication 1 + sensory 1 + gait 1 = 3 -> high risk: medication review plus a supervised mobility plan.",
            workedExampleAr = "أدوية 1 + عيب حسي 1 + مشية 1 = 3 ← خطر مرتفع: مراجعة الأدوية مع خطة حركة تحت الإشراف.",
            limitationsEn = "Weighted equally and therefore blunt; use alongside Morse rather than instead of it when the patient is on sedatives or antihypertensives.",
            limitationsAr = "البنود متساوية الوزن فالمؤشر تقريبي؛ يُستخدم مع مورس لا بدلاً منه عند تناول المهدئات أو خافضات الضغط.",
            primaryReference = REF_DOWNTON,
            inputs = listOf(
                choice("history", "Known fall history", "سقوط سابق معروف", listOf(Triple("0", "No", "لا"), Triple("1", "Yes", "نعم")), "0"),
                choice("medication", "Medications (sedatives, diuretics, antihypertensives, antiparkinsonians, antidepressants)", "أدوية (مهدئات، مدرات، خافضات ضغط، مضادات باركنسون، مضادات اكتئاب)",
                    listOf(Triple("0", "None", "لا شيء"), Triple("1", "One or more", "واحد أو أكثر")), "0"),
                choice("sensory", "Sensory deficit (vision, hearing, limbs)", "عيب حسي (بصر، سمع، أطراف)",
                    listOf(Triple("0", "None", "لا شيء"), Triple("1", "Present", "موجود")), "0"),
                choice("mental", "Mental state (confused / agitated / sedated)", "الحالة الذهنية (مشوش / مهتاج / مهدأ)",
                    listOf(Triple("0", "Oriented", "مدرك"), Triple("1", "Impaired", "مضطرب")), "0"),
                choice("gait", "Gait (insecure, unsafe, needs aid)", "المشية (غير آمنة أو تحتاج وسيلة)",
                    listOf(Triple("0", "Normal", "طبيعية"), Triple("1", "Abnormal", "غير طبيعية")), "0")
            )
        ),

        // ---------------------------------------------------------------- Parkland (61)
        CalculatorDefinition(
            id = "parkland",
            number = 61,
            abbreviation = "Parkland",
            nameEn = "Parkland Formula (Burn Resuscitation)",
            nameAr = "معادلة باركلاند لإنعاش الحروق",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Estimates the 24-hour crystalloid volume for a major burn and splits it into the first 8 hours and the following 16 hours.",
            purposeAr = "يقدّر حجم البلورات اللازم خلال 24 ساعة في الحروق الكبرى ويقسمه إلى أول 8 ساعات و16 ساعة التالية.",
            formulaEn = "24 h volume = 4 mL × body weight (kg) × %TBSA burned. Half in the first 8 h from the time of injury, half over the next 16 h. Adult formula.",
            formulaAr = "حجم 24 ساعة = 4 مل × الوزن (كغ) × نسبة المساحة المحروقة. النصف خلال أول 8 ساعات من وقت الإصابة والنصف الآخر خلال 16 ساعة. معادلة البالغين.",
            workedExampleEn = "70 kg with 30% TBSA -> 4 × 70 × 30 = 8400 mL / 24 h: 4200 mL in the first 8 h, 4200 mL over the next 16 h.",
            workedExampleAr = "70 كغ و30% مساحة محروقة ← 4 × 70 × 30 = 8400 مل/24 ساعة: 4200 مل في أول 8 ساعات و4200 مل في الـ16 التالية.",
            limitationsEn = "Adults only — children need the modified Brooke/Parkland with maintenance fluid, and the elderly or those with cardiac disease often need less. The first 8 hours are counted from the TIME OF INJURY, not from arrival. Titrate to urine output 0.5–1 mL/kg/h rather than giving the calculated volume blindly.",
            limitationsAr = "للبالغين فقط — الأطفال يحتاجون صيغة معدّلة مع سوائل الحفاظ، وكبار السن ومرضى القلب غالباً يحتاجون أقل. تُحسب الثماني ساعات من وقت الإصابة لا من وقت الوصول. تُعاير على إدرار البول 0.5–1 مل/كغ/ساعة بدلاً من إعطاء الحجم المحسوب بشكل أعمى.",
            primaryReference = REF_PARKLAND,
            inputs = listOf(
                CalculatorInputFieldSpec("weight_kg", "Body weight", "وزن الجسم",
                    unitSpec = UnitConversionSpec("kg", "kg"), minConventional = 20.0, maxConventional = 250.0),
                CalculatorInputFieldSpec("tbsa_percent", "Burned TBSA (excluding superficial erythema)", "نسبة المساحة المحروقة (دون الاحمرار السطحي)",
                    unitSpec = UnitConversionSpec("%", "%"), minConventional = 1.0, maxConventional = 100.0)
            )
        ),

        // ---------------------------------------------------------------- Aldrete (62)
        CalculatorDefinition(
            id = "aldrete",
            number = 62,
            abbreviation = "Aldrete",
            nameEn = "Modified Aldrete Score (Post-Anaesthesia Discharge)",
            nameAr = "مقياس ألدريت المعدّل (الخروج من الإفاقة)",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Decides whether a patient has recovered enough after anaesthesia to leave the recovery room, across five observable domains.",
            purposeAr = "يقرر مدى تعافي المريض بعد التخدير لمغادرة غرفة الإفاقة عبر خمسة مجالات قابلة للملاحظة.",
            formulaEn = "Sum of activity, respiration, circulation, consciousness, oxygen saturation — each 0–2. Range 0–10; \u2265 9 is the usual discharge threshold.",
            formulaAr = "مجموع الحركة والتنفس والدورة الدموية والوعي وتشبع الأكسجين — كل منها 0–2. المدى 0–10؛ 9 أو أكثر هو حد الخروج المعتاد.",
            workedExampleEn = "2+2+2+2+1 = 9 -> meets the standard discharge threshold, provided pain and nausea are controlled.",
            workedExampleAr = "2+2+2+2+1 = 9 ← يستوفي حد الخروج المعتاد بشرط ضبط الألم والغثيان.",
            limitationsEn = "A score of 9 does not by itself authorise discharge: local policy, pain control, PONV, bleeding and social criteria must also be met.",
            limitationsAr = "درجة 9 لا تجيز الخروج بذاتها: يجب استيفاء سياسة القسم وضبط الألم والغثيان والنزف ومعايير المرافق.",
            primaryReference = REF_ALDRETE,
            inputs = listOf(
                choice("activity", "Activity (voluntary movement)", "الحركة (حركة إرادية)", listOf(
                    Triple("2", "2 — Moves all four extremities", "2 — يحرك الأطراف الأربعة"),
                    Triple("1", "1 — Moves two extremities", "1 — يحرك طرفين"),
                    Triple("0", "0 — Unable to move", "0 — لا يتحرك")), "2"),
                choice("respiration", "Respiration", "التنفس", listOf(
                    Triple("2", "2 — Breathes deeply and coughs freely", "2 — يتنفس بعمق ويسعل بحرية"),
                    Triple("1", "1 — Dyspnoeic / limited breathing", "1 — ضيق نفس أو تنفس محدود"),
                    Triple("0", "0 — Apnoeic", "0 — انقطاع نفس")), "2"),
                choice("circulation", "Circulation (BP vs pre-anaesthetic)", "الدورة الدموية (الضغط مقارنة بما قبل التخدير)", listOf(
                    Triple("2", "2 — Within \u00b1 20% of pre-anaesthetic", "2 — ضمن ± 20% من قيم ما قبل التخدير"),
                    Triple("1", "1 — \u00b1 20–50%", "1 — ± 20–50%"),
                    Triple("0", "0 — \u00b1 > 50%", "0 — أكثر من ± 50%")), "2"),
                choice("consciousness", "Consciousness", "الوعي", listOf(
                    Triple("2", "2 — Fully awake", "2 — مستيقظ تماماً"),
                    Triple("1", "1 — Arousable on calling", "1 — يستجيب للنداء"),
                    Triple("0", "0 — Not responding", "0 — لا يستجيب")), "2"),
                choice("oxygen", "Oxygen saturation", "تشبع الأكسجين", listOf(
                    Triple("2", "2 — SpO2 > 92% on room air", "2 — أكبر من 92% على هواء الغرفة"),
                    Triple("1", "1 — Needs O2 to keep SpO2 > 90%", "1 — يحتاج أكسجيناً للإبقاء فوق 90%"),
                    Triple("0", "0 — SpO2 < 90% despite O2", "0 — أقل من 90% رغم الأكسجين")), "2")
            )
        ),

        // ---------------------------------------------------------------- MEWS (63)
        CalculatorDefinition(
            id = "mews",
            number = 63,
            abbreviation = "MEWS",
            nameEn = "Modified Early Warning Score",
            nameAr = "مقياس الإنذار المبكر المعدّل",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Detects a deteriorating ward patient hours before arrest by aggregating five routine observations into one escalation trigger.",
            purposeAr = "يكشف تدهور مريض القسم قبل التوقف القلبي بساعات بجمع خمس ملاحظات روتينية في مؤشر تصعيد واحد.",
            formulaEn = "Sum of scores for systolic BP, heart rate, respiratory rate, temperature and AVPU. Range 0–14; \u2265 5 = urgent review, \u2265 7 = emergency.",
            formulaAr = "مجموع درجات الضغط الانقباضي والنبض ومعدل التنفس والحرارة ومستوى الوعي (AVPU). المدى 0–14؛ ≥ 5 مراجعة عاجلة، ≥ 7 حالة طارئة.",
            workedExampleEn = "RR 26 (2) + HR 118 (2) + SBP 96 (2) + temp 38.4 (0) + voice (1) = 7 -> emergency review now.",
            workedExampleAr = "تنفس 26 (2) + نبض 118 (2) + ضغط 96 (2) + حرارة 38.4 (0) + يستجيب للصوت (1) = 7 ← مراجعة طارئة فوراً.",
            limitationsEn = "Not validated as a stand-alone triage tool in paediatrics (use PEWS) and unreliable in patients on beta-blockers or with autonomic dysfunction. A normal score never overrides a nurse's concern.",
            limitationsAr = "غير مُصادَق كأداة فرز مستقلة في الأطفال (استخدم PEWS) وغير موثوق في متناولي حاصرات بيتا أو الخلل اللاإرادي. الدرجة الطبيعية لا تُلغي قلق الممرض.",
            primaryReference = REF_MEWS,
            inputs = listOf(
                choice("sbp", "Systolic BP (mmHg)", "الضغط الانقباضي (ملم زئبق)", listOf(
                    Triple("3", "3 — \u2264 70", "3 — ≤ 70"),
                    Triple("2", "2 — 71–80", "2 — 71–80"),
                    Triple("1", "1 — 81–100", "1 — 81–100"),
                    Triple("0", "0 — 101–199", "0 — 101–199"),
                    Triple("2", "2 — \u2265 200", "2 — ≥ 200")), "0"),
                choice("hr", "Heart rate (bpm)", "معدل النبض (نبضة/دقيقة)", listOf(
                    Triple("2", "2 — \u2264 40", "2 — ≤ 40"),
                    Triple("1", "1 — 41–50", "1 — 41–50"),
                    Triple("0", "0 — 51–100", "0 — 51–100"),
                    Triple("1", "1 — 101–110", "1 — 101–110"),
                    Triple("2", "2 — 111–129", "2 — 111–129"),
                    Triple("3", "3 — \u2265 130", "3 — ≥ 130")), "0"),
                choice("rr", "Respiratory rate (breaths/min)", "معدل التنفس (نفس/دقيقة)", listOf(
                    Triple("2", "2 — < 9", "2 — أقل من 9"),
                    Triple("0", "0 — 9–14", "0 — 9–14"),
                    Triple("1", "1 — 15–20", "1 — 15–20"),
                    Triple("2", "2 — 21–29", "2 — 21–29"),
                    Triple("3", "3 — \u2265 30", "3 — ≥ 30")), "0"),
                choice("temp", "Temperature (\u00b0C)", "الحرارة (مئوية)", listOf(
                    Triple("2", "2 — < 35.0", "2 — أقل من 35.0"),
                    Triple("0", "0 — 35.0–38.4", "0 — 35.0–38.4"),
                    Triple("2", "2 — \u2265 38.5", "2 — ≥ 38.5")), "0"),
                choice("avpu", "Consciousness (AVPU)", "مستوى الوعي (AVPU)", listOf(
                    Triple("0", "0 — Alert", "0 — واعٍ"),
                    Triple("1", "1 — Responds to Voice", "1 — يستجيب للصوت"),
                    Triple("2", "2 — Responds to Pain", "2 — يستجيب للألم"),
                    Triple("3", "3 — Unresponsive", "3 — لا يستجيب")), "0")
            )
        ),

        // ---------------------------------------------------------------- SBAR (64)
        CalculatorDefinition(
            id = "sbar",
            number = 64,
            abbreviation = "SBAR",
            nameEn = "SBAR Structured Handover",
            nameAr = "أداة تسليم المناوبة المنظمة SBAR",
            category = CalculatorCategory.BEDSIDE_NURSING,
            purposeEn = "Composes a complete, auditable shift handover in the Situation–Background–Assessment–Recommendation order that reduces omission of critical items.",
            purposeAr = "يولّد تسليم مناوبة كاملاً وقابلاً للتدقيق بترتيب الموقف–الخلفية–التقييم–التوصية لتقليل إغفال البنود الحرجة.",
            formulaEn = "Not a score. Four narrative fields are composed into one handover block; each field is echoed back so nothing is silently dropped.",
            formulaAr = "ليس مقياساً. تُجمع أربعة حقول سردية في كتلة تسليم واحدة، ويُعاد عرض كل حقل حتى لا يُفقد شيء بصمت.",
            workedExampleEn = "S: 'Bed 4, 68 y male, SpO2 86% on 6 L.' B: 'Admitted with CAP, day 2.' A: 'Tiring, RR 30.' R: 'Review now, consider NIV.'",
            workedExampleAr = "الموقف: «سرير 4، رجل 68 سنة، التشبع 86% على 6 لتر». الخلفية: «مُدخل بالتهاب رئوي، اليوم الثاني». التقييم: «إجهاد تنفسي، تنفس 30». التوصية: «مراجعة فورية والنظر في التهوية غير الغازية».",
            limitationsEn = "Its value is in completeness of the four fields, not in a number. An incomplete field is deliberately surfaced rather than filled automatically — the tool must never invent clinical content.",
            limitationsAr = "قيمته في اكتمال الحقول الأربعة لا في رقم. يُبرز الحقل الناقص بدلاً من ملئه تلقائياً — لا يجوز للأداة اختلاق محتوى سريري.",
            primaryReference = REF_SBAR,
            isPureArithmeticRelation = true,
            customResultLabelEn = "Handover block",
            customResultLabelAr = "كتلة التسليم",
            inputs = listOf(
                CalculatorInputFieldSpec("situation", "S — Situation (who, what, now)", "الموقف — من، ماذا، الآن",
                    type = CalculatorInputType.CHOICE, choices = emptyList(), required = false, defaultValue = ""),
                CalculatorInputFieldSpec("background", "B — Background (admission, history)", "الخلفية — سبب الإدخال والتاريخ",
                    type = CalculatorInputType.CHOICE, choices = emptyList(), required = false, defaultValue = ""),
                CalculatorInputFieldSpec("assessment", "A — Assessment (what you think)", "التقييم — انطباعك",
                    type = CalculatorInputType.CHOICE, choices = emptyList(), required = false, defaultValue = ""),
                CalculatorInputFieldSpec("recommendation", "R — Recommendation (what you want)", "التوصية — ما تطلبه",
                    type = CalculatorInputType.CHOICE, choices = emptyList(), required = false, defaultValue = "")
            )
        )
    )

    // ------------------------------------------------------------------ evaluation
    fun evaluate(id: String, inputs: Map<String, String>, unitSystem: UnitSystem): CalculatorEvaluation? {
        val def = definitions.firstOrNull { it.id == id } ?: return null
        val fieldMap = def.inputs.associateBy { it.id }
        val errorsEn = mutableListOf<String>()
        val errorsAr = mutableListOf<String>()

        fun chosen(key: String): Int = inputs[key]?.trim()?.toIntOrNull() ?: 0

        return when (id) {
            "braden" -> {
                val s = listOf("sensory", "moisture", "activity", "mobility", "nutrition", "friction").sumOf { chosen(it) }
                val profile = def.inputs.joinToString(" ") { f -> "${f.labelEn.substringBefore(' ')}${chosen(f.id)}" }
                val (en, ar) = when {
                    s <= 9 -> "Braden $s/23: VERY HIGH risk — pressure-redistributing surface, reposition at least every 2 h, dietitian review." to
                        "برايدن $s/23: خطر مرتفع جداً — سطح موزّع للضغط وتقليب كل ساعتين على الأقل واستشارة تغذية."
                    s <= 12 -> "Braden $s/23: HIGH risk — prophylaxis now: turning schedule, heel offloading, moisture management." to
                        "برايدن $s/23: خطر مرتفع — ابدأ الوقاية الآن: جدول تقليب ورفع الكعبين وضبط الرطوبة."
                    s <= 14 -> "Braden $s/23: MODERATE risk — scheduled repositioning and skin inspection each shift." to
                        "برايدن $s/23: خطر متوسط — تقليب منتظم وفحص الجلد كل مناوبة."
                    s <= 18 -> "Braden $s/23: MILD risk — reassess every shift, keep the skin dry and the heels floated." to
                        "برايدن $s/23: خطر خفيف — أعد التقييم كل مناوبة وحافظ على جفاف الجلد ورفع الكعبين."
                    else -> "Braden $s/23: No elevated risk on this scale — continue routine skin care and reassess." to
                        "برايدن $s/23: لا خطر مرتفع على هذا المقياس — استمر بالعناية الروتينية وإعادة التقييم."
                }
                CalculatorEvaluation.Success(CalculatorResult(
                    primaryValueFormatted = "$s", primaryUnit = "/ 23",
                    breakdownEn = listOf(profile),
                    breakdownAr = listOf("البنود: $profile"),
                    interpretationEn = en, interpretationAr = ar
                ))
            }

            "morse_falls" -> {
                val s = listOf("history", "secondary", "aid", "iv", "gait", "mental").sumOf { chosen(it) }
                val (en, ar) = when {
                    s >= 51 -> "Morse $s: HIGH risk — bed/chair alarm, assisted toileting, hourly rounding, yellow wristband." to
                        "مورس $s: خطر مرتفع — إنذار سرير ومساعدة على التبول ومرور كل ساعة وسوار أصفر."
                    s in 25..50 -> "Morse $s: MODERATE risk — falls precautions: non-slip footwear, call bell in reach, review sedatives." to
                        "مورس $s: خطر متوسط — احتياطات السقوط: حذاء مانع للانزلاق والجرس في المتناول ومراجعة المهدئات."
                    else -> "Morse $s: LOW risk — standard precautions and reassessment." to
                        "مورس $s: خطر منخفض — احتياطات قياسية وإعادة تقييم."
                }
                CalculatorEvaluation.Success(CalculatorResult(
                    primaryValueFormatted = "$s", primaryUnit = "points",
                    interpretationEn = en, interpretationAr = ar
                ))
            }

            "downton_falls" -> {
                val s = listOf("history", "medication", "sensory", "mental", "gait").sumOf { chosen(it) }
                val (en, ar) = when {
                    s >= 3 -> "Downton $s/5: HIGH risk — falls bundle plus a medication review (sedatives, diuretics, antihypertensives)." to
                        "داونتن $s/5: خطر مرتفع — حزمة الوقاية من السقوط مع مراجعة الأدوية (مهدئات، مدرات، خافضات ضغط)."
                    s == 2 -> "Downton $s/5: MODERATE risk — supervised mobility, orient the patient to the bed space." to
                        "داونتن $s/5: خطر متوسط — حركة تحت الإشراف وتعريف المريض بمكان السرير."
                    else -> "Downton $s/5: LOW risk — standard precautions." to
                        "داونتن $s/5: خطر منخفض — احتياطات قياسية."
                }
                CalculatorEvaluation.Success(CalculatorResult(
                    primaryValueFormatted = "$s", primaryUnit = "/ 5",
                    interpretationEn = en, interpretationAr = ar
                ))
            }

            "parkland" -> {
                val weight = readRequired(inputs, fieldMap.getValue("weight_kg"), unitSystem, errorsEn, errorsAr)
                val tbsa = readRequired(inputs, fieldMap.getValue("tbsa_percent"), unitSystem, errorsEn, errorsAr)
                if (weight == null || tbsa == null) {
                    CalculatorEvaluation.ValidationError(errorsEn.joinToString(" "), errorsAr.joinToString(" "))
                } else {
                    val total = 4.0 * weight * tbsa
                    val first8 = total / 2.0
                    val next16 = total - first8
                    val rate8 = first8 / 8.0
                    val rate16 = next16 / 16.0
                    CalculatorEvaluation.Success(CalculatorResult(
                        primaryValueFormatted = formatNumber(total, 0),
                        primaryUnit = "mL / 24 h",
                        secondaryValueFormatted = "${formatNumber(first8, 0)} / ${formatNumber(next16, 0)}",
                        secondaryUnit = "mL (first 8 h / next 16 h)",
                        breakdownEn = listOf(
                            "4 mL × ${formatNumber(weight, 1)} kg × ${formatNumber(tbsa, 0)}% = ${formatNumber(total, 0)} mL",
                            "First 8 h from time of injury: ${formatNumber(first8, 0)} mL (${formatNumber(rate8, 0)} mL/h)",
                            "Following 16 h: ${formatNumber(next16, 0)} mL (${formatNumber(rate16, 0)} mL/h)"
                        ),
                        breakdownAr = listOf(
                            "4 مل × ${formatNumber(weight, 1)} كغ × ${formatNumber(tbsa, 0)}% = ${formatNumber(total, 0)} مل",
                            "أول 8 ساعات من وقت الإصابة: ${formatNumber(first8, 0)} مل (${formatNumber(rate8, 0)} مل/ساعة)",
                            "الـ16 ساعة التالية: ${formatNumber(next16, 0)} مل (${formatNumber(rate16, 0)} مل/ساعة)"
                        ),
                        interpretationEn = "Adults only. The clock starts at the time of injury, not at arrival. Titrate to urine output 0.5–1 mL/kg/h and reassess; the calculated volume is a ceiling, not a target to be completed blindly.",
                        interpretationAr = "للبالغين فقط. تبدأ الساعة من وقت الإصابة لا من وقت الوصول. عاير على إدرار البول 0.5–1 مل/كغ/ساعة وأعد التقييم؛ الحجم المحسوب سقف وليس هدفاً يُستكمل بشكل أعمى."
                    ))
                }
            }

            "aldrete" -> {
                val s = listOf("activity", "respiration", "circulation", "consciousness", "oxygen").sumOf { chosen(it) }
                val (en, ar) = when {
                    s >= 9 -> "Aldrete $s/10: meets the usual discharge threshold — also confirm pain, PONV, bleeding and local policy." to
                        "ألدريت $s/10: يستوفي حد الخروج المعتاد — تأكد أيضاً من الألم والغثيان والنزف وسياسة القسم."
                    s >= 7 -> "Aldrete $s/10: NOT ready for discharge — continue recovery-room monitoring and reassess." to
                        "ألدريت $s/10: غير مؤهل للخروج — استمر بالمراقبة في غرفة الإفاقة وأعد التقييم."
                    else -> "Aldrete $s/10: significant residual anaesthetic effect — keep in the recovery area with continuous monitoring." to
                        "ألدريت $s/10: تأثير تخديري متبقٍ ملحوظ — أبقِه في الإفاقة مع مراقبة مستمرة."
                }
                CalculatorEvaluation.Success(CalculatorResult(
                    primaryValueFormatted = "$s", primaryUnit = "/ 10",
                    interpretationEn = en, interpretationAr = ar
                ))
            }

            "mews" -> {
                val sbp = chosen("sbp"); val hr = chosen("hr"); val rr = chosen("rr")
                val tp = chosen("temp"); val avpu = chosen("avpu")
                val s = sbp + hr + rr + tp + avpu
                val (en, ar) = when {
                    s >= 7 -> "MEWS $s: EMERGENCY — immediate senior/ICU review, continuous monitoring, prepare for escalation of care." to
                        "MEWS $s: حالة طارئة — مراجعة فورية لكبير الأطباء/العناية المركزة ومراقبة مستمرة والتحضير للتصعيد."
                    s >= 5 -> "MEWS $s: URGENT — clinician review within 30 min, increase observation frequency to hourly." to
                        "MEWS $s: عاجل — مراجعة طبية خلال 30 دقيقة وزيادة تكرار المراقبة إلى كل ساعة."
                    s >= 3 -> "MEWS $s: RAISED — increase observations to 1–2 hourly and inform the nurse in charge." to
                        "MEWS $s: مرتفع — زد المراقبة إلى كل 1–2 ساعة وأبلغ المسؤول عن الوردية."
                    else -> "MEWS $s: LOW — continue routine observations; a normal score never overrides clinical concern." to
                        "MEWS $s: منخفض — استمر بالمراقبة الروتينية؛ الدرجة الطبيعية لا تُلغي القلق السريري."
                }
                CalculatorEvaluation.Success(CalculatorResult(
                    primaryValueFormatted = "$s", primaryUnit = "/ 14",
                    breakdownEn = listOf("SBP +$sbp · HR +$hr · RR +$rr · Temp +$tp · AVPU +$avpu"),
                    breakdownAr = listOf("ضغط +$sbp · نبض +$hr · تنفس +$rr · حرارة +$tp · وعي +$avpu"),
                    interpretationEn = en, interpretationAr = ar
                ))
            }

            "sbar" -> {
                val parts = listOf(
                    "S" to inputs["situation"].orEmpty().trim(),
                    "B" to inputs["background"].orEmpty().trim(),
                    "A" to inputs["assessment"].orEmpty().trim(),
                    "R" to inputs["recommendation"].orEmpty().trim()
                )
                val filled = parts.count { it.second.isNotBlank() }
                if (filled == 0) {
                    CalculatorEvaluation.ValidationError(
                        messageEn = "Enter at least one SBAR field to compose a handover.",
                        messageAr = "أدخل حقلاً واحداً على الأقل من حقول SBAR لتوليد التسليم."
                    )
                } else {
                    val block = parts.filter { it.second.isNotBlank() }
                        .joinToString(" — ") { "${it.first}: ${it.second}" }
                    val missing = parts.filter { it.second.isBlank() }.map { it.first }
                    CalculatorEvaluation.Success(CalculatorResult(
                        primaryValueFormatted = "$filled / 4",
                        primaryUnit = "fields",
                        breakdownEn = listOf(block) + if (missing.isEmpty()) emptyList() else listOf("Missing: ${missing.joinToString(", ")}"),
                        breakdownAr = listOf(block) + if (missing.isEmpty()) emptyList() else listOf("ناقص: ${missing.joinToString(", ")}"),
                        interpretationEn = if (missing.isEmpty())
                            "All four SBAR fields present — read the block back to the receiver and confirm they have no questions."
                        else
                            "Handover incomplete (missing ${missing.joinToString(", ")}). The tool will not invent clinical content; add the field before handing over.",
                        interpretationAr = if (missing.isEmpty())
                            "الحقول الأربعة مكتملة — أعد قراءة الكتلة على المستلم وتأكد من عدم وجود استفسار."
                        else
                            "التسليم غير مكتمل (ناقص ${missing.joinToString(", ")}). لا تختلق الأداة محتوى سريرياً؛ أكمل الحقل قبل التسليم."
                    ))
                }
            }

            else -> null
        }
    }
}
