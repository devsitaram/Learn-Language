package com.learn.deutsch.presentation.video

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.ai.VideoWord
import com.learn.deutsch.core.Language
import com.learn.deutsch.presentation.components.AppTextField
import com.learn.deutsch.presentation.components.LocalFullScreenContent
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.SmallSwitch
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.label
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * Videos tab. A light list screen (search, "Recommended for you", more videos, saved, history;
 * language, level and playback settings behind the ⚙ button) and a dark, full-screen player
 * screen (the app's navigation hides) with learning tools and the next video.
 */
@Composable
fun VideoRoute(vm: VideoViewModel, onSaveWord: (String, Language, String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = state.library.language
    val player = remember(language) { YouTubePlayerController(context, language.tag) }
    val latestVm by rememberUpdatedState(vm)
    player.onTick = { id, pos, dur, playing -> latestVm.onTick(id, pos, dur, playing) }
    player.onEnded = { latestVm.onEnded() }
    player.onError = { latestVm.onPlayerError() }
    DisposableEffect(player) { onDispose { player.destroy() } }
    // Pause when the app goes to the background; the position is already saved.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }

    val current = state.current
    // From the saved position (kept up to date every second), unless the video was finished.
    LaunchedEffect(player, current?.id) {
        current?.let { v ->
            val start = state.library.progress[v.id]?.takeIf { !it.completed }?.positionSec ?: 0
            player.load(v.id, start, state.autoplay)
        }
    }

    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var captions by rememberSaveable { mutableStateOf(CaptionMode.OFF) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    // A–B loop to replay a part: first tap marks A, second B, third clears.
    var loopA by remember { mutableStateOf<Float?>(null) }
    var loopB by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player.loads) { loopA = null; loopB = null }
    LaunchedEffect(player.position) {
        val a = loopA
        val b = loopB
        if (a != null && b != null && player.position >= b) player.seekTo(a)
    }
    val actions = PlayerActions(
        player = player,
        speed = speed,
        captions = captions,
        loop = when {
            loopB != null -> 2; loopA != null -> 1; else -> 0
        },
        onSpeed = { speed = it; player.setSpeed(it) },
        onCaptions = {
            captions = it
            player.setCaptions(
                languageCode = when (it) {
                    CaptionMode.OFF -> null
                    CaptionMode.ORIGINAL -> language.tag
                    CaptionMode.ENGLISH -> "en"
                }
            )
        },
        onLoop = {
            when {
                loopA == null -> loopA = player.position
                loopB == null -> loopB = player.position.coerceAtLeast((loopA ?: 0f) + 1f)
                else -> {
                    loopA = null; loopB = null
                }
            }
        },
        onPrevious = vm::previous,
        onNext = vm::next,
        onFullscreen = { fullscreen = !fullscreen },
    )
    val ended = state.ended && !state.library.autoNext

    // The player screen takes the whole window: the app's bottom bar and sub-tabs hide.
    val watching = state.watching && current != null
    val fullScreenContent = LocalFullScreenContent.current
    DisposableEffect(watching) {
        fullScreenContent.value = watching
        onDispose { fullScreenContent.value = false }
    }

    if (fullscreen) {
        FullscreenPlayer(actions, ended, vm::next) { fullscreen = false }
    }
    if (settingsOpen) {
        VideoSettingsSheet(
            library = state.library,
            actions = actions,
            onAutoNext = vm::setAutoNext,
            onClose = { l, lvl -> vm.setSelection(l, lvl); settingsOpen = false },
        )
    }

    if (watching) {
        val close = { player.pause(); vm.closePlayer() }
        BackHandler(onBack = close)
//        LernDeutschTheme() { // darkTheme = true
        Surface(modifier = Modifier.fillMaxSize()) {
            PlayerScreen(
                state = state,
                video = current,
                actions = actions,
                showView = !fullscreen,
                ended = ended,
                speakingId = tts.speakingId,
                vm = vm,
                onClose = close,
                onSaveWord = { w ->
                    onSaveWord(listOf(w.article, w.word).filter { it.isNotBlank() }
                        .joinToString(" "), language, w.english)
                },
            )
        }
//        }
    } else {
        BrowseScreen(
            state = state,
            vm = vm,
            onSettings = { settingsOpen = true },
            onPlay = { v ->
                // The first video is already loaded (cued) in the player: just start it.
                if (v.id == current?.id) player.play()
                vm.select(v)
            },
        )
    }
}

/** Everything the player controls need, shared by the player screen and fullscreen. */
private class PlayerActions(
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
)

// ---------------------------------------------------------------- list screen
@Composable
private fun BrowseScreen(
    state: VideoUiState,
    vm: VideoViewModel,
    onSettings: () -> Unit,
    onPlay: (LearningVideo) -> Unit
) {
    val lib = state.library
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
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

            AppTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_input"),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                placeholder = {
                    Text(
                        text = stringResource(R.string.video_search_hint),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "search video"
                    )
                },
                trailingIcon = clearTextIcon(state.query, onClear = vm::clearQuery),
            )

            state.error?.let { MessageBanner(message = state.error, onDismiss = vm::dismissError) }

            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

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
                    SectionTitle(stringResource(R.string.video_recommended))
                    RecommendedCard(
                        video = first,
                        thumb = state.thumbs[first.id],
                        progress = lib.progress[first.id],
                        later = first.id in lib.later,
                        onPlay = { onPlay(first) },
                        onLater = { vm.toggleLater(first) },
                    )
                    if (!state.aiChecked) {
                        Text(
                            text = stringResource(R.string.video_not_checked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (state.found.size > 1) SectionTitle(stringResource(R.string.video_more))
                    state.found.drop(1).forEach { v ->
                        VideoRow(
                            video = v,
                            thumb = state.thumbs[v.id],
                            progress = lib.progress[v.id]
                        ) { onPlay(v) }
                    }
                }

                else -> {
                    val videos = state.shown
                    if (videos.isEmpty() && !state.loading) {
                        Text(
                            stringResource(R.string.video_list_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    videos.forEach { v ->
                        VideoRow(
                            v,
                            state.thumbs[v.id],
                            lib.progress[v.id]
                        ) { onPlay(v) }
                    }
                }
            }
            Stats(lib) { vm.setQuery(it); vm.search() }
        }
    }
}

@Composable
private fun SelectionPill(
    modifier: Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun NothingFound(state: VideoUiState, onTopic: (String) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(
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

@Composable
private fun RecommendedCard(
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
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onPlay),
        ) {
            Thumbnail(thumb)
            RoundIcon(
                Icons.Default.PlayArrow,
                null,
                60.dp,
                Modifier.align(Alignment.Center),
                onClick = onPlay
            )
            DurationBadge(
                video, Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
            WatchedBar(video, progress, Modifier.align(Alignment.BottomStart))
        }
        Text(
            video.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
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
                Icon(Icons.Default.PlayArrow, null)
                Text(stringResource(R.string.video_play_now), Modifier.padding(start = 6.dp))
            }
            OutlinedIconButton(onClick = onLater, modifier = Modifier.size(42.dp)) {
                Icon(
                    if (later) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    stringResource(if (later) R.string.video_remove_later else R.string.video_later),
                )
            }
        }
    }
}

/** One video in a list: thumbnail, title, level · topic · length and a play button. */
@Composable
private fun VideoRow(
    video: LearningVideo,
    thumb: Bitmap?,
    progress: VideoProgress?,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Thumbnail(thumb)
            DurationBadge(
                video = video,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            )
            WatchedBar(video, progress, modifier = Modifier.align(Alignment.BottomStart))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = video.meta(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        FilledTonalIconButton(onClick = onPlay) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.video_play)
            )
        }
    }
}

