package com.example.core.search

import kotlin.math.abs
import kotlin.math.min

/**
 * Pure Kotlin Search Accelerator providing:
 * 1. Arabic light-stemming & diacritic normalization (`أ, إ, آ -> ا`, `ة -> ه`, `ى -> ي`, tashkeel stripping, `ال` prefix stemming).
 * 2. In-memory Prefix Trie (`MedicalPrefixTrie`) for instant prefix lookups and auto-completion.
 * 3. Bounded Levenshtein Distance (`maxEdits = 2`) for typo-tolerant clinical and respiratory search.
 */
object MedicalSearchAccelerator {

    private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val TOKEN_SPLIT_REGEX = Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+")

    /**
     * Normalizes Arabic and Latin clinical text:
     * - Strips Arabic diacritics (tashkeel) and tatweel.
     * - Unifies `أ, إ, آ, ٱ` -> `ا`
     * - Unifies `ة` -> `ه`
     * - Unifies `ى` -> `ي`
     * - Unifies `ؤ` -> `و` and `ئ` -> `ي`
     * - Lowercases Latin characters.
     */
    fun normalizeClinicalText(input: String): String {
        if (input.isBlank()) return ""
        val withoutDiacritics = ARABIC_DIACRITICS_REGEX.replace(input, "")
        val sb = StringBuilder(withoutDiacritics.length)
        for (ch in withoutDiacritics) {
            val mapped = when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                else -> ch.lowercaseChar()
            }
            sb.append(mapped)
        }
        return sb.toString().trim()
    }

    /**
     * Applies Arabic light-stemming to a single normalized token:
     * - Strips definite article `ال` (and common prefixes `وال`, `بال`, `كال`, `فال`) when the remaining stem is >= 2 chars.
     * - Strips common plural/feminine suffixes (`ات`, `ون`, `ين`, `يه`) when remaining stem is >= 3 chars.
     */
    fun lightStemArabicToken(rawToken: String): String {
        var token = normalizeClinicalText(rawToken)
        if (token.length < 3) return token

        when {
            (token.startsWith("وال") || token.startsWith("بال") || token.startsWith("كال") || token.startsWith("فال")) && token.length >= 5 -> {
                token = token.substring(3)
            }
            token.startsWith("ال") && token.length >= 4 -> {
                token = token.substring(2)
            }
        }

        when {
            (token.endsWith("ات") || token.endsWith("ون") || token.endsWith("ين") || token.endsWith("يه")) && token.length >= 5 -> {
                token = token.substring(0, token.length - 2)
            }
        }
        return token
    }

    /**
     * Tokenizes input text into normalized + light-stemmed tokens.
     */
    fun tokenizeNormalized(text: String, includeLightStems: Boolean = true): List<String> {
        if (text.isBlank()) return emptyList()
        val normalized = normalizeClinicalText(text)
        val rawTokens = normalized.split(TOKEN_SPLIT_REGEX).filter { it.length >= 2 }
        if (!includeLightStems) return rawTokens
        val result = LinkedHashSet<String>(rawTokens.size * 2)
        for (tok in rawTokens) {
            result.add(tok)
            val stemmed = lightStemArabicToken(tok)
            if (stemmed.length >= 2) {
                result.add(stemmed)
            }
        }
        return result.toList()
    }

    /**
     * Computes Levenshtein edit distance bounded by [maxEdits] (default = 2).
     * Returns a value > [maxEdits] (`maxEdits + 1`) immediately if the edit distance exceeds [maxEdits].
     */
    fun levenshteinDistance(source: String, target: String, maxEdits: Int = 2): Int {
        val s = normalizeClinicalText(source)
        val t = normalizeClinicalText(target)
        if (s == t) return 0
        val n = s.length
        val m = t.length
        if (abs(n - m) > maxEdits) return maxEdits + 1
        if (n == 0) return if (m <= maxEdits) m else maxEdits + 1
        if (m == 0) return if (n <= maxEdits) n else maxEdits + 1

        var prevRow = IntArray(m + 1) { it }
        var currRow = IntArray(m + 1)

        for (i in 1..n) {
            currRow[0] = i
            var rowMin = currRow[0]
            val sChar = s[i - 1]
            for (j in 1..m) {
                val cost = if (sChar == t[j - 1]) 0 else 1
                val deletion = prevRow[j] + 1
                val insertion = currRow[j - 1] + 1
                val substitution = prevRow[j - 1] + cost
                val cell = min(min(deletion, insertion), substitution)
                currRow[j] = cell
                if (cell < rowMin) rowMin = cell
            }
            if (rowMin > maxEdits) return maxEdits + 1
            val tmp = prevRow
            prevRow = currRow
            currRow = tmp
        }
        return if (prevRow[m] <= maxEdits) prevRow[m] else maxEdits + 1
    }

    /**
     * Checks whether [queryToken] matches [candidateToken] using:
     * 1. Exact normalized or Arabic light-stemmed match.
     * 2. Prefix match (when queryToken.length >= 3).
     * 3. Bounded Levenshtein Distance <= [maxEdits] (maxEdits = 1 for 4-char tokens, maxEdits = 2 for >= 5-char tokens).
     */
    fun isTypoTolerantMatch(
        queryToken: String,
        candidateToken: String,
        maxEdits: Int = 2
    ): Boolean {
        val qNorm = normalizeClinicalText(queryToken)
        val cNorm = normalizeClinicalText(candidateToken)
        if (qNorm.isEmpty() || cNorm.isEmpty()) return false
        if (qNorm == cNorm) return true

        val qStem = lightStemArabicToken(qNorm)
        val cStem = lightStemArabicToken(cNorm)
        if (qStem == cStem && qStem.length >= 2) return true

        if (qNorm.length >= 3 && (cNorm.startsWith(qNorm) || cStem.startsWith(qStem))) {
            return true
        }

        val effectiveMaxEdits = when {
            min(qStem.length, cStem.length) < 4 -> 0
            min(qStem.length, cStem.length) == 4 -> min(1, maxEdits)
            else -> maxEdits
        }
        if (effectiveMaxEdits <= 0) return false

        if (levenshteinDistance(qNorm, cNorm, effectiveMaxEdits) <= effectiveMaxEdits) return true
        if (qStem != qNorm || cStem != cNorm) {
            if (levenshteinDistance(qStem, cStem, effectiveMaxEdits) <= effectiveMaxEdits) return true
        }
        return false
    }

    /**
     * Scores a document against a user query combining exact phrase, prefix Trie match,
     * Arabic light-stemmed token match, and typo-tolerant Levenshtein match (maxEdits = 2).
     */
    fun scoreDocumentMatch(
        query: String,
        primaryFields: List<String>,
        secondaryFields: List<String> = emptyList(),
        maxEdits: Int = 2
    ): Double {
        val normQuery = normalizeClinicalText(query)
        if (normQuery.isBlank()) return 0.0
        val queryTokens = tokenizeNormalized(normQuery, includeLightStems = false)
        if (queryTokens.isEmpty()) return 0.0

        val normPrimary = primaryFields.map { normalizeClinicalText(it) }
        val normSecondary = secondaryFields.map { normalizeClinicalText(it) }
        val primaryTokens = primaryFields.flatMap { tokenizeNormalized(it, includeLightStems = true) }.toSet()
        val secondaryTokens = secondaryFields.flatMap { tokenizeNormalized(it, includeLightStems = true) }.toSet()

        var score = 0.0

        // Exact phrase bonus
        if (normPrimary.any { it.contains(normQuery) }) {
            score += 18.0
        } else if (normSecondary.any { it.contains(normQuery) }) {
            score += 9.0
        }

        for (qTok in queryTokens) {
            val qStem = lightStemArabicToken(qTok)
            when {
                qTok in primaryTokens || qStem in primaryTokens -> {
                    score += 8.0
                }
                primaryTokens.any { it.startsWith(qTok) || (qStem.length >= 3 && it.startsWith(qStem)) } -> {
                    score += 6.0
                }
                primaryTokens.any { isTypoTolerantMatch(qTok, it, maxEdits) } -> {
                    score += 4.5
                }
                qTok in secondaryTokens || qStem in secondaryTokens -> {
                    score += 3.5
                }
                secondaryTokens.any { it.startsWith(qTok) || (qStem.length >= 3 && it.startsWith(qStem)) } -> {
                    score += 2.5
                }
                secondaryTokens.any { isTypoTolerantMatch(qTok, it, maxEdits) } -> {
                    score += 1.8
                }
            }
        }

        return score
    }

    const val UNIFIED_ACS_STEMI_CONCEPT = "Acute Coronary Syndrome (ACS) / ST-Elevation Myocardial Infarction (STEMI)"

    private val CARDIAC_ACS_ALIAS_KEYWORDS = listOf(
        "maycardi", "myocardi", "infraction", "infarction", "stemi", "nstemi", "mi", "chest pain", "angina",
        "احتشاء", "ذبحة", "ألم صدري", "ألم بالصدر", "جلطة قلبية"
    )

    enum class ClinicalSpecialty(val titleEn: String, val titleAr: String) {
        CARDIOVASCULAR("Cardiovascular", "القلب والأوعية الدموية"),
        RESPIRATORY("Respiratory", "الجهاز التنفسي والعناية الصدرية"),
        INFECTIOUS_SEPSIS("Infectious Diseases & Sepsis", "الأمراض المعدية والإنتان"),
        NEUROLOGY("Neurology & Neurocritical Care", "طب الأعصاب والعناية العصبية"),
        RENAL_FLUIDS("Renal & Fluid/Electrolytes", "الكلى والشوارد والتوازن الحجمي"),
        GI_HEPATOLOGY("Gastroenterology & Hepatology", "الجهاز الهضمي والكبد"),
        ENDOCRINE_METABOLIC("Endocrinology & Metabolism", "الغدد الصماء والتمثيل الغذائي")
    }

    data class MajorClinicalSyndromeResult(
        val id: String,
        val specialty: ClinicalSpecialty,
        val canonicalTitleEn: String,
        val canonicalTitleAr: String,
        val primaryConcept: String,
        val authoritativeReference: String,
        val defaultGuidelines: List<String>,
        val immediateRegimenEn: String,
        val immediateRegimenAr: String,
        val contraindicationsEn: String,
        val contraindicationsAr: String,
        val timeCriticalInterventionsEn: String,
        val timeCriticalInterventionsAr: String,
        val confirmatoryWorkupEn: String,
        val confirmatoryWorkupAr: String
    ) {
        fun buildStructuredHarrisonFivePartProtocol(isArabic: Boolean): String {
            return if (isArabic) {
                "1. الإسعاف الدوائي والإنعاش الفوري (Immediate Presumptive & Emergency Regimen):\n$immediateRegimenAr\n\n" +
                "2. موانع الاستعمال الصارمة والتحذيرات الحرجة (Strict Contraindications & Black-Box Warnings):\n$contraindicationsAr\n\n" +
                "3. مسار إنقاذ الحياة الزمني (Time-Critical Interventions & Reperfusion Timeline):\n$timeCriticalInterventionsAr\n\n" +
                "4. الفحوصات التأكيدية غير المعطلة للعلاج (Confirmatory Workup & Investigative Path):\n$confirmatoryWorkupAr\n\n" +
                "5. المرجع الأكاديمي الموثق (Authoritative Citation):\n$authoritativeReference"
            } else {
                "1. Immediate Presumptive & Emergency Regimen:\n$immediateRegimenEn\n\n" +
                "2. Strict Contraindications & Black-Box Warnings:\n$contraindicationsEn\n\n" +
                "3. Time-Critical Interventions & Timeline:\n$timeCriticalInterventionsEn\n\n" +
                "4. Confirmatory Workup (Non-blocking Investigative Path):\n$confirmatoryWorkupEn\n\n" +
                "5. Authoritative Citation:\n$authoritativeReference"
            }
        }
    }

    val UNIVERSAL_SYNDROME_REGISTRY: List<MajorClinicalSyndromeResult> = listOf(
        // 1. Cardiovascular
        MajorClinicalSyndromeResult(
            id = "acs_stemi",
            specialty = ClinicalSpecialty.CARDIOVASCULAR,
            canonicalTitleEn = "Acute Coronary Syndrome (ACS) / ST-Elevation Myocardial Infarction (STEMI)",
            canonicalTitleAr = "متلازمة الشريان التاجي الحادة (ACS) واحتشاء صاعد ST (STEMI)",
            primaryConcept = UNIFIED_ACS_STEMI_CONCEPT,
            authoritativeReference = "Harrison's Principles of Internal Medicine 21st Ed, Chapter 275 (ST-Segment Elevation Myocardial Infarction); ESC Guidelines for ACS 2023–2025; Davidson's 24th Ed.",
            defaultGuidelines = listOf("Harrison Ch. 275", "ESC", "AHA/ACC"),
            immediateRegimenEn = "• Aspirin 300 mg chewed stat.\n• Ticagrelor 180 mg loading dose (or Clopidogrel 600 mg if ticagrelor unavailable).\n• IV Unfractionated Heparin (60 units/kg bolus, max 4000 units, then 12 units/kg/hr) or Enoxaparin 1 mg/kg SC.\n• Atorvastatin 80 mg stat.\n• Sublingual Nitroglycerin 0.4 mg SL q5min up to 3 doses for ischemic chest discomfort.",
            immediateRegimenAr = "• أسبرين 300 ملغ مضغ فوراً (Aspirin 300 mg chewed stat).\n• تيكاجريلور 180 ملغ جرعة تحميل (Ticagrelor 180 mg) أو كلوبيدوغريل 600 ملغ (Plavix 600 mg).\n• هيبارين غير مجزأ وريدي (Heparin 60 units/kg bolus) أو إنوكسابارين (Enoxaparin 1 mg/kg SC).\n• أتورفاستاتين 80 ملغ فوراً (Atorvastatin 80 mg stat).\n• نيتروغليسرين تحت اللسان 0.4 ملغ كل 5 دقائق حتى 3 جرعات للألم الصدري الإقفاري.",
            contraindicationsEn = "• Nitroglycerin STRICTLY CONTRAINDICATED if SBP < 90 mmHg, HR < 50 or > 100 bpm, suspected RV infarction (inferior STEMI with V4R elevation), or PDE-5 inhibitor use within 24–48h.\n• Avoid beta-blockers acutely if signs of heart failure, low output state, or high risk for cardiogenic shock.\n• Avoid NSAIDs (other than aspirin).",
            contraindicationsAr = "• النيتروغليسرين ممنوع تماماً إذا كان الضغط الانقباضي < 90 مم زئبق، أو النبض < 50 أو > 100، أو اشتباه جلطة بطين أيمن (احتشاء سفلي مع ارتفاع V4R)، أو تناول منشطات PDE5 خلال 24-48 ساعة.\n• تجنب حاصرات بيتا في الطور الحاد عند وجود علامات قصور قلب أو صدمة.\n• منع مضادات الالتهاب غير الستيرويدية NSAIDs.",
            timeCriticalInterventionsEn = "• Primary PCI (Percutaneous Coronary Intervention) within <= 90 minutes Door-to-Balloon (or <= 120 min from FMC).\n• If PCI unavailable within 120 min: IV Fibrinolytic therapy within <= 30 minutes (Door-to-Needle) unless contraindicated.\n• Continuous 12-lead ECG telemetry for lethal ventricular arrhythmias (VF/VT).",
            timeCriticalInterventionsAr = "• قسطرة إسعافية عاجلة (Primary PCI) خلال <= 90 دقيقة (Door-to-Balloon).\n• إذا تعذرت القسطرة خلال 120 دقيقة: إعطاء حالّات الخثرة وريدياً خلال <= 30 دقيقة (Door-to-Needle).\n• مراقبة مستمرة لتخطيط القلب تحسباً للرجفان البطيني والسكتة القلبية.",
            confirmatoryWorkupEn = "• Serial hs-cTn (0h, 1h/2h, 3h algorithm).\n• 12-lead ECG repeated at 15–30 min intervals and posterior/right leads (V7–V9, V3R–V4R).\n• Emergency bedside Echocardiogram for wall-motion abnormalities and mechanical complications.\n• Renal function (CrCl), baseline CBC, PT/INR, PTT, electrolytes, and lipid panel.",
            confirmatoryWorkupAr = "• تروبونين قلبي عالي الحساسية تسلسلي (hs-cTn).\n• إعادة تخطيط القلب كل 15-30 دقيقة مع تخطيط المساري اليمنى والخلفية (V4R, V7-V9).\n• إيكو قلب عاجل بجانب السرير لتقييم حركة الجدار والمضاعفات الميكانيكية.\n• وظائف الكلى (CrCl)، صورة الدم الكاملة، والتخثر PT/INR/PTT والشوارد."
        ),
        MajorClinicalSyndromeResult(
            id = "heart_failure_shock",
            specialty = ClinicalSpecialty.CARDIOVASCULAR,
            canonicalTitleEn = "Acute Decompensated Heart Failure & Cardiogenic Shock",
            canonicalTitleAr = "قصور القلب الحاد اللا معاوض والصدمة القلبية",
            primaryConcept = "Acute Decompensated Heart Failure / Cardiogenic Pulmonary Edema",
            authoritativeReference = "Harrison's Principles of Internal Medicine 21st Ed, Chapter 271; ESC Heart Failure Guidelines 2023–2024; AHA/ACC.",
            defaultGuidelines = listOf("ESC", "AHA/ACC", "Harrison Ch. 271"),
            immediateRegimenEn = "• Upright seated posture + High-flow supplemental oxygen (target SpO2 92–96%).\n• Early Non-Invasive Positive Pressure Ventilation (CPAP 5–10 cmH2O or BiPAP) to reduce work of breathing and preload/afterload.\n• IV Loop Diuretics (Furosemide 40–80 mg IV bolus or 2.5x home oral dose).\n• IV Vasodilators (Nitroglycerin infusion 10–200 mcg/min) if SBP > 110 mmHg and symptomatic pulmonary congestion.\n• If Cardiogenic Shock (SBP < 90, hypoperfusion, lactate >= 2): Norepinephrine first-line + Dobutamine 2.5–10 mcg/kg/min inotrope.",
            immediateRegimenAr = "• وضعية الجلوس القائم + أكسجين عالي التدفق (الهدف SpO2 92-96%).\n• تهوية غير باضعة مبكرة (CPAP أو BiPAP) لتقليل الحمل القبلي والبعدي وإجهاد التنفس.\n• مدرات العروة الوريدية (Furosemide 40-80 mg IV).\n• نيتروغليسرين تسريب وريدي إذا كان الضغط الانقباضي > 110 مم زئبق مع احتقان رئوي.\n• في حال الصدمة القلبية (ضغط < 90 ولاكتات مرتفع): نورإبينفرين رافع ضغط أساسي + دوبوتامين 2.5-10 mcg/kg/min مقوٍ لعضلة القلب.",
            contraindicationsEn = "• Vasodilators (Nitroglycerin/Nitroprusside) CONTRAINDICATED if SBP < 90 mmHg or severe aortic stenosis.\n• Beta-blocker initiation or dose escalation CONTRAINDICATED during acute decompensation.\n• Aggressive fluid boluses CONTRAINDICATED in cardiogenic congestion.",
            contraindicationsAr = "• موسعات الأوعية (النيترات) ممنوعة إذا كان الضغط الانقباضي < 90 مم زئبق أو في التضيق الأبهري الشديد.\n• حاصرات بيتا ممنوع بدؤها أو رفع جرعتها أثناء التدهور الحاد.\n• تحميل السوائل الوريدية ممنوع في الوذمة الرئوية القلبية.",
            timeCriticalInterventionsEn = "• Bedside Echocardiogram within 1–2 hours to rule out tamponade, acute MR, or aortic dissection.\n• Urgent coronary angiography if ischemic trigger suspected.\n• Mechanical circulatory support (IABP, Impella, ECMO) consultation if refractory shock.",
            timeCriticalInterventionsAr = "• إيكو قلب عاجل بجانب السرير خلال 1-2 ساعة لنفي الانصباب والاندحاس أو تمزق الصمامات.\n• قسطرة تاجية عاجلة إذا كان المحرض إقفارياً.\n• استشارة دعم الدوران الميكانيكي في الصدمة المعندة.",
            confirmatoryWorkupEn = "• BNP / NT-proBNP level.\n• Serial troponin to rule out type-1/type-2 MI.\n• Serum electrolytes, BUN, creatinine, venous/arterial lactate, and hourly urine output via Foley catheter.",
            confirmatoryWorkupAr = "• فحص BNP / NT-proBNP.\n• تروبونين تسلسلي لنفي الجلطة القلبية كمحفز.\n• الشوارد، وظائف الكلى، اللاكتات، ونتاج البول بالساعة عبر قثطرة بولية."
        ),
        MajorClinicalSyndromeResult(
            id = "hypertensive_crisis",
            specialty = ClinicalSpecialty.CARDIOVASCULAR,
            canonicalTitleEn = "Hypertensive Emergency & Acute Aortic Syndrome",
            canonicalTitleAr = "حالة الطوارئ لفرط ضغط الدم والتسلخ الأبهري الحاد",
            primaryConcept = "Hypertensive Emergency / Crisis",
            authoritativeReference = "Harrison's 21st Ed, Chapter 274; ESC Hypertensive Emergency Guidelines; AHA/ACC.",
            defaultGuidelines = listOf("ESC", "AHA", "Harrison Ch. 274"),
            immediateRegimenEn = "• For Hypertensive Emergency (SBP > 180 or DBP > 120 with target organ damage): Titrate IV Labetalol (20 mg bolus, then 40–80 mg q10min or infusion) or Nicardipine (5–15 mg/hr).\n• For Acute Aortic Dissection: Immediate IV Beta-blockade (Esmolol or Labetalol) to target HR < 60 bpm and SBP 100–120 mmHg within 20 minutes before any vasodilator.\n• Target: Reduce MAP by max 20–25% in the first hour to prevent cerebral/renal hypoperfusion.",
            immediateRegimenAr = "• في طوارئ ضغط الدم (ضغط > 180/120 مع تأذي أعضاء مستهدفة): تسريب Labetalol وريدي أو Nicardipine وريدي.\n• في تسلخ الأبهر الصدري الحاد: إعطاء حاصرات بيتا الوريدية فوراً (Esmolol أو Labetalol) للوصول لنبض < 60 وضغط 100-120 مم زئبق خلال 20 دقيقة قبل أي موسع وعائي.\n• الهدف: خفض الضغط الشرياني الوسطي MAP بنسبة لا تتجاوز 20-25% في الساعة الأولى تجنباً لنقص تروية الدماغ والكلى.",
            contraindicationsEn = "• Do NOT lower BP precipitously in acute ischemic stroke unless SBP > 220 or candidate for thrombolysis.\n• Hydralazine and sublingual nifedipine are CONTRAINDICATED due to unpredictable precipitously plunging pressures.\n• Pure vasodilators without beta-blockade CONTRAINDICATED in aortic dissection (triggers shearing reflex tachycardia).",
            contraindicationsAr = "• ممنوع الخفض الحاد والسريع لضغط الدم في السكتة الإقفارية إلا بشروط محددة تجنباً لإقفار الدماغ.\n• النيفيديبين تحت اللسان ممنوع لعدم القدرة على التحكم بهبوط الضغط.\n• الموسعات الوعائية المعزولة دون حاصرات بيتا ممنوعة تماماً في تسلخ الأبهر لأنها تزيد قوة تمزق الجدار (dp/dt).",
            timeCriticalInterventionsEn = "• Immediate CT Angiography of Chest/Abdomen/Pelvis if aortic dissection suspected.\n• Emergent cardiothoracic surgical consultation for Stanford Type A dissection.",
            timeCriticalInterventionsAr = "• تصوير الأوعية الطبقي المحوسب (CTA) للشريان الأبهر فوراً عند الشك بالتسلخ.\n• استدعاء فوري لجراحة القلب والصدر لتسلخ الأبهر الصاعد Type A.",
            confirmatoryWorkupEn = "• Fundoscopy (papilledema, hemorrhages), 12-lead ECG, troponin, creatinine, urinalysis (proteinuria/RBC casts), head CT if neurological deficit.",
            confirmatoryWorkupAr = "• فحص قاع العين، تخطيط القلب، التروبونين، الكرياتينين، تحليل البول، وتصوير الدماغ الطبقي."
        ),
        // 2. Respiratory
        MajorClinicalSyndromeResult(
            id = "ards",
            specialty = ClinicalSpecialty.RESPIRATORY,
            canonicalTitleEn = "Acute Respiratory Distress Syndrome (ARDS)",
            canonicalTitleAr = "متلازمة الضائقة التنفسية الحادة (ARDS)",
            primaryConcept = "Acute Respiratory Distress Syndrome (ARDS - Berlin Criteria)",
            authoritativeReference = "Harrison's 21st Ed, Chapter 289; ESICM / ATS ARDS Guidelines 2023–2024; ARDSNet.",
            defaultGuidelines = listOf("ESICM", "ATS", "SCCM", "ARDSNet"),
            immediateRegimenEn = "• Lung-Protective Mechanical Ventilation: Tidal volume strictly 4–6 mL/kg Predicted Body Weight (PBW), Plateau Pressure <= 30 cmH2O, Driving Pressure (ΔP = Pplat - PEEP) <= 15 cmH2O.\n• Titrate PEEP based on ARDSNet higher/lower PEEP-FiO2 tables targeting SpO2 88–95%.\n• Prone Positioning strictly >= 16 hours/day for moderate-to-severe ARDS (PaO2/FiO2 < 150 mmHg).\n• Conservative fluid strategy once hemodynamic shock is stabilized.",
            immediateRegimenAr = "• التهوية الرئوية الحامية: حجم مدّي صارم 4–6 mL/kg من الوزن المثالي المتوقع (PBW)، ضغط الهضبة <= 30 cmH2O، وضغط الدفع <= 15 cmH2O.\n• معايرة PEEP وفق جداول PEEP-FiO2 لهدف تشبع أكسجين SpO2 88-95%.\n• وضعية الانبطاح (Prone Positioning) لمدة لا تقل عن 16 ساعة/يوم عند هبوط PaO2/FiO2 < 150 mmHg.\n• خطة سوائل تحفظية صارمة بعد استقرار الدورة الدموية.",
            contraindicationsEn = "• High tidal volume ventilation (> 8 mL/kg PBW) strictly CONTRAINDICATED (causes ventilator-induced lung injury - VILI).\n• Routine high-frequency oscillatory ventilation (HFOV) NOT recommended.\n• Fluid boluses without active fluid responsiveness contraindicated.",
            contraindicationsAr = "• التهوية بأحجام مدّية مرتفعة (> 8 mL/kg) ممنوعة تماماً لمنع أذية الرئة بالمنفسة (VILI).\n• التهوية الاهتزازية عالية التردد الروتينية غير موصى بها.\n• تحميل السوائل دون مؤشرات استجابة ديناميكية ممنوع.",
            timeCriticalInterventionsEn = "• Neuromuscular blockade infusion (Cisatracurium) for up to 48 hours in refractory severe ARDS with patient-ventilator dyssynchrony.\n• VV-ECMO referral criteria (EOLIA) evaluation if PaO2/FiO2 < 50 for > 3h or < 80 for > 6h.",
            timeCriticalInterventionsAr = "• إرخاء عضلي وريدي مستمر (Cisatracurium) لمدة تصل إلى 48 ساعة عند وجود عدم تزامن شديد مع المنفسة.\n• تقييم معايير الأكسجة الغشائية خارج الجسم (VV-ECMO) في الحالات المعندة.",
            confirmatoryWorkupEn = "• Arterial Blood Gas (ABG) serial monitoring for PaO2/FiO2, PaCO2, and pH.\n• Portable Chest Radiograph or CT Chest (bilateral ground-glass / alveolar opacities).\n• Bedside Echocardiogram to exclude pure hydrostatic / left atrial hypertension (LAP).",
            confirmatoryWorkupAr = "• غازات الدم الشرياني التسلسلية لحساب PaO2/FiO2 والحماض.\n• تصوير الصدر الشعاعي أو الطبقي (ارتشاحات ثنائية الجانب).\n• إيكو قلب لنفي قصور القلب المعزول وارتفاع ضغط الأذين الأيسر."
        ),
        MajorClinicalSyndromeResult(
            id = "asthma_copd_bronchospasm",
            specialty = ClinicalSpecialty.RESPIRATORY,
            canonicalTitleEn = "Acute Severe Asthma & COPD Exacerbation",
            canonicalTitleAr = "نوبة الربو الحادة وتفاقم داء الانسداد الرئوي المزمن",
            primaryConcept = "Acute Severe Asthma / Exacerbation of Obstructive Airway Disease",
            authoritativeReference = "Harrison's 21st Ed, Chapters 281 & 282; GINA 2024–2026; GOLD 2025.",
            defaultGuidelines = listOf("GINA", "GOLD", "ATS", "ERS"),
            immediateRegimenEn = "• Inhaled SABA + SAMA: Salbutamol 2.5–5 mg + Ipratropium 0.5 mg nebulized q20min x 3 doses, then q1–2h.\n• Systemic Corticosteroids: Methylprednisolone 40–60 mg IV stat (or Prednisolone 40–50 mg PO).\n• For severe asthma: IV Magnesium Sulfate 2 g infused over 20 minutes.\n• Controlled Oxygen Therapy: Target SpO2 93–95% in asthma; strictly 88–92% in COPD to avoid hypercapnic respiratory arrest.\n• Non-Invasive Ventilation (BiPAP): First-line for COPD with acute hypercapnic respiratory acidosis (pH 7.25–7.35, PaCO2 > 45 mmHg).",
            immediateRegimenAr = "• رذاذ موسعات القصبات: سالبيوتامول 2.5-5 ملغ + إبراتروبيوم 0.5 ملغ كل 20 دقيقة أول ساعة، ثم كل 1-2 ساعة.\n• كورتيكوستيرويد جهازي فوري: ميثيل بريدنيزولون 40-60 ملغ وريدياً (أو بريدنيزولون 40-50 ملغ فموياً).\n• لنوبات الربو الشديدة المعندة: سلفات المغنيسيوم 2 غرام تسريب وريدي خلال 20 دقيقة.\n• أكسجين مضبوط: استهداف SpO2 93-95% في الربو؛ وهدف صارم 88-92% في COPD تجنباً لتثبيط المركز التنفسي واحتباس CO2 القاتل.\n• تهوية غير باضعة (BiPAP): خط أول فوري في COPD عند وجود حماض تنفسي احتباسي (pH 7.25-7.35, PaCO2 > 45).",
            contraindicationsEn = "• Uncontrolled 100% hyperoxia strictly CONTRAINDICATED in COPD (suppresses hypoxic drive, worsens V/Q mismatch).\n• Sedatives and opioids strictly CONTRAINDICATED prior to intubation.\n• Subcutaneous epinephrine avoided unless anaphylaxis present.",
            contraindicationsAr = "• الأكسجين الحر غير المنضبط ممنوع تماماً في مرضى COPD (يحدث تثبيطاً تنفسياً وتدهوراً غيبوبياً).\n• المهدئات والمنومات والأفيونات ممنوعة قبل تأمين مجرى التنفس.\n• الإبينفرين تحت الجلد يتجنب إلا في حال التأق التحسسي.",
            timeCriticalInterventionsEn = "• Assess for silent chest, exhaustion, or rising PaCO2 (impending arrest warrants immediate endotracheal intubation).\n• If mechanically ventilated: low respiratory rate (10–12/min), prolonged expiratory time (I:E >= 1:4), and permissive hypercapnia to avoid Auto-PEEP barotrauma.",
            timeCriticalInterventionsAr = "• مراقبة علامات الصمت الصدري والإرهاق وارتفاع PaCO2 (إنذار وشيك للوفاة يستدعي التنبيب فوراً).\n• في حال التهوية الباضعة: معدل تنفس منخفض وزمن زفير طويل جداً لتفريغ الهواء المحبوس ومنع Auto-PEEP.",
            confirmatoryWorkupEn = "• Peak Expiratory Flow (PEF) or bedside spirometry.\n• Arterial Blood Gas (ABG) for pH, PaCO2, and PaO2.\n• Chest X-ray to rule out pneumothorax, consolidation, or rib fracture.",
            confirmatoryWorkupAr = "• قياس ذروة الجريان الزفيري PEF.\n• غازات الدم الشرياني ABG لمتابعة الحماض والاحتباس.\n• صورة صدر شعاعية لاستبعاد استرواح الصدر أو ذات الرئة."
        ),
        MajorClinicalSyndromeResult(
            id = "pulmonary_embolism",
            specialty = ClinicalSpecialty.RESPIRATORY,
            canonicalTitleEn = "Acute Pulmonary Embolism (PE)",
            canonicalTitleAr = "الانصمام الرئوي الحاد (Pulmonary Embolism)",
            primaryConcept = "Acute Pulmonary Embolism & Venous Thromboembolism",
            authoritativeReference = "Harrison's 21st Ed, Chapter 273; ESC Guidelines on Pulmonary Embolism 2024; CHEST.",
            defaultGuidelines = listOf("ESC", "CHEST", "AHA"),
            immediateRegimenEn = "• Immediate Anticoagulation: Therapeutic Unfractionated Heparin (80 units/kg bolus then 18 units/kg/hr) or Low Molecular Weight Heparin (Enoxaparin 1 mg/kg SC q12h).\n• For High-Risk / Massive PE (with shock/hypotension SBP < 90): Systemic Thrombolysis (Alteplase / rtPA 100 mg IV over 2 hours) stat.\n• Supplemental oxygen targeting SpO2 > 90%; cautious fluid challenge (max 500 mL) to avoid RV overdistension.",
            immediateRegimenAr = "• بدء التمييع الفوري: هيبارين غير مجزأ وريدي أو إنوكسابارين 1 mg/kg مرتين يومياً.\n• في الانصمام عالي الخطورة / المصحوب بصدمة وهبوط ضغط: إعطاء حالّات الخثرة جهازياً (Alteplase / rtPA 100 mg IV خلال ساعتين) فوراً.\n• أكسجين للمحافظة على SpO2 > 90%؛ وسوائل وريدية تحفظية جداً (أقل من 500 مل) لمنع تمدد البطين الأيمن.",
            contraindicationsEn = "• Full-dose thrombolysis CONTRAINDICATED in active bleeding, recent intracranial hemorrhage, or major CNS surgery within 2 months (consider catheter-directed thrombectomy).\n• DOACs (Apixaban/Rivaroxaban) CONTRAINDICATED acutely in hemodynamic instability or CrCl < 15–30 mL/min.",
            contraindicationsAr = "• حالّات الخثرة بجرعة كاملة ممنوعة عند وجود نزف فعال أو نزف دماغي حديث أو جراحة عصبية حديثة.\n• مضادات التخثر الفموية المباشرة DOACs ممنوعة في حال عدم الاستقرار الهيموديناميكي أو القصور الكلوي الشديد.",
            timeCriticalInterventionsEn = "• Emergent CT Pulmonary Angiography (CTPA) if stable.\n• Emergency Bedside Echocardiogram if unstable: RV strain, McConnell sign, RV/LV ratio > 1.0 confirms massive PE.\n• Catheter-directed embolectomy or surgical pulmonary embolectomy if thrombolysis fails or is contraindicated.",
            timeCriticalInterventionsAr = "• تصوير الشرايين الرئوية المقطعي (CTPA) فوراً عند استقرار الضغط.\n• إيكو قلب عاجل بجانب السرير عند عدم الاستقرار (علامات إجهاد البطين الأيمن McConnell sign).\n• استئصال الخثرة بالقثطرة أو الجراحة عند تعذر أو فشل حالّات الخثرة.",
            confirmatoryWorkupEn = "• D-dimer assay (high negative predictive value in low/intermediate risk).\n• Cardiac Troponin & BNP/NT-proBNP for risk stratification.\n• Lower extremity venous compression ultrasound for DVT source.",
            confirmatoryWorkupAr = "• فحص D-dimer، التروبونين، وBNP لتحديد درجة الخطورة.\n• إيكو دوبلر لأوردة الطرفين السفليين لتحري مصدر الخثرة DVT."
        ),
        // 3. Infectious / Sepsis
        MajorClinicalSyndromeResult(
            id = "sepsis_septic_shock",
            specialty = ClinicalSpecialty.INFECTIOUS_SEPSIS,
            canonicalTitleEn = "Sepsis & Septic Shock (Hour-1 Bundle)",
            canonicalTitleAr = "الإنتان والصدمة الإنتانية (حزمة الساعة الأولى)",
            primaryConcept = "Sepsis-3 & Septic Shock",
            authoritativeReference = "Harrison's 21st Ed, Chapter 297; Surviving Sepsis Campaign Guidelines 2021–2024; SCCM / ESICM.",
            defaultGuidelines = listOf("Surviving Sepsis Campaign", "SCCM", "ESICM", "Harrison Ch. 297"),
            immediateRegimenEn = "• SSC Hour-1 Bundle:\n  1. Draw 2 sets of blood cultures (and source cultures) before antimicrobials.\n  2. Measure serum lactate; remeasure within 2–4 hours if initial lactate > 2 mmol/L.\n  3. Administer broad-spectrum empiric IV antimicrobials within the first hour.\n  4. Rapid infusion of 30 mL/kg balanced crystalloids (Plasma-Lyte / Lactated Ringer's) for hypotension or lactate >= 4 mmol/L.\n  5. Start vasopressors during or after resuscitation if MAP remains < 65 mmHg: Norepinephrine first-line (0.05–0.5 mcg/kg/min).\n  6. Add Vasopressin 0.03 units/min as second-line vasopressor.",
            immediateRegimenAr = "• حزمة الساعة الأولى للإنتان (SSC Hour-1 Bundle):\n  1. سحب مجموعتين من مزارع الدم ومزرعة موضع العدوى قبل المضادات الحيوية.\n  2. قياس لاكتات الدم فوراً وإعادة القياس خلال 2–4 ساعات.\n  3. إعطاء مضاد حيوي وريدي واسع الطيف خلال الساعة الذهبية الأولى.\n  4. تسريب 30 mL/kg سوائل بلورية متوازنة لهبوط الضغط أو لاكتات >= 4 mmol/L.\n  5. بدء رافعات الضغط فوراً عند بقاء MAP < 65 mmHg: نورإبينفرين خط أول.\n  6. إضافة فازوبريسين (0.03 units/min) كخط ثانٍ مع هيدروكورتيزون للصدمة المعندة.",
            contraindicationsEn = "• Hydroxyethyl starches (HES) and gelatins strictly CONTRAINDICATED (cause acute kidney injury and mortality).\n• High-dose routine corticosteroid boluses without refractory shock contraindicated.\n• Excessive fluid overload beyond dynamic responsiveness harmful.",
            contraindicationsAr = "• السوائل الغروانية الصنعية (النشويات HES والجيلاتين) ممنوعة تماماً لسميتها الكلوية.\n• الكورتيزون بجرعات عالية غير موصى به روتينياً دون صدمة معندة.\n• فرط السوائل العشوائي بعد امتلاء الأوعية يفاقم فشل الأعضاء.",
            timeCriticalInterventionsEn = "• Emergent source control within 6–12 hours (abscess drainage, debridement, infected catheter removal).\n• Arterial line placement for continuous blood pressure monitoring.",
            timeCriticalInterventionsAr = "• السيطرة على بؤرة العدوى (Source Control) خلال 6-12 ساعة (نزح الخراج، تنضير الأنسجة، إزالة القثاطر الإنتانية).\n• وضع خط شرياني للمراقبة الدقيقة لضغط الدم.",
            confirmatoryWorkupEn = "• Serial blood cultures, procalcitonin (PCT), CBC with differential, complete metabolic panel, arterial blood gas, and source imaging.",
            confirmatoryWorkupAr = "• مزارع الدم التسلسلية، البروكالسيتونين PCT، صورة الدم، وظائف الكبد والكلى، والتصوير الشعاعي لبؤرة الإنتان."
        ),
        MajorClinicalSyndromeResult(
            id = "cns_infection_meningitis",
            specialty = ClinicalSpecialty.INFECTIOUS_SEPSIS,
            canonicalTitleEn = "Acute Bacterial Meningitis & Encephalitis",
            canonicalTitleAr = "التهاب السحايا البكتيري الحاد والتهاب الدماغ",
            primaryConcept = "Acute Bacterial Meningitis & Central Nervous System Infections",
            authoritativeReference = "Harrison's 21st Ed, Chapter 133; IDSA / ESCMID Practice Guidelines; Mandell 10th Ed.",
            defaultGuidelines = listOf("IDSA", "ESCMID", "Harrison Ch. 133"),
            immediateRegimenEn = "• Empiric Antimicrobials STAT: Ceftriaxone 2 g IV q12h (or Cefotaxime 2 g q4h) + Vancomycin 15–20 mg/kg IV q8–12h (target trough 15–20).\n• Add Ampicillin 2 g IV q4h if age > 50, immunocompromised, or pregnant (covers Listeria monocytogenes).\n• Dexamethasone 10 mg IV administered with or 15–20 minutes BEFORE the first antimicrobial dose (continues 10 mg q6h for 4 days in pneumococcal meningitis).\n• Add Acyclovir 10 mg/kg IV q8h if encephalitis / viral features suspected.",
            immediateRegimenAr = "• مضادات حيوية إسعافية فورية: سيفترياكسون 2 غرام وريدياً كل 12 ساعة + فانكومايسين 15-20 mg/kg وريدياً.\n• إضافة أمبيسيلين 2 غرام وريدياً كل 4 ساعات لمن هم فوق 50 سنة أو مضعفي المناعة لتغطية الليستيريا.\n• ديكساميثازون 10 ملغ وريدياً قبل أو مع أول جرعة مضاد حيوي (ويستمر 4 أيام للالتهاب الرئوي السحائي).\n• إضافة أسيكلوفير 10 mg/kg وريدياً كل 8 ساعات عند الشك بالتهاب الدماغ الحلئي HSV.",
            contraindicationsEn = "• Do NOT delay antibiotics for lumbar puncture or CT scan; if CT needed, give antibiotics + dexamethasone first.\n• Lumbar puncture CONTRAINDICATED in signs of herniation/raised ICP, focal neurological deficit, or severe coagulopathy prior to CT.",
            contraindicationsAr = "• ممنوع تأخير المضاد الحيوي بانتظار البزل القطني أو التصوير الطبقي؛ ابدأ العلاج والديكساميثازون فوراً.\n• البزل القطني ممنوع بوجود علامات انفتاق دماغي أو عجز عصبي بؤري أو وذمة حليمة العصب البصري قبل التصوير الطبقي.",
            timeCriticalInterventionsEn = "• Diagnostic Lumbar Puncture (CSF analysis: opening pressure, Gram stain, cell count with differential, protein, glucose, and PCR/culture).\n• Non-contrast Head CT prior to LP if altered GCS, focal deficit, new seizures, or papilledema.",
            timeCriticalInterventionsAr = "• إجراء بزل قطني تشخيصي (فحص سائل الدماغ الشوكي CSF: الضغط، صبغة غرام، التعداد، البروتين، السكر، والمزرعة وPCR).\n• تصوير طبقي للدماغ قبل البزل إن وُجد اختلاج أو هبوط وعي أو عجز عصبي بؤري.",
            confirmatoryWorkupEn = "• CSF-to-serum glucose ratio (< 0.4 characteristic of bacterial).\n• Multiplex CSF BioFire PCR panel for viral and bacterial pathogens.\n• Blood cultures x 2 prior to antimicrobials.",
            confirmatoryWorkupAr = "• نسبة سكر السائل الدماغي إلى سكر المصل (< 0.4 مؤشر بكتيري).\n• فحص PCR المتعدد لـ CSF لمستضدات البكتيريا والفيروسات.\n• مزارع دم متكررة."
        ),
        // 4. Neurology
        MajorClinicalSyndromeResult(
            id = "acute_stroke",
            specialty = ClinicalSpecialty.NEUROLOGY,
            canonicalTitleEn = "Acute Ischemic Stroke & Intracranial Hemorrhage",
            canonicalTitleAr = "السكتة الدماغية الإقفارية والنزف داخل القحف",
            primaryConcept = "Acute Stroke / Cerebrovascular Accident",
            authoritativeReference = "Harrison's 21st Ed, Chapter 423; AHA/ASA Stroke Guidelines 2023–2025; Neurocritical Care Society.",
            defaultGuidelines = listOf("AHA/ASA", "ESO", "Harrison Ch. 423"),
            immediateRegimenEn = "• Stroke Code Protocol:\n  1. Fingerstick blood glucose STAT (correct hypoglycemia < 60 mg/dL immediately).\n  2. For Ischemic Stroke within <= 4.5 hours from Last Known Well (LKW): IV Thrombolysis (Tenecteplase 0.25 mg/kg max 25 mg or Alteplase 0.9 mg/kg max 90 mg) if no contraindications.\n  3. Blood Pressure Management: Maintain SBP < 185/110 mmHg prior to thrombolysis (IV Labetalol or Nicardipine); maintain SBP < 180/105 mmHg for 24h post-thrombolysis.\n  4. For Large Vessel Occlusion (LVO): Endovascular Thrombectomy (EVT) within <= 24 hours.\n  5. For Intracranial Hemorrhage (ICH): Emergent SBP lowering to 140 mmHg within 1 hour + urgent anticoagulation reversal (4-factor PCC for warfarin/DOACs).",
            immediateRegimenAr = "• مسار الطوارئ للسكتة الدماغية:\n  1. فحص سكر الدم الفوري (علاج هبوط السكر دون 60 mg/dL فوراً).\n  2. للسكتة الإقفارية خلال <= 4.5 ساعة من بدء الأعراض: حالّات الخثرة وريدياً (Tenecteplase أو Alteplase) عند انعدام الموانع.\n  3. ضبط الضغط: خفض الضغط دون 185/110 مم زئبق قبل حالّ الخثرة والمحافظة عليه دون 180/105 بعدها.\n  4. استئصال الخثرة بالقسطرة الميكانيكية (EVT) لانسداد الأوعية الكبيرة خلال حتى 24 ساعة.\n  5. في النزف الدماغي (ICH): خفض الضغط الانقباضي السريع إلى 140 مم زئبق فوراً مع عكس مضادات التخثر (PCC/Andexanet).",
            contraindicationsEn = "• IV Thrombolysis CONTRAINDICATED in active bleeding, SBP > 185 despite treatment, platelets < 100k, INR > 1.7, direct thrombin/Xa inhibitor use < 48h, or prior ICH.\n• Aspirin and antithrombotics CONTRAINDICATED during the first 24 hours post-thrombolysis.",
            contraindicationsAr = "• حالّات الخثرة ممنوعة تماماً عند وجود نزف أو ضغط > 185 غير مستجيب أو صفائح < 100 ألف أو INR > 1.7 أو سوابق نزف دماغي.\n• الأسبرين ومضادات التخثر ممنوعة خلال أول 24 ساعة بعد إعطاء حالّ الخثرة.",
            timeCriticalInterventionsEn = "• Non-contrast Head CT / CTA within <= 20 minutes from arrival (Door-to-CT).\n• Door-to-Needle thrombolytic administration <= 45 minutes.",
            timeCriticalInterventionsAr = "• تصوير الدماغ الطبقي غير المتباين (Non-contrast CT) خلال <= 20 دقيقة من الوصول.\n• إعطاء حالّ الخثرة خلال <= 45 دقيقة (Door-to-Needle).",
            confirmatoryWorkupEn = "• Baseline NIHSS neurological scoring.\n• CT Angiography (head & neck) / CT Perfusion (CTP).\n• Coagulation panel (PT/INR/aPTT), CBC, troponin, and continuous telemetry.",
            confirmatoryWorkupAr = "• تقييم مقياس NIHSS العصبي.\n• تصوير الأوعية والتروية الدماغية المقطعي (CTA / CTP).\n• فحص التخثر، صورة الدم، والتروبونين، ومراقبة النظم القلبي."
        ),
        // 5. Renal / Fluids
        MajorClinicalSyndromeResult(
            id = "aki_hyperkalemia",
            specialty = ClinicalSpecialty.RENAL_FLUIDS,
            canonicalTitleEn = "Acute Kidney Injury & Severe Hyperkalemia",
            canonicalTitleAr = "القصور الكلوي الحاد وفرط البوتاسيوم المهدد للحياة",
            primaryConcept = "Acute Kidney Injury (KDIGO) & Severe Hyperkalemia",
            authoritativeReference = "Harrison's 21st Ed, Chapters 304 & 306; KDIGO Clinical Practice Guidelines; Renal Association.",
            defaultGuidelines = listOf("KDIGO", "ASN", "Harrison Ch. 304"),
            immediateRegimenEn = "• Severe Hyperkalemia (K+ >= 6.0 mEq/L or ECG changes):\n  1. Membrane Stabilization: IV Calcium Gluconate 10% 10–20 mL (or Calcium Chloride in cardiac arrest) over 2–5 min stat.\n  2. Intracellular Shifting: Regular Insulin 10 units IV + Dextrose 50% 50 mL (25 g) over 5 min (repeat q2h as needed) + Inhaled Salbutamol 10–20 mg nebulized.\n  3. Potassium Elimination: IV Loop Diuretics (Furosemide 40–80 mg) if volume overloaded, or Potassium binders (Patiromer / Sodium Zirconium Cyclosilicate), or Emergent Hemodialysis.\n• For AKI: Discontinue ALL nephrotoxins (NSAIDs, ACEi/ARBs, Aminoglycosides), adjust medications to CrCl, and optimize volume status.",
            immediateRegimenAr = "• بروتوكول فرط البوتاسيوم المهدد للحياة (K+ >= 6.0 أو تغيرات تخطيطية):\n  1. حماية غشاء العضلة القلبية: غلوكونات الكالسيوم 10% (10-20 مل وريدياً) خلال 2-5 دقائق فوراً.\n  2. إدخال البوتاسيوم للخلايا: 10 وحدات إنسولين نظامي وريدي مع 50 مل ديكستروز 50% + رذاذ سالبيوتامول 10-20 ملغ.\n  3. طرح البوتاسيوم: مدرات العروة (Furosemide) أو راتنجات ربط البوتاسيوم أو الديال الدموي الإسعافي.\n• لإصابة الكلى الحادة AKI: إيقاف جميع الأدوية السامة للكلية (NSAIDs, ACEi/ARBs) فوراً وضبط جرعات الأدوية حسب CrCl.",
            contraindicationsEn = "• Potassium-sparing diuretics (Spironolactone), ACEi, ARBs, and NSAIDs STRICTLY CONTRAINDICATED in acute hyperkalemia/AKI.\n• IV fluids containing potassium (e.g., Lactated Ringer's) avoided in severe hyperkalemia.\n• Rapid boluses of potassium binders do not provide acute cardioprotection.",
            contraindicationsAr = "• الأدوية الحافظة للبوتاسيوم (Spironolactone) ومثبطات ACEi وARBs ومسكنات NSAIDs ممنوعة تماماً.\n• المحاليل الحاوية على البوتاسيوم مثل رينغر لاكتات ممنوعة في فرط البوتاسيوم الشديد.\n• مساحيق البوتاسيوم المعوية لا تحمي القلب إسعافياً وتحتاج لساعات لتعمل.",
            timeCriticalInterventionsEn = "• Emergent 12-lead ECG immediately (tall peaked T waves, PR prolongation, widened QRS, sine wave rhythm).\n• Emergent Nephrology consultation for Hemodialysis indications (AEIOU: Acidosis pH < 7.15, Electrolytes K+ > 6.5, Ingestion/Toxins, Overload refractory, Uremic pericarditis/encephalopathy).",
            timeCriticalInterventionsAr = "• تخطيط قلب 12 مسرى فوري (موجات T مدببة، تطاول PR، عراضة QRS، وموجة جيبية).\n• استدعاء إسعافي للغسيل الكلوي عند تحقق معايير AEIOU (حماض معند، فرط بوتاسيوم معند، فرط سوائل معند، أو اعتلال دماغي يوريمي).",
            confirmatoryWorkupEn = "• Serial serum potassium and basic metabolic panel (q1–2h until stable).\n• Urine output monitoring via Foley catheter (hourly cc/kg/hr).\n• Renal ultrasound to exclude obstructive uropathy / hydronephrosis.",
            confirmatoryWorkupAr = "• متابعة البوتاسيوم والشوارد كل 1-2 ساعة.\n• قثطرة بولية لمراقبة نتاج البول بالساعة.\n• إيكو كلى ومثانة لنفي الانسداد البولي."
        ),
        // 6. GI / Hepatology
        MajorClinicalSyndromeResult(
            id = "liver_failure_cirrhosis",
            specialty = ClinicalSpecialty.GI_HEPATOLOGY,
            canonicalTitleEn = "Decompensated Cirrhosis, SBP & Acute Liver Failure",
            canonicalTitleAr = "تليف الكبد اللا معاوض والتهاب الصفاق والفشل الكبدي",
            primaryConcept = "Decompensated Cirrhosis / Acute-on-Chronic Liver Failure / SBP",
            authoritativeReference = "Harrison's 21st Ed, Chapters 337 & 338; EASL / AASLD Guidelines 2023–2024.",
            defaultGuidelines = listOf("EASL", "AASLD", "Harrison Ch. 337"),
            immediateRegimenEn = "• For Spontaneous Bacterial Peritonitis (SBP): Diagnostic paracentesis STAT (PMN >= 250 cells/mm³ confirms) -> Ceftriaxone 2 g IV q24h + IV Albumin 20% (1.5 g/kg Day 1, then 1 g/kg Day 3) to prevent Hepatorenal Syndrome (HRS).\n• For Acute Variceal Bleeding: Vasoactive infusion (Terlipressin 2 mg IV q4h or Octreotide 50 mcg bolus then 50 mcg/hr) + Ceftriaxone 1 g IV daily + Urgent endoscopy (EGD) within 12 hours.\n• For Hepatic Encephalopathy: Lactulose (20–30 g PO/NG q1–2h titrated to 2–3 soft bowel movements/day) + Rifaximin 550 mg BID; correct precipitants.",
            immediateRegimenAr = "• لالتهاب الصفاق البكتيري العفوي (SBP): بزل تشخيصي فوري (تعداد العدلات PMN >= 250 خلية/مم³) -> سيفترياكسون 2 غرام وريدياً + ألبومين بشري 20% (1.5 g/kg باليوم الأول و1 g/kg باليوم الثالث) للوقاية من القصور الكبدي الكلوي HRS.\n• لنزف دوالي المريء الحاد: مضيق الأوعية الحشوية (Terlipressin أو Octreotide) + سيفترياكسون وريدي + تنظير هضمي عاجل خلال 12 ساعة لربط الدوالي.\n• للاعتلال الدماغي الكبدي: لاكتولوز (Lactulose) لهدف 2-3 تبرزات رخوة يومياً + ريفاكسيمين 550 ملغ مرتين يومياً ومعالجة المحرض.",
            contraindicationsEn = "• NSAIDs, sedatives, and aminoglycosides STRICTLY CONTRAINDICATED in decompensated cirrhosis.\n• Transjugular intrahepatic portosystemic shunt (TIPS) contraindicated in severe heart failure or severe hepatic encephalopathy.",
            contraindicationsAr = "• مسكنات NSAIDs والمهدئات والأمينوغليكوزيدات ممنوعة منعاً باتاً لمرضى التليف الكبدي.\n• قثطرة TIPS ممنوعة في قصور القلب الشديد أو الاعتلال الدماغي المتقدم.",
            timeCriticalInterventionsEn = "• Diagnostic paracentesis within <= 6 hours of hospital admission for any cirrhotic with ascites.\n• Endotracheal intubation for airway protection if GCS <= 8 or active massive hematemesis.",
            timeCriticalInterventionsAr = "• بزل الاستسقاء التشخيصي خلال <= 6 ساعات من الدخول لأي مريض تليف مع استسقاء.\n• تنبيب رغامي لحماية مجرى التنفس عند هبوط GCS <= 8 أو القيء الدموي الغزير.",
            confirmatoryWorkupEn = "• Ascitic fluid analysis: cell count with differential, albumin (calculate SAAG >= 1.1), total protein, and bedside blood-culture bottle inoculation.\n• Hepatic panel, INR/PT, CBC with platelets, MELD-Na / Child-Pugh calculation.",
            confirmatoryWorkupAr = "• تحليل سائل الاستسقاء (تعداد الخلايا، ألبومين SAAG، بروتين، وزرع في قوارير دم بجانب السرير).\n• وظائف الكبد والصفائح وINR ومؤشر MELD-Na."
        ),
        // 7. Endocrine / Metabolic
        MajorClinicalSyndromeResult(
            id = "dka_hhs",
            specialty = ClinicalSpecialty.ENDOCRINE_METABOLIC,
            canonicalTitleEn = "Diabetic Ketoacidosis (DKA) & Hyperosmolar State (HHS)",
            canonicalTitleAr = "الحماض الكيتوني السكري (DKA) والمتلازمة مفرطة الأسمولية (HHS)",
            primaryConcept = "Diabetic Ketoacidosis (DKA) / HHS",
            authoritativeReference = "Harrison's 21st Ed, Chapter 397; ADA Diabetes Care Guidelines 2024–2026; Joint British Diabetes Societies.",
            defaultGuidelines = listOf("ADA", "Endocrine Society", "Harrison Ch. 397"),
            immediateRegimenEn = "• Step 1: Fluid Resuscitation: 0.9% Normal Saline or Balanced Crystalloids 1000–1500 mL in the first hour (15–20 mL/kg/hr).\n• Step 2: Potassium Verification: If K+ < 3.3 mEq/L, DELAY insulin and give IV potassium replacement (20–40 mEq/hr) until K+ > 3.3.\n• Step 3: Regular Insulin Infusion: 0.1 units/kg/hr IV continuous infusion (or 0.14 units/kg/hr without bolus).\n• Step 4: Add Dextrose: Once blood glucose reaches 200–250 mg/dL in DKA (or 300 mg/dL in HHS), switch to 5% Dextrose with 0.45% Saline while continuing insulin until the Anion Gap closes (<= 12 mEq/L) and ketones clear.",
            immediateRegimenAr = "• الخطوة 1: إنعاش السوائل: 1000-1500 مل سالين 0.9% أو سوائل متوازنة في الساعة الأولى.\n• الخطوة 2: التحقق الصارم من البوتاسيوم: إذا كان البوتاسيوم < 3.3 mEq/L، يُمنع إعطاء الإنسولين ويُعوّض البوتاسيوم وريدياً حتى يتجاوز 3.3 تجنباً للسكتة القلبية.\n• الخطوة 3: تسريب الإنسولين المنتظم: 0.1 وحدة/كغ/ساعة وريدياً باستمرار.\n• الخطوة 4: إضافة محلول السكر: فور هبوط السكر إلى 200-250 mg/dL، يُضاف Dextrose 5% مع السوائل ويُستمر تسريب الإنسولين حتى انغلاق الفجوة الأنيونية (Anion Gap <= 12).",
            contraindicationsEn = "• NEVER start insulin if potassium < 3.3 mEq/L (drives fatal cardiac arrest).\n• Do NOT stop insulin infusion when glucose drops; add Dextrose to prevent ketoacidosis rebound while closing the anion gap.\n• Routine sodium bicarbonate boluses CONTRAINDICATED unless arterial pH < 6.9.",
            contraindicationsAr = "• ممنوع منعاً باتاً بدء الإنسولين إذا كان البوتاسيوم < 3.3 mEq/L لتجنب اضطراب النظم القاتل.\n• ممنوع إيقاف تسريب الإنسولين عند هبوط السكر؛ بل يُضاف الديكستروز لمواصلة إغلاق الفجوة الكيتونية.\n• بيكربونات الصوديوم الروتينية ممنوعة إلا إذا انخفض pH دون 6.9.",
            timeCriticalInterventionsEn = "• Hourly point-of-care blood glucose monitoring.\n• Basic metabolic panel (electrolytes, anion gap, venous pH) q2–4h until anion gap closed and patient tolerates oral intake.",
            timeCriticalInterventionsAr = "• قياس سكر الدم بالساعة.\n• فحص الشوارد والفجوة الأنيونية وpH كل 2-4 ساعات حتى زوال الحماض الكيتوني.",
            confirmatoryWorkupEn = "• Serum beta-hydroxybutyrate (quantitative blood ketones).\n• Venous / Arterial Blood Gas (pH, bicarbonate).\n• Plasma osmolality, urine ketones, and infectious workup (CXR, urine/blood cultures) to identify triggering cause.",
            confirmatoryWorkupAr = "• فحص بيتا-هيدروكسي بوتيرات (كيتونات الدم الكمية).\n• غازات الدم (pH والبيكربونات والفجوة الأنيونية).\n• أسمولية البلازما، كيتونات البول، وتحري محرض الإنتان (صورة صدر ومزارع)."
        )
    )

    /**
     * Resolves text or complaints across any of the 7 major clinical categories
     * using exact terms, aliases, light stemming, and bounded Levenshtein typo-tolerance.
     */
    fun resolveMajorClinicalSyndrome(rawText: String): MajorClinicalSyndromeResult? {
        val clean = rawText.trim()
        if (clean.isBlank()) return null
        val norm = normalizeClinicalText(clean).lowercase()

        // 1. Check ACS / Myocardial Infarction first
        if (isAcsOrMyocardialInfarction(norm)) {
            return UNIVERSAL_SYNDROME_REGISTRY.first { it.id == "acs_stemi" }
        }

        // 2. Exact or substring matching on registry concepts
        for (syndrome in UNIVERSAL_SYNDROME_REGISTRY) {
            val titleNorm = normalizeClinicalText(syndrome.canonicalTitleEn).lowercase()
            val arNorm = normalizeClinicalText(syndrome.canonicalTitleAr).lowercase()
            val conceptNorm = normalizeClinicalText(syndrome.primaryConcept).lowercase()
            if (norm.contains(titleNorm) || norm.contains(arNorm) || norm.contains(conceptNorm)) {
                return syndrome
            }
        }

        // 3. Keyword and typo-tolerant search
        val tokens = tokenizeNormalized(norm, includeLightStems = false)
        for (syndrome in UNIVERSAL_SYNDROME_REGISTRY) {
            val keywords = when (syndrome.id) {
                "acs_stemi" -> CARDIAC_ACS_ALIAS_KEYWORDS
                "heart_failure_shock" -> listOf("heart failure", "pulmonary edema", "cardiogenic", "chf", "bnp", "فشل قلب", "قصور قلب", "وذمة رئوية")
                "hypertensive_crisis" -> listOf("hypertensive", "hypertension", "aortic dissection", "dissection", "ضغط خبيث", "تسلخ", "فرط ضغط")
                "ards" -> listOf("ards", "acute respiratory distress", "hypoxemic", "berlin", "ضائقة تنفسية", "ارتشاحات")
                "asthma_copd_bronchospasm" -> listOf("asthma", "copd", "bronchospasm", "wheezing", "hypercapnic", "emphysema", "ربو", "انسداد رئوي", "أزيز")
                "pulmonary_embolism" -> listOf("pulmonary embolism", "embolism", "pe", "dvt", "انصمام", "جلطة رئوية")
                "sepsis_septic_shock" -> listOf("sepsis", "septic", "shock", "bacteremia", "إنتان", "صدمة إنتانية", "انتان")
                "cns_infection_meningitis" -> listOf("meningitis", "encephalitis", "nuchal", "سحايا", "التهاب سحايا", "صلابة نقرة")
                "acute_stroke" -> listOf("stroke", "ischemic stroke", "hemiplegia", "infarct", "aphasia", "سكتة", "فالج", "جلطة دماغية")
                "aki_hyperkalemia" -> listOf("aki", "kidney injury", "renal failure", "hyperkalemia", "potassium", "قصور كلوي", "أذية كلوية", "فرط بوتاسيوم")
                "liver_failure_cirrhosis" -> listOf("cirrhosis", "ascites", "sbp", "liver failure", "liver disease", "hepatic", "jaundice", "liver", "تليف", "استسقاء", "كبد", "يرقان", "اعتلال كبدي")
                "dka_hhs" -> listOf("dka", "ketoacidosis", "hhs", "hyperosmolar", "حماض كيتوني", "سكري", "كيتونات")
                else -> emptyList()
            }

            for (kw in keywords) {
                val normKw = normalizeClinicalText(kw).lowercase()
                if (normKw.contains(" ")) {
                    if (norm.contains(normKw)) return syndrome
                } else {
                    if (tokens.any { it == normKw }) return syndrome
                    if (normKw.length >= 4 && tokens.any { tok ->
                            tok.length >= 4 && isTypoTolerantMatch(tok, normKw, maxEdits = 2)
                        }
                    ) {
                        return syndrome
                    }
                }
            }
        }

        return null
    }

    /**
     * Medical Alias Resolver:
     * Resolves typographical errors, phonetically degraded terms, or clinical synonyms
     * (e.g. "maycardi", "myocardi", "infraction", "infarction", "stemi", "nstemi", "mi", "chest pain", "angina")
     * immediately to the authoritative unified clinical concept:
     * "Acute Coronary Syndrome (ACS) / ST-Elevation Myocardial Infarction (STEMI)"
     */
    fun normalizeMedicalAliases(rawText: String): String {
        val clean = rawText.trim()
        if (clean.isBlank()) return ""
        if (isAcsOrMyocardialInfarction(clean)) {
            return UNIFIED_ACS_STEMI_CONCEPT
        }
        return clean
    }

    /**
     * Checks whether [text] contains any ACS / Myocardial Infarction aliases or typos
     * ("maycardi", "myocardi", "infraction", "infarction", "stemi", "nstemi", "mi", "chest pain", "angina", etc.)
     */
    fun isAcsOrMyocardialInfarction(text: String): Boolean {
        if (text.isBlank()) return false
        val normalized = normalizeClinicalText(text).lowercase()
        if (normalized.contains("acute coronary syndrome") ||
            normalized.contains("myocardial infarction") ||
            normalized.contains("st-elevation") ||
            normalized.contains("st elevation")
        ) {
            return true
        }

        val rawTokens = normalized.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
        for (kw in CARDIAC_ACS_ALIAS_KEYWORDS) {
            val normKw = normalizeClinicalText(kw).lowercase()
            if (normKw == "mi") {
                if (rawTokens.any { it == "mi" }) return true
            } else if (normKw.contains(" ")) {
                if (normalized.contains(normKw)) return true
            } else {
                if (rawTokens.any { it == normKw }) return true
                if (normKw.length >= 4 && rawTokens.any { tok ->
                        tok.length >= 4 && isTypoTolerantMatch(tok, normKw, maxEdits = 2)
                    }
                ) {
                    return true
                }
            }
        }
        return false
    }
}

