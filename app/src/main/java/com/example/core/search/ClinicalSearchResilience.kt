package com.example.core.search

import java.util.Locale

/**
 * EMERGENCY RESTORATION — Three-Tier Clinical Search Resilience (pure Kotlin, zero new dependencies).
 *
 * Clinical searchers routinely mistype disease names ("maycardi infraction"). A literal PubMed /
 * Europe PMC query for the typo returns 0 hits and the whole UI collapses into an empty state.
 * This engine provides a deterministic, offline-capable canonicalisation layer *before* any
 * network call is made:
 *
 *  - **Tier 1 — EXACT_MATCH**: the query already contains a recognised clinical concept term.
 *  - **Tier 2 — TYPO_TOLERANT**: curated clinical misspelling aliases (`maycardi -> myocardial`,
 *    `infraction -> infarction`) plus bounded Levenshtein distance (<= 2) against the clinical
 *    vocabulary. Never corrects short (< 5 char) tokens to avoid mangling acronyms/units.
 *  - **Tier 3 — SYNONYM_ROOT**: when no concept matches, expand through the clinical synonym &
 *    root dictionary (e.g. `heart attack -> myocardial infarction / STEMI / NSTEMI`).
 *
 * The result is a [ResilientClinicalQuery] carrying the canonical text, the detected tier, the
 * applied corrections and a ready-to-use PubMed-style Boolean expression.
 */
enum class ClinicalSearchTier {
    EXACT_MATCH,
    TYPO_TOLERANT,
    SYNONYM_ROOT,
    NONE
}

/** A canonical clinical concept with its synonym family used for Tier-3 root/synonym expansion. */
data class ClinicalConcept(
    val id: String,
    val canonicalEn: String,
    val canonicalAr: String,
    val synonyms: List<String>,
    val meshTerms: List<String> = emptyList(),
    val specialtySection: String = "General Medicine"
) {
    /** All searchable English surface forms (canonical phrase first). */
    val searchForms: List<String>
        get() = (listOf(canonicalEn) + synonyms).map { it.lowercase(Locale.ROOT) }.distinct()
}

data class ResilientClinicalQuery(
    val raw: String,
    val canonical: String,
    val tier: ClinicalSearchTier,
    val concept: ClinicalConcept? = null,
    /** token -> corrected token, e.g. "maycardi" -> "myocardial". */
    val corrections: Map<String, String> = emptyMap(),
    /** Every English search form usable by the remote databases (canonical first). */
    val searchForms: List<String> = emptyList(),
    /** Canonical text plus expansions, suitable for non-PubMed databases. */
    val expandedEnglish: String = "",
    /** PubMed `[Title/Abstract]` Boolean expression, already unioned across the concept family. */
    val booleanQuery: String = ""
) {
    val wasCorrected: Boolean get() = corrections.isNotEmpty()
    val hasConcept: Boolean get() = concept != null

    /**
     * Guards the UI against a white "no matching sources" screen: any query that produced a
     * canonical form or a concept is clinically meaningful and must render something.
     */
    val isClinicallyMeaningful: Boolean get() = canonical.isNotBlank() || hasConcept
}

object ClinicalSearchResilience {

    /** Recognised clinical typos / shorthands → canonical English token. */
    val TYPO_ALIASES: Map<String, String> = linkedMapOf(
        // Cardiology
        "maycardi" to "myocardial",
        "myocardi" to "myocardial",
        "myocardial" to "myocardial",
        "miocardi" to "myocardial",
        "miocardial" to "myocardial",
        "infraction" to "infarction",
        "infarcton" to "infarction",
        "infarct" to "infarction",
        "infarkt" to "infarction",
        "cardic" to "cardiac",
        "cardiac" to "cardiac",
        "harth" to "heart",
        "hart" to "heart",
        "anticoagulants" to "anticoagulation",
        // Chest / respiratory
        "pnemonia" to "pneumonia",
        "pneumona" to "pneumonia",
        "pnuemonia" to "pneumonia",
        "pneumothorx" to "pneumothorax",
        "pneumothroax" to "pneumothorax",
        "embolisim" to "embolism",
        "embolus" to "embolism",
        "trombosis" to "thrombosis",
        "thrombosus" to "thrombosis",
        "ashtma" to "asthma",
        "asthmaa" to "asthma",
        "bronchospasm" to "bronchospasm",
        "dyspnia" to "dyspnea",
        "dyspnoea" to "dyspnea",
        "hipoxemia" to "hypoxemia",
        "hypoxaemia" to "hypoxemia",
        // Infectious
        "maleria" to "malaria",
        "malarya" to "malaria",
        "septis" to "sepsis",
        "septicaemia" to "septicemia",
        "tuberclosis" to "tuberculosis",
        "meningitus" to "meningitis",
        "dengu" to "dengue",
        "cellulitus" to "cellulitis",
        "endocarditus" to "endocarditis",
        "covid19" to "covid",
        // GI / hepatic / renal / metabolic
        "cirhosis" to "cirrhosis",
        "cirrohsis" to "cirrhosis",
        "pancreatitus" to "pancreatitis",
        "cholecystitus" to "cholecystitis",
        "appendicitus" to "appendicitis",
        "dka" to "diabetic ketoacidosis",
        "ketoacidosis" to "ketoacidosis",
        "nephritus" to "nephritis",
        "renal" to "renal",
        // Neuro
        "hemorrage" to "hemorrhage",
        "haemorrhage" to "hemorrhage",
        "ischeamia" to "ischemia",
        "ischaemia" to "ischemia",
        "stroke" to "stroke",
        "seizure" to "seizure"
    )

