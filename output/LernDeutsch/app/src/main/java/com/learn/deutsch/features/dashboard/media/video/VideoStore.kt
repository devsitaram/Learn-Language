package com.learn.deutsch.features.dashboard.media.video

import android.content.Context
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The Videos tab's [VideoLibrary] as one JSON file in private storage (atomic writes, like ExamStore). */
@Singleton
class VideoStore @Inject constructor(@ApplicationContext context: Context, private val json: Json) {
    private val file = AtomicFile(File(context.filesDir, "videos.json"))

    /** Unreadable (e.g. from an older app version) counts as nothing saved. */
    suspend fun load(): VideoLibrary = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(VideoLibrary.serializer(), file.readFully().decodeToString()) }.getOrNull()
    } ?: VideoLibrary()

    suspend fun save(library: VideoLibrary) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(VideoLibrary.serializer(), library).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
