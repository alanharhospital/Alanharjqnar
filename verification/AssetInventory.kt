import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking
import java.io.File

private var failures = 0
private fun check(n: String, c: Boolean, d: String = "") {
    if (c) println("PASS  $n") else { failures++; println("FAIL  $n  $d") }
}

fun main() = runBlocking {
    val dir = File("app/src/main/assets/clinical_vaults")
    val onDisk = dir.listFiles()?.filter { it.extension == "json" }?.map { it.name }?.sorted() ?: emptyList()
    println("assets on disk (${onDisk.size}): $onDisk")
    check("assets.count", onDisk.size >= 11, "${onDisk.size}")
    // every declared asset constant must exist on disk
    val declared = listOf(
        ExtendedVaultLoader.MANDELL_ASSET, ExtendedVaultLoader.CURRENT_ASSET,
        ExtendedVaultLoader.CALCULATORS_ASSET, ExtendedVaultLoader.TREES_ASSET,
        ExtendedVaultLoader.LEXICON_ASSET, ExtendedVaultLoader.HARRISON_ASSET,
        ExtendedVaultLoader.PHARMACOPEIA_ASSET, ExtendedVaultLoader.PHARMACOPEIA_SUPPLEMENT_ASSET,
        ExtendedVaultLoader.BENCHMARK_ASSET, ExtendedVaultLoader.GRAPH_ASSET,
        ExtendedVaultLoader.TRIAGE_BRIDGE_ASSET,
        ExtendedVaultLoader.SYNDROME_DRUG_BINDINGS_ASSET
    )
    declared.forEach { path ->
        val name = path.substringAfterLast('/')
        val optional = path in ExtendedVaultLoader.OPTIONAL_ASSETS
        val exists = onDisk.contains(name)
        if (optional) println("INFO  optional asset ${if (exists) "present" else "absent"}: $name")
        else check("asset.present.$name", exists, path)
    }
    check("asset.requiredAllPresent", declared.filter { it !in ExtendedVaultLoader.OPTIONAL_ASSETS }
        .all { onDisk.contains(it.substringAfterLast('/')) })
    // all files must be valid JSON-sized (non-trivial) and non-empty
    onDisk.forEach { name ->
        val size = File(dir, name).length()
        check("asset.nonEmpty", size > 200, "$name=$size")
    }
    println(if (failures == 0) "ASSET INVENTORY PASSED" else "ASSET INVENTORY FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
