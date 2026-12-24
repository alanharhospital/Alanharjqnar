package com.example.ui.vision

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.ui.labs.LabScanCapture
import com.example.ui.labs.PhotoTarget

/**
 * PR-021 — the Case Analyzer's own photograph: one image that travels *with* the case sheet.
 *
 * ## Why it is not [VisionCaptureController]
 *
 * PR-018's controller is a *reader*: it takes a picture, asks the gateway about it, parses the answer and
 * binds the values into the form. This one is an **attachment**: it takes or picks a picture and keeps it,
 * untouched, so the case analyzer's own analysis can be asked *with* it. The two jobs differ in three ways
 * that matter — the attachment survives after the shutter, it is never parsed on its own, and the caller
 * decides when it is sent. Merging them would have made the reading flow depend on the case-analysis flow.
 *
 * ## Where the launchers live
 *
 * Hoisted into the hosting screen by [rememberCaseImageAttachment], above the `LazyColumn`, for the reason
 * PR-004 already established: a launcher created inside a scrolling item is disposed with the item, and the
 * photograph comes back to nobody. Here it matters more than usual — the case analyzer's input card scrolls
 * out of view while the clinician scrolls to read the labs.
 *
 * ## Hygiene of the capture file
 *
 * A capture is written to the app's private cache by [LabScanCapture.newPhotoTarget] through the existing
 * FileProvider, so no new authority and no new provider path are introduced. The scratch file of a capture
 * the clinician *replaced or removed* is deleted at once ([set] and [clear]) — a discarded photograph of a
 * patient's film should not wait for the OS to reclaim the cache.
 */
@Stable
class CaseImageAttachment internal constructor() {

    /** The image that will be sent with the next analysis, or `null` when there is none. */
    var uri by mutableStateOf<Uri?>(null)
        private set

    /** True while a capture target is being prepared (the camera is about to open). */
    var busy by mutableStateOf(false)
        private set

    /** Set when the camera target could not be created, so the press never fails silently. */
    var notice by mutableStateOf<String?>(null)
        private set

    internal var requestCamera: () -> Unit = {}
    internal var requestGallery: () -> Unit = {}
    private var staged: PhotoTarget? = null

    /** Opens the system camera. */
    fun capture() {
        notice = null
        busy = true
        requestCamera()
    }

    /** Opens the system photo picker — for a film or a report already on the phone. */
    fun pick() {
        notice = null
        requestGallery()
    }

    /** Removes the attachment and deletes its scratch file. */
    fun clear() {
        if (uri != null && uri == staged?.uri) LabScanCapture.delete(staged)
        staged = null
        uri = null
        notice = null
        busy = false
    }

    fun dismissNotice() {
        notice = null
    }

    /**
     * Called by the launchers when a picture really arrived.
     *
     * Replacing a capture deletes the previous scratch file at once, because the clinician has decided that
     * photograph is not the one they mean — keeping it in the cache until the next sweep would be keeping a
     * patient's film the clinician discarded.
     */
    internal fun set(target: PhotoTarget?, picked: Uri?) {
        busy = false
        if (staged != null && staged?.uri != target?.uri) LabScanCapture.delete(staged)
        staged = target
        uri = picked ?: target?.uri
        notice = null
    }

    /** The camera could not be prepared at all (no FileProvider target): say so, do not fail silently. */
    internal fun failed(isArabic: Boolean) {
        busy = false
        notice = if (isArabic) {
            "تعذّر تجهيز ملف الصورة. أعد المحاولة، أو اختر الصورة من المعرض."
        } else {
            "The image file could not be prepared. Try again, or pick the photo from the gallery."
        }
    }

    /** The clinician left the camera or the picker without choosing: keep whatever was attached. */
    internal fun cancelled() {
        busy = false
    }
}

/** The picker's MIME filter: an image, of any subtype the platform can decode. */
private const val IMAGE_MIME = "image/*"

/**
 * Creates the attachment holder and its two launchers: `TakePicture()` through the existing FileProvider,
 * and `GetContent()` filtered to the image MIME family, for a photograph already on the device.
 *
 * The MIME filter is a constant and not prose: a KDoc that spelled the filter out opened a nested block
 * comment (Kotlin nests them) and the file stopped parsing at the end of the header — the kind of mistake
 * that only a real Gradle compile finds.
 */
@Composable
fun rememberCaseImageAttachment(isArabic: Boolean): CaseImageAttachment {
    val context = LocalContext.current
    val holder = remember { CaseImageAttachment() }
    val latestArabic = rememberUpdatedState(isArabic)
    var staged by remember { mutableStateOf<PhotoTarget?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val target = staged
        staged = null
        if (taken) {
            holder.set(target = target, picked = null)
        } else {
            // Cancelled: the empty file is deleted, and whatever was attached stays attached.
            LabScanCapture.delete(target)
            holder.cancelled()
        }
    }

    val getContent = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { picked: Uri? ->
        if (picked == null) holder.cancelled() else holder.set(target = null, picked = picked)
    }

    holder.requestCamera = {
        val target = LabScanCapture.newPhotoTarget(context)
        if (target == null) {
            holder.failed(latestArabic.value)
        } else {
            staged = target
            takePicture.launch(target.uri)
        }
    }
    holder.requestGallery = { getContent.launch(IMAGE_MIME) }

    return holder
}
