package com.example.data.repository

import android.content.Context
import com.example.core.search.MedicalPrefixTrie
import com.example.core.search.MedicalSearchAccelerator
import com.example.data.remote.MultiDatabaseSearchService
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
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
 * - `master_clinical_knowledge.json` (Unified Diagnostic, Drug, Protocol & Textbook Knowledge Base)
 *
 * Uses streaming Moshi [JsonReader] on [Dispatchers.IO] wrapped in [withTimeoutOrNull(10_000L)]
 * and indexes both datasets into an in-memory [MedicalPrefixTrie] with Arabic light-stemming
 * (`أ, إ, آ -> ا`, `ة -> ه`, diacritic stripping) and bounded Levenshtein (`maxEdits = 2`).
 */
class ClinicalKnowledgeRepository(
    private val context: Context? = null,
    private val harrisonAssetName: String = HARRISON_ASSET_NAME,
    private val masterAssetName: String = MASTER_ASSET_NAME
) {
    @Volatile
    private var cachedHarrisonPearls: List<ClinicalKnowledgePearl>? = null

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

                        val masterParsed = openAssetOrFallbackStream(context, masterAssetName)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = false, idPrefix = "master") }
                            .orEmpty()

                        val seenContentKeys = HashSet<String>(harrisonParsed.size + masterParsed.size)
                        val merged = ArrayList<ClinicalKnowledgePearl>(harrisonParsed.size + masterParsed.size)

                        for (pearl in harrisonParsed) {
                            val dedupKey = dedupKeyFor(pearl)
                            if (seenContentKeys.add(dedupKey)) {
                                merged.add(pearl)
                            }
                        }
                        for (pearl in masterParsed) {
                            val dedupKey = dedupKeyFor(pearl)
                            if (seenContentKeys.add(dedupKey)) {
                                merged.add(pearl)
                            }
                        }

                        if (merged.isNotEmpty()) {
                            val trie = buildIndexTrie(merged)
                            cachedHarrisonPearls = harrisonParsed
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
        val all = getAllClinicalPearls()
        if (all.isEmpty()) return emptyList()

        return withContext(Dispatchers.Default) {
            val scopedPool = all.filter { pearl ->
                val matchesScope = when (scope) {
                    ClinicalKnowledgeScope.ALL -> true
                    ClinicalKnowledgeScope.HARRISON_VAULT -> pearl.isHarrison
                    ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS ->
                        pearl.categoryTag == ClinicalCategoryTag.TREATMENT ||
                            pearl.categoryTag == ClinicalCategoryTag.DIAGNOSIS ||
                            pearl.categoryTag == ClinicalCategoryTag.MANAGEMENT ||
                            pearl.categoryTag == ClinicalCategoryTag.PROTOCOL ||
                            pearl.categoryTag == ClinicalCategoryTag.DRUG
                }
                val matchesCategory = categoryFilter == null || pearl.categoryTag == categoryFilter
                matchesScope && matchesCategory
            }
            if (scopedPool.isEmpty()) return@withContext emptyList()

            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext scopedPool
                    .sortedWith(
                        compareByDescending<ClinicalKnowledgePearl> {
                            when (scope) {
                                ClinicalKnowledgeScope.HARRISON_VAULT -> if (it.isHarrison) 2 else 0
                                ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS ->
                                    when (it.categoryTag) {
                                        ClinicalCategoryTag.TREATMENT, ClinicalCategoryTag.DIAGNOSIS -> 3
                                        ClinicalCategoryTag.PROTOCOL, ClinicalCategoryTag.MANAGEMENT -> 2
                                        else -> 1
                                    }
                                ClinicalKnowledgeScope.ALL -> if (it.isHarrison) 1 else 0
                            }
                        }.thenByDescending { it.summary.length.coerceAtMost(260) }
                    )
                    .take(limit)
            }

            val expandedQuery = buildBilingualExpandedQuery(trimmed)
            val trie = cachedTrie
            val trieCandidateIds: Set<String> = trie?.searchPayloadIdsWithTypoTolerance(
                query = expandedQuery,
                maxEdits = maxEdits,
                limit = limit * 10
            ).orEmpty()

            val scopedIdSet = scopedPool.asSequence().map { it.id }.toHashSet()
            val filteredTrieIds = trieCandidateIds.filterTo(HashSet()) { it in scopedIdSet }

            val candidatePool = if (filteredTrieIds.isNotEmpty()) {
                val fromTrie = filteredTrieIds.mapNotNull { cachedById[it] }
                if (fromTrie.size >= limit * 2) fromTrie else (fromTrie + scopedPool).distinctBy { it.id }
            } else {
                scopedPool
            }

            val scored = ArrayList<Pair<ClinicalKnowledgePearl, Double>>(candidatePool.size)
            for (pearl in candidatePool) {
                val primaryFields = listOf(
                    pearl.cleanBookTitle,
                    pearl.keyword,
                    pearl.categoryTag.labelEn,
                    pearl.categoryTag.labelAr,
                    pearl.rawCategory
                )
                val secondaryFields = listOf(pearl.summary)

                var score = MedicalSearchAccelerator.scoreDocumentMatch(
                    query = expandedQuery,
                    primaryFields = primaryFields,
                    secondaryFields = secondaryFields,
                    maxEdits = maxEdits
                )
                if (pearl.id in filteredTrieIds) {
                    score += 3.0
                }
                if (pearl.isHarrison && (scope == ClinicalKnowledgeScope.HARRISON_VAULT || scope == ClinicalKnowledgeScope.ALL)) {
                    score += 1.5
                }
                if (score > 0.0) {
                    scored.add(pearl to score)
                }
            }

            scored
                .sortedWith(
                    compareByDescending<Pair<ClinicalKnowledgePearl, Double>> { it.second }
                        .thenByDescending { it.first.isHarrison }
                        .thenBy { it.first.page }
                )
                .take(limit)
                .map { it.first }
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
        const val MASTER_ASSET_NAME = "master_clinical_knowledge.json"
        private const val LOAD_TIMEOUT_MS = 10_000L
        private const val GENERIC_EN_FALLBACK = "respiratory critical care intensive care guideline"

        private val INTERNAL_MED_ARABIC_SYNONYMS: List<Pair<List<String>, String>> = listOf(
            listOf("كلوي", "الكلى", "فشل كلوي", "كلية", "كلى") to "kidney renal failure transplantation",
            listOf("سمنة", "بدانة", "السمنة") to "obesity",
            listOf("سكري", "السكري", "سكر") to "diabetes mellitus hyperglycemia insulin",
            listOf("فطريات", "فطرية", "فطري") to "fungal infections amphotericin",
            listOf("الم", "الالم", "وجع", "الم عصبي") to "pain neuropathic opioids analgesic",
            listOf("صداع", "الشقيقة", "شقيقة", "الصداع") to "headache migraine",
            listOf("اكتئاب", "الاكتئاب") to "depression",
            listOf("هذيان", "الهذيان") to "delirium haloperidol",
            listOf("التهاب رئوي", "ذات الرئة") to "pneumonia",
            listOf("قصور القلب", "فشل القلب", "قلب") to "heart failure congestive",
            listOf("ضغط", "ارتفاع الضغط") to "hypertension",
            listOf("سرطان", "ورم", "اورام") to "cancer oncology carcinoma",
            listOf("ربو", "الربو") to "asthma",
            listOf("علاج", "معالجة", "دواء", "ادوية", "جرعة") to "treatment therapy dose first-line",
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
                                    }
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

        internal fun buildIndexTrie(pearls: List<ClinicalKnowledgePearl>): MedicalPrefixTrie {
            val trie = MedicalPrefixTrie()
            for (pearl in pearls) {
                trie.insert(pearl.cleanBookTitle, pearl.id)
                if (pearl.keyword.isNotBlank()) {
                    trie.insert(pearl.keyword, pearl.id)
                }
                if (pearl.rawCategory.isNotBlank()) {
                    trie.insert(pearl.rawCategory, pearl.id)
                }
                trie.insert(pearl.categoryTag.labelEn, pearl.id)
                trie.insert(pearl.categoryTag.labelAr, pearl.id)
                val summaryTokens = MedicalSearchAccelerator.tokenizeNormalized(
                    text = pearl.summary.take(360),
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
