package com.learn.deutsch.presentation.video

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.learn.deutsch.presentation.components.DropdownButton
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.SmallSwitch
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.label

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** Videos tab: learning videos for the chosen language and level, one at a time. */
@Composable
fun VideoRoute(vm: VideoViewModel, onSaveWord: (String, Language, String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = state.library.language
    val player = remember(language) { YouTubePlayerController(context, language.tag) }
    val latestVm by rememberUpdatedState(vm)
    player.onTick = { pos, dur, playing -> latestVm.onTick(pos, dur, playing) }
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
    // A–B loop to replay a section: first tap marks A, second B, third clears.
    var loopA by remember { mutableStateOf<Float?>(null) }
    var loopB by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player.loads) { loopA = null; loopB = null }
    LaunchedEffect(player.position) {
        val a = loopA
        val b = loopB
        if (a != null && b != null && player.position >= b) player.seekTo(a)
    }
    val controls = PlayerActions(
        player = player,
        speed = speed,
        captions = captions,
        loop = when { loopB != null -> 2; loopA != null -> 1; else -> 0 },
        onSpeed = { speed = it; player.setSpeed(it) },
        onCaptions = {
            captions = it
            player.setCaptions(
                when (it) {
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
                else -> { loopA = null; loopB = null }
            }
        },
        onPrevious = vm::previous,
        onNext = vm::next,
        onFullscreen = { fullscreen = !fullscreen },
    )

    if (fullscreen) FullscreenPlayer(controls) { fullscreen = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        val playerPane: @Composable () -> Unit = {
            if (current != null) {
                PlayerBox(controls, showView = !fullscreen, ended = state.ended && !state.library.autoNext, onNext = vm::next)
                Controls(controls)
                VideoInfo(
                    video = current,
                    library = state.library,
                    words = state.words,
                    wordsLoading = state.wordsLoading,
                    speakingId = tts.speakingId,
                    onFavorite = { vm.toggleFavorite(current) },
                    onLater = { vm.toggleLater(current) },
                    onAutoNext = vm::setAutoNext,
                    onWords = vm::loadWords,
                    onSpeak = vm::speak,
                    onSaveWord = { w -> onSaveWord(listOf(w.article, w.word).filter { it.isNotBlank() }.joinToString(" "), language, w.english) },
                )
            }
        }
        val listPane: @Composable () -> Unit = {
            Stats(state.library, onTopic = { vm.setQuery(it); vm.search() })
            VideoLists(state, onSelect = { vm.select(it) }, onList = vm::showList, onTopic = { vm.setQuery(it); vm.search() })
        }
        Column(Modifier.fillMaxSize()) {
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1.3f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Header(state, vm)
                        playerPane()
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        listPane()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Header(state, vm)
                    playerPane()
                    listPane()
                }
            }
        }
    }
}

/** Everything the player controls need, shared by the inline and the fullscreen player. */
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

@Composable
private fun Header(state: VideoUiState, vm: VideoViewModel) {
    Text(stringResource(R.string.video_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Language.GERMAN, Language.ENGLISH).forEach { l ->
            FilterChip(selected = state.library.language == l, onClick = { vm.setLanguage(l) }, label = { Text(l.label()) })
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CefrLevel.entries.forEach { lvl ->
            FilterChip(
                selected = state.library.level == lvl,
                onClick = { vm.setLevel(lvl) },
                label = { Text(if (lvl == CefrLevel.MORE) stringResource(R.string.video_level_more) else lvl.label) },
            )
        }
    }
    if (!state.configured) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.video_not_configured_title), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.video_not_configured), style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    OutlinedTextField(
        value = state.query,
        onValueChange = vm::setQuery,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.video_search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = clearTextIcon(state.query, onClear = vm::clearQuery),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { vm.search() }),
    )
    MessageBanner(state.error, onDismiss = vm::dismissError)
    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
}

/** The 16:9 player. While fullscreen the WebView is shown there instead, so here only black. */
@Composable
private fun PlayerBox(actions: PlayerActions, showView: Boolean, ended: Boolean, onNext: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        if (showView) PlayerView(actions.player, Modifier.fillMaxSize())
        if (actions.player.buffering) CircularProgressIndicator(color = Color.White)
        if (ended) {
            FilledIconButton(onClick = onNext, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Default.SkipNext, stringResource(R.string.video_next_up), Modifier.size(36.dp))
            }
        }
    }
}

