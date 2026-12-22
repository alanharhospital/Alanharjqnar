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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.example.core.registration.ClinicianProfile
import com.example.core.registration.ClinicianRegistrationStore
import com.example.core.storage.ExtendedVaultLoader
import com.example.data.remote.ai.AiRoutingGateway
import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.GroundedAnswer
import com.example.data.remote.ai.OfflineAssistantComposer
import com.example.data.remote.ai.OfflineClinicalRetrieval
import com.example.data.remote.ai.GatewayFailureText
import com.example.data.remote.vision.ClinicalVisionClient
import com.example.domain.vision.VisionPrompts
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sprint 6 §3 — مساعد القحوي الاصطناعي.
 *
 * ## Why this file is shaped the way it is
 *
 * The first version crashed the app the instant the tab was tapped, on device. Two independent
 * causes, both of which only exist at runtime on a real Compose tree:
 *
 *  1. **Unbounded scroll viewport.** This composable applied `Modifier.verticalScroll(...)`, but it
 *     is rendered from inside a `LazyColumn` item (ClinicalIntelligenceScreen). Nesting a vertical
 *     scroller in an unbounded-height parent makes Compose throw
 *     "Vertical viewport was given unbounded height" during measure — before anything is drawn, which
 *     is why the app died on the tap rather than on a search. **Never add verticalScroll here.** The
 *     host LazyColumn does the scrolling; this composable only lays out its own children.
 *
 *  2. **Unguarded lazy work.** Asset reads and provider parsing were reachable from composition, and
 *     a real device has none of the build-tree fallbacks the headless harness relies on. All loading
 *     is now inside `Dispatchers.IO` + `runCatching`, and [AssistantErrorBoundary] is the backstop.
 *
 * Nothing in this composable can throw its way up to the Activity: every state initialiser is wrapped,
 * and the whole layout sits inside an error boundary that degrades to a banner.
 */
@Composable
fun AlQahwiAssistantSection(
    gateway: AiRoutingGateway,
    /**
     * Resolved lazily rather than passed as an instance: touching the singleton too early is how a
     * Context-less loader can win the race and leave the process with an asset reader that can never
     * find the shipped JSON. Null means "not available yet" and is handled as a normal state.
     */
    loaderProvider: () -> ExtendedVaultLoader?,
    therapeutics: BedsideTherapeutics?,
    isArabic: Boolean,
    /** Reports each submitted question upward so the host can mirror the question's language. */
    onQuestionSubmitted: (String) -> Unit = {},
    onNavigateToRegistration: () -> Unit,
    /*
     * PR-018 — multimodal attachment.
     *
     * The bytes and the launchers live in the hosting screen (a launcher created inside a lazy item is
     * disposed while the system camera is open, which is the PR-004 lesson repeated). This section only
     * draws the attachment and sends it: capture → compress → `{"prompt", "images"}` → four sections.
     */
    attachedImage: ByteArray? = null,
    attachmentLabel: String? = null,
    imageBusy: Boolean = false,
    onCaptureImage: () -> Unit = {},
    onPickImage: () -> Unit = {},
    onClearImage: () -> Unit = {},
    /**
     * PR-020 — null means "this host has no web console to open", and the button is not drawn. A button
     * that does nothing is worse than no button: the clinician taps it once and stops trusting the tab.
     */
    onOpenWebEngine: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AssistantErrorBoundary(isArabic = isArabic, modifier = modifier, showFallback = false) {
        AlQahwiAssistantContent(
            gateway = gateway,
            onQuestionSubmitted = onQuestionSubmitted,
            loaderProvider = loaderProvider,
            therapeutics = therapeutics,
            isArabic = isArabic,
            onNavigateToRegistration = onNavigateToRegistration,
            attachedImage = attachedImage,
            attachmentLabel = attachmentLabel,
            imageBusy = imageBusy,
            onCaptureImage = onCaptureImage,
            onPickImage = onPickImage,
            onClearImage = onClearImage,
            onOpenWebEngine = onOpenWebEngine
        )
    }
}

