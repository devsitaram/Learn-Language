package com.learn.deutsch.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.util.Log
import com.learn.deutsch.ai.LocalAi
import com.learn.deutsch.database.HistoryDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days

/**
 * What the app uses on the phone, in bytes: [app] itself (APK and native code), the offline AI
 * [model], the [cache] (AI speed-up files and other temporary files) and all [other] data
 * (translation models, history, words, settings).
 */
data class StorageUsage(val app: Long, val model: Long, val cache: Long, val other: Long) {
    val total: Long get() = app + model + cache + other

    /** The app's data without the offline AI model: what the 1 GB limit applies to. */
    val dataWithoutModel: Long get() = cache + other
}

/**
 * Measures storage and keeps it small. The offline AI model (2.6 GB) is kept: offline features
 * need it, and it can be deleted in Settings. The cache is rebuilt when needed. History: the
 * Settings button deletes all of it, the automatic cleanup only old non-favourites. Words
 * (vocabulary) are never deleted.
 */
@Singleton
class AppStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val history: HistoryDao,
    private val localAi: LocalAi,
) {
    suspend fun usage(): StorageUsage = withContext(Dispatchers.IO) {
        val model = localAi.storageBytes()
        if (Build.VERSION.SDK_INT >= 26) {
            // The same numbers as the phone's App info screen. Allowed for our own app without a permission.
            val stats = context.getSystemService(StorageStatsManager::class.java)
                .queryStatsForPackage(StorageManager.UUID_DEFAULT, context.packageName, Process.myUserHandle())
            StorageUsage(
                app = stats.appBytes,
                model = model,
                cache = stats.cacheBytes,
                other = (stats.dataBytes - stats.cacheBytes - model).coerceAtLeast(0),
            )
        } else {
            val cache = context.cacheDir.sizeBytes()
            StorageUsage(
                app = File(context.applicationInfo.sourceDir).length(),
                model = model,
                cache = cache,
                other = (context.dataDir.sizeBytes() - cache - model).coerceAtLeast(0),
            )
        }
    }

    /**
     * Empties every cache the phone counts for the app (cache, code cache, external cache), like
     * App info → Clear cache. The offline AI is unloaded first: its speed-up files in the cache
     * are in use while it is loaded, and Android counts deleted files until they are closed.
     * They are rebuilt at the next offline answer (that one loads slower).
     */
    suspend fun clearCache() {
        localAi.unload()
        withContext(Dispatchers.IO) {
            (listOf(context.cacheDir, context.codeCacheDir) + context.externalCacheDirs.filterNotNull())
                .forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
        }
    }

    /** Settings → Storage → Delete all history: every entry, ★ favourites included; returns how many. */
    suspend fun deleteAllHistory(): Int = history.deleteAll()

    /** Automatic cleanup: history older than [OLD_HISTORY] that is not a favourite; returns how many. */
    suspend fun deleteOldHistory(): Int =
        history.deleteOldNonFavorites(System.currentTimeMillis() - OLD_HISTORY.inWholeMilliseconds)

    /**
     * At app start: when the app's data without the AI model passes [DATA_LIMIT_BYTES], or the
     * phone has less than [LOW_SPACE_BYTES] free, deletes the cache and old history.
     */
    suspend fun autoClean() {
        val usage = runCatching { usage() }.getOrNull() ?: return
        val lowSpace = context.filesDir.usableSpace < LOW_SPACE_BYTES
        if (usage.dataWithoutModel < DATA_LIMIT_BYTES && !lowSpace) return
        clearCache()
        val deleted = deleteOldHistory() // only old entries: the user didn't ask for this cleanup
        Log.i("AppStorage", "cleaned: data=${usage.dataWithoutModel} lowSpace=$lowSpace, old history deleted=$deleted")
    }

    private fun File.sizeBytes(): Long =
        walkTopDown().onEnter { it.name != "lib" }.filter { it.isFile }.sumOf { it.length() }

    companion object {
        const val DATA_LIMIT_BYTES = 1_000_000_000L
        const val LOW_SPACE_BYTES = 1_000_000_000L
        /** History older than this (and not a favourite) goes in the automatic cleanup. */
        val OLD_HISTORY = 90.days
    }
}
