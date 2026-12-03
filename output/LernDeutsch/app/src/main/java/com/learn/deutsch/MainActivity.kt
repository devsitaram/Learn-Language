package com.learn.deutsch

import android.content.Context
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.core.AppLocale
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.presentation.components.LocalPlayback
import com.learn.deutsch.presentation.components.LocalSpokenWord
import com.learn.deutsch.presentation.components.Playback
import com.learn.deutsch.speech.SpeechInput
import com.learn.deutsch.presentation.components.SpokenWord
import com.learn.deutsch.tts.Speaker
import com.learn.deutsch.data.ThemeMode
import com.learn.deutsch.presentation.assistant.AssistantRoute
import com.learn.deutsch.presentation.conversation.ConversationRoute
import com.learn.deutsch.presentation.vocabulary.VocabularyViewModel
import com.learn.deutsch.presentation.vocabulary.WordsRoute
import com.learn.deutsch.core.Language
import android.widget.Toast
import com.learn.deutsch.presentation.settings.SettingsRoute
import com.learn.deutsch.presentation.translate.TranslateRoute
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.ui.theme.CaptionText
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.ui.theme.SmallText
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Single activity hosting the whole Compose UI.
 *
 * The theme follows the user's Settings choice (System / Light / Dark). Until DataStore has
 * loaded, the system setting is used, so there is no light/dark flash on start-up.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var speaker: Speaker
    @Inject lateinit var speechInput: SpeechInput

    /** Reading is paused (its ▶ button continues it) and the microphone is stopped. */
    private fun pauseVoice() {
        speaker.pause()
        speechInput.stop()
    }

    // App sent to the background or screen turned off. A rotation or language switch also stops
    // the activity, but only to recreate it at once, so it keeps reading.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) pauseVoice()
    }

    // Settings → App language: every screen's text comes from this localized context.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val themeModeFlow = settings.settings.map { it.themeMode }
        setContent {
            val themeMode by themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM, ThemeMode.LIGHT -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
            }
            // Icon colors of the system bars, re-applied whenever the app's theme changes.
            // Both bars sit on the primary color (top strip and bottom navigation bar, see
            // LinguaAiApp). Light primary is dark blue -> white icons; dark primary is light blue
            // -> dark icons. The same style is used for the status bar and the navigation bar.
            DisposableEffect(dark) {
                val onPrimaryBars = if (dark) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                else SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = onPrimaryBars, navigationBarStyle = onPrimaryBars)
                onDispose {}
            }
            // The word being read aloud, for the karaoke-style highlight on every screen.
            val tts by speaker.state.collectAsStateWithLifecycle()
            // While paused, the word it will continue from stays highlighted.
            val spokenWord = (tts.speakingId ?: tts.pausedId)?.let { id -> tts.spokenRange?.let { SpokenWord(id, it) } }
            LernDeutschTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalSpokenWord provides spokenWord,
                    LocalPlayback provides Playback(tts.speakingId, tts.pausedId),
                ) { LinguaAiApp(onLeaveTab = ::pauseVoice) }
            }
        }
    }
}

enum class Tab(@StringRes val labelRes: Int, val icon: ImageVector) {
    TRANSLATE(R.string.tab_translate, Icons.Default.Translate),
    CONVERSATION(R.string.tab_conversation, Icons.Default.Forum),
    ASSISTANT(R.string.tab_assistant, Icons.Default.AutoAwesome),
    WORDS(R.string.tab_words, Icons.AutoMirrored.Filled.MenuBook),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings),
}

/**
 * Top-level navigation: a bottom bar on phones and a navigation rail on tablets, foldables and
 * desktop windows (NavigationSuiteScaffold picks automatically from the window size).
 */
@Composable
fun LinguaAiApp(onLeaveTab: () -> Unit = {}) {
    var tab by rememberSaveable { mutableStateOf(Tab.TRANSLATE) }
    // Activity-scoped, so History can hand an entry over to the Translate screen.
    val translateVm: TranslateViewModel = hiltViewModel()
    val colors = MaterialTheme.colorScheme
    val isImeVisible = WindowInsets.isImeVisible

    Column(Modifier.fillMaxSize()) {
        // When IME is not visible, consume navigationBars so the primary strip below handles it.
        // When IME is visible, don't consume so IME insets are cleanly aligned to the keyboard.
        Box(
            Modifier
                .weight(1f)
                .consumeWindowInsets(if (!isImeVisible) WindowInsets.navigationBars else WindowInsets(0, 0, 0, 0))
        ) {
            AppScaffold(tab, onTab = { if (it != tab) onLeaveTab(); tab = it }, translateVm, isImeVisible)
        }
        // Primary-colored strip behind the system gesture / 3-button navigation area.
        // Hidden when IME is open so it does not add unwanted empty gap above the keyboard.
        if (!isImeVisible) {
            Box(
                Modifier.fillMaxWidth()
                    .background(colors.primary)
                    .windowInsetsBottomHeight(WindowInsets.navigationBars),
            )
        }
    }
}

