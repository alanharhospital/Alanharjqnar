package com.example.data.remote.ai

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class AiFailoverEngineTest {

    private class FakeAiProvider(
        override val providerType: AiProviderType,
        private val action: suspend (prompt: String, systemPrompt: String?) -> Result<String>
    ) : AiCallableProvider {
        var callCount: Int = 0
            private set
        var lastPrompt: String? = null
            private set
        var lastSystemPrompt: String? = null
            private set

        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
            callCount++
            lastPrompt = prompt
            lastSystemPrompt = systemPrompt
            return action(prompt, systemPrompt)
        }
    }

    @Test
    fun executeWithFailover_returnsPrimaryResultWhenPrimarySucceeds() = runTest {
        val logs = mutableListOf<String>()
        var nowMs = 1_000L
        val primary = FakeAiProvider(AiProviderType.GEMINI) { _, _ ->
            nowMs += 42L
            Result.success("Primary clinical summary")
        }
        val secondary = FakeAiProvider(AiProviderType.GROQ) { _, _ ->
            Result.success("Secondary summary")
        }
        val tertiary = FakeAiProvider(AiProviderType.DEEPSEEK) { _, _ ->
            Result.success("Tertiary summary")
        }

        val engine = AiFailoverEngine(
            providers = listOf(primary, secondary, tertiary),
            clockMs = { nowMs },
            logger = { logs += it }
        )

        val result = engine.executeWithFailover(
            prompt = "Analyze ARDS weaning criteria",
            systemPrompt = "Be concise"
        )

        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertEquals("Primary clinical summary", payload.text)
        assertEquals(AiProviderType.GEMINI, payload.providerUsed)
        assertEquals(42L, payload.latencyMs)
        assertEquals(1, primary.callCount)
        assertEquals("Analyze ARDS weaning criteria", primary.lastPrompt)
        assertEquals("Be concise", primary.lastSystemPrompt)
        assertEquals(0, secondary.callCount)
        assertEquals(0, tertiary.callCount)
        assertTrue(logs.isEmpty())
    }

    @Test
    fun executeWithFailover_fallsBackWhenPrimaryThrowsQuota429OrTimeout() = runTest {
        val logs = mutableListOf<String>()
        var nowMs = 2_000L
        val gemini = FakeAiProvider(AiProviderType.GEMINI) { _, _ ->
            nowMs += 15L
            throw IllegalStateException("HTTP 429 Too Many Requests: quota exceeded")
        }
        val groq = FakeAiProvider(AiProviderType.GROQ) { _, _ ->
            nowMs += 30L
            Result.failure(SocketTimeoutException("Read timed out"))
        }
        val deepSeek = FakeAiProvider(AiProviderType.DEEPSEEK) { _, _ ->
            nowMs += 85L
            Result.success("DeepSeek recovered response")
        }

        val engine = AiFailoverEngine(
            providers = listOf(gemini, groq, deepSeek),
            clockMs = { nowMs },
            logger = { logs += it }
        )

        val result = engine.executeWithFailover("Summarize sepsis bundle")

        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertEquals("DeepSeek recovered response", payload.text)
        assertEquals(AiProviderType.DEEPSEEK, payload.providerUsed)
        assertEquals(85L, payload.latencyMs)
        assertEquals(1, gemini.callCount)
        assertEquals(1, groq.callCount)
        assertEquals(1, deepSeek.callCount)
        assertEquals(2, logs.size)
        assertTrue(logs[0].contains("GEMINI"))
        assertTrue(logs[0].contains("429"))
        assertTrue(logs[1].contains("GROQ"))
    }

    @Test
    fun executeWithFailover_fallsBackWhenPrimaryReturnsBlankText() = runTest {
        val logs = mutableListOf<String>()
        val gemini = FakeAiProvider(AiProviderType.GEMINI) { _, _ ->
            Result.success("   \n\t  ")
        }
        val groq = FakeAiProvider(AiProviderType.GROQ) { _, _ ->
            Result.success("")
        }
        val deepSeek = FakeAiProvider(AiProviderType.DEEPSEEK) { _, _ ->
            Result.success("Valid non-empty case analysis")
        }

        val engine = AiFailoverEngine(
            providers = listOf(gemini, groq, deepSeek),
            logger = { logs += it }
        )

        val result = engine.executeWithFailover("Case Analyzer prompt")

        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertEquals("Valid non-empty case analysis", payload.text)
        assertEquals(AiProviderType.DEEPSEEK, payload.providerUsed)
        assertEquals(1, gemini.callCount)
        assertEquals(1, groq.callCount)
        assertEquals(1, deepSeek.callCount)
        assertEquals(2, logs.size)
        assertTrue(logs.all { it.contains("blank response") })
    }

    @Test
    fun executeWithFailover_returnsFailureWhenAllProvidersFail() = runTest {
        val logs = mutableListOf<String>()
        val gemini = FakeAiProvider(AiProviderType.GEMINI) { _, _ ->
            throw IllegalStateException("HTTP 429 quota exceeded")
        }
        val groq = FakeAiProvider(AiProviderType.GROQ) { _, _ ->
            Result.success("   ")
        }
        val deepSeek = FakeAiProvider(AiProviderType.DEEPSEEK) { _, _ ->
            Result.failure(IOException("Connection reset by peer"))
        }

        val engine = AiFailoverEngine(
            providers = listOf(gemini, groq, deepSeek),
            logger = { logs += it }
        )

        val result = engine.executeWithFailover("Critical care consult")

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is AiFailoverExhaustedException)
        val message = error?.message.orEmpty()
        assertTrue(message.contains("GEMINI"))
        assertTrue(message.contains("GROQ"))
        assertTrue(message.contains("DEEPSEEK"))
        assertTrue(error?.cause is IOException)
        assertEquals(1, gemini.callCount)
        assertEquals(1, groq.callCount)
        assertEquals(1, deepSeek.callCount)
    }

    @Test
    fun executeWithFailover_returnsFailureWhenProviderListIsEmpty() = runTest {
        val engine = AiFailoverEngine(providers = emptyList())
        val result = engine.executeWithFailover("Any prompt")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is AiFailoverExhaustedException)
    }
}
