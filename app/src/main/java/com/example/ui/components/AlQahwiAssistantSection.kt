package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.WhatsApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.registration.ClinicianRegistrationStore
import com.example.core.registration.GatedFeature
import com.example.core.registration.RegistrationPolicy
import com.example.data.remote.ai.AiRoutingGateway
import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.GroundedAnswer
import com.example.data.remote.ai.OfflineAssistantComposer
import com.example.data.remote.ai.OfflineClinicalRetrieval
import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy
import kotlinx.coroutines.launch

/**
 * Sprint 6 §3 — مساعد القحوي الاصطناعي.
 *
 * Online it delegates to [AiRoutingGateway], which injects the bound syndrome, the active CrCl tier
 * and the formulary monographs as the grounding envelope. Offline (or if every provider 429s) the
 * gateway silently falls back, and this screen shows [OfflineClinicalRetrieval] output instead.
 *
 * There is no error surface anywhere in this composable by design: a failed request is a normal
 * state, not a dialog. A clinician mid-resuscitation must never be shown a stack trace to dismiss.
 */
@Composable
fun AlQahwiAssistantSection(
    gateway: AiRoutingGateway,
    loader: ExtendedVaultLoader,
    therapeutics: BedsideTherapeutics?,
    isArabic: Boolean,
    onNavigateToRegistration: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { ClinicianRegistrationStore(context) }
    val isRegistered = remember { store.isRegistered }
    // Single source of truth for "is the AI locked" — see RegistrationPolicy.
    val aiLocked = RegistrationPolicy.isLocked(GatedFeature.AI_ASSISTANT, isRegistered)

    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<GroundedAnswer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showLockDialog by remember { mutableStateOf(false) }

    val ask: (String) -> Unit = { q ->
        if (aiLocked) {
            showLockDialog = true
        } else if (q.isNotBlank() && !busy) {
            busy = true
            question = q
            scope.launch {
                // Gateway never throws; the offline tier is its terminal state.
                val grounded = if (therapeutics != null) {
                    gateway.answer(q, therapeutics, isArabic)
                } else {
                    val retrieved = OfflineClinicalRetrieval.retrieve(q, loader, null)
                    GroundedAnswer(
                        text = OfflineAssistantComposer.compose(retrieved, isArabic),
                        source = AnswerSource.OFFLINE_GROUNDED
                    )
                }
                answer = grounded
                busy = false
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (isArabic) "🤖 مساعد القحوي الاصطناعي" else "🤖 Al-Qahwi AI Assistant",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = HospitalIndigo,
            modifier = Modifier.testTag("alqahwi_title")
        )
        Text(
            text = if (isArabic) {
                "استشاري سريري مربوط بمراجع المستشفى المعتمدة: هاريسون، مانديل، نيلسون، المقاييس السريرية."
            } else {
                "Clinical consultant grounded in the hospital's approved references: Harrison, " +
                    "Mandell, Nelson and the bedside scales."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MedicalNavy.copy(alpha = 0.75f)
        )

        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth().testTag("alqahwi_input"),
            label = { Text(if (isArabic) "اسأل عن الحالة أو الجرعة" else "Ask about the case or a dose") },
            minLines = 2,
            maxLines = 4
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { ask(question) },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("alqahwi_send"),
                colors = ButtonDefaults.buttonColors(containerColor = HospitalIndigo)
            ) {
                Icon(Icons.Filled.Chat, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "اسأل" else "Ask")
            }
            OutlinedButton(
                onClick = { question = ""; answer = null },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(if (isArabic) "مسح" else "Clear") }
        }

        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "جارٍ البحث في المراجع…" else "Searching the references…",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        val current = answer
        if (current != null) {
            AssistantAnswerCard(answer = current, isArabic = isArabic)
        }

        // Seed questions — every one is known to retrieve from the shipped assets.
        Text(
            text = if (isArabic) "أسئلة جاهزة:" else "Suggested:",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
        OfflineAssistantComposer.suggestedPrompts(isArabic).forEach { prompt ->
            TextButton(
                onClick = { ask(prompt) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AssistantActionsRow(isArabic = isArabic, store = store)
    }

    if (showLockDialog) {
        AssistantLockDialog(
            isArabic = isArabic,
            onDismiss = { showLockDialog = false },
            onRegister = {
                showLockDialog = false
                onNavigateToRegistration()
            }
        )
    }
}

/** The exact lock copy from the directive, verbatim in both languages. */
@Composable
private fun AssistantLockDialog(isArabic: Boolean, onDismiss: () -> Unit, onRegister: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.SmartToy, contentDescription = null, tint = HospitalIndigo) },
        title = {
            Text(if (isArabic) "مساعد القحوي الاصطناعي" else "Al-Qahwi AI Assistant")
        },
        text = {
            Text(
                text = if (isArabic) {
                    "مساعد القحوي الاصطناعي متاح مجاناً للكادر الطبي المسجل. " +
                        "أكمل تسجيلك الطبي في 10 ثوانٍ لفتح الاستشارات الذكية."
                } else {
                    "The Al-Qahwi assistant is free for registered medical staff. " +
                        "Complete your 10-second clinical registration to unlock AI consultations."
                },
                modifier = Modifier.testTag("alqahwi_lock_copy")
            )
        },
        confirmButton = {
            Button(
                onClick = onRegister,
                modifier = Modifier.heightIn(min = 48.dp).testTag("alqahwi_lock_register")
            ) { Text(if (isArabic) "أكمل التسجيل" else "Complete registration") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (isArabic) "لاحقاً" else "Later")
            }
        }
    )
}

@Composable
private fun AssistantAnswerCard(answer: GroundedAnswer, isArabic: Boolean) {
    val isOffline = answer.source == AnswerSource.OFFLINE_GROUNDED
    Card(
        modifier = Modifier.fillMaxWidth().testTag("alqahwi_answer"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isOffline) Color(0xFFFFF9EF) else Color(0xFFF2F7F4)
        ),
        border = BorderStroke(1.dp, if (isOffline) Color(0xFFE0A458) else Color(0xFF7FB89A))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOffline) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Color(0xFF9A6B1F))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isArabic) "من المراجع المحلية المعتمدة (أوفلاين)"
                        else "From approved local references (offline)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF9A6B1F),
                        modifier = Modifier.testTag("alqahwi_answer_offline_badge")
                    )
                } else {
                    Text(
                        text = (answer.provider?.name ?: "AI") +
                            if (answer.latencyMs > 0) " · ${answer.latencyMs} ms" else "",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF2E6B4F)
                    )
                }
            }
            Text(
                text = answer.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MedicalNavy
            )
        }
    }
}

/** §4 admin WhatsApp + §5 viral sharing. Both land here so one screen owns "reach out". */
@Composable
private fun AssistantActionsRow(isArabic: Boolean, store: ClinicianRegistrationStore) {
    val share = com.example.ui.components.rememberHospitalSharing()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { share.contactAdmin(store.profile, "") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("contact_admin_whatsapp"),
            border = BorderStroke(1.dp, Color(0xFF25D366))
        ) {
            Icon(Icons.Filled.WhatsApp, contentDescription = null, tint = Color(0xFF128C7E))
            Spacer(Modifier.width(8.dp))
            Text(if (isArabic) "💬 تواصل مباشر مع إدارة التطبيق" else "💬 Contact app administration")
        }
        Button(
            onClick = { share.shareApp() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_app_action"),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF128C7E))
        ) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (isArabic) "📲 شارك التطبيق مع زملائك الأطباء" else "📲 Share the app with colleagues")
        }
    }
}
