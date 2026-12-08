import com.example.core.search.ClinicalSearchResilience
import com.example.core.storage.ExtendedVaultLoader
import com.example.core.clinical.ClinicalTopicScopeGuard
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance()
    val queries = listOf("malaria", "asthma", "stroke", "pneumonia", "infraction", "maycardi",
                         "meningitis", "septic shock", "DKA", "ملاريا", "ربو")
    println(String.format("%-14s | %-26s | %-18s | %-6s %-6s", "QUERY", "canonical", "family", "mandell", "cmdt"))
    println("-".repeat(80))
    for (q in queries) {
        val r = ClinicalSearchResilience.resolve(q)
        val prof = ClinicalTopicScopeGuard.resolveTopic(r.concept?.canonicalEn ?: r.canonical)
        val caps = loader.capsulesForTopic(q)
        println(String.format("%-14s | %-26s | %-18s | %-6d %-6d",
            q, (r.concept?.canonicalEn ?: r.canonical).take(26), prof.family.name.take(18),
            caps.mandell.size, caps.current.size))
    }
}
