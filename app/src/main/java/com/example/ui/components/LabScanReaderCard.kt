package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.labs.LabField
import com.example.domain.labs.LabPanel
import com.example.domain.labs.LabProposal
import com.example.domain.labs.LabScanBinding
import com.example.domain.labs.LabScanConfidence
import com.example.domain.labs.LabScanNoteKind
import com.example.domain.labs.LabScanRejectionReason
import com.example.domain.labs.LabScanResult
import com.example.domain.model.ClinicalCaseInput
import com.example.ui.labs.LabScanController
import com.example.ui.labs.LabScanPhase
import com.example.ui.labs.OcrFailureKind
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson

/**
 * PR-004 — "قارئ الفحوصات": the camera button and the review table it feeds.
 *
 * Three deliberate decisions are visible in this screen:
 *
 * 1. **The camera never writes.** A scan produces *proposals*; every row has a checkbox, and the Apply
 *    button says how many rows will be written. A mis-read digit becomes a ticked row the clinician
 *    can see, not a silent value in a clinical case.
 * 2. **Conflicts are shown, not resolved.** A field that already holds a value is unticked by default
 *    and the row prints the current value beside the scanned one.
 * 3. **The photograph is temporary.** It is recognised on the device and deleted when the review is
 *    applied or dismissed; the case is meant to hold numbers, not pictures of a patient's report.
 */
@Composable
fun LabScanReaderCard(
    controller: LabScanController,
    caseInput: ClinicalCaseInput,
    isArabic: Boolean,
    onApply: (LabScanResult, Set<LabField>) -> Unit,
    onViewPhoto: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    var pasteOpen by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("lab_scan_card"),
        colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.FactCheck, contentDescription = null, tint = HospitalIndigo)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "قارئ الفحوصات بالكاميرا" else "Camera lab reader",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HospitalIndigo
                    )
                    Text(
                        text = if (isArabic) {
                            "التقط صورة تقرير المختبر، وتُقرأ القيم على الجهاز دون رفع الصورة. لا شيء يُكتب في الحالة قبل مراجعتك."
                        } else {
                            "Photograph the laboratory report; values are read on the device and nothing is uploaded. Nothing is written into the case before you review it."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = HospitalIndigo
                    )
                }
            }

            when (val phase = controller.phase) {
                LabScanPhase.Idle -> IdleActions(
                    isArabic = isArabic,
                    pasteOpen = pasteOpen,
                    pasteText = pasteText,
                    onPasteTextChange = { pasteText = it },
                    onTogglePaste = { pasteOpen = !pasteOpen },
                    onReadPasted = {
                        controller.readPastedText(pasteText)
                        pasteText = ""
                        pasteOpen = false
                    },
                    onCamera = { controller.openCamera() },
                    onGallery = { controller.openGallery() }
                )

                LabScanPhase.Working -> Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = if (isArabic) "جارٍ قراءة الصورة على الجهاز..." else "Reading the image on the device...",
                        style = MaterialTheme.typography.bodySmall,
                        color = HospitalIndigo
                    )
                }

                is LabScanPhase.Failed -> FailurePanel(
                    kind = phase.kind,
                    isArabic = isArabic,
                    onRetry = { controller.dismiss() }
                )

                is LabScanPhase.Review -> ReviewPanel(
                    phase = phase,
                    caseInput = caseInput,
                    selected = controller.selected,
                    isArabic = isArabic,
                    onToggle = { controller.toggle(it) },
                    onSelectAll = { controller.selectAll() },
                    onClearSelection = { controller.clearSelection() },
                    onApply = {
                        onApply(phase.result, controller.selected)
                        controller.finish()
                    },
                    onDismiss = { controller.dismiss() },
                    onViewPhoto = { phase.photoUri?.let(onViewPhoto) }
                )
            }
        }
    }
}

