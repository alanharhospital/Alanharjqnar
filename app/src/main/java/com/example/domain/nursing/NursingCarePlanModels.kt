package com.example.domain.nursing

import com.example.domain.model.ResearchArticle

enum class NursingProcessFacet(
    val labelEn: String,
    val labelAr: String
) {
    ALL("All 5 Steps", "الكل (5 خطوات)"),
    ASSESSMENT("Assessment", "التقييم"),
    DIAGNOSIS("NANDA Diagnosis", "التشخيص التمريضي"),
    PLANNING("Planning & Goals", "التخطيط والأهداف"),
    INTERVENTIONS("Interventions", "التدخلات التمريضية"),
    EVALUATION("Evaluation", "التقويم والنتائج"),
    RED_FLAGS("Red Flags", "علامات الخطر")
}

data class NursingCarePlan(
    val id: String,
    val diseaseAr: String,
    val diseaseEn: String,
    val page: String,
    val referenceBook: String = "Brunner & Suddarth's Medical-Surgical Nursing (15th Ed)",
    val assessment: List<String> = emptyList(),
    val diagnosis: List<String> = emptyList(),
    val planning: List<String> = emptyList(),
    val interventions: List<String> = emptyList(),
    val evaluation: List<String> = emptyList(),
    val redFlags: List<String> = emptyList(),
    val isCached: Boolean = true,
    val cachedAtLabel: String = "Brunner & Suddarth Nursing Vault"
) {
    fun buildSummaryForReader(): String = buildString {
        appendLine("$referenceBook ($page)")
        if (assessment.isNotEmpty()) {
            appendLine()
            appendLine("1. Assessment (التقييم):")
            assessment.forEach { appendLine("• $it") }
        }
        if (diagnosis.isNotEmpty()) {
            appendLine()
            appendLine("2. NANDA Nursing Diagnosis (التشخيص التمريضي):")
            diagnosis.forEach { appendLine("• $it") }
        }
        if (planning.isNotEmpty()) {
            appendLine()
            appendLine("3. Planning & Outcomes (التخطيط والأهداف):")
            planning.forEach { appendLine("• $it") }
        }
        if (interventions.isNotEmpty()) {
            appendLine()
            appendLine("4. Nursing Interventions (التدخلات التمريضية):")
            interventions.forEach { appendLine("• $it") }
        }
        if (evaluation.isNotEmpty()) {
            appendLine()
            appendLine("5. Evaluation (التقويم):")
            evaluation.forEach { appendLine("• $it") }
        }
        if (redFlags.isNotEmpty()) {
            appendLine()
            appendLine("Red Flags (علامات الخطر الحرجة):")
            redFlags.forEach { appendLine("⚠ $it") }
        }
    }.trim()

    fun buildSbarInsertSnippet(isArabic: Boolean): String {
        val title = if (isArabic) "$diseaseAr ($diseaseEn)" else "$diseaseEn ($diseaseAr)"
        val dx = diagnosis.take(2).joinToString(" • ")
        val tx = interventions.take(2).joinToString(" • ")
        val rf = redFlags.firstOrNull().orEmpty()
        return buildString {
            append("NANDA [$title | $page]: ")
            if (dx.isNotBlank()) append("Dx: $dx. ")
            if (tx.isNotBlank()) append("Interventions: $tx. ")
            if (rf.isNotBlank()) append("Red Flag: $rf")
        }.trim()
    }

    fun toResearchArticle(): ResearchArticle = ResearchArticle(
        articleKey = id,
        title = "$diseaseEn — $diseaseAr ($page)",
        authors = referenceBook,
        journal = "$referenceBook • $page",
        publicationDate = "2025-01-01",
        abstractText = buildSummaryForReader(),
        doi = "",
        pmid = "",
        publicationType = "Book and Documents",
        keywords = listOf("Brunner & Suddarth", "NANDA", diseaseEn, diseaseAr).filter { it.isNotBlank() },
        sourceDatabase = "Brunner & Suddarth Nursing Care Plans Vault",
        publisherUrl = "",
        pdfUrl = "",
        openAccess = true,
        fullTextAvailable = true,
        specialtyTrack = "CRITICAL_CARE",
        contributingSources = listOf(referenceBook, page, "NANDA 5-Step Process"),
        isCached = true,
        cachedAtLabel = cachedAtLabel
    )
}

data class NursingCareVaultData(
    val vaultName: String = "Brunner & Suddarth Nursing Care Plans Vault",
    val reference: String = "Brunner & Suddarth's Medical-Surgical Nursing (15th Ed)",
    val plans: List<NursingCarePlan> = emptyList()
)
