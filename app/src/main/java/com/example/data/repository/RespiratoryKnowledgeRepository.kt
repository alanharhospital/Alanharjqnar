package com.example.data.repository

import android.content.Context
import com.example.core.search.MedicalPrefixTrie
import com.example.core.search.MedicalSearchAccelerator
import com.example.data.remote.MultiDatabaseSearchService
import com.example.domain.model.RespiratoryCapsule
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.Buffer
import okio.buffer
import okio.source
import java.io.File
import java.io.InputStream

/**
 * Lazy, Zero-Hang repository for `respiratory_master_database.json` (983 textbook capsules).
 * - Parses JSON lazily on `Dispatchers.IO` inside a timeout-protected coroutine.
 * - Indexes all capsule `topics`, `sourceBook`, and clinical summary keywords into an in-memory [MedicalPrefixTrie].
 * - Provides zero-latency offline search across `topics` and `summary` using Prefix Trie +
 *   Arabic light-stemming + bounded Levenshtein Distance (`maxEdits = 2`).
 */
class RespiratoryKnowledgeRepository(
    private val context: Context? = null,
    private val assetFileName: String = DEFAULT_ASSET_NAME,
    private val coreKnowledgeAssetName: String = CORE_KNOWLEDGE_ASSET_NAME
) {

    @Volatile
    private var cachedCapsules: List<RespiratoryCapsule>? = null

    @Volatile
    private var cachedCorePearls: List<RespiratoryCapsule>? = null

    @Volatile
    private var cachedUnifiedCapsules: List<RespiratoryCapsule>? = null

    @Volatile
    private var cachedById: Map<String, RespiratoryCapsule> = emptyMap()

    @Volatile
    private var cachedTrie: MedicalPrefixTrie? = null

    private val loadMutex = Mutex()

    /**
     * Lazily loads and indexes all 983 [RespiratoryCapsule] records from `respiratory_master_database.json`
     * alongside `core_clinical_knowledge.json` (Internal Med, Surgery, ICU pearls) on [Dispatchers.IO]
     * with Zero-Hang timeout protection (`withTimeoutOrNull(10_000L)`).
     */
    suspend fun getAllCapsules(): List<RespiratoryCapsule> {
        cachedCapsules?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedCapsules.orEmpty()
    }

    /**
     * Lazily returns the Internal Medicine, Surgery, and ICU clinical pearls from `core_clinical_knowledge.json`.
     */
    suspend fun getCoreClinicalPearls(): List<RespiratoryCapsule> {
        cachedCorePearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedCorePearls.orEmpty()
    }

    /**
     * Returns the unified pool of `core_clinical_knowledge.json` + `respiratory_master_database.json`.
     */
    suspend fun getAllUnifiedKnowledgeCapsules(): List<RespiratoryCapsule> {
        cachedUnifiedCapsules?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedUnifiedCapsules.orEmpty()
    }

    private suspend fun ensureLoaded() {
        if (cachedCapsules != null && cachedUnifiedCapsules != null) return
        loadMutex.withLock {
            if (cachedCapsules != null && cachedUnifiedCapsules != null) return@withLock
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                    runCatching {
                        val coreParsed = openAssetOrFallbackStream(context, coreKnowledgeAssetName)
                            ?.use { parseCapsulesFromStream(it) }
                            .orEmpty()
                        val respParsed = openAssetOrFallbackStream(context, assetFileName)
                            ?.use { parseCapsulesFromStream(it) }
                            .orEmpty()
                        val combined = (coreParsed + respParsed).distinctBy { it.id }
                        if (combined.isNotEmpty()) {
                            val trie = buildIndexTrie(combined)
                            cachedById = combined.associateBy { it.id }
                            cachedTrie = trie
                            cachedCorePearls = coreParsed
                            cachedCapsules = respParsed
                            cachedUnifiedCapsules = combined
                        }
                    }
                }
            }
        }
    }

    /**
     * Searches across `topics`, `summary`, and `sourceBook` offline with zero latency across both
     * `core_clinical_knowledge.json` (Internal Med, Surgery, ICU) and `respiratory_master_database.json` using:
     * 1. Arabic-to-English clinical synonym bridge (so Arabic queries like "ربو" / "التهوية الميكانيكية" match English capsules).
     * 2. Arabic light-stemming (`أ, إ, آ -> ا`, `ة -> ه`) & diacritics stripping.
     * 3. In-memory Prefix Trie (`MedicalPrefixTrie`).
     * 4. Bounded Levenshtein Distance (`maxEdits = 2`) for typo-tolerant medical search.
     */
    suspend fun searchCapsules(
        query: String,
        limit: Int = 40,
        maxEdits: Int = 2
    ): List<RespiratoryCapsule> {
        val all = getAllUnifiedKnowledgeCapsules()
        if (all.isEmpty()) return emptyList()

        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return all.take(limit)
        }

        return withContext(Dispatchers.Default) {
            val translatedQuery = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(trimmed)
            val combinedQuery = if (!translatedQuery.equals(trimmed, ignoreCase = true)) {
                "$trimmed $translatedQuery"
            } else {
                trimmed
            }

            val trie = cachedTrie
            val trieCandidateIds: Set<String> = trie?.searchPayloadIdsWithTypoTolerance(
                query = combinedQuery,
                maxEdits = maxEdits,
                limit = limit * 6
            ).orEmpty()

            val candidatePool = if (trieCandidateIds.isNotEmpty()) {
                val fromTrie = trieCandidateIds.mapNotNull { cachedById[it] }
                if (fromTrie.size >= limit) fromTrie else (fromTrie + all).distinctBy { it.id }
            } else {
                all
            }

            val scored = ArrayList<Pair<RespiratoryCapsule, Double>>(candidatePool.size)
            for (capsule in candidatePool) {
                val primaryFields = capsule.topics + listOf(capsule.cleanSourceBookTitle)
                val secondaryFields = listOf(capsule.summary)

                var score = MedicalSearchAccelerator.scoreDocumentMatch(
                    query = combinedQuery,
                    primaryFields = primaryFields,
                    secondaryFields = secondaryFields,
                    maxEdits = maxEdits
                )
                if (capsule.id in trieCandidateIds) {
                    score += 3.0
                }
                if (score > 0.0) {
                    scored.add(capsule to score)
                }
            }

            scored
                .sortedWith(
                    compareByDescending<Pair<RespiratoryCapsule, Double>> { it.second }
                        .thenByDescending { it.first.topics.size }
                        .thenBy { it.first.page }
                )
                .take(limit)
                .map { it.first }
        }
    }

    /**
     * Instant prefix auto-complete suggestions from the indexed [MedicalPrefixTrie].
     */
    suspend fun suggestTopics(prefix: String, limit: Int = 10): List<String> {
        getAllUnifiedKnowledgeCapsules()
        val trie = cachedTrie ?: return emptyList()
        val translated = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(prefix.trim())
        return trie.searchPrefix(translated.ifBlank { prefix }, limit = limit)
    }

    companion object {
        const val DEFAULT_ASSET_NAME = "respiratory_master_database.json"
        const val CORE_KNOWLEDGE_ASSET_NAME = "core_clinical_knowledge.json"
        private const val LOAD_TIMEOUT_MS = 10_000L

        @Volatile
        private var sharedInstance: RespiratoryKnowledgeRepository? = null

        fun getInstance(context: Context? = null): RespiratoryKnowledgeRepository {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: RespiratoryKnowledgeRepository(context?.applicationContext).also {
                    sharedInstance = it
                }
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
            return RespiratoryKnowledgeRepository::class.java.classLoader
                ?.getResourceAsStream("assets/$assetFileName")
                ?: RespiratoryKnowledgeRepository::class.java.classLoader
                    ?.getResourceAsStream(assetFileName)
        }

        internal fun readAssetOrFallbackJson(context: Context?, assetFileName: String): String {
            return openAssetOrFallbackStream(context, assetFileName)
                ?.use { readInputStreamText(it) }
                ?: "[]"
        }

        private fun readInputStreamText(inputStream: InputStream): String =
            inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }

        fun parseCapsulesFromStream(inputStream: InputStream): List<RespiratoryCapsule> {
            return runCatching {
                inputStream.source().buffer().use { buffered ->
                    parseCapsulesFromReader(JsonReader.of(buffered))
                }
            }.getOrDefault(emptyList())
        }

        /**
         * Streaming Moshi [JsonReader] parser supporting both:
         * - `source_book` / `sourceBook`
         * - `page_number` / `page`
         * - `matched_topics` / `topics`
         * - `clinical_summary` / `summary`
         * - `total_book_pages` / `totalBookPages`
         */
        fun parseCapsulesJson(rawJson: String): List<RespiratoryCapsule> {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("[")) return emptyList()
            return runCatching {
                val buffer = Buffer().writeUtf8(trimmed)
                parseCapsulesFromReader(JsonReader.of(buffer))
            }.getOrDefault(emptyList())
        }

        private fun parseCapsulesFromReader(reader: JsonReader): List<RespiratoryCapsule> {
            if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) return emptyList()
            val results = ArrayList<RespiratoryCapsule>(512)
            var index = 0
            reader.beginArray()
                while (reader.hasNext()) {
                    var sourceBook = ""
                    var page = 0
                    val topics = ArrayList<String>(6)
                    var summary = ""
                    var totalPages = 0
                    var explicitId = ""
                    var specialty = "RESPIRATORY_CARE"

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "id" -> explicitId = reader.nextStringOrEmpty()
                            "source_book", "sourceBook", "book", "source" -> sourceBook = reader.nextStringOrEmpty()
                            "page_number", "page" -> page = reader.nextIntOrZero()
                            "total_book_pages", "totalBookPages" -> totalPages = reader.nextIntOrZero()
                            "clinical_summary", "summary", "content", "pearl" -> summary = reader.nextStringOrEmpty()
                            "specialty", "specialty_track", "category" -> {
                                val sp = reader.nextStringOrEmpty().trim()
                                if (sp.isNotEmpty()) specialty = sp
                            }
                            "matched_topics", "topics", "keywords" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        val topic = reader.nextStringOrEmpty().trim()
                                        if (topic.isNotEmpty()) topics.add(topic)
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

                    if (sourceBook.isNotBlank() || summary.isNotBlank() || topics.isNotEmpty()) {
                        val generatedId = explicitId.ifBlank {
                            "resp_cap_${index}_${sourceBook.take(18).replace(Regex("[^a-zA-Z0-9]"), "_")}_p$page"
                        }
                        results.add(
                            RespiratoryCapsule(
                                id = generatedId,
                                sourceBook = sourceBook,
                                page = page,
                                topics = topics,
                                summary = summary,
                                totalBookPages = totalPages,
                                specialty = specialty,
                                isCached = true
                            )
                        )
                        index++
                    }
                }
                reader.endArray()
            return results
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

        internal fun buildIndexTrie(capsules: List<RespiratoryCapsule>): MedicalPrefixTrie {
            val trie = MedicalPrefixTrie()
            for (capsule in capsules) {
                for (topic in capsule.topics) {
                    trie.insert(topic, capsule.id)
                }
                if (capsule.specialty.isNotBlank()) {
                    trie.insert(capsule.specialty.replace('_', ' '), capsule.id)
                }
                if (capsule.cleanSourceBookTitle.isNotBlank()) {
                    trie.insert(capsule.cleanSourceBookTitle, capsule.id)
                }
                val summaryTokens = MedicalSearchAccelerator.tokenizeNormalized(
                    text = capsule.summary.take(360),
                    includeLightStems = true
                )
                for (tok in summaryTokens) {
                    if (tok.length >= 3) {
                        trie.insert(tok, capsule.id)
                    }
                }
            }
            return trie
        }
    }
}
