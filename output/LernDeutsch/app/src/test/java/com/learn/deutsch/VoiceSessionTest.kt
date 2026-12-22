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
import com.learn.deutsch.features.conversation.AiConversationViewModel
import com.learn.deutsch.utils.speech.SpeechState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Talk with AI, Coach hands-free mode: one tap, then it listens all the time (also while answering) until stopped. */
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

    /** A second passes: enough for each step, far below the 30 s idle limit (advanceUntilIdle would reach it). */
    private fun TestScope.settle() {
        advanceTimeBy(1.seconds)
        runCurrent()
    }

    @Test
    fun micTurnsOffAfterThirtySecondsWithoutTalking() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech()
        val speaker = FakeSpeaker()
        val vm = AiConversationViewModel(AiAssistant(api, settings, AppModule.json()), speech, speaker, settings)
        vm.toggleVoiceSession()
        advanceTimeBy(20.seconds)

        // Talking and the answer restart the 30 s: after it is read, 29 s of silence still listen.
        speech.state.value = SpeechState()
        speech.listener!!.onFinal("Mir geht es gut")
        settle()
        advanceTimeBy(60.seconds) // reading a long answer aloud doesn't count
        speaker.state.value = speaker.state.value.copy(speakingId = null)
        advanceTimeBy(29.seconds)
        runCurrent()
        assertTrue(vm.state.value.voiceSession)

        advanceTimeBy(2.seconds)
        runCurrent()
        assertFalse("30 s without words", vm.state.value.voiceSession)
        assertNull(speech.state.value.listening)
    }

    @Test
    fun listensAnswersAloudAndListensAgainUntilStopped() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech()
        val speaker = FakeSpeaker()
        val vm = AiConversationViewModel(AiAssistant(api, settings, AppModule.json()), speech, speaker, settings)

        vm.toggleVoiceSession()
        settle()
        assertTrue(vm.state.value.voiceSession)
        assertEquals(1, speech.starts)

        // The user said a sentence: like the real recognizer, it stops listening, then delivers it.
        speech.state.value = SpeechState()
        speech.listener!!.onFinal("Mir geht es gut")
        settle()

        // It listens while the answer is written; once it is read aloud on the loudspeaker, the
        // microphone pauses instead of hearing it.
        assertEquals("Gut! Und dir?", speaker.spoken.last().first)
        assertEquals(2, speech.starts)
        assertNull(speech.state.value.listening)

        speaker.state.value = speaker.state.value.copy(speakingId = null) // finished reading
        settle()
        assertEquals("listening again by itself", 3, speech.starts)

        // Silence (stopped without words) keeps the conversation going.
        speech.state.value = SpeechState()
        settle()
        assertEquals(4, speech.starts)

        // Tapping the mic again ends it.
        vm.toggleVoiceSession()
        settle()
        assertFalse(vm.state.value.voiceSession)
        assertNull(speech.state.value.listening)
        assertEquals(4, speech.starts)
    }

    @Test
    fun withHeadphonesItListensWhileAnsweringAndCanBeInterrupted() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech().apply { headphones = true }
        val speaker = FakeSpeaker()
        val vm = AiConversationViewModel(AiAssistant(api, settings, AppModule.json()), speech, speaker, settings)
        vm.toggleVoiceSession()
        settle()

        speech.state.value = SpeechState()
        speech.listener!!.onFinal("Mir geht es gut")
        settle()
        assertNotNull(speaker.state.value.speakingId)
        assertEquals("listening while answering", 2, speech.starts)

        // The user talking meanwhile cuts the answer off and is sent.
        speech.state.value = SpeechState()
        speech.listener!!.onFinal("Ich habe eine Frage")
        settle()
        assertEquals("Ich habe eine Frage", vm.state.value.messages[2].text)
        assertEquals(3, speech.starts)
        vm.endVoiceSession()
    }

    @Test
    fun leavingTheScreenStopsTheConversation() = runTest(dispatcher) {
        val settings = SettingsRepository(FakeDataStore())
        val speech = FakeSpeech()
        val vm = AiConversationViewModel(AiAssistant(api, settings, AppModule.json()), speech, FakeSpeaker(), settings)
        vm.toggleVoiceSession()
        settle()

        vm.stopActiveVoice() // switching Conversation tabs (leaving the screen / app call endVoiceSession)
        settle()
        assertFalse(vm.state.value.voiceSession)
        assertNull(speech.state.value.listening)
        assertEquals(1, speech.starts)
    }
}
