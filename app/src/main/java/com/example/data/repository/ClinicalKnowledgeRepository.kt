package com.example.data.repository

import android.content.Context
import com.example.core.search.MedicalPrefixTrie
import com.example.core.search.MedicalSearchAccelerator
import com.example.data.remote.MultiDatabaseSearchService
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.ClinicalVaultSource
import com.example.domain.model.FacetedClinicalSearchResult
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.buffer
import okio.source
import java.io.File
import java.io.InputStream

/**
 * Dedicated lazy, Zero-Hang repository for:
 * - `harrison_core_pearls.json` (Distilled Harrison's Internal Medicine 21st Edition)
 * - `davidsons_clinical_vault.json` (Davidson's Principles & Practice of Medicine 24th Edition)
 * - `master_nursing_care_vault.json` (Brunner & Suddarth's Medical-Surgical Nursing 15th Edition)
 * - `master_clinical_knowledge.json` (Unified Diagnostic, Drug, Protocol & Textbook Knowledge Base)
 *
 * Uses streaming Moshi [JsonReader] on [Dispatchers.IO] wrapped in [withTimeoutOrNull(10_000L)]
 * and indexes all datasets into an in-memory [MedicalPrefixTrie] with Arabic light-stemming
 * (`أ, إ, آ -> ا`, `ة -> ه`, diacritic stripping), bounded Levenshtein (`maxEdits = 2`),
 * and multi-dimensional Faceted Search ([searchPearlsFaceted]).
 */
