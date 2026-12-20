package com.learn.deutsch.features.dashboard.media.listening

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsRepository
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.utils.core.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.learn.deutsch.ai.ListeningQuestion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

enum class ListenView(@param:StringRes val label: Int) {
    DISCOVER(R.string.listen_view_discover),
    FAVORITES(R.string.listen_view_favorites),
    HISTORY(R.string.listen_view_history),
    DOWNLOADS(R.string.listen_view_downloads),
}

data class ListeningUiState(
    val library: ListeningLibrary = ListeningLibrary(),
    val level: CefrLevel = CefrLevel.A1,
    val view: ListenView = ListenView.DISCOVER,
    val query: String = "",
    /** The list for [view], filtered and in the order shown. */
    val items: List<AudioItem> = emptyList(),
    val daily: AudioItem? = null,
    val loading: Boolean = true,
    val error: UiText? = null,
    val notice: UiText? = null,
    /** An AI lesson is being written and recorded. */
    val making: Boolean = false,
    val downloading: Set<String> = emptySet(),
    // player
    val current: AudioItem? = null,
    val playerOpen: Boolean = false,
    /** Music, playing in the YouTube player instead. */
    val video: AudioItem? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false,
    val hasNext: Boolean = false,
    /** A-B repeat points in ms; the section loops while both are set. */
    val abA: Long? = null,
    val abB: Long? = null,
    /** The listening quiz on the current item: null until started. */
    val quiz: List<ListeningQuestion>? = null,
    val quizLoading: Boolean = false,
    /** Question index → chosen option (one try each). */
    val quizAnswers: Map<Int, Int> = emptyMap(),
    /** A success message (snack bar). */
    val info: UiText? = null,
) {
    /** Started, not finished, newest first. */
    val continueItems: List<AudioItem>
        get() = library.history.mapNotNull { library.known[it] }
            .filter { it.type != AudioType.MUSIC && (library.positions[it.id] ?: 0) > 5_000 && it.id !in library.completed }
            .take(10)

    /** Recent searches and podcast names that start like the query. */
    val suggestions: List<String>
        get() {
            val q = query.trim()
            if (q.isEmpty()) return library.searches
            return (library.searches + PODCASTS.map { it.source })
                .filter { it.startsWith(q, true) && !it.equals(q, true) }.distinct().take(6)
        }

    fun progress(item: AudioItem): Float = when {
        item.id in library.completed -> 1f
        item.durationSec <= 0 -> 0f
        else -> ((library.positions[item.id] ?: 0) / 1000f / item.durationSec).coerceIn(0f, 1f)
    }

    /** Music is fetched (one YouTube search) only when it can show up. */
    val wantsMusic: Boolean
        get() = library.category.let { it == AudioCategory.ALL || it == AudioCategory.MUSIC } &&
            library.type.let { it == null || it == AudioType.MUSIC }
}

/**
 * Hören: podcasts, AI lessons and music in one level-matched, mixed list; playback goes through
 * [ListeningService] (background, notification, headset buttons) via a MediaController.
 */
