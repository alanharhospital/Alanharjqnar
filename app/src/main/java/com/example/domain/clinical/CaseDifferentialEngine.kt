package com.example.domain.clinical

import com.example.domain.model.ClinicalCaseInput
import com.example.domain.nursing.NursingCarePlan
import com.example.domain.taxonomy.MedicalTaxonomy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExtractedClinicalKeyword(
    val labelEn: String,
    val labelAr: String,
    val matchedTerm: String
)

data class LinkedMedicalReference(
    val bookAndEdition: String,
    val societyGuideline: String,
    val managementFocusEn: String,
    val managementFocusAr: String,
    val explorerQuery: String
)

data class LinkedNursingPlanRef(
    val planId: String,
    val diseaseEn: String,
    val diseaseAr: String,
    val page: String,
    val referenceBook: String = "Brunner & Suddarth's Medical-Surgical Nursing (15th Ed)",
    val nandaDiagnoses: List<String>,
    val keyInterventions: List<String>,
    val redFlags: List<String>,
    val fullPlan: NursingCarePlan? = null
)

data class SuggestedDifferentialItem(
    val id: String,
    val conditionEn: String,
    val conditionAr: String,
    val matchScore: Int,
    val confidenceLabelEn: String,
    val confidenceLabelAr: String,
    val matchedKeywords: List<String>,
    val medicalReference: LinkedMedicalReference,
    val nursingCarePlan: LinkedNursingPlanRef
)

data class CaseDifferentialAnalysis(
    val normalizedInput: String = "",
    val extractedKeywords: List<ExtractedClinicalKeyword> = emptyList(),
    val suggestedDifferentials: List<SuggestedDifferentialItem> = emptyList()
)

/**
 * Pure-Kotlin, Zero-Hang clinical keyword extractor & differential diagnosis synthesizer.
 * Runs exclusively on Dispatchers.Default and pairs each differential with:
 * 1) Authoritative Medical Reference (Harrison 21st / Davidson 24th + Society Guideline)
 * 2) Brunner & Suddarth 15th Ed NANDA Nursing Care Plan
 */
object CaseDifferentialEngine {

    private data class TriggerPhrase(
        val token: String,
        val labelEn: String,
        val labelAr: String,
        val weight: Int = 3
    )

    private data class SyndromeBlueprint(
        val id: String,
        val conditionEn: String,
        val conditionAr: String,
        val triggers: List<TriggerPhrase>,
        val regexTriggers: List<RegexTrigger> = emptyList(),
        val medicalBookAndEdition: String,
        val societyGuideline: String,
        val guidelineIdHint: String,
        val managementFocusEn: String,
        val managementFocusAr: String,
        val explorerQuery: String,
        val nursingPlanId: String,
        val fallbackNursingPlan: LinkedNursingPlanRef
    )

    private data class RegexTrigger(
        val regex: Regex,
        val labelEn: String,
        val labelAr: String,
        val weight: Int = 4
    )

