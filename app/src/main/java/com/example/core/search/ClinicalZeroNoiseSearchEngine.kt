package com.example.core.search

import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.ClinicalVaultSource
import com.example.domain.model.ResearchArticle
import com.example.domain.model.RespiratoryCapsule
import com.example.domain.nursing.NursingCarePlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class DiscoverResultTab(
    val icon: String
) {
    NURSING_BRUNNER("🩺"),
    REFERENCES_HARRISON_DAVIDSON("📖"),
    RESEARCH_PUBMED("📰"),
    CALCULATORS("🧮")
}

data class ZeroNoiseDiscoverSnapshot(
    val query: String = "",
    val nursingPlans: List<NursingCarePlan> = emptyList(),
    val referencePearls: List<ClinicalKnowledgePearl> = emptyList(),
    val referenceCapsules: List<RespiratoryCapsule> = emptyList(),
    val researchArticles: List<ResearchArticle> = emptyList(),
    val calculators: List<UnifiedCalculatorItem> = emptyList(),
    val brunnerCoveredArticleKeys: Set<String> = emptySet()
) {
    val referencesTotalCount: Int
        get() = referencePearls.size + referenceCapsules.size

    fun countForTab(tab: DiscoverResultTab): Int = when (tab) {
        DiscoverResultTab.NURSING_BRUNNER -> nursingPlans.size
        DiscoverResultTab.REFERENCES_HARRISON_DAVIDSON -> referencesTotalCount
        DiscoverResultTab.RESEARCH_PUBMED -> researchArticles.size
        DiscoverResultTab.CALCULATORS -> calculators.size
    }
}

/**
 * High-Precision Zero-Noise Clinical Search Engine.
 *
 * Strictly restricts matching to primary metadata fields:
 * - Main Title / Disease Name (English & Arabic)
 * - Guideline / Chapter / Reference Topic Heading (first sentence/heading, NEVER deep prose)
 * - MeSH / Indexed Keywords & Canonical Bilingual Clinical Concepts
 * - Calculator Name, Abbreviation, ID, and Mapped Condition Relevance
 *
 * Eliminates false positives caused by incidental word occurrences buried inside long
 * body paragraphs or unrelated abstracts, executing exclusively on [Dispatchers.Default]
 * with a [withTimeoutOrNull] Zero-Hang ceiling.
 */
object ClinicalZeroNoiseSearchEngine {

    private const val SEARCH_TIMEOUT_MS = 10_000L

    private data class ClinicalConceptProfile(
        val id: String,
        val triggers: List<String>,
        val primaryKeywords: List<String>,
        val calculatorIds: List<String>
    )

    private val STOP_WORDS = setOf(
        "and", "or", "the", "of", "in", "on", "for", "with", "to", "a", "an", "by", "from",
        "at", "vs", "acute", "chronic", "severe", "patient", "patients", "management",
        "treatment", "diagnosis", "study", "trial", "review", "guideline", "clinical",
        "مرض", "حالة", "علاج", "تشخيص", "متلازمة", "في", "من", "عن", "على", "مع", "أو", "و"
    )

    /**
     * Generic clinical modifiers/descriptors that MUST NEVER match a document alone without
     * a core disease/organ anchor token (prevents keyword latching such as "liver failure" -> "heart failure").
     */
    val GENERIC_CLINICAL_MODIFIERS = setOf(
        "acute", "chronic", "severe", "mild", "moderate", "primary", "secondary",
        "failure", "disease", "diseases", "syndrome", "injury", "disorder", "disorders",
        "test", "tests", "testing", "panel", "dose", "dosing", "dosage", "infusion",
        "therapy", "therapeutic", "approach", "care", "level", "levels", "monitor", "monitoring",
        "protocol", "protocols", "guideline", "guidelines", "update", "updates", "criteria",
        "management", "treatment", "diagnosis", "diagnostic", "evaluation", "assessment",
        "adult", "adults", "patient", "patients", "clinical", "medical", "systemic",
        "فشل", "قصور", "التهاب", "متلازمة", "جرعة", "فحص", "فحوصات", "تحليل", "علاج",
        "تشخيص", "مرض", "أمراض", "امراض", "حالة", "حاد", "حادة", "مزمن", "مزمنة", "شديد", "شديدة", "مراقبة", "بروتوكول"
    )