    /** Medical vocabulary used for bounded-Levenshtein (distance <= 2) auto-correction. */
    private val CLINICAL_VOCABULARY: List<String> = listOf(
        "myocardial", "infarction", "angina", "arrhythmia", "fibrillation", "tachycardia",
        "bradycardia", "cardiogenic", "pericarditis", "endocarditis", "hypertension",
        "pneumonia", "pneumothorax", "pneumonitis", "effusion", "empyema", "bronchiectasis",
        "bronchiolitis", "asthma", "copd", "emphysema", "atelectasis", "hemoptysis",
        "embolism", "thrombosis", "hemorrhage", "anticoagulation", "heparin", "thrombolysis",
        "sepsis", "septicemia", "bacteremia", "meningitis", "encephalitis", "tuberculosis",
        "malaria", "dengue", "leptospirosis", "brucellosis", "cellulitis", "osteomyelitis",
        "endocarditis", "candidiasis", "aspergillosis", "influenza", "covid", "measles",
        "cirrhosis", "ascites", "hepatitis", "cholangitis", "cholecystitis", "pancreatitis",
        "appendicitis", "peritonitis", "gastroenteritis", "colitis", "diverticulitis",
        "ketoacidosis", "hypoglycemia", "hyperglycemia", "thyroiditis", "adrenal",
        "nephritis", "pyelonephritis", "glomerulonephritis", "nephrotic", "dialysis",
        "stroke", "ischemia", "seizure", "epilepsy", "migraine", "encephalopathy",
        "polyneuropathy", "myasthenia", "guillain", "sclerosis", "parkinson",
        "anaphylaxis", "angioedema", "urticaria", "vasculitis", "lupus", "arthritis",
        "hypoxemia", "hypercapnia", "acidosis", "alkalosis", "lactate", "resuscitation",
        "ventilation", "intubation", "extubation", "tracheostomy", "hemodialysis",
        "cardiac", "pulmonary", "respiratory", "neurological", "hepatic", "renal"
    )

