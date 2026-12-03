# LinguaAI – English · German · Nepali translator

Type or speak in any of three fields (🇬🇧 English, 🇩🇪 German, 🇳🇵 Nepali). The other two fields update automatically. You can listen to every field, practise speaking with an AI tutor and coach, play language games, and ask an AI tutor for grammar explanations.

## Features

Navigation: bottom bar on phones, side rail on tablets/foldables/desktop. Tabs: **Translate · Conversation · AI Assistant · Words · Settings**.

### App-wide

| Feature | Details |
|---|---|
| Online / Offline badge | Top-right of every screen, live from the system network (only "online" when the connection is validated). |
| Language dropdowns | Rectangular buttons. The closed button shows flag + code (`🇩🇪 DE ▾`); the open menu lists full names (`🇩🇪 German`). |
| Read-aloud highlight | The word being spoken is highlighted (karaoke style) on every screen. ⏸ pauses, ▶ continues from the same word. |
| Auto-pause | Switching tabs or sending the app to the background pauses reading and stops the microphone. Rotation does not. |
| Tap outside to hide keyboard | Tapping empty space clears focus and closes the keyboard. On phones the bottom bar hides while typing. |
| Mic permission | Asked the first time a mic button is tapped. |
| Theme | System / Light / Dark (Settings). |
| App language | English or Deutsch UI (Settings), applied immediately. |

### 1. Translate

- Three editable cards (EN, DE, NE). The card you edit is the **source**; the other two translate automatically after a 500 ms pause in typing. Outdated requests are cancelled.
- Each card: 🎤 voice input, 🔊 listen, 🔖 save to Vocabulary, copy, clear (×), loading indicator, "Source" label.
- **Wrong-card detection:** e.g. Devanagari typed in the English card shows "Looks like Nepali – move to Nepali".
- **Examples:** one-tap example sentence per language.
- **Provider chip** shows which engine translated: MyMemory (online), Google Cloud (proxy) or ML Kit (offline fallback).
- Translations are saved to **History**.
- Wide windows show the three cards side by side.

### 2. Conversation (4 sub-tabs: Talk with AI · Coach · AI Speech · Games)

**Games** (offline, built-in word list; 10 rounds per session, score and streak)
- **🎲 Random mix** (default): a different game each round, never the same one twice in a row. Or pick one game:
- **Der/Die/Das** – a noun and its picture; tap the right article.
- **Picture** – an emoji picture; pick the German word from 4.
- **Listen & choose** – the word is read aloud; pick its meaning from 4.
- **Say it** – picture + English; type the German word or say it with the 🎤 (article optional, case/punctuation ignored).
- **Word match** – 4 German words and 4 meanings; tap a word, then its meaning. Perfect = no wrong taps.
- **Sentence builder** – tap shuffled words in the right order (tap a placed word to take it back).
- After each answer: ✓ Correct! or ✗ with the right answer, then **Next**. At the end: score, best streak, **Play again**.

**Talk with AI (voice tutor)**
- **Practice:** pick the language to practise (`🇩🇪 DE ▾`); the mic language follows it, or set **Mic:** separately.
- Tap the mic and speak; it sends after you stop talking (1.5 s silence at Fast listening speed, 2 s at Normal/Slow). Tap stop to send immediately.
- AI replies include a translation and a **Tip** (correction of your sentence) when needed.
- **Speak AI replies** toggle reads replies aloud automatically.
- Starter phrases for a quick start; typed input also works.

**Coach (real-time speaking coach)**
- Speak only (big mic button). Pick the **Practice** language; you speak in it.
- After each sentence the AI replies to keep the conversation going and gives feedback:
  correction with a short explanation, **Better:** a more natural sentence, 🗣 pronunciation tips for words that were probably mispronounced, and **Fluency** / **Pronunciation** scores (0–100, colour-coded).
- **Session** row shows the average scores so far.
- Pronunciation is estimated from the speech recognizer's transcript (words it misheard). Android gives no phoneme-level audio scoring.