class ClinicalKnowledgeRepository(
    private val context: Context? = null,
    private val harrisonAssetName: String = HARRISON_ASSET_NAME,
    private val davidsonAssetName: String = DAVIDSON_ASSET_NAME,
    private val brunnerAssetName: String = BRUNNER_NURSING_ASSET_NAME,
    private val masterAssetName: String = MASTER_ASSET_NAME
) {
    @Volatile
    private var cachedHarrisonPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedDavidsonPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedBrunnerPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedMasterPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedAllPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedById: Map<String, ClinicalKnowledgePearl> = emptyMap()

    @Volatile
    private var cachedTrie: MedicalPrefixTrie? = null

    private val loadMutex = Mutex()

    suspend fun getHarrisonPearls(): List<ClinicalKnowledgePearl> {
        cachedHarrisonPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedHarrisonPearls.orEmpty()
    }

    suspend fun getDavidsonPearls(): List<ClinicalKnowledgePearl> {
        cachedDavidsonPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedDavidsonPearls.orEmpty()
    }

    suspend fun getBrunnerNursingPearls(): List<ClinicalKnowledgePearl> {
        cachedBrunnerPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedBrunnerPearls.orEmpty()
    }

    suspend fun getMasterKnowledgePearls(): List<ClinicalKnowledgePearl> {
        cachedMasterPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedMasterPearls.orEmpty()
    }

    suspend fun getAllClinicalPearls(): List<ClinicalKnowledgePearl> {
        cachedAllPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedAllPearls.orEmpty()
    }

    private suspend fun ensureLoaded() {
        if (cachedAllPearls != null && cachedTrie != null) return
        loadMutex.withLock {
            if (cachedAllPearls != null && cachedTrie != null) return@withLock
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                    runCatching {
                        val harrisonParsed = openAssetOrFallbackStream(context, harrisonAssetName)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = true, idPrefix = "harrison") }
                            .orEmpty()

                        val harrisonHepParsed = openAssetOrFallbackStream(context, HARRISON_HEPATOLOGY_ASSET_NAME)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = true, idPrefix = "harrison_hep") }
                            .orEmpty()

                        val davidsonParsed = openAssetOrFallbackStream(context, davidsonAssetName)
                            ?.use { stream -> parseDavidsonVaultFromStream(stream) }
                            .orEmpty()

                        val brunnerParsed = openAssetOrFallbackStream(context, brunnerAssetName)
                            ?.use { stream ->
                                NursingCarePlanRepository.parseVaultFromStream(stream).plans.map { plan ->
                                    val firstPageNum = Regex("\\d+").find(plan.page)?.value?.toIntOrNull() ?: 0
                                    ClinicalKnowledgePearl(
                                        id = "brunner_${plan.id}",
                                        book = plan.referenceBook,
                                        cleanBookTitle = "Brunner & Suddarth's Nursing (15th Ed)",
                                        page = firstPageNum,
                                        rawCategory = "NANDA Nursing Care Plan",
                                        categoryTag = ClinicalCategoryTag.PROTOCOL,
                                        keyword = "${plan.diseaseEn} (${plan.diseaseAr})",
                                        summary = plan.buildSummaryForReader(),
                                        isHarrison = false,
                                        isCached = true,
                                        cachedAtLabel = plan.cachedAtLabel,
                                        sourceVault = ClinicalVaultSource.BRUNNER_NURSING,
                                        pageReference = plan.page,
                                        chapter = "Medical-Surgical Nursing (NANDA 5-Step)",
                                        diagnosticCriteria = plan.assessment + plan.diagnosis,
                                        pharmacotherapy = plan.interventions,
                                        criticalPearls = (plan.planning + plan.evaluation).joinToString(" • "),
                                        redFlags = plan.redFlags
                                    )
                                }
                            }
                            .orEmpty()

                        val masterParsed = openAssetOrFallbackStream(context, masterAssetName)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = false, idPrefix = "master") }
                            .orEmpty()

                        val seenContentKeys = HashSet<String>(
                            harrisonParsed.size + harrisonHepParsed.size + davidsonParsed.size + brunnerParsed.size + masterParsed.size
                        )
                        val merged = ArrayList<ClinicalKnowledgePearl>(
                            harrisonParsed.size + harrisonHepParsed.size + davidsonParsed.size + brunnerParsed.size + masterParsed.size
                        )

                        for (pearl in harrisonHepParsed + davidsonParsed + brunnerParsed + harrisonParsed + masterParsed) {
                            val dedupKey = "${pearl.sourceVault.name}_${dedupKeyFor(pearl)}"
                            if (seenContentKeys.add(dedupKey)) {
                                merged.add(pearl)
                            }
                        }

                        if (merged.isNotEmpty()) {
                            val trie = buildIndexTrie(merged)
                            cachedHarrisonPearls = harrisonParsed
                            cachedDavidsonPearls = davidsonParsed
                            cachedBrunnerPearls = brunnerParsed
                            cachedMasterPearls = masterParsed
                            cachedById = merged.associateBy { it.id }
                            cachedTrie = trie
                            cachedAllPearls = merged
                        }
                    }
                }
            }
        }
    }

    suspend fun searchPearls(
        query: String,
        scope: ClinicalKnowledgeScope = ClinicalKnowledgeScope.ALL,
        categoryFilter: ClinicalCategoryTag? = null,
        limit: Int = 24,
        maxEdits: Int = 2
    ): List<ClinicalKnowledgePearl> {
        return searchPearlsFaceted(
            query = query,
            facets = ClinicalFacetFilter(scope = scope, categoryTag = categoryFilter),
            limit = limit,
            maxEdits = maxEdits
        ).pearls
    }

    suspend fun searchPearlsFaceted(
        query: String,
        facets: ClinicalFacetFilter = ClinicalFacetFilter(),
        limit: Int = 24,
        maxEdits: Int = 2
    ): FacetedClinicalSearchResult {
        val all = getAllClinicalPearls()
        if (all.isEmpty()) return FacetedClinicalSearchResult()

        return withContext(Dispatchers.Default) {
            val trimmed = query.trim()

            // Step 1: Retrieve & score query-matched pool across ALL vaults so facet counts reflect actual query hits.
            val scoredMatches: List<Pair<ClinicalKnowledgePearl, Double>> = if (trimmed.isEmpty()) {
                all.sortedWith(
                    compareByDescending<ClinicalKnowledgePearl> {
                        when (it.sourceVault) {
                            ClinicalVaultSource.DAVIDSON -> 4
                            ClinicalVaultSource.BRUNNER_NURSING -> 3
                            ClinicalVaultSource.HARRISON -> 2
                            ClinicalVaultSource.MASTER_VAULT -> 1
                        }
                    }.thenByDescending { it.summary.length.coerceAtMost(260) }
                ).map { it to 1.0 }
            } else {
                val expandedQuery = buildBilingualExpandedQuery(trimmed)
                val trie = cachedTrie
                val trieCandidateIds: Set<String> = trie?.searchPayloadIdsWithTypoTolerance(
                    query = expandedQuery,
                    maxEdits = maxEdits,
                    limit = 600
                ).orEmpty()

                val candidatePool = if (trieCandidateIds.isNotEmpty()) {
                    val fromTrie = trieCandidateIds.mapNotNull { cachedById[it] }
                    if (fromTrie.size >= 80) fromTrie else (fromTrie + all).distinctBy { it.id }
                } else {
                    all
                }

                val scored = ArrayList<Pair<ClinicalKnowledgePearl, Double>>(candidatePool.size)
                for (pearl in candidatePool) {
                    val primaryFields = buildList {
                        add(pearl.cleanBookTitle)
                        add(pearl.keyword)
                        add(pearl.categoryTag.labelEn)
                        add(pearl.categoryTag.labelAr)
                        add(pearl.rawCategory)
                        if (pearl.chapter.isNotBlank()) add(pearl.chapter)
                    }
                    val secondaryFields = buildList {
                        add(pearl.summary)
                        if (pearl.criticalPearls.isNotBlank()) add(pearl.criticalPearls)
                        addAll(pearl.diagnosticCriteria)
                        addAll(pearl.pharmacotherapy)
                        addAll(pearl.redFlags)
                    }

                    var score = MedicalSearchAccelerator.scoreDocumentMatch(
                        query = expandedQuery,
                        primaryFields = primaryFields,
                        secondaryFields = secondaryFields,
                        maxEdits = maxEdits
                    )
                    if (pearl.id in trieCandidateIds) {
                        score += 3.0
                    }
                    when (pearl.sourceVault) {
                        ClinicalVaultSource.DAVIDSON -> if (score > 0.0) score += 2.0
                        ClinicalVaultSource.BRUNNER_NURSING -> if (score > 0.0) score += 1.8
                        ClinicalVaultSource.HARRISON ->
                            if (score > 0.0 && (facets.scope == ClinicalKnowledgeScope.HARRISON_VAULT || facets.scope == ClinicalKnowledgeScope.ALL)) {
                                score += 1.5
                            }
                        ClinicalVaultSource.MASTER_VAULT -> Unit
                    }
                    if (score > 0.0) {
                        scored.add(pearl to score)
                    }
                }
                scored.sortedWith(
                    compareByDescending<Pair<ClinicalKnowledgePearl, Double>> { it.second }
                        .thenByDescending { it.first.sourceVault == ClinicalVaultSource.DAVIDSON }
                        .thenByDescending { it.first.isHarrison }
                        .thenBy { it.first.page }
                )
            }

            // Step 2: Compute facet counts across matched items
            val scopeCounts = HashMap<ClinicalKnowledgeScope, Int>()
            val categoryCounts = HashMap<ClinicalCategoryTag, Int>()
            val specialtyCounts = HashMap<ClinicalSpecialtyFacet, Int>()
            var redFlagsCount = 0

            for ((pearl, _) in scoredMatches) {
                for (s in ClinicalKnowledgeScope.entries) {
                    if (matchesScope(pearl, s)) {
                        scopeCounts[s] = (scopeCounts[s] ?: 0) + 1
                    }
                }
                categoryCounts[pearl.categoryTag] = (categoryCounts[pearl.categoryTag] ?: 0) + 1
                for (spec in ClinicalSpecialtyFacet.entries) {
                    if (matchesSpecialty(pearl, spec)) {
                        specialtyCounts[spec] = (specialtyCounts[spec] ?: 0) + 1
                    }
                }
                if (pearl.redFlags.isNotEmpty()) {
                    redFlagsCount++
                }
            }

            // Step 3: Filter by active facets
            val filtered = scoredMatches.asSequence()
                .map { it.first }
                .filter { pearl ->
                    matchesScope(pearl, facets.scope) &&
                        (facets.categoryTag == null || pearl.categoryTag == facets.categoryTag) &&
                        matchesSpecialty(pearl, facets.specialty) &&
                        (!facets.hasRedFlagsOnly || pearl.redFlags.isNotEmpty())
                }
                .toList()

            FacetedClinicalSearchResult(
                pearls = filtered.take(limit),
                totalMatches = filtered.size,
                countsByScope = scopeCounts,
                countsByCategory = categoryCounts,
                countsBySpecialty = specialtyCounts,
                redFlagsMatchCount = redFlagsCount
            )
        }
    }

    suspend fun suggestTopics(prefix: String, limit: Int = 8): List<String> {
        getAllClinicalPearls()
        val trie = cachedTrie ?: return emptyList()
        val clean = prefix.trim()
        if (clean.isEmpty()) return emptyList()
        val expanded = buildBilingualExpandedQuery(clean)
        val direct = trie.searchPrefix(clean, limit = limit)
        if (direct.size >= limit || expanded.equals(clean, ignoreCase = true)) {
            return direct
        }
        val extra = expanded.split(' ')
            .filter { it.length >= 3 }
            .flatMap { trie.searchPrefix(it, limit = limit) }
        return (direct + extra).distinct().take(limit)
    }

    companion object {
        const val HARRISON_ASSET_NAME = "harrison_core_pearls.json"
        const val HARRISON_HEPATOLOGY_ASSET_NAME = "harrison_hepatology_pearls.json"
        const val DAVIDSON_ASSET_NAME = "davidsons_clinical_vault.json"
        const val BRUNNER_NURSING_ASSET_NAME = "master_nursing_care_vault.json"
        const val MASTER_ASSET_NAME = "master_clinical_knowledge.json"
        private const val LOAD_TIMEOUT_MS = 10_000L
        private const val GENERIC_EN_FALLBACK = "respiratory critical care intensive care guideline"

        private val INTERNAL_MED_ARABIC_SYNONYMS: List<Pair<List<String>, String>> = listOf(
            listOf("كبد", "الكبد", "امراض الكبد", "تليف الكبد", "تشمع الكبد", "يرقان", "اليرقان", "استسقاء", "فشل كبدي", "اعتلال دماغي كبدي", "دوالي المريء", "التهاب الكبد") to "liver disease hepatic cirrhosis ascites jaundice encephalopathy varices hepatorenal hepatitis",
            listOf("كلوي", "الكلى", "فشل كلوي", "كلية", "كلى") to "kidney renal failure transplantation",
            listOf("سمنة", "بدانة", "السمنة") to "obesity",
            listOf("سكري", "السكري", "سكر", "حماض كيتوني", "كيتوني") to "diabetes mellitus hyperglycemia insulin dka ketoacidosis",
            listOf("فطريات", "فطرية", "فطري") to "fungal infections amphotericin",
            listOf("الم", "الالم", "وجع", "الم عصبي") to "pain neuropathic opioids analgesic",
            listOf("صداع", "الشقيقة", "شقيقة", "الصداع") to "headache migraine",
            listOf("اكتئاب", "الاكتئاب") to "depression",
            listOf("هذيان", "الهذيان") to "delirium haloperidol",
            listOf("التهاب رئوي", "ذات الرئة") to "pneumonia",
            listOf("قصور القلب", "فشل القلب", "قلب", "وذمة رئوية") to "heart failure congestive pulmonary edema fantastic four",
            listOf("ضغط", "ارتفاع الضغط") to "hypertension",
            listOf("سرطان", "ورم", "اورام") to "cancer oncology carcinoma",
            listOf("ربو", "الربو") to "asthma",
            listOf("انسداد رئوي", "فشل تنفسي", "ضائقة تنفسية") to "copd respiratory failure ards niv bipap",
            listOf("انتان", "إنتان", "صدمة إنتانية", "تسمم دم") to "sepsis septic shock norepinephrine lactate sofa",
            listOf("تمريض", "رعاية تمريضية", "برونر", "ناندا") to "nursing care plan nanda assessment interventions",
            listOf("ديفيدسون") to "davidson",
            listOf("علاج", "معالجة", "دواء", "ادوية", "جرعة") to "treatment therapy dose first-line pharmacotherapy",
            listOf("تشخيص", "معايير", "فحص") to "diagnosis diagnostic criteria gold standard",
            listOf("تدبير", "بروتوكول") to "management protocol"
        )

        @Volatile
        private var sharedInstance: ClinicalKnowledgeRepository? = null

        fun getInstance(context: Context? = null): ClinicalKnowledgeRepository {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: ClinicalKnowledgeRepository(context?.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        internal fun matchesScope(pearl: ClinicalKnowledgePearl, scope: ClinicalKnowledgeScope): Boolean =
            when (scope) {
                ClinicalKnowledgeScope.ALL -> true
                ClinicalKnowledgeScope.HARRISON_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.HARRISON || pearl.isHarrison
                ClinicalKnowledgeScope.DAVIDSON_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.DAVIDSON
                ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING
                ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS ->
                    pearl.categoryTag == ClinicalCategoryTag.TREATMENT ||
                        pearl.categoryTag == ClinicalCategoryTag.DIAGNOSIS ||
                        pearl.categoryTag == ClinicalCategoryTag.MANAGEMENT ||
                        pearl.categoryTag == ClinicalCategoryTag.PROTOCOL ||
                        pearl.categoryTag == ClinicalCategoryTag.DRUG
            }

        internal fun matchesSpecialty(pearl: ClinicalKnowledgePearl, specialty: ClinicalSpecialtyFacet): Boolean {
            if (specialty == ClinicalSpecialtyFacet.ALL) return true
            if (specialty == ClinicalSpecialtyFacet.NURSING_NANDA) {
                return pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING ||
                    pearl.rawCategory.contains("nanda", ignoreCase = true) ||
                    pearl.chapter.contains("nursing", ignoreCase = true)
            }
            val text = "${pearl.chapter} ${pearl.keyword} ${pearl.cleanBookTitle} ${pearl.summary.take(260)}".lowercase()
            return when (specialty) {
                ClinicalSpecialtyFacet.ALL -> true
                ClinicalSpecialtyFacet.INTERNAL_MEDICINE ->
                    pearl.isHarrison || pearl.sourceVault == ClinicalVaultSource.DAVIDSON ||
                        text.contains("internal medicine") || text.contains("harrison") || text.contains("davidson")
                ClinicalSpecialtyFacet.CARDIOLOGY ->
                    text.contains("cardio") || text.contains("heart failure") || text.contains("hypertension") ||
                        text.contains("arrhythmia") || text.contains("acs") || text.contains("myocardial")
                ClinicalSpecialtyFacet.RESPIRATORY ->
                    text.contains("respirat") || text.contains("copd") || text.contains("ards") ||
                        text.contains("asthma") || text.contains("ventilation") || text.contains("pneumonia") ||
                        text.contains("egan") || text.contains("peep")
                ClinicalSpecialtyFacet.CRITICAL_CARE_SEPSIS ->
                    text.contains("critical care") || text.contains("icu") || text.contains("sepsis") ||
                        text.contains("shock") || text.contains("marino") || text.contains("lactate")
                ClinicalSpecialtyFacet.ENDOCRINE_RENAL ->
                    text.contains("diabet") || text.contains("dka") || text.contains("ketoacidosis") ||
                        text.contains("renal") || text.contains("kidney") || text.contains("electrolyte") ||
                        text.contains("insulin") || text.contains("creatinine")
                ClinicalSpecialtyFacet.NURSING_NANDA -> false
            }
        }

        internal fun buildBilingualExpandedQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isEmpty()) return ""
            val hasArabic = trimmed.any { it in '\u0600'..'\u06FF' }
            if (!hasArabic) return trimmed

            val normArabic = MedicalSearchAccelerator.normalizeClinicalText(trimmed)
            val extraTerms = LinkedHashSet<String>()

            val meshTranslation = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(trimmed)
            if (meshTranslation.isNotBlank() &&
                !meshTranslation.equals(GENERIC_EN_FALLBACK, ignoreCase = true) &&
                !meshTranslation.equals(trimmed, ignoreCase = true)
            ) {
                extraTerms.add(meshTranslation)
            }

            for ((triggers, enTerms) in INTERNAL_MED_ARABIC_SYNONYMS) {
                val matched = triggers.any { trig ->
                    val normTrig = MedicalSearchAccelerator.normalizeClinicalText(trig)
                    normArabic.contains(normTrig)
                }
                if (matched) {
                    extraTerms.add(enTerms)
                }
            }

            return if (extraTerms.isEmpty()) {
                trimmed
            } else {
                "$trimmed ${extraTerms.joinToString(" ")}"
            }
        }

        private fun dedupKeyFor(pearl: ClinicalKnowledgePearl): String =
            "${pearl.page}_${pearl.summary.take(96).lowercase().trim()}"

        internal fun normalizeBookTitle(rawBook: String, forceHarrison: Boolean): Pair<String, Boolean> {
            val trimmed = rawBook.trim()
            val isHarrison = forceHarrison || trimmed.contains("harrison", ignoreCase = true)
            if (isHarrison) {
                return "Harrison's Internal Medicine" to true
            }
            val cleaned = trimmed
                .removeSuffix(".pdf")
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.ifEmpty { "Clinical Reference Textbook" } to false
        }

        internal fun classifyCategory(rawCategory: String, summary: String): ClinicalCategoryTag {
            val catLower = rawCategory.lowercase()
            val sumLower = summary.lowercase()
            return when {
                catLower.contains("treatment") || catLower.contains("معالجة") || catLower.contains("أدوية") ->
                    ClinicalCategoryTag.TREATMENT
                catLower.contains("diagnosis") || catLower.contains("تشخيص") || catLower.contains("معايير") ->
                    ClinicalCategoryTag.DIAGNOSIS
                catLower.contains("calculator") ->
                    ClinicalCategoryTag.CALCULATOR
                catLower.contains("drug") ->
                    ClinicalCategoryTag.DRUG
                catLower.contains("protocol") -> {
                    when {
                        sumLower.startsWith("management") -> ClinicalCategoryTag.MANAGEMENT
                        sumLower.contains("first-line") || sumLower.contains("treatment") -> ClinicalCategoryTag.TREATMENT
                        else -> ClinicalCategoryTag.PROTOCOL
                    }
                }
                sumLower.contains("first-line") || sumLower.startsWith("treatment") || sumLower.contains("treatment of") ->
                    ClinicalCategoryTag.TREATMENT
                sumLower.contains("diagnostic criteria") || sumLower.contains("gold standard") || sumLower.contains("diagnosis") ->
                    ClinicalCategoryTag.DIAGNOSIS
                sumLower.startsWith("management") || sumLower.contains("management of") ->
                    ClinicalCategoryTag.MANAGEMENT
                else -> ClinicalCategoryTag.PEARL
            }
        }

        internal fun openAssetOrFallbackStream(context: Context?, assetFileName: String): InputStream? {
            if (context != null) {
                runCatching {
                    return context.assets.open(assetFileName)
                }
            }
            val candidateFiles = listOf(
                File("app/src/main/assets/$assetFileName"),
                File("src/main/assets/$assetFileName"),
                File("../app/src/main/assets/$assetFileName")
            )
            for (file in candidateFiles) {
                if (file.exists() && file.isFile) {
                    return file.inputStream()
                }
            }
            return ClinicalKnowledgeRepository::class.java.classLoader
                ?.getResourceAsStream("assets/$assetFileName")
                ?: ClinicalKnowledgeRepository::class.java.classLoader
                    ?.getResourceAsStream(assetFileName)
        }

        fun parseDavidsonVaultFromStream(inputStream: InputStream): List<ClinicalKnowledgePearl> {
            return runCatching {
                inputStream.source().buffer().use { buffered ->
                    val reader = JsonReader.of(buffered)
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return emptyList()
                    var edition = "24th International Edition"
                    var vaultTitle = "Davidson's Principles and Practice of Medicine"
                    val results = mutableListOf<ClinicalKnowledgePearl>()

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "vault_name" -> vaultTitle = reader.nextStringOrEmpty().ifBlank { vaultTitle }
                            "edition" -> edition = reader.nextStringOrEmpty().ifBlank { edition }
                            "clinical_modules" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        parseDavidsonModule(reader, edition)?.let { results.add(it) }
                                    }
                                    reader.endArray()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    results
                }
            }.getOrDefault(emptyList())
        }

        private fun parseDavidsonModule(reader: JsonReader, edition: String): ClinicalKnowledgePearl? {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }
            var topicId = ""
            var diseaseAr = ""
            var diseaseEn = ""
            var chapter = ""
            var pageRef = ""
            var diagnostic = emptyList<String>()
            var pharmaco = emptyList<String>()
            var criticalPearls = ""
            var redFlags = emptyList<String>()

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "topic_id" -> topicId = reader.nextStringOrEmpty()
                    "disease_ar" -> diseaseAr = reader.nextStringOrEmpty()
                    "disease_en" -> diseaseEn = reader.nextStringOrEmpty()
                    "chapter" -> chapter = reader.nextStringOrEmpty()
                    "page_reference" -> pageRef = reader.nextStringOrEmpty()
                    "diagnostic_criteria" -> diagnostic = reader.nextStringList()
                    "pharmacotherapy" -> pharmaco = reader.nextStringList()
                    "critical_pearls" -> criticalPearls = reader.nextStringOrEmpty()
                    "red_flags" -> redFlags = reader.nextStringList()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (diseaseEn.isBlank() && diseaseAr.isBlank()) return null
            val firstPage = Regex("\\d+").find(pageRef)?.value?.toIntOrNull() ?: 0
            val summary = buildString {
                if (chapter.isNotBlank()) appendLine("$chapter • $pageRef")
                if (diagnostic.isNotEmpty()) {
                    appendLine("Diagnostic Criteria (التشخيص):")
                    diagnostic.forEach { appendLine("• $it") }
                }
                if (pharmaco.isNotEmpty()) {
                    appendLine("Pharmacotherapy & Management (العلاج):")
                    pharmaco.forEach { appendLine("• $it") }
                }
                if (criticalPearls.isNotBlank()) {
                    appendLine("Clinical Pearl: $criticalPearls")
                }
                if (redFlags.isNotEmpty()) {
                    appendLine("Red Flags (علامات الخطر):")
                    redFlags.forEach { appendLine("⚠ $it") }
                }
            }.trim()

            return ClinicalKnowledgePearl(
                id = topicId.ifBlank { "dav_${resultsIdSafe(diseaseEn)}" },
                book = "Davidson's Principles and Practice of Medicine ($edition)",
                cleanBookTitle = "Davidson's Medicine (24th Ed)",
                page = firstPage,
                rawCategory = if (pharmaco.isNotEmpty()) "Treatment & Diagnostic Module" else "Diagnosis",
                categoryTag = if (pharmaco.isNotEmpty()) ClinicalCategoryTag.TREATMENT else ClinicalCategoryTag.DIAGNOSIS,
                keyword = "$diseaseEn ($diseaseAr)",
                summary = summary,
                isHarrison = false,
                isCached = true,
                cachedAtLabel = "Davidson's Principles & Practice ($edition)",
                sourceVault = ClinicalVaultSource.DAVIDSON,
                pageReference = pageRef,
                chapter = chapter,
                diagnosticCriteria = diagnostic,
                pharmacotherapy = pharmaco,
                criticalPearls = criticalPearls,
                redFlags = redFlags
            )
        }

        private fun resultsIdSafe(value: String): String =
            value.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

        fun parsePearlsFromStream(
            inputStream: InputStream,
            forceHarrison: Boolean = false,
            idPrefix: String = "ckv"
        ): List<ClinicalKnowledgePearl> {
            return runCatching {
                inputStream.source().buffer().use { bufferedSource ->
                    val reader = JsonReader.of(bufferedSource)
                    if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) return emptyList()
                    val results = ArrayList<ClinicalKnowledgePearl>(2048)
                    var index = 0
                    reader.beginArray()
                    while (reader.hasNext()) {
                        var book = ""
                        var page = 0
                        var category = ""
                        var keyword = ""
                        var summary = ""

                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "book", "source_book", "sourceBook" -> book = reader.nextStringOrEmpty()
                                "page", "page_number" -> page = reader.nextIntOrZero()
                                "category", "specialty" -> category = reader.nextStringOrEmpty()
                                "keyword", "topic" -> keyword = reader.nextStringOrEmpty()
                                "summary", "clinical_summary", "clinical_pearl", "pearl" -> summary = reader.nextStringOrEmpty()
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()

                        if (summary.isNotBlank() || book.isNotBlank()) {
                            val (cleanBook, isHarrison) = normalizeBookTitle(book, forceHarrison)
                            val tag = classifyCategory(category, summary)
                            val id = "${idPrefix}_${index}_p$page"
                            results.add(
                                ClinicalKnowledgePearl(
                                    id = id,
                                    book = book,
                                    cleanBookTitle = cleanBook,
                                    page = page,
                                    rawCategory = category,
                                    categoryTag = tag,
                                    keyword = keyword.ifBlank { if (isHarrison) "Internal Medicine" else "Clinical Protocol" },
                                    summary = summary.trim(),
                                    isHarrison = isHarrison,
                                    isCached = true,
                                    cachedAtLabel = if (isHarrison) {
                                        "Harrison's Internal Medicine (21st Ed)"
                                    } else {
                                        "Master Clinical Knowledge Vault"
                                    },
                                    sourceVault = if (isHarrison) ClinicalVaultSource.HARRISON else ClinicalVaultSource.MASTER_VAULT,
                                    pageReference = if (page > 0) "$page" else ""
                                )
                            )
                            index++
                        }
                    }
                    reader.endArray()
                    results
                }
            }.getOrDefault(emptyList())
        }

        private fun JsonReader.nextStringOrEmpty(): String {
            return if (peek() == JsonReader.Token.NULL) {
                nextNull<Unit>()
                ""
            } else {
                runCatching { nextString() }.getOrElse {
                    skipValue()
                    ""
                }
            }
        }

        private fun JsonReader.nextIntOrZero(): Int {
            return if (peek() == JsonReader.Token.NULL) {
                nextNull<Unit>()
                0
            } else {
                runCatching { nextInt() }.getOrElse {
                    skipValue()
                    0
                }
            }
        }

        private fun JsonReader.nextStringList(): List<String> {
            if (peek() != JsonReader.Token.BEGIN_ARRAY) {
                skipValue()
                return emptyList()
            }
            val list = mutableListOf<String>()
            beginArray()
            while (hasNext()) {
                val item = nextStringOrEmpty().trim()
                if (item.isNotEmpty()) list.add(item)
            }
            endArray()
            return list
        }

        internal fun buildIndexTrie(pearls: List<ClinicalKnowledgePearl>): MedicalPrefixTrie {
            val trie = MedicalPrefixTrie()
            for (pearl in pearls) {
                trie.insert(pearl.cleanBookTitle, pearl.id)
                if (pearl.keyword.isNotBlank()) {
                    trie.insert(pearl.keyword, pearl.id)
                }
                if (pearl.chapter.isNotBlank()) {
                    trie.insert(pearl.chapter, pearl.id)
                }
                if (pearl.rawCategory.isNotBlank()) {
                    trie.insert(pearl.rawCategory, pearl.id)
                }
                trie.insert(pearl.categoryTag.labelEn, pearl.id)
                trie.insert(pearl.categoryTag.labelAr, pearl.id)
                val combinedText = buildString {
                    append(pearl.summary.take(360))
                    if (pearl.criticalPearls.isNotBlank()) {
                        append(' ')
                        append(pearl.criticalPearls)
                    }
                    pearl.redFlags.forEach {
                        append(' ')
                        append(it)
                    }
                }
                val summaryTokens = MedicalSearchAccelerator.tokenizeNormalized(
                    text = combinedText,
                    includeLightStems = true
                )
                for (tok in summaryTokens) {
                    if (tok.length >= 3) {
                        trie.insert(tok, pearl.id)
                    }
                }
            }
            return trie
        }
    }
}
