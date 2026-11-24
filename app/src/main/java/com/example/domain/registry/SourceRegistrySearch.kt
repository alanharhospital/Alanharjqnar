package com.example.domain.registry

import java.net.URI
import java.util.Locale

object SourceRegistryNormalizer {

    private val arabicDiacriticsRegex = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val whitespaceRegex = Regex("\\s+")
    private val tokenSplitRegex = Regex("[^a-z0-9\\u0600-\\u06FF]+")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val folded = input
            .lowercase(Locale.ROOT)
            .replace(arabicDiacriticsRegex, "")
            .replace('\u0622', '\u0627')
            .replace('\u0623', '\u0627')
            .replace('\u0625', '\u0627')
            .replace('\u0671', '\u0627')
            .replace('\u0649', '\u064A')
            .replace('\u0629', '\u0647')
        return whitespaceRegex.replace(folded.trim(), " ")
    }

    fun tokenize(input: String?): List<String> {
        val norm = normalize(input)
        if (norm.isEmpty()) return emptyList()
        return norm.split(tokenSplitRegex).filter { it.isNotEmpty() }
    }

    fun extractHost(url: String?): String? {
        val clean = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            URI(clean).host?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}

enum class SearchMatchRank(val priority: Int) {
    EXACT_ID_OR_NAME_TOKEN(0),
    NAME_PREFIX(1),
    CONTAINS(2)
}

data class RankedSearchResult(
    val record: SourceRegistryRecord,
    val rank: SearchMatchRank
)

object SourceRegistrySearch {

    fun search(
        records: List<SourceRegistryRecord>,
        query: String
    ): List<SourceRegistryRecord> = searchRanked(records, query).map { it.record }

    fun searchRanked(
        records: List<SourceRegistryRecord>,
        query: String
    ): List<RankedSearchResult> {
        val normQuery = SourceRegistryNormalizer.normalize(query)
        if (normQuery.isEmpty()) {
            return records.map { RankedSearchResult(it, SearchMatchRank.CONTAINS) }
        }

        val matches = ArrayList<RankedSearchResult>()
        for (record in records) {
            val rank = rankRecord(record, normQuery)
            if (rank != null) {
                matches += RankedSearchResult(record, rank)
            }
        }

        return matches.sortedWith(
            compareBy<RankedSearchResult> { it.rank.priority }
                .thenBy { it.record.id }
        )
    }

    private fun rankRecord(
        record: SourceRegistryRecord,
        normQuery: String
    ): SearchMatchRank? {
        val normId = SourceRegistryNormalizer.normalize(record.id)
        val normNameEn = SourceRegistryNormalizer.normalize(record.nameEn)
        val normNameAr = SourceRegistryNormalizer.normalize(record.nameAr)
        val nameEnTokens = SourceRegistryNormalizer.tokenize(record.nameEn)
        val nameArTokens = SourceRegistryNormalizer.tokenize(record.nameAr)

        val isExactId = normId == normQuery
        val isExactName = normNameEn == normQuery || (normNameAr.isNotEmpty() && normNameAr == normQuery)
        val isExactNameToken = normQuery in nameEnTokens || normQuery in nameArTokens
        if (isExactId || isExactName || isExactNameToken) {
            return SearchMatchRank.EXACT_ID_OR_NAME_TOKEN
        }

        val isNamePrefix = normNameEn.startsWith(normQuery) ||
            (normNameAr.isNotEmpty() && normNameAr.startsWith(normQuery)) ||
            nameEnTokens.any { it.startsWith(normQuery) } ||
            nameArTokens.any { it.startsWith(normQuery) }
        if (isNamePrefix) {
            return SearchMatchRank.NAME_PREFIX
        }

        val normHost = SourceRegistryNormalizer.normalize(SourceRegistryNormalizer.extractHost(record.url))
        val normSpecialty = SourceRegistryNormalizer.normalize(record.specialtyRaw)
        val normSourceType = SourceRegistryNormalizer.normalize(record.sourceTypeRaw)

        val containsMatch = normId.contains(normQuery) ||
            normNameEn.contains(normQuery) ||
            normNameAr.contains(normQuery) ||
            normHost.contains(normQuery) ||
            normSpecialty.contains(normQuery) ||
            normSourceType.contains(normQuery)

        return if (containsMatch) SearchMatchRank.CONTAINS else null
    }
}
