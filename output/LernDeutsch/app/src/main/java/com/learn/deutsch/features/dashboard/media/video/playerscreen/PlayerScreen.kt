package com.learn.deutsch.features.dashboard.media.video.playerscreen

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.learn.deutsch.utils.wrapper.rememberIsOnline
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.learn.deutsch.R
import com.learn.deutsch.ai.VideoWord
import com.learn.deutsch.features.dashboard.media.video.CaptionMode
import com.learn.deutsch.features.dashboard.media.video.LearningVideo
import com.learn.deutsch.features.dashboard.media.video.RoundIcon
import com.learn.deutsch.features.dashboard.media.video.VideoLibrary
import com.learn.deutsch.features.dashboard.media.video.VideoRow
import com.learn.deutsch.features.dashboard.media.video.VideoUiState
import com.learn.deutsch.features.dashboard.media.video.VideoViewModel
import com.learn.deutsch.features.dashboard.media.video.clock
import com.learn.deutsch.features.dashboard.media.video.meta
import com.learn.deutsch.utils.components.SmallSwitch
import com.learn.deutsch.utils.noRippleClickable
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

// player screen
@Composable
fun PlayerScreen(
    state: VideoUiState,
    video: LearningVideo,
    actions: PlayerActions,
    ended: Boolean,
    speakingId: String?,
    vm: VideoViewModel,
    onClose: () -> Unit,
    onSaveWord: (VideoWord) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.ArrowBackIosNew,
                    contentDescription = stringResource(R.string.video_close),
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = video.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MoreMenu(video, state.library, actions, vm)
        }
        HorizontalDivider()
        val surface: @Composable ColumnScope.() -> Unit = {
            PlayerSurface(
                actions = actions, ended = ended, modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                inFullScreen = false
            )
            SeekBarView(player = actions.player, modifier = Modifier.padding(horizontal = 15.dp))

            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Video name
                Text(
                    text = video.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis,
                )
                // Watch later: filled when saved; tap to save or remove.
                val later = video.id in state.library.later
                IconButton(onClick = { vm.toggleLater(video) }) {
                    Icon(
                        imageVector = if (later) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = stringResource(if (later) R.string.video_remove_later else R.string.video_later)
                    )
                }
            }
        }
        val learning: @Composable ColumnScope.() -> Unit = {
            LearningTools(state, video, actions, speakingId, vm, onSaveWord)
            NextVideo(state, vm)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 840.dp) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        modifier = Modifier
                            .weight(1.4f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = surface
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = learning
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    surface()
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = learning
                    )
                }
            }
        }
    }
}


/** Repeat a part (A–B loop), the video's words, and the AI's explanation of the video. */
@Composable
fun LearningTools(
    state: VideoUiState,
    video: LearningVideo,
    actions: PlayerActions,
    speakingId: String?,
    vm: VideoViewModel,
    onSaveWord: (VideoWord) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    var showWord by rememberSaveable(video.id) { mutableStateOf(false) }
    var aiExplain by rememberSaveable(video.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .noRippleClickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.video_tools),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    style = MaterialTheme.typography.titleSmall
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null
                )
            }
            if (!expanded) return@Column
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolTile(
                    icon = Icons.Default.RepeatOne,
                    label = stringResource(
                        when (actions.loop) {
                            0 -> R.string.video_loop; 1 -> R.string.video_loop_a; else -> R.string.video_loop_ab
                        }
                    ),
                    on = actions.loop > 0,
                    onClick = actions.onLoop,
                )
                ToolTile(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    label = stringResource(R.string.video_words),
                    enabled = state.words != null,
                    on = showWord,
                    onClick = {
                        if (state.words == null && !state.wordsLoading) vm.loadWords()
                        showWord = !showWord
                        aiExplain = false
                    }
                )
                ToolTile(
                    icon = Icons.Default.Psychology,
                    label = stringResource(R.string.video_explain),
                    on = aiExplain
                ) {
                    aiExplain = !aiExplain
                    showWord = false
                }
            }
            if (showWord) {
                if (state.wordsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.words?.let { Words(it, speakingId, vm::speak, onSaveWord) }
            }
            if (aiExplain) Explanation(video)
        }
    }
}


@Composable
private fun RowScope.ToolTile(
    icon: ImageVector,
    label: String,
    on: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(16.dp),
        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null)
            Text(
                text = label,
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}

