package com.learn.deutsch.features.dashboard.media.newsArticles

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.features.translation.TranslationRepository
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** An AI tool on an article; [label] is also the result card's title. */
enum class NewsTool(@StringRes val label: Int, val task: String) {
    SUMMARY(R.string.news_summary, "Summarize this news article in 3 short sentences."),
    KEY_FACTS(R.string.news_key_facts, "List the key facts of this news article as short lines starting with \"• \"."),
    QUESTIONS(R.string.news_questions, "Write 3 comprehension questions about this news article, each followed by its answer on the next line."),
    EXPLAIN(R.string.news_explain, "Pick the 5 hardest words or phrases in this news article and explain each in one simple line: \"word – meaning\"."),
}

data class NewsUiState(
    val library: NewsLibrary = NewsLibrary(),
    /** 0: news, 1: videos. Kept while an article or video is open. */
    val tab: Int = 0,
    val query: String = "",
    val articles: List<Article> = emptyList(),
    val shown: Int = NewsViewModel.PAGE,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: UiText? = null,
    val open: Article? = null,
    @StringRes val aiTitle: Int? = null,
    val aiText: String? = null,
    val aiLoading: Boolean = false,
    val videos: List<NewsVideo> = emptyList(),
    val videoLoading: Boolean = false,
    val videoError: UiText? = null,
    val playing: NewsVideo? = null,
) {
    val page: List<Article> get() = articles.take(shown)

    /** Recent searches and publishers that start like the query. */
    val suggestions: List<String>
        get() {
            val q = normalize(query.trim())
            if (q.isEmpty()) return library.searches
            return (library.searches + FEEDS.map { it.source }.distinct())
                .filter { normalize(it).startsWith(q) && normalize(it) != q }.take(6)
        }
}

