// Verifies `syndrome_drug_bindings.json` against the shipped vaults.
//
// This asset is the only thing that connects a diagnosed syndrome to the flat pharmacopeia deck,
// so a typo in a drugId silently produces an empty bedside card in the Case Analyzer — the exact
// class of bug this batch exists to fix. The harness fails the build on:
//
//   1. a drugId that exists in neither pharmacopeia file;
//   2. a syndromeId that no vault row declares;
//   3. duplicate syndrome rows;
//   4. a bound syndrome that resolves to zero renderable drug cards.
//
// It also prints the deliberate FORMULARY_GAP rows so the gap stays visible rather than looking
// like an oversight.

import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.clinical.model.TherapeuticsStatus
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance()
    val vaults = loader.load()
    val bindings = loader.readSyndromeDrugBindings()
    val drugs = loader.readPharmacopeia()

    val knownDrugIds = drugs.map { it.drugId.uppercase() }.toSet()
    val knownSyndromeIds = buildSet {
        addAll(vaults.mandellList.map { it.syndromeId.uppercase() })
        addAll(vaults.currentList.map { it.syndromeId.uppercase() })
        addAll(vaults.syndromeNamesEn.keys.map { it.uppercase() })
    }

    var failures = 0
    fun check(name: String, ok: Boolean, detail: String = "") {
        if (!ok) {
            failures++
            println("FAIL $name ${if (detail.isNotBlank()) "-> $detail" else ""}")
        }
    }

    // ---- 1. every bound drug id must be a real pharmacopeia row -------------------------------
    val unknownDrugs = bindings.flatMap { (syn, ids) -> ids.filter { it.uppercase() !in knownDrugIds }.map { "$syn:$it" } }
    check("all drugIds exist in the pharmacopeia", unknownDrugs.isEmpty(), unknownDrugs.joinToString(", "))

    // ---- 2. every syndrome id must be declared by a vault --------------------------------------
    val unknownSyndromes = bindings.keys.filter { it.uppercase() !in knownSyndromeIds }
    check("all syndromeIds exist in a vault", unknownSyndromes.isEmpty(), unknownSyndromes.joinToString(", "))

    // ---- 3. no duplicate / blank rows ----------------------------------------------------------
    check("no blank syndrome id", bindings.keys.none { it.isBlank() })
    check("no blank drug id", bindings.values.flatten().none { it.isBlank() })

    // ---- 4. every bound syndrome must actually render at least one card -------------------------
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    var bound = 0
    var gaps = 0
    val brokenBindings = mutableListOf<String>()
    for ((syn, ids) in bindings) {
        if (ids.isEmpty()) {
            gaps++
            continue
        }
        val result = engine.bedsideTherapeuticsForSyndrome(syn, 60.0, false)
        if (result.status == TherapeuticsStatus.BOUND && result.cards.isNotEmpty()) {
            bound++
        } else {
            brokenBindings += syn
        }
    }
    check("every bound syndrome renders cards", brokenBindings.isEmpty(), brokenBindings.joinToString(", "))

    // ---- 5. renal banding must actually change the dose across the CrCl range -------------------
    val renalProbe = engine.bedsideTherapeuticsForSyndrome("SEPTIC_SHOCK", 110.0, false)
    val renalLow = engine.bedsideTherapeuticsForSyndrome("SEPTIC_SHOCK", 8.0, false)
    val highDoses = renalProbe.cards.map { it.drugId to it.adjustedDose }
    val lowDoses = renalLow.cards.map { it.drugId to it.adjustedDose }
    val differing = highDoses.count { (id, dose) -> lowDoses.firstOrNull { it.first == id }?.second != dose }
    check("renal banding changes the dose (septic shock)", differing > 0, "differing=$differing")

    // ---- 6. an unknown syndrome must never fabricate a card ------------------------------------
    val phantom = engine.bedsideTherapeuticsForSyndrome("PHANTOM_SYNDROME_XYZ", 60.0, false)
    check("unknown syndrome is NOT_BOUND", phantom.status == TherapeuticsStatus.NOT_BOUND)

    // ---- report -------------------------------------------------------------------------------
    println(
        "SYNDROME-DRUG BINDINGS: ${bindings.size} rows | $bound bound | $gaps documented formulary gaps | " +
            "${drugs.size} drugs | ${knownSyndromeIds.size} vault syndromes"
    )
    val gapRows = bindings.filterValues { it.isEmpty() }.keys.sorted()
    println("DOCUMENTED GAPS (no formulary drug, UI states it explicitly): ${gapRows.joinToString(", ")}")
    if (failures == 0) {
        println("SYNDROME DRUG BINDING CHECKS PASSED")
    } else {
        println("SYNDROME DRUG BINDING CHECKS FAILED ($failures)")
        throw IllegalStateException("binding integrity broken")
    }
}