/**
 * Pure Kotlin in-memory Prefix Trie for fast medical term prefix lookup,
 * Arabic light-stemmed indexing, and Levenshtein fuzzy candidate retrieval.
 */
class MedicalPrefixTrie {

    private class TrieNode {
        val children = HashMap<Char, TrieNode>(4)
        var isTerminal: Boolean = false
        val canonicalTerms = LinkedHashSet<String>(2)
        val payloadIds = LinkedHashSet<String>(2)
    }

    private val root = TrieNode()
    private val indexedVocabulary = LinkedHashMap<String, MutableSet<String>>()

    /**
     * Inserts [term] (and its Arabic light-stemmed tokens) into the Trie, associating optional [payloadId].
     */
    fun insert(term: String, payloadId: String = term) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        val normalizedFull = MedicalSearchAccelerator.normalizeClinicalText(clean)
        if (normalizedFull.isEmpty()) return

        insertNormalizedKey(normalizedFull, clean, payloadId)

        val tokens = MedicalSearchAccelerator.tokenizeNormalized(clean, includeLightStems = true)
        for (token in tokens) {
            insertNormalizedKey(token, clean, payloadId)
            indexedVocabulary.getOrPut(token) { LinkedHashSet() }.add(payloadId)
        }
    }

    private fun insertNormalizedKey(key: String, canonicalTerm: String, payloadId: String) {
        var current = root
        for (ch in key) {
            current = current.children.getOrPut(ch) { TrieNode() }
        }
        current.isTerminal = true
        current.canonicalTerms.add(canonicalTerm)
        current.payloadIds.add(payloadId)
    }

    /**
     * Returns canonical terms matching [prefix] (after Arabic/Latin normalization and light-stemming).
     */
    fun searchPrefix(prefix: String, limit: Int = 15): List<String> {
        val normPrefix = MedicalSearchAccelerator.normalizeClinicalText(prefix)
        if (normPrefix.isEmpty()) return emptyList()

        val results = LinkedHashSet<String>()
        collectFromPrefixNode(normPrefix, results, limit)
        if (results.size < limit) {
            val stemmedPrefix = MedicalSearchAccelerator.lightStemArabicToken(normPrefix)
            if (stemmedPrefix != normPrefix && stemmedPrefix.isNotEmpty()) {
                collectFromPrefixNode(stemmedPrefix, results, limit)
            }
        }
        return results.take(limit)
    }

    /**
     * Returns payload IDs matching [query] via prefix Trie lookup OR typo-tolerant Levenshtein distance <= [maxEdits].
     */
    fun searchPayloadIdsWithTypoTolerance(
        query: String,
        maxEdits: Int = 2,
        limit: Int = 100
    ): Set<String> {
        val norm = MedicalSearchAccelerator.normalizeClinicalText(query)
        if (norm.isEmpty()) return emptySet()

        val matchedIds = LinkedHashSet<String>()
        val queryTokens = MedicalSearchAccelerator.tokenizeNormalized(norm, includeLightStems = true)

        // 1. Fast prefix Trie traversal
        for (tok in queryTokens) {
            val node = findNode(tok)
            if (node != null) {
                collectPayloadIdsDfs(node, matchedIds, limit)
            }
        }

        // 2. Typo-tolerant Levenshtein scan over indexed vocabulary tokens
        for (qTok in queryTokens) {
            if (qTok.length < 4) continue
            for ((vocabToken, ids) in indexedVocabulary) {
                if (MedicalSearchAccelerator.isTypoTolerantMatch(qTok, vocabToken, maxEdits)) {
                    for (id in ids) {
                        matchedIds.add(id)
                        if (matchedIds.size >= limit) break
                    }
                }
                if (matchedIds.size >= limit) break
            }
        }

        return matchedIds
    }

    private fun collectFromPrefixNode(prefix: String, out: MutableSet<String>, limit: Int) {
        val startNode = findNode(prefix) ?: return
        val queue = ArrayDeque<TrieNode>()
        queue.add(startNode)
        while (queue.isNotEmpty() && out.size < limit) {
            val node = queue.removeFirst()
            if (node.isTerminal) {
                for (term in node.canonicalTerms) {
                    out.add(term)
                    if (out.size >= limit) return
                }
            }
            for (child in node.children.values) {
                queue.add(child)
            }
        }
    }

    private fun collectPayloadIdsDfs(node: TrieNode, out: MutableSet<String>, limit: Int) {
        if (out.size >= limit) return
        if (node.isTerminal) {
            for (id in node.payloadIds) {
                out.add(id)
                if (out.size >= limit) return
            }
        }
        for (child in node.children.values) {
            collectPayloadIdsDfs(child, out, limit)
            if (out.size >= limit) return
        }
    }

    private fun findNode(prefix: String): TrieNode? {
        var current = root
        for (ch in prefix) {
            current = current.children[ch] ?: return null
        }
        return current
    }
}
