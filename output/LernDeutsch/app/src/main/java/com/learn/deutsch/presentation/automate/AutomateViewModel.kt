package com.learn.deutsch.presentation.automate

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.VocabCard
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.TopicPhotos
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import retrofit2.HttpException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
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
//    REPEAT(R.string.automate_status_repeat),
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
    /** The free AI's request limit was reached (HTTP 429): waiting a moment, shown calmly, not as an error. */
    val busy: Boolean = false,
    /** "Show in English" is ticked: the session waits (clock too) until "Next word". */
    val english: Boolean = false,
    /**
     * "Practise" is ticked: after the word is said, the user's turn (input), the score and the
     * details follow. Unticked: only the word, said twice, then the next word. Stays for the session.
     */
    val showDetails: Boolean = false,
) {
    val running: Boolean get() = phase != Phase.IDLE && phase != Phase.DONE
    val totalMs: Long get() = minutes * 60_000L

    /** "Word 5 of 15": the session length over one word's usual time, never below the words shown. */
    val plannedWords: Int get() = maxOf(wordNumber, (totalMs / if (showDetails) PRACTICE_WORD_MS else WORD_MS).toInt())
}

/** Words per AI request: few requests (the free AI allows only so many a minute), quick enough to answer. */
private const val BATCH = 5

/** One word takes about this long: shown 1 s, said twice, 2 s before the next one. */
private const val WORD_MS = 8_000L

/** With "Practise": also the user's turn (5 s), the score and the details read aloud. */
private const val PRACTICE_WORD_MS = 25_000L

/**
 * Comprehensive German learning topics for AI Automate and Quiz.
 * Topics cover everyday vocabulary, CEFR learning, grammar,
 * communication, professional life and advanced German.
 */
