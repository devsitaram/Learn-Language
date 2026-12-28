package com.learn.deutsch.features.dashboard.media.video

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedState
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.VideoWord
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/** Shorts: a typed topic this long is searched on YouTube by itself once typing pauses. */
const val SHORTS_MIN_QUERY = 3

data class VideoUiState(
    val library: VideoLibrary = VideoLibrary(),
    val loaded: Boolean = false,
    val configured: Boolean = true,
    val query: String = "",
    /** The topic the found videos are about. */
    val topic: String = "",
    val found: List<LearningVideo> = emptyList(),
    val aiChecked: Boolean = true,
    val loading: Boolean = false,
    val error: UiText? = null,
    /** Nothing suitable was found: show learning topics instead. */
    val nothingFound: Boolean = false,
    val list: VideoList = VideoList.FOUND,
    val current: LearningVideo? = null,
    /** The player screen is open (else the list of videos). */
    val watching: Boolean = false,
    /** Whether [current] should play at once (it starts at its saved position). */
    val autoplay: Boolean = false,
    val ended: Boolean = false,
    val words: List<VideoWord>? = null,
    val wordsLoading: Boolean = false,
    val thumbs: Map<String, Bitmap> = emptyMap(),
    /** Shorts tab: short learning clips, loaded when the tab is first opened. */
    val shorts: List<LearningVideo> = emptyList(),
    val shortsLoading: Boolean = false,
    /** The searched topic the [shorts] are about; empty: random learning topics. */
    val shortsTopic: String = "",
) {
    val shown: List<LearningVideo>
        get() = when (list) {
            VideoList.FOUND -> found
            VideoList.SHORTS -> shorts
            VideoList.RECENT -> library.recent.mapNotNull(library.videos::get)
            // Favorites and "save for later" are one Saved list.
            VideoList.SAVED -> (library.favorites + library.later).distinct().mapNotNull(library.videos::get)
        }
    val suggestions: List<String> get() = curriculum(library.language, library.level).take(5)

    /** The list [current] is in (the found videos when in none), and its place there. */
    val playlist: List<LearningVideo> get() = shown.takeIf { l -> l.any { it.id == current?.id } } ?: found
    val index: Int get() = playlist.indexOfFirst { it.id == current?.id }

    /** The video after [current] in [playlist]. */
    val next: LearningVideo? get() = playlist.getOrNull(index + 1)
    val hasPrevious: Boolean get() = index > 0

    /** A next video, or (found videos, no search) the next topic's videos after the last one. */
    val hasNext: Boolean get() = next != null || (playlist === found && query.isBlank())
}

/**
 * Videos tab: finds learning videos ([VideoDiscovery]) for the chosen language and level, plays
 * them one at a time (the screen's YouTube player reports progress back) and keeps the learner's
 * library ([VideoStore]): progress, favourites, watch later, recent videos and topics.
 */
