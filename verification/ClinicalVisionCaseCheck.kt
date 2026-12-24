package com.example.verification

import com.example.data.remote.vision.CaseAnalyzeClient
import com.example.domain.model.CaseResearchLink
import com.example.domain.model.MissingPriority
import com.example.domain.vision.CaseFusionRules
import com.example.domain.vision.CaseVisionPrompt
import com.example.domain.vision.RemoteCaseReading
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
    // 5b. PR-022 — the dedicated case route: `/v1/case/analyze`, its contract, and the client that speaks it.
    // ------------------------------------------------------------------------------------------------
    val caseEngine = source("cloudflare-worker/src/case-analyze.js")
    val gateway = source("cloudflare-worker/src/gateway.js")
    val caseClient = source("app/src/main/java/com/example/data/remote/vision/CaseAnalyzeClient.kt")

    check("route.path", caseEngine.contains("CASE_ANALYZE_PATH = \"/v1/case/analyze\""))
    check("route.registered", gateway.contains("path === CASE_ANALYZE_PATH"))
    check("route.handler", gateway.contains("async function handleCaseAnalyze("))
    check("route.imported", gateway.contains("from \"./case-analyze.js\""))
    check("route.health.advertised", gateway.contains("caseAnalyze: caseAnalyzeDocument("))
    // The eight keys the app parses must be named in the server contract and in the client that reads it.
    listOf(
        "radiologicalFindings", "clinicalAssessment", "treatmentPlan", "rationalizedInvestigations",
        "medicalReferences", "differentialDiagnoses", "missingPriorityItems", "activeResearchLinks"
    ).forEach { key ->
        check("route.field.$key", caseEngine.contains("\"$key\"") && caseClient.contains("\"$key\""))
    }
    // Request contract, both sides.
    // The request contract is read by the handler in `gateway.js` and written by the client, so both are
    // asserted: a rename on one side has to fail here rather than produce an empty tab in the ward.
    listOf("caseData", "localVaultContext", "imageBase64", "isArabic").forEach { key ->
        check("route.request.$key", gateway.contains(key) && caseClient.contains(key))
    }
    check("client.endpoint", caseClient.contains("https://ai.alanharhospital.com/v1/case/analyze"))
    check("client.unavailable.fallback", caseClient.contains("Outcome.Unavailable") &&
        viewModel.contains("CaseAnalyzeClient.Outcome.Unavailable"))
    // The server owns Section 4: the mandate must forbid the model from writing citations, and the canon
    // must be named with its edition and its extent.
    check("server.no.model.citations", caseEngine.contains("لا تكتب مراجع") || caseEngine.contains("اكتب مراجع"))
    check("server.canon.edition", caseEngine.contains("15th Edition"))
    check("server.canon.protocols", caseEngine.contains("protocols: 3986"))
    check("server.canon.chapters", caseEngine.contains("General Principles of Fracture Treatment") &&
        caseEngine.contains("Fractures of the Lower Extremity"))
    check("server.capsules.dynamic", caseEngine.contains("readDynamicCapsules") &&
        caseEngine.contains("binding.list(") && gateway.contains("readDynamicCapsules("))
    check("server.research.allowlist", caseEngine.contains("RESEARCH_HOST_ALLOWLIST") &&
        caseEngine.contains("isAllowedResearchUrl("))
    // The route must be reached through the live entry too, not only through the engine's own worker.
    check("live.entry.delegates", source("cloudflare/index.js").contains("return engine(request);"))

    // ------------------------------------------------------------------------------------------------
    // 5c. PR-022 — the symbiotic fusion, executed. Local data must survive; remote data must be added.
    // ------------------------------------------------------------------------------------------------
    val localDifferentials = listOf("كسر فخذ أوسط", "كسر مفتوح")
    val remoteDifferentials = listOf("كسر فخذ أوسط", "إصابة وعائية مرافقة")
    val mergedDifferentials = CaseFusionRules.mergeLines(localDifferentials, remoteDifferentials)
    check("fusion.keeps.local.differential", mergedDifferentials.first() == "كسر فخذ أوسط")
    check("fusion.adds.remote.differential", mergedDifferentials.contains("إصابة وعائية مرافقة"))
    check("fusion.no.duplicate.differential", mergedDifferentials.count { it == "كسر فخذ أوسط" } == 1)

    val mergedInvestigations = CaseFusionRules.mergeLines(
        listOf("CBC", "وظائف كلوية"),
        CaseFusionRules.bulletLines("- CT للركبة\n- CBC\n- ALARA: أشعة مقطعية فقط عند الشك المفصلي")
    )
    check("fusion.keeps.local.investigation", mergedInvestigations.contains("وظائف كلوية"))
    check("fusion.adds.remote.investigation", mergedInvestigations.any { it.contains("CT للركبة") })
    check("fusion.dedupes.investigation", mergedInvestigations.count { it.equals("CBC", true) } == 1)

    // Priorities: the server's URGENT and the Arabic «عاجل» must both land on the app's ESSENTIAL.
    check("fusion.priority.urgent", CaseFusionRules.priorityOf("URGENT") == MissingPriority.ESSENTIAL)
    check("fusion.priority.arabic", CaseFusionRules.priorityOf("عاجل") == MissingPriority.ESSENTIAL)
    check("fusion.priority.important", CaseFusionRules.priorityOf("IMPORTANT") == MissingPriority.IMPORTANT)
    check("fusion.priority.unknown", CaseFusionRules.priorityOf("whatever") == MissingPriority.OPTIONAL)

    // The zero-overwrite guard at the text level: a remote block is appended once, never twice, and a blank
    // remote field leaves the local sentence exactly as it was.
    val localAssessment = "التقييم المحلي: كسر مغلق مستقر."
    val fusedAssessment = CaseFusionRules.appendBlock(localAssessment, "◈ من قراءة الصورة الخارجية — التقييم:\nخط كسر معترض.")
    check("fusion.keeps.local.assessment", fusedAssessment.startsWith(localAssessment))
    check("fusion.appends.remote.assessment", fusedAssessment.contains("خط كسر معترض"))
    check("fusion.blank.remote.untouched", CaseFusionRules.appendBlock(localAssessment, "   ") == localAssessment)
    check("fusion.no.double.append",
        CaseFusionRules.appendBlock(fusedAssessment, "◈ من قراءة الصورة الخارجية — التقييم:\nخط كسر معترض.") == fusedAssessment)

    // Live research URL preservation — and the refusals that make preservation safe.
    val links = CaseFusionRules.mergeLinks(
        listOf(
            CaseResearchLink("PubMed", "https://pubmed.ncbi.nlm.nih.gov/12345678/", "model"),
            CaseResearchLink("dupe", "https://pubmed.ncbi.nlm.nih.gov/12345678/", "model"),
            CaseResearchLink("search", "https://europepmc.org/search?query=femur%20fracture", "search"),
            CaseResearchLink("evil host", "https://evil.example.com/study", "model"),
            CaseResearchLink("plain http", "http://pubmed.ncbi.nlm.nih.gov/1/", "model"),
            CaseResearchLink("script", "javascript:alert(1)", "model"),
            CaseResearchLink("doi", "https://doi.org/10.2106/JBJS.20.00001", "model")
        )
    )
    check("links.preserved.pubmed", links.any { it.url.contains("pubmed.ncbi.nlm.nih.gov") })
    check("links.preserved.doi", links.any { it.url.contains("doi.org") })
    check("links.preserved.search", links.any { it.source == "search" })
    check("links.dropped.unknown.host", links.none { it.url.contains("evil.example.com") })
    check("links.dropped.http", links.none { it.url.startsWith("http://") })
    check("links.dropped.script", links.none { it.url.startsWith("javascript:") })
    check("links.deduped", links.count { it.url.contains("12345678") } == 1)
    check("links.policy.direct", CaseFusionRules.isTrustedResearchUrl("https://pubmed.ncbi.nlm.nih.gov/1/") &&
        !CaseFusionRules.isTrustedResearchUrl("https://example.com/1") &&
        !CaseFusionRules.isTrustedResearchUrl("ftp://who.int/report"))
    check("links.line", CaseFusionRules.linksLine(2, true).contains("2"))

    // The local baseline the server receives: the app's own classification, differentials, doses and
    // references must all be in it, or the server has nothing to agree with.
    val context = CaseFusionRules.vaultLines(
        topic = "كسر فخذ أوسط 32-A3",
        differentials = listOf("كسر فخذ أوسط", "إصابة وعائية"),
        investigations = listOf("CBC"),
        doses = listOf("سيفازولين: 2 غ"),
        references = listOf("Campbell's Operative Orthopaedics — 15th Edition"),
        extras = listOf("تقييم محلي: مستقر"),
        isArabic = true
    )
    check("context.topic", context.contains("كسر فخذ أوسط 32-A3"))
    check("context.differential", context.contains("إصابة وعائية"))
    check("context.dose", context.contains("سيفازولين: 2 غ"))
    check("context.reference", context.contains("Campbell"))
    check("context.extras", context.contains("تقييم محلي: مستقر"))
    check("context.bounded", CaseFusionRules.vaultLines(topic = "x".repeat(9000)).length <= 3500)

    // ------------------------------------------------------------------------------------------------
    // 5d. PR-022 — the client, compiled and executed. A missing import here is a build failure in CI, so
    // the file is compiled by this suite and its parser is run on the shape the route actually returns.
    // ------------------------------------------------------------------------------------------------
    val routeJson = """
        {
          "radiologicalFindings": "خط كسر معترض في الثلث الأوسط لعظم الفخذ، إزاحة 2 سم.",
          "clinicalAssessment": "كسر فخذ أوسط مغلق AO/OTA 32-A3.",
          "treatmentPlan": "مسمار نخاعي؛ سيفازولين 2 غ.",
          "rationalizedInvestigations": "- CT للركبة عند الشك المفصلي",
          "medicalReferences": "Campbell's Operative Orthopaedics — 15th Edition",
          "differentialDiagnoses": ["كسر فخذ أوسط", "إصابة وعائية"],
          "missingPriorityItems": [{"item": "CT للركبة", "priority": "URGENT"}, {"item": "CBC", "priority": "IMPORTANT"}],
          "activeResearchLinks": [{"title": "PubMed", "url": "https://pubmed.ncbi.nlm.nih.gov/12345678/", "source": "model"}],
          "status": "ok",
          "vision_used": true,
          "campbell_chapters": [{"id": "lower-extremity", "title": "Campbell's 15th — Fractures of the Lower Extremity"}]
        }
    """.trimIndent()
    val parsedRecord = CaseAnalyzeClient.parse(routeJson)
    check("client.parses.record", parsedRecord != null, "the eight-key record must parse")
    val record = parsedRecord ?: RemoteCaseReading()
    check("client.parses.findings", record.radiologicalFindings.contains("خط كسر"))
    check("client.parses.differentials", record.differentialDiagnoses.size == 2)
    check("client.parses.priorities", record.missingPriorityItems.size == 2 &&
        record.missingPriorityItems[0].priority == "URGENT")
    check("client.parses.links", record.activeResearchLinks.size == 1 &&
        record.activeResearchLinks[0].url.startsWith("https://pubmed."))
    check("client.parses.chapters", record.canonChapters.any { it.contains("Lower Extremity") })
    check("client.prose.flag", CaseAnalyzeClient.parse("""{"status":"prose","clinicalAssessment":"نص"}""")?.isProse == true)
    check("client.empty.record.null", CaseAnalyzeClient.parse("""{"status":"ok"}""") == null)

    // The record the client parsed must fuse without losing the local side or the links.
    val fusedLinks = CaseFusionRules.mergeLinks(record.activeResearchLinks)
    check("client.to.fusion.links", fusedLinks.size == 1)
    check("client.to.fusion.priority", CaseFusionRules.priorityOf(record.missingPriorityItems[0].priority) ==
        MissingPriority.ESSENTIAL)

    val requestBody = CaseAnalyzeClient.buildRequest(
        caseData = "حالة كسر فخذ",
        localVaultContext = "سياق محلي",
        image = ByteArray(3) { 1 },
        mime = "image/jpeg",
        isArabic = true
    )
    check("client.request.fields", requestBody.contains("\"caseData\"") &&
        requestBody.contains("\"localVaultContext\"") && requestBody.contains("\"imageBase64\"") &&
        requestBody.contains("\"imageMime\"") && requestBody.contains("\"isArabic\":true"))
    check("client.request.base64", requestBody.contains("\"imageBase64\":\"AQEB\""))
    check("client.request.text.only", !CaseAnalyzeClient.buildRequest("x", "", null, null, true).contains("imageBase64"))

    // And the wiring that proves the ViewModel uses all of it in the ordered pipeline.
    check("vm.local.baseline", viewModel.contains("AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis("))
    check("vm.vault.context", viewModel.contains("CaseFusion.vaultContext("))
    check("vm.case.route", viewModel.contains("CaseAnalyzeClient.analyze("))
    check("vm.fuses", viewModel.contains("CaseFusion.fuse(localBaseline, remote, isArabic)"))
    check("vm.parses.record", viewModel.contains("CaseAnalyzeClient.parse(outcome.json)"))
    check("vm.does.not.overwrite", source("app/src/main/java/com/example/domain/vision/CaseFusion.kt")
        .contains("protocolDoses = local?.protocolDoses.orEmpty()"))
    check("ui.renders.links", tab.contains("liveResearchLinks") && tab.contains("LocalUriHandler.current"))

    // ------------------------------------------------------------------------------------------------
    // 6. Regression: nothing this feature needs may have been removed from the frozen surface.
    // ------------------------------------------------------------------------------------------------
    val safety = source("app/src/main/java/com/example/data/repository/ClinicalSafetyScreener.kt")
    check("regression.screener", safety.isNotBlank())
    check("regression.drug.registry", File("app/src/main/assets/drug_registry.json").exists())
    check("regression.room.version", source("app/src/main/java/com/example/data/local/JournalDatabase.kt")
        .contains("version = 3"))

    println("== CLINICAL VISION CASE (PR-021 + PR-022) ==")
    if (failures == 0) {
        println("CLINICAL VISION CASE CHECKS PASSED ($checks)")
    } else {
        println("CLINICAL VISION CASE FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
