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
import androidx.compose.material.icons.automirrored.filled.MenuBook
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.clinical.CaseDifferentialAnalysis
import com.example.domain.clinical.DualTrackClinicalEngine
import com.example.domain.clinical.DualTrackClinicalResult
import com.example.domain.clinical.MatchedClinicalDrugGuidance
import com.example.domain.clinical.VaultReferenceHighlight
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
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
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareArticleText
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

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
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    caseInput: ClinicalCaseInput = ClinicalCaseInput(),
    onOpenGlobalGuidelines: (String) -> Unit = {}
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
                    if (query.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenGlobalGuidelines(query.trim()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("diagnosis_open_guidelines_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "البروتوكولات العالمية لـ \"${query.trim()}\"" else "Global Guidelines for \"${query.trim()}\"")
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
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth().testTag("diagnosis_error_card")
                    ) {
                        Text(
                            text = diagnosisReportState.message.ifBlank {
                                if (strings.isArabic) "تعذر إنشاء التقرير لـ \"$query\"." else "Could not generate report for \"$query\"."
                            },
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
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
                item(key = "dx_vault_and_drugs") {
                    val activeDxQuery = query.ifBlank { r.topicTitle }
                    var vaultRefs by remember(activeDxQuery) { mutableStateOf<List<VaultReferenceHighlight>>(emptyList()) }
                    var vaultDrugs by remember(activeDxQuery) { mutableStateOf<List<MatchedClinicalDrugGuidance>>(emptyList()) }
                    LaunchedEffect(activeDxQuery, strings.isArabic) {
                        val pair = runCatching {
                            DualTrackClinicalEngine.lookupVaultAndDrugsForTopic(
                                topicQuery = activeDxQuery,
                                caseInput = caseInput,
                                context = context,
                                isArabic = strings.isArabic
                            )
                        }.getOrDefault(emptyList<VaultReferenceHighlight>() to emptyList())
                        vaultRefs = pair.first
                        vaultDrugs = pair.second
                    }
                    if (vaultRefs.isNotEmpty() || vaultDrugs.isNotEmpty()) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                VaultReferencesPanel(isArabic = strings.isArabic, refs = vaultRefs)
                                MasterDrugsGuidancePanel(isArabic = strings.isArabic, drugs = vaultDrugs)
                            }
                        }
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
    if (cleanQuery.isBlank()) return
    val resolvedProfile = remember(cleanQuery) {
        com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(cleanQuery)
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
                q.contains("sepsis") || q.contains("septic") || q.contains("إنتان") || q.contains("انتان") ->
                    "• Hour-1 Bundle (Surviving Sepsis / SCCM): Measure serum lactate, obtain 2 sets of blood cultures prior to antimicrobials, administer broad-spectrum IV empirical antibiotics within 60 min.\n• Hemodynamic & ICU Pump Regimen: 30 mL/kg IV balanced crystalloid for hypotension or lactate >= 4 mmol/L; First-line vasopressor: Norepinephrine 0.05-0.5 mcg/kg/min (target MAP >= 65 mmHg); Second-line: add Vasopressin 0.03 units/min.\n• Refractory Shock: IV Hydrocortisone 200 mg/day (50 mg q6h)."
                q.contains("liver") || q.contains("hepatic") || q.contains("cirrhosis") || q.contains("jaundice") || q.contains("كبد") || q.contains("تليف") || q.contains("يرقان") || q.contains("استسقاء") ->
                    "• Cirrhosis & Ascites (EASL/AASLD): Diagnostic paracentesis (SAAG >= 1.1 g/dL, PMN >= 250/mm³ rules in SBP), sodium restriction (< 2 g/day), Spironolactone ± Furosemide, IV Albumin 20% for LVP > 5 L or SBP.\n• Hepatic Encephalopathy: Lactulose titrated to 2–3 soft stools/day + Rifaximin 550 mg BID; correct precipitants (bleed, infection, electrolyte shifts).\n• Variceal Hemorrhage: Terlipressin/Octreotide + Ceftriaxone 1 g IV daily + urgent endoscopy <= 12h."
                q.contains("heart failure") || q.contains("pulmonary edema") || q.contains("فشل القلب") || q.contains("وذمة رئوية") ->
                    "• Acute Decompensated HF (ESC/AHA): Upright posture, early CPAP/BiPAP for respiratory distress, IV Furosemide guided by hourly urine output and electrolytes.\n• Chronic GDMT: Quadruple therapy (ARNI/ACEi + Beta-blocker + MRA + SGLT2i)."
                q.contains("ards") || q.contains("ventil") || q.contains("hypoxem") || q.contains("تنفس صناعي") ->
                    "• First-Line Lung-Protective Strategy (ESICM/ATS/SCCM): Tidal volume 4-6 mL/kg PBW, Plateau pressure <= 30 cmH2O, Driving pressure (Pplat - PEEP) <= 14 cmH2O.\n• Moderate-to-Severe Hypoxemia (PaO2/FiO2 < 150): Prone positioning >= 16 hours/day, higher PEEP titration with recruitment assessment, conservative fluid management.\n• ICU Sedation & Analgesia Pump Targets: Analgosedation first targeting RASS 0 to -1; daily SBT readiness screening."
                else -> {
                    // Union: the topic-scoped offline deck (branch line) first, then the
                    // scope-guarded matched guideline's own recommendations (main line) —
                    // never a fabricated default protocol.
                    val deck = com.example.domain.clinical.LocalClinicalVault
                        .forTopic(resolvedProfile, limit = 1)
                        .firstOrNull()
                    deck?.protocol(strings.isArabic)
                        ?: matchedGuidelines.firstOrNull()?.recommendations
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
                    } else if (matchedGuidelines.isNotEmpty()) {
                        matchedGuidelines.take(3).forEach { g ->
                            Text(
                                text = "• [${g.organization} • ${g.publicationYear}] ${g.title} — ${g.recommendations}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HospitalIndigo
                            )
                        }
                    } else {
                        // Empty state: the branch line's explicit topic-scope notice, then main's
                        // direct no-match line — both kept, neither fabricated.
                        Text(
                            text = com.example.core.clinical.ClinicalTopicScopeGuard
                                .noExactProtocolNotice(strings.isArabic),
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDirection = androidx.compose.ui.text.style.TextDirection.Content
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = HospitalIndigo
                        )
                        Text(
                            text = if (strings.isArabic) "لا توجد إرشادات محلية مطابقة مباشرة لـ \"$cleanQuery\"." else "No local guideline entries directly matched \"$cleanQuery\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = HospitalIndigo
                        )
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
                        if (strings.isArabic) "ابحث عن أي بروتوكول أو حالة (مثل الربو، مرض السكري، أو أمراض الكبد)"
                        else "Search protocol or condition (e.g., asthma, diabetes, liver disease)"
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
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

        if (protocolSearchQuery.trim().length >= 2 && filtered.isNotEmpty()) {
            item(key = "protocols_tab_actionable_reference") {
                ActionableTreatmentReference3SectionCard(
                    query = protocolSearchQuery.trim(),
                    strings = strings,
                    context = context
                )
            }
        }

        if (filtered.isEmpty()) {
            item(key = "protocols_tab_empty_state") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().testTag("protocols_tab_empty_state")
                ) {
                    Text(
                        text = if (strings.isArabic) {
                            "لم يتم العثور على إرشادات مطابقة لـ \"${protocolSearchQuery.trim()}\" ضمن النطاق ($selectedScope) والجمعية ($selectedSociety)."
                        } else {
                            "No protocols matched \"${protocolSearchQuery.trim()}\" for scope ($selectedScope) and society ($selectedSociety)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(16.dp)
                    )
                }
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
    onToggleArticleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    caseScenarioDraft: String = "",
    onCaseScenarioDraftChange: (String) -> Unit = {},
    autoDifferential: CaseDifferentialAnalysis = CaseDifferentialAnalysis(),
    onExploreDifferentialReference: (String) -> Unit = {}
) {
    val bookmarkedMap = libraryItems.associateBy { it.articleKey }
    val windows = listOf(
        TimeFilter.LAST_30_DAYS,
        TimeFilter.LAST_3_MONTHS,
        TimeFilter.LAST_6_MONTHS,
        TimeFilter.LAST_12_MONTHS,
        TimeFilter.LAST_5_YEARS
    )

    item(key = "evidence_case_scenario_auto_diff") {
        CaseScenarioAutoDifferentialCard(
            strings = strings,
            scenarioDraft = caseScenarioDraft,
            onScenarioDraftChange = onCaseScenarioDraftChange,
            analysis = autoDifferential,
            onExploreReference = { refQuery ->
                onTopicQueryChange(refQuery)
                onExploreDifferentialReference(refQuery)
            },
            testTagPrefix = "evidence_scenario"
        )
    }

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
                    label = { Text(if (strings.isArabic) "الموضوع السريري (مثل: Liver Cirrhosis, ARDS, Sepsis)" else "Clinical Topic (e.g., Liver Cirrhosis, Sepsis, NIV)") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().testTag("evidence_topic_input")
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
                    val hasTopic = topicQuery.trim().isNotBlank()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onFetchEvidence(topicQuery, selectedWindow) },
                            enabled = hasTopic,
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("evidence_fetch_btn")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "جلب الأدلة" else "Fetch Studies")
                        }
                        OutlinedButton(
                            onClick = { onCompareEvidence(topicQuery) },
                            enabled = hasTopic,
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("evidence_compare_btn")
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().testTag("evidence_comparison_error_card")
                ) {
                    Text(
                        text = evidenceComparisonState.message.ifBlank {
                            if (strings.isArabic) "لم تتوفر مقارنة لـ \"$topicQuery\"." else "No guideline comparison available for \"$topicQuery\"."
                        },
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().testTag("evidence_studies_error_card")
                ) {
                    Text(
                        text = latestStudiesState.message.ifBlank {
                            if (strings.isArabic) "لم يتم العثور على دراسات لـ \"$topicQuery\"." else "Could not retrieve studies for \"$topicQuery\"."
                        },
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            is UiState.Success -> {
                if (latestStudiesState.data.isEmpty()) {
                    item(key = "ev_empty") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().testTag("evidence_studies_empty_card")
                        ) {
                            Text(
                                text = if (strings.isArabic) {
                                    "لا توجد دراسات منشورة مطابقة للاستعلام \"${topicQuery.trim()}\"."
                                } else {
                                    "No published studies matched \"${topicQuery.trim()}\"."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaseScenarioAutoDifferentialCard(
    strings: AppStrings,
    scenarioDraft: String,
    onScenarioDraftChange: (String) -> Unit,
    analysis: CaseDifferentialAnalysis,
    onExploreReference: (String) -> Unit,
    testTagPrefix: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_auto_diff_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = if (strings.isArabic) "التشخيص التفريقي التلقائي للحالة" else "Case Auto-Differential Engine",
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo,
                    icon = Icons.Filled.MedicalInformation
                )
                StatusPill(
                    text = if (strings.isArabic) "مرجع طبي + خطة برونر التمريضية" else "Medical Ref + Brunner 15th Ed NANDA",
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald
                )
            }

            OutlinedTextField(
                value = scenarioDraft,
                onValueChange = onScenarioDraftChange,
                label = {
                    Text(
                        if (strings.isArabic) "أدخل سيناريو الحالة (مثال: يرقان، استسقاء، حمى، لاكتات 4.5، هبوط ضغط)"
                        else "Enter clinical scenario (e.g., jaundice, ascites, fever, lactate 4.5, orthopnea)"
                    )
                },
                minLines = 2,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Default),
                trailingIcon = if (scenarioDraft.isNotEmpty()) {
                    {
                        TextButton(
                            onClick = { onScenarioDraftChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("${testTagPrefix}_clear_btn")
                        ) {
                            Text(if (strings.isArabic) "مسح" else "Clear")
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_input")
            )

            if (analysis.extractedKeywords.isNotEmpty()) {
                Text(
                    text = if (strings.isArabic) {
                        "الكلمات السريرية المستخرجة (${analysis.extractedKeywords.size}):"
                    } else {
                        "Extracted Clinical Keywords (${analysis.extractedKeywords.size}):"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("${testTagPrefix}_keywords_row")
                ) {
                    analysis.extractedKeywords.forEach { kw ->
                        StatusPill(
                            text = if (strings.isArabic) kw.labelAr else kw.labelEn,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            val cleanInput = scenarioDraft.trim()
            if (cleanInput.isEmpty() && analysis.suggestedDifferentials.isEmpty()) {
                Text(
                    text = if (strings.isArabic) {
                        "اكتب أعراض المريض أو العلامات الحيوية والمخبرية لتوليد التشخيص التفريقي المرتبط بالمرجع الطبي وخطة برونر التمريضية تلقائياً."
                    } else {
                        "Type patient symptoms, vitals, or labs above to automatically generate ranked differentials linked to Harrison/Davidson and Brunner NANDA Care Plans."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (analysis.suggestedDifferentials.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().testTag("${testTagPrefix}_no_match_card")
                ) {
                    Text(
                        text = if (strings.isArabic) {
                            "لم تُكتشف مؤشرات متلازمة محددة في \"$cleanInput\". أضف أعراضاً أو علامات مخبرية (مثل: يرقان، استسقاء، لاكتات، خراخر، ضيق نفس)."
                        } else {
                            "No specific syndrome cues matched \"$cleanInput\". Add clinical symptoms or labs (e.g., jaundice, ascites, lactate, crackles, hypoxemia)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Text(
                    text = if (strings.isArabic) {
                        "التشخيص التفريقي المقترح (${analysis.suggestedDifferentials.size}):"
                    } else {
                        "Suggested Differential Diagnoses (${analysis.suggestedDifferentials.size}):"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                analysis.suggestedDifferentials.forEach { diff ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTagPrefix}_diff_${diff.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (strings.isArabic) diff.conditionAr else diff.conditionEn,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    text = if (strings.isArabic) diff.confidenceLabelAr else diff.confidenceLabelEn,
                                    containerColor = PreprintAmberBg,
                                    contentColor = PreprintAmber
                                )
                            }

                            Text(
                                text = (if (strings.isArabic) "المؤشرات المطابقة: " else "Matched cues: ") +
                                    diff.matchedKeywords.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            HorizontalDivider()

                            // 1) Linked Medical Reference
                            Surface(
                                color = HospitalIndigoBg,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (strings.isArabic) "1. المرجع الطبي والإرشادات المعتمدة" else "1. Medical Reference & Society Guideline",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = HospitalIndigo
                                    )
                                    Text(
                                        text = "${diff.medicalReference.bookAndEdition} • ${diff.medicalReference.societyGuideline}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = HospitalIndigo
                                    )
                                    Text(
                                        text = if (strings.isArabic) diff.medicalReference.managementFocusAr else diff.medicalReference.managementFocusEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            // 2) Linked Brunner Nursing Care Plan
                            Surface(
                                color = OpenAccessEmeraldBg.copy(alpha = 0.7f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (strings.isArabic) {
                                            "2. الخطة التمريضية (برونر وسودارث 15 • ${diff.nursingCarePlan.page})"
                                        } else {
                                            "2. Brunner & Suddarth 15th Ed NANDA Care Plan (${diff.nursingCarePlan.page})"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = OpenAccessEmerald
                                    )
                                    Text(
                                        text = if (strings.isArabic) diff.nursingCarePlan.diseaseAr else diff.nursingCarePlan.diseaseEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = OpenAccessEmerald
                                    )
                                    if (diff.nursingCarePlan.nandaDiagnoses.isNotEmpty()) {
                                        Text(
                                            text = "NANDA: " + diff.nursingCarePlan.nandaDiagnoses.take(2).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (diff.nursingCarePlan.keyInterventions.isNotEmpty()) {
                                        Text(
                                            text = (if (strings.isArabic) "التدخلات: " else "Interventions: ") +
                                                diff.nursingCarePlan.keyInterventions.take(2).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (diff.nursingCarePlan.redFlags.isNotEmpty()) {
                                        Text(
                                            text = (if (strings.isArabic) "⚠ علامة خطر: " else "⚠ Red Flag: ") +
                                                diff.nursingCarePlan.redFlags.first(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UrgentCrimson
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { onExploreReference(diff.medicalReference.explorerQuery) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("${testTagPrefix}_explore_${diff.id}")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (strings.isArabic) "فتح التشخيص في مستكشف البروتوكولات"
                                    else "Open in Diagnosis Explorer"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.differentialAndChecklistTabItems(
    strings: AppStrings,
    caseAnalysisState: UiState<ClinicalCaseAnalysisResult>?,
    onGoToCaseAnalyzer: () -> Unit,
    onExportReportPdf: () -> Unit,
    onPrintReportPdf: () -> Unit = {},
    dualTrackResult: DualTrackClinicalResult? = null,
    onOpenInDiagnosisExplorer: (String) -> Unit = {},
    onOpenGlobalGuidelines: (String) -> Unit = {}
) {
        val objectiveCandidates = dualTrackResult?.candidateDifferentials.orEmpty()
        if (objectiveCandidates.isNotEmpty()) {
            item(key = "diff_tab_objective_header") {
                Text(
                    text = if (strings.isArabic) {
                        "التفريقي الموضوعي التفاعلي (المسار الثاني)"
                    } else {
                        "Interactive Objective Candidate Differentials (Track 2)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(objectiveCandidates, key = { "obj_diff_${it.id}" }) { cand ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (strings.isArabic) cand.titleAr else cand.titleEn,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (strings.isArabic) cand.clinicalRationaleAr else cand.clinicalRationaleEn,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (cand.patientClues.isNotEmpty()) {
                            Text(
                                text = (if (strings.isArabic) "الدلائل: " else "Clues: ") + cand.patientClues.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = OpenAccessEmerald
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onOpenInDiagnosisExplorer(cand.explorerQuery) },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "Diagnosis Explorer" else "Explorer")
                            }
                            OutlinedButton(
                                onClick = { onOpenGlobalGuidelines(cand.explorerQuery) },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "البروتوكولات" else "Guidelines")
                            }
                        }
                    }
                }
            }
        }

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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onOpenInDiagnosisExplorer(diff.conditionName) },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isArabic) "Diagnosis Explorer" else "Explorer")
                                }
                                OutlinedButton(
                                    onClick = { onOpenGlobalGuidelines(diff.conditionName) },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isArabic) "البروتوكولات" else "Guidelines")
                                }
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
