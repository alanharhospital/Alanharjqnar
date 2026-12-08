package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import com.example.core.i18n.AppStrings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.MedicalInformation
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.DiagnosisKnowledgeReport
import com.example.domain.model.EvidenceComparisonResult
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.LibraryItem
import com.example.domain.model.ResearchArticle
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.domain.taxonomy.MedicalTaxonomy
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.StatusPill
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareArticleText
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg

internal fun LazyListScope.diagnosisExplorerTabItems(
    strings: AppStrings,
    context: Context,
    query: String,
    onQueryChange: (String) -> Unit,
    diagnosisReportState: UiState<DiagnosisKnowledgeReport>?,
    diagnosisStudies: List<ResearchArticle>,
    libraryItems: List<LibraryItem>,
    onExplore: (Boolean) -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit
) {
    val bookmarkedMap = libraryItems.associateBy { it.articleKey }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (strings.isArabic) "مستكشف التشخيص الذكي (تقرير من 17 محوراً)" else "Intelligent Diagnosis Explorer (17-Point Clinical Knowledge Report)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        label = {
                            Text(if (strings.isArabic) "أدخل تشخيصاً، شكوى، أو حالة تنفسية/حرجة" else "Enter diagnosis, complaint, or respiratory/ICU condition")
                        },
                        modifier = Modifier.fillMaxWidth().testTag("diagnosis_explorer_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onExplore(false) },
                            modifier = Modifier.weight(1f).testTag("diagnosis_explore_btn")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "إنشاء التقرير" else "Generate Report")
                        }
                        OutlinedButton(onClick = { onExplore(true) }) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "حفظ" else "Save Topic")
                        }
                    }
                }
            }
        }

        when (diagnosisReportState) {
            null -> {
                item {
                    Text(
                        text = if (strings.isArabic) "أمثلة سريعة للبروتوكولات السريرية:" else "Quick Clinical Protocols & Conditions:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.height(6.dp))
                    val quickTopics = listOf(
                        "mechanical ventilation and ards",
                        "ARDS",
                        "COPD Exacerbation",
                        "Septic Shock",
                        "Acute Respiratory Failure",
                        "Pulmonary Embolism",
                        "Ventilator-Associated Pneumonia"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickTopics) { topic ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onQueryChange(topic)
                                    onExplore(false)
                                },
                                label = { Text(topic) }
                            )
                        }
                    }
                }
            }
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item {
                    ActionableTreatmentReference3SectionCard(
                        query = query.ifBlank { "ARDS & Mechanical Ventilation" },
                        strings = strings,
                        context = context,
                        liveStudies = diagnosisStudies,
                        bookmarkedMap = bookmarkedMap,
                        onOpenArticle = onOpenArticle,
                        onToggleArticleBookmark = onToggleArticleBookmark
                    )
                }
            }
            is UiState.Success -> {
                val r = diagnosisReportState.data
                if (r.isCached) {
                    item(key = "dx_cached_banner") {
                        com.example.core.i18n.CachedContentBanner(
                            isArabic = strings.isArabic,
                            lastUpdated = r.cachedAtLabel,
                            onRetry = { onExplore(false) },
                            testTag = "diagnosis_cached_fallback_banner"
                        )
                    }
                }
                item {
                    ActionableTreatmentReference3SectionCard(
                        query = query.ifBlank { r.topicTitle },
                        strings = strings,
                        context = context,
                        liveStudies = diagnosisStudies,
                        bookmarkedMap = bookmarkedMap,
                        onOpenArticle = onOpenArticle,
                        onToggleArticleBookmark = onToggleArticleBookmark,
                        customRegimensText = r.evidenceBasedManagementPrinciples,
                        customGuidelinesText = r.latestGuidelinesSummary
                    )
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r.topicTitle, style = MaterialTheme.typography.titleMedium, color = HospitalIndigo, fontWeight = FontWeight.Bold)
                            Text(
                                text = r.criteriaVsImpressionDistinction,
                                style = MaterialTheme.typography.bodySmall,
                                color = HospitalIndigo
                            )
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ReportSectionBlock("1. Definition", r.definition)
                            ReportSectionBlock("2. Epidemiology", r.epidemiology)
                            ReportSectionBlock("3. Pathophysiology", r.pathophysiology)
                            ReportSectionBlock("4. Risk Factors", r.riskFactors)
                            ReportSectionBlock("5. Clinical Presentation", r.clinicalPresentation)
                            ReportSectionBlock("6. Diagnostic Criteria", r.diagnosticCriteria)
                            ReportSectionBlock("7. Disease Classification", r.diseaseClassification)
                            ReportSectionBlock("8. Severity Assessment", r.severityAssessment)
                            ReportSectionBlock("9. Differential Diagnoses", r.differentialDiagnoses)
                            ReportSectionBlock("10. Relevant Investigations", r.relevantInvestigations)
                            ReportSectionBlock("11. Clinical Assessment Considerations", r.clinicalAssessmentConsiderations)
                            ReportSectionBlock("12. Potential Complications", r.potentialComplications)
                            ReportSectionBlock("13. Evidence-Based Management Principles", r.evidenceBasedManagementPrinciples)
                            ReportSectionBlock("14. Monitoring Considerations", r.monitoringConsiderations)
                            ReportSectionBlock("15. Prognostic Indicators", r.prognosticIndicators)
                            ReportSectionBlock("16. Latest Clinical Guidelines", r.latestGuidelinesSummary)
                            if (r.traceableReferences.isNotEmpty()) {
                                Text("17. Latest Research Publications & References", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                r.traceableReferences.forEach { ref ->
                                    Text("• $ref", style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily))
                                }
                            }
                        }
                    }
                }
                items(diagnosisStudies.take(6), key = { "dx_study_${it.articleKey}" }) { article ->
                    val lib = bookmarkedMap[article.articleKey]
                    ResearchArticleCard(
                        article = article,
                        isBookmarked = lib?.bookmarked == true,
                        onClick = { onOpenArticle(article) },
                        onToggleBookmark = { onToggleArticleBookmark(article, lib) },
                        onShare = { shareArticleText(context, article) }
                    )
                }
            }
        }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionableTreatmentReference3SectionCard(
    query: String,
    strings: AppStrings,
    context: Context,
    liveStudies: List<ResearchArticle> = emptyList(),
    bookmarkedMap: Map<String, LibraryItem> = emptyMap(),
    onOpenArticle: ((ResearchArticle) -> Unit)? = null,
    onToggleArticleBookmark: ((ResearchArticle, LibraryItem?) -> Unit)? = null,
    customRegimensText: String = "",
    customGuidelinesText: String = ""
) {
    // EMERGENCY CLINICAL RESTORATION: no hidden "ARDS" default topic and no filler guidelines.
    // The topic is canonicalised ("maycardi infraction" -> "myocardial infarction") and every deck
    // is scoped to the resolved family; an unmatched topic shows the explicit notice below.
    val cleanQuery = query.trim()
    val resolvedProfile = remember(cleanQuery) {
        com.example.core.clinical.ClinicalProtocolResolver.resolveTopic(cleanQuery)
    }
    val matchedGuidelines = remember(cleanQuery, resolvedProfile) {
        if (!resolvedProfile.isResolved) {
            emptyList()
        } else {
            val tokens = cleanQuery.lowercase()
                .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
                .filter { it.length >= 2 }
            val vaultRecords = com.example.domain.clinical.LocalClinicalVault
                .forTopic(resolvedProfile, limit = 2)
                .map { it.toGuidelineRecord() }
            val taxonomyMatches = MedicalTaxonomy.referenceGuidelinesAndProtocols.filter { g ->
                (g.topic.contains(cleanQuery, true) ||
                    g.title.contains(cleanQuery, true) ||
                    g.recommendations.contains(cleanQuery, true) ||
                    tokens.any { t -> g.topic.contains(t, true) || g.title.contains(t, true) || g.recommendations.contains(t, true) }) &&
                    com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(
                        resolvedProfile,
                        "${g.title} ${g.topic}"
                    )
            }
            (vaultRecords + taxonomyMatches).distinctBy { it.id.ifBlank { it.title } }
        }
    }
    val structuredRegimen = remember(cleanQuery, customRegimensText, resolvedProfile) {
        if (customRegimensText.isNotBlank()) {
            customRegimensText
        } else {
            val q = cleanQuery.lowercase()
            when {
                q.contains("asthma") || q.contains("ربو") ->
                    "• First-Line (GINA Track 1): Low-dose ICS-formoterol (budesonide/formoterol 160/4.5 mcg) as maintenance-and-reliever therapy (MART).\n• Acute Severe / ICU Regimen: Controlled O2 (target SpO2 93-95%), back-to-back salbutamol 5 mg + ipratropium 0.5 mg nebulized q20min x3, IV methylprednisolone 40-60 mg (or hydrocortisone 100 mg q6h), IV MgSO4 2 g over 20 min.\n• Ventilator Targets (if intubated): RR 10-14/min, Vt 6-8 mL/kg PBW, prolonged expiratory time (I:E 1:4) to prevent dynamic hyperinflation."
                q.contains("diabetes") || q.contains("سكري") || q.contains("dka") ->
                    "• Outpatient First-Line (ADA 2025/2026): Metformin + SGLT2 inhibitor (Empagliflozin/Dapagliflozin) and/or GLP-1 RA for cardiorenal risk reduction (target HbA1c < 7.0%).\n• Acute DKA / HHS ICU Protocol: Hour-1 balanced crystalloid resuscitation (15-20 mL/kg/hr), verify K+ >= 3.3 mEq/L before starting regular insulin IV infusion at 0.1 units/kg/hr (pump titration).\n• Transition Targets: Add Dextrose 5% when BG reaches 200-250 mg/dL; transition to subcutaneous basal insulin with 2-hour IV overlap once anion gap <= 12 mEq/L."
                q.contains("sepsis") || q.contains("septic") || q.contains("إنتان") ->
                    "• Hour-1 Bundle (Surviving Sepsis / SCCM): Measure serum lactate, obtain 2 sets of blood cultures prior to antimicrobials, administer broad-spectrum IV empirical antibiotics within 60 min.\n• Hemodynamic & ICU Pump Regimen: 30 mL/kg IV balanced crystalloid for hypotension or lactate >= 4 mmol/L; First-line vasopressor: Norepinephrine 0.05-0.5 mcg/kg/min (target MAP >= 65 mmHg); Second-line: add Vasopressin 0.03 units/min.\n• Refractory Shock: IV Hydrocortisone 200 mg/day (50 mg q6h)."
                else -> {
                    // NO ARDS/ESICM DEFAULT: the regimen comes from the matched offline deck for
                    // THIS topic, or the explicit "no exact protocol mapped" notice.
                    val deck = com.example.domain.clinical.LocalClinicalVault
                        .forTopic(resolvedProfile, limit = 1)
                        .firstOrNull()
                    deck?.protocol(strings.isArabic)
                        ?: com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(strings.isArabic)
                }
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("actionable_treatment_3section_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    text = if (strings.isArabic) "مرجع علاجي مبني على الدليل (3 أقسام)" else "Actionable Evidence-Based Treatment Reference",
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald,
                    icon = Icons.Filled.Verified
                )
                StatusPill(
                    text = "GINA • ADA • ATS • ERS • SCCM",
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
            }

            // Section 1: Latest Global Guidelines & Updates
            Card(colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (strings.isArabic)
                            "1. أحدث التحديثات والإرشادات العالمية ($cleanQuery)"
                        else
                            "1. Latest Global Guidelines & Society Updates ($cleanQuery)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HospitalIndigo
                    )
                    if (customGuidelinesText.isNotBlank()) {
                        Text(
                            text = customGuidelinesText,
                            style = MaterialTheme.typography.bodySmall,
                            color = HospitalIndigo
                        )
                    } else if (matchedGuidelines.isEmpty()) {
                        Text(
                            text = com.example.core.clinical.ClinicalTopicScopeGuard
                                .noExactProtocolNotice(strings.isArabic),
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDirection = androidx.compose.ui.text.style.TextDirection.Content
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = HospitalIndigo
                        )
                    } else {
                        matchedGuidelines.take(3).forEach { g ->
                            Text(
                                text = "• [${g.organization} • ${g.publicationYear}] ${g.title} — ${g.recommendations}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HospitalIndigo
                            )
                        }
                    }
                }
            }

            // Section 2: Actionable Treatment Regimens
            Card(colors = CardDefaults.cardColors(containerColor = OpenAccessEmeraldBg.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (strings.isArabic)
                            "2. أنماط المعالجة الفعلية المتدرجة (الخط الأول، البدائل، جرعات الطوارئ ومضخات العناية)"
                        else
                            "2. Actionable Treatment Regimens (First-Line, Alternatives, Emergency & ICU Pump Dosing)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald
                    )
                    Text(
                        text = structuredRegimen,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Section 3: Live Verified Studies
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (strings.isArabic)
                            "3. أحدث الدراسات المنشورة المرتبطة (Live Verified Studies • PMID / DOI)"
                        else
                            "3. Live Verified Studies & Practice Guidelines (PMID / DOI)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (liveStudies.isNotEmpty()) {
                        liveStudies.take(3).forEach { study ->
                            val idBadge = buildString {
                                if (study.pmid.isNotBlank()) append("PMID: ${study.pmid} ")
                                if (study.doi.isNotBlank()) append("DOI: ${study.doi}")
                            }.trim().ifBlank { study.sourceDatabase }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "• ${study.title} (${study.journal}, ${study.publicationDate.take(4)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = idBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            if (onOpenArticle != null) {
                                                onOpenArticle(study)
                                            } else {
                                                val url = study.publisherUrl.ifBlank {
                                                    if (study.pmid.isNotBlank()) "https://pubmed.ncbi.nlm.nih.gov/${study.pmid}/"
                                                    else if (study.doi.isNotBlank()) "https://doi.org/${study.doi}"
                                                    else ""
                                                }
                                                if (url.isNotBlank()) openExternalUrl(context, url)
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = if (strings.isArabic) "التفاصيل والمناقشة" else "Details & Discuss",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val pubmedLiveUrl = "https://pubmed.ncbi.nlm.nih.gov/?term=${
                            java.net.URLEncoder.encode(
                                "($cleanQuery) AND (\"Practice Guideline\"[pt] OR \"Systematic Review\"[pt] OR \"drug therapy\"[Subheading])",
                                "UTF-8"
                            )
                        }&sort=date"
                        Text(
                            text = if (strings.isArabic)
                                "استعلام PubMed/EuropePMC المهيكل جاهز لعرض أحدث الدراسات العلاجية والإرشادات المرتبطة بـ ($cleanQuery)."
                            else
                                "Structured PubMed/EuropePMC query ready for latest treatment trials and guidelines on ($cleanQuery).",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = { openExternalUrl(context, pubmedLiveUrl) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "فتح الدراسات الموثقة في PubMed" else "Open Verified PubMed Studies")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.guidelinesAndProtocolsTabItems(
    strings: AppStrings,
    context: Context,
    guidelines: List<GuidelineRecord>,
    selectedSociety: String,
    selectedScope: String,
    onSelectSociety: (String) -> Unit,
    onSelectScope: (String) -> Unit,
    protocolSearchQuery: String = "",
    onProtocolSearchQueryChange: (String) -> Unit = {}
) {
    val mergedGuidelines = (guidelines + MedicalTaxonomy.referenceGuidelinesAndProtocols)
        .distinctBy { it.id.ifBlank { it.title } }
    val filtered = mergedGuidelines.filter { g ->
        val matchSoc = selectedSociety == "ALL" || g.organization.contains(selectedSociety, ignoreCase = true)
        val matchScope = selectedScope == "ALL" || g.protocolScope == selectedScope
        val matchQuery = protocolSearchQuery.isBlank() ||
            g.title.contains(protocolSearchQuery, ignoreCase = true) ||
            g.topic.contains(protocolSearchQuery, ignoreCase = true) ||
            g.recommendations.contains(protocolSearchQuery, ignoreCase = true) ||
            g.organization.contains(protocolSearchQuery, ignoreCase = true)
        matchSoc && matchScope && matchQuery
    }.ifEmpty {
        MedicalTaxonomy.referenceGuidelinesAndProtocols
    }
        item {
            Text(
                text = if (strings.isArabic) "الإرشادات السريرية الدولية وبروتوكولات المستشفى (22 جمعية علمية)" else "International Clinical Guidelines & Medical Protocol Library (22 Societies)",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = protocolSearchQuery,
                onValueChange = onProtocolSearchQueryChange,
                label = {
                    Text(
                        if (strings.isArabic) "ابحث عن أي بروتوكول أو حالة (مثل الربو، مرض السكري، mechanical ventilation and ards)"
                        else "Search protocol or condition (e.g., asthma, diabetes, mechanical ventilation and ards)"
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("protocols_tab_search_input")
            )
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = selectedSociety == "ALL",
                        onClick = { onSelectSociety("ALL") },
                        label = { Text(if (strings.isArabic) "الكل" else "All Societies") }
                    )
                }
                items(MedicalTaxonomy.guidelineSocieties) { soc ->
                    FilterChip(
                        selected = selectedSociety == soc,
                        onClick = { onSelectSociety(soc) },
                        label = { Text(soc) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val scopes = listOf(
                    "ALL" to (if (strings.isArabic) "كل المصادر" else "All Scopes"),
                    "INTERNATIONAL_GUIDELINE" to (if (strings.isArabic) "إرشادات دولية" else "International Guideline"),
                    "LOCAL_HOSPITAL_PROTOCOL" to (if (strings.isArabic) "بروتوكول مستشفى الأنهار" else "Local Hospital Protocol"),
                    "EDUCATIONAL_SUMMARY" to (if (strings.isArabic) "ملخص تعليمي" else "Educational Summary")
                )
                scopes.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedScope == key,
                        onClick = { onSelectScope(key) },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (protocolSearchQuery.trim().length >= 2) {
            item(key = "protocols_tab_actionable_reference") {
                ActionableTreatmentReference3SectionCard(
                    query = protocolSearchQuery.trim(),
                    strings = strings,
                    context = context
                )
            }
        }

        items(filtered, key = { it.id }) { g ->
            val (bg, fg, scopeLabel) = when (g.protocolScope) {
                "LOCAL_HOSPITAL_PROTOCOL" -> Triple(HospitalIndigoBg, HospitalIndigo, "Al-Anhar Local Hospital Protocol")
                "EDUCATIONAL_SUMMARY" -> Triple(PreprintAmberBg, PreprintAmber, "Educational Summary")
                else -> Triple(OpenAccessEmeraldBg, OpenAccessEmerald, "International Guideline")
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (g.isCached) {
                        com.example.core.i18n.CachedContentBanner(
                            isArabic = strings.isArabic,
                            lastUpdated = g.cachedAtLabel.ifBlank { g.lastVerifiedDate },
                            testTag = "guideline_cached_banner_${g.id}"
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(scopeLabel, bg, fg, Icons.Filled.Verified)
                        StatusPill(g.organization, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        StatusPill(g.publicationYear.toString(), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(g.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${g.topic} • Updated: ${g.latestUpdateDate.ifBlank { g.publicationYear.toString() }} • Verified: ${g.lastVerifiedDate}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(g.recommendations, style = MaterialTheme.typography.bodySmall)
                    if (g.evidenceCertainty.isNotBlank()) {
                        Text(
                            text = "Evidence Certainty: ${g.evidenceCertainty}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (g.changesSummary.isNotBlank()) {
                        Text(
                            text = "Updates vs Earlier Version: ${g.changesSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (g.sourceUrl.isNotBlank()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = { openExternalUrl(context, g.sourceUrl) }) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "المصدر الرسمي" else "Official Source")
                            }
                        }
                    }
                }
            }
        }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.latestEvidenceAndComparisonTabItems(
    strings: AppStrings,
    context: Context,
    topicQuery: String,
    onTopicQueryChange: (String) -> Unit,
    selectedWindow: TimeFilter,
    onSelectWindow: (TimeFilter) -> Unit,
    latestStudiesState: UiState<List<ResearchArticle>>?,
    evidenceComparisonState: UiState<EvidenceComparisonResult>?,
    libraryItems: List<LibraryItem>,
    onFetchEvidence: (String, TimeFilter) -> Unit,
    onCompareEvidence: (String) -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit
) {
    val bookmarkedMap = libraryItems.associateBy { it.articleKey }
    val windows = listOf(
        TimeFilter.LAST_30_DAYS,
        TimeFilter.LAST_3_MONTHS,
        TimeFilter.LAST_6_MONTHS,
        TimeFilter.LAST_12_MONTHS,
        TimeFilter.LAST_5_YEARS
    )

    item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (strings.isArabic) "أحدث الأدلة السريرية ومقارنة التحديثات" else "Latest Clinical Evidence & Guideline Comparison",
                    style = MaterialTheme.typography.titleSmall
                )
                OutlinedTextField(
                    value = topicQuery,
                    onValueChange = onTopicQueryChange,
                    label = { Text(if (strings.isArabic) "الموضوع السريري" else "Clinical Topic (e.g., ARDS, Sepsis, NIV, Weaning)") },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    windows.forEach { tf ->
                        FilterChip(
                            selected = selectedWindow == tf,
                            onClick = { onSelectWindow(tf) },
                            label = { Text(if (strings.isArabic) tf.labelAr else tf.labelEn) }
                        )
                    }
                }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onFetchEvidence(topicQuery, selectedWindow) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "جلب الأدلة" else "Fetch Studies")
                        }
                        OutlinedButton(
                            onClick = { onCompareEvidence(topicQuery) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "مقارنة الإرشادات" else "Compare Versions")
                        }
                    }
                }
            }
        }

        // Evidence Comparison Card
        when (evidenceComparisonState) {
            null -> Unit
            is UiState.Loading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> item {
                ActionableTreatmentReference3SectionCard(
                    query = topicQuery.ifBlank { "ARDS & Mechanical Ventilation" },
                    strings = strings,
                    context = context,
                    bookmarkedMap = bookmarkedMap,
                    onOpenArticle = onOpenArticle,
                    onToggleArticleBookmark = onToggleArticleBookmark
                )
            }
            is UiState.Success -> {
                val c = evidenceComparisonState.data
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (c.isCached) {
                                com.example.core.i18n.CachedContentBanner(
                                    isArabic = strings.isArabic,
                                    lastUpdated = c.cachedAtLabel,
                                    onRetry = { onCompareEvidence(topicQuery) },
                                    testTag = "evidence_comparison_cached_banner"
                                )
                            }
                            Text(
                                text = "${c.topic}: ${c.earlierGuidelineLabel} vs ${c.newerGuidelineLabel}",
                                style = MaterialTheme.typography.titleSmall,
                                color = HospitalIndigo,
                                fontWeight = FontWeight.Bold
                            )
                            Text(c.verificationNote, style = MaterialTheme.typography.labelSmall, color = HospitalIndigo)
                            if (c.areasOfAgreement.isNotEmpty()) {
                                Text("Areas of Agreement:", style = MaterialTheme.typography.labelLarge, color = HospitalIndigo)
                                c.areasOfAgreement.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = HospitalIndigo) }
                            }
                            if (c.areasOfDisagreement.isNotEmpty()) {
                                Text("Evolving / Divergent Evidence:", style = MaterialTheme.typography.labelLarge, color = HospitalIndigo)
                                c.areasOfDisagreement.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = HospitalIndigo) }
                            }
                            if (c.updatedRecommendations.isNotEmpty()) {
                                Text("Updated Practice Recommendations:", style = MaterialTheme.typography.labelLarge, color = HospitalIndigo)
                                c.updatedRecommendations.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = HospitalIndigo) }
                            }
                        }
                    }
                }
            }
        }

        when (latestStudiesState) {
            null -> Unit
            is UiState.Loading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> item {
                ActionableTreatmentReference3SectionCard(
                    query = topicQuery.ifBlank { "ARDS & Mechanical Ventilation" },
                    strings = strings,
                    context = context,
                    bookmarkedMap = bookmarkedMap,
                    onOpenArticle = onOpenArticle,
                    onToggleArticleBookmark = onToggleArticleBookmark
                )
            }
            is UiState.Success -> {
                items(latestStudiesState.data, key = { "ev_${it.articleKey}" }) { article ->
                    val lib = bookmarkedMap[article.articleKey]
                    ResearchArticleCard(
                        article = article,
                        isBookmarked = lib?.bookmarked == true,
                        onClick = { onOpenArticle(article) },
                        onToggleBookmark = { onToggleArticleBookmark(article, lib) },
                        onShare = { shareArticleText(context, article) }
                    )
                }
            }
        }
}