@Composable
private fun IdleActions(
    isArabic: Boolean,
    pasteOpen: Boolean,
    pasteText: String,
    onPasteTextChange: (String) -> Unit,
    onTogglePaste: () -> Unit,
    onReadPasted: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onCamera,
                modifier = Modifier
                    .weight(1f)
                    .testTag("lab_scan_camera_btn")
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "التقط التقرير" else "Scan report")
            }
            OutlinedButton(onClick = onGallery, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "من المعرض" else "From gallery")
            }
        }
        TextButton(onClick = onTogglePaste, modifier = Modifier.testTag("lab_scan_paste_btn")) {
            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (isArabic) "لصق نص التحليل (من نظام المختبر أو من نسخ نص الصورة)"
                else "Paste lab text (LIS export or text copied from a photo)"
            )
        }
        if (pasteOpen) {
            OutlinedTextField(
                value = pasteText,
                onValueChange = onPasteTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lab_scan_paste_field"),
                textStyle = MaterialTheme.typography.bodySmall,
                maxLines = 8,
                label = {
                    Text(if (isArabic) "نص التقرير" else "Report text")
                }
            )
            Button(onClick = onReadPasted, enabled = pasteText.isNotBlank()) {
                Text(if (isArabic) "اقرأ النص" else "Read text")
            }
        }
        Text(
            text = if (isArabic) {
                "القراءة على الجهاز لاتينية الحروف: أسماء التحاليل والأرقام في تقارير المختبر. النص العربي الكامل غير مدعوم بعد."
            } else {
                "Recognition is on-device and Latin-script: analyte names and numbers, which is how analysers print them. Full Arabic narrative text is not supported yet."
            },
            style = MaterialTheme.typography.labelSmall,
            color = HospitalIndigo
        )
    }
}

@Composable
private fun FailurePanel(kind: OcrFailureKind, isArabic: Boolean, onRetry: () -> Unit) {
    val message = when (kind) {
        OcrFailureKind.MODEL_NOT_READY -> if (isArabic) {
            "محرك القراءة يُنزّل نموذجه أول مرة من خدمات Google Play. اتصل بالإنترنت مرة واحدة ثم أعد التصوير."
        } else {
            "The reader's model downloads on first use through Google Play Services. Connect once, then scan again."
        }
        OcrFailureKind.NO_TEXT_FOUND -> if (isArabic) {
            "لم تُقرأ قيم من الصورة أو النص. صوّر التقرير كاملاً في إضاءة جيدة وبمسافة قريبة، أو ألصق النص."
        } else {
            "No values were read. Photograph the whole report, close up and well lit, or paste the text."
        }
        OcrFailureKind.UNREADABLE_IMAGE -> if (isArabic) {
            "تعذّر فتح الصورة. أعد التصوير."
        } else {
            "The image could not be opened. Take the photo again."
        }
        OcrFailureKind.ENGINE_ERROR -> if (isArabic) {
            "تعذّرت القراءة على الجهاز. أعد المحاولة أو ألصق النص."
        } else {
            "On-device recognition failed. Try again, or paste the text."
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = PreprintAmberBg)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = PreprintAmber, modifier = Modifier.size(18.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall, color = PreprintAmber)
            }
            TextButton(onClick = onRetry) {
                Text(if (isArabic) "إغلاق والمحاولة من جديد" else "Dismiss and try again")
            }
        }
    }
}

@Composable
private fun ReviewPanel(
    phase: LabScanPhase.Review,
    caseInput: ClinicalCaseInput,
    selected: Set<LabField>,
    isArabic: Boolean,
    onToggle: (LabField) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    onViewPhoto: () -> Unit
) {
    val result = phase.result
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = OpenAccessEmeraldBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = if (isArabic) {
                        "قُرئت ${result.proposals.size} قيمة من ${result.lineCount} سطراً — راجع كل رقم مقابل الصورة قبل التطبيق."
                    } else {
                        "${result.proposals.size} values read from ${result.lineCount} lines — check every number against the photo before applying."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenAccessEmerald,
                    fontWeight = FontWeight.Bold
                )
                if (result.rejections.isNotEmpty()) {
                    Text(
                        text = rejectionSummary(result, isArabic),
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenAccessEmerald
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onSelectAll) {
                Text(if (isArabic) "تحديد الكل" else "Select all")
            }
            TextButton(onClick = onClearSelection) {
                Text(if (isArabic) "إلغاء التحديد" else "Clear")
            }
            if (phase.photoUri != null) {
                TextButton(onClick = onViewPhoto) {
                    Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isArabic) "عرض الصورة" else "View photo")
                }
                // PR-013 — the same photograph the reader just took, handed to the gateway's vision
                // protocol. It renders nothing when there is no photo, so a text-only scan is unchanged.
                com.example.ui.vision.VisionReadButton(photoUri = phase.photoUri, isArabic = isArabic)
            }
        }

        result.panels.forEach { panel ->
            PanelRows(
                panel = panel,
                rows = result.proposalsIn(panel),
                caseInput = caseInput,
                selected = selected,
                isArabic = isArabic,
                onToggle = onToggle
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onApply,
                enabled = selected.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lab_scan_apply_btn")
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isArabic) "تطبيق المحدد (${selected.size})" else "Apply selected (${selected.size})"
                )
            }
            OutlinedButton(onClick = onDismiss) {
                Text(if (isArabic) "تجاهل" else "Discard")
            }
        }
    }
}

