package com.learn.deutsch

import android.app.Application
import com.learn.deutsch.ai.LocalAi
import com.learn.deutsch.data.AppStorage
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point. @HiltAndroidApp generates the app-wide dependency container that
 * hands the singletons from [com.learn.deutsch.di.AppModule] to the activity and ViewModels.
 */
@HiltAndroidApp
class LinguaApp : Application() {
    @Inject lateinit var localAi: LocalAi
    @Inject lateinit var storage: AppStorage

    override fun onCreate() {
        super.onCreate()
        // First launches on Wi-Fi: fetch the offline AI in the background (see LocalAi.autoDownload).
        localAi.autoDownload()
        CoroutineScope(Dispatchers.IO).launch {
            // Too much data or a nearly full phone: delete the cache and old history (AppStorage)...
            storage.autoClean()
            // ...before the offline AI warm-up writes its speed-up files into the cache again.
            // No internet (now or later): load the offline AI early, so its first answer comes fast.
            localAi.warmUpWhenOffline()
        }
    }
}
