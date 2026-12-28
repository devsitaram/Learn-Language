package com.learn.deutsch.features.dashboard.media.newsArticles

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.features.assistants.rememberShimmerBrush
import com.learn.deutsch.features.dashboard.media.video.CaptionMode
import com.learn.deutsch.features.dashboard.media.video.playerscreen.FullscreenPlayer
import com.learn.deutsch.features.dashboard.media.video.playerscreen.PlayerActions
import com.learn.deutsch.features.dashboard.media.video.playerscreen.PlayerSettingsMenu
import com.learn.deutsch.features.dashboard.media.video.playerscreen.PlayerSurface
import com.learn.deutsch.features.dashboard.media.video.playerscreen.SeekBarView
import com.learn.deutsch.features.dashboard.media.video.playerscreen.YouTubePlayerController
import com.learn.deutsch.ui.theme.SmallText
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.asString

/**
 * Media's "Articles" and "News videos": publisher news or YouTube news videos ([NewsUiState.tab]),
 * an article reader with AI tools and an in-app video player. The header, search box and section
 * chips are the Media tab's; [filtersOpen] is its filter button.
 */
@Composable
fun NewsAndArticlesRoute(
    vm: NewsViewModel,
    onSaveWord: (String, Language, String) -> Unit,
    filtersOpen: Boolean,
    onCloseFilters: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val open = state.open
    val playing = state.playing
    // The category chips, hidden until the floating button is tapped.
    var showCategory by rememberSaveable { mutableStateOf(false) }
    // The reader and the player take the whole window: the app's navigation bar hides.
    val fullScreen = LocalFullScreenContent.current
    val inside = open != null || playing != null
    DisposableEffect(inside) {
        fullScreen.value = inside
        onDispose { fullScreen.value = false }
    }
    BackHandler(enabled = inside) {
        if (playing != null) vm.closeVideo() else vm.close()
    }
    Surface(Modifier.fillMaxSize()) {
        when {
            open != null -> ArticleScreen(open, state, vm, onSaveWord)
            playing != null -> state.videos.indexOfFirst { it.id == playing.id }.let { index ->
                VideoPlayer(playing, index > 0, index in 0 until state.videos.lastIndex, vm::step, vm::closeVideo, vm::image)
            }
            else -> Box(Modifier.fillMaxSize()) {
                NewsScreen(state, vm, filtersOpen, showCategory, onCloseFilters)
                SmallFloatingActionButtonView(
                    icon = if (showCategory) Icons.Default.Close else Icons.Default.Category,
                    contentDescription = stringResource(R.string.news_categories),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                ) { showCategory = !showCategory }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewsScreen(
    state: NewsUiState,
    vm: NewsViewModel,
    filtersOpen: Boolean,
    showCategory: Boolean,
    onCloseFilters: () -> Unit,
) {
    // 16 dp edges and gap below the chips, like the Videos list.
    Column(Modifier
        .fillMaxSize()
        .padding(top = 8.dp)) {
        // Articles' or News videos' categories; they slide in from the right, where the button is.
        AnimatedVisibility(
            visible = showCategory,
            modifier = Modifier.fillMaxWidth(),
            enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Saved and History are Media's own sections now.
                if (state.tab == 0) items(NewsCategory.entries - NewsCategory.SAVED - NewsCategory.HISTORY) { c ->
                    FilterChip(
                        state.library.category == c,
                        { vm.setCategory(c) },
                        { Text(stringResource(c.label)) })
                } else items(VideoCategory.entries) { c ->
                    FilterChip(
                        state.library.videoCategory == c,
                        { vm.setVideoCategory(c) },
                        { Text(stringResource(c.label)) })
                }
            }
        }
        if (state.tab == 0) NewsList(state, vm) else VideoList(state, vm)
    }

    if (filtersOpen) {
        ModalBottomSheet(onDismissRequest = onCloseFilters) {
            val f = state.library.filters
            Column(
                Modifier
                    .padding(16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.news_language),
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Language.entries.forEach { l ->
                        FilterChip(
                            selected = l in f.languages,
                            onClick = { vm.setFilters(f.copy(languages = f.languages.toggle(l))) },
                            label = { Text("${l.flag} ${stringResource(l.nameRes)}") })
                    }
                }
                Text(
                    text = stringResource(R.string.news_country),
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Country.entries.forEach { c ->
                        FilterChip(
                            c in f.countries,
                            { vm.setFilters(f.copy(countries = f.countries.toggle(c))) },
                            { Text(stringResource(c.label)) })
                    }
                }
            }
        }
    }
}

private fun <T> Set<T>.toggle(x: T) = if (x in this) this - x else this + x

/** Under the Media search box while it is focused on a news section: recent searches. */
@Composable
fun NewsSearchSuggestions(state: NewsUiState, vm: NewsViewModel) {
    val focus = LocalFocusManager.current
    Column {
        val suggestions = state.suggestions
        if (suggestions.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.query.isBlank()) {
                    Text(
                        stringResource(R.string.news_recent),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    TextButton(onClick = vm::clearSearches) { Text(stringResource(R.string.action_clear)) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s ->
                    SuggestionChip(
                        onClick = { vm.setQuery(s); vm.submitSearch(); focus.clearFocus() },
                        label = { Text(s) })
                }
            }
        }
    }
}

@Composable
private fun NewsList(state: NewsUiState, vm: NewsViewModel) {
    val grid = rememberLazyGridState()
    val latestState by rememberUpdatedState(state)
    // Pagination: the next page when the last few cards come into view.
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { if (it >= latestState.shown - 4) vm.loadMore() }
    }
    LaunchedEffect(
        state.library.category,
        state.articles
    ) { if (state.shown == NewsViewModel.PAGE) grid.scrollToItem(0) }
    PullToRefreshBox(state.refreshing, vm::refresh, Modifier.fillMaxSize()) {
        when {
            state.loading && state.articles.isEmpty() -> NewsSkeleton()
            state.articles.isEmpty() -> Message(
                text = state.error?.asString() ?: stringResource(R.string.news_empty),
                retry = if (state.error != null) vm::refresh else null,
            )

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(340.dp),
                state = grid,
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.page, key = { it.url }) { a ->
                    ArticleCard(
                        a,
                        state.library.bookmarks.any { it.url == a.url },
                        vm,
                        onClick = { vm.open(a) })
                }
                if (state.shown < state.articles.size) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        Alignment.Center
                    ) { CircularProgressIndicator(Modifier.size(24.dp)) }
                }
            }
        }
    }
}