    /** Curated concept registry: canonical term, bilingual labels and full synonym families. */
    val CONCEPTS: List<ClinicalConcept> = listOf(
        ClinicalConcept(
            id = "myocardial_infarction",
            canonicalEn = "myocardial infarction",
            canonicalAr = "احتشاء عضلة القلب",
            synonyms = listOf(
                "heart attack", "acute coronary syndrome", "stemi", "nstemi",
                "coronary thrombosis", "mi", "acs", "coronary occlusion"
            ),
            meshTerms = listOf("Myocardial Infarction", "ST Elevation Myocardial Infarction"),
            specialtySection = "Cardiology"
        ),
        ClinicalConcept(
            id = "heart_failure",
            canonicalEn = "heart failure",
            canonicalAr = "قصور القلب",
            synonyms = listOf("congestive heart failure", "chf", "cardiogenic pulmonary edema", "cardiac failure"),
            meshTerms = listOf("Heart Failure"),
            specialtySection = "Cardiology"
        ),
        ClinicalConcept(
            id = "deep_vein_thrombosis",
            canonicalEn = "deep vein thrombosis",
            canonicalAr = "التخثر الوريدي العميق",
            synonyms = listOf(
                "dvt", "deep venous thrombosis", "venous thrombosis",
                "lower extremity thrombosis", "leg thrombosis"
            ),
            meshTerms = listOf("Venous Thrombosis", "Venous Thromboembolism"),
            specialtySection = "Respiratory & Critical Care"
        ),
        ClinicalConcept(
            id = "pulmonary_embolism",
            canonicalEn = "pulmonary embolism",
            canonicalAr = "انصمام رئوي",
            synonyms = listOf("pe", "venous thromboembolism", "vte", "saddle embolus"),
            meshTerms = listOf("Pulmonary Embolism"),
            specialtySection = "Respiratory & Critical Care"
        ),
        ClinicalConcept(
            id = "pneumonia",
            canonicalEn = "pneumonia",
            canonicalAr = "الالتهاب الرئوي",
            synonyms = listOf("community acquired pneumonia", "cap", "vap", "hospital acquired pneumonia", "lung infection"),
            meshTerms = listOf("Pneumonia"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "ards",
            canonicalEn = "acute respiratory distress syndrome",
            canonicalAr = "متلازمة الضائقة التنفسية الحادة",
            synonyms = listOf("ards", "acute lung injury", "noncardiogenic pulmonary edema"),
            meshTerms = listOf("Respiratory Distress Syndrome"),
            specialtySection = "Respiratory & Critical Care"
        ),
        ClinicalConcept(
            id = "copd",
            canonicalEn = "chronic obstructive pulmonary disease",
            canonicalAr = "داء الانسداد الرئوي المزمن",
            synonyms = listOf("copd", "emphysema", "chronic bronchitis", "copd exacerbation"),
            meshTerms = listOf("Pulmonary Disease, Chronic Obstructive"),
            specialtySection = "Respiratory & Critical Care"
        ),
        ClinicalConcept(
            id = "asthma",
            canonicalEn = "asthma",
            canonicalAr = "الربو",
            synonyms = listOf("bronchial asthma", "status asthmaticus", "asthma exacerbation", "reactive airway disease"),
            meshTerms = listOf("Asthma"),
            specialtySection = "Respiratory & Critical Care"
        ),
        ClinicalConcept(
            id = "sepsis",
            canonicalEn = "sepsis",
            canonicalAr = "الإنتان",
            synonyms = listOf("septic shock", "septicemia", "bloodstream infection", "sirs"),
            meshTerms = listOf("Sepsis", "Shock, Septic"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "malaria",
            canonicalEn = "malaria",
            canonicalAr = "الملاريا",
            synonyms = listOf(
                "plasmodium falciparum", "falciparum malaria", "severe malaria",
                "malarial fever", "cerebral malaria", "vivax malaria"
            ),
            meshTerms = listOf("Malaria", "Malaria, Falciparum"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "dengue",
            canonicalEn = "dengue",
            canonicalAr = "حمى الضنك",
            synonyms = listOf("dengue fever", "dengue hemorrhagic fever", "dengue shock syndrome"),
            meshTerms = listOf("Dengue"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "tuberculosis",
            canonicalEn = "tuberculosis",
            canonicalAr = "السل",
            synonyms = listOf("tb", "pulmonary tuberculosis", "mycobacterium tuberculosis", "miliary tuberculosis"),
            meshTerms = listOf("Tuberculosis"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "meningitis",
            canonicalEn = "meningitis",
            canonicalAr = "التهاب السحايا",
            synonyms = listOf("bacterial meningitis", "meningococcal", "aseptic meningitis", "meningoencephalitis"),
            meshTerms = listOf("Meningitis"),
            specialtySection = "Infectious Diseases"
        ),
        ClinicalConcept(
            id = "cirrhosis",
            canonicalEn = "cirrhosis",
            canonicalAr = "تشمع الكبد",
            synonyms = listOf(
                "liver cirrhosis", "hepatic cirrhosis", "decompensated cirrhosis",
                "spontaneous bacterial peritonitis", "sbp", "ascites", "portal hypertension",
                "hepatic encephalopathy", "variceal bleeding", "liver failure"
            ),
            meshTerms = listOf("Liver Cirrhosis", "Peritonitis"),
            specialtySection = "Gastroenterology & Hepatology"
        ),
        ClinicalConcept(
            id = "acute_kidney_injury",
            canonicalEn = "acute kidney injury",
            canonicalAr = "الإصابة الكلوية الحادة",
            synonyms = listOf("aki", "acute renal failure", "renal failure", "oliguria", "anuria"),
            meshTerms = listOf("Acute Kidney Injury"),
            specialtySection = "Nephrology"
        ),
        ClinicalConcept(
            id = "diabetic_ketoacidosis",
            canonicalEn = "diabetic ketoacidosis",
            canonicalAr = "الحماض الكيتوني السكري",
            synonyms = listOf("dka", "ketoacidosis", "hyperglycemic crisis", "hhs", "hyperosmolar state"),
            meshTerms = listOf("Diabetic Ketoacidosis"),
            specialtySection = "Endocrinology"
        ),
        ClinicalConcept(
            id = "stroke",
            canonicalEn = "stroke",
            canonicalAr = "السكتة الدماغية",
            synonyms = listOf("ischemic stroke", "cerebrovascular accident", "cva", "intracerebral hemorrhage", "tia"),
            meshTerms = listOf("Stroke", "Brain Ischemia"),
            specialtySection = "Neurology"
        ),
        ClinicalConcept(
            id = "pancreatitis",
            canonicalEn = "acute pancreatitis",
            canonicalAr = "التهاب البنكرياس الحاد",
            synonyms = listOf("pancreatitis", "necrotizing pancreatitis", "gallstone pancreatitis"),
            meshTerms = listOf("Pancreatitis"),
            specialtySection = "Gastroenterology & Hepatology"
        )
    )

    private val STOP_WORDS = setOf(
        "and", "or", "not", "the", "a", "an", "in", "on", "of", "for", "with", "to", "by",
        "from", "at", "vs", "case", "patient", "patients", "acute", "chronic"
    )

    private val TOKEN_SPLIT = Regex("[^a-z0-9]+")

    /** Normalised ASCII token list (Arabic characters are preserved by the accelerator normaliser). */
    fun tokenize(raw: String): List<String> =
        com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(raw)
            .split(TOKEN_SPLIT)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * Tier-2 correction for a single token. Returns the corrected token, or `null` when the token
     * needs no change / cannot be corrected confidently.
     */
    fun correctToken(token: String, maxEdits: Int = 2): String? {
        val norm = token.lowercase(Locale.ROOT).trim()
        if (norm.isEmpty()) return null
        TYPO_ALIASES[norm]?.let { alias ->
            return if (alias == norm) null else alias
        }
        // Never rewrite short tokens or acronyms: fewer than 5 characters is too ambiguous.
        if (norm.length < 5) return null
        if (!norm.all { it in 'a'..'z' }) return null

        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        for (candidate in CLINICAL_VOCABULARY) {
            if (candidate == norm) return null
            // Guard: the first character must agree, otherwise unrelated words get pulled together.
            if (candidate.first() != norm.first()) continue
            if (kotlin.math.abs(candidate.length - norm.length) > maxEdits) continue
            if (candidate.startsWith(norm) || norm.startsWith(candidate)) continue // prefixes are fine as-is
            val distance = com.example.core.search.MedicalSearchAccelerator.levenshteinDistance(norm, candidate, maxEdits)
            if (distance in 1..maxEdits && distance < bestDistance) {
                best = candidate
                bestDistance = distance
            }
        }
        return best
    }

    /** Applies Tier-2 typo correction across a full free-text query. */
    fun canonicalize(raw: String): Pair<String, Map<String, String>> {
        if (raw.isBlank()) return "" to emptyMap()
        val corrections = LinkedHashMap<String, String>()
        val rebuilt = StringBuilder()
        var lastIndex = 0
        val tokenRegex = Regex("[A-Za-z]{2,}")
        for (match in tokenRegex.findAll(raw)) {
            val original = match.value
            val corrected = correctToken(original)
            if (corrected != null) {
                rebuilt.append(raw.substring(lastIndex, match.range.first))
                rebuilt.append(corrected)
                lastIndex = match.range.last + 1
                corrections[original.lowercase(Locale.ROOT)] = corrected
            }
        }
        rebuilt.append(raw.substring(lastIndex))
        return rebuilt.toString().replace(Regex("\\s+"), " ").trim() to corrections
    }

    /** Finds the strongest matching concept for a query (Tier-3 synonym/root expansion). */
    fun findConcept(text: String): ClinicalConcept? {
        val norm = " ${com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(text)} "
        if (norm.isBlank()) return null
        var best: ClinicalConcept? = null
        var bestScore = 0
        for (concept in CONCEPTS) {
            var score = 0
            for (form in concept.searchForms) {
                val f = form.lowercase(Locale.ROOT)
                // Clinical acronyms (DVT, CAP, PE, TB, ACS) are legitimate single tokens; only
                // 1-character noise is rejected. Normalized text is space-padded, so " DVT "
                // is matched as a whole word.
                if (f.length < 2) continue
                val hit = when {
                    f.contains(" ") -> norm.contains(" $f ") || norm.contains(" $f")
                    f.length <= 4 -> norm.contains(" $f ")
                    else -> norm.split(TOKEN_SPLIT).any { it == f }
                }
                if (hit) score += if (f == concept.canonicalEn) 4 else 2
            }
            if (score > bestScore) {
                bestScore = score
                best = concept
            }
        }
        return best
    }

    /**
     * Main entry point — resolves a raw user query into a [ResilientClinicalQuery] following the
     * three-tier strategy (exact → typo tolerant → synonym/root expansion).
     */
    fun resolve(raw: String): ResilientClinicalQuery {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ResilientClinicalQuery(
                raw = raw,
                canonical = "",
                tier = ClinicalSearchTier.NONE
            )
        }

        // Tier 1 — exact concept detection on the untouched text.
        val exactConcept = findConcept(trimmed)
        if (exactConcept != null) {
            return build(trimmed, trimmed, ClinicalSearchTier.EXACT_MATCH, exactConcept, emptyMap())
        }

        // Tier 2 — typo tolerance (curated aliases + bounded Levenshtein).
        val (canonical, corrections) = canonicalize(trimmed)
        val typoConcept = findConcept(canonical)
        if (corrections.isNotEmpty() || typoConcept != null) {
            val tier = if (typoConcept != null || corrections.isNotEmpty()) {
                ClinicalSearchTier.TYPO_TOLERANT
            } else {
                ClinicalSearchTier.NONE
            }
            return build(trimmed, canonical, tier, typoConcept, corrections)
        }

        // Tier 3 — synonym / root expansion from the concept registry & vault root vocabulary.
        val rootConcept = CONCEPTS.firstOrNull { concept ->
            concept.searchForms.any { form ->
                form.length >= 3 && canonical.lowercase(Locale.ROOT).contains(form)
            }
        }
        if (rootConcept != null) {
            return build(trimmed, canonical, ClinicalSearchTier.SYNONYM_ROOT, rootConcept, emptyMap())
        }

        return build(trimmed, canonical, ClinicalSearchTier.NONE, null, emptyMap())
    }

    /** Builds the published-protocol style PubMed Boolean expression for a concept family. */
    fun buildConceptBoolean(concept: ClinicalConcept): String {
        val clauses = LinkedHashSet<String>()
        concept.meshTerms.forEach { mesh -> clauses += "\"$mesh\"[MeSH Terms]" }
        concept.searchForms
            .filter { it.length >= 3 }
            .forEach { form -> clauses += "\"$form\"[Title/Abstract]" }
        return if (clauses.isEmpty()) "" else "(${clauses.joinToString(" OR ")})"
    }

    private fun build(
        raw: String,
        canonical: String,
        tier: ClinicalSearchTier,
        concept: ClinicalConcept?,
        corrections: Map<String, String>
    ): ResilientClinicalQuery {
        val forms = LinkedHashSet<String>()
        forms += canonical.ifBlank { raw }
        concept?.let { c ->
            forms += c.canonicalEn
            c.synonyms.forEach { forms += it }
        }
        val boolean = concept?.let { buildConceptBoolean(it) }.orEmpty()
        return ResilientClinicalQuery(
            raw = raw,
            canonical = canonical,
            tier = tier,
            concept = concept,
            corrections = corrections,
            searchForms = forms.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            expandedEnglish = forms.joinToString(" ").replace(Regex("\\s+"), " ").trim(),
            booleanQuery = boolean
        )
    }

    /**
     * True when the text is purely a typo/punctuation variant of a concept — used by the UI to
     * decide whether to surface a "did you mean" hint without hiding the user's original input.
     */
    fun didYouMean(raw: String): String? {
        val resolved = resolve(raw)
        return if (resolved.wasCorrected && resolved.canonical.isNotBlank()) resolved.canonical else null
    }

    /** Root/synonym expansion list used to query the local vaults before the network is hit. */
    fun vaultSearchTerms(raw: String): List<String> {
        val resolved = resolve(raw)
        val terms = LinkedHashSet<String>()
        if (resolved.canonical.isNotBlank()) terms += resolved.canonical
        if (resolved.raw.isNotBlank()) terms += resolved.raw.trim()
        resolved.concept?.let { c ->
            terms += c.canonicalEn
            c.synonyms.forEach { terms += it }
        }
        return terms.filter { it.isNotBlank() }.distinct()
    }
}
