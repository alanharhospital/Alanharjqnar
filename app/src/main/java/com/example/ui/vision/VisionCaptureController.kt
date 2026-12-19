package com.example.ui.vision

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.data.remote.ai.GatewayFailureText
import com.example.data.remote.vision.ClinicalImageCompressor
import com.example.data.remote.vision.ClinicalVisionClient
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.vision.VisionBindResult
import com.example.domain.vision.VisionKind
import com.example.domain.vision.VisionLabBinder
import com.example.domain.vision.VisionPrompts
import com.example.domain.vision.VisionReadingParser
import com.example.ui.labs.LabScanCapture
import com.example.ui.labs.PhotoTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PR-018 — one state machine behind every camera button that reads an image with the gateway.
 *
 * ## Why the launchers live up here, again
 *
 * They are created by `rememberLauncherForActivityResult` in the *hosting screen*, not inside a
 * `LazyColumn` item. The lesson is already in this codebase from PR-004: a launcher inside a scrolling
 * item is disposed when the item leaves the viewport, and the photograph comes back to nobody. The Case
 * Analyzer's sections and the assistant's input row are both items, so the controller is hoisted and
 * passed down.
 *
 * ## One controller, four jobs
 *
 * `LAB_TABLE`, `ECG` and `IMAGING` are *readings*: the answer is parsed and bound into the case form, and
 * the binding is handed to the host through [rememberVisionCaptureController]'s callback, so the host
 * always applies it to the case as it is *now*. `ASSISTANT` is an *attachment*: the compressed bytes are
 * kept and the question is asked with them; nothing is bound.
 *
 * ## What it never does
 *
 * It never keeps the original photograph (the cached capture file is deleted as soon as the bytes are
 * compressed), never writes to the case without the host's callback, and never shows an exception: every
 * failure is a sentence in [VisionCapturePhase.Failed].
 */