/** Shimmer placeholders shaped like [ArticleCard], shown while the first page loads. */
@Composable
private fun NewsSkeleton() {
    val brush = rememberShimmerBrush()
    val shape = RoundedCornerShape(6.dp)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(340.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxSize()
            .testTag("news_skeleton"),
    ) {
        items(NewsViewModel.PAGE) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(width = 104.dp, height = 78.dp)
                            .background(brush, shape)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(brush, shape)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(0.8f)
                                .height(14.dp)
                                .background(brush, shape)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(0.5f)
                                .height(10.dp)
                                .background(brush, shape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, retry: (() -> Unit)? = null) {
    // Scrollable, so pull to refresh works on an empty list too; at least screen-high, so it is centered.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            retry?.let { OutlinedButton(onClick = it) { Text(stringResource(R.string.news_retry)) } }
        }
    }
}

@Composable
internal fun ArticleCard(a: Article, saved: Boolean, vm: NewsViewModel, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NetImage(url = a.image, vm, Modifier.size(width = 106.dp, height = 80.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = a.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (a.description.isNotBlank()) Text(
                    a.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = meta(a),
                    style = SmallText,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column {
                IconButton(onClick = { vm.toggleBookmark(a) }, Modifier.size(32.dp)) {
                    Icon(
                        if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        stringResource(if (saved) R.string.news_unbookmark else R.string.news_bookmark),
                    )
                }
                // Media's History and Saved.
                onDelete?.let {
                    IconButton(onClick = it, Modifier.size(32.dp)) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
                }
            }
        }
    }
}

/** "tagesschau · 2 hours ago · Germany · Politics" */
@Composable
private fun meta(a: Article): String = listOfNotNull(
    a.source,
    a.published.takeIf { it > 0 }?.let { ago(it) },
    stringResource(a.country.label),
    a.categories.firstOrNull { it != NewsCategory.TOP }?.let { stringResource(it.label) },
).joinToString(" · ")

private fun ago(ms: Long): String =
    DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        .toString()

@Composable
private fun NetImage(url: String, vm: NewsViewModel, modifier: Modifier, width: Int = 640) {
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = vm.image(url, width)?.asImageBitmap()
    }
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center
    ) {
        bitmap?.let {
            Image(
                it,
                null,
                Modifier.matchParentSize(),
                contentScale = ContentScale.Crop
            )
        }
            ?: Icon(
                Icons.Outlined.Newspaper,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
    }
}

