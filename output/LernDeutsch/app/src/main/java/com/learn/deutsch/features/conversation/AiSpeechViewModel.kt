package com.learn.deutsch.features.conversation

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.TopicPhotos
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.data.DEFAULT_MUSIC_VOLUME
import com.learn.deutsch.network.MusicTrack
import com.learn.deutsch.network.TopicMusic
import com.learn.deutsch.utils.tts.StoryMusic
import com.learn.deutsch.utils.tts.SoundMood
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * [story] is exactly what is read aloud: the headline (its first [titleLength] characters), a blank
 * line, then the paragraphs. It was written in [storyLanguage], which stays fixed even if
 * [language] changes afterward. [images] are the topic's photos (Wikipedia first, then other
 * sites), empty until loaded or if none.
 */
data class StoryUiState(
    val topic: String = "",
    val language: Language = Language.GERMAN,
    val micLanguage: Language = Language.ENGLISH,
    val background: Boolean = true,
    val loading: Boolean = false,
    val story: String? = null,
    val titleLength: Int = 0,
    val images: List<StoryPhoto> = emptyList(),
    val storyTopic: String = "",
    val storyLanguage: Language = Language.GERMAN,
    /** Built-in background the AI picked for this story's topic (used offline / without a track). */
    val storyMood: SoundMood = SoundMood.CALM,
    /** Real background music for the topic, null until found (or offline: [storyMood] plays). */
    val music: MusicTrack? = null,
    /**
     * Start of the word where reading stopped (a tapped word, ⏸, or an automatic pause): it is
     * highlighted with a ▶ next to it that continues from there. Null while reading or unread.
     */
    val marker: Int? = null,
    val error: UiText? = null,
)

/** A topic photo ready to draw, its [site] and full [credit] (e.g. "Koshyk · Flickr · CC BY 2.0"). */
data class StoryPhoto(val image: ImageBitmap, val site: String, val credit: String)

