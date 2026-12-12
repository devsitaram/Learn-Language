package com.learn.deutsch

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.database.HistoryDao
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.speech.SpeechState
import com.learn.deutsch.features.translation.TranslationException
import com.learn.deutsch.features.translation.TranslationProvider
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.TtsState
import com.learn.deutsch.utils.tts.VoiceChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.milliseconds

/** The example sentences from the spec, in all three languages. */
val PHRASES: List<Map<Language, String>> = listOf(
    mapOf(ENGLISH to "Good morning, how are you?", GERMAN to "Guten Morgen, wie geht es dir?", NEPALI to "शुभ प्रभात, तपाईंलाई कस्तो छ?"),
    mapOf(ENGLISH to "I want to learn German.", GERMAN to "Ich möchte Deutsch lernen.", NEPALI to "म जर्मन भाषा सिक्न चाहन्छु।"),
    mapOf(ENGLISH to "I want to go to Germany.", GERMAN to "Ich möchte nach Deutschland gehen.", NEPALI to "म जर्मनी जान चाहन्छु।"),
)

class FakeProvider(
    override val labelRes: Int = 0,
    override val isOffline: Boolean = false,
    var supported: Boolean = true,
) : TranslationProvider {
    val calls = mutableListOf<Triple<String, Language, Language>>()
    /** Errors thrown (in order) before succeeding. */
    val failures = ArrayDeque<Exception>()
    var delayMs = 0L

    override suspend fun supports(from: Language, to: Language) = supported

    override suspend fun translate(text: String, from: Language, to: Language): String {
        calls += Triple(text, from, to)
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs.milliseconds)
        failures.removeFirstOrNull()?.let { throw it }
        return PHRASES.firstOrNull { it[from] == text }?.get(to) ?: "[$to] $text"
    }
}

class FakeHistoryDao : HistoryDao {
    val rows = MutableStateFlow<List<HistoryEntry>>(emptyList())
    private var nextId = 1L
    override fun search(query: String, favoritesOnly: Boolean): Flow<List<HistoryEntry>> =
        rows.map { list -> list.filter { (query.isEmpty() || query in it.original) && (!favoritesOnly || it.favorite) } }
    override suspend fun insert(entry: HistoryEntry): Long {
        val id = nextId++
        rows.value += entry.copy(id = id)
        return id
    }
    override suspend fun updateTexts(id: Long, original: String, english: String, german: String, nepali: String, timestamp: Long) {
        rows.value = rows.value.map { if (it.id == id) it.copy(original = original, english = english, german = german, nepali = nepali, timestamp = timestamp) else it }
    }
    override suspend fun findSame(source: Language, original: String) =
        rows.value.firstOrNull { it.sourceLang == source && it.original.trim().equals(original, ignoreCase = true) }
    override suspend fun removeDuplicates() {
        rows.value = rows.value.groupBy { it.sourceLang to it.original.trim().lowercase() }
            .map { [_, same] -> same.sortedWith(compareByDescending<HistoryEntry> { it.favorite }.thenByDescending { it.timestamp }).first() }
    }
    override suspend fun toggleFavorite(id: Long) { rows.value = rows.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it } }
    override suspend fun delete(id: Long) { rows.value = rows.value.filter { it.id != id } }
    override suspend fun deleteAll(): Int {
        val count = rows.value.size
        rows.value = emptyList()
        return count
    }
    override suspend fun deleteOldNonFavorites(before: Long): Int {
        val old = rows.value.filter { !it.favorite && it.timestamp < before }
        rows.value -= old.toSet()
        return old.size
    }
}

class FakeSpeech : SpeechInput {
    override val state = MutableStateFlow(SpeechState())
    override var isAvailable = true
    override var headphones = false
    var listener: SpeechListener? = null
    var lastSilenceMs: Long? = null
    /** How often listening was started (the hands-free conversation restarts it by itself). */
    var starts = 0
    override fun start(
        language: Language,
        listener: SpeechListener,
        silenceMs: Long?
    ) {
        starts++
        this.listener = listener
        state.value = SpeechState(listening = language)
        this.lastSilenceMs = silenceMs
    }

//    override fun start(language: Language, listener: SpeechListener, untilSilence: Boolean) {
//        this.listener = listener
//        state.value = SpeechState(listening = language)
//    }
    override fun stop() { state.value = state.value.copy(listening = null) }
    override fun clearError() { state.value = state.value.copy(error = null) }
}

class FakeSpeaker : Speaker {
    override val state = MutableStateFlow(TtsState(ready = true))
    val spoken = mutableListOf<Triple<String, Language, Float>>()
    private var lastText = ""
    override fun canResume(id: String, text: String) = state.value.pausedId == id && lastText == text
    override fun speak(text: String, language: Language, rate: Float, id: String, from: Int) {
        lastText = text
        spoken += Triple(text.substring(from), language, rate)
        state.value = state.value.copy(speakingId = id, pausedId = null)
    }
    override fun pause() { state.value = state.value.copy(speakingId = null, pausedId = state.value.speakingId) }
    override fun resume() { state.value = state.value.copy(speakingId = state.value.pausedId, pausedId = null) }
    override fun stop() { state.value = state.value.copy(speakingId = null, pausedId = null) }
    override fun clearNotice() { state.value = state.value.copy(notice = null) }
    override fun voiceStatus(): Map<Language, VoiceChoice> = emptyMap()
}

class FakeDataStore : DataStore<Preferences> {
    private val flow = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = flow
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(flow.value).also { flow.value = it }
}

fun transient() = TranslationException(UiText.Raw("network down"), retryable = true)
fun permanent() = TranslationException(UiText.Raw("bad request"), retryable = false)
