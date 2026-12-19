package com.example.ui.labs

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
import com.example.domain.labs.LabField
import com.example.domain.labs.LabReportReader
import com.example.domain.labs.LabScanBinding
import com.example.domain.labs.LabScanResult
import com.example.domain.model.ClinicalCaseInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * PR-004 — the state machine behind the camera button.
 *
 * It lives in the screen that hosts the form, not inside a `LazyColumn` item, for one reason:
 * `rememberLauncherForActivityResult` must stay composed while the system camera is open. A launcher
 * inside a scrolling item is disposed the moment the item leaves the viewport, and the photograph comes
 * back to nobody — a bug that only appears on a real phone, in the middle of a ward round.
 *
 * The photograph is a patient document: it is written to the app cache, recognised on device, and
 * deleted when the review is applied, dismissed or fails.
 */
@Stable
class LabScanController internal constructor(
    private val scope: CoroutineScope
) {
    var phase by mutableStateOf<LabScanPhase>(LabScanPhase.Idle)
        private set

    /** Which rows are ticked. Nothing is written to the case until the clinician taps Apply. */
    var selected by mutableStateOf<Set<LabField>>(emptySet())
        private set

    private var appContext: Context? = null
    private var stagedTarget: PhotoTarget? = null
    private var activeTarget: PhotoTarget? = null
    private var currentInput: () -> ClinicalCaseInput = { ClinicalCaseInput() }

    /** Assigned by [rememberLabScanController]: the system camera and the system photo picker. */
    internal var requestCamera: () -> Unit = {}
    internal var requestGallery: () -> Unit = {}
    internal var clearScratch: () -> Unit = {}

    fun openCamera() = requestCamera()

    fun openGallery() = requestGallery()

    /** Camera result: `false` means the clinician cancelled — a normal outcome, not an error. */
    internal fun onCameraResult(captured: Boolean) {
        val target = stagedTarget
        stagedTarget = null
        if (!captured) {
            LabScanCapture.delete(target)
            activeTarget = null
            phase = LabScanPhase.Idle
            return
        }
        activeTarget = target
        val uri = target?.uri
        if (uri == null) {
            phase = LabScanPhase.Failed(OcrFailureKind.UNREADABLE_IMAGE, "")
            return
        }
        recognize(uri)
    }

    internal fun onPhotoPicked(uri: Uri?) {
        if (uri == null) return
        activeTarget = null
        recognize(uri)
    }

    /** Text pasted from the LIS export, or from the phone's own "copy text from photo". */
    fun readPastedText(text: String) {
        if (text.isBlank()) return
        open(text)
    }

    internal fun stage(target: PhotoTarget) {
        stagedTarget = target
    }

    private fun recognize(uri: Uri) {
        val context = appContext ?: run {
            phase = LabScanPhase.Failed(OcrFailureKind.ENGINE_ERROR, "")
            return
        }
        phase = LabScanPhase.Working
        selected = emptySet()
        scope.launch {
            when (val outcome = LabScanOcrEngine.recognize(context, uri)) {
                is OcrOutcome.Success -> open(outcome.text)
                is OcrOutcome.Failure -> fail(outcome.kind)
            }
        }
    }

    @Suppress("DEPRECATION") // deliberate: this is the offline fallback the deprecation note preserves.
    private fun open(text: String) {
        val result = LabReportReader.read(text)
        if (result.isEmpty) {
            fail(OcrFailureKind.NO_TEXT_FOUND)
            return
        }
        selected = LabScanBinding.defaultSelection(currentInput(), result)
        phase = LabScanPhase.Review(result = result, rawText = text, photoUri = activeTarget?.uri)
    }

    private fun fail(kind: OcrFailureKind) {
        LabScanCapture.delete(activeTarget)
        activeTarget = null
        phase = LabScanPhase.Failed(kind, "")
    }

    fun toggle(field: LabField) {
        selected = if (field in selected) selected - field else selected + field
    }

    /** Ticks every proposed row, conflicts included — the clinician asked for all of them. */
    fun selectAll() {
        val review = (phase as? LabScanPhase.Review) ?: return
        selected = review.result.proposals.map { it.field }.toSet()
    }

    fun clearSelection() {
        selected = emptySet()
    }

    /** Called by the screen after it has copied the ticked values into the case. */
    fun finish() {
        LabScanCapture.delete(activeTarget)
        activeTarget = null
        phase = LabScanPhase.Idle
        selected = emptySet()
    }

    fun dismiss() {
        LabScanCapture.delete(activeTarget)
        LabScanCapture.delete(stagedTarget)
        stagedTarget = null
        activeTarget = null
        clearScratch()
        phase = LabScanPhase.Idle
        selected = emptySet()
    }

    internal fun attach(context: Context) {
        appContext = context.applicationContext
    }

    internal fun bind(open: () -> ClinicalCaseInput) {
        currentInput = open
    }
}

sealed interface LabScanPhase {
    data object Idle : LabScanPhase

    /** On-device recognition is running. */
    data object Working : LabScanPhase

    data class Review(
        val result: LabScanResult,
        val rawText: String,
        val photoUri: Uri?
    ) : LabScanPhase

    data class Failed(val kind: OcrFailureKind, val detail: String) : LabScanPhase
}

/**
 * Creates the controller and the two activity-result launchers it needs.
 *
 * `caseInput` is read through `rememberUpdatedState`, so the conflict check that decides the default
 * ticks always sees the case as it is *now*, not as it was when the screen first composed.
 */
@Composable
fun rememberLabScanController(caseInput: ClinicalCaseInput): LabScanController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { LabScanController(scope) }
    val latestInput = rememberUpdatedState(caseInput)

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        controller.onCameraResult(captured)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        controller.onPhotoPicked(uri)
    }

    controller.attach(context)
    controller.bind { latestInput.value }
    controller.requestCamera = {
        val target = LabScanCapture.newPhotoTarget(context)
        if (target == null) {
            controller.onCameraResult(false)
        } else {
            controller.stage(target)
            takePicture.launch(target.uri)
        }
    }
    controller.requestGallery = {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    controller.clearScratch = { LabScanCapture.clear(context) }
    return controller
}
