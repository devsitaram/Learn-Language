package com.learn.deutsch.features.words.vocabulary

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.data.ReviewReminder
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.database.VocabCard
import com.learn.deutsch.database.VocabDao
import com.learn.deutsch.database.reviewed
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.OutputStreamWriter
import java.util.Locale
import javax.inject.Inject

/** A review session: [queue].first() is the card shown; [revealed] once its back is visible. */
enum class VocabularyStudyMode {
    FLASHCARDS,
    GERMAN_TO_ENGLISH,
    ENGLISH_TO_GERMAN,
    GERMAN_TO_NEPALI,
    MULTIPLE_CHOICE,
    FILL_BLANK,
    SPELLING,
    ARTICLE,
    VERB_FORMS,
}

data class ReviewState(
    val queue: List<VocabCard>,
    val revealed: Boolean = false,
    val done: Int = 0,
    val mode: VocabularyStudyMode = VocabularyStudyMode.FLASHCARDS,
    val allCards: List<VocabCard> = queue,
)

data class VocabularyImportState(
    val progress: ImportProgress? = null,
    val entries: List<ImportedVocabularyEntry> = emptyList(),
    val selected: Set<Int> = emptySet(),
    val errors: List<String> = emptyList(),
    val extracting: Boolean = true,
)

sealed interface VocabularyNotice {
    data class Imported(val saved: Int, val duplicates: Int) : VocabularyNotice
    data object Exported : VocabularyNotice
    data class Failed(val message: String) : VocabularyNotice
}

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
    val nepaliEnabled: StateFlow<Boolean> =
        settings.settings.map { it.nepaliEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    private val _review = MutableStateFlow<ReviewState?>(null)
    val review: StateFlow<ReviewState?> = _review.asStateFlow()
    private val importer = VocabularyFileImporter(context)
    private val _importState = MutableStateFlow<VocabularyImportState?>(null)
    val importState: StateFlow<VocabularyImportState?> = _importState.asStateFlow()
    private var importJob: Job? = null
    private val notices = Channel<VocabularyNotice>(Channel.BUFFERED)
    val notice = notices.receiveAsFlow()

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
        val entered = word.trim()
        if (entered.isEmpty()) return
        viewModelScope.launch {
            val articlePrefix = if (language == Language.GERMAN) {
                Regex("^(der|die|das)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(entered)
            } else null
            val w = (articlePrefix?.groupValues?.get(2) ?: entered).let {
                if (articlePrefix == null) it else it.replaceFirstChar { first -> first.titlecase(Locale.GERMAN) }
            }
            val article = articlePrefix?.groupValues?.get(1)?.lowercase().orEmpty()
            if (dao.findWord(w, language) != null) {
                notices.send(VocabularyNotice.Failed("This word is already in your vocabulary."))
                return@launch
            }
            val now = System.currentTimeMillis()
            val id = dao.insert(VocabCard(word = w, language = language, meaning = meaning.trim(), article = article, due = now, created = now))
            if (id == -1L) return@launch
            catchingNonCancel { assistant.wordInfo(w, language) }.onSuccess { info ->
                val card = dao.get(id) ?: return@launch // deleted meanwhile
                dao.update(
                    card.copy(
                        meaning = card.meaning.ifBlank { info.meaning.trim() },
                        article = card.article.ifBlank { info.article.trim() },
                        plural = info.plural.trim(),
                        pronunciation = info.pronunciation.trim(),
                        example = info.example.trim(),
                    )
                )
            }
        }
    }

    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }

    fun saveDetails(card: VocabCard) = viewModelScope.launch {
        if (card.id == 0L) {
            if (dao.findWord(card.word.trim(), card.language) != null || dao.insert(card) == -1L) {
                notices.send(VocabularyNotice.Failed("This German word is already in your vocabulary."))
            }
        } else {
            val existing = dao.findWord(card.word.trim(), card.language)
            if (existing != null && existing.id != card.id) {
                notices.send(VocabularyNotice.Failed("This German word is already in your vocabulary."))
                return@launch
            }
            dao.update(card)
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importJob?.cancel()
        _importState.value = VocabularyImportState()
        importJob = viewModelScope.launch {
            try {
                val (entries, errors) = importer.extract(uris) { progress ->
                    _importState.update { it?.copy(progress = progress) }
                }
                _importState.value = VocabularyImportState(
                    progress = _importState.value?.progress,
                    entries = entries,
                    selected = entries.indices.toSet(),
                    errors = errors,
                    extracting = false,
                )
                if (entries.isEmpty() && errors.isNotEmpty()) {
                    notices.send(VocabularyNotice.Failed(errors.joinToString("\n")))
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _importState.value = null
                notices.send(VocabularyNotice.Failed(exception.localizedMessage ?: "Could not read the selected files."))
            }
        }
    }

    fun toggleImportSelection(index: Int) = _importState.update { state ->
        state?.let {
            val selected = it.selected.toMutableSet()
            if (!selected.add(index)) selected.remove(index)
            it.copy(selected = selected)
        }
    }

    fun editImportedEntry(index: Int, entry: ImportedVocabularyEntry) = _importState.update { state ->
        state?.let {
            if (index !in it.entries.indices) it else it.copy(entries = it.entries.toMutableList().also { entries ->
                entries[index] = entry.copy(word = entry.word.trim())
            })
        }
    }

    fun confirmImport() {
        val state = _importState.value ?: return
        viewModelScope.launch {
            var saved = 0
            var duplicates = 0
            val now = System.currentTimeMillis()
            state.selected.sorted().forEach { index ->
                val entry = state.entries.getOrNull(index) ?: return@forEach
                if (dao.findWord(entry.word.trim(), Language.GERMAN) != null) {
                    duplicates++
                } else {
                    val isNoun = entry.article.isNotBlank() || entry.wordType.equals("Noun", true) || entry.wordType.equals("Nomen", true)
                    val importedWord = entry.word.trim().let {
                        if (isNoun) it.replaceFirstChar { first -> first.titlecase(Locale.GERMAN) } else it
                    }
                    val id = dao.insert(
                        VocabCard(
                            word = importedWord,
                            language = Language.GERMAN,
                            meaning = entry.meaning.trim(),
                            article = entry.article,
                            wordType = entry.wordType,
                            plural = entry.plural,
                            infinitive = entry.infinitive,
                            preterite = entry.preterite,
                            participleII = entry.participleII,
                            example = entry.example,
                            exampleEnglish = entry.exampleEnglish,
                            exampleNepali = entry.exampleNepali,
                            category = entry.category,
                            learningStatus = entry.learningStatus,
                            favorite = entry.favorite,
                            nepali = entry.nepali.trim(),
                            due = now,
                            created = entry.created ?: now,
                        )
                    )
                    if (id == -1L) duplicates++ else saved++
                }
            }
            _importState.value = null
            notices.send(VocabularyNotice.Imported(saved, duplicates))
        }
    }

    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        _importState.value = null
    }

    fun export(uri: Uri) = viewModelScope.launch {
        try {
            val currentCards = dao.all().first()
            withContext(Dispatchers.IO) {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("The export file could not be opened.")
                OutputStreamWriter(output, Charsets.UTF_8).use { writer ->
                    writer.write(
                        listOf(
                            "German", "English", "Nepali", "Type", "Article", "Plural", "Infinitive",
                            "Präteritum", "Partizip II", "German example", "English example", "Nepali example",
                            "Category", "Status", "Favorite", "Date added",
                        ).joinToString(",") { it.csvField() } + "\n"
                    )
                    currentCards.forEach { card ->
                        val values = listOf(
                            card.display, card.meaning, card.nepali, card.wordType, card.article, card.plural,
                            card.infinitive, card.preterite, card.participleII, card.example, card.exampleEnglish,
                            card.exampleNepali, card.category, card.learningStatus, card.favorite.toString(),
                            card.created.toString(),
                        )
                        writer.write(values.joinToString(",") { it.csvField() } + "\n")
                    }
                }
            }
            notices.send(VocabularyNotice.Exported)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            notices.send(VocabularyNotice.Failed(exception.localizedMessage ?: "Could not export vocabulary."))
        }
    }

    fun setReminder(on: Boolean) {
        viewModelScope.launch { settings.setReviewReminder(on) }
        ReviewReminder.schedule(context, on)
    }

    fun startReview() = viewModelScope.launch {
        _review.value = ReviewState(
            queue = dao.due(System.currentTimeMillis()),
            allCards = dao.all().first(),
        )
    }

    fun reveal() = _review.update { it?.copy(revealed = true) }

    fun setReviewMode(mode: VocabularyStudyMode) = _review.update { it?.copy(mode = mode, revealed = false) }

    /** "Don't know" puts the card back at the end of this session, so it comes up again. */
    fun answer(known: Boolean) {
        val s = _review.value ?: return
        val card = s.queue.firstOrNull() ?: return
        val updated = card.reviewed(known, System.currentTimeMillis())
        viewModelScope.launch { dao.update(updated) }
        _review.value = ReviewState(
            queue = s.queue.drop(1) + if (known) emptyList() else listOf(updated),
            done = s.done + 1,
            mode = s.mode,
            allCards = s.allCards,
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

    private fun String.csvField(): String = "\"${replace("\"", "\"\"")}\""
}
