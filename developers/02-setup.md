# 02 Setup

This page takes you from a fresh checkout to a keyboard you built yourself, running on a phone or emulator, with every test passing; then through the debug-only screens, where to look when something goes wrong, and a first small change made the way this project makes changes. Read [01 Concepts](01-concepts.md) first if you have not written an Android keyboard before.

## What you need

| Tool | Version | Where the number lives |
| --- | --- | --- |
| JDK | 17 or later. Bytecode targets 17; the owner's machine runs Gradle on JDK 27 | `compileOptions` in each module's `build.gradle.kts`; [DECISIONS.md](../docs/DECISIONS.md), "Toolchain" |
| Gradle | 9.9.4, fetched by the wrapper and pinned by checksum | [gradle/wrapper/gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties) |
| Android Gradle Plugin | 9.5.3; it compiles Kotlin itself, with the Kotlin 2.4.21 compiler | [gradle/libs.versions.toml](../gradle/libs.versions.toml) |
| Android SDK | Platform 36 (compile and target), build-tools | `compileSdk`, `targetSdk` in `libs.versions.toml` |
| NDK | 28.2.13676358 | `ndkVersion` in [ime/build.gradle.kts](../ime/build.gradle.kts) |
| CMake | 3.22.1 (from the SDK manager) | `externalNativeBuild` in `ime/build.gradle.kts` |
| Python 3 | Standard library; `numpy` for `tools/vad` only | [CONTRIBUTING.md](../CONTRIBUTING.md) |
| `clang++` | Any recent one, only for the typing measurements, which build the native engine for your computer | [tools/dicttool/build-host-jni.sh](../tools/dicttool/build-host-jni.sh) |
| A device | Android 12 (API 31) or later, 64-bit ARM. An emulator is fine for typing, layout and settings; voice needs a real phone with enough memory | `minSdk`, `abiFilters` |

The SDK manager installs the platform, build-tools, NDK and CMake. `adb` is in the SDK's `platform-tools` folder.

The project's emulator work used a Pixel 9 Pro Fold image with Android 16 ([docs/phases/phase-0.md](../docs/phases/phase-0.md)), which has a narrow and a wide screen like the Fold7.

## Tell Gradle where the SDK is

Gradle reads the SDK's location from `local.properties` in the repository's root. It is ignored by Git. Create it once:

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

Use your own SDK path if it is elsewhere.

## Build

Both flavors, debug:

```bash
./gradlew assembleFullDebug assembleFossDebug
```

The APKs land in `app/build/outputs/apk/<flavor>/debug/`, for example `app/build/outputs/apk/foss/debug/app-foss-debug.apk`.

The first build downloads dependencies and compiles the native engine, so it takes a while. [gradle.properties](../gradle.properties) turns on the build cache and the configuration cache, so later builds are faster. Once dependencies are cached you can add `--offline`.

Every build also runs two of the build checks before compiling (`checkNoNetworkCode` and `checkDependencyDenyList`, hooked to `preBuild`), and `assemble<Variant>` runs the merged-manifest check. If one of them fails, the build stops with a message naming [docs/GUARDRAILS.md](../docs/GUARDRAILS.md); [11 Troubleshooting](11-troubleshooting.md) explains each.

## Install

With a phone (USB debugging on) or an emulator connected:

```bash
./gradlew installFossDebug
```

or the `full` flavor:

```bash
./gradlew installFullDebug
```

`installFossDebug` installs `dev.flowtype.app.foss` and `installFullDebug` installs `dev.flowtype.app`; the two can sit side by side. If a release build of `dev.flowtype.app` is already on the phone, the debug build won't install over it: they are signed with different keys. Uninstalling first deletes everything the keyboard learned, so don't do that on someone else's phone. The same is true for a debug build made on another computer, which has another debug key.

