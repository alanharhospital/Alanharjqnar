package com.example.data.remote.ai

import com.example.core.clinical.ClinicalTopicFamily
import com.example.domain.clinical.ClinicalVaultEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads textbook decks that are dropped into `assets/clinical_knowledge/` at build time.
 *
 * ## The requirement this answers
 *
 * Adding Nelson or Oxford in the future must not mean editing a hash-locked Kotlin file, re-baselining
 * the gate, or migrating Room. So the books are **data**: one JSON file per book, read at runtime,
 * converted into the same [ClinicalVaultEntry] rows the shipped Harrison/Mandell deck produces, and
 * merged into the assistant's grounding pool. Nothing in this class knows any specific book.
 *
 * ## Why files and not one big JSON
 *
 * One file per title means a future ingestion is a single added asset with no merge conflict, and a
 * malformed file can be dropped without taking the rest of the pool down: each file is parsed inside
 * its own `runCatching`, and a failure is counted and reported rather than thrown. A book that fails to
 * parse degrades to "this book is not available"; it never degrades the assistant.
 *
 * ## Schema (all keys except `entries` optional)
 *
 * ```json
 * {
 *   "bookId": "nelson_pediatrics_22e",
 *   "bookTitle": "Nelson Textbook of Pediatrics (22nd Edition)",
 *   "publisher": "Elsevier",
 *   "edition": "22",
 *   "publicationYear": 2024,
 *   "family": "PEDIATRIC",
 *   "entries": [
 *     {
 *       "id": "nelson_kawasaki",
 *       "titleEn": "Kawasaki disease",
 *       "titleAr": "داء كاواساكي",
 *       "chapterReference": "Ch. 176",
 *       "topicKeys": ["kawasaki", "mucocutaneous lymph node", "كاواساكي"],
 *       "protocolEn": "IVIG 2 g/kg ...",
 *       "protocolAr": "غلوبيولين وريدي 2 غم/كغم ...",
 *       "differentialsEn": ["..."],
 *       "differentialsAr": ["..."],
 *       "investigationsEn": ["..."],
 *       "investigationsAr": ["..."],
 *       "evidenceCertainty": "GRADE B (Textbook)"
 *     }
 *   ]
 * }
 * ```
 *
 * Markdown is accepted as a fallback: `# Title` becomes an entry title, `Key: value` becomes a
 * protocol line. That is deliberately minimal — it exists so a chapter export can be dropped in
 * without a JSON tool, not as a general parser.
 *
 * ## Honest limits
 *
 * An entry with a blank protocol in both languages is dropped: a title with no content would render as
 * an empty Section 1 and would be indistinguishable from "no monograph matched". A `family` the enum
 * does not know also drops the file, because a mis-familied row is exactly the cross-family leak the
 * scope guard exists to prevent.
 */
object DynamicKnowledgeIngestion {

    /** The directory, relative to the APK's asset root. */
    const val ASSET_DIR: String = "clinical_knowledge"

    /** How many entries one book may contribute to a single retrieval. */
    private const val MAX_ENTRIES_PER_BOOK = 40

    /** A book that was read, and what happened to it. */
    data class LoadedBook(
        val assetPath: String,
        val bookTitle: String,
        val publisher: String,
        val edition: String,
        val publicationYear: Long,
        val entries: List<ClinicalVaultEntry>
    )

    /** The whole pool, plus the files that were skipped on purpose and the ones that could not be read. */
    data class Pool(
        val books: List<LoadedBook> = emptyList(),
        val failedAssets: List<String> = emptyList(),
        /**
         * PR-023 — documents that belong to another reader.
         *
         * `assets/clinical_knowledge/` now holds two kinds of file: pearl decks (this reader) and hospital
         * capsule documents (`schema: alanhar.hospital-capsule.v1`, indexed by
         * [com.example.core.clinical.HospitalCapsuleIndex] because a citation needs a `capsule_id`, not a
         * pearl row). A capsule document is not a broken pearl deck, so it is listed here rather than in
         * [failedAssets] — the distinction is the difference between "the ward should worry" and "another
         * reader owns this".
         */
        val skippedAssets: List<String> = emptyList()
    ) {
        val entries: List<ClinicalVaultEntry> get() = books.flatMap { it.entries }
        val isEmpty: Boolean get() = entries.isEmpty()
        val bookTitles: List<String> get() = books.map { it.bookTitle }
    }