@HiltViewModel
class ListeningViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ListeningRepository,
    private val news: NewsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ListeningUiState())
    val state: StateFlow<ListeningUiState> = _state.asStateFlow()

    private var podcasts: List<AudioItem> = emptyList()
    private var quizJob: Job? = null
    private var seed = System.nanoTime()
    private val connected = CompletableDeferred<MediaController>()
    private var controller: MediaController? = null
    private val controllerFuture = MediaController.Builder(
        context, SessionToken(context, ComponentName(context, ListeningService::class.java)),
    ).buildAsync()
    private val lib get() = _state.value.library
    private val today get() = System.currentTimeMillis() / DAY_MS

    private val listener = object : Player.Listener {
        private var lastId: String? = null

        override fun onEvents(player: Player, events: Player.Events) = sync()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Played to the end and moved on: the previous one is done.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) lastId?.let { complete(it, true) }
            lastId = mediaItem?.mediaId
            find(mediaItem?.mediaId)?.let(::played)
            // A-B points and the quiz belong to the item that was playing.
            quizJob?.cancel()
            _state.update { it.copy(abA = null, abB = null, quiz = null, quizAnswers = emptyMap(), quizLoading = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) lastId?.let { complete(it, true) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) savePosition()
        }

        override fun onPlayerError(error: PlaybackException) =
            _state.update { it.copy(notice = uiText(R.string.listen_play_error)) }
    }

    init {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }.getOrNull()?.let { c ->
                c.addListener(listener)
                controller = c
                connected.complete(c)
                sync()
            }
        }, ContextCompat.getMainExecutor(context))
        viewModelScope.launch {
            val library = repo.load()
            _state.update { it.copy(library = library, level = library.level ?: repo.videoLevel()) }
            refreshList()
            load(force = false)
        }
        // The seek bar's position and the A-B loop, while playing.
        viewModelScope.launch {
            while (isActive) {
                if (_state.value.playing) {
                    sync()
                    val s = _state.value
                    if (s.abA != null && s.abB != null && s.positionMs >= s.abB) seekTo(s.abA)
                }
                delay(200.milliseconds)
            }
        }
    }

    // ---------------------------------------------------------------- loading

    private fun load(force: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            catchingNonCancel { repo.podcasts(force) }
                .onSuccess { podcasts = it }
                .onFailure { e -> if (podcasts.isEmpty()) _state.update { it.copy(error = e.toUiText(R.string.listen_error)) } }
            _state.update { it.copy(loading = false) }
            refreshList()
            loadMusic(defaultMusicQuery())
            // A beginner always has something at their level: a lesson is made when there is none yet.
            val s = _state.value
            if (s.library.lessons.none { it.level == s.level } && s.error == null) newLesson(quiet = true)
        }
    }

    fun refresh() {
        seed = System.nanoTime()
        load(force = true)
    }

    private fun defaultMusicQuery() = MUSIC_QUERIES[(today % MUSIC_QUERIES.size).toInt()]

    /** YouTube music for [query], kept in the library for the day (each search is 1% of the daily quota). */
    private fun loadMusic(query: String) {
        if (!repo.musicConfigured || !_state.value.wantsMusic) return
        if (lib.musicDay == today && query in lib.music) return
        viewModelScope.launch {
            // Songs are sung at native speed: B1, so they don't crowd out beginners' level-matched items.
            catchingNonCancel { repo.music(query, CefrLevel.B1) }
                .onSuccess { found ->
                    saveLibrary {
                        val kept = if (it.musicDay == today) it.music else emptyMap()
                        it.copy(musicDay = today, music = kept + (query to found))
                    }
                    refreshList()
                }
                .onFailure { e -> if (_state.value.library.category == AudioCategory.MUSIC) _state.update { it.copy(notice = e.toUiText(R.string.listen_error)) } }
        }
    }

    /** Everything that can be listed: podcasts, AI lessons, today's music and items played before. */
    private fun pool(): List<AudioItem> {
        val music = if (lib.musicDay == today) lib.music.values.flatten() else emptyList()
        return (lib.lessons + podcasts + music + lib.known.values).distinctBy { it.id }
    }

    private fun find(id: String?): AudioItem? = id?.let { i -> lib.known[i] ?: pool().firstOrNull { it.id == i } }

    /** Rebuilds the shown list (same order until refresh / filters change). */
    private fun refreshList() {
        val s = _state.value
        val l = s.library
        val ids = when (s.view) {
            ListenView.DISCOVER -> null
            ListenView.FAVORITES -> l.favorites
            ListenView.HISTORY -> l.history
            ListenView.DOWNLOADS -> l.downloads.keys.toList() + l.lessons.map { it.id }
        }
        val all = pool()
        val source = ids?.mapNotNull { id -> all.firstOrNull { it.id == id } } ?: all
        val filtered = source.filter {
            (l.category == AudioCategory.ALL || it.category == l.category) && (l.type == null || it.type == l.type) && it.matches(s.query)
        }
        val recent = l.history.take(20).toSet() + l.completed
        val items = if (ids == null) recommend(filtered, s.level, recent, Random(seed)) else filtered
        val daily = daily(all, recent)
        _state.update { it.copy(items = items, daily = daily) }
    }

    /** One pick per day, at the learner's level, kept all day. */
    private fun daily(all: List<AudioItem>, recent: Set<String>): AudioItem? {
        if (lib.dailyDay == today) all.firstOrNull { it.id == lib.dailyId }?.let { return it }
        if (_state.value.loading) return null
        val pick = recommend(all.filter { it.type != AudioType.MUSIC }, _state.value.level, recent, Random(today)).firstOrNull()
            ?: return null
        saveLibrary { it.copy(dailyDay = today, dailyId = pick.id) }
        return pick
    }

    // ---------------------------------------------------------------- search and filters

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        refreshList()
    }

    fun submitSearch() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        saveLibrary { it.copy(searches = (listOf(q) + it.searches.filter { s -> !s.equals(q, true) }).take(20)) }
        // Only music needs a search (YouTube); the rest is filtered as you type.
        if (lib.category == AudioCategory.MUSIC || lib.type == AudioType.MUSIC) loadMusic(q)
    }

    fun clearSearches() = saveLibrary { it.copy(searches = emptyList()) }

    fun setView(v: ListenView) {
        _state.update { it.copy(view = v) }
        refreshList()
    }

    fun setCategory(c: AudioCategory) {
        saveLibrary { it.copy(category = c) }
        refreshList()
        loadMusic(defaultMusicQuery())
    }

    fun setFilters(level: CefrLevel, type: AudioType?) {
        saveLibrary { it.copy(level = level, type = type) }
        _state.update { it.copy(level = level) }
        refreshList()
        loadMusic(defaultMusicQuery())
    }

    /** A new AI lesson for the chosen category and level, added to the top. [quiet]: no error shown. */
    fun newLesson(quiet: Boolean = false) {
        if (_state.value.making) return
        _state.update { it.copy(making = true) }
        viewModelScope.launch {
            catchingNonCancel { repo.lesson(lib.category, _state.value.level) }
                .onSuccess { lesson ->
                    saveLibrary { it.copy(lessons = listOf(lesson) + it.lessons) }
                    refreshList()
                    if (!quiet) play(lesson)
                }
                .onFailure { e -> if (!quiet) _state.update { it.copy(notice = e.toUiText(R.string.listen_lesson_error)) } }
            _state.update { it.copy(making = false) }
        }
    }

    /** Plays a random level-matched item not heard lately. */
    fun random() {
        val s = _state.value
        val recent = s.library.history.take(20).toSet() + s.library.completed
        val pool = s.items.filter { s.level.accepts(it.level) && it.id !in recent }.ifEmpty { s.items }
        pool.randomOrNull()?.let { play(it) }
    }

    // ---------------------------------------------------------------- playback

    private fun mediaItem(item: AudioItem): MediaItem = MediaItem.Builder()
        .setMediaId(item.id)
        .setUri(lib.downloads[item.id]?.let { Uri.fromFile(File(it)) } ?: item.audioUrl.toUri())
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(item.titleDe).setArtist(item.source)
                .setArtworkUri(item.cover.takeIf { it.startsWith("http") }?.let(Uri::parse)).build()
        )
        .build()

    /** Plays [item] with the rest of [queue] (the shown list) for previous/next. Music opens the YouTube player. */
    fun play(item: AudioItem, queue: List<AudioItem> = _state.value.items) {
        if (item.type == AudioType.MUSIC) {
            controller?.pause()
            _state.update { it.copy(video = item) }
            played(item)
            return
        }
        // Lessons play alone so playback stops at the end and the quiz stays on screen.
        val list = queue.filter { it.type != AudioType.MUSIC }
            .let { q -> if (item.transcript.isBlank() && q.any { it.id == item.id }) q else listOf(item) }
        val start = list.indexOfFirst { it.id == item.id }
        val position = if (item.id in lib.completed) 0 else lib.positions[item.id] ?: 0
        _state.update { it.copy(current = item, playerOpen = true, positionMs = position, durationMs = item.durationSec * 1000) }
        played(item)
        viewModelScope.launch {
            val c = connected.await()
            c.setMediaItems(list.map(::mediaItem), start, position)
            c.prepare()
            c.play()
        }
    }

    private fun played(item: AudioItem) = saveLibrary {
        it.copy(known = it.known + (item.id to item), history = (listOf(item.id) + it.history.filter { h -> h != item.id }).take(MAX_HISTORY))
    }

    private fun sync() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId
        _state.update {
            it.copy(
                current = if (id == null) null else find(id) ?: it.current,
                playing = c.isPlaying,
                buffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition,
                durationMs = c.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                speed = c.playbackParameters.speed,
                repeat = c.repeatMode,
                shuffle = c.shuffleModeEnabled,
                hasNext = c.hasNextMediaItem(),
            )
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let { block(it); sync() }
    }

    fun togglePlay() = withController { if (it.isPlaying) it.pause() else it.play() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skip(ms: Long) = withController { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun setSpeed(s: Float) = withController { it.setPlaybackSpeed(s) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun openPlayer() = _state.update { it.copy(playerOpen = it.current != null) }
    fun closePlayer() = _state.update { it.copy(playerOpen = false) }
    fun closeVideo() = _state.update { it.copy(video = null) }

    /** Previous/next music video in the shown list. */
    fun stepVideo(delta: Int) {
        val s = _state.value
        val music = s.items.filter { it.type == AudioType.MUSIC }
        val i = music.indexOfFirst { it.id == s.video?.id }
        music.getOrNull(i + delta)?.let(::play)
    }

    /** Stops playback; the notification goes away. */
    fun stop() {
        savePosition()
        withController { it.stop(); it.clearMediaItems() }
        _state.update { it.copy(current = null, playerOpen = false, playing = false) }
    }

    private fun savePosition() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        val pos = c.currentPosition
        if (pos > 0 && id !in lib.completed) saveLibrary { it.copy(positions = it.positions + (id to pos)) }
    }

    // ---------------------------------------------------------------- library

    fun toggleFavorite(item: AudioItem) = saveLibrary {
        val fav = item.id in it.favorites
        it.copy(
            favorites = if (fav) it.favorites - item.id else listOf(item.id) + it.favorites,
            known = it.known + (item.id to item),
        )
    }.also { refreshList() }

    /** Marks [id] completed, or (with [done] false) not completed. */
    fun complete(id: String, done: Boolean = id !in lib.completed) = saveLibrary {
        it.copy(completed = if (done) it.completed + id else it.completed - id, positions = it.positions - id)
    }

    /** Podcast episodes only: AI lessons are already on the phone and music stays on YouTube. */
    fun toggleDownload(item: AudioItem) {
        val path = lib.downloads[item.id]
        if (path != null) {
            saveLibrary { it.copy(downloads = it.downloads - item.id) }
            viewModelScope.launch { repo.delete(path) }
            refreshList()
            return
        }
        if (item.type != AudioType.PODCAST || item.id in _state.value.downloading) return
        _state.update { it.copy(downloading = it.downloading + item.id) }
        viewModelScope.launch {
            catchingNonCancel { repo.download(item) }
                .onSuccess { p -> saveLibrary { it.copy(downloads = it.downloads + (item.id to p), known = it.known + (item.id to item)) } }
                .onFailure { e -> _state.update { it.copy(notice = e.toUiText(R.string.listen_download_error)) } }
            _state.update { it.copy(downloading = it.downloading - item.id) }
            refreshList()
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
    fun clearInfo() = _state.update { it.copy(info = null) }

    /** "Speed" in the player: the next of [SPEEDS], round. */
    fun cycleSpeed() = setSpeed(SPEEDS[(SPEEDS.indexOf(_state.value.speed) + 1) % SPEEDS.size])

    /** A-B repeat: the 1st tap sets A, the 2nd sets B (and starts the loop), the 3rd clears both. */
    fun abRepeat() {
        val s = _state.value
        when {
            s.abA == null -> _state.update { it.copy(abA = s.positionMs) }
            s.abB == null -> if (s.positionMs > s.abA + 500) {
                _state.update { it.copy(abB = s.positionMs) }
                seekTo(s.abA)
            }
            else -> _state.update { it.copy(abA = null, abB = null) }
        }
    }

    /** Jumps to [fraction] (0..1) of the audio, e.g. a tapped sentence in Follow Along. */
    fun seekFraction(fraction: Float) = withController { c ->
        c.duration.takeIf { it > 0 }?.let { c.seekTo((it * fraction).toLong()) }
    }

    fun setFollowAlong(on: Boolean) = saveLibrary { it.copy(followAlong = on) }

    /** 3–5 AI questions on the current lesson; its transcript stays hidden. */
    fun startQuiz() {
        val item = _state.value.current?.takeIf { it.transcript.isNotBlank() } ?: return
        quizJob?.cancel()
        _state.update { it.copy(quiz = null, quizAnswers = emptyMap(), quizLoading = true) }
        quizJob = viewModelScope.launch {
            catchingNonCancel { repo.quiz(item) }
                .onSuccess { q -> _state.update { it.copy(quiz = q) } }
                .onFailure { e -> _state.update { it.copy(notice = e.toUiText(R.string.listen_quiz_error)) } }
            _state.update { it.copy(quizLoading = false) }
        }
    }

    fun answer(question: Int, option: Int) =
        _state.update { if (question in it.quizAnswers) it else it.copy(quizAnswers = it.quizAnswers + (question to option)) }

    /** Saves the episode or lesson to the phone's Downloads/LinguaAI folder. */
    fun saveToDownloads(item: AudioItem) {
        viewModelScope.launch {
            catchingNonCancel { repo.saveToDownloads(item) }
                .onSuccess {
                    val done = if (item.type == AudioType.PODCAST) R.string.listen_download_started else R.string.listen_saved_downloads
                    _state.update { it.copy(info = uiText(done)) }
                }
                .onFailure { e -> _state.update { it.copy(notice = e.toUiText(R.string.listen_download_error)) } }
        }
    }

    /** Covers, through News' image cache. */
    suspend fun image(url: String, width: Int) = news.image(url, width)

    /** Keeps only items something still points at, then writes the file. */
    private fun saveLibrary(change: (ListeningLibrary) -> ListeningLibrary) {
        _state.update { s ->
            val l = change(s.library)
            val keep = l.favorites.toSet() + l.history + l.downloads.keys
            s.copy(library = l.copy(known = l.known.filterKeys { it in keep }, positions = l.positions.filterKeys { it in keep }))
        }
        val snapshot = lib
        viewModelScope.launch { catchingNonCancel { repo.save(snapshot) } }
    }

    override fun onCleared() {
        savePosition()
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
    }

    private companion object {
        const val DAY_MS = 86_400_000L
        const val MAX_HISTORY = 100
    }
}
