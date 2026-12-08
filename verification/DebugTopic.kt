package debugtopic

import com.example.core.search.ClinicalSearchResilience
import kotlinx.coroutines.runBlocking
import android.content.Context
import com.example.core.storage.ExtendedVaultLoader

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance(Context())
    val v = loader.load()
    println("current families:")
    v.currentList.forEach { c ->
        println("  ${c.syndromeId} family=${c.family} keys=${c.matchKeys}")
    }
    println("mandell families:")
    v.mandellList.forEach { println("  ${it.syndromeId} family=${it.family}") }
    println()
    listOf("Pneumonia","Community Pneumonia","COMMUNITY_ACQUIRED_PNEUMONIA","CAP","DVT","Gout","H. pylori").forEach { q ->
        val r = ClinicalSearchResilience.resolve(q)
        val t = loader.capsulesForTopic(q)
        println("q='$q' canonical='${r.canonical}' concept=${r.concept?.id} -> mandell=${t.mandell.map{it.syndromeId}} current=${t.current.map{it.syndromeId}}")
    }
}
