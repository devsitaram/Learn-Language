package com.learn.deutsch.features.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.learn.deutsch.R
import com.learn.deutsch.features.assistant.AssistantTabsRoute
import com.learn.deutsch.features.conversation.ConversationRoute
import com.learn.deutsch.features.dashboard.home.Explore
import com.learn.deutsch.features.dashboard.home.HomeRoute
import com.learn.deutsch.features.dashboard.home.LastActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.learn.deutsch.presentation.video.VideoList
import com.learn.deutsch.presentation.video.VideoViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.features.settings.SettingsRoute
import com.learn.deutsch.features.settings.SettingsViewModel
import com.learn.deutsch.features.words.WordsRoute
import com.learn.deutsch.features.words.vocabulary.VocabularyViewModel
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.ui.theme.CaptionText
import com.learn.deutsch.ui.theme.SmallText
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.components.SlidingScreens
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.wrapper.LocalBottomBarHeight

/** Conversation's and Assistant's sub-tabs, in tab order. */
private val conversationFeatures = listOf(Explore.TRANSLATE, Explore.LISTENING, Explore.TUTOR, Explore.SPEAKING, Explore.ASSISTANT)
private val assistantFeatures = listOf(Explore.QUIZ, Explore.AUTOMATE, Explore.VIDEOS, Explore.EXAM)

enum class Tab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Default.Home),
    CONVERSATION(R.string.tab_conversation, Icons.Default.Forum),
    ASSISTANT(R.string.tab_assistant, Icons.Default.AutoAwesome),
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
    onOpenNews: () -> Unit,
    onOpenGrammar: (lesson: String?) -> Unit,
    onOpenNouns: () -> Unit,
) {
    // History hands an entry to Translate (Conversation's first tab).
    val translateVm: TranslateViewModel = hiltViewModel()
    var conversationPage by rememberSaveable { mutableIntStateOf(0) }
    var assistantPage by rememberSaveable { mutableIntStateOf(0) }
    // Home's "Reels" switches the video list to Shorts.
    val videoVm: VideoViewModel = hiltViewModel()
    val shorts by remember { videoVm.state.map { it.list == VideoList.SHORTS }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)

    // Remember the feature in use for Home's "Continue Learning".
    val context = LocalContext.current
    LaunchedEffect(tab, conversationPage, assistantPage, shorts) {
        when (tab) {
            Tab.CONVERSATION -> conversationFeatures.getOrNull(conversationPage)
            Tab.ASSISTANT -> if (assistantPage == 2 && shorts) Explore.REELS else assistantFeatures.getOrNull(assistantPage)
            Tab.WORDS -> Explore.VOCABULARY
            else -> null
        }?.let { LastActivity.set(context, it) }
    }

    val colors = MaterialTheme.colorScheme
    val defaultLayoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfoV2())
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
        SlidingScreens(tab, order = { it.ordinal }) { t ->
            when (t) {
                Tab.HOME -> HomeRoute(
                    hiltViewModel(),
                    vocabVm.cards.collectAsStateWithLifecycle().value?.size ?: 0,
                    remember { videoVm.state.map { it.current?.title }.distinctUntilChanged() }.collectAsStateWithLifecycle(null).value,
                    onOpenLesson = onOpenGrammar,
                ) { item ->
                    when (item) {
                        Explore.VOCABULARY -> onTab(Tab.WORDS)
                        Explore.GRAMMAR -> onOpenGrammar(null)
                        Explore.NOUNS -> onOpenNouns()
                        Explore.NEWS -> onOpenNews()
                        in conversationFeatures -> { conversationPage = conversationFeatures.indexOf(item); onTab(Tab.CONVERSATION) }
                        Explore.REELS -> { videoVm.showList(VideoList.SHORTS); assistantPage = 2; onTab(Tab.ASSISTANT) }
                        else -> {
                            if (item == Explore.VIDEOS) videoVm.showList(VideoList.FOUND)
                            assistantPage = assistantFeatures.indexOf(item)
                            onTab(Tab.ASSISTANT)
                        }
                    }
                }
                Tab.CONVERSATION -> ConversationRoute(
                    conversationPage, { conversationPage = it }, translateVm,
                    hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel(), saveWord,
                )
                Tab.ASSISTANT -> AssistantTabsRoute(
                    assistantPage, { assistantPage = it },
                    hiltViewModel(), hiltViewModel(), videoVm, hiltViewModel(), saveWord,
                )
                Tab.WORDS -> WordsRoute(vocabVm, hiltViewModel()) { entry ->
                    translateVm.load(entry)
                    conversationPage = 0
                    onTab(Tab.CONVERSATION)
                }
                Tab.SETTINGS -> SettingsRoute(settingsVm, onNews = onOpenNews, onGrammar = { onOpenGrammar(null) }, onNouns = onOpenNouns)
            }
        }
    }
}
