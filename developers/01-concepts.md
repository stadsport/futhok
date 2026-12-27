# 01 Concepts

This page explains the ideas you need before reading any of Futhok's code: how an Android keyboard works, using Futhok's own classes as the examples; the three processes and the modules; the two flavors and the build types; and the words used everywhere in the code and the docs. It assumes you know Kotlin or Java, but not that you have ever written a keyboard. Read it first. The short version of the same shape is [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md); the reasons are in [docs/DECISIONS.md](../docs/DECISIONS.md).

In code the project is still named FlowType: packages are `dev.flowtype.*` and the app ID is `dev.flowtype.app`. It is the same project ([DECISIONS.md](../docs/DECISIONS.md), "The app is called Futhok").

## How an Android keyboard works

An Android keyboard is an *input method editor* (IME): a service that Android starts when a text field gets focus, and that draws its own window at the bottom of the screen. The app that owns the field and the keyboard are separate programs. They never share memory; they talk through a few system interfaces.

### The service: `InputMethodService`

A keyboard is a subclass of Android's `InputMethodService`. In Futhok that is `LatinIME`, from the vendored AOSP keyboard: [LatinIME.java](../third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java) (`public class LatinIME extends InputMethodService`). It is declared in [ime/src/main/AndroidManifest.xml](../ime/src/main/AndroidManifest.xml) as a service guarded by `android.permission.BIND_INPUT_METHOD`, with an intent filter for `android.view.InputMethod`. Only the system can bind to it.

Android calls the service at fixed moments. The ones you meet most in `LatinIME`:

| Callback | When Android calls it | What Futhok does there |
| --- | --- | --- |
| `onCreate` | The keyboard's process starts the service | Loads settings and dictionaries; before the first unlock after a restart, registers for the unlock (Direct Boot, below) |
| `onCreateInputView` | The keyboard's window needs its view | Builds the input view through `KeyboardSwitcher` (the keys, the bar above them, the emoji and clipboard panels) |
| `onStartInput` / `onStartInputView` | A field gets focus, or the same field restarts (for example after folding the phone) | Reads what the field wants (`EditorInfo`, below), picks the layout, offers a paste, opens or keeps the translator |
| `onUpdateSelection` | The cursor or selection moved, or text changed, in the app | Keeps the word being typed in step; a cursor the user moved ends a dictation (`Dictation.onCursorMoved`) |
| `onFinishInputView` / `onFinishInput` | The keyboard hides, or the field loses focus | Tells `Dictation` the keyboard is hiding (`onHide`), saves what `TapTargets` learned, closes emoji search and the clipboard panel |
| `onComputeInsets` | Android lays out the app around the keyboard | Says how much of the screen the keyboard covers |

Upstream LatinIME does most of the work in helper classes it calls from these: `InputLogic` (what a key press does to the text), `Suggest` and the `DictionaryFacilitator` (finding words), `KeyboardSwitcher` (which keyboard is showing) and `PointerTracker` (which key a finger is on). [03 Typing](03-typing.md) follows them in order.

### What the field wants: `EditorInfo` and `InputAttributes`

When a field gets focus the app hands the keyboard an `EditorInfo`. Its `inputType` says what kind of text the field holds (plain text, a password, an email address, a web address, a number) and has flags such as "no suggestions" or "multi-line". Its `imeOptions` hold more flags, the important one here being `IME_FLAG_NO_PERSONALIZED_LEARNING`, which incognito tabs set to ask keyboards not to learn. `privateImeOptions` is a free string an app can use to talk to one particular keyboard; Futhok's debug screens use it (see [02 Setup](02-setup.md)).

LatinIME turns that into one object, `InputAttributes` ([InputAttributes.java](../third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java)), built in `LatinIME.loadSettings`. Read its constructor once; most "why does the keyboard behave differently in this field" questions are answered there. The fields you will see used:

