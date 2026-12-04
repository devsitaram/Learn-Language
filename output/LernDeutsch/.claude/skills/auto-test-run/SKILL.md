---
name: auto-test-run
description: Low-token automated testing, minor-fix, and app-run workflow for LernDeutsch. Supports unit tests, mock/fake tests, white-box checks, black-box UI/text/Snackbar tests, monkey stress tests, and launching the app on emulator/device.
context: fork
agent: auto-test-runner
allowed-tools: Read, Edit, Write, Bash, Grep, Glob
---

Run the LernDeutsch test, minor-fix, and app-run workflow for: $ARGUMENTS

Select the appropriate checks based on `$ARGUMENTS` (defaulting to **Unit/Mock tests + Install & Launch + Crash/UI Smoke check** when no specific mode is named, or **all** when `all` / `full` is requested):
- `unit` / `mock`: run `./gradlew :app:testDebugUnitTest --console=plain -q` (uses `Fakes.kt` mocks).
- `whitebox`: unit/mock tests + `./gradlew :app:lintDebug --console=plain -q`.
- `blackbox` / `text` / `ui`: launch app, inspect UI via `uiautomator`, test text input & Snackbars via `adb shell input`, check logcat.
- `monkey`: run `adb shell monkey -p com.learn.deutsch --throttle 100 --pct-syskeys 0 --pct-appswitch 0 -s 42 -v 300`, inspect crashes/ANRs, fix surgically if found, re-verify with `-s 42`.
- `run`: `./gradlew :app:installDebug --console=plain -q` + `adb shell am start -W -n com.learn.deutsch/.MainActivity` + logcat check.

Return only the concise `<= 12`-line summary.
