package com.learn.deutsch.features.dashboard.media.video.videoDetails

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.learn.deutsch.R
import com.learn.deutsch.features.assistants.rememberShimmerBrush
import com.learn.deutsch.features.dashboard.media.video.DurationBadge
import com.learn.deutsch.features.dashboard.media.video.LearningVideo
import com.learn.deutsch.features.dashboard.media.video.SHORTS_MIN_QUERY
import com.learn.deutsch.features.dashboard.media.video.RoundIcon
import com.learn.deutsch.features.dashboard.media.video.Thumbnail
import com.learn.deutsch.features.dashboard.media.video.VideoLibrary
import com.learn.deutsch.features.dashboard.media.video.VideoList
import com.learn.deutsch.features.dashboard.media.video.VideoProgress
import com.learn.deutsch.features.dashboard.media.video.VideoRow
import com.learn.deutsch.features.dashboard.media.video.VideoUiState
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel
import com.learn.deutsch.features.dashboard.media.video.WatchedBar
import com.learn.deutsch.features.dashboard.media.video.clock
import com.learn.deutsch.features.dashboard.media.video.meta
import com.learn.deutsch.features.dashboard.media.video.title
import com.learn.deutsch.utils.components.MessageBanner


/** The Media tab's header (same on every section); only [action], the top-right button, differs. */
@Composable
fun MediaHeader(lib: VideoLibrary, section: String, action: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = lib.language.flag, fontSize = 28.sp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
        ) {
            Text(
                text = stringResource(R.string.learn_with_media),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                // The selected Media chip and the chosen level, e.g. "Videos · A1 Beginner".
                text = "$section · ${lib.level.title()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        action()
    }
}

// list screen
@Composable
fun BrowseScreen(
    state: VideoUiState,
    vm: VideoViewModel,
    onPlay: (LearningVideo) -> Unit
) {
    val lib = state.library
    // The Media search box filters Shorts, History and Saved as you type (Videos searches YouTube).
    val q = state.query.trim()
    val matching = { v: LearningVideo -> q.isEmpty() || v.title.contains(q, true) || v.topic.contains(q, true) }
    val scroll = rememberScrollState()
    // A new search (e.g. a Studied topic at the bottom): back to the top.
    LaunchedEffect(state.loading) { if (state.loading) scroll.animateScrollTo(0) }
    // Pull to refresh: Shorts get a new random batch, Videos new recommendations.
    var pulled by remember { mutableStateOf(false) }
    val busy = if (state.list == VideoList.SHORTS) state.shortsLoading else state.loading
    LaunchedEffect(busy) { if (!busy) pulled = false }
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = {
            when (state.list) {
                VideoList.SHORTS -> { pulled = true; vm.refreshShorts() }
                VideoList.FOUND -> { pulled = true; vm.search() }
                else -> Unit
            }
        },
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        // The visible height, minus the column's padding: an empty list's message is centered in it.
        BoxWithConstraints(contentAlignment = Alignment.TopCenter) {
        val emptyHeight = maxHeight - 32.dp
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!state.configured) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            stringResource(R.string.video_not_configured_title),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            stringResource(R.string.video_not_configured),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                return@Column
            }

            state.error?.let { MessageBanner(message = state.error, onDismiss = vm::dismissError) }

            if (state.loading) {
                BrowseSkeleton()
            } else {
                when (state.list) {
                    VideoList.FOUND if state.nothingFound -> NothingFound(state) { vm.setQuery(it); vm.search() }
                    VideoList.FOUND if state.found.isNotEmpty() -> {
                        val first = state.found.first()
                        SectionTitle(text = stringResource(R.string.video_recommended))
                        RecommendedCard(
                            video = first,
                            thumb = state.thumbs[first.id],
                            progress = lib.progress[first.id],
                            later = first.id in lib.later,
                            onPlay = { onPlay(first) },
                            onLater = { vm.toggleLater(first) },
                        )
//                        if (!state.aiChecked) {
//                            Text(
//                                text = stringResource(R.string.video_not_checked),
//                                style = MaterialTheme.typography.bodySmall,
//                                color = MaterialTheme.colorScheme.error
//                            )
//                        }
                        if (state.found.size > 1) SectionTitle(stringResource(R.string.video_more))
                        state.found.drop(1).forEach { v ->
                            VideoRow(
                                video = v,
                                thumb = state.thumbs[v.id],
                                progress = lib.progress[v.id]
                            ) { onPlay(v) }
                        }
                    }

                    VideoList.SHORTS -> {
                        // Results of a search for the typed topic show as found (titles needn't contain the word).
                        val shorts = if (q.isNotEmpty() && q == state.shortsTopic) state.shorts else state.shorts.filter(matching)
                        val more = @Composable {
                            OutlinedButton(onClick = vm::moreShorts, modifier = Modifier.fillMaxWidth().testTag("video_more_shorts")) {
                                Text(stringResource(R.string.video_more_shorts))
                            }
                        }
                        // A typed topic is searched on YouTube in a moment (MediaTabsRoute): loading, not "nothing".
                        val pending = q.length >= SHORTS_MIN_QUERY && q != state.shortsTopic && shorts.isEmpty()
                        if (shorts.isEmpty() && !state.shortsLoading && !pending) EmptyCentered(emptyHeight) { more() }
                        shorts.forEach { v ->
                            VideoRow(video = v, thumb = state.thumbs[v.id], progress = lib.progress[v.id]) { onPlay(v) }
                        }
                        if (state.shortsLoading || pending) BrowseSkeleton()
                        else if (shorts.isNotEmpty()) more()
                    }

                    else -> {
                        val videos = state.shown.filter(matching)
                        if (videos.isEmpty()) EmptyCentered(emptyHeight)
                        videos.forEach { v ->
                            VideoRow(
                                video = v,
                                thumb = state.thumbs[v.id],
                                progress = lib.progress[v.id],
                                onRemove = { vm.removeFromList(v) }
                            ) { onPlay(v) }
                        }
                    }
                }
                Stats(lib) { vm.setQuery(it); vm.search() }
            }
        }
        }
    }
}

