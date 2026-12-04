package com.example.ui.nursing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.pdf.ClinicalPdfExporter
import com.example.core.pdf.ClinicalPdfReportPayload
import com.example.core.pdf.ClinicalPdfSection
import com.example.data.local.NursingHandoverStore
import com.example.domain.nursing.SbarAcuityLevel
import com.example.domain.nursing.SbarPatientHandoverItem
import com.example.domain.nursing.formatToClinicalReport
import com.example.ui.theme.ClinicalMonoFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SbarHandoverTab(
    copy: NursingHubCopy,
    isArabic: Boolean,
    store: NursingHandoverStore
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val savedRecords by store.handovers.collectAsState()

    var editingId by rememberSaveable { mutableStateOf("") }
    var patientBed by rememberSaveable { mutableStateOf("") }
    var unitName by rememberSaveable { mutableStateOf("") }
    var acuityName by rememberSaveable { mutableStateOf(SbarAcuityLevel.ROUTINE.name) }
    var vitalsNote by rememberSaveable { mutableStateOf("") }
    var respiratoryNote by rememberSaveable { mutableStateOf("") }
    var ivFluidsNote by rememberSaveable { mutableStateOf("") }
    var medicationsNote by rememberSaveable { mutableStateOf("") }
    var pendingTasksNote by rememberSaveable { mutableStateOf("") }
    var situation by rememberSaveable { mutableStateOf("") }
    var background by rememberSaveable { mutableStateOf("") }
    var assessment by rememberSaveable { mutableStateOf("") }
    var recommendation by rememberSaveable { mutableStateOf("") }
    var outgoingNurse by rememberSaveable { mutableStateOf("") }
    var incomingNurse by rememberSaveable { mutableStateOf("") }
    var generatedReport by rememberSaveable { mutableStateOf("") }
    var statusMessage by rememberSaveable { mutableStateOf("") }
    var pendingPdfPayload by remember { mutableStateOf<ClinicalPdfReportPayload?>(null) }

    val pendingInsertedResults by com.example.ui.screens.ClinicalResultInsertionBridge.pendingResults.collectAsState()
    androidx.compose.runtime.LaunchedEffect(pendingInsertedResults) {
        if (pendingInsertedResults.isNotEmpty()) {
            val consumed = com.example.ui.screens.ClinicalResultInsertionBridge.consumeAll()
            if (consumed.isNotEmpty()) {
                val block = consumed.joinToString("\n") { "• $it" }
                assessment = if (assessment.isBlank()) block else "${assessment.trim()}\n$block"
                statusMessage = if (isArabic) "✓ تم إدراج نتائج الحاسبات/المقاييس تلقائياً في التقييم (A)" else "✓ Calculator/Scale results automatically inserted into Assessment (A)"
            }
        }
    }

    val selectedAcuity = SbarAcuityLevel.entries.firstOrNull { it.name == acuityName } ?: SbarAcuityLevel.ROUTINE

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val payload = pendingPdfPayload
        if (uri != null && payload != null) {
            val ok = ClinicalPdfExporter.exportToUri(context, uri, payload)
            statusMessage = if (ok) copy.pdfExportSuccessMessage else copy.pdfExportErrorMessage
        }
    }

    fun buildHandoverItem(): SbarPatientHandoverItem {
        val composedSituation = buildString {
            if (situation.isNotBlank()) appendLine(situation.trim())
            if (vitalsNote.isNotBlank()) appendLine("Vitals: ${vitalsNote.trim()}")
        }.trim()

        val composedAssessment = buildString {
            if (assessment.isNotBlank()) appendLine(assessment.trim())
            if (respiratoryNote.isNotBlank()) appendLine("Respiratory/Vent: ${respiratoryNote.trim()}")
            if (ivFluidsNote.isNotBlank()) appendLine("IV Fluids: ${ivFluidsNote.trim()}")
            if (medicationsNote.isNotBlank()) appendLine("Medications: ${medicationsNote.trim()}")
        }.trim()

        val composedRecommendation = buildString {
            if (recommendation.isNotBlank()) appendLine(recommendation.trim())
            if (pendingTasksNote.isNotBlank()) appendLine("Pending Tasks: ${pendingTasksNote.trim()}")
        }.trim()

        return SbarPatientHandoverItem(
            id = editingId,
            patientCodeOrBed = patientBed.trim(),
            unitName = unitName.trim(),
            acuityLevel = selectedAcuity,
            situation = composedSituation,
            background = background.trim(),
            assessment = composedAssessment,
            recommendation = composedRecommendation,
            outgoingNurseName = outgoingNurse.trim(),
            incomingNurseName = incomingNurse.trim()
        )
    }

    fun buildSbarPdfPayload(item: SbarPatientHandoverItem): ClinicalPdfReportPayload {
        val warning = if (item.acuityLevel == SbarAcuityLevel.CRITICAL) {
            "CRITICAL ACUITY HANDOVER / حالة حرجة عالية الخطورة — Immediate bedside verification required."
        } else null

        return ClinicalPdfReportPayload(
            documentTitleAr = "تقرير الاستلام والتسليم التمريضي السريري (SBAR)",
            documentTitleEn = "Official SBAR Clinical Shift Handover Report",
            categoryBadge = "SBAR CLINICAL HANDOVER",
            sections = listOf(
                ClinicalPdfSection(
                    sectionTitle = "Shift & Unit Identification / بيانات الوحدة والمناوبة",
                    lines = listOf(
                        "Case / Bed Code: ${item.patientCodeOrBed.ifBlank { "De-identified Bed" }}",
                        "Clinical Unit: ${item.unitName.ifBlank { "General / ICU" }}",
                        "Acuity Level: ${item.acuityLevel.labelEn} (${item.acuityLevel.labelAr})",
                        "Outgoing Clinician: ${item.outgoingNurseName.ifBlank { "N/A" }}",
                        "Incoming Clinician: ${item.incomingNurseName.ifBlank { "N/A" }}"
                    )
                ),
                ClinicalPdfSection(
                    sectionTitle = "S - Situation & Vital Signs / الوضع الحالي والعلامات الحيوية",
                    lines = item.situation.ifBlank { "-" }.lines()
                ),
                ClinicalPdfSection(
                    sectionTitle = "B - Clinical Background / الخلفية السريرية",
                    lines = item.background.ifBlank { "-" }.lines()
                ),
                ClinicalPdfSection(
                    sectionTitle = "A - Nursing & Respiratory Assessment / التقييم السريري والتنفسي",
                    lines = item.assessment.ifBlank { "-" }.lines()
                ),
                ClinicalPdfSection(
                    sectionTitle = "R - Recommendations & Pending Tasks / التوصيات والمهام المعلقة",
                    lines = item.recommendation.ifBlank { "-" }.lines()
                )
            ),
            warningBanner = warning
        )
    }

    val moveFocusDownOrNext = {
        if (!focusManager.moveFocus(FocusDirection.Down)) {
            focusManager.moveFocus(FocusDirection.Next)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .animateContentSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.animateContentSize(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = copy.sbarSectionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    SbarField(
                        value = patientBed,
                        onValueChange = { patientBed = it },
                        label = copy.patientBedLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_patient_bed"
                    )
                    SbarField(
                        value = unitName,
                        onValueChange = { unitName = it },
                        label = copy.unitLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_unit"
                    )

                    Text(
                        text = copy.acuityLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SbarAcuityLevel.entries.forEach { level ->
                            FilterChip(
                                selected = selectedAcuity == level,
                                onClick = { acuityName = level.name },
                                label = { Text(if (isArabic) level.labelAr else level.labelEn) }
                            )
                        }
                    }

                    SbarField(
                        value = situation,
                        onValueChange = { situation = it },
                        label = copy.situationLabel,
                        minLines = 2,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_situation"
                    )
                    SbarField(
                        value = vitalsNote,
                        onValueChange = { vitalsNote = it },
                        label = copy.vitalsLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_vitals"
                    )
                    SbarField(
                        value = background,
                        onValueChange = { background = it },
                        label = copy.backgroundLabel,
                        minLines = 2,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_background"
                    )
                    SbarField(
                        value = respiratoryNote,
                        onValueChange = { respiratoryNote = it },
                        label = copy.respiratoryLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_respiratory"
                    )
                    SbarField(
                        value = ivFluidsNote,
                        onValueChange = { ivFluidsNote = it },
                        label = copy.ivFluidsLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_iv_fluids"
                    )
                    SbarField(
                        value = medicationsNote,
                        onValueChange = { medicationsNote = it },
                        label = copy.medicationsLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_meds"
                    )
                    SbarField(
                        value = assessment,
                        onValueChange = { assessment = it },
                        label = copy.assessmentLabel,
                        minLines = 2,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_assessment"
                    )
                    SbarField(
                        value = recommendation,
                        onValueChange = { recommendation = it },
                        label = copy.recommendationLabel,
                        minLines = 2,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_recommendation"
                    )
                    SbarField(
                        value = pendingTasksNote,
                        onValueChange = { pendingTasksNote = it },
                        label = copy.pendingTasksLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_pending_tasks"
                    )
                    SbarField(
                        value = outgoingNurse,
                        onValueChange = { outgoingNurse = it },
                        label = copy.outgoingNurseLabel,
                        imeAction = ImeAction.Next,
                        onNext = moveFocusDownOrNext,
                        testTag = "sbar_outgoing_nurse"
                    )
                    SbarField(
                        value = incomingNurse,
                        onValueChange = { incomingNurse = it },
                        label = copy.incomingNurseLabel,
                        imeAction = ImeAction.Done,
                        onNext = {},
                        onDone = { focusManager.clearFocus() },
                        testTag = "sbar_incoming_nurse"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                val report = buildHandoverItem().formatToClinicalReport()
                                generatedReport = report
                                clipboard.setText(AnnotatedString(report))
                                statusMessage = copy.copiedToastMessage
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sbar_generate_copy_btn")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(copy.generateCopyButton, maxLines = 2)
                        }
                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                val saved = store.upsert(buildHandoverItem())
                                editingId = saved.id
                                generatedReport = saved.formatToClinicalReport()
                                statusMessage = copy.savedToastMessage
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sbar_save_btn")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(copy.saveShiftButton, maxLines = 2)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            val item = buildHandoverItem()
                            generatedReport = item.formatToClinicalReport()
                            pendingPdfPayload = buildSbarPdfPayload(item)
                            val fileName = ClinicalPdfExporter.buildSuggestedFileName(
                                prefix = "AlAnhar_SBAR_Report",
                                identifier = item.patientCodeOrBed
                            )
                            createPdfLauncher.launch(fileName)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sbar_export_pdf_btn")
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(copy.exportSbarPdfButton, fontWeight = FontWeight.Bold)
                    }

                    TextButton(
                        onClick = {
                            editingId = ""
                            patientBed = ""
                            unitName = ""
                            acuityName = SbarAcuityLevel.ROUTINE.name
                            vitalsNote = ""
                            respiratoryNote = ""
                            ivFluidsNote = ""
                            medicationsNote = ""
                            pendingTasksNote = ""
                            situation = ""
                            background = ""
                            assessment = ""
                            recommendation = ""
                            outgoingNurse = ""
                            incomingNurse = ""
                            generatedReport = ""
                            statusMessage = ""
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(copy.clearFormButton)
                    }

                    if (statusMessage.isNotBlank()) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("sbar_status_message")
                        )
                    }
                }
            }

            if (generatedReport.isNotBlank()) {
                Card(
                    modifier = Modifier.animateContentSize(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = copy.reportPreviewTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = generatedReport,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = ClinicalMonoFamily,
                                textDirection = TextDirection.Content
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            softWrap = true
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.animateContentSize(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${copy.savedRecordsTitle} (${savedRecords.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (savedRecords.isEmpty()) {
                        Text(
                            text = copy.noSavedRecords,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                        savedRecords.forEach { rec ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${rec.patientCodeOrBed.ifBlank { "Case" }} • ${if (isArabic) rec.acuityLevel.labelAr else rec.acuityLevel.labelEn}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { store.delete(rec.id) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = copy.deleteButton,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    Text(
                                        text = dateFmt.format(Date(rec.updatedAtMillis)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (rec.situation.isNotBlank()) {
                                        Text(
                                            text = rec.situation,
                                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                            softWrap = true
                                        )
                                    }
                                    HorizontalDivider()
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            onClick = {
                                                editingId = rec.id
                                                patientBed = rec.patientCodeOrBed
                                                unitName = rec.unitName
                                                acuityName = rec.acuityLevel.name
                                                situation = rec.situation
                                                background = rec.background
                                                assessment = rec.assessment
                                                recommendation = rec.recommendation
                                                outgoingNurse = rec.outgoingNurseName
                                                incomingNurse = rec.incomingNurseName
                                                vitalsNote = ""
                                                respiratoryNote = ""
                                                ivFluidsNote = ""
                                                medicationsNote = ""
                                                pendingTasksNote = ""
                                                generatedReport = rec.formatToClinicalReport()
                                            }
                                        ) {
                                            Text(copy.loadButton)
                                        }
                                        TextButton(
                                            onClick = {
                                                val report = rec.formatToClinicalReport()
                                                generatedReport = report
                                                clipboard.setText(AnnotatedString(report))
                                                statusMessage = copy.copiedToastMessage
                                            }
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(copy.generateCopyButton)
                                        }
                                        TextButton(
                                            onClick = {
                                                pendingPdfPayload = buildSbarPdfPayload(rec)
                                                val fileName = ClinicalPdfExporter.buildSuggestedFileName(
                                                    prefix = "AlAnhar_SBAR_Report",
                                                    identifier = rec.patientCodeOrBed
                                                )
                                                createPdfLauncher.launch(fileName)
                                            }
                                        ) {
                                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(copy.exportSbarPdfButton)
                                        }
                                        if (rec.acknowledgedAtMillis == null) {
                                            TextButton(
                                                onClick = {
                                                    store.acknowledge(
                                                        id = rec.id,
                                                        incomingNurseName = incomingNurse.ifBlank { "Incoming RN/RT" }
                                                    )
                                                }
                                            ) {
                                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(copy.acknowledgeButton)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SbarField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    minLines: Int = 1,
    imeAction: ImeAction,
    onNext: () -> Unit,
    onDone: () -> Unit = {},
    testTag: String
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        minLines = minLines,
        singleLine = minLines == 1,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onNext() },
            onDone = { onDone() }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusEvent { state ->
                if (state.isFocused) {
                    scope.launch { bringIntoViewRequester.bringIntoView() }
                }
            }
            .testTag(testTag)
    )
}
