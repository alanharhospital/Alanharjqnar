package dbg3
import com.example.core.search.ClinicalSearchResilience
import com.example.core.clinical.ClinicalTopicScopeGuard
fun main() {
    listOf("DVT","CAP","Pneumonia","Gout").forEach { q ->
        val r = ClinicalSearchResilience.resolve(q)
        val prof = ClinicalTopicScopeGuard.resolveTopic(r.concept?.canonicalEn ?: r.canonical)
        println("q=$q canonical='${r.canonical}' concept=${r.concept?.id} family=${prof.family} resolved=${prof.isResolved} name='${prof.canonicalName}'")
    }
}