@HiltViewModel
class VideoViewModel @Inject constructor(
    private val discovery: VideoDiscovery,
    private val store: VideoStore,
    private val assistant: AiAssistant,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
    private val stateSave: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(VideoUiState(configured = discovery.configured))
    val state: StateFlow<VideoUiState> = _state.asStateFlow()
    val ttsState = speaker.state

    private var searchJob: Job? = null
    private var saveJob: Job? = null
    private var shortsJob: Job? = null

    init {
        viewModelScope.launch {
            _state.update { it.copy(library = store.load(), loaded = true) }
            if (discovery.configured) recommend()
        }
    }

    /** Another language or level: the shown videos no longer fit, so new ones are found (one search). */
    fun setSelection(language: Language, level: CefrLevel) {
        val lib = _state.value.library
        if (lib.language == language && lib.level == level) return
        changeLibrary { it.copy(language = language, level = level) }
        _state.update { it.copy(current = null, watching = false, found = emptyList(), shorts = emptyList(), words = null, ended = false) }
        refresh()
    }

    fun closePlayer() = _state.update { it.copy(watching = false) }
    fun setAutoNext(on: Boolean) = changeLibrary { it.copy(autoNext = on) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }
    fun showList(list: VideoList) {
        _state.update { it.copy(list = list) }
        if (list == VideoList.SHORTS && _state.value.shorts.isEmpty()) moreShorts()
        loadThumbs(_state.value.shown) // History, Saved: only search results load them otherwise.
    }
    fun dismissError() = _state.update { it.copy(error = null) }

    fun clearQuery() {
        _state.update { it.copy(query = "") }
        recommend()
    }

    /** The search box's topic, or recommendations when it is empty. */
    fun search() = refresh()

    private fun refresh() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) recommend() else discover(listOf(query), autoplay = false)
    }

    /**
     * Recommendations: the level's course topics, those not studied recently first. When a
     * topic has no suitable video, the next one is tried.
     */
    private fun recommend(after: String? = null, autoplay: Boolean = false) {
        val lib = _state.value.library
        val all = curriculum(lib.language, lib.level)
        val start = after?.let { all.indexOf(it) + 1 } ?: 0
        val ordered = (all.drop(start) + all.take(start)).sortedBy { if (it in lib.topics) 1 else 0 }
        discover(ordered.take(MAX_TOPIC_TRIES), autoplay)
    }

    private fun discover(topics: List<String>, autoplay: Boolean) {
        if (!discovery.configured) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, nothingFound = false, list = VideoList.FOUND) }
            val lib = _state.value.library
            for (topic in topics) {
                val result = catchingNonCancel { discovery.find(lib.language, lib.level, topic) }.getOrElse { e ->
                    _state.update { it.copy(loading = false, error = e.toUiText(R.string.video_error_search)) }
                    return@launch
                }
                if (result.videos.isEmpty()) continue
                _state.update { it.copy(loading = false, topic = topic, found = result.videos, aiChecked = result.aiChecked) }
                val keep = _state.value.current?.takeIf { !autoplay }
                if (keep == null) select(result.videos.first(), play = autoplay)
                loadThumbs(result.videos)
                return@launch
            }
            _state.update { it.copy(loading = false, found = emptyList(), nothingFound = true) }
        }
    }

    /**
     * Adds another batch of Shorts (a different random search each time, or more on the searched topic).
     * A newly typed topic searches it instead.
     */
    fun moreShorts() = if (newShortsTopic()) searchShorts() else loadShorts(replace = false)

    /** Pull-to-refresh: a new batch instead of the shown Shorts. */
    fun refreshShorts() = loadShorts(replace = true)

    /** The search box's topic as YouTube Shorts (an empty box: random learning Shorts again). */
    fun searchShorts() {
        _state.update { it.copy(shortsTopic = it.query.trim()) }
        loadShorts(replace = true, newTopic = true)
    }

    private fun newShortsTopic() = _state.value.run { query.isNotBlank() && query.trim() != shortsTopic }

    /** [newTopic]: replaces a batch still loading for the old topic instead of waiting for it. */
    private fun loadShorts(replace: Boolean, newTopic: Boolean = false) {
        if (!discovery.configured || (_state.value.shortsLoading && !newTopic)) return
        shortsJob?.cancel()
        shortsJob = viewModelScope.launch {
            _state.update { it.copy(shortsLoading = true, error = null) }
            catchingNonCancel { _state.value.run { discovery.shorts(library.language, shortsTopic) } }
                .onSuccess { v ->
                    _state.update { it.copy(shortsLoading = false, shorts = ((if (replace) emptyList() else it.shorts) + v).distinctBy { s -> s.id }) }
                    loadThumbs(v)
                }
                .onFailure { e -> _state.update { it.copy(shortsLoading = false, error = e.toUiText(R.string.video_error_search)) } }
        }
    }

    /** YouTube's vertical Shorts poster (sharp full screen, unlike the 320×180 list thumbnail); null if missing. */
    suspend fun shortPoster(id: String) = discovery.thumbnail("https://i.ytimg.com/vi/$id/oar2.jpg")

    private fun loadThumbs(videos: List<LearningVideo>) = viewModelScope.launch {
        videos.filter { it.id !in _state.value.thumbs }.forEach { v ->
            discovery.thumbnail(v.thumbnail)?.let { bmp -> _state.update { it.copy(thumbs = it.thumbs + (v.id to bmp)) } }
        }
    }

    /** Shows [video] in the player, from where the learner stopped (unless finished). */
    fun select(video: LearningVideo, play: Boolean = true) {
        _state.update {
            it.copy(
                current = video,
                watching = it.watching || play,
                autoplay = play,
                ended = false,
                words = null,
                wordsLoading = false,
            )
        }
    }

    fun next() = step(1)
    fun previous() = step(-1)

    /** The neighbor in the list shown; past the end of the found videos, the next topic's videos. */
    private fun step(by: Int) {
        val s = _state.value
        val target = s.playlist.getOrNull(s.index + by)
        when {
            target != null -> select(target)
            by > 0 && s.hasNext -> recommend(after = s.topic, autoplay = true)
        }
    }

    /** Called about once a second by the player: saves the position and counts learning time. */
    fun onTick(videoId: String, positionSec: Int, durationSec: Int, playing: Boolean) {
        // A tick from the previous video, just after a new one was picked: not this video's position.
        val video = _state.value.current?.takeIf { it.id == videoId } ?: return
        // Playing again after the end (Replay, seek back, play): no longer "ended".
        if (playing && _state.value.ended) _state.update { it.copy(ended = false) }
        changeLibrary { lib ->
            val old = lib.progress[video.id] ?: VideoProgress()
            val watched = if (playing) 1 else 0
            val done = old.completed || (durationSec > 0 && positionSec >= durationSec * COMPLETE_SHARE)
            val first = playing && lib.recent.firstOrNull() != video.id
            lib.copy(
                progress = lib.progress + (video.id to VideoProgress(positionSec, old.watchedSec + watched, done)),
                totalSec = lib.totalSec + watched,
                videos = lib.videos + (video.id to video),
                recent = if (first) (listOf(video.id) + (lib.recent - video.id)).take(MAX_RECENT) else lib.recent,
                topics = if (first) (listOf(video.topic) + (lib.topics - video.topic)).take(MAX_TOPICS) else lib.topics,
            )
        }
    }

    fun onEnded() {
        val video = _state.value.current ?: return
        changeLibrary { lib ->
            val old = lib.progress[video.id] ?: VideoProgress()
            lib.copy(progress = lib.progress + (video.id to old.copy(positionSec = 0, completed = true)))
        }
        _state.update { it.copy(ended = true) }
        if (_state.value.library.autoNext) next()
    }

    /** The video can't be played (removed, private, not embeddable): say so and go on to the next. */
    fun onPlayerError() {
        _state.update { it.copy(error = uiText(R.string.video_error_play)) }
        next()
    }

    fun toggleFavorite(video: LearningVideo) = changeLibrary {
        it.copy(favorites = it.favorites.flip(video.id), videos = it.videos + (video.id to video))
    }

    fun toggleLater(video: LearningVideo) = changeLibrary {
        it.copy(later = it.later.flip(video.id), videos = it.videos + (video.id to video))
    }

    /** Removes [video] from [list] (History or Saved), by default the one being shown. */
    fun removeFromList(video: LearningVideo, list: VideoList = _state.value.list) = changeLibrary { lib ->
        when (list) {
            VideoList.FOUND, VideoList.SHORTS -> lib
            VideoList.RECENT -> lib.copy(recent = lib.recent - video.id)
            VideoList.SAVED -> lib.copy(favorites = lib.favorites - video.id, later = lib.later - video.id)
        }
    }

    /** Important words of the current video (from its title, topic and description), by the AI. */
    fun loadWords() {
        val s = _state.value
        val video = s.current ?: return
        _state.update { it.copy(wordsLoading = true) }
        viewModelScope.launch {
            val about = "Title: ${video.title}\nTopic: ${video.topic}\nDescription: ${video.description.take(800)}"
            catchingNonCancel { assistant.videoWords(video.language, s.library.level.label, about) }
                .onSuccess { words -> _state.update { it.copy(words = words, wordsLoading = false) } }
                .onFailure { e -> _state.update { it.copy(wordsLoading = false, error = e.toUiText(R.string.video_error_words)) } }
        }
    }

    fun speak(text: String) {
        val language = _state.value.current?.language ?: return
        speaker.toggle(SPEAK_ID + text, text) {
            viewModelScope.launch { speaker.speak(text, language, settings.settings.first().speechRate.rate, SPEAK_ID + text) }
        }
    }

    fun stopVoice() = speaker.stop()

    private fun changeLibrary(change: (VideoLibrary) -> VideoLibrary) {
        _state.update { it.copy(library = change(it.library)) }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS.milliseconds)
            store.save(pruned())
        }
    }

    /** Only videos still listed somewhere are kept, so the file never grows without limit. */
    private fun pruned(): VideoLibrary = _state.value.library.let { lib ->
        val keep = (lib.recent + lib.favorites + lib.later).toSet()
        lib.copy(videos = lib.videos.filterKeys { it in keep })
    }

    override fun onCleared() {
        speaker.stop()
        if (saveJob?.isActive == true) runBlocking { store.save(pruned()) }
    }

    private fun List<String>.flip(id: String) = if (id in this) this - id else listOf(id) + this

    private companion object {
        const val SPEAK_ID = "video:"
        const val MAX_TOPIC_TRIES = 3
        const val MAX_RECENT = 30
        const val MAX_TOPICS = 20
        const val COMPLETE_SHARE = 0.9
        const val SAVE_DELAY_MS = 1000L
    }
}
