package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.data.repository.InlineAiActionMode
import com.example.data.repository.InlineAiResponse
import com.example.data.repository.InlineAiTarget
import com.example.data.repository.RespiratoryVaultRepository
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.CalculatorInputType
import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.calculators.UnitSystem
import com.example.domain.nursing.NursingCarePlan
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

@Composable
fun InlineAiExplainButton(
    onClick: () -> Unit,
    isArabic: Boolean,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = refStrings.askAiAssistantButtonLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GenerateArabicNursingPlanButton(
    onClick: () -> Unit,
    isArabic: Boolean,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Icon(
            imageVector = Icons.Filled.MedicalServices,
            contentDescription = null,
            tint = OpenAccessEmerald,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = refStrings.generateArabicNursingPlanLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = OpenAccessEmerald,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InlineAiAssistantBottomSheet(
    target: InlineAiTarget,
    selectedMode: InlineAiActionMode,
    isLoading: Boolean,
    response: InlineAiResponse?,
    isArabic: Boolean,
    onSelectMode: (InlineAiActionMode) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    val clipboard = LocalClipboardManager.current
    var copied by remember(response?.mainText) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("inline_ai_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = refStrings.aiSheetTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("inline_ai_close_btn")
                ) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${target.sourceLabel} • ${target.categoryBadge}",
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val modes = buildList {
                    add(InlineAiActionMode.SIMPLIFY to refStrings.aiActionSimplifyLabel)
                    add(InlineAiActionMode.KEY_TAKEAWAYS to refStrings.aiActionTakeawaysLabel)
                    if (target.isResearchStudy) {
                        add(InlineAiActionMode.ARABIC_NURSING_PLAN to refStrings.generateArabicNursingPlanLabel)
                    }
                    add(InlineAiActionMode.CRITICAL_WARNINGS to refStrings.aiActionWarningsLabel)
                }
                modes.forEach { (mode, label) ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                                maxLines = 2
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("inline_ai_mode_${mode.name}")
                    )
                }
            }

            if (isLoading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = refStrings.aiSynthesizingLabel,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (response != null && !isLoading) {
                response.let { res ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("inline_ai_response_container")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = res.providerDetail,
                                containerColor = if (res.isOfflineEngine) PreprintAmberBg else OpenAccessEmeraldBg,
                                contentColor = if (res.isOfflineEngine) PreprintAmber else OpenAccessEmerald,
                                icon = Icons.Filled.Verified
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(res.mainText))
                                    copied = true
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("inline_ai_copy_btn")
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (copied) {
                                        if (isArabic) "تم النسخ" else "Copied"
                                    } else {
                                        if (isArabic) "نسخ" else "Copy"
                                    }
                                )
                            }
                        }

                        if (res.nursingPlan != null) {
                            val nPlan = res.nursingPlan
                            NursingPlanSectionCard(
                                header = refStrings.nursingAssessmentSectionHeader,
                                items = nPlan.assessmentItems,
                                containerColor = HospitalIndigoBg,
                                headerColor = HospitalIndigo,
                                bulletPrefix = "• "
                            )
                            NursingPlanSectionCard(
                                header = refStrings.nursingInterventionsSectionHeader,
                                items = nPlan.interventionItems,
                                containerColor = OpenAccessEmeraldBg,
                                headerColor = OpenAccessEmerald,
                                bulletPrefix = "• "
                            )
                            NursingPlanSectionCard(
                                header = refStrings.nursingRedFlagsSectionHeader,
                                items = nPlan.redFlagItems,
                                containerColor = UrgentCrimsonBg,
                                headerColor = UrgentCrimson,
                                bulletPrefix = "⚠ "
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = res.mainText,
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NursingPlanSectionCard(
    header: String,
    items: List<String>,
    containerColor: androidx.compose.ui.graphics.Color,
    headerColor: androidx.compose.ui.graphics.Color,
    bulletPrefix: String
) {
    if (items.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = header,
                style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = headerColor
            )
            items.forEach { item ->
                Text(
                    text = "$bulletPrefix$item",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverNursingPlanCard(
    plan: NursingCarePlan,
    isArabic: Boolean,
    onExplainWithAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    var expanded by rememberSaveable(plan.id) { mutableStateOf(true) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .testTag("discover_ncp_card_${plan.id}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = refStrings.formatCitationWithRange(
                        bookTitle = "Brunner & Suddarth's Nursing (15th Ed)",
                        pageRange = plan.page,
                        fallbackPage = 0
                    ),
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald,
                    icon = Icons.Filled.Verified
                )
                StatusPill(
                    text = "NANDA 5-Step",
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) plan.diseaseAr else "${plan.diseaseEn} (${plan.diseaseAr})",
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    if (isArabic && plan.diseaseEn.isNotBlank()) {
                        Text(
                            text = plan.diseaseEn,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                NursingStepBlock(if (isArabic) "1. التقييم (Assessment)" else "1. Assessment", plan.assessment)
                NursingStepBlock(if (isArabic) "2. التشخيص التمريضي (Diagnosis)" else "2. NANDA Diagnosis", plan.diagnosis)
                NursingStepBlock(if (isArabic) "3. التخطيط والأهداف (Planning)" else "3. Planning", plan.planning)
                NursingStepBlock(if (isArabic) "4. التدخلات التمريضية (Interventions)" else "4. Interventions", plan.interventions)
                NursingStepBlock(if (isArabic) "5. التقويم والنتائج (Evaluation)" else "5. Evaluation", plan.evaluation)
                if (plan.redFlags.isNotEmpty()) {
                    NursingPlanSectionCard(
                        header = refStrings.nursingRedFlagsSectionHeader,
                        items = plan.redFlags,
                        containerColor = UrgentCrimsonBg,
                        headerColor = UrgentCrimson,
                        bulletPrefix = "⚠ "
                    )
                }
            }

            InlineAiExplainButton(
                onClick = onExplainWithAi,
                isArabic = isArabic,
                testTag = "inline_ai_explain_btn_${plan.id}",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun NursingStepBlock(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        items.forEach { bullet ->
            Text(
                text = "• $bullet",
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverCalculatorCard(
    item: UnifiedCalculatorItem,
    isArabic: Boolean,
    onExplainWithAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val def = item.definition
    val refStrings = remember(isArabic) { ReferenceClinicalStringsProvider.get(isArabic) }
    val focusManager = LocalFocusManager.current
    var expanded by rememberSaveable(def.id) { mutableStateOf(false) }
    val inputsMap = remember(def.id) {
        mutableStateMapOf<String, String>().apply {
            def.inputs.forEach { spec ->
                if (spec.defaultValue.isNotBlank()) put(spec.id, spec.defaultValue)
            }
        }
    }
    var evalResult by remember(def.id) { mutableStateOf<CalculatorEvaluation?>(null) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .testTag("discover_calc_card_${def.id}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = def.abbreviation,
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo,
                    icon = Icons.Filled.Calculate
                )
                item.respiratoryCategory?.let { cat ->
                    StatusPill(
                        text = if (isArabic) cat.shortChipAr else cat.shortChipEn,
                        containerColor = OpenAccessEmeraldBg,
                        contentColor = OpenAccessEmerald
                    )
                }
                if (item.outputUnit.isNotBlank()) {
                    StatusPill(
                        text = "${refStrings.unitLabelPrefix} ${item.outputUnit}",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) def.nameAr else def.nameEn,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) def.formulaAr else def.formulaEn,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ClinicalMonoFamily,
                            textDirection = TextDirection.Content
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            val normalText = if (isArabic) item.normalRangeAr else item.normalRangeEn
            if (normalText.isNotBlank()) {
                Text(
                    text = "${refStrings.normalRangePrefix} $normalText",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val importance = if (isArabic) item.clinicalImportanceAr else item.clinicalImportanceEn
                if (importance.isNotBlank()) {
                    Text(
                        text = importance,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                def.inputs.forEachIndexed { idx, spec ->
                    val isLast = idx == def.inputs.lastIndex
                    if (spec.type == CalculatorInputType.DECIMAL || spec.type == CalculatorInputType.INTEGER) {
                        val unitStr = spec.unitSpec?.unitFor(UnitSystem.CONVENTIONAL).orEmpty()
                        OutlinedTextField(
                            value = inputsMap[spec.id].orEmpty(),
                            onValueChange = { inputsMap[spec.id] = it },
                            label = {
                                val lbl = if (isArabic) spec.labelAr else spec.labelEn
                                Text(if (unitStr.isNotBlank()) "$lbl ($unitStr)" else lbl, maxLines = 1)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            keyboardOptions = noExtractKeyboardOptions(
                                keyboardType = if (spec.type == CalculatorInputType.INTEGER) KeyboardType.Number else KeyboardType.Decimal,
                                imeAction = if (isLast) ImeAction.Done else ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    evalResult = RespiratoryVaultRepository.evaluateAny(def.id, inputsMap.toMap(), UnitSystem.CONVENTIONAL)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_calc_input_${def.id}_${spec.id}")
                        )
                    } else if (spec.type == CalculatorInputType.CHOICE && spec.choices.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            spec.choices.forEach { choice ->
                                FilterChip(
                                    selected = inputsMap[spec.id] == choice.value,
                                    onClick = { inputsMap[spec.id] = choice.value },
                                    label = { Text(if (isArabic) choice.labelAr else choice.labelEn, maxLines = 1) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        evalResult = RespiratoryVaultRepository.evaluateAny(def.id, inputsMap.toMap(), UnitSystem.CONVENTIONAL)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("discover_calc_run_${def.id}")
                ) {
                    Text(refStrings.calculateButtonShort)
                }

                when (val res = evalResult) {
                    is CalculatorEvaluation.Success -> {
                        Surface(
                            color = OpenAccessEmeraldBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${res.result.primaryValueFormatted} ${res.result.primaryUnit}".trim(),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = ClinicalMonoFamily,
                                        textDirection = TextDirection.Content
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = OpenAccessEmerald
                                )
                                Text(
                                    text = if (isArabic) res.result.interpretationAr else res.result.interpretationEn,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    is CalculatorEvaluation.ValidationError -> {
                        Text(
                            text = if (isArabic) res.messageAr else res.messageEn,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = UrgentCrimson
                        )
                    }
                    null -> Unit
                }
            }

            InlineAiExplainButton(
                onClick = onExplainWithAi,
                isArabic = isArabic,
                testTag = "inline_ai_explain_btn_${def.id}",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
