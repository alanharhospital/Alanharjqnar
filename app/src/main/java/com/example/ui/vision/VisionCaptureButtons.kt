package com.example.ui.vision

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.vision.VisionKind
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.MedicalNavy

/**
 * PR-018 — the three capture buttons, and the dialogs that report what they wrote.
 *
 * ## Why the buttons are labelled this explicitly
 *
 * A clinician photographing a biochemistry sheet, a 12-lead strip and a CT report is making three
 * different requests, and each one needs a different instruction to the model. One generic "read this
 * image" button would force the model to guess, and a guess is what put a laboratory table in a
 * radiology field. So each kind has its own button, its own prompt (`VisionPrompts`) and its own binder.
 *
 * ## Why the result is a dialog and not a toast
 *
 * A capture writes numbers into a patient's record. The clinician is told exactly how many fields were
 * filled, which ones kept their typed value, and which lines were *not* written (and why) — that list is
 * also appended to the case's own note, so it survives the dialog. A silent write is not acceptable here,
 * and neither is a silent non-write.
 */

/** The laboratory-table button pair, shown at the head of "D. Laboratory Investigations". */
@Composable
fun VisionLabTableCard(controller: VisionCaptureController, isArabic: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("vision_lab_card"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = HospitalIndigoBg.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.RadioButtonChecked, contentDescription = null, tint = HospitalIndigo)
                Text(
                    text = if (isArabic) {
                        "  قراءة تقرير المخبر بالذكاء الاصطناعي (جداول متعددة الأعمدة)"
                    } else {
                        "  Read the lab report with the vision model (multi-column sheets)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MedicalNavy,
                    modifier = Modifier.testTag("vision_lab_title")
                )
            }
            Text(
                text = if (isArabic) {
                    "يُقرأ التقرير سحابياً ويُقترح Table منظم: S-GOT←AST، S-GPT←ALT، RBS←Glucose… " +
                        "لا تُكتب أي قيمة فوق قيمة أدخلتها بنفسك، ولا تُكتب قيمة بوحدة مختلفة."
                } else {
                    "Read in the cloud into a structured table: S-GOT→AST, S-GPT→ALT, RBS→Glucose… " +
                        "Nothing overwrites a value you typed, and a value in a different unit is never written."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MedicalNavy.copy(alpha = 0.8f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { controller.capture(VisionKind.LAB_TABLE) },
                    enabled = !controller.busy,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("vision_lab_camera")
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isArabic) "  تصوير التقرير" else "  Photograph")
                }
                OutlinedButton(
                    onClick = { controller.pick(VisionKind.LAB_TABLE) },
                    enabled = !controller.busy,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("vision_lab_gallery")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isArabic) "  من المعرض" else "  From gallery")
                }
            }
        }
    }
}

/** The two dedicated actions for "E. Imaging & Additional Information". */
@Composable
fun VisionImagingActions(controller: VisionCaptureController, isArabic: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (isArabic) "قراءة الصور والتقارير بالذكاء الاصطناعي" else "Read films and reports with the vision model",
            style = MaterialTheme.typography.labelLarge,
            color = MedicalNavy
        )
        VisionKindRow(
            controller = controller,
            isArabic = isArabic,
            kind = VisionKind.ECG,
            label = if (isArabic) "تخطيط قلب (ECG 12-Lead)" else "ECG (12-lead)",
            tag = "vision_ecg"
        )
        VisionKindRow(
            controller = controller,
            isArabic = isArabic,
            kind = VisionKind.IMAGING,
            label = if (isArabic) {
                "تقرير أشعة / مقطعية / رنين / سونار (CT / MRI / US / Echo)"
            } else {
                "Radiology report (CT / MRI / US / Echo)"
            },
            tag = "vision_imaging"
        )
    }
}

