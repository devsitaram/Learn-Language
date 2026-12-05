package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.ProxyTranslateResponse
import com.learn.deutsch.presentation.conversation.AiConversationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Voice input waits 1 s of silence at Very fast, 1.5 s at Fast, 2 s at Normal and Slow. */
@OptIn(ExperimentalCoroutinesApi::class)
class SilenceWaitTest {
    private val dispatcher = StandardTestDispatcher()

    private val unusedApi = object : LinguaApi {
        override suspend fun myMemory(q: String, langPair: String): MyMemoryResponse =
            error("unused")

        override suspend fun proxyTranslate(
            url: String,
            body: ProxyTranslateRequest
        ): ProxyTranslateResponse = error("unused")

        override suspend fun chat(
            url: String,
            authHeader: String?,
            body: ChatRequest
        ): ChatResponse = error("unused")
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun waitFollowsListeningSpeed() = runTest(dispatcher) {
        for ((rate, expected) in listOf(
            SpeechRate.VERY_FAST to 1_200L,
            SpeechRate.FAST to 1_500L,
            SpeechRate.NORMAL to 2_000L,
            SpeechRate.SLOW to 2_000L,
            SpeechRate.VERY_SLOW to 2_000L
        )) {
            val settings = SettingsRepository(FakeDataStore()).apply { setSpeechRate(rate) }
            val speech = FakeSpeech()
            val vm = AiConversationViewModel(
                AiAssistant(unusedApi, settings, AppModule.json()),
                speech,
                FakeSpeaker(),
                settings
            )
            vm.toggleListening()
            advanceUntilIdle()
            assertEquals("$rate", expected, speech.lastSilenceMs)
        }
    }
}
