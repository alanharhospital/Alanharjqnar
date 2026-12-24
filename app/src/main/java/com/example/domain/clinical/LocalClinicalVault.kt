package com.example.domain.clinical

import com.example.core.clinical.ClinicalTopicFamily
import com.example.core.clinical.ClinicalTopicScopeGuard
import com.example.domain.model.GuidelineRecord
import java.util.Locale

/**
 * EMERGENCY CLINICAL RESTORATION — Offline Clinical Protocol Vault (pure Kotlin, zero dependencies).
 *
 * A deterministic, in-process reference vault that mirrors the approved book-based protocol decks
 * the hospital already ships as JSON (Harrison's, Mandell, Davidson, Current Medical Diagnosis).
 * It exists so that the Guidelines registry, the Medical Updates screen and the Case Analyzer can
 * always render *approved local content* when the network (e.g. Europe PMC HTTP 503) is unavailable,
 * and so that a protocol can only ever be attached to a topic of the same [ClinicalTopicFamily].
 *
 * Every record declares its family explicitly; [forTopic] never returns a cross-family record.
 */
data class ClinicalVaultEntry(
    val id: String,
    val titleEn: String,
    val titleAr: String,
    val sourceBook: String,
    val chapterReference: String,
    val family: ClinicalTopicFamily,
    val specialtySection: String,
    val organization: String,
    val publicationYear: Long,
    /** Topic keys used for deterministic keyword matching (English + Arabic). */
    val topicKeys: List<String>,
    val therapeuticProtocolEn: String,
    val therapeuticProtocolAr: String,
    val differentialsEn: List<String>,
    val differentialsAr: List<String>,
    val investigationsEn: List<String>,
    val investigationsAr: List<String>,
    val evidenceCertainty: String = "GRADE A/B (Book-Based Consensus)"
) {
    val protocolEn: String get() = therapeuticProtocolEn
    val protocolAr: String get() = therapeuticProtocolAr

    fun protocol(isArabic: Boolean): String = if (isArabic) therapeuticProtocolAr else therapeuticProtocolEn

    fun title(isArabic: Boolean): String = if (isArabic) titleAr else titleEn

    /** Deterministic yes/no: does this entry belong to the resolved topic? */
    fun matchesTopic(profile: com.example.core.clinical.ClinicalTopicProfile): Boolean {
        if (!profile.isResolved) return false
        if (family != profile.family) return false
        val canonical = profile.canonicalName.lowercase(Locale.ROOT)
        if (canonical.isBlank()) return false
        return topicKeys.any { key ->
            val k = key.lowercase(Locale.ROOT)
            k.isNotBlank() && (canonical.contains(k) || k.contains(canonical) ||
                profile.matchedTerms.any { it.equals(k, ignoreCase = true) })
        }
    }

    fun toGuidelineRecord(): GuidelineRecord = GuidelineRecord(
        id = id,
        title = "$titleEn — $sourceBook ($chapterReference)",
        organization = organization,
        specialtyTrack = if (family == ClinicalTopicFamily.RESPIRATORY) "RESPIRATORY_CARE" else "CRITICAL_CARE",
        topic = titleEn,
        publicationYear = publicationYear,
        latestUpdateDate = "$publicationYear-01-01",
        lastVerifiedDate = LAST_VERIFIED,
        recommendations = therapeuticProtocolEn,
        evidenceCertainty = evidenceCertainty,
        previousVersionSummary = "",
        changesSummary = "Approved offline protocol deck — $sourceBook $chapterReference",
        sourceUrl = "",
        fullTextAvailable = true,
        protocolScope = "INTERNATIONAL_GUIDELINE",
        doi = "",
        isCached = true,
        cachedAtLabel = LAST_VERIFIED
    )

    companion object {
        const val LAST_VERIFIED = "2026-11-19"
    }
}

object LocalClinicalVault {

    // ------------------------------------------------------------------
    // Harrison's Principles of Internal Medicine — treatment decks
    // ------------------------------------------------------------------