/** Why the AI chose the video, and what the video is about. */
@Composable
private fun Explanation(video: LearningVideo) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = video.meta() + " · " + video.channel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (video.why.isNotBlank()) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Verified,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .padding(top = 2.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.video_why, video.why),
                    modifier = Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        if (video.description.isNotBlank()) {
            var all by rememberSaveable(video.id) { mutableStateOf(false) }
            Text(
                text = video.description,
                modifier = Modifier.clickable { all = !all },
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (all) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Words(
    words: List<VideoWord>,
    speakingId: String?,
    onSpeak: (String) -> Unit,
    onSave: (VideoWord) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.video_words_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (words.isEmpty()) Text(stringResource(R.string.video_list_empty))
        words.forEach { w ->
            val shown = listOf(w.article, w.word).filter { it.isNotBlank() }.joinToString(" ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$shown — ${w.english}", fontWeight = FontWeight.Medium)
                    if (w.example.isNotBlank()) Text(
                        w.example,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = { onSpeak(shown) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        stringResource(R.string.video_listen),
                        tint = if (speakingId?.endsWith(shown) == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onSave(w) }) {
                    Icon(
                        Icons.Default.BookmarkAdd,
                        stringResource(R.string.video_save_word)
                    )
                }
            }
        }
    }
}

/** "Next video" with the autoplay switch. */
@Composable
private fun NextVideo(state: VideoUiState, vm: VideoViewModel) {
    val next = state.next
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.video_next_title),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = stringResource(R.string.video_autoplay),
                    modifier = Modifier.padding(end = 8.dp),
                    style = MaterialTheme.typography.labelMedium
                )
                SmallSwitch(
                    checked = state.library.autoNext,
                    onCheckedChange = vm::setAutoNext,
                    modifier = Modifier.testTag("auto_play"),
                )
            }
            if (next == null) {
                Text(
                    text = stringResource(R.string.video_next_topic),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                VideoRow(
                    video = next,
                    thumb = state.thumbs[next.id],
                    progress = state.library.progress[next.id],
                    onPlay = vm::next
                )
            }
        }
    }
}

@Composable
fun MoreMenu(
    video: LearningVideo,
    library: VideoLibrary,
    actions: PlayerActions,
    vm: VideoViewModel,
    tint: Color = LocalContentColor.current,
    icon: ImageVector = Icons.Default.MoreVert,
) {
    var open by remember { mutableStateOf(false) }
    var speeds by remember { mutableStateOf(false) } // the menu shows the speeds instead
    Box {
        IconButton(onClick = { open = true; speeds = false }) {
            Icon(
                imageVector = icon,
                tint = tint,
                contentDescription = stringResource(R.string.video_more_options)
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (speeds) return@DropdownMenu SpeedItems(actions) { open = false }
            val favorite = video.id in library.favorites
//            val later = video.id in library.later
            DropdownMenuItem(
                text = { Text(text = stringResource(if (favorite) R.string.video_unfavorite else R.string.video_favorite)) },
                leadingIcon = {
                    Icon(
                        imageVector = if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = null
                    )
                },
                onClick = { vm.toggleFavorite(video); open = false },
            )
            PlayerSettingsItems(actions, onSpeeds = { speeds = true }) { open = false }
//            DropdownMenuItem(
//                text = { Text(text = stringResource(if (later) R.string.video_remove_later else R.string.video_later)) },
//                leadingIcon = {
//                    Icon(
//                        imageVector = if (later) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
//                        contentDescription = null
//                    )
//                },
//                onClick = { vm.toggleLater(video); open = false },
//            )
//            DropdownMenuItem(
//                text = { Text(text = stringResource(R.string.video_repeat)) },
//                leadingIcon = { Icon(Icons.Default.Replay, null) },
//                onClick = { actions.player.seekTo(0f); actions.player.play(); open = false },
//            )
        }
    }
}


/** ⚙ menu with just subtitles, translate and speed (for players without [MoreMenu]). */
@Composable
fun PlayerSettingsMenu(actions: PlayerActions, icon: ImageVector = Icons.Default.Settings) {
    var open by remember { mutableStateOf(false) }
    var speeds by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true; speeds = false }) {
            Icon(icon, stringResource(R.string.video_settings))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (speeds) SpeedItems(actions) { open = false }
            else PlayerSettingsItems(actions, onSpeeds = { speeds = true }) { open = false }
        }
    }
}

