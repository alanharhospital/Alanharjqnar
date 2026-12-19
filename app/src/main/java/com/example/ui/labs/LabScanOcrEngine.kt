package com.example.ui.labs

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * PR-004 — the only file in the camera feature that touches the network-capable world, and it does
 * not touch the network.
 *
 * Google Play Services' text recognition runs the model **on the device**: the photograph of the
 * laboratory printout is decoded into an `InputImage`, recognised locally, and never uploaded — not to
 * Google, not to the Al-Anhar gateway. That matters more here than in any other screen of this app:
 * a lab printout carries the patient's name and MRN in its header, and the product rule is that a case
 * is de-identified before it leaves the phone.
 *
 * The model is *unbundled*, so it is downloaded by Play Services on first use. That introduces a real
 * failure state — "the model is still downloading" — which is surfaced as
 * [OcrFailureKind.MODEL_NOT_READY] with a sentence the clinician can act on, rather than as an empty
 * result that looks like "the photo had no text".
 */
object LabScanOcrEngine {

    /** Recognises Latin-script text on device. Arabic-script recognition is a known gap (see below). */
    suspend fun recognize(context: Context, uri: Uri): OcrOutcome {
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (error: Throwable) {
            return OcrOutcome.Failure(OcrFailureKind.UNREADABLE_IMAGE, error.message.orEmpty())
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val text = suspendCancellableCoroutine { continuation ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) continuation.resume(result.text)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                    .addOnCanceledListener {
                        if (continuation.isActive) continuation.cancel()
                    }
            }
            if (text.isBlank()) {
                OcrOutcome.Failure(OcrFailureKind.NO_TEXT_FOUND, "")
            } else {
                OcrOutcome.Success(text)
            }
        } catch (cancelled: CancellationException) {
            // Leaving the screen cancels the scan; that is not an engine failure and must not be
            // reported as one.
            throw cancelled
        } catch (error: Throwable) {
            OcrOutcome.Failure(classify(error), error.message.orEmpty())
        } finally {
            // TextRecognizer holds native resources; not closing it leaks the model per scan.
            runCatching { recognizer.close() }
        }
    }

    /**
     * Play Services reports "the model has not arrived yet" as an `MlKitException` whose message names
     * a download. Matching on the message is unlovely, but it is the only signal the public API gives,
     * and the two outcomes must not be conflated: one is fixed by connecting to the internet once, the
     * other by retaking the photo.
     */
    private fun classify(error: Throwable): OcrFailureKind {
        val message = (error.message ?: "").lowercase()
        return when {
            message.contains("download") || message.contains("not been downloaded") ||
                message.contains("model") -> OcrFailureKind.MODEL_NOT_READY
            else -> OcrFailureKind.ENGINE_ERROR
        }
    }
}

sealed interface OcrOutcome {
    data class Success(val text: String) : OcrOutcome
    data class Failure(val kind: OcrFailureKind, val detail: String) : OcrOutcome
}

enum class OcrFailureKind {
    /** The Play Services model is not on the device yet; it downloads on first use. */
    MODEL_NOT_READY,

    /** The image decoded but contained no recognised text (glare, blur, cropped header). */
    NO_TEXT_FOUND,

    /** The image could not be decoded at all. */
    UNREADABLE_IMAGE,

    /** Anything else the engine raised. */
    ENGINE_ERROR
}

/**
 * Camera plumbing that needs no CAMERA permission.
 *
 * The photo is taken by the *system* camera app (`ACTION_IMAGE_CAPTURE` through
 * `ActivityResultContracts.TakePicture`), so this app never opens the camera itself, never adds a
 * permission to the manifest, and cannot be used to capture anything the clinician did not frame.
 *
 * Files land in the app's own cache (`cache/lab_scan/`), which the existing FileProvider already
 * exposes for sharing (`<cache-path name="shared_cache" path="." />`). They are deleted as soon as the
 * review is applied or dismissed — a scanned report is a patient document, and the case is supposed to
 * hold numbers, not photographs.
 */
object LabScanCapture {

    private const val FOLDER = "lab_scan"

    fun newPhotoTarget(context: Context): PhotoTarget? = runCatching {
        val dir = File(context.cacheDir, FOLDER).apply { if (!exists()) mkdirs() }
        val file = File.createTempFile("scan_", ".jpg", dir)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        PhotoTarget(uri, file)
    }.getOrNull()

    fun delete(target: PhotoTarget?) {
        val file = target?.file ?: return
        runCatching { if (file.exists()) file.delete() }
    }

    /** Removes the whole scratch folder — called when a scan is finished with. */
    fun clear(context: Context) {
        runCatching { File(context.cacheDir, FOLDER).deleteRecursively() }
    }
}

data class PhotoTarget(val uri: Uri, val file: File)
