package com.learn.deutsch.data

import android.content.Context
import androidx.core.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

fun offlineDir(context: Context) = File(context.cacheDir, "offline")

/**
 * [fetch]'s result, also kept on the phone under [key]; when [fetch] fails (no internet, a
 * server down, YouTube's daily quota used up) the last kept result is returned instead, so lists
 * and articles still show offline. Kept in the cache folder ([offlineDir]): the phone (or
 * AppStorage's clean-up) may delete them when space runs low, then it is simply fetched again.
 */
suspend fun <T> lastResult(dir: File, json: Json, key: String, serializer: KSerializer<T>, fetch: suspend () -> T): T {
    val file = AtomicFile(File(dir.apply { mkdirs() }, UUID.nameUUIDFromBytes(key.encodeToByteArray()).toString()))
    val fresh = try {
        fetch()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString(serializer, file.readFully().decodeToString()) }.getOrNull()
        } ?: throw e
    }
    withContext(Dispatchers.IO) {
        runCatching {
            val out = file.startWrite()
            runCatching { out.write(json.encodeToString(serializer, fresh).encodeToByteArray()); file.finishWrite(out) }
                .onFailure { file.failWrite(out) }
        }
    }
    return fresh
}
