# 10 Recipes

Step-by-step instructions for the changes people make most often. Each recipe lists the files to touch, the tests and checks to run, and the docs to update. Read [09 Testing](09-testing.md) first: most recipes end in its checks. The guides for each area ([03 Typing](03-typing.md) to [07 Settings](07-settings.md)) explain how the parts work; these recipes assume that.

Every recipe ends the same way, so it is said once here:

1. Run everything:

```bash
./gradlew check
```

```bash
for t in bench dict typing-eval models vad emoji release; do python3 -m unittest discover -s tools/$t; done
```

2. See the change work on an emulator or phone: a normal field, a password field and a web address field for anything that handles text; narrow and wide, light and dark for anything visible.
3. Commit small, one thing per commit, staging folders by name. Put measured numbers in the commit message when there are any.

## Add a setting

A setting is a value in the keyboard's preferences file. The keyboard reads it and the settings app shows it. Both must use the same key and the same default.

1. **Choose where the key lives.**
   - For a setting of one of Futhok's own classes, put the key and its default in that class in `dev.flowtype.ime`, as `TranslatorBar.PREF` (`"flow_translator"`) and `ClipboardWatcher.PREF` do. The settings page and the keyboard then both read the constant, so they can't disagree.
   - For a setting that LatinIME's own code reads, add a `PREF_FLOW_*` constant in [Settings.java](../third_party/latinime/java/src/com/android/inputmethod/latin/settings/Settings.java) and read it in `SettingsValues.java`, both marked with a `Futhok:` comment. `PREF_FLOW_DELETE_TICKS` is an example: `SettingsValues` reads it with `prefs.getBoolean(Settings.PREF_FLOW_DELETE_TICKS, true)`.
2. **Read it in the keyboard** through `FlowPrefs.get(context)`, never `PreferenceManager` directly. Before the first unlock after a restart, `FlowPrefs` returns every setting at its default and discards writes ([FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java)). LatinIME's `Settings` listens to the preferences file and reloads `SettingsValues` whenever it changes, so a value read there follows the settings app at once. A class that reads its key directly gets the new value the next time it reads it; check that this is soon enough, for example when the keyboard next opens.
3. **Show it on a page** in `settings/src/main/kotlin/dev/flowtype/settings/pages/`, with `rememberBooleanPref(KEY, DEFAULT)` (or the String, Int and Float versions in [Prefs.kt](../settings/src/main/kotlin/dev/flowtype/settings/Prefs.kt)) and a building block such as `SwitchRow` or `SwitchCard`. Its title and description go in `settings/src/main/res/values/strings.xml`. User-visible titles are in title case.
4. **Make it findable.** Add an entry to `SettingsSearch.all` in [SettingsSearch.kt](../settings/src/main/kotlin/dev/flowtype/settings/SettingsSearch.kt): the title string and a `find_*` string of other words for it, in `settings/src/main/res/values/search.xml`.
5. **If it changes what Futhok keeps or reads,** add a plain sentence to the Data & Privacy page (`PrivacyPage.kt` and its strings) and a check in `AboutPagesTest` that pins the sentence to the code. Say in the pull request what `PRIVACY.md`, the published policy, should now say: the owner changes and dates it.
6. **Test it:** a unit test of the class that uses the setting, with `FakePrefs`. Then run the settings tests:

```bash
./gradlew :settings:testDebugUnitTest
```

`SettingsSearchTest` fails until the setting is in the search, and only on the page its search result opens. `SettingsCoverageTest` fails if a literal default on a page differs from the keyboard's.

7. **Docs:** TalkBack names for any new control ([docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md)); the phase notes if it is part of a phase; [docs/DECISIONS.md](../docs/DECISIONS.md) if the default was a real choice.

## Add a button to the bar above the keys

