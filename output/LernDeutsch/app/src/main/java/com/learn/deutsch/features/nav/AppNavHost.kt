package com.learn.deutsch.features.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.DashboardScreen
import com.learn.deutsch.features.dashboard.Tab
import com.learn.deutsch.features.news.NewsAndArticlesRoute
import com.learn.deutsch.features.settings.SettingsViewModel
import com.learn.deutsch.features.settings.moreDetails.grammar.LearnGrammar
import com.learn.deutsch.features.settings.moreDetails.nouns.LearnNouns
import com.learn.deutsch.features.words.vocabulary.VocabularyViewModel
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.LocalOpenSettings
import com.learn.deutsch.utils.components.SettingsTarget
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import com.learn.deutsch.utils.core.Language

/**
 * The app's navigation: [Dashboard] (the tabs) is the start; full screens such as
 * [NewsArticles] are pushed on top. It runs inside [com.learn.deutsch.utils.wrapper.AppWrapper]
 * (set in MainActivity) and gives every screen "open Settings". [onLeave] pauses reading and the
 * microphone.
 */
@Composable
fun AppNavHost(onLeave: () -> Unit, navController: NavHostController = rememberNavController()) {
    // Created outside the NavHost, so they live as long as the activity: the selected tab
    // survives other screens, and "Fix it" can open Settings from anywhere.
    var tab by rememberSaveable { mutableStateOf(Tab.TRANSLATE) }
    val onTab: (Tab) -> Unit = { if (it != tab) onLeave(); tab = it }
    val settingsVm: SettingsViewModel = hiltViewModel()
    // "Download offline AI" / "Fix it" on an error: back to the Dashboard, Settings tab, with
    // that section expanded and in view.
    val openSettings = { target: SettingsTarget ->
        settingsVm.focus.value = target
        navController.popBackStack(Dashboard, inclusive = false)
        onTab(Tab.SETTINGS)
    }

    CompositionLocalProvider(LocalOpenSettings provides openSettings) {
        // A saved word finishes its AI lookup even after the screen that saved it is closed.
        val vocabVm: VocabularyViewModel = hiltViewModel()
        val showSnackbar = rememberSnackbarDispatcher()
        val savedText = stringResource(R.string.vocab_saved)
        val saveWord: (String, Language, String) -> Unit = { word, language, meaning ->
            vocabVm.save(word, language, meaning)
            showSnackbar(AppSnackbarMessage(savedText, SnackbarTone.SUCCESS))
        }

        NavHost(navController = navController, startDestination = Dashboard) {
            composable<Dashboard> {
                DashboardScreen(
                    tab = tab,
                    onTab = onTab,
                    settingsVm = settingsVm,
                    vocabVm = vocabVm,
                    saveWord = saveWord,
                    onOpenNews = { onLeave(); navController.navigate(NewsArticles) { launchSingleTop = true } },
                    onOpenGrammar = { onLeave(); navController.navigate(Grammar) { launchSingleTop = true } },
                onOpenNouns = { onLeave(); navController.navigate(Nouns) { launchSingleTop = true } },
                )
            }
            composable<NewsArticles> {
                NewsAndArticlesRoute(hiltViewModel(), saveWord, onBack = { navController.popBackStack() })
            }
            composable<Grammar> {
                LearnGrammar(onBack = { navController.popBackStack() })
            }
            composable<Nouns> {
                LearnNouns(onBack = { navController.popBackStack() })
            }
        }
    }
}
