# Futhok: guide for coding agents

You are working on Futhok, an Android keyboard with on-device dictation and translation. This page is what you need before your first change. People should read [CONTRIBUTING.md](CONTRIBUTING.md); everything there applies to you too.

In code the project is named FlowType (`dev.flowtype.*`, app ID `dev.flowtype.app`). It is the same project. Don't rename things.

## Hard rules

Breaking one of these fails the build or gets the change rejected. Do not work around a check; if a check blocks a legitimate change, stop and say so.

1. After setup, no feature may need the internet. Network code only in `:models`.
2. Never log, store or transmit typed text, transcripts or audio. Not in debug logs, not in test output, not in an error message.
3. No language model in the typing or suggestion path. The model only cleans up dictated text, and translates while the translator is open.
4. No Firebase, Google Play services, ML Kit, AICore, analytics or crash-reporting libraries.
5. Respect password fields and `IME_FLAG_NO_PERSONALIZED_LEARNING`.

Also never:

- commit model files, audio, recordings, downloaded data, signing keys, or anything under `models-local/`, `eval-local/`, `dict-local/`, `releases-local/`;
- run `keygen` or `sign` in `tools/models/models.py` or `tools/release/release.py`, or read a private key: those are the owner's;
- add `INTERNET`, or any new permission, without the owner deciding it;
- weaken, skip or delete a guardrail or a test to make a change pass.

## Find your way

| If the task is about | Look in | Read first |
| --- | --- | --- |
| Keys, layout, suggestions, autocorrect, swipe | `ime/src/main/java/dev/flowtype/ime`, `third_party/latinime/java/src` | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/TYPING_EVAL.md](docs/TYPING_EVAL.md) |
| The dictionary | `tools/dict/`, `ime/src/dictionary/res/raw/main_en.dict` | [docs/DICTIONARY.md](docs/DICTIONARY.md) |
| Dictation, cleanup, translation engines | `voice/src/main/kotlin/dev/flowtype/voice` | [docs/BENCHMARKS.md](docs/BENCHMARKS.md), [docs/VAD.md](docs/VAD.md) |
| The mic key, the translator bar | `ime/.../Dictation.java`, `TranslatorBar.java`, `voice-client/` | `docs/phases/phase-3.md`, `phase-4.md`, `phase-8.md` |
| Model list, downloads, self-test | `models/src/main/kotlin/dev/flowtype/models`, `tools/models/` | [docs/MODELS.md](docs/MODELS.md) |
| Settings and setup | `settings/src/main/kotlin/dev/flowtype/settings` | [docs/STYLE.md](docs/STYLE.md), [docs/ACCESSIBILITY.md](docs/ACCESSIBILITY.md) |
| Build checks and lint rules | `build-logic/`, `lint-checks/` | [docs/GUARDRAILS.md](docs/GUARDRAILS.md) |
| Why something is the way it is | | [docs/DECISIONS.md](docs/DECISIONS.md), `docs/phases/` |

[developers/](developers/README.md) has a guide to each of these areas: read the one for your task before you change it, and update it in the same commit when what it says changes.

`third_party/latinime` is about 2,700 files of upstream code. Search it; don't read it through. Futhok's changes there are marked with comments starting `FlowType:` or `Futhok:`.

## Commands

```bash
./gradlew check                                   # lint, all unit tests, the guardrails
./gradlew assembleFullDebug assembleFossDebug     # both flavors
./gradlew installFossDebug                        # onto a connected phone or emulator
python3 -m unittest discover -s tools/dict        # and: bench, typing-eval, models, vad, emoji, release
tools/typing-eval/typing-eval.sh                  # typing measurements (docs/TYPING_EVAL.md)
tools/bench/bench.py                              # model benchmarks on a phone (docs/BENCHMARKS.md)
tools/privacy/check-network.sh                    # which processes may use the internet, on a device
```

`local.properties` must set `sdk.dir`. `adb` is in the SDK's `platform-tools`. Add `--offline` to Gradle once dependencies are cached.

## How to work here

- **Check before you claim.** A change is done when `./gradlew check` passes and you have seen the behaviour, on an emulator or phone, not when the code compiles. Say what you verified and what you did not.
- **Measure quality changes.** Anything touching the dictionary, autocorrect, prediction, swipe, a model or a prompt reports before-and-after numbers from the project's own tools. Don't tune against the test text and then report the same text as proof.
- **Small commits, one thing each.** Stage the folders you changed by name. Don't use `git add -A`: the working folder often holds files that must not be committed.
- **Write logic where it can be tested.** A plain class in `dev.flowtype.ime` with unit tests, called from a marked one-line hook in LatinIME.
- **Tests that read source.** Several tests read source files to pin a promise: the privacy page against the code (`AboutPagesTest`), settings against the search (`SettingsSearchTest`, `SettingsCoverageTest`), components against their process. When one fails after your change, it is usually telling you about a page, a list or a doc you also need to update. Update it; don't loosen the test.
- **Both screens.** Check keyboard UI narrow and wide (`adb shell wm size 2184x1968; adb shell wm density 420`, then reset both), light and dark.
- **Record decisions.** A choice between real alternatives goes in `docs/DECISIONS.md` with its reason. A new component goes in `THIRD_PARTY.md` in the same commit.
- **Docs are plain.** Short sentences, concrete nouns, numbers with their device and date. Match the pages that are there.

## Devices

- An emulator is fine for typing, layout and settings. It has no voice models, so dictation and the real translator don't run there.
- If you install on someone's phone, install only a build that passed `./gradlew check`, don't change their settings or their active keyboard, and don't clear the app's data: it holds what the keyboard has learned.
- The debug build has practice and test screens (`app/src/debug`) that the release build lacks. `DictationCheckActivity` gives a text field to open the keyboard on.

## Known traps

- **Android grants permissions app-wide.** A new process must be listed in the `<processes>` element of `app/src/main/AndroidManifest.xml`, or the merged-manifest check fails.
- **`:ime` must not depend on `:voice` or `:models`.** The keyboard reaches them by class name or through `:voice-client`, so that it never loads a model runtime.
- **Fields that refuse suggestions** (passwords, some address bars) take a different path through LatinIME. Test a change to text handling in a normal field, a password field and a web address field.
- **Compose text fields** report edits differently from classic `EditText`. Try both when changing how text is committed or deleted.
- **The suggestion strip is also the voice bar and the translator bar.** A change to one mode can break the others.
- **Debug and release are signed with different keys,** so one can't be installed over the other.

## Claude Code

[CLAUDE.md](CLAUDE.md) is the instruction file Claude Code loads. It has the same rules in short form, the build commands, and the project's current phase.
