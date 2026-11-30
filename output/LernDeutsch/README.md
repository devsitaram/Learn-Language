# LinguaAI – English · German · Nepali translator

Type or speak in any of three fields (🇬🇧 English, 🇩🇪 German, 🇳🇵 Nepali). The other two fields update automatically. You can listen to every field, hold two-person voice conversations, and ask an AI tutor for grammar explanations.

## Features

| Screen | What it does |
|---|---|
| **Translate** | Three editable cards. The field you edit is the source; the other two are translated after a 500 ms debounce. Outdated requests are cancelled. Each card has mic, speaker, copy and clear buttons, plus a loading indicator. Speech speed: Normal / Slow / Very slow. If you type in the wrong card (e.g. Devanagari in the English card), the app suggests moving the text. |
| **Conversation** | Person A and Person B each pick a language (any pair of en/de/ne). Each person has a microphone; what they say is translated and spoken in the partner's language. Typed input works as a fallback. History is kept in memory only and can be cleared. |
| **AI Assistant** | Ask in any of the three languages. Shows the translation, the original, grammar, word-by-word meaning, formal/informal forms, examples and pronunciation, and can speak the translation. |
| **History** | Room database. Search, favourites, delete one or all, and tap an entry to load it back into Translate. |
| **Settings** | Translation provider, proxy URL, offline fallback, ML Kit model downloads, voice availability and install, AI endpoint. |

## Architecture

Single-module MVVM with Hilt DI, packaged by layer:

```
core/          Language enum, LanguageDetector, small helpers
data/          SettingsRepository (DataStore), ProviderMode, SpeechRate
network/       LinguaApi (Retrofit + kotlinx.serialization) and DTOs
translation/   TranslationProvider interface
               ├─ MyMemoryProvider          free, keyless (dev default)
               ├─ ProxyTranslationProvider  Google Cloud via your backend
               ├─ MlKitProvider             on-device, offline
               └─ TranslationRepository     provider choice, retry, offline fallback, LRU cache
ai/            AiAssistant – OpenAI-compatible chat client, separate from translation
speech/        SpeechInput interface + AndroidSpeechInput (SpeechRecognizer)
tts/           Speaker interface + AndroidSpeaker (TextToSpeech), resolveVoice() fallback logic
database/      Room entity/DAO/database for history
di/            Hilt modules
presentation/  translate · conversation · assistant · history · settings (ViewModel + Compose screen each)
backend/       worker.js – reference proxy (Cloudflare Worker)
```

**Loop prevention:** only user edits (`TextField.onValueChange`, speech results) call `TranslateViewModel.onTextChanged`. Translated results are written straight into state, so they can never trigger another translation. `TranslateViewModelTest.noTranslationLoop` verifies this.

**Navigation:** `NavigationSuiteScaffold` shows a bottom bar on phones and a navigation rail on tablets, foldables and desktop windows. On wide windows the three translate cards sit side by side.

## Translation providers – what is actually supported

| Provider | Key needed | en↔de | en↔ne | de↔ne | Notes |
|---|---|---|---|---|---|
| MyMemory (default) | No | ✅ | ✅ | ✅ | Free daily quota (~5,000 chars/day anonymous). The app prefers the exact-sentence match over MyMemory's fuzzy top pick. |
| Google Cloud via proxy | On server | ✅ | ✅ | ✅ | Production quality. |
| ML Kit offline | No | ✅ | ❌ | ❌ | **ML Kit has no Nepali model.** The app checks this at runtime with `TranslateLanguage.fromLanguageTag("ne")`. |

When an online request fails and "Use offline model when online fails" is on, English↔German falls back to ML Kit, provided the models are downloaded. The provider chip on the Translate screen shows "ML Kit (offline)" whenever that happens.

## Setup

1. Open in Android Studio (AGP 9.5, Kotlin 2.4, compileSdk 37.1, minSdk 24) and run `app`.
2. That's it. Translation (MyMemory) and the AI Assistant (Pollinations.ai) both work for free with no configuration and no API key.

### Default AI Assistant: free, no key

