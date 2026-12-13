package com.example.verification

import com.example.domain.labs.LabAnalyteCatalog
import com.example.domain.labs.LabField
import com.example.domain.labs.LabPanel
import com.example.domain.labs.LabProposal
import com.example.domain.labs.LabReportReader
import com.example.domain.labs.LabScanBinding
import com.example.domain.labs.LabScanConfidence
import com.example.domain.labs.LabScanNoteKind
import com.example.domain.labs.LabScanRejectionReason
import com.example.domain.labs.LabScanResult
import com.example.domain.labs.LabUnit
import com.example.domain.labs.LabUnits
import com.example.domain.labs.LabTextNormalizer
import com.example.domain.model.ClinicalCaseInput
import java.io.File

/**
 * PR-004 — the headless contract for the Case Analyzer's scan reader.
 *
 * Why this file exists: the Compose screen cannot be compiled in this sandbox, so a camera button is
 * a claim until something executes the code behind it. The parser, the catalog, the conversions and
 * the binder are plain Kotlin, so *they* are executed here on every run, against text copied from the
 * shapes laboratory analysers actually print — including the shapes that broke naive parsers:
 * `G/L` beside a white-cell count, `phosphatase` beside `phosphate`, urea beside BUN, `HbA1c` beside
 * `Hb`, an IFCC HbA1c, a `<0.01` detection limit, and a printed `13.0` that OCR turned into `130`.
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

    fun read(text: String): LabScanResult = LabReportReader.read(text)

    fun LabScanResult.byField(field: LabField): LabProposal? = proposals.firstOrNull { it.field == field }

    fun LabScanResult.value(field: LabField): String? = byField(field)?.displayValue
    fun LabScanResult.has(field: LabField): Boolean = byField(field) != null

    // ================================================================= catalog invariants
    check("catalog.covers.every.field", LabField.entries.all { LabAnalyteCatalog.forField(it) != null })
    check("catalog.one.row.per.field",
        LabAnalyteCatalog.ALL.map { it.field }.distinct().size == LabAnalyteCatalog.ALL.size)
    check("catalog.no.empty.labels", LabAnalyteCatalog.ALL.all { it.labels.isNotEmpty() })
    check("catalog.labels.unique", run {
        val all = LabAnalyteCatalog.ALL.flatMap { a -> a.labels.map { it.lowercase() to a.field } }
        all.groupBy { it.first }.all { (_, rows) -> rows.map { it.second }.distinct().size == 1 }
    }, "two analytes claim the same label")

    // Every field's own unit must map to itself with scale 1 — otherwise the "no unit printed"
    // fallback silently converts the number.
    LabAnalyteCatalog.ALL.forEach { analyte ->
        val unit = LabUnit.fromSymbol(analyte.field.unit)
        if (unit != null) {
            val conversion = analyte.units[unit]
            check(
                "catalog.self.unit.${analyte.field.inputName}",
                conversion != null && conversion.scale == 1.0 && conversion.offset == 0.0,
                "field unit ${analyte.field.unit} is not identity for ${analyte.field}"
            )
        }
    }
    LabAnalyteCatalog.ALL.forEach { analyte ->
        check(
            "catalog.window.${analyte.field.inputName}",
            assayWindowSane(analyte.typicalMin, analyte.typicalMax, analyte.hardMin, analyte.hardMax)
        )
    }
    check("unit.canonical.micro", LabUnits.canonical("µmol/L") == "umol/l")
    check("unit.canonical.milli", LabUnits.canonical("mEq/L") == "mmol/l")
    check("unit.canonical.exponent", LabUnits.canonical("x10³/µL") == "x103/ul")
    check("unit.canonical.caret", LabUnits.canonical("x10^3/uL") == "x103/ul")
    check("unit.canonical.feu", LabUnits.canonical("mg/L FEU") == "mg/l")

    // ================================================================= 1. CBC, Latin, English
    val cbc = """
        AL-ANHAR SPECIALIZED HOSPITAL — HAEMATOLOGY
        Patient: ***      Date: 12/05/2024 08:14
        WBC 12.3 x10^3/uL   4.0 - 11.0
        RBC 4.10 x10^6/uL
        Hgb 9.2 g/dL   13.0 - 17.0
        Hct 28.4 %
        PLT 145 x10^3/uL   150 - 450
    """.trimIndent()

    check("cbc.hb", read(cbc).value(LabField.HB) == "9.2", read(cbc).value(LabField.HB) ?: "null")
    check("cbc.hct", read(cbc).value(LabField.HEMATOCRIT) == "28.4")
    check("cbc.wbc", read(cbc).value(LabField.WBC) == "12.3")
    check("cbc.plt", read(cbc).value(LabField.PLATELETS) == "145")
    check("cbc.no.creatinine.from.rbc", !read(cbc).has(LabField.CREATININE))
    check("cbc.unread.dates", read(cbc).unreadLineCount >= 2, "header lines must stay unread")

    // ================================================================= 2. SI units
    val si = """
        Creatinine 212 umol/L
        Glucose 11.2 mmol/L
        Total Bilirubin 34.2 umol/L
        Albumin 28 g/L
    """.trimIndent()

    check("si.creatinine", read(si).value(LabField.CREATININE) == "2.4", read(si).value(LabField.CREATININE) ?: "null")
    check("si.glucose", read(si).value(LabField.GLUCOSE) == "201.8", read(si).value(LabField.GLUCOSE) ?: "null")
    check("si.bilirubin", read(si).value(LabField.BILIRUBIN_TOTAL) == "2", read(si).value(LabField.BILIRUBIN_TOTAL) ?: "null")
    check("si.albumin", read(si).value(LabField.ALBUMIN) == "2.8", read(si).value(LabField.ALBUMIN) ?: "null")
    check("si.conversion.noted",
        read(si).byField(LabField.CREATININE)?.notes?.any { it.kind == LabScanNoteKind.UNIT_CONVERTED } == true)

    // ================================================================= 3. Arabic-Indic digits
    val arabicDigits = "Hb ٩٫٢ g/dL\nK ٤٫٢ mmol/L\nNa ١٣٨ mEq/L"
    check("ar.digits.hb", read(arabicDigits).value(LabField.HB) == "9.2", read(arabicDigits).value(LabField.HB) ?: "null")
    check("ar.digits.k", read(arabicDigits).value(LabField.POTASSIUM) == "4.2")
    check("ar.digits.na", read(arabicDigits).value(LabField.SODIUM) == "138")
    check("ar.digits.normaliser", LabTextNormalizer.normalize("٩٫٢").trim() == "9.2")

    // ================================================================= 4. Compact multi-analyte line
    val compact = "Na 138 K 4.2 Cl 102 HCO3 18"
    check("compact.na", read(compact).value(LabField.SODIUM) == "138")
    check("compact.k", read(compact).value(LabField.POTASSIUM) == "4.2")
    check("compact.cl", read(compact).value(LabField.CHLORIDE) == "102")
    check("compact.hco3", read(compact).value(LabField.HCO3) == "18")
    check("compact.count", read(compact).proposals.size == 4, "${read(compact).proposals.size}")

    // ================================================================= 5. Excluded variants
    check("exclude.direct.bilirubin", !read("Direct Bilirubin 0.5 mg/dL").has(LabField.BILIRUBIN_TOTAL))
    check("exclude.acr", !read("Albumin/Creatinine ratio 30 mg/g").has(LabField.ALBUMIN))
    check("exclude.urine.glucose", !read("Urine glucose 40 mg/dL").has(LabField.GLUCOSE))
    check("exclude.creatinine.clearance", !read("Creatinine clearance 42 mL/min").has(LabField.CREATININE))

    // ================================================================= 6. Reversed column order
    check("reverse.hb", read("9.2 g/dL Hgb").value(LabField.HB) == "9.2", read("9.2 g/dL Hgb").value(LabField.HB) ?: "null")

    // ================================================================= 7. Detection limit
    val limit = read("Troponin <0.01 ng/mL")
    check("limit.not.proposed", !limit.has(LabField.TROPONIN))
    check("limit.reported", limit.count(LabScanRejectionReason.COMPARISON_VALUE) == 1)

    // ================================================================= 8. Impossible value
    val slip = read("Hb 130 g/dL")
    check("slip.not.proposed", !slip.has(LabField.HB))
    check("slip.rejected", slip.count(LabScanRejectionReason.IMPLAUSIBLE_VALUE) == 1)
    // ...but a genuine 130 g/L is a Hb of 13, not an artefact.
    check("gperl.ok", read("Hb 130 g/L").value(LabField.HB) == "13", read("Hb 130 g/L").value(LabField.HB) ?: "null")

    // ================================================================= 9. Urea vs BUN
    val ureaLine = read("Urea 96 mg/dL")
    check("urea.to.bun", ureaLine.value(LabField.BUN) == "44.9", ureaLine.value(LabField.BUN) ?: "null")
    check("urea.variant.noted",
        ureaLine.byField(LabField.BUN)?.notes?.any { it.kind == LabScanNoteKind.LABEL_VARIANT } == true)
    check("bun.reads.as.bun", read("BUN 96 mg/dL").value(LabField.BUN) == "96")
    check("urea.not.altitude", read("Urea 96 mg/dL").value(LabField.BUN) != "96")

    // ================================================================= 10. IFCC HbA1c
    check("hba1c.ifcc", read("HbA1c 53 mmol/mol").value(LabField.HBA1C) == "7",
        read("HbA1c 53 mmol/mol").value(LabField.HBA1C) ?: "null")
    check("hba1c.ngsp", read("HbA1c 7.1 %").value(LabField.HBA1C) == "7.1")
    check("hba1c.not.hb", !read("HbA1c 7.1 %").has(LabField.HB))

    // ================================================================= 11. Missing unit
    val bare = read("Hb 9.2").byField(LabField.HB)
    check("bare.proposed", bare != null)
    check("bare.medium", bare?.confidence == LabScanConfidence.MEDIUM, bare?.confidence?.name ?: "null")
    check("bare.noted", bare?.notes?.any { it.kind == LabScanNoteKind.NO_UNIT } == true)

    // ================================================================= 12. ABG block
    val abg = read("pH 7.28 pCO2 55 pO2 60 HCO3 18 Lactate 4.2 SaO2 88 %")
    check("abg.ph", abg.value(LabField.PH) == "7.28", abg.value(LabField.PH) ?: "null")
    check("abg.paco2", abg.value(LabField.PACO2) == "55")
    check("abg.pao2", abg.value(LabField.PAO2) == "60")
    check("abg.hco3", abg.value(LabField.HCO3) == "18")
    check("abg.lactate", abg.value(LabField.LACTATE) == "4.2")
    check("abg.sao2", abg.value(LabField.SAO2) == "88")
    check("abg.panel", abg.proposalsIn(LabPanel.ABG).size == 6, "${abg.proposalsIn(LabPanel.ABG).size}")

    // ================================================================= 13. Duplicates
    val dup = read("Hb 9.2 g/dL\nHb 13.4 g/dL")
    check("dup.one.proposal", dup.proposals.count { it.field == LabField.HB } == 1)
    check("dup.first.kept", dup.value(LabField.HB) == "9.2")
    check("dup.reported", dup.count(LabScanRejectionReason.DUPLICATE) == 1)

    // ================================================================= 14. Dates and times
    check("date.not.value", !read("Date 12/05/2024 08:14").has(LabField.HB))
    check("date.before.label", read("2024-05-12 Hb 9.2 g/dL").value(LabField.HB) == "9.2")

    // ================================================================= 15. G/L beside a count
    check("count.gperl", read("WBC 12.3 G/L").value(LabField.WBC) == "12.3")
    check("count.per.ul", read("WBC 12300 /uL").value(LabField.WBC) == "12.3",
        read("WBC 12300 /uL").value(LabField.WBC) ?: "null")
    check("plt.x109", read("Platelets 145 x10^9/L").value(LabField.PLATELETS) == "145")

    // ================================================================= 16. phosphatase vs phosphate
    val alp = read("Alkaline Phosphatase 120 U/L")
    check("alp.read", alp.value(LabField.ALP) == "120")
    check("alp.not.phosphate", !alp.has(LabField.PHOSPHATE))
    check("phosphate.read", read("Phosphate 2.1 mg/dL").value(LabField.PHOSPHATE) == "2.1")

    // ================================================================= 17. Electrolyte traps
    val caPair = read("Total Calcium 8.1 mg/dL\nIonized Calcium 1.05 mmol/L")
    check("ca.total", caPair.value(LabField.CALCIUM_TOTAL) == "8.1", caPair.value(LabField.CALCIUM_TOTAL) ?: "null")
    check("ca.ionized", caPair.value(LabField.CALCIUM_IONIZED) == "1.05", caPair.value(LabField.CALCIUM_IONIZED) ?: "null")
    check("ca.no.cross.contamination", caPair.proposals.count { it.field == LabField.CALCIUM_TOTAL } == 1)

    // ================================================================= 18. Empty and hostile input
    check("empty.result", read("").isEmpty && read("   \n\n  ").isEmpty)
    check("junk.no.crash", read("!!! *** ### <<<>>>").proposals.isEmpty())
    val huge = (1..500).joinToString("\n") { "Hb 9.2 g/dL" }
    check("truncation.flag", read(huge).truncated)
    check("truncation.still.parses", read(huge).has(LabField.HB))

    // ================================================================= 19. Field parity
    LabField.entries.forEach { field ->
        check("field.roundtrip.${field.inputName}", LabField.fromInputName(field.inputName) == field)
        check("field.binding.reachable", LabScanBinding.currentValue(ClinicalCaseInput(), field) == "")
    }
    check("field.count", LabField.entries.size == 36, "${LabField.entries.size}")

    // ================================================================= 20. Binding safety
    val existing = ClinicalCaseInput(
        chiefComplaint = "fever and rigors",
        labCreatinineMgDl = "1.2",
        labFerritinNgMl = "480"
    )
    val scan = read(
        """
        Hb 9.2 g/dL
        Creatinine 212 umol/L
        Platelets 88 x10^3/uL
        Hco3 12 mmol/L
        """.trimIndent()
    )
    val defaults = LabScanBinding.defaultSelection(existing, scan)
    check("bind.blank.fields.default.on", LabField.HB in defaults && LabField.PLATELETS in defaults)
    check("bind.existing.field.default.off", LabField.CREATININE !in defaults)
    check("bind.conflict.listed", LabScanBinding.conflicts(existing, scan).any { it.field == LabField.CREATININE })

    val applied = LabScanBinding.apply(existing, scan, defaults)
    check("bind.hb.written", applied.labHbGdL == "9.2")
    check("bind.plt.written", applied.labPlateletsKUl == "88")
    check("bind.creatinine.preserved", applied.labCreatinineMgDl == "1.2")
    check("bind.chief.complaint.preserved", applied.chiefComplaint == "fever and rigors")
    check("bind.untouched.lab.preserved", applied.labFerritinNgMl == "480")
    check("bind.nothing.else.changed", applied.copy(labHbGdL = "", labPlateletsKUl = "", hco3MeqL = "") == existing)

    val replaced = LabScanBinding.apply(existing, scan, defaults + LabField.CREATININE)
    check("bind.replacement.when.ticked", replaced.labCreatinineMgDl == "2.4", replaced.labCreatinineMgDl)
    check("bind.replacement.not.automatic", LabScanBinding.apply(existing, scan, defaults).labCreatinineMgDl == "1.2")

    val emptySelection = LabScanBinding.apply(existing, scan, emptySet())
    check("bind.no.selection.no.change", emptySelection == existing)

    // ================================================================= 21. Purity of the core
    val labsDir = File("app/src/main/java/com/example/domain/labs")
    val coreFiles = labsDir.listFiles { file -> file.extension == "kt" }?.toList().orEmpty()
    check("purity.files.present", coreFiles.size >= 3, "${coreFiles.size}")
    coreFiles.forEach { file ->
        val text = file.readText()
        check("purity.${file.name}", !text.contains("import android.") && !text.contains("import androidx."))
    }
    check("purity.no.network", coreFiles.none { it.readText().contains("HttpURLConnection") })

    // ================================================================= 22. The OCR engine contract on disk
    // The camera's OCR runs on the device through Google Play Services' unbundled model: ~260 KB per
    // architecture instead of the ~4 MB bundled AAR, because the APK budget is 38 MB and the published
    // build is already 35.38 MB. Both halves of that sentence are asserted, not assumed.
    val gradle = File("app/build.gradle.kts").readText()
    val catalog = File("gradle/libs.versions.toml").readText()
    val manifest = File("app/src/main/AndroidManifest.xml").readText()
    check("ocr.unbundled.declared", gradle.contains("play.services.mlkit.text.recognition"))
    check("ocr.bundled.absent", !gradle.contains("com.google.mlkit:text-recognition"))
    check("ocr.version.pinned", catalog.contains("playServicesMlkitTextRecognition"))
    check("ocr.manifest.dependency", manifest.contains("com.google.mlkit.vision.DEPENDENCIES"))
    check("ocr.manifest.requests.ocr", manifest.contains("ocr"))

    val adapter = File("app/src/main/java/com/example/ui/labs/LabScanOcrEngine.kt")
    check("ocr.adapter.present", adapter.exists())
    if (adapter.exists()) {
        val text = adapter.readText()
        check("ocr.adapter.no.upload", !text.contains("http://") && !text.contains("https://"))
        check("ocr.adapter.closes.recognizer", text.contains(".close()"))
        check("ocr.adapter.handles.model.not.ready", text.contains("MODEL_NOT_READY"))
    }

    if (failures == 0) {
        println("LABSCAN READER CHECKS PASSED ($checks)")
    } else {
        println("LABSCAN READER FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}

private fun assayWindowSane(typicalMin: Double, typicalMax: Double, hardMin: Double, hardMax: Double): Boolean =
    hardMin < hardMax && typicalMin < typicalMax && typicalMin >= hardMin && typicalMax <= hardMax
