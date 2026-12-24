package com.example.core.clinical

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * PR-023 — THE HOSPITAL CAPSULE INDEX: a citation that can be resolved to a record.
 *
 * ## The defect this file closes
 *
 * Before PR-023 every reference the app printed was a formatted *string*: the exporter joined
 * `"${sourceBook} — ${chapterReference}"`, the orchestrator joined `"${org} (${year}): ${title}"`, and the
 * model's own `traceableReferences` were accepted verbatim. Nothing carried the identity of the thing being
 * cited, so a fabricated DOI and a hospital-vault chapter were typographically identical on the page, and the
 * same guideline could appear three times because `.distinct()` compares whole strings.
 *
 * This index is the missing link: each capsule in a bundled JSON asset declares a `capsule_id`, and
 * [HospitalCapsuleIndex.annotate] either resolves a reference to that id or labels it
 * [UNVERIFIED_AR] — the wording the clinical directive uses. No fuzzy scoring, no model, no network: a
 * reference binds when its text contains an indexed `capsule_id`, when it equals the capsule's own
 * [HospitalCapsule.citationLabel], or when it carries both the capsule's book title and its chapter. Anything
 * else is unverified, which is the honest answer rather than a guess.
 *
 * ## What is deliberately NOT here
 *
 * No capsule *content* is invented. The assets this class reads are allowed to be empty scaffolds
 * (`status: "AWAITING_CONTENT"`): the document is still indexable, still reports how many capsules it is
 * meant to hold, and every citation that would have come from it is labelled unverified until the content
 * lands. A loader that silently pretends an empty file is a knowledge base is worse than no loader.
 *
 * Pure Kotlin + Android's bundled `org.json`; it compiles in the headless suite
 * (`verification/compile_android_free.sh`), which is where [verification/CapsuleBindingCheck.kt] executes it.
 */
data class HospitalCapsule(
    val capsuleId: String,
    val bookId: String,
    val bookTitle: String,
    val edition: String,
    val chapterReference: String,
    val titleEn: String,
    val titleAr: String,
    val family: String,
    val organization: String,
    val publicationYear: Long,
    val sections: List<String>,
    val sourceAsset: String
) {
    /** The citation this capsule issues, built only from indexed fields so it is stable across builds. */
    val citationLabel: String
        get() {
            val book = if (edition.isBlank()) bookTitle else "$bookTitle, $edition"
            val chapter = chapterReference.ifBlank { titleEn }
            return "$book — $chapter [$capsuleId]"
        }

    /** The identity fields a reference is allowed to match on; never the body text. */
    val matchKeys: List<String>
        get() = listOf(capsuleId, citationLabel, titleEn, chapterReference)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
}

/**
 * One bundled capsule document (`campbell_orthopaedics_15th.json`,
 * `alanhar_drive_vault_merged.json`, …) and what it honestly contains right now.
 */
data class HospitalCapsuleDocument(
    val assetPath: String,
    val bookId: String,
    val bookTitle: String,
    val edition: String,
    val status: String,
    /** How many capsules this document is meant to hold once its content lands. */
    val declaredEntries: Int,
    val capsules: List<HospitalCapsule>
) {
    val isPending: Boolean
        get() = status.equals(STATUS_AWAITING, ignoreCase = true) ||
            capsules.isEmpty() ||
            capsules.size < declaredEntries

    /** `"0/219"` — printed by the check and by the loader's log line, never guessed. */
    val completeness: String get() = "${capsules.size}/$declaredEntries"

    companion object {
        const val STATUS_AWAITING = "AWAITING_CONTENT"
    }
}

/**
 * The resolved index. Built once at start-up by `ClinicalKnowledgeRepository` and held by
 * [HospitalCapsuleRegistry] so the exporter, the fusion engine and the vault all read one snapshot.
 */
