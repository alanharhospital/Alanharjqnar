import com.example.core.clinical.ClinicalProtocolResolver

fun main() {
    val topics = listOf(
        "Malaria" to "INFECTIOUS",
        "STEMI" to "CARDIAC",
        "Acute severe asthma" to "RESPIRATORY",
        "Cirrhosis with SBP" to "HEPATIC",
        "Diabetic ketoacidosis" to "ENDOCRINE",
        "Ischemic stroke" to "NEUROLOGICAL"
    )
    for ((topic, expect) in topics) {
        val r = ClinicalProtocolResolver.resolve(
            topic = topic, narrativeHints = "",
            candidateGuidelines = emptyList(),
            evidenceRefs = emptyList(), isArabic = false
        )
        println("\n=== $topic  [expect $expect | got ${r.profile.family}]")
        val refs = r.references
        if (refs.isEmpty()) println("   (NO REFERENCES -> Section 11 renders empty)")
        refs.take(4).forEach { println("   • $it") }
        val hepatic = refs.any { it.contains("EASL") || it.contains("AASLD") || it.contains("337") || it.contains("338") || it.contains("Cirrhosis") }
        if (hepatic && r.profile.family.name != "HEPATIC_GI") println("   *** HEPATIC LEAK INTO NON-HEPATIC ***")
    }
}
