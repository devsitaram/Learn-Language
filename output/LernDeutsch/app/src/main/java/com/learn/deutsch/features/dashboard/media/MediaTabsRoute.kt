package com.learn.deutsch.features.dashboard.media

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.learn.deutsch.features.dashboard.media.video.SHORTS_MIN_QUERY
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.history.MediaLibraryScreen
import com.learn.deutsch.features.dashboard.media.listening.ListeningRoute
import com.learn.deutsch.features.dashboard.media.listening.ListeningSuggestions
import com.learn.deutsch.features.dashboard.media.listening.ListeningViewModel
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsAndArticlesRoute
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsSearchSuggestions
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsViewModel
import com.learn.deutsch.features.dashboard.media.video.VideoList
import com.learn.deutsch.features.dashboard.media.video.VideoRoute
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel
import com.learn.deutsch.features.dashboard.media.video.videoDetails.MediaHeader
import com.learn.deutsch.utils.components.AppSearchField
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.core.Language

/** Media's sections, in chip order; [list] is the learning-video list, null for the others. */
enum class MediaSection(@param:StringRes val label: Int, val list: VideoList?) {
    VIDEOS(R.string.video_list_found, VideoList.FOUND),
    SHORTS(R.string.video_list_shorts, VideoList.SHORTS),
    NEWS_VIDEOS(R.string.news_tab_videos, null),
    ARTICLES(R.string.news_tab_news, null),
    LISTENING(R.string.media_listening, null),
    HISTORY(R.string.video_list_recent, VideoList.RECENT),
    SAVED(R.string.video_list_later, VideoList.SAVED),
}

/** Which view model's content Media shows. */
enum class MediaMode { VIDEO, NEWS, LISTENING, HISTORY, SAVED }

/**
 * "Media" tab: one header, one search box and one row of section chips over learning videos
 * (Videos, Shorts), the news (News videos, Articles) or Hören (Listening, with its downloads);
 * History and Saved group all of them ([com.learn.deutsch.features.dashboard.media.history.MediaLibraryScreen]). [mode] is hoisted
 * so Home's "News" opens Articles. All of it hides while a player or article reader takes the whole window.
 */
