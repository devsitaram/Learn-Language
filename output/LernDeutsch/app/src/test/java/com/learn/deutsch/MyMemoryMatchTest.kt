package com.learn.deutsch

import com.learn.deutsch.core.Language.ENGLISH
import com.learn.deutsch.core.Language.GERMAN
import com.learn.deutsch.core.Language.NEPALI
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.ProxyTranslateResponse
import com.learn.deutsch.translation.MyMemoryProvider
import com.learn.deutsch.translation.bestMatch
import com.learn.deutsch.translation.fitsScript
import com.learn.deutsch.translation.repairMojibake
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyMemoryMatchTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun parse(s: String) = json.decodeFromString(MyMemoryResponse.serializer(), s)

    /** Trimmed real response (2026-11-28): top pick was a fuzzy hit for a different sentence. */
    private val fuzzyTopPick = """
        {"responseData":{"translatedText":"I also speak english.","match":0.93},"responseStatus":200,
         "matches":[
          {"segment":"Ich möchte gute Deutsch lernen.","translation":"I also speak english.","quality":"0"},
          {"segment":"Ich möchte besser Deutsch lernen","translation":"I would like to improve my German","quality":"74"},
          {"segment":"Ich möchte Deutsch lernen.","translation":"I would like to learn German.","quality":70,"created-by":"MT!"}
         ]}
    """.trimIndent()

    /** Real response (2026-11-30) for lowercase "hello" en→ne: only junk crowd entries, no MT. */
    private val lowercaseHelloJunk = """
        {"responseData":{"translatedText":"","match":1},"responseStatus":200,
         "matches":[
          {"segment":"hello","translation":"","quality":74,"created-by":"Public Web"},
          {"segment":"hello","translation":"c/नेपाली देखि नेवारी","quality":"100","created-by":"someone@example.com"},
          {"segment":"hello","translation":"eeddd","quality":"100","created-by":"MateCat"}
         ]}
    """.trimIndent()

    /** Real response (2026-11-30) for "Hello" en→ne. */
    private val capitalHello = """
        {"responseData":{"translatedText":"नमस्ते","match":1},"responseStatus":200,
         "matches":[
          {"segment":"Hello","translation":"नमस्ते","quality":74,"created-by":"Public Web"},
          {"segment":"Hello","translation":"नमस्कार","quality":74,"created-by":"MateCat"}
         ]}
    """.trimIndent()

    @Test
    fun prefersExactSegmentOverFuzzyTopPick() {
        assertEquals("I would like to learn German.", bestMatch("Ich möchte Deutsch lernen.", parse(fuzzyTopPick), ENGLISH))
    }

    @Test
    fun machineTranslationBeatsCrowdEntriesClaimingQuality100() {
        val r = parse(
            """{"matches":[
                {"segment":"Hello","translation":"c/नेपाली देखि नेवारी","quality":"100","created-by":"someone"},
                {"segment":"Hello","translation":"नमस्ते","quality":70,"created-by":"MT!"}]}""",
        )
        assertEquals("नमस्ते", bestMatch("Hello", r, NEPALI))
    }

    @Test
    fun wrongScriptAnswersAreRejected() {
        val r = parse("""{"matches":[{"segment":"Hello","translation":"eeddd","quality":"100"}]}""")
        assertNull(bestMatch("Hello", r, NEPALI))
        assertTrue(fitsScript("नमस्ते", NEPALI))
        assertFalse(fitsScript("Hallo", NEPALI))
        assertFalse(fitsScript("नमस्ते", GERMAN))
        assertTrue(fitsScript("123 !", ENGLISH))
    }

    /** The reported bug: "hello" showed "c/नेपाली देखि नेवारी"; the provider now asks for "Hello". */
    @Test
    fun lowercaseInputIsSentInSentenceCase() = runTest {
        val sent = mutableListOf<String>()
        val api = object : LinguaApi {
            override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse {
                sent += q
                return parse(if (q == "hello") lowercaseHelloJunk else capitalHello)
            }
            override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
            override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse = error("unused")
        }
        assertEquals("नमस्ते", MyMemoryProvider(api).translate("hello", ENGLISH, NEPALI))
        assertEquals(listOf("Hello"), sent)
    }

    /** Real MyMemory output (2026-11-30) for "Auf Wiedersehen" de→ne: Devanagari stored double-encoded. */
    @Test
    fun repairsDoubleEncodedDevanagari() {
        val garbled = "à¤\u0097à¥\u0081à¤¡ à¤¬à¤¾à¤\u0087"
        assertEquals("गुड बाइ", repairMojibake(garbled))
    }

    @Test
    fun leavesValidTextUntouched() {
        listOf("Guten Morgen", "Schön, grüßen Sie Müller", "सुप्रभात", "à la carte").forEach {
            assertEquals(it, repairMojibake(it))
        }
    }

    @Test
    fun noExactMatchReturnsNull() {
        assertNull(bestMatch("Etwas ganz anderes.", parse(fuzzyTopPick), ENGLISH))
    }
}
