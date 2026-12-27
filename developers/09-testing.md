# 09 Testing

This page covers every kind of test in Futhok: the unit tests in each module, the tests that read source files, the emulator and the phone, the typing measurements and the model benchmarks. It says how to run each, what each proves, and the rules for reporting results. Read [02 Setup](02-setup.md) first, so that the project builds.

## The short version

One command runs lint, every unit test and the build checks behind the privacy rules:

```bash
./gradlew check
```

The Python tools have their own tests, run folder by folder:

```bash
for t in bench dict typing-eval models vad emoji release; do python3 -m unittest discover -s tools/$t; done
```

A change is done when both pass and you have seen it work on an emulator or a phone. A change that affects quality (the dictionary, autocorrect, prediction, swipe, a model or a prompt) also reports measured numbers from before and after it.

## Where the tests are

| Location | Language | What it tests |
| --- | --- | --- |
| `ime/src/test/java/dev/flowtype/ime/` | Java, JUnit 4 | Futhok's own keyboard classes: autocorrect helpers, layouts, the bar, emoji, clipboard, dictation text, the translator, storage rules |
| `voice/src/test/kotlin/dev/flowtype/voice/` | Kotlin | The voice process: sessions, speech detection, window merging, cleanup and its rule classes, the drift guard, the translator |
| `voice-client/src/test/kotlin/` | Kotlin | The keyboard's side of the voice connection (`LatestTest`, `SessionTrackerTest`) |
| `models/src/test/kotlin/dev/flowtype/models/` | Kotlin | The signed model list, downloads, installation, self-test rules, that model components run in `:models` |
| `settings/src/test/kotlin/dev/flowtype/settings/` | Kotlin | The settings pages: search, coverage of upstream settings, the privacy page against the code, setup steps, the voice status card |
| `bench/src/test/kotlin/` | Kotlin | The bench app's WAV reader (`WavTest`) |
| `spikes/mic/src/test/kotlin/` | Kotlin | Phase 0's microphone spike |
| `build-logic/src/test/kotlin/dev/flowtype/guardrails/` | Kotlin | The build checks: network scanner, deny list, merged-manifest check, against planted violations |
| `lint-checks/src/test/kotlin/dev/flowtype/lint/` | Kotlin | The `LogsTypedText` lint rule, against planted log calls in Java and Kotlin |
| `tools/typing-eval/src/test/java/` | Java | The typing measurement harness itself: noise, swipes, replay, Spanish, tap fitting |
| `tools/*/test_*.py` | Python | The scripts in `tools/`: dictionary build, emoji list, model list, releases, VAD weights, benchmark scoring |

There are no instrumented tests (no `src/androidTest` folders). Everything automatic runs on the computer.

### How unit tests run

Unit tests run on the computer's Java VM, not on Android. Android's own methods are not available there, and the project does not use Robolectric. That is why the project puts logic in plain classes: a class such as `FieldCorrection` or `TapFit` in `dev.flowtype.ime` takes plain values and can be tested directly, and LatinIME calls it from a one-line hook (see [10 Recipes](10-recipes.md), "Change upstream LatinIME code").

Where a test needs something Android would normally supply, it uses a small fake:

- **`FakePrefs`** ([FakePrefs.java](../ime/src/test/java/dev/flowtype/ime/FakePrefs.java)): `SharedPreferences` held in a map. Use it for any class that reads or writes settings, as `FieldCorrectionTest` and `DictationTest` do.
- **Fake engines in `:voice`:** the voice tests define small classes in the test files that implement `CleanupEngine`, `SpeechEngine`, `AudioInput` and `VoiceSession.Events`. They return fixed text, wait a set time, or play a fixed clip, so a whole dictation session can run without a model. See `CleanupTest`, `VoiceSessionTest` and `AheadCleanupTest`.
- **A real clip:** some voice tests play the self-test recording that ships in `voice/src/main/assets/voice/self_test.pcm` through a session. `voice/src/test/data/silero_self_test.txt` holds the speech detector's expected output for it.
- **Models:** `SelfTestsTest` builds a model list like the real one in code (`VoiceExample`), so the self-test rules are tested without files.

### Running one module or one class

Each Android module has a `testDebugUnitTest` task:

```bash
./gradlew :ime:testDebugUnitTest
```

```bash
./gradlew :voice:testDebugUnitTest
```

One class, or one method, with `--tests`:

```bash
./gradlew :ime:testDebugUnitTest --tests dev.flowtype.ime.FieldCorrectionTest
```

```bash
./gradlew :settings:testDebugUnitTest --tests 'dev.flowtype.settings.SettingsSearchTest.everySettingOnAPageIsFound'
```

The modules without Android:

```bash
./gradlew -p build-logic test
```

```bash
./gradlew :lint-checks:test
```

```bash
./gradlew :typing-eval:test
```

One Python test file:

```bash
python3 -m unittest discover -s tools/dict -p test_wordlist.py
```

Gradle writes an HTML report for each test task under the module's `build/reports/tests/`.

## Tests that read source files

Some promises can't be tested by calling a method, because they are about what the code never does: "the voice process never writes a file", "the privacy page says only what is true", "every setting can be found in the search". For those, tests read source files, manifests, resources or docs as text and check them. Gradle runs unit tests with the module's folder as the working directory, so the paths in these tests start from there (`src/main/...`, or `../third_party/...` for another folder).

| Test | Reads | Fails when |
| --- | --- | --- |
| `AboutPagesTest` (`:settings`) | `:voice`, the keyboard's dictation, clipboard and translator classes, manifests, `THIRD_PARTY.md`, the model list, the licences list | A claim on the Data & Privacy page or the licences page stops being true: a log call, file writer, preferences or database in `:voice`; a model or library without its credit; a model from a host other than the one the page names |
| `SettingsSearchTest` (`:settings`) | The page files and their string resources | A setting shown on a page is missing from `SettingsSearch`, or a search result is not on the page it opens |
| `SettingsCoverageTest` (`:settings`) | Upstream's settings XML and `Settings.java`, the page files | An upstream setting is neither on a page nor on the list of ones dropped on purpose; a page's literal default differs from the keyboard's |
| `ReportTest` (`:settings`) | The Report and Privacy pages, `strings.xml`, `PRIVACY.md` | Report a Problem sends something itself, or the public policy address or contact goes missing |
| `PrivacyStorageTest` (`:ime`) | LatinIME's sources | Anything other than keyboard geometry moves to storage that is readable before the first unlock |
| `TranslatorPrivacyTest` (`:ime`) | The translator classes and `Translator.kt` | The translator does more with a text than show, translate and insert it |
| `FoldMidWordTest` (`:ime`) | `InputLogic.java` | The hook that keeps a word going after the screen changes is gone |
| `SplitLayoutTest` (`:ime`) | `src/flowlayout/res/xml*/rows_*.xml` | A key of a split row crosses into the gap between the halves |
| `KeyboardStyleTest`, `SettingsStyleTest` | `docs/STYLE.md` and the theme resources | The style document and the colours in code disagree |
| `VoiceTest` (`:voice`) | `eval/cleanup/system_prompt_v4.txt`, `voice/src/main/assets/voice/cleanup_prompt.txt`, the app manifest | The app ships a different prompt from the one that was scored; models could load outside `:voice` |
| `DriftGuardTest` (`:voice`) | `eval/cleanup/cases.jsonl` | The drift guard rejects a reviewed expected answer |
| `ModelsManifestTest` (`:models`) | `app/src/main/AndroidManifest.xml` | A component of `:models` runs outside the `:models` process |
| `tools/bench/test_metrics.py` | `Translator.kt` | The benchmark's translation prompt differs from the app's |

When one of these fails after your change, it is usually telling you about a page, a list or a doc you also need to change. Change that. Don't loosen the test: each one pins a promise made to users or a rule in [CLAUDE.md](../CLAUDE.md). [08 Privacy](08-privacy.md) explains the privacy ones in detail.

Gradle only reruns a test when its inputs change. Some build files declare the files their tests read as inputs (the `tasks.withType<Test>` blocks in `ime/build.gradle.kts`, `voice/build.gradle.kts` and `models/build.gradle.kts`), but not all do: `:settings` declares none, and `:ime` declares only its layout XML, not `docs/STYLE.md`. If you add a test that reads a file that is not compiled code, declare it there, or the test may be skipped from the cache after that file changes. Until then, `--rerun-tasks` forces a run.