/** "AI Stories" tab: the AI explains any topic documentary-style and reads it aloud over calm music. */
@HiltViewModel
class StoryViewModel @Inject constructor(
    private val assistant: AiAssistant,
    private val images: TopicPhotos,
    private val musicSearch: TopicMusic,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(StoryUiState())
    val state: StateFlow<StoryUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state

    /** The user's last topics (newest first, max 5), shown as chips instead of fixed examples. */
    val recentTopics: StateFlow<List<String>> =
        settings.recentTopics.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val music = StoryMusic()

    /** Background music volume (0..1): heard at once while dragging, saved when the drag ends. */
    private val _musicVolume = MutableStateFlow(DEFAULT_MUSIC_VOLUME)
    val musicVolume: StateFlow<Float> = _musicVolume.asStateFlow()
    private var job: Job? = null

    /** Typing pause before the topic is explained automatically. */
    private var autoTell: Job? = null

    init {
        viewModelScope.launch { setMusicVolume(settings.settings.first().musicVolume) }
        // The music plays exactly while the story is read aloud (and the switch is on). A track
        // found while reading replaces the built-in music at once.
        viewModelScope.launch {
            combine(
                speaker.state.map { it.speakingId == SPEAK_ID },
                _state.map { it.background },
                _state.map { it.music },
            ) { reading, on, track -> (reading && on) to track }
                .distinctUntilChanged()
                .collect { [play, track] -> if (play) music.start(track, _state.value.storyMood) else music.stop() }
        }
        // Paused (top ⏸, tab switch, app in background): mark the word it stopped at.
        viewModelScope.launch {
            speaker.state.map { it.pausedId == SPEAK_ID }.distinctUntilChanged().collect { paused ->
                if (paused) _state.update { it.copy(marker = speaker.state.value.spokenRange?.first ?: it.marker ?: 0) }
            }
        }
    }

    /** Typed topic: explained automatically once the user stops typing for [AUTO_TELL_MS]. */
    fun setTopic(t: String) {
        _state.update { it.copy(topic = t) }
        autoTell?.cancel()
        if (t.isNotBlank()) autoTell = viewModelScope.launch {
            delay(AUTO_TELL_MS.milliseconds)
            tell()
        }
    }

    /** A suggestion chip: nothing more to type, so explain it at once. */
    fun removeTopic(t: String) = viewModelScope.launch { settings.removeRecentTopic(t) }

    fun pickTopic(t: String) {
        autoTell?.cancel()
        _state.update { it.copy(topic = t) }
        tell()
    }
    fun setLanguage(l: Language) = _state.update { it.copy(language = l) }
    fun setMicLanguage(l: Language) = _state.update { it.copy(micLanguage = l) }
    fun setBackground(on: Boolean) = _state.update { it.copy(background = on) }

    fun setMusicVolume(v: Float) {
        _musicVolume.value = v
        music.volume = v
    }

    fun saveMusicVolume() = viewModelScope.launch { settings.setMusicVolume(_musicVolume.value) }

    /**
     * Asks the AI about the topic, then reads it aloud straight away. An empty topic does nothing,
     * and the topic already shown (same language) is not fetched again: ▶ replays it.
     */
    fun tell() {
        autoTell?.cancel()
        val s = _state.value
        val topic = s.topic.trim()
        if (topic.isEmpty()) return
        if (s.story != null && topic == s.storyTopic && s.language == s.storyLanguage && !s.loading) return
        job?.cancel() // a newer topic replaces one still loading
        speech.stop()
        speaker.stop()
        _state.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch {
            catchingNonCancel { assistant.story(topic, s.language) }
                .onSuccess { story ->
                    val spoken = listOf(story.title, story.text).filter { it.isNotBlank() }.joinToString("\n\n")
                    _state.update {
                        it.copy(
                            loading = false,
                            story = spoken,
                            titleLength = story.title.length,
                            images = emptyList(),
                            storyTopic = topic,
                            storyLanguage = s.language,
                            storyMood = SoundMood.from(story.mood),
                            music = null,
                            marker = null,
                        )
                    }
                    // Real music for the topic, found while the narration starts; optional too.
                    launch {
                        val track = musicSearch.find(story.music)
                        _state.update { if (it.story == spoken) it.copy(music = track) else it }
                    }
                    launch { settings.addRecentTopic(topic) }
                    // The photos arrive while the narration is already playing; they are optional.
                    launch {
                        val photos = images.photos(story.wikiTitle).map { StoryPhoto(it.bitmap.asImageBitmap(), it.site, it.credit) }
                        _state.update { if (it.story == spoken) it.copy(images = photos) else it }
                    }
                    speak(spoken, s.language)
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.toUiText(R.string.error_ai_failed)) } }
        }
    }

    /** The top button: ⏸ while reading (the ▶ then appears in the text); otherwise read from the top. */
    fun toggleSpeak() {
        val s = _state.value
        val story = s.story ?: return
        if (speaker.state.value.speakingId == SPEAK_ID) {
            speaker.pause()
        } else {
            _state.update { it.copy(marker = null) }
            viewModelScope.launch { speak(story, s.storyLanguage) }
        }
    }

    /** A tapped word: reading stops there (if it was running) and the ▶ moves next to that word. */
    fun markWord(at: Int) {
        _state.value.story ?: return
        val t = speaker.state.value
        if (t.speakingId == SPEAK_ID || t.pausedId == SPEAK_ID) speaker.stop()
        _state.update { it.copy(marker = at) }
    }

    /** The ▶ in the text: continue reading from the marked word. */
    fun continueFromMarker() {
        val s = _state.value
        val story = s.story ?: return
        val from = s.marker ?: 0
        _state.update { it.copy(marker = null) }
        viewModelScope.launch { speak(story, s.storyLanguage, from) }
    }

    private suspend fun speak(text: String, language: Language, from: Int = 0) =
        speaker.speak(text, language, settings.settings.first().speechRate.rate, SPEAK_ID, from)

    /**
     * Voice input for the topic, in [StoryUiState.micLanguage]: listens until the user has been
     * silent for a moment (1.5 s at Fast listening speed, 2 s at Normal and Slow), then explains
     * what was said. Silence alone does nothing. Tapping stop explains what was heard so far.
     */
    fun toggleMic() {
        if (speech.state.value.listening != null) {
            speech.stop()
            tell()
            return
        }
        autoTell?.cancel()
        speaker.stop()
        viewModelScope.launch {
            val silenceMs = settings.settings.first().speechRate.silenceMs
            speech.start(_state.value.micLanguage, object : SpeechListener {
                // Not setTopic: no typing timer while the user is still speaking.
                override fun onPartial(text: String) = _state.update { it.copy(topic = text) }
                override fun onFinal(text: String) {
                    _state.update { it.copy(topic = text) }
                    tell()
                }
            }, silenceMs)
        }
    }

    /** Called when another Conversation tab is selected: they share the microphone and speaker. */
    fun stopActiveVoice() {
        autoTell?.cancel()
        job?.cancel()
        _state.update { it.copy(loading = false) }
        speech.stop()
        if (speaker.state.value.speakingId == SPEAK_ID) speaker.pause() // ▶ continues it later
    }

    fun dismissMessages() {
        _state.update { it.copy(error = null) }
        speech.clearError()
        speaker.clearNotice()
    }

    override fun onCleared() {
        music.release()
        speech.stop()
    }

    companion object {
        const val SPEAK_ID = "story"
        const val AUTO_TELL_MS = 2_000L
    }
}