@Stable
class VisionCaptureController internal constructor(
    private val scope: CoroutineScope
) {
    var phase by mutableStateOf<VisionCapturePhase>(VisionCapturePhase.Idle)
        private set

    /** The compressed photograph attached to an Al-Qahwi question, if any. */
    var attachment by mutableStateOf<ByteArray?>(null)
        private set

    /** "1024×768 · 187 KB" — shown next to the attachment so the clinician knows what is being sent. */
    var attachmentLabel by mutableStateOf<String?>(null)
        private set

    /** True while a capture is being compressed or read. */
    var busy by mutableStateOf(false)
        private set

    private var pendingKind: VisionKind = VisionKind.LAB_TABLE
    private var appContext: Context? = null
    /** The capture file the system camera wrote. Deleted only after the bytes have been read. */
    private var captured: PhotoTarget? = null
    private var currentInput: () -> ClinicalCaseInput = { ClinicalCaseInput() }
    private var onApplied: (VisionBindResult) -> Unit = {}
    private var arabic: () -> Boolean = { true }

    internal var requestCamera: () -> Unit = {}
    internal var requestGallery: () -> Unit = {}

    /** Opens the system camera for [kind]. */
    fun capture(kind: VisionKind) {
        pendingKind = kind
        phase = VisionCapturePhase.Working(kind)
        requestCamera()
    }

    /** Opens the system photo picker for [kind] — for a report that is already on the phone. */
    fun pick(kind: VisionKind) {
        pendingKind = kind
        phase = VisionCapturePhase.Working(kind)
        requestGallery()
    }

    fun dismiss() {
        if (busy) return
        // A capture file that never reached `ingest` (a refused launcher, a failed bind) must not stay
        // in the cache: it is a photograph of a patient's report.
        LabScanCapture.delete(captured)
        captured = null
        phase = VisionCapturePhase.Idle
    }

    fun clearAttachment() {
        attachment = null
        attachmentLabel = null
    }

    internal fun onCameraResult(taken: Boolean, target: PhotoTarget?) {
        // The file is NOT deleted here. It is the only copy of the photograph, and the compressor has
        // not read it yet — deleting it at this point made every capture fail. It is deleted in the
        // `finally` of [ingest], or immediately when the clinician cancelled.
        if (!taken) {
            LabScanCapture.delete(target)
            phase = VisionCapturePhase.Idle
            return
        }
        val uri = target?.uri
        if (uri == null) {
            LabScanCapture.delete(target)
            phase = VisionCapturePhase.Failed(pendingKind, failureText())
            return
        }
        captured = target
        ingest(pendingKind, uri)
    }

    internal fun onPicked(uri: Uri?) {
        if (uri == null) {
            phase = VisionCapturePhase.Idle
            return
        }
        ingest(pendingKind, uri)
    }

    private fun ingest(kind: VisionKind, uri: Uri) {
        val context = appContext ?: run {
            phase = VisionCapturePhase.Failed(kind, failureText())
            return
        }
        phase = VisionCapturePhase.Working(kind)
        busy = true
        scope.launch {
            try {
                val image = ClinicalImageCompressor.compress(context, uri)
                if (image == null) {
                    phase = VisionCapturePhase.Failed(kind, failureText())
                    return@launch
                }
                if (kind == VisionKind.ASSISTANT) {
                    attachment = image.bytes
                    attachmentLabel = "${image.width}×${image.height} · ${image.kilobytes} KB"
                    phase = VisionCapturePhase.Idle
                    return@launch
                }
                val prompt = VisionPrompts.forKind(kind, arabic())
                // `interpret` blocks on HttpURLConnection; on the main dispatcher that is a
                // NetworkOnMainThreadException instead of an answer.
                val outcome = withContext(Dispatchers.IO) {
                    ClinicalVisionClient.interpret(prompt, image.bytes, image.mime)
                }
                when (outcome) {
                    is ClinicalVisionClient.Outcome.Answer -> {
                        val answer = outcome.text
                        val result = bind(kind, answer)
                        if (result.changedInput) onApplied(result)
                        phase = VisionCapturePhase.Done(kind, result, answer)
                    }
                    is ClinicalVisionClient.Outcome.Quota ->
                        phase = VisionCapturePhase.Failed(kind, GatewayFailureText.QUOTA_ARABIC)
                    is ClinicalVisionClient.Outcome.Licence ->
                        phase = VisionCapturePhase.Failed(kind, GatewayFailureText.LICENCE_ARABIC)
                    is ClinicalVisionClient.Outcome.Failed ->
                        phase = VisionCapturePhase.Failed(kind, failureText())
                }
            } finally {
                // The photograph is a patient document: once its bytes are in memory the scratch file
                // goes, whether the read succeeded or not.
                LabScanCapture.delete(captured)
                captured = null
                busy = false
            }
        }
    }

    /** Parses the answer and binds it to the case as it stands right now. */
    internal fun bind(kind: VisionKind, answer: String): VisionBindResult = when (kind) {
        VisionKind.LAB_TABLE ->
            VisionLabBinder.applyLabs(currentInput(), VisionReadingParser.parseLabs(answer))
        VisionKind.IMAGING ->
            VisionLabBinder.applyImaging(currentInput(), VisionReadingParser.parseImaging(answer))
        VisionKind.ECG ->
            VisionLabBinder.applyEcg(currentInput(), VisionReadingParser.parseEcg(answer))
        VisionKind.ASSISTANT -> VisionBindResult(currentInput())
    }

    private fun failureText(): String =
        if (arabic()) {
            "تعذّرت قراءة الصورة الآن. تحقّق من الاتصال، أو صوّر الورقة بإضاءة أفضل، أو أدخل القيم يدوياً."
        } else {
            "The image could not be read now. Check the connection, retake it in better light, or type the values."
        }

    internal fun attach(context: Context) {
        appContext = context.applicationContext
    }

    internal fun bindInput(open: () -> ClinicalCaseInput) {
        currentInput = open
    }

    internal fun bindLanguage(isArabic: () -> Boolean) {
        arabic = isArabic
    }

    internal fun bindApplied(apply: (VisionBindResult) -> Unit) {
        onApplied = apply
    }
}

/** What the UI draws. */
sealed interface VisionCapturePhase {
    data object Idle : VisionCapturePhase

    data class Working(val kind: VisionKind) : VisionCapturePhase

    data class Done(
        val kind: VisionKind,
        val result: VisionBindResult,
        val rawAnswer: String
    ) : VisionCapturePhase

    data class Failed(val kind: VisionKind, val message: String) : VisionCapturePhase
}

/**
 * Creates the controller and its two launchers.
 *
 * `caseInput` is read through `rememberUpdatedState`, so a capture that finishes after the clinician has
 * kept typing binds against the current case, never the one that existed when the camera opened.
 */
@Composable
fun rememberVisionCaptureController(
    caseInput: ClinicalCaseInput,
    isArabic: Boolean,
    onApplied: (VisionBindResult) -> Unit
): VisionCaptureController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { VisionCaptureController(scope) }
    val latestInput = rememberUpdatedState(caseInput)
    val latestArabic = rememberUpdatedState(isArabic)
    val latestApplied = rememberUpdatedState(onApplied)
    var staged by remember { mutableStateOf<PhotoTarget?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val target = staged
        staged = null
        controller.onCameraResult(captured, target)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        controller.onPicked(uri)
    }

    controller.attach(context)
    controller.bindInput { latestInput.value }
    controller.bindLanguage { latestArabic.value }
    controller.bindApplied { result -> latestApplied.value(result) }
    controller.requestCamera = {
        val target = LabScanCapture.newPhotoTarget(context)
        if (target == null) {
            controller.onCameraResult(false, null)
        } else {
            staged = target
            takePicture.launch(target.uri)
        }
    }
    controller.requestGallery = {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    return controller
}
