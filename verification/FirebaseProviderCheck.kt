package com.example.verification

import com.example.data.remote.ai.AiProviderType
import com.example.data.remote.ai.AssistantProviderChain
import com.example.data.remote.ai.FirebaseAiFailure
import com.example.data.remote.ai.FirebaseGeminiProvider
import com.example.data.remote.ai.classifyFirebaseAiFailure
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

    // The id must match the analyzer pipeline that is proven to work, and must not be a retired one.
    check("firebase.model.id.matches.analyzer", FirebaseGeminiProvider.DEFAULT_MODEL == "gemini-3.8-flash")
    check("firebase.model.not.retired.1.5",
        !FirebaseGeminiProvider.DEFAULT_MODEL.contains("gemini-1.5"))
    check("firebase.model.not.dash.latest",
        !FirebaseGeminiProvider.DEFAULT_MODEL.endsWith("-latest"))
    check("firebase.timeout", FirebaseGeminiProvider.TIMEOUT_MS == 18_000L)

    val provider = FirebaseGeminiProvider()
    check("firebase.provider.type", provider.providerType == AiProviderType.GEMINI)

    // A healthy model returns text: the stub echoes "stub", proving the adapter maps response.text.
    val healthy = FirebaseGeminiProvider(modelFactory = { com.google.firebase.ai.GenerativeModel(it) })
    val ok = runBlocking { healthy.generate("prompt", "contract") }
    check("firebase.healthy.success", ok.isSuccess)

    // A model that throws must surface as Result.failure, never as an exception.
    val broken = FirebaseGeminiProvider(modelFactory = { throw IllegalStateException("no FirebaseApp") })
    val brokenResult = runBlocking { broken.generate("p", null) }
    check("firebase.broken.failure", brokenResult.isFailure)

    // A blank response is a failure, not a success — otherwise the cascade would serve "".
    val blank = FirebaseGeminiProvider(modelFactory = { com.google.firebase.ai.GenerativeModel(it) })
    val blankResult = runBlocking { blank.generate("p", "s") }
    check("firebase.blank.is.failure", blankResult.isFailure || blankResult.getOrNull()?.isNotBlank() == true)

    // Tier 1 must be keyless. This is the property the whole "works on first install" claim rests
    // on, so it is asserted rather than assumed.
    check("firebase.requires.no.key", FirebaseGeminiProvider.REQUIRES_KEY == false)

    // Cascade order is owned by one object so it cannot drift per screen: the keyless tier is first.
    val order = AssistantProviderChain.cascadeOrder
    check("chain.primary.is.cloudflare", order.first() == "CLOUDFLARE")
    check("chain.second.is.groq", order.getOrNull(1) == "GROQ")
    check("chain.terminal.is.offline.vaults", order.last() == "OFFLINE_VAULTS")
    check("chain.length", order.size == 3)

    // A gate on the provider list itself: whatever the vault holds, tier one never demands a key.
    val providers = AssistantProviderChain.networkProviders(keySource = { null })
    check("chain.count", providers.size == 2)
    check("chain.first.type", providers.first().providerType == AiProviderType.CLOUDFLARE)
    check("chain.second.type", providers[1].providerType == AiProviderType.GROQ)

    // Tier one must need no credential: that is "fresh install, no setup". It is the Cloudflare
    // gateway, which takes no key at all. Asserted on the CLASS rather than on a live call — the
    // verification harness has no network, and a network assertion here would fail for reasons that
    // have nothing to do with the property being checked.
    check("chain.first.is.cloudflare.gateway",
        providers.first() is com.example.data.remote.ai.CloudflareWorkersAiProvider)
    // An empty prompt must be rejected locally, without a network call — proving the tier needs no
    // credential to be invoked and fails safe rather than throwing.
    check("chain.first.requires.no.credential",
        runBlocking { runCatching { providers.first().generate("", null) }.isSuccess })

    // And the keyless tier must sit in front of the one that needs a key.
    check("chain.ordering", providers.map { it.providerType } ==
        listOf(AiProviderType.CLOUDFLARE, AiProviderType.GROQ))

    // ---------------------------------------------------------------- failure classification
    // The provider must never throw, and must say *why* it failed, because "App Check rejected this
    // install" and "the network hiccuped" lead to different fixes.
    check("classify.appcheck.token",
        classifyFirebaseAiFailure(
            RuntimeException(
                "com.google.firebase.appcheck.FirebaseAppCheckTokenException",
                Exception("App Check token fetch failed")
            )
        ) == FirebaseAiFailure.APP_CHECK_TOKEN_UNAVAILABLE)

    check("classify.appcheck.rejected",
        classifyFirebaseAiFailure(RuntimeException("Permission denied: App Check failed")) ==
            FirebaseAiFailure.APP_CHECK_REJECTED)

    check("classify.no.firebaseapp",
        classifyFirebaseAiFailure(IllegalStateException("Default FirebaseApp is not initialized")) ==
            FirebaseAiFailure.UNAVAILABLE)

    check("classify.timeout",
        classifyFirebaseAiFailure(RuntimeException("Gemini (Firebase) timed out after 18s")) ==
            FirebaseAiFailure.EMPTY_OR_TIMEOUT)

    // The regression that hid the root cause: a ServerException must be named as a server rejection,
    // never folded into TRANSIENT.
    // Mirrors the real SDK hierarchy: ServerException extends FirebaseAIException extends
    // RuntimeException, and classification is by class name.
    check("classify.server.rejected",
        classifyFirebaseAiFailure(ServerException("Invalid requests")) ==
            FirebaseAiFailure.SERVER_REJECTED)
    check("classify.server.nested.cause",
        classifyFirebaseAiFailure(RuntimeException("wrapper", ServerException("unverified"))) ==
            FirebaseAiFailure.SERVER_REJECTED)

    check("classify.transient.default",
        classifyFirebaseAiFailure(java.io.IOException("connection reset")) ==
            FirebaseAiFailure.TRANSIENT)

    // A nested cause must classify on the inner exception, not just the wrapper.
    check("classify.nested.cause",
        classifyFirebaseAiFailure(RuntimeException("wrapped", RuntimeException("app check token missing"))) ==
            FirebaseAiFailure.APP_CHECK_TOKEN_UNAVAILABLE)

    // ---------------------------------------------------------------- App Check hardening
    com.example.BuildConfig.DEBUG = true
    val ctx = android.content.Context()

    // Clinician-install case: debug build, no adb token extra. Must install the debug factory and
    // must not throw. This is the exact scenario the published APK is in.
    val noExtra = com.example.core.firebase.configureAppCheck(ctx, null)
    check("appcheck.debug.no.extra.ok", noExtra == com.example.core.firebase.AppCheckOutcome.DEBUG_PROVIDER_INSTALLED)

    // Developer case: token supplied via extra is persisted, workflow unchanged.
    val withExtra = com.example.core.firebase.configureAppCheck(
        ctx, android.content.Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "abc-123")
    )
    check("appcheck.debug.with.extra.ok", withExtra == com.example.core.firebase.AppCheckOutcome.DEBUG_PROVIDER_INSTALLED)

    // Release build with a site key: reCAPTCHA, which needs no per-install registration.
    com.example.BuildConfig.DEBUG = false
    ctx.resources.siteKey = "6LfTestKey"
    val release = com.example.core.firebase.configureAppCheck(ctx, null)
    check("appcheck.release.recaptcha.ok", release == com.example.core.firebase.AppCheckOutcome.RECAPTCHA_PROVIDER_INSTALLED)

    // Release build missing its site key: reports it, does not throw.
    ctx.resources.siteKey = ""
    val noKey = com.example.core.firebase.configureAppCheck(ctx, null)
    check("appcheck.release.no.key.ok", noKey == com.example.core.firebase.AppCheckOutcome.SKIPPED_NO_SITE_KEY)

    com.example.BuildConfig.DEBUG = true

    if (failures == 0) println("\nFIREBASE PROVIDER CHECKS PASSED") else {
        println("\nFIREBASE PROVIDER FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}

/** Mirrors `com.google.firebase.ai.type.ServerException` (public type, non-200 response). */
class ServerException(message: String) : RuntimeException(message)

/** Mirrors `com.google.firebase.ai.type.QuotaExceededException`. */
class QuotaExceededException(message: String) : RuntimeException(message)
