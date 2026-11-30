package com.learn.deutsch

import com.learn.deutsch.core.Language.ENGLISH
import com.learn.deutsch.core.Language.GERMAN
import com.learn.deutsch.core.Language.NEPALI
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.presentation.conversation.ConversationViewModel
import com.learn.deutsch.presentation.conversation.Person
import com.learn.deutsch.translation.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val provider = FakeProvider()
    private val speech = FakeSpeech()
    private val speaker = FakeSpeaker()
    private lateinit var vm: ConversationViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val repo = TranslationRepository(mapOf(ProviderMode.MYMEMORY to provider), MutableStateFlow(AppSettings(offlineFallback = false)))
        vm = ConversationViewModel(repo, speech, speaker, SettingsRepository(FakeDataStore()))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun spokenMessageIsTranslatedAndSpokenInPartnerLanguage() = runTest(dispatcher) {
        vm.toggleListening(Person.A)
        assertEquals(ENGLISH, speech.state.value.listening)
        speech.listener!!.onFinal("I want to learn German.")
        advanceUntilIdle()
        val m = vm.state.value.messages.single()
        assertEquals("Ich möchte Deutsch lernen.", m.translated)
        assertEquals(GERMAN, speaker.spoken.single().second)

        vm.send(Person.B, "Ich möchte nach Deutschland gehen.")
        advanceUntilIdle()
        assertEquals("I want to go to Germany.", vm.state.value.messages.last().translated)
        assertEquals(ENGLISH, speaker.spoken.last().second)
    }

    @Test
    fun pickingSameLanguageSwapsPartners() {
        vm.setLanguage(Person.A, GERMAN)
        assertEquals(GERMAN, vm.state.value.languageA)
        assertEquals(ENGLISH, vm.state.value.languageB)
        vm.setLanguage(Person.B, NEPALI)
        assertEquals(NEPALI, vm.state.value.languageB)
    }

    @Test
    fun failureIsShownOnMessageAndNothingSpoken() = runTest(dispatcher) {
        repeat(3) { provider.failures += permanent() }
        vm.send(Person.A, "hello")
        advanceUntilIdle()
        assertNotNull(vm.state.value.messages.single().error)
        assertTrue(speaker.spoken.isEmpty())
    }

    @Test
    fun clearRemovesHistoryAndBlankIsIgnored() = runTest(dispatcher) {
        vm.send(Person.A, "  ")
        assertTrue(vm.state.value.messages.isEmpty())
        vm.send(Person.A, "hi"); advanceUntilIdle()
        vm.clear()
        assertTrue(vm.state.value.messages.isEmpty())
    }
}
