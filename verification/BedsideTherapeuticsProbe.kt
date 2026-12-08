import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.dosage.ClinicalDosageEngine
import kotlinx.coroutines.runBlocking

/** Cockcroft-Gault: ((140-Age)*Wt)/(72*Cr) * 0.85 if female */
fun crcl(age: Int, wt: Double, cr: Double, female: Boolean): Double =
    ClinicalDosageEngine.calculateCockcroftGaultCrCl(age, wt, cr, female).crClMlPerMin

fun main() = runBlocking {
    val engine = ClinicalGraphRuntimeEngine.getInstance(ExtendedVaultLoader.getInstance())
    val cNormal = crcl(45, 70.0, 0.9, false)   // ~ high
    val cModerate = crcl(70, 60.0, 2.0, false) // ~ 30-50
    val cSevere = crcl(80, 50.0, 5.0, true)    // < 15
    println("CrCl normal=%.1f moderate=%.1f severe=%.1f".format(cNormal, cModerate, cSevere))

    for ((syn, label) in listOf("SEVERE_FALCIPARUM_MALARIA" to "Malaria",
                                "ACS_STEMI" to "STEMI",
                                "SEPTIC_SHOCK" to "Septic shock",
                                "STATUS_ASTHMATICUS" to "Asthma",
                                "DKA_METABOLIC" to "DKA",
                                "VARICEAL_BLEEDING" to "GI bleed (gap)")) {
        val r = engine.bedsideTherapeuticsForSyndrome(syn, cModerate, false)
        println("\n[$label] $syn -> ${r.status} cards=${r.cards.size}")
        if (r.status.name == "FORMULARY_GAP") println("   (documented gap — UI must state it)")
        r.cards.forEach { c ->
            println("   • ${c.genericName} [${c.appliedRenalBand.ifBlank { "no band" }}] -> ${c.adjustedDose.take(60)}")
        }
    }

    println("\n=== renal banding on Norepinephrine (septic shock) ===")
    for ((lbl, v) in listOf("CrCl 110" to cNormal, "CrCl ~40" to cModerate, "CrCl <15" to cSevere)) {
        val r = engine.bedsideTherapeuticsForSyndrome("SEPTIC_SHOCK", v, false)
        val ne = r.cards.firstOrNull { it.genericName.contains("Norepinephrine") }
        println("  $lbl -> band='${ne?.appliedRenalBand}' adjusted='${ne?.adjustedDose?.take(50)}' dialysis='${ne?.dialysisProtocol?.take(40)}'")
    }
    println("\nUNBOUND probe: ${engine.bedsideTherapeuticsForSyndrome("NOT_A_REAL_SYNDROME", 50.0, false).status}")
}
