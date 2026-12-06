package com.example.domain.model

enum class ClinicalVaultSource(
    val labelEn: String,
    val labelAr: String
) {
    HARRISON("Harrison's 21e", "هاريسون 21"),
    DAVIDSON("Davidson's 24e", "ديفيدسون 24"),
    BRUNNER_NURSING("Brunner Nursing 15e", "برونر للتمريض 15"),
    MASTER_VAULT("Master Clinical Vault", "الخزينة السريرية")
}

enum class ClinicalKnowledgeScope {
    ALL,
    HARRISON_VAULT,
    DAVIDSON_VAULT,
    BRUNNER_NURSING_VAULT,
    DIAGNOSTIC_TREATMENT_PROTOCOLS
}

enum class ClinicalSpecialtyFacet(
    val labelEn: String,
    val labelAr: String
) {
    ALL("All Specialties", "كل التخصصات"),
    INTERNAL_MEDICINE("Internal Med", "الباطنية"),
    CARDIOLOGY("Cardiology", "القلبية"),
    RESPIRATORY("Respiratory", "التنفسية"),
    CRITICAL_CARE_SEPSIS("ICU & Sepsis", "العناية والإنتان"),
    ENDOCRINE_RENAL("Endocrine & Renal", "الغدد والكلى"),
    NURSING_NANDA("Nursing NANDA", "التمريض NANDA")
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

data class ClinicalFacetFilter(
    val scope: ClinicalKnowledgeScope = ClinicalKnowledgeScope.ALL,
    val categoryTag: ClinicalCategoryTag? = null,
    val specialty: ClinicalSpecialtyFacet = ClinicalSpecialtyFacet.ALL,
    val hasRedFlagsOnly: Boolean = false
) {
    val activeFacetCount: Int
        get() = listOfNotNull(
            scope.takeIf { it != ClinicalKnowledgeScope.ALL },
            categoryTag,
            specialty.takeIf { it != ClinicalSpecialtyFacet.ALL },
            true.takeIf { hasRedFlagsOnly }
        ).size
}

data class FacetedClinicalSearchResult(
    val pearls: List<ClinicalKnowledgePearl> = emptyList(),
    val totalMatches: Int = 0,
    val countsByScope: Map<ClinicalKnowledgeScope, Int> = emptyMap(),
    val countsByCategory: Map<ClinicalCategoryTag, Int> = emptyMap(),
    val countsBySpecialty: Map<ClinicalSpecialtyFacet, Int> = emptyMap(),
    val redFlagsMatchCount: Int = 0
)

/**
 * Offline clinical knowledge pearl parsed lazily from:
 * - `harrison_core_pearls.json` (Harrison's Internal Medicine 21st Edition)
 * - `davidsons_clinical_vault.json` (Davidson's Principles and Practice of Medicine 24th Edition)
 * - `master_nursing_care_vault.json` (Brunner & Suddarth's Medical-Surgical Nursing 15th Edition)
 * - `master_clinical_knowledge.json` (Unified Diagnostic, Drug, Protocol & Textbook Knowledge Base)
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
    val cachedAtLabel: String = "Offline Clinical Knowledge Vault",
    val sourceVault: ClinicalVaultSource = if (isHarrison) ClinicalVaultSource.HARRISON else ClinicalVaultSource.MASTER_VAULT,
    val pageReference: String = if (page > 0) "$page" else "",
    val chapter: String = "",
    val diagnosticCriteria: List<String> = emptyList(),
    val pharmacotherapy: List<String> = emptyList(),
    val criticalPearls: String = "",
    val redFlags: List<String> = emptyList()
) {
    fun toResearchArticle(): ResearchArticle {
        val catLabel = "${categoryTag.labelAr} (${categoryTag.labelEn})"
        val pageDisp = pageReference.ifBlank { if (page > 0) "p. $page" else "Ref" }
        return ResearchArticle(
            articleKey = id,
            title = "$cleanBookTitle — $keyword ($pageDisp)",
            authors = "Al-Anhar Clinical Intelligence • $cleanBookTitle",
            journal = "$cleanBookTitle ($pageDisp) • $catLabel",
            publicationDate = "2025-01-01",
            abstractText = summary,
            doi = "",
            pmid = "",
            publicationType = "Book and Documents",
            keywords = listOf(categoryTag.labelEn, keyword, cleanBookTitle, chapter).filter { it.isNotBlank() },
            sourceDatabase = sourceVault.labelEn,
            publisherUrl = "",
            pdfUrl = "",
            openAccess = true,
            fullTextAvailable = true,
            specialtyTrack = when {
                sourceVault == ClinicalVaultSource.HARRISON || sourceVault == ClinicalVaultSource.DAVIDSON -> "INTERNAL_MEDICINE"
                chapter.contains("Respiratory", ignoreCase = true) || keyword.contains("ARDS", ignoreCase = true) -> "RESPIRATORY_CARE"
                else -> "CRITICAL_CARE"
            },
            contributingSources = listOf(cleanBookTitle, pageDisp, categoryTag.labelEn),
            isCached = true,
            cachedAtLabel = cachedAtLabel
        )
    }
}
