package com.learn.deutsch.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.learn.deutsch.R
import com.learn.deutsch.ai.LocalAi
import com.learn.deutsch.features.dashboard.media.listening.ListeningRepository
import com.learn.deutsch.features.translation.MlKitProvider
import com.learn.deutsch.utils.core.Language
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Gets the app ready for offline use in the background, also when it is closed. Daily on Wi-Fi
 * (and right after install): the translation models, saved podcast episodes and, unless the user
 * stopped it in Settings, the offline AI. Whatever is already on the phone is skipped.
 */
object OfflineWork {
    private const val DAILY = "offline_daily"
    private const val AI = "offline_ai"
    internal const val KEY_AI_ONLY = "ai_only"

    /** At every app start; keeps the existing schedule. */
    fun schedule(context: Context) = WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        DAILY,
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<OfflineWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints(requiredNetworkType = NetworkType.UNMETERED, requiresBatteryNotLow = true, requiresStorageNotLow = true)
            )
            .build(),
    )

    /** Settings → Download: the offline AI only, now, on any network (the user chose it). */
    fun downloadAi(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
        AI,
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<OfflineWorker>()
            .setInputData(workDataOf(KEY_AI_ONLY to true))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .build(),
    )

    /** Stops a running AI download; the next app start schedules the daily work again (it skips the AI then). */
    fun cancelAi(context: Context) = WorkManager.getInstance(context).run {
        cancelUniqueWork(AI)
        cancelUniqueWork(DAILY)
    }
}

class OfflineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun localAi(): LocalAi
        fun mlKit(): MlKitProvider
        fun listening(): ListeningRepository
        fun settings(): SettingsRepository
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        val aiOnly = inputData.getBoolean(OfflineWork.KEY_AI_ONLY, false)
        if (!aiOnly) {
            // Small and quick; ML Kit skips a model that is already there. A failure waits for tomorrow.
            Language.entries.filter { deps.mlKit().mlCode(it) != null }
                .forEach { runCatching { deps.mlKit().download(it, wifiOnly = true) } }
            runCatching { deps.listening().downloadFavorites() }
        }
        val ai = deps.localAi()
        val auto = !aiOnly && deps.settings().settings.first().offlineAiAuto && ai.roomForModel()
        if (ai.ready.value || !(aiOnly || auto)) return Result.success()
        // Large (GB): a foreground job with a progress notification, so Android lets it finish.
        setForeground(info(0))
        return try {
            coroutineScope {
                val updates = launch {
                    ai.progress.filterNotNull().map { (it * 100).toInt() }.distinctUntilChanged()
                        .collect { setForeground(info(it)) }
                }
                ai.downloadModel()
                updates.cancel()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry() // continues from the part already fetched
        }
    }

    private fun info(percent: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel(CHANNEL, applicationContext.getString(R.string.offline_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(applicationContext.getString(R.string.offline_ai_downloading))
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private companion object {
        const val CHANNEL = "offline_downloads"
        const val NOTIFICATION_ID = 4711
    }
}