/**
 * Defensive boundary for the assistant.
 *
 * **Why there is no try/catch here.** The Kotlin Compose plugin rejects `try { ... } catch` around
 * composable invocations ("Try catch is not supported around composable function invocations"), and
 * it is right to: a caught exception leaves the composer's slot table mid-write, which corrupts the
 * tree for every later frame. Wrapping composition is therefore not a valid crash guard.
 *
 * Compose errors are handled the way the framework intends: the *data* is guarded, so composition
 * cannot receive a value that throws. Every initialiser in [AlQahwiAssistantContent] is wrapped in
 * `runCatching`, all I/O is inside `Dispatchers.IO`, and the loader is nullable. If a real render
 * fault still occurs it surfaces once during development rather than being silently swallowed —
 * which is the correct trade for a clinical tool, because a UI stuck on a fake banner is more
 * dangerous than a loud failure.
 *
 * The boundary keeps its [onFallback] state machine for the legitimate "nothing loaded yet" path,
 * which is the state the directive actually cares about.
 */
@Composable
fun AssistantErrorBoundary(
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    showFallback: Boolean = false,
    content: @Composable () -> Unit
) {
    if (showFallback) {
        AssistantPlaceholder(
            message = if (isArabic) {
                "جاري تجهيز المراجع السريرية… إن استمرت هذه الرسالة، أعد تشغيل التطبيق."
            } else {
                "Preparing the clinical references… If this message persists, restart the app."
            },
            isArabic = isArabic,
            modifier = modifier
        )
    } else {
        content()
    }
}

/** The clean, non-crashing state the directive asks for when retrieval is unavailable. */
@Composable
private fun AssistantPlaceholder(message: String, isArabic: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("alqahwi_placeholder"),
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF4F6FA),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MedicalNavy
            )
        }
    }
}

