package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.AiException
import com.learn.deutsch.core.Language.GERMAN
import com.learn.deutsch.core.uiText
import com.learn.deutsch.data.DEFAULT_AI_BASE_URL
import com.learn.deutsch.data.DEFAULT_AI_MODEL
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.network.ChatChoice
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.endpointUrl
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.ProxyTranslateResponse
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class AiAssistantTest {
    /** Records the chat call and either answers with [reply] or throws [error]. */
    private class FakeChatApi(private val reply: String = "", private val error: Exception? = null) : LinguaApi {
        var url: String? = null
        var authHeader: String? = null
        var request: ChatRequest? = null
        override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse = error("unused")
        override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
        override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse {
            this.url = url
            this.authHeader = authHeader
            request = body
            error?.let { throw it }
            return ChatResponse(listOf(ChatChoice(ChatMessage("assistant", reply))))
        }
    }

    private fun assistant(api: LinguaApi) = AiAssistant(api, SettingsRepository(FakeDataStore()), AppModule.json())

    @Test
    fun worksOutOfTheBoxWithTheFreeDefault() = runTest {
        val api = FakeChatApi(reply = """{"translation":"Ich gehe zur Arbeit."}""")
        // Fresh install: nothing saved in Settings.
        val answer = assistant(api).ask("How do I say I am going to work in German?", GERMAN)
        assertEquals("Ich gehe zur Arbeit.", answer.translation)
        assertEquals("$DEFAULT_AI_BASE_URL/chat/completions", api.url)
        assertEquals(DEFAULT_AI_MODEL, api.request?.model)
    }

    @Test
    fun fullEndpointPastedAsBaseUrlIsNotDoubled() {
        val groq = "https://api.groq.com/openai/v1/chat/completions"
        assertEquals(groq, endpointUrl("https://api.groq.com/openai/v1", "chat/completions"))
        assertEquals(groq, endpointUrl(groq, "chat/completions"))
    }

    @Test
    fun freeLimitShowsAWaitMessage() = runTest {
        // Real Pollination response when the anonymous per-IP limit is hit.
        val limited = HttpException(Response.error<Any>(402, """{"error":{"code":"FREE_LIMIT"}}""".toResponseBody()))
        try {
            assistant(FakeChatApi(error = limited)).ask("hi", GERMAN)
            fail("expected AiException")
        } catch (e: AiException) {
            assertEquals(uiText(R.string.error_ai_rate_limit_seconds, 45), e.text)
            assertEquals(45, e.retryAfterSeconds)
        }
    }
}
