import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val e = ClinicalGraphRuntimeEngine.getInstance(ExtendedVaultLoader.getInstance(null))
    val probes = listOf(
        "Norepinephrine", "noradrenaline", "Noradrenalin", "levophed", "nor adrenalin", "noradrenlin",
        "vancomycin", "vancomicyn", "Vanco", "meropenem", "meronem", "meropenm",
        "piperacillin/tazobactam", "tazocin", "colistin", "enoxaparin", "clexane",
        "heparin", "furosemide", "lasix", "insulin", "amiodarone", "artesunate", "magnesium sulfate"
    )
    for (q in probes) {
        val c = e.getEmergencyDrugWithRenal(q, 42.0)
        println("%-26s -> %-22s [%s] band=%s".format(q, c.drugId.ifBlank { "NOT FOUND" }, c.matchedBy, c.appliedRenalBand))
    }
}
