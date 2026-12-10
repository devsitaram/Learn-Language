package com.learn.deutsch

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. @HiltAndroidApp generates the app-wide dependency container that
 * hands the singletons from [com.learn.deutsch.di.AppModule] to the activity and ViewModels.
 *
 * Nothing starts here: this also runs when only the reminder receiver wakes the app (boot, daily
 * alarm). Work that needs the app on screen starts in [MainActivity.onStart].
 */
@HiltAndroidApp
class LinguaApp : Application()