- `mIsPasswordField`: a password or visible-password field.
- `mNoLearning` (Futhok's): true in password fields, in fields with `IME_FLAG_NO_PERSONALIZED_LEARNING`, and where the user turned autocorrect on in a field whose app asked for none. Nothing is learned or stored from such a field. This is non-negotiable 5.
- `mShouldShowSuggestions`: false for passwords, email addresses, web addresses, filters and fields that ask for no suggestions, unless the user turned autocorrect on there (`FieldCorrection`, [FieldCorrection.java](../ime/src/main/java/dev/flowtype/ime/FieldCorrection.java)).
- `mInputTypeNoAutoCorrect`: suggestions may show, but nothing is replaced automatically.
- `mShouldShowVoiceInputKey`: whether the mic key belongs in this field (not in passwords or email addresses).

### Talking to the field: `InputConnection` and `RichInputConnection`

The keyboard changes the app's text only through an `InputConnection`, which the app provides for the focused field. Every call is a message to the app's process, so it can be slow, and the app may answer late or not at all. LatinIME wraps it in `RichInputConnection` ([RichInputConnection.java](../third_party/latinime/java/src/com/android/inputmethod/latin/RichInputConnection.java)). The wrapper keeps its own copy of the text around the cursor so it does not have to ask the app for every key, groups edits into batches (`beginBatchEdit` and `endBatchEdit`), and notices when an app's connection is slow.

Apps do not all behave the same. One example that shaped Futhok's code: Jetpack Compose text fields apply a batch's edits only when the batch ends, so inside a batch they report the text as it was before. `RichInputConnection.currentTextBeforeCursor` then trusts its own copy, through `EditorText` ([EditorText.java](../ime/src/main/java/dev/flowtype/ime/EditorText.java)). [02 Setup](02-setup.md) walks through that change as a model for your own.

### Composing text and committed text

This is the idea that matters most for reading `InputLogic` and `Dictation`.

- **Composing text** is text in the field that the keyboard still owns. It is usually shown underlined. While you type a word, the letters so far are composing text (`RichInputConnection.setComposingText`): the keyboard can still replace the whole word, for example with an autocorrection, in one step.
- **Committing** hands text over to the app for good (`commitText`, or `finishComposingText` to keep the composing text as it is). After that the keyboard can only change it by deleting and typing again.

LatinIME keeps the word being typed in a `WordComposer`: the letters, and where each tap landed. When you press space, `InputLogic` decides whether to commit the word as typed or the autocorrection (`commitCurrentAutoCorrection`, `commitChosenWord`).

Dictation uses the same mechanism: the partial text of a dictation is composing text, and the final or cleaned text replaces it (`Dictation.Host.show` and `commit`). Typing, moving the cursor or closing the keyboard ends a dictation and keeps its underlined text as it is (the class comment of [Dictation.java](../ime/src/main/java/dev/flowtype/ime/Dictation.java) lists every case).

### The bar above the keys

Keyboards traditionally have a *suggestion strip*, also called a candidate view: a row of word suggestions above the keys. Android offers a separate "candidates view" for this, but LatinIME never uses it (`LatinIME.setCandidatesView` is overridden to do nothing). Its strip, `SuggestionStripView`, is part of the keyboard's own input view ([input_view.xml](../third_party/latinime/java/res/layout/input_view.xml) and `main_keyboard_frame`).

In Futhok the strip does much more and is usually called **the bar**. It holds the suggestions, buttons (mic, translator, clipboard, layout editor, Globe) that the user can move into the bar or into a row of keys, and in voice mode and the translator it becomes the voice bar and the translator bar. One view, several modes: a change to one can break the others (AGENTS.md, "Known traps"). [04 Keyboard UI](04-keyboard-ui.md) covers it.

### Direct Boot

After a restart, Android keeps each app's normal (credential-encrypted) storage locked until the user unlocks once. A keyboard is needed on the lock screen before that, so `LatinIME` is `directBootAware`. Until the first unlock Futhok runs on default settings and the built-in dictionary: `FlowPrefs.get` ([FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java)) returns `FlowPrefs.LOCKED`, which reads every setting at its default and throws writes away, so nothing learned ever lands in device-encrypted storage. At unlock the keyboard switches to the real settings. Use `FlowPrefs.get(context)` wherever the keyboard reads its settings.

## One app, three processes

Futhok is one installed app whose code runs in three Linux processes. The split is what turns the privacy rules into something Android enforces.

| Process | Name on the phone | Modules running there | Internet |
| --- | --- | --- | --- |
| main | `dev.flowtype.app` (or `.foss`) | `:ime`, `:settings`, `:voice-client` | Denied |
| voice | `dev.flowtype.app:voice` | `:voice` | Denied |
| models | `dev.flowtype.app:models` | `:models` | Allowed |

```mermaid
flowchart LR
  App[App with the text field] -- InputConnection --> Main
  subgraph Futhok
    Main[main process<br/>keyboard and settings]
    Voice[":voice<br/>microphone and models"]
    Models[":models<br/>downloads"]
  end
  Main -- "Messenger messages: text, numbers, states" --> Voice
  Models -- "files in app storage" --> Voice
  Models -- "files in app storage" --> Main
```

How it is enforced:

- **The manifest.** Android grants a permission to the whole app, so `:models` asking for `INTERNET` would give it to the keyboard too. [app/src/main/AndroidManifest.xml](../app/src/main/AndroidManifest.xml) therefore has a `<processes>` element that denies `INTERNET` to every process and allows it only in `:models`. Every process the app uses must be listed there, or Android refuses to install it. A build check (`checkMergedManifest<Variant>`) fails if this changes ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)).
- **Which component runs where.** Each service in [voice/src/main/AndroidManifest.xml](../voice/src/main/AndroidManifest.xml) has `android:process=":voice"`; each in [models/src/main/AndroidManifest.xml](../models/src/main/AndroidManifest.xml) has `android:process=":models"`. Code that must only run in one process calls `VoiceProcess.require()` or `ModelsProcess.require()` first, and tests check the manifests.
- **What crosses.** The keyboard and `:voice` exchange Android `Messenger` messages defined in `VoiceProtocol` (text, numbers and states, never audio), through `VoiceClient` and `TranslatorClient` in `:voice-client`. The keyboard binds to `VoiceSessionService` with `BIND_INCLUDE_CAPABILITIES`, which lets `:voice` use the microphone while the keyboard is in front. `:models` talks to no one directly: it writes model files into the app's private storage and the others read them.

