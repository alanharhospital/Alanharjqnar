package com.example.verification

import com.example.core.storage.SearchSourceFilter
import com.example.core.storage.UniversalVaultSearch
import com.example.core.storage.VaultSearchHit
import com.example.core.storage.VaultSource
import com.example.data.remote.ai.AiCallableProvider
import com.example.data.remote.ai.AiProviderType
import com.example.data.remote.ai.GroqChatProvider
import com.example.data.remote.ai.HospitalAssistantGateway
import com.example.data.remote.ai.AnswerSource
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.domain.clinical.model.TherapeuticsStatus
import com.example.domain.clinical.model.BrunnerPearl
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * §1 Brunner integration + §2 zero-friction key tier + §3 assistant routing.
 *
 * Everything here is exercised against the real asset and the real classes; nothing is mocked
 * except the network, which is represented by a stub provider that always fails.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // ---------------------------------------------------------------- §1 the asset itself
    val asset = File("app/src/main/assets/clinical_vaults/brunner_nursing_pearls_vault.json")
    check("brunner.asset.exists", asset.exists())
    check("brunner.asset.under.25kb", asset.length() < 25 * 1024, "${asset.length()} B")

    val root = JSONObject(asset.readText(Charsets.UTF_8))
    check("brunner.asset.reference", root.optString("reference").contains("Brunner"))
    val pearlsJson = root.optJSONArray("pearls")
    check("brunner.asset.has.pearls", (pearlsJson?.length() ?: 0) >= 3)

    val pearls = buildList {
        if (pearlsJson != null) {
            for (i in 0 until pearlsJson.length()) {
                pearlsJson.optJSONObject(i)?.let { add(BrunnerPearl.fromJson(it)) }
            }
        }
    }
    check("brunner.parse.count", pearls.size == (pearlsJson?.length() ?: -1))
    val ids = pearls.map { it.pearlId }
    check("brunner.id.compartment", "COMPARTMENT_SYNDROME" in ids)
    check("brunner.id.chest.drain", "POSTOP_CHEST_DRAIN" in ids)
    check("brunner.id.shock", "SHOCK_MONITORING" in ids)
    check("brunner.ids.unique", ids.distinct().size == ids.size)

    // Every pearl must be usable in both languages and carry an escalation threshold: a nursing
    // card that cannot tell the nurse when to call is decoration, not a protocol.
    pearls.forEach { p ->
        check("brunner.${p.pearlId}.bilingual", p.recognition(true).isNotBlank() && p.recognition(false).isNotBlank())
        check("brunner.${p.pearlId}.action", p.action(true).isNotBlank() && p.action(false).isNotBlank())
        check("brunner.${p.pearlId}.threshold", p.threshold(true).isNotBlank() && p.threshold(false).isNotBlank())
        check("brunner.${p.pearlId}.escalation", p.escalation(true).isNotBlank() && p.escalation(false).isNotBlank())
        check("brunner.${p.pearlId}.aliases", p.aliases.isNotEmpty())
        check("brunner.${p.pearlId}.body", p.protocolBody(true).contains("برونر") || p.protocolBody(false).contains("Brunner"))
    }

    // Clinical content that must be present verbatim — these are the reasons the deck exists.
    val comp = pearls.first { it.pearlId == "COMPARTMENT_SYNDROME" }
    check("brunner.compartment.fasciotomy", comp.actionEn.contains("fasciotomy", true))
    check("brunner.compartment.no.pulse.wait", comp.criticalThreshold.contains("pulse", true))
    val drain = pearls.first { it.pearlId == "POSTOP_CHEST_DRAIN" }
    check("brunner.drain.below.chest", drain.actionEn.contains("below chest", true))
    check("brunner.drain.swinging", drain.recognitionEn.contains("swing", true))
    val shock = pearls.first { it.pearlId == "SHOCK_MONITORING" }
    check("brunner.shock.map", shock.recognitionEn.contains("65"))
    check("brunner.shock.urine", shock.recognitionEn.contains("0.5"))

    // ---------------------------------------------------------------- §1 source wiring
    check("brunner.source.enum", VaultSource.BRUNNER.name == "BRUNNER")
    check("brunner.source.label.en", VaultSource.BRUNNER.labelEn.contains("Brunner"))
    check("brunner.source.label.ar", VaultSource.BRUNNER.labelAr.contains("برونر"))
    check("brunner.chip.count.frozen", SearchSourceFilter.entries.size == 5)
    check("brunner.in.all.chip", SearchSourceFilter.ALL.allows(VaultSource.BRUNNER))

    // A Brunner hit must survive all the aggregate operations the UI performs on it.
    val hit = VaultSearchHit(
        source = VaultSource.BRUNNER, syndromeId = "SHOCK_MONITORING",
        titleEn = "Shock Recognition", titleAr = "الصدمة",
        chapter = "Critical Care", snippetEn = "MAP < 65", snippetAr = "متوسط الضغط", score = 2.9
    )
    val agg = UniversalVaultSearch("q", "q", emptyList(), emptyList(), emptyList(), listOf(hit))
    check("brunner.aggregate.not.empty", !agg.isEmpty)
    check("brunner.aggregate.count", agg.totalHits == 1)
    check("brunner.aggregate.best", agg.bestHit?.syndromeId == "SHOCK_MONITORING")
    check("brunner.aggregate.filtered", agg.filtered(SearchSourceFilter.ALL).size == 1)
    check("brunner.aggregate.hits.for", agg.hitsFor("BRUNNER").size == 1)
    check("brunner.aggregate.excluded.from.pinned", agg.pinnedClinicalReferences.isEmpty())

    // ---------------------------------------------------------------- §2 key tier order
    val groq = GroqChatProvider(keyProvider = { "gsk_test" })
    check("groq.tier", groq.providerType == AiProviderType.GROQ)
    check("groq.model", GroqChatProvider.DEFAULT_MODEL == "llama-3.3-70b-versatile")
    val payload = JSONObject(groq.buildPayload("q", "sys"))
    check("groq.payload.model", payload.optString("model") == GroqChatProvider.DEFAULT_MODEL)
    check("groq.payload.temperature", payload.optString("temperature") == "0.1")
    check("groq.payload.messages", payload.optJSONArray("messages")?.length() == 2)
    check("groq.payload.roles",
        payload.optJSONArray("messages")!!.optJSONObject(0)!!.optString("role") == "system" &&
            payload.optJSONArray("messages")!!.optJSONObject(1)!!.optString("role") == "user")
    val singleTurn = JSONObject(groq.buildPayload("q", null))
    check("groq.payload.no.system.when.absent", singleTurn.optJSONArray("messages")?.length() == 1)
    check("groq.parse.content",
        groq.parseContent("""{"choices":[{"message":{"content":"  ok  "}}]}""") == "ok")
    check("groq.parse.missing", groq.parseContent("{}").isEmpty())
    check("groq.parse.garbage", groq.parseContent("not json").isEmpty())

    // ---------------------------------------------------------------- §3 routing to offline
    val failing = listOf(
        object : AiCallableProvider {
            override val providerType = AiProviderType.GROQ
            override suspend fun generate(prompt: String, systemPrompt: String?) =
                Result.failure<String>(IllegalStateException("HTTP 401"))
        },
        object : AiCallableProvider {
            override val providerType = AiProviderType.GEMINI
            override suspend fun generate(prompt: String, systemPrompt: String?) =
                Result.failure<String>(IllegalStateException("timeout"))
        }
    )
    val therapeutics = BedsideTherapeutics(
        syndromeId = "SEPTIC_SHOCK",
        status = TherapeuticsStatus.BOUND,
        cards = emptyList(),
        patientCrCl = null
    )
    val gateway = HospitalAssistantGateway(networkProviders = failing)
    check("route.describes.tiers", gateway.routeDescription.last().contains("offline"))
    check("route.covers.both.network.tiers",
        gateway.routeDescription.containsAll(listOf("GROQ", "GEMINI")))
    val answer = kotlinx.coroutines.runBlocking { gateway.answer("what now", therapeutics, false) }
    check("route.falls.to.offline", answer.source == AnswerSource.OFFLINE_GROUNDED)
    check("route.offline.not.blank", answer.text.isNotBlank())

    // An empty gateway (no key provisioned, no network configured) still answers.
    val bare = HospitalAssistantGateway(networkProviders = emptyList())
    val bareAnswer = kotlinx.coroutines.runBlocking { bare.answer("q", therapeutics, true) }
    check("route.empty.gateway.answers", bareAnswer.text.isNotBlank())

    if (failures == 0) println("\nBRUNNER INTEGRATION CHECKS PASSED") else {
        println("\nBRUNNER INTEGRATION FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
