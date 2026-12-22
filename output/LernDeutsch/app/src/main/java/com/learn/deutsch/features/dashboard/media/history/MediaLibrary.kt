package com.learn.deutsch.features.dashboard.media.history

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.MediaMode
import com.learn.deutsch.features.dashboard.media.listening.AudioRow
import com.learn.deutsch.features.dashboard.media.listening.ListeningUiState
import com.learn.deutsch.features.dashboard.media.listening.ListeningViewModel
import com.learn.deutsch.features.dashboard.media.newsArticles.ArticleCard
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsUiState
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsViewModel
import com.learn.deutsch.features.dashboard.media.newsArticles.VideoCard
import com.learn.deutsch.features.dashboard.media.newsArticles.matches
import com.learn.deutsch.features.dashboard.media.video.LearningVideo
import com.learn.deutsch.features.dashboard.media.video.VideoList
import com.learn.deutsch.features.dashboard.media.video.VideoRow
import com.learn.deutsch.features.dashboard.media.video.VideoUiState
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel
import com.learn.deutsch.utils.noRippleClickable

/**
 * Media's History ([saved] false) or Saved: everything watched, read or heard (or saved),
 * in collapsible groups, each row with a delete button inside it. [onOpen] switches Media to the mode that
 * shows the opened item.
 */
@Composable
fun MediaLibraryScreen(
    saved: Boolean,
    video: VideoUiState,
    videoVm: VideoViewModel,
    onPlayVideo: (LearningVideo) -> Unit,
    news: NewsUiState,
    newsVm: NewsViewModel,
    listen: ListeningUiState,
    listenVm: ListeningViewModel,
    onOpen: (MediaMode) -> Unit,
) {
    val q = video.query.trim()
    val lib = video.library
    val videos = (if (saved) (lib.favorites + lib.later).distinct() else lib.recent)
        .mapNotNull(lib.videos::get).filter { it.title.contains(q, true) }
    val nl = news.library
    val newsVideos =
        (if (saved) nl.savedVideos else nl.videoHistory).filter { it.title.contains(q, true) }
    val articles = (if (saved) nl.bookmarks else nl.history).filter { matches(it, q) }
    val audio = (if (saved) listen.favoriteItems else listen.historyItems).filter { it.matches(q) }
    // Collapsed groups, by title; all open at first.
    var collapsed by rememberSaveable { mutableStateOf(listOf<Int>()) }
    val toggle = { t: Int -> collapsed = if (t in collapsed) collapsed - t else collapsed + t }

    if (videos.isEmpty() && newsVideos.isEmpty() && articles.isEmpty() && audio.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.video_list_empty), Modifier.padding(24.dp))
        }
        return
    }
    LazyColumn(
        Modifier
            .fillMaxSize()
            .testTag("media_library"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Delete: from Saved it unsaves; from History it forgets (Hören also deletes the download).
        val videoList = if (saved) VideoList.SAVED else VideoList.RECENT
        val [shorts, longs] = videos.partition { it.isShort }
        for ([title, list] in listOf(R.string.video_list_found to longs, R.string.media_shorts_reels to shorts)) {
            group(title, list, title !in collapsed, toggle, { it.id }) { v ->
                VideoRow(
                    v, video.thumbs[v.id], lib.progress[v.id],
                    onRemove = { videoVm.removeFromList(v, videoList) },
                ) { onPlayVideo(v) }
            }
        }
        group(
            R.string.news_tab_videos,
            newsVideos,
            R.string.news_tab_videos !in collapsed,
            toggle,
            { it.id }) { v ->
            VideoCard(
                v, v.id in nl.watched, nl.savedVideos.any { it.id == v.id }, newsVm,
                onDelete = { if (saved) newsVm.toggleSavedVideo(v) else newsVm.removeVideoHistory(v) },
            ) { onOpen(MediaMode.NEWS); newsVm.play(v) }
        }
        group(
            R.string.news_tab_news,
            articles,
            R.string.news_tab_news !in collapsed,
            toggle,
            { it.url }) { a ->
            ArticleCard(
                a, nl.bookmarks.any { it.url == a.url }, newsVm,
                onDelete = { if (saved) newsVm.toggleBookmark(a) else newsVm.removeHistory(a) },
            ) { onOpen(MediaMode.NEWS); newsVm.open(a) }
        }
        group(
            R.string.media_listening,
            audio,
            R.string.media_listening !in collapsed,
            toggle,
            { it.id }) { a ->
            AudioRow(
                a, listen, listenVm,
                onDelete = { if (saved) listenVm.toggleFavorite(a) else listenVm.removeFromHistory(a) },
            ) { onOpen(MediaMode.LISTENING); listenVm.play(a, audio) }
        }
    }
}

/** A titled group with its count and a show/hide button; empty groups are left out. Also Hören's list. */
internal fun <T> LazyListScope.group(
    @StringRes title: Int,
    list: List<T>,
    expanded: Boolean,
    onToggle: (Int) -> Unit,
    key: (T) -> Any,
    /** Pagination: only the first [shown] rows; [onMore] runs when the last of them comes into view. */
    shown: Int = Int.MAX_VALUE,
    onMore: () -> Unit = {},
    row: @Composable (T) -> Unit,
) {
    if (list.isEmpty()) return
    item(key = title) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${stringResource(title)} (${list.size})",
                modifier = Modifier
                    .weight(1f)
                    .noRippleClickable { onToggle.invoke(title) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { onToggle(title) }) {
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(if (expanded) R.string.media_collapse else R.string.media_expand),
                )
            }
        }
    }
    if (!expanded) return
    val page = list.take(shown)
    items(page, key = { "$title:${key(it)}" }) {
        row(it) // its delete button, if any, is part of the row
        // LazyColumn composes a row only once it is (nearly) on screen.
        if (it === page.last() && list.size > shown) LaunchedEffect(shown) { onMore() }
    }
}
