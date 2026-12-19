package com.example.data.remote.ai

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class AiProviderType {
    GEMINI,
    GROQ,
    DEEPSEEK,

    /**
     * The Cloudflare Workers AI gateway.
     *
     * Added now that `GeminiScientificAssistant.kt` is editable: that file switches exhaustively over
     * this enum, so until it could be updated alongside, the gateway had to borrow the GEMINI label.
     * A provider that reports itself as GEMINI while talking to a different backend is a lie in the
     * logs and in the UI — this constant removes it.
     */
    CLOUDFLARE
}

data class AiExecutionResult(
    val text: String,
    val providerUsed: AiProviderType,
    val latencyMs: Long
)

interface AiCallableProvider {
    val providerType: AiProviderType
    suspend fun generate(prompt: String, systemPrompt: String?): Result<String>

    /**
     * Sends the physician's question **alone**, with no local grounding attached.
     *
     * ## Why this is a separate entry point rather than an empty prompt
     *
     * When the hospital has no approved evidence for a question, the honest request is the question
     * itself — which is exactly what the web portal sends (`POST /ask` with `{"question": "…"}`). The
     * gateway owns the clinical constitution and the four-section contract server-side, so a client
     * that invents its own contract and its own evidence for a topic it has nothing approved about is
     * adding noise, not grounding. This method exists so that decision is visible at the call site
     * instead of being implied by a `prompt` that happens to contain nothing useful.
     *
     * The default keeps every other provider honest: a provider with only one shape sends the question
     * with no system prompt, which is the same request minus the wrapper.
     */
    suspend fun generateFromCleanQuestion(question: String): Result<String> = generate(question, null)
}

class AiFailoverExhaustedException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class AiFailoverEngine(
    private val providers: List<AiCallableProvider>,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val logger: (String) -> Unit = ::defaultWarnLog
) {
    suspend fun executeWithFailover(
        prompt: String,
        systemPrompt: String? = null
    ): Result<AiExecutionResult> {
        if (providers.isEmpty()) {
            val error = AiFailoverExhaustedException("No AI providers configured in failover chain.")
            logger(error.message ?: "No AI providers configured.")
            return Result.failure(error)
        }

        val failureReasons = mutableListOf<String>()
        var lastError: Throwable? = null

        for (provider in providers) {
            currentCoroutineContext().ensureActive()
            val startMs = clockMs()
            try {
                val result = provider.generate(prompt, systemPrompt)
                val elapsedMs = (clockMs() - startMs).coerceAtLeast(0L)

                if (result.isSuccess) {
                    val text = result.getOrNull().orEmpty()
                    if (text.isBlank()) {
                        val blankException = IllegalStateException(
                            "Provider ${provider.providerType} returned an empty or whitespace response."
                        )
                        lastError = blankException
                        failureReasons += "${provider.providerType}: blank response"
                        logger(
                            "Failover triggered for ${provider.providerType} after ${elapsedMs}ms: blank response"
                        )
                        continue
                    }

                    return Result.success(
                        AiExecutionResult(
                            text = text,
                            providerUsed = provider.providerType,
                            latencyMs = elapsedMs
                        )
                    )
                } else {
                    val cause = result.exceptionOrNull()
                        ?: IllegalStateException("Provider ${provider.providerType} returned failure without cause.")
                    if (cause is CancellationException) throw cause

                    lastError = cause
                    val reason = cause.message?.takeIf { it.isNotBlank() } ?: cause::class.java.simpleName
                    failureReasons += "${provider.providerType}: $reason"
                    logger(
                        "Failover triggered for ${provider.providerType} after ${elapsedMs}ms: $reason"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val elapsedMs = (clockMs() - startMs).coerceAtLeast(0L)
                lastError = e
                val reason = e.message?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName
                failureReasons += "${provider.providerType}: $reason"
                logger(
                    "Failover caught exception from ${provider.providerType} after ${elapsedMs}ms: $reason"
                )
            }
        }

        val summary = "All AI providers failed (${failureReasons.joinToString("; ")})"
        logger(summary)
        return Result.failure(AiFailoverExhaustedException(summary, lastError))
    }

    private companion object {
        private const val TAG = "AiFailoverEngine"

        private fun defaultWarnLog(message: String) {
            try {
                Log.w(TAG, message)
            } catch (_: Throwable) {
                System.err.println("$TAG: $message")
            }
        }
    }
}
