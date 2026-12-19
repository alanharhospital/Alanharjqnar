package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.MedicalInformation
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppStrings
import com.example.domain.clinical.CandidateDifferentialOption
import com.example.domain.clinical.DualTrackClinicalResult
import com.example.domain.clinical.MatchedClinicalDrugGuidance
import com.example.domain.clinical.VaultReferenceHighlight
import com.example.domain.model.MissingPriority
import com.example.domain.model.SafetyAlertLevel
import com.example.ui.components.StatusPill
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DualTrackClinicalSection(
    strings: AppStrings,
    result: DualTrackClinicalResult,
    selectedCandidateId: String?,
    onSelectCandidate: (String) -> Unit,
    onOpenInDiagnosisExplorer: (String) -> Unit,
    onOpenGlobalGuidelines: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = strings.isArabic
    val primary = result.primaryTrack
    val candidates = result.candidateDifferentials
    val activeCandidate = remember(candidates, selectedCandidateId) {
        candidates.firstOrNull { it.id == selectedCandidateId } ?: candidates.firstOrNull()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dual_track_reasoning_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Computed Physiological Snapshot Strip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = HospitalIndigoBg,
            border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Biotech,
                        contentDescription = null,
                        tint = HospitalIndigo,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (isArabic) {
                            "الاستدلال السريري المزدوج (Dual-Track Decision Support)"
                        } else {
                            "Dual-Track Clinical Reasoning & Decision Support"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HospitalIndigo
                    )
                }
                if (result.physiologicalInsights.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        result.physiologicalInsights.forEach { insight ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.18f))
                            ) {
                                Text(
                                    text = insight,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ClinicalMonoFamily,
                                        textDirection = TextDirection.Content
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // TRACK 1: Doctor's Primary Impression
        Track1PrimaryImpressionCard(
            isArabic = isArabic,
            result = result,
            onOpenInDiagnosisExplorer = onOpenInDiagnosisExplorer,
            onOpenGlobalGuidelines = onOpenGlobalGuidelines
        )

        // TRACK 2: Objective Data Interactive Candidate Differentials
        Track2CandidateDifferentialsCard(
            isArabic = isArabic,
            candidates = candidates,
            activeCandidate = activeCandidate,
            onSelectCandidate = onSelectCandidate,
            onOpenInDiagnosisExplorer = onOpenInDiagnosisExplorer,
            onOpenGlobalGuidelines = onOpenGlobalGuidelines
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Track1PrimaryImpressionCard(
    isArabic: Boolean,
    result: DualTrackClinicalResult,
    onOpenInDiagnosisExplorer: (String) -> Unit,
    onOpenGlobalGuidelines: (String) -> Unit
) {
    val primary = result.primaryTrack
    var showPrimaryVaultAndDrugs by rememberSaveable { mutableStateOf(false) }

    val (triageBg, triageFg) = when (primary.triageLevel) {
        SafetyAlertLevel.URGENT -> UrgentCrimsonBg to UrgentCrimson
        SafetyAlertLevel.CAUTION -> PreprintAmberBg to PreprintAmber
        SafetyAlertLevel.NORMAL -> OpenAccessEmeraldBg to OpenAccessEmerald
    }
    val triageBadgeLabel = when (primary.triageLevel) {
        SafetyAlertLevel.URGENT -> if (isArabic) "عاجل URGENT" else "URGENT TRIAGE"
        SafetyAlertLevel.CAUTION -> if (isArabic) "متابعة وثيقة CAUTION" else "CAUTION TRIAGE"
        SafetyAlertLevel.NORMAL -> if (isArabic) "قياسي NORMAL" else "STANDARD TRIAGE"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("track1_primary_impression_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isArabic) "المسار الأول: تشخيص الطبيب المبدئي" else "Track 1: Doctor's Primary Impression",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = triageBadgeLabel,
                    containerColor = triageBg,
                    contentColor = triageFg,
                    icon = if (primary.triageLevel == SafetyAlertLevel.URGENT) Icons.Filled.Warning else Icons.Filled.CheckCircle
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (primary.hasPrimaryDiagnosis) {
                            primary.enteredDiagnosis
                        } else if (isArabic) {
                            "لم يُدخل تشخيص مبدئي — يتم التركيز على الاستقرار الأولي وخيارات المسار الثاني"
                        } else {
                            "Preliminary Diagnosis Not Entered — Prioritizing stabilization & Track 2 differentials"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isArabic) primary.triageHeadlineAr else primary.triageHeadlineEn,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = triageFg,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            val priorities = if (isArabic) primary.prioritiesAr else primary.prioritiesEn
            if (priorities.isNotEmpty()) {
                Text(
                    text = if (isArabic) "أولويات التعامل مع الانطباع الأولي:" else "Primary Clinical Priorities:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                priorities.forEach { item ->
                    Text(
                        text = "• $item",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (primary.missingWorkup.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = if (isArabic) "النواقص المخبرية والإشعاعية المطلوبة للتأكيد:" else "Targeted Missing Labs & Imaging to Confirm:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
                primary.missingWorkup.forEach { miss ->
                    val (bg, fg) = when (miss.priority) {
                        MissingPriority.ESSENTIAL -> UrgentCrimsonBg to UrgentCrimson
                        MissingPriority.IMPORTANT -> PreprintAmberBg to PreprintAmber
                        MissingPriority.OPTIONAL -> OpenAccessEmeraldBg to OpenAccessEmerald
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        StatusPill(miss.priority.name, bg, fg)
                        Text(
                            text = "${miss.fieldName}: ${miss.whyItMatters}",
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (primary.hasPrimaryDiagnosis) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { onOpenInDiagnosisExplorer(primary.enteredDiagnosis) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("track1_open_explorer_btn")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "عرض في Diagnosis Explorer" else "Open in Diagnosis Explorer")
                    }
                    OutlinedButton(
                        onClick = { onOpenGlobalGuidelines(primary.enteredDiagnosis) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("track1_open_guidelines_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "البروتوكولات العالمية" else "Global Guidelines")
                    }
                }

                if (primary.vaultReferences.isNotEmpty() || primary.matchedDrugs.isNotEmpty()) {
                    TextButton(
                        onClick = { showPrimaryVaultAndDrugs = !showPrimaryVaultAndDrugs },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("track1_toggle_vault_btn")
                    ) {
                        Icon(
                            imageVector = if (showPrimaryVaultAndDrugs) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isArabic) {
                                "المراجع والأدوية المرتبطة بالتشخيص المبدئي (${primary.vaultReferences.size + primary.matchedDrugs.size})"
                            } else {
                                "Primary Impression Textbook & Drug Dosing (${primary.vaultReferences.size + primary.matchedDrugs.size})"
                            }
                        )
                    }
                    AnimatedVisibility(visible = showPrimaryVaultAndDrugs) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VaultReferencesPanel(isArabic = isArabic, refs = primary.vaultReferences)
                            MasterDrugsGuidancePanel(isArabic = isArabic, drugs = primary.matchedDrugs)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Track2CandidateDifferentialsCard(
    isArabic: Boolean,
    candidates: List<CandidateDifferentialOption>,
    activeCandidate: CandidateDifferentialOption?,
    onSelectCandidate: (String) -> Unit,
    onOpenInDiagnosisExplorer: (String) -> Unit,
    onOpenGlobalGuidelines: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("track2_candidate_differentials_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.MedicalInformation,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) {
                            "المسار الثاني: الخيارات التفريقية التفاعلية"
                        } else {
                            "Track 2: Interactive Candidate Differentials"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isArabic) {
                            "مستنتجة آلياً من العلامات الحيوية، ABG، لوحات الدم/الكبد/الكلى/التخثر واللاكتات — انقر أي شريحة للاستكشاف العميق:"
                        } else {
                            "Derived objectively from vitals, ABG, CBC/LFT/RFT/Coag & lactate — tap any chip for deep-dive:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (candidates.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isArabic) {
                            "أدخل علامات حيوية أو قيماً مخبرية (مثل الضغط، اللاكتات، ABG، الكرياتينين، وظائف الكبد أو الأشعة) ليولّد المحرك الفسيولوجي خيارات تفريقية تفاعلية تلقائياً."
                        } else {
                            "Enter vitals or laboratory values (e.g., BP, lactate, ABG, creatinine, LFTs, or imaging) to automatically generate interactive candidate differentials."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    candidates.forEach { candidate ->
                        val isSelected = activeCandidate?.id == candidate.id
                        val isUrgent = candidate.urgencyLevel == SafetyAlertLevel.URGENT
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectCandidate(candidate.id) },
                            label = {
                                Text(
                                    text = if (isArabic) candidate.chipLabelAr else candidate.chipLabelEn,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            leadingIcon = if (isUrgent) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else UrgentCrimson,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dual_track_chip_${candidate.id}")
                        )
                    }
                }

                if (activeCandidate != null) {
                    CandidateDeepDivePanel(
                        isArabic = isArabic,
                        candidate = activeCandidate,
                        onOpenInDiagnosisExplorer = onOpenInDiagnosisExplorer,
                        onOpenGlobalGuidelines = onOpenGlobalGuidelines
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateDeepDivePanel(
    isArabic: Boolean,
    candidate: CandidateDifferentialOption,
    onOpenInDiagnosisExplorer: (String) -> Unit,
    onOpenGlobalGuidelines: (String) -> Unit
) {
    val (urgBg, urgFg) = when (candidate.urgencyLevel) {
        SafetyAlertLevel.URGENT -> UrgentCrimsonBg to UrgentCrimson
        SafetyAlertLevel.CAUTION -> PreprintAmberBg to PreprintAmber
        SafetyAlertLevel.NORMAL -> OpenAccessEmeraldBg to OpenAccessEmerald
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("dual_track_deep_dive_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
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
                    text = if (isArabic) candidate.trackRoleAr else candidate.trackRoleEn,
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
                StatusPill(
                    text = if (candidate.urgencyLevel == SafetyAlertLevel.URGENT) {
                        if (isArabic) "أولوية قصوى" else "HIGH URGENCY"
                    } else {
                        if (isArabic) "تقييم تفريقي" else "DIFFERENTIAL"
                    },
                    containerColor = urgBg,
                    contentColor = urgFg
                )
            }

            Text(
                text = if (isArabic) candidate.titleAr else candidate.titleEn,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            // 1. Clinical Rationale (سبب الترشيح)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (isArabic) "1. سبب الترشيح (الفيزيولوجيا المرضية):" else "1. Clinical Rationale (Pathophysiology):",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isArabic) candidate.clinicalRationaleAr else candidate.clinicalRationaleEn,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 2. Patient Clues & Findings (الدلائل في الحالة)
            if (candidate.patientClues.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isArabic) "2. الدلائل المستخلصة من الحالة:" else "2. Patient Clues & Objective Findings:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidate.patientClues.forEach { clue ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = OpenAccessEmeraldBg,
                                border = BorderStroke(1.dp, OpenAccessEmerald.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = clue,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = ClinicalMonoFamily,
                                        textDirection = TextDirection.Content
                                    ),
                                    color = OpenAccessEmerald,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Rule-In / Rule-Out Plan (خطة الحسم والنواقص)
            val ruleInPlan = if (isArabic) candidate.ruleInRuleOutPlanAr else candidate.ruleInRuleOutPlanEn
            if (ruleInPlan.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isArabic) "3. خطة الحسم والنواقص (Rule-In / Rule-Out):" else "3. Rule-In / Rule-Out Action Plan:",
                        style = MaterialTheme.typography.labelLarge,
                        color = UrgFgOrPrimary(candidate.urgencyLevel),
                        fontWeight = FontWeight.Bold
                    )
                    ruleInPlan.forEach { step ->
                        Text(
                            text = "☐ $step",
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 4. Unified Action Bridge Buttons
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onOpenInDiagnosisExplorer(candidate.explorerQuery) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dual_track_open_explorer_btn")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isArabic) "عرض في Diagnosis Explorer" else "Open in Diagnosis Explorer")
                }
                OutlinedButton(
                    onClick = { onOpenGlobalGuidelines(candidate.explorerQuery) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dual_track_open_guidelines_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isArabic) "البروتوكولات العالمية" else "Global Guidelines")
                }
            }

            // 5. Vault Reference Citations & Page Numbers
            if (candidate.vaultReferences.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                VaultReferencesPanel(isArabic = isArabic, refs = candidate.vaultReferences)
            }

            // 6. Master Drug Vault Dosing & Renal/Dialysis Adjustments
            if (candidate.matchedDrugs.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MasterDrugsGuidancePanel(isArabic = isArabic, drugs = candidate.matchedDrugs)
            }
        }
    }
}

@Composable
private fun UrgFgOrPrimary(level: SafetyAlertLevel) = when (level) {
    SafetyAlertLevel.URGENT -> UrgentCrimson
    SafetyAlertLevel.CAUTION -> PreprintAmber
    SafetyAlertLevel.NORMAL -> MaterialTheme.colorScheme.primary
}

@Composable
internal fun VaultReferencesPanel(
    isArabic: Boolean,
    refs: List<VaultReferenceHighlight>
) {
    if (refs.isEmpty()) return
    Column(
        modifier = Modifier.testTag("vault_references_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Policy,
                contentDescription = null,
                tint = HospitalIndigo,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isArabic) {
                    "مقتطفات المراجع المفهرسة وأرقام الصفحات (Assets Vaults)"
                } else {
                    "Indexed Medical Textbook Citations & Page Numbers"
                },
                style = MaterialTheme.typography.labelLarge,
                color = HospitalIndigo,
                fontWeight = FontWeight.Bold
            )
        }
        refs.forEach { ref ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.18f))
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ref.bookTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = HospitalIndigo,
                            modifier = Modifier.weight(1f)
                        )
                        if (ref.pageReference.isNotBlank()) {
                            StatusPill(
                                text = ref.pageReference,
                                containerColor = HospitalIndigoBg,
                                contentColor = HospitalIndigo
                            )
                        }
                    }
                    if (ref.topicTitle.isNotBlank() || ref.chapter.isNotBlank()) {
                        Text(
                            text = listOf(ref.topicTitle, ref.chapter).filter { it.isNotBlank() }.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (ref.clinicalPearl.isNotBlank()) {
                        Text(
                            text = ref.clinicalPearl,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (ref.investigations.isNotEmpty()) {
                        Text(
                            text = (if (isArabic) "الفحوصات: " else "Workup: ") + ref.investigations.joinToString("; "),
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ref.management.isNotEmpty()) {
                        Text(
                            text = (if (isArabic) "التدبير: " else "Management: ") + ref.management.joinToString("; "),
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = OpenAccessEmerald
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MasterDrugsGuidancePanel(
    isArabic: Boolean,
    drugs: List<MatchedClinicalDrugGuidance>
) {
    if (drugs.isEmpty()) return
    Column(
        modifier = Modifier.testTag("master_drugs_guidance_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.LocalPharmacy,
                contentDescription = null,
                tint = OpenAccessEmerald,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isArabic) {
                    "الأدوية الموصى بها والتعديلات الكلوية (Master Drug Vault)"
                } else {
                    "Recommended Drugs, IV Infusion & Renal Adjustments"
                },
                style = MaterialTheme.typography.labelLarge,
                color = OpenAccessEmerald,
                fontWeight = FontWeight.Bold
            )
        }
        drugs.forEach { drug ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (drug.isHighAlert) UrgentCrimson.copy(alpha = 0.35f) else OpenAccessEmerald.copy(alpha = 0.22f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic && drug.nameAr.isNotBlank()) "${drug.genericName} (${drug.nameAr})" else drug.genericName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (drug.isHighAlert) {
                            StatusPill(
                                text = if (isArabic) "عالي الخطورة" else "HIGH ALERT",
                                containerColor = UrgentCrimsonBg,
                                contentColor = UrgentCrimson
                            )
                        }
                    }
                    if (drug.drugClass.isNotBlank()) {
                        Text(
                            text = drug.drugClass,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(
                        text = (if (isArabic) "الجرعة: " else "Dose: ") + drug.standardDose,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = ClinicalMonoFamily,
                            textDirection = TextDirection.Content
                        )
                    )
                    Text(
                        text = (if (isArabic) "التسريب الوريدي: " else "IV Infusion: ") + drug.infusionDilution,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = HospitalIndigo
                    )
                    Text(
                        text = (if (isArabic) "التعديل الكلوي: " else "Renal (CrCl): ") + drug.patientSpecificRenalAdvice,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = PreprintAmber,
                        fontWeight = FontWeight.Medium
                    )
                    if (drug.dialysisNote.isNotBlank()) {
                        Text(
                            text = (if (isArabic) "الغسيل الكلوي: " else "Dialysis: ") + drug.dialysisNote,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (drug.referenceSource.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.Verified, contentDescription = null, tint = OpenAccessEmerald, modifier = Modifier.size(13.dp))
                            Text(
                                text = drug.referenceSource,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
