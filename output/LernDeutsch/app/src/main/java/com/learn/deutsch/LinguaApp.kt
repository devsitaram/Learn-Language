package com.learn.deutsch

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. @HiltAndroidApp generates the app-wide dependency container that
 * hands the singletons from [com.learn.deutsch.di.AppModule] to the activity and ViewModels.
 */
@HiltAndroidApp
class LinguaApp : Application()
