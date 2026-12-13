import com.example.core.clinical.ClinicalTopicHandoff
import com.example.core.clinical.ClinicalTopicScopeGuard

fun main() {
    var failures = 0
    fun check(n: String, c: Boolean, d: String = "") {
        if (c) println("PASS  $n") else { failures++; println("FAIL  $n $d") }
    }

    ClinicalTopicHandoff.clear()
    check("empty.consume", !ClinicalTopicHandoff.consumeAndApply())

    // A real identified topic is canonicalised before staging.
    ClinicalTopicHandoff.publish("Malaria", "Infectious Diseases", requiresGuidelines = true)
    val pending = ClinicalTopicHandoff.peek()
    check("publish.topic", pending?.topic == "Malaria", "${pending?.topic}")
    check("publish.section", pending?.specialtySection == "Infectious Diseases", "${pending?.specialtySection}")

    // No handler yet -> hand-off is retained, not lost.
    check("nohandler.keeps", !ClinicalTopicHandoff.consumeAndApply() && ClinicalTopicHandoff.peek() != null)

    var applied: ClinicalTopicHandoff.Pending? = null
    ClinicalTopicHandoff.registerHandler { applied = it }
    check("handler.applies", ClinicalTopicHandoff.consumeAndApply())
    check("handler.topic", applied?.topic == "Malaria", "${applied?.topic}")
    // Exactly-once: a second call must not re-apply.
    check("consume.once", !ClinicalTopicHandoff.consumeAndApply())
    check("consume.cleared", ClinicalTopicHandoff.peek() == null)

    // Blank topic ignored.
    ClinicalTopicHandoff.publish("   ")
    check("blank.ignored", ClinicalTopicHandoff.peek() == null)

    // Typo topic from the search box is canonicalised to the concept.
    ClinicalTopicHandoff.publish("maycardi infraction")
    val inf = ClinicalTopicHandoff.peek()
    check("typo.canonical", inf?.topic == "Myocardial Infarction", "${inf?.topic}")
    check("typo.section", inf?.specialtySection == "Cardiology", "${inf?.specialtySection}")

    // Unknown topic keeps the raw label and a neutral section.
    ClinicalTopicHandoff.clear()
    ClinicalTopicHandoff.publish("Zzz Qwerty Unmapped Syndrome")
    val unk = ClinicalTopicHandoff.peek()
    check("unknown.kept", unk?.topic == "Zzz Qwerty Unmapped Syndrome", "${unk?.topic}")
    check("unknown.noProtocol", ClinicalTopicScopeGuard.resolveTopic(unk!!.topic).isResolved.not())

    ClinicalTopicHandoff.unregisterHandler()
    println(if (failures == 0) "HANDOFF ALL PASSED" else "$failures HANDOFF CHECK(S) FAILED")
    if (failures != 0) kotlin.system.exitProcess(1)
}