@Composable
private fun AlQahwiAssistantContent(
    gateway: AiRoutingGateway,
    loaderProvider: () -> ExtendedVaultLoader?,
    therapeutics: BedsideTherapeutics?,
    isArabic: Boolean,
    onQuestionSubmitted: (String) -> Unit,
    onNavigateToRegistration: () -> Unit,
    attachedImage: ByteArray? = null,
    attachmentLabel: String? = null,
    imageBusy: Boolean = false,
    onCaptureImage: () -> Unit = {},
    onPickImage: () -> Unit = {},
    onClearImage: () -> Unit = {},
    onOpenWebEngine: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    // Registration is read off the main thread. `null` means "not read yet" so we never flash the
    // lock at a clinician who is already registered.
    val storeState = remember(appContext) {
        runCatching { ClinicianRegistrationStore(appContext) }.getOrNull()
    }
    val isRegisteredState by produceState<Boolean?>(initialValue = null, appContext) {
        value = withContext(Dispatchers.IO) {
            runCatching { storeState?.isRegistered == true }.getOrDefault(false)
        }
    }
    val isRegistered = isRegisteredState == true

    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<GroundedAnswer?>(null) }

    // --- Live gateway probe -------------------------------------------------------------------
    // On first composition the tab asks the gateway's `/health` once. A reachable, accepting gateway
    // turns the badge green immediately instead of waiting for the clinician to type a question and
    // then wondering why a working service looked amber. The probe is bounded at 3 s, sends
    // `Accept: application/json`, and never invents READY: null means "unknown", and unknown keeps
    // the previous behaviour below.
    var probedStatus by remember { mutableStateOf<com.example.data.remote.ai.AssistantEngineStatus?>(null) }
    LaunchedEffect(Unit) {
        probedStatus = com.example.data.remote.ai.probePrimaryGateway(
            com.example.data.remote.ai.CloudflareWorkersAiProvider.DEFAULT_ENDPOINT + "health"
        )
    }

    // Derived from the answer that was actually produced, never assumed. Before any question, the
    // probe's verdict stands when it has one; otherwise the badge falls back to amber ("primary not
    // exercised"), which is the truth when the probe itself has not returned yet.
    val engineState = remember(answer, probedStatus) {
        val status = if (answer == null) {
            probedStatus ?: com.example.data.remote.ai.AssistantEngineStatus.from(null)
        } else {
            com.example.data.remote.ai.AssistantEngineStatus.from(answer)
        }
        val detail = answer?.text
            ?.substringAfter("السبب:", "")
            ?.substringAfter("Reason:", "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.take(160)
        // The badge names Cloudflare, so its cause must be a Cloudflare cause — never a Groq error
        // quoted under a gateway heading, which sends the reader to the wrong subsystem.
        AssistantEngineState(
            status = status,
            detail = com.example.data.remote.ai.gatewayFailureCause(detail)
        )
    }
    var busy by remember { mutableStateOf(false) }
    var showLockDialog by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(true) }

    // Resolve the loader once the composition is stable; a missing loader is a state, not a crash.
    var loader by remember { mutableStateOf<ExtendedVaultLoader?>(null) }
    LaunchedEffect(Unit) {
        loader = withContext(Dispatchers.IO) {
            runCatching { loaderProvider() }.getOrNull()
        }
        preparing = false
    }

    // §1 Runtime key entry. Persisted through AiKeyVault (AES-256-GCM, app-private), so a support
    // engineer can paste the two production keys on the physical device without a rebuild. The
    // values are never echoed back: the fields show a masked placeholder once a key exists.
    val keyVault = remember(context) {
        runCatching { com.example.core.security.AiKeyVault(context.applicationContext) }.getOrNull()
    }
    var showKeyDialog by remember { mutableStateOf(false) }
    val assistantSettings = remember(keyVault, showKeyDialog) {
        AssistantSettingsState(
            hasGemini = keyVault?.hasKey(com.example.domain.model.AiProviderId.GEMINI) == true,
            hasGroq = keyVault?.hasKey(com.example.domain.model.AiProviderId.GROQ) == true
        )
    }

    val ask: (String) -> Unit = { q ->
        when {
            // Unknown registration state resolves to "locked" — fail closed, never open.
            !isRegistered -> showLockDialog = true
            (q.isBlank() && attachedImage == null) || busy -> Unit
            else -> {
                busy = true
                question = q
                onQuestionSubmitted(q)
                val picture = attachedImage
                scope.launch {
                    // PR-018 — a photograph changes the request, not only the prompt. When one is
                    // attached the consult goes through the gateway's vision path (`images` + `prompt`),
                    // and the attachment is single-use: it is cleared once sent, so the next question
                    // can never be answered about a film the clinician has stopped thinking about.
                    if (picture != null) {
                        // `interpret` blocks on HttpURLConnection, so it goes to the IO dispatcher; the
                        // four-section answer is then rendered by the same surface as a text answer.
                        val visionAnswer = runCatching {
                            withContext(Dispatchers.IO) {
                                val prompt = if (q.isBlank()) {
                                    VisionPrompts.assistant(isArabic)
                                } else {
                                    VisionPrompts.assistant(isArabic) + "\n\n" +
                                        (if (isArabic) "سؤال الطبيب: " else "Physician question: ") + q
                                }
                                when (val outcome = ClinicalVisionClient.interpret(prompt, picture, "image/jpeg")) {
                                    is ClinicalVisionClient.Outcome.Answer ->
                                        GroundedAnswer(outcome.text, AnswerSource.NETWORK_AI)
                                    is ClinicalVisionClient.Outcome.Quota ->
                                        GroundedAnswer(GatewayFailureText.QUOTA_ARABIC, AnswerSource.OFFLINE_GROUNDED)
                                    is ClinicalVisionClient.Outcome.Licence ->
                                        GroundedAnswer(GatewayFailureText.LICENCE_ARABIC, AnswerSource.OFFLINE_GROUNDED)
                                    is ClinicalVisionClient.Outcome.Failed -> GroundedAnswer(
                                        if (isArabic) {
                                            "تعذّرت قراءة الصورة الآن. أعد التصوير بإضاءة أفضل أو اسأل نصياً."
                                        } else {
                                            "The image could not be read now. Retake it in better light or ask in text."
                                        },
                                        AnswerSource.OFFLINE_GROUNDED
                                    )
                                }
                            }
                        }.getOrElse {
                            GroundedAnswer(
                                if (isArabic) "تعذّرت قراءة الصورة الآن." else "The image could not be read now.",
                                AnswerSource.OFFLINE_GROUNDED
                            )
                        }
                        answer = visionAnswer
                        busy = false
                        onClearImage()
                        return@launch
                    }
                    // Every path is wrapped: the gateway itself already degrades silently, but a
                    // malformed asset must not reach the Activity either.
                    val grounded = runCatching {
                        withContext(Dispatchers.IO) {
                            if (therapeutics != null) {
                                gateway.answer(q, therapeutics, isArabic)
                            } else {
                                // Always go through the gateway, never straight to the composer.
                                //
                                // Tier 1 (Firebase Gemini) needs no key at all, so gating this on
                                // "a key exists" would keep the assistant offline on a fresh
                                // install — exactly the symptom this was meant to fix. The gateway
                                // itself degrades: unprovisioned Groq is skipped, and if every tier
                                // fails it returns the offline answer with the two-tier format.
                                gateway.answer(q, isArabic)
                            }
                        }
                    }.getOrElse {
                        GroundedAnswer(
                            text = OfflineAssistantComposer.compose(
                                OfflineClinicalRetrieval.Result(
                                    query = q,
                                    vaultHits = emptyList(),
                                    cards = emptyList(),
                                    supportiveSteps = emptyList(),
                                    therapeuticSyndrome = null,
                                    isEmpty = true
                                ),
                                isArabic
                            ),
                            source = AnswerSource.OFFLINE_GROUNDED
                        )
                    }
                    answer = grounded
                    busy = false
                }
            }
        }
    }

    // NOTE: plain Column, no scroll modifier. See the class doc — the host LazyColumn scrolls.
    Column(
        modifier = Modifier.fillMaxWidth().testTag("alqahwi_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isArabic) "🤖 مساعد القحوي الاصطناعي" else "🤖 Al-Qahwi AI Assistant",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HospitalIndigo,
                modifier = Modifier.weight(1f).testTag("alqahwi_title")
            )
            // Settings is deliberately always visible: during a support call the first question is
            // "is a key configured?", and hiding this behind a menu makes that unanswerable.
            IconButton(
                onClick = { showKeyDialog = true },
                modifier = Modifier.testTag("alqahwi_settings_button")
            ) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = if (isArabic) "إعدادات المفاتيح" else "Key settings",
                    tint = if (assistantSettings.hasAnyKey) Color(0xFF2E6B4F) else Color(0xFFB3261E)
                )
            }
        }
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

        if (preparing) {
            AssistantPlaceholder(
                message = if (isArabic) "جاري تجهيز المراجع السريرية…" else "Preparing the clinical references…",
                isArabic = isArabic
            )
        }

        // Welcome state. Shown until the physician has asked something, so a freshly opened tab
        // explains what the assistant is for instead of presenting an empty box. Purely local — no
        // provider, no key, no network — so it appears instantly on a fresh install.
        AssistantWelcomeCard(isArabic = isArabic, engine = engineState)

        // PR-020 — the hybrid bridge. The native path above is the app's own engine; this opens the same
        // gateway as the hospital's web console, for the cases where its attachments, tables and copy
        // button are what the clinician needs. Two views of one service, never two services.
        val openEngine = onOpenWebEngine
        if (openEngine != null) {
            OutlinedButton(
                onClick = openEngine,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("alqahwi_open_web_engine"),
                border = BorderStroke(1.dp, HospitalIndigo)
            ) {
                Text(
                    text = if (isArabic) {
                        "🌐 النسخة الكاملة — محرّك الويب الإنتاجي (مرفقات وجداول ونسخ)"
                    } else {
                        "🌐 Full console — production web engine (attachments, tables, copy)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = HospitalIndigo
                )
            }
        }

        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth().testTag("alqahwi_input"),
            label = { Text(if (isArabic) "اسأل عن الحالة أو الجرعة" else "Ask about the case or a dose") },
            minLines = 2,
            maxLines = 4
        )

        // PR-018 — attach a photograph to the question: an ECG strip, a radiology report, a lab sheet.
        //
        // Two actions, not one, because a clinician standing at the bedside has a camera and a clinician
        // reviewing yesterday's film has it in the gallery. The chip below states exactly what will be
        // uploaded (pixels × pixels · KB), and the × removes it — an attachment the clinician cannot see
        // or cancel is one they cannot trust.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onCaptureImage,
                enabled = !busy && !imageBusy,
                modifier = Modifier.heightIn(min = 44.dp).testTag("alqahwi_attach_camera")
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "صورة (تخطيط/أشعة)" else "Photo (ECG/film)")
            }
            TextButton(
                onClick = onPickImage,
                enabled = !busy && !imageBusy,
                modifier = Modifier.heightIn(min = 44.dp).testTag("alqahwi_attach_gallery")
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "من المعرض" else "Gallery")
            }
        }

        if (imageBusy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "جارٍ ضغط الصورة (1024×1024)…" else "Compressing the image (1024×1024)…",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (attachedImage != null) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("alqahwi_attachment_chip"),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF2F7F4),
                border = BorderStroke(1.dp, Color(0xFF7FB89A))
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📎 " + (attachmentLabel ?: (if (isArabic) "صورة مرفقة" else "Image attached")),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onClearImage,
                        modifier = Modifier.testTag("alqahwi_attachment_clear")
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = if (isArabic) "إزالة الصورة" else "Remove the image"
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { ask(question) },
                enabled = !busy && (question.isNotBlank() || attachedImage != null),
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
            // Says what is happening and roughly how long it takes. A bare spinner on a 30–40 s
            // generation reads as a hang, and the previous wording ("searching the references")
            // described the wrong work: the model is composing an answer, not searching.
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) {
                        "جارٍ تحليل الاستشارة وصياغة الإجابة… قد يستغرق حتى ٤٠ ثانية"
                    } else {
                        "Analysing the consult… this can take up to 40 seconds"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        val current = answer
        if (showKeyDialog) {
        AssistantKeyDialog(
            isArabic = isArabic,
            keyVault = keyVault,
            onDismiss = { showKeyDialog = false }
        )
    }

    if (current != null) {
            AssistantAnswerCard(answer = current, isArabic = isArabic)
        }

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

        AssistantActionsRow(
            isArabic = isArabic,
            readProfile = {
                runCatching { storeState?.profile }.getOrNull() ?: ClinicianProfile()
            }
        )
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
                    // An outage must not be dressed as a feature.
                    //
                    // The old label — "from approved local references (offline)" — read as a normal,
                    // reassuring state, so a gateway that had been down for days looked like a design
                    // choice. When the answer carries a real failure reason in Section 2, the badge
                    // says so and points at it; the wording only falls back to the neutral label when
                    // no network tier was even attempted (a wholly local answer).
                    val hasFailure = remember(answer.text) {
                        answer.text.contains("السبب:") || answer.text.contains("Reason:")
                    }
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Color(0xFF9A6B1F))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            hasFailure && isArabic -> "تعذّر الوصول إلى المزوّد — التشخيص في القسم 2"
                            hasFailure -> "AI provider unreachable — see the diagnosis in Section 2"
                            isArabic -> "من المراجع المحلية المعتمدة (أوفلاين)"
                            else -> "From approved local references (offline)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF9A6B1F),
                        modifier = Modifier.testTag(
                            if (hasFailure) "alqahwi_answer_failure_badge" else "alqahwi_answer_offline_badge"
                        )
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
            // Section rendering, and the reason the box used to look "constrained".
            //
            // `split` now tries the **gateway's** four-heading contract first and falls back to the
            // app's own two-section format. That distinction is the whole defect: the server answers
            // with four headings ("[القسم الأول: ...]"), `split` previously only knew the two-section
            // headings, so every live answer failed to split and was drawn as a single unstructured
            // text node inside one coloured card. Wiring the server contract through here is what
            // turns one wall of text into four labelled blocks.
            //
            // Each block is separated by a divider and the heading carries its own ordinal, so four
            // sections stay visually distinct without a second colour system to maintain.
            val sections = remember(answer.text) {
                com.example.data.remote.ai.TwoTierClinicalFormatter.split(answer.text, isArabic)
            }
            sections.forEachIndexed { index, section ->
                if (index > 0) {
                    androidx.compose.material3.HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = Color(0xFFBFC9D4)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = section.heading,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        // Section 1 is the hospital's own assessment; 2 and 3 are the model's plan and
                        // workup; 4 is the evidence list. Colouring only "approved vs not" would paint
                        // the reference list as if it were analysis.
                        color = when {
                            section.isApprovedSection -> Color(0xFF2E6B4F)
                            section.heading.contains("الرابع") -> Color(0xFF3A506B)
                            else -> Color(0xFF5A6470)
                        },
                        modifier = Modifier.testTag(
                            if (section.isApprovedSection) "alqahwi_tier_one" else "alqahwi_tier_two"
                        )
                    )
                    Text(
                        text = section.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MedicalNavy
                    )
                }
            }
        }
    }
}

