package com.example.data.repository

import android.content.Context
import com.example.core.security.ClinicalSecurityGuard
import com.example.domain.calculators.CalculatorDefinition
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.RespiratoryVaultCalculators
import com.example.domain.calculators.RespiratoryVaultCategory
import com.example.domain.calculators.RespiratoryVaultJsonEntry
import com.example.domain.calculators.RespiratoryVaultSummary
import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.calculators.UnitSystem
import com.squareup.moshi.JsonReader
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.buffer
import okio.source

/**
 * Lazy, Zero-Hang streaming repository for `respiratory_care_calculators_vault.json`.
 * Deduplicates overlapping formulas against [MedicalCalculatorRegistry] in place
 * (enriching metadata and clinical importance without creating duplicate cards)
 * and merges new formulas into a single unified catalog.
 */
object RespiratoryVaultRepository {

    const val ASSET_FILE_NAME = "respiratory_care_calculators_vault.json"
    private const val LOAD_TIMEOUT_MS = 10_000L

    private val loadMutex = Mutex()

    @Volatile
    private var cachedEntries: List<RespiratoryVaultJsonEntry>? = null

    @Volatile
    private var cachedUnifiedCatalog: List<UnifiedCalculatorItem>? = null

    @Volatile
    private var cachedSummary: RespiratoryVaultSummary? = null

    suspend fun loadUnifiedCatalog(context: Context?): List<UnifiedCalculatorItem> {
        cachedUnifiedCatalog?.let { if (it.isNotEmpty()) return it }
        ensureLoaded(context)
        return cachedUnifiedCatalog ?: buildUnifiedCatalog(emptyList())
    }

    suspend fun loadRawVaultEntries(context: Context?): List<RespiratoryVaultJsonEntry> {
        cachedEntries?.let { if (it.isNotEmpty()) return it }
        ensureLoaded(context)
        return cachedEntries.orEmpty()
    }

    fun getSummarySnapshot(): RespiratoryVaultSummary =
        cachedSummary ?: RespiratoryVaultSummary()

    fun getUnifiedItemById(id: String): UnifiedCalculatorItem? {
        cachedUnifiedCatalog?.firstOrNull { it.definition.id == id }?.let { return it }
        return buildUnifiedCatalog(cachedEntries.orEmpty()).firstOrNull { it.definition.id == id }
    }

    fun getDefinitionById(id: String): CalculatorDefinition? {
        return MedicalCalculatorRegistry.getById(id)
            ?: RespiratoryVaultCalculators.getNewById(id)
    }

    fun evaluateAny(
        calculatorId: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem
    ): CalculatorEvaluation {
        return if (MedicalCalculatorRegistry.getById(calculatorId) != null) {
            MedicalCalculatorRegistry.evaluate(calculatorId, inputs, unitSystem)
        } else {
            RespiratoryVaultCalculators.evaluate(calculatorId, inputs, unitSystem)
                ?: CalculatorEvaluation.ValidationError(
                    messageEn = "Unknown calculator: $calculatorId",
                    messageAr = "حاسبة غير معروفة: $calculatorId"
                )
        }
    }