@HiltViewModel
class NewsViewModel @Inject constructor(
    private val repo: NewsRepository,
    private val assistant: AiAssistant,
    private val translation: TranslationRepository,
    val speaker: Speaker,
) : ViewModel() {
    private val _state = MutableStateFlow(NewsUiState())
    val state: StateFlow<NewsUiState> = _state.asStateFlow()
    val videosConfigured get() = repo.videosConfigured

    private var newsJob: Job? = null
    private var videoJob: Job? = null
    private var aiJob: Job? = null
    private var random = Random(System.nanoTime())

    init {
        viewModelScope.launch {
            // Saved and History moved to Media's own sections; an old choice of them falls back to Germany.
            val loaded = repo.load()
            val library = if (loaded.category == NewsCategory.SAVED || loaded.category == NewsCategory.HISTORY) loaded.copy(category = NewsCategory.GERMANY) else loaded
            _state.update { it.copy(library = library) }
            loadNews()
        }
    }

    private val lib get() = _state.value.library

    private fun saveLibrary(change: (NewsLibrary) -> NewsLibrary) {
        _state.update { it.copy(library = change(it.library)) }
        viewModelScope.launch { catchingNonCancel { repo.save(lib) } }
    }

    fun setTab(tab: Int) {
        _state.update { it.copy(tab = tab, query = "") }
        if (tab == 0) loadNews() else if (_state.value.videos.isEmpty()) loadVideos()
    }

    // ---------------------------------------------------------------- news

    /** Loads the category (or, with a query, searches every feed allowed by the filters). */
    private fun loadNews(force: Boolean = false, debounce: Boolean = false) {
        newsJob?.cancel()
        newsJob = viewModelScope.launch {
            if (debounce) delay(350.milliseconds)
            val s = _state.value
            val q = s.query.trim()
            _state.update { it.copy(loading = !force, refreshing = force, error = null) }
            val feeds = feedsFor(if (q.isEmpty()) lib.category else null, lib.filters)
            catchingNonCancel { repo.articles(feeds, force) }
                .onSuccess { all ->
                    // Germany: German-language news first (DW English after), each newest first.
                    val preferred = if (q.isEmpty() && lib.category == NewsCategory.GERMANY) Language.GERMAN else null
                    val list = rank(all.filter { matches(it, q) }, random, preferred)
                    _state.update { it.copy(articles = list, shown = PAGE, loading = false, refreshing = false) }
                }
                .onFailure { e ->
                    _state.update { it.copy(loading = false, refreshing = false, error = e.toUiText(R.string.news_error)) }
                }
        }
    }

    fun setCategory(c: NewsCategory) {
        saveLibrary { it.copy(category = c) }
        _state.update { it.copy(query = "") }
        loadNews()
    }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        if (_state.value.tab == 0) loadNews(debounce = true)
    }

    /** The search key was pressed: remember the query (videos are searched only then, to save quota). */
    fun submitSearch() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        saveLibrary { it.copy(searches = (listOf(q) + it.searches.filter { s -> !s.equals(q, true) }).take(MAX_SEARCHES)) }
        if (_state.value.tab == 1) loadVideos()
    }

    fun clearSearches() = saveLibrary { it.copy(searches = emptyList()) }

    /** Pull to refresh: fetch again and mix the order anew. */
    fun refresh() {
        random = Random(System.nanoTime())
        if (_state.value.tab == 0) loadNews(force = true) else loadVideos()
    }

    fun loadMore() = _state.update { if (it.shown < it.articles.size) it.copy(shown = it.shown + PAGE) else it }

    fun setFilters(f: NewsFilters) {
        saveLibrary { it.copy(filters = f) }
        _state.update { it.copy(videos = emptyList()) }
        if (_state.value.tab == 0) loadNews() else loadVideos()
    }

    fun toggleBookmark(a: Article) = saveLibrary {
        val saved = it.bookmarks.any { b -> b.url == a.url }
        it.copy(bookmarks = if (saved) it.bookmarks.filter { b -> b.url != a.url } else listOf(a) + it.bookmarks)
    }

    fun open(a: Article) {
        aiJob?.cancel()
        _state.update { it.copy(open = a, aiTitle = null, aiText = null, aiLoading = false) }
        saveLibrary { it.copy(history = (listOf(a) + it.history.filter { h -> h.url != a.url }).take(MAX_HISTORY)) }
    }

    fun close() {
        aiJob?.cancel()
        speaker.stop()
        _state.update { it.copy(open = null) }
    }

    fun related(a: Article): List<Article> = related(a, repo.loaded())

    suspend fun image(url: String, width: Int = 640) = repo.image(url, width)

    private fun text(a: Article) = "${a.title}\n\n${a.description}"

    fun runTool(tool: NewsTool) = ai(tool.label) {
        val reply = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
        assistant.newsTool("${tool.task} Reply in $reply.", text(it))
    }

    fun translate(to: Language) = ai(R.string.news_translate) {
        translation.translate(text(it), it.language, to).text
    }

    private fun ai(@StringRes title: Int, block: suspend (Article) -> String) {
        val a = _state.value.open ?: return
        aiJob?.cancel()
        _state.update { it.copy(aiTitle = title, aiText = null, aiLoading = true) }
        aiJob = viewModelScope.launch {
            val result = catchingNonCancel { block(a) }
            _state.update {
                it.copy(aiLoading = false, aiText = result.getOrNull()?.takeIf { t -> t.isNotBlank() })
            }
            if (result.isFailure || _state.value.aiText == null) _state.update { it.copy(aiTitle = R.string.news_ai_failed) }
        }
    }

    fun listen(a: Article, rate: Float) = speaker.speak(text(a), a.language, rate, a.url)

    // videos
    private fun loadVideos() {
        if (!repo.videosConfigured) return
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            _state.update { it.copy(videoLoading = true, videoError = null) }
            val c = lib.videoCategory
            val q = _state.value.query.trim()
            // German by default (every category); one other language picked in the filters overrides it.
            val language = lib.filters.languages.singleOrNull() ?: Language.GERMAN
            val query = q.ifEmpty { if (language == Language.GERMAN) c.german else c.query }
            catchingNonCancel { repo.videos(query, language.tag, newest = q.isEmpty() && c.newest) }
                .onSuccess { v -> _state.update { it.copy(videos = v, videoLoading = false) } }
                .onFailure { e -> _state.update { it.copy(videoLoading = false, videoError = e.toUiText(R.string.news_error)) } }
        }
    }

    fun setVideoCategory(c: VideoCategory) {
        saveLibrary { it.copy(videoCategory = c) }
        _state.update { it.copy(query = "") }
        loadVideos()
    }

    fun play(v: NewsVideo) {
        _state.update { it.copy(playing = v) }
        saveLibrary {
            it.copy(
                watched = (listOf(v.id) + it.watched.filter { id -> id != v.id }).take(MAX_HISTORY),
                videoHistory = (listOf(v) + it.videoHistory.filter { h -> h.id != v.id }).take(MAX_HISTORY),
            )
        }
    }

    /** Media's History: delete an article or a news video from it. */
    fun removeHistory(a: Article) = saveLibrary { it.copy(history = it.history.filter { h -> h.url != a.url }) }
    fun removeVideoHistory(v: NewsVideo) = saveLibrary { it.copy(videoHistory = it.videoHistory.filter { h -> h.id != v.id }) }

    fun toggleSavedVideo(v: NewsVideo) = saveLibrary {
        val saved = it.savedVideos.any { s -> s.id == v.id }
        it.copy(savedVideos = if (saved) it.savedVideos.filter { s -> s.id != v.id } else listOf(v) + it.savedVideos)
    }

    /** Plays the video [delta] places away in the list (1 = next, -1 = previous), if there is one. */
    fun step(delta: Int) {
        val s = _state.value
        val i = s.videos.indexOfFirst { it.id == s.playing?.id }
        if (i >= 0) s.videos.getOrNull(i + delta)?.let(::play)
    }

    fun closeVideo() = _state.update { it.copy(playing = null) }

    companion object {
        const val PAGE = 10
        const val MAX_HISTORY = 100
        const val MAX_SEARCHES = 20
    }
}
