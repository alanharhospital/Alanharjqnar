import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

private var failures = 0
private fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

fun main() = runBlocking {
    val t0 = System.nanoTime()
    val loader = ExtendedVaultLoader.getInstance(null)
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    val data = engine.load()
    val coldMs = (System.nanoTime() - t0) / 1_000_000
    println("cold load: ${coldMs}ms  graph=${data.graph.nodes.size} nodes / ${data.graph.edges.size} edges")
    println("pharmacopeia=${data.pharmacopeia.size}  bridges=${data.bridges.size}  benchmark=${data.benchmarkSuite.cases.size}")

    // ---- graph
    check("graph.nodes.nonEmpty", data.graph.nodes.size > 50, "${data.graph.nodes.size}")
    check("graph.diseaseNodes", data.graph.diseaseNodes.size >= 38, "${data.graph.diseaseNodes.size}")
    check("graph.hasSymptoms", data.graph.nodes.any { it.isSymptom })

    val diff = engine.resolveDifferentialFromNodes(listOf("S_STEMI", "S_MYOCARDIAL_INFARCTION"))
    println("  diff(STEMI nodes): ${diff.take(3).map { it.syndromeId + "=" + it.matchPercentage }}")
    check("traverse.hit", diff.isNotEmpty() && diff.first().syndromeId == "ACS_STEMI", diff.firstOrNull()?.syndromeId ?: "none")
    check("traverse.emptyForUnknown", engine.resolveDifferentialFromNodes(listOf("NOPE")).isEmpty())
    check("traverse.emptyInput", engine.resolveDifferentialFromNodes(emptyList()).isEmpty())

    // ---- pharmacopeia
    val drugs = engine.allEmergencyDrugs()
    check("pharma.count", drugs.size >= 13, "${drugs.size}")  // 10 curated + 3 directive gap-fill
    val nor = engine.getEmergencyDrugWithRenal("Noradrenaline", 45.0)
    println("  noradrenaline: ${nor.genericName} | band=${nor.appliedRenalBand} | ${nor.adjustedDose.take(40)}")
    println("  drugIds: ${drugs.map { it.drugId }}")
    check("pharma.bandsParsed", drugs.all { it.renalBands.size == 4 }, drugs.map { it.drugId to it.renalBands.size }.toString())
    check("pharma.bandFor45", nor.appliedRenalBand.contains("30"), nor.appliedRenalBand)
    val norHigh = engine.getEmergencyDrugWithRenal("levophed", 75.0)
    check("pharma.synonym", norHigh.drugId == "NOREPINEPHRINE", norHigh.drugId)
    val vanco = engine.getEmergencyDrugWithRenal("vancomycin", 15.0)
    check("pharma.vancoLowBand", vanco.isRenalAdjusted && vanco.adjustedDose.isNotBlank(), vanco.appliedRenalBand)
    val missing = engine.getEmergencyDrugWithRenal("nosuchdrug", 50.0)
    check("pharma.notFoundNoFabrication", missing.drugId.isBlank() && missing.adultDose.isBlank())

    // ---- benchmark
    val result = engine.runBenchmarkSelfTest()
    println("BENCHMARK: ${result.passedCases}/${result.totalCases} passed, accuracy=%.2f%%, contraindicated=%d, leaks=%d, %dms"
        .format(result.diagnosisAccuracyPercent, result.contraindicationViolations, result.mockLeaks, result.durationMillis))
    result.cases.filter { !it.passed }.take(12).forEach {
        println("  FAIL ${it.caseId} exp=${it.expectedSyndrome} got=${it.resolvedSyndrome} ${it.matchPercentage}% :: ${it.failureReason}")
    }
    check("benchmark.accuracy95", result.diagnosisAccuracyPassed, "%.2f%%".format(result.diagnosisAccuracyPercent))
    check("benchmark.zeroContraindicated", result.zeroContraindicatedSuggested, "${result.contraindicationViolations}")
    check("benchmark.zeroLeaks", result.zeroMockLeaks, "${result.mockLeaks}")
    check("benchmark.allPass", result.allPassed)

    println(if (failures == 0) "GRAPH CHECKS PASSED" else "GRAPH CHECKS FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
