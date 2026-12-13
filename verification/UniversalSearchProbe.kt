import com.example.core.storage.ExtendedVaultLoader
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance()
    // The directive's acceptance list + Arabic + a typo case
    val queries = listOf("malaria","asthma","stroke","pneumonia","stemi","infraction","maycardi",
                         "gout","diverticulitis","helicobacter","ملاريا","ربو","التهاب رئوي")
    println(String.format("%-16s %-8s %-9s %-6s %s","QUERY","TOTAL","canonical","H/M/C","TOP HIT"))
    println("-".repeat(92))
    var zero = 0
    for (q in queries) {
        val r = loader.searchVaultRecords(q, limitPerSource = 5)
        if (r.totalHits == 0) zero++
        val top = r.bestHit
        println(String.format("%-16s %-8d %-9s %-6s %s",
            q, r.totalHits, r.canonicalQuery.take(9),
            "${r.harrison.size}/${r.mandell.size}/${r.current.size}",
            top?.let { "${it.source.labelEn.take(8)}: ${it.title(false).take(40)}" } ?: "(none)"))
    }
    println("\nZERO-RESULT QUERIES: $zero / ${queries.size}")
}