Why `:voice` is its own process: a crash or memory spike in a model must not take the keyboard down, and audio should stay in one place ([DECISIONS.md](../docs/DECISIONS.md), "`:voice` owns the microphone"). Why it is not an *isolated* process: isolated processes are denied the GPU driver, which the models need ("`:voice` is a normal private process").

## The modules

The Gradle modules are listed in [settings.gradle.kts](../settings.gradle.kts) (the root project is still named `flowtype`).

```
app ── ime ── third_party/latinime (sources compiled into :ime)
 │      └──── voice-client
 ├──── settings ── ime, models
 ├──── voice ───── voice-client, models
 └──── models
```

| Module | Folder | Language | Job |
| --- | --- | --- | --- |
| `:app` | `app/` | Kotlin (debug screens only) | No logic. The manifest with the process rules, the flavors, the version, and debug-only practice and test screens in `app/src/debug` |
| `:ime` | `ime/` plus `third_party/latinime/` | Java, C++ | The keyboard. Upstream LatinIME's Java (`third_party/latinime/java/src`) and Futhok's own classes (`ime/src/main/java/dev/flowtype/ime`). The native dictionary engine is built by [ime/src/main/cpp/CMakeLists.txt](../ime/src/main/cpp/CMakeLists.txt) into `libjni_latinime.so` |
| `:voice-client` | `voice-client/` | Kotlin | The keyboard's side of the connection to `:voice`. No models, no other dependencies |
| `:voice` | `voice/` | Kotlin | Speech detection, speech to text, cleanup and translation, on LiteRT and LiteRT-LM |
| `:models` | `models/` | Kotlin | The signed model list, downloads, verification and the self-test's bookkeeping. The only module allowed network code |
| `:settings` | `settings/` | Kotlin, Compose | The settings app and first-time setup |
| `:lint-checks` | `lint-checks/` | Kotlin | Futhok's lint rule, `LogsTypedText` |
| `build-logic` | `build-logic/` | Kotlin | An included build with the Gradle plugin `flowtype.guardrails`, which the root [build.gradle.kts](../build.gradle.kts) applies to every module |
| `:bench`, `:typing-eval`, `:dicttool`, `:spikes:mic` | `bench/`, `tools/typing-eval/`, `tools/dicttool/`, `spikes/mic/` | | Tools that never ship: the model benchmark app, the typing measurements, the dictionary compiler, an early microphone experiment |

Two dependency rules matter more than any other:

- **`:ime` must not depend on `:voice` or `:models`.** Check [ime/build.gradle.kts](../ime/build.gradle.kts): its only project dependency is `:voice-client`. That keeps the model runtimes out of the keyboard's process. Where the keyboard needs to ask `:models` something, it names the class as a string (`Dictation.READINESS_CLASS` is `"dev.flowtype.models.SpeechReadiness"`), and a test checks the name.
- **`:ime`'s namespace is `com.android.inputmethod.latin`,** not `dev.flowtype.ime`, because upstream code imports `com.android.inputmethod.latin.R`. Futhok's classes still live in the package `dev.flowtype.ime`.

