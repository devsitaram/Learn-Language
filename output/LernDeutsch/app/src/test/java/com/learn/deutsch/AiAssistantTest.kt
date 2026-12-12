package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.parseStory
import com.learn.deutsch.ai.partialJsonString
import com.learn.deutsch.utils.core.Language.GERMAN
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
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import com.learn.deutsch.utils.CommonUrl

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

    /** The reported case: "Mond (Moon) ist …" in the AI Speech headline. */
    @Test
    fun aiSpeechTitleHasNoBrackets() {
        val story = parseStory("MOOD: space\nWIKI: Moon\nTITLE: Mond (Moon) ist unser treuer Begleiter am Nachthimmel!\n\nDer Mond …")
        assertEquals("Mond ist unser treuer Begleiter am Nachthimmel!", story.title)
        assertEquals("Danphe ist Nepals Nationalvogel!", parseStory("TITLE: Danphe (डाँफे) ist Nepals Nationalvogel!\n\nText").title)
        assertEquals("Der Mond (Moon) leuchtet.", parseStory("TITLE: Mond!\n\nDer Mond (Moon) leuchtet.").text) // body unchanged
    }

    @Test
    fun aiSpeechHasOneBlankLineBetweenParagraphs() {
        assertEquals("Eins.\n\nZwei.", parseStory("TITLE: T!\n\nEins.  \n \n\n\n  Zwei.\n\n").text)
    }

    @Test
    fun aiSpeechUsesLinguaAiPromptAndKeepsItsHeaders() = runTest {
        val api = FakeChatApi(reply = "MOOD: space\nWIKI: Mount Everest\nTITLE: Mount Everest is the highest mountain!\n\nIt is 8,849 metres high.")
        val story = assistant(api).story("Mount Everest", GERMAN)
        assertEquals("Mount Everest", story.wikiTitle)
        assertEquals("It is 8,849 metres high.", story.text)
        val system = api.request!!.messages.first().content.orEmpty()
        assertTrue(system.contains("LinguaAI") && system.contains("AI SPEECH SCREEN"))
        // The AI Assistant keeps its tutor prompt.
        assistant(api).runCatching { ask("Hi", GERMAN) }
        assertTrue(api.request!!.messages.first().content.orEmpty().contains("German language tutor"))
    }

    /** The on-device model streams JSON; the chat shows the reply while it is being written. */
    @Test
    fun replyIsReadFromHalfWrittenJson() {
        assertEquals(null, partialJsonString("""{"rep""", "reply"))
        assertEquals("Hallo! Wie" to false, partialJsonString("""{"reply": "Hallo! Wie""", "reply"))
        assertEquals("Er sagt \"Hi\"" to true, partialJsonString("""{"reply":"Er sagt \"Hi\"","translation":"""", "reply"))
        assertEquals("Grüß" to false, partialJsonString("""{"reply":"Grüß\""", "reply").let { it!!.first.take(4) to false })
        assertEquals("Ab" to false, partialJsonString("""{"reply":"Ab\""", "reply")) // escape cut off: wait
    }

    @Test
    fun fullEndpointPastedAsBaseUrlIsNotDoubled() {
        val groq = "https://api.groq.com/openai/v1/chat/completions"
        assertEquals(groq, endpointUrl("https://api.groq.com/openai/v1", "chat/completions"))
        assertEquals(groq, endpointUrl(groq, "chat/completions"))
    }

    @Test
    fun jsonModeFailureIsRetriedWithoutJsonMode() = runTest {
        // Grow: HTTP 400 "json_validate_failed" when the model's JSON-mode output is invalid.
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
    fun failingConfiguredAiFallsBackToTheFreeAi() = runTest {
        // Groq at its rate limit (HTTP 429), OpenRouter (when it has a key) access denied (403):
        // the free Pollinations AI answers instead, last of the online ones.
        val urls = mutableListOf<String>()
        val api = object : LinguaApi {
            override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse = error("unused")
            override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
            override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse {
                urls += url
                if (url.startsWith(CommonUrl.GROQ_AI_BASE)) throw HttpException(Response.error<Any>(429, "{}".toResponseBody()))
                if (url.startsWith(CommonUrl.OPENROUTER_AI_BASE)) throw HttpException(Response.error<Any>(403, "{}".toResponseBody()))
                return ChatResponse(listOf(ChatChoice(ChatMessage("assistant", """{"reply":"Hallo!"}"""))))
            }
        }
        val settings = SettingsRepository(FakeDataStore()).apply { setAiBaseUrl(CommonUrl.GROQ_AI_BASE) }
        val reply = AiAssistant(api, settings, AppModule.json()).converse(emptyList(), GERMAN, "Hi")
        assertEquals("Hallo!", reply.reply)
        assertTrue(urls.first().startsWith(CommonUrl.GROQ_AI_BASE))
        assertTrue(urls.last().startsWith(CommonUrl.POLLINATIONS_AI_BASE))
        // OpenRouter, when it is in the chain (key in local.properties), comes between the two.
        assertTrue(urls.drop(1).dropLast(1).all { it.startsWith(CommonUrl.OPENROUTER_AI_BASE) })
    }

    @Test
    fun coachTurnUsesCoachPromptAndParsesScores() = runTest {
        val api = FakeChatApi(
            reply = """{"reply":"Super!","better":"Ich gehe zur Arbeit.","pronunciation":["Arbeit: AR-bite"],"fluency":72,"pronunciationScore":85,"suggestions":["Um acht Uhr."]}"""
        )
        val reply = assistant(api).converse(emptyList(), GERMAN, "Ich gehe zu Arbeit", coach = true, level = "B1", topic = "travel")
        assertEquals("Ich gehe zur Arbeit.", reply.better)
        assertEquals(listOf("Arbeit: AR-bite"), reply.pronunciation)
        assertEquals(72, reply.fluency)
        assertEquals(85, reply.pronunciationScore)
        assertEquals(listOf("Um acht Uhr."), reply.suggestions)
        val system = api.request!!.messages.first().content.orEmpty()
        assertTrue("CEFR level B1" in system && "Topic: travel" in system && "Never invent corrections" in system)
    }

    @Test
    fun wordInfoParsesArticleAndPlural() = runTest {
        val api = FakeChatApi(reply = """Sure: {"meaning":"work","article":"die","plural":"Arbeiten"}""")
        val info = assistant(api).wordInfo("Arbeit", GERMAN)
        assertEquals("work", info.meaning)
        assertEquals("die", info.article)
        assertEquals("Arbeiten", info.plural)
    }

    @Test
    fun streamedReplyIsPassedOnWhileTheRestIsStillWritten() = runTest {
        // Server-sent events, as OpenAI-compatible servers send them with "stream": true.
        val pieces = listOf("""{"reply":"Hal""", """lo!","translation""", """":"Hi!"}""")
        val sse = pieces.joinToString("") { piece ->
            val event = buildJsonObject {
                putJsonArray("choices") { addJsonObject { putJsonObject("delta") { put("content", piece) } } }
            }
            "data: $event\n\n"
        } + "data: [DONE]\n\n"
        var sent: String? = null
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            sent = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            okhttp3.Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(sse.toResponseBody("text/event-stream".toMediaType())).build()
        }.build()
        val seen = mutableListOf<Pair<String, Boolean>>()
        val reply = AiAssistant(FakeChatApi(), SettingsRepository(FakeDataStore()), AppModule.json(), http = http)
            .converse(emptyList(), GERMAN, "Hi", coach = true) { text, complete -> seen += text to complete }
        assertEquals("Hallo!", reply.reply)
        assertEquals("Hi!", reply.translation)
        assertEquals("Hallo!" to true, seen.last()) // complete before the translation was written
        assertTrue(sent!!.contains("\"stream\":true"))
    }
}