@Composable
private fun PlayerView(player: YouTubePlayerController, modifier: Modifier) {
    // One WebView for the inline and the fullscreen player: moved to whichever is shown.
    AndroidView(factory = { player.webView.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = modifier)
}

@Composable
private fun Controls(actions: PlayerActions, onDark: Boolean = false) {
    val player = actions.player
    val tint = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface
    Column {
        var dragging by remember { mutableStateOf<Float?>(null) }
        Slider(
            value = dragging ?: player.position,
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let(player::seekTo); dragging = null },
            valueRange = 0f..player.duration.coerceAtLeast(1f),
            modifier = Modifier.height(28.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(clock(dragging ?: player.position), style = MaterialTheme.typography.labelSmall, color = tint)
            Spacer(Modifier.weight(1f))
            Text(clock(player.duration), style = MaterialTheme.typography.labelSmall, color = tint)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions.onPrevious) { Icon(Icons.Default.SkipPrevious, stringResource(R.string.video_previous), tint = tint) }
            IconButton(onClick = { player.seekBy(-10f) }) { Icon(Icons.Default.Replay10, stringResource(R.string.video_rewind), tint = tint) }
            FilledIconButton(onClick = player::toggle, modifier = Modifier.size(52.dp)) {
                Icon(
                    if (player.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    stringResource(if (player.playing) R.string.video_pause else R.string.video_play),
                    Modifier.size(32.dp),
                )
            }
            IconButton(onClick = { player.seekBy(10f) }) { Icon(Icons.Default.Forward10, stringResource(R.string.video_forward), tint = tint) }
            IconButton(onClick = actions.onNext) { Icon(Icons.Default.SkipNext, stringResource(R.string.video_next), tint = tint) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            var speedOpen by remember { mutableStateOf(false) }
            Box {
                DropdownButton("${actions.speed}x") { speedOpen = true }
                DropdownMenu(expanded = speedOpen, onDismissRequest = { speedOpen = false }) {
                    SPEEDS.forEach { s -> DropdownMenuItem(text = { Text("${s}x") }, onClick = { actions.onSpeed(s); speedOpen = false }) }
                }
            }
            var ccOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { ccOpen = true }) {
                    Icon(
                        if (actions.captions == CaptionMode.OFF) Icons.Default.ClosedCaptionDisabled else Icons.Default.ClosedCaption,
                        stringResource(R.string.video_captions),
                        tint = tint,
                    )
                }
                DropdownMenu(expanded = ccOpen, onDismissRequest = { ccOpen = false }) {
                    CaptionMode.entries.forEach { mode ->
                        DropdownMenuItem(text = { Text(stringResource(mode.label())) }, onClick = { actions.onCaptions(mode); ccOpen = false })
                    }
                }
            }
            TextButton(onClick = actions.onLoop) {
                Icon(Icons.Default.RepeatOne, null, tint = tint)
                Text(
                    stringResource(when (actions.loop) { 0 -> R.string.video_loop; 1 -> R.string.video_loop_a; else -> R.string.video_loop_ab }),
                    Modifier.padding(start = 4.dp),
                    color = tint,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            IconButton(onClick = { player.seekTo(0f); player.play() }) { Icon(Icons.Default.Replay, stringResource(R.string.video_repeat), tint = tint) }
            IconButton(onClick = actions.onFullscreen) {
                Icon(
                    if (onDark) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    stringResource(if (onDark) R.string.video_exit_fullscreen else R.string.video_fullscreen),
                    tint = tint,
                )
            }
        }
    }
}

private fun CaptionMode.label() = when (this) {
    CaptionMode.OFF -> R.string.video_captions_off
    CaptionMode.ORIGINAL -> R.string.video_captions_original
    CaptionMode.ENGLISH -> R.string.video_captions_english
}

/** Landscape, without system bars; tap the video area to show or hide the controls. */
@Composable
private fun FullscreenPlayer(actions: PlayerActions, onExit: () -> Unit) {
    Dialog(onDismissRequest = onExit, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val activity = LocalActivity.current
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(Unit) {
            val before = activity?.requestedOrientation
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
            onDispose { before?.let { activity.requestedOrientation = it } }
        }
        var showControls by remember { mutableStateOf(true) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PlayerView(actions.player, Modifier.fillMaxSize())
            // Over the WebView, which would otherwise take the tap.
            Box(Modifier.fillMaxSize().clickable { showControls = !showControls })
            if (showControls) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp)) {
                    Controls(actions.copyWith(onFullscreen = onExit), onDark = true)
                }
            }
        }
    }
}

private fun PlayerActions.copyWith(onFullscreen: () -> Unit) =
    PlayerActions(player, speed, captions, loop, onSpeed, onCaptions, onLoop, onPrevious, onNext, onFullscreen)

