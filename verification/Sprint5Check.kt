// Sprint 5 verification probe — calculators, search reranking, grounding, registry hygiene.
//
// Asserts the directive's claims against the shipped assets and the real kernels, so a regression
// (a dropped scale, a broken chip filter, an ungrounded answer, an administrative calculator
// leaking into the bedside tab) fails the build rather than shipping.

import com.example.core.storage.ClinicalQueryExpansion
import com.example.core.storage.ExtendedVaultLoader
import com.example.core.storage.SearchSourceFilter
import com.example.core.storage.VaultSource
import com.example.data.remote.ai.CascadingAiRoutingGateway
import com.example.data.remote.ai.GroundedCaseContext
import com.example.data.remote.ai.AnswerSource
import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.domain.calculators.CalculatorCategory
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.UnitSystem
import kotlinx.coroutines.runBlocking

private var failures = 0
private fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

private fun score(id: String, inputs: Map<String, String>): String {
    return when (val e = MedicalCalculatorRegistry.evaluate(id, inputs, UnitSystem.CONVENTIONAL)) {
        is CalculatorEvaluation.Success -> e.result.primaryValueFormatted
        is CalculatorEvaluation.ValidationError -> "ERR:${e.messageEn.take(40)}"
    }
}
private fun interp(id: String, inputs: Map<String, String>): String =
    (MedicalCalculatorRegistry.evaluate(id, inputs, UnitSystem.CONVENTIONAL) as? CalculatorEvaluation.Success)
        ?.result?.interpretationEn.orEmpty()