Out of the box the AI Assistant uses **Pollinations.ai** (`https://text.pollinations.ai/openai`, model `openai`). It's an OpenAI-compatible endpoint that runs OpenAI GPT models with no account and no key.

- **Limit:** about **1 answer every 45 seconds per IP address**. Going over returns HTTP 402, and the app shows "The free AI answers about once every 45 seconds…".
- **Speed:** an answer usually takes 10–20 seconds.
- **Privacy:** questions are sent to Pollinations.ai.
- **Defaults:** set by `DEFAULT_AI_BASE_URL` / `DEFAULT_AI_MODEL` in `data/SettingsRepository.kt`. Clearing the AI fields in Settings switches back to them.
- **Production:** "ChatGPT for free" isn't possible with OpenAI's own API, which always needs a paid key. For production, use the proxy below with your own OpenAI key, or a Pollinations API key on your server.

### Production translation (Google Cloud) and AI – backend proxy

API keys never go in the app. Deploy `backend/worker.js`:

```bash
cd backend
npm create cloudflare@latest -- --existing-script worker.js   # or add a wrangler.toml with main = "worker.js"
wrangler secret put GOOGLE_TRANSLATE_KEY
wrangler secret put OPENAI_API_KEY
wrangler deploy
```

Then in the app, go to **Settings**:
- Translation provider → *Google Cloud via your proxy*, Proxy base URL → `https://<your-worker>.workers.dev`
- AI base URL → `https://<your-worker>.workers.dev`, Model → anything (the server pins the model)

Proxy contract (if you write your own backend):
- `POST {base}/translate` with `{"q","source","target"}` returns `{"translatedText"}`. Language codes are `en`, `de`, `ne`.
- `POST {base}/chat/completions` takes an OpenAI-compatible request and returns an OpenAI-compatible response.

⚠️ Before you publish, add caller authentication (e.g. Firebase App Check) and rate limiting to the proxy.

### Local AI for development (Ollama)

```bash
ollama pull llama3.1
ollama serve
```
Set AI base URL to `http://10.0.2.2:11434/v1` (emulator to host) and Model to `llama3.1`. Cleartext HTTP is allowed only for `10.0.2.2`, `localhost` and `127.0.0.1` (`res/xml/network_security_config.xml`).

## Speech & voices – device dependent

- **Voice input** uses the device's `SpeechRecognizer`. English and German are widely available. Nepali depends on the recognizer: if it's missing you get a clear "Nepali speech recognition isn't available" message (errors 12/13) and can type instead.
- **TTS** uses `TextToSpeech`. Many devices have **no Nepali voice**. The app then uses a Hindi voice (which reads Devanagari) and says so. If there's no Hindi voice either, it tells you to install voice data. Settings → *Voices & speech* shows the status per language and links to *Install voice data* and *TTS settings*.
- No audio is recorded or stored. Conversation messages live in memory only.

## Testing

```bash
./gradlew :app:testDebugUnitTest                         # 41 JVM tests (fakes, no network; live test skipped)
LIVE_TRANSLATION=1 ./gradlew :app:testDebugUnitTest --tests '*LiveTranslationTest'   # real API, all 6 directions
./gradlew :app:connectedDebugAndroidTest                 # Compose UI tests (needs a device/emulator)
```

The unit tests cover:
- all six translation directions
- never translating a field into its own language
- debounce under rapid typing
- cancelling outdated requests
- no translation loops
- API failures, retries and offline fallback
- empty input
- Devanagari and umlauts passing through unchanged
- history sessions
- voice input feeding into translation
- conversation flow
- source-language detection
- TTS voice fallback
- speech error messages
- AI response parsing
- MyMemory exact-match selection and byte-limit chunking

## Known limits

- MyMemory is a free development provider. Its quality varies and its quota is limited. Use the proxy in production.
- The en/de part of `LanguageDetector` is a keyword heuristic. It is only used for the "move to field" suggestion.
- Database migrations: schema version 1, no migrations yet.
- `assembleRelease` builds with R8 but **unsigned**. Add a `signingConfig` (or use Play App Signing) before distributing.
