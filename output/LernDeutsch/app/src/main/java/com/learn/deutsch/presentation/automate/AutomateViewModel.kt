package com.learn.deutsch.presentation.automate

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.VocabCard
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.TopicPhotos
import com.learn.deutsch.speech.SpeechInput
import com.learn.deutsch.speech.SpeechListener
import com.learn.deutsch.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The steps of one word, in order; [status] is the line shown with the animated dots. */
enum class Phase(@StringRes val status: Int?) {
    IDLE(null),
    LOADING(R.string.automate_status_loading),
    SHOW(null),
    SPEAK(R.string.automate_status_speaking),
    LISTEN(R.string.automate_status_listening),
    CHECK(R.string.automate_status_checking),
    REPEAT(R.string.automate_status_repeat),
    RESULT(null),
    /** 2 s before the next word, with "Show in English" to stop and read it all in English. */
    WAIT(R.string.automate_status_next),
    DONE(null),
}

data class AutomateUiState(
    val learn: Language = Language.GERMAN,
    val level: String = "A1",
    val minutes: Int = 5,
    val phase: Phase = Phase.IDLE,
    val paused: Boolean = false,
    val elapsedMs: Long = 0,
    val wordNumber: Int = 0,
    val card: VocabCard? = null,
    /** Shown only when one was found; never an empty box. */
    val photo: ImageBitmap? = null,
    /** A photo is expected but still downloading: a shimmer shows where it will be. */
    val photoLoading: Boolean = false,
    /** False without microphone permission: the answer is typed instead (and gets more time). */
    val micAllowed: Boolean = true,
    val heard: String = "",
    /** Estimated match 0–100 for the current word, once checked. */
    val score: Int? = null,
    val scores: List<Int> = emptyList(),
    val error: UiText? = null,
    /** "Show in English" is ticked: the session waits (clock too) until "Next word". */
    val english: Boolean = false,
) {
    val running: Boolean get() = phase != Phase.IDLE && phase != Phase.DONE
    val totalMs: Long get() = minutes * 60_000L
    /** "Word 5 of 15": the session length over one word's usual time, never below the words shown. */
    val plannedWords: Int get() = maxOf(wordNumber, (totalMs / WORD_MS).toInt())
}

/** One word takes about this long: 1 + 3 + 3 + check + repeats + 5 + 2 s, plus a moment for the AI. */
private const val WORD_MS = 22_000L

/** Topics handed to the AI in turn, so the words don't all come from one area. */
private val TOPICS = listOf(
    // 1. Everyday life
    "daily life", "morning routine", "evening routine", "personal habits",
    "daily activities", "common expressions", "greetings",

    // 2. Food and drinks
    "food", "fruits", "vegetables", "drinks", "meat", "seafood",
    "spices", "desserts", "bakery", "cooking",

    // 3. Home and living
    "home", "rooms", "furniture", "household appliances",
    "kitchen", "bathroom", "garden", "cleaning",

    // 4. People and relationships
    "family", "friends", "relationships", "personality",
    "emotions", "feelings", "human characteristics",

    // 5. Human body and health
    "body parts", "internal organs", "human body systems",
    "health", "illnesses", "medical terms", "fitness",
    "hygiene", "nutrition",

    // 6. Nature and environment
    "nature", "animals", "wild animals", "domestic animals",
    "birds", "insects", "marine animals", "plants", "flowers",
    "trees", "forests", "mountains", "rivers", "lakes",
    "oceans", "weather", "seasons", "environment",
    "climate", "natural disasters",

    // 7. Geography and Earth
    "countries", "continents", "cities", "villages",
    "geography", "landforms", "deserts", "islands",
    "volcanoes", "earth science",

    // 8. Education and learning
    "school", "classroom", "university", "education",
    "subjects", "mathematics", "science", "languages",
    "books", "stationery", "examinations",

    // 9. Work and professions
    "jobs", "professions", "office", "business",
    "workplace", "technology careers", "communication",
    "meetings", "interviews",

    // 10. Travel and transportation
    "travel", "transport", "vehicles", "road travel",
    "air travel", "railway", "public transport",
    "hotel", "airport", "tourism", "directions",

    // 11. Shopping and money
    "shopping", "clothes shopping", "supermarket",
    "money", "banking", "prices", "payments",
    "business transactions",

    // 12. Clothing and appearance
    "clothes", "footwear", "accessories", "fashion",
    "colours", "patterns", "materials", "appearance",

    // 13. Sports and fitness
    "sport", "football", "cricket", "basketball",
    "tennis", "swimming", "athletics", "exercise",
    "outdoor activities",

    // 14. Entertainment and hobbies
    "hobbies", "music", "movies", "television",
    "gaming", "photography", "art", "dance",
    "reading", "instruments",

    // 15. Science and technology
    "technology", "computers", "mobile phones",
    "internet", "software", "programming",
    "artificial intelligence", "robotics",
    "physics", "chemistry", "biology", "astronomy",

    // 16. Time and measurements
    "time", "days", "months", "years", "calendar",
    "numbers", "measurements", "units", "shapes",
    "mathematical terms",

    // 17. Society and culture
    "culture", "traditions", "festivals", "religion",
    "history", "government", "society", "community",
    "languages", "nationalities",

    // 18. Buildings and public places
    "buildings", "hospitals", "restaurants", "markets",
    "libraries", "parks", "museums", "public services",

    // 19. Communication and language
    "communication", "conversation", "questions",
    "answers", "verbs", "adjectives", "adverbs",
    "prepositions", "conjunctions", "idioms",

    // 20. Advanced and abstract vocabulary
    "abstract concepts", "problem solving", "opinions",
    "decision making", "success", "failure",
    "responsibility", "knowledge", "freedom",
    "society and ethics"
)

