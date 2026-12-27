# Architecture

How Futhok is put together, and why. This page describes the code as it is; the reasons behind each choice, with dates and measurements, are in [DECISIONS.md](DECISIONS.md), and the original plan is [PLAN.md](PLAN.md).

In code the project is still named FlowType: packages are `dev.flowtype.*` and the app ID is `dev.flowtype.app`.

## The shape of it

One app, three processes. The split is what makes the privacy promise something Android enforces, not something the code merely intends.

| Process | Module | Does | Internet |
| --- | --- | --- | --- |
| main (`dev.flowtype.app`) | `:ime`, `:settings`, `:voice-client` | The keyboard and the settings | Denied |
| `:voice` | `:voice` | Microphone, speech detection, speech to text, cleanup, translation | Denied |
| `:models` | `:models` | Downloads and verifies model files | Allowed |

Android grants a permission to a whole app, so asking for `INTERNET` in `:models` would hand it to the keyboard too. The app's manifest therefore has a `<processes>` element that denies `INTERNET` to every process and allows it only in `:models` (`app/src/main/AndroidManifest.xml`). Android then refuses connections from the other two. A build check fails if that ever changes, and another fails if network code appears outside `:models` ([GUARDRAILS.md](GUARDRAILS.md)).

The voice models run in their own process so that a crash or a memory spike there can't take the keyboard down. `:voice` is a normal private process, not an isolated one: isolated processes are denied the GPU driver, which the models need.

What crosses between processes:

- **Keyboard and `:voice`:** text, numbers and states, as Android `Messenger` messages (`VoiceProtocol`). Never audio.
- **Everything and `:models`:** nothing directly. `:models` writes files into the app's private storage; the others read them. Starting a download means asking Android to run a job in `:models`.

## Modules

```
app ── ime ── third_party/latinime (sources compiled into :ime)
 │      └──── voice-client
 ├──── settings ── ime, models
 ├──── voice ───── voice-client, models
 └──── models
```