fun main() = runBlocking {
    // ---- 1. bedside nursing category ------------------------------------------------------
    val bedside = MedicalCalculatorRegistry.byCategory(CalculatorCategory.BEDSIDE_NURSING)
    println("bedside nursing calculators: ${bedside.map { it.id }}")
    check("calc.bedsideCategoryExists", bedside.isNotEmpty())
    val expected = setOf("braden", "morse_falls", "downton_falls", "parkland", "aldrete", "mews", "sbar")
    expected.forEach { id ->
        check("calc.has.$id", MedicalCalculatorRegistry.getById(id) != null)
    }
    // GCS pre-existed and must NOT be duplicated by the new file
    check("calc.gcs.notDuplicated",
        MedicalCalculatorRegistry.allCalculators.count { it.id == "gcs" } == 1,
        MedicalCalculatorRegistry.allCalculators.count { it.id == "gcs" }.toString())
    check("calc.idsUnique",
        MedicalCalculatorRegistry.allCalculators.map { it.id }.distinct().size ==
            MedicalCalculatorRegistry.allCalculators.size)
    check("calc.total>=64", MedicalCalculatorRegistry.allCalculators.size >= 64,
        MedicalCalculatorRegistry.allCalculators.size.toString())

    // every new scale must actually compute, with a documented number
    check("calc.braden.boundary12", score("braden", mapOf(
        "sensory" to "2", "moisture" to "2", "activity" to "1", "mobility" to "2",
        "nutrition" to "2", "friction" to "1")) == "10")
    check("calc.braden.interpretation",
        interp("braden", mapOf("sensory" to "1", "moisture" to "1", "activity" to "1",
            "mobility" to "1", "nutrition" to "1", "friction" to "1")).contains("VERY HIGH"))
    check("calc.morse.sum", score("morse_falls", mapOf(
        "history" to "25", "secondary" to "15", "aid" to "30", "iv" to "20",
        "gait" to "20", "mental" to "15")) == "125")
    check("calc.morse.highRisk", interp("morse_falls", mapOf(
        "history" to "25", "secondary" to "0", "aid" to "0", "iv" to "20",
        "gait" to "10", "mental" to "15")).contains("HIGH"))
    check("calc.downton.sum", score("downton_falls", mapOf(
        "history" to "1", "medication" to "1", "sensory" to "1",
        "mental" to "0", "gait" to "0")) == "3")
    check("calc.downton.highRisk", interp("downton_falls", mapOf(
        "history" to "1", "medication" to "1", "sensory" to "1",
        "mental" to "0", "gait" to "0")).contains("HIGH"))

    // Parkland: 4 x 70 x 30 = 8400
    check("calc.parkland.8400", score("parkland", mapOf(
        "weight_kg" to "70", "tbsa_percent" to "30")) == "8400")
    check("calc.parkland.rejectsAbsurdWeight",
        score("parkland", mapOf("weight_kg" to "5", "tbsa_percent" to "30")).startsWith("ERR"))

    check("calc.aldrete.sum", score("aldrete", mapOf(
        "activity" to "2", "respiration" to "2", "circulation" to "2",
        "consciousness" to "2", "oxygen" to "1")) == "9")
    check("calc.aldrete.discharge", interp("aldrete", mapOf(
        "activity" to "2", "respiration" to "2", "circulation" to "2",
        "consciousness" to "2", "oxygen" to "2")).contains("discharge"))

    check("calc.mews.sum", score("mews", mapOf(
        "sbp" to "2", "hr" to "2", "rr" to "2",
        "temp" to "0", "avpu" to "1")) == "7")
    check("calc.mews.emergency", interp("mews", mapOf(
        "sbp" to "2", "hr" to "2", "rr" to "2",
        "temp" to "0", "avpu" to "1")).contains("EMERGENCY"))

    // SBAR composes and refuses to invent; an empty form is a validation error
    check("calc.sbar.composes", score("sbar", mapOf(
        "situation" to "Bed 4 SpO2 86%", "background" to "CAP day 2",
        "assessment" to "tiring", "recommendation" to "review now")) == "4 / 4")
    check("calc.sbar.emptyIsError",
        score("sbar", emptyMap()).startsWith("ERR"))
    check("calc.sbar.reportsMissing", interp("sbar", mapOf(
        "situation" to "Bed 4 SpO2 86%")).contains("incomplete"))

    // ---- 2. search: intent expansion -------------------------------------------------------
    val expanded = ClinicalQueryExpansion.expandClinically("Malaria")
    println("expansion: $expanded")
    check("search.expand.hasAnd", expanded.contains(" AND ("))
    check("search.expand.hasTreatment", expanded.contains("Treatment"))
    check("search.expand.hasArtesunate", expanded.contains("Artesunate"))
    check("search.expand.preservesOriginal", expanded.startsWith("Malaria"))
    val ar = ClinicalQueryExpansion.expandClinically("ملاريا")
    check("search.expand.arabic", ar.contains(" AND (") && ar.startsWith("ملاريا"))
    check("search.expand.blankSafe", ClinicalQueryExpansion.expandClinically("  ").isBlank())

    // ---- 3. search: chips + pinning --------------------------------------------------------
    check("search.chips.count", SearchSourceFilter.entries.size == 5)
    check("search.chips.allAllowsEverything",
        SearchSourceFilter.ALL.allows(VaultSource.CMDT) && SearchSourceFilter.ALL.allows(VaultSource.HARRISON))
    check("search.chips.authoritativeExcludesCmdt",
        !SearchSourceFilter.AUTHORITATIVE.allows(VaultSource.CMDT))
    check("search.chips.authoritativeIncludesBoth",
        SearchSourceFilter.AUTHORITATIVE.allows(VaultSource.HARRISON) &&
            SearchSourceFilter.AUTHORITATIVE.allows(VaultSource.MANDELL))
    check("search.chips.liveFlags",
        SearchSourceFilter.WHO_MSF.isLiveNetwork && SearchSourceFilter.PUBMED.isLiveNetwork &&
            !SearchSourceFilter.ALL.isLiveNetwork)
    check("search.pinned.onlyClinicalRefs",
        VaultSource.MANDELL.isPinnedClinicalReference && VaultSource.HARRISON.isPinnedClinicalReference &&
            !VaultSource.CMDT.isPinnedClinicalReference)

    val loader = ExtendedVaultLoader.getInstance()
    val malaria = loader.searchVaultRecords("Malaria")
    println("malaria hits: harrison=${malaria.harrison.size} mandell=${malaria.mandell.size} cmdt=${malaria.current.size}")
    check("search.malaria.notEmpty", !malaria.isEmpty)
    check("search.malaria.pinnedNonEmpty", malaria.pinnedClinicalReferences.isNotEmpty())
    check("search.malaria.pinnedOnlyRefs",
        malaria.pinnedClinicalReferences.all { it.source.isPinnedClinicalReference })
    check("search.malaria.pinnedTopScoresFirst",
        malaria.pinnedClinicalReferences.zipWithNext().all { (a, b) -> a.score >= b.score })
    val filtered = malaria.filtered(SearchSourceFilter.AUTHORITATIVE)
    check("search.filter.authoritativeNoCmdt", filtered.none { it.source == VaultSource.CMDT })
    val allFiltered = malaria.filtered(SearchSourceFilter.ALL)
    check("search.filter.allKeepsEverything",
        allFiltered.size == malaria.harrison.size + malaria.mandell.size + malaria.current.size)
    // Regression: the pre-existing recall must survive the intent bonus.
    listOf("infraction", "maycardi", "التهاب رئوي").forEach { q ->
        val r = loader.searchVaultRecords(q)
        check("search.recall.$q", !r.isEmpty, r.totalHits.toString())
    }

    // ---- 4. grounding: AI must answer only from the case context ---------------------------
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    val malariaRx = engine.bedsideTherapeuticsForSyndrome("SEVERE_FALCIPARUM_MALARIA", 45.0, false)
    val prompt = GroundedCaseContext.build(malariaRx, false, "What is the first-line drug?")
    check("grounding.containsSyndrome", prompt.contains("SEVERE_FALCIPARUM_MALARIA"))
    check("grounding.containsDrug", prompt.contains("Artesunate", ignoreCase = true))
    check("grounding.containsCrCl", prompt.contains("45.0"))
    // The assistant is a universal consultant: local cards are supplied as the hospital's position,
    // and the prompt must never instruct the model to decline a valid medical question.
    check("grounding.no.refusal.instruction",
        !prompt.contains("Not covered by the approved local formulary") &&
            !prompt.lowercase().contains("reply exactly"))
    check("grounding.supplies.local.position",
        prompt.contains("locally approved monograph") || prompt.contains("موقف") ||
            prompt.contains("المونوغراف"))
    val nullCtx = GroundedCaseContext.build(null, false, "anything")
    check("grounding.nullCaseSafe", nullCtx.contains("No syndrome has been bound"))

    // ---- 5. failover: 429/offline degrades to the offline deck, never an error -------------
    val gateway = CascadingAiRoutingGateway(
        networkCascade = { _, _ -> Result.failure(IllegalStateException("HTTP 429 Too Many Requests")) }
    )
    val degraded = gateway.answer("first line?", malariaRx, false)
    check("failover.429.usesOffline", degraded.source == AnswerSource.OFFLINE_GROUNDED)
    check("failover.429.hasContent", degraded.text.contains("Artesunate", ignoreCase = true))
    check("failover.429.noProvider", degraded.provider == null)

    val noProviders = CascadingAiRoutingGateway(networkCascade = null)
    val offlineOnly = noProviders.answer("first line?", malariaRx, false)
    check("failover.noProviders.usesOffline", offlineOnly.source == AnswerSource.OFFLINE_GROUNDED)
    check("failover.routeEndsOffline", noProviders.routeDescription.last().contains("Offline"))

    // a syndrome with neither drug nor protocol must refuse, not invent
    val empty = engine.bedsideTherapeuticsForSyndrome("NOT_A_REAL_SYNDROME", 45.0, false)
    val refusal = noProviders.answer("what drug?", empty, false)
    check("failover.emptyContext.refuses", refusal.isRefusal)
    check("failover.emptyContext.exactEn",
        refusal.text == "No exact protocol mapped - refer to general supportive protocol", refusal.text)
    val refusalAr = noProviders.answer("ما الدواء؟", empty, true)
    check("failover.emptyContext.exactAr",
        refusalAr.text == "لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام", refusalAr.text)

    // ---- 6. the reference index must stay clean --------------------------------------------
    val scales = loader.readBedsideScalesIndex()
    println("bedside scales index: ${scales.size}")
    check("scales.count==59", scales.size == 59, scales.size.toString())
    check("scales.allOpenable", scales.all { it.isOpenable })
    check("scales.noAdministrativeLeak", scales.none { s ->
        listOf("copsoq", "fugulin", "perroca", "turno", "dimensionamento", "ferias", "escala_de_trabalho")
            .any { s.id.contains(it, ignoreCase = true) }
    }, scales.joinToString { it.id }.take(200))
    check("scales.hasTheSeven",
        listOf("braden", "morse", "downton", "aldrete", "sbar", "glasgow").all { id ->
            scales.any { it.id == id }
        })

    println()
    if (failures == 0) {
        println("SPRINT-5 CHECKS PASSED")
    } else {
        println("SPRINT-5 CHECKS FAILED ($failures)")
        throw IllegalStateException("sprint-5 integrity broken")
    }
}
