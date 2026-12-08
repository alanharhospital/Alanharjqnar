import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

private fun usedKb(): Long {
    val rt = Runtime.getRuntime()
    System.gc(); Thread.sleep(120); System.gc()
    return (rt.totalMemory() - rt.freeMemory()) / 1024
}

fun main() = runBlocking {
    val base = usedKb()
    val loader = ExtendedVaultLoader.getInstance(null)
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    engine.load()
    val afterLoad = usedKb()
    println("heap: baseline=${base}KB afterLoad=${afterLoad}KB delta=${afterLoad - base}KB")

    // Churn: 40 full traversals + 40 benchmark replays + warm re-entry probes.
    repeat(40) {
        engine.resolveDifferentialFromNodes(listOf("S_STEMI", "S_MYOCARDIAL_INFRACTION"))
        engine.runBenchmarkSelfTest()
        engine.resolveDifferentialFromNodes(listOf("S_ATRIAL_FIBRILLATION"))
    }
    val afterChurn = usedKb()
    println("heap: afterChurn=${afterChurn}KB deltaVsLoad=${afterChurn - afterLoad}KB")

    // 5k fuzzy drug lookups must not allocate a growing cache.
    var acc = 0
    repeat(5_000) {
        if (engine.getEmergencyDrugWithRenal("nor adrenalin", 42.0).drugId == "NOREPINEPHRINE") acc++
    }
    val afterFuzzy = usedKb()
    println("heap: afterFuzzy=${afterFuzzy}KB deltaVsChurn=${afterFuzzy - afterChurn}KB  (matched=$acc)")

    val reused = ClinicalGraphRuntimeEngine.getInstance(loader) === engine
    println(if (reused) "SINGLETON: reused (no second snapshot)" else "SINGLETON: LEAK - new instance")
    val stable = engine.load() === engine.load()
    println(if (stable) "SNAPSHOT: identical instance on warm access" else "SNAPSHOT: re-parsed (LEAK)")
    val ok = reused && stable && (afterFuzzy - afterLoad) < 20_000
    println(if (ok) "MEMORY CHECKS PASSED" else "MEMORY CHECKS FAILED")
    if (!ok) kotlin.system.exitProcess(1)
}
