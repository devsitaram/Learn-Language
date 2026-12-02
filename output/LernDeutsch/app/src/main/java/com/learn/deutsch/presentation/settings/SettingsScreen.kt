package com.learn.deutsch.presentation.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.core.AppLocale
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.asString
import com.learn.deutsch.core.uiText
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.data.ThemeMode
import com.learn.deutsch.presentation.components.SmallSwitch
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.label
import com.learn.deutsch.tts.VoiceChoice
import com.learn.deutsch.ui.theme.LabelText
import com.learn.deutsch.utils.noRippleClickable
import kotlinx.coroutines.launch

@Composable
fun SettingsRoute(vm: SettingsViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val offline by vm.offline.collectAsStateWithLifecycle()
    val voices by vm.voices.collectAsStateWithLifecycle()
    // Runs every time the screen is shown, so voices installed meanwhile in system settings appear.
    LaunchedEffect(Unit) { vm.refreshVoices(); vm.refreshOffline() }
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
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            AppearanceSection(s.themeMode, vm::setThemeMode)
            AppLanguageSection()
            SpeechSpeedSection(s.speechRate, vm::setSpeechRate)
            ProviderSection(s, vm)
            OfflineSection(offline, vm)
            VoiceSection(voices, vm.speechAvailable, vm::refreshVoices)
            AiSection(s, vm)
            Section(R.string.settings_privacy) {
                Text(
                    text = stringResource(R.string.settings_privacy_text),
                    style = LabelText
                )
            }
        }
    }
}

/** A card. With a [title] it starts collapsed: tapping the title row shows or hides [content]. */
@Composable
private fun Section(@StringRes title: Int? = null, content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(title == null) }
    Card(Modifier.fillMaxWidth()) {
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
                        style = MaterialTheme.typography.titleMedium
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
                style = MaterialTheme.typography.titleMedium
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
            style = MaterialTheme.typography.titleMedium,
        )
        Box {
            OutlinedButton(onClick = { open = true }) {
                Text(labels.getValue(current))
                Icon(Icons.Default.ArrowDropDown, null)
            }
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

/** Normal / Fast / Slow for every read-aloud in the app (Translate, Conversation, AI tutor). */
@Composable
private fun SpeechSpeedSection(rate: SpeechRate, onRate: (SpeechRate) -> Unit) = Section {
    Text(stringResource(R.string.translate_speed), style = MaterialTheme.typography.titleMedium)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SpeechRate.entries.forEachIndexed { i, r ->
            SegmentedButton(
                selected = r == rate,
                onClick = { onRate(r) },
                shape = SegmentedButtonDefaults.itemShape(i, SpeechRate.entries.size),
            ) { Text(stringResource(r.labelRes)) }
        }
    }
}

@Composable
private fun ProviderSection(s: AppSettings, vm: SettingsViewModel) =
    Section(R.string.settings_provider) {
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
            SmallSwitch(checked = s.offlineFallback, onCheckedChange = { vm.setOfflineFallback(it) })
        }
    }

@Composable
private fun OfflineSection(state: OfflineState, vm: SettingsViewModel) =
    Section(R.string.settings_offline) {
        Text(
            stringResource(R.string.settings_offline_hint),
            style = MaterialTheme.typography.bodySmall
        )
        Language.entries.forEach { l ->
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

                    l in state.downloaded -> TextButton(onClick = { vm.deleteModel(l) }) {
                        Text(
                            stringResource(R.string.settings_offline_delete)
                        )
                    }

                    else -> OutlinedButton(onClick = { vm.download(l) }) { Text(stringResource(R.string.settings_offline_download)) }
                }
            }
        }
        state.message?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall) }
    }

@Composable
private fun VoiceSection(
    voices: Map<Language, VoiceChoice>,
    speechAvailable: Boolean,
    onRefresh: () -> Unit
) = Section(R.string.settings_voices) {
    val context = LocalContext.current
    val notSupported = stringResource(R.string.not_supported_on_device)

    // System screens differ between devices; some have no TTS install or settings activity at all.
    fun open(intent: Intent) = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, notSupported, Toast.LENGTH_LONG).show()
    }
    Text(stringResource(if (speechAvailable) R.string.settings_speech_available else R.string.settings_speech_unavailable))
    Language.entries.forEach { l ->
        val (status, isError) = when (val v = voices[l]) {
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
}

@Composable
private fun AiSection(s: AppSettings, vm: SettingsViewModel) = Section(R.string.settings_ai) {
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
        OutlinedTextField(
            text, { text = it }, Modifier.weight(1f),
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
