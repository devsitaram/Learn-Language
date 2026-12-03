package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.core.Language.GERMAN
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
import org.junit.Assert.assertTrue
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
    fun jsonModeFailureIsRetriedWithoutJsonMode() = runTest {
        // Groq: HTTP 400 "json_validate_failed" when the model's JSON-mode output is invalid.
        val requests = mutableListOf<ChatRequest>()
        val api = object : LinguaApi {
            override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse = error("unused")
            override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
            override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse {
                requests += body
                if (body.responseFormat != null) {
                    throw HttpException(Response.error<Any>(400, """{"error":{"code":"json_validate_failed"}}""".toResponseBody()))
                }
                return ChatResponse(listOf(ChatChoice(ChatMessage("assistant", """{"reply":"Hallo!"}"""))))
            }
        }
        val reply = assistant(api).converse(emptyList(), GERMAN, "Hi")
        assertEquals("Hallo!", reply.reply)
        assertEquals(2, requests.size)
    }

    @Test
    fun coachTurnUsesCoachPromptAndParsesScores() = runTest {
        val api = FakeChatApi(
            reply = """{"reply":"Super!","better":"Ich gehe zur Arbeit.","pronunciation":["Arbeit: AR-bite"],"fluency":72,"pronunciationScore":85}"""
        )
        val reply = assistant(api).converse(emptyList(), GERMAN, "Ich gehe zu Arbeit", coach = true)
        assertEquals("Ich gehe zur Arbeit.", reply.better)
        assertEquals(listOf("Arbeit: AR-bite"), reply.pronunciation)
        assertEquals(72, reply.fluency)
        assertEquals(85, reply.pronunciationScore)
        assertTrue(api.request!!.messages.first().content.orEmpty().contains("speaking coach"))
    }

    @Test
    fun wordInfoParsesArticleAndPlural() = runTest {
        val api = FakeChatApi(reply = """Sure: {"meaning":"work","article":"die","plural":"Arbeiten"}""")
        val info = assistant(api).wordInfo("Arbeit", GERMAN)
        assertEquals("work", info.meaning)
        assertEquals("die", info.article)
        assertEquals("Arbeiten", info.plural)
    }
}
