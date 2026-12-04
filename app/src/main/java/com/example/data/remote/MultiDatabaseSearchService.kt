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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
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
                listOf("\"Hypertension\"[MeSH Terms]", "\"hypertension\"[Title/Abstract]", "\"pulmonary hypertension\"[Title/Abstract]")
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
         */
        fun translateArabicToEnglishClinicalTerms(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) return "respiratory critical care mechanical ventilation"
            val hasArabic = trimmed.any { it in '\u0600'..'\u06FF' }
            if (!hasArabic) return trimmed

            val matchedEnglish = mutableListOf<String>()
            var remaining = trimmed
            for ((triggers, _) in BILINGUAL_CLINICAL_MESH_MAP) {
                val enCandidates = triggers.filter { !it.any { c -> c in '\u0600'..'\u06FF' } }
                for (trig in triggers) {
                    if (trig.any { it in '\u0600'..'\u06FF' } && remaining.contains(trig)) {
                        matchedEnglish += enCandidates
                        remaining = remaining.replace(trig, " ")
                    }
                }
            }
            val englishTokens = remaining.split(Regex("[^a-zA-Z0-9-]+")).filter { it.length >= 2 }
            val allTerms = (matchedEnglish + englishTokens).distinct()
            return if (allTerms.isNotEmpty()) {
                allTerms.joinToString(" ")
            } else {
                "respiratory critical care intensive care guideline"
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
            val norm = trimmed.lowercase()
            val matchedGroups = mutableListOf<String>()
            for ((triggers, meshClauses) in BILINGUAL_CLINICAL_MESH_MAP) {
                if (triggers.any { t -> norm == t.lowercase() || (t.any { c -> c in '\u0600'..'\u06FF' } && norm.contains(t.lowercase())) }) {
                    matchedGroups += "(${meshClauses.joinToString(" OR ")})"
                }
            }
            if (matchedGroups.isNotEmpty()) {
                return matchedGroups.distinct().joinToString(" AND ")
            }
            return buildClinicalQuery(trimmed)
        }

        /**
         * Batch 18 (scientific-search-query-builder):
         * Converts a free-text clinical query (Arabic or English, e.g., "مرض السكري", "asthma",
         * "mechanical ventilation and ards") into a structured PubMed Boolean expression constrained by [Title/Abstract].
         */
        fun buildClinicalQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) {
                return "(\"respiratory care\"[Title/Abstract] OR \"critical care\"[Title/Abstract] OR \"mechanical ventilation\"[Title/Abstract])"
            }
            if (trimmed.contains("[Title/Abstract]", ignoreCase = true) ||
                trimmed.contains("[tiab]", ignoreCase = true) ||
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
         * Batch 44 (BM25F + Recency):
         * Field-weighted BM25F score (Title weight = 3.5, Keywords/Topic weight = 2.0, Abstract weight = 1.0,
         * k1 = 1.5, b = 0.75) plus phrase match boost and publication recency boost.
         */
        fun computeBm25fAndRecencyScore(
            article: ResearchArticle,
            rawQuery: String,
            currentYear: Int = 2026
        ): Double {
            val terms = extractClinicalQueryTerms(rawQuery)
            if (terms.isEmpty()) return 1.0

            val titleLower = article.title.lowercase()
            val abstractLower = article.abstractText.lowercase()
            val keywordsLower = (article.keywords.joinToString(" ") + " " + article.journal).lowercase()

            val titleTokens = titleLower.split(Regex("[^a-z0-9\\u0600-\\u06FF]+")).filter { it.isNotBlank() }
            val abstractTokens = abstractLower.split(Regex("[^a-z0-9\\u0600-\\u06FF]+")).filter { it.isNotBlank() }
            val keywordTokens = keywordsLower.split(Regex("[^a-z0-9\\u0600-\\u06FF]+")).filter { it.isNotBlank() }

            val k1 = 1.5
            val b = 0.75
            val avgTitleLen = 14.0
            val avgAbstractLen = 160.0
            val avgKeywordLen = 12.0

            val wTitle = 3.5
            val wKeywords = 2.0
            val wAbstract = 1.0

            var bm25fScore = 0.0
            var matchedTermCount = 0

            for (term in terms) {
                val expanded = CLINICAL_ACRONYM_EXPANSIONS[term]
                val tfTitle = titleTokens.count { it == term || it.startsWith(term) } +
                    (if (expanded != null && titleLower.contains(expanded)) 2 else 0)
                val tfKeywords = keywordTokens.count { it == term || it.startsWith(term) } +
                    (if (expanded != null && keywordsLower.contains(expanded)) 1 else 0)
                val tfAbstract = abstractTokens.count { it == term || it.startsWith(term) } +
                    (if (expanded != null && abstractLower.contains(expanded)) 2 else 0)

                val normTitle = if (tfTitle > 0) {
                    wTitle * (tfTitle.toDouble() / (1.0 - b + b * (titleTokens.size.coerceAtLeast(1) / avgTitleLen)))
                } else 0.0
                val normKeywords = if (tfKeywords > 0) {
                    wKeywords * (tfKeywords.toDouble() / (1.0 - b + b * (keywordTokens.size.coerceAtLeast(1) / avgKeywordLen)))
                } else 0.0
                val normAbstract = if (tfAbstract > 0) {
                    wAbstract * (tfAbstract.toDouble() / (1.0 - b + b * (abstractTokens.size.coerceAtLeast(1) / avgAbstractLen)))
                } else 0.0

                val pseudoTf = normTitle + normKeywords + normAbstract
                if (pseudoTf > 0.0) {
                    matchedTermCount++
                    val idf = 1.6
                    bm25fScore += idf * ((pseudoTf * (k1 + 1.0)) / (pseudoTf + k1))
                }
            }

            if (matchedTermCount == 0) {
                return 0.0
            }

            // Phrase & multi-term co-occurrence bonus
            for (phrase in KNOWN_CLINICAL_PHRASES) {
                val pLow = phrase.lowercase()
                if (rawQuery.lowercase().contains(pLow)) {
                    if (titleLower.contains(pLow)) bm25fScore += 4.5
                    else if (abstractLower.contains(pLow)) bm25fScore += 2.0
                }
            }

            val coverageRatio = matchedTermCount.toDouble() / terms.size.toDouble()
            bm25fScore *= (0.5 + 0.5 * coverageRatio)

            // Recency boost (0.0 to 2.5 points) only for articles with positive lexical relevance
            val yearMatch = Regex("(19|20)\\d{2}").find(article.publicationDate)?.value?.toIntOrNull()
            val recencyBoost = if (yearMatch != null) {
                val ageYears = (currentYear - yearMatch).coerceAtLeast(0)
                (2.5 / (1.0 + 0.35 * ageYears))
            } else {
                0.5
            }

            return bm25fScore + recencyBoost
        }

        /**
         * Ranks articles by BM25F + Recency and filters out distant/irrelevant publications (score == 0.0)
         * whenever specific clinical query terms are provided.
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
            val pool = if (relevant.isNotEmpty()) relevant else scored
            return pool.sortedWith(
                compareByDescending<Pair<ResearchArticle, Double>> { it.second }
                    .thenByDescending { it.first.publicationDate }
            ).map { it.first }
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
        val fetched = coroutineScope {
            val jobs = listOfNotNull(
                if ("PubMed" in filters.enabledDatabases) {
                    async { safeFetch("PubMed") { clients.searchPubMed(pubMedFilters, page) } }
                } else null,
                if ("Europe PMC" in filters.enabledDatabases) {
                    async { safeFetch("Europe PMC") { clients.searchEuropePmc(otherDbFilters, page) } }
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

        deduped = when (filters.sortOption) {
            SortOption.MOST_CITED -> rankAndFilterByBm25f(deduped, filters.query).sortedByDescending { it.citationCount }
            SortOption.NEWEST, SortOption.PUBLICATION_DATE -> rankAndFilterByBm25f(deduped, filters.query).sortedByDescending { it.publicationDate }
            SortOption.RELEVANCE -> rankAndFilterByBm25f(deduped, filters.query)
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
                val summary = outcome.failedSources.joinToString("; ") {
                    "${it.sourceName}: ${it.message.ifBlank { it.failureReason.name.lowercase() }}"
                }
                Result.failure(
                    outcome.lastError ?: IllegalStateException("All academic sources failed ($summary)")
                )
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

    fun deduplicateAndMerge(articles: List<ResearchArticle>): List<ResearchArticle> {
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
            val item = rawItem.copy(
                pdfUrl = derivedPdfUrl,
                openAccess = rawItem.openAccess || derivedPdfUrl.isNotBlank() || isBookshelfOrStatPearls,
                fullTextAvailable = rawItem.fullTextAvailable || derivedPdfUrl.isNotBlank() || isBookshelfOrStatPearls
            )
            val normDoi = item.doi.trim().lowercase()
            val normPmid = item.pmid.trim()
            val normTitle = item.title.lowercase().replace(Regex("[^a-z0-9]"), "").take(80)

            val matchKey = when {
                normDoi.isNotBlank() && byKey.containsKey("doi:$normDoi") -> "doi:$normDoi"
                normPmid.isNotBlank() && byKey.containsKey("pmid:$normPmid") -> "pmid:$normPmid"
                normTitle.isNotBlank() && byKey.containsKey("title:$normTitle") -> "title:$normTitle"
                normDoi.isNotBlank() -> "doi:$normDoi"
                normPmid.isNotBlank() -> "pmid:$normPmid"
                else -> "title:$normTitle"
            }

            val existing = byKey[matchKey]
            if (existing == null) {
                byKey[matchKey] = item
            } else {
                byKey[matchKey] = existing.copy(
                    abstractText = if (item.abstractText.length > existing.abstractText.length) item.abstractText else existing.abstractText,
                    doi = existing.doi.ifBlank { item.doi },
                    pmid = existing.pmid.ifBlank { item.pmid },
                    pmcid = existing.pmcid.ifBlank { item.pmcid },
                    pdfUrl = existing.pdfUrl.ifBlank { item.pdfUrl },
                    publisherUrl = existing.publisherUrl.ifBlank { item.publisherUrl },
                    openAccess = existing.openAccess || item.openAccess,
                    fullTextAvailable = existing.fullTextAvailable || item.fullTextAvailable,
                    citationCount = maxOf(existing.citationCount, item.citationCount),
                    keywords = (existing.keywords + item.keywords).distinct().take(12),
                    preprint = existing.preprint || item.preprint,
                    retracted = existing.retracted || item.retracted,
                    contributingSources = (existing.contributingSources + item.contributingSources).distinct()
                )
            }
        }
        return byKey.values.toList()
    }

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
