# LernDeutsch (LinguaAI) – Claude Guide

Android EN/DE/NE translator, AI tutor, speaking coach, documentary speech, quiz & vocab SRS.
Package: `com.learn.deutsch` | Module: `:app` (AGP 9.5, Kotlin 2.4, Compose M3, Hilt, Room v2, LiteRT-LM).

## Token-Saving Rules (Always Follow)
- **Skip large/generated dirs:** Never read/search `app/build/`, `build/`, `.gradle/`, `.kotlin/`, `.idea/`, or `local.properties`.
- **Skip unless specifically asked:** `README.md` (232 lines) and `ai/KnowledgePrompt.kt` (416 lines of prompt text).
- **Read line ranges:** Use `offset`/`limit` on files >150 lines. Use `Grep` scoped to `app/src/`.
- **Quiet Gradle:** Always pass `--console=plain -q` to `./gradlew`. For single failures, re-run `--tests '*TestName'` before full suite.
- **Short logcat:** Always filter (`adb logcat -d -t 50 *:E AndroidRuntime:E` or `--pid`).
- **Use subagent/skill:** For test → minor fix → run app loops, delegate to `auto-test-runner` (or `/auto-test-run`) so verbose logs stay out of the main context.

## Source Map (`app/src/main/java/com/learn/deutsch/`)
- `ai/`: `AiAssistant.kt` (OpenAI-compatible client + parsers), `LocalAi.kt` (on-device LiteRT-LM), `KnowledgePrompt.kt`
- `core/`: `Language.kt`, `LanguageDetector.kt`, `Network.kt`, `Suggestions.kt`, `UiText.kt`, `AppLocale.kt`
- `data/`: `SettingsRepository.kt` (DataStore), `ReviewReminder.kt`
- `database/`: `History.kt`, `Vocab.kt` (Room v2)
- `network/`: `LinguaApi.kt`, `TopicPhotos.kt`
- `translation/`: `TranslationProvider.kt`, `Providers.kt` (MyMemory, Proxy, ML Kit), `TranslationRepository.kt`
- `presentation/`: `translate/`, `conversation/` (AI chat, coach, speech), `assistant/`, `quiz/`, `vocabulary/`, `history/`, `settings/`, `components/` (`Components.kt` + `LocalAppSnackbar` / `AppSnackbarHost` in `MainActivity.kt` for all error/success Snackbars)
- `speech/`, `tts/`, `di/`, `utils/`

## Commands
- Unit & Mock tests (77+ JVM tests using `Fakes.kt`, offline): `./gradlew :app:testDebugUnitTest --console=plain -q`
- Build & install debug: `./gradlew :app:installDebug --console=plain -q`
- Launch app: `adb shell am start -W -n com.learn.deutsch/.MainActivity`
- Monkey stress test: `adb shell monkey -p com.learn.deutsch --throttle 100 --pct-syskeys 0 --pct-appswitch 0 -s 42 -v 300`
- UI tests: `./gradlew :app:connectedDebugAndroidTest --console=plain -q`
  - Note: `debug` enables R8 `packageScope` (`androidx.**`, `kotlin.**`, `kotlinx.**`) in `app/build.gradle.kts`, which can strip symbols needed by `androidTest` Compose UI tests unless `optimization.enable` is temporarily `false` for that run.