@Composable
private fun PanelRows(
    panel: LabPanel,
    rows: List<LabProposal>,
    caseInput: ClinicalCaseInput,
    selected: Set<LabField>,
    isArabic: Boolean,
    onToggle: (LabField) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = if (isArabic) panel.arabicTitle else panel.englishTitle,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = HospitalIndigo
        )
        rows.forEach { proposal ->
            ProposalRow(
                proposal = proposal,
                currentValue = LabScanBinding.currentValue(caseInput, proposal.field),
                checked = proposal.field in selected,
                isArabic = isArabic,
                onToggle = { onToggle(proposal.field) }
            )
        }
    }
}

@Composable
private fun ProposalRow(
    proposal: LabProposal,
    currentValue: String,
    checked: Boolean,
    isArabic: Boolean,
    onToggle: () -> Unit
) {
    val field = proposal.field
    val label = if (isArabic) field.arabicLabel else field.englishLabel
    val printed = buildString {
        append(proposal.printedValue)
        if (proposal.printedUnit.isNotBlank()) append(' ').append(proposal.printedUnit)
    }
    val target = buildString {
        append(proposal.displayValue)
        if (field.unit.isNotBlank()) append(' ').append(field.unit)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$label = $target",
                style = MaterialTheme.typography.bodySmall,
                color = UrgentCrimson.takeIf { currentValue.isNotBlank() } ?: MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = buildString {
                    append(if (isArabic) "المطبوع: " else "printed: ")
                    append(printed)
                    if (currentValue.isNotBlank()) {
                        append("  ·  ")
                        append(if (isArabic) "الحالي: " else "current: ")
                        append(currentValue)
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (currentValue.isNotBlank()) UrgentCrimson else HospitalIndigo
            )
            proposal.notes.forEach { note ->
                val text = when (note.kind) {
                    LabScanNoteKind.NO_UNIT -> if (isArabic) "لا وحدة مطبوعة — اعتُمدت وحدة الحقل" else "no unit printed — field unit assumed"
                    LabScanNoteKind.UNIT_CONVERTED -> if (isArabic) "حُوّلت من ${note.detail}" else "converted from ${note.detail}"
                    LabScanNoteKind.OUTSIDE_TYPICAL -> if (isArabic) "خارج المدى المعتاد — تحقق من الصورة" else "outside the usual range — check the photo"
                    LabScanNoteKind.LABEL_VARIANT -> if (isArabic) "قرئت من «${note.detail}»" else "read from \"${note.detail}\""
                }
                Text(
                    text = "• " + text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (proposal.confidence == LabScanConfidence.LOW) PreprintAmber else HospitalIndigo
                )
            }
        }
    }
}

private fun rejectionSummary(result: LabScanResult, isArabic: Boolean): String {
    val parts = mutableListOf<String>()
    val implausible = result.count(LabScanRejectionReason.IMPLAUSIBLE_VALUE)
    val unit = result.count(LabScanRejectionReason.IMPLAUSIBLE_UNIT)
    val excluded = result.count(LabScanRejectionReason.EXCLUDED_VARIANT)
    val limit = result.count(LabScanRejectionReason.COMPARISON_VALUE)
    val duplicate = result.count(LabScanRejectionReason.DUPLICATE)
    if (implausible > 0) parts += if (isArabic) "$implausible قيمة غير منطقية استُبعدت" else "$implausible implausible value(s) skipped"
    if (unit > 0) parts += if (isArabic) "$unit وحدة لا تناسب التحليل" else "$unit unit mismatch(es) skipped"
    if (excluded > 0) parts += if (isArabic) "$excluded سطراً لتحليل مختلف (كالبيليروبين المباشر)" else "$excluded line(s) of a different analyte"
    if (limit > 0) parts += if (isArabic) "$limit قيمة حدّية (< أو >) لم تُدرج" else "$limit detection limit(s) not imported"
    if (duplicate > 0) parts += if (isArabic) "$duplicate تكراراً استُبعد" else "$duplicate duplicate(s) dropped"
    return if (parts.isEmpty()) "" else parts.joinToString(if (isArabic) " · " else " · ")
}