@Composable
fun MediaTabsRoute(
    mode: MediaMode,
    onMode: (MediaMode) -> Unit,
    videoVm: VideoViewModel,
    newsVm: NewsViewModel,
    onSaveWord: (String, Language, String) -> Unit,
    listenVm: ListeningViewModel = hiltViewModel(),
) {
    val video by videoVm.state.collectAsStateWithLifecycle()
    val newsState by newsVm.state.collectAsStateWithLifecycle()
    val listen by listenVm.state.collectAsStateWithLifecycle()
    val news = mode == MediaMode.NEWS
    val section = when (mode) {
        MediaMode.NEWS -> if (newsState.tab == 0) MediaSection.ARTICLES else MediaSection.NEWS_VIDEOS
        MediaMode.LISTENING -> MediaSection.LISTENING
        MediaMode.HISTORY -> MediaSection.HISTORY
        MediaMode.SAVED -> MediaSection.SAVED
        MediaMode.VIDEO -> MediaSection.entries.first { it.list == video.list }
    }
    val libraryMode = mode == MediaMode.HISTORY || mode == MediaMode.SAVED
    val query = when (mode) {
        MediaMode.NEWS -> newsState.query
        MediaMode.LISTENING -> listen.query
        else -> video.query
    }
    // The header button's sheet: video settings (⚙), news or listening filters.
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val fullScreen by LocalFullScreenContent.current
    // History/Saved opened a video, article or Hören item: go back there once it is closed.
    var back by rememberSaveable { mutableStateOf<MediaMode?>(null) }
    val idle =
        !video.watching && newsState.open == null && newsState.playing == null && listen.video == null && !listen.playerOpen
    LaunchedEffect(idle) {
        back?.takeIf { idle }?.let { onMode(it); back = null }
    }
    // Shorts: a typed topic searches YouTube once typing pauses (titles of the shown Shorts rarely contain it).
    LaunchedEffect(section, video.query) {
        val q = video.query.trim()
        if (section == MediaSection.SHORTS && q.length >= SHORTS_MIN_QUERY && q != video.shortsTopic) {
            delay(1.seconds)
            videoVm.searchShorts()
        }
    }

    // The search text goes along to the opened section.
    val open = { s: MediaSection ->
        when {
            s == MediaSection.HISTORY || s == MediaSection.SAVED -> {
                videoVm.stopVoice()
                if (video.query != query) videoVm.setQuery(query)
                onMode(if (s == MediaSection.HISTORY) MediaMode.HISTORY else MediaMode.SAVED)
            }

            s == MediaSection.LISTENING -> {
                videoVm.stopVoice()
                if (listen.query != query) listenVm.setQuery(query)
                onMode(MediaMode.LISTENING)
            }

            s.list == null -> {
                videoVm.stopVoice()
                newsVm.setTab(if (s == MediaSection.ARTICLES) 0 else 1) // clears its query
                if (query.isNotEmpty()) newsVm.setQuery(query)
                onMode(MediaMode.NEWS)
            }

            else -> {
                onMode(MediaMode.VIDEO)
                videoVm.showList(s.list)
                if (video.query != query) videoVm.setQuery(query)
            }
        }
    }
    val onSearch: () -> Unit = {
        when (section) {
            MediaSection.VIDEOS -> videoVm.search()
            MediaSection.ARTICLES, MediaSection.NEWS_VIDEOS -> newsVm.submitSearch()
            MediaSection.LISTENING -> listenVm.submitSearch()
            MediaSection.SHORTS -> videoVm.searchShorts() // filters as you type; Search asks YouTube
            else -> Unit // History and Saved filter as you type.
        }
        focus.clearFocus()
    }
    val onClear: () -> Unit = {
        when (section) {
            MediaSection.VIDEOS -> videoVm.clearQuery()
            MediaSection.ARTICLES -> newsVm.setQuery("")
            MediaSection.NEWS_VIDEOS -> {
                newsVm.setQuery(""); // newsVm.refresh()
            }

            MediaSection.LISTENING -> listenVm.setQuery("")
            MediaSection.SHORTS -> {
                videoVm.setQuery("")
            }
            else -> videoVm.setQuery("")
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!fullScreen) Column(
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header: only the top-right button differs; Hören has its own level.
            val library =
                if (mode == MediaMode.LISTENING) video.library.copy(level = listen.level) else video.library
            MediaHeader(library, stringResource(section.label)) {
                // History and Saved have no settings.
                if (!libraryMode) IconButton(onClick = { sheetOpen = true }) {
                    Icon(Icons.Default.Settings, stringResource(R.string.settings_ai))
                }
            }
            // Search bar
            AppSearchField(
                value = query,
                onValueChange = {
                    if (it.isNotEmpty()) {
                        when (mode) {
                            MediaMode.NEWS -> newsVm.setQuery(it)
                            MediaMode.LISTENING -> listenVm.setQuery(it)
                            else -> videoVm.setQuery(it)
                        }
                    }
                },
                placeholder = stringResource(R.string.video_search_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .testTag("video_input"),
                loading = (news && (newsState.loading || newsState.videoLoading)) || (mode == MediaMode.LISTENING && listen.loading),
                onSearch = onSearch,
                onClear = onClear,
            )
            if (news && focused && newsState.suggestions.isNotEmpty()) NewsSearchSuggestions(
                newsState,
                newsVm
            )
            if (mode == MediaMode.LISTENING && focused && listen.suggestions.isNotEmpty()) ListeningSuggestions(
                listen,
                listenVm
            )
            // MediaSection
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaSection.entries.forEach { s ->
                    // Scroll the selected chip into view, e.g. Listening opened from Home.
                    val bring = remember { BringIntoViewRequester() }
                    if (s == section) LaunchedEffect(s) { bring.bringIntoView() }
                    FilterChip(
                        selected = s == section,
                        onClick = { open(s) },
                        label = { Text(stringResource(s.label)) },
                        modifier = Modifier.bringIntoViewRequester(bring),
                    )
                }
            }
        }
        // Content
        Box(Modifier.weight(1f)) {
            when (mode) {
                MediaMode.VIDEO -> VideoRoute(videoVm, onSaveWord, sheetOpen) { sheetOpen = false }
                MediaMode.NEWS -> NewsAndArticlesRoute(newsVm, onSaveWord, sheetOpen) {
                    sheetOpen = false
                }

                MediaMode.LISTENING -> ListeningRoute(listenVm, sheetOpen) { sheetOpen = false }
                // History and Saved: their own screen; an opened item shows in its own mode, then comes back here.
                MediaMode.HISTORY, MediaMode.SAVED -> {
                    val saved = mode == MediaMode.SAVED
                    // Loads the thumbnails, and gives the player its previous/next.
                    LaunchedEffect(saved) { videoVm.showList(if (saved) VideoList.SAVED else VideoList.RECENT) }
                    MediaLibraryScreen(
                        saved = saved, video = video, videoVm = videoVm,
                        onPlayVideo = { v ->
                            back = mode
                            videoVm.select(v)
                            onMode(MediaMode.VIDEO)
                        },
                        news = newsState, newsVm = newsVm, listen = listen, listenVm = listenVm,
                    ) { m -> videoVm.stopVoice(); back = mode; onMode(m) }
                }
            }
        }
    }
}