    private val CLINICAL_CONCEPTS: List<ClinicalConceptProfile> = listOf(
        ClinicalConceptProfile(
            id = "asthma",
            triggers = listOf("asthma", "status asthmaticus", "bronchial asthma", "الربو", "ربو", "ربو شعبي", "نوبة ربو"),
            primaryKeywords = listOf("asthma", "status asthmaticus", "bronchial asthma", "bronchospasm", "bronchodilator", "reversibility", "peak flow", "pefr", "airway resistance", "الربو", "ربو"),
            calculatorIds = listOf("fev1_fvc", "bd_reversibility", "airway_resistance", "peak_plat_diff", "aa_gradient", "pf_ratio", "sf_ratio", "acute_resp_comp", "poiseuille_law")
        ),
        ClinicalConceptProfile(
            id = "heart_failure",
            triggers = listOf("heart failure", "pulmonary edema", "hfref", "hfpef", "فشل القلب", "قصور القلب", "وذمة رئوية", "الوذمة الرئوية"),
            primaryKeywords = listOf("heart failure", "pulmonary edema", "congestive heart", "cardiogenic", "hfref", "hfpef", "fantastic four", "فشل القلب", "قصور القلب", "الوذمة الرئوية"),
            calculatorIds = listOf("map", "svr_calc", "pvr_calc", "stroke_vol", "fick_co", "do2_total", "do2_index", "pf_ratio")
        ),
        ClinicalConceptProfile(
            id = "ards",
            triggers = listOf("ards", "acute respiratory distress", "الضائقة التنفسية", "متلازمة الضائقة التنفسية", "فشل تنفسي", "respiratory failure"),
            primaryKeywords = listOf("ards", "acute respiratory distress syndrome", "respiratory failure", "lung-protective", "lung protective", "driving pressure", "prone positioning", "الضائقة التنفسية", "فشل تنفسي"),
            calculatorIds = listOf("pf_ratio", "sf_ratio", "driving_pressure", "static_compliance", "dynamic_compliance", "compliance", "oxygenation_index", "osi_noninvasive", "elastance", "auto_peep", "aa_gradient", "pbw")
        ),
        ClinicalConceptProfile(
            id = "sepsis",
            triggers = listOf("sepsis", "septic shock", "إنتان", "انتان", "صدمة إنتانية", "صدمة انتانية", "الصدمة الإنتانية", "تسمم الدم"),
            primaryKeywords = listOf("sepsis", "septic shock", "sepsis-3", "sofa", "qsofa", "norepinephrine", "lactate", "إنتان", "انتان", "صدمة إنتانية", "الصدمة الإنتانية"),
            calculatorIds = listOf("qsofa", "sofa", "apache_ii", "map", "svr_calc", "anion_gap", "delta_delta")
        ),
        ClinicalConceptProfile(
            id = "dka",
            triggers = listOf("dka", "diabetic ketoacidosis", "diabetes", "diabetes mellitus", "حماض كيتوني", "الحماض الكيتوني", "السكري", "مرض السكري"),
            primaryKeywords = listOf("dka", "diabetic ketoacidosis", "diabetes", "diabetes mellitus", "ketoacidosis", "hyperglycemia", "insulin", "الحماض الكيتوني", "حماض كيتوني", "السكري"),
            calculatorIds = listOf("anion_gap", "delta_delta", "winters_formula", "corrected_sodium", "serum_osmolality")
        ),
        ClinicalConceptProfile(
            id = "copd",
            triggers = listOf("copd", "chronic obstructive", "emphysema", "انسداد رئوي", "الانسداد الرئوي", "سدة رئوية"),
            primaryKeywords = listOf("copd", "chronic obstructive pulmonary disease", "gold", "emphysema", "niv", "bipap", "انسداد رئوي", "الانسداد الرئوي"),
            calculatorIds = listOf("fev1_fvc", "bd_reversibility", "fio2_for_desired_pao2_copd_rule", "chronic_resp_comp", "aa_gradient", "pf_ratio", "rsbi", "rox_index")
        ),
        ClinicalConceptProfile(
            id = "pneumonia",
            triggers = listOf("pneumonia", "cap", "vap", "التهاب رئوي", "الالتهاب الرئوي", "ذات الرئة"),
            primaryKeywords = listOf("pneumonia", "community-acquired pneumonia", "ventilator-associated pneumonia", "curb-65", "curb65", "التهاب رئوي", "ذات الرئة"),
            calculatorIds = listOf("curb65", "pf_ratio", "sf_ratio", "aa_gradient", "qsofa", "sofa")
        ),
        ClinicalConceptProfile(
            id = "pulmonary_embolism",
            triggers = listOf("pulmonary embolism", "thromboembolism", "vte", "جلطة رئوية", "انصمام رئوي", "خثرة رئوية"),
            primaryKeywords = listOf("pulmonary embolism", "venous thromboembolism", "thromboembolism", "جلطة رئوية", "انصمام رئوي"),
            calculatorIds = listOf("aa_gradient", "a_a_ratio", "vd_vt", "pvr_calc", "pf_ratio", "shunt_fraction")
        ),
        ClinicalConceptProfile(
            id = "aki_renal",
            triggers = listOf("aki", "acute kidney injury", "kidney failure", "renal failure", "فشل كلوي", "قصور كلوي", "كلوي", "الكلى"),
            primaryKeywords = listOf("acute kidney injury", "kidney failure", "renal failure", "aki", "ckd", "glomerular", "transplantation", "creatinine", "فشل كلوي", "قصور كلوي", "كلوي"),
            calculatorIds = listOf("cockcroft_gault", "ckd_epi_2021", "anion_gap", "corrected_sodium", "corrected_calcium", "serum_osmolality")
        ),
        ClinicalConceptProfile(
            id = "mechanical_ventilation",
            triggers = listOf("mechanical ventilation", "ventilator", "weaning", "peep", "driving pressure", "تهوية ميكانيكية", "تنفس صناعي", "منفسة", "فطام"),
            primaryKeywords = listOf("mechanical ventilation", "ventilator", "weaning", "peep", "driving pressure", "plateau pressure", "hfov", "تهوية ميكانيكية", "تنفس صناعي", "فطام"),
            calculatorIds = listOf("pf_ratio", "driving_pressure", "static_compliance", "dynamic_compliance", "airway_resistance", "pbw", "rsbi", "rox_index", "auto_peep", "cuff_leak", "mean_airway_pressure", "desired_ve")
        ),
        ClinicalConceptProfile(
            id = "hemorrhagic_shock",
            triggers = listOf("hemorrhagic shock", "hemorrhage", "صدمة نزفية", "نزف"),
            primaryKeywords = listOf("hemorrhagic shock", "hemorrhage", "massive transfusion", "صدمة نزفية", "نزف"),
            calculatorIds = listOf("map", "svr_calc", "stroke_vol", "cao2", "do2_total")
        ),
        ClinicalConceptProfile(
            id = "headache_migraine",
            triggers = listOf("headache", "migraine", "صداع", "الصداع", "الشقيقة", "شقيقة"),
            primaryKeywords = listOf("headache", "migraine", "cluster headache", "صداع", "الشقيقة"),
            calculatorIds = listOf("gcs")
        ),
        ClinicalConceptProfile(
            id = "delirium",
            triggers = listOf("delirium", "هذيان", "الهذيان"),
            primaryKeywords = listOf("delirium", "agitation", "rass", "هذيان", "الهذيان"),
            calculatorIds = listOf("gcs")
        ),
        ClinicalConceptProfile(
            id = "liver_disease",
            triggers = listOf(
                "liver disease", "liver", "hepatic", "cirrhosis", "hepatitis", "jaundice",
                "ascites", "hepatic encephalopathy", "hepatorenal", "portal hypertension",
                "esophageal varices", "acute liver failure",
                "أمراض الكبد", "امراض الكبد", "الكبد", "كبد", "تليف الكبد", "تشمع الكبد",
                "التهاب الكبد", "اليرقان", "يرقان", "استسقاء", "اعتلال دماغي كبدي", "فشل كبدي", "دوالي المريء"
            ),
            primaryKeywords = listOf(
                "liver disease", "liver", "hepatic", "cirrhosis", "hepatitis", "jaundice",
                "hyperbilirubinemia", "ascites", "hepatic encephalopathy", "hepatorenal",
                "portal hypertension", "esophageal varices", "acute liver failure", "lft",
                "الكبد", "تليف الكبد", "تشمع الكبد", "اليرقان", "استسقاء", "الاعتلال الدماغي الكبدي", "فشل كبدي"
            ),
            calculatorIds = listOf("sofa", "anion_gap", "serum_osmolality", "cockcroft_gault")
        ),
        ClinicalConceptProfile(
            id = "infective_endocarditis",
            triggers = listOf("endocarditis", "infective endocarditis", "التهاب الشغاف", "التهاب شغاف القلب", "شغاف القلب"),
            primaryKeywords = listOf("endocarditis", "infective endocarditis", "duke", "التهاب شغاف القلب", "التهاب الشغاف"),
            calculatorIds = listOf("sofa", "cockcroft_gault")
        ),
        ClinicalConceptProfile(
            id = "cdiff",
            triggers = listOf("c. diff", "c.diff", "cdiff", "clostridioides difficile", "clostridium difficile", "المطثية العسيرة", "التهاب القولون الغشائي"),
            primaryKeywords = listOf("clostridioides difficile", "cdi", "c. diff", "cdiff", "pseudomembranous", "المطثية العسيرة", "التهاب القولون الغشائي"),
            calculatorIds = listOf("sofa", "anion_gap")
        ),
        ClinicalConceptProfile(
            id = "febrile_neutropenia",
            triggers = listOf("neutropenia", "febrile neutropenia", "حمى قلة العدلات", "قلة العدلات"),
            primaryKeywords = listOf("neutropenia", "febrile neutropenia", "anc", "immunocompromised", "حمى قلة العدلات", "قلة العدلات"),
            calculatorIds = listOf("qsofa", "sofa")
        ),
        ClinicalConceptProfile(
            id = "necrotizing_fasciitis",
            triggers = listOf("necrotizing fasciitis", "nsti", "التهاب اللفافة الناخر", "اللفافة الناخر"),
            primaryKeywords = listOf("necrotizing fasciitis", "nsti", "fasciitis", "التهاب اللفافة الناخر"),
            calculatorIds = listOf("sofa", "anion_gap")
        ),
        ClinicalConceptProfile(
            id = "neonatal_rds_lisa",
            triggers = listOf("rds", "lisa", "mist", "surfactant", "السورفاكتانت", "سورفاكتانت"),
            primaryKeywords = listOf("rds", "lisa", "mist", "surfactant", "poractant", "السورفاكتانت", "الضائقة التنفسية"),
            calculatorIds = listOf("oxygenation_index", "pf_ratio", "sf_ratio")
        ),
        ClinicalConceptProfile(
            id = "pphn_ino",
            triggers = listOf("pphn", "ino", "nitric oxide", "أكسيد النيتريك", "اكسيد النيتريك", "ارتفاع الضغط الرئوي المستمر"),
            primaryKeywords = listOf("pphn", "persistent pulmonary hypertension", "ino", "nitric oxide", "أكسيد النيتريك", "الضغط الرئوي المستمر"),
            calculatorIds = listOf("oxygenation_index", "pf_ratio", "pvr_calc")
        ),
        ClinicalConceptProfile(
            id = "bpd_dart",
            triggers = listOf("bpd", "dart", "bronchopulmonary dysplasia", "خلل التنسج القصبي"),
            primaryKeywords = listOf("bpd", "dart", "bronchopulmonary dysplasia", "خلل التنسج القصبي"),
            calculatorIds = listOf("pf_ratio", "sf_ratio")
        ),
        ClinicalConceptProfile(
            id = "hfov",
            triggers = listOf("hfov", "oscillatory ventilation", "التهوية الترددية", "تهوية ترددية"),
            primaryKeywords = listOf("hfov", "high-frequency oscillatory", "oscillatory ventilation", "التهوية الترددية"),
            calculatorIds = listOf("oxygenation_index", "mean_airway_pressure", "pf_ratio")
        ),
        ClinicalConceptProfile(
            id = "pards_palicc",
            triggers = listOf("pards", "palicc", "palicc-2", "pediatric ards"),
            primaryKeywords = listOf("pards", "palicc", "palicc-2", "pediatric ards", "الضائقة التنفسية للأطفال"),
            calculatorIds = listOf("oxygenation_index", "osi_noninvasive", "driving_pressure", "pf_ratio")
        ),
        ClinicalConceptProfile(
            id = "extubation_stridor",
            triggers = listOf("extubation", "stridor", "cuff leak", "صرير نزع الأنبوب", "صرير نزع الانبوب", "صرير"),
            primaryKeywords = listOf("extubation", "stridor", "cuff leak", "والنزع", "النزع", "فطام المنفسة", "الصرير", "صرير"),
            calculatorIds = listOf("cuff_leak", "rsbi", "rox_index")
        )
    )