/** Bottom bar (phones) or side rail (tablets) plus the selected screen. */
@Composable
private fun AppScaffold(
    tab: Tab,
    onTab: (Tab) -> Unit,
    translateVm: TranslateViewModel,
    isImeVisible: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val defaultLayoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo)
    // On phones (NavigationBar), hide the bottom bar when keyboard is open to give max typing space
    // and eliminate the large gap. On tablets/desktops (NavigationRail), keep the rail visible.
    val layoutType = if (isImeVisible && defaultLayoutType == NavigationSuiteType.NavigationBar) {
        NavigationSuiteType.None
    } else {
        defaultLayoutType
    }

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            Tab.entries.forEach { t ->
                val isSelected = t == tab
                item(
                    selected = isSelected,
                    onClick = { onTab(t) },
                    icon = { Icon(t.icon, contentDescription = null) },
                    label = {
                        Text(
                            text = stringResource(t.labelRes),
                            style = if (isSelected) CaptionText else SmallText,
                            // Theme colors, so the label stays readable in both light and dark mode.
                            color = if (isSelected) colors.primary else colors.onSurfaceVariant,
                        )
                    },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            // Primary-colored strip behind the (transparent) status bar, exactly as tall as the
            // bar. On Android 15+ this is the only way to color it: window.statusBarColor is
            // ignored for edge-to-edge apps. The strip also keeps the screens below the bar.
            Box(
                Modifier.fillMaxWidth()
                    .background(colors.primary)
                    .windowInsetsTopHeight(WindowInsets.statusBars),
            )
            val focusManager = LocalFocusManager.current
            // A tap that nothing else handles (outside text fields, buttons, chips) clears focus,
            // which hides the keyboard. Tapping a text field again focuses it and reopens it.
            Box(
                Modifier.weight(1f).imePadding()
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
            ) {
                TabContent(tab, translateVm, onTab)
                // Top-right, level with each screen's title.
                NetworkStatus(Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 16.dp))
            }
        }
    }
}

/** "Online" / "Offline" badge, live from the system's default network. */
@Composable
private fun NetworkStatus(modifier: Modifier = Modifier) {
    val online = rememberIsOnline()
    val color = if (online) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(if (online) Icons.Default.Wifi else Icons.Default.WifiOff, null, Modifier.size(16.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(if (online) R.string.status_online else R.string.status_offline),
            style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** True while the default network has working internet (VALIDATED: not a dead Wi-Fi or captive portal). */
@Composable
private fun rememberIsOnline(): Boolean {
    val cm = LocalContext.current.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    fun NetworkCapabilities?.online() = this != null &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    var online by remember { mutableStateOf(cm.getNetworkCapabilities(cm.activeNetwork).online()) }
    DisposableEffect(cm) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { online = caps.online() }
            override fun onLost(network: Network) { online = false }
        }
        cm.registerDefaultNetworkCallback(callback)
        onDispose { cm.unregisterNetworkCallback(callback) }
    }
    return online
}

/** The screen for the selected [tab]. [onTab] switches tabs (History → Translate on reuse). */
@Composable
private fun TabContent(tab: Tab, translateVm: TranslateViewModel, onTab: (Tab) -> Unit) {
    // Activity-scoped, so a word saved on Translate / AI Assistant finishes its AI lookup anywhere.
    val vocabVm: VocabularyViewModel = hiltViewModel()
    val context = LocalContext.current
    val savedText = stringResource(R.string.vocab_saved)
    val saveWord: (String, Language, String) -> Unit = { word, language, meaning ->
        vocabVm.save(word, language, meaning)
        Toast.makeText(context, savedText, Toast.LENGTH_SHORT).show()
    }
    when (tab) {
        Tab.TRANSLATE -> TranslateRoute(translateVm, saveWord)
        Tab.CONVERSATION -> ConversationRoute(hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel())
        Tab.ASSISTANT -> AssistantRoute(hiltViewModel(), saveWord)
        Tab.WORDS -> WordsRoute(vocabVm, hiltViewModel()) { entry ->
            translateVm.load(entry)
            onTab(Tab.TRANSLATE)
        }
        Tab.SETTINGS -> SettingsRoute(hiltViewModel())
    }
}
