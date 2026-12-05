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
import com.learn.deutsch.network.TopicMusic
import com.learn.deutsch.network.TopicPhotos
import com.learn.deutsch.presentation.conversation.StoryViewModel
import com.learn.deutsch.presentation.conversation.StoryViewModel.Companion.AUTO_TELL_MS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** AI Speech starts by itself: 2 s after typing stops, never for an empty topic, never twice. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val topics = mutableListOf<String>()
    private lateinit var vm: StoryViewModel
    private val speaker = FakeSpeaker()

    private val api = object : LinguaApi {
        override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse = error("unused")
        override suspend fun proxyTranslate(url: String, body: ProxyTranslateRequest): ProxyTranslateResponse = error("unused")
        override suspend fun chat(url: String, authHeader: String?, body: ChatRequest): ChatResponse {
            topics += body.messages.last().content.orEmpty()
            // No WIKI line, so no photo is fetched.
            return ChatResponse(listOf(ChatChoice(ChatMessage("assistant", "MOOD: calm\nTITLE: It is real!\n\nFacts."))))
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val json = AppModule.json()
        vm = StoryViewModel(
            AiAssistant(api, SettingsRepository(FakeDataStore()), json),
            TopicPhotos(OkHttpClient(), json),
            // No music search: it would run on Dispatchers.IO and could finish after the test,
            // on the reset Main dispatcher, failing a later test.
            object : TopicMusic(OkHttpClient(), json) { override suspend fun find(query: String) = null },
            FakeSpeech(),
            speaker,
            SettingsRepository(FakeDataStore()),
        )
        vm.setBackground(false) // no AudioTrack in unit tests
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun typedTopicIsExplainedTwoSecondsAfterTypingStops() = runTest(dispatcher) {
        vm.setTopic("Dan")
        advanceTimeBy(AUTO_TELL_MS - 500)
        vm.setTopic("Danphe") // still typing: the timer starts over
        advanceTimeBy(AUTO_TELL_MS - 1)
        assertEquals(emptyList<String>(), topics)
        advanceUntilIdle()
        assertEquals(listOf("Danphe"), topics)
        assertEquals("It is real!\n\nFacts.", vm.state.value.story)
    }

    @Test
    fun emptyTopicIsNeverSent() = runTest(dispatcher) {
        vm.setTopic("   ")
        advanceUntilIdle()
        vm.tell()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), topics)
    }

    @Test
    fun recentTopicsAreNewestFirstWithoutRepeatsAndAtMostFive() = runTest(dispatcher) {
        val repo = SettingsRepository(FakeDataStore())
        listOf("Danphe", "Momo", "Everest", "Ocean", "Space", "Rain").forEach { repo.addRecentTopic(it) }
        repo.addRecentTopic("momo") // again, other capitalization: moves to the top
        assertEquals(listOf("momo", "Rain", "Space", "Ocean", "Everest"), repo.recentTopics.first())
    }

    @Test
    fun tappedWordStopsThereAndPlayContinuesFromIt() = runTest(dispatcher) {
        vm.pickTopic("Danphe")
        advanceUntilIdle() // story "It is real!\n\nFacts." is being read
        assertEquals(StoryViewModel.SPEAK_ID, speaker.state.value.speakingId)

        vm.markWord(6) // "real!"
        assertEquals(null, speaker.state.value.speakingId)
        assertEquals(6, vm.state.value.marker)

        vm.continueFromMarker() // the ▶ next to the word
        advanceUntilIdle()
        assertEquals("real!\n\nFacts.", speaker.spoken.last().first)
        assertEquals(null, vm.state.value.marker)

        vm.markWord(13) // "Facts."
        vm.toggleSpeak() // the top ▶: from the top, not from the marked word
        advanceUntilIdle()
        assertEquals("It is real!\n\nFacts.", speaker.spoken.last().first)
    }

    @Test
    fun sameTopicIsNotFetchedAgain() = runTest(dispatcher) {
        vm.pickTopic("Nature")
        advanceUntilIdle()
        vm.setTopic("Nature")
        advanceUntilIdle()
        assertEquals(listOf("Nature"), topics)
    }
}