    private suspend fun ensureLoaded(context: Context?) {
        if (cachedEntries != null && cachedUnifiedCatalog != null) return
        loadMutex.withLock {
            if (cachedEntries != null && cachedUnifiedCatalog != null) return@withLock
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                    var stream: InputStream? = null
                    try {
                        stream = openAssetOrFallbackStream(context, ASSET_FILE_NAME)
                        val entries = if (stream != null) parseEntriesFromStream(stream) else emptyList()
                        val unified = buildUnifiedCatalog(entries)
                        cachedEntries = entries
                        cachedUnifiedCatalog = unified
                        val existingMatches = entries.count {
                            it.id in RespiratoryVaultCalculators.vaultIdToExistingRegistryId
                        }
                        val newCount = unified.count { it.isNewFromVault }
                        cachedSummary = RespiratoryVaultSummary(
                            totalRawCount = entries.size,
                            deduplicatedExistingCount = existingMatches,
                            newlyAddedCount = newCount
                        )
                    } catch (_: Throwable) {
                        if (cachedUnifiedCatalog == null) {
                            cachedUnifiedCatalog = buildUnifiedCatalog(emptyList())
                        }
                    } finally {
                        try {
                            stream?.close()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }
    }

    /**
     * Merges [MedicalCalculatorRegistry.allCalculators] (57) with [entries] from
     * `respiratory_care_calculators_vault.json` (88) without duplicating any overlapping calculator.
     */
    fun buildUnifiedCatalog(entries: List<RespiratoryVaultJsonEntry>): List<UnifiedCalculatorItem> {
        val entriesByExistingId = mutableMapOf<String, MutableList<RespiratoryVaultJsonEntry>>()
        val entriesByNewId = mutableMapOf<String, RespiratoryVaultJsonEntry>()

        entries.forEach { entry ->
            val mappedExistingId = RespiratoryVaultCalculators.vaultIdToExistingRegistryId[entry.id]
            if (mappedExistingId != null) {
                entriesByExistingId.getOrPut(mappedExistingId) { mutableListOf() }.add(entry)
            } else {
                entriesByNewId[entry.id] = entry
            }
        }

        // Fallback reverse map in case entries is empty (e.g., before async load finishes)
        val defaultAliasesByExistingId = mutableMapOf<String, MutableList<String>>()
        RespiratoryVaultCalculators.vaultIdToExistingRegistryId.forEach { (vaultId, existingId) ->
            defaultAliasesByExistingId.getOrPut(existingId) { mutableListOf() }.add(vaultId)
        }

        val unifiedList = ArrayList<UnifiedCalculatorItem>(
            MedicalCalculatorRegistry.allCalculators.size + RespiratoryVaultCalculators.newDefinitions.size
        )

        // 1. Existing calculators enriched in place (NO duplicates)
        MedicalCalculatorRegistry.allCalculators.forEach { existingDef ->
            val matchedVaultEntries = entriesByExistingId[existingDef.id].orEmpty()
            val mappedRespCat = matchedVaultEntries.firstOrNull()
                ?.let { RespiratoryVaultCategory.fromKey(it.category) }
                ?: RespiratoryVaultCalculators.existingIdToVaultCategory[existingDef.id]

            val combinedImportanceAr = matchedVaultEntries
                .map { it.clinicalImportance.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" • ")
                .ifBlank { existingDef.purposeAr }

            val combinedImportanceEn = existingDef.purposeEn
            val normalPair = RespiratoryVaultCalculators.normalRangesById[existingDef.id]
            val unitLabel = matchedVaultEntries.firstOrNull()?.unit?.takeIf { it.isNotBlank() }
                ?: RespiratoryVaultCalculators.outputUnitsById[existingDef.id].orEmpty()

            val aliases = (matchedVaultEntries.flatMap { listOf(it.id, it.nameAr, it.formula) } +
                defaultAliasesByExistingId[existingDef.id].orEmpty())
                .filter { it.isNotBlank() }
                .distinct()

            val enrichedDef = if (matchedVaultEntries.isNotEmpty() &&
                !existingDef.limitationsAr.contains(combinedImportanceAr)
            ) {
                existingDef.copy(
                    purposeAr = if (combinedImportanceAr.isNotBlank() &&
                        existingDef.purposeAr != combinedImportanceAr &&
                        !existingDef.purposeAr.contains(combinedImportanceAr)
                    ) {
                        "${existingDef.purposeAr} — $combinedImportanceAr"
                    } else {
                        existingDef.purposeAr
                    }
                )
            } else {
                existingDef
            }

            unifiedList.add(
                UnifiedCalculatorItem(
                    definition = enrichedDef,
                    respiratoryCategory = mappedRespCat,
                    isFromRespiratoryVault = matchedVaultEntries.isNotEmpty() || mappedRespCat != null,
                    isNewFromVault = false,
                    matchedVaultIds = matchedVaultEntries.map { it.id }.ifEmpty {
                        defaultAliasesByExistingId[existingDef.id].orEmpty()
                    },
                    clinicalImportanceAr = combinedImportanceAr,
                    clinicalImportanceEn = combinedImportanceEn,
                    normalRangeAr = normalPair?.first.orEmpty(),
                    normalRangeEn = normalPair?.second.orEmpty(),
                    outputUnit = unitLabel,
                    searchAliases = aliases
                )
            )
        }

        // 2. Append ONLY genuinely new non-duplicate calculators from the vault
        RespiratoryVaultCalculators.newDefinitions.forEach { newDef ->
            val jsonEntry = entriesByNewId[newDef.id]
            val respCat = jsonEntry?.let { RespiratoryVaultCategory.fromKey(it.category) }
                ?: RespiratoryVaultCalculators.newVaultCategoryById[newDef.id]
            val normalPair = RespiratoryVaultCalculators.normalRangesById[newDef.id]
            val importanceAr = jsonEntry?.clinicalImportance?.takeIf { it.isNotBlank() }
                ?: newDef.purposeAr
            val unitLabel = jsonEntry?.unit?.takeIf { it.isNotBlank() } ?: ""
            val enrichedNewDef = if (jsonEntry != null) {
                newDef.copy(
                    nameAr = jsonEntry.nameAr.ifBlank { newDef.nameAr },
                    formulaAr = jsonEntry.formula.ifBlank { newDef.formulaAr }
                )
            } else {
                newDef
            }

            unifiedList.add(
                UnifiedCalculatorItem(
                    definition = enrichedNewDef,
                    respiratoryCategory = respCat,
                    isFromRespiratoryVault = true,
                    isNewFromVault = true,
                    matchedVaultIds = listOf(newDef.id),
                    clinicalImportanceAr = importanceAr,
                    clinicalImportanceEn = newDef.purposeEn,
                    normalRangeAr = normalPair?.first.orEmpty(),
                    normalRangeEn = normalPair?.second.orEmpty(),
                    outputUnit = unitLabel,
                    searchAliases = listOfNotNull(
                        newDef.id,
                        jsonEntry?.nameAr,
                        jsonEntry?.formula,
                        jsonEntry?.unit
                    ).distinct()
                )
            )
        }

        return unifiedList
    }

    internal fun parseEntriesFromStream(inputStream: InputStream): List<RespiratoryVaultJsonEntry> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val buffered = inputStream.source().buffer()
            val reader = JsonReader.of(buffered)
            val result = mutableListOf<RespiratoryVaultJsonEntry>()
            try {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "calculators" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                readCalculatorObject(reader)?.let { result.add(it) }
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            } finally {
                try {
                    reader.close()
                } catch (_: Throwable) {
                }
            }
            result
        }
    }

