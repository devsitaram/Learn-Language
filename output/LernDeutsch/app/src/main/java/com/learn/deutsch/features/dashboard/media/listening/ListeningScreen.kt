package com.learn.deutsch.features.dashboard.media.listening

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.learn.deutsch.R
import com.learn.deutsch.features.assistants.rememberShimmerBrush
import com.learn.deutsch.features.dashboard.media.history.group
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsVideo
import com.learn.deutsch.features.dashboard.media.newsArticles.SmallFloatingActionButtonView
import com.learn.deutsch.features.dashboard.media.newsArticles.VideoPlayer
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import com.learn.deutsch.features.dashboard.media.video.clock
import com.learn.deutsch.features.dashboard.media.video.playerscreen.SeekBarView
import com.learn.deutsch.features.dashboard.media.video.title
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import com.learn.deutsch.utils.core.asString
import com.learn.deutsch.utils.noRippleClickable

/** Media → Hören: the list (with filters sheet), the audio player, or music in the YouTube player. */
@Composable
fun ListeningRoute(vm: ListeningViewModel, filtersOpen: Boolean, onCloseFilters: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val video = state.video
    val inside = video != null || state.playerOpen
    val fullScreen = LocalFullScreenContent.current
    DisposableEffect(inside) {
        fullScreen.value = inside
        onDispose { fullScreen.value = false }
    }
    BackHandler(enabled = inside) { if (video != null) vm.closeVideo() else vm.closePlayer() }
    MessageBanner(state.notice, vm::clearNotice)
    val snack = rememberSnackbarDispatcher()
    val info = state.info?.asString()
    LaunchedEffect(info) {
        if (info != null) {
            snack(AppSnackbarMessage(info, SnackbarTone.SUCCESS)); vm.clearInfo()
        }
    }
    Surface(Modifier.fillMaxSize()) {
        when {
            video != null -> {
                val music = state.items.filter { it.type == AudioType.MUSIC }
                val index = music.indexOfFirst { it.id == video.id }
                VideoPlayer(
                    NewsVideo(
                        video.audioUrl,
                        video.titleDe,
                        video.source,
                        video.descriptionDe,
                        video.cover,
                        video.durationSec.toInt(),
                        ""
                    ),
                    index > 0,
                    index in 0 until music.lastIndex,
                    vm::stepVideo,
                    vm::closeVideo,
                    vm::image,
                )
            }

            state.playerOpen && state.current != null -> AudioPlayer(state, state.current!!, vm)
            else -> ListeningList(state, vm)
        }
    }
    if (filtersOpen) FiltersSheet(state, vm, onCloseFilters)
}

@Composable
fun ListeningSuggestions(state: ListeningUiState, vm: ListeningViewModel) {
    val focus = LocalFocusManager.current
    Column {
        if (state.query.isBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.news_recent),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium
            )
            TextButton(onClick = vm::clearSearches) { Text(stringResource(R.string.action_clear)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.suggestions.forEach { s ->
                AssistChip(
                    onClick = { vm.setQuery(s); vm.submitSearch(); focus.clearFocus() },
                    label = { Text(s) })
            }
        }
    }
}

// ---------------------------------------------------------------- list

private const val PAGE = 20
private const val PAGE_MORE = 10

