# 11 Troubleshooting

This page collects the traps people have already fallen into, each with its symptom, its cause and the fix; then the tools for finding a new one; then answers to the questions a newcomer asks first. It assumes you can build and install ([02 Setup](02-setup.md)) and know the vocabulary ([01 Concepts](01-concepts.md)). The traps come from [AGENTS.md](../AGENTS.md) "Known traps", the phase notes in `docs/phases/`, comments in the code that say why, and the build checks' own messages.

## Build checks that fail

The build checks behind the five rules are in `build-logic/` and `lint-checks/` ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)). Their messages all name `docs/GUARDRAILS.md`. Never weaken, skip or delete a check to get a change through; if a check blocks something legitimate, stop and raise it.

| Message starts with | Cause | Fix |
| --- | --- | --- |
| `Network code outside :models` | A source file or manifest outside `:models` uses a network API (sockets, URLs, HTTP clients, WebView, `DownloadManager`, LiteRT's download helpers, native socket calls), or asks for `INTERNET`. The task is `checkNoNetworkCode`; its list is in `NetworkScanner.kt` | Move the code into `:models`, or don't use the network. `java.net.URI`, `URLEncoder` and `android.net.Uri` are allowed, which is why `Report.kt` in `:settings` can build a web address without failing |
| `Denied libraries on the classpath` | A dependency, or one of its dependencies, is on the deny list (Firebase, Play services, ML Kit, AICore, analytics or crash reporting). Task `checkDependencyDenyList`, list in `DenyList.kt` | Remove the dependency. Look for it with `./gradlew :<module>:dependencies` if it came in through another library |
| `Network access in the merged manifest` ... `asks for INTERNET; review it, then remove its request` | A library's manifest asks for `INTERNET`. Task `checkMergedManifest<Variant>` | Review the library. If it may stay, remove its request in the app's manifest with `tools:node="remove"` and `tools:selector="<the library's package>"`, as the message says |
| `... no <processes> element denies INTERNET` or `process "..." is allowed INTERNET; only ":models" may be` | The `<processes>` element in [app/src/main/AndroidManifest.xml](../app/src/main/AndroidManifest.xml) was changed | Put it back. Only `:models` gets `allow-permission` |
| Lint: `Do not log typed text: ... may hold what the user typed or said` (issue `LogsTypedText`) | A log or print call has an argument that holds, or is named like, user text: a `WordComposer`, a call such as `getTextBeforeCursor`, a string called `word` or `text` | Log the length, a count or a state instead (`word.length()` is allowed). Upstream lines that do this are marked `// FlowType: never log typed text`. Better still: don't log at all |

Two more you will meet:

- **A new process.** Android refuses to install the app if a component names a process missing from `<processes>`. Add a `<process>` line there in the same change, and think hard first: every process except `:models` must stay without internet.
- **The lint baseline.** Upstream LatinIME's own lint findings are recorded in `ime/lint-baseline.xml`, so only new ones fail. Refresh it only after an upstream update, with `./gradlew :ime:updateLintBaseline`, and check that no `LogsTypedText` entry ended up in it.

## Tests that fail after your change

| Symptom | Cause | Fix |
| --- | --- | --- |
| `AboutPagesTest` (`:settings`) fails | It reads the source behind each sentence on the Data & Privacy page, and the dictation and clipboard classes, for log calls, file writers, preferences and databases. Your change made a sentence untrue, or added something it forbids | If the change is right, update the page and the line in `AboutPagesTest` that pins it. If the test caught a log call or a file write in voice or clipboard code, the change is wrong |
| `SettingsSearchTest` or `SettingsCoverageTest` fails | A setting was added, renamed or given a default the keyboard and the page don't share, or isn't findable in the settings search | Add the search entry in `SettingsSearch.kt`, and read the same default constant in the page and the keyboard. [07 Settings](07-settings.md) has the steps |
| A test passes locally but your edit to a layout XML, a prompt or a manifest did not rerun it | Tests that read files directly only rerun when Gradle knows those files are inputs. The module build files declare them (`inputs.dir("src/flowlayout/res")` in `ime`, the prompt and manifests in `voice` and `models`) | If your test reads a new file, declare it the same way in the module's `build.gradle.kts` |
| A test fails with a message about a method not being mocked | Unit tests run on the computer against Android's stand-in classes; no Robolectric | Move the logic into a plain class without Android calls, and pass in what it needs (`FakePrefs` stands in for `SharedPreferences`) |
| `ModelsManifestTest` or `VoiceTest` fails | A component in `:models` or `:voice` doesn't name its process | Add `android:process=":models"` or `":voice"` to it |

## Install and setup

**`adb install` or `installFullDebug` refuses, saying the signatures don't match.** A build signed with another key has the same app ID: a release build, or a debug build from another computer. Debug and release are signed with different keys on purpose ([docs/RELEASES.md](../docs/RELEASES.md)). Uninstalling fixes it but deletes the learned words, settings and models; on someone else's phone, don't. Use the `foss` flavor (`dev.flowtype.app.foss`) beside it instead.

**The native engine doesn't load.** The log then has `JniUtils` saying `Could not load native library jni_latinime`. The engine is built for `arm64-v8a` only (`abiFilters` in [app/build.gradle.kts](../app/build.gradle.kts) and [ime/build.gradle.kts](../ime/build.gradle.kts)). The comment in the app's build file says why the app filters too: without it, a library's other ABIs (Compose's graphics-path) make x86_64 devices install the app as x86_64, where the keyboard's arm64 engine can't load. Don't remove the app's `abiFilters`.

