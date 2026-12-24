package com.example.verification

import com.example.core.clinical.HospitalCapsuleDocument
import com.example.core.clinical.HospitalCapsuleIndex
import com.example.core.clinical.HospitalCapsuleRegistry
import java.io.File

/**
 * PR-023 — the headless contract for offline capsule storage and strict citation binding.
 *
 * What this suite executes, rather than describes:
 *
 *  1. **The bundled documents are honest.** Both assets exist, parse, declare `AWAITING_CONTENT`, and report
 *     `0/N` — a scaffold that claims content it does not hold would be worse than no scaffold at all.
 *  2. **The binder binds.** Given a document with capsules in it, a reference that names a `capsule_id` is
 *     resolved to it; a reference that names nothing bundled gets «غير مُتحقَّق منه من أصول المستشفى»; and
 *     annotating twice does not stack labels.
 *  3. **Duplicates collapse by identity.** The same capsule formatted two different ways becomes one line —
 *     the defect the audit found, where `.distinct()` on whole strings let both survive.
 *  4. **The wiring exists.** The exporter, the fusion engine, the repository and the vault are grepped for the
 *     exact calls this feature depends on, because a class nothing calls is a claim, not a feature.
 *  5. **The budget gate moved.** 48,000,000 bytes in the one place the ceiling is defined, and the workflow
 *     step renamed to match — so the next reader cannot believe the old number.
 *
 * No network, no Android, no asset content invented here.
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

    fun source(path: String): String = runCatching { File(path).readText() }.getOrDefault("")

    val campbellPath = "app/src/main/assets/clinical_knowledge/campbell_orthopaedics_15th.json"
    val drivePath = "app/src/main/assets/clinical_knowledge/alanhar_drive_vault_merged.json"

    // ------------------------------------------------------------------------------------------------
    // 1. The two bundled documents exist, parse, and admit what they do not hold yet.
    // ------------------------------------------------------------------------------------------------
    val campbellDoc = HospitalCapsuleIndex.parse(source(campbellPath), campbellPath)
    val driveDoc = HospitalCapsuleIndex.parse(source(drivePath), drivePath)

    check("asset.campbell.exists", File(campbellPath).exists(), campbellPath)
    check("asset.drive.exists", File(drivePath).exists(), drivePath)
    check("asset.campbell.parses", campbellDoc != null)
    check("asset.drive.parses", driveDoc != null)

    if (campbellDoc != null) {
        check("asset.campbell.book", campbellDoc.bookTitle.contains("Campbell", ignoreCase = true), campbellDoc.bookTitle)
        check("asset.campbell.edition", campbellDoc.edition.contains("15", ignoreCase = true), campbellDoc.edition)
        check(
            "asset.campbell.status",
            campbellDoc.status.equals(HospitalCapsuleDocument.STATUS_AWAITING, ignoreCase = true),
            campbellDoc.status
        )
        check("asset.campbell.pending", campbellDoc.isPending, campbellDoc.completeness)
        check("asset.campbell.empty", campbellDoc.capsules.isEmpty(), "${campbellDoc.capsules.size}")
    }
    if (driveDoc != null) {
        check("asset.drive.declared", driveDoc.declaredEntries == 219, "${driveDoc.declaredEntries}")
        check("asset.drive.completeness", driveDoc.completeness == "0/219", driveDoc.completeness)
        check(
            "asset.drive.status",
            driveDoc.status.equals(HospitalCapsuleDocument.STATUS_AWAITING, ignoreCase = true),
            driveDoc.status
        )
        check("asset.drive.pending", driveDoc.isPending, driveDoc.completeness)
    }

    // The chapter list in the Campbell scaffold must stay in step with the server canon, or the two halves of
    // the orthopaedic anchor would disagree about which eight sections exist.
    val serverCanon = source("cloudflare-worker/src/case-analyze.js")
    val campbellAsset = source(campbellPath)
    listOf("hand-wrist", "lower-extremity", "upper-extremity", "spine", "pelvis", "paediatric", "infections", "principles")
        .forEach { id ->
            check("canon.chapter.$id", serverCanon.contains("\"$id\"") && campbellAsset.contains("\"$id\""))
        }

    // ------------------------------------------------------------------------------------------------
    // 2. A document that DOES hold capsules: the binder binds, labels, and stays idempotent.
    //    The content is synthetic and built here on purpose — no invented clinical data is committed.
    // ------------------------------------------------------------------------------------------------
    val syntheticJson = """
        {
          "schema": "alanhar.hospital-capsule.v1",
          "book_id": "synthetic_book",
          "book_title": "Synthetic Textbook of Testing",
          "edition": "9th Edition",
          "organization": "Test Press",
          "status": "COMPLETE",
          "declared_entries": 2,
          "entries": [
            {
              "capsule_id": "synthetic_9_sepsis_001",
              "chapter_reference": "Chapter 12 — Sepsis",
              "title_en": "Sepsis bundle",
              "title_ar": "حزمة الإنتان",
              "family": "INFECTIOUS",
              "organization": "Test Press",
              "year": 2024,
              "sections": ["Fluids first", { "heading": "Antibiotics", "text": "within one hour" }]
            },
            {
              "capsule_id": "synthetic_9_ards_002",
              "chapter_reference": "Chapter 44 — ARDS",
              "title_en": "Lung protective ventilation",
              "title_ar": "تهوية واقية للرئة",
              "family": "RESPIRATORY",
              "organization": "Test Press",
              "year": 2024,
              "sections": ["6 mL/kg PBW"]
            }
          ]
        }
    """.trimIndent()

    val syntheticDoc = HospitalCapsuleIndex.parse(syntheticJson, "synthetic.json")
    check("parse.doc", syntheticDoc != null)
    check("parse.count", syntheticDoc?.capsules?.size == 2, "${syntheticDoc?.capsules?.size}")
    check("parse.status", syntheticDoc?.status == "COMPLETE", "${syntheticDoc?.status}")
    check("parse.not.pending", syntheticDoc?.isPending == false, "${syntheticDoc?.isPending}")
    check("parse.sections.object", syntheticDoc?.capsules?.first()?.sections?.size == 2,
        "${syntheticDoc?.capsules?.first()?.sections}")
    check("parse.year.from.field", syntheticDoc?.capsules?.first()?.publicationYear == 2024L,
        "${syntheticDoc?.capsules?.first()?.publicationYear}")

    val index = HospitalCapsuleIndex.merge(listOfNotNull(syntheticDoc))
    check("index.size", index.capsules.size == 2, "${index.capsules.size}")
    check("index.find", index.find("SYNTHETIC_9_SEPSIS_001")?.titleEn == "Sepsis bundle")
    check("index.match.by.id", index.match("see synthetic_9_ards_002 for the target")?.capsuleId == "synthetic_9_ards_002")
    check(
        "index.match.by.label",
        index.match("Synthetic Textbook of Testing, 9th Edition — Chapter 12 — Sepsis [synthetic_9_sepsis_001]") != null
    )
    check("index.match.none", index.match("Harrison's Principles of Internal Medicine 21st Ed") == null)

    val bound = index.annotate("Synthetic Textbook of Testing, 9th Edition — Chapter 12 — Sepsis [synthetic_9_sepsis_001]")
    check("annotate.bound.id", bound.contains("[synthetic_9_sepsis_001]"), bound)
    check("annotate.bound.no.label", !bound.contains(HospitalCapsuleIndex.UNVERIFIED_AR), bound)
    check("annotate.idempotent", index.annotate(bound) == bound, index.annotate(bound))

    val byId = index.annotate("cited from synthetic_9_sepsis_001 after review")
    check("annotate.id.only", byId.endsWith("— [synthetic_9_sepsis_001]"), byId)

    val unbound = index.annotate("Harrison's Principles of Internal Medicine 21st Ed")
    check("annotate.unbound.label", unbound.endsWith(HospitalCapsuleIndex.UNVERIFIED_TAG), unbound)
    check("annotate.unbound.keeps.text", unbound.contains("Harrison's"), unbound)
    check("annotate.unbound.idempotent", index.annotate(unbound) == unbound)

    // The duplicate defect: same capsule, two formattings, once in the list.
    val deduped = index.annotateAll(
        listOf(
            "Synthetic Textbook of Testing, 9th Edition — Chapter 12 — Sepsis [synthetic_9_sepsis_001]",
            "Test Press (2024): Sepsis bundle — synthetic_9_sepsis_001",
            "Harrison's Principles of Internal Medicine 21st Ed",
            "Harrison's Principles of Internal Medicine 21st Ed"
        )
    )
    check("dedupe.by.capsule.id", deduped.size == 2, deduped.joinToString(" | "))
    check("dedupe.keeps.unverified", deduped.count { it.endsWith(HospitalCapsuleIndex.UNVERIFIED_TAG) } == 1,
        deduped.joinToString(" | "))
    check("empty.index.labels.everything", HospitalCapsuleIndex.EMPTY.annotateAll(listOf("anything at all"))
        .single().endsWith(HospitalCapsuleIndex.UNVERIFIED_TAG))

    // The process-wide holder the app reads from.
    HospitalCapsuleRegistry.reset()
    check("registry.starts.empty", !HospitalCapsuleRegistry.isInstalled)
    HospitalCapsuleRegistry.attach(index)
    check("registry.attached", HospitalCapsuleRegistry.isInstalled && HospitalCapsuleRegistry.current().capsules.size == 2)
    HospitalCapsuleRegistry.reset()
    check("registry.reset", !HospitalCapsuleRegistry.isInstalled && HospitalCapsuleRegistry.current().isEmpty)

    // ------------------------------------------------------------------------------------------------
    // 3. The wiring: each claim above is reachable from the code that prints.
    // ------------------------------------------------------------------------------------------------
    val exporter = source("app/src/main/java/com/example/data/repository/ClinicalReportPdfExporter.kt")
    check("wiring.exporter.registry", exporter.contains("HospitalCapsuleRegistry.current()"))
    check("wiring.exporter.annotate", exporter.contains("annotateAll("))
    check("wiring.exporter.no.plain.distinct",
        !exporter.contains(".distinct()\n        addSection("))

    val fusion = source("app/src/main/java/com/example/domain/vision/CaseFusion.kt")
    check("wiring.fusion.registry", fusion.contains("HospitalCapsuleRegistry.current()"))
    check("wiring.fusion.annotate", fusion.contains(".annotateAll("))
    check("wiring.fusion.supporting.refs", fusion.contains("supportingReferences = com.example.core.clinical"))

    val repository = source("app/src/main/java/com/example/data/repository/ClinicalKnowledgeRepository.kt")
    check("wiring.repository.install", repository.contains("suspend fun installHospitalCapsules"))
    check("wiring.repository.campbell", repository.contains("campbell_orthopaedics_15th.json"))
    check("wiring.repository.drive", repository.contains("alanhar_drive_vault_merged.json"))
    check("wiring.repository.called.at.boot", repository.contains("installHospitalCapsules()"))
    check("wiring.repository.attaches.vault", repository.contains("LocalClinicalVault.attachHospitalCapsules"))

    // The compiled decks are hospital assets too: a reference the app itself formats as
    // `"${sourceBook} — ${chapterReference} (${titleEn})"` must resolve to the deck's own id, not to the
    // unverified label. This is the end-to-end proof on real data (no synthetic content involved).
    val compiledDecks = com.example.domain.clinical.LocalClinicalVault.compiledDeckDocument()
    check("compiled.deck.size", compiledDecks.capsules.size == 17, "${compiledDecks.capsules.size}")
    check("compiled.deck.status", compiledDecks.status == "COMPILED", compiledDecks.status)
    val deckIndex = HospitalCapsuleIndex.merge(listOf(compiledDecks))
    val malaria = com.example.domain.clinical.LocalClinicalVault.MALARIA
    val vaultRef = "${malaria.sourceBook} — ${malaria.chapterReference} (${malaria.titleEn})"
    val vaultBound = deckIndex.annotate(vaultRef)
    check("compiled.deck.binds", vaultBound.contains("[${malaria.id}]"), vaultBound)
    check("compiled.deck.not.unverified", !vaultBound.contains(HospitalCapsuleIndex.UNVERIFIED_AR), vaultBound)
    check(
        "compiled.deck.model.text.unverified",
        deckIndex.annotate("Harrison's Principles of Internal Medicine 21st Ed, Chapter 275 (STEMI)")
            .endsWith(HospitalCapsuleIndex.UNVERIFIED_TAG)
    )
    // The resolver formats exactly this shape, so binding on it is not an accident of a test string.
    check(
        "resolver.format.binds",
        source("app/src/main/java/com/example/core/clinical/ClinicalProtocolResolver.kt")
            .contains("\"\${it.sourceBook} — \${it.chapterReference} (\${it.titleEn})\"")
    )

    val vault = source("app/src/main/java/com/example/domain/clinical/LocalClinicalVault.kt")
    check("wiring.vault.attach", vault.contains("fun attachHospitalCapsules("))
    check("wiring.vault.merges", vault.contains("compiledEntries + installedCapsuleEntries"))
    check("wiring.vault.id.is.capsule", vault.contains("id = capsule.capsuleId"))

    val checkSource = source("verification/run_all_checks.sh")
    check("wiring.suite.registered", checkSource.contains("CAPSULE-BIND") || checkSource.contains("CapsuleBindingCheckKt"))

    // ------------------------------------------------------------------------------------------------
    // 4. The budget gate: one ceiling, 48,000,000 bytes, and a workflow step that says so.
    // ------------------------------------------------------------------------------------------------
    val gate = source("verification/apk_size_gate.sh")
    check("budget.gate.48mb", gate.contains("APK_BUDGET_BYTES:-48000000"), "default budget")
    check("budget.gate.no.38mb", !gate.contains("38000000"))
    val workflow = source(".github/workflows/main.yml")
    check("budget.workflow.step", workflow.contains("Enforce APK size budget (48.00 MB)"))
    check("budget.workflow.invokes", workflow.contains("bash verification/apk_size_gate.sh Al-Anhar-Journal.apk"))
    check("budget.workflow.no.38mb", !workflow.contains("38000000"))

    // ------------------------------------------------------------------------------------------------
    // 5. Regression: the assets this PR did NOT touch are still where the app expects them.
    // ------------------------------------------------------------------------------------------------
    listOf(
        "app/src/main/assets/master_clinical_knowledge.json",
        "app/src/main/assets/respiratory_master_database.json",
        "app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json",
        "app/src/main/assets/drug_registry.json"
    ).forEach { path -> check("regression.asset.${File(path).name}", File(path).exists(), path) }

    println("== CAPSULE BINDING (PR-023) ==")
    if (failures == 0) {
        println("CAPSULE BINDING CHECKS PASSED ($checks)")
    } else {
        println("CAPSULE BINDING FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