@Composable
private fun VideoInfo(
    video: LearningVideo,
    library: VideoLibrary,
    words: List<VideoWord>?,
    wordsLoading: Boolean,
    speakingId: String?,
    onFavorite: () -> Unit,
    onLater: () -> Unit,
    onAutoNext: (Boolean) -> Unit,
    onWords: () -> Unit,
    onSpeak: (String) -> Unit,
    onSaveWord: (VideoWord) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            listOfNotNull(
                video.channel,
                clock(video.durationSec.toFloat()),
                video.language.label(),
                video.level?.let { if (it == CefrLevel.MORE) null else it.label },
                video.topic,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (video.why.isNotBlank()) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Verified, null, Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.video_why, video.why), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        var expanded by rememberSaveable(video.id) { mutableStateOf(false) }
        if (video.description.isNotBlank()) {
            Text(
                video.description,
                Modifier.clickable { expanded = !expanded },
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            val favorite = video.id in library.favorites
            val later = video.id in library.later
            AssistChip(
                onClick = onFavorite,
                label = { Text(stringResource(if (favorite) R.string.video_unfavorite else R.string.video_favorite)) },
                leadingIcon = { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, Modifier.size(18.dp)) },
            )
            AssistChip(
                onClick = onLater,
                label = { Text(stringResource(if (later) R.string.video_remove_later else R.string.video_later)) },
                leadingIcon = { Icon(if (later) Icons.Default.WatchLater else Icons.Outlined.WatchLater, null, Modifier.size(18.dp)) },
            )
            AssistChip(onClick = onWords, label = { Text(stringResource(R.string.video_words)) }, enabled = !wordsLoading)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.video_autonext), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            SmallSwitch(library.autoNext, onAutoNext)
        }
        if (wordsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        words?.let { Words(it, speakingId, onSpeak, onSaveWord) }
    }
}

@Composable
private fun Words(words: List<VideoWord>, speakingId: String?, onSpeak: (String) -> Unit, onSave: (VideoWord) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.video_words), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.video_words_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (words.isEmpty()) Text(stringResource(R.string.video_list_empty))
            words.forEach { w ->
                val shown = listOf(w.article, w.word).filter { it.isNotBlank() }.joinToString(" ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("$shown — ${w.english}", fontWeight = FontWeight.Medium)
                        if (w.example.isNotBlank()) Text(w.example, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onSpeak(shown) }) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            stringResource(R.string.video_listen),
                            tint = if (speakingId?.endsWith(shown) == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onSave(w) }) { Icon(Icons.Default.BookmarkAdd, stringResource(R.string.video_save_word)) }
                }
            }
        }
    }
}

@Composable
private fun Stats(library: VideoLibrary, onTopic: (String) -> Unit) {
    Text(
        stringResource(R.string.video_stats, library.watchedCount, clock(library.totalSec.toFloat()), library.completedCount),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (library.topics.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.video_recent_topics), style = MaterialTheme.typography.labelMedium)
            library.topics.take(6).forEach { AssistChip(onClick = { onTopic(it) }, label = { Text(it) }) }
        }
    }
}

@Composable
private fun VideoLists(state: VideoUiState, onSelect: (LearningVideo) -> Unit, onList: (VideoList) -> Unit, onTopic: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoList.entries.forEach { l ->
            FilterChip(selected = state.list == l, onClick = { onList(l) }, label = { Text(stringResource(l.label())) })
        }
    }
    if (state.list == VideoList.FOUND && !state.aiChecked && state.found.isNotEmpty()) {
        Text(stringResource(R.string.video_not_checked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (state.list == VideoList.FOUND && state.nothingFound) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.video_nothing_found, stringResource(state.library.language.nameRes)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.suggestions.forEach { AssistChip(onClick = { onTopic(it) }, label = { Text(it) }) }
                }
            }
        }
        return
    }
    val videos = state.shown
    if (videos.isEmpty() && !state.loading) Text(stringResource(R.string.video_list_empty), style = MaterialTheme.typography.bodyMedium)
    videos.forEach { v ->
        VideoItem(v, state.thumbs[v.id], state.library.progress[v.id], selected = v.id == state.current?.id) { onSelect(v) }
    }
}

private fun VideoList.label() = when (this) {
    VideoList.FOUND -> R.string.video_list_found
    VideoList.RECENT -> R.string.video_list_recent
    VideoList.FAVORITES -> R.string.video_list_favorites
    VideoList.LATER -> R.string.video_list_later
}

@Composable
private fun VideoItem(video: LearningVideo, thumb: android.graphics.Bitmap?, progress: VideoProgress?, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Row(
        Modifier.fillMaxWidth().background(bg, MaterialTheme.shapes.small).clickable(onClick = onClick).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.width(128.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)) {
                val image = remember(thumb) { thumb?.asImageBitmap() }
                if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            if (progress != null && video.durationSec > 0 && (progress.positionSec > 0 || progress.completed)) {
                LinearProgressIndicator(
                    progress = { if (progress.completed) 1f else progress.positionSec.toFloat() / video.durationSec },
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(video.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(video.level?.label, clock(video.durationSec.toFloat()), video.channel).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                video.why.ifBlank { video.description },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 75 s → "1:15"; 3700 s → "1:01:40". */
internal fun clock(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