@Composable
private fun ListeningList(state: ListeningUiState, vm: ListeningViewModel) {
    var showCategory by rememberSaveable { mutableStateOf(false) }
    // Collapsed type groups (by title).
    var collapsed by rememberSaveable { mutableStateOf(listOf<Int>()) }
    val lib = state.library
    // Rows shown per group (by title): 20 at first, 10 more each time the end is reached; reset by new filters.
    var shown by rememberSaveable(lib.category, lib.type, state.view, state.query) {
        mutableStateOf(
            mapOf<Int, Int>()
        )
    }
    val discover = state.view == ListenView.DISCOVER && state.query.isBlank()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier
                    .weight(1f)
                    .testTag("listening_list"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    16.dp,
                    2.dp,
                    16.dp,
                    88.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    AnimatedVisibility(showCategory) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AudioCategory.entries) { c ->
                                FilterChip(
                                    selected = c == lib.category,
                                    onClick = { vm.setCategory(c) },
                                    label = { Text(stringResource(c.label)) })
                            }
                        }
                    }
                }
                if (discover) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { vm.newLesson() },
                                enabled = !state.making && lib.category != AudioCategory.MUSIC
                            ) {
                                if (state.making) CircularProgressIndicator(
                                    Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                else Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                                Text(
                                    stringResource(R.string.listen_new_lesson),
                                    Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                    if (state.making) item {
                        Text(
                            stringResource(R.string.listen_making),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    state.daily?.let { d ->
                        item { DailyCard(d, state, vm) }
                    }
                    if (state.continueItems.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.listen_continue),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.continueItems, key = { it.id }) { a ->
                                    ContinueCard(
                                        a,
                                        state,
                                        vm
                                    )
                                }
                            }
                        }
                    }
                }
                when {
                    state.loading && state.items.isEmpty() -> item { ListeningSkeleton() }

                    // As high as the list, so the message sits in the middle of the screen.
                    state.items.isEmpty() -> item {
                        Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) { EmptyState(state, vm) }
                    }
                    // One group per type: podcasts (audio), AI lessons, then music (videos).
                    else -> listOf(
                        AudioType.PODCAST,
                        AudioType.LESSON,
                        AudioType.MUSIC
                    ).forEach { t ->
                        group(
                            t.label, state.items.filter { it.type == t }, t.label !in collapsed,
                            { l ->
                                collapsed = if (l in collapsed) collapsed - l else collapsed + l
                            }, { it.id },
                            shown = shown[t.label] ?: PAGE,
                            onMore = {
                                shown = shown + (t.label to (shown[t.label] ?: PAGE) + PAGE_MORE)
                            },
                        ) { a -> AudioRow(a, state, vm) }
                    }
                }
            }
            state.current?.let { MiniPlayer(it, state, vm) }
        }
        SmallFloatingActionButtonView(
            icon = if (showCategory) Icons.Default.Close else Icons.Default.Category,
            contentDescription = stringResource(R.string.news_categories),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .padding(bottom = if (state.current != null) 64.dp else 0.dp),
        ) { showCategory = !showCategory }
    }
}

/** Shimmer placeholders shaped like a group header and [AudioRow]s, while the list loads. */
@Composable
private fun ListeningSkeleton() {
    val brush = rememberShimmerBrush()
    val bone = @Composable { modifier: Modifier, radius: Dp ->
        Box(modifier.background(brush, RoundedCornerShape(radius)))
    }
    Column(Modifier.testTag("listen_skeleton"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        bone(Modifier.size(width = 140.dp, height = 22.dp), 6.dp)
        repeat(6) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bone(Modifier.size(60.dp), 12.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    bone(Modifier
                        .fillMaxWidth()
                        .height(16.dp), 6.dp)
                    bone(Modifier
                        .fillMaxWidth(0.7f)
                        .height(12.dp), 6.dp)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(state: ListeningUiState, vm: ListeningViewModel) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val text = when {
            state.query.isNotBlank() -> stringResource(
                R.string.listen_no_results,
                state.query.trim()
            )

            state.view == ListenView.DOWNLOADS -> stringResource(R.string.listen_empty_downloads)
            else -> state.error?.let { stringResource(R.string.listen_error) }
                ?: stringResource(R.string.listen_empty_history)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium)
        when {
            state.query.isNotBlank() -> TextButton(onClick = { vm.setQuery("") }) {
                Text(
                    stringResource(R.string.listen_clear_search)
                )
            }

            state.view == ListenView.DISCOVER -> TextButton(onClick = vm::refresh) {
                Text(
                    stringResource(R.string.news_retry)
                )
            }
        }
    }
}

@Composable
private fun DailyCard(a: AudioItem, state: ListeningUiState, vm: ListeningViewModel) {
    Card(onClick = { vm.play(a) }, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(a, vm, 72.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.listen_daily),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    a.titleDe,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Meta(a, state)
            }
        }
    }
}

