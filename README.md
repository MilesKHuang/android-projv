# proJV for Android

A private assistant that lives on your phone: a **Daily Briefing** written every morning, an
**Idea Hollow** for thinking a fuzzy thought through, **Places to Go** cards that only recommend
what is open right now, a **General Assistant** that turns "break down this goal" into steps and
reminders, and a two-level **to-do list**.

It is not a second engine. Every turn is driven by the [`proJV`](../proJV) C++ engine
(`projv::Harness`) through a thin JNI bridge; this repository is the Android host — sandboxed
directories, notifications, Keystore, to-do database, a resident daily scheduler — plus a
Jetpack Compose (Material 3) UI in the proJV palette.

Bilingual: **English / 简体中文**, following the system language (switch any time in
Settings → Language). See [`docs/bilingual.md`](docs/bilingual.md).

## Demo

**proJV for Android in 32 seconds** — [English video](demo/projv_demo_en.mp4) · [中文视频](demo/projv_demo.mp4)

![proJV for Android — demo preview (animated GIF)](demo/demo_preview_en.gif)

No voice-over; every screen is the real app (the English cut shows the same screens with their text
in English). How the videos are made: [`demo/README.md`](demo/README.md). Raw device screenshots are
local inputs only and are git-ignored.

**Powered by [proJV](https://github.com/MilesKHuang/proJV)** — the C++ engine this app embeds through JNI.

## What it does

- **Daily Briefing** — a resident harness with a `DailyScheduler` thread; one Markdown report per
  day in `projv_files/daily/reports/YYYY-MM-DD.md`, a notification when it is ready, the previous
  briefing is read first so only new developments are reported. Topics and delivery time come
  from Settings.
- **Idea Hollow** — a thinking partner that asks more than it tells. Conclusions and the path
  are written to the `ideas.md` memory. Chats are kept per profile: a 3-day resume rule, the
  last 20 session databases kept, "Past ideas" list to reopen or long-press to delete.
- **Places to Go** — uses the device location and `places.md` memory; the model calls
  `show_places` and the UI renders cards (opening-hours badge "Open now", price, tags, address,
  "View on map", thumbs up/down that write back to memory).
- **General Assistant** — chat that can create goals and steps (`add_goal` / `add_task`),
  update them (`update_task`), set timed reminders (`set_alarm`) and push a notification
  (`notify`). Sessions list and memory page included.
- **To-dos** — goal → steps (two levels), daily/weekly reminders via `AlarmManager`
  (`RECEIVE_BOOT_COMPLETED` re-arms them), checkbox to complete, add a goal manually with the FAB.
  A finished goal (every step checked, or marked done with `update_goal` / the Done button) moves
  into a collapsed **Completed** bucket that can be expanded and reopened; the assistant can
  delete a step or a goal (`delete_task` / `delete_goal`, reminders cancelled with it).
- **Privacy** — the API key is encrypted with AES-GCM under an Android Keystore master key and
  kept in DataStore (`allowBackup=false`, backup/data-extraction rules exclude it); everything
  else lives in the app's private directory. The engine runs with `BuiltinTools::NoShell`: no
  shell, no python tools, no process runner on Android.
- **Files are not the conversation** — the model sees tools as quiet chips (§ "Update to-dos"),
  never raw tool output; every step it takes is visible as a chip.

## Repository layout

| Path | What lives there |
|---|---|
| `app/src/main/java/com/projv/demo/` | Kotlin: `ProjvBridge` (JNI surface), `ProjvEngine` (instances, session ledger, events), `Profiles` (four profiles), `HostTools` (host tools), `TodoDb` + `Recurrence`, `Alarms` / `Notifications`, `Crypto` (Keystore), `Prefs` (DataStore), `Lang` (i18n), `ui/` (Compose) |
| `app/src/main/assets/projv_files/prompts/` | Role prompts (Daily / Ideas / Places / Assistant) + compactor, in `*.md` and `*.en.md` |
| `app/src/main/assets/projv_files/cacert.pem` | Mozilla CA bundle (mbedTLS has no system trust store on Android) |
| `native/projv_jni.cpp` | JNI bridge: UTF-8 `byte[]` strings, JSON for structured data; `hostReadAsset` / `hostCanWrite` / `hostRunTool` / `hostOnEvent` |
| `native/CMakeLists.txt` | mbedTLS 3.6.2 → libcurl 8.21 (`CURL_USE_MBEDTLS`) → `add_subdirectory(proJV)` → `projv_jni`; 16 KB page alignment |
| `third_party/mbedtls-3.6.2/` | TLS backend sources (the NDK ships no OpenSSL) |
| `scripts/` | `build_native.ps1` (both ABIs → `app/src/main/jniLibs/`), `test_all.ps1` (unit + connected + assemble) |
| `docs/` | [`bilingual.md`](docs/bilingual.md), [`evidence.md`](docs/evidence.md) (design 07/08 checklist ↔ evidence) |
| `demo/` | The 32 s promo animation sources (`web/`, `web_en/`), music synth, render scripts, both MP4s. Screenshots (`shots/`, `shots_en/`) are raw local inputs and are git-ignored |

## Build

Requirements: **JDK 17**, Android SDK with **platform 35**, **build-tools 35**, **NDK r27**
(`27.2.12479018` tested) and **SDK CMake 3.22.1**; a [`proJV`](../proJV) checkout next to this
directory (`../proJV`) — it provides `projv::Harness` and the vendored libcurl.

```powershell
# 1) native library for arm64-v8a + x86_64 -> app/src/main/jniLibs/
powershell -File scripts\build_native.ps1

# 2) debug APK
.\gradlew assembleDebug          # -> app\build\outputs\apk\debug\app-debug.apk

# 3) release APK (signed)
#    copy keystore.properties.example -> keystore.properties and fill in your own keystore
.\gradlew assembleRelease        # -> app\build\outputs\apk\release\app-release.apk
```

`scripts\build_native.ps1` finds the SDK from `ANDROID_HOME` (or `%LOCALAPPDATA%\Android\Sdk`),
the NDK from `ANDROID_NDK_HOME` (or the newest folder under `sdk\ndk`), and the proJV checkout
from `..\..\proJV` (override with `-ProjvRoot`). `local.properties` (`sdk.dir=...`) is
git-ignored.

Install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`, then open **proJV** and set
your DeepSeek API key in Settings.

## Tests

```powershell
.\gradlew testDebugUnitTest           # JVM unit tests (no device needed)
.\gradlew connectedDebugAndroidTest   # on an emulator / device (10 tests)
powershell -File scripts\test_all.ps1 # all of the above + assembleDebug
```

- JVM unit tests (`app/src/test`): recurrence (`next_fire_at`), memory doc limits, place-card
  parsing, session-ledger 3-day policy — 16 tests.
- Instrumented tests (`app/src/androidTest`): `ProjvBridgeTest` (scripted `ask`, NoShell drops
  the shell, `canWrite` veto, isolated memory files, sessions / newChat / openSession, dailyPane
  writes its report) and `HostToolsTest` (add_goal / add_task / update_task / list_todo /
  set_alarm, Keystore round trip) — 10 tests.

## How it fits together

```
Compose UI ── ProjvEngine ── ProjvBridge (Kotlin) ── JNI ── projv_jni.cpp ── projv::Harness (proJV)
     │            │                                                                  │
     │            ├─ four profiles (Daily / Ideas / Places / General), each a harness │
     │            ├─ session ledger (3-day resume, 20 DBs)                          │
     │            └─ host tools callback (notify / set_alarm / add_goal / ...)      │
     └─ events: TextDelta, ToolCall, ToolResult, Phase, Notice, TurnEnd ...
```

Storage under `files/projv_files/` (`ideas.md`, `places.md`, `memory.md`, `sessions/<profile>/`,
`daily/reports/`, `daily/db/`), with `cacert.pem` in `files/`.

## Known limits

- No shell on Android: `BuiltinTools::NoShell` removes `exec_shell`, `task_output`,
  `format_file` and python tools from the model's table.
- The daily scheduler runs in-process (foreground service + `AlarmManager` wake-up); OEM battery
  managers may still stop it — Settings links to the battery-optimisation and autostart screens.
- Without an API key a chat turn reaches DeepSeek and honestly shows the HTTP 401 message.
- The release build is not minified (`isMinifyEnabled = false`).

## License

MIT — see [LICENSE](LICENSE). mbedTLS is Apache-2.0 (`third_party/mbedtls-3.6.2/LICENSE`);
libcurl and proJV live in the proJV repository; the Mozilla CA bundle is under
`app/src/main/assets/projv_files/cacert.pem`.
