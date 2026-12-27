# Contributing to Futhok

Thank you for wanting to help. This page says how to build, test and change Futhok, and what a change needs before it can be merged. Read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) first: it is short, and it explains the three processes that most rules here follow from.

Problems and ideas from users go to [github.com/stadsport/futhok](https://github.com/stadsport/futhok/issues).

## Set up

You need:

- JDK 17 or later.
- The Android SDK with platform 36 and build-tools, and NDK 28.2.13676358 (the SDK manager installs it; the native dictionary engine needs it).
- Python 3 for the scripts in `tools/`. Nearly all use only the standard library; the speech-detector script also needs `numpy`.
- A phone or emulator with Android 12 or later, 64-bit ARM. Voice needs a real phone with enough memory; typing works on an emulator.

Tell Gradle where the SDK is, once:

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

Build and install the `foss` debug build:

```bash
./gradlew installFossDebug
```

Nothing else is needed to work on typing. The folders `models-local/`, `eval-local/`, `dict-local/` and `releases-local/` are ignored by Git: they hold downloaded models, recordings, dictionary source data and signed files, which are never committed.

## The rules

These five come first. The build enforces most of them ([docs/GUARDRAILS.md](docs/GUARDRAILS.md)); the rest are on you.

1. **Offline after setup.** No feature may need the internet. Network code lives only in `:models`, and only to fetch model files the user asked for.
2. **Nothing typed or said leaves or lingers.** Never log, store or transmit typed text, transcripts or audio. That includes debug logging: a lint rule fails the build on a log call that may print user text.
3. **No language model in typing.** The model cleans up dictation and translates in the translator. It never sees what is typed elsewhere and never ranks suggestions.
4. **No tracking libraries.** No Firebase, Google Play services, analytics or crash reporting, directly or through another library.
5. **Respect private fields.** No suggestions or learning in password fields or fields that set `IME_FLAG_NO_PERSONALIZED_LEARNING`.

If a change needs one of these bent, it needs a discussion first, not a clever workaround.

## Before you send a change

Run everything:

```bash
./gradlew check
```

```bash
for t in bench dict typing-eval models vad emoji release; do python3 -m unittest discover -s tools/$t; done
```

Then check your change against this list:

- **Tests.** Every feature ships with unit tests. Put logic where it can be tested without a device: a plain class in `dev.flowtype.ime`, called from a small hook in the keyboard.
- **Numbers, for anything that changes quality.** A change to the dictionary, autocorrect, prediction or swipe decoding reports the typing measurements before and after ([docs/TYPING_EVAL.md](docs/TYPING_EVAL.md)). A change to a model, a prompt or the voice pipeline reports the benchmark ([docs/BENCHMARKS.md](docs/BENCHMARKS.md)), with the phone and build. "It feels better" is not a result; say plainly when something was not measured.
- **Both screens.** Keyboard UI must work on a narrow and a wide screen, in light and dark, and survive the screen changing mid-input. The emulator can stand in for a foldable: `adb shell wm size 2184x1968` and `adb shell wm density 420`, then `wm size reset` and `wm density reset`.
- **TalkBack.** New UI follows [docs/ACCESSIBILITY.md](docs/ACCESSIBILITY.md): every control has a name, a role and an action.
- **Settings.** A new setting needs a default that the keyboard and the settings page share, and an entry in the settings search; tests fail until both are there. If it touches what Futhok keeps or reads, it also needs a plain sentence on the Data & Privacy page, with a line in `AboutPagesTest` that pins the sentence to the code.
- **Licences.** A new library, data set or model gets a row in [THIRD_PARTY.md](THIRD_PARTY.md) in the same commit, with the exact version and its licence confirmed at that version.
- **Decisions.** If you chose between real alternatives, add an entry to [docs/DECISIONS.md](docs/DECISIONS.md): what, why, and what would change it.

## How the code is laid out

- **Kotlin** for new code outside the keyboard. **Java** in `:ime`, to match LatinIME. **C++** only in the dictionary engine.
- Minimum Android 12 (API 31), target 36, `arm64-v8a` only.
- **Changing LatinIME.** `third_party/latinime` is vendored and edited in place. Mark every change with a comment starting `Futhok:` (older ones say `FlowType:`) that says what and why. Prefer a one-line hook into a class in `dev.flowtype.ime` over logic written into upstream files: it keeps the difference from upstream small and the logic testable.
- **Names.** Packages and the app ID say `flowtype`. Don't rename them piecemeal; user-visible text says Futhok.
- **Comments** say what the code can't: the reason, the constraint, the case that bit. Class comments point to the doc or decision behind them.
- **Strings.** User-visible text is plain and specific. It says what happens, not how the user should feel about it. Titles are in title case.

## Commits and pull requests

- Small commits that each do one thing and pass the checks.
- The message's first line says what changed for the user or the code, as a plain statement: "Dictionary: run-together words left out, so missed spaces are fixed". The body gives numbers where there are any.
- One topic per pull request. Say what you tested and on what, and what you did not test.
- Never commit model files, audio, recordings, downloaded data, signing keys or anything from the ignored folders.

## Working with coding agents

Agents are welcome, and much of Futhok was built with one. [AGENTS.md](AGENTS.md) is written for them. If an agent wrote your change, you are still the one answering for it: run the checks yourself, read the diff, and try it on a device.

## Making a release

Only the project's owner signs releases and model lists; the private keys are not in the repository. The steps are in [docs/RELEASES.md](docs/RELEASES.md) and [docs/MODELS.md](docs/MODELS.md), and a fork makes its own keys (see [developers/README.md](developers/README.md#forking)).

## Licence

By contributing you agree that your contribution is licensed under the [Apache License 2.0](LICENSE), as the rest of Futhok is.
