package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.CalculatorCriterion
import com.example.domain.clinical.model.ClinicalCalculatorModel
import com.example.domain.clinical.model.ClinicalDecisionTree
import com.example.domain.clinical.model.CurrentCapsule
import com.example.domain.clinical.model.DecisionNode
import com.example.domain.clinical.model.MandellCapsule
import com.example.domain.clinical.model.sumOf

/*
 * EXTENDED CLINICAL VAULTS — shared, offline-first Compose components.
 *
 * Everything here is pure Compose (no new Gradle dependency) and callable from Discover, Guidelines,
 * the Calculators route and the Clinical Intelligence screen. All bilingual text uses
 * [TextDirection.Content] so an Arabic-only vault never breaks an English layout (and vice versa).
 */

/** Colour tokens kept local so the component does not depend on screen-specific palettes. */
private val MandellContainer = Color(0xFFE8F1FB)
private val MandellAccent = Color(0xFF1B4F8A)
private val CurrentContainer = Color(0xFFEAF6EA)
private val CurrentAccent = Color(0xFF1E6B33)
private val TreeContainer = Color(0xFFFDF3E7)
private val TreeAccent = Color(0xFF8A4B12)

/**
 * Renders the two curated decks for one disease card, side by side conceptually but stacked
 * vertically so RTL/LTR both read naturally:
 *  - "خلاصة التشخيص السريع - CMDT"  (CURRENT Medical Diagnosis & Treatment)
 *  - "بروتوكول الصادات الحيوية - Mandell" (Mandell ID)
 */
@Composable
fun ExtendedVaultCapsuleSections(
    mandellCapsules: List<MandellCapsule>,
    currentCapsules: List<CurrentCapsule>,
    isArabic: Boolean,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hasAny = mandellCapsules.isNotEmpty() || currentCapsules.isNotEmpty()
    if (!hasAny && !isLoading) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("extended_vault_sections"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isLoading && !hasAny) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .testTag("extended_vault_loading"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                    text = if (isArabic) "جارٍ تحميل الكبسولات السريرية من المخزن المحلي..." else "Loading clinical capsules from the offline vault...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        currentCapsules.forEach { capsule ->
            CurrentCapsuleCard(capsule = capsule, isArabic = isArabic)
        }
        mandellCapsules.forEach { capsule ->
            MandellCapsuleCard(capsule = capsule, isArabic = isArabic)
        }
    }
}

@Composable
fun CurrentCapsuleCard(
    capsule: CurrentCapsule,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("cmdt_capsule_${capsule.syndromeId}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CurrentAccent.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = CurrentContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Science,
                    contentDescription = null,
                    tint = CurrentAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isArabic) "خلاصة التشخيص السريع - CMDT" else "Quick Diagnosis Essentials — CMDT",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = CurrentAccent
                )
                Text(
                    text = "• ${capsule.chapter}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CurrentAccent.copy(alpha = 0.8f)
                )
            }
            Text(
                text = capsule.title(isArabic),
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (capsule.essentialsOfDiagnosis.isNotEmpty()) {
                BulletBlock(
                    header = if (isArabic) "لوازم التشخيص" else "Essentials of diagnosis",
                    items = capsule.essentialsOfDiagnosis,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (capsule.firstLineTherapy.isNotEmpty()) {
                BulletBlock(
                    header = if (isArabic) "العلاج الأولي" else "First-line therapy",
                    items = capsule.firstLineTherapy,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (capsule.clinicalPearl.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CurrentAccent.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = (if (isArabic) "💡 لؤلؤة سريرية: " else "💡 Clinical pearl: ") + capsule.clinicalPearl,
                        modifier = Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = CurrentAccent
                    )
                }
            }
        }
    }
}

