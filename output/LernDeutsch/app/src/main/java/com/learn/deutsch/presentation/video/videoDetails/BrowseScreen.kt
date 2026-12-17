package com.learn.deutsch.presentation.video.videoDetails

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.learn.deutsch.features.assistant.rememberShimmerBrush
import com.learn.deutsch.presentation.video.DurationBadge
import com.learn.deutsch.presentation.video.LearningVideo
import com.learn.deutsch.presentation.video.RoundIcon
import com.learn.deutsch.presentation.video.Thumbnail
import com.learn.deutsch.presentation.video.VideoLibrary
import com.learn.deutsch.presentation.video.VideoList
import com.learn.deutsch.presentation.video.VideoProgress
import com.learn.deutsch.presentation.video.VideoRow
import com.learn.deutsch.presentation.video.VideoUiState
import com.learn.deutsch.presentation.video.VideoViewModel
import com.learn.deutsch.presentation.video.WatchedBar
import com.learn.deutsch.presentation.video.clock
import com.learn.deutsch.presentation.video.meta
import com.learn.deutsch.presentation.video.title
import com.learn.deutsch.utils.components.AppSearchField
import com.learn.deutsch.utils.components.MessageBanner


// list screen
@Composable
fun BrowseScreen(
    state: VideoUiState,
    vm: VideoViewModel,
    onSettings: () -> Unit,
    onPlay: (LearningVideo) -> Unit
) {
    val lib = state.library
    val scroll = rememberScrollState()
    // A new search (e.g. a Studied topic at the bottom): back to the top, to the search box.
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
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = lib.language.flag, fontSize = 28.sp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.video_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(
                            id = R.string.double_text,
                            stringResource(lib.language.nameRes),
                            lib.level.title(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.video_settings)
                    )
                }
            }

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

            AppSearchField(
                value = state.query,
                onValueChange = vm::setQuery,
                placeholder = stringResource(R.string.video_search_hint),
                onSearch = vm::search,
                onClear = vm::clearQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_input"),
            )

            state.error?.let { MessageBanner(message = state.error, onDismiss = vm::dismissError) }

            if (state.loading) {
                BrowseSkeleton()
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoList.entries.forEach { l ->
                        FilterChip(
                            selected = state.list == l,
                            onClick = { vm.showList(l) },
                            label = { Text(stringResource(l.label())) })
                    }
                }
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
                        if (state.shorts.isEmpty() && !state.shortsLoading) Text(
                            text = stringResource(R.string.video_list_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.shorts.forEach { v ->
                            VideoRow(video = v, thumb = state.thumbs[v.id], progress = lib.progress[v.id]) { onPlay(v) }
                        }
                        if (state.shortsLoading) BrowseSkeleton()
                        else OutlinedButton(onClick = vm::moreShorts, modifier = Modifier.fillMaxWidth().testTag("video_more_shorts")) {
                            Text(stringResource(R.string.video_more_shorts))
                        }
                    }

                    else -> {
                        val videos = state.shown
                        if (videos.isEmpty()) {
                            Text(
                                text = stringResource(R.string.video_list_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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


/** Shimmering outline of the list (chips, recommended card, rows) while a search runs. */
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(4) { bone(Modifier.size(width = 76.dp, height = 32.dp), 8.dp) }
        }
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

private fun VideoList.label() = when (this) {
    VideoList.FOUND -> R.string.video_list_found
    VideoList.SHORTS -> R.string.video_list_shorts
    VideoList.FAVORITES -> R.string.video_list_favorites
    VideoList.LATER -> R.string.video_list_later
    VideoList.RECENT -> R.string.video_list_recent
}