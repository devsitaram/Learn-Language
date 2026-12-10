package com.learn.deutsch.presentation.translate

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.enabledLanguages
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.database.HistoryDao
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.features.translation.TranslationRepository
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * Translate screen state.
 *
 * [texts] always has an entry for every language. [source] is the field the user typed or
 * spoke into; the other two hold its translations. [providerLabel] names the service behind
 * the latest result, and [offline] says whether that was the on-device model.
 */
data class TranslateUiState(
    val texts: Map<Language, String> = Language.entries.associateWith { "" },
    val source: Language? = null,
    val loading: Set<Language> = emptySet(),
    val error: UiText? = null,
    @StringRes val providerLabel: Int? = null,
    val offline: Boolean = false,
)

/**
 * Live three-way translation between English, German and Nepali.
 *
 * Edits are debounced by [DEBOUNCE], and every new edit cancels the request still in flight, so
 * an outdated result can never overwrite a newer one. A successful translation is saved to
 * History; further edits of the same source update that entry instead of adding new rows.
 */
@HiltViewModel
class TranslateViewModel @Inject constructor(
    private val repository: TranslationRepository,
    private val historyDao: HistoryDao,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TranslateUiState())
    val state: StateFlow<TranslateUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state
    val speechRate = settings.settings.map { it.speechRate }.stateIn(viewModelScope, SharingStarted.Eagerly, SpeechRate.NORMAL)

    /** Settings → Nepali off: Nepali is neither shown nor translated into (saves translation quota). */
    private val nepali = settings.settings.map { it.nepaliEnabled }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var translateJob: Job? = null

    /** History row being updated while the user keeps editing the same source text. */
    private var sessionId: Long? = null

    /**
     * Entry point for USER edits only (keyboard, voice and example chips). Translated results are
     * written straight into the state and never come through here, so the fields cannot keep
     * re-translating each other in a loop.
     */
    fun onTextChanged(language: Language, text: String) {
        val previousSource = _state.value.source
        translateJob?.cancel()
        if (previousSource != language) sessionId = null

        if (text.isBlank()) {
            sessionId = null
            _state.value = TranslateUiState(texts = Language.entries.associateWith { if (it == language) text else "" })
            return
        }
        val targets = language.others.filter { it in enabledLanguages(nepali.value) }
        _state.update { it.copy(texts = it.texts + (language to text), source = language, loading = targets.toSet(), error = null) }

        translateJob = viewModelScope.launch {
            delay(DEBOUNCE)
            // Both targets are translated in parallel; each field updates as soon as its own result arrives.
            val results = targets.map { target ->
                async {
                    catchingNonCancel { repository.translate(text, language, target) }
                        .onSuccess { r ->
                            _state.update {
                                it.copy(
                                    texts = it.texts + (target to r.text),
                                    loading = it.loading - target,
                                    providerLabel = r.providerLabel ?: it.providerLabel,
                                    offline = r.offline,
                                )
                            }
                        }
                        .onFailure { e ->
                            _state.update {
                                it.copy(loading = it.loading - target, error = e.toUiText(R.string.error_translation_failed))
                            }
                        }
                }
            }.awaitAll()
            if (results.all { it.isSuccess }) saveHistory(language, text)
        }
    }

    /**
     * One History entry per text: an already saved identical text is updated and moved to the top
     * (keeping its ★) instead of being saved again. Best effort: a database error must never
     * break translating.
     */
    private suspend fun saveHistory(source: Language, original: String) {
        val t = _state.value.texts
        val now = System.currentTimeMillis()
        val id = sessionId
        catchingNonCancel {
            val same = historyDao.findSame(source, original.trim())
            // This session's own entry (e.g. "Good" while typing "Good morning") is dropped when
            // the text turns out to be saved already.
            if (same != null && id != null && id != same.id) historyDao.delete(id)
            val target = same?.id ?: id
            if (target == null) {
                sessionId = historyDao.insert(
                    HistoryEntry(
                        original = original, sourceLang = source, english = t.getValue(Language.ENGLISH),
                        german = t.getValue(Language.GERMAN), nepali = t.getValue(Language.NEPALI), timestamp = now,
                    )
                )
            } else {
                sessionId = target
                historyDao.updateTexts(target, original, t.getValue(Language.ENGLISH), t.getValue(Language.GERMAN), t.getValue(Language.NEPALI), now)
            }
        }
    }

    /** Clearing the source resets everything; clearing a translated field clears only that field. */
    fun clear(language: Language) {
        if (_state.value.source == null || _state.value.source == language) onTextChanged(language, "")
        else _state.update { it.copy(texts = it.texts + (language to "")) }
    }

    /** Shows a History entry without translating it again; later edits update that same entry. */
    fun load(entry: HistoryEntry) {
        translateJob?.cancel()
        sessionId = entry.id
        _state.value = TranslateUiState(texts = Language.entries.associateWith(entry::textFor), source = entry.sourceLang)
    }

    fun toggleMic(language: Language) {
        if (speech.state.value.listening == language) {
            speech.stop()
            return
        }
        speaker.stop()
        speech.start(language, object : SpeechListener {
            override fun onPartial(text: String) = onTextChanged(language, text)
            override fun onFinal(text: String) = onTextChanged(language, text)
        })
    }

    fun toggleSpeak(language: Language) {
        val id = speakId(language)
        val text = _state.value.texts.getValue(language)
        speaker.toggle(id, text) { speaker.speak(text, language, speechRate.value.rate, id) }
    }

    fun dismissMessages() {
        _state.update { it.copy(error = null) }
        speech.clearError()
        speaker.clearNotice()
    }

    override fun onCleared() {
        speech.stop()
        speaker.stop()
    }

    companion object {
        val DEBOUNCE = 500.milliseconds

        /** Speech ids are namespaced per screen, so only this screen's card is highlighted. */
        fun speakId(language: Language) = "translate:${language.tag}"
    }
}