`:ime` also layers resources on upstream's: [ime/build.gradle.kts](../ime/build.gradle.kts) adds `src/materialflow/res` (the visual style), `src/dictionary/res` (Futhok's English dictionary, replacing upstream's `main_en.dict`) and `src/flowlayout/res` (Futhok's layouts) to the debug and release source sets, which outrank `main`, so a resource there replaces upstream's of the same name.

## Flavors and build types

[app/build.gradle.kts](../app/build.gradle.kts) has one flavor dimension, `distribution`, with two flavors:

| Flavor | App ID | Meant for |
| --- | --- | --- |
| `full` | `dev.flowtype.app` | The build testers and the owner use. The place where vendor NPU libraries may go |
| `foss` | `dev.flowtype.app.foss` | An F-Droid build: GPU and CPU only. Must never contain a vendor library |

Today the two differ only in their app ID: neither contains a vendor library, and there are no flavor-specific source folders. Only the benchmark app (`:bench`) links Qualcomm's runtime. Because the IDs differ, both can be installed side by side. The settings' home page shows which one is running (`versionLine` in `HomePage.kt`, from the package name).

Build types are Android's usual two:

- **debug**: debuggable, so `adb shell run-as` can read its private files, and it has the screens in `app/src/debug` (see [02 Setup](02-setup.md)). Signed with the debug key of the computer that built it. In debug builds only, `DictationRecord` keeps the outcomes of the last dictations in memory.
- **release**: no debug screens. The build itself is unsigned; only the owner signs it, with `tools/release/release.py sign` ([docs/RELEASES.md](../docs/RELEASES.md)). Testers get the `full` release.

The debug and release builds of a flavor have the **same** app ID, but different signing keys, so Android won't install one over the other: you would have to uninstall first, which deletes everything the keyboard has learned. There is one more variant: building with `-Pflowtype.modelsTest=FOLDER` gives a debug app with the suffix `.modelstest` that takes its model list from a local test server ([docs/MODELS.md](../docs/MODELS.md)).

Other build settings worth knowing: minimum Android 12 (API 31), target and compile SDK 36, `arm64-v8a` only (the native engine is built for nothing else), Java bytecode 17. The versions are in [gradle/libs.versions.toml](../gradle/libs.versions.toml).

## Where Futhok's code meets upstream's

`third_party/latinime` is AOSP LatinIME, vendored and changed in place. About 2,700 files: search it, don't read it through. Every change to it is marked with a comment starting `FlowType:` (older) or `Futhok:` (newer) that says what and why, so this finds them all:

```bash
grep -rn "FlowType:\|Futhok:" third_party/latinime
```

New behaviour goes into a plain class in `dev.flowtype.ime`, with unit tests, and upstream calls it from a short marked hook. For example `LatinIME.loadSettings` passes `dev.flowtype.ime.FieldCorrection.isOn(...)` into `InputAttributes`, and `LatinIME.updateRefreshRate` calls `dev.flowtype.ime.Refresh.fastest`. This keeps the difference from upstream small and the logic testable ([DECISIONS.md](../docs/DECISIONS.md), "Keep upstream LatinIME changes minimal and separate").

## Glossary

Words used across the code, the comments and `docs/`. Class names link to the guide that covers them.