@Composable
private fun Thumbnail(thumb: Bitmap?) {
    val image = remember(thumb) { thumb?.asImageBitmap() } ?: return
    Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun DurationBadge(video: LearningVideo, modifier: Modifier) {
    Text(
        text = clock(video.durationSec.toFloat()),
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
    )
}

/** How much of the video was watched, as a thin bar along the thumbnail's bottom. */
@Composable
private fun WatchedBar(video: LearningVideo, progress: VideoProgress?, modifier: Modifier) {
    if (progress == null || video.durationSec <= 0 || (progress.positionSec <= 0 && !progress.completed)) return
    LinearProgressIndicator(
        progress = { if (progress.completed) 1f else progress.positionSec.toFloat() / video.durationSec },
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp),
        drawStopIndicator = {},
    )
}

/** "A1 · Greetings · 8 min" */
@Composable
private fun LearningVideo.meta(): String =
    listOfNotNull(
        level?.takeIf { it != CefrLevel.MORE }?.label,
        topic.takeIf { it.isNotBlank() },
        stringResource(R.string.video_minutes, (durationSec + 59) / 60)
    )
        .joinToString(" · ")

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

// ---------------------------------------------------------------- settings
/** ⚙: language, level, subtitles, speed and autoplay. Language and level apply when closed (one search). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoSettingsSheet(
    library: VideoLibrary,
    actions: PlayerActions,
    onAutoNext: (Boolean) -> Unit,
    onClose: (Language, CefrLevel) -> Unit,
) {
    var language by remember { mutableStateOf(library.language) }
    var level by remember { mutableStateOf(library.level) }
    ModalBottomSheet(onDismissRequest = { onClose(language, level) }) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.video_settings),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            SettingLabel(R.string.video_settings_language)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Language.GERMAN, Language.ENGLISH).forEach { l ->
                    FilterChip(
                        selected = language == l,
                        onClick = { language = l },
                        label = { Text(l.label()) })
                }
            }
            SettingLabel(R.string.video_settings_level)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CefrLevel.entries.forEach { l ->
                    FilterChip(
                        selected = level == l,
                        onClick = { level = l },
                        label = { Text(l.title()) })
                }
            }
            SettingLabel(R.string.video_captions)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptionMode.entries.forEach { m ->
                    FilterChip(
                        selected = actions.captions == m,
                        onClick = { actions.onCaptions(m) },
                        label = { Text(stringResource(m.label())) })
                }
            }
            SettingLabel(R.string.video_settings_speed)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SPEEDS.forEach { s ->
                    FilterChip(
                        selected = actions.speed == s,
                        onClick = { actions.onSpeed(s) },
                        label = { Text("${s}x") })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = stringResource(R.string.video_autonext), modifier = Modifier.weight(1f))
                Switch(library.autoNext, onAutoNext)
            }
            Button(
                onClick = { onClose(language, level) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(text = stringResource(R.string.video_done))
            }
        }
    }
}

@Composable
private fun SettingLabel(id: Int) =
    Text(
        text = stringResource(id),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

/** "A1 · Beginner" */
@Composable
private fun CefrLevel.title(): String {
    val name = stringResource(
        when (this) {
            CefrLevel.A1 -> R.string.video_level_a1
            CefrLevel.A2 -> R.string.video_level_a2
            CefrLevel.B1 -> R.string.video_level_b1
            CefrLevel.B2 -> R.string.video_level_b2
            CefrLevel.C1 -> R.string.video_level_c1
            CefrLevel.C2 -> R.string.video_level_c2
            CefrLevel.MORE -> R.string.video_level_more
        }
    )
    return if (this == CefrLevel.MORE) name else "$label $name"
}

