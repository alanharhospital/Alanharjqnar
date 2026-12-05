package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppStrings
import com.example.core.i18n.LocalAppStrings
import com.example.data.remote.PdfDownloadService
import com.example.domain.model.LibraryItem
import com.example.domain.model.ResearchArticle
import com.example.domain.model.UiState
import com.example.domain.model.UserCollection
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.StatusPill
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    libraryState: UiState<List<LibraryItem>>,
    collectionsState: UiState<List<UserCollection>>,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onCreateCollection: (String, String) -> Unit,
    onOpenLocalPdf: (String) -> Unit,
    onDeleteLocalPdf: (LibraryItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfService = remember(context) { PdfDownloadService(context) }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var filterMode by rememberSaveable { mutableStateOf("ALL_SAVED") }
    var selectedCollectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateColDialog by remember { mutableStateOf(false) }
    var newColName by remember { mutableStateOf("") }
    var newColDesc by remember { mutableStateOf("") }

    var localImportedRefreshTick by remember { mutableIntStateOf(0) }
    var importFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var isImportingBook by remember { mutableStateOf(false) }

    var showAddLinkDialog by remember { mutableStateOf(false) }
    var linkUrlDraft by remember { mutableStateOf("") }
    var linkTitleDraft by remember { mutableStateOf("") }
    var linkAuthorsDraft by remember { mutableStateOf("") }
    var linkCategoryTrack by remember { mutableStateOf("RESPIRATORY_CARE") }

    var activeReaderPdfPath by remember { mutableStateOf<String?>(null) }
    var activeReaderArticle by remember { mutableStateOf<ResearchArticle?>(null) }
    var activeCitationArticle by remember { mutableStateOf<ResearchArticle?>(null) }
    var activeCitationPdfPath by remember { mutableStateOf("") }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isImportingBook = true
            importFeedbackMessage = null
            scope.launch {
                val res = pdfService.importPdfFromUri(
                    uri = uri,
                    categoryTrack = linkCategoryTrack
                )
                isImportingBook = false
                res.onSuccess { importedItem ->
                    localImportedRefreshTick++
                    onToggleBookmark(importedItem.toResearchArticle(), null)
                    importFeedbackMessage = if (strings.isArabic) {
                        "تم استيراد الكتاب/المرجع (${importedItem.title}) بنجاح من Google Drive / الجهاز وحفظه للقراءة دون اتصال."
                    } else {
                        "Successfully imported '${importedItem.title}' from Google Drive / device into your offline PDF library."
                    }
                    activeReaderPdfPath = importedItem.localPdfPath
                    activeReaderArticle = importedItem.toResearchArticle()
                }.onFailure { err ->
                    importFeedbackMessage = if (strings.isArabic) {
                        "تعذر استيراد ملف PDF: ${err.localizedMessage ?: "ملف غير صالح"}"
                    } else {
                        "Failed to import PDF: ${err.localizedMessage ?: "Invalid PDF file"}"
                    }
                }
            }
        }
    }

    val remoteItems = (libraryState as? UiState.Success)?.data.orEmpty()
    val localImportedBooks = remember(localImportedRefreshTick) {
        pdfService.getLocalImportedBooks()
    }
    val items = remember(remoteItems, localImportedBooks) {
        val byKey = LinkedHashMap<String, LibraryItem>()
        for (localItem in localImportedBooks) {
            byKey[localItem.articleKey] = localItem
        }
        for (remote in remoteItems) {
            val existingLocal = byKey[remote.articleKey]
            byKey[remote.articleKey] = if (existingLocal != null && remote.localPdfPath.isBlank()) {
                remote.copy(localPdfPath = existingLocal.localPdfPath)
            } else {
                remote
            }
        }
        byKey.values.toList()
    }

    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()
    val filteredSaved = remember(items, filterMode) {
        items.filter { item ->
            when (filterMode) {
                "BOOKMARKED" -> item.bookmarked
                "FAVORITES" -> item.favorite
                "UNREAD" -> item.saved && item.readingStatus == "UNREAD"
                "READING" -> item.saved && item.readingStatus == "READING"
                "READ" -> item.saved && item.readingStatus == "READ"
                else -> item.saved || item.bookmarked || item.favorite
            }
        }
    }
    val historyItems = remember(items) {
        items.filter { it.lastOpenedMillis > 0L }.sortedByDescending { it.lastOpenedMillis }
    }
    val downloadedPdfs = remember(items, localImportedRefreshTick) {
        items.filter { it.localPdfPath.isNotBlank() && File(it.localPdfPath).exists() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets()
            .imePadding()
    ) {
        // Phase 6 Batch 59: Top Action Bar for Google Drive / Device PDF Book Import & External Link Import
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (strings.isArabic) {
                        "منظومة الكتب الطبية والمراجع العالمية (Google Drive & PDF Library)"
                    } else {
                        "Medical Books & Global References (Google Drive & PDF Library)"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { openDocumentLauncher.launch(arrayOf("application/pdf")) },
                        enabled = !isImportingBook,
                        modifier = Modifier.weight(1f).testTag("library_import_drive_pdf_btn")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (strings.isArabic) "استيراد كتاب PDF من Google Drive / الجهاز"
                            else "Import PDF from Google Drive / Device",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    OutlinedButton(
                        onClick = { showAddLinkDialog = true },
                        enabled = !isImportingBook,
                        modifier = Modifier.weight(1f).testTag("library_add_link_pdf_btn")
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (strings.isArabic) "إضافة كتاب/مرجع عبر رابط (Google Drive / DOI / PDF)"
                            else "Add Book via Link (Drive / DOI / PDF)",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (isImportingBook) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (strings.isArabic) "جاري استيراد ومعالجة الكتاب الطبي..." else "Importing & verifying medical book PDF...",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                if (importFeedbackMessage != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = importFeedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { importFeedbackMessage = null }) {
                            Text("OK")
                        }
                    }
                }
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(if (strings.isArabic) "المحفوظات" else "Saved") },
                icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                modifier = Modifier.testTag("library_tab_saved")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(if (strings.isArabic) "المجلدات" else "Collections") },
                icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                modifier = Modifier.testTag("library_tab_collections")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(if (strings.isArabic) "السجل" else "History") },
                icon = { Icon(Icons.Filled.History, contentDescription = null) },
                modifier = Modifier.testTag("library_tab_history")
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text(if (strings.isArabic) "PDF الجهاز" else "Device PDFs") },
                icon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                modifier = Modifier.testTag("library_tab_pdfs")
            )
        }

        if (libraryState is UiState.Loading && localImportedBooks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> librarySavedTabItems(
                        strings = strings,
                        context = context,
                        pdfService = pdfService,
                        filterMode = filterMode,
                        filtered = filteredSaved,
                        onSelectFilter = { filterMode = it },
                        onOpenArticle = onOpenArticle,
                        onToggleBookmark = onToggleBookmark,
                        onOpenInAppReader = { path, art ->
                            activeReaderPdfPath = path
                            activeReaderArticle = art
                        },
                        onOpenCitation = { art, path ->
                            activeCitationArticle = art
                            activeCitationPdfPath = path
                        }
                    )
                    1 -> libraryCollectionsTabItems(
                        strings = strings,
                        collections = collections,
                        items = items,
                        selectedCollectionId = selectedCollectionId,
                        onToggleCollection = { colId ->
                            selectedCollectionId = if (selectedCollectionId == colId) null else colId
                        },
                        onShowCreateDialog = { showCreateColDialog = true },
                        onOpenArticle = onOpenArticle
                    )
                    2 -> libraryHistoryTabItems(
                        strings = strings,
                        context = context,
                        pdfService = pdfService,
                        history = historyItems,
                        onOpenArticle = onOpenArticle,
                        onToggleBookmark = onToggleBookmark,
                        onOpenInAppReader = { path, art ->
                            activeReaderPdfPath = path
                            activeReaderArticle = art
                        },
                        onOpenCitation = { art, path ->
                            activeCitationArticle = art
                            activeCitationPdfPath = path
                        }
                    )
                    else -> libraryDevicePdfTabItems(
                        strings = strings,
                        pdfService = pdfService,
                        downloaded = downloadedPdfs,
                        onOpenInAppReader = { path, art ->
                            activeReaderPdfPath = path
                            activeReaderArticle = art
                        },
                        onOpenExternalPdf = onOpenLocalPdf,
                        onOpenCitation = { art, path ->
                            activeCitationArticle = art
                            activeCitationPdfPath = path
                        },
                        onDiscussWithAi = onOpenArticle,
                        onDeleteLocalPdf = { item ->
                            pdfService.removeLocalImportedBook(item.articleKey)
                            onDeleteLocalPdf(item)
                            localImportedRefreshTick++
                        }
                    )
                }

                item(key = "library_copyright_footer") {
                    Spacer(Modifier.height(4.dp))
                    CopyrightFooter(
                        compact = true,
                        testTag = "library_copyright_footer"
                    )
                }
            }
        }
    }

    if (showAddLinkDialog) {
        AlertDialog(
            onDismissRequest = { showAddLinkDialog = false },
            title = {
                Text(
                    if (strings.isArabic) "إضافة كتاب أو مرجع عبر رابط (Google Drive / DOI / PDF)"
                    else "Add Medical Book / Reference via Link (Google Drive / DOI / PDF)"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = linkUrlDraft,
                        onValueChange = { linkUrlDraft = it },
                        label = {
                            Text(
                                if (strings.isArabic) "رابط Google Drive أو PDF مباشر أو DOI"
                                else "Google Drive Share Link, Direct PDF URL, or DOI"
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("library_link_url_input")
                    )
                    if (linkUrlDraft.contains("drive.google.com", ignoreCase = true)) {
                        val resolvedPreview = remember(linkUrlDraft) {
                            PdfDownloadService.resolveGoogleDriveAndDirectPdfUrl(linkUrlDraft)
                        }
                        Text(
                            text = if (strings.isArabic) "رابط التنزيل المباشر: $resolvedPreview" else "Direct Download URL: $resolvedPreview",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(
                        value = linkTitleDraft,
                        onValueChange = { linkTitleDraft = it },
                        label = { Text(if (strings.isArabic) "عنوان الكتاب أو المرجع الطبي" else "Book or Reference Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("library_link_title_input")
                    )
                    OutlinedTextField(
                        value = linkAuthorsDraft,
                        onValueChange = { linkAuthorsDraft = it },
                        label = { Text(if (strings.isArabic) "المؤلف / الجهة العلمية (اختياري)" else "Author / Organization (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (strings.isArabic) "التخصص السريري:" else "Specialty Track:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = linkCategoryTrack == "RESPIRATORY_CARE",
                            onClick = { linkCategoryTrack = "RESPIRATORY_CARE" },
                            label = { Text(if (strings.isArabic) "الرعاية التنفسية" else "Respiratory Care") }
                        )
                        FilterChip(
                            selected = linkCategoryTrack == "CRITICAL_CARE",
                            onClick = { linkCategoryTrack = "CRITICAL_CARE" },
                            label = { Text(if (strings.isArabic) "العناية المركزة" else "Critical Care & ICU") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val rawUrl = linkUrlDraft.trim()
                        val rawTitle = linkTitleDraft.trim()
                        val rawAuthors = linkAuthorsDraft.trim().ifBlank { "Google Drive / External Medical Reference" }
                        showAddLinkDialog = false
                        isImportingBook = true
                        scope.launch {
                            val res = pdfService.importBookFromExternalLink(
                                rawUrlOrDoi = rawUrl,
                                customTitle = rawTitle,
                                categoryTrack = linkCategoryTrack,
                                authors = rawAuthors
                            )
                            isImportingBook = false
                            res.onSuccess { item ->
                                localImportedRefreshTick++
                                onToggleBookmark(item.toResearchArticle(), null)
                                linkUrlDraft = ""
                                linkTitleDraft = ""
                                linkAuthorsDraft = ""
                                importFeedbackMessage = if (strings.isArabic) {
                                    "تمت إضافة (${item.title}) إلى مكتبتك الشخصية."
                                } else {
                                    "Added '${item.title}' to your personal library."
                                }
                                if (item.localPdfPath.isNotBlank() && File(item.localPdfPath).exists()) {
                                    activeReaderPdfPath = item.localPdfPath
                                    activeReaderArticle = item.toResearchArticle()
                                }
                            }.onFailure { err ->
                                importFeedbackMessage = err.localizedMessage ?: "Failed to import link."
                            }
                        }
                    },
                    enabled = linkUrlDraft.trim().isNotBlank(),
                    modifier = Modifier.testTag("library_link_confirm_btn")
                ) {
                    Text(if (strings.isArabic) "تنزيل وحفظ في المكتبة" else "Download & Save to Library")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddLinkDialog = false }) {
                    Text(if (strings.isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showCreateColDialog) {
        AlertDialog(
            onDismissRequest = { showCreateColDialog = false },
            title = { Text(if (strings.isArabic) "مجلد بحثي جديد" else "New Research Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newColName,
                        onValueChange = { newColName = it },
                        label = { Text(if (strings.isArabic) "اسم المجلد" else "Folder Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newColDesc,
                        onValueChange = { newColDesc = it },
                        label = { Text(if (strings.isArabic) "الوصف" else "Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateCollection(newColName, newColDesc)
                    newColName = ""
                    newColDesc = ""
                    showCreateColDialog = false
                }) {
                    Text(if (strings.isArabic) "إنشاء" else "Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateColDialog = false }) {
                    Text(if (strings.isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }

    val readerPath = activeReaderPdfPath
    val readerArt = activeReaderArticle
    if (!readerPath.isNullOrBlank() && readerArt != null) {
        InAppPdfBookReaderDialog(
            localPdfPath = readerPath,
            article = readerArt,
            onDismiss = {
                activeReaderPdfPath = null
                activeReaderArticle = null
                localImportedRefreshTick++
            },
            onDiscussWithAi = { onOpenArticle(readerArt) }
        )
    }

    val citationArt = activeCitationArticle
    if (citationArt != null) {
        ScientificCitationDialog(
            article = citationArt,
            localPdfPath = activeCitationPdfPath,
            onDismiss = {
                activeCitationArticle = null
                activeCitationPdfPath = ""
            },
            onDiscussWithAi = { onOpenArticle(citationArt) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.librarySavedTabItems(
    strings: AppStrings,
    context: Context,
    pdfService: PdfDownloadService,
    filterMode: String,
    filtered: List<LibraryItem>,
    onSelectFilter: (String) -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onOpenInAppReader: (String, ResearchArticle) -> Unit,
    onOpenCitation: (ResearchArticle, String) -> Unit
) {
    val filterOptions = listOf(
        "ALL_SAVED" to (if (strings.isArabic) "الكل" else "All Saved"),
        "BOOKMARKED" to (if (strings.isArabic) "الإشارات" else "Bookmarks"),
        "FAVORITES" to (if (strings.isArabic) "المفضلة" else "Favorites"),
        "UNREAD" to (if (strings.isArabic) "غير مقروء" else "Unread"),
        "READING" to (if (strings.isArabic) "قيد القراءة" else "Reading"),
        "READ" to (if (strings.isArabic) "مقروء" else "Read")
    )
    item(key = "lib_saved_filters") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filterOptions) { (code, label) ->
                FilterChip(
                    selected = filterMode == code,
                    onClick = { onSelectFilter(code) },
                    label = { Text(label) }
                )
            }
        }
    }
    if (filtered.isEmpty()) {
        item(key = "lib_saved_empty") {
            EmptyLibraryNote(
                if (strings.isArabic) "مكتبتك فارغة حالياً. احفظ الأبحاث أو استورد كتب PDF من Google Drive لتظهر هنا حتى بدون إنترنت."
                else "No saved articles or imported books in this filter yet. Import a PDF book from Google Drive or bookmark publications."
            )
        }
    } else {
        items(filtered, key = { "lib_${it.articleKey}" }) { item ->
            val art = item.toResearchArticle()
            val hasLocalPdf = item.localPdfPath.isNotBlank() && File(item.localPdfPath).exists()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ResearchArticleCard(
                    article = art,
                    isBookmarked = item.bookmarked,
                    onClick = { onOpenArticle(art) },
                    onToggleBookmark = { onToggleBookmark(art, item) },
                    onShare = { pdfService.sharePdfOrCitation(art, item.localPdfPath) }
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasLocalPdf) {
                        val savedPage = pdfService.getSavedReaderPage(item.localPdfPath)
                        Button(
                            onClick = { onOpenInAppReader(item.localPdfPath, art) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("lib_open_inapp_reader_${item.articleKey}")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (strings.isArabic) {
                                    "قارئ الكتب المدمج${if (savedPage > 0) " (ص ${savedPage + 1})" else ""}"
                                } else {
                                    "In-App Book Reader${if (savedPage > 0) " (p.${savedPage + 1})" else ""}"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenCitation(art, item.localPdfPath) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("lib_cite_button_${item.articleKey}")
                    ) {
                        Icon(Icons.Filled.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "استشهاد (Cite)" else "Cite", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { pdfService.sharePdfOrCitation(art, item.localPdfPath) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("lib_share_pdf_button_${item.articleKey}")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hasLocalPdf) (if (strings.isArabic) "مشاركة PDF" else "Share PDF")
                            else (if (strings.isArabic) "مشاركة مع استشهاد" else "Share Citation"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.libraryCollectionsTabItems(
    strings: AppStrings,
    collections: List<UserCollection>,
    items: List<LibraryItem>,
    selectedCollectionId: String?,
    onToggleCollection: (String) -> Unit,
    onShowCreateDialog: () -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit
) {
    item(key = "lib_create_collection") {
        Button(
            onClick = onShowCreateDialog,
            modifier = Modifier.fillMaxWidth().testTag("create_collection_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(if (strings.isArabic) "إنشاء مجلد جديد" else "Create New Collection")
        }
    }
    items(collections, key = { it.id.ifBlank { it.name } }) { col ->
        val count = items.count { col.id in it.collectionIds }
        val expanded = selectedCollectionId == col.id
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleCollection(col.id) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(col.name, style = MaterialTheme.typography.titleSmall)
                        if (col.description.isNotBlank()) {
                            Text(col.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    StatusPill("$count", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (expanded) {
                    val colArticles = items.filter { col.id in it.collectionIds }
                    Spacer(Modifier.height(10.dp))
                    if (colArticles.isEmpty()) {
                        Text(
                            text = if (strings.isArabic) "لا توجد أبحاث في هذا المجلد." else "No articles assigned to this folder yet.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        colArticles.forEach { libItem ->
                            Text(
                                text = "• ${libItem.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArticle(libItem.toResearchArticle()) }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.libraryHistoryTabItems(
    strings: AppStrings,
    context: Context,
    pdfService: PdfDownloadService,
    history: List<LibraryItem>,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onOpenInAppReader: (String, ResearchArticle) -> Unit,
    onOpenCitation: (ResearchArticle, String) -> Unit
) {
    if (history.isEmpty()) {
        item(key = "lib_history_empty") {
            EmptyLibraryNote(
                if (strings.isArabic) "سجل القراءة فارغ." else "Your reading history will appear here automatically as you open publications."
            )
        }
    } else {
        items(history, key = { "hist_${it.articleKey}" }) { item ->
            val art = item.toResearchArticle()
            val hasLocalPdf = item.localPdfPath.isNotBlank() && File(item.localPdfPath).exists()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ResearchArticleCard(
                    article = art,
                    isBookmarked = item.bookmarked,
                    onClick = { onOpenArticle(art) },
                    onToggleBookmark = { onToggleBookmark(art, item) },
                    onShare = { pdfService.sharePdfOrCitation(art, item.localPdfPath) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasLocalPdf) {
                        Button(
                            onClick = { onOpenInAppReader(item.localPdfPath, art) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "قارئ الكتب المدمج" else "In-App Reader", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenCitation(art, item.localPdfPath) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "استشهاد (Cite)" else "Cite", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.libraryDevicePdfTabItems(
    strings: AppStrings,
    pdfService: PdfDownloadService,
    downloaded: List<LibraryItem>,
    onOpenInAppReader: (String, ResearchArticle) -> Unit,
    onOpenExternalPdf: (String) -> Unit,
    onOpenCitation: (ResearchArticle, String) -> Unit,
    onDiscussWithAi: (ResearchArticle) -> Unit,
    onDeleteLocalPdf: (LibraryItem) -> Unit
) {
    item(key = "lib_pdf_banner") {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Text(
                text = if (strings.isArabic)
                    "مكتبة الكتب وملفات PDF المحلية: تشمل الكتب المستوردة من Google Drive أو الجهاز والأبحاث المنزلة، مع قارئ PDF مدمج يحفظ آخر صفحة ومولّد استشهاد علمي."
                else
                    "On-Device Books & PDF Library: Includes books imported from Google Drive/device and downloaded Open Access PDFs, with built-in PdfRenderer reader (resumes last page) & Citation Generator.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
    if (downloaded.isEmpty()) {
        item(key = "lib_pdf_empty") {
            EmptyLibraryNote(
                if (strings.isArabic) "لم تقم بتنزيل أو استيراد أي كتب PDF بعد. استخدم زر «استيراد كتاب PDF من Google Drive / الجهاز» أعلاه."
                else "No downloaded or imported PDF books on device yet. Use 'Import PDF from Google Drive / Device' above."
            )
        }
    } else {
        items(downloaded, key = { "pdf_${it.articleKey}" }) { item ->
            val file = File(item.localPdfPath)
            val sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
            val savedPage = pdfService.getSavedReaderPage(item.localPdfPath)
            val art = item.toResearchArticle()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            if (item.authors.isNotBlank()) {
                                Text(
                                    item.authors,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill("Stored on Device • ${sizeKb} KB", OpenAccessEmeraldBg, OpenAccessEmerald)
                                if (savedPage > 0) {
                                    StatusPill(
                                        if (strings.isArabic) "آخر صفحة: ${savedPage + 1}" else "Last Page: ${savedPage + 1}",
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { onDeleteLocalPdf(item) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete PDF", tint = MaterialTheme.colorScheme.error)
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { onOpenInAppReader(item.localPdfPath, art) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("pdf_tab_inapp_reader_${item.articleKey}")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "قراءة في القارئ المدمج" else "Read in Built-in Reader")
                        }
                        OutlinedButton(
                            onClick = { onOpenCitation(art, item.localPdfPath) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("pdf_tab_cite_${item.articleKey}")
                        ) {
                            Icon(Icons.Filled.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "استشهاد (Cite)" else "Cite")
                        }
                        OutlinedButton(
                            onClick = { pdfService.sharePdfOrCitation(art, item.localPdfPath) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("pdf_tab_share_${item.articleKey}")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "Share PDF" else "Share PDF")
                        }
                        OutlinedButton(
                            onClick = { onDiscussWithAi(art) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("pdf_tab_discuss_ai_${item.articleKey}")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isArabic) "مناقشة مع AI" else "Discuss with AI")
                        }
                        TextButton(
                            onClick = { onOpenExternalPdf(item.localPdfPath) }
                        ) {
                            Text(if (strings.isArabic) "تطبيق خارجي" else "External App")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryNote(message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(18.dp))
    }
}