**AI Speech (documentary stories)**
- Type or say any topic; after a 2-second pause the AI explains the real facts like a short documentary and reads them aloud. Tapping a suggestion chip starts at once.
- **Speech language** dropdown picks the story language; **Mic** picks the language you speak the topic in.
- Shows a related **Wikipedia photo** (credited).
- **Background music** toggle: ambient sound whose mood the AI picks for the topic; plays only while reading.
- Tap any word to stop there, then ▶ next to it to continue.
- **Recent:** your last 5 topics as chips.

### 3. AI Assistant

- Ask a question in any language and pick **Translate into** (`🇩🇪 DE ▾`).
- Type, or use the 🎤 inside the field (tap again to stop); **Mic:** dropdown sets the spoken language.
- Sample questions (one per language) shown while the field is empty.
- Answer card: translation (🔊 listen, 🔖 save), original, pronunciation, grammar, word-by-word meaning (🔖 save each word), formal / informal forms, examples.
- **Ask** shows a skeleton card while waiting; **Cancel** stops the request.
- **Pull down to refresh** re-asks the same question — shows only the pull spinner (no skeleton) and keeps the old answer visible until the new one arrives.

### 4. Words (2 sub-tabs)

**Vocabulary & flashcards**
- Save words with 🔖 on Translate cards and AI Assistant answers, or **+** to add one by hand (pick the language).
- After saving, the AI fills in meaning, article (der/die/das), plural, pronunciation and an example. If the AI is busy (free rate limit), the card keeps what it has.
- Header: number of words and cards due today; **Review N cards** button.
- Strength grid: one square per card, darker = better known.
- **Flashcards:** word (with article) + 🔊; tap the card to reveal meaning, plural, pronunciation and example; then **Know** / **Don't know**. Back arrow or system back ends the session.
- **Spaced repetition (Leitner):** Know moves the card up a box and schedules it 1, 2, 4, 8, 16, 32, then 64 days later; Don't know resets it and it comes back at the end of the session.
- **Daily review reminder (7 pm):** notification with the number of due cards (only when some are due). Asks for notification permission on Android 13+. Survives reboots.

**History**
- All Translate-screen translations, saved on the device (Room database).
- Search, ★ favourites filter, delete one, **Delete all** (with confirmation).
- Tap an entry to load it back into Translate.

### 5. Settings

| Section | Options |
|---|---|
| Appearance | System / Light / Dark. |
| App language | `🇬🇧 EN` / `🇩🇪 DE` dropdown; the app restarts its screen in the new language. |
| Listening speed | Normal / Fast / Slow — used by every read-aloud and by the AI voice chat's silence timeout. |
| Translation provider | Free online (MyMemory, default) · Google Cloud via your proxy (+ proxy URL) · Offline only (ML Kit, EN↔DE only). |
| Offline fallback | "Use offline model when online fails". |
| Offline translation | Download / delete ML Kit models per language (Nepali not supported offline). |
| Voices & speech | Speech-recognition availability, voice status per language, **Install voice data**, **TTS settings**, Refresh. |
| AI Assistant | AI base URL, Model, optional API key. Empty = free Pollinations.ai default (≈1 answer / 45 s). |
| Privacy | Speech is recognised on the device's recognizer; conversation audio/messages are never stored; only Translate text goes to History. |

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
database/      Room entities/DAOs: history, vocab (+ SRS scheduling, migration 1→2)
di/            Hilt modules
presentation/  translate · conversation (incl. coach) · assistant · vocabulary · history · settings (ViewModel + Compose screen each)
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

- **Limit:** about **1 answer every 45 seconds per IP address**. The app has no countdown for this: a request over the limit simply fails with "AI request failed".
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
- AI response parsing (incl. coach scores and word details)
- spaced-repetition scheduling
- MyMemory exact-match selection and byte-limit chunking

## Known limits

- MyMemory is a free development provider. Its quality varies and its quota is limited. Use the proxy in production.
- The en/de part of `LanguageDetector` is a keyword heuristic. It is only used for the "move to field" suggestion.
- Database: schema version 2 (v2 added `vocab`; history is kept on upgrade). Schemas are not exported, so migrations are written by hand.
- Speaking Coach pronunciation scores are AI estimates from the recognizer transcript, not acoustic analysis.
- The review reminder uses an inexact daily alarm, so it can arrive somewhat after 7 pm.
- `assembleRelease` builds with R8 but **unsigned**. Add a `signingConfig` (or use Play App Signing) before distributing.
