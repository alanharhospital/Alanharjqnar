package com.example.verification

import com.example.core.clinical.ClinicalTopicFamily
import com.example.data.remote.ai.DynamicKnowledgeIngestion
import java.io.File

/**
 * PR-004 — the MarkItDown pipeline's contract with the app.
 *
 * `toolbox/markitdown/markitdown_ingest.py` and its Colab notebook emit decks; the app reads decks
 * through [DynamicKnowledgeIngestion]. Those two halves were written months apart, so the only thing
 * that keeps them honest is executing the app's own parser against a deck the Python side really
 * produced. The fixtures in `verification/fixtures/knowledge/` are exactly that: MarkItDown 0.1.10
 * output for `toolbox/markitdown/make_sample_pdf.py`, committed byte-for-byte.
 *
 * What breaks without this test, concretely:
 *   - a deck whose first `# ` line is not the book title imports as a book called "unknown";
 *   - a deck without a `family:` line silently becomes INFECTIOUS (the parser's default) and the
 *     scope guard then refuses to answer a cardiac question from a cardiac book;
 *   - a deck with 41 entries loses the 41st on the device with no error anywhere;
 *   - a heading with no body under it becomes an empty Section 1 in the assistant's answer.
 */
fun main() {
    var failures = 0
    var checks = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        checks++
        if (!cond) {
            println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}")
            failures++
        }
    }

    val mdFile = File("verification/fixtures/knowledge/markitdown_nelson_sample.md")
    val jsonFile = File("verification/fixtures/knowledge/markitdown_nelson_sample.json")
    check("fixtures.present", mdFile.exists() && jsonFile.exists(), "${mdFile.path} / ${jsonFile.path}")
    if (!mdFile.exists() || !jsonFile.exists()) {
        println("MARKDOWN INGEST FAILED (fixtures missing)")
        kotlin.system.exitProcess(1)
    }
    val md = mdFile.readText()
    val json = jsonFile.readText()

    // ---- provenance: this fixture is a conversion artefact, and says so -------------------------
    check("fixture.says.markitdown", md.contains("MarkItDown") && json.contains("MarkItDown"))
    check("fixture.first.line.is.book.title", md.lineSequence().first().startsWith("# "))
    check("fixture.declares.family", md.contains("family: INFECTIOUS"))
    check("fixture.declares.year", md.contains("publicationYear: 2024"))

    // ---- the Markdown deck, through the app's Markdown reader ----------------------------------
    val mdPool = DynamicKnowledgeIngestion.parse(mapOf("markitdown_nelson_sample.md" to md))
    check("md.parsed", mdPool.failedAssets.isEmpty(), mdPool.failedAssets.toString())
    check("md.one.book", mdPool.books.size == 1, "${mdPool.books.size}")
    val mdBook = mdPool.books.firstOrNull()
    check("md.book.title", mdBook?.bookTitle?.contains("Nelson") == true, mdBook?.bookTitle ?: "null")
    check("md.entries", mdBook?.entries?.size == 3, "${mdBook?.entries?.size}")
    check("md.family", mdBook?.entries?.all { it.family == ClinicalTopicFamily.INFECTIOUS } == true)
    check("md.year", mdBook?.publicationYear == 2024L, "${mdBook?.publicationYear}")
    check("md.every.entry.has.protocol", mdBook?.entries?.all { it.protocolEn.isNotBlank() } == true)
    check("md.every.entry.cites.chapter", mdBook?.entries?.all { it.chapterReference.isNotBlank() } == true)
    // The book title must never arrive as clinical evidence. It did before PR-004: the title heading
    // fell through into the body of the first entry.
    check("md.protocol.has.no.book.title",
        mdBook?.entries?.none { it.protocolEn.contains("Nelson Textbook of Pediatrics") } == true)
    check("md.differential.recovered",
        mdBook?.entries?.firstOrNull()?.differentialsEn?.contains("Clinical Findings") == true)

    // The dose is the reason the deck exists. If a conversion mangles "2 g/kg" the deck is worthless.
    val treatment = mdBook?.entries?.firstOrNull { it.titleEn.contains("Treatment") }
    check("md.dose.ivig", treatment?.protocolEn?.contains("2 g/kg") == true)
    check("md.dose.aspirin", treatment?.protocolEn?.contains("80 to 100") == true)
    check("md.table.row.preserved", treatment?.protocolEn?.contains("IVIG") == true)

    // ---- the JSON deck, through the app's JSON reader -------------------------------------------
    val jsonPool = DynamicKnowledgeIngestion.parse(mapOf("markitdown_nelson_sample.json" to json))
    check("json.parsed", jsonPool.failedAssets.isEmpty(), jsonPool.failedAssets.toString())
    val jsonBook = jsonPool.books.firstOrNull()
    check("json.one.book", jsonPool.books.size == 1)
    check("json.publisher", jsonBook?.publisher == "Elsevier", jsonBook?.publisher ?: "null")
    check("json.edition", jsonBook?.edition == "22", jsonBook?.edition ?: "null")
    check("json.year", jsonBook?.publicationYear == 2024L, "${jsonBook?.publicationYear}")
    check("json.entries", jsonBook?.entries?.size == 3, "${jsonBook?.entries?.size}")
    check("json.family", jsonBook?.entries?.all { it.family == ClinicalTopicFamily.INFECTIOUS } == true)
    check("json.every.entry.has.protocol", jsonBook?.entries?.all { it.protocolEn.isNotBlank() } == true)
    check("json.every.entry.has.id", jsonBook?.entries?.all { it.id.isNotBlank() } == true)
    check("json.topic.keys", jsonBook?.entries?.all { it.topicKeys.isNotEmpty() } == true)
    check("json.dose.survived", jsonBook?.entries?.any { it.protocolEn.contains("2 g/kg") } == true)

    // ---- both decks together: they must coexist, not overwrite ----------------------------------
    val both = DynamicKnowledgeIngestion.parse(
        mapOf("markitdown_nelson_sample.md" to md, "markitdown_nelson_sample.json" to json)
    )
    check("both.books", both.books.size == 2, "${both.books.size}")
    check("both.no.failures", both.failedAssets.isEmpty())

    // ---- the rules the generator must respect, asserted rather than assumed ---------------------
    val emptyHeading = "# A book\nfamily: RENAL\n\n# A heading with no body\n\n"
    check("contract.blank.body.dropped",
        DynamicKnowledgeIngestion.parse(mapOf("x.md" to emptyHeading)).entries.isEmpty())

    val badFamily = "# A book\nfamily: NOT_A_FAMILY\n\n# Malaria\n\nArtemether 2.4 mg/kg at 0, 12, 24 hours.\n"
    check("contract.unknown.family.dropped",
        DynamicKnowledgeIngestion.parse(mapOf("x.md" to badFamily)).failedAssets.isNotEmpty())
    // No `family:` line at all keeps the documented default — a deck must not vanish for omitting
    // metadata it never had.
    val noFamily = "# A book\n\n# Malaria\n\nArtemether 2.4 mg/kg at 0, 12, 24 hours.\n"
    val defaulted = DynamicKnowledgeIngestion.parse(mapOf("x.md" to noFamily)).books.firstOrNull()
    check("contract.default.family.infectious",
        defaulted?.entries?.firstOrNull()?.family == ClinicalTopicFamily.INFECTIOUS,
        defaulted?.entries?.firstOrNull()?.family?.name ?: "null")

    val manyEntries = buildString {
        appendLine("# A big book")
        appendLine("family: INFECTIOUS")
        repeat(45) { index ->
            appendLine()
            appendLine("# Entry $index")
            appendLine("A protocol line long enough to count as evidence for entry $index.")
        }
    }
    val capped = DynamicKnowledgeIngestion.parse(mapOf("big.md" to manyEntries)).books.firstOrNull()
    check("contract.cap.at.forty", capped?.entries?.size == 40, "${capped?.entries?.size}")
    check("fixture.within.cap", (jsonBook?.entries?.size ?: 99) <= 40)

    if (failures == 0) {
        println("MARKDOWN INGEST CHECKS PASSED ($checks)")
    } else {
        println("MARKDOWN INGEST FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
