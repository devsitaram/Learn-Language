package com.learn.deutsch.features.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.BuildConfig
import com.learn.deutsch.R
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.data.ThemeMode
import com.learn.deutsch.ui.theme.LabelText
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.DropdownButton
import com.learn.deutsch.utils.components.LocalAppSnackbar
import com.learn.deutsch.utils.components.LocalLanguages
import com.learn.deutsch.utils.components.SettingsTarget
import com.learn.deutsch.utils.components.SmallSwitch
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.clearTextIcon
import com.learn.deutsch.utils.components.label
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import com.learn.deutsch.utils.components.short
import com.learn.deutsch.utils.core.AppLocale
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.asString
import com.learn.deutsch.utils.core.hasInternet
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.utils.noRippleClickable
import com.learn.deutsch.utils.tts.VoiceChoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SettingsRoute(vm: SettingsViewModel, onNews: () -> Unit = {}, onGrammar: () -> Unit = {}, onNouns: () -> Unit = {}) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val offline by vm.offline.collectAsStateWithLifecycle()
    val voices by vm.voices.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val clearFocus = { vm.focus.value = null }
    // Runs every time the screen is shown, so voices installed meanwhile in system settings appear.
    LaunchedEffect(Unit) { vm.refreshVoices(); vm.refreshOffline(); vm.refreshStorage() }
    val s = settings ?: return
    // Pull down: re-check installed voices and downloaded offline models.
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                vm.refreshVoices()
                vm.refreshStorage()
                vm.refreshOffline().join()
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            CardContentView(
                text = stringResource(R.string.news_title),
                prefixImageVector = Icons.Outlined.Newspaper,
                onClick = onNews,
            )
            CardContentView(
                text = stringResource(R.string.grammar_title),
                prefixImageVector = Icons.AutoMirrored.Outlined.MenuBook,
                onClick = onGrammar,
            )
            CardContentView(
                text = stringResource(R.string.nouns_title),
                prefixImageVector = Icons.Outlined.Translate,
                onClick = onNouns,
            )
            AppLanguageSection()

            SpeechSpeedSection(s.speechRate, vm::setSpeechRate)
            OnlineServicesSection(s, vm)
            OfflineAndVoiceSection(offline, voices, vm, focus, clearFocus)
            AppearanceSection(s.themeMode, vm::setThemeMode)
            NepaliSection(s.nepaliEnabled, vm::setNepaliEnabled)
            AboutSection(vm)
            Section(R.string.settings_privacy) {
                Text(
                    text = stringResource(R.string.settings_privacy_text),
                    style = LabelText
                )
            }
        }
    }
}

/** A tappable card that opens another screen: optional leading icon, title, trailing icon (arrow by default). */
@Composable
private fun CardContentView(
    text: String,
    prefixImageVector: ImageVector? = null,
    suffixImageVector: ImageVector? = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    onClick: () -> Unit
) = Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        prefixImageVector?.let {
            Icon(
                imageVector = it,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        )
        suffixImageVector?.let { Icon(imageVector = it, contentDescription = null) }
    }
}

/**
 * A card. With a [title] it starts collapsed: tapping the title row shows or hides [content].
 * [focused] = true (Settings opened at this section, e.g. from an error's "Fix it") expands it,
 * scrolls it into view (or just the part [scrollTo] marks) and then calls [onFocused].
 */
@Composable
private fun Section(
    @StringRes title: Int? = null,
    focused: Boolean = false,
    onFocused: () -> Unit = {},
    scrollTo: BringIntoViewRequester? = null,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(title == null) }
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        expanded = true
        delay(350.milliseconds) // after the expand animation, so the whole card scrolls into view
        (scrollTo ?: requester).bringIntoView()
        onFocused()
    }
    Card(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .noRippleClickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(it),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                    )
                }
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            }
        }
    }
}

/**
 * One "Dark mode" switch instead of System / Light / Dark buttons.
 *
 * The switch always shows what is on screen: while the user has never touched it (SYSTEM), it
 * reflects the phone's own dark-mode setting. Flipping it stores an explicit DARK or LIGHT.
 */
@Composable
private fun AppearanceSection(mode: ThemeMode, onMode: (ThemeMode) -> Unit) =
    Section { // R.string.settings_appearance
        // Must match MainActivity: SYSTEM follows the phone, LIGHT/DARK are fixed. If LIGHT followed
        // the phone too, the switch would show "on" over a light app on a dark-mode phone.
        val isDark = when (mode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        // Only the switch toggles; the label just names the current mode.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(if (isDark) R.string.settings_dark_mode else R.string.settings_light_mode),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall
            )
            SmallSwitch(
                checked = isDark,
                onCheckedChange = { dark -> onMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) },
                modifier = Modifier.testTag("theme_mode"),
            )
        }
    }

