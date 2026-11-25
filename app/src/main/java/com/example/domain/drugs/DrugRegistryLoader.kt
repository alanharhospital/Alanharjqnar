package com.example.domain.drugs

import android.content.Context
import com.example.core.security.ClinicalSecurityGuard
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.InputStream
import java.util.Locale

object DrugRegistryLoader {

    const val DEFAULT_ASSET_NAME = "drug_registry.json"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val listType = Types.newParameterizedType(
        List::class.java,
        DrugMonograph::class.java
    )
    private val adapter = moshi.adapter<List<DrugMonograph>>(listType)

    @Volatile
    private var cachedDrugs: List<DrugMonograph>? = null

    private val lock = Any()

    /**
     * Loads and caches drug monographs in RAM for 0ms clinical search.
     */
    fun loadFromAssets(
        context: Context,
        assetFileName: String = DEFAULT_ASSET_NAME
    ): List<DrugMonograph> {
        cachedDrugs?.let { if (it.isNotEmpty()) return it }
        synchronized(lock) {
            cachedDrugs?.let { if (it.isNotEmpty()) return it }
            val loaded = ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
                context.assets.open(assetFileName).use { stream ->
                    loadFromStream(stream)
                }
            }
            if (loaded.isNotEmpty()) {
                cachedDrugs = loaded
            }
            return loaded
        }
    }

    fun loadFromStream(inputStream: InputStream): List<DrugMonograph> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseJson(text)
        }
    }

    fun parseJson(json: String): List<DrugMonograph> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val parsed = adapter.fromJson(json).orEmpty()
            val seenIds = LinkedHashSet<String>()
            parsed.filter { item ->
                val id = item.id.trim()
                val name = item.genericName.trim()
                id.isNotEmpty() && name.isNotEmpty() && seenIds.add(id.uppercase(Locale.ROOT))
            }
        }
    }

    /**
     * Fast case-insensitive tokenized search with input sanitization and optional pregnancy category filter.
     */
    fun searchAndFilter(
        drugs: List<DrugMonograph>,
        query: String,
        category: DrugFilterCategory = DrugFilterCategory.ALL,
        pregnancyFilter: String? = null
    ): List<DrugMonograph> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val categoryFiltered = if (category == DrugFilterCategory.ALL) {
                drugs
            } else {
                drugs.filter { it.matchesCategory(category) }
            }

            val pregCode = pregnancyFilter?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            val pregnancyFiltered = if (pregCode == null) {
                categoryFiltered
            } else {
                categoryFiltered.filter { it.normalizedPregnancyCategory == pregCode }
            }

            val sanitizedQuery = ClinicalSecurityGuard.sanitizeClinicalInput(query)
                .lowercase(Locale.ROOT)
            if (sanitizedQuery.isEmpty()) {
                return@safeExecute pregnancyFiltered
            }

            val tokens = sanitizedQuery
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }

            pregnancyFiltered
                .mapNotNull { drug ->
                    val score = scoreMatch(drug, sanitizedQuery, tokens)
                    if (score > 0) drug to score else null
                }
                .sortedWith(
                    compareByDescending<Pair<DrugMonograph, Int>> { it.second }
                        .thenBy { it.first.genericName }
                )
                .map { it.first }
        }
    }

    private fun scoreMatch(
        drug: DrugMonograph,
        fullQuery: String,
        tokens: List<String>
    ): Int {
        val genericLower = drug.genericName.lowercase(Locale.ROOT)
        val tradeLower = drug.tradeNames.map { it.lowercase(Locale.ROOT) }
        val classLower = drug.drugClass.lowercase(Locale.ROOT)
        val indicationsLower = drug.indications.map { it.lowercase(Locale.ROOT) }
        val idLower = drug.id.lowercase(Locale.ROOT)

        val searchableCorpus = buildString {
            append(idLower).append(' ')
            append(genericLower).append(' ')
            tradeLower.forEach { append(it).append(' ') }
            append(classLower).append(' ')
            indicationsLower.forEach { append(it).append(' ') }
            append(drug.renalAdjustment.lowercase(Locale.ROOT))
        }

        if (!tokens.all { token -> searchableCorpus.contains(token) }) {
            return 0
        }

        return when {
            idLower == fullQuery || genericLower == fullQuery -> 100
            genericLower.startsWith(fullQuery) -> 90
            tradeLower.any { it.startsWith(fullQuery) } -> 85
            genericLower.contains(fullQuery) -> 75
            tradeLower.any { it.contains(fullQuery) } -> 70
            classLower.contains(fullQuery) -> 55
            indicationsLower.any { it.contains(fullQuery) } -> 45
            else -> 25
        }
    }
}