class HospitalCapsuleIndex internal constructor(
    val documents: List<HospitalCapsuleDocument>
) {
    val capsules: List<HospitalCapsule> = documents.flatMap { it.capsules }

    private val byId: Map<String, HospitalCapsule> = capsules.associateBy { it.capsuleId.lowercase(Locale.ROOT) }
    private val byLabel: Map<String, HospitalCapsule> =
        capsules.associateBy { normalise(it.citationLabel) }
    private val idTokens: List<String> = capsules.map { it.capsuleId.lowercase(Locale.ROOT) }.filter { it.isNotBlank() }

    /** Documents that still owe content — surfaced, not hidden. */
    val pendingDocuments: List<HospitalCapsuleDocument> = documents.filter { it.isPending }

    val isEmpty: Boolean get() = capsules.isEmpty()

    /** `"0/219"` for one book, `""` when the book is not bundled. */
    fun completenessOf(bookId: String): String =
        documents.firstOrNull { it.bookId.equals(bookId, ignoreCase = true) }?.completeness.orEmpty()

    fun find(capsuleId: String): HospitalCapsule? = byId[capsuleId.trim().lowercase(Locale.ROOT)]

    /**
     * Deterministic, three-rung match — first rung wins:
     *  1. the reference contains an indexed `capsule_id`;
     *  2. the reference *is* a capsule's [HospitalCapsule.citationLabel];
     *  3. the reference carries both the capsule's book title and its chapter reference.
     */
    fun match(reference: String): HospitalCapsule? {
        val text = normalise(reference)
        if (text.isBlank()) return null

        for (capsule in capsules) {
            val id = capsule.capsuleId.lowercase(Locale.ROOT)
            if (id.isNotBlank() && text.contains(id)) return capsule
        }
        byLabel[text]?.let { return it }
        for (capsule in capsules) {
            val book = normalise(capsule.bookTitle)
            val chapter = normalise(capsule.chapterReference)
            if (book.isBlank()) continue
            if (text.contains(book) && chapter.isNotBlank() && text.contains(chapter)) return capsule
        }
        return null
    }

    /** True when this string already carries a resolution, so annotation is idempotent. */
    fun isAnnotated(reference: String): Boolean {
        val text = reference.trim()
        if (text.endsWith(UNVERIFIED_TAG)) return true
        if (idTokens.any { id -> text.lowercase(Locale.ROOT).contains("[$id]") }) return true
        return false
    }

    /**
     * A citation line plus its provenance: `"… — [capsule_id]"` when bound,
     * `"… [غير مُتحقَّق منه من أصول المستشفى]"` when not.
     */
    fun annotate(reference: String): String {
        val text = reference.trim()
        if (text.isBlank()) return text
        if (isAnnotated(text)) return text
        val hit = match(text) ?: return "$text $UNVERIFIED_TAG"
        return "$text — [${hit.capsuleId}]"
    }

    /**
     * Annotate a whole list and collapse duplicates **by capsule id first**. This is the fix for the
     * duplicate-reference defect: the same guideline formatted two ways used to survive `distinct()`, but two
     * references that resolve to one capsule are now one line. Unbound lines still dedupe on their text.
     */
    fun annotateAll(references: List<String>): List<String> {
        val out = ArrayList<String>(references.size)
        val seenIds = HashSet<String>()
        val seenText = HashSet<String>()
        for (raw in references) {
            val text = raw.trim()
            if (text.isBlank()) continue
            val hit = match(text)
            if (hit != null) {
                if (!seenIds.add(hit.capsuleId.lowercase(Locale.ROOT))) continue
                out.add(annotate(text))
            } else {
                if (!seenText.add(normalise(text))) continue
                out.add(annotate(text))
            }
        }
        return out
    }

    companion object {
        /** The exact wording the clinical directive requires on a citation with no hospital artefact. */
        const val UNVERIFIED_AR = "غير مُتحقَّق منه من أصول المستشفى"
        val UNVERIFIED_TAG: String = "[$UNVERIFIED_AR]"

        val EMPTY: HospitalCapsuleIndex = HospitalCapsuleIndex(emptyList())

        /** Lowercase, collapse whitespace, drop the zero-width marks Word likes to smuggle into Arabic. */
        internal fun normalise(text: String): String = text
            .replace("\u200b", "").replace("\u200e", "").replace("\u200f", "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()

        /**
         * Read one bundled document. Returns `null` when the asset is absent or is not JSON — the caller
         * treats that as "not bundled", which is different from "bundled but still empty".
         */
        fun parse(text: String, assetPath: String): HospitalCapsuleDocument? {
            if (text.isBlank()) return null
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val bookId = root.optString("book_id").trim().ifBlank {
                assetPath.substringAfterLast('/').removeSuffix(".json")
            }
            val bookTitle = root.optString("book_title").trim().ifBlank { bookId }
            val edition = root.optString("edition").trim()
            val status = root.optString("status").trim().ifBlank {
                if ((root.optJSONArray("entries")?.length() ?: 0) == 0) HospitalCapsuleDocument.STATUS_AWAITING else ""
            }
            val declared = root.optInt("declared_entries", 0).coerceAtLeast(0)
            val array = root.optJSONArray("entries")
            val capsules = ArrayList<HospitalCapsule>(array?.length() ?: 0)
            if (array != null) {
                for (i in 0 until array.length()) {
                    val entry = array.optJSONObject(i) ?: continue
                    capsules += parseCapsule(entry, bookId, bookTitle, edition, assetPath)
                }
            }
            return HospitalCapsuleDocument(
                assetPath = assetPath,
                bookId = bookId,
                bookTitle = bookTitle,
                edition = edition,
                status = status,
                // A document that holds more than it declared is not an error; it is a bigger book.
                declaredEntries = maxOf(declared, capsules.size),
                capsules = capsules
            )
        }

        private fun parseCapsule(
            entry: JSONObject,
            bookId: String,
            bookTitle: String,
            edition: String,
            assetPath: String
        ): HospitalCapsule {
            val chapter = entry.optString("chapter_reference").trim()
                .ifBlank { entry.optString("chapter").trim() }
                .ifBlank { entry.optString("chapterReference").trim() }
            return HospitalCapsule(
                capsuleId = entry.optString("capsule_id").trim().ifBlank { entry.optString("id").trim() },
                bookId = entry.optString("book_id").trim().ifBlank { bookId },
                bookTitle = entry.optString("book_title").trim().ifBlank { bookTitle },
                edition = entry.optString("edition").trim().ifBlank { edition },
                chapterReference = chapter,
                titleEn = entry.optString("title_en").trim().ifBlank { entry.optString("titleEn").trim() },
                titleAr = entry.optString("title_ar").trim().ifBlank { entry.optString("titleAr").trim() },
                family = entry.optString("family").trim(),
                organization = entry.optString("organization").trim(),
                publicationYear = entry.optString("year").trim().toLongOrNull()
                    ?: Regex("\\d{4}").find(edition)?.value?.toLongOrNull() ?: 0L,
                sections = readSections(entry.optJSONArray("sections")),
                sourceAsset = assetPath
            )
        }

        /** `sections` accepts plain strings or `{heading, text}` objects; both become one line each. */
        private fun readSections(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            val out = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                when (val item = array.opt(i)) {
                    is String -> if (item.isNotBlank()) out.add(item.trim())
                    is JSONObject -> {
                        val heading = item.optString("heading").trim()
                        val body = item.optString("text").trim().ifBlank { item.optString("body").trim() }
                        val line = listOf(heading, body).filter { it.isNotBlank() }.joinToString(": ")
                        if (line.isNotBlank()) out.add(line)
                    }
                    else -> Unit
                }
            }
            return out
        }

        /** Merge the parsed documents into one index (order preserved, so display order is deterministic). */
        fun merge(documents: List<HospitalCapsuleDocument>): HospitalCapsuleIndex =
            if (documents.isEmpty()) EMPTY else HospitalCapsuleIndex(documents)
    }
}

/**
 * The single installed snapshot.
 *
 * A process-wide holder rather than a constructor parameter because the consumers are an object
 * ([com.example.domain.vision.CaseFusion]), an exporter that already takes eight arguments, and
 * `LocalClinicalVault`; threading a new dependency through all three would change signatures that the PR-022
 * contract suite pins. The holder is written once per process by `ClinicalKnowledgeRepository` and is
 * read-only afterwards.
 */
object HospitalCapsuleRegistry {

    @Volatile
    private var index: HospitalCapsuleIndex = HospitalCapsuleIndex.EMPTY

    @Volatile
    private var installed: Boolean = false

    fun attach(installedIndex: HospitalCapsuleIndex) {
        index = installedIndex
        installed = true
    }

    fun current(): HospitalCapsuleIndex = index

    /** True once the loader has read the assets — including when both turned out to be empty scaffolds. */
    val isInstalled: Boolean get() = installed

    /** Test/verification seam: forget what was installed. Never called by app code. */
    fun reset() {
        index = HospitalCapsuleIndex.EMPTY
        installed = false
    }
}
