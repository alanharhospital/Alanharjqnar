package com.example.data.repository

import android.content.Context
import com.example.core.search.MedicalPrefixTrie
import com.example.core.search.MedicalSearchAccelerator
import com.example.domain.nursing.NursingCarePlan
import com.example.domain.nursing.NursingCareVaultData
import com.example.domain.nursing.NursingProcessFacet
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
 * Lazy, Zero-Hang streaming repository for `master_nursing_care_vault.json`
 * (Brunner & Suddarth's Medical-Surgical Nursing 5-step NANDA care plans).
 */
class NursingCarePlanRepository(
    private val context: Context? = null,
    private val assetName: String = NURSING_VAULT_ASSET_NAME
) {
    @Volatile
    private var cachedVault: NursingCareVaultData? = null

    @Volatile
    private var cachedById: Map<String, NursingCarePlan> = emptyMap()

    @Volatile
    private var cachedTrie: MedicalPrefixTrie? = null

    private val loadMutex = Mutex()

    suspend fun getVault(): NursingCareVaultData {
        cachedVault?.let { if (it.plans.isNotEmpty()) return it }
        ensureLoaded()
        return cachedVault ?: NursingCareVaultData()
    }

    suspend fun getAllPlans(): List<NursingCarePlan> = getVault().plans

    private suspend fun ensureLoaded() {
        if (cachedVault != null && cachedTrie != null) return
        loadMutex.withLock {
            if (cachedVault != null && cachedTrie != null) return@withLock
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                    runCatching {
                        val parsed = openAssetOrFallbackStream(context, assetName)
                            ?.use { stream -> parseVaultFromStream(stream) }
                        if (parsed != null && parsed.plans.isNotEmpty()) {
                            cachedById = parsed.plans.associateBy { it.id }
                            cachedTrie = buildTrie(parsed.plans)
                            cachedVault = parsed
                        }
                    }
                }
            }
        }
    }

    suspend fun searchPlans(
        query: String,
        facet: NursingProcessFacet = NursingProcessFacet.ALL,
        limit: Int = 20,
        maxEdits: Int = 2
    ): List<NursingCarePlan> {
        val all = getAllPlans()
        if (all.isEmpty()) return emptyList()

        return withContext(Dispatchers.Default) {
            val facetPool = all.filter { plan ->
                when (facet) {
                    NursingProcessFacet.ALL -> true
                    NursingProcessFacet.ASSESSMENT -> plan.assessment.isNotEmpty()
                    NursingProcessFacet.DIAGNOSIS -> plan.diagnosis.isNotEmpty()
                    NursingProcessFacet.PLANNING -> plan.planning.isNotEmpty()
                    NursingProcessFacet.INTERVENTIONS -> plan.interventions.isNotEmpty()
                    NursingProcessFacet.EVALUATION -> plan.evaluation.isNotEmpty()
                    NursingProcessFacet.RED_FLAGS -> plan.redFlags.isNotEmpty()
                }
            }
            if (facetPool.isEmpty()) return@withContext emptyList()

            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext facetPool.take(limit)
            }

            val expanded = ClinicalKnowledgeRepository.buildBilingualExpandedQuery(trimmed)
            val trieIds = cachedTrie?.searchPayloadIdsWithTypoTolerance(
                query = expanded,
                maxEdits = maxEdits,
                limit = limit * 4
            ).orEmpty()

            val scored = ArrayList<Pair<NursingCarePlan, Double>>(facetPool.size)
            for (plan in facetPool) {
                val primary = listOf(plan.diseaseAr, plan.diseaseEn, plan.page, plan.referenceBook)
                val secondary = when (facet) {
                    NursingProcessFacet.ALL ->
                        plan.assessment + plan.diagnosis + plan.planning + plan.interventions + plan.evaluation + plan.redFlags
                    NursingProcessFacet.ASSESSMENT -> plan.assessment
                    NursingProcessFacet.DIAGNOSIS -> plan.diagnosis
                    NursingProcessFacet.PLANNING -> plan.planning
                    NursingProcessFacet.INTERVENTIONS -> plan.interventions
                    NursingProcessFacet.EVALUATION -> plan.evaluation
                    NursingProcessFacet.RED_FLAGS -> plan.redFlags
                }

                var score = MedicalSearchAccelerator.scoreDocumentMatch(
                    query = expanded,
                    primaryFields = primary,
                    secondaryFields = secondary,
                    maxEdits = maxEdits
                )
                if (plan.id in trieIds && facet == NursingProcessFacet.ALL) {
                    score += 3.0
                } else if (plan.id in trieIds && score > 0.0) {
                    score += 2.0
                }
                if (score > 0.0) {
                    scored.add(plan to score)
                }
            }

            scored
                .sortedByDescending { it.second }
                .take(limit)
                .map { it.first }
        }
    }

    suspend fun suggestTopics(prefix: String, limit: Int = 6): List<String> {
        getAllPlans()
        val trie = cachedTrie ?: return emptyList()
        val clean = prefix.trim()
        if (clean.isEmpty()) return emptyList()
        return trie.searchPrefix(clean, limit = limit)
    }

    companion object {
        const val NURSING_VAULT_ASSET_NAME = "master_nursing_care_vault.json"
        private const val LOAD_TIMEOUT_MS = 10_000L

        @Volatile
        private var sharedInstance: NursingCarePlanRepository? = null

        fun getInstance(context: Context? = null): NursingCarePlanRepository {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: NursingCarePlanRepository(context?.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        internal fun openAssetOrFallbackStream(context: Context?, assetFileName: String): InputStream? =
            ClinicalKnowledgeRepository.openAssetOrFallbackStream(context, assetFileName)

        fun parseVaultFromStream(inputStream: InputStream): NursingCareVaultData {
            return runCatching {
                inputStream.source().buffer().use { buffered ->
                    val reader = JsonReader.of(buffered)
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return NursingCareVaultData()
                    var vaultName = "Brunner & Suddarth Nursing Care Plans Vault"
                    var reference = "Brunner & Suddarth's Medical-Surgical Nursing (15th Ed)"
                    val parsedPlans = mutableListOf<NursingCarePlan>()

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "vault" -> vaultName = reader.nextStringOrEmpty().ifBlank { vaultName }
                            "reference" -> reference = reader.nextStringOrEmpty().ifBlank { reference }
                            "plans" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        parseSinglePlan(reader, reference)?.let { parsedPlans.add(it) }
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

                    NursingCareVaultData(
                        vaultName = vaultName,
                        reference = reference,
                        plans = parsedPlans
                    )
                }
            }.getOrDefault(NursingCareVaultData())
        }

        private fun parseSinglePlan(reader: JsonReader, defaultReference: String): NursingCarePlan? {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }
            var id = ""
            var diseaseAr = ""
            var diseaseEn = ""
            var page = ""
            var assessment = emptyList<String>()
            var diagnosis = emptyList<String>()
            var planning = emptyList<String>()
            var interventions = emptyList<String>()
            var evaluation = emptyList<String>()
            var redFlags = emptyList<String>()

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id" -> id = reader.nextStringOrEmpty()
                    "disease_ar" -> diseaseAr = reader.nextStringOrEmpty()
                    "disease_en" -> diseaseEn = reader.nextStringOrEmpty()
                    "page" -> page = reader.nextStringOrEmpty()
                    "assessment" -> assessment = reader.nextStringList()
                    "diagnosis" -> diagnosis = reader.nextStringList()
                    "planning" -> planning = reader.nextStringList()
                    "interventions" -> interventions = reader.nextStringList()
                    "evaluation" -> evaluation = reader.nextStringList()
                    "red_flags" -> redFlags = reader.nextStringList()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (diseaseEn.isBlank() && diseaseAr.isBlank()) return null
            val resolvedId = id.ifBlank { "ncp_${diseaseEn.lowercase().replace(Regex("[^a-z0-9]+"), "_")}" }
            return NursingCarePlan(
                id = resolvedId,
                diseaseAr = diseaseAr,
                diseaseEn = diseaseEn,
                page = page,
                referenceBook = defaultReference,
                assessment = assessment,
                diagnosis = diagnosis,
                planning = planning,
                interventions = interventions,
                evaluation = evaluation,
                redFlags = redFlags,
                isCached = true,
                cachedAtLabel = defaultReference
            )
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

        private fun JsonReader.nextStringList(): List<String> {
            if (peek() != JsonReader.Token.BEGIN_ARRAY) {
                skipValue()
                return emptyList()
            }
            val list = mutableListOf<String>()
            readerBeginArraySafe(this) {
                val value = nextStringOrEmpty().trim()
                if (value.isNotEmpty()) list.add(value)
            }
            return list
        }

        private inline fun readerBeginArraySafe(reader: JsonReader, block: () -> Unit) {
            reader.beginArray()
            while (reader.hasNext()) {
                block()
            }
            reader.endArray()
        }

        private fun buildTrie(plans: List<NursingCarePlan>): MedicalPrefixTrie {
            val trie = MedicalPrefixTrie()
            for (plan in plans) {
                trie.insert(plan.diseaseAr, plan.id)
                trie.insert(plan.diseaseEn, plan.id)
                trie.insert(plan.page, plan.id)
                val allBullets = plan.assessment + plan.diagnosis + plan.planning +
                    plan.interventions + plan.evaluation + plan.redFlags
                for (bullet in allBullets) {
                    val tokens = MedicalSearchAccelerator.tokenizeNormalized(bullet, includeLightStems = true)
                    for (tok in tokens) {
                        if (tok.length >= 3) {
                            trie.insert(tok, plan.id)
                        }
                    }
                }
            }
            return trie
        }
    }
}
