package com.learn.deutsch.presentation.video.playerscreen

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
import androidx.compose.runtime.remember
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
import com.learn.deutsch.R
import com.learn.deutsch.presentation.video.LearningVideo
import com.learn.deutsch.presentation.video.VideoLibrary
import com.learn.deutsch.presentation.video.VideoViewModel

/**
 * Shorts, like Reels/TikTok: a vertical pager of [videos]. While dragging, the next Short's
 * thumbnail slides in; once a page settles it becomes [current] and plays in the one YouTube
 * player (only the current page holds it). Near the end, [onMore] loads the next batch.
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
    val player = actions.player
    DisposableEffect(player) {
        player.interactive = true
        onDispose { player.interactive = false }
    }
    val playing = videos.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = playing) { videos.size }
    val latestVideos by rememberUpdatedState(videos)
    val latestCurrent by rememberUpdatedState(current)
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
                beyondViewportPageCount = 2,
                modifier = Modifier
                    .fillMaxSize()
//                    .background(Color.Black)
                    .testTag("shorts_player"),
            ) { page ->
                val video = videos[page]
                val thumb = remember(thumbs[video.id]) { thumbs[video.id]?.asImageBitmap() }
                Box(modifier = Modifier.fillMaxSize()) {
                    // No black bars: the thumbnail, blurred and dimmed, fills the space around the video
                    // (blur needs Android 12; older phones show it dimmed only).
                    thumb?.let {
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
                            val live = page == playing
                            // Cover, like ContentScale.Crop: the 9:16 player is sized to fill the box and the overflow is clipped.
                            if (live) PlayerView(
                                player = player,
                                inFullScreen = false,
                                modifier = Modifier.requiredSize(
                                    width = maxOf(maxWidth, maxHeight * 9f / 16f),
                                    height = maxOf(maxHeight, maxWidth * 16f / 9f),
                                )
                            )
                            if (live && !player.started) {
                                thumb?.let {
                                    Image(
                                        bitmap = it,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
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
