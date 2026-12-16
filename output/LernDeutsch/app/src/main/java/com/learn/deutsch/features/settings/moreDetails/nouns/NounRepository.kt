package com.learn.deutsch.features.settings.moreDetails.nouns

import android.content.Context
import androidx.core.util.AtomicFile
import com.learn.deutsch.database.VocabDao
import com.learn.deutsch.utils.core.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Built-in nouns (assets), saved German nouns (Vocabulary), and the [NounProgress] (`nouns.json`). */
@Singleton
class NounRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    private val dao: VocabDao,
) {
    private val file = AtomicFile(File(context.filesDir, "nouns.json"))

    suspend fun builtIn(): List<LearnNoun> = withContext(Dispatchers.IO) {
        runCatching {
            context.assets.open("vocab/nouns.json").use { it.readBytes().decodeToString() }
                .let { json.decodeFromString(ListSerializer(LearnNoun.serializer()), it) }
        }.getOrDefault(emptyList())
    }

    /** Saved German words with a der/die/das article. */
    suspend fun saved(): List<LearnNoun> = dao.all().first()
        .filter { it.language == Language.GERMAN && it.article.lowercase() in ARTICLES }
        .map { LearnNoun(it.article.lowercase(), it.word.removePrefix("${it.article} "), it.plural, it.meaning) }

    suspend fun load(): NounProgress = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(NounProgress.serializer(), file.readFully().decodeToString()) }.getOrNull()
    } ?: NounProgress()

    suspend fun save(progress: NounProgress) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(NounProgress.serializer(), progress).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
