package com.learn.deutsch.features.dashboard.media.video.playerscreen

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.video.CaptionMode
import com.learn.deutsch.features.dashboard.media.video.LearningVideo
import kotlin.math.abs
import com.learn.deutsch.features.dashboard.media.video.VideoLibrary
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel

/**
 * Shorts, like Reels/TikTok: a vertical pager of [videos]. The previous, current and next Short
 * each have their own YouTube player, the neighbors preloaded and paused on their first frame, so
 * a swipe switches playback at once. Near the end, [onMore] loads the next batch.
 * Above the video: back and ⚙ (favorite, subtitles, translate, speed); below it: title and
 * description. YouTube's own Shorts controls stay on the video.
 */
@Composable
fun ShortsPlayer(
    videos: List<LearningVideo>,
    current: LearningVideo,
    thumbs: Map<String, Bitmap>,
    library: VideoLibrary,
    actions: PlayerActions,
    vm: VideoViewModel,
    onSelect: (LearningVideo) -> Unit,
    onMore: () -> Unit,
    onClose: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = videos.indexOfFirst { it.id == current.id }.coerceAtLeast(0)) { videos.size }
    // The settled page plays at once, without waiting for the view model's [current].
    val playing = pager.settledPage
    val latestVideos by rememberUpdatedState(videos)
    val latestCurrent by rememberUpdatedState(current)

    // Previous, current and next each keep their own player (page % 3), so a swipe only switches
    // which one plays: no reload, no spinner. The screen's shared player stays idle meanwhile.
    val context = LocalContext.current
    val language = remember { vm.state.value.library.language.tag }
    val pool = remember { List(3) { YouTubePlayerController(context, language) } }
    val active = pool[playing.mod(3)]
    val latestActive by rememberUpdatedState(active)
    DisposableEffect(pool) {
        pool.forEach { p ->
            p.interactive = true
            // Only the playing Short counts as watched; preloaded ones report nothing.
            p.onTick = { id, pos, dur, on -> if (p === latestActive) vm.onTick(id, pos, dur, on) }
            p.onEnded = { p.seekTo(0f); p.play() } // loop like Reels
            p.onError = { if (p === latestActive) vm.onPlayerError() }
        }
        onDispose { pool.forEach { it.destroy() } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { active.pause() }
    LaunchedEffect(playing, videos) {
        pool.forEach { if (it !== active) it.pause() }
        videos.getOrNull(playing)?.let { v -> if (active.videoId == v.id) active.play() else active.load(v.id, 0, play = true) }
        // Keep the neighbors buffered, stopped on their first frame.
        for (p in listOf(playing - 1, playing + 1)) {
            val v = videos.getOrNull(p) ?: continue
            pool[p.mod(3)].takeIf { it.videoId != v.id }?.preload(v.id)
        }
    }
    LaunchedEffect(actions.speed) { pool.forEach { it.setSpeed(actions.speed) } }
    LaunchedEffect(actions.captions) {
        val code = when (actions.captions) {
            CaptionMode.OFF -> null
            CaptionMode.ORIGINAL -> language
            CaptionMode.ENGLISH -> "en"
        }
        pool.forEach { it.setCaptions(code) }
    }
    // A settled page plays; one or two from the end, the next batch is fetched.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val list = latestVideos
            list.getOrNull(page)?.takeIf { it.id != latestCurrent.id }?.let(onSelect)
            if (page >= list.lastIndex - 1) onMore()
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.video_close),
                )
            }
            MoreMenu(
                video = current,
                library = library,
                actions = actions,
                vm = vm,
                icon = Icons.Default.Settings
            )
        }

        Box(Modifier.fillMaxSize()) {
            VerticalPager(
                state = pager,
                key = { videos[it].id },
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("shorts_player"),
            ) { page ->
                val video = videos[page]
                val thumb = remember(thumbs[video.id]) { thumbs[video.id]?.asImageBitmap() }
                val poster by produceState<ImageBitmap?>(null, video.id) { value = vm.shortPoster(video.id)?.asImageBitmap() }
                Box(modifier = Modifier.fillMaxSize()) {
                    // No black bars: the thumbnail, blurred and dimmed, fills the space around the video
                    // (blur needs Android 12; older phones show it dimmed only).
                    (poster ?: thumb)?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(40.dp),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // The video takes all the space between the top bar and the description.
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clipToBounds(),
                            contentAlignment = Alignment.Center,
                        ) {
                            // Previous, current and next show their own (preloaded) player; pages further away only the poster.
                            val slot = pool[page.mod(3)].takeIf { abs(page - playing) <= 1 && it.videoId == video.id }
                            // Cover, like ContentScale.Crop: the 9:16 player is sized to fill the box and the overflow is clipped.
                            if (slot != null) PlayerView(
                                player = slot,
                                inFullScreen = false,
                                modifier = Modifier.requiredSize(
                                    width = maxOf(maxWidth, maxHeight * 9f / 16f),
                                    height = maxOf(maxHeight, maxWidth * 16f / 9f),
                                )
                            )
                            if (slot == null || !slot.started) {
                                (poster ?: thumb)?.let {
                                    Image(
                                        bitmap = it,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                if (page == playing) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                            OfflineNotice()
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = video.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (video.description.isNotBlank()) Text(
                                text = video.description,
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
