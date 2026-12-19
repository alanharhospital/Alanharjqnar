package com.example.ui.updates

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The update prompt: what is new, and two buttons.
 *
 * Material3 `AlertDialog` and nothing else — no experimental API, so `verification/ApiAudit.py` has
 * nothing to opt in to and the Gradle build cannot trip `OPT_IN_USAGE_ERROR` on a screen that appears
 * at launch.
 *
 * The words come from the gateway, not from this file: release notes are written by whoever cut the
 * build, and an app that paraphrased them would be describing its own guess at what changed.
 */
@Composable
fun UpdateDialog(
    versionName: String,
    releaseNotes: String,
    isCritical: Boolean,
    progressText: String?,
    errorText: String?,
    isArabic: Boolean,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        // A critical update is the one dialog in this app that is worth interrupting for: the owner
        // marks a build critical when the release fixes something clinical, and "later" is still
        // offered — refusing to let a clinician reach the patient would be worse than the bug.
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isArabic) {
                    if (isCritical) "تحديث ضروري — إصدار $versionName" else "تحديث متاح — إصدار $versionName"
                } else {
                    if (isCritical) "Required update — version $versionName" else "Update available — version $versionName"
                },
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column {
                if (releaseNotes.isNotBlank()) {
                    Text(
                        text = if (isArabic) "ما الجديد:" else "What's new:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
                if (progressText != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = progressText, style = MaterialTheme.typography.bodySmall)
                }
                if (errorText != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    // The one sentence that explains why this is not a Play Store flow, and why the
                    // data survives: the package is overwritten in place, the database is not touched.
                    text = if (isArabic) {
                        "يُثبَّت التحديث فوق النسخة الحالية: بيانات المرضى وقاعدة Room تبقى كما هي دون حذف أو إعادة تثبيت."
                    } else {
                        "The update installs over the current build: patient data and the Room database stay exactly as they are."
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onUpdate, enabled = progressText == null) {
                Text(if (isArabic) "تحديث الآن" else "Update now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isArabic) "لاحقاً" else "Later")
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
