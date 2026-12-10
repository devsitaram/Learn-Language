package com.learn.deutsch.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.LocalAi
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.AppStorage
import com.learn.deutsch.data.StorageUsage
import com.learn.deutsch.utils.components.SettingsTarget
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.data.ThemeMode
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.features.translation.MlKitProvider
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.VoiceChoice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Offline ML Kit models: what is on the device, what is downloading, and the last result. */
data class OfflineState(
    val downloaded: Set<Language> = emptySet(),
    val downloading: Set<Language> = emptySet(),
    val message: UiText? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val mlKit: MlKitProvider,
    private val speaker: Speaker,
    private val speech: SpeechInput,
    private val localAi: LocalAi,
    private val storage: AppStorage,
) : ViewModel() {
    /** Null until DataStore's first read, so the screen never shows defaults that then jump. */
    val settings: StateFlow<AppSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val offline = MutableStateFlow(OfflineState())
    val voices = MutableStateFlow<Map<Language, VoiceChoice>>(emptyMap())
    val speechAvailable = speech.isAvailable
    val localAiReady = localAi.ready

    /** The section Settings should open with, expanded and scrolled into view; null once done. */
    val focus = MutableStateFlow<SettingsTarget?>(null)

    /** What the app uses on the phone; null until measured. */
    val storageUsage = MutableStateFlow<StorageUsage?>(null)
    val localAiProgress = localAi.progress
    val localAiError: StateFlow<UiText?> = localAi.error
        .map { e -> e?.let { uiText(R.string.settings_download_failed, it.toUiText(R.string.error_generic)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // The TTS engine binds asynchronously; check the voices again once it is ready.
        viewModelScope.launch { speaker.state.map { it.ready }.distinctUntilChanged().collect { refreshVoices() } }
    }

    fun offlineSupported(l: Language) = mlKit.mlCode(l) != null

    fun refreshOffline() = viewModelScope.launch {
        catchingNonCancel { mlKit.downloadedLanguages() }
            .onSuccess { d -> offline.update { it.copy(downloaded = d) } }
            .onFailure { e -> offline.update { it.copy(message = e.toUiText(R.string.error_generic)) } }
    }

    fun download(l: Language) = viewModelScope.launch {
        offline.update { it.copy(downloading = it.downloading + l, message = null) }
        catchingNonCancel { mlKit.download(l, wifiOnly = false) }
            .onSuccess {
                offline.update { it.copy(downloaded = it.downloaded + l, message = uiText(R.string.settings_model_ready, uiText(l.nameRes))) }
            }
            .onFailure { e ->
                offline.update { it.copy(message = uiText(R.string.settings_download_failed, e.toUiText(R.string.error_generic))) }
            }
        offline.update { it.copy(downloading = it.downloading - l) }
    }

    fun deleteModel(l: Language) = viewModelScope.launch {
        catchingNonCancel { mlKit.delete(l) }
        refreshOffline()
    }

    /** The download runs app-wide in [LocalAi], so it continues after leaving Settings. */
    fun startLocalAiDownload() = localAi.startDownload()
    fun cancelLocalAiDownload() = localAi.cancelDownload()
    fun clearOfflineMessage() = offline.update { it.copy(message = null) }
    fun clearLocalAiError() = localAi.clearError()

    fun deleteLocalAi() = viewModelScope.launch { localAi.delete() }

    fun refreshVoices() {
        voices.value = speaker.voiceStatus()
    }

    /** Asks the phone for the offline speech packs of the [languages] in use (ignored where unsupported). */
    fun downloadOfflineSpeech(languages: List<Language>) = languages.forEach(speech::downloadOffline)

    fun refreshStorage() = viewModelScope.launch {
        storageUsage.value = catchingNonCancel { storage.usage() }.getOrNull()
    }

    fun clearCache(done: () -> Unit) = viewModelScope.launch {
        storage.clearCache()
        refreshStorage().join()
        done()
    }

    /** [done] gets how many history entries were deleted. */
    fun deleteHistory(done: (Int) -> Unit) = viewModelScope.launch {
        val deleted = storage.deleteAllHistory()
        refreshStorage().join()
        done(deleted)
    }

    fun setThemeMode(m: ThemeMode) = viewModelScope.launch { repo.setThemeMode(m) }
    fun setNepaliEnabled(on: Boolean) = viewModelScope.launch { repo.setNepaliEnabled(on) }
    fun setSpeechRate(r: SpeechRate) = viewModelScope.launch { repo.setSpeechRate(r) }
    fun setMode(m: ProviderMode) = viewModelScope.launch { repo.setMode(m) }
    fun setOfflineFallback(b: Boolean) = viewModelScope.launch { repo.setOfflineFallback(b) }
    fun setProxyUrl(u: String) = viewModelScope.launch { repo.setProxyUrl(u) }
    fun setAiBaseUrl(u: String) = viewModelScope.launch { repo.setAiBaseUrl(u) }
    fun setAiModel(m: String) = viewModelScope.launch { repo.setAiModel(m) }
    fun setAiApiKey(k: String) = viewModelScope.launch { repo.setAiApiKey(k) }
}