**After a restart the keyboard looks like its defaults and forgets changes.** That is Direct Boot: before the first unlock, settings and learned data are locked, and `FlowPrefs.get` returns `FlowPrefs.LOCKED`, which reads defaults and throws writes away. Unlock once and it switches to the real settings. If you add code that reads settings, read them through `FlowPrefs.get`, never straight from `PreferenceManager`.

**Don't add the Kotlin Android plugin.** AGP 9 compiles Kotlin itself, so there is no separate Kotlin plugin in the modules (`app/build.gradle.kts` says so; `:settings` adds only the Compose compiler). The Kotlin compiler version is overridden to 2.4.21 in [gradle/libs.versions.toml](../gradle/libs.versions.toml), because LiteRT 2.5 needs 2.4 or newer.

**Duplicate LiteRT classes.** LiteRT-LM needs the `litert-ynnpack` build of LiteRT; the plain `litert` package has the same classes. `app` and `voice` exclude it in `configurations.configureEach`. Keep that exclusion in any module that depends on `:voice`.

## Typing and text

**Fields behave differently.** Fields that refuse suggestions (passwords, email addresses, web addresses, some search boxes) take a different path through LatinIME: `InputAttributes` turns off suggestions, autocorrect or learning for them. Test any change to text handling in a normal field, a password field and a web address field, and also in a field where the user turned on autocorrect with the bar's button (`FieldCorrection`).

**Backspace joins a word to the one before it, in some apps only.** Jetpack Compose text fields apply a batch edit only when the batch ends, so inside a batch they report stale text. `RichInputConnection.currentTextBeforeCursor` trusts the keyboard's own copy then (`EditorText`). Test changes to committing or deleting in both a classic `EditText` and a Compose field.

**Folding the phone mid-word.** Folding ends the input and starts it again (`onStartInput` with `restarting`). The word being typed carries on through the restart, autocorrect included (`FoldMidWordTest`; [phase-1.md](../docs/phases/phase-1.md), task 3). In some apps, Messages among them, the keyboard closes on a fold because the app asks Android to hide it; you can see that in `dumpsys input_method`'s show and hide history. Samsung Keyboard closes the same way, so it is not Futhok's.

**A change to the bar broke voice mode or the translator.** The suggestion strip is also the voice bar and the translator bar. Try all three modes after any change to `SuggestionStripView` or the bar's classes.

**The placement editor's touches reached the bar.** The keyboard passes touches just above the keys up to the bar, so with the editor open a tap low on a bar button pressed it. `InputView` now leaves every touch to the open editor ([phase-5.md](../docs/phases/phase-5.md)). Keep that in mind when adding an overlay.

## Samsung and One UI

| Symptom | Cause | Where it is handled |
| --- | --- | --- |
| Fast typing drops key clicks, or they come late | Samsung queues a new touch vibration behind the one still playing | `KeyHaptics.play` cancels its own previous click first ([docs/HAPTICS.md](../docs/HAPTICS.md)) |
| The emoji list scrolls jerkily | Samsung runs a keyboard's window at 60 Hz | `LatinIME.updateRefreshRate` asks for the display's fastest rate while a panel is open (`Refresh`) |
| The keyboard's own settings list starts under the status bar | One UI lays a `PreferenceActivity` out edge to edge from the top | `SystemBarsPadding` pads only by what is covered |

## Dictation