    /**
     * Reads the pool from raw (name → content) pairs.
     *
     * Pure: no Android, no file system, so the whole reader is exercisable in the headless suite with
     * three inline strings. The Android side only lists the asset names.
     */
    fun parse(assets: Map<String, String>): Pool {
        val books = mutableListOf<LoadedBook>()
        val failed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        assets.toSortedMap().forEach { (path, content) ->
            if (isCapsuleDocument(content)) {
                skipped += path
                return@forEach
            }
            val book = runCatching {
                if (path.endsWith(".md", ignoreCase = true)) parseMarkdown(path, content)
                else parseJson(path, content)
            }.getOrNull()
            if (book == null) failed += path else books += book
        }
        return Pool(books = books, failedAssets = failed, skippedAssets = skipped)
    }

    /**
     * True for a hospital capsule document (`"schema": "alanhar.hospital-capsule.v1"`).
     *
     * Deliberately a schema test, not a filename test: renaming a capsule file must not make it look like a
     * corrupt textbook, and renaming a textbook must not make it disappear into this branch.
     */
    private fun isCapsuleDocument(content: String): Boolean =
        runCatching { JSONObject(content).optString("schema") }.getOrDefault("")
            .startsWith(CAPSULE_SCHEMA_PREFIX, ignoreCase = true)

    private const val CAPSULE_SCHEMA_PREFIX = "alanhar.hospital-capsule"

    private fun parseJson(path: String, content: String): LoadedBook? {
        val root = JSONObject(content)
        val bookTitle = root.optString("bookTitle").ifBlank { root.optString("bookId") }
        if (bookTitle.isBlank()) return null
        val publisher = root.optString("publisher").ifBlank {
            root.optString("sourceBook").ifBlank { bookTitle }
        }
        val edition = root.optString("edition")
        val year = root.optString("publicationYear").toLongOrNull()
            ?: root.optDouble("publicationYear", 0.0).toLong()
        val family = familyOf(root.optString("family")) ?: return null
        val entriesJson: JSONArray = root.optJSONArray("entries") ?: JSONArray()

        val entries = mutableListOf<ClinicalVaultEntry>()
        for (i in 0 until minOf(entriesJson.length(), MAX_ENTRIES_PER_BOOK)) {
            val o = entriesJson.optJSONObject(i) ?: continue
            val entry = toEntry(o, path, bookTitle, publisher, edition, year, family) ?: continue
            entries += entry
        }
        if (entries.isEmpty()) return null
        return LoadedBook(path, bookTitle, publisher, edition, year.takeIf { it > 0 } ?: 0L, entries)
    }

    private fun toEntry(
        o: JSONObject,
        path: String,
        bookTitle: String,
        publisher: String,
        edition: String,
        year: Long,
        family: ClinicalTopicFamily
    ): ClinicalVaultEntry? {
        val titleEn = o.optString("titleEn").ifBlank { o.optString("title") }
        val protocolEn = o.optString("protocolEn").ifBlank { o.optString("protocol") }
        val protocolAr = o.optString("protocolAr")
        // A heading with nothing under it is not evidence: it would render an empty Section 1.
        if (titleEn.isBlank() || (protocolEn.isBlank() && protocolAr.isBlank())) return null

        val id = o.optString("id").ifBlank {
            "$path#${titleEn.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
        }
        val chapter = o.optString("chapterReference").ifBlank { o.optString("chapter") }
        // The chapter is part of the citation the model is told to quote verbatim, so an empty one is
        // replaced with the book + entry rather than left blank.
        val chapterReference = chapter.ifBlank { "$bookTitle — $titleEn" }
        val sourceBook = buildString {
            append(publisher)
            if (edition.isNotBlank()) append(" ($edition edition)")
            if (year > 0) append(", $year")
        }

        return ClinicalVaultEntry(
            id = id,
            titleEn = titleEn,
            titleAr = o.optString("titleAr").ifBlank { titleEn },
            sourceBook = sourceBook,
            chapterReference = chapterReference,
            family = family,
            specialtySection = o.optString("specialtySection").ifBlank { family.name },
            organization = o.optString("organization").ifBlank { publisher },
            publicationYear = if (year > 0) year else 0L,
            topicKeys = strings(o.optJSONArray("topicKeys")).ifEmpty {
                listOf(titleEn.lowercase())
            },
            therapeuticProtocolEn = protocolEn,
            therapeuticProtocolAr = protocolAr,
            differentialsEn = strings(o.optJSONArray("differentialsEn")),
            differentialsAr = strings(o.optJSONArray("differentialsAr")),
            investigationsEn = strings(o.optJSONArray("investigationsEn")),
            investigationsAr = strings(o.optJSONArray("investigationsAr")),
            evidenceCertainty = o.optString("evidenceCertainty").ifBlank { "Textbook (dynamic deck)" }
        )
    }