@Composable
private fun VisionKindRow(
    controller: VisionCaptureController,
    isArabic: Boolean,
    kind: VisionKind,
    label: String,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = { controller.capture(kind) },
            enabled = !controller.busy,
            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("${tag}_camera")
        ) {
            Icon(
                if (kind == VisionKind.ECG) Icons.Filled.MonitorHeart else Icons.Filled.PhotoCamera,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text("  $label", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(
            onClick = { controller.pick(kind) },
            enabled = !controller.busy,
            modifier = Modifier.heightIn(min = 46.dp).testTag("${tag}_gallery")
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(if (isArabic) " معرض" else " gallery", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One progress line while a capture is in flight. */
@Composable
fun VisionProgressLine(controller: VisionCaptureController, isArabic: Boolean) {
    controller.phase as? VisionCapturePhase.Working ?: return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(
            text = if (isArabic) {
                "  جارٍ ضغط الصورة وقراءتها سحابياً… (الحد الأقصى 1024×1024)"
            } else {
                "  Compressing and reading the image in the cloud… (max 1024×1024)"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MedicalNavy
        )
    }
}

/**
 * The single place the outcome is reported: what was written, what was kept, what was refused.
 *
 * Composed once by the Case Analyzer tab, so every capture kind speaks with one voice.
 */
@Composable
fun VisionResultDialogs(controller: VisionCaptureController, isArabic: Boolean) {
    when (val phase = controller.phase) {
        is VisionCapturePhase.Done -> {
            val result = phase.result
            AlertDialog(
                onDismissRequest = { controller.dismiss() },
                title = {
                    Text(
                        text = when (phase.kind) {
                            VisionKind.LAB_TABLE -> if (isArabic) "قراءة التقرير المخبري" else "Laboratory reading"
                            VisionKind.ECG -> if (isArabic) "قراءة تخطيط القلب" else "ECG reading"
                            VisionKind.IMAGING -> if (isArabic) "قراءة تقرير الأشعة" else "Radiology reading"
                            VisionKind.ASSISTANT -> if (isArabic) "قراءة الصورة" else "Image reading"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(result.summary(isArabic), style = MaterialTheme.typography.bodyMedium)
                        if (result.filled.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                if (isArabic) "كُتبت:" else "Written:",
                                style = MaterialTheme.typography.labelMedium,
                                color = HospitalIndigo
                            )
                            result.filled.take(20).forEach { fill ->
                                Text("• ${fill.label}: ${fill.value}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (result.keptExisting.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                if (isArabic) {
                                    "بقيت كما أدخلتها (لم تُستبدل):"
                                } else {
                                    "Kept as you typed them (not replaced):"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MedicalNavy
                            )
                            result.keptExisting.take(12).forEach { fill ->
                                Text("• ${fill.label}: ${fill.value}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (result.rejected.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                if (isArabic) {
                                    "لم تُكتب آلياً (وحدتها غير معيارية أو غير معروفة) — أُضيفت إلى «فحوصات أخرى»:"
                                } else {
                                    "Not auto-written (non-canonical unit or unknown label) — appended to “Other labs”:"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MedicalNavy
                            )
                            result.rejected.take(12).forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (result.reportBlock.isNotBlank()) {
                            HorizontalDivider()
                            Text(
                                if (isArabic) "أُضيف إلى البيانات الإضافية:" else "Appended to additional information:",
                                style = MaterialTheme.typography.labelMedium,
                                color = HospitalIndigo
                            )
                            Text(result.reportBlock, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { controller.dismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = HospitalIndigo)
                    ) { Text(if (isArabic) "تم" else "Done") }
                }
            )
        }
        is VisionCapturePhase.Failed -> {
            AlertDialog(
                onDismissRequest = { controller.dismiss() },
                title = { Text(if (isArabic) "لم تكتمل القراءة" else "The reading did not complete") },
                text = { Text(phase.message) },
                confirmButton = {
                    TextButton(onClick = { controller.dismiss() }) {
                        Text(if (isArabic) "حسناً" else "OK")
                    }
                }
            )
        }
        else -> Unit
    }
}
