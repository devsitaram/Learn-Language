package com.learn.deutsch

import android.app.Application
import com.learn.deutsch.ai.LocalAi
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application entry point. @HiltAndroidApp generates the app-wide dependency container that
 * hands the singletons from [com.learn.deutsch.di.AppModule] to the activity and ViewModels.
 */
@HiltAndroidApp
class LinguaApp : Application() {
    @Inject lateinit var localAi: LocalAi

    override fun onCreate() {
        super.onCreate()
        // First launches on Wi-Fi: fetch the offline AI in the background (see LocalAi.autoDownload).
        localAi.autoDownload()
        // No internet (now or later): load the offline AI early, so its first answer comes fast.
        localAi.warmUpWhenOffline()
    }
}
