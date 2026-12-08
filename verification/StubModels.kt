package com.example.domain.model

data class GuidelineRecord(
    val id: String = "",
    val title: String = "",
    val organization: String = "",
    val specialtyTrack: String = "RESPIRATORY_CARE",
    val topic: String = "",
    val publicationYear: Long = 2024L,
    val latestUpdateDate: String = "",
    val lastVerifiedDate: String = "",
    val recommendations: String = "",
    val evidenceCertainty: String = "",
    val previousVersionSummary: String = "",
    val changesSummary: String = "",
    val sourceUrl: String = "",
    val fullTextAvailable: Boolean = true,
    val protocolScope: String = "INTERNATIONAL_GUIDELINE",
    val doi: String = "",
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class ResearchArticle(
    val articleKey: String,
    val title: String,
    val authors: String,
    val journal: String,
    val publicationDate: String,
    val abstractText: String,
    val keywords: List<String> = emptyList(),
    val sourceDatabase: String = "PubMed",
    val contributingSources: List<String> = listOf("PubMed"),
    val publicationType: String = "Journal Article",
    val openAccess: Boolean = false,
    val fullTextAvailable: Boolean = false,
    val specialtyTrack: String = "",
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class DifferentialDiagnosisItem(
    val conditionName: String,
    val definition: String,
    val supportingFeatures: List<String> = emptyList(),
    val featuresArguingAgainst: List<String> = emptyList(),
    val diagnosticCriteria: String = "",
    val evaluationInvestigations: List<String> = emptyList(),
    val supportingReferences: List<String> = emptyList()
)
