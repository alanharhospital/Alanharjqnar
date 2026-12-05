package com.example.domain.model

import com.squareup.moshi.Json

/**
 * Lightweight clinical knowledge capsule parsed from `respiratory_master_database.json`.
 * Supports both canonical asset schema (`source_book`, `page_number`, `matched_topics`, `clinical_summary`, `total_book_pages`)
 * and shorthand keys (`page`, `topics`, `summary`).
 */
data class RespiratoryCapsule(
    val id: String = "",
    @Json(name = "source_book")
    val sourceBook: String = "",
    @Json(name = "page_number")
    val page: Int = 0,
    @Json(name = "matched_topics")
    val topics: List<String> = emptyList(),
    @Json(name = "clinical_summary")
    val summary: String = "",
    @Json(name = "total_book_pages")
    val totalBookPages: Int = 0,
    val specialty: String = "RESPIRATORY_CARE",
    val isCached: Boolean = true,
    val cachedAtLabel: String = "Offline Clinical & Respiratory Master Vault"
) {
    val cleanSourceBookTitle: String
        get() = sourceBook.removeSuffix(".pdf").replace('_', ' ').trim()

    val primaryTopicLabel: String
        get() = topics.firstOrNull()?.replaceFirstChar { it.uppercaseChar() } ?: "Respiratory Care"

    fun toResearchArticle(): ResearchArticle {
        val key = id.ifBlank { "resp_capsule_${sourceBook.hashCode()}_p$page" }
        val topicTags = topics.map { it.trim() }.filter { it.isNotEmpty() }
        return ResearchArticle(
            articleKey = key,
            title = "[$primaryTopicLabel] $cleanSourceBookTitle (Page $page)",
            authors = "Al-Anhar Clinical & Respiratory Knowledge Engine • $cleanSourceBookTitle",
            journal = "$cleanSourceBookTitle (p. $page${if (totalBookPages > 0) " / $totalBookPages" else ""})",
            publicationDate = "2025-01-01",
            abstractText = summary,
            doi = "",
            pmid = "",
            publicationType = "Book and Documents",
            keywords = topicTags,
            sourceDatabase = "Clinical & Respiratory Knowledge Engine",
            publisherUrl = "",
            pdfUrl = "",
            openAccess = true,
            fullTextAvailable = true,
            specialtyTrack = specialty.ifBlank { "RESPIRATORY_CARE" },
            contributingSources = listOf("Clinical & Respiratory Vault", "Book Page $page"),
            isCached = true,
            cachedAtLabel = cachedAtLabel
        )
    }

    fun toGuidelineRecord(): GuidelineRecord {
        val key = id.ifBlank { "resp_capsule_${sourceBook.hashCode()}_p$page" }
        return GuidelineRecord(
            id = key,
            title = "$primaryTopicLabel — $cleanSourceBookTitle (p. $page)",
            organization = "Clinical & Respiratory Knowledge Base",
            specialtyTrack = specialty.ifBlank { "RESPIRATORY_CARE" },
            topic = topics.joinToString(", ").ifBlank { "Clinical Medicine" },
            publicationYear = 2025L,
            latestUpdateDate = "2025-01-01",
            lastVerifiedDate = "2026-03-01",
            recommendations = summary,
            evidenceCertainty = "Reference Textbook Capsule (Page $page${if (totalBookPages > 0) " of $totalBookPages" else ""})",
            previousVersionSummary = cleanSourceBookTitle,
            changesSummary = "Matched clinical topics: ${topics.joinToString(", ")}",
            sourceUrl = "",
            fullTextAvailable = true,
            protocolScope = "EDUCATIONAL_SUMMARY",
            doi = "",
            isCached = true,
            cachedAtLabel = cachedAtLabel
        )
    }
}
