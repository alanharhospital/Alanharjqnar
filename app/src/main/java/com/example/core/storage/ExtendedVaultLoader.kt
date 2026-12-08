package com.example.core.storage

import android.content.Context
import android.util.Log
import com.example.core.search.ClinicalSearchResilience
import com.example.core.clinical.ClinicalTopicScopeGuard
import com.example.domain.clinical.model.ClinicalCalculatorModel
import com.example.domain.clinical.model.ClinicalDecisionTree
import com.example.domain.clinical.model.CurrentCapsule
import com.example.domain.clinical.model.MandellCapsule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Locale

/**
 * EXTENDED CLINICAL VAULTS — unified, 100% offline asset reader.
 *
 * Loads the four strategic vaults shipped in `app/src/main/assets/clinical_vaults/`:
 *  - `mandell_infectious_pearls_vault.json`
 *  - `current_medical_diagnosis_vault.json`
 *  - `clinical_calculators_engine_vault.json`
 *  - `clinical_decision_trees_vault.json`
 *
 * Design guarantees (architectural directive):
 *  - **Zero new dependencies** — Android's bundled `org.json` only.
 *  - **Zero UI hang** — parsing runs on [Dispatchers.IO] behind a [Mutex] + `withTimeoutOrNull`
 *    guard; every accessor is a plain O(1) map read once warm.
 *  - **Never throws** — a missing/corrupt asset degrades to an empty vault (the screens then render
 *    the explicit "no exact protocol mapped" notice) instead of crashing.
 *  - **Topic-scope aware** — every capsule keeps its clinical family so the guard added in
 *    `dd1a088` can refuse a cross-family deck.
 */
