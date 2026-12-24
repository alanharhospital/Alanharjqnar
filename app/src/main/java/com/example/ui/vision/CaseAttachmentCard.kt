package com.example.ui.vision

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.vision.CaseVisionPrompt

/**
 * PR-021 — the photograph that travels with the case sheet, drawn inside the Case Input card.
 *
 * ## Why the preview is the whole point
 *
 * A clinician will not send a radiograph they cannot see. The image is shown at 180 dp, fitted whole (never
 * cropped — a cropped distal radius looks like a different fracture), with a one-line note that it is
 * compressed to [CaseVisionPrompt.MAX_IMAGE_EDGE] px at [CaseVisionPrompt.JPEG_QUALITY] % before it leaves
 * the phone. That note is not decoration: the app's contract is that the clinician knows exactly what is
 * being uploaded, and an unlabelled upload is the one thing this product does not do.
 *
 * ## Why two buttons and not a menu
 *
 * "Camera" is for the film in the light box in front of the clinician; "Gallery" is for the report the
 * patient brought on paper, already photographed by a colleague. Both are one tap, and neither opens a
 * screen the clinician has to come back from. Replace and remove sit next to the preview once there is an
 * image, so the correction is where the mistake is visible.
 *
 * The card is deliberately *inline*: no dialog, no bottom sheet, no scrim. A modal here would fight the
 * keyboard (PR-019's lesson) and hide the case the photograph belongs to.
 */
@Composable
fun CaseAttachmentCard(
    uri: Uri?,
    busy: Boolean,
    isArabic: Boolean,
    onCapture: () -> Unit,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    notice: String? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag("case_attachment_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) {
                        "صورة الشعاع / الورقة المخبرية / التقرير مع الحالة"
                    } else {
                        "Radiograph / lab sheet / report with this case"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
            }

            if (uri == null) {
                Text(
                    text = if (isArabic) {
                        "تُضغط الصورة إلى ${CaseVisionPrompt.MAX_IMAGE_EDGE} بكسل بجودة " +
                            "${CaseVisionPrompt.JPEG_QUALITY}٪ قبل الإرسال، ويُقرأ التصنيف من الصورة نفسها."
                    } else {
                        "Compressed to ${CaseVisionPrompt.MAX_IMAGE_EDGE} px at " +
                            "${CaseVisionPrompt.JPEG_QUALITY} % before upload; the classification is read from the image."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onCapture,
                        enabled = !busy,
                        modifier = Modifier.testTag("case_attachment_camera")
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "الكاميرا" else "Camera")
                    }
                    OutlinedButton(
                        onClick = onPick,
                        enabled = !busy,
                        modifier = Modifier.testTag("case_attachment_gallery")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "المعرض" else "Gallery")
                    }
                }
            } else {
                AsyncImage(
                    model = uri,
                    contentDescription = if (isArabic) "الصورة المرفقة بالحالة" else "Image attached to the case",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("case_attachment_preview")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isArabic) {
                            "مرفقة — تُرسل مع التحليل · ${CaseVisionPrompt.MAX_IMAGE_EDGE}px · " +
                                "${CaseVisionPrompt.JPEG_QUALITY}٪"
                        } else {
                            "Attached — sent with the analysis · ${CaseVisionPrompt.MAX_IMAGE_EDGE}px · " +
                                "${CaseVisionPrompt.JPEG_QUALITY} %"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onPick,
                        enabled = !busy,
                        modifier = Modifier.testTag("case_attachment_replace")
                    ) {
                        Text(if (isArabic) "استبدال" else "Replace")
                    }
                    TextButton(
                        onClick = onRemove,
                        enabled = !busy,
                        modifier = Modifier.testTag("case_attachment_remove")
                    ) {
                        Text(if (isArabic) "إزالة" else "Remove")
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("case_attachment_busy"))
            }
            if (!notice.isNullOrBlank()) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
