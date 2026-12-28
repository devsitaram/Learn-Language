package com.learn.deutsch.features.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.features.assistants.AssistantTabsRoute
import com.learn.deutsch.features.dashboard.home.Explore
import com.learn.deutsch.features.dashboard.home.HomeRoute
import com.learn.deutsch.features.dashboard.home.LastActivity
import com.learn.deutsch.features.dashboard.media.MediaMode
import com.learn.deutsch.features.dashboard.media.MediaTabsRoute
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsViewModel
import com.learn.deutsch.features.settings.SettingsRoute
import com.learn.deutsch.features.settings.SettingsViewModel
import com.learn.deutsch.features.words.WordsRoute
import com.learn.deutsch.features.words.vocabulary.VocabularyViewModel
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.features.dashboard.media.video.VideoList
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel
import com.learn.deutsch.ui.theme.CaptionText
import com.learn.deutsch.ui.theme.SmallText
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.components.SlidingScreens
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.wrapper.LocalBottomBarHeight
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Assistant's sub-tabs, in tab order. */
private val assistantFeatures = listOf(
    Explore.TRANSLATE, Explore.TUTOR, Explore.ASSISTANT, Explore.QUIZ, Explore.EXAM,
)

enum class Tab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Default.Home),
    ASSISTANTS(R.string.tab_assistant, Icons.Default.AutoAwesome),
    MEDIA(R.string.tab_Media, Icons.Default.PermMedia),
    WORDS(R.string.tab_words, Icons.AutoMirrored.Filled.MenuBook),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings),
}

/**
 * The start destination: a bottom bar on phones and a navigation rail on tablets, foldables and
 * desktop windows (NavigationSuiteScaffold picks from the window size), plus the selected tab.
 * The surrounding frame (status bar, snack bars, offline badge) is [com.learn.deutsch.utils.wrapper.AppWrapper].
 */