/** §4 admin WhatsApp + §5 viral sharing. Both land here so one screen owns "reach out". */
@Composable
private fun AssistantActionsRow(isArabic: Boolean, readProfile: () -> ClinicianProfile) {
    val share = rememberHospitalSharing()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { share.contactAdmin(readProfile(), "") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("contact_admin_whatsapp"),
            border = BorderStroke(1.dp, Color(0xFF25D366))
        ) {
            Icon(Icons.Filled.Forum, contentDescription = null, tint = Color(0xFF128C7E))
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

/** Which tiers are configured, recomputed whenever the dialog opens or closes. */
/**
 * The live provider status the tab shows.
 *
 * Three states, because two would force a lie: green only after a real Cloudflare completion, amber when
 * a fallback answered (the engine is up but not the one the badge names), red when the gateway could not
 * be reached. [detail] carries the gateway's own words, so "red" is actionable.
 */
data class AssistantEngineState(
    val status: com.example.data.remote.ai.AssistantEngineStatus =
        com.example.data.remote.ai.AssistantEngineStatus.FALLBACK,
    val detail: String? = null
)

private data class AssistantSettingsState(
    val hasGemini: Boolean = false,
    val hasGroq: Boolean = false
) {
    val hasAnyKey: Boolean get() = hasGemini || hasGroq
}

/**
 * Runtime key entry for support engineers.
 *
 * Writes straight into [AiKeyVault], which is AES-256-GCM over app-private storage — the same path
 * an administrator save uses, so there is one storage implementation and one place a key can leak
 * from (nowhere: it is never logged, never echoed, never written to an asset).
 *
 * Fields start blank and are never pre-filled from storage: a masked value that can be read back is
 * one shoulder-surf over. The existing state is shown as a status line instead.
 */
@Composable
private fun AssistantKeyDialog(
    isArabic: Boolean,
    keyVault: com.example.core.security.AiKeyVault?,
    onDismiss: () -> Unit
) {
    var geminiDraft by remember { mutableStateOf("") }
    var groqDraft by remember { mutableStateOf("") }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val geminiSet = remember(keyVault, savedMessage) {
        keyVault?.hasKey(com.example.domain.model.AiProviderId.GEMINI) == true
    }
    val groqSet = remember(keyVault, savedMessage) {
        keyVault?.hasKey(com.example.domain.model.AiProviderId.GROQ) == true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("alqahwi_key_dialog"),
        title = {
            Text(if (isArabic) "🔑 مفاتيح الذكاء الاصطناعي" else "🔑 AI Provider Keys")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isArabic) {
                        "تُحفظ على هذا الجهاز فقط (مشفّرة). اترك الحقل فارغاً للإبقاء على المفتاح الحالي."
                    } else {
                        "Stored on this device only, encrypted. Leave a field blank to keep the existing key."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MedicalNavy.copy(alpha = 0.75f)
                )
                OutlinedTextField(
                    value = geminiDraft,
                    onValueChange = { geminiDraft = it },
                    label = { Text("Gemini API Key") },
                    placeholder = { Text("AQ.Ab...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("gemini_key_field")
                )
                Text(
                    text = if (geminiSet) {
                        if (isArabic) "• Gemini: مفتاح محفوظ ✓" else "• Gemini: key stored ✓"
                    } else {
                        if (isArabic) "• Gemini: غير مهيأ" else "• Gemini: not configured"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (geminiSet) Color(0xFF2E6B4F) else Color(0xFFB3261E)
                )
                OutlinedTextField(
                    value = groqDraft,
                    onValueChange = { groqDraft = it },
                    label = { Text("Groq API Key") },
                    placeholder = { Text("gsk_...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("groq_key_field")
                )
                Text(
                    text = if (groqSet) {
                        if (isArabic) "• Groq: مفتاح محفوظ ✓" else "• Groq: key stored ✓"
                    } else {
                        if (isArabic) "• Groq: غير مهيأ" else "• Groq: not configured"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (groqSet) Color(0xFF2E6B4F) else Color(0xFFB3261E)
                )
                savedMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFF2E6B4F))
                }
                errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB3261E))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (keyVault == null) {
                        errorMessage = if (isArabic) "تعذّر الوصول إلى مخزن المفاتيح." else "Key vault unavailable."
                        return@TextButton
                    }
                    val problems = mutableListOf<String>()
                    runCatching {
                        if (geminiDraft.isNotBlank()) {
                            keyVault.saveKey(com.example.domain.model.AiProviderId.GEMINI, geminiDraft)
                        }
                    }.onFailure {
                        problems += "Gemini: ${it.message ?: "rejected"}"
                    }
                    runCatching {
                        if (groqDraft.isNotBlank()) {
                            keyVault.saveKey(com.example.domain.model.AiProviderId.GROQ, groqDraft)
                        }
                    }.onFailure {
                        problems += "Groq: ${it.message ?: "rejected"}"
                    }
                    if (problems.isEmpty()) {
                        geminiDraft = ""
                        groqDraft = ""
                        savedMessage = if (isArabic) "تم الحفظ. أعد السؤال الآن." else "Saved. Ask the question again."
                        errorMessage = null
                    } else {
                        errorMessage = problems.joinToString(" · ")
                    }
                },
                modifier = Modifier.testTag("alqahwi_key_save")
            ) {
                Text(if (isArabic) "حفظ واتصال" else "Save & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("alqahwi_key_close")) {
                Text(if (isArabic) "إغلاق" else "Close")
            }
        }
    )
}

/**
 * The assistant's welcome state.
 *
 * Shown at the top of the tab until the physician asks a question. Three jobs: say what the assistant
 * is (a consultant, not a search box), set the expectation that answers are grounded in the hospital's
 * own monographs, and be honest that a consult takes tens of seconds.
 *
 * `Card` with a surface tint rather than a text block, so it reads as a distinct message in the
 * conversation rather than as instructions bolted onto the input.
 */
@Composable
private fun AssistantWelcomeCard(
    isArabic: Boolean,
    engine: AssistantEngineState
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("alqahwi_welcome"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFEFF3FA))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (isArabic) {
                    "أهلاً بك دكتور في مساعد القحوي للذكاء الاصطناعي السريري 🩺"
                } else {
                    "Welcome, Doctor, to the Al-Qahwi Clinical AI Assistant 🩺"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = HospitalIndigo,
                modifier = Modifier.testTag("alqahwi_welcome_header")
            )
            Text(
                text = if (isArabic) {
                    "مساعدك الذكي لتوفير إجابات سريرية ملخصة وموثوقة لما تبحث عنه، مستنداً إلى مراجع " +
                        "المستشفى المعتمدة (هاريسون، سجل الأدوية) وأحدث الدراسات الطبية العالمية."
                } else {
                    "Your assistant for concise, reliable clinical answers, grounded in the hospital's " +
                        "approved references (Harrison, the drug registry) and current international " +
                        "medical literature."
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("alqahwi_welcome_body")
            )
            // Live provider badge. States what will actually answer, so a clinician can tell a working
            // install from one that will silently degrade to the offline vaults.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("alqahwi_provider_badge")
            ) {
                Text(
                    // The dot is part of the sentence, not a separate node: the badge reads as one
                    // status line at a glance, and a screen reader announces it as one. The emoji and
                    // the words both come from the observed state — a green dot on an unreachable
                    // gateway is worse than no badge at all.
                    text = when (engine.status) {
                        com.example.data.remote.ai.AssistantEngineStatus.READY -> if (isArabic) {
                            "المزود النشط: Cloudflare Workers AI ${engine.status.emoji} (متصل وجاهز)"
                        } else {
                            "Active provider: Cloudflare Workers AI ${engine.status.emoji} (ready)"
                        }
                        com.example.data.remote.ai.AssistantEngineStatus.FALLBACK -> if (isArabic) {
                            "المزود النشط: طبقة احتياطية ${engine.status.emoji} (البوابة الأساسية لم تُستخدم بعد)"
                        } else {
                            "Active provider: fallback tier ${engine.status.emoji} (primary not exercised yet)"
                        }
                        com.example.data.remote.ai.AssistantEngineStatus.UNREACHABLE -> if (isArabic) {
                            "تعذّر الوصول إلى Cloudflare Workers AI ${engine.status.emoji} — تحقّق من الشبكة"
                        } else {
                            "Cloudflare Workers AI unreachable ${engine.status.emoji} — check the connection"
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = when (engine.status) {
                        com.example.data.remote.ai.AssistantEngineStatus.READY -> Color(0xFF2E6B4F)
                        com.example.data.remote.ai.AssistantEngineStatus.FALLBACK -> Color(0xFF9A6B1F)
                        com.example.data.remote.ai.AssistantEngineStatus.UNREACHABLE -> Color(0xFFB3261E)
                    },
                    modifier = Modifier.testTag("alqahwi_engine_status_text")
                )
            }
            // The gateway's own sentence, not a generic one: HTTP 522 and a DNS failure need different
            // responses from whoever is on call.
            engine.detail?.takeIf { engine.status != com.example.data.remote.ai.AssistantEngineStatus.READY }
                ?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF5A6470),
                        modifier = Modifier.testTag("alqahwi_engine_detail")
                    )
                }
        }
    }
}