/** "Nothing here yet." (and [action]) in the middle of a screen-high box; the stats follow below. */
@Composable
private fun EmptyCentered(height: Dp, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = height),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.video_list_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}


/** Shimmering outline of the list (recommended card, rows) while a search runs. */
@Composable
fun BrowseSkeleton() {
    val brush = rememberShimmerBrush()
    val bone = @Composable { modifier: Modifier, radius: Dp ->
        Box(modifier.background(brush, RoundedCornerShape(radius)))
    }
    Column(
        modifier = Modifier.testTag("video_skeleton"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        bone(Modifier.size(width = 160.dp, height = 20.dp), 6.dp)
        bone(Modifier.fillMaxWidth().aspectRatio(16f / 9f), 16.dp)
        bone(Modifier.fillMaxWidth().height(18.dp), 6.dp)
        bone(Modifier.fillMaxWidth(0.6f).height(14.dp), 6.dp)
        bone(Modifier.fillMaxWidth().height(44.dp), 22.dp)
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                bone(Modifier.width(120.dp).aspectRatio(16f / 9f), 10.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bone(Modifier.fillMaxWidth().height(14.dp), 6.dp)
                    bone(Modifier.fillMaxWidth(0.5f).height(12.dp), 6.dp)
                }
            }
        }
    }
}

@Composable
fun RecommendedCard(
    video: LearningVideo,
    thumb: Bitmap?,
    progress: VideoProgress?,
    later: Boolean,
    onPlay: () -> Unit,
    onLater: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onPlay),
        ) {
            Thumbnail(thumb)
            RoundIcon(
                icon = Icons.Default.PlayArrow,
                null,
                58.dp,
                Modifier.align(Alignment.Center),
                onClick = onPlay
            )
            DurationBadge(
                video = video, modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
            WatchedBar(video, progress, Modifier.align(Alignment.BottomStart))
        }
        Text(
            text = video.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = video.meta(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (video.why.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = Color(0xFFF9A825)
                        )
                        Text(
                            text = stringResource(R.string.video_recommended_badge),
                            modifier = Modifier.padding(start = 4.dp),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
        if (video.why.isNotBlank()) {
            Text(
                text = video.why,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onPlay,
                modifier = Modifier.weight(1f)
            ) {
                Icon(imageVector = Icons.Default.PlayArrow, null)
                Text(text = stringResource(R.string.video_play_now), Modifier.padding(start = 6.dp))
            }
            OutlinedIconButton(onClick = onLater, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (later) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = stringResource(if (later) R.string.video_remove_later else R.string.video_later),
                )
            }
        }
    }
}

@Composable
private fun Stats(library: VideoLibrary, onTopic: (String) -> Unit) {
    HorizontalDivider()
    Text(
        text = stringResource(
            R.string.video_stats,
            library.watchedCount,
            clock(library.totalSec.toFloat()),
            library.completedCount
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (library.topics.isNotEmpty()) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.video_recent_topics),
                style = MaterialTheme.typography.labelMedium
            )
            library.topics.take(6)
                .forEach { AssistChip(onClick = { onTopic(it) }, label = { Text(it) }) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

@Composable
private fun NothingFound(state: VideoUiState, onTopic: (String) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(
                    R.string.video_nothing_found,
                    stringResource(state.library.language.nameRes)
                )
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.suggestions.forEach {
                    AssistChip(
                        onClick = { onTopic(it) },
                        label = { Text(it) })
                }
            }
        }
    }
}