/** Subtitles and Translate (English subtitles), tap again to turn off; then the speed row. */
@Composable
private fun PlayerSettingsItems(actions: PlayerActions, onSpeeds: () -> Unit, close: () -> Unit) {
    listOf(
        Triple(CaptionMode.ORIGINAL, Icons.Default.ClosedCaption, R.string.video_captions),
        Triple(CaptionMode.ENGLISH, Icons.Default.Translate, R.string.video_translate),
    ).forEach { [mode, icon, label] ->
        val on = actions.captions == mode
        DropdownMenuItem(
            text = { Text(stringResource(label)) },
            leadingIcon = { Icon(icon, null) },
            trailingIcon = { if (on) Icon(Icons.Default.Check, null) },
            onClick = { actions.onCaptions(if (on) CaptionMode.OFF else mode); close() },
        )
    }
    DropdownMenuItem(
        text = { Text("${actions.speed}x") },
        leadingIcon = { Icon(Icons.Default.Speed, null) },
        onClick = onSpeeds,
    )
}

@Composable
private fun SpeedItems(actions: PlayerActions, close: () -> Unit) = SPEEDS.forEach { s ->
    DropdownMenuItem(
        text = { Text("${s}x") },
        trailingIcon = { if (s == actions.speed) Icon(Icons.Default.Check, null) },
        onClick = { actions.onSpeed(s); close() },
    )
}

// player controls
val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** Everything the player controls need, shared by the player screen and fullscreen. */
class PlayerActions(
    val player: YouTubePlayerController,
    val speed: Float,
    val captions: CaptionMode,
    /** 0: no loop, 1: A marked, 2: A–B looping. */
    val loop: Int,
    val onSpeed: (Float) -> Unit,
    val onCaptions: (CaptionMode) -> Unit,
    val onLoop: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onFullscreen: () -> Unit,
    /** False: no video before / after this one, so the button is disabled. */
    val hasPrevious: Boolean = true,
    val hasNext: Boolean = true,
    /** The video's thumbnail, shown until it starts playing. */
    val poster: ImageBitmap? = null,
)

/**
 * The video with its controls on top: previous, back 10 s, play/pause, forward 10 s, next and
 * fullscreen. They hide 2 s after a tap while playing; a tap shows them again.
 */
@Composable
internal fun PlayerSurface(
    actions: PlayerActions,
    ended: Boolean,
    modifier: Modifier,
    inFullScreen: Boolean = false
) {
    val player = actions.player
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(visible) {
        if (visible) {
            delay(3.seconds)
            visible = false
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        PlayerView(player = player, inFullScreen = inFullScreen, modifier = Modifier.fillMaxSize())
        // The thumbnail at once instead of a black box and YouTube's loading screen.
        if (!player.started) actions.poster?.let {
            Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
        OfflineNotice()
        // Over the WebView, which would otherwise take the tap.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { visible = !visible }
        )
        AnimatedVisibility(
            visible = visible || ended,
            modifier = Modifier.matchParentSize(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
            ) {
                // Not fullscreen: the buttons span the width, the same gap between them and at both edges.
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .then(if (inFullScreen) Modifier else Modifier.fillMaxWidth()),
                    horizontalArrangement = if (inFullScreen) Arrangement.spacedBy(33.dp) else Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RoundIcon(
                        Icons.Default.SkipPrevious,
                        stringResource(R.string.video_previous),
                        48.dp,
                        enabled = actions.hasPrevious,
                        onClick = actions.onPrevious
                    )
                    RoundIcon(
                        Icons.Default.Replay10,
                        stringResource(R.string.video_rewind),
                        48.dp
                    ) { player.seekBy(-10f) }
                    when {
                        // At the end: watch it again (Next is right beside).
                        ended -> RoundIcon(
                            Icons.Default.Replay,
                            stringResource(R.string.video_repeat),
                            66.dp
                        ) {
//                            player.seekTo(0f);
                            player.play()
                        }

                        player.playing -> RoundIcon(
                            Icons.Default.Pause,
                            stringResource(R.string.video_pause),
                            64.dp,
                            onClick = player::pause
                        )

                        else -> RoundIcon(
                            Icons.Default.PlayArrow,
                            stringResource(R.string.video_play),
                            64.dp,
                            onClick = player::play
                        )
                    }
                    RoundIcon(
                        Icons.Default.Forward10,
                        stringResource(R.string.video_forward),
                        48.dp
                    ) { player.seekBy(10f) }
                    RoundIcon(
                        Icons.Default.SkipNext,
                        stringResource(R.string.video_next),
                        48.dp,
                        enabled = actions.hasNext,
                        onClick = actions.onNext
                    )
                }
                // Fullscreen: the seek bar hides and shows with the buttons; exit moves to the top.
                if (inFullScreen) SeekBarView(
                    player = player,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    textColor = Color.White,
                )
                Box(
                    modifier = Modifier
                        .align(if (inFullScreen) Alignment.TopEnd else Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
//                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = actions.onFullscreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (inFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = stringResource(if (inFullScreen) R.string.video_exit_fullscreen else R.string.video_fullscreen),
                        tint = Color.White,
                    )
                }
            }
        }
        if (player.buffering) CircularProgressIndicator(color = Color.White)
    }
}

