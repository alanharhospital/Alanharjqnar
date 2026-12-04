package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.i18n.LocalAppStrings
import com.example.data.remote.CitationStyle
import com.example.data.remote.PdfDownloadService
import com.example.domain.model.ResearchArticle
import com.example.ui.theme.ClinicalMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Batch 56 & 59:
 * Built-in Native Android PdfRenderer Book Reader with pinch-to-zoom, zoom controls,
 * smooth page navigation, persistent last-read page memory, scientific citation dialog,
 * and direct FileProvider PDF sharing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppPdfBookReaderDialog(
    localPdfPath: String,
    article: ResearchArticle,
    onDismiss: () -> Unit,
    onDiscussWithAi: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val pdfService = remember(context) { PdfDownloadService(context) }

    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by rememberSaveable(localPdfPath) {
        mutableIntStateOf(pdfService.getSavedReaderPage(localPdfPath))
    }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showCitationDialog by remember { mutableStateOf(false) }

    BackHandler { onDismiss() }

    LaunchedEffect(localPdfPath, currentPage) {
        isRendering = true
        errorMessage = null
        withContext(Dispatchers.IO) {
            try {
                val file = File(localPdfPath)
                if (!file.exists()) {
                    errorMessage = if (strings.isArabic) "ملف PDF غير موجود على الجهاز." else "PDF file not found on device."
                    isRendering = false
                    return@withContext
                }
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        pageCount = total
                        if (total <= 0) {
                            errorMessage = if (strings.isArabic) "ملف PDF فارغ." else "PDF document has 0 pages."
                            isRendering = false
                            return@withContext
                        }
                        val validPage = currentPage.coerceIn(0, total - 1)
                        if (validPage != currentPage) {
                            currentPage = validPage
                        }
                        pdfService.saveReaderPage(localPdfPath, validPage)
                        renderer.openPage(validPage).use { page ->
                            val targetWidth = (page.width * 2).coerceIn(800, 2200)
                            val targetHeight = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetWidth)
                                .toInt().coerceIn(800, 3000)
                            val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            pageBitmap = bmp
                        }
                    }
                }
            } catch (e: Exception) {
                errorMessage = e.localizedMessage ?: "Failed to render PDF page."
            } finally {
                isRendering = false
            }
        }
    }

    DisposableEffect(localPdfPath) {
        onDispose {
            pdfService.saveReaderPage(localPdfPath, currentPage)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = article.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            if (pageCount > 0) {
                                Text(
                                    text = if (strings.isArabic) {
                                        "قارئ الكتب المدمج • صفحة ${currentPage + 1} من $pageCount"
                                    } else {
                                        "In-App Book Reader • Page ${currentPage + 1} of $pageCount"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_reader_close_btn")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Reader")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showCitationDialog = true },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_reader_cite_btn")
                        ) {
                            Icon(Icons.Filled.FormatQuote, contentDescription = "Cite Book")
                        }
                        IconButton(
                            onClick = { pdfService.sharePdfOrCitation(article, localPdfPath) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_reader_share_btn")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share PDF")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (currentPage > 0) {
                                        zoomScale = 1f; offsetX = 0f; offsetY = 0f
                                        currentPage -= 1
                                    }
                                },
                                enabled = currentPage > 0,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pdf_reader_prev_page_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "السابق" else "Prev")
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f)
                                        if (zoomScale == 1f) { offsetX = 0f; offsetY = 0f }
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom Out")
                                }
                                TextButton(
                                    onClick = { zoomScale = 1f; offsetX = 0f; offsetY = 0f }
                                ) {
                                    Text("${(zoomScale * 100).toInt()}%")
                                }
                                IconButton(
                                    onClick = { zoomScale = (zoomScale + 0.35f).coerceAtMost(3.5f) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom In")
                                }
                            }

                            Button(
                                onClick = {
                                    if (currentPage < pageCount - 1) {
                                        zoomScale = 1f; offsetX = 0f; offsetY = 0f
                                        currentPage += 1
                                    }
                                },
                                enabled = pageCount > 0 && currentPage < pageCount - 1,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pdf_reader_next_page_btn")
                            ) {
                                Text(if (strings.isArabic) "التالي" else "Next")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }

                        if (onDiscussWithAi != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onDiscussWithAi()
                                },
                                modifier = Modifier.fillMaxWidth().testTag("pdf_reader_discuss_ai_btn")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (strings.isArabic) "مناقشة هذا الكتاب/المرجع مع المساعد العلمي (AI)"
                                    else "Discuss Book / Reference with AI Scientific Assistant"
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color(0xFF1E242B))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                            zoomScale = newScale
                            if (newScale > 1f) {
                                offsetX = (offsetX + pan.x).coerceIn(-900f, 900f)
                                offsetY = (offsetY + pan.y).coerceIn(-1200f, 1200f)
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isRendering -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color.White)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (strings.isArabic) "جاري عرض الصفحة..." else "Rendering PDF page...",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    errorMessage != null -> {
                        Card(
                            modifier = Modifier.padding(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    pageBitmap != null -> {
                        val bmp = pageBitmap!!
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPage + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    }
                }
            }
        }
    }

    if (showCitationDialog) {
        ScientificCitationDialog(
            article = article,
            localPdfPath = localPdfPath,
            onDismiss = { showCitationDialog = false },
            onDiscussWithAi = onDiscussWithAi
        )
    }
}