    val MALARIA = ClinicalVaultEntry(
        id = "vault_harrison_malaria",
        titleEn = "Malaria (Plasmodium falciparum & non-falciparum)",
        titleAr = "الملاريا (المتصورة المنجلية وغير المنجلية)",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition)",
        chapterReference = "Ch. 225 — Malaria",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "WHO / IDSA / Harrison's",
        publicationYear = 2024L,
        topicKeys = listOf("malaria", "falciparum", "plasmodium", "vivax", "severe malaria", "ملاريا"),
        therapeuticProtocolEn =
            "1. Confirm the diagnosis: thick and thin Giemsa-stained blood films (repeat every 8-12 h x 3) plus rapid diagnostic test; quantify parasitemia and screen for severity criteria.\n" +
                "2. Severe or complicated falciparum malaria (impaired consciousness, acidosis, parasitemia > 5%, renal failure, pulmonary edema, hypoglycemia, jaundice, bleeding): IV artesunate 2.4 mg/kg at 0 h, 12 h and 24 h, then once daily — first-line per WHO 2023 and Harrison Ch. 225; alternative IV artemether or quinine dihydrochloride infusion when artesunate is unavailable.\n" +
                "3. Uncomplicated falciparum malaria: artemisinin-based combination therapy (artemether-lumefantrine, artesunate-amodiaquine, or dihydroartemisinin-piperaquine) for 3 days; add a single dose of primaquine 0.25 mg/kg (gametocytocidal, contraindicated in pregnancy and G6PD deficiency).\n" +
                "4. Non-falciparum (P. vivax / P. ovale): chloroquine 25 mg/kg total over 3 days PLUS primaquine 0.25-0.5 mg/kg/day for 14 days after G6PD testing to eradicate hypnozoites and prevent relapse.\n" +
                "5. Supportive critical care: serial glucose (hypoglycemia is common), fluid balance, lactate, renal replacement when indicated, and parasite clearance monitoring every 12-24 h. Avoid fluid overload in cerebral malaria.",
        therapeuticProtocolAr =
            "1. تأكيد التشخيص: مسحة دم رقيقة وكثيفة بصبغة جيمزا (تُكرر كل 8–12 ساعة × 3) مع اختبار سريع، وتحديد نسبة الطفيليات وتقييم معايير الشدة.\n" +
                "2. الملاريا المنجلية الشديدة أو المعقدة (اختلال الوعي، الحماض، طفيليات > 5%، فشل كلوي، وذمة رئوية، نقص سكر، يرقان، نزف): أرتيسونات وريدياً 2.4 ملغم/كغم عند الساعة 0 و12 و24 ثم مرة يومياً — الخط الأول وفق WHO 2023 وهاريسون الفصل 225؛ والبديل أرتيميثر وريدياً أو كينين بالتنقيط الوريدي عند عدم توفر الأرتيسونات.\n" +
                "3. الملاريا المنجلية غير المعقدة: علاج مركب قائم على الأرتيميسينين (أرتيميثر-لوميفانترين أو أرتيسونات-أمواياكين) لمدة 3 أيام، مع جرعة واحدة من البريماكين 0.25 ملغم/كغم (قاتل للأمشاج، ويُمنع في الحمل ونقص G6PD).\n" +
                "4. غير المنجلية (Vivax / Ovale): كلوروكين بإجمالي 25 ملغم/كغم على 3 أيام مع بريماكين 0.25–0.5 ملغم/كغم/يوم لمدة 14 يوماً بعد فحص G6PD للقضاء على الأجسام الكامنة ومنع الانتكاس.\n" +
                "5. الرعاية الداعمة الحرجة: متابعة سكر الدم (نقص السكر شائع)، توازن السوائل، اللاكتات، الاستبدال الكلوي عند الحاجة، ومتابعة تصفية الطفيليات كل 12–24 ساعة مع تجنب فرط السوائل في الملاريا الدماغية.",
        differentialsEn = listOf(
            "Dengue fever / viral haemorrhagic fever",
            "Typhoid fever and other enteric fevers",
            "Leptospirosis",
            "Sepsis with disseminated intravascular coagulation",
            "Acute meningitis / encephalitis"
        ),
        differentialsAr = listOf(
            "حمى الضنك / الحمى النزفية الفيروسية",
            "حمى التيفوئيد والحميات المعوية",
            "داء البريميات (Leptospirosis)",
            "الإنتان مع تخثر منتشر داخل الأوعية",
            "التهاب السحايا / الدماغ الحاد"
        ),
        investigationsEn = listOf(
            "Thick & thin blood films + rapid antigen test (PfHRP2/pLDH)",
            "CBC (thrombocytopenia), lactate, glucose, renal & liver panel",
            "Parasite density and clearance monitoring",
            "Chest imaging if respiratory distress; blood cultures to exclude bacterial co-infection"
        ),
        investigationsAr = listOf(
            "مسحة دم كثيفة ورقيقة + اختبار مستضد سريع (PfHRP2/pLDH)",
            "تعداد دم كامل (نقص الصفيحات)، لاكتات، سكر، وظائف كلى وكبد",
            "متابعة كثافة الطفيليات وتصفيتها",
            "تصوير الصدر عند الضائقة التنفسية ومزارع دم لنفي العدوى البكتيرية المصاحبة"
        )
    )

    val MYOCARDIAL_INFARCTION = ClinicalVaultEntry(
        id = "vault_harrison_ami",
        titleEn = "Acute Myocardial Infarction / Acute Coronary Syndrome",
        titleAr = "احتشاء عضلة القلب الحاد / المتلازمة الإكليلية الحادة",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition) & Davidson's Principles & Practice of Medicine",
        chapterReference = "Harrison Ch. 219-221 / Davidson Ch. 18",
        family = ClinicalTopicFamily.CARDIAC,
        specialtySection = "Cardiology",
        organization = "ESC / AHA-ACC / Harrison's / Davidson's",
        publicationYear = 2024L,
        topicKeys = listOf(
            "myocardial infarction", "myocardial", "infarction", "stemi", "nstemi",
            "acute coronary syndrome", "acs", "heart attack", "coronary thrombosis",
            "احتشاء", "عضلة القلب"
        ),
        therapeuticProtocolEn =
            "1. Recognise and triage within 10 minutes of first medical contact: 12-lead ECG, continuous rhythm monitoring, IV access, and cardiogenic shock screening.\n" +
                "2. STEMI: primary percutaneous coronary intervention (PCI) within 120 minutes of diagnosis; fibrinolytic therapy (tenecteplase/alteplase) when PCI is unavailable within that window and there is no contraindication.\n" +
                "3. Immediate pharmacotherapy: aspirin 162-325 mg chewed, P2Y12 inhibitor (ticagrelor 180 mg or clopidogrel 600 mg load), and parenteral anticoagulation (unfractionated heparin or enoxaparin).\n" +
                "4. NSTEMI / unstable angina: risk stratify with GRACE/HEART score; early invasive strategy within 24 hours for high-risk features (dynamic ST changes, troponin rise, haemodynamic instability).\n" +
                "5. Complications and secondary prevention: MRA antagonist and high-intensity statin, monitor for arrhythmia, acute heart failure and mechanical complications (VSD, mitral regurgitation); evaluate ejection fraction before discharge.",
        therapeuticProtocolAr =
            "1. تشخيص وفرز خلال 10 دقائق من أول تماس طبي: تخطيط قلب 12 قطباً، مراقبة نظم القلب، خط وريدي، وتقييم الصدمة القلبية.\n" +
                "2. احتشاء STEMI: تدخل إكليلي جلدي أولي خلال 120 دقيقة من التشخيص؛ أو علاج مذيب للخثرة (تينكتيبلاز/ألتيبلاز) عند عدم توفر القسطرة في هذا النطاق وعدم وجود مضاد استطباب.\n" +
                "3. العلاج الدوائي الفوري: أسبرين 162–325 ملغم مضغاً، مثبط P2Y12 (تيكاجريلور 180 ملغم أو كلوبيدوجريل 600 ملغم)، ومضاد تخثر وريدي (هيبارين غير مجزأ أو إينوكسابارين).\n" +
                "4. NSTEMI / الذبحة غير المستقرة: تصنيف الخطورة بـ GRACE/HEART واستراتيجية تداخلية مبكرة خلال 24 ساعة عند وجود تغيرات ST ديناميكية أو أعلى للتروبونين أو عدم استقرار ديناميكي.\n" +
                "5. المضاعفات والوقاية الثانوية: مضاد الألدوستيرون + ستاتين عالي الكثافة، مراقبة اضطراب النظم وقصور القلب الحاد والمضاعفات الميكانيكية (VSD، قلس تاجي)، وتقييم الكسر القذفي قبل الخروج.",
        differentialsEn = listOf(
            "Aortic dissection",
            "Pulmonary embolism",
            "Acute pericarditis / myocarditis",
            "Unstable angina or coronary vasospasm",
            "Tension pneumothorax or oesophageal spasm"
        ),
        differentialsAr = listOf(
            "تسلخ الأورطى",
            "الانصمام الرئوي",
            "التهاب التامور / العضلة القلبية الحاد",
            "الذبحة غير المستقرة أو تشنج شرياني إكليلي",
            "استرواح صدري ضاغط أو تشنج مريئي"
        ),
        investigationsEn = listOf(
            "Serial high-sensitivity troponin (0 h / 1-3 h algorithm)",
            "12-lead ECG (repeat every 15-30 min if non-diagnostic)",
            "Bedside echocardiography for regional wall motion",
            "Chest X-ray, renal panel and coagulation before angiography"
        ),
        investigationsAr = listOf(
            "تروبونين عالي الحساسية متسلسل (0 ساعة / 1–3 ساعات)",
            "تخطيط قلب 12 قطباً (يُكرر كل 15–30 دقيقة إذا غير تشخيصي)",
            "إيكو قلب بجانب السرير لتقييم حركة الجدران",
            "أشعة صدر ووظائف كلى وتخثر قبل القسطرة"
        )
    )

    val CIRRHOSIS_SBP = ClinicalVaultEntry(
        id = "vault_harrison_cirrhosis_sbp",
        titleEn = "Cirrhosis, Spontaneous Bacterial Peritonitis & Liver Failure",
        titleAr = "تشمع الكبد والتهاب الصفاق الجرثومي التلقائي والفشل الكبدي",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition)",
        chapterReference = "Ch. 326-332 — Cirrhosis & Complications",
        family = ClinicalTopicFamily.HEPATIC_GI,
        specialtySection = "Gastroenterology & Hepatology",
        organization = "AASLD / EASL / Harrison's",
        publicationYear = 2024L,
        topicKeys = listOf(
            "cirrhosis", "cirrhotic", "liver failure", "ascites", "spontaneous bacterial peritonitis",
            "sbp", "hepatic encephalopathy", "portal hypertension", "variceal", "paracentesis",
            "تشمع", "الكبد", "استسقاء", "الصفاق", "بزل"
        ),
        therapeuticProtocolEn =
            "1. Diagnostic paracentesis in every patient with new ascites or cirrhosis admitted with ascites: cell count with absolute polymorphonuclear (PMN) count, culture in blood-culture bottles, albumin and total protein.\n" +
                "2. Spontaneous bacterial peritonitis (PMN >= 250/mm3): IV cefotaxime 2 g q8h (or ceftriaxone 1 g daily) for 5-7 days, plus IV albumin 1.5 g/kg on day 1 and 1 g/kg on day 3 to reduce hepatorenal syndrome.\n" +
                "3. Ascites management: dietary sodium restriction (< 2 g/day), spironolactone 100 mg + furosemide 40 mg daily titrated, and large-volume paracentesis (> 5 L) with albumin 6-8 g per litre removed.\n" +
                "4. Hepatic encephalopathy: lactulose titrated to 2-3 soft stools/day, rifaximin 550 mg twice daily for secondary prophylaxis, and treat precipitants (infection, bleeding, constipation, electrolytes).\n" +
                "5. Variceal bleeding prophylaxis and acute bleeding: non-selective beta-blocker for primary/secondary prophylaxis; for acute bleeding add vasoactive therapy (octreotide/terlipressin) plus prophylactic ceftriaxone and urgent endoscopic band ligation.",
        therapeuticProtocolAr =
            "1. بزل تشخيصي لكل مريض باستسقاء جديد أو تشمع يُدخل ولديه استسقاء: تعداد خلايا مع العد المطلق للعدلات (PMN)، ومزرعة في قوارير مزارع الدم، والألبومين والبروتين الكلي.\n" +
                "2. التهاب الصفاق الجرثومي التلقائي (PMN ≥ 250/مم3): سيفوتاكسيم وريدياً 2 غم كل 8 ساعات (أو سيفترياكسون 1 غم يومياً) لمدة 5–7 أيام، مع ألبومين وريدي 1.5 غم/كغم في اليوم الأول و1 غم/كغم في اليوم الثالث لتقليل حدوث المتلازمة الكبدية الكلوية.\n" +
                "3. تدبير الاستسقاء: تقييد الصوديوم الغذائي (< 2 غم/يوم)، سبيرونولاكتون 100 ملغم + فوروسيميد 40 ملغم يومياً مع المعايرة، والبزل كبير الحجم (> 5 لتر) مع ألبومين 6–8 غم لكل لتر مسحوب.\n" +
                "4. الاعتلال الدماغي الكبدي: لاكتولوز يُعاير للوصول إلى 2–3 مرات تبرز لينة يومياً، وريفاكسيمين 550 ملغم مرتين يومياً للوقاية الثانوية، وعلاج المحفزات (عدوى، نزف، إمساك، اضطراب كهارل).\n" +
                "5. الوقاية من نزف الدوالي وعلاجه: حاصر بيتا غير انتقائي للوقاية الأولية والثانوية؛ وفي النزف الحاد يُضاف علاج وعائي (أوكتريوتيد/تيرليبريسين) مع سيفترياكسون وقائي وربط دوالي طارئ بالمنظار.",
        differentialsEn = listOf(
            "Secondary bacterial peritonitis (perforation, surgical abdomen)",
            "Tuberculous peritonitis",
            "Malignant ascites / peritoneal carcinomatosis",
            "Cardiac ascites and nephrotic syndrome",
            "Acute alcoholic hepatitis"
        ),
        differentialsAr = listOf(
            "التهاب الصفاق الجرثومي الثانوي (انثقاب، بطن جراحي)",
            "التهاب الصفاق السلّي",
            "الاستسقاء الخبيث / النقائل البروتونية",
            "الاستسقاء القلبي والمتلازمة الكلائية",
            "التهاب الكبد الكحولي الحاد"
        ),
        investigationsEn = listOf(
            "Ascitic fluid cell count, albumin (SAAG), culture and total protein",
            "CBC, renal & liver panel, INR, serum albumin and electrolytes",
            "Abdominal ultrasound with Doppler of the portal vein",
            "Upper endoscopy for variceal screening"
        ),
        investigationsAr = listOf(
            "تعداد خلايا سائل الاستسقاء، الألبومين (SAAG)، المزرعة، والبروتين الكلي",
            "تعداد دم كامل، وظائف كلى وكبد، INR، ألبومين المصل والكهارل",
            "ألتراساوند بطن مع دوبلر الوريد البابي",
            "منظار علوي لمسح الدوالي"
        )
    )

    // ------------------------------------------------------------------
    // Mandell — infectious disease pearls
    // ------------------------------------------------------------------

    val SEPSIS = ClinicalVaultEntry(
        id = "vault_mandell_sepsis",
        titleEn = "Sepsis & Septic Shock",
        titleAr = "الإنتان والصدمة الإنتانية",
        sourceBook = "Mandell, Douglas & Bennett's Principles and Practice of Infectious Diseases",
        chapterReference = "Mandell Ch. 45-47 — Sepsis",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "SCCM / ESICM / Mandell",
        publicationYear = 2024L,
        topicKeys = listOf("sepsis", "septic shock", "septicemia", "bacteremia", "إنتان", "انتان", "صدمة إنتانية"),
        therapeuticProtocolEn =
            "1. Golden hour: measure lactate, obtain blood cultures before antimicrobials, and administer broad-spectrum IV antibiotics within 1 hour for septic shock or high likelihood of sepsis.\n" +
                "2. Fluid resuscitation: 30 mL/kg balanced crystalloid within the first 3 hours for hypotension or lactate >= 4 mmol/L, reassessed by dynamic indices of fluid responsiveness.\n" +
                "3. Vasopressors: norepinephrine first-line targeting MAP >= 65 mmHg; add vasopressin 0.03 units/min; IV hydrocortisone 200 mg/day for shock refractory to vasopressors.\n" +
                "4. Source control within 6-12 hours (drainage, debridement, catheter removal) and daily de-escalation using culture results.\n" +
                "5. Organ support: lung-protective ventilation for sepsis-associated ARDS, renal replacement therapy for refractory AKI, and glucose target 140-180 mg/dL.",
        therapeuticProtocolAr =
            "1. الساعة الذهبية: قياس اللاكتات وسحب مزارع الدم قبل المضادات وإعطاء مضاد حيوي وريدي واسع الطيف خلال ساعة واحدة في الصدمة الإنتانية أو الاحتمال العالي للإنتان.\n" +
                "2. الإنعاش بالسوائل: 30 ملغم/كغم من البلوريات المتوازنة خلال أول 3 ساعات عند انخفاض الضغط أو لاكتات ≥ 4 مل مول/لتر مع إعادة تقييم بمؤشرات الاستجابة الديناميكية.\n" +
                "3. رافعات الضغط: نورإبينفرين كخط أول بهدف MAP ≥ 65 مم زئبق، ثم فازوبريسين 0.03 وحدة/دقيقة، وهيدروكورتيزون وريدي 200 ملغم/يوم في الصدمة المعندة.\n" +
                "4. ضبط المصدر خلال 6–12 ساعة (بزل، تنضير، إزالة قثطرة) وتخفيض المضادات يومياً وفق نتائج المزارع.\n" +
                "5. دعم الأعضاء: تهوية حامية للرئة في ARDS المرتبط بالإنتان، واستبدال كلوي في الفشل الكلوي المعند، وهدف سكر 140–180 ملغم/دل.",
        differentialsEn = listOf(
            "Cardiogenic shock",
            "Hypovolemic / haemorrhagic shock",
            "Adrenal crisis",
            "Anaphylaxis",
            "Severe pancreatitis with systemic inflammation"
        ),
        differentialsAr = listOf(
            "الصدمة القلبية",
            "الصدمة نقص الحجم / النزفية",
            "أزمة الكظر",
            "التأق التأقي",
            "التهاب بنكرياس شديد مع التهاب جهازي"
        ),
        investigationsEn = listOf(
            "Serial lactate, blood cultures (2 sets) before antibiotics",
            "CBC, renal & liver panel, coagulation, procalcitonin",
            "Chest X-ray / CT and urine culture for source identification",
            "Bedside echocardiography for cardiac output assessment"
        ),
        investigationsAr = listOf(
            "لاكتات متسلسل ومزارع دم (مجموعتان) قبل المضادات",
            "تعداد دم كامل، وظائف كلى وكبد، تخثر، بروكالسيتونين",
            "أشعة صدر / مقطعية ومزرعة بول لتحديد المصدر",
            "إيكو قلب بجانب السرير لتقييم النتاج القلبي"
        )
    )

    val DENGUE = ClinicalVaultEntry(
        id = "vault_mandell_dengue",
        titleEn = "Dengue Fever & Dengue Haemorrhagic Fever",
        titleAr = "حمى الضنك والحمى النزفية الضنكية",
        sourceBook = "Mandell, Douglas & Bennett's Principles and Practice of Infectious Diseases",
        chapterReference = "Mandell Ch. 156 — Dengue",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "WHO / Mandell",
        publicationYear = 2024L,
        topicKeys = listOf("dengue", "dengue fever", "dengue haemorrhagic", "dengue hemorrhagic", "ضنك"),
        therapeuticProtocolEn =
            "1. Confirm with NS1 antigen (days 1-5) or dengue IgM/IgG serology (after day 5) plus CBC demonstrating leukopenia and thrombocytopenia.\n" +
                "2. Warning signs (abdominal pain, persistent vomiting, fluid accumulation, mucosal bleeding, lethargy, rising haematocrit with falling platelets) mandate close monitoring and isotonic crystalloid resuscitation.\n" +
                "3. Avoid NSAIDs and intramuscular injections; use paracetamol only for fever and analgesia.\n" +
                "4. Monitor haematocrit and platelets 4-6 hourly during the critical leakage phase (days 3-6); titrate fluids to maintain perfusion and urine output.\n" +
                "5. Shock / haemorrhage: aggressive crystalloid, blood products for significant bleeding, and ICU care for organ failure.",
        therapeuticProtocolAr =
            "1. التثبيت بمستضد NS1 (الأيام 1–5) أو أضداد IgM/IgG بعد اليوم الخامس مع تعداد دم يُظهر نقص الكريات البيضاء والصفيحات.\n" +
                "2. علامات التحذير (ألم بطن، تقيؤ مستمر، تراكم سوائل، نزف مخاطي، خمول، ارتفاع الهيماتوكريت مع انخفاض الصفيحات) تستوجب مراقبة لصيقة وإنعاشاً بالبلوريات المتساوية.\n" +
                "3. تجنب مضادات الالتهاب غير الستيرويدية والحقن العضلي؛ ويُستخدم الباراسيتامول فقط للحمى والتسكين.\n" +
                "4. مراقبة الهيماتوكريت والصفيحات كل 4–6 ساعات خلال مرحلة التسرب الحرجة (الأيام 3–6) مع معايرة السوائل للحفاظ على التروية ونتاج البول.\n" +
                "5. الصدمة / النزف: إنعاش مكثف بالبلوريات ومشتقات الدم للنزف الكبير ورعاية مركزة عند فشل الأعضاء.",
        differentialsEn = listOf(
            "Malaria",
            "Typhoid fever",
            "Leptospirosis",
            "Chikungunya / Zika viral illness",
            "Sepsis with thrombocytopenia"
        ),
        differentialsAr = listOf(
            "الملاريا",
            "حمى التيفوئيد",
            "داء البريميات",
            "حمى شيكونغونيا / زيكا",
            "الإنتان مع نقص الصفيحات"
        ),
        investigationsEn = listOf("NS1 antigen, dengue serology", "CBC with haematocrit trend", "Liver panel and coagulation", "Ultrasound for gallbladder thickening / effusion"),
        investigationsAr = listOf("مستضد NS1 وأضداد الضنك", "تعداد دم مع متابعة الهيماتوكريت", "وظائف كبد وتخثر", "ألتراساوند لتقييم thickening المرارة / الانصباب")
    )

    // ------------------------------------------------------------------
    // Davidson's — respiratory & critical care decks
    // ------------------------------------------------------------------

    val ARDS = ClinicalVaultEntry(
        id = "vault_davidson_ards",
        titleEn = "Acute Respiratory Distress Syndrome (ARDS)",
        titleAr = "متلازمة الضائقة التنفسية الحادة",
        sourceBook = "Davidson's Principles & Practice of Medicine & Harrison's Critical Care",
        chapterReference = "Davidson Ch. 17 / Harrison Ch. 281",
        family = ClinicalTopicFamily.RESPIRATORY,
        specialtySection = "Respiratory & Critical Care",
        organization = "ATS / ESICM / SCCM",
        publicationYear = 2024L,
        topicKeys = listOf("ards", "acute respiratory distress syndrome", "acute lung injury", "ضائقة تنفسية"),
        therapeuticProtocolEn =
            "1. Berlin definition: acute onset within 1 week, bilateral opacities not fully explained by effusion/collapse/nodule, respiratory failure not fully explained by cardiac failure, PaO2/FiO2 <= 300 mmHg on PEEP >= 5 cmH2O.\n" +
                "2. Lung-protective ventilation: tidal volume 4-8 mL/kg predicted body weight, plateau pressure <= 30 cmH2O and driving pressure <= 15 cmH2O.\n" +
                "3. PEEP/FiO2 titration per ARDSNet table with SpO2 target 88-95%.\n" +
                "4. Prone positioning >= 16 hours/day when PaO2/FiO2 < 150 mmHg; neuromuscular blockade considered for severe dyssynchrony.\n" +
                "5. Rescue: inhaled pulmonary vasodilators, VV-ECMO referral for refractory hypoxemia, conservative fluid strategy after shock resolution.",
        therapeuticProtocolAr =
            "1. تعريف برلين: بداية حادة خلال أسبوع، عتامات ثنائية الجانب لا تفسرها الانصباب/الانخماص، فشل تنفسي لا يفسره قصور القلب، ونسبة PaO2/FiO2 ≤ 300 مم زئبق على PEEP ≥ 5 سم ماء.\n" +
                "2. تهوية حامية للرئة: حجم مدّي 4–8 مل/كغم من الوزن المتوقع، ضغط هضبة ≤ 30 سم ماء، وضغط دفع ≤ 15 سم ماء.\n" +
                "3. معايرة PEEP/FiO2 وفق جدول ARDSNet مع هدف SpO2 88–95%.\n" +
                "4. وضعية الانبطاح ≥ 16 ساعة/يوم عند PaO2/FiO2 < 150 مم زئبق، مع النظر في الحصار العصبي العضلي لعدم التزامن الشديد.\n" +
                "5. الإنقاذ: موسعات أوعية رئوية مستنشقة، وتحويل لـ VV-ECMO في نقص الأكسجة المعند، واستراتيجية سوائل محافظة بعد استقرار الصدمة.",
        differentialsEn = listOf("Cardiogenic pulmonary edema", "Severe pneumonia", "Pulmonary alveolar haemorrhage", "Acute eosinophilic pneumonia", "Diffuse alveolar damage from inhalational injury"),
        differentialsAr = listOf("وذمة رئوية قلبية", "الالتهاب الرئوي الشديد", "نزف سنخي رئوي", "التهاب رئوي حمضي حاد", "تلف سنخي منتشر من استنشاق"),
        investigationsEn = listOf("Arterial blood gas with PaO2/FiO2 on PEEP", "Bilateral opacities on chest imaging (X-ray/CT/lung ultrasound)", "Echocardiography to exclude cardiogenic oedema", "Sepsis screen: cultures, lactate, procalcitonin", "Driving pressure and plateau pressure monitoring"),
        investigationsAr = listOf("غازات الدم الشرياني ونسبة PaO2/FiO2 على PEEP", "عتامات ثنائية الجانب في التصوير الصدري (أشعة/طبقي/ألتراساوند رئوي)", "تخطيط صدى القلب لاستبعاد الوذمة القلبية", "تحري الإنتان: مزارع، لاكتات، بروكالسيتونين", "مراقبة ضغط الدفع وضغط الهضبة")
)

    val COPD = ClinicalVaultEntry(
        id = "vault_davidson_copd",
        titleEn = "Chronic Obstructive Pulmonary Disease & Acute Exacerbation",
        titleAr = "داء الانسداد الرئوي المزمن والتفاقم الحاد",
        sourceBook = "Davidson's Principles & Practice of Medicine",
        chapterReference = "Davidson Ch. 17 — COPD",
        family = ClinicalTopicFamily.RESPIRATORY,
        specialtySection = "Respiratory & Critical Care",
        organization = "GOLD / ERS",
        publicationYear = 2025L,
        topicKeys = listOf("copd", "chronic obstructive pulmonary disease", "emphysema", "chronic bronchitis", "انسداد رئوي مزمن"),
        therapeuticProtocolEn =
            "1. Assess severity with ABG, SpO2, and controlled oxygen to a target SpO2 of 88-92% in patients at risk of hypercapnic respiratory failure.\n" +
                "2. Bronchodilators: nebulised salbutamol with ipratropium; add systemic corticosteroids (prednisolone 40 mg or equivalent) for 5 days.\n" +
                "3. Antibiotics when there is increased sputum purulence or ventilatory failure.\n" +
                "4. Non-invasive ventilation for persistent hypercapnic acidosis (pH < 7.35 with PaCO2 > 45 mmHg) despite optimal medical therapy.\n" +
                "5. Prevent dynamic hyperinflation: low respiratory rate, long expiratory time and monitor auto-PEEP in ventilated patients.",
        therapeuticProtocolAr =
            "1. تقييم الشدة بغازات الدم الشرياني وSpO2 مع أكسجين مضبوط بهدف 88–92% في المرضى المعرضين لفشل تنفسي فرط الكربوني.\n" +
                "2. موسعات القصبات: سالبوتامول مع إبراتيروبيوم بالرذاذ، وإضافة كورتيكوستيرويد جهازي (بريدنيزولون 40 ملغم) لمدة 5 أيام.\n" +
                "3. مضادات حيوية عند زيادة قيح البلغم أو الفشل التنفسي.\n" +
                "4. التهوية غير الباضعة عند استمرار الحماض فرط الكربوني (pH < 7.35 مع PaCO2 > 45) رغم العلاج الطبي الأمثل.\n" +
                "5. الوقاية من فرط الانتفاخ الديناميكي: معدل تنفس منخفض وزمن زفير طويل ومراقبة Auto-PEEP في المرضى المنبَّتين.",
        differentialsEn = listOf("Asthma exacerbation", "Heart failure", "Pneumonia", "Pneumothorax", "Pulmonary embolism"),
        differentialsAr = listOf("تفاقم الربو", "قصور القلب", "الالتهاب الرئوي", "استرواح صدري", "الانصمام الرئوي"),
        investigationsEn = listOf("Arterial blood gas (assess hypercapnia and acidosis)", "Spirometry when stable (post-bronchodilator FEV1/FVC < 0.70)", "Chest radiograph to exclude pneumonia/pneumothorax", "CBC, electrolytes, and theophylline level if applicable", "Sputum culture when purulent exacerbation"),
        investigationsAr = listOf("غازات الدم الشرياني (تقييم فرط ثاني أكسيد الكربون والحماض)", "قياس التنفس عند الاستقرار (FEV1/FVC < 0.70 بعد الموسع)", "أشعة صدر لاستبعاد الالتهاب الرئوي/استرواح الصدر", "تعداد دم، كهارل، ومستوى الثيوفيلين عند اللزوم", "مزرعة بلغم عند التفاقم القيحي")
)

    val ASTHMA = ClinicalVaultEntry(
        id = "vault_davidson_asthma",
        titleEn = "Acute Severe Asthma",
        titleAr = "الربو الحاد الشديد",
        sourceBook = "Davidson's Principles & Practice of Medicine",
        chapterReference = "Davidson Ch. 17 — Asthma",
        family = ClinicalTopicFamily.RESPIRATORY,
        specialtySection = "Respiratory & Critical Care",
        organization = "GINA / BTS",
        publicationYear = 2025L,
        topicKeys = listOf("asthma", "acute severe asthma", "status asthmaticus", "bronchial asthma", "ربو"),
        therapeuticProtocolEn =
            "1. Immediate oxygen to target SpO2 94-98%, continuous nebulised salbutamol 5 mg with ipratropium 0.5 mg.\n" +
                "2. Early systemic corticosteroids: prednisolone 40-50 mg PO or hydrocortisone 100 mg IV q6h.\n" +
                "3. IV magnesium sulfate 2 g over 20 minutes for severe attacks not responding to initial therapy.\n" +
                "4. Consider IV salbutamol/aminophylline and anaesthetic review for near-fatal asthma.\n" +
                "5. Ventilation if needed: low rate, long expiratory time, permissive hypercapnia and monitor for auto-PEEP.",
        therapeuticProtocolAr =
            "1. أكسجين فوري بهدف SpO2 94–98%، سالبوتامول بالرذاذ المستمر 5 ملغم مع إبراتيروبيوم 0.5 ملغم.\n" +
                "2. كورتيكوستيرويد جهازي مبكر: بريدنيزولون 40–50 ملغم فموياً أو هيدروكورتيزون 100 ملغم وريدياً كل 6 ساعات.\n" +
                "3. كبريتات المغنيزيوم وريدياً 2 غم خلال 20 دقيقة للنوبات الشديدة غير المستجيبة.\n" +
                "4. النظر في سالبوتامول/أمينوفيلين وريدي ومراجعة التخدير في الربو المهدد للحياة.\n" +
                "5. التهوية عند الحاجة: معدل منخفض وزمن زفير طويل وفرط كربوني مسموح مع مراقبة Auto-PEEP.",
        differentialsEn = listOf("COPD exacerbation", "Anaphylaxis", "Foreign body aspiration", "Vocal cord dysfunction", "Heart failure"),
        differentialsAr = listOf("تفاقم الانسداد الرئوي المزمن", "التأق", "استنشاق جسم غريب", "خلل وظيفة الأوتار الصوتية", "قصور القلب"),
        investigationsEn = listOf("Peak expiratory flow before/after bronchodilator", "Arterial blood gas in severe exacerbation", "Chest radiograph if fever/hypoxaemia or suspected pneumothorax", "Serum potassium and lactate (beta-agonist effect)", "Allergy workup and eosinophil count when evaluating control"),
        investigationsAr = listOf("ذروة التدفق الزفيري قبل وبعد الموسع", "غازات الدم الشرياني في التفاقم الشديد", "أشعة صدر عند الحمى/نقص الأكسجة أو الاشتباه باسترواح", "بوتاسيوم المصل واللاكتات (تأثير ناهضات بيتا)", "تحري الحساسية وتعداد الحمضات لتقييم السيطرة")
)

    val PNEUMONIA = ClinicalVaultEntry(
        id = "vault_mandell_pneumonia",
        titleEn = "Community & Hospital Acquired Pneumonia",
        titleAr = "الالتهاب الرئوي المكتسب من المجتمع والمستشفى",
        sourceBook = "Mandell, Douglas & Bennett's Principles and Practice of Infectious Diseases",
        chapterReference = "Mandell Ch. 69-71 — Pneumonia",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "ATS / IDSA / Mandell",
        publicationYear = 2024L,
        topicKeys = listOf("pneumonia", "cap", "vap", "community acquired pneumonia", "hospital acquired pneumonia", "التهاب رئوي"),
        therapeuticProtocolEn =
            "1. Severity assessment with CURB-65 and ATS/IDSA minor criteria to decide ward versus ICU admission; obtain blood and sputum cultures plus urinary antigens when severe.\n" +
                "2. Outpatient CAP: amoxicillin or doxycycline; comorbidity: beta-lactam plus macrolide or respiratory fluoroquinolone.\n" +
                "3. Inpatient severe CAP: ceftriaxone plus azithromycin (or respiratory fluoroquinolone); add MRSA/Pseudomonas coverage when risk factors are present.\n" +
                "4. VAP/HAP: cover according to local antibiogram, 7-day course with de-escalation based on cultures.\n" +
                "5. Supportive care: oxygen, fluids, VTE prophylaxis, and lung-protective ventilation if ARDS develops.",
        therapeuticProtocolAr =
            "1. تقييم الشدة بـ CURB-65 ومعايير ATS/IDSA لتحديد القسم أو العناية المركزة، مع مزارع دم وبلغم ومستضدات بولية في الحالات الشديدة.\n" +
                "2. الالتهاب الرئوي المكتسب من المجتمع في العيادة: أموكسيسيلين أو دوكسيسيكلين؛ وعند الأمراض المصاحبة: بيتا لاكتام + ماكروليد أو فلوروكينولون تنفسي.\n" +
                "3. الالتهاب الرئوي الشديد في المستشفى: سيفترياكسون + أزيثرومايسين (أو فلوروكينولون تنفسي)، وإضافة تغطية MRSA/الزوائف عند وجود عوامل خطر.\n" +
                "4. الالتهاب الرئوي المرتبط بالمنفسة/المستشفى: تغطية حسب المخطط المحلي للمضادات، لمدة 7 أيام مع تخفيض وفق المزارع.\n" +
                "5. الرعاية الداعمة: أكسجين، سوائل، وقاية من الخثار الوريدي، وتهوية حامية عند تطور ARDS.",
        differentialsEn = listOf("Pulmonary embolism", "Cardiogenic pulmonary edema", "Lung malignancy with post-obstructive pneumonia", "Tuberculosis", "Aspiration pneumonitis"),
        differentialsAr = listOf("الانصمام الرئوي", "وذمة رئوية قلبية", "ورم رئوي مع التهاب رئوي انسدادي", "السل", "التهاب رئوي شفطي"),
        investigationsEn = listOf("Chest radiograph or lung ultrasound (new infiltrate)", "CBC, CRP, procalcitonin, lactate", "Sputum/Gram stain and culture; blood cultures in severe CAP", "Urinary pneumococcal and Legionella antigens in severe disease", "Pleural fluid analysis if effusion present"),
        investigationsAr = listOf("أشعة صدر أو ألتراساوند رئوي (ارتشاح جديد)", "تعداد دم، CRP، بروكالسيتونين، لاكتات", "صبغة جرام ومزرعة بلغم، ومزارع دم في الالتهاب الرئوي الشديد", "مستضدات المكورات الرئوية والليجيونيلا البولية في الحالات الشديدة", "تحليل سائل الجنب عند وجود انصباب")
)

    val PULMONARY_EMBOLISM = ClinicalVaultEntry(
        id = "vault_harrison_pe",
        titleEn = "Acute Pulmonary Embolism",
        titleAr = "الانصمام الرئوي الحاد",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition)",
        chapterReference = "Harrison Ch. 273 — Pulmonary Embolism",
        family = ClinicalTopicFamily.RESPIRATORY,
        specialtySection = "Respiratory & Critical Care",
        organization = "ESC / ATS / Harrison's",
        publicationYear = 2024L,
        topicKeys = listOf("pulmonary embolism", "pe", "venous thromboembolism", "vte", "انصمام رئوي"),
        therapeuticProtocolEn =
            "1. Estimate clinical probability with Wells/Geneva score and use age-adjusted D-dimer in low/intermediate probability patients.\n" +
                "2. Confirm with CT pulmonary angiography (or V/Q scan when contrast is contraindicated).\n" +
                "3. Risk stratification: haemodynamic instability defines high-risk PE requiring systemic thrombolysis or catheter-directed therapy.\n" +
                "4. Anticoagulation: LMWH or fondaparinux immediately; direct oral anticoagulants for stable patients; therapeutic anticoagulation for at least 3 months.\n" +
                "5. Intermediate-risk PE: monitor for RV dysfunction and escalate to rescue reperfusion if deterioration occurs.",
        therapeuticProtocolAr =
            "1. تقدير الاحتمال السريري بـ Wells/Geneva واستخدام D-dimer معدل بالعمر في الاحتمال المنخفض/المتوسط.\n" +
                "2. التثبيت بتصوير مقطعي وعائي رئوي (أو V/Q عند منع الصبغة).\n" +
                "3. تصنيف الخطورة: عدم الاستقرار الديموغرافي يعرّف الانصمام عالي الخطورة الذي يستوجب مذيب خثرة جهازي أو علاجاً قسطرياً.\n" +
                "4. مضاد التخثر: هيبارين منخفض الوزن الجزيئي أو فونداپارينوكس فوراً؛ ومضادات التخثر الفموية المباشرة في المرضى المستقرين؛ لمدة 3 أشهر على الأقل.\n" +
                "5. الانصمام متوسط الخطورة: مراقبة اختلال البطين الأيمن والتصعيد لإعادة التروية عند التدهور.",
        differentialsEn = listOf("Acute coronary syndrome", "Pneumonia", "Pneumothorax", "Aortic dissection", "Pericarditis"),
        differentialsAr = listOf("المتلازمة الإكليلية الحادة", "الالتهاب الرئوي", "استرواح صدري", "تسلخ الأورطى", "التهاب التامور"),
        investigationsEn = listOf("CT pulmonary angiography (or V/Q scan if contrast contraindicated)", "D-dimer (age-adjusted) in low/intermediate pretest probability", "Arterial blood gas and troponin/NT-proBNP", "ECG for tachycardia/S1Q3T3 and right-heart strain", "Compression venous ultrasound of the legs"),
        investigationsAr = listOf("تصوير الأوعية الرئوية بالطبقي المحوري (أو V/Q عند منع الصبغة)", "D-dimer (معدل بالعمر) عند الاحتمال المنخفض/المتوسط", "غازات الدم الشرياني مع التروبونين/NT-proBNP", "تخطيط قلب لسرعة القلب/S1Q3T3 وإجهاد القلب الأيمن", "ألتراساوند ضغطي لأوردة الساقين")
)

    val DKA = ClinicalVaultEntry(
        id = "vault_current_dka",
        titleEn = "Diabetic Ketoacidosis",
        titleAr = "الحماض الكيتوني السكري",
        sourceBook = "Current Medical Diagnosis & Treatment",
        chapterReference = "CMDT — Diabetes Mellitus & Emergencies",
        family = ClinicalTopicFamily.ENDOCRINE_METABOLIC,
        specialtySection = "Endocrinology",
        organization = "ADA / CMDT",
        publicationYear = 2025L,
        topicKeys = listOf("diabetic ketoacidosis", "dka", "ketoacidosis", "حماض كيتوني", "سكري"),
        therapeuticProtocolEn =
            "1. Confirm with glucose > 250 mg/dL, arterial pH < 7.30, bicarbonate < 18 mEq/L, and ketonemia/ketonuria.\n" +
                "2. Fluids: isotonic saline or balanced crystalloid 15-20 mL/kg in the first hour, then guided by haemodynamics and corrected sodium.\n" +
                "3. Insulin: after potassium is verified >= 3.3 mEq/L, start regular insulin infusion 0.1 units/kg/hr; add dextrose when glucose reaches 200-250 mg/dL.\n" +
                "4. Potassium replacement 20-40 mEq/L when K+ < 5.5 mEq/L; monitor every 2-4 hours.\n" +
                "5. Resolve the precipitant (infection, non-adherence, myocardial infarction) and transition to subcutaneous insulin once anion gap closes.",
        therapeuticProtocolAr =
            "1. التثبيت بسكر > 250 ملغم/دل، pH شرياني < 7.30، بيكربونات < 18 مل مكافئ/لتر، وكيتونات في الدم/البول.\n" +
                "2. السوائل: محلول ملحي متساوي التوتر أو بلوريات متوازنة 15–20 مل/كغم في الساعة الأولى ثم وفق الديناميكا والصوديوم المصحح.\n" +
                "3. الإنسولين: بعد التأكد من بوتاسيوم ≥ 3.3 مل مكافئ/لتر، ابدأ تسريب إنسولين منتظم 0.1 وحدة/كغم/ساعة، وأضف دكستروز عند وصول السكر 200–250 ملغم/دل.\n" +
                "4. تعويض البوتاسيوم 20–40 مل مكافئ/لتر عند K+ < 5.5 مع مراقبة كل 2–4 ساعات.\n" +
                "5. معالجة المحفز (عدوى، عدم التزام، احتشاء قلبي) والتحويل لإنسولين تحت الجلد عند إغلاق فجوة الأنيون.",
        differentialsEn = listOf("Hyperosmolar hyperglycemic state", "Alcoholic ketoacidosis", "Starvation ketoacidosis", "Lactic acidosis", "Salicylate or toxic alcohol ingestion"),
        differentialsAr = listOf("الحالة فرط السكرية فرط الأسمولية", "الحماض الكيتوني الكحولي", "الحماض الكيتوني الصيامي", "الحماض اللبني", "تسمم الساليسيلات أو الكحولات السامة"),
        investigationsEn = listOf("Capillary/serum glucose, blood ketones (beta-hydroxybutyrate)", "Venous blood gas with pH and bicarbonate", "Serum potassium, sodium, phosphate, magnesium", "Anion gap and corrected sodium for hyperglycaemia", "Chest radiograph and urinalysis to identify precipitant (infection, MI)"),
        investigationsAr = listOf("سكر شعري/مصلي وكيتونات الدم (بيتا-هيدروكسي بوتيرات)", "غازات دم وريدية مع pH والبيكربونات", "بوتاسيوم وصوديوم وفوسفات ومغنيسيوم المصل", "فجوة الأنيون والصوديوم المصحح لفرط السكر", "أشعة صدر وتحليل بول لتحديد العامل المسبب (عدوى، احتشاء)")
)

    val AKI = ClinicalVaultEntry(
        id = "vault_current_aki",
        titleEn = "Acute Kidney Injury",
        titleAr = "الإصابة الكلوية الحادة",
        sourceBook = "Current Medical Diagnosis & Treatment",
        chapterReference = "CMDT — Acute Kidney Injury",
        family = ClinicalTopicFamily.RENAL,
        specialtySection = "Nephrology",
        organization = "KDIGO / CMDT",
        publicationYear = 2025L,
        topicKeys = listOf("acute kidney injury", "aki", "renal failure", "acute renal failure", "كلوي", "الفشل الكلوي"),
        therapeuticProtocolEn =
            "1. Stage by KDIGO using serum creatinine rise and urine output; differentiate prerenal, intrinsic and postrenal causes.\n" +
                "2. Restore perfusion with balanced crystalloids, stop nephrotoxins (NSAIDs, contrast, aminoglycosides) and adjust drug doses to CrCl.\n" +
                "3. Treat the precipitant: sepsis, hypovolemia, obstruction (urgent decompression), or glomerulonephritis (nephrology referral).\n" +
                "4. Indications for renal replacement therapy: refractory hyperkalemia, severe acidosis, pulmonary edema, uremic complications.\n" +
                "5. Monitor electrolytes, fluid balance and urine output hourly in the ICU.",
        therapeuticProtocolAr =
            "1. التصنيف وفق KDIGO بارتفاع الكرياتينين ونتاج البول، والتمييز بين الأسباب القبل كلوية والكلوية والبعد كلوية.\n" +
                "2. استعادة التروية ببلوريات متوازنة، وإيقاف الأدوية الكلوية السامة (NSAIDs، الصبغة، الأمينوغليكوزيدات) وتعديل الجرعات حسب CrCl.\n" +
                "3. علاج المحفز: إنتان، نقص حجم، انسداد (تفريغ طارئ)، أو التهاب كبيبات (تحويل لأمراض الكلى).\n" +
                "4. دواعي الاستبدال الكلوي: فرط بوتاسيوم معند، حماض شديد، وذمة رئوية، مضاعفات بولينية.\n" +
                "5. مراقبة الكهارل وتوازن السوائل ونتاج البول كل ساعة في العناية المركزة.",
        differentialsEn = listOf("Prerenal azotemia", "Acute tubular necrosis", "Acute interstitial nephritis", "Obstructive uropathy", "Rapidly progressive glomerulonephritis"),
        differentialsAr = listOf("آزوتيميا قبل كلوية", "النخر الأنبوبي الحاد", "التهاب الكلى الخلالي الحاد", "اعتلال انسدادي بولي", "التهاب كبيبات متسارع"),
        investigationsEn = listOf("Serum creatinine and urine output trend (KDIGO staging)", "Urinalysis with microscopy (casts, sediment)", "Renal ultrasound to exclude obstruction", "Electrolytes, bicarbonate, calcium, phosphate, uric acid", "Fractional excretion of sodium/urea when prerenal vs ATN unclear"),
        investigationsAr = listOf("الكرياتينين ونتاج البول المتسلسل (تصنيف KDIGO)", "تحليل بول ومجهر (أسطوانات، راسب)", "ألتراساوند كلوي لاستبعاد الانسداد", "كهارل وبيكربونات وكالسيوم وفوسفات وحمض يوريك", "إطراح الصوديوم/اليوريا الجزئي عند عدم وضوح القبل كلوي")
)

    val STROKE = ClinicalVaultEntry(
        id = "vault_harrison_stroke",
        titleEn = "Acute Ischemic Stroke & Intracerebral Haemorrhage",
        titleAr = "السكتة الدماغية الإقفارية والنزف الدماغي",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition)",
        chapterReference = "Harrison Ch. 421-423 — Cerebrovascular Disease",
        family = ClinicalTopicFamily.NEUROLOGICAL,
        specialtySection = "Neurology",
        organization = "AHA / ASA / Harrison's",
        publicationYear = 2024L,
        topicKeys = listOf("stroke", "ischemic stroke", "cerebrovascular accident", "cva", "intracerebral hemorrhage", "السكتة", "سكتة"),
        therapeuticProtocolEn =
            "1. Activate stroke pathway: ABCs, glucose, NIHSS, and emergent non-contrast CT head within 20 minutes of arrival.\n" +
                "2. IV thrombolysis (alteplase/tenecteplase) within 4.5 hours of symptom onset when no contraindication and blood pressure < 185/110 mmHg.\n" +
                "3. Mechanical thrombectomy for large vessel occlusion within 6-24 hours with favourable imaging.\n" +
                "4. Blood pressure, glucose and temperature control; swallow screening before oral intake; VTE prophylaxis.\n" +
                "5. Intracerebral haemorrhage: reverse anticoagulation, BP target systolic 130-140 mmHg, neurosurgical referral for cerebellar or hydrocephalus.",
        therapeuticProtocolAr =
            "1. تنشيط مسار السكتة: مجرى الهواء والتنفس والدورة، السكر، NIHSS، ومقطعية دماغية طارئة بدون صبغة خلال 20 دقيقة من الوصول.\n" +
                "2. مذيب الخثرة الوريدي (ألتيبلاز/تينكتيبلاز) خلال 4.5 ساعة من بداية الأعراض عند عدم وجود مضاد استطباب وضغط < 185/110.\n" +
                "3. استئصال الخثرة الميكانيكي لانسداد وعاء كبير خلال 6–24 ساعة مع تصوير مؤاتٍ.\n" +
                "4. ضبط الضغط والسكر والحرارة، فحص البلع قبل الفم، والوقاية من الخثار الوريدي.\n" +
                "5. النزف الدماغي: عكس مضاد التخثر، هدف ضغط انقباضي 130–140، وتحويل جراحي أعصاب للمخيخي أو الاستسقاء الدماغي.",
        differentialsEn = listOf("Hypoglycemia", "Seizure with postictal deficit", "Migraine aura", "Brain tumor", "Toxic/metabolic encephalopathy"),
        differentialsAr = listOf("نقص سكر الدم", "نوبة صرع مع عجز تالٍ", "هالة الشقيقة", "ورم دماغي", "اعتلال دماغي سام/استقلابي"),
        investigationsEn = listOf("Non-contrast head CT within 20 minutes of arrival", "CT angiography to identify large-vessel occlusion", "Capillary glucose, CBC, coagulation profile, renal panel", "ECG and troponin (cardioembolic source)", "NIHSS scoring and 12-lead ECG plus dysphagia screen"),
        investigationsAr = listOf("طبقي محوري للدماغ دون صبغة خلال 20 دقيقة من الوصول", "تصوير أوعية بالطبقي لتحديد انسداد وعاء كبير", "سكر شعري، تعداد دم، تخثر، وظائف كلى", "تخطيط قلب وتروبونين (مصدر قلبي صمّي)", "تقييم NIHSS وتخطيط قلب مع تحري عسر البلع")
)

    val PANCREATITIS = ClinicalVaultEntry(
        id = "vault_current_pancreatitis",
        titleEn = "Acute Pancreatitis",
        titleAr = "التهاب البنكرياس الحاد",
        sourceBook = "Current Medical Diagnosis & Treatment",
        chapterReference = "CMDT — Pancreatitis",
        family = ClinicalTopicFamily.HEPATIC_GI,
        specialtySection = "Gastroenterology & Hepatology",
        organization = "AGA / CMDT",
        publicationYear = 2025L,
        topicKeys = listOf("pancreatitis", "acute pancreatitis", "gallstone pancreatitis", "التهاب البنكرياس"),
        therapeuticProtocolEn =
            "1. Diagnose with 2 of 3: characteristic epigastric pain, lipase > 3x upper limit of normal, and imaging findings.\n" +
                "2. Aggressive early fluid resuscitation with balanced crystalloids (5-10 mL/kg/hr) guided by urine output.\n" +
                "3. Analgesia, antiemetics, and early enteral nutrition within 24-48 hours once hemodynamically stable.\n" +
                "4. Do not use prophylactic antibiotics; treat infected necrosis only with confirmed infection and consider step-up drainage.\n" +
                "5. Identify and address the aetiology (gallstones → cholecystectomy, alcohol, hypertriglyceridemia).",
        therapeuticProtocolAr =
            "1. التشخيص بمعيارين من ثلاثة: ألم شرسوفي مميز، ليباز > 3 أضعاف الحد الأعلى، ونتائج تصويرية.\n" +
                "2. إنعاش مبكر مكثف ببلوريات متوازنة (5–10 مل/كغم/ساعة) وفق نتاج البول.\n" +
                "3. تسكين ومضادات قيء وتغذية معوية مبكرة خلال 24–48 ساعة بعد الاستقرار الديناميكي.\n" +
                "4. لا تُستخدم مضادات حيوية وقائية؛ يُعالج النخر المصاب فقط عند تأكيد العدوى مع التفكير في تصريف تدريجي.\n" +
                "5. تحديد السبب ومعالجته (حصيات → استئصال المرارة، كحول، فرط شحوم ثلاثية).",
        differentialsEn = listOf("Cholecystitis", "Peptic ulcer perforation", "Mesenteric ischemia", "Myocardial infarction", "Aortic dissection"),
        differentialsAr = listOf("التهاب المرارة", "انثقاب قرحة هضمية", "نقص تروية مساريقي", "احتشاء عضلة القلب", "تسلخ الأورطى"),
        investigationsEn = listOf("Serum lipase (>= 3x upper normal limit)", "Liver enzymes and serum calcium", "Abdominal ultrasound (gallstones, biliary dilation)", "Contrast-enhanced CT/MRI after 72h if not improving", "Triglycerides and lactate in severe disease"),
        investigationsAr = listOf("ليباز المصل (≥ 3 أضعاف الحد الأعلى)", "إنزيمات الكبد والكالسيوم", "ألتراساوند بطن (حصيات، توسع القناة الصفراوية)", "طبقي/رنين معزز بعد 72 ساعة عند عدم التحسن", "الدهون الثلاثية واللاكتات في الحالات الشديدة")
)

    val MENINGITIS = ClinicalVaultEntry(
        id = "vault_mandell_meningitis",
        titleEn = "Bacterial Meningitis",
        titleAr = "التهاب السحايا الجرثومي",
        sourceBook = "Mandell, Douglas & Bennett's Principles and Practice of Infectious Diseases",
        chapterReference = "Mandell Ch. 84 — Meningitis",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "IDSA / Mandell",
        publicationYear = 2024L,
        topicKeys = listOf("meningitis", "bacterial meningitis", "meningococcal", "التهاب السحايا", "سحايا"),
        therapeuticProtocolEn =
            "1. Immediate blood cultures and CSF analysis (cell count, glucose, protein, Gram stain, culture, PCR) unless contraindicated.\n" +
                "2. Start empiric therapy without delay: ceftriaxone 2 g q12h plus vancomycin; add ampicillin for Listeria if > 50 years or immunocompromised.\n" +
                "3. Dexamethasone 10 mg IV before or with the first antibiotic dose when pneumococcal meningitis is suspected.\n" +
                "4. CT head before LP only if focal neurological deficit, seizures, papilledema or altered consciousness.\n" +
                "5. Narrow therapy once the pathogen and susceptibilities are known; treat for 7-21 days depending on organism.",
        therapeuticProtocolAr =
            "1. مزارع دم فورية وتحليل سائل النخاع (تعداد خلايا، سكر، بروتين، صبغة غرام، مزرعة، PCR) بعد استبعاد موانع البزل.\n" +
                "2. البدء بالعلاج التجريبي دون تأخير: سيفترياكسون 2 غم كل 12 ساعة + فانكومايسين؛ وإضافة أمبيسيلين لتغطية الليستيريا عند العمر > 50 أو نقص المناعة.\n" +
                "3. ديكساميثازون 10 ملغم وريدياً قبل أو مع أول جرعة مضاد حيوي عند الاشتباه بالتهاب سحايا رئوي.\n" +
                "4. مقطعية دماغية قبل البزل فقط عند عجز عصبي بؤري أو تشنجات أو وذمة حليمة أو اختلال وعي.\n" +
                "5. تضييق العلاج بعد معرفة الممرض وحساسيته، لمدة 7–21 يوماً حسب الممرض.",
        differentialsEn = listOf("Viral meningitis/encephalitis", "Subarachnoid hemorrhage", "Tuberculous meningitis", "Fungal meningitis", "Brain abscess"),
        differentialsAr = listOf("التهاب سحايا/دماغ فيروسي", "نزف تحت العنكبوتية", "التهاب سحايا سلي", "التهاب سحايا فطري", "خراج دماغي"),
        investigationsEn = listOf("Immediate blood cultures then empiric antibiotics", "CT head before LP if focal deficit/immunocompromise", "Lumbar puncture: opening pressure, cell count, protein, glucose, Gram stain, culture, PCR", "Serum glucose and procalcitonin", "Meningococcal/streptococcal PCR and CSF lactate"),
        investigationsAr = listOf("مزارع دم فورية ثم مضادات حيوية إسعافية", "طبقي دماغ قبل البزل القطني عند وجود علامات بؤرية/نقص مناعة", "بزل قطني: ضغط الفتح، تعداد الخلايا، البروتين، السكر، صبغة جرام، مزرعة، PCR", "سكر المصل والبروكالسيتونين", "PCR للمكورات السحائية/الرئوية ولاكتات السائل الدماغي الشوكي")
)

    val TUBERCULOSIS = ClinicalVaultEntry(
        id = "vault_mandell_tb",
        titleEn = "Pulmonary Tuberculosis",
        titleAr = "السل الرئوي",
        sourceBook = "Mandell, Douglas & Bennett's Principles and Practice of Infectious Diseases",
        chapterReference = "Mandell Ch. 245 — Tuberculosis",
        family = ClinicalTopicFamily.INFECTIOUS,
        specialtySection = "Infectious Diseases",
        organization = "WHO / IDSA / Mandell",
        publicationYear = 2024L,
        topicKeys = listOf("tuberculosis", "tb", "mycobacterium tuberculosis", "miliary tuberculosis", "السل"),
        therapeuticProtocolEn =
            "1. Collect three sputum specimens for acid-fast bacilli smear, culture and molecular Xpert MTB/RIF testing; obtain chest imaging.\n" +
                "2. Standard regimen for drug-susceptible disease: 2 months isoniazid + rifampicin + pyrazinamide + ethambutol, then 4 months isoniazid + rifampicin (2HRZE/4HR).\n" +
                "3. Add pyridoxine to prevent isoniazid neuropathy; monitor liver enzymes and visual acuity (ethambutol).\n" +
                "4. Airborne isolation until smear-negative, and mandatory public-health notification with contact tracing.\n" +
                "5. Drug-resistant or complicated disease (miliary, CNS, pericardial) requires specialist referral and prolonged regimens.",
        therapeuticProtocolAr =
            "1. جمع ثلاث عينات بلغم لصبغة العصيات المقاومة للحموضة والمزرعة واختبار Xpert MTB/RIF الجزيئي مع تصوير الصدر.\n" +
                "2. النظام القياسي للمرض الحساس: شهران أيزونيازيد + ريفامبيسين + بيرازيناميد + إيثامبوتول ثم 4 أشهر أيزونيازيد + ريفامبيسين (2HRZE/4HR).\n" +
                "3. إضافة بيريدوكسين للوقاية من اعتلال الأعصاب الأيزونيازيدي، ومراقبة إنزيمات الكبد وحدة الإبصار (الإيثامبوتول).\n" +
                "4. عزل بالهواء حتى سلبية المسحة، وإبلاغ إلزامي للصحة العامة وتقصي المخالطين.\n" +
                "5. المرض المقاوم أو المعقد (الدري، CNS، التامور) يستوجب تحويلاً تخصصياً وأنظمة مطولة.",
        differentialsEn = listOf("Community acquired pneumonia", "Lung malignancy", "Histoplasmosis", "Sarcoidosis", "Non-tuberculous mycobacterial infection"),
        differentialsAr = listOf("الالتهاب الرئوي المكتسب من المجتمع", "ورم رئوي", "داء النوسجات", "الساركويد", "عدوى بالمتفطرات غير السلية"),
        investigationsEn = listOf("Sputum AFB smear and Xpert MTB/RIF Ultra (2 samples)", "Chest radiograph (upper-lobe cavitation)", "Culture on solid/liquid media with drug-susceptibility testing", "HIV test, CBC, liver and renal function before therapy", "IGRA when latent infection is suspected"),
        investigationsAr = listOf("صبغة البلغم وXpert MTB/RIF Ultra (عيّنتان)", "أشعة صدر (تكهف في الفصوص العلوية)", "زراعة على وسط صلب/سائل مع اختبار الحساسية", "فحص HIV وتعداد دم ووظائف كبد وكلى قبل العلاج", "IGRA عند الاشتباه بالعدوى الكامنة")
)

    val HEART_FAILURE = ClinicalVaultEntry(
        id = "vault_harrison_hf",
        titleEn = "Acute Heart Failure & Cardiogenic Pulmonary Edema",
        titleAr = "قصور القلب الحاد والوذمة الرئوية القلبية",
        sourceBook = "Harrison's Principles of Internal Medicine (21st Edition)",
        chapterReference = "Harrison Ch. 252-257 — Heart Failure",
        family = ClinicalTopicFamily.CARDIAC,
        specialtySection = "Cardiology",
        organization = "ESC / ACC-AHA / Harrison's",
        publicationYear = 2024L,
        topicKeys = listOf("heart failure", "congestive heart failure", "chf", "cardiogenic pulmonary edema", "pulmonary edema", "قصور القلب", "وذمة رئوية"),
        therapeuticProtocolEn =
            "1. Classify by haemodynamic profile (Warm/Cold, Wet/Dry) and identify precipitants (ACS, arrhythmia, infection, non-adherence).\n" +
                "2. Warm and Wet: IV loop diuretic (furosemide >= 1-2.5x home dose) plus nitrates when systolic BP > 110 mmHg; non-invasive ventilation for respiratory distress.\n" +
                "3. Cold and Wet (cardiogenic shock): inotropes (dobutamine/milrinone) and vasopressors as needed; urgent mechanical circulatory support evaluation.\n" +
                "4. Guideline-directed medical therapy before discharge: ARNI/ACE inhibitor, beta-blocker, MRA and SGLT2 inhibitor.\n" +
                "5. Monitor daily weight, urine output, renal function and electrolytes.",
        therapeuticProtocolAr =
            "1. التصنيف بحسب الملف الديناميكي (دافئ/بارد، رطب/جاف) وتحديد المحفزات (متلازمة إكليلية، اضطراب نظم، عدوى، عدم التزام).\n" +
                "2. دافئ ورطب: مدر عروي (فوروسيميد ≥ 1–2.5 ضعف جرعة المنزل) مع نترات عند ضغط انقباضي > 110، وتهوية غير باضعة عند الضائقة.\n" +
                "3. بارد ورطب (صدمة قلبية): مقويات انقباض (دوبوتامين/ميلرينون) ورافعات ضغط عند الحاجة وتقييم عاجل لدعم الدوران الميكانيكي.\n" +
                "4. العلاج الموجه بالدليل قبل الخروج: ARNI/مثبط ACE، حاصر بيتا، مضاد ألدوستيرون، ومثبط SGLT2.\n" +
                "5. مراقبة الوزن اليومي ونتاج البول ووظائف الكلى والكهارل.",
        differentialsEn = listOf("ARDS", "Pulmonary embolism", "COPD exacerbation", "Tamponade", "Nephrotic syndrome with volume overload"),
        differentialsAr = listOf("متلازمة الضائقة التنفسية الحادة", "الانصمام الرئوي", "تفاقم الانسداد الرئوي المزمن", "اندكاك قلبي", "متلازمة كلائية مع فرط حجم"),
        investigationsEn = listOf("NT-proBNP/BNP and 12-lead ECG", "Transthoracic echocardiography (EF, valves, filling pressures)", "Chest radiograph and lung ultrasound for congestion", "Renal panel, electrolytes, TSH, ferritin studies", "Coronary evaluation when ischaemic aetiology suspected"),
        investigationsAr = listOf("NT-proBNP/BNP وتخطيط قلب 12 قطباً", "تخطيط صدى القلب (الكسر القذفي، الصمامات، ضغوط الامتلاء)", "أشعة صدر وألتراساوند رئوي لتقييم الاحتقان", "وظائف كلى وكهارل وTSH ودراسات الحديد", "تقييم الشرايين التاجية عند الاشتباه بالمسبب الإقفاري")
)

    /** Token separators for identity matching. Kept tiny and explicit. */
    private val IDENTITY_SEPARATORS = arrayOf(" ", "/", ",", "-", "(", ")", "&", "'", "—")

    /** All vault entries, in a deterministic display order. */
    private val compiledEntries: List<ClinicalVaultEntry> = listOf(
        MALARIA,
        MYOCARDIAL_INFARCTION,
        SEPSIS,
        PNEUMONIA,
        DENGUE,
        MENINGITIS,
        TUBERCULOSIS,
        CIRRHOSIS_SBP,
        PANCREATITIS,
        ARDS,
        COPD,
        ASTHMA,
        PULMONARY_EMBOLISM,
        HEART_FAILURE,
        DKA,
        AKI,
        STROKE
    )

    // ------------------------------------------------------------------
    // PR-023 — bundled capsule documents (Campbell, Drive merged)
    // ------------------------------------------------------------------

    /**
     * Capsules installed from the `clinical_knowledge` asset folder (`campbell_orthopaedics_15th.json`,
     * `alanhar_drive_vault_merged.json`).
     *
     * Empty until `ClinicalKnowledgeRepository.installHospitalCapsules()` runs; both bundled scaffolds are
     * `AWAITING_CONTENT` today, so this stays empty and the deck behaves exactly as it did before. The point
     * of the seam is that the day an entry lands in the JSON, it is searchable and citable with no Kotlin
     * change — and that a capsule can never be *pretended* into existence.
     */
    @Volatile
    private var installedCapsuleEntries: List<ClinicalVaultEntry> = emptyList()

    /** The installed capsule index, so callers can report `0/219` rather than "loaded". */
    @Volatile
    private var installedCapsuleIndex: com.example.core.clinical.HospitalCapsuleIndex =
        com.example.core.clinical.HospitalCapsuleIndex.EMPTY

    /**
     * Every entry the vault can answer from: the seventeen compiled decks first (their order is a reviewed
     * contract), then any capsule installed from a bundled document.
     */
    val allEntries: List<ClinicalVaultEntry>
        get() = if (installedCapsuleEntries.isEmpty()) compiledEntries else compiledEntries + installedCapsuleEntries

    fun installedCapsules(): List<ClinicalVaultEntry> = installedCapsuleEntries

    fun capsuleIndex(): com.example.core.clinical.HospitalCapsuleIndex = installedCapsuleIndex

    /**
     * The seventeen compiled decks, expressed as capsules so the citation binder can resolve them.
     *
     * They are hospital assets in the strict sense — they ship inside the APK, under review, with an id each.
     * Without this document a Harrison malaria reference would be labelled unverified, which would be a lie in
     * the opposite direction: the deck exists and its chapter is printed on the page. The ids are the
     * `ClinicalVaultEntry.id` values (`vault_harrison_malaria`, …), so a printed line resolves to the same
     * record the Guidelines screen opens.
     */
    fun compiledDeckDocument(): com.example.core.clinical.HospitalCapsuleDocument {
        val capsules = compiledEntries.map { entry ->
            com.example.core.clinical.HospitalCapsule(
                capsuleId = entry.id,
                bookId = "compiled_clinical_vault",
                bookTitle = entry.sourceBook,
                edition = "",
                chapterReference = entry.chapterReference,
                titleEn = entry.titleEn,
                titleAr = entry.titleAr,
                family = entry.family.name,
                organization = entry.organization,
                publicationYear = entry.publicationYear,
                sections = listOf(entry.therapeuticProtocolEn),
                sourceAsset = "LocalClinicalVault.kt"
            )
        }
        return com.example.core.clinical.HospitalCapsuleDocument(
            assetPath = "app/src/main/java/com/example/domain/clinical/LocalClinicalVault.kt",
            bookId = "compiled_clinical_vault",
            bookTitle = "Compiled hospital decks (LocalClinicalVault)",
            edition = "",
            status = "COMPILED",
            declaredEntries = compiledEntries.size,
            capsules = capsules
        )
    }

    /**
     * Install a capsule index into the vault.
     *
     * Each capsule becomes a [ClinicalVaultEntry] whose [ClinicalVaultEntry.id] **is** the `capsule_id`, so
     * the citation pipeline can bind a printed line back to this record. A capsule whose `family` is not one
     * of [ClinicalTopicFamily] maps to [ClinicalTopicFamily.UNKNOWN], which `matchesTopic` refuses — an
     * unrecognised family must never be attached to a topic.
     */
    fun attachHospitalCapsules(index: com.example.core.clinical.HospitalCapsuleIndex) {
        installedCapsuleIndex = index
        installedCapsuleEntries = index.capsules.map { capsule ->
            val family = runCatching {
                ClinicalTopicFamily.valueOf(capsule.family.trim().uppercase(Locale.ROOT))
            }.getOrDefault(ClinicalTopicFamily.UNKNOWN)
            ClinicalVaultEntry(
                id = capsule.capsuleId.ifBlank { "capsule_${capsule.titleEn.hashCode()}" },
                titleEn = capsule.titleEn.ifBlank { capsule.chapterReference },
                titleAr = capsule.titleAr,
                sourceBook = if (capsule.edition.isBlank()) {
                    capsule.bookTitle
                } else {
                    "${capsule.bookTitle} (${capsule.edition})"
                },
                chapterReference = capsule.chapterReference,
                family = family,
                specialtySection = capsule.organization,
                organization = capsule.organization,
                publicationYear = capsule.publicationYear,
                topicKeys = capsule.titleEn.lowercase(Locale.ROOT)
                    .split(*IDENTITY_SEPARATORS)
                    .filter { it.length >= 3 }
                    .distinct(),
                therapeuticProtocolEn = capsule.sections.joinToString("\n"),
                therapeuticProtocolAr = capsule.sections.joinToString("\n"),
                differentialsEn = emptyList(),
                differentialsAr = emptyList(),
                investigationsEn = emptyList(),
                investigationsAr = emptyList(),
                evidenceCertainty = "Hospital capsule ${capsule.capsuleId} (${capsule.sourceAsset})"
            )
        }
    }

    /**
     * Zero-noise identity match for the offline assistant.
     *
     * Only the entry's *identity* fields may satisfy a query term: id, English and Arabic titles,
     * curated topic keys. The book name and the specialty section are deliberately excluded — they
     * are near-identical across all seventeen entries ("Harrison's Principles…", "Critical Care"),
     * so matching on them returned the whole deck for any query, which is how a malaria search
     * produced gout and status asthmaticus.
     *
     * Matching is whole-token, not substring: "malaria" must not match "malarial-adjacent prose",
     * and a three-letter fragment must never pull in an unrelated entry.
     */
    private fun ClinicalVaultEntry.strictlyMatches(terms: List<String>): Boolean {
        if (terms.isEmpty()) return false
        val identityTokens = buildSet {
            add(id.lowercase(Locale.ROOT))
            addAll(titleEn.lowercase(Locale.ROOT).split(*IDENTITY_SEPARATORS))
            addAll(titleAr.split(*IDENTITY_SEPARATORS))
            topicKeys.forEach { addAll(it.lowercase(Locale.ROOT).split(*IDENTITY_SEPARATORS)) }
        }.filter { it.length >= 3 }.toSet()
        if (identityTokens.isEmpty()) return false
        // A term matches when the entry's identity *contains* it: either the whole normalised term
        // equals a token, or a multi-word term appears as a contiguous run inside a title.
        val identityBlob = " " + identityTokens.joinToString(" ") + " "
        return terms.any { raw ->
            val term = raw.lowercase(Locale.ROOT).trim()
            if (term.length < 3) return@any false
            identityTokens.contains(term) || identityBlob.contains(" $term ") ||
                titleEn.lowercase(Locale.ROOT).contains(term) || titleAr.contains(term)
        }
    }

    /**
     * Deterministically selects vault entries for a resolved topic.
     * A record is returned ONLY when it belongs to the same [ClinicalTopicFamily] and its topic keys
     * match the canonical topic. No generic "filler" substitution is ever performed.
     */
    fun forTopic(
        profile: com.example.core.clinical.ClinicalTopicProfile,
        limit: Int = 3
    ): List<ClinicalVaultEntry> {
        if (!profile.isResolved) return emptyList()
        val exact = allEntries.filter { entry ->
            entry.matchesTopic(profile) &&
                ClinicalTopicScopeGuard.isTextAllowedForTopic(profile, "${entry.titleEn} ${entry.topicKeys.joinToString(" ")}")
        }
        // NO family fallback. Returning the rest of the same family is what turned a malaria query
        // into a six-card deck dump (sepsis, pneumonia, dengue, meningitis, TB). A clinician asking
        // about one disease is not asking for its chapter's other diseases. An empty list is a
        // correct, honest answer here; the caller renders "no approved protocol matched".
        return exact.take(limit)
    }

    /**
     * Topic-scoped [ResearchArticle] cards so the Discover / Guidelines screens always have approved
     * local content to render when the network is down. Articles are only ever produced for the
     * resolved topic family — no unrelated deck is substituted.
     */
    fun asResearchArticlesForTopic(
        rawQuery: String,
        isArabic: Boolean = false,
        limit: Int = 4
    ): List<com.example.domain.model.ResearchArticle> {
        val resolved = com.example.core.search.ClinicalSearchResilience.resolve(rawQuery)
        val profile = ClinicalTopicScopeGuard.resolveTopic(resolved.concept?.canonicalEn ?: resolved.canonical)
        val entries = if (profile.isResolved) forTopic(profile, limit) else search(rawQuery, limit)
        return entries.map { entry ->
            com.example.domain.model.ResearchArticle(
                articleKey = "vault_${entry.id}",
                title = "${entry.titleEn} [${entry.sourceBook} — ${entry.chapterReference}]",
                authors = "${entry.organization} Reference Panel",
                journal = entry.sourceBook,
                publicationDate = entry.publicationYear.toString(),
                abstractText = entry.protocol(isArabic).take(1200),
                publicationType = "Practice Guideline",
                keywords = entry.topicKeys,
                sourceDatabase = "Local Clinical Vault (${entry.specialtySection})",
                contributingSources = listOf(entry.sourceBook, "Al-Anhar Offline Vault"),
                openAccess = true,
                fullTextAvailable = true,
                specialtyTrack = if (entry.family == ClinicalTopicFamily.RESPIRATORY) "RESPIRATORY_CARE" else "CRITICAL_CARE",
                isCached = true,
                cachedAtLabel = ClinicalVaultEntry.LAST_VERIFIED
            )
        }
    }

    /** Locally approved guideline/registry records for one specialty section (offline). */
    fun entriesForSpecialtySection(section: String): List<ClinicalVaultEntry> {
        val clean = section.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return emptyList()
        return allEntries.filter { it.specialtySection.lowercase(Locale.ROOT).contains(clean) || clean.contains(it.specialtySection.lowercase(Locale.ROOT)) }
    }

    fun byId(id: String): ClinicalVaultEntry? = allEntries.firstOrNull { it.id == id }

    /** Offline guideline records for the Guidelines registry (never network dependent). */
    fun asGuidelineRecords(): List<GuidelineRecord> = allEntries.map { it.toGuidelineRecord() }

    /** Topic-scoped guideline records (family filtered) used by the Guidelines registry. */
    fun asGuidelineRecordsForTopic(
        rawQuery: String,
        limit: Int = 4
    ): List<GuidelineRecord> {
        val resolved = com.example.core.search.ClinicalSearchResilience.resolve(rawQuery)
        val profile = ClinicalTopicScopeGuard.resolveTopic(
            resolved.concept?.canonicalEn ?: resolved.canonical
        )
        return forTopic(profile, limit).map { it.toGuidelineRecord() }
    }

    /** Case-insensitive keyword search that never uses typo-blind substring matching alone. */
    fun search(rawQuery: String, limit: Int = 8): List<ClinicalVaultEntry> {
        val resolved = com.example.core.search.ClinicalSearchResilience.resolve(rawQuery)
        val profile = ClinicalTopicScopeGuard.resolveTopic(
            resolved.concept?.canonicalEn ?: resolved.canonical
        )
        val byTopic = forTopic(profile, limit)
        if (byTopic.isNotEmpty()) return byTopic

        val terms = com.example.core.search.ClinicalSearchResilience.vaultSearchTerms(rawQuery)
        if (terms.isEmpty()) return emptyList()
        return allEntries.filter { entry -> entry.strictlyMatches(terms) }.take(limit)
    }
}
