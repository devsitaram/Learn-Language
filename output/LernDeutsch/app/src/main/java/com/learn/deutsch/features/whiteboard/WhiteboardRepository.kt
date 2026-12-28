package com.learn.deutsch.features.whiteboard

import android.content.Context
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whiteboard notes, reviewed mistakes and statistics, kept in one JSON file in the app's files
 * (written atomically: a crash mid-write keeps the previous version). Small enough to hold in memory.
 * ponytail: one file rewritten per save; move to Room if notes grow into the thousands.
 */
@Singleton
open class WhiteboardRepository(private val file: File, private val json: Json) {
    @Inject constructor(@ApplicationContext context: Context, json: Json) : this(File(context.filesDir, "whiteboard.json"), json)

    private val _data = MutableStateFlow(WhiteboardData())
    val data: StateFlow<WhiteboardData> = _data.asStateFlow()
    private val lock = Mutex()
    private var loaded = false

    suspend fun load(): WhiteboardData = lock.withLock {
        if (!loaded) {
            _data.value = withContext(Dispatchers.IO) {
                runCatching { json.decodeFromString(WhiteboardData.serializer(), AtomicFile(file).readFully().decodeToString()) }
                    .getOrDefault(WhiteboardData())
            }
            loaded = true
        }
        _data.value
    }

    /** Changes the data and writes it. */
    suspend fun edit(change: (WhiteboardData) -> WhiteboardData) {
        load()
        lock.withLock {
            _data.update(change)
            val text = json.encodeToString(WhiteboardData.serializer(), _data.value)
            withContext(Dispatchers.IO) {
                val f = AtomicFile(file)
                val out = f.startWrite()
                try {
                    out.write(text.toByteArray())
                    f.finishWrite(out)
                } catch (e: Exception) {
                    f.failWrite(out)
                    throw e
                }
            }
        }
    }

    /** Saves [note] (new or changed) and counts its new words for today's activity. */
    suspend fun saveNote(note: WhiteboardNote) = edit { d ->
        val before = d.notes.firstOrNull { it.id == note.id }?.text.orEmpty()
        val added = (wordCount(note.text) - wordCount(before)).coerceAtLeast(0)
        val today = epochDay()
        d.copy(
            notes = listOf(note.copy(updatedAt = System.currentTimeMillis())) + d.notes.filterNot { it.id == note.id },
            wordsByDay = if (added == 0) d.wordsByDay else d.wordsByDay + (today to (d.wordsByDay[today] ?: 0) + added),
        )
    }

    suspend fun deleteNote(id: Long) = edit { d -> d.copy(notes = d.notes.filterNot { it.id == id }) }

    suspend fun renameNote(id: Long, title: String) = edit { d ->
        d.copy(notes = d.notes.map { if (it.id == id) it.copy(title = title.trim().ifEmpty { it.title }) else it })
    }

    /** Keeps the mistake for History (newest first, at most [MAX_MISTAKES]). */
    suspend fun addMistake(mistake: WritingMistake, accepted: Boolean) = edit { d ->
        d.copy(mistakes = (listOf(SavedMistake(mistake, System.currentTimeMillis(), accepted)) + d.mistakes).take(MAX_MISTAKES))
    }

    suspend fun setLevel(level: String) = edit { it.copy(level = level) }
    suspend fun saveDraft(draft: WhiteboardNote?) = edit { it.copy(draft = draft) }

    private companion object {
        const val MAX_MISTAKES = 500
    }
}

/** Today's local day number (days since 1970), like LocalDate.toEpochDay (which needs API 26). */
fun epochDay(now: Long = System.currentTimeMillis()): Long = (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L

/** Grammar topics with the most mistakes first (what to practise), with their counts. */
fun weakTopics(mistakes: List<SavedMistake>): List<Pair<String, Int>> =
    mistakes.groupingBy { it.mistake.topic.ifBlank { "other" } }.eachCount().toList().sortedByDescending { it.second }