/**
 * Batch 18:
 * Scientific Citation Generator Dialog supporting Vancouver, AMA, and APA / BibTeX formats
 * with one-click clipboard copy, FileProvider PDF/citation sharing, and AI discussion jump.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScientificCitationDialog(
    article: ResearchArticle,
    localPdfPath: String = "",
    onDismiss: () -> Unit,
    onDiscussWithAi: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val pdfService = remember(context) { PdfDownloadService(context) }

    var selectedStyle by rememberSaveable { mutableStateOf(CitationStyle.VANCOUVER) }
    var copiedNotice by remember { mutableStateOf(false) }

    val formattedCitation = remember(article, selectedStyle) {
        PdfDownloadService.formatCitation(article, selectedStyle)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FormatQuote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (strings.isArabic) "مولّد الاستشهاد العلمي (Citation Generator)" else "Scientific Citation Generator",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = article.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CitationStyle.entries.forEach { style ->
                        FilterChip(
                            selected = selectedStyle == style,
                            onClick = {
                                selectedStyle = style
                                copiedNotice = false
                            },
                            label = { Text(if (strings.isArabic) style.labelAr else style.labelEn) },
                            modifier = Modifier.testTag("citation_style_${style.name}")
                        )
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text(
                        text = formattedCitation,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = ClinicalMonoFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (copiedNotice) {
                    Text(
                        text = if (strings.isArabic) {
                            "تم نسخ الاستشهاد بصيغة (${selectedStyle.labelEn}) إلى الحافظة."
                        } else {
                            "Copied ${selectedStyle.labelEn} citation to clipboard."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(formattedCitation))
                            copiedNotice = true
                        },
                        modifier = Modifier.weight(1f).testTag("citation_copy_btn")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isArabic) "نسخ الاستشهاد" else "Copy Citation")
                    }
                    OutlinedButton(
                        onClick = { pdfService.sharePdfOrCitation(article, localPdfPath) },
                        modifier = Modifier.weight(1f).testTag("citation_share_btn")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isArabic) "مشاركة" else "Share")
                    }
                }

                if (onDiscussWithAi != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onDiscussWithAi()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("citation_discuss_ai_btn")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (strings.isArabic) "مناقشة هذا المرجع مع الذكاء الاصطناعي"
                            else "Discuss Reference with AI Assistant"
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isArabic) "إغلاق" else "Close")
            }
        }
    )
}