@Composable
internal fun PlayerView(player: YouTubePlayerController, inFullScreen: Boolean, modifier: Modifier) {
    // One player view for the player screen and fullscreen: fullscreen holds it while open; on
    // close the player screen gets a new AndroidView (a kept one never re-adds the view).
    if (inFullScreen) DisposableEffect(player) {
        player.fullscreenHosts++
        onDispose { player.fullscreenHosts-- }
    }
    if (inFullScreen || player.fullscreenHosts == 0) AndroidView(
        factory = { player.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
        modifier = modifier
    )
}

/** YouTube only streams (its terms allow no saving): offline, say so over the player and poster. Call last. */
@Composable
internal fun OfflineNotice() {
    if (!rememberIsOnline()) Text(
        text = stringResource(R.string.video_needs_internet),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(12.dp),
        color = Color.White,
        textAlign = TextAlign.Center,
    )
}

/** [SeekBarView] for the YouTube player (videos, news videos, music). */
@Composable
internal fun SeekBarView(
    player: YouTubePlayerController,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified
) = SeekBarView(
    position = { player.position },
    duration = player.duration,
    onSeek = player::seekTo,
    modifier = modifier,
    loaded = { player.loaded },
    textColor = textColor,
)

/**
 * The app's seek bar (videos and Hören): thin track, progress and round thumb in the theme's
 * primary color, times below. Times in seconds; [position] and [loaded] (buffered share) are
 * lambdas so the ticking position redraws only this bar, not its caller.
 */
@Composable
internal fun SeekBarView(
    position: () -> Float,
    duration: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    loaded: () -> Float = { 0f },
    textColor: Color = Color.Unspecified
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val currentPosition by rememberUpdatedState(position)
    val primary = MaterialTheme.colorScheme.primary
    val colors = SliderDefaults.colors(
        thumbColor = primary,
        activeTrackColor = primary,
        inactiveTrackColor = Color.Gray.copy(alpha = 0.5f),
    )
    // The thumb/track overload needs a SliderState: rebuilt when the length is known, then fed
    // the play position every tick unless the user is dragging.
    val slider = remember(duration) {
        SliderState(trackRange = 0f..duration.coerceAtLeast(1f))
    }
    LaunchedEffect(slider) {
        snapshotFlow { currentPosition() }.collect { if (dragging == null) slider.value = it }
    }
    Column(modifier) {
        Slider(
            state = slider,
            onValueChange = { dragging = it; slider.value = it },
            onValueChangeFinished = { dragging?.let(onSeek); dragging = null },
            colors = colors,
            thumb = {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(primary, CircleShape)
                )
            },
            // Like YouTube: whole length, then the downloaded part, then the played part.
            track = { state: SliderState ->
                val played = (state.value / duration.coerceAtLeast(1f)).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.Gray.copy(alpha = 0.35f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(loaded().coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color.Gray.copy(alpha = 0.7f))
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(played)
                            .fillMaxHeight()
                            .background(primary)
                    )
                }
            },
            modifier = Modifier.height(20.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, start = 4.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = clock(dragging ?: currentPosition()),
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
            Text(
                text = clock(duration),
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
        }
    }
}

/** Landscape, without system bars; tap the video to show or hide the controls. */
@Composable
fun FullscreenPlayer(
    actions: PlayerActions,
    ended: Boolean,
    onNext: () -> Unit,
    onExit: () -> Unit
) {
    val activity = LocalActivity.current
    DisposableEffect(Unit) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { before?.let { activity.requestedOrientation = it } }
    }

    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // The dialog's own window (only reachable inside the Dialog): hide the system bars there.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
            onDispose { }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            val exitActions = PlayerActions(
                actions.player,
                actions.speed,
                actions.captions,
                actions.loop,
                actions.onSpeed,
                actions.onCaptions,
                actions.onLoop,
                actions.onPrevious,
                onNext,
                onExit,
                actions.hasPrevious,
                actions.hasNext,
                actions.poster,
            )
            PlayerSurface(
                actions = exitActions,
                ended = ended,
                modifier = Modifier.fillMaxSize(),
                inFullScreen = true
            )
        }
    }
}