- **`:app`** has no logic. It holds the manifest with the process rules, the two flavors, the version, and in debug builds a few practice and test screens (`app/src/debug`): tap and swipe practice, which record where fingers land for the measurements, and checks for dictation and downloads.
- **`:ime`** is the keyboard. Its sources come from two places: `third_party/latinime/java/src` (AOSP LatinIME, changed in place) and `ime/src/main/java/dev/flowtype/ime` (Futhok's own classes, kept free of upstream types where possible so they can be unit-tested). The native dictionary engine is LatinIME's C++, built by `ime/src/main/cpp/CMakeLists.txt` into `libjni_latinime.so`.
- **`:voice-client`** is the small library the keyboard uses to talk to `:voice`. It exists so that `:ime` never depends on `:voice` and so never links a model runtime.
- **`:voice`** holds the engines. It depends on LiteRT and LiteRT-LM.
- **`:models`** holds the model list, downloads, verification and the self-test's bookkeeping.
- **`:settings`** is the settings app and the first-time setup, in Jetpack Compose.
- **`:lint-checks`** and **`build-logic/`** are the rules the build enforces.
- **`:bench`**, **`:typing-eval`**, **`:dicttool`**, **`:spikes:mic`** are tools and never ship: a benchmark app for models on a phone, the typing measurements (which run the real native engine on the computer), the dictionary compiler, and an early microphone experiment.

### Flavors

`full` and `foss`. `foss` has its own app ID (`.foss`), so both can be installed. `full` is where vendor NPU libraries may go, and `foss` must never contain one. Today neither flavor of the app contains a vendor library: only the benchmark app links Qualcomm's runtime, and everything the app runs is on CPU or GPU.

## A key press

Typing has no model in it, and never touches another process.

1. **Touch to key.** The keyboard view finds the key under the finger. Before it does, `TapTargets` shifts the tap by what it has learned about where this user's taps land relative to key centres (`TapModel`: an average for the keyboard and one for each of sixteen regions). Only letters shift.
2. **Word so far to candidates.** LatinIME's `Suggest` asks the native engine for words that fit the taps, using the touch positions and the key layout (`ProximityInfo`), across three dictionaries: the shipped English one, the user's learned words (typing history), and Android's personal dictionary.
3. **Autocorrect decision.** Upstream's rule decides whether the best candidate replaces what was typed. Futhok adds cases upstream doesn't handle (the full order, with `Apostrophes` and the `TapFit` threshold, is in [developers/03-typing.md](../developers/03-typing.md)):
   - `RealWords`: a real word typed for another ("cab" for "can"), changed only when the taps fit the other word nearly as well and the word before makes it far more likely.
   - `SpaceSlips`: a space that landed on the letter above the spacebar, so two words came out as one.
   - `AccentTwins`: a word typed without its accent where both spellings are words ("esta" for "está"), told apart by the word before. Any language; English has next to no such pairs.
   - `KeptWords`: a word the user took back from autocorrect is not changed again. Kept by language: a word kept in English is still corrected in Spanish.
4. **Learning.** Words that were kept go into the typing-history dictionary, in the app's private storage. Nothing is learned in password fields or fields that set `IME_FLAG_NO_PERSONALIZED_LEARNING`.

Which fields get suggestions and autocorrect is decided in `InputAttributes`, from what the app asks for. Where it asks for none, `FieldCorrection` lets the user turn them on, and keeps web addresses from being corrected.

Swipe typing uses the same engine's gesture decoder with a retuned policy. The emoji suggestions, the clipboard history, the number row and pads, and the layout editor (`KeyboardPlacement`, `KeyWidths`, `SplitTilt`) are all in `dev.flowtype.ime`. The bar above the keys is a row of key-sized places: `KeyWidths` also says which key is in which place and which of the bar's buttons sit among the keys, `BarKeys` which of those buttons there are now, and `BarWords` puts the suggestions in the places left over.

**The dictionary** is built by `tools/dict/` from public corpora, not taken from AOSP, and is committed as `ime/src/dictionary/res/raw/main_en.dict` so the app builds without the source data ([DICTIONARY.md](DICTIONARY.md)). Any change to it, or to the cases above, must report the typing measurements ([TYPING_EVAL.md](TYPING_EVAL.md)).

## A dictation

1. **Start.** The mic key (`Dictation`) asks `VoiceClient` to start a session. The keyboard binds to `VoiceSessionService` in `:voice` with `BIND_INCLUDE_CAPABILITIES`, which lets that process use the microphone while the keyboard is in front.
2. **Listening.** `:voice` opens the microphone itself. `SileroVad` marks each 32 ms as speech or not ([VAD.md](VAD.md)).
3. **Speech to text.** When the user stops while still speaking, the session listens 0.2 s longer, for the end of the word. The speech model hears audio in fixed, overlapping windows (`StreamDecoder`), and `WindowMerge` joins their words at the seams: it lines up the words two windows both wrote, by order and time, and the later window goes on from the last one they share, so a word said twice stays twice and a number one window wrote in digits and the next in words is written once. Partial text goes back to the keyboard as it firms up, where it shows as composing text in the field.
4. **Cleanup.** If the bundle has the cleanup model and the user has it on, `Cleanup` rewrites the raw text: fillers out, punctuation in, self-corrections applied. `AheadCleanup` cleans finished pieces while the user is still talking, so little is left to do at the end. Several things are code and not the model. Before the model sees the text, digits read out one by one are written in digits (`SpokenDigits`), punctuation said aloud becomes the mark where it is clearly meant (`SpokenMarks`), and the word after "all caps" is put in capitals (`SpokenCaps`). After it, "new line" and "new paragraph" are made breaks (`Cleanup.withBreaks`), and items counted off ("First, ... Second, ...") or begun with "bullet" are laid out as a list over the whole dictation (`SpokenLists`); the keyboard starts the next dictation after a list on a new line. `DriftGuard` compares the words of both texts and throws the cleanup away if it strays from what was said; whatever goes wrong, the answer is the raw text.
5. **Into the field.** The final text replaces the composing text. The keyboard keeps the last dictation in memory so that a cleanup can be undone and a spoken edit applied (`SpokenEdit`: only clear evidence, such as "scratch that", makes a dictation an edit of the one before).

The models stay loaded for ten minutes after the last use, then the process frees them; sooner if the phone runs short of memory, which an idle model checks every 30 s. The keyboard lets the raw text go after 3 s without an answer, and still takes a clean text that comes within 10 s if nothing else was done to the field meanwhile. If `:voice` dies, the keyboard keeps the text it has and says so.

**Engines** (`Engines.kt`): Parakeet and Phonon run on LiteRT; Gemma and Fun-ASR-Nano run on LiteRT-LM. Each model lists the backends it may run on, in order, and the self-test finds the first that works on this phone.

## A translation

The translator is a bar above the keys with its own text box (`TranslatorBar`, `TranslatorBox`). While it is open, keys type into that box. When typing pauses, `TranslatorRequests` sends the newest text through `TranslatorClient` to `:voice`, where `Translator` runs the cleanup model with a translation prompt. `TranslationGuard` checks what code can check without knowing the languages: that links and numbers came through, and that the answer is a translation at all. The user always sees the translation before inserting it.

Reading aloud hands the text to the phone's text-to-speech app (`TranslatorSpeaker`). That is the one place text leaves Futhok for another app besides the field being typed in, and the privacy page says so.

## Models

Described fully in [MODELS.md](MODELS.md). In short:

- **The list.** `models/src/main/assets/models/manifest.json` names every file with its address, size and SHA-256, the models built from them, and the bundles offered (Standard, Lite) with the memory each needs. It is signed; the app reads nothing from a list until the signature holds against the key it shipped with (`SignedManifest`).
- **Downloads** run as user-initiated Android jobs in `:models`, resume after a restart, and verify every file before it is used. Nothing is downloaded unless the user presses a button.
- **Self-test.** After an install, each model runs once on a clip shipped in the app. A backend that crashes, hangs or gives wrong output is ruled out for this phone. If a model fails everywhere and the list has another for the role, the user is offered it.
- **Only data.** Model files are data that the app's own engines run. Nothing downloaded is executed as code.

## What is stored, and where

| What | Where | Notes |
| --- | --- | --- |
| Learned words, kept words | App-private files, credential-encrypted | Locked until the first unlock after a restart; the keyboard is Direct Boot aware and works before then with the built-in dictionary |
| Settings, tap averages, Names & Terms (dictation vocabulary) | App-private preferences, credential-encrypted (`FlowPrefs`) | Names & Terms leave only in an export the user makes |
| Keyboard size, position and key widths | Device-protected preferences | On purpose, so the keyboard has its layout before the first unlock (`KeyboardPlacement`, `KeyWidths`) |
| Voice models | `files/models` | Deleted from the Voice Dictation page or with the app |
| Dictated audio, transcripts, translator texts, clipboard history | Memory only | Never written to a file or a log |

All of it is excluded from backups and device transfers (`allowBackup="false"` and data extraction rules). The app's Data & Privacy page states each of these in plain words, and `AboutPagesTest` reads the source behind each statement so the page can't drift from the code.

## User interface

- The keyboard is drawn with Android views, as LatinIME does. The settings are Compose.
- The visual style is Material Flow ([STYLE.md](STYLE.md)).
- The keyboard must work on both screens of a foldable and survive folding mid-input. Layout changes are stored per screen width for that reason.
- Everything added must work with TalkBack; [ACCESSIBILITY.md](ACCESSIBILITY.md) has the rules and what each part says.

## How quality is kept

- **Unit tests** in every module, run by `./gradlew check`. Futhok's own classes are written to be testable without a device.
- **Source-reading tests** pin things a type system can't: that the privacy page matches the code, that every setting is findable in the settings search, that every component in the model process runs there.
- **Build checks and lint rules** for the rules that must never break ([GUARDRAILS.md](GUARDRAILS.md)).
- **Measurements, not impressions.** Typing changes are measured with `tools/typing-eval` on fixed text and on recorded real taps and swipes; model changes with `tools/bench` on a phone. Results go in the phase notes with the device and build.

## The vendored keyboard

`third_party/latinime` is AOSP LatinIME at the version in [THIRD_PARTY.md](../THIRD_PARTY.md), changed in place. Every change is marked with a comment starting `FlowType:` or `Futhok:`, so the difference from upstream can be found with a search. New behaviour goes into `dev.flowtype.ime` and is called from a marked hook, which keeps the changes to upstream small. Upstream features that conflict with the rules were removed: dictionary downloads, account sync, the spell checker, and their permissions. Contact names are turned off for good (`SettingsValues.mUseContactsDict`) and the contacts permission is gone; upstream's contacts dictionary class is still in the tree, unused.