private fun CaptionMode.label() = when (this) {
    CaptionMode.OFF -> R.string.video_captions_off
    CaptionMode.ORIGINAL -> R.string.video_captions_original
    CaptionMode.ENGLISH -> R.string.video_captions_english
}

private fun VideoList.label() = when (this) {
    VideoList.FOUND -> R.string.video_list_found
    VideoList.FAVORITES -> R.string.video_list_favorites
    VideoList.LATER -> R.string.video_list_later
    VideoList.RECENT -> R.string.video_list_recent
}

// ---------------------------------------------------------------- player screen
@Composable
private fun PlayerScreen(
    state: VideoUiState,
    video: LearningVideo,
    actions: PlayerActions,
    showView: Boolean,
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
                    contentDescription = stringResource(R.string.video_close)
                )
            }
            Text(
                text = video.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MoreMenu(video, state.library, actions, vm)
        }
        HorizontalDivider()
        val surface: @Composable ColumnScope.() -> Unit = {
            PlayerSurface(
                actions, showView, ended, modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            SeekBarView(player = actions.player, modifier = Modifier.padding(horizontal = 16.dp))
            ToolBar(actions = actions, modifier = Modifier.padding(horizontal = 16.dp))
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

@Composable
private fun MoreMenu(
    video: LearningVideo,
    library: VideoLibrary,
    actions: PlayerActions,
    vm: VideoViewModel
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.video_more_options)
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val favorite = video.id in library.favorites
            val later = video.id in library.later
            DropdownMenuItem(
                text = { Text(text = stringResource(if (favorite) R.string.video_unfavorite else R.string.video_favorite)) },
                leadingIcon = {
                    Icon(
                        if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        null
                    )
                },
                onClick = { vm.toggleFavorite(video); open = false },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(if (later) R.string.video_remove_later else R.string.video_later)) },
                leadingIcon = {
                    Icon(
                        if (later) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        null
                    )
                },
                onClick = { vm.toggleLater(video); open = false },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.video_repeat)) },
                leadingIcon = { Icon(Icons.Default.Replay, null) },
                onClick = { actions.player.seekTo(0f); actions.player.play(); open = false },
            )
        }
    }
}