The bar above the keys (LatinIME's suggestion strip, `SuggestionStripView`) holds two kinds of button.

- **Keys in the bar's places:** the layout button, Globe, and the clipboard, translator and mic keys. Which exist is decided by `BarKeys.of` from `KeyWidths.EXTRAS`, and the layout editor lets the user move them between the bar and the keys. Adding one of these touches `KeyWidths`, `BarKeys`, the layout editor and their tests (`KeyWidthsTest`, `KeyBarTest`); [04 Keyboard UI](04-keyboard-ui.md) explains them.
- **A button offered in the middle of the strip,** in place of suggestions: the paste button and the autocorrect button. This recipe is for that kind. It follows the commit that added the autocorrect button ("Autocorrect can be turned on in fields whose app asks for none", `7d6ffd9`).

1. **The logic in a plain class** in `dev.flowtype.ime`: when the button belongs, and what a tap changes. For the autocorrect button that is [FieldCorrection.java](../ime/src/main/java/dev/flowtype/ime/FieldCorrection.java): `isOffered`, `isOn` and `set`, keyed by app and kind of field, never for passwords or email-only fields or Futhok's own. Test it with plain `EditorInfo` values and `FakePrefs` (`FieldCorrectionTest`).
2. **The listener method** in `SuggestionStripView.Listener`, as a `default` method with a `Futhok:` comment, for example `public default void toggleFieldCorrection() {}`.
3. **The view:** a method in [SuggestionStripView.java](../third_party/latinime/java/src/com/android/inputmethod/latin/suggestions/SuggestionStripView.java) that builds the button, such as `offerCorrection(on, small)`. Use `stripButton(icon, colour)` for the outlined style and `stripButtonPlace()` for its margins, so it matches the paste button. Give it a name with `setContentDescription`, a role with `ScreenReader.actAs(button, Button.class)` and the double-tap action's name with `ScreenReader.nameActions`. A tap plays the key feedback (`AudioAndHapticFeedbackManager...performHapticAndAudioFeedback`) and calls the listener.
4. **The keyboard** ([LatinIME.java](../third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java)): implement the listener method; decide when to show the button in `setSuggestedWords`, where the strip is filled; and make sure the strip is shown at all in that field (`shouldShowSuggestionsStripUnlessPassword` lists the reasons, and the commit added `offersCorrection` to it). Hide it while the translator or the emoji search is open. Announce a change of state with `ScreenReader.say`.
5. **Resources:** an icon in `ime/src/main/res/drawable/` (`flow_ic_*.xml`) and strings in `ime/src/main/res/values/flowtype_strings.xml`, with a comment saying where they appear.
6. **If the button changes how text is handled,** the change goes through LatinIME's normal settings: the autocorrect button reloads settings so that `InputAttributes` sees the user's choice (`FieldCorrection.isOn` is passed to its constructor).
7. **Try it** in the field it is for and in the fields it must not appear in: a password field, a normal text field, a web address field. Narrow and wide, light and dark, with TalkBack.
8. **Docs** (all four changed in that commit): [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md) if it adds a class; [docs/STYLE.md](../docs/STYLE.md) for how it looks; [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md) for what TalkBack says; [docs/DECISIONS.md](../docs/DECISIONS.md) for why it exists and its limits.

## Change autocorrect or the dictionary safely

Autocorrect is where a small change does the most harm unnoticed: a correction that fires on a correctly typed word annoys people more than a typo left alone. So every change here is measured.

1. **Measure first.** Run the typing measurements on the current code, on both test sets, with a fixed seed, and keep the output:

```bash
tools/typing-eval/typing-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 ime/src/dictionary/res/raw/main_en.dict
```

```bash
tools/typing-eval/typing-eval.sh dict-local/eval-text/news2023.txt 1500 1 ime/src/dictionary/res/raw/main_en.dict
```

If the change could affect swiping, also run `tools/typing-eval/swipe-eval.sh` with the same arguments, and the `split` or `split-dup` layout (`-Dtypingeval.layout=...`). The test sets and how to make them are in [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md), "Test text".

2. **Make the change where it can be measured.**
   - New logic goes in a plain class in `ime/src/main/java/dev/flowtype/ime/`, called from a marked hook in LatinIME (`InputLogic.java` or `Suggest.java`), like `TapFit`, `RealWords`, `SpaceSlips` and `AccentTwins`.
   - The harness compiles a fixed list of those classes: add yours to the `include(...)` list in [tools/typing-eval/build.gradle.kts](../tools/typing-eval/build.gradle.kts) and call it from `LatinSuggester` where the keyboard calls it. Without that, the measurement doesn't see your change.
   - `LatinSuggester` copies the conditions of LatinIME's `Suggest` that apply. A change to `Suggest` must be made there too.
   - A change to the native engine (`third_party/latinime/native/jni`) is measured directly, since the harness builds the same C++ for the computer (`tools/dicttool/build-host-jni.sh`).
3. **For a dictionary change,** edit the rules in `tools/dict/` (`wordlist.py`, `build_dicts.py`, `chat_words.txt`), rebuild it as in [docs/DICTIONARY.md](../docs/DICTIONARY.md), "Rebuilding", and measure the new file against the shipped one in one run (the harness takes several dictionaries). Ship it by copying it over `ime/src/dictionary/res/raw/main_en.dict` and recording its SHA-256 in docs/DICTIONARY.md, "Shipping". After a new dictionary, rebuild `voice/src/main/assets/voice/common_words.txt` with `tools/dict/common_words.py`.
4. **Tune on one part, report on another.** If you adjust a threshold, tune it on part of the data and report the rest, or tune on the everyday set and report the news set too. The harness has `-Dtypingeval.*` switches to measure without each of Futhok's additions (`tapfit`, `realwords`, `spaceslips`) and to try another threshold.
5. **Measure after,** with the same commands and seed. Watch `false_corrections` and `miscorrected` as closely as `fixed`. Check the real recordings too where you have them (`swipe-replay.sh`, `tap_replay.py`; docs/TYPING_EVAL.md).
6. **Tests:** unit tests for the new class in `ime/src/test/`, and the harness tests:

```bash
./gradlew :typing-eval:test
```

```bash
python3 -m unittest discover -s tools/dict
```

7. **Docs:** a dated section with the before-and-after table in docs/TYPING_EVAL.md; docs/DICTIONARY.md for a dictionary change; docs/ARCHITECTURE.md if the steps of a key press change; the phase notes (Phase 9 is typing accuracy).

## Change the cleanup prompt and measure it

The cleanup model gets a system prompt with worked examples, and the dictated text wrapped in `<dictation>` tags. A changed word in the prompt can move several outputs, so a prompt change is always scored on the phone.

1. **Edit the scored copy.** The prompts live in `eval/cleanup/` as numbered versions; the app ships `system_prompt_v4.txt` as `voice/src/main/assets/voice/cleanup_prompt.txt`. Change both together, or make a new version and copy it into the asset. `VoiceTest.theAppShipsThePromptThatWasScored` fails if the asset and `system_prompt_v4.txt` differ; if you make a v5, change the test to name it.
2. **Score the old prompt and the new one** on the same phone, same build, same cases, the GPU, with the options the app uses:

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation --option pieces=on --cases cases drafts long reported spoken
```

Always pass `--prompt`: its default is the first prompt (`system_prompt.txt`), not the shipped one. `pieces=on` cuts the text as the app does while someone talks. The model files come from `tools/bench/bench.py fetch-models`; [docs/BENCHMARKS.md](../docs/BENCHMARKS.md) has the setup.

3. **Read the failures,** not only the count. The report names each case that failed and which rule of the drift guard refused it. A difference of one or two cases between prompts says little (docs/BENCHMARKS.md, "Another phone number in the prompt's example").
4. **Add cases for what you are fixing** to `eval/cleanup/drafts.jsonl`, not `cases.jsonl`: new cases wait there until the owner has reviewed them. `DriftGuardTest` checks that the guard accepts every expected answer in `cases.jsonl`.
5. **Examples in a prompt** never use a real person's details: use example.com addresses and numbers that can't be anyone's.
6. **Commit** the prompt, the asset, the `bench/results/*.md` tables and a dated section in docs/BENCHMARKS.md with the runs' names.

The translator's prompt is in `Translator.kt` and copied in `tools/bench/bench.py` (`translation_prompt`); `tools/bench/test_metrics.py` fails if they differ. Score it with the `translate` and `translate-hard` suites.

## Add a typing language

Spanish is the first language after English and is not finished: Phase 10's tasks 1 and 2 are in progress, the trial Spanish dictionary is not in the app, and there is no Languages page yet ([docs/phases/phase-10.md](../docs/phases/phase-10.md)). What it has needed so far is the checklist for the next language:

1. **Layouts for every screen.** LatinIME's base has layouts for many languages for a keyboard in one piece. Futhok's split and tilted rows for wide screens are its own: Spanish needed `rows_spanish.xml` in `ime/src/flowlayout/res/xml-sw600dp/`, `xml-sw600dp-land/` and `xml-land/`, and `keyboard_layout_set_spanish.xml`. `SplitLayoutTest` checks the halves stay within 0-40% and 60-100% of the width.
2. **The dictionary build.** Add the language to `LANGUAGES` in [tools/dict/wordlist.py](../tools/dict/wordlist.py): its one-letter words and its keyboard rows (for judging slips). Add a hand-written chat-word list (`tools/dict/chat_words_es.txt` for Spanish). Then `python3 tools/dict/build_dicts.py --language es` (docs/DICTIONARY.md, "Other languages"). Check that English comes out line for line the same.
3. **Rules that assume English.** The table in docs/phases/phase-10.md, "What assumes English", lists every part that does: missing apostrophes, spoken edits and commands, custom vocabulary, emoji words, cleanup. Each must be off in the new language, or made to work and measured. Things the user teaches the keyboard are kept by language where they should be (`KeptWords`, learned words).
4. **Language-specific behaviour** gets its own class and measurement, as Spanish's accents did (`AccentTwins`: "esta" or "está" by the word before).
5. **Measure it.** The harness needs the language's layouts in `Layout.java` (`cover-es`, `split-es`) and `-Dtypingeval.locale=es` to let accented letters in (docs/TYPING_EVAL.md). Report the new language's numbers on both screens, and the English numbers before and after: they must not move.
6. **Speech** is measured separately on the phone (docs/BENCHMARKS.md, "Spanish speech").
7. **Licences:** each source of the dictionary gets a row in [THIRD_PARTY.md](../THIRD_PARTY.md), and if the dictionary ships, on the licences screen.

Which languages the app offers, and how a user switches, are still open (Phase 10, tasks 3 and 4, and its "Decisions for the owner").

## Add or replace a voice model

Models are downloaded, never bundled, and the app accepts only a model list signed with the owner's key. A contributor can prepare and measure a model change; only the owner can sign the list. [06 Models](06-models.md) explains the parts.

1. **Measure it first** with the bench app, against the current model, on the phone ([docs/BENCHMARKS.md](../docs/BENCHMARKS.md)). Pin its files in [tools/bench/models.json](../tools/bench/models.json) (repository, revision, size, hash) so `bench.py fetch-models` can fetch them.
2. **An engine, if it needs a new one.** Speech engines implement `SpeechEngine`, cleanup engines `CleanupEngine`, in `voice/src/main/kotlin/dev/flowtype/voice/`. Register its name in `VoiceEngines.speech` or `VoiceEngines.cleanup` in [Engines.kt](../voice/src/main/kotlin/dev/flowtype/voice/Engines.kt); that name is the model list's `engine`. The bench app reaches speech engines through the same function; a new cleanup engine also needs a line in `bench/src/main/kotlin/dev/flowtype/bench/Engines.kt`. Unit tests with fake inputs go in `voice/src/test/`.
3. **The self-test.** Every model must pass `SelfTestCases.passes` (in `voice/src/main/kotlin/dev/flowtype/voice/SelfTestService.kt`): speech models transcribe the shipped clip, cleanup models clean a fixed sentence, each with at most a quarter of the words different. A model for a new role needs a branch there.
4. **The catalog.** Add the files, the model (name, role, engine, backends in the order to try, files, licence, attribution) and its place in a bundle to [tools/models/catalog.json](../tools/models/catalog.json), and raise `version`. Build the list and check its sizes and hashes against the servers:

```bash
tools/models/models.py build
```

```bash
tools/models/models.py links
```

5. **The owner signs** with `tools/models/models.py sign`, then `verify`. Until then `:models`' tests fail, because the shipped signature no longer matches: that is expected and is the owner's step. Never run `keygen` or `sign` yourself.
6. **Licences:** a row in THIRD_PARTY.md, and an entry in `settings/src/main/kotlin/dev/flowtype/settings/pages/Licences.kt` whose notice starts with the list's attribution. `AboutPagesTest` checks both, and that every file comes from `huggingface.co`, the host the privacy page names. A model from another host means changing the privacy text too.
7. **Try it offline first** with the test server and the `.modelstest` build (docs/MODELS.md, "Trying it without the internet"), then on the phone: download, self-test, fallback.
8. **Docs:** docs/MODELS.md, docs/BENCHMARKS.md with the numbers, docs/DECISIONS.md for the choice.

## Change upstream LatinIME code

`third_party/latinime` is AOSP's keyboard, copied in and changed in place ([third_party/latinime/README.md](../third_party/latinime/README.md)). Keep the difference from upstream small and visible.

1. **Put the logic in `dev.flowtype.ime`,** in a plain class with unit tests. In the upstream file, add only a call to it.
2. **Mark every change** with a comment starting `Futhok:` that says what and why. Older ones say `FlowType:`; both are searched for. A file changed for the first time also says so; resource files carry `<!-- Futhok: changed from the AOSP original (2026). -->` near the top.
3. **Removing upstream code:** note it in third_party/latinime/README.md, "Local changes".
4. **Never log typed text.** The `LogsTypedText` lint rule fails the build on a log call that may print it. Where upstream logged a word, log its length or nothing, marked `FlowType: never log typed text`.
5. **Mind the other paths.** Fields that refuse suggestions take another path through LatinIME, and the bar is also the voice bar and the translator bar. Test in a normal field, a password field and a web address field, in a classic `EditText` and a Compose text field.
6. **Tests that pin hooks.** Some tests read upstream files to check that a hook is still there or that an upstream path is gone (`FoldMidWordTest`, `PrivacyStorageTest`, `DictationTest`). If you move a hook, move the check with it.
7. **If it touches suggestions or autocorrect,** follow "Change autocorrect or the dictionary safely" above.
8. **Lint:** a new lint error in upstream code fails `./gradlew check` (warnings don't). Fix it; the baseline (`ime/lint-baseline.xml`) is only refreshed after an upstream update ([12 Maintenance](12-maintenance.md)).

To find Futhok's changes:

```bash
grep -rnE 'Futhok:|FlowType:' third_party/latinime
```

## Update the emoji data

Unicode publishes new emoji about once a year, in September. The list ships with the app; it is never downloaded. The steps are in [docs/EMOJI.md](../docs/EMOJI.md), "Updating to a new Unicode version":

1. Download `emoji-test.txt` for the new version and CLDR's English `en.xml` into a new, empty folder outside the repository.
2. Build the list:

```bash
python3 -I tools/emoji/emoji.py FOLDER/emoji-test.txt FOLDER/en.xml ime/src/main/assets/emoji/emoji.txt
```

3. Read the diff of `emoji.txt`. Don't edit it by hand. Words for the suggestions are in the hand-written `keywords.txt` and `not-suggested.txt` next to it.
4. Run the emoji tests and `./gradlew check` (`EmojiSetTest` and `EmojiSearchTest` read the list):

```bash
python3 -m unittest discover -s tools/emoji
```

5. Update the version in THIRD_PARTY.md and add a row with the source files' SHA-256 to the table in docs/EMOJI.md.

A new emoji appears on a phone only once the phone's font can draw it; the keyboard hides the rest.

## Add a third-party library

1. **Check it first:** its licence at the exact version, and everything it brings with it. Futhok refuses Firebase, Google Play services, ML Kit, AICore, and analytics and crash-reporting libraries, directly or through another library.
2. **Add the version** to [gradle/libs.versions.toml](../gradle/libs.versions.toml) and the dependency to the module that needs it. Keep it out of `:ime` unless the keyboard itself needs it: the keyboard must not load a model runtime, and must not depend on `:voice` or `:models`.
3. **Build.** Three guardrails run on every build ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)):
   - `checkDependencyDenyList` fails if the library, or anything it brings, is on the deny list (`build-logic/.../DenyList.kt`);
   - `checkMergedManifest<Variant>` fails if it asks for `INTERNET`. After reviewing it, remove its request in `app/src/main/AndroidManifest.xml` with `tools:node="remove"` and `tools:selector`;
   - `checkNoNetworkCode` scans Futhok's sources for network APIs it knows (LiteRT's download helpers among them), so calling those outside `:models` fails. It does not look inside the library, so read what the library does on its own.
4. **Licences in the same commit:** a row in [THIRD_PARTY.md](../THIRD_PARTY.md) with the exact version and confirmed licence, and an entry in `Licences.kt` if it ships in the app. `AboutPagesTest.everyLicenceHasItsText` fails if an entry has no licence text.
5. **Docs:** docs/DECISIONS.md if you chose it over others.

Never weaken the deny list or the manifest check to let a library in. If one blocks a change you think is right, stop and ask the owner.

## Make a release

Only the owner signs releases. The steps are in [docs/RELEASES.md](../docs/RELEASES.md); in short:

1. Raise `versionCode` (and `versionName` as fits) in `app/build.gradle.kts`, and commit.
2. `tools/release/release.py build` refuses uncommitted changes, runs `./gradlew check` and builds the unsigned `full` release APK. `tools/release/release.py bundle` does the same for Google Play's App Bundle.
3. Try it on the emulator, signed with a throwaway key.
4. The owner signs (`sign`, `sign-bundle`). The script refuses a debug build, a version code that isn't higher than the last, and any key but the one recorded in `tools/release/certificate.sha256` (or `upload-certificate.sha256` for the bundle).
5. Add the version to the "Released" table in docs/RELEASES.md, and a "New in" section to [docs/TESTERS.md](../docs/TESTERS.md), the guide testers get.

## Update the documentation when code changes

Docs that are wrong are worse than none. Change them in the same commit as the code. Which ones to touch:

| You changed | Update |
| --- | --- |
| A module, process, class with a job of its own, or how a key press, dictation or translation travels | [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md) and the guide for that area in `developers/` |
| A build check or lint rule | [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [08 Privacy](08-privacy.md) |
| What is kept, read or sent | The Data & Privacy page, [PRIVACY.md](../PRIVACY.md), `AboutPagesTest` |
| Anything visible | [docs/STYLE.md](../docs/STYLE.md), [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md) |
| A choice between real alternatives | [docs/DECISIONS.md](../docs/DECISIONS.md), with what would change it |
| A library, data set or model | [THIRD_PARTY.md](../THIRD_PARTY.md), and the licences screen if it ships |
| Typing quality | [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md) |
| A model, the prompt, the voice pipeline | [docs/BENCHMARKS.md](../docs/BENCHMARKS.md), [docs/MODELS.md](../docs/MODELS.md) |
| The dictionary, emoji data, speech detector weights | [docs/DICTIONARY.md](../docs/DICTIONARY.md), [docs/EMOJI.md](../docs/EMOJI.md), [docs/VAD.md](../docs/VAD.md) |
| A phase task's status | `docs/phases/phase-N.md`, and "Current phase" in [CLAUDE.md](../CLAUDE.md) when a phase starts or ends |
| Build commands, setup, rules for contributors | [CONTRIBUTING.md](../CONTRIBUTING.md), [AGENTS.md](../AGENTS.md), [developers/README.md](README.md), CLAUDE.md, [02 Setup](02-setup.md) |
| Something a tester will notice | [docs/TESTERS.md](../docs/TESTERS.md) at the next release |
| An idea not yet planned | [docs/IDEAS.md](../docs/IDEAS.md) |

Several tests read docs and will tell you when one is out of step (`KeyboardStyleTest` reads docs/STYLE.md, `AboutPagesTest` reads THIRD_PARTY.md). The rest is on you. Write as the existing pages do: short sentences, concrete nouns, numbers with their device and date.

## Where to go next

- [11 Troubleshooting](11-troubleshooting.md): when a recipe goes wrong.
- [12 Maintenance](12-maintenance.md): updating dependencies, keys, the dictionary and the model list over time.
- [09 Testing](09-testing.md): the tests and measurements these recipes rely on.
- [docs/DECISIONS.md](../docs/DECISIONS.md), [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [CONTRIBUTING.md](../CONTRIBUTING.md).