internal fun LazyListScope.differentialAndChecklistTabItems(
    strings: AppStrings,
    caseAnalysisState: UiState<ClinicalCaseAnalysisResult>?,
    onGoToCaseAnalyzer: () -> Unit,
    onExportReportPdf: () -> Unit,
    onPrintReportPdf: () -> Unit = {}
) {
        when (caseAnalysisState) {
            is UiState.Success -> {
                val res = caseAnalysisState.data
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (strings.isArabic) "مستكشف التشخيص التفريقي" else "Differential Diagnosis Explorer",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = onExportReportPdf) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("PDF")
                                }
                                OutlinedButton(onClick = onPrintReportPdf) {
                                    Icon(Icons.Filled.Print, contentDescription = if (strings.isArabic) "طباعة" else "Print", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (res.providerLabel.isNotBlank()) {
                            Text(
                                text = if (strings.isArabic) "تم التحليل عبر: ${res.providerLabel}" else "Generated by: ${res.providerLabel}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = ClinicalMonoFamily),
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.testTag("diff_provider_attribution")
                            )
                        }
                    }
                }
                items(res.differentialDiagnoses) { diff ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(diff.conditionName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(diff.definition, style = MaterialTheme.typography.bodySmall)
                            if (diff.supportingFeatures.isNotEmpty()) {
                                Text("Supporting Features: ${diff.supportingFeatures.joinToString("; ")}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (diff.featuresArguingAgainst.isNotEmpty()) {
                                Text("Arguing Against: ${diff.featuresArguingAgainst.joinToString("; ")}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (diff.diagnosticCriteria.isNotBlank()) {
                                Text("Criteria: ${diff.diagnosticCriteria}", style = MaterialTheme.typography.labelSmall)
                            }
                            if (diff.evaluationInvestigations.isNotEmpty()) {
                                Text("Investigations: ${diff.evaluationInvestigations.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
                if (res.assessmentChecklist.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (strings.isArabic) "قائمة التقييم السريري المرجعية" else "Clinical Assessment Checklist",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                res.assessmentChecklist.forEach { step ->
                                    Text("☐ $step", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (res.relevantInvestigations.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (strings.isArabic) "الفحوصات ذات الصلة للمناقشة" else "Relevant Diagnostic Considerations",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                res.relevantInvestigations.forEach { inv ->
                                    Text("• $inv", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                item {
                    Card {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (strings.isArabic) "قم بتشغيل محلل الحالات أولاً لعرض التشخيص التفريقي وقائمة التقييم السريري المخصصة للحالة."
                                else "Run the Clinical Case Analyzer first to generate tailored differential diagnoses, missing-data checks, and assessment checklists.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = onGoToCaseAnalyzer) {
                                Text(if (strings.isArabic) "الانتقال إلى محلل الحالات" else "Go to Case Analyzer")
                            }
                        }
                    }
                }
            }
        }
}
