package vaultcheck

import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.clinical.model.sumOf
import kotlinx.coroutines.runBlocking
import android.content.Context

fun main() = runBlocking {
    var fail = 0
    fun check(n: String, c: Boolean, d: String = "") {
        if (c) println("PASS  $n") else { fail++; println("FAIL  $n  $d") }
    }

    val loader = ExtendedVaultLoader.getInstance(Context())
    val t0 = System.nanoTime()
    val vaults = loader.load()
    val coldMs = (System.nanoTime() - t0) / 1_000_000
    println("cold load: ${coldMs}ms  warm=${loader.isWarm}")

    // ---- Mandell ----
    check("mandell.count", vaults.mandellList.size == 5, "${vaults.mandellList.size}")
    val malaria = loader.getMandellCapsule("SEVERE_FALCIPARUM_MALARIA")
    check("mandell.malaria", malaria != null)
    check("mandell.malaria.chapter", malaria?.chapter?.contains("275") == true, "${malaria?.chapter}")
    check("mandell.malaria.artesunate",
        malaria?.empiricAntimicrobialRegimen?.any { it.contains("Artesunate", true) } == true)
    check("mandell.malaria.duration", malaria?.treatmentDuration?.isNotBlank() == true)
    check("mandell.malaria.stewardship", malaria?.antimicrobialStewardshipAlert?.isNotBlank() == true)
    println("  malaria protocol preview: " + malaria?.protocolBody(false)?.lineSequence()?.first())
    check("mandell.family", malaria?.family?.name == "INFECTIOUS", "${malaria?.family}")

    // id tolerance: lowercase / dashes
    check("mandell.idTolerant", loader.getMandellCapsule("severe-falciparum-malaria") != null)
    check("mandell.missing", loader.getMandellCapsule("NOPE") == null)

    // ---- CMDT ----
    check("current.count", vaults.currentList.size == 4, "${vaults.currentList.size}")
    val cap = loader.getCurrentCapsule("COMMUNITY_ACQUIRED_PNEUMONIA")
    check("current.cap", cap != null && cap.essentialsOfDiagnosis.size == 4)
    check("current.cap.therapy", cap?.firstLineTherapy?.size == 3)
    check("current.pearl", cap?.clinicalPearl?.isNotBlank() == true)

    // ---- Calculators ----
    val calcs = loader.getAllCalculators()
    check("calc.count", calcs.size == 3, "${calcs.size}")
    val crcl = loader.getCalculator("CRCL_COCKCROFT_GAULT")
    check("calc.crcl.inputs", crcl?.inputs?.size == 4, "${crcl?.inputs?.size}")
    check("calc.crcl.formula", crcl?.formula?.contains("140") == true)
    check("calc.crcl.isFormula", crcl?.isFormulaCalculator == true)

    val curb = loader.getCalculator("CURB_65_PNEUMONIA")
    check("calc.curb.criteria", curb?.criteria?.size == 5, "${curb?.criteria?.size}")
    check("calc.curb.max", curb?.maximumScore == 5, "${curb?.maximumScore}")
    check("calc.curb.band0", curb?.interpretationText(1, false)?.contains("منزلي") == true,
        "${curb?.interpretationText(1, false)}")
    check("calc.curb.band2", curb?.interpretationText(2, false)?.contains("متوسط") == true,
        "${curb?.interpretationText(2, false)}")
    check("calc.curb.band4", curb?.interpretationText(4, false)?.contains("ICU", true) == true,
        "${curb?.interpretationText(4, false)}")
    check("calc.curb.arabic", curb?.interpretationText(4, true)?.contains("العناية") == true,
        "${curb?.interpretationText(4, true)}")

    val wells = loader.getCalculator("WELLS_DVT_SCORE")
    check("calc.wells.criteria", wells?.criteria?.size == 9, "${wells?.criteria?.size}")
    check("calc.wells.negative", wells?.criteria?.any { it.points == -2 } == true)
    check("calc.wells.max", wells?.maximumScore == 8, "${wells?.maximumScore}")
    check("calc.wells.lowBand", wells?.interpretationText(0, false)?.contains("D-dimer", true) == true,
        "${wells?.interpretationText(0, false)}")
    check("calc.wells.highBand", wells?.interpretationText(5, false)?.contains("عالية") == true,
        "${wells?.interpretationText(5, false)}")
    check("calc.curb.hasScoreLabel", curb?.scoreLabel(3)?.contains("/ 5") == true, "${curb?.scoreLabel(3)}")
    check("calc.curb.criterionLabel", curb?.criteria?.first()?.label(true, 0)?.startsWith("C. ") == true,
        "${curb?.criteria?.first()?.label(true, 0)}")
    // negative criterion applied: 8 positives - 2 = 6
    val allPositive = wells!!.criteria.indices.filter { wells.criteria[it].points > 0 }.toSet()
    check("calc.wells.sum", wells.sumOf(allPositive) == 8, "${wells.sumOf(allPositive)}")

    // ---- Decision tree ----
    val tree = loader.getDecisionTree("ACUTE_CHEST_PAIN_TRIAGE")
    check("tree.exists", tree != null)
    check("tree.nodes", tree?.nodes?.size == 7, "${tree?.nodes?.size}")
    check("tree.entry", tree?.startNode()?.id == "STEP_1_ECG", "${tree?.startNode()?.id}")
    var node = tree!!.startNode()!!
    check("tree.q1", node.question.contains("ST-Elevation"))
    val stemi = tree.advance(node, 0)
    check("tree.stemi.terminal", stemi?.isTerminal == true && stemi.actionAr.contains("STEMI"))
    // walk the negative path to a terminal node
    node = tree.advance(node, 1)!!
    check("tree.q2", node.id == "STEP_2_TROPONIN")
    node = tree.advance(node, 1)!!
    check("tree.q3", node.id == "STEP_3_HEART_SCORE")
    val discharge = tree.advance(node, 0)!!
    check("tree.terminal", discharge.isTerminal && discharge.actionAr.contains("تروبونين"))
    val admission = tree.advance(node, 1)!!
    check("tree.terminal2", admission.isTerminal)
    check("tree.arabicAction", tree.nodes["STEMI_PATHWAY"]?.action(true)?.contains("أسبيرين") == true)

    // ---- Topic-aware binding (must respect the dd1a088 scope guard) ----
    val malariaTopic = loader.capsulesForTopic("Malaria")
    check("topic.malaria.mandell", malariaTopic.mandell.any { it.syndromeId == "SEVERE_FALCIPARUM_MALARIA" },
        malariaTopic.mandell.map { it.syndromeId }.toString())
    check("topic.malaria.emptyCmdt", malariaTopic.current.isEmpty(), malariaTopic.current.map{it.syndromeId}.toString())
    val typo = loader.capsulesForTopic("maycardi infraction")
    check("topic.typo.noCrossFamily", typo.mandell.isEmpty() && typo.current.isEmpty(),
        typo.mandell.map { it.syndromeId }.toString())
    val capTopic = loader.capsulesForTopic("Pneumonia")
    check("topic.pneumonia.noMalariaMandell", capTopic.mandell.none { it.syndromeId == "SEVERE_FALCIPARUM_MALARIA" })
    check("topic.pneumonia.cmdt", capTopic.current.any { it.syndromeId == "COMMUNITY_ACQUIRED_PNEUMONIA" },
        capTopic.current.map { it.syndromeId }.toString())
    val unknown = loader.capsulesForTopic("Zzz Qwerty Unmapped")
    check("topic.unknown.empty", unknown.isEmpty)

    // ---- Performance: warm access must be effectively instant ----
    val t1 = System.nanoTime()
    repeat(10_000) {
        loader.getCalculator("CURB_65_PNEUMONIA")
        loader.getMandellCapsule("SEVERE_FALCIPARUM_MALARIA")
    }
    val perAccess = (System.nanoTime() - t1) / 20_000.0
    println("warm access: %.4f ms/call".format(perAccess / 1_000_000))
    check("perf.warmFast", perAccess < 50_000.0, "${perAccess}ns")
    check("perf.coldUnder1000ms", coldMs < 1000, "${coldMs}ms")

    println(if (fail == 0) "VAULT CHECKS PASSED" else "$fail VAULT CHECK(S) FAILED")
    if (fail != 0) kotlin.system.exitProcess(1)
}
