package com.example.domain.model

enum class ClinicalKnowledgeScope {
    ALL,
    HARRISON_VAULT,
    DIAGNOSTIC_TREATMENT_PROTOCOLS
}

enum class ClinicalCategoryTag(
    val labelEn: String,
    val labelAr: String
) {
    TREATMENT("Treatment", "معالجة وأدوية"),
    DIAGNOSIS("Diagnosis", "تشخيص ومعايير"),
    MANAGEMENT("Management", "تدبير سريري"),
    PROTOCOL("Protocol", "بروتوكول سريري"),
    DRUG("Drug & Dosing", "دواء وجرعات"),
    CALCULATOR("Calculator", "معادلة / حاسبة"),
    PEARL("Clinical Pearl", "كبسولة سريرية")
}

/**
 * Offline clinical knowledge pearl parsed lazily from `harrison_core_pearls.json`
 * and `master_clinical_knowledge.json`.
 */
data class ClinicalKnowledgePearl(
    val id: String,
    val book: String,
    val cleanBookTitle: String,
    val page: Int,
    val rawCategory: String,
    val categoryTag: ClinicalCategoryTag,
    val keyword: String,
    val summary: String,
    val isHarrison: Boolean,
    val isCached: Boolean = true,
    val cachedAtLabel: String = "Offline Clinical Knowledge Vault"
) {
    fun toResearchArticle(): ResearchArticle {
        val catLabel = "${categoryTag.labelAr} (${categoryTag.labelEn})"
        return ResearchArticle(
            articleKey = id,
            title = "$cleanBookTitle — ${categoryTag.labelEn} (p. $page)",
            authors = "Al-Anhar Clinical Intelligence • $cleanBookTitle",
            journal = "$cleanBookTitle (p. $page) • $catLabel",
            publicationDate = "2025-01-01",
            abstractText = summary,
            doi = "",
            pmid = "",
            publicationType = "Book and Documents",
            keywords = listOf(categoryTag.labelEn, keyword, cleanBookTitle).filter { it.isNotBlank() },
            sourceDatabase = if (isHarrison) "Harrison's Internal Medicine Vault" else "Master Clinical Knowledge Vault",
            publisherUrl = "",
            pdfUrl = "",
            openAccess = true,
            fullTextAvailable = true,
            specialtyTrack = if (isHarrison) "INTERNAL_MEDICINE" else "CRITICAL_CARE",
            contributingSources = listOf(cleanBookTitle, "Page $page", categoryTag.labelEn),
            isCached = true,
            cachedAtLabel = cachedAtLabel
        )
    }
}