@Composable
private fun ContinueCard(a: AudioItem, state: ListeningUiState, vm: ListeningViewModel) {
    Column(
        Modifier
            .width(140.dp)
            .clickable { vm.play(a) },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Cover(a, vm, 140.dp)
        LinearProgressIndicator(
            progress = { state.progress(a) },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            a.titleDe,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AudioRow(
    a: AudioItem,
    state: ListeningUiState,
    vm: ListeningViewModel,
    /** A delete button at the end of the row (Media's History and Saved), when set. */
    onDelete: (() -> Unit)? = null,
    onClick: () -> Unit = { vm.play(a) },
) {
    val lib = state.library
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(a, vm, 60.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                a.titleDe,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (a.id == state.current?.id) FontWeight.Bold else null,
            )
            Meta(a, state)
            val p = state.progress(a)
            if (p > 0f && p < 1f) LinearProgressIndicator(
                progress = { p },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            )
        }
        if (a.id in lib.completed) Icon(
            Icons.Default.CheckCircle,
            stringResource(R.string.listen_completed),
            tint = MaterialTheme.colorScheme.primary
        )
        if (a.id in lib.favorites) Icon(
            Icons.Default.Favorite,
            null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        onDelete?.let {
            IconButton(onClick = it) {
                Icon(
                    Icons.Default.Delete,
                    stringResource(R.string.action_delete)
                )
            }
        }
    }
}

/** "A2 · Podcast · DW · 5:12" */
@Composable
private fun Meta(a: AudioItem, state: ListeningUiState) {
    val parts = listOfNotNull(
        a.level.label,
        stringResource(a.type.label),
        a.source,
        a.durationSec.takeIf { it > 0 }?.let { clock(it.toFloat()) },
        stringResource(R.string.listen_view_downloads).takeIf { a.id in state.library.downloads },
    )
    Text(
        parts.joinToString(" · "),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Cover(a: AudioItem, vm: ListeningViewModel, size: Dp) {
    val image by produceState<ImageBitmap?>(null, a.cover) {
        value = if (a.cover.startsWith("http")) vm.image(a.cover, 320)?.asImageBitmap() else null
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(
                when (a.type) {
                    AudioType.MUSIC -> Icons.Default.MusicNote
                    AudioType.LESSON -> Icons.Default.AutoAwesome
                    AudioType.PODCAST -> Icons.Default.Headphones
                },
                null,
                Modifier.size(size / 2.5f),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
    }
}

@Composable
private fun MiniPlayer(a: AudioItem, state: ListeningUiState, vm: ListeningViewModel) {
    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = vm::openPlayer)
    ) {
        Column {
            LinearProgressIndicator(
                progress = { if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(a, vm, 40.dp)
                Text(
                    a.titleDe,
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium
                )
                IconButton(onClick = vm::togglePlay) {
                    Icon(
                        if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play)
                    )
                }
                IconButton(onClick = vm::stop) {
                    Icon(
                        Icons.Default.Close,
                        stringResource(R.string.listen_close)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- player

private val Green = Color(0xFF22C55E) // the Home screen's accent

/** The listening screen (mockup layout): header with ⚙, cover, now playing, controls, then the learning tools. */
@Composable
private fun AudioPlayer(state: ListeningUiState, a: AudioItem, vm: ListeningViewModel) {
    // Hidden until asked for, independently; reset for each item.
    var transcript by rememberSaveable(a.id) { mutableStateOf(false) }
    var translation by rememberSaveable(a.id) { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val fraction = (state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(Modifier.fillMaxSize()) {
        // Header: back · Hören · level · ⚙
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = vm::closePlayer) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.news_back)
                )
            }
            Text(
                stringResource(R.string.media_listening),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Pill(a.level.label, Green)
            IconButton(
                onClick = { settings = true },
                modifier = Modifier.testTag("listen_settings")
            ) {
                Icon(Icons.Default.Settings, stringResource(R.string.listen_settings))
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.listen_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Hero(a = a, isProgress = state.buffering && !state.playing, vm)
            // Now playing
            Text(
                stringResource(R.string.listen_now_playing),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        a.titleDe,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOf(
                            a.titleEn.ifBlank { stringResource(a.category.label) },
                            a.level.label
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Pill(
                    text = stringResource(if (state.playing) R.string.listen_playing else R.string.listen_paused),
                    color = if (state.playing) Green else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Controls: shuffle · previous · play/pause · next · speed
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = vm::toggleShuffle) {
                    Icon(
                        Icons.Default.Shuffle,
                        stringResource(R.string.listen_shuffle),
                        tint = toggleTint(state.shuffle)
                    )
                }
                IconButton(onClick = vm::previous) {
                    Icon(
                        Icons.Default.SkipPrevious,
                        stringResource(R.string.listen_previous)
                    )
                }
                FilledIconButton(
                    onClick = vm::togglePlay,
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("listen_play")
                ) {
                    Icon(
                        imageVector = if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play),
                        Modifier.size(30.dp),
                    )
                }
                IconButton(
                    onClick = vm::next,
                    enabled = state.hasNext
                ) { Icon(Icons.Default.SkipNext, stringResource(R.string.listen_next)) }
                TextButton(onClick = vm::cycleSpeed) {
                    Text(
                        speedLabel(state.speed),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            SeekBarView(
                position = { state.positionMs / 1000f },
                duration = state.durationMs / 1000f,
                onSeek = { vm.seekTo((it * 1000).toLong()) },
                modifier = Modifier.testTag("listen_seek"),
            )
            // German transcript (Follow Along) and English translation, both hidden by default
            HiddenSection(
                title = R.string.listen_german_transcript,
                shown = transcript,
            ) { transcript = !transcript }
            if (transcript) {
                if (a.transcript.isBlank()) TextPanel(stringResource(if (a.type == AudioType.MUSIC) R.string.listen_music_note else R.string.listen_no_transcript))
                else FollowAlong(a, state, fraction, vm)
            }
            HiddenSection(
                title = R.string.listen_english_translation,
                shown = translation,
            ) { translation = !translation }
            if (translation) TextPanel(
                listOf(a.titleEn, a.translation).filter { it.isNotBlank() }.joinToString("\n\n")
                    .ifBlank { stringResource(R.string.listen_no_transcript) }
            )
            QuizSection(a, state, vm)
            if (a.descriptionDe.isNotBlank()) Text(
                a.descriptionDe,
                style = MaterialTheme.typography.bodyMedium
            )
            if (a.type == AudioType.LESSON) Text(
                stringResource(R.string.listen_ai_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (settings) PlayerSettingsSheet(state, a, vm) { settings = false }
}

/** 1f → "1.0x", like the mockup. */
private fun speedLabel(s: Float) = "${s}x"

@Composable
private fun Pill(text: String, color: Color, icon: ImageVector? = null, onClick: () -> Unit = {}) {
    val style = MaterialTheme.typography.labelMedium
    Surface(
        shape = RoundedCornerShape(20),
        color = color.copy(alpha = 0.15f),
        contentColor = color,
        modifier = Modifier.noRippleClickable { onClick.invoke() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            // As tall as the text's line, so it scales with the font size.
            icon?.let {
                Icon(it, null, Modifier.size(with(LocalDensity.current) { style.lineHeight.toDp() }))
            }
            Text(
                text = text,
                style = style,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** The big cover with the source in a corner; an icon when there is no cover. */
@Composable
private fun Hero(a: AudioItem, isProgress: Boolean = false, vm: ListeningViewModel) {
    val image by produceState<ImageBitmap?>(null, a.cover) {
        value = if (a.cover.startsWith("http")) vm.image(a.cover, 900)?.asImageBitmap() else null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {

        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(
                imageVector = if (a.type == AudioType.LESSON) Icons.Default.AutoAwesome else Icons.Default.Headphones,
                contentDescription = null,
                Modifier.size(96.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        if (isProgress) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}

/** "German Transcript [androidx.compose.foundation.text.input.TextObfuscationMode.Companion.Hidden]" over a full-width button. */
@Composable
private fun HiddenSection(
    @StringRes title: Int,
    shown: Boolean,
    onClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Pill(
                text = stringResource(if (shown) R.string.listen_shown else R.string.listen_hidden),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                icon = if (shown) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                onClick = onClick,
            )
        }
    }
}

/** The transcript, the sentence being read highlighted (Follow Along); tapping a sentence plays it from there. */
@Composable
private fun FollowAlong(
    a: AudioItem,
    state: ListeningUiState,
    fraction: Float,
    vm: ListeningViewModel
) {
    val lines = remember(a.transcript) { sentences(a.transcript) }
    val follow = state.library.followAlong && a.type == AudioType.LESSON
    val current = if (follow) sentenceAt(lines, fraction) else -1
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lines.forEachIndexed { i, line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (i == current) FontWeight.Bold else null,
                    color = when {
                        !follow -> MaterialTheme.colorScheme.onSurface
                        i == current -> Green
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = follow) { vm.seekFraction(sentenceStart(lines, i)) },
                )
            }
            if (follow) Text(
                stringResource(R.string.listen_follow_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 3–5 AI comprehension questions, answered without the transcript. */
@Composable
private fun QuizSection(a: AudioItem, state: ListeningUiState, vm: ListeningViewModel) {
    if (a.type == AudioType.MUSIC) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.listen_quiz),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        val quiz = state.quiz
        when {
            a.transcript.isBlank() -> Text(
                stringResource(R.string.listen_quiz_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.quizLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.listen_quiz_loading), Modifier.padding(start = 8.dp))
            }

            quiz == null -> {
                Text(
                    stringResource(R.string.listen_quiz_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = vm::startQuiz,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("listen_quiz"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Quiz, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.listen_quiz_start), Modifier.padding(start = 8.dp))
                }
            }

            else -> {
                quiz.forEachIndexed { qi, q ->
                    val chosen = state.quizAnswers[qi]
                    Text(
                        "${qi + 1}. ${q.question}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    q.options.forEachIndexed { oi, option ->
                        val color = when {
                            chosen == null -> MaterialTheme.colorScheme.outline
                            oi == q.answer -> Green
                            oi == chosen -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outline
                        }
                        OutlinedButton(
                            onClick = { vm.answer(qi, oi) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                if (chosen != null && (oi == q.answer || oi == chosen)) 2.dp else 1.dp,
                                color
                            ),
                        ) {
                            Text(
                                option,
                                Modifier.fillMaxWidth(),
                                color = if (chosen != null && oi == q.answer) Green else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (state.quizAnswers.size == quiz.size) {
                    val right = quiz.indices.count { state.quizAnswers[it] == quiz[it].answer }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.listen_quiz_score, right, quiz.size),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            color = Green
                        )
                        TextButton(onClick = vm::startQuiz) { Text(stringResource(R.string.listen_quiz_again)) }
                    }
                }
            }
        }
    }
}

/** ⚙: speed, repeat, shuffle, Follow Along, favourite, completed, offline and Downloads. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSettingsSheet(
    state: ListeningUiState,
    a: AudioItem,
    vm: ListeningViewModel,
    onClose: () -> Unit
) {
    val lib = state.library
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.listen_settings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(stringResource(R.string.listen_speed), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SPEEDS.forEach { s ->
                    FilterChip(
                        selected = state.speed == s,
                        onClick = { vm.setSpeed(s) },
                        label = { Text(speedLabel(s)) })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.repeat != Player.REPEAT_MODE_OFF, onClick = vm::cycleRepeat,
                    label = { Text(stringResource(R.string.listen_repeat)) },
                    leadingIcon = {
                        Icon(
                            if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            null,
                            Modifier.size(18.dp)
                        )
                    },
                )
                FilterChip(
                    selected = state.shuffle, onClick = vm::toggleShuffle,
                    label = { Text(stringResource(R.string.listen_shuffle)) },
                    leadingIcon = { Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp)) },
                )
            }
            if (a.type == AudioType.LESSON) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.listen_follow_along),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(checked = lib.followAlong, onCheckedChange = vm::setFollowAlong)
            }
            val fav = a.id in lib.favorites
            SettingsButton(
                if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (fav) R.string.listen_unfavorite else R.string.listen_favorite
            ) { vm.toggleFavorite(a) }
            val done = a.id in lib.completed
            SettingsButton(
                if (done) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                if (done) R.string.listen_completed else R.string.listen_mark_completed
            ) { vm.complete(a.id) }
            if (a.type == AudioType.PODCAST) {
                val offline = a.id in lib.downloads
                SettingsButton(
                    if (offline) Icons.Default.DownloadDone else Icons.Default.Download,
                    if (offline) R.string.listen_remove_download else R.string.listen_offline,
                    enabled = a.id !in state.downloading,
                ) { vm.toggleDownload(a) }
            }
            if (a.type != AudioType.MUSIC) SettingsButton(
                Icons.Default.SaveAlt,
                R.string.listen_save_downloads
            ) { vm.saveToDownloads(a) }
        }
    }
}

@Composable
private fun SettingsButton(
    icon: ImageVector,
    @StringRes label: Int,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(
            stringResource(label), Modifier
                .weight(1f)
                .padding(start = 10.dp)
        )
    }
}

@Composable
private fun toggleTint(on: Boolean) = if (on) Green else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun TextPanel(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Text(
                text,
                Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

// ---------------------------------------------------------------- filters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersSheet(state: ListeningUiState, vm: ListeningViewModel, onClose: () -> Unit) {
    val type = state.library.type
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // For you (default) or Downloads.
            Text(stringResource(R.string.listen_view), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListenView.entries.forEach { v ->
                    FilterChip(
                        selected = v == state.view,
                        onClick = { vm.setView(v) },
                        label = { Text(stringResource(v.label)) })
                }
            }
            Text(
                stringResource(R.string.video_settings_level),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CefrLevel.entries.filter { it != CefrLevel.MORE }.forEach { l ->
                    FilterChip(
                        selected = l == state.level,
                        onClick = { vm.setFilters(l, type) },
                        label = { Text(l.title()) })
                }
            }
            Text(stringResource(R.string.listen_type), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == null,
                    onClick = { vm.setFilters(state.level, null) },
                    label = { Text(stringResource(R.string.listen_type_all)) })
                AudioType.entries.forEach { t ->
                    FilterChip(
                        selected = t == type,
                        onClick = { vm.setFilters(state.level, t) },
                        label = { Text(stringResource(t.label)) })
                }
            }
        }
    }
}
