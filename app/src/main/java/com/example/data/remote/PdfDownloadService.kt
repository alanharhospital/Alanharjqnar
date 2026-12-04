package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.domain.model.LibraryItem
import com.example.domain.model.ResearchArticle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class CitationStyle(val labelEn: String, val labelAr: String) {
    VANCOUVER("Vancouver", "فانكوفر (Vancouver)"),
    AMA("AMA", "الجمعية الطبية الأمريكية (AMA)"),
    APA_BIBTEX("APA / BibTeX", "APA / BibTeX")
}

class PdfDownloadService(private val context: Context) {

    companion object {
        private const val PREFS_IMPORTED_BOOKS = "alanhar_imported_books_prefs"
        private const val KEY_IMPORTED_BOOKS_JSON = "imported_books_json_v1"
        private const val PREFS_READER_PROGRESS = "alanhar_pdf_reader_progress_prefs"

        private val GOOGLE_DRIVE_FILE_D_REGEX = Regex("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)")
        private val GOOGLE_DRIVE_ID_PARAM_REGEX = Regex("(?:drive|docs)\\.google\\.com/(?:open|uc)\\?(?:[^#]*&)?id=([a-zA-Z0-9_-]+)")

        /**
         * Batch 59 (Google Drive & Direct PDF Link Resolver):
         * Converts any Google Drive sharing URL (drive.google.com/file/d/{ID}/view or open?id={ID})
         * into a direct download URL (https://drive.google.com/uc?export=download&id={ID}).
         */
        fun resolveGoogleDriveAndDirectPdfUrl(url: String): String {
            val trimmed = url.trim()
            if (trimmed.isBlank()) return ""

            val fileDMatch = GOOGLE_DRIVE_FILE_D_REGEX.find(trimmed)
            if (fileDMatch != null) {
                val fileId = fileDMatch.groupValues[1]
                return "https://drive.google.com/uc?export=download&id=$fileId"
            }

            val paramMatch = GOOGLE_DRIVE_ID_PARAM_REGEX.find(trimmed)
            if (paramMatch != null) {
                val fileId = paramMatch.groupValues[1]
                return "https://drive.google.com/uc?export=download&id=$fileId"
            }

            if (trimmed.startsWith("10.") && trimmed.contains("/")) {
                return "https://doi.org/$trimmed"
            }

            return trimmed
        }

        /**
         * Batch 18 (Citation Generator):
         * Formats any ResearchArticle or imported Medical Book into Vancouver, AMA, or APA / BibTeX citation format.
         */
        fun formatCitation(article: ResearchArticle, style: CitationStyle): String {
            val cleanAuthors = article.authors.trim().ifBlank { "Al-Anhar Scientific Editorial Group" }
            val cleanTitle = article.title.trim().removeSuffix(".")
            val cleanJournal = article.journal.trim().ifBlank { "Al-Anhar Medical Reference Library" }
            val year = Regex("(19|20)\\d{2}").find(article.publicationDate)?.value
                ?: article.publicationDate.trim().ifBlank { "2026" }
            val doiPart = if (article.doi.isNotBlank()) " doi:${article.doi.trim()}." else ""
            val pmidPart = if (article.pmid.isNotBlank()) " PMID: ${article.pmid.trim()}." else ""
            val urlPart = if (article.publisherUrl.isNotBlank() && article.doi.isBlank()) {
                " Available from: ${article.publisherUrl.trim()}"
            } else ""

            return when (style) {
                CitationStyle.VANCOUVER -> {
                    "$cleanAuthors. $cleanTitle. $cleanJournal. $year;$doiPart$pmidPart$urlPart".trim()
                }
                CitationStyle.AMA -> {
                    val doiUrl = if (article.doi.isNotBlank()) " doi:${article.doi.trim()}" else urlPart
                    "$cleanAuthors. $cleanTitle. $cleanJournal. Published $year.$doiUrl".trim()
                }
                CitationStyle.APA_BIBTEX -> {
                    val firstAuthorKey = cleanAuthors.split(",", " ").firstOrNull { it.length >= 2 }
                        ?.lowercase()?.replace(Regex("[^a-z0-9]"), "") ?: "alanhar"
                    val citeKey = "${firstAuthorKey}${year}"
                    val apaLine = "$cleanAuthors ($year). $cleanTitle. $cleanJournal.${if (article.doi.isNotBlank()) " https://doi.org/${article.doi.trim()}" else urlPart}".trim()
                    val bibtexBlock = buildString {
                        appendLine("@article{$citeKey,")
                        appendLine("  author = {$cleanAuthors},")
                        appendLine("  title = {$cleanTitle},")
                        appendLine("  journal = {$cleanJournal},")
                        appendLine("  year = {$year}${if (article.doi.isNotBlank()) "," else ""}")
                        if (article.doi.isNotBlank()) {
                            appendLine("  doi = {${article.doi.trim()}}")
                        }
                        append("}")
                    }
                    "$apaLine\n\n$bibtexBlock"
                }
            }
        }

        fun formatAllCitations(article: ResearchArticle): Map<CitationStyle, String> {
            return CitationStyle.entries.associateWith { style -> formatCitation(article, style) }
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun pdfDir(): File {
        val dir = File(context.filesDir, "pdfs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun downloadLegalPdf(articleKey: String, pdfUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val resolvedUrl = resolveGoogleDriveAndDirectPdfUrl(pdfUrl)
                if (resolvedUrl.isBlank() || (!resolvedUrl.startsWith("https://") && !resolvedUrl.startsWith("http://"))) {
                    return@withContext Result.failure(IllegalArgumentException("No verified legal PDF URL available."))
                }
                val request = Request.Builder()
                    .url(resolvedUrl)
                    .header("User-Agent", "AlAnharScientificJournal/1.0")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Publisher returned HTTP ${response.code}"))
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    val body = response.body ?: return@withContext Result.failure(IllegalStateException("Empty PDF response"))
                    val bytes = body.bytes()
                    val hasPdfHeader = bytes.size >= 4 &&
                        bytes[0] == '%'.code.toByte() &&
                        bytes[1] == 'P'.code.toByte() &&
                        bytes[2] == 'D'.code.toByte() &&
                        bytes[3] == 'F'.code.toByte()
                    if (!contentType.contains("pdf", ignoreCase = true) && !hasPdfHeader) {
                        return@withContext Result.failure(IllegalStateException("URL did not return a direct PDF document."))
                    }
                    val safeName = articleKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_") + ".pdf"
                    val outFile = File(pdfDir(), safeName)
                    outFile.writeBytes(bytes)
                    Result.success(outFile.absolutePath)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Imports a PDF book or reference selected via ActivityResultContracts.OpenDocument()
     * (from Google Drive or device storage) into the app's local PDF library.
     */
    suspend fun importPdfFromUri(
        uri: Uri,
        customTitle: String = "",
        categoryTrack: String = "RESPIRATORY_CARE",
        authors: String = "Medical Book / Reference (Google Drive / Device)"
    ): Result<LibraryItem> = withContext(Dispatchers.IO) {
        try {
            val displayName = resolveDisplayName(uri).removeSuffix(".pdf").removeSuffix(".PDF")
            val finalTitle = customTitle.trim().ifBlank {
                displayName.ifBlank { "Imported Medical Book (${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())})" }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected PDF from Google Drive / storage."))

            val hasPdfHeader = bytes.size >= 4 &&
                bytes[0] == '%'.code.toByte() &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()
            if (!hasPdfHeader) {
                return@withContext Result.failure(IllegalArgumentException("Selected file is not a valid PDF document."))
            }

            val key = "book_drive_${System.currentTimeMillis()}"
            val safeName = key.replace(Regex("[^a-zA-Z0-9_\\-]"), "_") + ".pdf"
            val outFile = File(pdfDir(), safeName)
            outFile.writeBytes(bytes)

            val yearStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val sizeKb = (bytes.size / 1024).coerceAtLeast(1)
            val trackLabel = if (categoryTrack == "CRITICAL_CARE") "Critical Care & ICU Reference" else "Respiratory Care Reference"

            val item = LibraryItem(
                id = key,
                articleKey = key,
                title = finalTitle,
                authors = authors,
                journal = "Google Drive / Local Medical Book ($trackLabel)",
                publicationDate = yearStr,
                abstractText = "Imported medical reference book / PDF document ($finalTitle • ${sizeKb} KB). Available offline in the built-in Al-Anhar PDF Book Reader with AI Scientific Discussion & Citation support.",
                publicationType = "Book and Documents",
                sourceDatabase = "Google Drive / Device PDF",
                openAccess = true,
                fullTextAvailable = true,
                saved = true,
                bookmarked = true,
                readingStatus = "READING",
                localPdfPath = outFile.absolutePath,
                lastOpenedMillis = System.currentTimeMillis()
            )
            saveLocalImportedBook(item)
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Imports a medical book or reference from a Google Drive share link, direct PDF URL, or DOI link.
     */
    suspend fun importBookFromExternalLink(
        rawUrlOrDoi: String,
        customTitle: String,
        categoryTrack: String = "RESPIRATORY_CARE",
        authors: String = "External Medical Reference / Google Drive"
    ): Result<LibraryItem> = withContext(Dispatchers.IO) {
        try {
            val trimmedInput = rawUrlOrDoi.trim()
            if (trimmedInput.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter a valid Google Drive link, PDF URL, or DOI."))
            }
            val resolvedUrl = resolveGoogleDriveAndDirectPdfUrl(trimmedInput)
            val key = "book_link_${System.currentTimeMillis()}"
            val yearStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val trackLabel = if (categoryTrack == "CRITICAL_CARE") "Critical Care & ICU Reference" else "Respiratory Care Reference"
            val finalTitle = customTitle.trim().ifBlank {
                "Imported Medical Book / Reference ($yearStr)"
            }

            val downloadResult = if (resolvedUrl.startsWith("http://") || resolvedUrl.startsWith("https://")) {
                downloadLegalPdf(key, resolvedUrl)
            } else {
                Result.failure(IllegalArgumentException("Not an HTTP URL"))
            }

            val localPath = downloadResult.getOrNull().orEmpty()
            val extractedDoi = if (trimmedInput.startsWith("10.")) trimmedInput
            else Regex("(10\\.\\d{4,9}/[-._;()/:A-Za-z0-9]+)").find(trimmedInput)?.value.orEmpty()

            val isGoogleDrive = trimmedInput.contains("drive.google.com", ignoreCase = true) ||
                trimmedInput.contains("docs.google.com", ignoreCase = true)

            val item = LibraryItem(
                id = key,
                articleKey = key,
                title = finalTitle,
                authors = authors,
                journal = if (isGoogleDrive) "Google Drive Medical Book ($trackLabel)" else "External Reference ($trackLabel)",
                publicationDate = yearStr,
                abstractText = if (localPath.isNotBlank()) {
                    "Downloaded medical book/reference from ${if (isGoogleDrive) "Google Drive" else "direct link"} ($finalTitle). Stored on device for offline reading in the built-in PDF Book Reader."
                } else {
                    "Linked external medical reference ($finalTitle). Resolved URL: $resolvedUrl"
                },
                doi = extractedDoi,
                publicationType = "Book and Documents",
                sourceDatabase = if (isGoogleDrive) "Google Drive" else "External Link",
                publisherUrl = resolvedUrl,
                pdfUrl = if (localPath.isNotBlank() || resolvedUrl.endsWith(".pdf", true) || isGoogleDrive) resolvedUrl else "",
                openAccess = true,
                fullTextAvailable = true,
                saved = true,
                bookmarked = true,
                readingStatus = "READING",
                localPdfPath = localPath,
                lastOpenedMillis = System.currentTimeMillis()
            )
            saveLocalImportedBook(item)
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx).orEmpty() else ""
                } else ""
            }.orEmpty()
        } catch (_: Exception) {
            uri.lastPathSegment.orEmpty()
        }
    }

    fun getLocalImportedBooks(): List<LibraryItem> {
        return try {
            val prefs = context.getSharedPreferences(PREFS_IMPORTED_BOOKS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_IMPORTED_BOOKS_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<LibraryItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("articleKey")
                if (key.isBlank()) continue
                list.add(
                    LibraryItem(
                        id = obj.optString("id", key),
                        articleKey = key,
                        title = obj.optString("title"),
                        authors = obj.optString("authors"),
                        journal = obj.optString("journal"),
                        publicationDate = obj.optString("publicationDate"),
                        abstractText = obj.optString("abstractText"),
                        doi = obj.optString("doi"),
                        pmid = obj.optString("pmid"),
                        publicationType = obj.optString("publicationType", "Book and Documents"),
                        sourceDatabase = obj.optString("sourceDatabase", "Google Drive / Device PDF"),
                        publisherUrl = obj.optString("publisherUrl"),
                        pdfUrl = obj.optString("pdfUrl"),
                        openAccess = obj.optBoolean("openAccess", true),
                        fullTextAvailable = obj.optBoolean("fullTextAvailable", true),
                        saved = obj.optBoolean("saved", true),
                        bookmarked = obj.optBoolean("bookmarked", true),
                        favorite = obj.optBoolean("favorite", false),
                        readingStatus = obj.optString("readingStatus", "READING"),
                        personalNotes = obj.optString("personalNotes"),
                        localPdfPath = obj.optString("localPdfPath"),
                        lastOpenedMillis = obj.optLong("lastOpenedMillis", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLocalImportedBook(item: LibraryItem) {
        try {
            val existing = getLocalImportedBooks().filterNot { it.articleKey == item.articleKey }
            val updated = listOf(item) + existing
            persistLocalImportedBooks(updated)
        } catch (_: Exception) {
        }
    }

    fun removeLocalImportedBook(articleKey: String) {
        try {
            val updated = getLocalImportedBooks().filterNot { it.articleKey == articleKey }
            persistLocalImportedBooks(updated)
        } catch (_: Exception) {
        }
    }

    private fun persistLocalImportedBooks(items: List<LibraryItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("articleKey", item.articleKey)
                put("title", item.title)
                put("authors", item.authors)
                put("journal", item.journal)
                put("publicationDate", item.publicationDate)
                put("abstractText", item.abstractText)
                put("doi", item.doi)
                put("pmid", item.pmid)
                put("publicationType", item.publicationType)
                put("sourceDatabase", item.sourceDatabase)
                put("publisherUrl", item.publisherUrl)
                put("pdfUrl", item.pdfUrl)
                put("openAccess", item.openAccess)
                put("fullTextAvailable", item.fullTextAvailable)
                put("saved", item.saved)
                put("bookmarked", item.bookmarked)
                put("favorite", item.favorite)
                put("readingStatus", item.readingStatus)
                put("personalNotes", item.personalNotes)
                put("localPdfPath", item.localPdfPath)
                put("lastOpenedMillis", item.lastOpenedMillis)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_IMPORTED_BOOKS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_IMPORTED_BOOKS_JSON, arr.toString())
            .apply()
    }

    fun getSavedReaderPage(localPath: String): Int {
        if (localPath.isBlank()) return 0
        val prefs = context.getSharedPreferences(PREFS_READER_PROGRESS, Context.MODE_PRIVATE)
        return prefs.getInt("page_${localPath.hashCode()}", 0).coerceAtLeast(0)
    }

    fun saveReaderPage(localPath: String, pageIndex: Int) {
        if (localPath.isBlank()) return
        context.getSharedPreferences(PREFS_READER_PROGRESS, Context.MODE_PRIVATE)
            .edit()
            .putInt("page_${localPath.hashCode()}", pageIndex.coerceAtLeast(0))
            .apply()
    }

    fun openLocalPdf(localPath: String): Result<Unit> {
        return try {
            val file = File(localPath)
            if (!file.exists()) return Result.failure(IllegalStateException("Downloaded PDF file not found on device."))
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Open PDF").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Batch 59 (Secure PDF & Scientific Citation Sharing via FileProvider):
     * Shares the actual local PDF file via FileProvider along with its formatted scientific citation,
     * or falls back to sharing the summary + formatted citation if no local PDF file is present.
     */
    fun sharePdfOrCitation(article: ResearchArticle, localPath: String = ""): Result<Unit> {
        return try {
            val vancouverCitation = formatCitation(article, CitationStyle.VANCOUVER)
            val shareText = buildString {
                appendLine(article.title)
                appendLine("Citation (Vancouver): $vancouverCitation")
                if (article.publisherUrl.isNotBlank()) {
                    appendLine("Source: ${article.publisherUrl}")
                }
                appendLine("Shared via Al-Anhar Scientific Journal – Al-Anhar Specialized Hospital")
            }.trim()

            val file = if (localPath.isNotBlank()) File(localPath) else null
            if (file != null && file.exists()) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, article.title)
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(intent, "Share PDF Book / Reference").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            } else {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, article.title)
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(intent, "Share Scientific Citation").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteLocalPdf(localPath: String): Boolean {
        val file = File(localPath)
        return if (file.exists()) file.delete() else false
    }
}