val TOPICS = listOf(

    // 1. Everyday life and routines
    "daily life", "morning routine", "evening routine",
    "personal habits", "daily activities", "household routines",
    "common expressions", "greetings", "farewells",

    // 2. Food and drinks
    "food", "fruits", "vegetables", "drinks", "meat",
    "seafood", "spices", "desserts", "bakery",
    "dairy products", "grains", "cooking ingredients",

    // 3. Home and household
    "home", "rooms", "furniture", "household appliances",
    "kitchen", "bathroom", "bedroom", "living room",
    "garden", "cleaning", "household objects",

    // 4. People and relationships
    "family", "friends", "relationships", "personality",
    "emotions", "feelings", "human characteristics",
    "physical appearance", "personal qualities",

    // 5. Human body and health
    "body parts", "internal organs", "human body systems",
    "health", "illnesses", "medical terminology",
    "fitness", "hygiene", "nutrition", "dental care",

    // 6. Animals and wildlife
    "domestic animals", "wild animals", "pets", "birds",
    "insects", "marine animals", "farm animals",
    "reptiles", "amphibians", "animal habitats",

    // 7. Plants and nature
    "plants", "flowers", "trees", "forests",
    "mountains", "rivers", "lakes", "oceans",
    "deserts", "islands", "natural landscapes",

    // 8. Weather and environment
    "weather", "seasons", "climate", "natural disasters",
    "environment", "pollution", "recycling",
    "waste management", "renewable energy",
    "sustainable living", "climate protection",

    // 9. Geography and Earth
    "countries", "continents", "cities", "villages",
    "geography", "landforms", "volcanoes",
    "earth science", "world geography", "oceans and seas",

    // 10. Education and learning
    "school", "classroom", "university", "education",
    "school subjects", "mathematics", "science",
    "languages", "books", "stationery", "examinations",
    "homework", "academic life",

    // 11. Work and professions
    "jobs", "professions", "office", "business",
    "workplace", "technology careers", "meetings",
    "employment", "colleagues", "teamwork",
    "career development", "working hours",

    // 12. Travel and transportation
    "travel", "transportation", "vehicles", "road travel",
    "air travel", "railway", "public transport",
    "hotel", "airport", "tourism", "travel documents",
    "tickets and reservations",

    // 13. Shopping and money
    "shopping", "clothes shopping", "supermarket",
    "money", "prices", "payments", "cash and cards",
    "banking", "online banking", "savings",
    "loans", "financial transactions",

    // 14. Clothing and fashion
    "clothes", "footwear", "accessories", "fashion",
    "jewellery", "materials", "fabrics",
    "clothing sizes", "clothing styles",

    // 15. Colors and patterns
    "colours", "basic colours", "primary colours",
    "secondary colours", "light colours", "dark colours",
    "colour shades", "colour combinations",
    "colour descriptions", "patterns",

    // 16. Sports and fitness
    "sports", "football", "cricket", "basketball",
    "tennis", "swimming", "athletics", "exercise",
    "outdoor activities", "sports equipment",
    "competitions and tournaments",

    // 17. Entertainment and hobbies
    "hobbies", "music", "movies", "television",
    "gaming", "photography", "art", "dance",
    "reading", "musical instruments", "leisure activities",

    // 18. Science and technology
    "technology", "computers", "mobile phones",
    "internet", "software", "programming",
    "artificial intelligence", "robotics",
    "physics", "chemistry", "biology", "astronomy",
    "digital technology",

    // 19. Time, numbers and measurements
    "time", "days", "months", "years", "calendar",
    "numbers", "ordinal numbers", "measurements",
    "units", "shapes", "mathematical terms",
    "dates and appointments",

    // 20. Society, culture and history
    "culture", "traditions", "festivals", "religion",
    "history", "government", "society", "community",
    "nationalities", "cultural differences",
    "historical events",

    // 21. Buildings and public places
    "buildings", "hospitals", "restaurants", "markets",
    "libraries", "parks", "museums", "public services",
    "churches", "train stations", "shopping centres",

    // 22. Communication and language
    "communication", "conversation", "questions",
    "answers", "verbs", "adjectives", "adverbs",
    "prepositions", "conjunctions", "idioms",
    "pronunciation", "spelling", "word formation",

    // 23. Advanced and abstract vocabulary
    "abstract concepts", "problem solving", "opinions",
    "decision making", "success", "failure",
    "responsibility", "knowledge", "freedom",
    "society and ethics", "critical thinking",

    // 24. Personal information and identity
    "personal information", "personal details",
    "introductions", "addresses", "contact information",
    "personal documents", "marital status",
    "nationality and identity",

    // 25. Accommodation and housing
    "renting an apartment", "house hunting",
    "moving house", "rent and utilities",
    "landlords and tenants", "accommodation problems",
    "house maintenance", "property descriptions",

    // 26. Directions and navigation
    "asking for directions", "giving directions",
    "left and right", "turning directions",
    "location and position", "distance",
    "maps and navigation", "spatial relationships",

    // 27. Medical care and emergencies
    "doctor appointments", "hospitals and clinics",
    "pharmacies", "medicines", "medical equipment",
    "first aid", "emergency situations", "accidents",
    "emergency services", "medical instructions",

    // 28. Government and official services
    "government offices", "immigration", "visas",
    "residence permits", "registration",
    "official documents", "taxes",
    "public administration", "legal vocabulary",

    // 29. Insurance and contracts
    "insurance", "health insurance", "life insurance",
    "rental contracts", "employment contracts",
    "terms and conditions", "legal agreements",
    "consumer rights",

    // 30. Family life and childcare
    "parenting", "pregnancy", "babies", "childcare",
    "kindergarten", "child development",
    "family celebrations", "generations",

    // 31. Events and social occasions
    "birthday parties", "weddings", "invitations",
    "celebrations", "congratulations", "social gatherings",
    "accepting invitations", "declining invitations",
    "making appointments",

    // 32. Media and digital communication
    "social media", "email", "text messages",
    "video calls", "online meetings", "news",
    "newspapers", "advertisements", "digital privacy",
    "cybersecurity", "online communication",

    // 33. Workplace communication and applications
    "job applications", "CV and resume", "cover letters",
    "job interviews", "salary negotiations",
    "workplace communication", "professional emails",
    "workplace problems", "career planning",

    // 34. German-speaking countries
    "Germany", "Austria", "Switzerland",
    "German-speaking regions", "German cities",
    "regional differences", "German culture",
    "Austrian culture", "Swiss culture",
    "German expressions and dialects",

    // 35. Everyday services and customer support
    "post office", "postal services", "parcel delivery",
    "hairdresser", "repair services", "laundry",
    "customer service", "making complaints",
    "returns and refunds",

    // 36. Food preparation and dining
    "recipes", "ingredients", "kitchen utensils",
    "cooking methods", "tableware", "restaurant ordering",
    "food allergies", "dietary preferences",
    "restaurant conversations",

    // 37. Human behavior and social interaction
    "manners", "politeness", "requests", "apologies",
    "agreement and disagreement", "arguments",
    "conflict resolution", "negotiation",
    "social etiquette", "interpersonal skills",

    // 38. Transportation services and road safety
    "traffic signs", "road rules", "driving lessons",
    "driving licences", "parking", "fuel stations",
    "car maintenance", "vehicle problems",

    // 39. Religion, beliefs and philosophy
    "beliefs", "religious practices", "religious celebrations",
    "philosophy", "moral values", "ethics",
    "worldviews", "human values",

    // 40. Art, literature and creativity
    "literature", "poetry", "novels", "storytelling",
    "painting", "sculpture", "creative writing",
    "theatre", "design", "architecture",

    // 41. Politics and economics
    "politics", "elections", "democracy",
    "political systems", "economics", "inflation",
    "unemployment", "globalisation", "international relations",

    // 42. Agriculture and farming
    "farming", "agriculture", "crops", "livestock",
    "gardening", "harvesting", "farm equipment",
    "food production",

    // 43. Materials and physical properties
    "wood", "metal", "plastic", "glass", "paper",
    "stone", "fabric", "weight", "temperature",
    "texture", "size and dimensions",

    // 44. German grammar and sentence structure
    "definite articles", "indefinite articles",
    "negative articles", "possessive articles",
    "nominative", "accusative", "dative", "genitive",
    "personal pronouns", "possessive pronouns",
    "reflexive pronouns", "modal verbs",
    "regular verbs", "irregular verbs",
    "separable verbs", "inseparable verbs",
    "present tense", "perfect tense", "simple past",
    "future tense", "word order", "main clauses",
    "subordinate clauses", "imperative",
    "adjective endings", "comparative and superlative",
    "passive voice", "relative clauses",
    "Konjunktiv II",

    // 45. Academic and advanced German
    "academic vocabulary", "research terminology",
    "formal writing", "professional presentations",
    "scientific terminology", "advanced idioms",
    "rhetorical expressions", "complex discussions",
    "argumentation", "literary expressions"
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
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<ImageBitmap?>>?) =
            size > 30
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
        queue.clear() // the language or level may have changed
        upcoming?.cancel()
        upcoming = null
        _state.update {
            it.copy(
                phase = Phase.LOADING,
                paused = false,
                elapsedMs = 0,
                wordNumber = 0,
                card = null,
                photo = null,
                heard = "",
                score = null,
                scores = emptyList(),
                error = null,
                busy = false,
                micAllowed = micAllowed,
                english = false,
                showDetails = false,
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
        _state.update {
            it.copy(
                paused = false,
                english = false,
                phase = if (it.english) Phase.LOADING else it.phase
            )
        }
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

    /**
     * The "Practise" checkbox. Ticked while the word is waiting for the next one: this word gets
     * the user's turn right away. Unticked during the turn, score or details: those stop and the
     * next word comes after the usual 2 s. Otherwise, it counts from the next step on.
     */
    fun showDetails(show: Boolean) {
        val s = _state.value
        _state.update { it.copy(showDetails = show) }
        if (!s.running || s.paused || s.english || s.card == null) return
        val jumpTo = when {
            show && s.phase == Phase.WAIT -> Phase.LISTEN
            !show && s.phase in setOf(Phase.LISTEN, Phase.CHECK, Phase.RESULT) -> Phase.WAIT
            else -> return
        }
        cycle?.cancel()
        answer = null
        if (speech.state.value.listening != null) speech.stop()
        speaker.stop()
        _state.update { it.copy(phase = jumpTo, heard = "", score = null) }
        cycle = viewModelScope.launch { run(jumpTo) }
    }

    /** Skip button and "Next word" (under the English text): on with a new random word, from any step. */
    fun next() {
        val s = _state.value
        if (!s.running || s.paused || s.phase == Phase.LOADING) return
        halt() // stops the current step, mic and voice (and the clock, restarted just below)
        _state.update { it.copy(english = false, phase = Phase.LOADING, heard = "", score = null) }
        work()
    }

    fun stop() {
        if (!_state.value.running) return
        halt()
        upcoming?.cancel()
        upcoming = null
        _state.update {
            it.copy(
                phase = if (it.wordNumber > 0) Phase.DONE else Phase.IDLE,
                paused = false,
                english = false
            )
        }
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
        viewModelScope.launch {
            speaker.speak(
                word,
                s.learn,
                settings.settings.first().speechRate.rate,
                SPEAK_ID
            )
        }
    }

    /**
     * ↻ Repeat, from any step: the current word from the top. It is said twice again (highlighted)
     * and, with "Practise", its details are read again (highlighted); the user's turn is skipped and
     * the score already earned is kept. Then on as usual: 2 s, next word. Closes the English view.
     */
    fun repeatWord() {
        val s = _state.value
        if (!s.running || s.paused || s.card == null || s.phase == Phase.LOADING) return
        halt() // stops the current step, mic and voice (and the clock, restarted just below)
        replaying = true
        _state.update { it.copy(english = false, phase = Phase.SPEAK) }
        work()
    }

    /** Set by [repeatWord] until the next word: the word is replayed without the user's turn. */
    private var replaying = false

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
                Phase.LOADING -> {
                    loadWord(); Phase.SHOW
                }

                Phase.SHOW -> {
                    delay(1.seconds); Phase.SPEAK
                }

                // Twice, 1 s apart: the word, then with its article ("Haus", "das Haus"; verbs
                // twice the same). Then the user's turn when "Practise" is ticked; otherwise
                // straight on to the next word.
                Phase.SPEAK -> {
                    say(word); delay(1.seconds)
                    say(_state.value.card?.withArticle?.ifBlank { null } ?: word)
                    when {
                        !_state.value.showDetails -> Phase.WAIT
                        replaying -> Phase.RESULT // ↻: listen and read again, no new turn
                        else -> Phase.LISTEN
                    }
                }

                Phase.LISTEN -> if (listen()) Phase.CHECK else Phase.RESULT // no answer: nothing to check
                Phase.CHECK -> {
                    delay(700.milliseconds); Phase.RESULT
                } // the score is ready; a beat to read it

                Phase.RESULT -> {
                    readResults(); delay(1.seconds); Phase.WAIT
                }

                Phase.WAIT -> {
                    delay(2.seconds); Phase.LOADING
                }

                Phase.IDLE, Phase.DONE -> return
            }
        }
    }

    private suspend fun loadWord() {
        replaying = false
        while (true) {
            try {
                val card = (upcoming ?: fetchNewWord()).await()
                upcoming = null
                recent.addLast(card.word.lowercase())
                while (recent.size > 40) recent.removeFirst()
                _state.update {
                    it.copy(
                        card = card,
                        photo = null,
                        heard = "",
                        score = null,
                        error = null,
                        busy = false,
                        wordNumber = it.wordNumber + 1
                    )
                }
                loadPhoto(card)
                fetchNewWord() // the next word, ready by the time this one is done
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                upcoming = null
                // Anywhere in the cause chain: AiException wraps the HttpException, and await() may
                // wrap it once more (coroutines' stack-trace recovery in debug builds).
                val limit = generateSequence<Throwable>(e) { it.cause }.take(5)
                    .filterIsInstance<HttpException>().firstOrNull { it.code() == 429 }
                if (limit != null) {
                    // The free AI's request limit: not an error for the user. Wait as long as the
                    // server asks (Retry-After), else 20 s, showing "busy" with the dots.
                    _state.update { it.copy(error = null, busy = true) }
                    val asked = limit.response()?.headers()?.get("Retry-After")?.toLongOrNull()
                    delay((asked ?: 20).coerceIn(5, 60).seconds)
                } else {
                    // No internet or a bad AI reply: say so, then try again (the screen never freezes).
                    _state.update { it.copy(error = e.toUiText(R.string.error_ai_failed), busy = false) }
                    delay(3.seconds)
                }
            }
        }
    }

    /** Words fetched but not shown yet: one AI request brings [BATCH] of them. */
    private val queue = ArrayDeque<VocabCard>()

    /**
     * The next word, kept in [upcoming]: from [queue], which is refilled with one AI request when
     * empty (words already shown are dropped here, so a repeat costs no extra request).
     */
    private fun fetchNewWord(): Deferred<VocabCard> = viewModelScope.async {
        if (queue.isEmpty()) {
            val s = _state.value
            val seen = recent.toSet()
            assistant.vocabCards(s.learn, s.level, TOPICS.shuffled().take(BATCH), recent.takeLast(40))
                .filter { it.word.isNotBlank() && it.word.lowercase() !in seen }
                .distinctBy { it.word.lowercase() }
                .forEach(queue::addLast)
            if (queue.isEmpty()) error("no new words")
        }
        queue.removeFirst().also { photoFor(it.wiki) } // its photo downloads now, while the current word is practised
    }.also { upcoming = it }

    /** The photo for a Wikipedia [title] (null: none found), downloaded once and remembered. */
    private fun photoFor(title: String): Deferred<ImageBitmap?>? {
        val t = title.trim().ifEmpty { return null }
        return photoCache.getOrPut(t) {
            viewModelScope.async {
                catchingNonCancel {
                    photos.photos(t, max = 1).firstOrNull()?.bitmap?.asImageBitmap()
                }.getOrNull()
            }
        }
    }

    /** Shows [card]'s photo: at once when it is already there, else a shimmer until it arrives. */
    private fun loadPhoto(card: VocabCard) {
        val photo = photoFor(card.wiki) ?: return _state.update {
            it.copy(
                photo = null,
                photoLoading = false
            )
        }
        _state.update { it.copy(photo = null, photoLoading = !photo.isCompleted) }
        // Undispatched: an already downloaded photo is set right here, without waiting a frame.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val image = photo.await()
            _state.update {
                if (it.card == card) it.copy(
                    photo = image,
                    photoLoading = false
                ) else it
            }
        }
    }

    /**
     * The microphone step: 5 s to say the word (8 s to type it without a microphone). False when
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

            override fun onFinal(text: String) {
                reply.complete(text)
            }
        })
        val said = withTimeoutOrNull(if (mic) 5.seconds else 8.seconds) { reply.await() }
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
        val config =
            Configuration(context.resources.configuration).apply { setLocale(_state.value.learn.locale) }
        val texts = context.createConfigurationContext(config).resources
        listOf(
            Triple(R.string.automate_example, EXAMPLE_TITLE_ID, listOf(card.example to EXAMPLE_ID)),
            Triple(
                R.string.automate_wh_question,
                WH_TITLE_ID,
                listOf(card.whQuestion to WH_ID, card.whAnswer to WH_ANSWER_ID)
            ),
            Triple(
                R.string.automate_yes_no,
                YES_NO_TITLE_ID,
                listOf(card.yesNoQuestion to YES_NO_ID, card.yesNoAnswer to YES_NO_ANSWER_ID)
            ),
        ).filter { it.third.first().first.isNotBlank() }.forEach { [title, titleId, lines] ->
            say(texts.getString(title), titleId)
            delay(300.milliseconds)
            lines.forEach { [text, id] ->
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