If you install on a phone that someone types on every day (the owner's is one), install only a build that passed `./gradlew check`, don't change their settings or their active keyboard, and don't clear the app's data ([AGENTS.md](../AGENTS.md), "Devices").

## Turn the keyboard on

The normal way is the app's own setup: open Futhok from the launcher and follow it. It sends you to Android's keyboard settings to enable Futhok, then lets you pick it.

With `adb` it is faster, and you can switch back afterwards. The keyboard's component is the app ID, a slash, and the service class `com.android.inputmethod.latin.LatinIME` (the class keeps its upstream package). For the `foss` debug build:

```bash
adb shell ime list -s
```

lists the enabled keyboards, one component per line. Note the one that is active now:

```bash
adb shell settings get secure default_input_method
```

Enable and select Futhok:

```bash
adb shell ime enable dev.flowtype.app.foss/com.android.inputmethod.latin.LatinIME
```

```bash
adb shell ime set dev.flowtype.app.foss/com.android.inputmethod.latin.LatinIME
```

For the `full` build use `dev.flowtype.app/com.android.inputmethod.latin.LatinIME`. To go back, `ime set` the component you noted, or reset to the system's default:

```bash
adb shell ime reset
```

In Android's keyboard list Futhok appears as "Futhok" (`english_ime_name` in [app/src/main/res/values/strings.xml](../app/src/main/res/values/strings.xml)).

### Screens

Keyboard UI must work on a narrow and a wide screen. An emulator can stand in for the Fold7's main screen:

```bash
adb shell wm size 2184x1968
```

```bash
adb shell wm density 420
```

and back:

```bash
adb shell wm size reset
```

```bash
adb shell wm density reset
```

## Run every check

Lint, every unit test, and the build checks, in every module:

```bash
./gradlew check
```

This is the gate: a change is not done until it passes. It also runs the tests of the build checks themselves (the root [build.gradle.kts](../build.gradle.kts) adds `build-logic`'s `test` task to `check`).

The Python tools have their own tests. All of them:

```bash
for t in bench dict typing-eval models vad emoji release; do python3 -m unittest discover -s tools/$t; done
```

Smaller pieces, when you are working on one module:

| What | Command |
| --- | --- |
| Lint only | `./gradlew lint` |
| The keyboard's unit tests | `./gradlew :ime:testDebugUnitTest` |
| One test class | `./gradlew :ime:testDebugUnitTest --tests dev.flowtype.ime.EditorTextTest` |
| Settings, voice, models | `./gradlew :settings:testDebugUnitTest`, `:voice:testDebugUnitTest`, `:models:testDebugUnitTest` |
| The build checks' tests | `./gradlew -p build-logic test` |
| The lint rule's tests | `./gradlew :lint-checks:test` |
| The typing measurement harness | `./gradlew :typing-eval:test` |

Unit tests run on your computer, not on a device. The modules add only JUnit for tests, plus `org.json` in `:voice` and `:models` (no Robolectric), and Android's classes are stand-ins there: a test that calls one of their methods fails. That is why logic lives in plain classes: see the walkthrough below.

The quality measurements are separate from `check`, because they take longer and some need a phone: `tools/typing-eval/typing-eval.sh` for typing ([docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md)) and `tools/bench/bench.py` for models ([docs/BENCHMARKS.md](../docs/BENCHMARKS.md)). [09 Testing](09-testing.md) covers them.

## The debug-only screens

Debug builds include five extra activities from [app/src/debug](../app/src/debug), declared in [app/src/debug/AndroidManifest.xml](../app/src/debug/AndroidManifest.xml). Release builds have none of them. Two have launcher icons; three are opened only with `adb`, and are guarded by `android.permission.DUMP`, which the `adb` shell has and other apps don't.

| Screen | Class | Opened by | For |
| --- | --- | --- | --- |
| Futhok typing practice | `TapPracticeActivity` | Launcher | Prompts sentences to type; the keyboard records where each tap landed (`TapRecorder`), only in this field, for the typing measurements' "Real taps" ([docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md)). Each screen of a foldable keeps its own place in the list |
| Futhok swipe practice | `SwipePracticeActivity` | Launcher | Prompts words to swipe; the keyboard saves each swipe's path with the prompted word (`SwipeRecorder`), for "Real swipes" |
| Dictation check | `DictationCheckActivity` | `adb` | A text field to open the keyboard on, buttons that drive a voice session as the keyboard does, and the dictation record (below) |
| Voice check | `VoiceCheckActivity` | `adb` | Runs in `:voice`: loads each installed model on each of its backends and runs it once, on `files/voice-check/clip.pcm` if there is one and on a fixed sentence for cleanup |
| Model downloads | `ModelDownloadsActivity` | `adb` | Start, pause, cancel, check for an update, delete, and re-run the self-test, with the current state. Older than the settings page that does this now; still handy with a test model list ([docs/MODELS.md](../docs/MODELS.md)) |

The practice screens tell the keyboard which field is the practice field through `privateImeOptions`, and the recorders save only there. Their recordings stay in the app's private files until you copy them over USB, as [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md) shows.

Opening one of the `adb` screens on the `full` debug build:

```bash
adb shell am start -n dev.flowtype.app/dev.flowtype.app.DictationCheckActivity
```

For `foss`, replace the first `dev.flowtype.app` with `dev.flowtype.app.foss`; the class name stays the same.

### The Dictation check screen

[DictationCheckActivity.kt](../app/src/debug/kotlin/dev/flowtype/app/DictationCheckActivity.kt) is the one you will use most. Its buttons:

- **Start microphone**, **Stop**, **Cancel**: a voice session from the main process, as the keyboard runs one.
- **Start clip**: the same, playing `files/dictation-check.pcm` instead of the microphone.
- **Next mic tap plays the clip**: the keyboard's own mic key plays the clip once, into the field below.
- **Clean up** (a checkbox): ask for the cleanup, and show the clean text and how long it took.
- **Show the last dictations** and **Forget them**: the dictation record (`DictationRecord`): for each of the last dictations, its outcome, times, counts and the app's name. Never words.

Extras on the `am start` line change what the field is: `--ez private true` makes it a field that asks keyboards not to learn, `--ez translator true` opens the keyboard's translator on it. Other extras play a list of clips and write only times and word counts (`clips`, `pauses`), or translate a file of test messages (`translate`); the class comment explains them. Text on this screen is only shown, never written or logged, except where the class comment says a run writes its results to a file.

Voice needs models, which an emulator doesn't have, so the voice buttons only do something useful on a phone with models installed.

## Where the logs are

Futhok writes no log files. Everything goes to Android's log, which you read with `adb logcat`. Its own code almost never logs, because of rule 2 (never log typed text): most of what you see comes from upstream LatinIME's classes, under tags named after the class (`LatinIME`, `RichInputConnection`, `Suggest`, `BinaryDictionary` and others), and from the native engine under `LatinIME: `. [11 Troubleshooting](11-troubleshooting.md) lists the tags and how to filter by process.

Debug builds can also be read with `run-as`, which works only on debuggable apps. For example, the files a debug build wrote:

```bash
adb shell run-as dev.flowtype.app ls files
```

## Your first change

The project's rule for new behaviour is: **a plain class in `dev.flowtype.ime`, with unit tests, called from a marked one-line hook in LatinIME** ([CONTRIBUTING.md](../CONTRIBUTING.md), "How the code is laid out"). Here is a real, small example of that shape, to read before you write your own.

### The example: `EditorText`

**The problem.** Jetpack Compose text fields apply a batch edit's changes only when the batch ends, so inside a batch they report the text as it was before the keyboard's own edits. Backspace deletes a character and reopens the word in the same batch; with stale text, the word looked a character longer, and the next backspace joined it to the word before.

**The logic, in a plain class.** [ime/src/main/java/dev/flowtype/ime/EditorText.java](../ime/src/main/java/dev/flowtype/ime/EditorText.java) has one static method, `currentBeforeCursor(fromEditor, ours)`: it returns the editor's text when its end agrees with the keyboard's own copy, and the copy otherwise. No Android types, so it can be tested on the computer. The class comment says the case that bit.

**The tests.** [ime/src/test/java/dev/flowtype/ime/EditorTextTest.java](../ime/src/test/java/dev/flowtype/ime/EditorTextTest.java) covers the stale delete, the stale commit, both overlap directions, and an empty copy. Test names read as sentences (`staleEditorTextAfterADeleteGivesOurs`).

**The hook.** In [RichInputConnection.java](../third_party/latinime/java/src/com/android/inputmethod/latin/RichInputConnection.java), `currentTextBeforeCursor` is a few lines: outside a batch it returns the editor's text, inside one it calls `dev.flowtype.ime.EditorText.currentBeforeCursor` with the cached text. Above it, a comment starting `FlowType:` says what and why. Upstream's code around it is untouched.

### Doing your own

1. **Find where upstream decides.** Search, don't read: `grep -rn` in `third_party/latinime/java/src` for the method or the behaviour. [03 Typing](03-typing.md) and [04 Keyboard UI](04-keyboard-ui.md) name the main places.
2. **Write the decision as a plain class** in `ime/src/main/java/dev/flowtype/ime`. Java, to match the rest of `:ime`. Keep Android types out of the part you test; if it needs settings, take a `SharedPreferences` as a parameter (as `FieldCorrection.isOn` does), let the hook pass `FlowPrefs.get(this)`, and test with `FakePrefs` from `ime/src/test`.
3. **Write the tests** in `ime/src/test/java/dev/flowtype/ime/<Class>Test.java` and run them:

   ```bash
   ./gradlew :ime:testDebugUnitTest --tests dev.flowtype.ime.EditorTextTest
   ```

   with your own class's test in place of `EditorTextTest`.
4. **Add the hook** in upstream's file: a call into your class, with a comment starting `Futhok:` that says what and why. One line is best; a few are fine.
5. **Try it on a device.** Install, open a field, and see it work. For anything touching text handling, try a normal field, a password field, a web address field and a Compose field (see [11 Troubleshooting](11-troubleshooting.md), "Fields behave differently"); for UI, both screen sizes, light and dark.
6. **Run everything.** `./gradlew check` and the Python tests. If a source-reading test fails, it is usually pointing at a page, a list or a doc you also need to update. Update it; don't loosen the test.
7. **Measure if it changes quality.** A change to autocorrect, prediction, swipe or the dictionary reports the typing measurements before and after ([docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md)).

Then go through the checklist in [CONTRIBUTING.md](../CONTRIBUTING.md), "Before you send a change": tests, numbers, both screens, TalkBack, settings (a shared default and a search entry), licences, decisions. Commit small, one thing each, staging the folders you changed by name; the working folder often holds files that must never be committed (`models-local/`, `eval-local/`, `dict-local/`, `releases-local/`).

## Where to go next

- [03 Typing](03-typing.md), [04 Keyboard UI](04-keyboard-ui.md), [05 Voice](05-voice.md): the areas you are most likely to change.
- [09 Testing](09-testing.md): what each kind of test covers, and what needs a real phone.
- [10 Recipes](10-recipes.md): step by step for common changes.
- [11 Troubleshooting](11-troubleshooting.md): when a build, a test or the keyboard does something unexpected.
- [CONTRIBUTING.md](../CONTRIBUTING.md), [AGENTS.md](../AGENTS.md), [docs/GUARDRAILS.md](../docs/GUARDRAILS.md).