    private fun readCalculatorObject(reader: JsonReader): RespiratoryVaultJsonEntry? {
        var id = ""
        var nameAr = ""
        var formula = ""
        var category = ""
        var categoryAr = ""
        var unit = ""
        var importance = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextStringSafe()
                "name_ar" -> nameAr = reader.nextStringSafe()
                "formula" -> formula = reader.nextStringSafe()
                "category" -> category = reader.nextStringSafe()
                "category_ar" -> categoryAr = reader.nextStringSafe()
                "unit" -> unit = reader.nextStringSafe()
                "clinical_importance" -> importance = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return if (id.isNotBlank() && nameAr.isNotBlank()) {
            RespiratoryVaultJsonEntry(
                id = id.trim(),
                nameAr = nameAr.trim(),
                formula = formula.trim(),
                category = category.trim(),
                categoryAr = categoryAr.trim(),
                unit = unit.trim(),
                clinicalImportance = importance.trim()
            )
        } else {
            null
        }
    }

    private fun JsonReader.nextStringSafe(): String {
        return if (peek() == JsonReader.Token.NULL) {
            nextNull<Any>()
            ""
        } else {
            nextString().orEmpty()
        }
    }

    private fun openAssetOrFallbackStream(context: Context?, fileName: String): InputStream? {
        if (context != null) {
            runCatching { return context.assets.open(fileName) }
        }
        val candidates = listOf(
            File("src/main/assets/$fileName"),
            File("app/src/main/assets/$fileName")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }?.inputStream()
    }
}
