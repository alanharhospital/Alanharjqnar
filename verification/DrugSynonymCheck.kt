import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

private var failures = 0
private fun check(n: String, c: Boolean, d: String = "") {
    if (c) println("PASS  $n") else { failures++; println("FAIL  $n  $d") }
}

fun main() = runBlocking {
    val e = ClinicalGraphRuntimeEngine.getInstance(ExtendedVaultLoader.getInstance(null))
    val drugs = e.allEmergencyDrugs()
    val ids = drugs.map { it.drugId }.toSet()
    check("pharmacopeia.count>=13", drugs.size >= 13, "${drugs.size}")
    check("pharmacopeia.directiveDrugs",
        ids.containsAll(listOf("NOREPINEPHRINE", "ARTESUNATE", "MAGNESIUM_SULFATE", "AMIODARONE")), ids.toString())

    // Every ALIAS key in the synonym table must resolve to an existing drug.
    var bad = 0
    ClinicalGraphRuntimeEngine.DRUG_SYNONYMS.keys.forEach { alias ->
        if (e.getEmergencyDrugWithRenal(alias, 50.0).drugId.isBlank()) {
            println("  unresolved alias: $alias"); bad++
        }
    }
    check("pharmacopeia.synonymsResolve", bad == 0, "$bad unresolved")

    // Renal bucketing across all four bands.
    listOf(60.0, 40.0, 20.0, 5.0).forEach { crCl ->
        val card = e.getEmergencyDrugWithRenal("meropenem", crCl)
        check("pharma.band.$crCl", card.isRenalAdjusted && card.adjustedDose.isNotBlank(), card.appliedRenalBand)
    }
    check("pharma.noCrCl", !e.getEmergencyDrugWithRenal("meropenem", null).isRenalAdjusted)

    // Supplements must be labelled, curated rows must not.
    val amio = drugs.first { it.drugId == "AMIODARONE" }
    val mero = drugs.first { it.drugId == "MEROPENEM" }
    check("pharma.supplementFlagged", amio.isSupplement, amio.provenance)
    check("pharma.curatedNotFlagged", !mero.isSupplement, mero.provenance)

    // No fabrication on a miss.
    val miss = e.getEmergencyDrugWithRenal("zzzzunknown", 30.0)
    check("pharma.miss.noDose", miss.drugId.isBlank() && miss.adultDose.isBlank() && miss.renalAdjustmentMatrixIsEmpty())

    println(if (failures == 0) "DRUG SYNONYM CHECKS PASSED" else "DRUG SYNONYM CHECKS FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}

private fun com.example.domain.clinical.model.FormattedPharmaCard.renalAdjustmentMatrixIsEmpty() =
    adjustedDose.isBlank() && appliedRenalBand.isBlank()
