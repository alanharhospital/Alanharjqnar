package dbg2
import com.example.core.search.ClinicalSearchResilience
fun main() {
    listOf("CAP","DVT","PE","TB").forEach { q ->
        val r = ClinicalSearchResilience.resolve(q)
        println("q=$q tier=${r.tier} canonical='${r.canonical}' concept=${r.concept?.id} corrections=${r.corrections}")
        println("   searchForms=${r.concept?.searchForms}")
    }
}
