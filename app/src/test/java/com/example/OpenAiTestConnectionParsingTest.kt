package com.example

import com.example.data.repository.OpenAiCompatibleAiProvider
import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiTestConnectionParsingTest {

    private val groqProvider = OpenAiCompatibleAiProvider(AiProviderId.GROQ)
    private val mapAdapter = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
        .adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )

    @Test
    fun parseTestConnectionResponse_contentPresent_returnsSuccessWithModelId() {
        val body = """
            {
              "choices": [
                {
                  "finish_reason": "stop",
                  "message": {
                    "role": "assistant",
                    "content": "OK"
                  }
                }
              ]
            }
        """.trimIndent()

        val resultEn = groqProvider.parseTestConnectionResponse(
            rawJson = body,
            modelId = "openai/gpt-oss-20b",
            isArabic = false
        )
        assertEquals("Groq Free Tier (openai/gpt-oss-20b): Connection OK.", resultEn)

        val resultAr = groqProvider.parseTestConnectionResponse(
            rawJson = body,
            modelId = "openai/gpt-oss-20b",
            isArabic = true
        )
        assertEquals("Groq المجاني (openai/gpt-oss-20b): الاتصال ناجح.", resultAr)
    }

    @Test
    fun parseTestConnectionResponse_emptyContentWithFinishReasonLength_returnsTokenBudgetMessageWithoutReasoningText() {
        val secretReasoningSentinel = "PRIVATE_REASONING_TRACE_SHOULD_NEVER_BE_LOGGED_OR_SHOWN"
        val body = """
            {
              "choices": [
                {
                  "finish_reason": "length",
                  "message": {
                    "role": "assistant",
                    "content": "",
                    "reasoning": "$secretReasoningSentinel"
                  }
                }
              ]
            }
        """.trimIndent()

        val thrown = try {
            groqProvider.parseTestConnectionResponse(
                rawJson = body,
                modelId = "openai/gpt-oss-20b",
                isArabic = false
            )
            null
        } catch (ex: AiProviderCallException) {
            ex
        }

        requireNotNull(thrown)
        assertEquals(AiFailureKind.CONTENT_OR_VALIDATION, thrown.kind)
        assertEquals(
            "Groq Free Tier: model openai/gpt-oss-20b used its token budget before answering (finish_reason=length).",
            thrown.shortReasonEn
        )
        assertTrue(thrown.shortReasonAr.contains("openai/gpt-oss-20b"))
        assertTrue(thrown.shortReasonAr.contains("finish_reason=length"))
        assertFalse(thrown.shortReasonEn.contains(secretReasoningSentinel))
        assertFalse(thrown.shortReasonAr.contains(secretReasoningSentinel))
    }

    @Test
    fun parseTestConnectionResponse_emptyContentWithFinishReasonStop_returnsEmptyCompletionMessageWithModelId() {
        val body = """
            {
              "choices": [
                {
                  "finish_reason": "stop",
                  "message": {
                    "role": "assistant",
                    "content": null
                  }
                }
              ]
            }
        """.trimIndent()

        val thrown = try {
            groqProvider.parseTestConnectionResponse(
                rawJson = body,
                modelId = "openai/gpt-oss-120b",
                isArabic = false
            )
            null
        } catch (ex: AiProviderCallException) {
            ex
        }

        requireNotNull(thrown)
        assertEquals(AiFailureKind.CONTENT_OR_VALIDATION, thrown.kind)
        assertTrue(thrown.shortReasonEn.contains("empty completion message"))
        assertTrue(thrown.shortReasonEn.contains("openai/gpt-oss-120b"))
        assertTrue(thrown.shortReasonAr.contains("openai/gpt-oss-120b"))
    }

    @Test
    fun parseTestConnectionResponse_malformedJson_keepsExistingMalformedMessageWithModelId() {
        val thrown = try {
            groqProvider.parseTestConnectionResponse(
                rawJson = "not-valid-json{{{",
                modelId = "openai/gpt-oss-20b",
                isArabic = false
            )
            null
        } catch (ex: AiProviderCallException) {
            ex
        }

        requireNotNull(thrown)
        assertEquals(AiFailureKind.CONTENT_OR_VALIDATION, thrown.kind)
        assertTrue(thrown.shortReasonEn.contains("malformed provider JSON envelope"))
        assertTrue(thrown.shortReasonEn.contains("openai/gpt-oss-20b"))
    }

    @Test
    fun testConnection_sendsMaxTokens512WithoutReasoningEffort_andIncludesModelIdOnHttpFailure() = runBlocking {
        var capturedBodyText = ""
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                capturedBodyText = buf.readUtf8()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .body("""{"error":"rate limit"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val provider = OpenAiCompatibleAiProvider(AiProviderId.GROQ, client)
        val res = provider.testConnection(
            apiKey = "gsk_synthetic_dummy_key",
            modelId = "openai/gpt-oss-20b",
            isArabic = false
        )

        val payload = requireNotNull(mapAdapter.fromJson(capturedBodyText))
        assertEquals("openai/gpt-oss-20b", payload["model"])
        assertEquals(512.0, payload["max_tokens"] as Double, 0.0001)
        assertEquals(0.0, payload["temperature"] as Double, 0.0001)
        assertFalse(payload.containsKey("reasoning_effort"))
        assertFalse(payload.containsKey("response_format"))

        assertTrue(res.isFailure)
        val ex = res.exceptionOrNull() as? AiProviderCallException
        requireNotNull(ex)
        assertEquals(AiFailureKind.RATE_LIMIT_429, ex.kind)
        assertTrue(ex.shortReasonEn.contains("openai/gpt-oss-20b"))
    }
}