    private val syndromes: List<SyndromeBlueprint> = listOf(
        SyndromeBlueprint(
            id = "diff_liver_cirrhosis_he",
            conditionEn = "Decompensated Liver Cirrhosis / Hepatobiliary Failure & Hepatic Encephalopathy",
            conditionAr = "تليف الكبد غير المعاوض / القصور الكبدي والاعتلال الدماغي الكبدي",
            triggers = listOf(
                TriggerPhrase("liver disease", "Liver disease", "مرض كبدي", 5),
                TriggerPhrase("cirrhosis", "Cirrhosis", "تليف الكبد", 5),
                TriggerPhrase("تليف", "Cirrhosis", "تليف الكبد", 5),
                TriggerPhrase("تشمع", "Cirrhosis", "تشمع الكبد", 5),
                TriggerPhrase("الكبد", "Hepatobiliary complaint", "شكوى كبدية", 4),
                TriggerPhrase("liver", "Liver dysfunction", "اضطراب الكبد", 4),
                TriggerPhrase("hepatic", "Hepatic involvement", "تأثر كبدي", 4),
                TriggerPhrase("jaundice", "Jaundice / Hyperbilirubinemia", "يرقان / ارتفاع البيليروبين", 4),
                TriggerPhrase("يرقان", "Jaundice", "يرقان", 4),
                TriggerPhrase("صفار", "Jaundice", "اصفرار/يرقان", 4),
                TriggerPhrase("ascites", "Ascites", "استسقاء بطني", 5),
                TriggerPhrase("استسقاء", "Ascites", "استسقاء بطني", 5),
                TriggerPhrase("asterixis", "Asterixis (Flapping tremor)", "الرعاش الخافق", 5),
                TriggerPhrase("encephalopathy", "Hepatic encephalopathy", "اعتلال دماغي كبدي", 5),
                TriggerPhrase("اعتلال دماغي", "Encephalopathy", "اعتلال دماغي", 4),
                TriggerPhrase("ammonia", "Elevated ammonia", "ارتفاع الأمونيا", 4),
                TriggerPhrase("أمونيا", "Elevated ammonia", "ارتفاع الأمونيا", 4),
                TriggerPhrase("bilirubin", "Hyperbilirubinemia", "ارتفاع البيليروبين", 4),
                TriggerPhrase("بيليروبين", "Hyperbilirubinemia", "ارتفاع البيليروبين", 4),
                TriggerPhrase("variceal", "Portal hypertension / Varices", "دوالي المريء وفرط التوتر البابي", 5),
                TriggerPhrase("دوالي", "Esophageal varices", "دوالي المريء", 4),
                TriggerPhrase("hematemesis", "Hematemesis", "قيء دموي", 4),
                TriggerPhrase("قيء دموي", "Hematemesis", "قيء دموي", 4),
                TriggerPhrase("melena", "Melena", "تغوط زفتي", 4),
                TriggerPhrase("albumin", "Hypoalbuminemia", "نقص الألبومين", 3),
                TriggerPhrase("inr", "Coagulopathy / INR", "اعتلال التخثر / INR", 3),
                TriggerPhrase("sbp", "Spontaneous bacterial peritonitis", "التهاب الصفاق البكتيري العفوي", 4),
                TriggerPhrase("hepatorenal", "Hepatorenal syndrome", "المتلازمة الكبدية الكلوية", 5),
                TriggerPhrase("alt", "Transaminitis (ALT)", "ارتفاع إنزيمات الكبد ALT", 3),
                TriggerPhrase("ast", "Transaminitis (AST)", "ارتفاع إنزيمات الكبد AST", 3)
            ),
            medicalBookAndEdition = "Harrison's Principles of Internal Medicine (21st Ed) — Ch. 344–345 Cirrhosis & Liver Failure",
            societyGuideline = "EASL 2023–2024 / AASLD Decompensated Cirrhosis, Ascites & Hepatic Encephalopathy Guidelines",
            guidelineIdHint = "ref_easl_cirrhosis_2023",
            managementFocusEn = "Diagnostic paracentesis (SAAG >= 1.1, PMN >= 250 for SBP); Lactulose titrated to 2–3 soft stools/day + Rifaximin 550 mg BID; 20% Albumin with large-volume paracentesis or SBP; Terlipressin/Octreotide + Ceftriaxone for variceal bleed.",
            managementFocusAr = "بزل الاستسقاء التشخيصي (نفي التهاب الصفاق العفوي PMN >= 250)؛ اللاكتولوز لـ 2–3 مرات إخراج رخو يومياً + ريفاكسيمين 550 ملغ مرتين يومياً؛ الألبومين 20% عند البزل الواسع أو SBP؛ ومضادات الفازوبريسين/أوكتريوتيد + سيفترياكسون لنزيف الدوالي.",
            explorerQuery = "Liver Cirrhosis Ascites Hepatic Encephalopathy",
            nursingPlanId = "ncp_cirrhosis",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_cirrhosis",
                diseaseEn = "Liver Cirrhosis, Ascites & Hepatic Encephalopathy",
                diseaseAr = "تليف الكبد والاستسقاء والاعتلال الدماغي الكبدي",
                page = "pp. 1298-1325",
                nandaDiagnoses = listOf(
                    "زيادة حجم السوائل (Excess Fluid Volume) المرتبط بفرط التوتر البابي ونقص الألبومين",
                    "الارتباك الحاد / خطر الإصابة (Acute Confusion / Risk for Injury) المرتبط بتراكم الأمونيا والاعتلال الدماغي الكبدي",
                    "اختلال التوازن الغذائي أقل من حاجة الجسم المرتبط بسوء الامتصاص وفقدان الشهية"
                ),
                keyInterventions = listOf(
                    "قياس الوزن اليومي ومحيط البطن (Abdominal Girth) ومتابعة توازن السوائل والصوديوم المحدد (< 2 غ/يوم)",
                    "تقييم درجة الوعي والرفرف (Asterixis) كل 4 ساعات ومعايرة اللاكتولوز لتحقيق 2–3 تبرّزات رخوة يومياً",
                    "مراقبة علامات النزيف والجلطة وتطبيق احتياطات السلامة ومنع السقوط أثناء حالات التخليط الذهني"
                ),
                redFlags = listOf(
                    "قيء دموي أو تغوط زفتي (نزيف دوالي المريء الحاد) — طوارئ عاجلة",
                    "حمى وألم بطني مع استسقاء (اشتباه التهاب الصفاق البكتيري العفوي SBP)",
                    "تدهور سريع في الوعي (الدرجة III–IV) أو انخفاض نتاج البول (متلازمة كبدية كلوية)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_heart_failure_pe",
            conditionEn = "Acute Decompensated Heart Failure & Cardiogenic Pulmonary Edema",
            conditionAr = "فشل القلب الحاد غير المعاوض والوذمة الرئوية القلبية",
            triggers = listOf(
                TriggerPhrase("heart failure", "Heart failure", "فشل القلب", 5),
                TriggerPhrase("فشل القلب", "Heart failure", "فشل القلب", 5),
                TriggerPhrase("قصور القلب", "Heart failure", "قصور القلب", 5),
                TriggerPhrase("pulmonary edema", "Pulmonary edema", "وذمة رئوية", 5),
                TriggerPhrase("وذمة رئوية", "Pulmonary edema", "وذمة رئوية", 5),
                TriggerPhrase("orthopnea", "Orthopnea", "ضيق نفس اضطجاعي", 5),
                TriggerPhrase("crackles", "Bilateral basal crackles", "خراخر رئوية", 4),
                TriggerPhrase("خراخر", "Lung crackles", "خراخر رئوية", 4),
                TriggerPhrase("jvd", "Jugular venous distension (JVD)", "احتقان الوريد الوداجي", 5),
                TriggerPhrase("وريد وداجي", "JVD", "احتقان الوريد الوداجي", 4),
                TriggerPhrase("bnp", "Elevated BNP / NT-proBNP", "ارتفاع BNP", 4),
                TriggerPhrase("edema", "Peripheral/Pulmonary edema", "وذمة محيطية/رئوية", 3),
                TriggerPhrase("وذمة", "Fluid overload / Edema", "وذمة واحتباس سوائل", 3),
                TriggerPhrase("furosemide", "Loop diuretic requirement", "الحاجة لمدرّات العروة", 3),
                TriggerPhrase("cardiogenic", "Cardiogenic dysfunction", "قصور قلبي المنشأ", 4),
                TriggerPhrase("pnd", "Paroxysmal nocturnal dyspnea", "ضيق تنفس ليلي نوبي", 4)
            ),
            medicalBookAndEdition = "Davidson's 24th Ed (Cardiology) & Harrison's 21st Ed (Ch. 257 Heart Failure)",
            societyGuideline = "ESC 2023–2024 & AHA/ACC Acute Heart Failure Guidelines",
            guidelineIdHint = "ref_esc_hf",
            managementFocusEn = "Upright positioning + NIV (CPAP/BiPAP) for respiratory distress; IV loop diuretics (Furosemide) guided by urine output & congestion; vasodilators (Nitroglycerin) if SBP > 110 mmHg; initiate/optimize GDMT prior to discharge.",
            managementFocusAr = "وضعية الجلوس مع التهوية غير الباضعة (CPAP/BiPAP)؛ مدرات العروة الوريدية (فيوروسيميد) مع مراقبة خارج البول بالساعة؛ موسعات الأوعية (نيتروغليسرين) إذا كان الضغط الانقباضي > 110؛ واستكمال رباعي علاج فشل القلب (GDMT).",
            explorerQuery = "Heart Failure Pulmonary Edema",
            nursingPlanId = "ncp_hf",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_hf",
                diseaseEn = "Heart Failure & Pulmonary Edema",
                diseaseAr = "فشل القلب والوذمة الرئوية",
                page = "pp. 784-802",
                nandaDiagnoses = listOf(
                    "اختلال تبادل الغازات المرتبط بتراكم السوائل في الحويصلات الرئوية",
                    "انخفاض النتاج القلبي المرتبط بضعف انقباض العضلة القلبية",
                    "زيادة حجم السوائل المرتبط باحتباس الصوديوم والماء"
                ),
                keyInterventions = listOf(
                    "رفع رأس السرير إلى وضعية فاولر المرتفعة (45–90 درجة)",
                    "إعطاء مدرات البول الوريدية ومتابعة الكهارل (K+, Mg2+) والكرياتينين وخارج البول بالساعة",
                    "مراقبة الأكسجة والتهوية غير الباضعة وتقييد السوائل والصوديوم"
                ),
                redFlags = listOf(
                    "بلغم رغوي وردي اللون مع نقص أكسجة حاد",
                    "انخفاض الضغط الانقباضي < 90 مم زئبق (صدمة قلبية)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_sepsis_shock",
            conditionEn = "Sepsis & Septic Shock",
            conditionAr = "الإنتان والصدمة الإنتانية",
            triggers = listOf(
                TriggerPhrase("sepsis", "Sepsis", "إنتان دموي", 5),
                TriggerPhrase("septic", "Septic shock", "صدمة إنتانية", 5),
                TriggerPhrase("إنتان", "Sepsis", "إنتان دموي", 5),
                TriggerPhrase("انتان", "Sepsis", "إنتان دموي", 5),
                TriggerPhrase("تسمم الدم", "Sepsis", "تسمم الدم", 5),
                TriggerPhrase("lactate", "Elevated serum lactate", "ارتفاع اللاكتات", 4),
                TriggerPhrase("لاكتات", "Hyperlactatemia", "ارتفاع اللاكتات", 4),
                TriggerPhrase("hypotension", "Hypotension / Vasoplegia", "هبوط الضغط", 4),
                TriggerPhrase("هبوط ضغط", "Hypotension", "هبوط ضغط الدم", 4),
                TriggerPhrase("fever", "Fever / Hyperthermia", "حمى / ارتفاع حرارة", 3),
                TriggerPhrase("حمى", "Fever", "حمى", 3),
                TriggerPhrase("procalcitonin", "Elevated procalcitonin", "ارتفاع البروكالسيتونين", 4),
                TriggerPhrase("vasopressor", "Vasopressor dependency", "الحاجة لرافعات الضغط", 4),
                TriggerPhrase("norepinephrine", "Norepinephrine infusion", "تسريب نورإبينفرين", 4),
                TriggerPhrase("bacteremia", "Bacteremia / Positive blood culture", "تجرثم الدم", 4),
                TriggerPhrase("chills", "Rigors / Chills", "قشعريرة ورجفة", 3)
            ),
            regexTriggers = listOf(
                RegexTrigger(Regex("\\blactate\\s*[:=]?\\s*([2-9]|[1-9][0-9])(\\.[0-9]+)?"), "Lactate >= 2.0 mmol/L", "لاكتات >= 2.0 مليمول/لتر", 5),
                RegexTrigger(Regex("\\bmap\\s*[:=<]?\\s*[3-6][0-4]\\b"), "MAP < 65 mmHg", "متوسط الضغط الشرياني < 65 مم زئبق", 5)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 304 Sepsis) & Davidson's 24th Ed",
            societyGuideline = "Surviving Sepsis Campaign (SSC / ESICM / SCCM 2021–2025)",
            guidelineIdHint = "ref_ssc_sepsis",
            managementFocusEn = "Hour-1 Bundle: blood cultures + lactate, broad-spectrum IV antimicrobials within 60 min, 30 mL/kg balanced crystalloids for hypoperfusion, first-line Norepinephrine targeting MAP >= 65 mmHg.",
            managementFocusAr = "حزمة الساعة الذهبية: مزارع الدم واللاكتات قبل المضاد، مضادات حيوية وريدية واسعة الطيف خلال 60 دقيقة، سوائل بلورية متوازنة 30 مل/كغ، والنورإبينفرين كخط أول لهدف MAP >= 65 مم زئبق.",
            explorerQuery = "Sepsis Septic Shock Surviving Sepsis",
            nursingPlanId = "ncp_septic_shock",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_septic_shock",
                diseaseEn = "Septic Shock & Multi-Organ Dysfunction",
                diseaseAr = "الصدمة الإنتانية وفشل الأعضاء المتعدد",
                page = "pp. 312-330",
                nandaDiagnoses = listOf(
                    "عدم كفاية التروية النسيجية المحيطية المرتبط بتوسع الأوعية الإنتاني",
                    "نقص حجم السوائل المرتبط بزيادة نفاذية الشعيرات الدموية",
                    "خطر ضعف تبادل الغازات وفشل الأعضاء المتعدد"
                ),
                keyInterventions = listOf(
                    "سحب مزارع الدم واللاكتات قبل المضاد الحيوي وتطبيق حزمة الساعة الأولى",
                    "تسريب السوائل المتوازنة ومعايرة النورإبينفرين عبر القسطرة المركزية لهدف MAP >= 65 مم زئبق",
                    "مراقبة خارج البول بالساعة (>= 0.5 مل/كغ/ساعة) وتصفية اللاكتات المتكررة"
                ),
                redFlags = listOf(
                    "لاكتات > 4 مليمول/لتر أو تغير مفاجئ في مستوى الوعي",
                    "انقطاع البول أو تسرع القلب الشديد رغم الإنعاش بالسوائل"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_ards_hypoxemia",
            conditionEn = "Acute Respiratory Distress Syndrome (ARDS) & Hypoxemic Failure",
            conditionAr = "متلازمة الضائقة التنفسية الحادة (ARDS) والفشل التنفسي ناقص الأكسجة",
            triggers = listOf(
                TriggerPhrase("ards", "ARDS criteria", "متلازمة ARDS", 5),
                TriggerPhrase("ضائقة تنفسية", "Acute respiratory distress", "ضائقة تنفسية حادة", 5),
                TriggerPhrase("hypoxemia", "Refractory hypoxemia", "نقص أكسجة شديد", 5),
                TriggerPhrase("نقص أكسجة", "Hypoxemia", "نقص الأكسجة", 5),
                TriggerPhrase("p/f", "Reduced PaO2/FiO2 ratio", "انخفاض نسبة PaO2/FiO2", 5),
                TriggerPhrase("pao2/fio2", "Reduced PaO2/FiO2 ratio", "انخفاض نسبة PaO2/FiO2", 5),
                TriggerPhrase("bilateral infiltrates", "Bilateral pulmonary infiltrates", "ارتشاحات رئوية ثنائية", 5),
                TriggerPhrase("ارتشاحات", "Pulmonary infiltrates", "ارتشاحات رئوية", 4),
                TriggerPhrase("mechanical ventilation", "Mechanical ventilation", "التهوية الميكانيكية", 4),
                TriggerPhrase("تنفس صناعي", "Mechanical ventilation", "التهوية الميكانيكية", 4),
                TriggerPhrase("peep", "PEEP titration", "تعديل ضغط نهاية الزفير PEEP", 4),
                TriggerPhrase("driving pressure", "Driving pressure elevation", "ارتفاع ضغط الدفع", 4),
                TriggerPhrase("prone", "Prone positioning consideration", "وضعية الانبطاح", 4),
                TriggerPhrase("tachypnea", "Tachypnea", "تسرع التنفس", 3)
            ),
            regexTriggers = listOf(
                RegexTrigger(Regex("\\bspo2\\s*[:=<]?\\s*(8[0-9]|7[0-9]|[5-6][0-9])%?"), "Low SpO2 (< 90%)", "انخفاض تشبع الأكسجين (< 90%)", 5)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 301 ARDS) & Davidson's 24th Ed",
            societyGuideline = "ESICM 2023 & ATS 2024 Clinical Practice Guidelines for ARDS",
            guidelineIdHint = "ref_esicm_ards",
            managementFocusEn = "Lung-protective ventilation (Vt 4–6 mL/kg PBW, Pplat <= 30 cmH2O, Driving Pressure <= 15 cmH2O), individualized PEEP/FiO2, prone positioning >= 16 h/day when PaO2/FiO2 < 150 mmHg, conservative fluids post-shock.",
            managementFocusAr = "التهوية الرئوية الحامية (حجم مدّي 4–6 مل/كغ من الوزن المثالي، Pplat <= 30، وضغط الدفع <= 15 سم ماء)، وضعية الانبطاح >= 16 ساعة يومياً إذا كانت PaO2/FiO2 < 150، وتوازن سوائل محافظ بعد استقرار الضغط.",
            explorerQuery = "ARDS Mechanical Ventilation Driving Pressure",
            nursingPlanId = "ncp_ards",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_ards",
                diseaseEn = "Acute Respiratory Distress Syndrome (ARDS) & Mechanical Ventilation",
                diseaseAr = "متلازمة الضائقة التنفسية الحادة والتنفس الصناعي",
                page = "pp. 592-615",
                nandaDiagnoses = listOf(
                    "اختلال تبادل الغازات المرتبط بأذية الغشاء السنخي الشعري",
                    "عدم كفاية نمط التنفس المرتبط بنقص مطاوعة الرئة",
                    "خطر المضاعفات الجلدية والضغط أثناء وضعية الانبطاح"
                ),
                keyInterventions = listOf(
                    "مراقبة ضغط الهضبة (< 30) وضغط الدفع (< 15) وتزامن المريض مع المنفسة",
                    "تطبيق وضعية الانبطاح الآمنة (16 ساعة يومياً) وحماية نقاط الضغط والأنبوب الرغامي",
                    "الالتزام بحزمة الوقاية من ذات الرئة المرتبطة بالمنفسة (VAP Bundle)"
                ),
                redFlags = listOf(
                    "هبوط حاد في الأكسجة أو انقطاع التزامن المفاجئ مع المنفسة",
                    "ارتفاع مفاجئ في ضغط الذروة (اشتباه استرواح الصدر أو انسداد الأنبوب)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_dka_metabolic",
            conditionEn = "Diabetic Ketoacidosis (DKA) & Hyperglycemic Crisis",
            conditionAr = "الحماض الكيتوني السكري (DKA) والأزمات السكرية الحادة",
            triggers = listOf(
                TriggerPhrase("dka", "Diabetic ketoacidosis (DKA)", "الحماض الكيتوني السكري", 5),
                TriggerPhrase("ketoacidosis", "Ketoacidosis", "حماض كيتوني", 5),
                TriggerPhrase("حماض كيتوني", "Diabetic ketoacidosis", "الحماض الكيتوني السكري", 5),
                TriggerPhrase("كيتون", "Ketones", "أجسام كيتونية", 4),
                TriggerPhrase("ketone", "Ketonemia/Ketonuria", "أجسام كيتونية", 4),
                TriggerPhrase("kussmaul", "Kussmaul respirations", "تنفس كوسماول العميق", 5),
                TriggerPhrase("anion gap", "High anion gap", "فجوة أنيونية مرتفعة", 5),
                TriggerPhrase("فجوة أنيونية", "Anion gap acidosis", "فجوة أنيونية مرتفعة", 5),
                TriggerPhrase("hyperglycemia", "Severe hyperglycemia", "فرط سكر الدم", 4),
                TriggerPhrase("ارتفاع السكر", "Hyperglycemia", "ارتفاع السكر", 4),
                TriggerPhrase("diabetes", "Diabetes mellitus", "داء السكري", 3),
                TriggerPhrase("سكري", "Diabetes", "داء السكري", 3),
                TriggerPhrase("acidosis", "Metabolic acidosis", "حماض استقلابي", 3),
                TriggerPhrase("حماض", "Acidosis", "حماض استقلابي", 3)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 404 Diabetes) & Davidson's 24th Ed",
            societyGuideline = "ADA 2024–2026 Consensus on Hyperglycemic Crises (DKA/HHS)",
            guidelineIdHint = "ref_ada_dka",
            managementFocusEn = "Hour-1 isotonic/balanced crystalloids (15–20 mL/kg); check serum K+ before insulin (hold if K+ < 3.5 mEq/L); Regular Insulin IV 0.1 U/kg/hr; add D5W when glucose <= 200–250 mg/dL until anion gap closes (<= 12).",
            managementFocusAr = "إنعاش السوائل بالساعة الأولى (15–20 مل/كغ)؛ فحص البوتاسيوم قبل الإنسولين (تأجيله إذا K+ < 3.5)؛ تسريب الإنسولين المنتظم 0.1 وحدة/كغ/ساعة؛ وإضافة ديكستروز 5% عند سكر <= 200–250 مع استمرار الإنسولين حتى انغلاق الفجوة الأنيونية.",
            explorerQuery = "Diabetic Ketoacidosis DKA ADA Protocol",
            nursingPlanId = "ncp_dka",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_dka",
                diseaseEn = "Diabetic Ketoacidosis (DKA) & Metabolic Acidosis",
                diseaseAr = "الحماض الكيتوني السكري والحماض الاستقلابي",
                page = "pp. 1420-1440",
                nandaDiagnoses = listOf(
                    "نقص حجم السوائل المرتبط بالإدرار التناضحي والقيء",
                    "عدم استقرار مستوى الجلوكوز في الدم المرتبط بنقص الإنسولين",
                    "خطر اختلال الكهارل (نقص البوتاسيوم) أثناء تسريب الإنسولين"
                ),
                keyInterventions = listOf(
                    "فحص السكر الشعيري كل ساعة والبوتاسيوم والبيكربونات كل 2–4 ساعات",
                    "ضبط مضخة الإنسولين الوريدي وإضافة D5W فور وصول السكر 200–250 ملغ/دل",
                    "التحقق من البوتاسيوم >= 3.5 قبل بدء الإنسولين ومراقبة الفجوة الأنيونية"
                ),
                redFlags = listOf(
                    "انخفاض البوتاسيوم < 3.3 أو تغيرات تخطيط القلب (موجات U / اضطراب نظم)",
                    "تغير مفاجئ في الوعي أو صداع شديد (اشتباه وذمة دماغية)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_copd_exacerbation",
            conditionEn = "Acute Exacerbation of COPD & Hypercapnic Respiratory Failure",
            conditionAr = "تفاقم داء الانسداد الرئوي المزمن والفشل التنفسي مفرط ثاني أكسيد الكربون",
            triggers = listOf(
                TriggerPhrase("copd", "COPD history / exacerbation", "داء الانسداد الرئوي المزمن", 5),
                TriggerPhrase("الانسداد الرئوي", "COPD", "داء الانسداد الرئوي المزمن", 5),
                TriggerPhrase("hypercapnia", "Hypercapnia (Elevated PaCO2)", "فرط ثاني أكسيد الكربون", 5),
                TriggerPhrase("paco2", "Elevated PaCO2", "ارتفاع PaCO2", 4),
                TriggerPhrase("emphysema", "Emphysema", "نفاخ رئوي", 4),
                TriggerPhrase("smoker", "Chronic smoking history", "تاريخ تدخين مزمن", 3),
                TriggerPhrase("تدخين", "Smoking history", "تدخين مزمن", 3),
                TriggerPhrase("bipap", "BiPAP / NIV candidate", "الحاجة لـ BiPAP/NIV", 4),
                TriggerPhrase("niv", "Non-invasive ventilation", "تهوية غير باضعة NIV", 4),
                TriggerPhrase("purulent sputum", "Purulent sputum", "بلغم قيحي", 4),
                TriggerPhrase("dyspnea", "Dyspnea / Shortness of breath", "ضيق التنفس", 2),
                TriggerPhrase("ضيق نفس", "Dyspnea", "ضيق النفس", 2),
                TriggerPhrase("ضيق تنفس", "Dyspnea", "ضيق التنفس", 2)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 292 COPD) & Davidson's 24th Ed",
            societyGuideline = "GOLD 2025–2026 & ERS/ATS Acute COPD Exacerbation & NIV Guidelines",
            guidelineIdHint = "ref_gold_copd",
            managementFocusEn = "Controlled O2 targeting SpO2 88–92% (avoid hyperoxia); nebulized SABA + SAMA; systemic corticosteroids (Prednisolone 40 mg × 5 days); NIV (BiPAP) early if pH < 7.35 & PaCO2 > 45 mmHg; antibiotics if increased purulent sputum.",
            managementFocusAr = "أكسجين مضبوط لهدف SpO2 88–92%؛ موسعات قصبات SABA + SAMA؛ كورتيكوستيرويد جهازي 5 أيام؛ التهوية غير الباضعة BiPAP مبكراً عند pH < 7.35 و PaCO2 > 45؛ ومضاد حيوي عند زيادة قيحية البلغم.",
            explorerQuery = "COPD Exacerbation Hypercapnic Failure NIV",
            nursingPlanId = "ncp_copd",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_copd",
                diseaseEn = "COPD Acute Exacerbation & Chronic Airflow Limitation",
                diseaseAr = "تفاقم داء الانسداد الرئوي المزمن",
                page = "pp. 612-634",
                nandaDiagnoses = listOf(
                    "عدم فاعلية تنظيف مجرى الهواء المرتبط بفرط الإفرازات والتشنج القصبي",
                    "اختلال تبادل الغازات المرتبط بانحباس الهواء وارتفاع PaCO2",
                    "عدم تحمل النشاط المرتبط بنقص التهوية والإجهاد التنفسي"
                ),
                keyInterventions = listOf(
                    "ضبط الأكسجين بدقة على SpO2 88–92% ومراقبة غازات الدم الشرياني (ABG)",
                    "تعليم تنفس الشفتين المزمومتين وتطبيق قناع BiPAP بمراقبة التزامن وحماية جسر الأنف",
                    "تقييم خصائص القشع ومتابعة استجابة موسعات القصبات والستيرويدات"
                ),
                redFlags = listOf(
                    "انخفاض pH < 7.25 أو تدهور الوعي (نعاس شديد / CO2 narcosis)",
                    "فشل تحسن التنفس بعد 1–2 ساعة من NIV (حاجة للتنبيب الرغامي)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_asthma_acute",
            conditionEn = "Acute Severe Asthma / Status Asthmaticus",
            conditionAr = "نوبة الربو الحادة الشديدة / الحالة الربوية",
            triggers = listOf(
                TriggerPhrase("asthma", "Asthma", "الربو القصبي", 5),
                TriggerPhrase("ربو", "Asthma", "الربو", 5),
                TriggerPhrase("wheezing", "Expiratory wheezing", "أزيز تنفسي", 4),
                TriggerPhrase("أزيز", "Wheezing", "أزيز تنفسي", 4),
                TriggerPhrase("bronchospasm", "Bronchospasm", "تشنج قصبي", 5),
                TriggerPhrase("تشنج قصبي", "Bronchospasm", "تشنج قصبي", 5),
                TriggerPhrase("peak flow", "Reduced peak flow", "انخفاض ذروة الجريان الزفيري", 4),
                TriggerPhrase("salbutamol", "Bronchodilator use", "استخدام سالبيوتامول", 3),
                TriggerPhrase("silent chest", "Silent chest", "صدر صامت (علامة خطيرة)", 5)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 287 Asthma) & Davidson's 24th Ed",
            societyGuideline = "GINA 2024–2026 Global Strategy for Asthma Management",
            guidelineIdHint = "ref_gina_asthma",
            managementFocusEn = "Target SpO2 93–95%; back-to-back nebulized Salbutamol 5 mg + Ipratropium 0.5 mg; early systemic corticosteroids (Methylprednisolone 40–60 mg IV); IV Magnesium Sulfate 2 g over 20 min in severe/refractory exacerbation.",
            managementFocusAr = "هدف SpO2 93–95%؛ تبخير متكرر سالبيوتامول 5 ملغ + إبراتروبيوم 0.5 ملغ؛ كورتيكوستيرويد جهازي مبكر؛ وسلفات المغنيسيوم 2 غ وريدياً خلال 20 دقيقة للنوبات الشديدة.",
            explorerQuery = "Acute Severe Asthma GINA Guidelines",
            nursingPlanId = "ncp_asthma",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_asthma",
                diseaseEn = "Acute Severe Asthma & Bronchospasm",
                diseaseAr = "نوبة الربو الحادة والتشنج القصبي",
                page = "pp. 600-611",
                nandaDiagnoses = listOf(
                    "عدم فاعلية تنظيف مجرى الهواء المرتبط بالتشنج القصبي ووذمة المخاطية",
                    "القلق وضيق التنفس الشديد المرتبط بانسداد مجرى الهواء",
                    "خطر الاختناق ونقص الأكسجة الحاد"
                ),
                keyInterventions = listOf(
                    "مراقبة أصوات التنفس وPeak Flow قبل وبعد جلسات التبخير",
                    "تهيئة وضعية جلوس مريحة وإعطاء الأكسجين المعاير (93–95%) والمغنيسيوم الوريدي",
                    "الاستعداد للتدخل الهوائي الطارئ إذا ظهر ارتفاع PaCO2 أو إجهاد تنفسي"
                ),
                redFlags = listOf(
                    "صدر صامت (Silent chest) مع تباطؤ تنفس أو تغير الوعي",
                    "ارتفاع PaCO2 طبيعي أو مرتفع أثناء النوبة (إرهاق عضلي وشيك)"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_aki_renal",
            conditionEn = "Acute Kidney Injury (AKI) & Electrolyte Derangement",
            conditionAr = "إصابة الكلى الحادة (AKI) واضطراب الشوارد",
            triggers = listOf(
                TriggerPhrase("aki", "Acute kidney injury (AKI)", "إصابة الكلى الحادة", 5),
                TriggerPhrase("كلوي", "Renal dysfunction", "اضطراب كلوي", 4),
                TriggerPhrase("كلى", "Renal involvement", "تأثر كلوي", 4),
                TriggerPhrase("creatinine", "Elevated creatinine", "ارتفاع الكرياتينين", 5),
                TriggerPhrase("كرياتينين", "Elevated creatinine", "ارتفاع الكرياتينين", 5),
                TriggerPhrase("oliguria", "Oliguria (< 0.5 mL/kg/hr)", "قلة البول", 5),
                TriggerPhrase("قلة البول", "Oliguria", "قلة البول", 5),
                TriggerPhrase("anuria", "Anuria", "انقطاع البول", 5),
                TriggerPhrase("hyperkalemia", "Hyperkalemia", "فرط البوتاسيوم", 4),
                TriggerPhrase("فرط البوتاسيوم", "Hyperkalemia", "فرط البوتاسيوم", 4),
                TriggerPhrase("bun", "Azotemia / Elevated BUN", "ارتفاع البولة الدموية", 3),
                TriggerPhrase("dialysis", "Renal replacement consideration", "احتمالية الغسيل الكلوي", 4)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Ch. 310 Acute Kidney Injury) & Davidson's 24th Ed",
            societyGuideline = "KDIGO Clinical Practice Guideline for Acute Kidney Injury",
            guidelineIdHint = "ref_kdigo_aki",
            managementFocusEn = "Hold nephrotoxins (NSAIDs, aminoglycosides, contrast); optimize intravascular volume & renal perfusion; urgent ECG + Calcium gluconate/Insulin-Dextrose for hyperkalemia; adjust antimicrobials/sedatives to CrCl; RRT for AEIOU indications.",
            managementFocusAr = "إيقاف الأدوية السامة للكلية؛ تصحيح الحجم داخل الأوعية وضغط التروية؛ تخطيط قلب فوري + كالسيوم غلوكونات/إنسولين عند فرط البوتاسيوم؛ تعديل كافة الجرعات حسب CrCl؛ والنظر في الغسيل الكلوي عند مؤشرات AEIOU.",
            explorerQuery = "Acute Kidney Injury KDIGO Renal",
            nursingPlanId = "ncp_aki",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_aki",
                diseaseEn = "Acute Kidney Injury (AKI)",
                diseaseAr = "إصابة الكلى الحادة",
                page = "pp. 1542-1565",
                nandaDiagnoses = listOf(
                    "زيادة حجم السوائل المرتبط بانخفاض معدل الترشيح الكبيبي",
                    "خطر عدم توازن الشوارد (فرط البوتاسيوم والحماض الاستقلابي)",
                    "نقص النتاج البولي وخطر السمية الدوائية"
                ),
                keyInterventions = listOf(
                    "حساب خارج البول بالساعة (Strict I&O) والوزن اليومي والمراقبة اللصيقة لتخطيط القلب",
                    "التحقق من تعديل جرعات المضادات والمخففات عبر حاسبة تصفية الكرياتينين (CrCl)",
                    "سحب الشوارد ووظائف الكلى التسلسلية ومراقبة علامات الوذمة الرئوية"
                ),
                redFlags = listOf(
                    "بوتاسيوم > 6.5 مليمول/لتر أو تطاول QRS/موجات T مؤنفة",
                    "حماض استقلابي معنّد (pH < 7.15) أو وذمة رئوية مقاومة للمدرات"
                )
            )
        ),
        SyndromeBlueprint(
            id = "diff_acs_pe",
            conditionEn = "Acute Coronary Syndrome (ACS) / Acute Pulmonary Embolism",
            conditionAr = "المتلازمة التاجية الحادة (ACS) أو الانصمام الرئوي الحاد (PE)",
            triggers = listOf(
                TriggerPhrase("chest pain", "Acute chest pain", "ألم صدري حاد", 5),
                TriggerPhrase("ألم صدر", "Chest pain", "ألم في الصدر", 5),
                TriggerPhrase("troponin", "Elevated troponin", "ارتفاع التروبونين", 5),
                TriggerPhrase("تروبونين", "Elevated troponin", "ارتفاع التروبونين", 5),
                TriggerPhrase("stemi", "ST-elevation MI", "احتشاء صاعد ST", 5),
                TriggerPhrase("nstemi", "NSTEMI", "احتشاء غير صاعد ST", 5),
                TriggerPhrase("pulmonary embolism", "Pulmonary embolism (PE)", "انصمام رئوي حاد", 5),
                TriggerPhrase("انصمام رئوي", "Pulmonary embolism", "انصمام رئوي", 5),
                TriggerPhrase("جلطة رئوية", "Pulmonary embolism", "جلطة رئوية", 5),
                TriggerPhrase("d-dimer", "Elevated D-dimer", "ارتفاع D-dimer", 4),
                TriggerPhrase("hemoptysis", "Hemoptysis", "نفث دموي", 4),
                TriggerPhrase("tachycardia", "Sinus tachycardia", "تسرع قلب", 2)
            ),
            medicalBookAndEdition = "Harrison's 21st Ed (Cardiology / VTE) & Davidson's 24th Ed",
            societyGuideline = "ESC 2023–2025 ACS & Acute Pulmonary Embolism Guidelines",
            guidelineIdHint = "ref_esc_pe",
            managementFocusEn = "Immediate 12-lead ECG & serial hs-Troponin; CTPA / bedside RV echo if PE suspected; risk-stratified anticoagulation (LMWH/UFH) or reperfusion; hemodynamic support without aggressive RV over-distension in massive PE.",
            managementFocusAr = "تخطيط قلب 12 مسرى فوري وتروبونين تسلسلي؛ تصوير CTPA للأوعية الرئوية أو إيكو بطين أيمن عند الاشتباه بالانصمام؛ تمييع الدم الطبقي أو إعادة التروية التاجية؛ وحذر شديد من إغراق البطين الأيمن بالسوائل.",
            explorerQuery = "Acute Coronary Syndrome Pulmonary Embolism",
            nursingPlanId = "ncp_acs_pe",
            fallbackNursingPlan = LinkedNursingPlanRef(
                planId = "ncp_acs_pe",
                diseaseEn = "Acute Coronary Syndrome & Pulmonary Embolism",
                diseaseAr = "المتلازمة التاجية الحادة والانصمام الرئوي",
                page = "pp. 742-775",
                nandaDiagnoses = listOf(
                    "عدم كفاية تروية عضلة القلب / التروية الرئوية المرتبط بالخثرة الحادة",
                    "ألم حاد بالصدر المرتبط بنقص التروية الإكليلية",
                    "اختلال تبادل الغازات المرتبط باضطراب نسبة التهوية للتروية (V/Q Mismatch)"
                ),
                keyInterventions = listOf(
                    "تخطيط قلب خلال 10 دقائق والمراقبة المستمرة للنظم القلبي والأكسجة",
                    "تطبيق بروتوكول مضادات التخثر/التصفيحات ومراقبة أي علامات نزيف",
                    "راحة تامة بالسرير وتهدئة القلق ومتابعة العلامات الحيوية كل 15 دقيقة"
                ),
                redFlags = listOf(
                    "هبوط ضغط حاد أو إغماء أو ارتفاع متسارع في التروبونين واضطراب النظم",
                    "زرقة مركزية مفاجئة مع تسرع قلب شديد"
                )
            )
        )
    )

    fun buildScenarioTextFromCaseInput(input: ClinicalCaseInput): String {
        return listOf(
            input.chiefComplaint,
            input.preliminaryDiagnosis,
            input.physicalExamFindings,
            input.medicalHistory,
            input.comorbidities,
            input.heartRateBpm.takeIf { it.isNotBlank() }?.let { "HR $it" }.orEmpty(),
            input.bloodPressureMmHg.takeIf { it.isNotBlank() }?.let { "BP $it" }.orEmpty(),
            input.mapMmHg.takeIf { it.isNotBlank() }?.let { "MAP $it" }.orEmpty(),
            input.temperatureCelsius.takeIf { it.isNotBlank() }?.let { "Temp $it" }.orEmpty(),
            input.spo2Percent.takeIf { it.isNotBlank() }?.let { "SpO2 $it%" }.orEmpty(),
            input.abgPh.takeIf { it.isNotBlank() }?.let { "pH $it" }.orEmpty(),
            input.paco2MmHg.takeIf { it.isNotBlank() }?.let { "PaCO2 $it" }.orEmpty(),
            input.pao2MmHg.takeIf { it.isNotBlank() }?.let { "PaO2 $it" }.orEmpty(),
            input.lactateMmolL.takeIf { it.isNotBlank() }?.let { "Lactate $it" }.orEmpty(),
            input.labCreatinineMgDl.takeIf { it.isNotBlank() }?.let { "Creatinine $it" }.orEmpty(),
            input.labBilirubinMgDl.takeIf { it.isNotBlank() }?.let { "Bilirubin $it" }.orEmpty(),
            input.labAltUL.takeIf { it.isNotBlank() }?.let { "ALT $it" }.orEmpty(),
            input.labAstUL.takeIf { it.isNotBlank() }?.let { "AST $it" }.orEmpty(),
            input.labTroponinNgL.takeIf { it.isNotBlank() }?.let { "Troponin $it" }.orEmpty(),
            input.labBnpPgMl.takeIf { it.isNotBlank() }?.let { "BNP $it" }.orEmpty(),
            input.labGlucoseMgDl.takeIf { it.isNotBlank() }?.let { "Glucose $it" }.orEmpty(),
            input.liverFunction,
            input.renalFunction,
            input.chestXray,
            input.ctFindings,
            input.ultrasoundFindings,
            input.echoFindings
        ).filter { it.isNotBlank() }.joinToString(" | ")
    }

    suspend fun analyzeScenarioOnDefault(
        scenarioText: String,
        nursingPlans: List<NursingCarePlan> = emptyList(),
        isArabic: Boolean = false
    ): CaseDifferentialAnalysis = withContext(Dispatchers.Default) {
        analyzeScenarioSync(scenarioText = scenarioText, nursingPlans = nursingPlans, isArabic = isArabic)
    }

    fun analyzeScenarioSync(
        scenarioText: String,
        nursingPlans: List<NursingCarePlan> = emptyList(),
        isArabic: Boolean = false
    ): CaseDifferentialAnalysis {
        val clean = scenarioText.trim()
        if (clean.length < 3) {
            return CaseDifferentialAnalysis(normalizedInput = clean)
        }
        val norm = clean.lowercase()
        val extracted = LinkedHashMap<String, ExtractedClinicalKeyword>()
        val scoredDifferentials = mutableListOf<SuggestedDifferentialItem>()

        for (bp in syndromes) {
            var score = 0
            val matchedLabels = LinkedHashSet<String>()

            for (tp in bp.triggers) {
                if (norm.contains(tp.token)) {
                    score += tp.weight
                    val label = if (isArabic) tp.labelAr else tp.labelEn
                    matchedLabels.add(label)
                    extracted.putIfAbsent(
                        "${tp.labelEn}|${tp.labelAr}",
                        ExtractedClinicalKeyword(
                            labelEn = tp.labelEn,
                            labelAr = tp.labelAr,
                            matchedTerm = tp.token
                        )
                    )
                }
            }

            for (rt in bp.regexTriggers) {
                val m = rt.regex.find(norm)
                if (m != null) {
                    score += rt.weight
                    val label = if (isArabic) rt.labelAr else rt.labelEn
                    matchedLabels.add(label)
                    extracted.putIfAbsent(
                        "${rt.labelEn}|${rt.labelAr}",
                        ExtractedClinicalKeyword(
                            labelEn = rt.labelEn,
                            labelAr = rt.labelAr,
                            matchedTerm = m.value
                        )
                    )
                }
            }

            if (score > 0 && matchedLabels.isNotEmpty()) {
                val (confEn, confAr) = when {
                    score >= 10 -> "High Clinical Alignment" to "توافق سريري مرتفع"
                    score >= 5 -> "Moderate Clinical Alignment" to "توافق سريري متوسط"
                    else -> "Initial Consideration" to "احتمال مبدئي"
                }

                val matchedGuideline = MedicalTaxonomy.referenceGuidelinesAndProtocols.firstOrNull { g ->
                    g.id == bp.guidelineIdHint ||
                        g.topic.contains(bp.explorerQuery.substringBefore(' '), ignoreCase = true) ||
                        g.title.contains(bp.conditionEn.substringBefore(' '), ignoreCase = true)
                }
                val societyText = matchedGuideline?.let {
                    "${it.organization} (${it.publicationYear}) — ${it.title}"
                } ?: bp.societyGuideline

                val resolvedVaultPlan = nursingPlans.firstOrNull { it.id == bp.nursingPlanId }
                val linkedPlan = if (resolvedVaultPlan != null) {
                    LinkedNursingPlanRef(
                        planId = resolvedVaultPlan.id,
                        diseaseEn = resolvedVaultPlan.diseaseEn,
                        diseaseAr = resolvedVaultPlan.diseaseAr,
                        page = resolvedVaultPlan.page,
                        referenceBook = resolvedVaultPlan.referenceBook,
                        nandaDiagnoses = resolvedVaultPlan.diagnosis,
                        keyInterventions = resolvedVaultPlan.interventions,
                        redFlags = resolvedVaultPlan.redFlags,
                        fullPlan = resolvedVaultPlan
                    )
                } else {
                    bp.fallbackNursingPlan
                }

                scoredDifferentials.add(
                    SuggestedDifferentialItem(
                        id = bp.id,
                        conditionEn = bp.conditionEn,
                        conditionAr = bp.conditionAr,
                        matchScore = score,
                        confidenceLabelEn = confEn,
                        confidenceLabelAr = confAr,
                        matchedKeywords = matchedLabels.toList(),
                        medicalReference = LinkedMedicalReference(
                            bookAndEdition = bp.medicalBookAndEdition,
                            societyGuideline = societyText,
                            managementFocusEn = bp.managementFocusEn,
                            managementFocusAr = bp.managementFocusAr,
                            explorerQuery = bp.explorerQuery
                        ),
                        nursingCarePlan = linkedPlan
                    )
                )
            }
        }

        return CaseDifferentialAnalysis(
            normalizedInput = clean,
            extractedKeywords = extracted.values.toList(),
            suggestedDifferentials = scoredDifferentials.sortedByDescending { it.matchScore }.take(5)
        )
    }
}
