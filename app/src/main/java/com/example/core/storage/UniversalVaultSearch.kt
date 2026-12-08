package com.example.core.storage

import java.util.Locale

/** Which textbook a [VaultSearchHit] came from. Drives the badge on the search card. */
enum class VaultSource(val labelEn: String, val labelAr: String) {
    HARRISON("Harrison 21st Ed", "هاريسون — الطبعة 21"),
    MANDELL("Mandell 10th Ed", "مانديل — الطبعة 10"),
    CMDT("Current CMDT", "CMDT الحالي")
}

/** One searchable vault row. [score] is the field-weighted match strength (higher = better). */
data class VaultSearchHit(
    val source: VaultSource,
    val syndromeId: String,
    val titleEn: String,
    val titleAr: String,
    val chapter: String,
    val snippetEn: String,
    val snippetAr: String,
    val score: Double
) {
    fun title(isArabic: Boolean): String = when {
        isArabic && titleAr.isNotBlank() -> titleAr
        titleEn.isNotBlank() -> titleEn
        else -> syndromeId
    }

    fun snippet(isArabic: Boolean): String =
        if (isArabic) snippetAr.ifBlank { snippetEn } else snippetEn.ifBlank { snippetAr }
}

/**
 * Result of a universal multi-field vault search.
 *
 * Each source is kept separate rather than merged so the UI can keep the three authoritative
 * decks visually distinct — the point of the triple-vault synthesis is that the physician sees
 * *which* textbook says what.
 */
data class UniversalVaultSearch(
    val query: String,
    val canonicalQuery: String,
    val harrison: List<VaultSearchHit>,
    val mandell: List<VaultSearchHit>,
    val current: List<VaultSearchHit>
) {
    val isEmpty: Boolean
        get() = harrison.isEmpty() && mandell.isEmpty() && current.isEmpty()

    val totalHits: Int
        get() = harrison.size + mandell.size + current.size

    /** Best single hit across all three decks, used to seed the triple-vault card. */
    val bestHit: VaultSearchHit?
        get() = (harrison + mandell + current).maxByOrNull { it.score }

    fun hitsFor(query: String): List<VaultSearchHit> = when (query.trim().uppercase(Locale.ROOT)) {
        "HARRISON" -> harrison
        "MANDELL" -> mandell
        "CMDT", "CURRENT" -> current
        else -> harrison + mandell + current
    }

    companion object {
        val EMPTY = UniversalVaultSearch("", "", emptyList(), emptyList(), emptyList())
    }
}
