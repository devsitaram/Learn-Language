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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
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

/** Media's sections, in chip order; [list] is the learning-video list, null for the news ones. */
enum class MediaSection(@param:StringRes val label: Int, val list: VideoList?) {
    VIDEOS(R.string.video_list_found, VideoList.FOUND),
    SHORTS(R.string.video_list_shorts, VideoList.SHORTS),
    NEWS_VIDEOS(R.string.news_tab_videos, null),
    ARTICLES(R.string.news_tab_news, null),
    HISTORY(R.string.video_list_recent, VideoList.RECENT),
    SAVED(R.string.video_list_later, VideoList.SAVED),
}

/**
 * "Media" tab: one header, one search box and one row of section chips over learning videos
 * (Videos, Shorts, History, Saved) or the news (News videos, Articles, each with its own Saved and
 * History). [news] is hoisted so Home's "News" opens Articles. All of it hides while a video
 * player or article reader takes the whole window.
 */
@Composable
fun MediaTabsRoute(
    news: Boolean,
    onNews: (Boolean) -> Unit,
    videoVm: VideoViewModel,
    newsVm: NewsViewModel,
    onSaveWord: (String, Language, String) -> Unit,
) {
    val video by videoVm.state.collectAsStateWithLifecycle()
    val newsState by newsVm.state.collectAsStateWithLifecycle()
    val section = when {
        news -> if (newsState.tab == 0) MediaSection.ARTICLES else MediaSection.NEWS_VIDEOS
        else -> MediaSection.entries.first { it.list == video.list }
    }
    val query = if (news) newsState.query else video.query
    // The header button's sheet: video settings (⚙) or news filters.
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val fullScreen by LocalFullScreenContent.current

    // The search text goes along to the opened section.
    val open = { s: MediaSection ->
        if (s.list == null) {
            videoVm.stopVoice()
            newsVm.setTab(if (s == MediaSection.ARTICLES) 0 else 1) // clears its query
            if (query.isNotEmpty()) newsVm.setQuery(query)
            onNews(true)
        } else {
            onNews(false)
            videoVm.showList(s.list)
            if (video.query != query) videoVm.setQuery(query)
        }
    }
    val onSearch: () -> Unit = {
        when (section) {
            MediaSection.VIDEOS -> videoVm.search()
            MediaSection.ARTICLES, MediaSection.NEWS_VIDEOS -> newsVm.submitSearch()
            else -> Unit // Shorts, History and Saved filter as you type.
        }
        focus.clearFocus()
    }
    val onClear: () -> Unit = {
        when (section) {
            MediaSection.VIDEOS -> videoVm.clearQuery()
            MediaSection.ARTICLES -> newsVm.setQuery("")
            MediaSection.NEWS_VIDEOS -> { newsVm.setQuery(""); newsVm.refresh() }
            else -> videoVm.setQuery("")
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!fullScreen) Column(
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header: only the top-right button differs.
            MediaHeader(video.library, stringResource(section.label)) {
                IconButton(onClick = { sheetOpen = true }) {
                    if (news) Icon(Icons.Default.FilterList, stringResource(R.string.news_filters))
                    else Icon(Icons.Default.Settings, stringResource(R.string.video_settings))
                }
            }
            // Search bar
            AppSearchField(
                value = query,
                onValueChange = { if (news) newsVm.setQuery(it) else videoVm.setQuery(it) },
                placeholder = stringResource(R.string.video_search_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .testTag("video_input"),
                loading = news && (newsState.loading || newsState.videoLoading),
                onSearch = onSearch,
                onClear = onClear,
            )
            if (news && focused && newsState.suggestions.isNotEmpty()) NewsSearchSuggestions(newsState, newsVm)
            // MediaSection
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaSection.entries.forEach { s ->
                    FilterChip(
                        selected = s == section,
                        onClick = { open(s) },
                        label = { Text(stringResource(s.label)) },
                    )
                }
            }
        }
        // Content
        Box(Modifier.weight(1f)) {
            if (news) NewsAndArticlesRoute(newsVm, onSaveWord, sheetOpen) { sheetOpen = false }
            else VideoRoute(videoVm, onSaveWord, sheetOpen) { sheetOpen = false }
        }
    }
}
