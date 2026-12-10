package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.network.ChatChoice
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.ProxyTranslateResponse
import com.learn.deutsch.features.conversation.CoachViewModel
import com.learn.deutsch.utils.speech.SpeechState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Coach hands-free mode: one tap, then listen → answer aloud → listen again, until stopped. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceSessionTest {
    private val dispatcher = StandardTestDispatcher()

    private val api = object : LinguaApi {
        override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse = error("unused")
        override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
        override suspend fun chat(url: String, authHeader: String?, body: ChatRequest) =
            ChatResponse(listOf(ChatChoice(ChatMessage("assistant", """{"reply":"Gut! Und dir?"}"""))))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun listensAnswersAloudAndListensAgainUntilStopped() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech()
        val speaker = FakeSpeaker()
        val vm = CoachViewModel(AiAssistant(api, settings, AppModule.json()), speech, speaker, settings)

        vm.toggleVoiceSession()
        advanceUntilIdle()
        assertTrue(vm.state.value.voiceSession)
        assertEquals(1, speech.starts)

        // The user said a sentence: like the real recognizer, it stops listening, then delivers it.
        speech.state.value = SpeechState()
        speech.listener!!.onFinal("Mir geht es gut")
        advanceUntilIdle()

        // The answer is read aloud, and the microphone waits instead of hearing it.
        assertEquals("Gut! Und dir?", speaker.spoken.last().first)
        assertEquals(1, speech.starts)

        speaker.state.value = speaker.state.value.copy(speakingId = null) // finished reading
        advanceUntilIdle()
        assertEquals("listening again by itself", 2, speech.starts)

        // Silence (stopped without words) keeps the conversation going.
        speech.state.value = SpeechState()
        advanceUntilIdle()
        assertEquals(3, speech.starts)

        // Tapping the mic again ends it.
        vm.toggleVoiceSession()
        advanceUntilIdle()
        assertFalse(vm.state.value.voiceSession)
        assertNull(speech.state.value.listening)
        assertEquals(3, speech.starts)
    }

    @Test
    fun leavingTheScreenStopsTheConversation() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech()
        val vm = CoachViewModel(AiAssistant(api, settings, AppModule.json()), speech, FakeSpeaker(), settings)
        vm.toggleVoiceSession()
        advanceUntilIdle()

        vm.stopActiveVoice() // switching Conversation tabs (leaving the screen / app call endVoiceSession)
        advanceUntilIdle()
        assertFalse(vm.state.value.voiceSession)
        assertNull(speech.state.value.listening)
        assertEquals(1, speech.starts)
    }
}
