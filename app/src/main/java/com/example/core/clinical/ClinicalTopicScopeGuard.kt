package com.example.core.clinical

import java.util.Locale

/**
 * EMERGENCY CLINICAL RESTORATION — Topic Scope Guard (pure Kotlin, zero new dependencies).
 *
 * Root cause of the "Malaria case produced a Cirrhosis / SBP protocol" defect: every local
 * fallback engine selected guidelines and formulary blocks by *token overlap* and then swallowed
 * the result with `ifEmpty { ...take(3) }`. When the tokens did not overlap (e.g. "malaria"), the
 * generic ARDS/cirrhosis filler was substituted — silently attributing a hepatology protocol to an
 * infectious disease case.
 *
 * This guard makes the leak structurally impossible:
 *  1. A topic is mapped to exactly one [ClinicalTopicProfile] (organ system / syndrome family).
 *  2. A guideline, formulary item or vault capsule is only accepted when it belongs to the SAME
 *     family, or is explicitly system-agnostic (e.g. "sepsis bundles can appear for any infection").
 *  3. When nothing matches, callers must emit the explicit "no exact protocol mapped" notice
 *     instead of borrowing another disease's protocol.
 *
 * Guard rules are bi-directional: a cirrhosis guideline can never be selected for a malaria topic,
 * and a malaria protocol can never be selected for a hepatic topic.
 */
enum class ClinicalTopicFamily {
    CARDIAC,
    RESPIRATORY,
    INFECTIOUS,
    HEPATIC_GI,
    RENAL,
    ENDOCRINE_METABOLIC,
    NEUROLOGICAL,
    HEMATOLOGIC,
    CRITICAL_GENERIC,
    /** Peri-operative and bedside nursing (Brunner & Suddarth deck). */
    NURSING,
    UNKNOWN
}

enum class TopicResolutionSource {
    /** An explicit curated concept hit (canonical disease term). */
    CANONICAL_CONCEPT,
    /** Inferred from clinical narrative tokens (fever + rigors → infectious). */
    CLINICAL_NARRATIVE,
    /** Nothing identifiable — callers must say so out loud. */
    UNRESOLVED
}

data class ClinicalTopicProfile(
    val family: ClinicalTopicFamily,
    val canonicalName: String,
    val canonicalNameAr: String,
    val source: TopicResolutionSource,
    val matchedTerms: List<String> = emptyList(),
    /** Companion families that may legitimately accompany this topic (e.g. sepsis in infection). */
    val allowedCompanionFamilies: Set<ClinicalTopicFamily> = emptySet()
) {
    val isResolved: Boolean get() = source != TopicResolutionSource.UNRESOLVED
    val displayName: String get() = canonicalName.ifBlank { "Unidentified clinical topic" }
}

object ClinicalTopicScopeGuard {