    /**
     * Minimal Markdown reader: `# Heading` starts an entry, `Key: value` inside it becomes a protocol
     * line, and a second `## ` heading becomes a differential.
     */
    private fun parseMarkdown(path: String, content: String): LoadedBook? {
        val lines = content.lines()
        val bookTitle = lines.firstOrNull { it.startsWith("# ") }
            ?.removePrefix("# ")?.trim()
            .orEmpty()
            .ifBlank { path.substringAfterLast('/').substringBeforeLast('.') }
        val year = lines.firstOrNull { it.contains("publicationYear", true) }
            ?.substringAfter(':')?.trim()?.toLongOrNull()
        // A `family:` line that names something the enum does not know drops the file, exactly as the
        // JSON reader does and exactly as the class doc claims. The old fallback to INFECTIOUS made a
        // typo ("family: CARDIOLOGY" for CARDIAC) import silently into the wrong family, where the
        // scope guard then refuses to answer from it — a book that is present, parsed, and invisible.
        // A file with no `family:` line at all keeps the documented default.
        val familyLine = lines.firstOrNull { it.contains("family", true) }
        val declaredFamily = familyLine?.substringAfter(':')?.trim()
        val family = when {
            familyLine == null -> ClinicalTopicFamily.INFECTIOUS
            else -> familyOf(declaredFamily.orEmpty()) ?: return null
        }

        val entries = mutableListOf<ClinicalVaultEntry>()
        var currentTitle: String? = null
        val body = StringBuilder()
        val subheads = mutableListOf<String>()

        fun flush() {
            val title = currentTitle ?: return
            val protocol = body.toString().trim()
            if (protocol.isNotBlank()) {
                entries += ClinicalVaultEntry(
                    id = "$path#${title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}",
                    titleEn = title,
                    titleAr = title,
                    sourceBook = bookTitle,
                    chapterReference = bookTitle,
                    family = family,
                    specialtySection = family.name,
                    organization = bookTitle,
                    publicationYear = year ?: 0L,
                    topicKeys = listOf(title.lowercase()),
                    therapeuticProtocolEn = protocol,
                    therapeuticProtocolAr = "",
                    differentialsEn = subheads.toList(),
                    differentialsAr = emptyList(),
                    investigationsEn = emptyList(),
                    investigationsAr = emptyList(),
                    evidenceCertainty = "Textbook (dynamic deck, Markdown)"
                )
            }
            body.clear()
            subheads.clear()
        }

        lines.forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("## ") -> subheads += trimmed.removePrefix("## ").trim()
                // A heading always ends the previous entry. The *book title* heading ends nothing —
                // and it must not become body text either: it used to fall through to the `else`
                // branch and arrive as the first line of the first protocol, so the model could
                // quote a book's title back to the physician as if it were clinical evidence.
                trimmed.startsWith("# ") -> {
                    val heading = trimmed.removePrefix("# ").trim()
                    if (heading != bookTitle) {
                        flush()
                        currentTitle = heading
                    }
                }
                else -> if (trimmed.isNotBlank() && !trimmed.contains("publicationYear", true) &&
                    !trimmed.startsWith("family:", true) && !trimmed.startsWith("publisher:", true)
                ) {
                    body.appendLine(trimmed)
                }
            }
        }
        flush()
        if (entries.isEmpty()) return null
        return LoadedBook(
            assetPath = path,
            bookTitle = bookTitle,
            publisher = bookTitle,
            edition = "",
            publicationYear = year ?: 0L,
            entries = entries.take(MAX_ENTRIES_PER_BOOK)
        )
    }

    private fun strings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim()
            if (v.isNotBlank()) out += v
        }
        return out
    }

    /** Tolerant of casing and of a `FAMILY` vs `family` spelling; unknown families are rejected. */
    private fun familyOf(raw: String): ClinicalTopicFamily? {
        val wanted = raw.trim().uppercase().replace(' ', '_').replace('-', '_')
        if (wanted.isBlank()) return null
        return ClinicalTopicFamily.entries.firstOrNull { it.name.uppercase() == wanted }
            ?: ClinicalTopicFamily.entries.firstOrNull { it.name.uppercase().replace('_', ' ') == raw.trim().uppercase() }
    }
}
