import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val engine = ClinicalGraphRuntimeEngine.getInstance(ExtendedVaultLoader.getInstance(null))
    for (case in engine.benchmarkCases()) {
        val o = engine.classifyNarrative(case.narrative, case.specialty)
        println("${case.caseId} ${o.syndromeId} ${o.matchPercentage}% runnerUp=${o.runnerUpSyndromeId}:${o.runnerUpPercentage}% src=${o.evidenceSource}")
    }
}
