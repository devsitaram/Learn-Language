package com.learn.deutsch.features.words.vocabulary

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.data.ReviewReminder
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.database.VocabCard
import com.learn.deutsch.database.VocabDao
import com.learn.deutsch.database.reviewed
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A review session: [queue].first() is the card shown; [revealed] once its back is visible. */
data class ReviewState(val queue: List<VocabCard>, val revealed: Boolean = false, val done: Int = 0)

/** "die Arbeit": the word with its article in front, if it has one. */
val VocabCard.display: String get() = if (article.isBlank()) word else "$article $word"

/**
 * Saved words and flashcard review. Activity-scoped (created in MainActivity), so Translate and
 * AI Assistant can save words through it, and the AI lookup after saving survives tab switches.
 */
@HiltViewModel
class VocabularyViewModel @Inject constructor(
    private val dao: VocabDao,
    private val assistant: AiAssistant,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    /** Null while loading. */
    val cards: StateFlow<List<VocabCard>?> = dao.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val reminder: StateFlow<Boolean> =
        settings.settings.map { it.reviewReminder }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    private val _review = MutableStateFlow<ReviewState?>(null)
    val review: StateFlow<ReviewState?> = _review.asStateFlow()

    init {
        // Re-arm the daily alarm on every app start: an app update or force-stop clears it.
        viewModelScope.launch { if (settings.settings.first().reviewReminder) ReviewReminder.schedule(context, true) }
    }

    /**
     * Saves [word] (due for review at once), then lets the AI fill in meaning, article, plural,
     * pronunciation and an example. A given [meaning] is kept. A word saved before stays as it is.
     * If the AI fails (e.g. the free service's rate limit), the card keeps what it has.
     */
    fun save(word: String, language: Language, meaning: String = "") {
        val w = word.trim()
        if (w.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val id = dao.insert(VocabCard(word = w, language = language, meaning = meaning.trim(), due = now, created = now))
            if (id == -1L) return@launch
            catchingNonCancel { assistant.wordInfo(w, language) }.onSuccess { info ->
                val card = dao.get(id) ?: return@launch // deleted meanwhile
                dao.update(
                    card.copy(
                        meaning = card.meaning.ifBlank { info.meaning.trim() },
                        article = info.article.trim(),
                        plural = info.plural.trim(),
                        pronunciation = info.pronunciation.trim(),
                        example = info.example.trim(),
                    )
                )
            }
        }
    }

    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }

    fun setReminder(on: Boolean) {
        viewModelScope.launch { settings.setReviewReminder(on) }
        ReviewReminder.schedule(context, on)
    }

    fun startReview() = viewModelScope.launch {
        _review.value = ReviewState(dao.due(System.currentTimeMillis()))
    }

    fun reveal() = _review.update { it?.copy(revealed = true) }

    /** "Don't know" puts the card back at the end of this session, so it comes up again. */
    fun answer(known: Boolean) {
        val s = _review.value ?: return
        val card = s.queue.firstOrNull() ?: return
        val updated = card.reviewed(known, System.currentTimeMillis())
        viewModelScope.launch { dao.update(updated) }
        _review.value = ReviewState(
            queue = s.queue.drop(1) + if (known) emptyList() else listOf(updated),
            done = s.done + 1,
        )
    }

    fun endReview() {
        speaker.stop()
        _review.value = null
    }

    fun speak(card: VocabCard) {
        val id = speakId(card)
        speaker.toggle(id, card.display) {
            viewModelScope.launch {
                speaker.speak(card.display, card.language, settings.settings.first().speechRate.rate, id)
            }
        }
    }

    companion object {
        fun speakId(card: VocabCard) = "vocab:${card.id}"
    }
}
