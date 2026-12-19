package com.example.ui.vision

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.remote.ai.GatewayFailureText
import com.example.data.remote.vision.ClinicalVisionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Read this film with the consultant" — the button that sends a photograph to the gateway (PR-013).
 *
 * ## Why the button lives here and not on a new screen
 *
 * The clinician already has the photograph in hand: the lab-scan card captured it. A separate screen
 * would ask them to photograph the same film twice. So the reading is one tap away from the shutter,
 * and it appears **only** when a photograph exists — a button that cannot do anything is worse than no
 * button.
 *
 * ## What it never does
 *
 * It never keeps the image: bytes are read, posted, and dropped. It never shows a spinner forever —
 * the transport's own read budget (60 s) bounds it. And it never turns a failed reading into an error
 * banner over a clinical screen: the dialog says what went wrong, in the clinician's language, and the
 * card underneath is untouched.
 */
@Composable
fun VisionReadButton(photoUri: Uri?, isArabic: Boolean) {
    if (photoUri == null) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    TextButton(
        enabled = !busy,
        onClick = {
            busy = true
            problem = null
            val question = if (isArabic) {
                "اقرأ هذه الصورة الطبية: ما التشخيص الصريح، وما خطة التدخل العاجل، وما المحاذير القاتلة؟"
            } else {
                "Read this medical image: what is the explicit diagnosis, the immediate management, and the fatal contraindications?"
            }
            scope.launch {
                val loaded = withContext(Dispatchers.IO) { loadImage(context, photoUri) }
                if (loaded == null) {
                    busy = false
                    problem = if (isArabic) "تعذّر قراءة ملف الصورة." else "Could not read the image file."
                    return@launch
                }
                val outcome = ClinicalVisionClient.interpret(question, loaded.first, loaded.second)
                busy = false
                when (outcome) {
                    is ClinicalVisionClient.Outcome.Answer -> answer = outcome.text
                    // Two account facts, one sentence each, and both say what still works: the text
                    // consultation and the offline protocols. Neither is the clinician's mistake.
                    is ClinicalVisionClient.Outcome.Quota -> problem = GatewayFailureText.QUOTA_ARABIC
                    is ClinicalVisionClient.Outcome.Licence -> problem = GatewayFailureText.LICENCE_ARABIC
                    is ClinicalVisionClient.Outcome.Failed -> problem = when (outcome.refusal) {
                        ClinicalVisionClient.Refusal.TOO_LARGE ->
                            if (isArabic) outcome.refusal.arabic else outcome.refusal.english
                        ClinicalVisionClient.Refusal.UNSUPPORTED_TYPE ->
                            if (isArabic) outcome.refusal.arabic else outcome.refusal.english
                        ClinicalVisionClient.Refusal.NO_IMAGE ->
                            if (isArabic) outcome.refusal.arabic else outcome.refusal.english
                        null -> if (isArabic) {
                            "تعذّر قراءة الصورة الآن. تحقّق من الاتصال وأعد المحاولة، أو أكمل التحليل النصي."
                        } else {
                            "The image could not be read now. Check the connection and retry, or continue with the text analysis."
                        }
                    }
                }
            }
        }
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.heightIn(max = 14.dp), strokeWidth = 2.dp)
            Row(modifier = Modifier.padding(start = 6.dp)) {
                Text(if (isArabic) "جارٍ القراءة…" else "Reading…")
            }
        } else {
            Text(if (isArabic) "قراءة الصورة بالاستشاري" else "Read the image")
        }
    }

    if (answer != null) {
        AlertDialog(
            onDismissRequest = { answer = null },
            title = {
                Text(
                    if (isArabic) "القراءة الشعاعية" else "Image reading",
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(answer ?: "", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { answer = null }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            }
        )
    }

    if (problem != null) {
        AlertDialog(
            onDismissRequest = { problem = null },
            title = { Text(if (isArabic) "لم تكتمل القراءة" else "Reading not completed") },
            text = { Text(problem ?: "") },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { problem = null }) {
                        Text(if (isArabic) "حسناً" else "OK")
                    }
                }
            }
        )
    }
}

/**
 * Reads the picked photograph and its declared type.
 *
 * The type comes from the content resolver, not from the file extension: a `.jpg` that is really a PNG
 * is common on Android, and the gateway rejects by MIME. Returns null rather than throwing — an
 * unreadable URI is a sentence in the dialog, not a crash on the ward.
 */
private fun loadImage(context: Context, uri: Uri): Pair<ByteArray, String>? = runCatching {
    val mime = ClinicalVisionClient.normaliseMime(context.contentResolver.getType(uri))
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (bytes.isEmpty()) return null
    bytes to mime
}.getOrNull()