/**
 * The video with its controls on top: previous, back 10 s, play/pause, forward 10 s, next and
 * fullscreen. They hide 3 s after a tap while playing; a tap shows them again.
 */
@Composable
private fun PlayerSurface(
    actions: PlayerActions,
    showView: Boolean,
    ended: Boolean,
    modifier: Modifier,
    inFullscreen: Boolean = false
) {
    val player = actions.player
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(visible, player.playing) {
        if (visible && player.playing) {
            delay(2.seconds)
            visible = false
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
//        if (showView) {
        PlayerView(player = player, modifier = Modifier.fillMaxSize())
//        }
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
            visible = visible || !player.playing,
            modifier = Modifier.matchParentSize(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Previous/next only in fullscreen; the player screen has the Next video card.
                    if (inFullscreen) RoundIcon(
                        Icons.Default.SkipPrevious,
                        stringResource(R.string.video_previous),
                        40.dp,
                        onClick = actions.onPrevious
                    )
                    RoundIcon(
                        Icons.Default.Replay10,
                        stringResource(R.string.video_rewind),
                        48.dp
                    ) { player.seekBy(-10f) }
                    when {
                        ended -> RoundIcon(
                            Icons.Default.SkipNext,
                            stringResource(R.string.video_next_up),
                            64.dp,
                            onClick = actions.onNext
                        )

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
                    if (inFullscreen) RoundIcon(
                        Icons.Default.SkipNext,
                        stringResource(R.string.video_next),
                        40.dp,
                        onClick = actions.onNext
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = actions.onFullscreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (inFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = stringResource(if (inFullscreen) R.string.video_exit_fullscreen else R.string.video_fullscreen),
                        tint = Color.White,
                    )
                }
            }
        }
        if (player.buffering) CircularProgressIndicator(color = Color.White)
    }
}

/** A white icon on a dark circle, for use over video and thumbnails. */
@Composable
private fun RoundIcon(
    icon: ImageVector,
    description: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, Modifier.size(size * 0.55f), tint = Color.White) }
}

@Composable
private fun PlayerView(player: YouTubePlayerController, modifier: Modifier) {
    // One WebView for the player screen and fullscreen: moved to whichever is shown.
    AndroidView(
        factory = { player.webView.also { (it.parent as? ViewGroup)?.removeView(it) } },
        modifier = modifier
    )
}


/** Thin track, progress and round thumb in the theme's primary color, times below. */
@Composable
private fun SeekBarView(
    player: YouTubePlayerController,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val colors = SliderDefaults.colors(
        thumbColor = primary,
        activeTrackColor = primary,
        inactiveTrackColor = Color.Gray.copy(alpha = 0.5f),
    )
    // The thumb/track overload needs a SliderState: rebuilt when the length is known, then fed
    // the play position every tick unless the user is dragging.
    val slider = remember(player.duration) {
        SliderState(trackRange = 0f..player.duration.coerceAtLeast(1f))
    }
    if (dragging == null) slider.value = player.position
    Column(modifier) {
        Slider(
            state = slider,
            onValueChange = { dragging = it; slider.value = it },
            onValueChangeFinished = { dragging?.let(player::seekTo); dragging = null },
            colors = colors,
            thumb = {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(primary, CircleShape)
                )
            },
            track = { state: SliderState ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier.height(4.dp),
                    colors = colors,
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp,
                )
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
                text = clock(dragging ?: player.position),
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
            Text(
                text = clock(player.duration),
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
        }
    }
}

