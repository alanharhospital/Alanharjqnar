package com.example.verification

import com.example.core.security.HospitalCredentials
import com.example.data.remote.ai.AiCallableProvider
import com.example.data.remote.ai.AiProviderType
import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.GatewayFailureText
import com.example.data.remote.ai.HospitalAssistantGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * PR-014 — the tier budgets, executed instead of asserted.
 *
 * Every contract check around this file compares *numbers*. Numbers are necessary and not sufficient:
 * the field failures of this project were both of the form "the number was coherent and the product was
 * still wrong". So this suite runs the real gateway against providers that take real time:
 *
 *  - a **12.5 s** primary answer must survive (the slowest real gateway answer measured 12.911 s), and
 *    under the old 8 s ceiling it would have been cancelled;
 *  - a **13.5 s** fallback answer must survive the 15 s fallback ceiling;
 *  - a definitive **quota** refusal must stop the cascade — the fallback is never called, and the
 *    Arabic sentence is what Section 2 shows, not the fallback's timeout;
 *  - an ordinary failure must still advance to the next tier, and the chain must keep both reasons.
 *
 * The suite costs ~26 s of wall clock. That is the price of testing a timeout with a timeout rather
 * than with an integer.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) {
            println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}")
            failures++
        }
    }

    // ------------------------------------------------------------------ helpers
    var primaryCalls = 0
    var fallbackCalls = 0

    fun slowProvider(
        type: AiProviderType,
        millis: Long,
        text: String,
        onCall: () -> Unit = {}
    ) = object : AiCallableProvider {
        override val providerType: AiProviderType = type
        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
            onCall()
            delay(millis)
            return Result.success(text)
        }
    }

    fun failingProvider(type: AiProviderType, message: String, onCall: () -> Unit = {}) =
        object : AiCallableProvider {
            override val providerType: AiProviderType = type
            override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
                onCall()
                return Result.failure(IllegalStateException(message))
            }
        }

    // ------------------------------------------------------------------ the budgets themselves
    check("budget.primary.is.20s", HospitalAssistantGateway.PRIMARY_TIER_CEILING_MS == 20_000L)
    check("budget.fallback.is.15s", HospitalAssistantGateway.FALLBACK_TIER_CEILING_MS == 15_000L)
    check("budget.above.measured.primary", HospitalAssistantGateway.PRIMARY_TIER_CEILING_MS > 12_911L,
        "the slowest real answer on this account was 12,911 ms")
    check("budget.above.groq.read",
        HospitalAssistantGateway.FALLBACK_TIER_CEILING_MS >= HospitalCredentials.GROQ_READ_TIMEOUT_MS,
        "fallback ceiling ${HospitalAssistantGateway.FALLBACK_TIER_CEILING_MS} vs read ${HospitalCredentials.GROQ_READ_TIMEOUT_MS}")
    check("budget.sum.inside.screen.promise",
        HospitalAssistantGateway.PRIMARY_TIER_CEILING_MS + HospitalAssistantGateway.FALLBACK_TIER_CEILING_MS <= 40_000L)

    // Per-tier mapping, not one number for everyone.
    val gatewayForMapping = HospitalAssistantGateway(networkProviders = emptyList())
    check("budget.primary.tier.gets.20s",
        gatewayForMapping.ceilingFor(slowProvider(AiProviderType.CLOUDFLARE, 0, "x")) == 20_000L)
    check("budget.fallback.tier.gets.15s",
        gatewayForMapping.ceilingFor(slowProvider(AiProviderType.GROQ, 0, "x")) == 15_000L)

    // ------------------------------------------------------------------ 1) a 12.5 s primary answer survives
    // This is the regression test for the field bug: under the 8 s ceiling the coroutine was cancelled
    // with `tierError == null`, and the clinician read "no response within 8000ms" for an answer that
    // was still on its way.
    run {
        primaryCalls = 0
        fallbackCalls = 0
        val gateway = HospitalAssistantGateway(
            networkProviders = listOf(
                slowProvider(AiProviderType.CLOUDFLARE, 12_500L, "إجابة البوابة الرسمية", { primaryCalls++ }),
                slowProvider(AiProviderType.GROQ, 1L, "إجابة Groq", { fallbackCalls++ })
            )
        )
        val t0 = System.currentTimeMillis()
        val answer = runBlocking { gateway.answer("ما جرعة الفانكومايسين في التهاب السحايا؟", false) }
        val elapsed = System.currentTimeMillis() - t0
        check("slow.primary.survives", answer.source == AnswerSource.NETWORK_AI,
            "source=${answer.source} elapsed=${elapsed}ms text=${answer.text.take(60)}")
        check("slow.primary.is.the.provider", answer.provider == AiProviderType.CLOUDFLARE,
            "provider=${answer.provider}")
        check("slow.primary.contains.answer", answer.text.contains("إجابة البوابة الرسمية"))
        check("slow.primary.no.fallback.burn", fallbackCalls == 0,
            "the fallback must not be called when the primary answers")
        check("slow.primary.not.cancelled.message", !answer.text.contains("no response within"),
            "the 8 s cancellation must not appear for a 12.5 s answer")
    }

    // ------------------------------------------------------------------ 2) a 13.5 s fallback answer survives
    run {
        primaryCalls = 0
        fallbackCalls = 0
        val gateway = HospitalAssistantGateway(
            networkProviders = listOf(
                failingProvider(AiProviderType.CLOUDFLARE, "Cloudflare HTTP 502: upstream busy", { primaryCalls++ }),
                slowProvider(AiProviderType.GROQ, 13_500L, "إجابة Groq الكاملة", { fallbackCalls++ })
            )
        )
        val answer = runBlocking { gateway.answer("هل يوجد STEMI؟", false) }
        check("slow.fallback.survives", answer.source == AnswerSource.NETWORK_AI,
            "source=${answer.source}")
        check("slow.fallback.is.the.provider", answer.provider == AiProviderType.GROQ,
            "provider=${answer.provider}")
        check("slow.fallback.contains.answer", answer.text.contains("إجابة Groq الكاملة"))
        check("slow.fallback.was.called", fallbackCalls == 1)
        check("slow.fallback.primary.paid.once", primaryCalls == 1)
    }

    // ------------------------------------------------------------------ 3) quota stops the cascade
    run {
        primaryCalls = 0
        fallbackCalls = 0
        val gateway = HospitalAssistantGateway(
            networkProviders = listOf(
                failingProvider(AiProviderType.CLOUDFLARE, GatewayFailureText.QUOTA_ARABIC, { primaryCalls++ }),
                slowProvider(AiProviderType.GROQ, 1L, "إجابة Groq", { fallbackCalls++ })
            )
        )
        val answer = runBlocking { gateway.answer("ما التشخيص؟", false) }
        check("quota.stops.cascade", fallbackCalls == 0,
            "a quota wall is not a tier problem; the fallback was called $fallbackCalls time(s)")
        check("quota.falls.to.offline", answer.source == AnswerSource.OFFLINE_GROUNDED)
        check("quota.sentence.present", answer.text.contains("حصة الاستدلال اليومية"),
            "the Arabic explanation must survive into Section 2")
        check("quota.not.replaced.by.timeout", !answer.text.contains("no response within"),
            "a fallback timeout must never overwrite a definitive refusal")
    }

    // ------------------------------------------------------------------ 4) ordinary failures still advance, chain kept
    run {
        primaryCalls = 0
        fallbackCalls = 0
        val gateway = HospitalAssistantGateway(
            networkProviders = listOf(
                failingProvider(AiProviderType.CLOUDFLARE, "Cloudflare HTTP 522", { primaryCalls++ }),
                failingProvider(AiProviderType.GROQ, "Groq HTTP 429: rate limit", { fallbackCalls++ })
            )
        )
        val answer = runBlocking { gateway.answer("سؤال", false) }
        check("chain.both.tiers.tried", primaryCalls == 1 && fallbackCalls == 1)
        check("chain.has.cloudflare", answer.text.contains("CLOUDFLARE"), "text=${answer.text.take(200)}")
        check("chain.has.groq", answer.text.contains("GROQ"), "text=${answer.text.take(200)}")
        check("chain.joins.with.arrow", answer.text.contains(" → "), "the chain, not only its last link")
        check("chain.offline", answer.source == AnswerSource.OFFLINE_GROUNDED)
    }

    // ------------------------------------------------------------------ 5) the licence wall behaves like quota
    run {
        fallbackCalls = 0
        val gateway = HospitalAssistantGateway(
            networkProviders = listOf(
                failingProvider(AiProviderType.CLOUDFLARE, GatewayFailureText.LICENCE_ARABIC),
                slowProvider(AiProviderType.GROQ, 1L, "إجابة Groq", { fallbackCalls++ })
            )
        )
        val answer = runBlocking { gateway.answer("اقرأ الصورة", false) }
        check("licence.stops.cascade", fallbackCalls == 0)
        check("licence.sentence.present", answer.text.contains("موافقة ترخيص"))
    }

    // ------------------------------------------------------------------ 6) classification is honest
    check("definitive.quota",
        HospitalAssistantGateway(networkProviders = emptyList())
            .isDefinitive(IllegalStateException("4006: daily free allocation")))
    check("definitive.quota.translated",
        HospitalAssistantGateway(networkProviders = emptyList())
            .isDefinitive(IllegalStateException(GatewayFailureText.QUOTA_ARABIC)))
    check("not.definitive.429",
        !HospitalAssistantGateway(networkProviders = emptyList())
            .isDefinitive(IllegalStateException("Groq HTTP 429: rate limit")))
    check("not.definitive.timeout",
        !HospitalAssistantGateway(networkProviders = emptyList()).isDefinitive(null))

    println()
    if (failures == 0) println("TIER BUDGET CHECKS PASSED") else {
        println("TIER BUDGET FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