    object Notice {
        const val NO_EXACT_PROTOCOL_EN =
            "No exact protocol mapped - refer to general supportive protocol"
        const val NO_EXACT_PROTOCOL_AR =
            "لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام"
        const val OFFLINE_LOCAL_SOURCE_EN =
            "Offline approved local content (internet synchronization is currently unavailable)"
        const val OFFLINE_LOCAL_SOURCE_AR =
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)"
    }

    /** Disease/topic term → family. Multi-family terms are intentionally absent. */
    private val FAMILY_TERMS: Map<ClinicalTopicFamily, List<String>> = mapOf(
        ClinicalTopicFamily.CARDIAC to listOf(
            "myocardial infarction", "stemi", "nstemi", "acute coronary syndrome", "acs",
            "myocardial", "infarct", "heart failure", "cardiac failure", "cardiogenic",
            "pulmonary edema", "arrhythmia", "atrial fibrillation", "tachycardia", "bradycardia",
            "angina", "pericarditis", "cardiac arrest", "cardiomyopathy",
            "احتشاء", "عضلة القلب", "قصور القلب", "قلب", "وذمة رئوية", "رجفان"
        ),
        ClinicalTopicFamily.RESPIRATORY to listOf(
            "ards", "acute respiratory distress syndrome", "asthma", "copd", "bronchitis",
            "pneumothorax", "pleural effusion", "empyema", "bronchiectasis",
            // Lower-limb venous thromboembolism is curated under the respiratory deck family
            // (Davidson/Harrison VTE chapter) — mirrors LocalClinicalVault.PULMONARY_EMBOLISM.
            "deep vein thrombosis", "deep venous thrombosis", "dvt", "thrombophlebitis",
            "venous thromboembolism", "vte",
            "pulmonary embolism", "pulmonary hypertension", "respiratory failure",
            "mechanical ventilation", "hfnc", "niv", "ventilator", "weaning", "ards",
            "hypoxemia", "hypercapnia", "atelectasis", "hemoptysis", "osahs", "ild",
            "interstitial lung disease", "cystic fibrosis",
            "respiratory", "pulmonary", "تنفسي", "رئوي", "ربو", "انسداد رئوي",
            "تهوية"
        ),
        ClinicalTopicFamily.INFECTIOUS to listOf(
            "malaria", "plasmodium", "falciparum", "vivax", "dengue", "sepsis", "septic shock",
            // CAP/VAP are infectious diseases (Mandell Ch. 68-70) and own vault_mandell_pneumonia.
            // "pneumonia" intentionally lives here and NOT in RESPIRATORY to keep one owner.
            "pneumonia", "cap", "vap", "hap", "community acquired pneumonia",
            "التهاب رئوي", "ذات الرئة",
            "tuberculosis", "tb", "meningitis", "encephalitis", "endocarditis", "bacteremia",
            "septicemia", "cellulitis", "osteomyelitis", "influenza", "covid", "sars",
            "leptospirosis", "brucellosis", "typhoid", "cholera", "hiv", "hepatitis b",
            "hepatitis c", "candidiasis", "aspergillosis", "fever", "rigors", "chills", "malarial",
            "tropical", "infection", "infectious", "antimicrobial", "antibiotic",
            "الملاريا", "ملاريا", "حمى", "قشعريرة", "تعرق", "إنتان", "انتان", "السل", "سحايا",
            "عدوى", "التهاب كبدي", "ضنك"
        ),
        ClinicalTopicFamily.HEPATIC_GI to listOf(
            "cirrhosis", "liver failure", "hepatic encephalopathy", "ascites", "portal hypertension",
            "spontaneous bacterial peritonitis", "sbp", "paracentesis", "variceal", "varices",
            "hepatitis", "pancreatitis", "cholecystitis", "cholangitis", "appendicitis",
            "gastroenteritis", "colitis", "diverticulitis", "peptic ulcer", "gi bleed",
            "upper gastrointestinal bleeding", "hepatorenal", "hepatic", "تشمع", "الكبد",
            "بزل بطني", "الصفاق", "استسقاء", "التهاب البنكرياس", "التهاب المرارة"
        ),
        ClinicalTopicFamily.RENAL to listOf(
            "acute kidney injury", "aki", "renal failure", "chronic kidney disease", "ckd",
            "nephrotic", "nephritis", "pyelonephritis", "glomerulonephritis", "dialysis",
            "hemodialysis", "hyperkalemia", "renal", "kidney", "كلوي", "الفشل الكلوي", "الكلى"
        ),
        ClinicalTopicFamily.ENDOCRINE_METABOLIC to listOf(
            "diabetic ketoacidosis", "dka", "diabetes", "hypoglycemia", "hyperglycemia",
            "thyroid storm", "myxedema", "adrenal crisis", "hyperosmolar", "hss",
            "diabetic", "سكري", "حماض كيتوني", "الغدة"
        ),
        ClinicalTopicFamily.NEUROLOGICAL to listOf(
            "stroke", "ischemic stroke", "intracerebral hemorrhage", "subarachnoid", "tia",
            "seizure", "status epilepticus", "epilepsy", "migraine", "encephalopathy",
            "guillain", "myasthenia", "parkinson", "sclerosis", "neurological", "عصبي",
            "السكتة", "صرع", "تشنج"
        ),
        ClinicalTopicFamily.HEMATOLOGIC to listOf(
            "anemia", "thrombocytopenia", "dic", "disseminated intravascular coagulation",
            "hemophilia", "lymphoma", "leukemia", "neutropenia", "transfusion",
            "hemolytic", "فقر الدم", "الدم"
        )
    )

    /** Generic/critical-care guidelines are allowed to co-apply to any identified topic. */
    private val SYSTEM_AGNOSTIC_FAMILIES = setOf(ClinicalTopicFamily.CRITICAL_GENERIC)

    private val HEPATIC_MARKERS = listOf(
        "cirrhos", "sbp", "spontaneous bacterial peritonitis", "ascites", "paracentesis",
        "portal hypert", "variceal", "hepatic encephalopathy", "liver failure", "hepatorenal",
        "تشمع", "الصفاق", "استسقاء", "بزل"
    )

    private val MALARIA_MARKERS = listOf("malaria", "plasmodium", "falciparum", "vivax", "ملاريا")

    fun familyTerms(family: ClinicalTopicFamily): List<String> = FAMILY_TERMS[family].orEmpty()

    /** Direct string check used by UI safety tests and the report exporter. */
    fun textMentionsHepaticSyndrome(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return HEPATIC_MARKERS.any { low.contains(it) }
    }

    fun textMentionsMalaria(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return MALARIA_MARKERS.any { low.contains(it) }
    }

    /**
     * Resolves the clinical family of a free-text topic. [narrativeHints] lets a case analyzer pass
     * the chief complaint / vitals narrative (fever + rigors + travel) so that an unnamed case can
     * still map to the infectious family instead of falling back to an unrelated protocol.
     */
    fun resolveTopic(
        topic: String?,
        narrativeHints: String = ""
    ): ClinicalTopicProfile {
        val cleanTopic = topic?.trim().orEmpty()

        // 1. The explicit topic ALWAYS wins. A case titled "Malaria" whose history mentions
        //    thrombocytopenia must resolve to Malaria, never to Haematology: narrative hints are
        //    only consulted when the topic itself cannot be classified.
        val topicMatch = bestFamilyMatch(cleanTopic)
        if (topicMatch != null) {
            return profileFor(
                family = topicMatch.first,
                matchedTerm = topicMatch.second,
                cleanTopic = cleanTopic,
                source = TopicResolutionSource.CANONICAL_CONCEPT,
                allTerms = allMatchedTerms(cleanTopic)
            )
        }

        // 2. No topic: infer from the narrative, but only from a specific (>= 6 char) term so that
        //    "fever of unknown origin" or a single lab word cannot hijack the whole report.
        val hintMatch = bestFamilyMatch(narrativeHints, minTermLength = 6)
        if (hintMatch != null) {
            return profileFor(
                family = hintMatch.first,
                matchedTerm = hintMatch.second,
                cleanTopic = cleanTopic,
                source = TopicResolutionSource.CLINICAL_NARRATIVE,
                allTerms = allMatchedTerms(narrativeHints)
            )
        }

        return ClinicalTopicProfile(
            family = ClinicalTopicFamily.UNKNOWN,
            canonicalName = cleanTopic,
            canonicalNameAr = cleanTopic,
            source = TopicResolutionSource.UNRESOLVED,
            matchedTerms = emptyList()
        )
    }

    /** Longest matching surface term wins (most specific concept). Null when nothing matches. */
    private fun bestFamilyMatch(text: String, minTermLength: Int = 3): Pair<ClinicalTopicFamily, String>? {
        if (text.isBlank()) return null
        var bestFamily: ClinicalTopicFamily? = null
        var bestTerm = ""
        for ((family, terms) in FAMILY_TERMS) {
            for (term in terms) {
                if (term.length < minTermLength) continue
                if (!containsClinicalTerm(text, term)) continue
                if (term.length > bestTerm.length) {
                    bestTerm = term
                    bestFamily = family
                }
            }
        }
        val family = bestFamily ?: return null
        return family to bestTerm
    }

    private fun allMatchedTerms(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return FAMILY_TERMS.values.flatten()
            .filter { it.length >= 3 && containsClinicalTerm(text, it) }
            .distinct()
    }

    /**
     * Term containment with Arabic word boundaries so that short Arabic tokens (e.g. "\u0627\u0644\u062f\u0645")
     * cannot match inside unrelated words (e.g. "\u0627\u0644\u062f\u0645\u0627\u063a\u064a\u0629").
     */
    private fun containsClinicalTerm(haystack: String, term: String): Boolean {
        if (term.isEmpty()) return false
        if (!term.any { isArabicLetter(it) }) return haystack.contains(term, ignoreCase = true)
        var index = haystack.indexOf(term)
        while (index >= 0) {
            val before = if (index == 0) null else haystack[index - 1]
            val afterIndex = index + term.length
            val after = if (afterIndex >= haystack.length) null else haystack[afterIndex]
            val leftOk = before == null || !isArabicLetter(before)
            val rightOk = after == null || !isArabicLetter(after)
            if (leftOk && rightOk) return true
            index = haystack.indexOf(term, index + 1)
        }
        return false
    }

    private fun isArabicLetter(c: Char): Boolean = c in '\u0600'..'\u06FF'

    private fun profileFor(
        family: ClinicalTopicFamily,
        matchedTerm: String,
        cleanTopic: String,
        source: TopicResolutionSource,
        allTerms: List<String>
    ): ClinicalTopicProfile {
        val canonical = canonicalNameFor(family, matchedTerm)
        return ClinicalTopicProfile(
            family = family,
            canonicalName = canonical,
            canonicalNameAr = canonicalNameArFor(family, canonical),
            source = source,
            matchedTerms = (listOf(matchedTerm) + allTerms).distinct(),
            allowedCompanionFamilies = if (family == ClinicalTopicFamily.INFECTIOUS) {
                setOf(ClinicalTopicFamily.CRITICAL_GENERIC, ClinicalTopicFamily.RESPIRATORY)
            } else {
                SYSTEM_AGNOSTIC_FAMILIES
            }
        )
    }

    /**
     * The single authority used by every engine that attaches a protocol to a topic.
     * Returns null when the item belongs to an unrelated family.
     */
    fun isTextAllowedForTopic(
        profile: ClinicalTopicProfile,
        candidateText: String
    ): Boolean {
        if (candidateText.isBlank()) return false
        if (!profile.isResolved) return false

        val candidate = candidateText.lowercase(Locale.ROOT)
        val candidateFamily = familyOfText(candidate)

        // Hard block: hepatic protocol content can never be attached to a non-hepatic topic.
        if (candidateFamily == ClinicalTopicFamily.HEPATIC_GI &&
            profile.family != ClinicalTopicFamily.HEPATIC_GI
        ) {
            return false
        }
        // Hard block: malaria-specific protocol content only for infectious topics.
        if (textMentionsMalaria(candidate) && profile.family != ClinicalTopicFamily.INFECTIOUS &&
            profile.family != ClinicalTopicFamily.CRITICAL_GENERIC
        ) {
            return false
        }

        // Critical-care bundles (sepsis/shock) legitimately accompany any decompensating topic.
        if (candidateFamily == ClinicalTopicFamily.CRITICAL_GENERIC) return true
        if (profile.family == ClinicalTopicFamily.CRITICAL_GENERIC) return true
        if (candidateFamily == ClinicalTopicFamily.UNKNOWN) {
            // No recognisable family in the item: accept only if the profile's own terms appear.
            return profile.matchedTerms.any { candidate.contains(it) }
        }
        if (candidateFamily == profile.family) return true
        if (candidateFamily in SYSTEM_AGNOSTIC_FAMILIES) return true
        return candidateFamily in profile.allowedCompanionFamilies
    }

    /** Best-effort family classification of arbitrary protocol/guideline text. */
    fun familyOfText(text: String): ClinicalTopicFamily {
        if (text.isBlank()) return ClinicalTopicFamily.UNKNOWN
        return bestFamilyMatch(text)?.first ?: ClinicalTopicFamily.UNKNOWN
    }

    fun noExactProtocolNotice(isArabic: Boolean): String =
        if (isArabic) Notice.NO_EXACT_PROTOCOL_AR else Notice.NO_EXACT_PROTOCOL_EN

    fun offlineLocalContentNotice(isArabic: Boolean): String =
        if (isArabic) Notice.OFFLINE_LOCAL_SOURCE_AR else Notice.OFFLINE_LOCAL_SOURCE_EN

    private fun canonicalNameFor(family: ClinicalTopicFamily, matchedTerm: String): String {
        val normalized = matchedTerm.lowercase(Locale.ROOT)
        return when (family) {
            ClinicalTopicFamily.CARDIAC ->
                if (normalized.contains("infarct") || normalized.contains("stemi") || normalized.contains("myocard")) {
                    "Myocardial Infarction"
                } else "Cardiac Disorder"
            ClinicalTopicFamily.RESPIRATORY -> when {
                normalized.contains("ards") -> "Acute Respiratory Distress Syndrome"
                normalized.contains("asthma") -> "Asthma"
                normalized.contains("copd") -> "Chronic Obstructive Pulmonary Disease"
                normalized.contains("embol") -> "Pulmonary Embolism"
                normalized.contains("thrombo") || normalized == "dvt" ||
                    normalized.contains("deep vein") || normalized.contains("deep venous") ->
                    "Deep Vein Thrombosis"
                normalized.contains("pneumonia") -> "Pneumonia"
                else -> "Respiratory Disorder"
            }
            ClinicalTopicFamily.INFECTIOUS -> when {
                normalized.contains("malaria") || normalized.contains("plasmodium") -> "Malaria"
                normalized.contains("dengue") -> "Dengue Fever"
                normalized.contains("tubercul") || normalized == "tb" -> "Tuberculosis"
                normalized.contains("mening") -> "Meningitis"
                normalized.contains("sepsis") || normalized.contains("septic") -> "Sepsis"
                normalized.contains("pneumonia") || normalized == "cap" ||
                    normalized == "vap" || normalized == "hap" -> "Pneumonia"
                normalized.contains("endocard") -> "Infective Endocarditis"
                normalized.contains("fasciit") -> "Necrotizing Fasciitis"
                normalized.contains("difficile") || normalized.contains("clostridioides") -> "C. difficile Colitis"
                normalized.contains("neutropen") -> "Febrile Neutropenia"
                else -> "Infectious Disease"
            }
            ClinicalTopicFamily.HEPATIC_GI -> when {
                normalized.contains("cirrhos") -> "Cirrhosis"
                normalized.contains("ascites") -> "Ascites"
                normalized.contains("peritonitis") || normalized == "sbp" -> "Spontaneous Bacterial Peritonitis"
                normalized.contains("pancreat") -> "Acute Pancreatitis"
                normalized.contains("pylori") || normalized.contains("ulcer") -> "H. pylori Peptic Ulcer Disease"
                else -> "Hepatic & Gastrointestinal Disorder"
            }
            ClinicalTopicFamily.RENAL -> "Acute Kidney Injury"
            ClinicalTopicFamily.ENDOCRINE_METABOLIC -> "Diabetic Ketoacidosis"
            ClinicalTopicFamily.NEUROLOGICAL -> "Stroke"
            ClinicalTopicFamily.HEMATOLOGIC -> "Hematologic Disorder"
            ClinicalTopicFamily.CRITICAL_GENERIC -> "Critical Illness"
            ClinicalTopicFamily.NURSING -> "Bedside Nursing Care"
            ClinicalTopicFamily.UNKNOWN -> matchedTerm.replaceFirstChar { it.uppercaseChar() }
        }
    }

    private fun canonicalNameArFor(family: ClinicalTopicFamily, canonical: String): String = when (canonical) {
        "Myocardial Infarction" -> "احتشاء عضلة القلب"
        "Acute Respiratory Distress Syndrome" -> "متلازمة الضائقة التنفسية الحادة"
        "Asthma" -> "الربو"
        "Chronic Obstructive Pulmonary Disease" -> "داء الانسداد الرئوي المزمن"
        "Pulmonary Embolism" -> "الانصمام الرئوي"
        "Pneumonia" -> "الالتهاب الرئوي"
        "Malaria" -> "الملاريا"
        "Dengue Fever" -> "حمى الضنك"
        "Tuberculosis" -> "السل"
        "Meningitis" -> "التهاب السحايا"
        "Sepsis" -> "الإنتان"
        "Cirrhosis" -> "تشمع الكبد"
        "Ascites" -> "الاستسقاء"
        "Spontaneous Bacterial Peritonitis" -> "التهاب الصفاق الجرثومي التلقائي"
        "Acute Pancreatitis" -> "التهاب البنكرياس الحاد"
        "Acute Kidney Injury" -> "الإصابة الكلوية الحادة"
        "Diabetic Ketoacidosis" -> "الحماض الكيتوني السكري"
        "Stroke" -> "السكتة الدماغية"
        else -> when (family) {
            ClinicalTopicFamily.CARDIAC -> "اضطراب قلبي"
            ClinicalTopicFamily.RESPIRATORY -> "اضطراب تنفسي"
            ClinicalTopicFamily.INFECTIOUS -> "مرض معدٍ"
            ClinicalTopicFamily.HEPATIC_GI -> "اضطراب كبدي هضمي"
            ClinicalTopicFamily.RENAL -> "اضطراب كلوي"
            ClinicalTopicFamily.ENDOCRINE_METABOLIC -> "اضطراب استقلابي"
            ClinicalTopicFamily.NEUROLOGICAL -> "اضطراب عصبي"
            ClinicalTopicFamily.NURSING -> "رعاية تمريضية سريرية"
            else -> canonical
        }
    }
}