    private data class ParsedQueryConcepts(
        val rawTrimmed: String,
        val normQuery: String,
        val matchedConcepts: List<ClinicalConceptProfile>,
        val meaningfulTokens: List<String>,
        val isGenericBookQuery: Boolean
    )

    suspend fun searchDiscoverTabs(
        query: String,
        nursingPlans: List<NursingCarePlan>,
        clinicalPearls: List<ClinicalKnowledgePearl>,
        respiratoryCapsules: List<RespiratoryCapsule>,
        researchArticles: List<ResearchArticle>,
        calculators: List<UnifiedCalculatorItem>,
        clinicalFacets: ClinicalFacetFilter = ClinicalFacetFilter(),
        maxEdits: Int = 2
    ): ZeroNoiseDiscoverSnapshot {
        val result = withContext(Dispatchers.Default) {
            withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                executeZeroNoiseSearch(
                    query = query,
                    nursingPlans = nursingPlans,
                    clinicalPearls = clinicalPearls,
                    respiratoryCapsules = respiratoryCapsules,
                    researchArticles = researchArticles,
                    calculators = calculators,
                    clinicalFacets = clinicalFacets,
                    maxEdits = maxEdits
                )
            }
        }
        return result ?: ZeroNoiseDiscoverSnapshot(query = query.trim())
    }

    internal fun executeZeroNoiseSearch(
        query: String,
        nursingPlans: List<NursingCarePlan>,
        clinicalPearls: List<ClinicalKnowledgePearl>,
        respiratoryCapsules: List<RespiratoryCapsule>,
        researchArticles: List<ResearchArticle>,
        calculators: List<UnifiedCalculatorItem>,
        clinicalFacets: ClinicalFacetFilter = ClinicalFacetFilter(),
        maxEdits: Int = 2
    ): ZeroNoiseDiscoverSnapshot {
        val parsed = parseQuery(query)

        val matchedPlans = if (parsed.rawTrimmed.isEmpty()) {
            nursingPlans
        } else {
            nursingPlans.mapNotNull { plan ->
                val primary = listOf(plan.diseaseAr, plan.diseaseEn, plan.id)
                val score = scorePrimaryFieldsOnly(parsed, primary, maxEdits)
                if (score > 0.0) plan to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }

        val matchedPearls = searchPearlsZeroNoise(parsed, clinicalPearls, clinicalFacets, maxEdits)
        val allowCapsulesInScope = clinicalFacets.scope == ClinicalKnowledgeScope.ALL ||
            clinicalFacets.scope == ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS
        val matchedCapsules = if (allowCapsulesInScope) {
            searchCapsulesZeroNoise(parsed, respiratoryCapsules, maxEdits)
        } else {
            emptyList()
        }
        val matchedArticles = filterResearchArticlesZeroNoise(parsed, researchArticles, maxEdits)
        val matchedCalculators = searchCalculatorsZeroNoise(parsed, calculators, maxEdits)

        val coveredKeys = matchedArticles.mapNotNull { article ->
            if (hasMatchingBrunnerPlan(article, nursingPlans)) article.articleKey else null
        }.toSet()

        return ZeroNoiseDiscoverSnapshot(
            query = parsed.rawTrimmed,
            nursingPlans = matchedPlans,
            referencePearls = matchedPearls.take(16),
            referenceCapsules = matchedCapsules.take(12),
            researchArticles = matchedArticles,
            calculators = matchedCalculators.take(24),
            brunnerCoveredArticleKeys = coveredKeys
        )
    }

    /**
     * Checks whether a modern PubMed / Room study already has a matching pre-authored
     * Brunner & Suddarth nursing care plan by primary disease concept overlap.
     */
    fun hasMatchingBrunnerPlan(
        article: ResearchArticle,
        brunnerPlans: List<NursingCarePlan>
    ): Boolean {
        if (brunnerPlans.isEmpty()) return false
        val primaryArticleText = MedicalSearchAccelerator.normalizeClinicalText(
            "${article.title} ${article.keywords.joinToString(" ")}"
        )
        if (primaryArticleText.isBlank()) return false

        val articleConcepts = CLINICAL_CONCEPTS.filter { concept ->
            concept.triggers.any { trig -> containsWholePhraseOrStem(primaryArticleText, trig) } ||
                concept.primaryKeywords.any { kw -> containsWholePhraseOrStem(primaryArticleText, kw) }
        }.map { it.id }.toSet()

        for (plan in brunnerPlans) {
            val planText = MedicalSearchAccelerator.normalizeClinicalText("${plan.diseaseEn} ${plan.diseaseAr}")
            if (articleConcepts.isNotEmpty()) {
                val planConcepts = CLINICAL_CONCEPTS.filter { concept ->
                    concept.triggers.any { trig -> containsWholePhraseOrStem(planText, trig) } ||
                        concept.primaryKeywords.any { kw -> containsWholePhraseOrStem(planText, kw) }
                }.map { it.id }.toSet()
                if (articleConcepts.intersect(planConcepts).isNotEmpty()) {
                    return true
                }
            }
            // Fallback direct multi-token title overlap check against Brunner disease title
            val planTokens = MedicalSearchAccelerator.tokenizeNormalized(plan.diseaseEn, includeLightStems = false)
                .filter { it.length >= 4 && it !in STOP_WORDS }
            if (planTokens.size >= 2 && planTokens.all { containsWholeToken(primaryArticleText, it) }) {
                return true
            }
        }
        return false
    }

    /**
     * Reusable Mandatory Disease Anchor check for any primary-field document (pearls, guidelines, capsules).
     * Never matches solely on generic modifiers or passing prose mentions.
     */
    fun scorePrimaryText(
        query: String,
        primaryFields: List<String>,
        maxEdits: Int = 1
    ): Double {
        val parsed = parseQuery(query)
        if (parsed.rawTrimmed.isEmpty()) return 1.0
        return scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits.coerceAtMost(1))
    }

    fun isRelevantTextMatch(
        query: String,
        primaryFields: List<String>,
        secondaryFields: List<String> = emptyList(),
        maxEdits: Int = 1
    ): Boolean {
        val parsed = parseQuery(query)
        if (parsed.rawTrimmed.isEmpty()) return true
        // Enforce primary-field Mandatory Disease Anchor only (secondaryFields intentionally never override missing anchors)
        return scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits.coerceAtMost(1)) > 0.0
    }

    /**
     * Strict Zero-Noise filter for PubMed / academic / Room cached articles.
     * Rejects articles where query words appear ONLY as passing mentions inside `abstractText`
     * or inside broad `specialtyTrack` tags.
     */
    fun filterResearchArticlesZeroNoise(
        query: String,
        articles: List<ResearchArticle>,
        maxEdits: Int = 1
    ): List<ResearchArticle> = filterResearchArticlesZeroNoise(parseQuery(query), articles, maxEdits.coerceAtMost(1))

    private fun filterResearchArticlesZeroNoise(
        parsed: ParsedQueryConcepts,
        articles: List<ResearchArticle>,
        maxEdits: Int
    ): List<ResearchArticle> {
        if (articles.isEmpty()) return emptyList()
        if (parsed.rawTrimmed.isEmpty()) return articles

        val scored = articles.mapNotNull { article ->
            val primaryFields = buildList {
                add(article.title)
                if (article.keywords.isNotEmpty()) add(article.keywords.joinToString(" "))
            }
            val score = scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits.coerceAtMost(1))
            if (score > 0.0) article to score else null
        }

        return scored.sortedByDescending { it.second }.map { it.first }
    }

    private fun searchPearlsZeroNoise(
        parsed: ParsedQueryConcepts,
        pearls: List<ClinicalKnowledgePearl>,
        facets: ClinicalFacetFilter,
        maxEdits: Int
    ): List<ClinicalKnowledgePearl> {
        val scoped = pearls.filter { pearl ->
            val excludeBrunnerInDefaultRefs =
                facets.scope == ClinicalKnowledgeScope.ALL && pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING
            !excludeBrunnerInDefaultRefs &&
                matchesScope(pearl, facets.scope) &&
                (facets.categoryTag == null || pearl.categoryTag == facets.categoryTag) &&
                matchesSpecialty(pearl, facets.specialty) &&
                (!facets.hasRedFlagsOnly || pearl.redFlags.isNotEmpty())
        }
        if (parsed.rawTrimmed.isEmpty()) {
            return scoped.sortedByDescending {
                when (it.sourceVault) {
                    ClinicalVaultSource.DAVIDSON -> 6
                    ClinicalVaultSource.MANDELL -> 5
                    ClinicalVaultSource.NEONATAL_DONN_SINHA -> 5
                    ClinicalVaultSource.VENTILATION_SPRINGER -> 5
                    ClinicalVaultSource.HARRISON -> 3
                    ClinicalVaultSource.BRUNNER_NURSING -> 2
                    ClinicalVaultSource.MASTER_VAULT -> 1
                }
            }
        }

        val scored = scoped.mapNotNull { pearl ->
            val leadTopicHeading = extractLeadHeading(pearl.summary)
            val specificKeyword = pearl.keyword.takeUnless {
                it.equals("Internal Medicine", ignoreCase = true) ||
                    it.equals("Clinical Protocol", ignoreCase = true)
            }.orEmpty()

            val primaryFields = buildList {
                if (specificKeyword.isNotBlank()) add(specificKeyword)
                if (pearl.chapter.isNotBlank()) add(pearl.chapter)
                if (leadTopicHeading.isNotBlank()) add(leadTopicHeading)
                if (parsed.isGenericBookQuery) add(pearl.cleanBookTitle)
            }
            var score = scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits)
            if (score > 0.0) {
                score += when (pearl.sourceVault) {
                    ClinicalVaultSource.DAVIDSON -> 2.5
                    ClinicalVaultSource.MANDELL,
                    ClinicalVaultSource.NEONATAL_DONN_SINHA,
                    ClinicalVaultSource.VENTILATION_SPRINGER -> 2.6
                    ClinicalVaultSource.HARRISON -> 2.0
                    ClinicalVaultSource.BRUNNER_NURSING -> 1.5
                    ClinicalVaultSource.MASTER_VAULT -> 0.5
                }
                pearl to score
            } else {
                null
            }
        }
        return scored.sortedByDescending { it.second }.map { it.first }
    }

    private fun searchCapsulesZeroNoise(
        parsed: ParsedQueryConcepts,
        capsules: List<RespiratoryCapsule>,
        maxEdits: Int
    ): List<RespiratoryCapsule> {
        if (parsed.rawTrimmed.isEmpty()) return capsules.take(8)
        val scored = capsules.mapNotNull { cap ->
            val primaryFields = buildList {
                addAll(cap.topics)
                if (cap.specialty.isNotBlank()) add(cap.specialty.replace('_', ' '))
                if (cap.topics.isEmpty()) {
                    add(extractLeadHeading(cap.summary))
                }
                if (parsed.isGenericBookQuery) add(cap.cleanSourceBookTitle)
            }
            val score = scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits)
            if (score > 0.0) cap to score else null
        }
        return scored.sortedWith(
            compareByDescending<Pair<RespiratoryCapsule, Double>> { it.second }
                .thenBy { it.first.page }
        ).map { it.first }
    }

    fun searchCalculatorsZeroNoise(
        query: String,
        calculators: List<UnifiedCalculatorItem>,
        maxEdits: Int = 2
    ): List<UnifiedCalculatorItem> = searchCalculatorsZeroNoise(parseQuery(query), calculators, maxEdits)

    private fun searchCalculatorsZeroNoise(
        parsed: ParsedQueryConcepts,
        calculators: List<UnifiedCalculatorItem>,
        maxEdits: Int
    ): List<UnifiedCalculatorItem> {
        if (calculators.isEmpty()) return emptyList()
        if (parsed.rawTrimmed.isEmpty()) return calculators.take(12)

        val recommendedIdsFromConcepts = parsed.matchedConcepts.flatMap { it.calculatorIds }.toSet()

        val scored = calculators.mapNotNull { item ->
            val def = item.definition
            val primaryFields = buildList {
                add(def.id.replace('_', ' '))
                add(def.abbreviation)
                add(def.nameEn)
                add(def.nameAr)
                addAll(item.searchAliases)
                item.respiratoryCategory?.let {
                    add(it.titleEn)
                    add(it.titleAr)
                }
            }
            var score = scorePrimaryFieldsOnly(parsed, primaryFields, maxEdits)
            if (def.id in recommendedIdsFromConcepts) {
                score += 14.0
            }
            if (score > 0.0) item to score else null
        }

        return scored.sortedByDescending { it.second }.map { it.first }
    }

    private fun parseQuery(rawQuery: String): ParsedQueryConcepts {
        val trimmed = rawQuery.trim()
        val normQuery = MedicalSearchAccelerator.normalizeClinicalText(trimmed)
        if (normQuery.isBlank()) {
            return ParsedQueryConcepts(trimmed, "", emptyList(), emptyList(), isGenericBookQuery = false)
        }

        val matchedConcepts = CLINICAL_CONCEPTS.filter { concept ->
            concept.triggers.any { trig ->
                val normTrig = MedicalSearchAccelerator.normalizeClinicalText(trig)
                normQuery == normTrig || containsWholePhraseOrStem(normQuery, normTrig)
            }
        }

        val tokens = MedicalSearchAccelerator.tokenizeNormalized(normQuery, includeLightStems = false)
            .filter { it.length >= 2 && it !in STOP_WORDS }

        val bookKeywords = setOf(
            "harrison", "davidson", "brunner", "marino", "egan", "mandell", "donn", "sinha", "springer",
            "هاريسون", "ديفيدسون", "برونر", "ماندل", "سبرينغر", "دون"
        )
        val isGenericBookQuery = tokens.any { tok -> bookKeywords.any { tok.contains(it) } }

        return ParsedQueryConcepts(
            rawTrimmed = trimmed,
            normQuery = normQuery,
            matchedConcepts = matchedConcepts,
            meaningfulTokens = tokens,
            isGenericBookQuery = isGenericBookQuery
        )
    }

    /**
     * Scores candidate document strictly against primary fields.
     * Returns 0.0 immediately if NO canonical clinical concept or required query token matches
     * the primary fields.
     */
    private fun scorePrimaryFieldsOnly(
        parsed: ParsedQueryConcepts,
        primaryFields: List<String>,
        maxEdits: Int
    ): Double {
        if (primaryFields.isEmpty()) return 0.0
        val normFields = primaryFields.map { MedicalSearchAccelerator.normalizeClinicalText(it) }
            .filter { it.isNotBlank() }
        if (normFields.isEmpty()) return 0.0

        val combinedPrimary = normFields.joinToString(" | ")
        val primaryTokens = normFields.flatMap {
            MedicalSearchAccelerator.tokenizeNormalized(it, includeLightStems = true)
        }.toSet()

        var score = 0.0

        // 1. Canonical Bilingual Clinical Concept matching (highest precision)
        if (parsed.matchedConcepts.isNotEmpty()) {
            var conceptHits = 0
            for (concept in parsed.matchedConcepts) {
                val matchedPhrase = concept.primaryKeywords.firstOrNull { kw ->
                    containsWholePhraseOrStem(combinedPrimary, kw)
                }
                if (matchedPhrase != null) {
                    conceptHits++
                    score += if (normFields.any { it == MedicalSearchAccelerator.normalizeClinicalText(matchedPhrase) }) {
                        28.0
                    } else {
                        20.0
                    }
                }
            }
            if (conceptHits == 0) {
                // If user queried a recognized disease concept (e.g. "asthma" / "الربو"), do NOT fall back to fuzzy substring noise!
                return 0.0
            }
            if (conceptHits == parsed.matchedConcepts.size) {
                score += 10.0
            }
            return score
        }

        // 2. Exact-Match First scoring on primary field
        if (parsed.normQuery.length >= 2) {
            if (normFields.any { it == parsed.normQuery }) {
                score += 36.0
            } else if (normFields.any { it.startsWith(parsed.normQuery) }) {
                score += 28.0
            } else if (parsed.normQuery.length >= 3 && containsWholePhraseOrStem(combinedPrimary, parsed.normQuery)) {
                score += 24.0
            }
        }

        // 3. Mandatory Disease Anchor + 100% Anchor Token Coverage on primary fields
        val tokens = parsed.meaningfulTokens
        if (tokens.isEmpty()) return score

        val anchorTokens = tokens.filter { it !in GENERIC_CLINICAL_MODIFIERS }
        val requiredTokens = anchorTokens.ifEmpty { tokens }

        var matchedRequiredCount = 0
        for (qTok in tokens) {
            val qStem = MedicalSearchAccelerator.lightStemArabicToken(qTok)
            val isRequired = qTok in requiredTokens
            val hitScore = when {
                qTok in primaryTokens || (qStem.length >= 2 && qStem in primaryTokens) -> 12.0
                qTok.length >= 6 && primaryTokens.any {
                    it.length >= 6 && MedicalSearchAccelerator.isTypoTolerantMatch(qTok, it, maxEdits.coerceAtMost(1))
                } -> 5.0
                else -> 0.0
            }
            if (hitScore > 0.0) {
                if (isRequired) {
                    matchedRequiredCount++
                    score += hitScore
                } else {
                    score += hitScore * 0.35
                }
            }
        }

        // Strict Mandatory Disease Anchor invariant:
        // Require 100% of core disease anchor tokens to match primary fields (zero OR-latching on generic words).
        if (matchedRequiredCount < requiredTokens.size) {
            return 0.0
        }
        return score
    }

    private fun extractLeadHeading(summary: String): String {
        val clean = summary.trim()
        if (clean.isEmpty()) return ""
        val firstLine = clean.substringBefore('\n').trim()
        val maxLen = firstLine.length.coerceAtMost(130)
        val endIdx = listOf(
            firstLine.indexOf(". "),
            firstLine.indexOf(" — "),
            firstLine.indexOf(": "),
            maxLen
        ).filter { it in 12..maxLen }.minOrNull() ?: maxLen
        return firstLine.substring(0, endIdx.coerceAtMost(firstLine.length)).trim()
    }

    private fun containsWholePhraseOrStem(haystackNormalized: String, rawNeedle: String): Boolean {
        val needle = MedicalSearchAccelerator.normalizeClinicalText(rawNeedle)
        if (needle.isEmpty()) return false
        if (haystackNormalized.contains(needle)) {
            // Verify word boundaries for short Latin acronyms like "pe", "hf", "cap", "copd"
            if (needle.length <= 5 && needle.all { it.isLetterOrDigit() }) {
                val boundaryRegex = Regex("(^|[^a-z0-9\\u0600-\\u06FF])${Regex.escape(needle)}([^a-z0-9\\u0600-\\u06FF]|$)")
                if (boundaryRegex.containsMatchIn(haystackNormalized)) return true
                // Also allow Arabic light-stemmed token match
                val needleStem = MedicalSearchAccelerator.lightStemArabicToken(needle)
                val tokens = MedicalSearchAccelerator.tokenizeNormalized(haystackNormalized, includeLightStems = true)
                return needle in tokens || (needleStem.length >= 2 && needleStem in tokens)
            }
            return true
        }
        val needleStem = MedicalSearchAccelerator.lightStemArabicToken(needle)
        if (needleStem.length >= 3 && !needleStem.contains(' ')) {
            val tokens = MedicalSearchAccelerator.tokenizeNormalized(haystackNormalized, includeLightStems = true)
            if (needleStem in tokens) return true
        }
        return false
    }

    private fun containsWholeToken(haystackNormalized: String, token: String): Boolean {
        val tokens = MedicalSearchAccelerator.tokenizeNormalized(haystackNormalized, includeLightStems = true)
        return token in tokens
    }

    private fun matchesScope(pearl: ClinicalKnowledgePearl, scope: ClinicalKnowledgeScope): Boolean =
        when (scope) {
            ClinicalKnowledgeScope.ALL -> true
            ClinicalKnowledgeScope.HARRISON_VAULT ->
                pearl.sourceVault == ClinicalVaultSource.HARRISON || pearl.isHarrison
            ClinicalKnowledgeScope.DAVIDSON_VAULT ->
                pearl.sourceVault == ClinicalVaultSource.DAVIDSON
            ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT ->
                pearl.sourceVault == ClinicalVaultSource.MANDELL
            ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT ->
                pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                    pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER
            ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT ->
                pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING
            ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS ->
                pearl.categoryTag.name in setOf("TREATMENT", "DIAGNOSIS", "MANAGEMENT", "PROTOCOL", "DRUG")
        }

    private fun matchesSpecialty(pearl: ClinicalKnowledgePearl, specialty: ClinicalSpecialtyFacet): Boolean {
        if (specialty == ClinicalSpecialtyFacet.ALL) return true
        if (specialty == ClinicalSpecialtyFacet.NURSING_NANDA) {
            return pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING
        }
        val text = "${pearl.chapter} ${pearl.keyword} ${extractLeadHeading(pearl.summary)}".lowercase()
        return when (specialty) {
            ClinicalSpecialtyFacet.ALL -> true
            ClinicalSpecialtyFacet.INTERNAL_MEDICINE ->
                pearl.isHarrison || pearl.sourceVault == ClinicalVaultSource.DAVIDSON ||
                    pearl.sourceVault == ClinicalVaultSource.MANDELL || text.contains("internal medicine")
            ClinicalSpecialtyFacet.CARDIOLOGY ->
                text.contains("cardio") || text.contains("heart failure") || text.contains("hypertension") ||
                    text.contains("endocarditis")
            ClinicalSpecialtyFacet.RESPIRATORY ->
                pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                    pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                    text.contains("respirat") || text.contains("copd") || text.contains("ards") ||
                    text.contains("asthma") || text.contains("pneumonia") || text.contains("ventilation") ||
                    text.contains("hfov") || text.contains("pards") || text.contains("surfactant") ||
                    text.contains("pphn") || text.contains("bpd") || text.contains("extubation") || text.contains("stridor")
            ClinicalSpecialtyFacet.CRITICAL_CARE_SEPSIS ->
                pearl.sourceVault == ClinicalVaultSource.MANDELL ||
                    pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                    text.contains("critical care") || text.contains("icu") || text.contains("sepsis") || text.contains("shock")
            ClinicalSpecialtyFacet.INFECTIOUS_DISEASES ->
                pearl.sourceVault == ClinicalVaultSource.MANDELL ||
                    text.contains("infect") || text.contains("endocarditis") || text.contains("sepsis") ||
                    text.contains("difficile") || text.contains("neutropenia") || text.contains("fasciitis")
            ClinicalSpecialtyFacet.NEONATAL_PEDIATRICS ->
                pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                    pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                    text.contains("neonat") || text.contains("pediatric") || text.contains("newborn") ||
                    text.contains("pards") || text.contains("palicc") || text.contains("pphn") ||
                    text.contains("lisa") || text.contains("bpd") || text.contains("hfov")
            ClinicalSpecialtyFacet.ENDOCRINE_RENAL ->
                text.contains("diabet") || text.contains("dka") || text.contains("renal") || text.contains("kidney")
            ClinicalSpecialtyFacet.NURSING_NANDA -> false
        }
    }
}