@Composable
fun MandellCapsuleCard(
    capsule: MandellCapsule,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("mandell_capsule_${capsule.syndromeId}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MandellAccent.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MandellContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Medication,
                    contentDescription = null,
                    tint = MandellAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isArabic) "بروتوكول الصادات الحيوية - Mandell" else "Antimicrobial Protocol — Mandell",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MandellAccent
                )
                Text(
                    text = "• ${capsule.chapter}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MandellAccent.copy(alpha = 0.8f)
                )
            }
            Text(
                text = capsule.title(isArabic),
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (capsule.diagnosticCriteria.isNotBlank()) {
                Text(
                    text = capsule.diagnosticCriteria,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (capsule.empiricAntimicrobialRegimen.isNotEmpty()) {
                BulletBlock(
                    header = if (isArabic) "النظام المضادي التجريبي" else "Empiric antimicrobial regimen",
                    items = capsule.empiricAntimicrobialRegimen,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (capsule.treatmentDuration.isNotBlank()) {
                Text(
                    text = (if (isArabic) "⏱ مدة العلاج: " else "⏱ Duration: ") + capsule.treatmentDuration,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MandellAccent
                )
            }
            if (capsule.antimicrobialStewardshipAlert.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MandellAccent.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = (if (isArabic) "⚠️ ترشيد المضادات: " else "⚠️ Stewardship: ") + capsule.antimicrobialStewardshipAlert,
                        modifier = Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = MandellAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun BulletBlock(
    header: String,
    items: List<String>,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = header,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color.copy(alpha = 0.75f)
        )
        items.forEach { item ->
            Text(
                text = "• $item",
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = color
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Calculator panel (CURB-65 / Wells DVT / CrCl) driven by the vault definition
// ---------------------------------------------------------------------------------------------

/**
 * Interactive renderer for a vault calculator.
 *
 *  - Criteria scores (CURB-65, Wells DVT): checkboxes → live total → the vault's risk band,
 *    disposition and linked action are shown immediately.
 *  - Formula calculators (Cockcroft-Gault): numeric inputs → computed value via [formulaEvaluator]
 *    (the existing ClinicalDosageEngine), plus the vault `linkedAction` (renal dose adjustment).
 */
@Composable
fun VaultCalculatorPanel(
    calculator: ClinicalCalculatorModel,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    formulaEvaluator: ((Map<String, String>) -> String?)? = null
) {
    val selected = remember(calculator.calcId) { mutableStateListOf<Int>() }
    var values by remember(calculator.calcId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formulaResult by remember(calculator.calcId) { mutableStateOf<String?>(null) }

    val score = remember(selected.toList(), calculator.calcId) { calculator.sumOf(selected.toSet()) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_calculator_${calculator.calcId}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Calculate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = calculator.title(isArabic),
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = calculator.calcId,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            textDirection = TextDirection.Content
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                calculator.isCriteriaScore -> {
                    calculator.criteria.forEachIndexed { index, criterion ->
                        CriterionRow(
                            criterion = criterion,
                            index = index,
                            isArabic = isArabic,
                            checked = index in selected,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    if (index !in selected) selected.add(index)
                                } else {
                                    selected.remove(index)
                                }
                            }
                        )
                    }

                    HorizontalDivider()

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_calculator_result_${calculator.calcId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = (if (isArabic) "النتيجة: " else "Score: ") +
                                    "$score" + if (calculator.maximumScore > 0) " / ${calculator.maximumScore}" else "",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    textDirection = TextDirection.Content
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            val band = calculator.interpretationText(score, isArabic)
                            if (band.isNotBlank()) {
                                Text(
                                    text = band,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (calculator.linkedAction.isNotBlank()) {
                                Text(
                                    text = calculator.linkedAction,
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (selected.isNotEmpty()) {
                        TextButton(onClick = { selected.clear() }) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isArabic) "إعادة التعيين" else "Reset")
                        }
                    }
                }

                calculator.isFormulaCalculator -> {
                    if (calculator.formula.isNotBlank()) {
                        Text(
                            text = calculator.formula,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                textDirection = TextDirection.Content
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    calculator.inputs.forEach { input ->
                        if (input.isSelect) {
                            Text(
                                text = input.label(isArabic),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val options = listOf("M" to (if (isArabic) "ذكر" else "Male"), "F" to (if (isArabic) "أنثى" else "Female"))
                                options.forEach { (key, label) ->
                                    val active = values[input.field] == key
                                    OutlinedButton(
                                        onClick = { values = values + (input.field to key) },
                                        border = BorderStroke(
                                            1.dp,
                                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.testTag("vault_calc_${calculator.calcId}_${input.field}_$key")
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = values[input.field].orEmpty(),
                                onValueChange = { raw ->
                                    values = values + (input.field to raw)
                                    formulaResult = null
                                },
                                label = { Text(input.label(isArabic)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (input.isDecimal) KeyboardType.Decimal else KeyboardType.Number
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vault_calc_${calculator.calcId}_${input.field}")
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { formulaResult = formulaEvaluator?.invoke(values) },
                        modifier = Modifier.testTag("vault_calc_compute_${calculator.calcId}")
                    ) {
                        Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isArabic) "حساب" else "Compute")
                    }
                    formulaResult?.let { result ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_calculator_result_${calculator.calcId}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = result,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        textDirection = TextDirection.Content
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (calculator.linkedAction.isNotBlank()) {
                                    Text(
                                        text = calculator.linkedAction,
                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        text = if (isArabic) "تعريف الحاسبة غير مكتمل في المخزن المحلي." else "Calculator definition is incomplete in the offline vault.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CriterionRow(
    criterion: CalculatorCriterion,
    index: Int,
    isArabic: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_criterion_${index}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = criterion.label(isArabic, index),
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
            modifier = Modifier.padding(end = 4.dp)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Decision tree stepper
// ---------------------------------------------------------------------------------------------

/**
 * Step-by-step emergency algorithm walker. Selecting an option advances to the target node until a
 * terminal node is reached, at which point the vault's action text is highlighted.
 */
    @OptIn(ExperimentalLayoutApi::class)
@Composable
fun DecisionTreeStepper(
    tree: ClinicalDecisionTree,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    onFinished: ((DecisionNode) -> Unit)? = null
) {
    val path = remember(tree.treeId) { mutableStateListOf<String>() }
    var current by remember(tree.treeId) { mutableStateOf(tree.startNode()) }
    val steps = remember(tree.treeId) { mutableStateListOf<String>() }

    LaunchedEffect(tree.treeId) {
        current = tree.startNode()
        path.clear()
        steps.clear()
        current?.let { steps.add(it.id) }
    }

    val node = current ?: return
    val stepIndex = steps.size
    val totalQuestions = tree.questionCount.coerceAtLeast(1)

    // Fire the completion callback once per terminal node (never on every recomposition).
    LaunchedEffect(node.id) {
        if (node.isTerminal) onFinished?.invoke(node)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("decision_tree_${tree.treeId}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, TreeAccent.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = TreeContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountTree,
                    contentDescription = null,
                    tint = TreeAccent,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tree.title(isArabic),
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = TreeAccent
                    )
                    Text(
                        text = if (isArabic) {
                            "الخطوة ${stepIndex.coerceAtMost(totalQuestions)} من $totalQuestions"
                        } else {
                            "Step ${stepIndex.coerceAtMost(totalQuestions)} of $totalQuestions"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TreeAccent.copy(alpha = 0.8f)
                    )
                }
                if (steps.size > 1) {
                    TextButton(
                        onClick = {
                            steps.clear()
                            path.clear()
                            current = tree.startNode()
                            current?.let { steps.add(it.id) }
                        },
                        modifier = Modifier.testTag("decision_tree_restart")
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(if (isArabic) "البداية" else "Restart", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            HorizontalDivider(color = TreeAccent.copy(alpha = 0.2f))

            if (node.isTerminal) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TreeAccent.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("decision_tree_terminal")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = TreeAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isArabic) "التشخيص الإسعافي والتدبير" else "Emergency diagnosis & action",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = TreeAccent
                            )
                        }
                        Text(
                            text = node.action(isArabic),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                Text(
                    text = node.question,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    node.options.forEachIndexed { index, option ->
                        OutlinedButton(
                            onClick = {
                                val next = tree.advance(node, index) ?: return@OutlinedButton
                                path.add(node.id)
                                steps.add(next.id)
                                current = next
                            },
                            border = BorderStroke(
                                1.dp,
                                if (option.isAffirmative) TreeAccent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.testTag("decision_tree_option_$index")
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content)
                            )
                        }
                    }
                }
            }

            // Breadcrumb of the decision path, so the clinician can see how the conclusion was reached.
            if (steps.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isArabic) "مسار القرار" else "Decision path",
                        style = MaterialTheme.typography.labelSmall,
                        color = TreeAccent.copy(alpha = 0.75f)
                    )
                    Text(
                        text = steps.joinToString(" → "),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            textDirection = TextDirection.Content
                        ),
                        color = TreeAccent
                    )
                }
            }
        }
    }
}

/** Small inline card used on Discover to surface the emergency algorithm entry point. */
@Composable
fun DecisionTreeShortcutCard(
    tree: ClinicalDecisionTree,
    isArabic: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("decision_tree_shortcut"),
        border = BorderStroke(1.dp, TreeAccent.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountTree,
                    contentDescription = null,
                    tint = TreeAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = tree.title(isArabic),
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onToggle, modifier = Modifier.testTag("decision_tree_shortcut_toggle")) {
                    Text(if (expanded) (if (isArabic) "إغلاق" else "Close") else (if (isArabic) "ابدأ" else "Start"))
                }
            }
            AnimatedVisibility(visible = expanded) {
                DecisionTreeStepper(tree = tree, isArabic = isArabic)
            }
        }
    }
}
