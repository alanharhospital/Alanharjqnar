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
    // --- dynamically ingested textbooks (assets/clinical_knowledge) ---
    // These are optional by design: any number of books may be present, including none. What is checked
    // is that every file present is a valid book that the reader can actually load, and that the reader
    // reports nothing it had to skip — a silently unreadable textbook is worse than an absent one,
    // because the ward would assume its content is in the answer.
    val knowledgeDir = File("app/src/main/assets/clinical_knowledge")
    val knowledgeFiles = knowledgeDir.listFiles()?.filter { it.extension in setOf("json", "md") } ?: emptyList()
    println("clinical_knowledge files: ${knowledgeFiles.map { it.name }}")
    check("knowledge.dir.exists.or.optional", knowledgeDir.exists() || knowledgeFiles.isEmpty())
    if (knowledgeFiles.isNotEmpty()) {
        val contents = knowledgeFiles.associate { "clinical_knowledge/${it.name}" to it.readText() }
        val pool = com.example.data.remote.ai.DynamicKnowledgeIngestion.parse(contents)
        check("knowledge.all.files.parsed", pool.failedAssets.isEmpty(), pool.failedAssets.toString())
        check("knowledge.pool.not.empty", pool.entries.isNotEmpty())
        check("knowledge.every.entry.has.protocol",
            pool.entries.all { it.protocolEn.isNotBlank() || it.protocolAr.isNotBlank() })
        check("knowledge.every.entry.cites.a.chapter",
            pool.entries.all { it.chapterReference.isNotBlank() && it.sourceBook.isNotBlank() })
        check("knowledge.labelled.as.ingested.not.hospital",
            pool.entries.none { it.sourceBook.contains("approved", ignoreCase = true) })
        // PR-023 — the capsule documents share this folder but belong to HospitalCapsuleIndex. What is
        // asserted is that they are *routed*, not that they are broken: a capsule file must appear in
        // skippedAssets by name, and nothing may appear in failedAssets above.
        val capsuleNamed = listOf("campbell_orthopaedics_15th.json", "alanhar_drive_vault_merged.json")
        capsuleNamed.forEach { name ->
            check("knowledge.capsule.routed.$name",
                pool.skippedAssets.any { it.endsWith(name) }, pool.skippedAssets.toString())
        }
        check("knowledge.skipped.not.failed",
            pool.skippedAssets.none { it in pool.failedAssets }, pool.skippedAssets.toString())
    }

    println(if (failures == 0) "ASSET INVENTORY PASSED" else "ASSET INVENTORY FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
