package com.learn.deutsch.features.dashboard.media.video

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.video.playerscreen.FullscreenPlayer
import com.learn.deutsch.features.dashboard.media.video.playerscreen.PlayerActions
import com.learn.deutsch.features.dashboard.media.video.playerscreen.PlayerScreen
import com.learn.deutsch.features.dashboard.media.video.playerscreen.ShortsPlayer
import com.learn.deutsch.features.dashboard.media.video.playerscreen.YouTubePlayerController
import com.learn.deutsch.features.dashboard.media.video.videoDetails.BrowseScreen
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.components.label
import com.learn.deutsch.utils.core.Language

/**
 * Videos tab. A light list screen (search, "Recommended for you", more videos, saved, history;
 * language, level and playback settings behind the ⚙ button) and a dark, full-screen player
 * screen (the app's navigation hides) with learning tools and the next video.
 */
@Composable
fun VideoRoute(
    vm: VideoViewModel,
    onSaveWord: (String, Language, String) -> Unit,
    /** The Media header's ⚙ button: language, level and playback settings. */
    settingsOpen: Boolean,
    onCloseSettings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = state.library.language
    val player = remember(language) { YouTubePlayerController(context, language.tag) }
    val latestVm by rememberUpdatedState(vm)
    player.onTick = { id, pos, dur, playing -> latestVm.onTick(id, pos, dur, playing) }
    val shorts = state.list == VideoList.SHORTS
    player.onEnded = { latestVm.onEnded() }
    player.onError = { latestVm.onPlayerError() }
    DisposableEffect(player) { onDispose { player.destroy() } }
    // Pause when the app goes to the background; the position is already saved.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }

    val current = state.current
    // Video plays only on the player screen (fullscreen is part of it, so it stays true there).
    val watching = state.watching && current != null
    // From the saved position (kept up to date every second), unless the video was finished.
    // On the list it is only cued: autoplay stays true after a played video, so it alone isn't enough.
    // Shorts play in ShortsPlayer's own players.
    LaunchedEffect(player, current?.id, shorts) {
        if (!shorts) current?.let { v ->
            val start = state.library.progress[v.id]?.takeIf { !it.completed }?.positionSec ?: 0
            player.load(v.id, start, play = state.autoplay && state.watching)
        }
    }
    // Leaving the player screen (back, close, another list) always stops the sound.
    LaunchedEffect(player, watching) { if (!watching) player.pause() }

    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var captions by rememberSaveable { mutableStateOf(CaptionMode.OFF) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    // Moving the WebView between the fullscreen window and the screen pauses it: play on if it was playing.
    var resume by remember { mutableStateOf(false) }
    val setFullscreen = { on: Boolean -> resume = player.playing; fullscreen = on }
    LaunchedEffect(fullscreen) {
        if (resume) {
            delay(500.milliseconds) // until the view is in its new window
            if (!player.playing) player.play()
            resume = false
        }
    }
    // A–B loop to replay a part: first tap marks A, second B, third clears.
    var loopA by remember { mutableStateOf<Float?>(null) }
    var loopB by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player.loads) { loopA = null; loopB = null }
    // Watched outside composition: reading player.position here would redraw the whole tab 10×/s.
    LaunchedEffect(player) {
        snapshotFlow { player.position }.collect { pos ->
            val a = loopA
            val b = loopB
            if (a != null && b != null && pos >= b) player.seekTo(a)
        }
    }
    val thumb = current?.let { state.thumbs[it.id] }
    val poster = remember(thumb) { thumb?.asImageBitmap() }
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
        onFullscreen = { setFullscreen(!fullscreen) },
        hasPrevious = state.hasPrevious,
        hasNext = state.hasNext,
        poster = poster,
    )
    val ended = state.ended && !state.library.autoNext

    // The player screen takes the whole window: the app's bottom bar and sub-tabs hide.
    val fullScreenContent = LocalFullScreenContent.current
    DisposableEffect(watching) {
        fullScreenContent.value = watching
        onDispose { fullScreenContent.value = false }
    }

    if (fullscreen) {
        FullscreenPlayer(actions, ended, vm::next) { setFullscreen(false) }
    }
    if (settingsOpen) {
        VideoSettingsSheet(
            library = state.library,
            actions = actions,
            onAutoNext = vm::setAutoNext,
            onClose = { l, lvl -> vm.setSelection(l, lvl); onCloseSettings() },
        )
    }

    if (watching) {
        val close = { player.pause(); vm.closePlayer() }
        BackHandler(onBack = close)
        if (shorts) {
            ShortsPlayer(
                videos = state.shorts,
                current = current,
                thumbs = state.thumbs,
                library = state.library,
                actions = actions,
                vm = vm,
                onSelect = { vm.select(it) },
                onMore = vm::moreShorts,
                onClose = close,
            )
        } else Surface(modifier = Modifier.fillMaxSize()) {
            PlayerScreen(
                state = state,
                video = current,
                actions = actions,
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
    } else {
        BrowseScreen(
            state = state,
            vm = vm,
            onPlay = { v ->
                // The first video is already loaded (cued) in the player: just start it.
                if (v.id == current?.id) player.play()
                vm.select(v)
            },
        )
    }
}

// shared by list and player screens
/** One video in a list: thumbnail, title, level · topic · length and a play button. */
@Composable
fun VideoRow(
    video: LearningVideo,
    thumb: Bitmap?,
    progress: VideoProgress?,
    onRemove: (() -> Unit)? = null,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onPlay),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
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
        Column(modifier = Modifier
            .weight(1f)
            .padding(start = 8.dp)) {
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
        // Together, without the row's spacing: each button already has a 48 dp touch area.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onRemove != null) IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    modifier = Modifier.size(20.dp)
                )
            }
            FilledTonalIconButton(onClick = onPlay) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.video_play),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun Thumbnail(thumb: Bitmap?) {
    val image = remember(thumb) { thumb?.asImageBitmap() } ?: return
    Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
fun DurationBadge(video: LearningVideo, modifier: Modifier) {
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
fun WatchedBar(video: LearningVideo, progress: VideoProgress?, modifier: Modifier) {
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
fun LearningVideo.meta(): String =
    listOfNotNull(
        level?.takeIf { it != CefrLevel.MORE }?.label,
        topic.takeIf { it.isNotBlank() },
        stringResource(R.string.video_minutes, (durationSec + 59) / 60)
    )
        .joinToString(" · ")

/** A white icon on a dark circle, for use over video and thumbnails; faded and not clickable when not [enabled]. */
@Composable
fun RoundIcon(
    icon: ImageVector,
    description: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, Modifier.size(size * 0.6f), tint = Color.White.copy(alpha = if (enabled) 1f else 0.38f)) }
}

/** "A1 · Beginner" */
@Composable
fun CefrLevel.title(): String {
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

/** 75 s → "1:15"; 3700 s → "1:01:40". */
internal fun clock(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(
        s / 3600,
        s / 60 % 60,
        s % 60
    ) else "%d:%02d".format(s / 60, s % 60)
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
    // About half the window for the settings: the sheet never covers the whole screen.
    val maxSettings = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.45f
    ModalBottomSheet(
        onDismissRequest = { onClose(language, level) },
        // Only open or closed: a half-open step would leave the pinned Done button below the screen edge.
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        val scroll = rememberScrollState()
        // Settings scroll (scrollbar on the right); Done stays pinned below them.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .heightIn(max = maxSettings)
                .scrollbar(scroll, MaterialTheme.colorScheme.outline)
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
//            SettingLabel(R.string.video_settings_speed)
//            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
//                SPEEDS.forEach { s ->
//                    FilterChip(
//                        selected = actions.speed == s,
//                        onClick = { actions.onSpeed(s) },
//                        label = { Text("${s}x") })
//                }
//            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = stringResource(R.string.video_autonext), modifier = Modifier.weight(1f))
                Switch(library.autoNext, onAutoNext)
            }
        }
        Button(
            onClick = { onClose(language, level) },
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .padding(top = 12.dp, bottom = 24.dp)
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Text(text = stringResource(R.string.video_done))
        }
    }
}

/** A thin thumb on the right edge showing where [state] is scrolled; nothing when all content fits. */
private fun Modifier.scrollbar(state: ScrollState, color: Color) = drawWithContent {
    drawContent()
    if (state.maxValue == 0 || state.maxValue == Int.MAX_VALUE) return@drawWithContent
    val viewport = size.height
    val thumb = (viewport * viewport / (viewport + state.maxValue)).coerceAtLeast(24.dp.toPx())
    val top = (viewport - thumb) * state.value / state.maxValue
    val width = 4.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width - width - 4.dp.toPx(), top),
        size = Size(width, thumb),
        cornerRadius = CornerRadius(width / 2),
    )
}

@Composable
private fun SettingLabel(id: Int) =
    Text(
        text = stringResource(id),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold
    )

private fun CaptionMode.label() = when (this) {
    CaptionMode.OFF -> R.string.video_captions_off
    CaptionMode.ORIGINAL -> R.string.video_captions_original
    CaptionMode.ENGLISH -> R.string.video_captions_english
}
