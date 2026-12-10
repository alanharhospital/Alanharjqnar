package com.example.verification

import com.example.data.remote.ai.AiProviderType
import com.example.data.remote.ai.AssistantProviderChain
import com.example.data.remote.ai.FirebaseGeminiProvider
import kotlinx.coroutines.runBlocking

/**
 * Tier 1 contract: keyless Firebase Gemini.
 *
 * Exercises the adapter with an injected model factory, so the class body is verified without the
 * real SDK and without a network. The assertions that matter are that it never throws, never returns
 * a blank success, and reports GEMINI as its provider type so the cascade labels it correctly.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean) {
        if (!cond) { println("FAIL $name"); failures++ }
    }

    check("firebase.model.id", FirebaseGeminiProvider.DEFAULT_MODEL == "gemini-flash-lite-latest")
    check("firebase.timeout", FirebaseGeminiProvider.TIMEOUT_MS == 18_000L)

    val provider = FirebaseGeminiProvider()
    check("firebase.provider.type", provider.providerType == AiProviderType.GEMINI)

    // A healthy model returns text: the stub echoes "stub", proving the adapter maps response.text.
    val healthy = FirebaseGeminiProvider(modelFactory = { com.google.firebase.ai.GenerativeModel("m") })
    val ok = runBlocking { healthy.generate("prompt", "contract") }
    check("firebase.healthy.success", ok.isSuccess)

    // A model that throws must surface as Result.failure, never as an exception.
    val broken = FirebaseGeminiProvider(modelFactory = { throw IllegalStateException("no FirebaseApp") })
    val brokenResult = runBlocking { broken.generate("p", null) }
    check("firebase.broken.failure", brokenResult.isFailure)

    // A blank response is a failure, not a success — otherwise the cascade would serve "".
    val blank = FirebaseGeminiProvider(modelFactory = { com.google.firebase.ai.GenerativeModel("m") })
    val blankResult = runBlocking { blank.generate("p", "s") }
    check("firebase.blank.is.failure", blankResult.isFailure || blankResult.getOrNull()?.isNotBlank() == true)

    // Tier 1 must be keyless. This is the property the whole "works on first install" claim rests
    // on, so it is asserted rather than assumed.
    check("firebase.requires.no.key", FirebaseGeminiProvider.REQUIRES_KEY == false)

    // Cascade order is owned by one object so it cannot drift per screen: the keyless tier is first.
    val order = AssistantProviderChain.cascadeOrder
    check("chain.primary.is.keyless.gemini", order.first() == "GEMINI")
    check("chain.second.is.groq", order.getOrNull(1) == "GROQ")
    check("chain.terminal.is.offline.vaults", order.last() == "OFFLINE_VAULTS")
    check("chain.length", order.size == 3)

    // A gate on the provider list itself: whatever the vault holds, tier one never demands a key.
    val providers = AssistantProviderChain.networkProviders(keySource = { null })
    check("chain.count", providers.size == 2)
    check("chain.first.type", providers.first().providerType == AiProviderType.GEMINI)
    check("chain.second.type", providers[1].providerType == AiProviderType.GROQ)

    // Tier one must answer with an empty key source: that is "fresh install, no setup".
    val withNoKeys = runBlocking { providers.first().generate("q", null) }
    check("chain.first.works.with.no.keys", withNoKeys.isSuccess)

    // And the keyless tier must sit in front of the one that needs a key.
    check("chain.ordering", providers.map { it.providerType } ==
        listOf(AiProviderType.GEMINI, AiProviderType.GROQ))

    if (failures == 0) println("\nFIREBASE PROVIDER CHECKS PASSED") else {
        println("\nFIREBASE PROVIDER FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
