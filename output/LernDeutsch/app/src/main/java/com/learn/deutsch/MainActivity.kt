package com.learn.deutsch

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.AttributeSet
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.learn.deutsch.ai.LocalAi
import com.learn.deutsch.data.AppStorage
import com.learn.deutsch.data.OfflineWork
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.data.ThemeMode
import com.learn.deutsch.features.nav.AppNavHost
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.utils.components.LocalLanguages
import com.learn.deutsch.utils.components.LocalPlayback
import com.learn.deutsch.utils.components.LocalSpokenWord
import com.learn.deutsch.utils.components.Playback
import com.learn.deutsch.utils.components.SpokenWord
import com.learn.deutsch.utils.core.AppLocale
import com.learn.deutsch.utils.core.enabledLanguages
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.wrapper.AppWrapper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Single activity: the theme, app-wide CompositionLocals, the [AppWrapper] frame and lifecycle
 * work; the screens are in [AppNavHost].
 *
 * The theme follows the user's Settings choice (System / Light / Dark). Until DataStore has
 * loaded, the system setting is used, so there is no light/dark flash on start-up.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var settings: SettingsRepository
    @Inject
    lateinit var speaker: Speaker
    @Inject
    lateinit var speechInput: SpeechInput
    @Inject
    lateinit var localAi: LocalAi
    @Inject
    lateinit var storage: AppStorage
    private var cleaned = false

    /** Reading is paused (its ▶ button continues it) and the microphone is stopped. */
    private fun pauseVoice() {
        speaker.pause()
        speechInput.stop()
    }

    // App sent to the background or screen turned off. A rotation or language switch also stops
    // the activity, but only to recreate it at once, so it keeps reading.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            pauseVoice()
            localAi.onBackground()
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            // Once per start: too much data or a nearly full phone → delete the cache and old
            // history (AppStorage) before the offline AI writes its speed-up files there again.
            if (!cleaned) {
                cleaned = true
                withContext(Dispatchers.IO) { storage.autoClean() }
            }
            localAi.onForeground()
        }
        // Offline models, saved podcasts and the offline AI, in the background on Wi-Fi (kept if already scheduled).
        OfflineWork.schedule(this)
    }

    // Settings → App language: every screen's text comes from this localized context.
    override fun attachBaseContext(newBase: Context) =
        super.attachBaseContext(AppLocale.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash: app icon (and on Android 12+ the name below it) until the first frame is drawn.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val themeModeFlow = settings.settings.map { it.themeMode }
        val nepaliFlow = settings.settings.map { it.nepaliEnabled }
        setContent {
            val themeMode by themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            // Settings → Nepali: every language picker and list shows Nepali only when it is on.
            val nepali by nepaliFlow.collectAsStateWithLifecycle(initialValue = false)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Icon colors of the system bars, re-applied whenever the app's theme changes.
            // Both bars sit on the primary color (strips in AppWrapper). Light
            // primary is dark blue -> white icons; dark primary is light blue -> dark icons.
            DisposableEffect(dark) {
                val onPrimaryBars =
                    if (dark) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    else SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = onPrimaryBars, navigationBarStyle = onPrimaryBars)
                onDispose {}
            }
            // The word being read aloud, for the karaoke-style highlight on every screen.
            val tts by speaker.state.collectAsStateWithLifecycle()
            // While paused, the word it will continue from stays highlighted.
            val spokenWord = (tts.speakingId ?: tts.pausedId)?.let { id ->
                tts.spokenRange?.let { SpokenWord(id, it) }
            }
            LernDeutschTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalLanguages provides enabledLanguages(nepali),
                    LocalSpokenWord provides spokenWord,
                    LocalPlayback provides Playback(tts.speakingId, tts.pausedId),
                ) {
                    AppWrapper {
                        // Themed background and text color for every screen, also ones outside the tabs' scaffold (Grammar, Nouns).
                        Surface { AppNavHost(onLeave = ::pauseVoice) }
                    }
                }
            }
        }

        // ask for mice voice permission where it function make in Utils?
    }
}
