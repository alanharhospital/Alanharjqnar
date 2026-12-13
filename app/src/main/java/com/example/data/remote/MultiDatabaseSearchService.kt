package com.example.data.remote

import android.util.Log
import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.local.SyncLogDao
import com.example.data.local.SyncLogEntity
import com.example.data.repository.ClinicalErrorMapper
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.Locale
import java.net.UnknownHostException

private const val TAG = "MultiDatabaseSearch"

enum class SourceStatusState {
    OK,
    EMPTY,
    FAILED
}

enum class SourceFailureReason {
    NONE,
    NETWORK,
    RATE_LIMIT,
    SERVER,
    OTHER
}

data class SourceQueryStatus(
    val sourceName: String,
    val state: SourceStatusState,
    val itemCount: Int = 0,
    val failureReason: SourceFailureReason = SourceFailureReason.NONE,
    val message: String = ""
)

data class MultiDatabaseSearchOutcome(
    val articles: List<ResearchArticle> = emptyList(),
    val sourceStatuses: List<SourceQueryStatus> = emptyList(),
    val lastError: Throwable? = null
) {
    val totalSourcesQueried: Int get() = sourceStatuses.size
    val failedSources: List<SourceQueryStatus> get() = sourceStatuses.filter { it.state == SourceStatusState.FAILED }
    val allSourcesFailed: Boolean get() = sourceStatuses.isNotEmpty() && failedSources.size == sourceStatuses.size
    val anySourceFailed: Boolean get() = failedSources.isNotEmpty()
    val allSourcesHealthy: Boolean get() = sourceStatuses.isNotEmpty() && failedSources.isEmpty()
}

private data class SourceFetchResult(
    val articles: List<ResearchArticle>,
    val status: SourceQueryStatus,
    val error: Throwable? = null
)

enum class EvidenceBadgeType(
    val labelEn: String,
    val labelAr: String
) {
    PRACTICE_GUIDELINE("Practice Guideline", "إرشاد سريري معتمد"),
    MEDICAL_BOOK_CHAPTER("Medical Book / StatPearls", "كتاب طبي / فصل مرجعي"),
    SYSTEMATIC_REVIEW("Systematic Review / Meta-Analysis", "مراجعة منهجية"),
    RCT_CLINICAL_TRIAL("RCT / Clinical Trial", "تجربة سريرية عشوائية"),
    CLINICAL_STUDY("Peer-Reviewed Study", "دراسة محكّمة")
}

