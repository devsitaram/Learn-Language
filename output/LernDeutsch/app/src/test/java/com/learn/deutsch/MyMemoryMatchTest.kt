package com.learn.deutsch

import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.ProxyTranslateResponse
import com.learn.deutsch.features.translation.MyMemoryProvider
import com.learn.deutsch.features.translation.bestMatch
import com.learn.deutsch.features.translation.TranslationException
import com.learn.deutsch.features.translation.fitsScript
import com.learn.deutsch.features.translation.isEcho
import com.learn.deutsch.features.translation.repairMojibake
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

    /** Real response (2026-12-04) for "Ich bin müde" de→en: the top entry is the input copied back. */
    private val echoTired = """
        {"responseData":{"translatedText":"Ich bin müde","match":1},"responseStatus":200,
         "matches":[
          {"segment":"Ich bin müde","translation":"Ich bin müde","quality":0,"created-by":"Public_Corpora"},
          {"segment":"Ich bin müde. ","translation":"I'm tired. ","quality":74,"created-by":"MateCat"},
          {"segment":"Ich bin müde.","translation":"I am tired.","quality":74,"created-by":"MateCat"}
         ]}
    """.trimIndent()

    /** Real response (2026-12-04) for "I like coffee" en→de: nothing but the input copied back. */
    private val echoCoffee = """
        {"responseData":{"translatedText":"I like Coffee","match":0.97},"responseStatus":200,
         "matches":[
          {"segment":"I like Coffee","translation":"I like Coffee","quality":0,"created-by":"Public_Corpora"},
          {"segment":"I like coffee hot. ","translation":"Ich trinke meinen Kaffee gerne heiß. ","quality":0,"created-by":"MateCat"}
         ]}
    """.trimIndent()

    /** The reported bug: German typed in the German field showed up unchanged in the English field. */
    @Test
    fun inputCopiedBackIsNotATranslation() {
        // The copy is skipped; "Ich bin müde." (with a full stop) still answers "Ich bin müde".
        assertTrue(bestMatch("Ich bin müde", parse(echoTired), ENGLISH) in listOf("I'm tired.", "I am tired."))
        assertNull(bestMatch("I like coffee", parse(echoCoffee), GERMAN))
        // A single word may legitimately stay the same.
        assertFalse(isEcho("Hotel", "Hotel"))
        assertTrue(isEcho("Ich bin müde", "ich bin müde."))
    }

    @Test
    fun onlyCopiedBackMeansNoTranslation() = runTest {
        val api = object : LinguaApi {
            override suspend fun myMemory(q: String, langPair: String) = parse(echoCoffee)
            override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
            override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse = error("unused")
        }
        // Thrown (not "I like coffee" shown as German), so TranslationRepository tries ML Kit, then the AI.
        val result = runCatching { MyMemoryProvider(api).translate("I like coffee", ENGLISH, GERMAN) }
        assertTrue(result.exceptionOrNull() is TranslationException)
    }

    @Test
    fun noExactMatchReturnsNull() {
        assertNull(bestMatch("Etwas ganz anderes.", parse(fuzzyTopPick), ENGLISH))
    }
}