@Composable
fun DashboardScreen(
    tab: Tab,
    onTab: (Tab) -> Unit,
    settingsVm: SettingsViewModel,
    vocabVm: VocabularyViewModel,
    saveWord: (String, Language, String) -> Unit,
    onOpenGrammar: (lesson: String?) -> Unit,
    onOpenNouns: () -> Unit,
    onOpenWhiteboard: () -> Unit,
) {
    // History hands an entry to Translate (Assistant's first tab).
    val translateVm: TranslateViewModel = hiltViewModel()
    // Assistant's "Speech" mode (Home's "Listening"), else "Ask".
    var speechMode by rememberSaveable { mutableStateOf(false) }
    var assistantPage by rememberSaveable { mutableIntStateOf(0) }
    // Quiz tab's "Automate" mode, else "Quiz".
    var automateMode by rememberSaveable { mutableStateOf(false) }
    // Home's "Reels" switches the video list to Shorts.
    val videoVm: VideoViewModel = hiltViewModel()
    val shorts by remember {
        videoVm.state.map { it.list == VideoList.SHORTS }.distinctUntilChanged()
    }
        .collectAsStateWithLifecycle(false)
    // Media tab shows News videos / Articles, else learning videos.
    val newsVm: NewsViewModel = hiltViewModel()
    var mediaMode by rememberSaveable { mutableStateOf(MediaMode.VIDEO) }

    // Remember the feature in use for Home's "Continue Learning".
    val context = LocalContext.current
    LaunchedEffect(tab, speechMode, assistantPage, automateMode, shorts, mediaMode) {
        when (tab) {
            Tab.ASSISTANTS -> when (val f = assistantFeatures.getOrNull(assistantPage)) {
                Explore.ASSISTANT -> if (speechMode) Explore.LISTENING else f
                Explore.QUIZ -> if (automateMode) Explore.AUTOMATE else f
                else -> f
            }

            Tab.MEDIA -> when {
                mediaMode == MediaMode.NEWS -> Explore.NEWS
                mediaMode == MediaMode.LISTENING -> Explore.LISTENING
                shorts -> Explore.REELS
                else -> Explore.VIDEOS
            }
            Tab.WORDS -> Explore.VOCABULARY
            else -> null
        }?.let { LastActivity.set(context, it) }
    }

    val colors = MaterialTheme.colorScheme
    val defaultLayoutType =
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfoV2())
    // Phones hide the bottom bar while typing; the rail stays. A full-window screen (the video
    // player) hides the navigation too.
    val fullScreen by LocalFullScreenContent.current
    val layoutType =
        if (fullScreen || (WindowInsets.isImeVisible && defaultLayoutType == NavigationSuiteType.NavigationBar)) {
            NavigationSuiteType.None
        } else {
            defaultLayoutType
        }
    // Snack bars above the bottom bar (M3 NavigationBar is 80 dp), not over it.
    val bottomBar = LocalBottomBarHeight.current
    DisposableEffect(layoutType) {
        bottomBar.value = if (layoutType == NavigationSuiteType.NavigationBar) 80.dp else 0.dp
        onDispose { bottomBar.value = 0.dp }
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
                            color = if (isSelected) colors.primary else colors.onSurfaceVariant,
                        )
                    },
                )
            }
        }
    ) {
        SlidingScreens(target = tab, order = { it.ordinal }) { t ->
            when (t) {
                Tab.HOME -> HomeRoute(
                    hiltViewModel(),
                    vocabVm.cards.collectAsStateWithLifecycle().value?.size ?: 0,
                    remember {
                        videoVm.state.map { it.current?.title }.distinctUntilChanged()
                    }.collectAsStateWithLifecycle(null).value,
                    onOpenLesson = onOpenGrammar,
                ) { item ->
                    when (item) {
                        Explore.VOCABULARY -> onTab(Tab.WORDS)
                        Explore.GRAMMAR -> onOpenGrammar(null)
                        Explore.NOUNS -> onOpenNouns()
                        Explore.WHITEBOARD -> onOpenWhiteboard()
                        Explore.NEWS -> { newsVm.setTab(0); mediaMode = MediaMode.NEWS; onTab(Tab.MEDIA) }
                        // The Speaking Coach is part of Talk with AI.
                        Explore.SPEAKING -> {
                            assistantPage = assistantFeatures.indexOf(Explore.TUTOR); onTab(Tab.ASSISTANTS)
                        }
                        // Listening is Media's "Hören" section.
                        Explore.LISTENING -> { mediaMode = MediaMode.LISTENING; onTab(Tab.MEDIA) }

                        // Videos and Reels are the Media tab.
                        Explore.REELS -> { mediaMode = MediaMode.VIDEO; videoVm.showList(VideoList.SHORTS); onTab(Tab.MEDIA) }
                        Explore.VIDEOS -> { mediaMode = MediaMode.VIDEO; videoVm.showList(VideoList.FOUND); onTab(Tab.MEDIA) }
                        // Automate is part of the Quiz tab.
                        Explore.AUTOMATE -> {
                            automateMode = true; assistantPage =
                                assistantFeatures.indexOf(Explore.QUIZ); onTab(Tab.ASSISTANTS)
                        }

                        else -> {
                            if (item == Explore.QUIZ) automateMode = false
                            if (item == Explore.ASSISTANT) speechMode = false
                            assistantPage = assistantFeatures.indexOf(item)
                            onTab(Tab.ASSISTANTS)
                        }
                    }
                }

                Tab.ASSISTANTS -> AssistantTabsRoute(
                    page = assistantPage,
                    onPage = { assistantPage = it },
                    speech = speechMode,
                    onSpeech = { speechMode = it },
                    automate = automateMode,
                    onAutomate = { automateMode = it },
                    translateVm = translateVm,
                    aiVm = hiltViewModel(),
                    assistantVm = hiltViewModel(),
                    storyVm = hiltViewModel(),
                    quizVm = hiltViewModel(),
                    automateVm = hiltViewModel(),
                    examVm = hiltViewModel(),
                    onSaveWord = saveWord,
                )

                Tab.MEDIA -> MediaTabsRoute(mediaMode, { mediaMode = it }, videoVm, newsVm, saveWord)

                Tab.WORDS -> WordsRoute(vocabVm, hiltViewModel()) { entry ->
                    translateVm.load(entry)
                    assistantPage = assistantFeatures.indexOf(Explore.TRANSLATE)
                    onTab(Tab.ASSISTANTS)
                }

                Tab.SETTINGS -> SettingsRoute(
                    settingsVm,
                    onGrammar = { onOpenGrammar(null) },
                    onNouns = onOpenNouns
                )
            }
        }
    }
}