// article reader
@Composable
private fun ArticleScreen(
    a: Article,
    state: NewsUiState,
    vm: NewsViewModel,
    onSaveWord: (String, Language, String) -> Unit
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val tts by vm.speaker.state.collectAsStateWithLifecycle()
    val saved = state.library.bookmarks.any { it.url == a.url }
    var rate by rememberSaveable { mutableFloatStateOf(1f) }
    var translateMenu by remember { mutableStateOf(false) }
    var wordDialog by remember { mutableStateOf(false) }
    val related = remember(a.url) { vm.related(a) }
    LaunchedEffect(a.url) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = vm::close) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.news_back)
                )
            }
            Text(
                text = a.source,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            IconButton(onClick = { vm.toggleBookmark(a) }) {
                Icon(
                    if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    stringResource(if (saved) R.string.news_unbookmark else R.string.news_bookmark),
                )
            }
            IconButton(onClick = { share(context, a) }) {
                Icon(
                    Icons.Default.Share,
                    stringResource(R.string.news_share)
                )
            }
        }
        // Reading progress.
        HorizontalDivider()
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll), contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier
                    .widthIn(max = 760.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (a.image.isNotBlank()) NetImage(
                    a.image,
                    vm,
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    width = 1080
                )
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = a.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = meta(a),
                            style = SmallText,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(text = a.description, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(
                    stringResource(R.string.news_full_text_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = { openUrl(context, a.url) }, Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.news_open_original),
                        Modifier.padding(start = 8.dp)
                    )
                }
                HorizontalDivider()
                Text(
                    stringResource(R.string.news_ai_tools),
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val speaking = tts.speakingId == a.url
                    AssistChip(
                        onClick = { if (speaking) vm.speaker.stop() else vm.listen(a, rate) },
                        label = { Text(stringResource(if (speaking) R.string.news_stop else R.string.news_listen)) },
                        leadingIcon = {
                            Icon(
                                if (speaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                null,
                                Modifier.size(18.dp)
                            )
                        },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        AssistChip(
                            onClick = { translateMenu = true },
                            label = { Text(stringResource(R.string.news_translate)) })
                        DropdownMenu(translateMenu, { translateMenu = false }) {
                            a.language.others.forEach { l ->
                                DropdownMenuItem(
                                    text = { Text("${l.flag} ${stringResource(l.nameRes)}") },
                                    onClick = { translateMenu = false; vm.translate(l) },
                                )
                            }
                        }
                    }
                    NewsTool.entries.forEach { t ->
                        AssistChip(
                            onClick = { vm.runTool(t) },
                            label = { Text(stringResource(t.label)) })
                    }
                    AssistChip(
                        onClick = { wordDialog = true },
                        label = { Text(stringResource(R.string.news_save_word)) })
                }
                state.aiTitle?.let { title ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                            if (state.aiLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            state.aiText?.let {
                                SelectionContainer {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }
                if (related.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        stringResource(R.string.news_related),
                        style = MaterialTheme.typography.titleSmall
                    )
                    related.forEach { r ->
                        ArticleCard(
                            r,
                            state.library.bookmarks.any { it.url == r.url },
                            vm,
                            onClick = { vm.open(r) })
                    }
                }
            }
        }
    }
    if (wordDialog) {
        var word by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { wordDialog = false },
            title = { Text(stringResource(R.string.news_save_word)) },
            text = {
                OutlinedTextField(
                    word,
                    { word = it },
                    placeholder = { Text(stringResource(R.string.news_word_hint)) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onSaveWord(word, a.language, ""); wordDialog = false },
                    enabled = word.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    wordDialog = false
                }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private fun share(context: Context, a: Article) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, a.title)
        .putExtra(Intent.EXTRA_TEXT, "${a.title}\n${a.url}")
    context.startActivity(Intent.createChooser(send, null))
}

private fun openUrl(context: Context, url: String) = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
} catch (_: ActivityNotFoundException) {
}

