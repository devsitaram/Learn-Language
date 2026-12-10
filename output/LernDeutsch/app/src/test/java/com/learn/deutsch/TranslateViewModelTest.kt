package com.learn.deutsch

import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.presentation.translate.TranslateViewModel.Companion.DEBOUNCE
import com.learn.deutsch.features.translation.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class TranslateViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var provider: FakeProvider
    private lateinit var dao: FakeHistoryDao
    private lateinit var speech: FakeSpeech
    private lateinit var vm: TranslateViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        provider = FakeProvider()
        dao = FakeHistoryDao()
        speech = FakeSpeech()
        val repo = TranslationRepository(mapOf(ProviderMode.MYMEMORY to provider), MutableStateFlow(AppSettings(offlineFallback = false)), retryDelay = 10.milliseconds)
        // These tests cover the full three-way translation, so Nepali is turned on (it is off by default).
        val settings = SettingsRepository(FakeDataStore()).apply { runBlocking { setNepaliEnabled(true) } }
        vm = TranslateViewModel(repo, dao, speech, FakeSpeaker(), settings)
        dispatcher.scheduler.advanceUntilIdle() // let the ViewModel read the settings
    }

    /** Default (Nepali off): only English and German are translated, nothing goes to Nepali. */
    @Test
    fun nepaliIsNotTranslatedUnlessTurnedOn() = runVm {
        val repo = TranslationRepository(mapOf(ProviderMode.MYMEMORY to provider), MutableStateFlow(AppSettings(offlineFallback = false)), retryDelay = 10.milliseconds)
        val default = TranslateViewModel(repo, dao, speech, FakeSpeaker(), SettingsRepository(FakeDataStore()))
        advanceUntilIdle()
        default.onTextChanged(GERMAN, "Ich möchte Deutsch lernen.")
        advanceUntilIdle()
        assertEquals(setOf(ENGLISH), provider.calls.map { it.third }.toSet())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun runVm(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    private fun texts() = vm.state.value.texts

    @Test
    fun allSixDirections() = runVm {
        for (phrase in PHRASES) for (source in Language.entries) {
            vm.onTextChanged(source, phrase.getValue(source))
            advanceUntilIdle()
            for (target in source.others) {
                assertEquals("$source → $target", phrase.getValue(target), texts().getValue(target))
            }
            assertEquals("source text preserved", phrase.getValue(source), texts().getValue(source))
        }
        val directions = provider.calls.map { it.second to it.third }.toSet()
        assertEquals(6, directions.size)
    }

    @Test
    fun neverTranslatesIntoItsOwnLanguage() = runVm {
        vm.onTextChanged(GERMAN, "Ich möchte Deutsch lernen.")
        advanceUntilIdle()
        assertTrue(provider.calls.none { it.second == it.third })
        assertEquals(setOf(ENGLISH, NEPALI), provider.calls.map { it.third }.toSet())
    }

    @Test
    fun debounceCollapsesRapidTyping() = runVm {
        "Good morning, how are you?".let { full ->
            for (i in 1..full.length) {
                vm.onTextChanged(ENGLISH, full.take(i))
                advanceTimeBy(50) // well under the debounce window
            }
        }
        assertTrue("no request before debounce elapses", provider.calls.isEmpty())
        assertEquals(setOf(GERMAN, NEPALI), vm.state.value.loading)
        advanceUntilIdle()
        assertEquals(2, provider.calls.size)
        assertTrue(provider.calls.all { it.first == "Good morning, how are you?" })
        assertEquals("Guten Morgen, wie geht es dir?", texts()[GERMAN])
    }

    @Test
    fun outdatedRequestIsCancelledAndNeverOverwrites() = runVm {
        provider.delayMs = 1_000
        vm.onTextChanged(ENGLISH, "I want to learn German.")
        advanceTimeBy(DEBOUNCE + 100.milliseconds) // request in flight
        vm.onTextChanged(ENGLISH, "I want to go to Germany.")
        advanceUntilIdle()
        assertEquals("Ich möchte nach Deutschland gehen.", texts()[GERMAN])
        assertEquals("म जर्मनी जान चाहन्छु।", texts()[NEPALI])
    }

    @Test
    fun noTranslationLoop() = runVm {
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        advanceTimeBy(10_000)
        advanceUntilIdle()
        // Exactly one request per target: filling German/Nepali did not trigger further translations.
        assertEquals(2, provider.calls.size)
        assertEquals(ENGLISH, vm.state.value.source)
    }

    @Test
    fun apiFailureShowsErrorAndKeepsSource() = runVm {
        repeat(10) { provider.failures += permanent() }
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        val s = vm.state.value
        assertNotNull(s.error)
        assertTrue(s.loading.isEmpty())
        assertEquals("Good morning, how are you?", s.texts[ENGLISH])
        assertTrue("failed translations are not saved", dao.rows.value.isEmpty())
    }

    @Test
    fun emptyInputClearsOthersWithoutApiCall() = runVm {
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        provider.calls.clear()
        vm.onTextChanged(ENGLISH, "   ")
        advanceUntilIdle()
        assertTrue(provider.calls.isEmpty())
        assertEquals("", texts()[GERMAN])
        assertEquals("", texts()[NEPALI])
        assertTrue(vm.state.value.loading.isEmpty())
    }

    @Test
    fun devanagariAndUmlautsRoundTripUnchanged() = runVm {
        val nepali = "म जर्मनी जान चाहन्छु।"
        vm.onTextChanged(NEPALI, nepali)
        advanceUntilIdle()
        assertEquals(nepali, provider.calls.first().first)
        assertEquals(nepali, texts()[NEPALI])
        assertEquals("Ich möchte nach Deutschland gehen.", texts()[GERMAN])
    }

    @Test
    fun historySavedOncePerSessionAndUpdated() = runVm {
        vm.onTextChanged(ENGLISH, "Good")
        advanceUntilIdle()
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        assertEquals(1, dao.rows.value.size)
        val row = dao.rows.value.single()
        assertEquals("Good morning, how are you?", row.original)
        assertEquals("Guten Morgen, wie geht es dir?", row.german)
        assertEquals(ENGLISH, row.sourceLang)

        vm.clear(ENGLISH)
        vm.onTextChanged(GERMAN, "Ich möchte Deutsch lernen.")
        advanceUntilIdle()
        assertEquals(2, dao.rows.value.size)
    }

    @Test
    fun sameTextTranslatedAgainIsNotSavedTwice() = runVm {
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        dao.toggleFavorite(dao.rows.value.single().id)
        vm.clear(ENGLISH)
        advanceUntilIdle()
        // A new session with the same sentence (e.g. the example chip tapped again).
        vm.onTextChanged(ENGLISH, "Good morning, how are you?")
        advanceUntilIdle()
        val row = dao.rows.value.single()
        assertTrue("the ★ is kept", row.favorite)
    }

    @Test
    fun loadFromHistoryFillsAllFieldsWithoutTranslating() = runVm {
        dao.insert(com.learn.deutsch.database.HistoryEntry(original = "x", sourceLang = GERMAN, english = "e", german = "x", nepali = "n", timestamp = 0))
        vm.load(dao.rows.value.single())
        advanceUntilIdle()
        assertEquals(mapOf(ENGLISH to "e", GERMAN to "x", NEPALI to "n"), texts())
        assertTrue(provider.calls.isEmpty())
    }

    @Test
    fun voiceInputFlowsIntoTranslation() = runVm {
        vm.toggleMic(GERMAN)
        assertEquals(GERMAN, speech.state.value.listening)
        speech.listener!!.onPartial("Ich möchte")
        assertEquals("Ich möchte", texts()[GERMAN])
        speech.listener!!.onFinal("Ich möchte Deutsch lernen.")
        advanceUntilIdle()
        assertEquals("I want to learn German.", texts()[ENGLISH])
        assertNull(vm.state.value.error)
    }
}