| Symptom | Cause | Fix or where to look |
| --- | --- | --- |
| A tap on the mic key opens the settings | The microphone permission isn't granted. The keyboard never asks for it; the settings do (`Dictation`'s class comment) | Grant it on the Voice Dictation page |
| Dictation doesn't work on an emulator | The emulator has no voice models, so dictation and the real translator don't run there ([AGENTS.md](../AGENTS.md), "Devices") | Use a phone. The emulator is fine for typing, layout and settings |
| The first dictation after a while comes out raw | The cleanup model takes longer to load than a short dictation lasts. The keyboard lets the raw text go after `Dictation.CLEANING_MS` (3 s) and still takes a clean text within `LATE_MS` (7 s more) if nothing else happened; `:voice` gives up at `Cleanup.LIMIT_MS` (10 s). Models stay loaded for `VoiceSessionService.IDLE_MS` (10 minutes) after a session ([phase-11.md](../docs/phases/phase-11.md), cause 1) | The dictation record shows `TIMED_OUT` or `(keyboard gave up)` |
| A dictation came out raw though the model ran | The drift guard refused the cleanup because it strayed from what was said | The record shows `DRIFTED`, and its facts (`CleanupFacts.refused`) the rule the first refused piece broke. Change the guard or the prompt only with the benchmark's numbers ([docs/BENCHMARKS.md](../docs/BENCHMARKS.md)) |
| A dictation ended early, or "delete that" was typed as text | Something made the keyboard end the dictation or forget the last one: typing, Enter or backspace, a cursor report, the keyboard closing, another field, the screen going off. Apps report the cursor late and twice; Telegram ended one this way | The record says what ended it (`ended`) and what made the keyboard forget it (`forgotten by`). `Dictation.onCursorMoved` now asks the field before ending ([phase-11.md](../docs/phases/phase-11.md)) |
| Text appears twice | The app restarted input, and the next write found the field different from what was expected | The record counts `input restarted`, `field not as expected` and `TEXT DOUBLED` |
| Recording stops when the phone locks | On purpose: folding can lock the phone without the keyboard being told, so `:voice` checks the lock itself ([DECISIONS.md](../docs/DECISIONS.md), "`:voice` stops recording when the phone locks or sleeps") | |
| The keyboard says the voice process stopped | `:voice` died. The keyboard keeps the text it has | Look for a crash in `adb logcat` under `AndroidRuntime` for the `:voice` process |

## Accessibility

On the emulator, `adb shell input` goes past TalkBack, so it proves nothing for TalkBack. Touches have to come from the emulator's console. [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md) has how to test.

## How to debug

### Reading the log

Futhok's own code almost never logs, by design (rule 2). The only tag of its own is `KeyboardStyle` (a font that would not load). The `:voice` and `:models` processes have no log calls, and LiteRT-LM's own log is set to write nothing (`LiteRtLm`); failures there come back as states and outcomes, which the dictation record shows. What you do see:

- Upstream LatinIME's classes, each logging under its class name: `LatinIME`, `RichInputConnection`, `InputAttributes`, `Suggest`, `BinaryDictionary` (for example `... is corrupted.`), `JniUtils` (the native library), `KeyboardSwitcher`, `PointerTracker`, `KeyboardLayoutSet` and others. Find them with `grep -rn "static final String TAG" third_party/latinime/java/src`.
- The native engine, under `LatinIME: ` (`LOG_TAG` in `third_party/latinime/native/jni/src/defines.h`). Its word dumps exist only with debug flags that the build never sets.
- Crashes, under `AndroidRuntime`, as for any app.

To see only one process, filter by its process ID. The keyboard's:

```bash
adb logcat --pid=$(adb shell pidof dev.flowtype.app)
```

The voice process:

```bash
adb logcat --pid=$(adb shell pidof dev.flowtype.app:voice)
```

Use `dev.flowtype.app.foss` for the `foss` build. A process that is not running has no ID; `:voice` starts with the first dictation.

Whatever you add for your own debugging: never log typed text, transcripts or audio, not even temporarily. The lint rule catches the obvious cases, not all of them.

### What Android knows about the keyboard

```bash
adb shell dumpsys input_method
```

prints the enabled and selected keyboards, the focused field's `EditorInfo` (its `inputType`, `imeOptions`, `privateImeOptions` and package), and a history of why the keyboard was shown or hidden. That history is how the fold-closes-the-keyboard case above was traced to the app.

Which keyboard is active:

```bash
adb shell settings get secure default_input_method
```

Switching keyboards and back is in [02 Setup](02-setup.md), "Turn the keyboard on". Note the active one before you switch, and put it back.

### The debug screens

- **Dictation check** (`DictationCheckActivity`): the record of the last 50 dictations (`DictationRecord.KEPT`), with outcomes, times and counts, never words; a field for the mic key, which `--ez private true` turns into a no-learning field. Debug builds only.
- **Voice check** (`VoiceCheckActivity`): whether each installed model loads and runs on each of its backends on this phone, and how long it takes. Speech models are tried only when `files/voice-check/clip.pcm` is there.
- **Model downloads** (`ModelDownloadsActivity`): download state, what is installed, the self-test's state, and whether the phone has enough memory for voice.

How to open them is in [02 Setup](02-setup.md), "The debug-only screens".

### Privacy checks on a device