| Word | Meaning |
| --- | --- |
| **Ahead cleanup** | Cleaning finished pieces of a dictation while the user is still talking, so little is left at the end (`AheadCleanup` in `:voice`). See [05 Voice](05-voice.md) |
| **Backend** | Where a model runs: CPU, GPU or NPU. Each model in the model list names the backends it may use, in order; the self-test picks the first that works |
| **Bar** | The row above the keys: the suggestion strip, in Futhok a row of key-sized places holding suggestions and buttons. Also becomes the voice bar and the translator bar |
| **Bar keys** | The bar's buttons that exist right now: the layout button and Globe always; clipboard, translator and mic while those features are on (`BarKeys`) |
| **Bundle** | A set of model files offered together, with the memory it needs. The list has two: Standard (id `default`) and Lite (speech without cleanup). See [06 Models](06-models.md) |
| **Cleanup** | Rewriting raw dictated text with the cleanup model: fillers out, punctuation in, self-corrections applied (`Cleanup` in `:voice`). Can be turned off; the Lite bundle has none |
| **Commit** | Handing text to the app for good through the `InputConnection`. After a commit the keyboard can no longer replace it in one step |
| **Composing text** | Text in the field the keyboard still owns, shown underlined: the word being typed, or a dictation's text so far |
| **Dictation record** | Debug builds only: what became of the last dictations (outcomes, times, counts, the app's name; never words), in memory (`DictationRecord`), shown on the Dictation check screen |
| **Direct Boot** | The time after a restart before the first unlock, when the app's normal storage is locked. The keyboard then runs on defaults (`FlowPrefs.LOCKED`) |
| **Drift guard** | `DriftGuard` in `:voice`: compares the words of the raw and the cleaned text and throws the cleanup away if it strays from what was said. Whatever goes wrong, the answer is the raw text |
| **Extra keys** | The bar's buttons and the Globe key, which the user can place in the bar, in a row of the keyboard, or remove (`KeyWidths.EXTRAS`) |
| **Field correction** | Autocorrect the user turned on, with a bar button, in a field whose app asks for none, such as an address bar (`FieldCorrection`). Kept per app and kind of field |
| **Flavor** | `full` or `foss`, the two variants of the app. See above |
| **Guest** | An extra key placed in a row of the keyboard rather than in the bar: a guest of that row (`KeyWidths.withGuests`) |
| **Hook** | A short, marked call from upstream LatinIME into a class in `dev.flowtype.ime` |
| **Kept words** | Words the user took back from autocorrect (backspace right after the correction, or picking their own word from the strip). Not changed again; kept per language, as learned words (`KeptWords`) |
| **Learned words** | LatinIME's typing-history dictionaries, a folder per language in the app's private files. Exported, imported and wiped together with the kept words (`LearnedWordsArchive`) |
| **Model list** | The signed manifest of model files, models and bundles: `models/src/main/assets/models/manifest.json`. The app reads nothing from a list whose signature fails (`SignedManifest`) |
| **Names and terms** | The user's dictation vocabulary on the Voice Dictation page, used to spell names right |
| **Phases** | The project's plan is worked through in numbered phases, each with a page in `docs/phases/` saying its tasks, decisions, status and measurements. 6 and 7 were swipe typing (done in Phase 1) and Chinese typing; check [CLAUDE.md](../CLAUDE.md) for which are in progress |
| **Placement** | Where the keyboard sits and how big it is, set in the placement editor, kept per screen width (`KeyboardPlacement`) |
| **Push to Talk** | A way of using the mic key: hold it while talking, let go to end. One of three choices for the mic key (`Dictation.MIC_TAP`, `MIC_HOLD`, `MIC_TALK`); an older on-by-default switch, `PREF_PUSH_TO_TALK`, decides until the user chooses |
| **Raw text** | What speech to text heard, before cleanup |
| **Self-test** | After models are installed, each runs once on a clip shipped in the app; a backend that crashes, hangs or gives wrong output is ruled out on this phone (`SelfTest` in `:models`, `SelfTestService` in `:voice`) |
| **Source-reading test** | A unit test that reads source files to pin a promise the type system can't, such as the privacy page matching the code (`AboutPagesTest`) or every setting being searchable (`SettingsSearchTest`). See [09 Testing](09-testing.md) |
| **Spoken edit** | A dictation that changes the one before it, such as "scratch that" or "change Tuesday to Wednesday", only on clear evidence (`SpokenEdit`) |
| **Split, tilt** | The split keyboard (default on the main screen) and its tilted form, where each half is turned about its outer top corner (`SplitTilt`) |
| **Strip** | Upstream's word for the bar: `SuggestionStripView` |
| **Subtype** | Android's name for a keyboard language and layout, such as English (US) QWERTY |
| **Tap targets** | Keys whose effective position follows where this user's taps land, learned from words that were kept or corrected (`TapTargets`, `TapModel`). Only letters shift |
| **Upstream** | AOSP LatinIME as it was vendored, before Futhok's changes |
| **Voice mode** | The bar as a voice bar: the mic key held (or tapped, as chosen) to enter; then taps start and stop listening (`VoiceBar`, `Dictation`) |

## Where to go next

- [02 Setup](02-setup.md): build it, install it, enable it, run the tests, make a first change.
- [03 Typing](03-typing.md) and [04 Keyboard UI](04-keyboard-ui.md): the keyboard in detail.
- [05 Voice](05-voice.md) and [06 Models](06-models.md): dictation, translation and the models.
- [08 Privacy](08-privacy.md): how each rule is enforced.
- [11 Troubleshooting](11-troubleshooting.md): traps and answers to common questions.
- [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md), [docs/DECISIONS.md](../docs/DECISIONS.md), [docs/GUARDRAILS.md](../docs/GUARDRAILS.md).
