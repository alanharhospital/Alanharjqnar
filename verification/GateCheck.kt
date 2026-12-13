import com.example.core.clinical.ClinicalProtocolResolver
import com.example.core.clinical.ClinicalTopicScopeGuard
import com.example.core.search.ClinicalSearchResilience
import com.example.domain.clinical.LocalClinicalVault

fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (cond) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
    }

    // GATE 1 — typo-tolerant search
    val r = ClinicalSearchResilience.resolve("maycardi infraction")
    println("resolved: tier=${r.tier} canonical='${r.canonical}' corrections=${r.corrections} concept=${r.concept?.id}")
    check("gate1.canonical", r.canonical.contains("myocardial infarction"), r.canonical)
    check("gate1.stemi", r.searchForms.any { it.contains("stemi", true) } || (r.concept?.searchForms?.any { it.contains("stemi", true) } == true))
    check("gate1.boolean", r.booleanQuery.contains("Myocardial Infarction") && r.booleanQuery.contains("Title/Abstract"), r.booleanQuery.take(120))
    check("gate1.notEmpty", r.searchForms.isNotEmpty())

    // GATE 2 — malaria topic must never leak cirrhosis/SBP/paracentesis
    val malaria = ClinicalProtocolResolver.resolve(
        topic = "Malaria",
        narrativeHints = "fever rigors travel return from Africa thrombocytopenia",
        candidateGuidelines = emptyList()
    )
    val blob = buildString {
        append(malaria.profile.canonicalName); append(' ')
        malaria.filteredGuidelines.forEach { append(it.title); append(' '); append(it.recommendations); append(' ') }
        malaria.differentials.forEach { append(it.conditionName); append(' ') }
        malaria.references.forEach { append(it); append(' ') }
        malaria.notice
    }.lowercase()
    check("gate2.noCirrhosis", !blob.contains("cirrhos"), blob.take(200))
    check("gate2.noSBP", !blob.contains("sbp") && !blob.contains("spontaneous bacterial peritonitis"))
    check("gate2.noParacentesis", !blob.contains("paracentesis") && Regex("بزل( البطن)?").containsMatchIn(blob).not())
    check("gate2.hasArtesunate", blob.contains("artesunate"))
    check("gate2.hasHarrison225", blob.contains("225"))
    check("gate2.exact", malaria.hasExactProtocol)
    println("malaria family=${malaria.profile.family} guidelines=${malaria.filteredGuidelines.size} diffs=${malaria.differentials.size}")

    // GATE 2b — unknown topic renders the exact notice, never another disease
    val unknown = ClinicalProtocolResolver.resolve(
        topic = "Qwerty Zzz Syndrome",
        narrativeHints = "unspecified",
        candidateGuidelines = emptyList()
    )
    check("gate2b.notResolved", !unknown.profile.isResolved, unknown.profile.family.name)
    check("gate2b.notice", unknown.notice == "No exact protocol mapped - refer to general supportive protocol", unknown.notice)
    check("gate2b.noGuidelines", unknown.filteredGuidelines.isEmpty())
    val arNotice = ClinicalTopicScopeGuard.noExactProtocolNotice(true)
    check("gate2b.arabic", arNotice.contains("لا يوجد بروتوكول مطابق"), arNotice)

    // GATE 2c — hepatic text can never attach to a non hepatic topic
    check("gate2c.block", !ClinicalTopicScopeGuard.isTextAllowedForTopic(
        ClinicalTopicScopeGuard.resolveTopic("Malaria"),
        "Cirrhosis with SBP - diagnostic paracentesis and albumin"
    ))
    check("gate2c.allow", ClinicalTopicScopeGuard.isTextAllowedForTopic(
        ClinicalTopicScopeGuard.resolveTopic("Cirrhosis"),
        "Cirrhosis with SBP - diagnostic paracentesis and albumin"
    ))

    // every deck must be self consistent
    LocalClinicalVault.allEntries.forEach { e ->
        check("vault.${e.id}.protocol", e.therapeuticProtocolEn.length > 80 && e.therapeuticProtocolAr.length > 40)
        check("vault.${e.id}.research", e.investigationsEn.isNotEmpty() && e.investigationsAr.isNotEmpty())
        check("vault.${e.id}.diffs", e.differentialsEn.isNotEmpty())
    }

    // GATE 3 — offline content is always available for the 3 vault topics
    listOf("Malaria", "Myocardial Infarction", "Pneumonia", "Sepsis", "Stroke").forEach { t ->
        val arts = LocalClinicalVault.asResearchArticlesForTopic(t, limit = 3)
        check("offline.$t", arts.isNotEmpty() && arts.all { it.title.isNotBlank() && it.abstractText.isNotBlank() })
        check("offline.$t.scope", arts.all { it.title.contains("vault_").not() })
    }

    println(if (failures == 0) "ALL CHECKS PASSED" else "$failures CHECK(S) FAILED")
    if (failures != 0) kotlin.system.exitProcess(1)
}
