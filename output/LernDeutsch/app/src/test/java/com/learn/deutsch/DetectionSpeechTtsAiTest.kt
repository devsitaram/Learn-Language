package com.learn.deutsch

import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import com.learn.deutsch.ai.AiException
import com.learn.deutsch.ai.parseAnswer
import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.utils.core.LanguageDetector
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.utils.speech.speechErrorMessage
import com.learn.deutsch.utils.tts.VoiceChoice
import com.learn.deutsch.utils.tts.resolveVoice
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LanguageDetectorTest {
    @Test
    fun detectsAllThree() {
        PHRASES.forEach { p ->
            assertEquals(ENGLISH, LanguageDetector.detect(p.getValue(ENGLISH)))
            assertEquals(GERMAN, LanguageDetector.detect(p.getValue(GERMAN)))
            assertEquals(NEPALI, LanguageDetector.detect(p.getValue(NEPALI)))
        }
    }

    @Test
    fun umlautsMeanGerman() = assertEquals(GERMAN, LanguageDetector.detect("Schön"))

    @Test
    fun emptyOrSymbolsIsUnknown() {
        assertNull(LanguageDetector.detect(""))
        assertNull(LanguageDetector.detect("123 !?"))
    }
}

class TtsFallbackTest {
    private fun availableOnly(vararg tags: String): (Locale) -> Int = { l ->
        if (l.toLanguageTag() in tags) TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_NOT_SUPPORTED
    }

    @Test
    fun nativeVoicePreferred() {
        assertEquals(VoiceChoice.Native(GERMAN.locale), resolveVoice(GERMAN, availableOnly("de-DE", "en-GB")))
    }

    @Test
    fun englishFallsBackToUsVoice() {
        assertEquals(VoiceChoice.Native(Locale.US), resolveVoice(ENGLISH, availableOnly("en-US")))
    }

    @Test
    fun nepaliFallsBackToHindiWithNote() {
        val v = resolveVoice(NEPALI, availableOnly("hi-IN"))
        assertTrue(v is VoiceChoice.Fallback)
        assertEquals("hi-IN", (v as VoiceChoice.Fallback).locale.toLanguageTag())
    }

    @Test
    fun missingVoiceIsReportedNotAssumed() {
        assertTrue(resolveVoice(NEPALI, availableOnly()) is VoiceChoice.Unavailable)
        assertTrue(resolveVoice(GERMAN, availableOnly("en-GB")) is VoiceChoice.Unavailable)
    }
}

class SpeechErrorTest {
    @Test
    fun unsupportedLanguageNamesTheLanguage() {
        // Error codes 12/13: the message must carry the language name as its argument.
        assertEquals(uiText(R.string.speech_error_language, uiText(NEPALI.nameRes)), speechErrorMessage(12, NEPALI))
        assertEquals(uiText(R.string.speech_error_language, uiText(GERMAN.nameRes)), speechErrorMessage(13, GERMAN))
    }

    @Test
    fun noMatchAsksToRetry() {
        assertEquals(uiText(R.string.speech_error_no_match), speechErrorMessage(SpeechRecognizer.ERROR_NO_MATCH, ENGLISH))
        assertEquals(uiText(R.string.speech_error_permission), speechErrorMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, ENGLISH))
    }
}

class AiParseTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun parsesFencedJson() {
        val a = parseAnswer(
            "Here you go:\n```json\n{\"original\":\"I am going to work\",\"translation\":\"Ich gehe zur Arbeit.\"," +
                "\"wordByWord\":[{\"word\":\"Ich\",\"meaning\":\"I\"}],\"extra\":1," +
                "\"articles\":[\"die Arbeit, die Arbeiten – work\"]}\n```",
            json,
        )
        assertEquals("Ich gehe zur Arbeit.", a.translation)
        assertEquals("Ich", a.wordByWord.single().word)
        assertEquals("die Arbeit, die Arbeiten – work", a.articles.single())
    }

    @Test
    fun appJsonSendsDefaultedRequestFields() {
        val body = AppModule.json().encodeToString(
            ChatRequest.serializer(), ChatRequest(model = "m", messages = listOf(ChatMessage("user", "hi"))),
        )
        assertTrue(body, body.contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(body, body.contains("\"temperature\""))
    }

    @Test(expected = AiException::class)
    fun rejectsNonJson() {
        parseAnswer("Sorry, I can't help.", json)
    }
}
