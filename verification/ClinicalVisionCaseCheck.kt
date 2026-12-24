package com.example.verification

import com.example.domain.vision.CaseVisionPrompt
import java.io.File

/**
 * PR-021 — the headless contract for the camera-to-case path.
 *
 * The Compose screens cannot be compiled in this sandbox, so what is executed here is everything that
 * *decides* what a photograph of a fracture becomes:
 *
 *  * the question — the canon, the four output sections and the JSON keys the tabs are filled from;
 *  * the splitter — a reply that arrives as prose must still land in the four sections, in Arabic and in
 *    English, including the shapes a model actually writes (`**القسم الأول**`, `Section 2 —`, `القسم 3:`);
 *  * and the wiring, grepped file by file, because a launcher that is never remembered, or an
 *    `analyzeCaseWithVision` that nothing calls, is a claim rather than a feature.
 *
 * The upload budget is asserted from the compressor itself rather than repeated here: if someone raises
 * the long edge past 1024 px, this suite fails instead of the clinic's data plan.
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

    // ------------------------------------------------------------------------------------------------
    // 1. The canon. Campbell's 15th edition is the reference the orthopaedic answer is anchored to, and
    //    the count is quoted with it — a canon named without its extent is a citation, not a standard.
    // ------------------------------------------------------------------------------------------------
    val arabicQuestion = CaseVisionPrompt.buildQuestion("كسر في الطرف السفلي، 34 سنة.", isArabic = true)
    val englishQuestion = CaseVisionPrompt.buildQuestion("Distal radius fracture, 34 y.", isArabic = false)

    check("canon.named", arabicQuestion.contains("Campbell"))
    check("canon.edition", arabicQuestion.contains("15th Edition"))
    check("canon.protocols", arabicQuestion.contains(CaseVisionPrompt.ORTHOPAEDIC_PROTOCOLS.toString()))
    check("canon.latin.preserved", arabicQuestion.contains("AO/OTA"))
    check("canon.codable.rule", arabicQuestion.contains("AO/OTA not codable from this image"))

    // ------------------------------------------------------------------------------------------------
    // 2. The four sections, in the contract's order, and each one bound to the JSON field the tabs read.
    // ------------------------------------------------------------------------------------------------
    val titles = CaseVisionPrompt.sectionTitles(isArabic = true)
    check("sections.count", titles.size == 4)
    titles.forEachIndexed { index, title ->
        check("sections.present.${index + 1}", arabicQuestion.contains(title), title.take(28))
    }
    check("sections.order", arabicQuestion.indexOf(titles[0]) < arabicQuestion.indexOf(titles[1]) &&
        arabicQuestion.indexOf(titles[1]) < arabicQuestion.indexOf(titles[2]) &&
        arabicQuestion.indexOf(titles[2]) < arabicQuestion.indexOf(titles[3]))

    listOf(
        "identifiedTopic",
        "availableInformationSummary",
        "establishedMedicalEvidence",
        "publishedGuidelinesSummary",
        "researchFindingsSummary",
        "aiEducationalInterpretation",
        "missingInformation",
        "differentialDiagnoses",
        "relevantInvestigations",
        "traceableReferences",
        "rankedDifferentialRationale",
        "protocolDoses"
    ).forEach { key ->
        check("json.key.$key", arabicQuestion.contains("\"$key\""))
    }

    // The image is the source of truth, and a finding that is not on the film may not be described as seen.
    check("image.discipline", arabicQuestion.contains("ON THE IMAGE") && arabicQuestion.contains("ABSENT"))
    check("alara.rule", arabicQuestion.contains("ALARA"))
    check("dose.unit.rule", arabicQuestion.contains("mg/kg"))
    check("language.arabic", arabicQuestion.contains("Answer in Arabic"))
    check("language.english", englishQuestion.contains("Answer in English"))
    check("empty.case.still.reads", CaseVisionPrompt.buildQuestion("", isArabic = true)
        .contains("read the image alone"))

    // ------------------------------------------------------------------------------------------------
    // 3. The splitter. Prose is not a failure mode to be discarded — it is the most likely shape.
    // ------------------------------------------------------------------------------------------------
    val proseArabic = """
        القسم الأول: التقييم السريري والشعاعي
        - كسر الشعاع البعيد، مصنف AO/OTA 2R3A2.
        - الثبات: غير ثابت بعد الردّ.

        **القسم الثاني**: الخطة الجراحية
        - تثبيت داخلي بصفيحة كفّية، جرعة سيفازولين 2 غ.

        القسم 3: ترشيد الاستقصاءات (ALARA)
        - أشعة مقطعية فقط إذا لم تتضح المفصلية.

        القسم الرابع: المراجع
        - Campbell's Operative Orthopaedics, 15th ed.
    """.trimIndent()
    val arabicSections = CaseVisionPrompt.splitSections(proseArabic)
    check("split.ar.one", arabicSections.one.contains("AO/OTA 2R3A2"))
    check("split.ar.two", arabicSections.two.contains("سيفازولين"))
    check("split.ar.three", arabicSections.three.contains("ALARA"))
    check("split.ar.four", arabicSections.four.contains("Campbell"))
    check("split.ar.no.bleed", !arabicSections.two.contains("AO/OTA 2R3A2"))

    val proseEnglish = """
        Section 1 — Clinical & radiological assessment
        Displaced midshaft femur fracture, AO/OTA 32-A3, unstable.
        Section 2: Surgical plan
        Intramedullary nailing; cefazolin 2 g at induction.
        Section 3: Investigations
        No CT unless the fracture is articular.
        Section 4: References
        Campbell's Operative Orthopaedics, 15th Edition.
    """.trimIndent()
    val englishSections = CaseVisionPrompt.splitSections(proseEnglish)
    check("split.en.one", englishSections.one.contains("32-A3"))
    check("split.en.two", englishSections.two.contains("Intramedullary"))
    check("split.en.three", englishSections.three.contains("No CT"))
    check("split.en.four", englishSections.four.contains("Campbell"))
    check("split.en.section4.not.section1", !englishSections.one.contains("15th Edition"))

    // A reply with no headings must not be lost: it becomes Section 1 rather than an empty result.
    val headingless = CaseVisionPrompt.splitSections("Fracture of the distal radius, dorsally displaced.")
    check("split.headingless.kept", headingless.one.contains("distal radius"))
    check("split.headingless.rest.empty", headingless.two.isBlank() && headingless.four.isBlank())
    check("split.blank", CaseVisionPrompt.splitSections("   ").joined().isBlank())

    // ------------------------------------------------------------------------------------------------
    // 4. The upload budget: read from the compressor, not repeated.
    // ------------------------------------------------------------------------------------------------
    val compressor = source("app/src/main/java/com/example/data/remote/vision/ClinicalImageCompressor.kt")
    check("compressor.max.edge", compressor.contains("MAX_EDGE: Int = 1024"))
    check("compressor.quality.ladder", compressor.contains("QUALITY_LADDER"))
    // The contract's 80 % is the ladder's first rung, and the prompt's constant must agree with it.
    check("compressor.top.quality", compressor.contains("TOP_QUALITY: Int = 80"))
    check("compressor.ladder.starts.top", compressor.contains("intArrayOf(TOP_QUALITY, 75, 65, 55, MIN_QUALITY)"))
    check("prompt.jpeg.quality", CaseVisionPrompt.JPEG_QUALITY == 80)
    check("prompt.max.edge", CaseVisionPrompt.MAX_IMAGE_EDGE == 1024)

    // ------------------------------------------------------------------------------------------------
    // 5. The wiring, grepped. Each of these is a line whose absence makes the feature a description.
    // ------------------------------------------------------------------------------------------------
    val viewModel = source("app/src/main/java/com/example/ui/viewmodel/ClinicalIntelligenceViewModel.kt")
    check("vm.function", viewModel.contains("fun analyzeCaseWithVision("))
    check("vm.compresses", viewModel.contains("ClinicalImageCompressor.compress("))
    check("vm.off.main", viewModel.contains("withContext(Dispatchers.IO)"))
    check("vm.uses.prompt", viewModel.contains("CaseVisionPrompt.buildQuestion("))
    check("vm.maps", viewModel.contains("CaseVisionMapper.map("))
    check("vm.fallback.to.text", viewModel.contains("analyzeClinicalCase(isArabic = isArabic, bypassPiiWarning = true)"))
    check("vm.dual.track.first", viewModel.contains("refreshDualTrackAnalysis(isArabic = isArabic, enrichWithVaults = true)"))
    check("vm.pii.resumes.image", viewModel.contains("analyzeCaseWithVision(\n                caseInput = imagePending.caseInput"))

    val mainActivity = source("app/src/main/java/com/example/MainActivity.kt")
    check("activity.wired", mainActivity.contains("clinicalVm.analyzeCaseWithVision("))
    check("activity.busy", mainActivity.contains("caseVisionBusy"))
    check("activity.notice", mainActivity.contains("dismissCaseVisionNotice()"))

    val screen = source("app/src/main/java/com/example/ui/screens/ClinicalIntelligenceScreen.kt")
    check("screen.hoisted", screen.contains("rememberCaseImageAttachment("))
    check("screen.one.action", screen.contains("if (attached != null) onAnalyzeCaseWithImage(attached) else onAnalyzeCase()"))
    check("screen.no.webview", !screen.contains("WebView"))
    check("screen.stays.native", !screen.contains("ROUTE_QAHWI_WEB"))

    val tab = source("app/src/main/java/com/example/ui/screens/CaseAnalyzerTab.kt")
    check("tab.card", tab.contains("CaseAttachmentCard("))
    check("tab.item.key", tab.contains("case_attachment\""))
    check("tab.label.image", tab.contains("تحليل الحالة + الصورة"))
    check("tab.notice.key", tab.contains("case_vision_notice"))

    val attachment = source("app/src/main/java/com/example/ui/vision/CaseImageAttachment.kt")
    check("capture.contract", attachment.contains("ActivityResultContracts.TakePicture()"))
    check("pick.contract", attachment.contains("ActivityResultContracts.GetContent()"))
    check("pick.mime", attachment.contains("image/*") && attachment.contains("IMAGE_MIME"))
    // Kotlin nests block comments, so an `image/*` written in a KDoc opens a comment that never closes and
    // the file stops parsing at the end of its header — which is exactly what the first CI run found. The
    // headless suite compiles only the Android-free surface, so the whole tree is scanned for the shape.
    val nestedCommentRisk = File("app/src/main/java").walkTopDown()
        .filter { it.extension == "kt" }
        .flatMap { file ->
            file.readLines().asSequence().mapIndexed { index, line ->
                Triple(file.path, index + 1, line)
            }
        }
        .filter { (_, _, line) ->
            val trimmed = line.trimStart()
            (trimmed.startsWith("*") || trimmed.startsWith("//")) && trimmed.contains("/*")
        }
        .toList()
    check(
        "no.nested.comments",
        nestedCommentRisk.isEmpty(),
        nestedCommentRisk.take(3).joinToString { "${it.first}:${it.second}" }
    )

    check("capture.fileprovider", attachment.contains("LabScanCapture.newPhotoTarget("))
    check("capture.cleans.up", attachment.contains("LabScanCapture.delete("))

    val mapper = source("app/src/main/java/com/example/data/repository/CaseVisionMapper.kt")
    check("mapper.json.first", mapper.contains("parseCaseAnalysisJson("))
    check("mapper.prose.fallback", mapper.contains("CaseVisionPrompt.splitSections("))
    check("mapper.never.invents.differentials", mapper.contains("differentialDiagnoses = emptyList()"))
    // `lineSequence()` returns a Sequence: without the final materialisation the declared List<String>
    // return type is a compile error in the real build, and CI is where that was found.
    check("mapper.returns.list", mapper.contains(".toList()"))

    // The text analyzer must carry the same canon, or a typed fracture and a photographed one would be
    // classified against two different references.
    val caseProvider = source("app/src/main/java/com/example/data/repository/AiCaseProvider.kt")
    check("text.prompt.canon", caseProvider.contains("ORTHOPAEDIC_CANON"))
    check("text.prompt.aoota", caseProvider.contains("AO/OTA not codable from the entered data"))

    // ------------------------------------------------------------------------------------------------
    // 6. Regression: nothing this feature needs may have been removed from the frozen surface.
    // ------------------------------------------------------------------------------------------------
    val safety = source("app/src/main/java/com/example/data/repository/ClinicalSafetyScreener.kt")
    check("regression.screener", safety.isNotBlank())
    check("regression.drug.registry", File("app/src/main/assets/drug_registry.json").exists())
    check("regression.room.version", source("app/src/main/java/com/example/data/local/JournalDatabase.kt")
        .contains("version = 3"))

    println("== CLINICAL VISION CASE (PR-021) ==")
    if (failures == 0) {
        println("CLINICAL VISION CASE CHECKS PASSED ($checks)")
    } else {
        println("CLINICAL VISION CASE FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
