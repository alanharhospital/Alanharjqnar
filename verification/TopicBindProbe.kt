import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val e = ClinicalGraphRuntimeEngine.getInstance(ExtendedVaultLoader.getInstance())
    val cases = listOf("Malaria","severe falciparum malaria","STEMI","myocardial infarction","maycardi infraction",
        "acute severe asthma","asthma","DKA","diabetic ketoacidosis","septic shock","sepsis",
        "pneumonia","variceal bleeding","meningitis","status epilepticus","gout","not a disease xyz")
    println(String.format("%-30s %-32s %s","TOPIC","SYNDROME","CARDS"))
    println("-".repeat(84))
    for (t in cases) {
        val id = e.resolveSyndromeIdForTopic(t)
        val r = if (id != null) e.bedsideTherapeuticsForSyndrome(id, 45.0, false) else null
        println(String.format("%-30s %-32s %s", t.take(30), id ?: "(unresolved)",
            when { r == null -> "-"; r.status.name == "FORMULARY_GAP" -> "GAP(documented)"; else -> "${r.cards.size} cards" }))
    }
}