/**
 * The Automate session: New word (1 s) → the app says it (3 s) → the user says it (3 s, mic opens
 * by itself) → estimated match → the app says it twice (3 s) → results (5 s) → next word, until
 * the session time is over or the user stops. Pause keeps the step and the clock; Resume starts
 * that step again. The next word is fetched in the background while the current one is practised.
 */
@HiltViewModel
class AutomateViewModel @Inject constructor(
    @ApplicationContext private val context: Context, // app context: titles in the learning language
    private val assistant: AiAssistant,
    private val photos: TopicPhotos,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AutomateUiState())
    val state: StateFlow<AutomateUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state

    private var cycle: Job? = null
    private var clock: Job? = null
    /** The next word, already being fetched: one AI request at a time, never two words at once. */
    private var upcoming: Deferred<VocabCard>? = null
    /** Words of this session, newest last, so the AI doesn't repeat them. */
    private val recent = ArrayDeque<String>()
    /** Photos by Wikipedia title (null = none found), for words that come up again in later sessions. */
    private val photoCache = object : LinkedHashMap<String, Deferred<ImageBitmap?>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<ImageBitmap?>>?) = size > 30
    }
    /** Completed by the spoken or typed answer while the microphone step runs. */
    private var answer: CompletableDeferred<String>? = null

    fun setLearn(l: Language) = _state.update { if (it.running) it else it.copy(learn = l) }
    fun setLevel(level: String) = _state.update { if (it.running) it else it.copy(level = level) }
    fun setMinutes(m: Int) = _state.update { if (it.running) it else it.copy(minutes = m) }
    fun setMicAllowed(allowed: Boolean) = _state.update { it.copy(micAllowed = allowed) }

    fun start(micAllowed: Boolean) {
        if (_state.value.running) return
        recent.clear()
        upcoming?.cancel()
        upcoming = null
        _state.update {
            it.copy(
                phase = Phase.LOADING, paused = false, elapsedMs = 0, wordNumber = 0, card = null, photo = null,
                heard = "", score = null, scores = emptyList(), error = null, micAllowed = micAllowed, english = false,
            )
        }
        work()
    }

    fun pause() {
        val s = _state.value
        if (!s.running || s.paused) return
        halt()
        _state.update { it.copy(paused = true) }
    }

    fun resume() {
        val s = _state.value
        if (!s.running || !s.paused) return
        // Paused while reading in English: Resume means the next word, as "Next word" would.
        _state.update { it.copy(paused = false, english = false, phase = if (it.english) Phase.LOADING else it.phase) }
        work()
    }

    /**
     * "Show in English" (offered with the results and in the 2 s before the next word): ticked, the
     * session stops right here (steps and clock) and shows everything in English; unticked, it goes
     * on with the next word, like "Next word".
     */
    fun setEnglish(on: Boolean) {
        val s = _state.value
        if (!s.running || s.paused) return
        if (!on) return next()
        if (s.phase != Phase.RESULT && s.phase != Phase.WAIT) return
        halt()
        _state.update { it.copy(english = true) }
    }

    /** "Next word" under the English text: on with a new random word. */
    fun next() {
        if (!_state.value.english) return
        _state.update { it.copy(english = false, phase = Phase.LOADING) }
        work()
    }

    fun stop() {
        if (!_state.value.running) return
        halt()
        upcoming?.cancel()
        upcoming = null
        _state.update { it.copy(phase = if (it.wordNumber > 0) Phase.DONE else Phase.IDLE, paused = false, english = false) }
    }

    /** Typed answer (no microphone, or instead of speaking): counts like a spoken one. */
    fun submitTyped(text: String) {
        if (text.isBlank()) return
        answer?.complete(text.trim())
    }

    /** Says the word once more (not while the microphone listens, it would hear the app). */
    fun replay() {
        val s = _state.value
        val word = s.card?.word ?: return
        if (s.phase == Phase.LISTEN) return
        viewModelScope.launch { speaker.speak(word, s.learn, settings.settings.first().speechRate.rate, SPEAK_ID) }
    }

    /**
     * Repeat: the same word again from the user's turn; the score and results already shown are
     * hidden at once, and the session goes on from there as usual.
     */
    fun retryMic() {
        val s = _state.value
        if (!s.running || s.paused || s.english || s.card == null || s.phase == Phase.LOADING) return
        cycle?.cancel()
        answer = null
        if (speech.state.value.listening != null) speech.stop()
        speaker.stop()
        _state.update {
            it.copy(
                phase = Phase.LISTEN, heard = "", score = null,
                scores = if (it.score != null) it.scores.dropLast(1) else it.scores,
            )
        }
        cycle = viewModelScope.launch { run(Phase.LISTEN) }
    }

    /** Starts the clock and the steps from the current one. */
    private fun work() {
        clock = viewModelScope.launch {
            var last = System.nanoTime()
            while (true) {
                delay(200.milliseconds)
                val now = System.nanoTime()
                val elapsed = _state.value.elapsedMs + (now - last) / 1_000_000
                last = now
                _state.update { it.copy(elapsedMs = elapsed.coerceAtMost(it.totalMs)) }
                if (elapsed >= _state.value.totalMs) {
                    _state.update { it.copy(phase = Phase.DONE, paused = false) }
                    upcoming?.cancel()
                    upcoming = null
                    halt() // also cancels this coroutine
                }
            }
        }
        cycle = viewModelScope.launch { run(_state.value.phase) }
    }

    /** Stops the steps, the clock, the microphone and the voice. */
    private fun halt() {
        cycle?.cancel()
        answer = null
        if (speech.state.value.listening != null) speech.stop()
        speaker.stop()
        clock?.cancel()
    }

    private suspend fun run(from: Phase) {
        var phase = from
        while (true) {
            _state.update { it.copy(phase = phase) }
            val word = _state.value.card?.word.orEmpty()
            phase = when (phase) {
                Phase.LOADING -> { loadWord(); Phase.SHOW }
                Phase.SHOW -> { delay(1.seconds); Phase.SPEAK }
                Phase.SPEAK -> { lasting(3.seconds) { say(word) }; Phase.LISTEN }
                Phase.LISTEN -> if (listen()) Phase.CHECK else Phase.REPEAT // no answer: nothing to check
                Phase.CHECK -> { delay(700.milliseconds); Phase.REPEAT } // the score is ready; a beat to read it
                // Twice, 1 s apart, at the listening speed chosen in Settings (as every say()). No fixed
                // length: a short word is over quickly, a long one gets the time it needs.
                Phase.REPEAT -> { say(word); delay(1.seconds); say(word); Phase.RESULT }
                Phase.RESULT -> { readResults(); delay(1.seconds); Phase.WAIT }
                Phase.WAIT -> { delay(2.seconds); Phase.LOADING }
                Phase.IDLE, Phase.DONE -> return
            }
        }
    }

    private suspend fun loadWord() {
        while (true) {
            try {
                val card = (upcoming ?: fetchNewWord()).await()
                upcoming = null
                recent.addLast(card.word.lowercase())
                while (recent.size > 40) recent.removeFirst()
                _state.update {
                    it.copy(card = card, photo = null, heard = "", score = null, error = null, wordNumber = it.wordNumber + 1)
                }
                loadPhoto(card)
                fetchNewWord() // the next word, ready by the time this one is done
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No internet or a bad AI reply: say so, then try again (the screen never freezes).
                upcoming = null
                _state.update { it.copy(error = e.toUiText(R.string.error_ai_failed)) }
                delay(3.seconds)
            }
        }
    }

    /** Asks the AI for a new word (once more if it repeats one), kept in [upcoming]. */
    private fun fetchNewWord(): Deferred<VocabCard> = viewModelScope.async {
        val s = _state.value
        var card = assistant.vocabCard(s.learn, s.level, TOPICS.random(), recent.takeLast(30))
        if (card.word.isBlank() || card.word.lowercase() in recent) {
            card = assistant.vocabCard(s.learn, s.level, TOPICS.random(), recent.takeLast(30) + card.word)
        }
        if (card.word.isBlank()) error("empty word")
        photoFor(card.wiki) // its photo downloads now, while the current word is practised
        card
    }.also { upcoming = it }

    /** The photo for a Wikipedia [title] (null: none found), downloaded once and remembered. */
    private fun photoFor(title: String): Deferred<ImageBitmap?>? {
        val t = title.trim().ifEmpty { return null }
        return photoCache.getOrPut(t) {
            viewModelScope.async {
                catchingNonCancel { photos.photos(t, max = 1).firstOrNull()?.bitmap?.asImageBitmap() }.getOrNull()
            }
        }
    }

    /** Shows [card]'s photo: at once when it is already there, else a shimmer until it arrives. */
    private fun loadPhoto(card: VocabCard) {
        val photo = photoFor(card.wiki)
        if (photo == null) return _state.update { it.copy(photo = null, photoLoading = false) }
        _state.update { it.copy(photo = null, photoLoading = !photo.isCompleted) }
        // Undispatched: an already downloaded photo is set right here, without waiting a frame.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val image = photo.await()
            _state.update { if (it.card == card) it.copy(photo = image, photoLoading = false) else it }
        }
    }

    /**
     * The microphone step: 3 s to say the word (8 s to type it without a microphone). False when
     * nothing was said or typed: then there is no score (and it doesn't count in the average).
     */
    private suspend fun listen(): Boolean {
        _state.update { it.copy(heard = "", score = null) }
        val reply = CompletableDeferred<String>().also { answer = it }
        var partial = ""
        val s = _state.value
        val mic = s.micAllowed && speech.isAvailable
        if (mic) speech.start(s.learn, object : SpeechListener {
            override fun onPartial(text: String) {
                partial = text
                _state.update { it.copy(heard = text) }
            }
            override fun onFinal(text: String) { reply.complete(text) }
        })
        val said = withTimeoutOrNull(if (mic) 3.seconds else 8.seconds) { reply.await() }
            // Still talking when the time is up: a moment more for the last word.
            ?: (if (partial.isNotBlank()) withTimeoutOrNull(1.seconds) { reply.await() } else null)
            ?: partial
        answer = null
        if (speech.state.value.listening != null) speech.stop()
        if (said.isBlank()) return false
        val score = matchScore(s.card?.word.orEmpty(), said)
        _state.update { it.copy(heard = said, score = score, scores = it.scores + score) }
        return true
    }

    /**
     * Reads each section's title, then the example / the question and its answer, one after another
     * (each word highlighted on screen while it is spoken); as long as they take.
     */
    private suspend fun readResults() {
        val card = _state.value.card ?: return
        // The titles as the screen shows them: in the learning language.
        val config = Configuration(context.resources.configuration).apply { setLocale(_state.value.learn.locale) }
        val texts = context.createConfigurationContext(config).resources
        listOf(
            Triple(R.string.automate_example, EXAMPLE_TITLE_ID, listOf(card.example to EXAMPLE_ID)),
            Triple(R.string.automate_wh_question, WH_TITLE_ID, listOf(card.whQuestion to WH_ID, card.whAnswer to WH_ANSWER_ID)),
            Triple(R.string.automate_yes_no, YES_NO_TITLE_ID, listOf(card.yesNoQuestion to YES_NO_ID, card.yesNoAnswer to YES_NO_ANSWER_ID)),
        ).filter { it.third.first().first.isNotBlank() }.forEach { (title, titleId, lines) ->
            say(texts.getString(title), titleId)
            delay(300.milliseconds)
            lines.forEach { (text, id) ->
                say(text, id)
                delay(400.milliseconds)
            }
        }
    }

    /** Reads [text] in the learning language as [id] (the screen highlights by it) and waits until it has been said. */
    private suspend fun say(text: String, id: String = SPEAK_ID) {
        if (text.isBlank()) return
        speaker.speak(text, _state.value.learn, settings.settings.first().speechRate.rate, id)
        withTimeoutOrNull(2.seconds) { speaker.state.first { it.speakingId == id } } ?: return
        speaker.state.first { it.speakingId != id }
    }

    /** Runs [block] for at least [d] (filling up the rest) and at most 2 × [d]. */
    private suspend fun lasting(d: Duration, block: suspend () -> Unit) = coroutineScope {
        val minimum = launch { delay(d) }
        withTimeoutOrNull(d * 2) { block() } ?: speaker.stop()
        minimum.join()
    }

    override fun onCleared() {
        halt()
        upcoming?.cancel()
    }

    companion object {
        const val SPEAK_ID = "automate"
        const val EXAMPLE_TITLE_ID = "automate:example-title"
        const val WH_TITLE_ID = "automate:wh-title"
        const val YES_NO_TITLE_ID = "automate:yes-no-title"
        const val EXAMPLE_ID = "automate:example"
        const val WH_ID = "automate:wh"
        const val WH_ANSWER_ID = "automate:wh-answer"
        const val YES_NO_ID = "automate:yes-no"
        const val YES_NO_ANSWER_ID = "automate:yes-no-answer"
    }
}
