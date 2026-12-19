package com.example.verification

import com.example.domain.model.ClinicalCaseInput
import com.example.domain.vision.EcgReading
import com.example.domain.vision.ImagingReading
import com.example.domain.vision.LabTableReading
import com.example.domain.vision.VisionAnalyte
import com.example.domain.vision.VisionKind
import com.example.domain.vision.VisionLabBinder
import com.example.domain.vision.VisionPrompts
import com.example.domain.vision.VisionReadingParser
import java.io.File

/**
 * PR-018 — the headless contract for the unified vision engine.
 *
 * Why this file exists: three camera buttons are a claim until something executes the code behind them.
 * The Compose screens cannot be compiled in this sandbox, so everything that *decides* what a photograph
 * becomes is executed here, on the shapes the model actually returns:
 *
 *  * the gateway wraps every answer in a **Sectioned text envelope**, so the model's JSON arrives inside
 *    prose — `extractJsonObject` has to find it, and survive a `}` that lives inside a string value;
 *  * classic Arabic-laboratory abbreviations are printed, not modern names (`S-GOT`, `S-GPT`, `S.Urea`,
 *    `RBS`, `Hb`), so the mapping is asserted end-to-end: model JSON → parsed table → written field;
 *  * a report can print `88` for creatinine in µmol/L, and writing that into a mg/dL field would look
 *    like kidney injury — the refusal is asserted, not assumed;
 *  * and the wiring itself is grepped, because a controller that is never remembered is the exact defect
 *    PR-004 shipped and PR-018 must not repeat.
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

    // ------------------------------------------------------------------------------------------------
    // 1. The envelope: a JSON object has to be lifted out of the gateway's own wrapping.
    // ------------------------------------------------------------------------------------------------
    val wrapped = """
        ## 1 · الملخص السريري
        تمت قراءة الصورة بنجاح.

        ```json
        {"labs":[{"name":"S-GOT","standard":"AST","value":"45","unit":"U/L","ref":"<40"}],"notes":"HI"}
        ```
        ## 4 · المصادر
        - تقرير المريض (صورة).
    """.trimIndent()

    val lifted = VisionReadingParser.extractJsonObject(wrapped)
    check("envelope.lifts.object", lifted != null, "no object found")
    check("envelope.keeps.fields", lifted?.optJSONArray("labs")?.length() == 1)

    // A brace inside a string must not truncate the object. Laboratories print things like "bias }".
    val tricky = """preface {"notes":"closing brace } inside a string","labs":[]} tail"""
    val liftedTricky = VisionReadingParser.extractJsonObject(tricky)
    check("envelope.brace.in.string", liftedTricky?.optString("notes") == "closing brace } inside a string")
    check("envelope.no.object", VisionReadingParser.extractJsonObject("no json here at all") == null)

    // ------------------------------------------------------------------------------------------------
    // 2. Laboratory parsing: the classic abbreviations, wrapped or bare.
    // ------------------------------------------------------------------------------------------------
    val jsonLabs = """
        ## 1 · الملخص
        {"labs":[
          {"name":"S-GOT","standard":"","value":"45","unit":"U/L","ref":"up to 40"},
          {"name":"SGPT","standard":"","value":"١٢٠","unit":"U/L","ref":"<45"},
          {"name":"S.Urea","standard":"","value":"62","unit":"mg/dL","ref":"15-45"},
          {"name":"RBS","standard":"","value":"٢١٠","unit":"mg/dl","ref":"70-140"},
          {"name":"Hb","standard":"","value":"9.4","unit":"g/dL","ref":"13-17"},
          {"name":"K","standard":"","value":"5.8","unit":"mmol/L","ref":"3.5-5.1"},
          {"name":"Creatinine","standard":"","value":"88","unit":"µmol/L","ref":"62-106"}
        ],"notes":"ورقة كيمياء حيوية"}
    """.trimIndent()

    val labs = VisionReadingParser.parseLabs(jsonLabs)
    fun LabTableReading.byStandard(standard: String): VisionAnalyte? = analytes.firstOrNull { it.standard == standard }
    check("labs.parsed.count", labs.analytes.size == 7, "got ${labs.analytes.size}")
    check("labs.sgot.to.ast", labs.byStandard("AST")?.value == "45", "AST=${labs.byStandard("AST")?.value}")
    check("labs.sgpt.to.alt", labs.byStandard("ALT")?.value == "120", "Arabic-Indic digits")
    check("labs.surea.to.bun", labs.byStandard("BUN")?.value == "62")
    check("labs.rbs.to.glucose", labs.byStandard("GLUCOSE")?.value == "210")
    check("labs.hb.to.hgb", labs.byStandard("HGB")?.value == "9.4")
    check("labs.k.to.potassium", labs.byStandard("POTASSIUM")?.value == "5.8")
    check("labs.creatinine.unit.kept", labs.byStandard("CREATININE")?.unit == "µmol/L")

    // No JSON at all: the line scan must still rescue a plain printout.
    val plain = """
        S-GOT 45 U/L
        S-GPT: 132 U/L
        RBS = 210 mg/dl
        Hb 9.4 g/dL
    """.trimIndent()
    val scanned = VisionReadingParser.parseLabs(plain)
    check("labs.linescan.ast", scanned.byStandard("AST")?.value == "45")
    check("labs.linescan.alt", scanned.byStandard("ALT")?.value == "132")
    check("labs.linescan.glucose", scanned.byStandard("GLUCOSE")?.value == "210")
    check("labs.linescan.hgb", scanned.byStandard("HGB")?.value == "9.4")

    // Detection limits and decimal commas must survive as values, not be dropped.
    val limits = VisionReadingParser.parseLabs(
        """{"labs":[{"name":"CRP","value":"<0.5","unit":"mg/L"},{"name":"INR","value":"1,2"}]}"""
    )
    check("labs.detection.limit", limits.byStandard("CRP")?.value?.contains("0.5") == true, "CRP=${limits.byStandard("CRP")?.value}")
    check("labs.decimal.comma", limits.byStandard("INR")?.value == "1.2", "INR=${limits.byStandard("INR")?.value}")

    // ------------------------------------------------------------------------------------------------
    // 3. Binding: the first value wins, the unit is checked, nothing is dropped.
    // ------------------------------------------------------------------------------------------------
    val typed = ClinicalCaseInput(labAstUL = "38", labCreatinineMgDl = "")
    val applied = VisionLabBinder.applyLabs(typed, labs)

    check("bind.ast.not.overwritten", applied.input.labAstUL == "38", "typed 38 became ${applied.input.labAstUL}")
    check("bind.ast.reported.as.kept", applied.keptExisting.any { it.value == "45" })
    check("bind.alt.written", applied.input.labAltUL == "120")
    check("bind.bun.written", applied.input.labBunMgDl == "62")
    check("bind.glucose.written", applied.input.labGlucoseMgDl == "210")
    check("bind.hgb.written", applied.input.labHbGdL == "9.4")
    check("bind.potassium.written", applied.input.labPotassiumMeqL == "5.8")
    // 88 µmol/L is NOT 88 mg/dL: the field must stay empty and the line must be visible.
    check("bind.creatinine.refused", applied.input.labCreatinineMgDl.isBlank())
    check("bind.creatinine.surfaced", applied.input.otherLabs.contains("88"))
    check("bind.creatinine.explains.unit", applied.input.otherLabs.contains("µmol/L"))
    check("bind.changed", applied.changedInput)
    check("bind.summary.counts.filled", applied.summary(true).contains(applied.filled.size.toString()))

    // A blank value is not a reading; it must not write or accuse.
    val blankValue = VisionLabBinder.applyLabs(
        ClinicalCaseInput(),
        LabTableReading(listOf(VisionAnalyte("S-GOT", "AST", "", "U/L", "")))
    )
    check("bind.blank.value.ignored", blankValue.input.labAstUL.isBlank() && blankValue.filled.isEmpty())

    // Every writable field must round-trip, or the binder's `when` has a hole the compiler does not see.
    var roundTrip = true
    for (field in VisionLabBinder.WRITABLE_FIELDS) {
        val written = VisionLabBinder.writeField(ClinicalCaseInput(), field, "7")
        if (written == null || VisionLabBinder.readField(written, field) != "7") roundTrip = false
    }
    check("bind.writable.fields.roundtrip", roundTrip, "a field in WRITABLE_FIELDS has no read/write arm")
    check("bind.unknown.field.null", VisionLabBinder.writeField(ClinicalCaseInput(), "notAField", "7") == null)
    check("bind.unknown.field.reads.blank", VisionLabBinder.readField(ClinicalCaseInput(), "notAField").isBlank())

    // ------------------------------------------------------------------------------------------------
    // 4. Imaging: modality picks the home field, the block is always appended, notes survive.
    // ------------------------------------------------------------------------------------------------
    val ct = VisionReadingParser.parseImaging(
        """
        {"modality":"CT","region":"chest","findings":["bilateral lower-lobe consolidation","small effusion"],
         "impression":"community-acquired pneumonia"}
        """.trimIndent()
    )
    check("imaging.parsed.modality", ct.modality == "CT")
    check("imaging.parsed.findings", ct.findings.size == 2)
    check("imaging.parsed.impression", ct.impression.contains("pneumonia"))

    val imaged = VisionLabBinder.applyImaging(ClinicalCaseInput(), ct)
    check("imaging.ct.field", imaged.input.ctFindings.contains("consolidation"))
    check("imaging.appended.to.reports", imaged.input.otherReports.contains("الانطباع"))
    check("imaging.report.block", imaged.reportBlock.contains("CT"))
    // A clinician's own note is never replaced.
    val ownNote = VisionLabBinder.applyImaging(ClinicalCaseInput(ctFindings = "my own read"), ct)
    check("imaging.keeps.own.read", ownNote.input.ctFindings == "my own read")
    // Unknown modality: still appended, never guessed into a field.
    val xr = VisionLabBinder.applyImaging(ClinicalCaseInput(), VisionReadingParser.parseImaging("""{"modality":"PET","findings":["uptake"]}"""))
    check("imaging.unknown.modality.appends.only", xr.input.otherReports.contains("uptake") && xr.input.ctFindings.isBlank())

    // ------------------------------------------------------------------------------------------------
    // 5. ECG: a tracing is a block, never one number.
    // ------------------------------------------------------------------------------------------------
    val ecg = VisionReadingParser.parseEcg(
        """
        {"rhythm":"sinus tachycardia","rate":"118","axis":"normal","pr":"140 ms","qrs":"90 ms",
         "qtc":"430 ms","findings":["ST depression V4-V6"],"impression":"ischaemia"}
        """.trimIndent()
    )
    check("ecg.parsed.rhythm", ecg.rhythm.contains("sinus"))
    check("ecg.parsed.rate", ecg.rate == "118")
    val ecgBound = VisionLabBinder.applyEcg(ClinicalCaseInput(), ecg)
    check("ecg.block.has.qtc", ecgBound.reportBlock.contains("430"))
    check("ecg.block.has.impression", ecgBound.reportBlock.contains("ischaemia"))
    check("ecg.no.single.field", ecgBound.filled.isEmpty())
    check("ecg.not.empty", !ecg.isEmpty)

    // ------------------------------------------------------------------------------------------------
    // 6. Prompts: each kind asks for its own schema, and the abbreviation table is in the lab prompt.
    // ------------------------------------------------------------------------------------------------
    val labPrompt = VisionPrompts.forKind(VisionKind.LAB_TABLE, true)
    val imagingPrompt = VisionPrompts.forKind(VisionKind.IMAGING, false)
    val ecgPrompt = VisionPrompts.forKind(VisionKind.ECG, false)
    val assistantPrompt = VisionPrompts.forKind(VisionKind.ASSISTANT, false)

    check("prompt.lab.json", labPrompt.contains("JSON"))
    check("prompt.lab.abbrev.sgot", labPrompt.contains("S-GOT"))
    check("prompt.lab.abbrev.sgpt", labPrompt.contains("S-GPT"))
    check("prompt.lab.keys", labPrompt.contains("\"labs\""))
    check("prompt.imaging.keys", imagingPrompt.contains("\"impression\"") && imagingPrompt.contains("\"findings\""))
    check("prompt.imaging.json", imagingPrompt.contains("JSON"))
    check("prompt.ecg.keys", ecgPrompt.contains("\"qtc\"") && ecgPrompt.contains("\"rhythm\""))
    // The gateway wraps every answer in four sections; the assistant prompt names them so a vision answer
    // arrives in the same shape as a text one (and the screen's renderer needs no second path).
    check(
        "prompt.assistant.four.sections",
        listOf("assessment", "plan", "investigations", "references").all { assistantPrompt.contains(it) }
    )
    check("prompt.all.distinct", setOf(labPrompt, imagingPrompt, ecgPrompt, assistantPrompt).size == 4)
    check("prompt.all.nonblank", listOf(labPrompt, imagingPrompt, ecgPrompt, assistantPrompt).all { it.length > 100 })

    // ------------------------------------------------------------------------------------------------
    // 7. Wiring: a controller nobody remembered is the PR-004 defect repeated.
    // ------------------------------------------------------------------------------------------------
    fun source(path: String): String = runCatching { File(path).readText() }.getOrDefault("")

    /**
     * The same file with its comments removed.
     *
     * Needed for the assertions that search for *code*: `AlQahwiAssistantSection` carries a comment that
     * names `Modifier.verticalScroll` to explain why it must never be used again, and a naive grep reads
     * that warning as the defect itself.
     */
    fun code(path: String): String = source(path).lines()
        .filterNot { line ->
            val t = line.trim()
            t.startsWith("//") || t.startsWith("/*") || t.startsWith("*") || t.startsWith("*/")
        }
        .joinToString("\n")

    val tab = source("app/src/main/java/com/example/ui/screens/CaseAnalyzerTab.kt")
    check("wiring.tab.exists", tab.isNotEmpty())
    check("wiring.tab.takes.controller", tab.contains("visionController: VisionCaptureController?"))
    check("wiring.tab.lab.card", tab.contains("VisionLabTableCard("))
    check("wiring.tab.imaging.actions", tab.contains("VisionImagingActions("))

    val screen = source("app/src/main/java/com/example/ui/screens/ClinicalIntelligenceScreen.kt")
    check("wiring.screen.remembers.controller", screen.contains("rememberVisionCaptureController("))
    check("wiring.screen.passes.controller", screen.contains("visionController = visionController"))
    check("wiring.screen.reports.outcome", screen.contains("VisionResultDialogs("))
    check("wiring.screen.assistant.attachment", screen.contains("attachedImage = visionController.attachment"))

    val assistant = source("app/src/main/java/com/example/ui/components/AlQahwiAssistantSection.kt")
    check("wiring.assistant.camera", assistant.contains("alqahwi_attach_camera"))
    check("wiring.assistant.vision.call", assistant.contains("ClinicalVisionClient.interpret("))
    check("wiring.assistant.prompt", assistant.contains("VisionPrompts.assistant("))
    check("wiring.assistant.single.use", assistant.contains("onClearImage()"))
    // A comment in that file forbids this modifier outright: the host is already a LazyColumn, and a
    // nested vertical scroll throws on unbounded height (the PR-004 crash). Assert the *call*, not the word.
    val assistantCode = code("app/src/main/java/com/example/ui/components/AlQahwiAssistantSection.kt")
    check(
        "wiring.assistant.no.scroll",
        !assistantCode.contains("verticalScroll"),
        "the host LazyColumn scrolls"
    )

    val buttons = source("app/src/main/java/com/example/ui/vision/VisionCaptureButtons.kt")
    check("wiring.buttons.exist", buttons.isNotEmpty())
    check("wiring.buttons.ecg", buttons.contains("VisionKind.ECG"))
    check("wiring.buttons.imaging", buttons.contains("VisionKind.IMAGING"))

    // The brittle regex reader must be marked, and its offline use must be deliberate.
    val regexReader = source("app/src/main/java/com/example/domain/labs/LabReportReader.kt")
    check("retire.regex.deprecated", regexReader.contains("@Deprecated"))
    check("retire.regex.offline.reason", regexReader.contains("OFFLINE fallback"))

    // The existing vision contract is untouched: same endpoint, same envelope, no client-side model.
    val client = source("app/src/main/java/com/example/data/remote/vision/ClinicalVisionClient.kt")
    check("contract.endpoint", client.contains("/v1/chat/completions"))
    check("contract.max.image", client.contains("5_000_000"))
    check("contract.single.image", client.contains("images"))

    // Version parity: an APK the server does not describe is how a phone stays "up to date" and stale.
    val gradle = source("app/build.gradle.kts")
    val gateway = source("cloudflare-worker/src/gateway.js")
    check("version.gradle.code", gradle.contains("versionCode = 4"))
    check("version.gradle.name", gradle.contains("versionName = \"1.6.0\""))
    check("version.gateway.code", gateway.contains("latest_version_code: 4"))
    check("version.gateway.name", gateway.contains("latest_version_name: \"1.6.0\""))

    if (failures == 0) {
        println("VISION STRUCTURED READER CHECKS PASSED ($checks)")
    } else {
        println("VISION STRUCTURED READER FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
