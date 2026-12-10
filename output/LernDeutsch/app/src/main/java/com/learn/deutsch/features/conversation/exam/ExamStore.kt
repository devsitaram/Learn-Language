package com.learn.deutsch.features.conversation.exam

import android.content.Context
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves the exam being taken (after every answer, so closing the app loses nothing) and the
 * results (newest first, at most [MAX_RESULTS]) as JSON files in the app's private storage.
 * Atomic writes: a crash mid-write leaves the previous version, never a broken file.
 */
@Singleton
class ExamStore @Inject constructor(@ApplicationContext context: Context, private val json: Json) {
    private val dir = File(context.filesDir, "exams")
    private val sessionFile = AtomicFile(File(dir, "session.json"))
    private val resultsFile = AtomicFile(File(dir, "results.json"))

    suspend fun loadSession(): ExamSession? = read(sessionFile) { json.decodeFromString(ExamSession.serializer(), it) }

    suspend fun saveSession(session: ExamSession?) = withContext(Dispatchers.IO) {
        if (session == null) sessionFile.delete() else write(sessionFile, json.encodeToString(ExamSession.serializer(), session))
    }

    suspend fun loadResults(): List<ExamResult> =
        read(resultsFile) { json.decodeFromString(ListSerializer(ExamResult.serializer()), it) }.orEmpty()

    /** Adds or replaces (same id, e.g. after "assess again") a result; returns the new list. */
    suspend fun saveResult(result: ExamResult): List<ExamResult> {
        val results = (listOf(result) + loadResults().filter { it.id != result.id }).take(MAX_RESULTS)
        withContext(Dispatchers.IO) { write(resultsFile, json.encodeToString(ListSerializer(ExamResult.serializer()), results)) }
        return results
    }

    /** Removes one result; returns the new list. */
    suspend fun deleteResult(id: String): List<ExamResult> {
        val results = loadResults().filter { it.id != id }
        withContext(Dispatchers.IO) { write(resultsFile, json.encodeToString(ListSerializer(ExamResult.serializer()), results)) }
        return results
    }

    /** Unreadable (e.g. from an older app version) counts as nothing saved. */
    private suspend fun <T> read(file: AtomicFile, parse: (String) -> T): T? = withContext(Dispatchers.IO) {
        runCatching { parse(file.readFully().decodeToString()) }.getOrNull()
    }

    private fun write(file: AtomicFile, text: String) {
        dir.mkdirs()
        val out = file.startWrite()
        try {
            out.write(text.encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private companion object {
        const val MAX_RESULTS = 50
    }
}