class ExtendedVaultLoader private constructor(
    private val context: Context? = null
) {

    private val loadMutex = Mutex()

    @Volatile
    private var extracted: ExtractedVaults? = null

    /** Immutable snapshot of every parsed vault, indexed for O(1) lookup. */
    data class ExtractedVaults(
        val mandellById: Map<String, MandellCapsule>,
        val mandellList: List<MandellCapsule>,
        val currentById: Map<String, CurrentCapsule>,
        val currentList: List<CurrentCapsule>,
        val calculators: List<ClinicalCalculatorModel>,
        val calculatorsById: Map<String, ClinicalCalculatorModel>,
        val trees: Map<String, ClinicalDecisionTree>,
        val referenceLabels: List<String>
    ) {
        val isEmpty: Boolean
            get() = mandellList.isEmpty() && currentList.isEmpty() &&
                calculators.isEmpty() && trees.isEmpty()
    }

    // ---------------------------------------------------------------------------------------
    // Warm-up
    // ---------------------------------------------------------------------------------------

    /**
     * Loads (once) and returns the vault snapshot. The first call parses on [Dispatchers.IO];
     * every later call is an O(1) field read.
     */
    suspend fun load(): ExtractedVaults {
        extracted?.let { return it }
        return loadMutex.withLock {
            extracted?.let { return@withLock it }
            val parsed = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                withContext(Dispatchers.IO) { parseAll() }
            } ?: emptyVaults()
            extracted = parsed
            parsed
        }
    }

    /** True once the vault has been parsed (used to skip a second spinner on re-entry). */
    val isWarm: Boolean get() = extracted != null

    // ---------------------------------------------------------------------------------------
    // Public accessors (directive Phase 3)
    // ---------------------------------------------------------------------------------------

    suspend fun getAllMandellCapsules(): List<MandellCapsule> = load().mandellList

    suspend fun getAllCurrentCapsules(): List<CurrentCapsule> = load().currentList

    suspend fun getMandellCapsule(syndromeId: String): MandellCapsule? {
        val vaults = load()
        val key = normalizeId(syndromeId)
        return vaults.mandellById[key]
            ?: vaults.mandellList.firstOrNull { normalizeId(it.syndromeId) == key }
    }

    suspend fun getCurrentCapsule(syndromeId: String): CurrentCapsule? {
        val vaults = load()
        val key = normalizeId(syndromeId)
        return vaults.currentById[key]
            ?: vaults.currentList.firstOrNull { normalizeId(it.syndromeId) == key }
    }

    suspend fun getAllCalculators(): List<ClinicalCalculatorModel> = load().calculators

    suspend fun getCalculator(calcId: String): ClinicalCalculatorModel? {
        val vaults = load()
        return vaults.calculatorsById[normalizeId(calcId)]
    }

    suspend fun getDecisionTree(treeId: String): ClinicalDecisionTree? = load().trees[normalizeId(treeId)]

    suspend fun getAllDecisionTrees(): List<ClinicalDecisionTree> = load().trees.values.toList()

    // ---------------------------------------------------------------------------------------
    // Topic-aware lookup used by the Discover / Guidelines screens
    // ---------------------------------------------------------------------------------------

    /**
     * Resolves the Mandell + CMDT capsules whose deck belongs to the *same clinical family* as
     * [topic]. "maycardi infraction" is canonicalised to myocardial infarction first, so a
     * misspelled query still finds its deck.
     */
    suspend fun capsulesForTopic(topic: String): TopicCapsules {
        val vaults = load()
        val resolved = ClinicalSearchResilience.resolve(topic)
        val canonical = resolved.canonical.ifBlank { topic.trim() }
        if (canonical.isBlank()) return TopicCapsules.EMPTY

        val profile = ClinicalTopicScopeGuard.resolveTopic(
            resolved.concept?.canonicalEn ?: canonical
        )

        // Matching is explicit-first: a capsule is eligible when
        //   1. its syndrome id literally appears in the query ("COMMUNITY_ACQUIRED_PNEUMONIA"), or
        //   2. the query contains one of its match keys ("Pneumonia", "DVT"), or
        //   3. it shares the resolved clinical family, or
        //   4. it is the single unambiguous capsule of a one-deck family (convenience, never a leak:
        //      the family itself already came from the guard).
        // A capsule with an UNKNOWN family is only reachable through rule 1 or 2.
        val needle = canonical.lowercase(Locale.ROOT)

        val mandell = vaults.mandellList.filter { capsule ->
            matchesTopic(capsule.syndromeId, capsule.family, capsule.matchKeys, needle, profile, vaults.mandellList.size) &&
                (profile.isResolved || capsule.matchKeys.any { needle.contains(it) })
        }

        val current = vaults.currentList.filter { capsule ->
            matchesTopic(capsule.syndromeId, capsule.family, capsule.matchKeys, needle, profile, vaults.currentList.size) &&
                (profile.isResolved || capsule.matchKeys.any { needle.contains(it) })
        }

        return TopicCapsules(
            mandell = mandell,
            current = current,
            resolvedTopic = profile.canonicalName.ifBlank { canonical }
        )
    }

    private fun matchesTopic(
        syndromeId: String,
        family: com.example.core.clinical.ClinicalTopicFamily,
        matchKeys: List<String>,
        needle: String,
        profile: com.example.core.clinical.ClinicalTopicProfile,
        familySize: Int
    ): Boolean {
        val idKey = normalizeId(syndromeId).lowercase(Locale.ROOT)
        if (needle.isNotBlank() && (needle.contains(idKey) || idKey.contains(needle.replace(' ', '_')))) return true
        if (matchKeys.any { key -> key.length >= 4 && needle.contains(key) }) return true

        if (!profile.isResolved) return false
        // Never attach a deck of another identifiable family.
        if (family != com.example.core.clinical.ClinicalTopicFamily.UNKNOWN && family != profile.family) return false
        if (family == profile.family) {
            return if (familySize <= 1) true else familyHasUniqueTopic(matchKeys, needle)
        }
        return false
    }

    /**
     * Within a multi-deck family, prefer the capsule whose own topic words intersect the query
     * ("malaria" vs the five Mandell decks) instead of returning the whole family.
     */
    private fun familyHasUniqueTopic(matchKeys: List<String>, needle: String): Boolean =
        matchKeys.any { key -> key.length >= 4 && needle.contains(key) }

    data class TopicCapsules(
        val mandell: List<MandellCapsule>,
        val current: List<CurrentCapsule>,
        val resolvedTopic: String
    ) {
        val isEmpty: Boolean get() = mandell.isEmpty() && current.isEmpty()

        companion object {
            val EMPTY = TopicCapsules(emptyList(), emptyList(), "")
        }
    }

    // ---------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------

    private fun parseAll(): ExtractedVaults {
        val labels = mutableListOf<String>()

        val mandellList = runCatching {
            val root = JSONObject(readAsset(MANDELL_ASSET))
            root.firstStringOrEmpty("reference").takeIf { it.isNotBlank() }?.let { labels += it }
            val capsules = root.optJSONArray("capsules") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until capsules.length()) {
                    val item = capsules.optJSONObject(index) ?: continue
                    runCatching { MandellCapsule.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.syndromeId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Mandell vault unavailable: ${it.message}")
            emptyList()
        }

        val currentList = runCatching {
            val root = JSONObject(readAsset(CURRENT_ASSET))
            root.firstStringOrEmpty("reference").takeIf { it.isNotBlank() }?.let { labels += it }
            val capsules = root.optJSONArray("capsules") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until capsules.length()) {
                    val item = capsules.optJSONObject(index) ?: continue
                    runCatching { CurrentCapsule.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.syndromeId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "CMDT vault unavailable: ${it.message}")
            emptyList()
        }

        val calculators = runCatching {
            val root = JSONObject(readAsset(CALCULATORS_ASSET))
            val items = root.optJSONArray("calculators") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    runCatching { ClinicalCalculatorModel.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.calcId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Calculator vault unavailable: ${it.message}")
            emptyList()
        }

        val trees = runCatching {
            val root = JSONObject(readAsset(TREES_ASSET))
            val items = root.optJSONArray("algorithms") ?: return@runCatching emptyMap()
            val map = LinkedHashMap<String, ClinicalDecisionTree>()
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                runCatching { ClinicalDecisionTree.fromJson(item) }
                    .getOrNull()
                    ?.takeIf { it.treeId.isNotBlank() && it.nodes.isNotEmpty() }
                    ?.let { map[normalizeId(it.treeId)] = it }
            }
            map
        }.getOrElse {
            Log.w(TAG, "Decision-tree vault unavailable: ${it.message}")
            emptyMap<String, ClinicalDecisionTree>()
        }

        return ExtractedVaults(
            mandellById = mandellList.associateBy { normalizeId(it.syndromeId) },
            mandellList = mandellList,
            currentById = currentList.associateBy { normalizeId(it.syndromeId) },
            currentList = currentList,
            calculators = calculators,
            calculatorsById = calculators.associateBy { normalizeId(it.calcId) },
            trees = LinkedHashMap(trees),
            referenceLabels = labels.distinct()
        )
    }

    private fun emptyVaults(): ExtractedVaults = ExtractedVaults(
        mandellById = emptyMap(),
        mandellList = emptyList(),
        currentById = emptyMap(),
        currentList = emptyList(),
        calculators = emptyList(),
        calculatorsById = emptyMap(),
        trees = emptyMap(),
        referenceLabels = emptyList()
    )

    /** Reads an asset as UTF-8 text; falls back to the build-tree path when there is no Context. */
    private fun readAsset(assetPath: String): String {
        // Smart cast through a local so the nullable Context is only dereferenced when non-null.
        val appContext = context
        if (appContext != null) {
            runCatching {
                appContext.assets.open(assetPath).use { return readText(it) }
            }
        }
        val candidates = listOf(
            File("app/src/main/assets/$assetPath"),
            File("src/main/assets/$assetPath"),
            File("../app/src/main/assets/$assetPath")
        )
        for (file in candidates) {
            if (file.exists() && file.isFile) return file.readText(Charsets.UTF_8)
        }
        val stream = ExtendedVaultLoader::class.java.classLoader
            ?.getResourceAsStream("assets/$assetPath")
            ?: ExtendedVaultLoader::class.java.classLoader?.getResourceAsStream(assetPath)
        if (stream != null) return stream.use { readText(it) }
        throw IllegalStateException("Asset not found: $assetPath")
    }

    private fun readText(stream: InputStream): String =
        stream.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun JSONObject.firstStringOrEmpty(key: String): String =
        if (has(key) && !isNull(key)) optString(key, "") else ""

    companion object {
        private const val TAG = "ExtendedVaultLoader"
        private const val LOAD_TIMEOUT_MS = 10_000L

        const val MANDELL_ASSET = "clinical_vaults/mandell_infectious_pearls_vault.json"
        const val CURRENT_ASSET = "clinical_vaults/current_medical_diagnosis_vault.json"
        const val CALCULATORS_ASSET = "clinical_vaults/clinical_calculators_engine_vault.json"
        const val TREES_ASSET = "clinical_vaults/clinical_decision_trees_vault.json"

        val ALL_ASSETS: List<String> = listOf(MANDELL_ASSET, CURRENT_ASSET, CALCULATORS_ASSET, TREES_ASSET)

        @Volatile
        private var sharedInstance: ExtendedVaultLoader? = null

        /** Process-wide singleton (instant O(1) access after the first screen visit). */
        fun getInstance(context: Context? = null): ExtendedVaultLoader {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: ExtendedVaultLoader(context?.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        internal fun normalizeId(raw: String): String =
            raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
    }
}
