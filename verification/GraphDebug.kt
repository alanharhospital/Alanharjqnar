import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance(null)
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    val cases = engine.benchmarkCases()
    val data = engine.load()

    for (case in cases) {
        val out = engine.classifyNarrative(case.narrative, case.specialty)
        val mark = if (out.syndromeId == case.suspectedDiagnosis) "OK  " else "MISS"
        println("$mark ${case.caseId} exp=${case.suspectedDiagnosis} got=${out.syndromeId} ${out.matchPercentage}% src=${out.evidenceSource} terms=${out.matchedTerms.take(3)}")
    }
    println("\n--- sample concept keys ---")
    for (id in listOf("ACS_STEMI", "ACUTE_PERICARDITIS", "BRADYARRHYTHMIA", "ENDOCARDITIS", "MASSIVE_HEMOPTYSIS")) {
        println("$id -> ${data.conceptKeys[id]}")
    }
}