/** English / Deutsch dropdown for the app's own text. Recreating the activity applies it at once. */
@Composable
private fun AppLanguageSection() = Section {
    val activity = LocalActivity.current ?: return@Section
    // The language on screen now: the saved choice, or the phone's language before any choice.
    val current = if (activity.resources.configuration.locales[0].language == "de") "de" else "en"
    val labels = mapOf(
        "en" to "${Language.ENGLISH.flag} ${stringResource(R.string.app_language_en)}",
        "de" to "${Language.GERMAN.flag} ${stringResource(R.string.app_language_de)}",
    )
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.settings_app_language),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
        )
        Box {
            DropdownButton(Language.entries.first { it.tag == current }.short) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AppLocale.options.forEach { tag ->
                    DropdownMenuItem(
                        text = { Text(labels.getValue(tag)) },
                        onClick = {
                            open = false
                            if (tag != current) {
                                AppLocale.set(activity, tag)
                                activity.recreate()
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Nepali on/off. Off (default): the app is English and German only. On: Nepali comes back in
 * the Translate cards, every language picker, History and the per-language settings.
 */
@Composable
private fun NepaliSection(enabled: Boolean, onEnabled: (Boolean) -> Unit) = Section {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "${Language.NEPALI.flag} ${stringResource(R.string.settings_nepali)}",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                stringResource(R.string.settings_nepali_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SmallSwitch(
            checked = enabled,
            onCheckedChange = onEnabled,
            modifier = Modifier.testTag("nepali_enabled")
        )
    }
}

/** Normal / Fast / Very fast / Slow for every read-aloud in the app (Translate, Conversation, AI tutor). */
@Composable
private fun SpeechSpeedSection(rate: SpeechRate, onRate: (SpeechRate) -> Unit) = Section {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.translate_speed),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall
        )
        Box {
            DropdownButton(stringResource(rate.labelRes)) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                SpeechRate.entries.forEach { r ->
                    DropdownMenuItem(
                        text = { Text(stringResource(r.labelRes)) },
                        onClick = {
                            open = false
                            onRate(r)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Which online services the app uses, in one card: the translation provider and the AI service
 * (base URL, model, key) behind every AI feature.
 */
@Composable
private fun OnlineServicesSection(s: AppSettings, vm: SettingsViewModel) =
    Section(R.string.settings_online) {
        SubHeading(R.string.settings_provider)
        ProviderContent(s, vm)
        HorizontalDivider()
        SubHeading(R.string.settings_ai)
        AiContent(s, vm)
    }

@Composable
private fun ProviderContent(s: AppSettings, vm: SettingsViewModel) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProviderMode.entries.forEach { m ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = s.mode == m,
                        role = Role.RadioButton,
                        onClick = { vm.setMode(m) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = s.mode == m, onClick = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(stringResource(m.labelRes))
                    Text(
                        stringResource(m.descriptionRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SavedTextField(R.string.settings_proxy_url, s.proxyUrl, vm::setProxyUrl)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_offline_fallback), Modifier.weight(1f))
            SmallSwitch(
                checked = s.offlineFallback,
                onCheckedChange = { vm.setOfflineFallback(it) })
        }
    }

/**
 * Everything for using the app without internet, in one card: offline translation, the offline
 * AI and voices / voice input. An error's "Download offline AI" or "Fix it" opens this card and
 * scrolls to its part.
 */
@Composable
private fun OfflineAndVoiceSection(
    offline: OfflineState,
    voices: Map<Language, VoiceChoice>,
    vm: SettingsViewModel,
    focus: SettingsTarget?,
    onFocused: () -> Unit,
) {
    val aiPart = remember { BringIntoViewRequester() }
    val voicePart = remember { BringIntoViewRequester() }
    val languages = LocalLanguages.current
    Section(
        R.string.settings_offline_voice,
        focused = focus == SettingsTarget.OFFLINE_AI || focus == SettingsTarget.VOICES,
        onFocused = onFocused,
        scrollTo = if (focus == SettingsTarget.VOICES) voicePart else aiPart,
    ) {
        SubHeading(R.string.settings_offline)
        OfflineTranslationContent(offline, vm)
        HorizontalDivider()
        Column(
            Modifier.bringIntoViewRequester(aiPart),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubHeading(R.string.offline_ai_title)
            OfflineAiContent(vm)
        }
        HorizontalDivider()
        Column(
            Modifier.bringIntoViewRequester(voicePart),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubHeading(R.string.settings_voices)
            VoiceContent(voices, vm.speechAvailable, vm::refreshVoices) {
                vm.downloadOfflineSpeech(
                    languages
                )
            }
        }
    }
}

/** "✓ Downloaded" and a Delete button in the danger (error) color, for anything downloaded. */
@Composable
private fun DownloadedDelete(onDelete: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = onDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.action_delete), Modifier.padding(start = 4.dp))
        }
    }

/** A part's heading inside a card. */
@Composable
private fun SubHeading(@StringRes text: Int) =
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary
    )

/** Download / delete the ML Kit offline translation model per language. */
@Composable
private fun OfflineTranslationContent(state: OfflineState, vm: SettingsViewModel) {
    Text(
        stringResource(R.string.settings_offline_hint),
        style = MaterialTheme.typography.bodySmall
    )
    LocalLanguages.current.forEach { l ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(l.label(), Modifier.weight(1f))
            when {
                !vm.offlineSupported(l) -> Text(
                    stringResource(R.string.settings_offline_unsupported),
                    color = MaterialTheme.colorScheme.error
                )

                l in state.downloading -> CircularProgressIndicator(
                    Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )

                l in state.downloaded -> DownloadedDelete { vm.deleteModel(l) }

                else -> OutlinedButton(onClick = { vm.download(l) }) { Text(stringResource(R.string.settings_offline_download)) }
            }
        }
    }
    state.message?.let { msg ->
        val text = msg.asString()
        val isSuccess = (msg as? UiText.Res)?.id == R.string.settings_model_ready
        val snackbar = LocalAppSnackbar.current
        if (snackbar != null) {
            LaunchedEffect(msg) {
                try {
                    snackbar.show(
                        AppSnackbarMessage(
                            text = text,
                            tone = if (isSuccess) SnackbarTone.SUCCESS else SnackbarTone.ERROR,
                        )
                    )
                } finally {
                    vm.clearOfflineMessage()
                }
            }
        } else {
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Download / cancel / delete the on-device model the AI features use without internet. */
@Composable
private fun OfflineAiContent(vm: SettingsViewModel) {
    val ready by vm.localAiReady.collectAsStateWithLifecycle()
    val progress by vm.localAiProgress.collectAsStateWithLifecycle()
    val error by vm.localAiError.collectAsStateWithLifecycle()
    Text(stringResource(R.string.offline_ai_hint), style = MaterialTheme.typography.bodySmall)
    val p = progress
    when {
        p != null -> {
            Text(stringResource(R.string.offline_ai_downloading, (p * 100).toInt()))
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = vm::cancelLocalAiDownload) { Text(stringResource(R.string.action_cancel)) }
        }

        ready -> DownloadedDelete { vm.deleteLocalAi() }
        else -> OutlinedButton(onClick = vm::startLocalAiDownload) { Text(stringResource(R.string.offline_ai_download)) }
    }
    error?.let { err ->
        val text = err.asString()
        val snackbar = LocalAppSnackbar.current
        if (snackbar != null) {
            LaunchedEffect(err) {
                try {
                    snackbar.show(
                        AppSnackbarMessage(
                            text,
                            SnackbarTone.ERROR,
                            duration = SnackbarDuration.Long
                        )
                    )
                } finally {
                    vm.clearLocalAiError()
                }
            }
        } else {
            Text(
                text,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Read-aloud voices and voice input (speech errors' "Fix it" scrolls here). */
@Composable
private fun VoiceContent(
    voices: Map<Language, VoiceChoice>,
    speechAvailable: Boolean,
    onRefresh: () -> Unit,
    onDownloadOfflineSpeech: () -> Unit,
) {
    val context = LocalContext.current
    val notSupported = stringResource(R.string.not_supported_on_device)
    val showSnackbar = rememberSnackbarDispatcher()

    // System screens differ between devices; some have no TTS install or settings activity at all.
    fun open(intent: Intent) = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        showSnackbar(
            AppSnackbarMessage(
                notSupported,
                SnackbarTone.ERROR,
                duration = SnackbarDuration.Long
            )
        )
    }
    Text(stringResource(if (speechAvailable) R.string.settings_speech_available else R.string.settings_speech_unavailable))
    LocalLanguages.current.forEach { l ->
        val [status, isError] = when (val v = voices[l]) {
            is VoiceChoice.Native -> uiText(R.string.settings_voice_installed) to false
            is VoiceChoice.Fallback -> v.note to false
            is VoiceChoice.Unavailable -> v.reason to true
            null -> uiText(R.string.settings_checking) to false
        }
        Text(
            stringResource(R.string.settings_voice_line, l.label(), status.asString()),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }) {
            Text(stringResource(R.string.settings_install_voice))
        }
        OutlinedButton(onClick = { open(Intent("com.android.settings.TTS_SETTINGS")) }) {
            Text(
                stringResource(R.string.settings_tts)
            )
        }
        TextButton(onClick = onRefresh) { Text(stringResource(R.string.settings_refresh)) }
    }
    // Voice input without internet needs the phone's offline speech pack for the language.
    Text(
        stringResource(R.string.settings_offline_speech_hint),
        style = MaterialTheme.typography.bodySmall
    )
    val requested = stringResource(R.string.settings_offline_speech_requested)
    val needsInternet = stringResource(R.string.settings_offline_speech_needs_internet)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Android 13+ lets the app ask for the pack itself; older phones only have the settings screen.
        if (Build.VERSION.SDK_INT >= 33) {
            OutlinedButton(onClick = {
                if (context.hasInternet()) {
                    onDownloadOfflineSpeech()
                    showSnackbar(
                        AppSnackbarMessage(
                            requested,
                            SnackbarTone.SUCCESS,
                            duration = SnackbarDuration.Long
                        )
                    )
                } else {
                    showSnackbar(AppSnackbarMessage(needsInternet, SnackbarTone.ERROR))
                }
            }) { Text(stringResource(R.string.settings_offline_speech_download)) }
        }
        OutlinedButton(onClick = { open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }) {
            Text(stringResource(R.string.settings_voice_input))
        }
    }
}

/**
 * The app version ("v1.0(1)") and what the app uses on the phone (the app itself, the offline AI, cache, other data), with
 * buttons to clear the cache and old history. Both also happen automatically (see AppStorage).
 */
@Composable
private fun AboutSection(vm: SettingsViewModel) = Section(R.string.settings_about) {
    Text(
        text = stringResource(
            R.string.settings_version,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    val context = LocalContext.current
    val usage by vm.storageUsage.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    val showSnackbar = rememberSnackbarDispatcher()
    val resources = LocalResources.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    val u = usage
    if (u == null) {
        Text(text = stringResource(R.string.settings_checking))
    } else {
        Text(
            text = stringResource(R.string.storage_app, size(u.app)),
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = stringResource(R.string.storage_model, size(u.model)),
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = stringResource(R.string.storage_cache, size(u.cache)),
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = stringResource(R.string.storage_other, size(u.other)),
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = stringResource(R.string.storage_total, size(u.total)),
            style = MaterialTheme.typography.bodySmall
        )
    }
    Text(
        text = stringResource(R.string.storage_hint),
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Justify
    )
    val cleared = stringResource(R.string.storage_cache_cleared)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            vm.clearCache { showSnackbar(AppSnackbarMessage(cleared, SnackbarTone.SUCCESS)) }
        }) { Text(stringResource(R.string.storage_clear_cache)) }
        OutlinedButton(onClick = {
            confirmDelete = true
        }) { Text(stringResource(R.string.storage_delete_history)) }
    }
    // Deleting all history (★ favourites too) can't be undone, so it is confirmed first.
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.storage_delete_history_title)) },
        text = { Text(stringResource(R.string.storage_delete_history_text)) },
        confirmButton = {
            TextButton(
                onClick = {
                    confirmDelete = false
                    vm.deleteHistory { n ->
                        showSnackbar(
                            AppSnackbarMessage(
                                resources.getQuantityString(
                                    R.plurals.storage_history_deleted,
                                    n,
                                    n
                                ), SnackbarTone.SUCCESS
                            )
                        )
                    }
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = {
            TextButton(onClick = {
                confirmDelete = false
            }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun AiContent(s: AppSettings, vm: SettingsViewModel) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_ai_hint), style = MaterialTheme.typography.bodySmall)
        SavedTextField(R.string.settings_ai_url, s.aiBaseUrl, vm::setAiBaseUrl)
        SavedTextField(R.string.settings_ai_model, s.aiModel, vm::setAiModel)
        SavedTextField(R.string.settings_ai_api_key, s.aiApiKey, vm::setAiApiKey)
    }

/** Local edit buffer with an explicit Save, so typing never fights asynchronous DataStore writes. */
@Composable
private fun SavedTextField(@StringRes label: Int, value: String, onSave: (String) -> Unit) {
    var text by rememberSaveable(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppTextField(
            value = text, onValueChange = { text = it }, modifier = Modifier.weight(1f),
            label = { Text(stringResource(label)) },
            // Clearing only empties the field; Save still applies it (a cleared AI field = free default).
            trailingIcon = clearTextIcon(text) { text = "" },
            singleLine = true,
        )
        TextButton(
            onClick = { onSave(text) },
            enabled = text.trim() != value
        ) { Text(stringResource(R.string.action_save)) }
    }
}
