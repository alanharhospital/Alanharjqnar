package com.example.data.remote.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** A photograph reduced to what the gateway is willing to read, plus what it took to get there. */
data class CompressedImage(
    val bytes: ByteArray,
    val mime: String = "image/jpeg",
    val width: Int,
    val height: Int,
    val quality: Int
) {
    val kilobytes: Int get() = (bytes.size + 1023) / 1024

    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/**
 * PR-018 — the phone-side half of "photograph it and let the consultant read it".
 *
 * ## Why compression happens here and not on the server
 *
 * A modern phone camera produces a 4–12 MB JPEG. Uploading that on a ward's 4G costs the clinician
 * hundreds of kilobytes of patience per tap, and the gateway refuses anything above 5 MB anyway
 * (`ClinicalVisionClient.MAX_IMAGE_BYTES`). The hospital's own budget for a readable report is
 * **1024 × 1024 at ~150–250 KB**: enough for a 12-lead tracing or a two-column biochemistry sheet to stay
 * legible, small enough that a photograph is uploaded in under a second on a bad connection.
 *
 * ## The three steps, each of which matters
 *
 * 1. **Bounds-only decode**, then `inSampleSize` — a 12 MP image is never fully decoded into memory
 *    (that is an 48 MB allocation and, on a low-end ward tablet, an OOM in the middle of a capture).
 * 2. **EXIF rotation** — the sensor writes the pixels sideways and the *label* sideways; without the
 *    rotation the model reads a rotated report, and rotated digits are misread digits.
 * 3. **A quality ladder, not a fixed quality** — a text-dense report compressed at 60 is unreadable,
 *    while a film compresses at 60 with no loss of meaning. The ladder starts high and stops at the first
 *    size that meets the budget, so quality is spent only where it is needed.
 *
 * ## What it refuses
 *
 * An unreadable URI returns `null` (the caller says so in a sentence). It never throws, never keeps the
 * file, and never uploads the original: the bytes returned are always re-encoded JPEG.
 */
object ClinicalImageCompressor {

    /** The long edge of the upload. 1024 is the hospital's stated budget (PR-018). */
    const val MAX_EDGE: Int = 1024

    /** The byte budget for one upload — the middle of the 150–250 KB band. */
    const val TARGET_BYTES: Int = 250_000

    /** Below this the ladder stops descending: a smaller file would stop being a readable report. */
    const val MIN_QUALITY: Int = 45

    /**
     * JPEG qualities tried in order, high to low.
     *
     * The first rung is **80** (PR-021): 80 is the quality the clinical camera contract names, and it is
     * also the point past which a radiograph gains nothing a reader can see — the extra bytes of 85 were
     * being spent on film grain. The ladder still descends when a text-dense lab sheet blows the byte
     * budget, because a readable 65 is worth more than an unreadable 80.
     */
    const val TOP_QUALITY: Int = 80

    /** JPEG qualities tried in order, high to low. */
    private val QUALITY_LADDER: IntArray = intArrayOf(TOP_QUALITY, 75, 65, 55, MIN_QUALITY)

    /**
     * The dimensions an image of [width] × [height] must become to fit a [maxEdge] box.
     *
     * Aspect ratio is preserved and neither side is ever zero — a 4000×1 panorama still yields a 1-pixel
     * high bitmap rather than an exception in `createScaledBitmap`.
     */
    fun scaledSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return width to height
        val factor = maxEdge.toDouble() / longest
        val scaledW = maxOf(1, Math.round(width * factor).toInt())
        val scaledH = maxOf(1, Math.round(height * factor).toInt())
        return scaledW to scaledH
    }

    /** The next quality to try after [current] fails the byte budget, or null when the ladder is spent. */
    fun nextQuality(current: Int): Int? {
        val index = QUALITY_LADDER.indexOfFirst { it <= current }
        val next = if (index < 0) 0 else index + 1
        return QUALITY_LADDER.getOrNull(next)
    }

    /** Power-of-two sub-sampling that keeps the decoded bitmap at or just above the target edge. */
    fun inSampleSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        if (width <= 0 || height <= 0 || maxEdge <= 0) return 1
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }

    /**
     * Reads [uri], rotates it upright, scales it into the 1024 box and re-encodes it as JPEG inside the
     * byte budget. Returns null only when the image cannot be read at all.
     */
    suspend fun compress(context: Context, uri: Uri, maxEdge: Int = MAX_EDGE): CompressedImage? =
        withContext(Dispatchers.IO) {
            runCatching {
                val original = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runCatching null
                if (original.isEmpty()) return@runCatching null

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(original, 0, original.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = inSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(original, 0, original.size, decodeOptions)
                    ?: return@runCatching null

                val upright = rotateForExif(decoded, exifOrientation(original))
                val (targetW, targetH) = scaledSize(upright.width, upright.height, maxEdge)
                val scaled = if (targetW == upright.width && targetH == upright.height) {
                    upright
                } else {
                    Bitmap.createScaledBitmap(upright, targetW, targetH, true).also {
                        if (it !== upright) upright.recycle()
                    }
                }

                var quality = QUALITY_LADDER.first()
                var output = encode(scaled, quality)
                while (output.size > TARGET_BYTES) {
                    val next = nextQuality(quality) ?: break
                    quality = next
                    output = encode(scaled, quality)
                }
                CompressedImage(
                    bytes = output,
                    width = scaled.width,
                    height = scaled.height,
                    quality = quality
                )
            }.getOrNull()
        }

    private fun encode(bitmap: Bitmap, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream(bitmap.width * bitmap.height / 4)
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return stream.toByteArray()
    }

    /** EXIF orientation from the original bytes; 1 (normal) when absent or unreadable. */
    fun exifOrientation(bytes: ByteArray): Int = runCatching {
        ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /** Applies the rotation/flip the EXIF tag describes. Returns the input when it is already upright. */
    fun rotateForExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        }.getOrDefault(bitmap)
    }
}
