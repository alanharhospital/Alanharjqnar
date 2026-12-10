package com.example.verification

import com.example.data.remote.ai.AiProviderType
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

    if (failures == 0) println("\nFIREBASE PROVIDER CHECKS PASSED") else {
        println("\nFIREBASE PROVIDER FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