## The emulator

The emulator is fine for typing, layouts, the bar, emoji, settings, setup and TalkBack. It cannot run the voice models, so dictation and the real translator don't work there (see below).

Settings that matter for the virtual device:

- **Android 12 or later** (API 31, the app's minimum). The project's own emulator checks used a Pixel 9 Pro Fold image with Android 16 (docs/phases/phase-0.md).
- **64-bit ARM code.** The app ships only `arm64-v8a` libraries, because the keyboard's native dictionary engine is built only for that. `app/build.gradle.kts` sets `abiFilters` for this; its comment explains that without it, a library's other ABIs made x86_64 emulators install the app as x86_64, where the keyboard's engine can't load.
- **A lock password**, if you are testing Direct Boot (the keyboard before the first unlock after a restart; `FlowPrefs`).

Install the `foss` debug build, which has its own app ID (`dev.flowtype.app.foss`) and sits beside any other keyboard:

```bash
./gradlew installFossDebug
```

### Both screen sizes

Futhok's first phone is a foldable, so keyboard UI must work on a narrow screen and a wide one, and survive the change mid-input. The emulator can stand in for the inner screen by changing its size and density:

```bash
adb shell wm size 2184x1968
```

```bash
adb shell wm density 420
```

Check the change, then put the emulator back:

```bash
adb shell wm size reset
```

```bash
adb shell wm density reset
```

Change the size while a word is half typed to test folding mid-input. Check light and dark too. The split keyboard is used on wide screens and on a phone held sideways (its rows are in `ime/src/flowlayout/res/xml-sw600dp/`), so a layout change has to be tried at both sizes, split on and off.

### TalkBack on the emulator

`adb shell input` goes past TalkBack, so it proves nothing about what a screen reader user gets. Touches have to come from the emulator's console (`event mouse`). [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md) has the rest, including how to see what TalkBack says in the log.

### Testing downloads without the internet

The model downloads, updates, self-test and fallback can be tried on the emulator with made-up files from a server on your computer. This builds a separate app (`.modelstest`) with throwaway keys. The steps are in [docs/MODELS.md](../docs/MODELS.md), "Trying it without the internet", and [06 Models](06-models.md) explains them. To force self-test failures in a debug build, write rules to `files/self-test-forced` with `run-as` (also in docs/MODELS.md).

## The debug screens

Debug builds have screens the release lacks, in `app/src/debug`. Open them with `adb shell am start -n PACKAGE/dev.flowtype.app.NAME`, where the package is `dev.flowtype.app` for the `full` debug build and `dev.flowtype.app.foss` for `foss`.

| Screen | What it is for |
| --- | --- |
| `DictationCheckActivity` | A text field to open the keyboard on, and a dictation session driven by the microphone or a clip; also shows the in-memory record of the last dictations (`DictationRecord`, docs/phases/phase-11.md) |
| `VoiceCheckActivity` | Runs the installed models once: cleans a fixed sentence, and transcribes `files/voice-check/clip.pcm` if it is there |
| `ModelDownloadsActivity` | Downloads, updates and "Test models again" |
| `TapPracticeActivity` | "Futhok typing practice": records where taps land, for the tap measurements |
| `SwipePracticeActivity` | "Futhok swipe practice": records real swipes of prompted words |

For example:

```bash
adb shell am start -n dev.flowtype.app/dev.flowtype.app.VoiceCheckActivity
```

## What needs a real phone

- **Voice.** Dictation, cleanup and the translator need the downloaded models (about 4 GB for the Standard bundle) and enough memory; the emulator has neither. Speed, memory, heat and battery use only mean something on a real phone.
- **GPU and NPU backends.** The cleanup model runs on the GPU when it can. `:voice` has an NPU path (`LiteRt.kt`), but no model in the list asks for it and the vendor NPU libraries are only in the bench app (see "Model benchmarks"). Whether a backend works on a chip is what the self-test checks, on the phone.
- **Feel.** Tap accuracy, swipe paths, key haptics and the display's refresh rate depend on the hardware. The tap and swipe practice screens record real input for measuring (below).
- **The privacy checks on a device:** `tools/privacy/check-network.sh` lists Futhok's processes and fails if any but `:models` may use the internet (it also works on an emulator). `tools/bench/dictation_session.py` plays dictations and searches the phone's log and Futhok's files for their words ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)).

The owner types on the installed build every day. If you install on someone's phone, install only a build that passed `./gradlew check`, don't change their settings or active keyboard, and never clear the app's data: it holds what the keyboard has learned. Debug and release builds are signed with different keys, so one can't be installed over the other.

## Typing measurements

`tools/typing-eval` measures autocorrect, prediction and swipe typing on the computer. It runs LatinIME's own native suggestion engine, the same C++ the keyboard ships, built for the computer, with a simulated typist on a simulated keyboard. The full method and every result so far are in [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md); this section is how to read it.

### What it is made of

- `typing-eval.sh` (taps) and `swipe-eval.sh` (swipes) build the harness with Gradle and run it.
- The Java sources are in `tools/typing-eval/src/main/java/dev/flowtype/typingeval/`. `LatinSuggester` is the engine as the keyboard runs it: upstream's ranking and threshold, the conditions of LatinIME's `Suggest` that apply, and Futhok's own classes. `tools/typing-eval/build.gradle.kts` copies those classes in from `ime/src/main/java` (`Apostrophes`, `TiltMath`, `TapFit`, `RealWords`, `SpaceSlips`, `AccentTwins`), so the harness measures the same code the app runs.
- `Layout.java` has the simulated keyboards (`cover`, `split`, `split-dup`, `cover-es`, `split-es`), picked with `-Dtypingeval.layout=NAME`.
- The test sentences are downloaded into `dict-local/eval-text/` (ignored by Git) and prepared by `make_test_sets.py`, which removes any sentence the dictionary was built from.

### Running it

The arguments are the sentence file, how many sentences, the touch-noise seed, and one or more dictionaries:

```bash
tools/typing-eval/typing-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 ime/src/dictionary/res/raw/main_en.dict
```

Options for the tap measurement go in `TYPING_EVAL_OPTS` (the script sets `JAVA_OPTS` itself); `swipe-eval.sh` takes them in `JAVA_OPTS`. Each dictionary takes about 5 minutes per test set on one core. Use the same seed for before and after: the same seed gives every dictionary the same touches.

### Reading the numbers

The harness prints a header line (sentences, words, layout, touch noise) and one tab-separated row per dictionary. It prints counts and rates only, never the test text. The columns:

| Column | Meaning | Better |
| --- | --- | --- |
| `keystrokes_saved` | Share of keystrokes saved by tapping suggestions, typing exactly | Higher |
| `next_word_top1`, `next_word_top3` | How often the next word is the first prediction, or among the three, before any letter | Higher |
| `letter_errors` | Share of letters the touch noise sent to a wrong key | (Set by the noise, not the engine) |
| `typo_words` | Share of words with at least one wrong letter | (Set by the noise) |
| `fixed`, `left`, `miscorrected` | Of the typo words: turned into the right word, left as typed, changed into another wrong word | Fixed higher, the others lower |
| `in_strip` | Of the typo words: the right word was among the three suggestions | Higher |
| `false_corrections` | Share of correctly typed words that autocorrect changed. These annoy people most | Lower |
| `word_accuracy_before`, `word_accuracy_after` | Share of words right as typed, and after autocorrect | After higher |
| `seconds` | How long the run took on this computer | |
| `accent_words`, `accents_added`, `accent_in_strip` | Spanish only: words that needed an accent added, how many got it, how many had it in the strip | Higher |

The rates are printed as fractions (0.9905); docs/TYPING_EVAL.md reports them as percentages. A point of "fixed" on the everyday set is about 12 words, so differences under a point are within noise there. The swipe measurement prints top 1 and top 3 (the strip) and the decode time per swipe on this computer.

### Real taps and swipes

Synthetic touches can't show how a real finger lands. The practice screens record real taps and swipes on a phone, only in their own field and only in debug builds (`TapRecorder`, `SwipeRecorder`), into the app's private files. They are pulled over USB into `eval-local/` and replayed with `tap_replay.py`, `TapWordsMain` and `swipe-replay.sh`. The commands are in docs/TYPING_EVAL.md, "Real swipes" and "Real taps".

## Model benchmarks

`tools/bench/bench.py` measures speech to text, cleanup, whole dictation sessions and translation on a real phone. It installs the separate bench app (`bench/`), copies the model files and test audio to it, runs it, and pulls the results. The bench app uses the app's own engines from `:voice` (`bench/src/main/kotlin/dev/flowtype/bench/Engines.kt` maps the `--engine` names to them), and adds the vendor NPU libraries the app doesn't ship.

The suites are `stt`, `cleanup`, `dictation`, `translate` and `translate-hard`. A typical cleanup run, with the prompt the app ships:

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation
```

`--prompt` defaults to `eval/cleanup/system_prompt.txt`, the first prompt, not the one the app ships. Name the prompt every time.

Raw outputs go to `eval-local/runs/` and are never committed. A numbers-only table goes to `bench/results/<run>.md`, which is committed with the change it measures. Before each run the script waits until the phone has cooled (`--max-thermal`). The one-time setup (`fetch`, `fetch-models`), every option and every result so far are in [docs/BENCHMARKS.md](../docs/BENCHMARKS.md). Its "What is measured" section explains the numbers: word error rate, cleanup pass (scored on what the user would see, after the drift guard), exact match, speed, memory and heat.

## The eval/ folder

`eval/` holds the test sets and prompts the benchmarks use. It is committed; recordings are not.

| Path | What it is |
| --- | --- |
| `eval/cleanup/cases.jsonl` | Reviewed cleanup cases: the raw text, the expected text, words to `keep` and words to `forbid` |
| `eval/cleanup/drafts.jsonl` | New cases waiting for the owner's review (`--cases drafts`) |
| `eval/cleanup/long.jsonl`, `reported.jsonl`, `spoken.jsonl` | Longer dictations; texts like what went wrong in the owner's dictations; lists, punctuation said aloud and "all caps" |
| `eval/cleanup/system_prompt*.txt` | Each version of the cleanup prompt. `system_prompt_v4.txt` is the one the app ships, as `voice/src/main/assets/voice/cleanup_prompt.txt` (`VoiceTest` checks they are the same) |
| `eval/stt/librispeech.tsv` | Which public LibriSpeech clips the speech sets use |
| `eval/stt/assets/my_prompts.json` | The prompts a person reads aloud in the bench app to record their own voice |
| `eval/translation/cases.jsonl`, `hard.jsonl` | Everyday messages with references; hard ones (allergies, doses, times) for a reviewer to read |

## Rules for results

- **Report before and after.** A quality change gives the numbers from the same tool, the same test set, the same seed, and for benchmarks the same phone and build, both before and after the change. Put them in the commit message and in docs/TYPING_EVAL.md or docs/BENCHMARKS.md. Say plainly what was not measured.
- **Never tune on the test set and then report it as proof.** If you adjust a weight or a threshold, tune it on one part of the data and report another part. The project's own examples: the swipe weights were tuned on the owner's even-numbered practice words and checked on the odd ones; the decoder was tuned on the first 1,000 everyday sentences and the news set was kept out (docs/TYPING_EVAL.md). The dictionary's test sentences are removed from what it is built from (`make_test_sets.py`).
- **Small differences say little.** A changed example in the cleanup prompt alone moved a few outputs (docs/BENCHMARKS.md, 2026-12-25), so a difference of one or two cases between prompts is not a result.
- **Never commit recordings or downloaded data.** `eval-local/`, `dict-local/`, `models-local/` and `releases-local/` are ignored by Git. They hold voice recordings, recorded taps and swipes, downloaded corpora, model files and signed builds. Stage the folders you changed by name, not with `git add -A`.
- **Never print user text.** Test output and harness output contain numbers, not what was typed or said. The typing harness prints counts only; the dictation benchmark writes numbers only.

## Where to go next

- [10 Recipes](10-recipes.md): which of these tests and measurements each common change needs.
- [11 Troubleshooting](11-troubleshooting.md): when a test or the phone does something unexpected.
- [08 Privacy](08-privacy.md): the build checks and source-reading tests behind the privacy rules.
- [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md), [docs/BENCHMARKS.md](../docs/BENCHMARKS.md), [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md).