When you are not sure whether something leaves or lingers:

```bash
tools/privacy/check-network.sh
```

lists Futhok's running processes and fails if any but `:models` may open internet sockets, or if the app holds one right now. It needs a debug build; pass `dev.flowtype.app.foss` as its argument for that flavor. `tools/bench/dictation_session.py` plays dictations on a phone while searching the whole log and Futhok's files for their words ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md), "Dictated text and audio").

### Problem reports from users

There is no crash reporting, on purpose (rule 4). Users report problems through Report a Problem in the settings, which opens GitHub's new-issue page with headings to fill in and one line about the install (version, flavor, Android version, phone model; `Report.kt`). Nothing typed or said is in it.

## FAQ

**Why is it called FlowType in the code?** It was called FlowType until 2026-12-23. The app ID, packages, names inside code and stored files, and the marker in exported learned words kept the old name: with a new app ID, Android would treat it as another app, without the old one's learned words, settings, models and permissions, and older exports could not be imported ([DECISIONS.md](../docs/DECISIONS.md), "The app is called Futhok"). Don't rename things piecemeal; user-visible text says Futhok.

**Why is `:ime` Java when everything else is Kotlin?** To match LatinIME, which is Java and makes up most of the module. Upstream code and Futhok's hooks call each other constantly; one language keeps that simple ([CONTRIBUTING.md](../CONTRIBUTING.md)). C++ is used only in the dictionary engine.

**Why are there two package names in `:ime`?** `com.android.inputmethod.latin` is upstream's, and the module's namespace must match it because upstream imports `com.android.inputmethod.latin.R`. `dev.flowtype.ime` is Futhok's own classes. That is also why the keyboard service's class is `com.android.inputmethod.latin.LatinIME`.

**Why not start from HeliBoard or another fork?** Licence: AOSP LatinIME is Apache 2.0, HeliBoard is GPL-3 ([DECISIONS.md](../docs/DECISIONS.md), "Fork AOSP LatinIME, not HeliBoard").

**Why does voice run in a separate process?** So a crash or memory spike in a model can't take the keyboard down, so audio stays in one process (only text and states cross), and so the keyboard never loads a model runtime. **Why not an isolated process?** Isolated processes are denied the GPU driver, which the models need.

**Why no network, and how do the models get on the phone, then?** Non-negotiable 1: after setup, nothing may need the internet. The only network code is in `:models`, which downloads model files the user asked for, checks each against the signed model list, and writes them to app-private storage. Android itself refuses internet sockets in every other process ([08 Privacy](08-privacy.md)).

**Is the debug build a separate app?** Not by app ID: the `full` debug build and the release build are both `dev.flowtype.app`. They are signed with different keys, so one can't be installed over the other, and the debug build is debuggable and has the practice and test screens. The app that sits beside the others is the `foss` flavor, `dev.flowtype.app.foss`, and the `.modelstest` build for testing model lists.

**Why only 64-bit ARM?** The native dictionary engine is built for `arm64-v8a` only, and the first target is the Galaxy Z Fold7. 4 GB phones are out of scope ([DECISIONS.md](../docs/DECISIONS.md)).

**Why is the dictionary a binary file in Git?** It is built by `tools/dict/` from public corpora, and committed as `ime/src/dictionary/res/raw/main_en.dict` so the app builds without the source data ([docs/DICTIONARY.md](../docs/DICTIONARY.md)). It must stay uncompressed in the APK because the engine memory-maps it (`noCompress += "dict"` in `app/build.gradle.kts`).

**Why doesn't the keyboard ask for the microphone?** Only `:voice` opens the microphone, and the permission is asked for from the settings. A mic tap without it opens the settings instead.

**Could a language model improve the suggestions?** Not under the rules: non-negotiable 3 keeps any LLM out of typing and suggestions. The one exception is the translator, which sends what is typed into its own box to the model only while it is open ([DECISIONS.md](../docs/DECISIONS.md), 2026-12-23).

**Why can't I see crashes from testers?** There is no crash reporting (rule 4). Ask for a report through Report a Problem, and reproduce it with a debug build.

**What are the `FlowType:` and `Futhok:` comments?** Markers on every change to upstream LatinIME, saying what and why. `grep -rn "FlowType:\|Futhok:" third_party/latinime` lists the whole difference from upstream.

**Where is the current state of the project?** [CLAUDE.md](../CLAUDE.md), "Current phase", and each phase's page in `docs/phases/`.

## Where to go next

- [09 Testing](09-testing.md): what each test covers and how to test on a phone.
- [10 Recipes](10-recipes.md): common changes step by step.
- [12 Maintenance](12-maintenance.md): dependencies, Android versions, keys.
- [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [docs/DECISIONS.md](../docs/DECISIONS.md), `docs/phases/`.
