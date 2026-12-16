package com.learn.deutsch.features.settings.moreDetails.grammar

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

/** Grammar lessons (offline, from assets) and the learner's [GrammarProgress] (`grammar.json`). */
@Singleton
class GrammarRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val file = AtomicFile(File(context.filesDir, "grammar.json"))

    /**
     * Every level's topics, in order, from `grammar/<level>.json` (id + title). A topic with a
     * `grammar/lessons/<id>.json` file gets its full content; the others are listed as not ready.
     */
    suspend fun lessons(): Map<GrammarLevel, List<GrammarLesson>> = withContext(Dispatchers.IO) {
        val written = context.assets.list("grammar/lessons").orEmpty().toSet()
        GrammarLevel.entries.associateWith { level ->
            val topics = asset(level.file)?.let { json.decodeFromString(ListSerializer(GrammarLesson.serializer()), it) }.orEmpty()
            topics.map { topic ->
                if ("${topic.id}.json" !in written) topic
                else asset("grammar/lessons/${topic.id}.json")
                    ?.let { json.decodeFromString(GrammarLesson.serializer(), it) } ?: topic
            }
        }
    }

    private fun asset(path: String): String? =
        runCatching { context.assets.open(path).use { it.readBytes().decodeToString() } }.getOrNull()

    suspend fun load(): GrammarProgress = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(GrammarProgress.serializer(), file.readFully().decodeToString()) }.getOrNull()
    } ?: GrammarProgress()

    suspend fun save(progress: GrammarProgress) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(GrammarProgress.serializer(), progress).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