class MultiDatabaseSearchService(
    private val clients: AcademicNetworkClients,
    private val cachedArticleDao: CachedArticleDao,
    private val syncLogDao: SyncLogDao
) {
    companion object {
        val SEARCHABLE_DATABASE_NAMES: List<String> = listOf(
            "PubMed", "Europe PMC", "OpenAlex", "Semantic Scholar", "Crossref", "DOAJ"
        )
        val ALL_SOURCE_NAMES: List<String> = SEARCHABLE_DATABASE_NAMES + "Unpaywall"

        const val BOOK_AND_GLOBAL_REVIEWS_PT_FILTER =
            "(\"Book and Documents\"[pt] OR \"Systematic Review\"[pt] OR \"Review\"[pt])"

        private val CLINICAL_STOP_WORDS = setOf(
            "and", "or", "not", "the", "a", "an", "in", "on", "of", "for", "with", "to", "by", "from", "at", "vs"
        )

        private val KNOWN_CLINICAL_PHRASES = listOf(
            "mechanical ventilation",
            "acute respiratory distress syndrome",
            "septic shock",
            "high flow nasal cannula",
            "noninvasive ventilation",
            "non-invasive ventilation",
            "pulmonary embolism",
            "acute kidney injury",
            "Extracorporeal membrane oxygenation",
            "status epilepticus",
            "diabetic ketoacidosis",
            "intensive care",
            "critical care",
            "respiratory failure",
            "ventilator associated pneumonia",
            "community acquired pneumonia",
            "heart failure",
            "cardiac arrest",
            "driving pressure",
            "prone positioning",
            "tidal volume",
            "fluid resuscitation"
        )

        private val CLINICAL_ACRONYM_EXPANSIONS = mapOf(
            "ards" to "acute respiratory distress syndrome",
            "copd" to "chronic obstructive pulmonary disease",
            "hfnc" to "high flow nasal cannula",
            "niv" to "noninvasive ventilation",
            "vap" to "ventilator associated pneumonia",
            "ecmo" to "extracorporeal membrane oxygenation",
            "aki" to "acute kidney injury",
            "dka" to "diabetic ketoacidosis",
            "pe" to "pulmonary embolism",
            "crrt" to "continuous renal replacement therapy"
        )

        /**
         * Batch 18 (scientific-search-query-builder):
         * Bilingual Arabic/English to standard MeSH / [Title/Abstract] medical dictionary.
         */
        private val BILINGUAL_CLINICAL_MESH_MAP: List<Pair<List<String>, List<String>>> = listOf(
            listOf("مرض السكري", "السكري", "سكر الدم", "حماض كيتوني سكري", "diabetes", "diabetes mellitus") to
                listOf("\"Diabetes Mellitus\"[MeSH Terms]", "\"diabetes mellitus\"[Title/Abstract]", "\"diabetic ketoacidosis\"[Title/Abstract]", "\"glycemic control\"[Title/Abstract]"),
            listOf("الربو", "ربو شعبي", "ربو قصبي", "نوبة ربو", "asthma", "acute asthma", "status asthmaticus") to
                listOf("\"Asthma\"[MeSH Terms]", "\"asthma\"[Title/Abstract]", "\"status asthmaticus\"[Title/Abstract]", "\"bronchial asthma\"[Title/Abstract]"),
            listOf("فشل تنفسي", "قصور تنفسي", "ضائقة تنفسية", "متلازمة الضائقة التنفسية", "respiratory failure") to
                listOf("\"Respiratory Insufficiency\"[MeSH Terms]", "\"respiratory failure\"[Title/Abstract]", "\"acute respiratory failure\"[Title/Abstract]", "\"acute respiratory distress syndrome\"[Title/Abstract]"),
            listOf("إنتان", "انتان", "تسمم الدم", "صدمة إنتانية", "صدمة انتانية", "sepsis", "septic shock") to
                listOf("\"Sepsis\"[MeSH Terms]", "\"sepsis\"[Title/Abstract]", "\"septic shock\"[Title/Abstract]"),
            listOf("جلطة رئوية", "انصمام رئوي", "انسداد رئوي", "خثرة رئوية", "pulmonary embolism") to
                listOf("\"Pulmonary Embolism\"[MeSH Terms]", "\"pulmonary embolism\"[Title/Abstract]", "\"venous thromboembolism\"[Title/Abstract]"),
            listOf("قصور القلب", "فشل القلب", "وذمة رئوية", "heart failure", "cardiogenic pulmonary edema") to
                listOf("\"Heart Failure\"[MeSH Terms]", "\"heart failure\"[Title/Abstract]", "\"acute heart failure\"[Title/Abstract]"),
            listOf("التهاب رئوي", "ذات الرئة", "الالتهاب الرئوي", "pneumonia", "cap", "vap") to
                listOf("\"Pneumonia\"[MeSH Terms]", "\"pneumonia\"[Title/Abstract]", "\"community-acquired pneumonia\"[Title/Abstract]", "\"ventilator-associated pneumonia\"[Title/Abstract]"),
            listOf("انسداد رئوي مزمن", "سدة رئوية", "تفاقم الانسداد الرئوي", "copd") to
                listOf("\"Pulmonary Disease, Chronic Obstructive\"[MeSH Terms]", "\"chronic obstructive pulmonary disease\"[Title/Abstract]", "\"COPD\"[Title/Abstract]"),
            listOf("تهوية ميكانيكية", "تنفس صناعي", "جهاز التنفس", "فطام التنفس", "mechanical ventilation", "ventilator weaning") to
                listOf("\"Respiration, Artificial\"[MeSH Terms]", "\"mechanical ventilation\"[Title/Abstract]", "\"lung-protective ventilation\"[Title/Abstract]"),
            listOf("قصور كلوي", "فشل كلوي", "إصابة الكلى الحادة", "تصفية الكرياتينين", "acute kidney injury", "renal failure") to
                listOf("\"Acute Kidney Injury\"[MeSH Terms]", "\"acute kidney injury\"[Title/Abstract]", "\"renal replacement therapy\"[Title/Abstract]"),
            listOf("ارتفاع ضغط الدم", "ارتفاع التوتر الرئوي", "hypertension", "pulmonary hypertension") to
                listOf("\"Hypertension\"[MeSH Terms]", "\"hypertension\"[Title/Abstract]", "\"pulmonary hypertension\"[Title/Abstract]"),
            listOf("أمراض الكبد", "امراض الكبد", "تليف الكبد", "تشمع الكبد", "فشل كبدي", "التهاب الكبد", "الكبد", "liver disease", "cirrhosis", "acute liver failure") to
                listOf("\"Liver Diseases\"[MeSH Terms]", "\"liver disease\"[Title/Abstract]", "\"liver cirrhosis\"[Title/Abstract]", "\"acute liver failure\"[Title/Abstract]")
        )

        /**
         * Batch 14: Builds a PubMed & NCBI Bookshelf / StatPearls query for medical books, chapters, and major reference reviews.
         */
        fun buildBooksAndGlobalReviewsQuery(rawQuery: String): String {
            val baseBoolean = expandAndBuildClinicalQuery(rawQuery)
            return if (baseBoolean.contains("\"Book and Documents\"[pt]", ignoreCase = true)) {
                baseBoolean
            } else {
                "($baseBoolean) AND $BOOK_AND_GLOBAL_REVIEWS_PT_FILTER"
            }
        }

        fun classifyEvidenceBadge(article: ResearchArticle): EvidenceBadgeType {
            val combined = "${article.publicationType} ${article.title} ${article.journal} ${article.keywords.joinToString(" ")}".lowercase()
            return when {
                combined.contains("book") || combined.contains("bookshelf") ||
                    combined.contains("statpearls") || combined.contains("chapter") ||
                    combined.contains("monograph") ->
                    EvidenceBadgeType.MEDICAL_BOOK_CHAPTER
                combined.contains("guideline") || combined.contains("consensus") ||
                    combined.contains("practice parameter") || combined.contains("position statement") ->
                    EvidenceBadgeType.PRACTICE_GUIDELINE
                combined.contains("systematic review") || combined.contains("meta-analysis") ||
                    combined.contains("meta analysis") || combined.contains("cochrane") ->
                    EvidenceBadgeType.SYSTEMATIC_REVIEW
                combined.contains("randomized") || combined.contains("randomised") ||
                    combined.contains("clinical trial") || combined.contains("rct") ||
                    combined.contains("placebo-controlled") ->
                    EvidenceBadgeType.RCT_CLINICAL_TRIAL
                else -> EvidenceBadgeType.CLINICAL_STUDY
            }
        }

        /**
         * Translates Arabic medical queries into English clinical terms for non-PubMed databases
         * (EuropePMC, OpenAlex, Crossref, Semantic Scholar, DOAJ) while preserving English queries.
         * Never injects unrelated fallback topics (e.g. respiratory/ARDS) on blank or unmatched queries.
         */
        fun translateArabicToEnglishClinicalTerms(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) return ""
            val hasArabic = trimmed.any { it in '\u0600'..'\u06FF' }
            if (!hasArabic) {
                // Latin input: apply the clinical typo/phonetic tolerance tier.
                val resilient = com.example.core.search.ClinicalSearchResilience.resolve(trimmed)
                if (resilient.wasCorrected && resilient.canonical.isNotBlank()) {
                    return "$trimmed ${resilient.canonical}".replace(Regex("\\s+"), " ").trim()
                }
                return trimmed
            }

            val matchedEnglish = mutableListOf<String>()
            var remaining = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(trimmed)
            for ((triggers, _) in BILINGUAL_CLINICAL_MESH_MAP) {
                val enCandidates = triggers.filter { !it.any { c -> c in '\u0600'..'\u06FF' } }
                for (trig in triggers) {
                    if (trig.any { it in '\u0600'..'\u06FF' }) {
                        val normTrig = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(trig)
                        if (normTrig.isNotBlank() && remaining.contains(normTrig)) {
                            matchedEnglish += enCandidates
                            remaining = remaining.replace(normTrig, " ")
                        }
                    }
                }
            }
            val englishTokens = remaining.split(Regex("[^a-zA-Z0-9-]+")).filter { it.length >= 2 }
            val allTerms = (matchedEnglish + englishTokens).distinct()
            return if (allTerms.isNotEmpty()) {
                allTerms.joinToString(" ")
            } else {
                com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(trimmed)
            }
        }

        /**
         * Builds a TITLE-scoped Europe PMC query without mutating AcademicNetworkClients.kt.
         * Example: "acute liver failure" -> (TITLE:"acute" AND TITLE:"liver" AND TITLE:"failure")
         */
        fun buildEuropePmcScopedQuery(rawQuery: String): String {
            val translated = translateArabicToEnglishClinicalTerms(rawQuery).trim()
            if (translated.isBlank()) return ""
            if (translated.contains("TITLE:", ignoreCase = true)) return translated
            val ptIdx = translated.indexOf("AND (\"Practice Guideline\"[pt]", ignoreCase = true)
            val core = if (ptIdx >= 0) translated.substring(0, ptIdx).trim() else translated
            val tokens = core.lowercase()
                .replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s-]"), " ")
                .split(Regex("\\s+"))
                .map { it.trim('-') }
                .filter { it.length >= 2 && it !in CLINICAL_STOP_WORDS }
                .distinct()
            if (tokens.isEmpty()) return "TITLE:\"$core\""
            val anchors = tokens.filter { it !in com.example.core.search.ClinicalZeroNoiseSearchEngine.GENERIC_CLINICAL_MODIFIERS }
            val scopedTerms = (anchors.ifEmpty { tokens }).take(4)
            return if (scopedTerms.size == 1) {
                "TITLE:\"${scopedTerms.first()}\""
            } else {
                scopedTerms.joinToString(prefix = "(", postfix = ")", separator = " AND ") { "TITLE:\"$it\"" }
            }
        }

        /**
         * Batch 18 (scientific-search-query-builder):
         * Bilingual (Arabic/English) Smart Medical Query Expander that maps Arabic & English disease queries
         * to standardized MeSH / [Title/Abstract] Boolean expressions.
         */
        fun expandAndBuildClinicalQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) return buildClinicalQuery(trimmed)
            // Tier 2/3 clinical tolerance: never send a raw typo to PubMed.
            val resilient = com.example.core.search.ClinicalSearchResilience.resolve(trimmed)
            if (shouldUseConceptBoolean(resilient)) {
                return resilient.booleanQuery
            }
            val effective = resilient.canonical.ifBlank { trimmed }
            val norm = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(effective)
            val matchedGroups = mutableListOf<String>()
            for ((triggers, meshClauses) in BILINGUAL_CLINICAL_MESH_MAP) {
                if (triggers.any { t ->
                        val tNorm = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(t)
                        norm == tNorm || (t.any { c -> c in '\u0600'..'\u06FF' } && norm.contains(tNorm))
                    }) {
                    matchedGroups += "(${meshClauses.joinToString(" OR ")})"
                }
            }
            if (matchedGroups.isNotEmpty()) {
                return matchedGroups.distinct().joinToString(" AND ")
            }
            return buildClinicalQuery(effective)
        }

        /**
         * Batch 18 (scientific-search-query-builder):
         * Converts a free-text clinical query (Arabic or English, e.g., "مرض السكري", "asthma",
         * "mechanical ventilation and ards") into a structured PubMed Boolean expression constrained by [Title/Abstract].
         */
        fun buildClinicalQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) return ""
            if (trimmed.contains("[Title/Abstract]", ignoreCase = true) ||
                trimmed.contains("[tiab]", ignoreCase = true) ||
                trimmed.contains("[Title]", ignoreCase = true) ||
                trimmed.contains("[MeSH", ignoreCase = true)
            ) {
                return trimmed
            }

            // Preserve any trailing PubMed publication-type filter such as AND ("Practice Guideline"[pt] ...)
            val ptFilterIdx = trimmed.indexOf("AND (\"Practice Guideline\"[pt]", ignoreCase = true)
            val corePart = if (ptFilterIdx >= 0) {
                trimmed.substring(0, ptFilterIdx).trim().removeSurrounding("(", ")").trim()
            } else {
                trimmed
            }
            val ptFilterSuffix = if (ptFilterIdx >= 0) " " + trimmed.substring(ptFilterIdx).trim() else ""

            val normalized = corePart.lowercase()
                .replace(Regex("[,;]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            // Check bilingual Arabic/English MeSH expansion first when Arabic characters appear
            val hasArabic = normalized.any { it in '\u0600'..'\u06FF' }
            if (hasArabic) {
                val arabicClauses = mutableListOf<String>()
                for ((triggers, meshTerms) in BILINGUAL_CLINICAL_MESH_MAP) {
                    if (triggers.any { t -> normalized.contains(t.lowercase()) }) {
                        arabicClauses += "(${meshTerms.distinct().joinToString(" OR ")})"
                    }
                }
                if (arabicClauses.isNotEmpty()) {
                    return arabicClauses.distinct().joinToString(" AND ") + ptFilterSuffix
                }
            }

            // Split on explicit boolean " and " or extract recognized clinical phrases + remaining terms
            val rawSegments = normalized.split(Regex("\\band\\b"))
                .map { it.trim() }
                .filter { it.isNotBlank() }

            val clauses = mutableListOf<String>()

            fun buildClauseForTermOrPhrase(segment: String): List<String> {
                var remaining = segment
                val localClauses = mutableListOf<String>()

                for (phrase in KNOWN_CLINICAL_PHRASES) {
                    val pLow = phrase.lowercase()
                    if (remaining.contains(pLow)) {
                        localClauses += "\"$pLow\"[Title/Abstract]"
                        remaining = remaining.replace(pLow, " ").trim()
                    }
                }

                // Also check single-concept English MeSH expansions (e.g. "asthma", "diabetes")
                for ((triggers, meshTerms) in BILINGUAL_CLINICAL_MESH_MAP) {
                    val matchedTrigger = triggers.firstOrNull { !it.any { c -> c in '\u0600'..'\u06FF' } && remaining == it.lowercase() }
                    if (matchedTrigger != null) {
                        localClauses += "(${meshTerms.distinct().joinToString(" OR ")})"
                        remaining = ""
                    }
                }

                val tokens = remaining.split(Regex("[^a-z0-9\\u0600-\\u06FF-]+"))
                    .map { it.trim('-') }
                    .filter { it.length >= 2 && it !in CLINICAL_STOP_WORDS }

                if (tokens.size >= 2 && localClauses.isEmpty() && segment.split(" ").size in 2..3) {
                    val joined = tokens.joinToString(" ")
                    localClauses += "\"$joined\"[Title/Abstract]"
                } else {
                    for (tok in tokens) {
                        val expansion = CLINICAL_ACRONYM_EXPANSIONS[tok]
                        if (expansion != null) {
                            localClauses += "(\"$tok\"[Title/Abstract] OR \"$expansion\"[Title/Abstract])"
                        } else {
                            localClauses += "\"$tok\"[Title/Abstract]"
                        }
                    }
                }
                return localClauses
            }

            for (seg in rawSegments) {
                clauses += buildClauseForTermOrPhrase(seg)
            }

            if (clauses.isEmpty()) {
                return "\"$corePart\"[Title/Abstract]$ptFilterSuffix"
            }

            val booleanCore = if (clauses.size == 1) {
                clauses.first()
            } else {
                clauses.distinct().joinToString(" AND ")
            }
            return "$booleanCore$ptFilterSuffix"
        }

        /**
         * EMERGENCY RESTORATION — Tier-2/3 clinical tolerance entry points.
         *
         * Resolves a raw user query through [ClinicalSearchResilience] so that a simple typo such as
         * "maycardi infraction" is canonicalised to "myocardial infarction" BEFORE the PubMed /
         * Europe PMC Boolean expression is built. Returns the untouched query when nothing matches.
         */
        fun resolveResilientQuery(rawQuery: String): com.example.core.search.ResilientClinicalQuery =
            com.example.core.search.ClinicalSearchResilience.resolve(rawQuery)

        /**
         * Builds a typo-tolerant, concept-expanded PubMed query. When the query resolves to a
         * curated clinical concept (e.g. myocardial infarction / STEMI / NSTEMI), the Boolean
         * expression unions the whole synonym family so the registry returns Harrison's & Davidson's
         * decks instead of an empty white screen.
         */
        fun buildResilientClinicalQuery(rawQuery: String): String {
            val resolved = resolveResilientQuery(rawQuery)
            if (shouldUseConceptBoolean(resolved)) {
                return resolved.booleanQuery
            }
            val base = resolved.canonical.ifBlank { rawQuery }
            return buildClinicalQuery(base)
        }

        /**
         * A concept Boolean expression replaces the literal query only when the query was actually
         * CANONICALISED (typo/phonetic correction or root/synonym expansion). A correctly spelled
         * query keeps the existing bilingual MeSH expander, so "asthma" still resolves through
         * [BILINGUAL_CLINICAL_MESH_MAP] exactly as before.
         */
        fun shouldUseConceptBoolean(resolved: com.example.core.search.ResilientClinicalQuery): Boolean {
            if (resolved.concept == null) return false
            if (resolved.booleanQuery.isBlank()) return false
            return when (resolved.tier) {
                com.example.core.search.ClinicalSearchTier.TYPO_TOLERANT -> true
                com.example.core.search.ClinicalSearchTier.SYNONYM_ROOT -> true
                else -> false
            }
        }

        /**
         * Extracts normalized clinical search tokens from a raw query (including Arabic->English expansion) for BM25F scoring.
         */
        fun extractClinicalQueryTerms(rawQuery: String): List<String> {
            val ptIdx = rawQuery.indexOf("AND (\"Practice Guideline\"[pt]", ignoreCase = true)
            val base = if (ptIdx >= 0) rawQuery.substring(0, ptIdx) else rawQuery
            val englishExpanded = if (base.any { it in '\u0600'..'\u06FF' }) {
                "$base ${translateArabicToEnglishClinicalTerms(base)}"
            } else {
                base
            }
            val cleaned = englishExpanded.lowercase()
                .replace("[title/abstract]", " ")
                .replace("[tiab]", " ")
                .replace("[pt]", " ")
            return cleaned.split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
                .filter { it.length >= 2 && it !in CLINICAL_STOP_WORDS && it != "tiab" && it != "pt" }
                .distinct()
        }

        /**
         * Canonical unique key for deduplication, LazyColumn keys, and detail matching:
         * 1) Normalized DOI (lowercase, stripped of URL prefixes),
         * 2) Normalized PMID,
         * 3) Full normalized title (lowercase alphanumeric without punctuation).
         */
        fun normalizeDoi(rawDoi: String): String {
            return rawDoi.trim()
                .lowercase()
                .removePrefix("https://doi.org/")
                .removePrefix("http://doi.org/")
                .removePrefix("doi:")
                .trim()
        }

        fun normalizeTitleKey(rawTitle: String): String {
            return rawTitle.trim()
                .lowercase()
                .replace(Regex("[^a-z0-9\\u0600-\\u06FF]"), "")
        }

        fun canonicalArticleKey(article: ResearchArticle): String {
            val normDoi = normalizeDoi(article.doi)
            val normPmid = article.pmid.trim()
            val normTitle = normalizeTitleKey(article.title)
            return when {
                normDoi.isNotBlank() -> "doi:$normDoi"
                normPmid.isNotBlank() -> "pmid:$normPmid"
                normTitle.isNotBlank() -> "title:$normTitle"
                else -> article.articleKey.ifBlank { "id:${article.title.hashCode()}" }
            }
        }

        private fun parseSortablePublicationYearAndDate(pubDate: String): String {
            val trimmed = pubDate.trim()
            val isoMatch = Regex("((?:19|20)\\d{2})(?:-(\\d{1,2}))?(?:-(\\d{1,2}))?").find(trimmed)
            if (isoMatch != null) {
                val y = isoMatch.groupValues[1]
                val m = isoMatch.groupValues[2].ifBlank { "01" }.padStart(2, '0')
                val d = isoMatch.groupValues[3].ifBlank { "01" }.padStart(2, '0')
                return "$y-$m-$d"
            }
            return "0000-01-01"
        }

        /**
         * Hardened Field-Weighted BM25F + Mandatory Title/Keyword Anchor + Recency:
         * - Bans Levenshtein matching for tokens < 6 chars (maxEdits = 1 only for >= 6 chars).
         * - Removes unrestricted `startsWith` matching.
         * - Requires Title or Keywords match (`tfTitle > 0 || tfKeywords > 0`); incidental
         *   abstract-only occurrences return `0.0` (with NO recencyBoost added).
         * - Enforces Mandatory Disease Anchor (100% of core non-generic anchor tokens must hit Title/Keywords).
         */
        fun computeBm25fAndRecencyScore(
            article: ResearchArticle,
            rawQuery: String,
            currentYear: Int = 2026
        ): Double {
            val ptIdx = rawQuery.indexOf("AND (\"Practice Guideline\"[pt]", ignoreCase = true)
            val baseQuery = (if (ptIdx >= 0) rawQuery.substring(0, ptIdx) else rawQuery).trim()
            if (baseQuery.isBlank()) return 1.0

            val hasArabic = baseQuery.any { it in '\u0600'..'\u06FF' }
            val translatedQuery = if (hasArabic) translateArabicToEnglishClinicalTerms(baseQuery) else baseQuery
            val effectiveQuery = if (hasArabic && translatedQuery.any { it in 'a'..'z' || it in 'A'..'Z' }) {
                translatedQuery
            } else {
                baseQuery
            }

            val cleanedQuery = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(effectiveQuery)
                .replace("[title/abstract]", " ")
                .replace("[title]", " ")
                .replace("[tiab]", " ")
                .replace("[pt]", " ")
            val terms = cleanedQuery.split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
                .filter { it.length >= 2 && it !in CLINICAL_STOP_WORDS && it != "tiab" && it != "pt" }
                .distinct()
            if (terms.isEmpty()) return 1.0

            val titleNorm = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(article.title)
            val abstractNorm = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(article.abstractText)
            val keywordsNorm = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText(
                article.keywords.joinToString(" ")
            )

            val titleTokens = com.example.core.search.MedicalSearchAccelerator.tokenizeNormalized(titleNorm, includeLightStems = true)
            val abstractTokens = com.example.core.search.MedicalSearchAccelerator.tokenizeNormalized(abstractNorm, includeLightStems = true)
            val keywordTokens = com.example.core.search.MedicalSearchAccelerator.tokenizeNormalized(keywordsNorm, includeLightStems = true)

            fun tokenMatchesTerm(candidate: String, term: String, termStem: String): Boolean {
                if (candidate == term) return true
                if (termStem.length >= 3 && candidate == termStem) return true
                if (term.length >= 6 && candidate.length >= 6 &&
                    com.example.core.search.MedicalSearchAccelerator.isTypoTolerantMatch(term, candidate, maxEdits = 1)
                ) {
                    return true
                }
                return false
            }

            val k1 = 1.5
            val b = 0.75
            val avgTitleLen = 14.0
            val avgAbstractLen = 160.0
            val avgKeywordLen = 12.0

            val wTitle = 3.5
            val wKeywords = 2.0
            val wAbstract = 1.0

            val genericModifiers = com.example.core.search.ClinicalZeroNoiseSearchEngine.GENERIC_CLINICAL_MODIFIERS
            val anchorTerms = terms.filter { it !in genericModifiers }
            val requiredTerms = anchorTerms.ifEmpty { terms }

            var bm25fScore = 0.0
            var matchedPrimaryTermCount = 0
            var matchedRequiredPrimaryCount = 0

            for (term in terms) {
                val termStem = com.example.core.search.MedicalSearchAccelerator.lightStemArabicToken(term)
                val expanded = CLINICAL_ACRONYM_EXPANSIONS[term]
                val tfTitle = titleTokens.count { tokenMatchesTerm(it, term, termStem) } +
                    (if (expanded != null && titleNorm.contains(expanded)) 2 else 0)
                val tfKeywords = keywordTokens.count { tokenMatchesTerm(it, term, termStem) } +
                    (if (expanded != null && keywordsNorm.contains(expanded)) 1 else 0)
                val tfAbstract = abstractTokens.count { tokenMatchesTerm(it, term, termStem) } +
                    (if (expanded != null && abstractNorm.contains(expanded)) 2 else 0)

                val matchedInPrimary = tfTitle > 0 || tfKeywords > 0
                if (matchedInPrimary) {
                    matchedPrimaryTermCount++
                    if (term in requiredTerms) {
                        matchedRequiredPrimaryCount++
                    }
                }

                val normTitle = if (tfTitle > 0) {
                    wTitle * (tfTitle.toDouble() / (1.0 - b + b * (titleTokens.size.coerceAtLeast(1) / avgTitleLen)))
                } else 0.0
                val normKeywords = if (tfKeywords > 0) {
                    wKeywords * (tfKeywords.toDouble() / (1.0 - b + b * (keywordTokens.size.coerceAtLeast(1) / avgKeywordLen)))
                } else 0.0
                val normAbstract = if (tfAbstract > 0 && matchedInPrimary) {
                    // Abstract reinforces an already primary-matched term, never substitutes for Title/Keywords
                    wAbstract * (tfAbstract.toDouble() / (1.0 - b + b * (abstractTokens.size.coerceAtLeast(1) / avgAbstractLen)))
                } else 0.0

                val pseudoTf = normTitle + normKeywords + normAbstract
                if (pseudoTf > 0.0) {
                    val idf = 1.6
                    bm25fScore += idf * ((pseudoTf * (k1 + 1.0)) / (pseudoTf + k1))
                }
            }

            // Strictly reject abstract-only mentions or missing Mandatory Disease Anchors (returns 0.0 with NO recencyBoost)
            if (matchedPrimaryTermCount == 0 || matchedRequiredPrimaryCount < requiredTerms.size) {
                return 0.0
            }

            // Phrase & multi-term co-occurrence bonus
            for (phrase in KNOWN_CLINICAL_PHRASES) {
                val pLow = phrase.lowercase()
                if (effectiveQuery.lowercase().contains(pLow)) {
                    if (titleNorm.contains(pLow)) bm25fScore += 4.5
                    else if (keywordsNorm.contains(pLow)) bm25fScore += 2.5
                }
            }

            val coverageRatio = matchedPrimaryTermCount.toDouble() / terms.size.toDouble()
            val coverageMultiplier = when {
                coverageRatio >= 0.999 -> 1.0
                terms.size >= 2 -> 0.55 + 0.45 * coverageRatio
                else -> 1.0
            }
            bm25fScore *= coverageMultiplier

            // Recency boost (0.0 to 2.5 points) ONLY for verified primary-matched articles
            val yearMatch = Regex("(19|20)\\d{2}").find(article.publicationDate)?.value?.toIntOrNull()
            val recencyBoost = if (yearMatch != null) {
                val ageYears = (currentYear - yearMatch).coerceAtLeast(0)
                (2.5 / (1.0 + 0.35 * ageYears))
            } else {
                0.2
            }

            return bm25fScore + recencyBoost
        }

        /**
         * Ranks articles by BM25F + Recency and STRICTLY filters out non-matching publications (score == 0.0).
         * Returns `emptyList()` when no article achieves a positive Title/Keyword anchor score — NEVER falls back to `scored`.
         */
        fun rankAndFilterByBm25f(
            articles: List<ResearchArticle>,
            rawQuery: String,
            currentYear: Int = 2026
        ): List<ResearchArticle> {
            if (articles.isEmpty()) return emptyList()
            val terms = extractClinicalQueryTerms(rawQuery)
            if (terms.isEmpty()) return articles

            val scored = articles.map { article ->
                article to computeBm25fAndRecencyScore(article, rawQuery, currentYear)
            }
            val relevant = scored.filter { it.second > 0.0 }
            if (relevant.isEmpty()) return emptyList()
            return relevant.sortedWith(
                compareByDescending<Pair<ResearchArticle, Double>> { it.second }
                    .thenByDescending { parseSortablePublicationYearAndDate(it.first.publicationDate) }
            ).map { it.first }
        }

        private fun isPlaceholderAbstract(text: String): Boolean {
            val t = text.trim()
            return t.isBlank() ||
                t.startsWith("Abstract not provided", ignoreCase = true) ||
                t.startsWith("Peer-reviewed publication indexed", ignoreCase = true)
        }

        private fun recordCoherenceScore(article: ResearchArticle): Int {
            var score = 0
            if (!isPlaceholderAbstract(article.abstractText)) {
                score += 100 + article.abstractText.length.coerceAtMost(400) / 10
            }
            if (article.title.isNotBlank() && !article.title.equals("Untitled Publication", ignoreCase = true)) score += 40
            if (article.publisherUrl.isNotBlank()) score += 25
            if (article.doi.isNotBlank()) score += 20
            if (article.pmid.isNotBlank()) score += 20
            if (article.pdfUrl.isNotBlank()) score += 15
            if (article.sourceDatabase == "PubMed" || article.sourceDatabase == "Europe PMC") score += 10
            return score
        }

        fun deduplicateArticles(articles: List<ResearchArticle>): List<ResearchArticle> {
            val byKey = LinkedHashMap<String, ResearchArticle>()
            for (rawItem in articles) {
                val isBookshelfOrStatPearls = rawItem.journal.contains("StatPearls", ignoreCase = true) ||
                    rawItem.journal.contains("Bookshelf", ignoreCase = true) ||
                    rawItem.publicationType.contains("Book", ignoreCase = true)
                val derivedPdfUrl = when {
                    rawItem.pdfUrl.isNotBlank() -> rawItem.pdfUrl
                    rawItem.pmcid.startsWith("PMC", ignoreCase = true) ->
                        "https://europepmc.org/backend/ptpmcrender.fcgi?accid=${rawItem.pmcid.uppercase()}&blobtype=pdf"
                    else -> ""
                }
                val normDoi = normalizeDoi(rawItem.doi)
                val normPmid = rawItem.pmid.trim()
                val prepared = rawItem.copy(
                    doi = normDoi,
                    pmid = normPmid,
                    pdfUrl = derivedPdfUrl,
                    openAccess = rawItem.openAccess || derivedPdfUrl.isNotBlank() || isBookshelfOrStatPearls,
                    fullTextAvailable = rawItem.fullTextAvailable || derivedPdfUrl.isNotBlank() || isBookshelfOrStatPearls
                )
                val matchKey = canonicalArticleKey(prepared)
                val item = prepared.copy(articleKey = matchKey)

                val existing = byKey[matchKey]
                if (existing == null) {
                    byKey[matchKey] = item
                } else {
                    val doiConflict = existing.doi.isNotBlank() && item.doi.isNotBlank() && existing.doi != item.doi
                    val pmidConflict = existing.pmid.isNotBlank() && item.pmid.isNotBlank() && existing.pmid != item.pmid
                    if (doiConflict || pmidConflict) {
                        val distinctKey = when {
                            item.doi.isNotBlank() && !byKey.containsKey("doi:${item.doi}") -> "doi:${item.doi}"
                            item.pmid.isNotBlank() && !byKey.containsKey("pmid:${item.pmid}") -> "pmid:${item.pmid}"
                            else -> "${matchKey}_${item.sourceDatabase.lowercase().replace(" ", "_")}_${byKey.size}"
                        }
                        byKey[distinctKey] = item.copy(articleKey = distinctKey)
                    } else {
                        val primary = if (recordCoherenceScore(item) > recordCoherenceScore(existing)) item else existing
                        val secondary = if (primary === item) existing else item
                        val sameVerifiedIdentity = (primary.doi.isNotBlank() && primary.doi == secondary.doi) ||
                            (primary.pmid.isNotBlank() && primary.pmid == secondary.pmid)
                        byKey[matchKey] = primary.copy(
                            articleKey = matchKey,
                            doi = primary.doi.ifBlank { if (sameVerifiedIdentity) secondary.doi else "" },
                            pmid = primary.pmid.ifBlank { if (sameVerifiedIdentity) secondary.pmid else "" },
                            pmcid = primary.pmcid.ifBlank { if (sameVerifiedIdentity) secondary.pmcid else "" },
                            pdfUrl = primary.pdfUrl.ifBlank { if (sameVerifiedIdentity) secondary.pdfUrl else "" },
                            openAccess = primary.openAccess || (sameVerifiedIdentity && secondary.openAccess),
                            fullTextAvailable = primary.fullTextAvailable || (sameVerifiedIdentity && secondary.fullTextAvailable),
                            citationCount = if (sameVerifiedIdentity) maxOf(primary.citationCount, secondary.citationCount) else primary.citationCount,
                            contributingSources = (primary.contributingSources + secondary.contributingSources).distinct()
                        )
                    }
                }
            }
            return byKey.values.toList()
        }
    }

    suspend fun searchAcrossDatabasesWithStatus(
        filters: SearchFilters,
        page: Int = 0
    ): MultiDatabaseSearchOutcome {
        val pubMedFilters = if (filters.query.isNotBlank()) {
            filters.copy(query = expandAndBuildClinicalQuery(filters.query))
        } else {
            filters
        }
        val otherDbFilters = if (filters.query.isNotBlank()) {
            filters.copy(query = translateArabicToEnglishClinicalTerms(filters.query))
        } else {
            filters
        }
        val europePmcFilters = if (filters.query.isNotBlank()) {
            filters.copy(query = buildEuropePmcScopedQuery(filters.query))
        } else {
            filters
        }
        val fetched = coroutineScope {
            val jobs = listOfNotNull(
                if ("PubMed" in filters.enabledDatabases) {
                    async { safeFetch("PubMed") { clients.searchPubMed(pubMedFilters, page) } }
                } else null,
                if ("Europe PMC" in filters.enabledDatabases) {
                    async { safeFetch("Europe PMC") { clients.searchEuropePmc(europePmcFilters, page) } }
                } else null,
                if ("OpenAlex" in filters.enabledDatabases) {
                    async { safeFetch("OpenAlex") { clients.searchOpenAlex(otherDbFilters, page) } }
                } else null,
                if ("Semantic Scholar" in filters.enabledDatabases) {
                    async { safeFetch("Semantic Scholar") { clients.searchSemanticScholar(otherDbFilters, page) } }
                } else null,
                if ("Crossref" in filters.enabledDatabases) {
                    async { safeFetch("Crossref") { clients.searchCrossref(otherDbFilters, page) } }
                } else null,
                if ("DOAJ" in filters.enabledDatabases) {
                    async { safeFetch("DOAJ") { clients.searchDoaj(otherDbFilters, page) } }
                } else null
            )
            jobs.map { it.await() }
        }

        val combined = fetched.flatMap { it.articles }
        val statuses = fetched.map { it.status }
        val lastErr = fetched.lastOrNull { it.error != null }?.error

        var deduped = deduplicateAndMerge(combined)

        if (filters.openAccessOnly) deduped = deduped.filter { it.openAccess }
        if (filters.freeFullTextOnly) deduped = deduped.filter { it.fullTextAvailable || it.pdfUrl.isNotBlank() }
        if (filters.freePdfOnly) deduped = deduped.filter { it.pdfUrl.isNotBlank() }

        val bm25Ranked = rankAndFilterByBm25f(deduped, filters.query)
        deduped = when (filters.sortOption) {
            SortOption.MOST_CITED -> bm25Ranked.sortedByDescending { it.citationCount }
            SortOption.PUBLICATION_DATE -> bm25Ranked.sortedByDescending {
                parseSortablePublicationYearAndDate(it.publicationDate)
            }
            // When the user searches a specific query, keep BM25F + Recency ranking so irrelevant "Recent" items never hijack top results
            SortOption.NEWEST -> if (filters.query.isNotBlank()) {
                bm25Ranked
            } else {
                bm25Ranked.sortedByDescending { parseSortablePublicationYearAndDate(it.publicationDate) }
            }
            SortOption.RELEVANCE -> bm25Ranked
        }

        if (deduped.isNotEmpty()) {
            cachedArticleDao.upsertAll(deduped.take(40).map { CachedArticleEntity.fromArticle(it) })
        }

        return MultiDatabaseSearchOutcome(
            articles = deduped,
            sourceStatuses = statuses,
            lastError = lastErr
        )
    }

    suspend fun searchAcrossDatabases(
        filters: SearchFilters,
        page: Int = 0
    ): Result<List<ResearchArticle>> {
        return try {
            val outcome = searchAcrossDatabasesWithStatus(filters, page)
            if (outcome.allSourcesFailed) {
                // OFFLINE-FIRST RESILIENCE: never surface a blocking white error screen when the
                // network (or a 503 from a provider) is unavailable — serve the local cached deck.
                val offline = offlineCachedFallback(filters.query)
                if (offline.isNotEmpty()) {
                    Result.success(offline)
                } else {
                    val summary = outcome.failedSources.joinToString("; ") {
                        "${it.sourceName}: ${it.message.ifBlank { it.failureReason.name.lowercase() }}"
                    }
                    Result.failure(
                        outcome.lastError ?: IllegalStateException("All academic sources failed ($summary)")
                    )
                }
            } else {
                Result.success(outcome.articles)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Multi-database search failed", e)
            Result.failure(e)
        }
    }

    /**
     * Offline-first fallback: ranks previously cached articles against the current query.
     * Pure local read (no network) so an internet outage can never produce an empty screen.
     */
    suspend fun offlineCachedFallback(rawQuery: String, limit: Int = 20): List<ResearchArticle> {
        return try {
            val cached = cachedArticleDao.observeCachedArticles().first()
            if (cached.isEmpty()) return emptyList()
            val articles = cached.map { it.toResearchArticle() }
            val ranked = if (rawQuery.isBlank()) articles else rankAndFilterByBm25f(articles, rawQuery)
            ranked.take(limit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun safeFetch(
        sourceName: String,
        block: suspend () -> List<ResearchArticle>
    ): SourceFetchResult {
        return try {
            val items = block()
            syncLogDao.insertLog(
                SyncLogEntity(
                    sourceName = sourceName,
                    status = "OK",
                    message = "Retrieved ${items.size} records",
                    discoveredCount = items.size,
                    timestampMillis = System.currentTimeMillis()
                )
            )
            SourceFetchResult(
                articles = items,
                status = SourceQueryStatus(
                    sourceName = sourceName,
                    state = if (items.isEmpty()) SourceStatusState.EMPTY else SourceStatusState.OK,
                    itemCount = items.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = classifySourceFailure(e)
            val shortMsg = buildShortFailureReason(e, reason)
            Log.w(TAG, "$sourceName fetch error ($reason): $shortMsg")
            syncLogDao.insertLog(
                SyncLogEntity(
                    sourceName = sourceName,
                    status = "ERROR",
                    message = shortMsg,
                    discoveredCount = 0,
                    timestampMillis = System.currentTimeMillis()
                )
            )
            SourceFetchResult(
                articles = emptyList(),
                status = SourceQueryStatus(
                    sourceName = sourceName,
                    state = SourceStatusState.FAILED,
                    itemCount = 0,
                    failureReason = reason,
                    message = shortMsg
                ),
                error = e
            )
        }
    }

    private fun classifySourceFailure(error: Throwable): SourceFailureReason {
        val chain = generateSequence(error) { it.cause }.toList()
        val httpErr = chain.filterIsInstance<AcademicHttpException>().firstOrNull()
        if (httpErr != null) {
            return when (httpErr.statusCode) {
                429 -> SourceFailureReason.RATE_LIMIT
                in 500..599 -> SourceFailureReason.SERVER
                else -> SourceFailureReason.OTHER
            }
        }
        if (chain.any { it is UnknownHostException || it is SocketTimeoutException || it is ConnectException }) {
            return SourceFailureReason.NETWORK
        }
        return when (ClinicalErrorMapper.classify(error)) {
            ClinicalErrorMapper.ErrorCategory.QUOTA_RATE_LIMIT -> SourceFailureReason.RATE_LIMIT
            ClinicalErrorMapper.ErrorCategory.SERVER_ERROR -> SourceFailureReason.SERVER
            ClinicalErrorMapper.ErrorCategory.NETWORK -> SourceFailureReason.NETWORK
            else -> SourceFailureReason.OTHER
        }
    }

    private fun buildShortFailureReason(error: Throwable, reason: SourceFailureReason): String {
        val chain = generateSequence(error) { it.cause }.toList()
        val httpErr = chain.filterIsInstance<AcademicHttpException>().firstOrNull()
        if (httpErr != null) {
            return when (reason) {
                SourceFailureReason.RATE_LIMIT -> "Rate limit (HTTP 429)"
                SourceFailureReason.SERVER -> "Server error (HTTP ${httpErr.statusCode})"
                else -> "HTTP ${httpErr.statusCode}"
            }
        }
        return when (reason) {
            SourceFailureReason.NETWORK -> "Network error"
            SourceFailureReason.RATE_LIMIT -> "Rate limit"
            SourceFailureReason.SERVER -> "Server error"
            SourceFailureReason.OTHER -> error.localizedMessage?.take(80) ?: "Source error"
            SourceFailureReason.NONE -> ""
        }
    }

    suspend fun enrichArticleWithUnpaywall(article: ResearchArticle, email: String): ResearchArticle {
        if (article.doi.isBlank()) return article
        val unpaywall = try {
            clients.resolveUnpaywall(article.doi, email)
        } catch (_: Exception) {
            null
        } ?: return article

        return article.copy(
            openAccess = article.openAccess || unpaywall.isOpenAccess,
            pdfUrl = article.pdfUrl.ifBlank { unpaywall.legalPdfUrl },
            fullTextAvailable = article.fullTextAvailable || unpaywall.legalPdfUrl.isNotBlank() || unpaywall.landingUrl.isNotBlank(),
            publisherUrl = article.publisherUrl.ifBlank { unpaywall.landingUrl },
            contributingSources = (article.contributingSources + "Unpaywall").distinct()
        )
    }

    fun deduplicateAndMerge(articles: List<ResearchArticle>): List<ResearchArticle> =
        deduplicateArticles(articles)

    fun buildGoogleScholarSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.ifBlank { "respiratory critical care" }, "UTF-8")
        return "https://scholar.google.com/scholar?q=$encoded"
    }

    /**
     * Parses user-authorized Google Scholar Alert email text/snippets without scraping.
     */
    fun parseGoogleScholarAlertEmail(rawEmailText: String): List<ResearchArticle> {
        val lines = rawEmailText.lines().map { it.trim() }
        val parsed = mutableListOf<ResearchArticle>()
        var currentTitle = ""
        var currentUrl = ""
        var currentAuthors = ""
        val snippetBuilder = StringBuilder()

        fun flush() {
            if (currentTitle.length >= 8) {
                parsed.add(
                    ResearchArticle(
                        articleKey = "gs_${currentTitle.hashCode()}",
                        title = currentTitle,
                        authors = currentAuthors.ifBlank { "Google Scholar Alert Citation" },
                        journal = "Imported via Google Scholar Alert",
                        publicationDate = "Alert Import",
                        abstractText = snippetBuilder.toString().trim().ifBlank { "Imported from user-authorized Google Scholar Alert email." },
                        sourceDatabase = "Google Scholar Alert",
                        contributingSources = listOf("Google Scholar Alert"),
                        publisherUrl = currentUrl.ifBlank { buildGoogleScholarSearchUrl(currentTitle) }
                    )
                )
            }
            currentTitle = ""; currentUrl = ""; currentAuthors = ""; snippetBuilder.clear()
        }

        val urlRegex = Regex("https?://\\S+")
        for (line in lines) {
            if (line.isBlank()) {
                if (currentTitle.isNotBlank() && snippetBuilder.isNotEmpty()) flush()
                continue
            }
            val urlMatch = urlRegex.find(line)
            if (urlMatch != null) {
                if (currentUrl.isBlank()) currentUrl = urlMatch.value.trimEnd('>', ')', '.', ',')
                continue
            }
            if (currentTitle.isBlank() && line.length in 15..260 && !line.startsWith("This message", true) && !line.startsWith("Cancel alert", true)) {
                currentTitle = line
            } else if (currentAuthors.isBlank() && (line.contains(" - ") || line.contains(","))) {
                currentAuthors = line
            } else {
                snippetBuilder.append(line).append(" ")
            }
        }
        flush()
        return parsed
    }
}