/** Subtitles · Speed · Translate (English subtitles) · Fullscreen. */
@Composable
private fun ToolBar(actions: PlayerActions, modifier: Modifier) {
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(vertical = 4.dp)) {
            ToolButton(
                Icons.Default.ClosedCaption,
                stringResource(R.string.video_captions),
                actions.captions == CaptionMode.ORIGINAL
            ) {
                actions.onCaptions(if (actions.captions == CaptionMode.ORIGINAL) CaptionMode.OFF else CaptionMode.ORIGINAL)
            }
            var speedOpen by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f)) {
                ToolButton(
                    Icons.Default.Speed,
                    "${actions.speed}x",
                    actions.speed != 1f,
                    modifier = Modifier
                ) { speedOpen = true }
                DropdownMenu(expanded = speedOpen, onDismissRequest = { speedOpen = false }) {
                    SPEEDS.forEach { s ->
                        DropdownMenuItem(
                            text = { Text("${s}x") },
                            onClick = { actions.onSpeed(s); speedOpen = false })
                    }
                }
            }
            ToolButton(
                Icons.Default.Translate,
                stringResource(R.string.video_translate),
                actions.captions == CaptionMode.ENGLISH
            ) {
                actions.onCaptions(if (actions.captions == CaptionMode.ENGLISH) CaptionMode.OFF else CaptionMode.ENGLISH)
            }
            ToolButton(
                Icons.Default.Fullscreen,
                stringResource(R.string.video_fullscreen),
                false,
                onClick = actions.onFullscreen
            )
        }
    }
}

@Composable
private fun RowScope.ToolButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit
) = ToolButton(icon, label, on, Modifier.weight(1f), onClick)

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = color)
        Text(
            text = label,
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1
        )
    }
}

/** Repeat a part (A–B loop), the video's words, and the AI's explanation of the video. */
@Composable
private fun LearningTools(
    state: VideoUiState,
    video: LearningVideo,
    actions: PlayerActions,
    speakingId: String?,
    vm: VideoViewModel,
    onSaveWord: (VideoWord) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    var explain by rememberSaveable(video.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.video_tools),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    style = MaterialTheme.typography.titleMedium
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
                    actions.loop > 0,
                    onClick = actions.onLoop,
                )
                ToolTile(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    stringResource(R.string.video_words),
                    state.words != null
                ) {
                    if (state.words == null && !state.wordsLoading) vm.loadWords()
                }
                ToolTile(
                    icon = Icons.Default.Psychology,
                    stringResource(R.string.video_explain),
                    explain
                ) { explain = !explain }
            }
            if (state.wordsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.words?.let { Words(it, speakingId, vm::speak, onSaveWord) }
            if (explain) Explanation(video)
        }
    }
}

@Composable
private fun RowScope.ToolTile(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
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
                    Icons.Default.Verified,
                    null,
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
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.video_next_title),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    style = MaterialTheme.typography.titleMedium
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

/** Landscape, without system bars; tap the video to show or hide the controls. */
@Composable
private fun FullscreenPlayer(
    actions: PlayerActions,
    ended: Boolean,
    onNext: () -> Unit,
    onExit: () -> Unit
) {
    val activity = LocalActivity.current
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(Unit) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.let {
            WindowCompat.getInsetsController(it, it.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        onDispose { before?.let { activity.requestedOrientation = it } }
    }

    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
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
            )
            PlayerSurface(
                actions = exitActions,
                showView = true,
                ended = ended,
                modifier = Modifier.fillMaxSize(),
                inFullscreen = true
            )
            SeekBarView(
                player = actions.player,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                textColor = Color.White,
            )
        }
    }
}

/** 75 s → "1:15"; 3700 s → "1:01:40". */
internal fun clock(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(
        s / 3600,
        s / 60 % 60,
        s % 60
    ) else "%d:%02d".format(s / 60, s % 60)
}