// videos
@Composable
private fun VideoList(state: NewsUiState, vm: NewsViewModel) {
    if (!vm.videosConfigured) return Message(stringResource(R.string.news_videos_no_key))
    LaunchedEffect(Unit) { if (state.videos.isEmpty()) vm.refresh() }
    PullToRefreshBox(
        state.videoLoading && state.videos.isNotEmpty(),
        vm::refresh,
        Modifier.fillMaxSize()
    ) {
        when {
            state.videoLoading && state.videos.isEmpty() -> NewsSkeleton()
            state.videos.isEmpty() -> Message(
                state.videoError?.asString() ?: stringResource(R.string.news_empty),
                retry = vm::refresh
            )

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(300.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.videos, key = { it.id }) { v ->
                    VideoCard(
                        v,
                        v.id in state.library.watched,
                        state.library.savedVideos.any { it.id == v.id },
                        vm
                    )
                }
            }
        }
    }
}

@Composable
internal fun VideoCard(
    v: NewsVideo, watched: Boolean, saved: Boolean, vm: NewsViewModel,
    onDelete: (() -> Unit)? = null, onClick: () -> Unit = { vm.play(v) },
) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)) {
        Box {
            NetImage(
                v.thumbnail, vm, Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            if (v.durationSec > 0) Text(
                DateUtils.formatElapsedTime(v.durationSec.toLong()),
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(
                        MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f),
                        RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 4.dp),
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    v.title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { vm.toggleSavedVideo(v) }, Modifier.size(32.dp)) {
                    Icon(
                        if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        stringResource(if (saved) R.string.news_unbookmark else R.string.news_bookmark),
                    )
                }
                // Media's History and Saved.
                onDelete?.let {
                    IconButton(onClick = it, Modifier.size(32.dp)) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
                }
            }
            Text(
                listOfNotNull(
                    v.channel, parseDate(v.published).takeIf { it > 0 }?.let { ago(it) },
                    if (watched) stringResource(R.string.news_watched) else null
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (v.description.isNotBlank()) Text(
                v.description,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The video player (shared with the Videos tab) with speed, captions and "Open on YouTube". No downloads.
 * [onStep] plays the previous (-1) or next (1) video; also used by Hören's music.
 */
@Composable
internal fun VideoPlayer(
    v: NewsVideo,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    image: suspend (String, Int) -> android.graphics.Bitmap?,
) {
    val context = LocalContext.current
    val captionLanguage = LocalLocale.current.platformLocale.language
    val player = remember { YouTubePlayerController(context, captionLanguage) }
    DisposableEffect(player) { onDispose { player.destroy() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LaunchedEffect(v.id) { player.load(v.id, 0, play = true) }
    // Previous/next play the neighbors in the current video list; the next one starts when a video ends.
    DisposableEffect(player) { player.onEnded = { onStep(1) }; onDispose { player.onEnded = {} } }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var captions by rememberSaveable { mutableStateOf(CaptionMode.OFF) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val poster by produceState<ImageBitmap?>(null, v.thumbnail) {
        value = image(v.thumbnail, 640)?.asImageBitmap()
    }
    val actions = PlayerActions(
        player = player, speed = speed, captions = captions, loop = 0,
        onSpeed = { speed = it; player.setSpeed(it) },
        onCaptions = {
            captions = it
            player.setCaptions(
                when (it) {
                    CaptionMode.OFF -> null
                    CaptionMode.ORIGINAL -> captionLanguage
                    CaptionMode.ENGLISH -> "en"
                }
            )
        },
        onLoop = {}, onPrevious = { onStep(-1) }, onNext = { onStep(1) },
        onFullscreen = { fullscreen = !fullscreen },
        hasPrevious = hasPrevious, hasNext = hasNext, poster = poster,
    )
    if (fullscreen) FullscreenPlayer(actions, ended = false, onNext = { onStep(1) }) {
        fullscreen = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.news_back)
                )
            }
            Text(
                v.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            PlayerSettingsMenu(actions)
        }
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 900.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PlayerSurface(
                    actions,
                    ended = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
                SeekBarView(player, Modifier.padding(horizontal = 15.dp))
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        v.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        listOfNotNull(
                            v.channel,
                            parseDate(v.published).takeIf { it > 0 }?.let { ago(it) }).joinToString(
                            " · "
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(onClick = {
                        player.pause(); openUrl(
                        context,
                        "https://www.youtube.com/watch?v=${v.id}"
                    )
                    }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.news_open_youtube),
                            Modifier.padding(start = 8.dp)
                        )
                    }
                    SelectionContainer {
                        Text(
                            v.description,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SmallFloatingActionButtonView(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SmallFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.secondary
    ) {
        Icon(icon, contentDescription)
    }
}