# Futhok for developers

This folder explains how Futhok works and how to change it, for people and for AI coding agents. Start here, then read the guides in order, or jump to the one for the part you are changing.

Futhok is a keyboard for Android that types, swipes, takes dictation and translates entirely on the phone. Nothing you type or say is logged, stored off the device or sent anywhere. The only network use is downloading the voice models, when the user asks for them.

It is built on the Android Open Source Project's keyboard (LatinIME), with a new dictionary, autocorrect that adapts to where your fingers land, and on-device speech and language models run with LiteRT.

**Status:** in testing. It has been used every day on one phone, a Galaxy Z Fold7.

**Name:** Futhok was called FlowType until December 2026. The app ID (`dev.flowtype.app`), the package names and many comments still say FlowType. They are the same project. Don't rename them.

## The guides

Read 01 and 02 first. After that, each guide stands on its own.

| | Guide | What it covers |
| --- | --- | --- |
| 01 | [Concepts](01-concepts.md) | How an Android keyboard works, Futhok's three processes and its modules, and a glossary of the words used everywhere |
| 02 | [Setup](02-setup.md) | Build, install and test it, the debug screens, and a guided first change |
| 03 | [Typing](03-typing.md) | From a key press to a committed word: suggestions, autocorrect, learning, swipe, the dictionary |
| 04 | [Keyboard UI](04-keyboard-ui.md) | The bar above the keys, the layout editor, split and tilt, themes, emoji, clipboard, haptics, TalkBack |
| 05 | [Voice](05-voice.md) | Dictation and translation end to end: the mic key, the voice process, speech to text, cleanup |
| 06 | [Models](06-models.md) | The signed model list, downloads, verification, the self-test and fallbacks |
| 07 | [Settings](07-settings.md) | The settings app, first-time setup, search, and how the keyboard reads the same values |
| 08 | [Privacy](08-privacy.md) | The five rules, and exactly how the build, Android and the tests enforce each one |
| 09 | [Testing](09-testing.md) | Unit tests, tests that read source, emulators and phones, typing measurements, model benchmarks |
| 10 | [Recipes](10-recipes.md) | Step by step: add a setting, a bar button, a language, a model; change autocorrect or the prompt; release |
| 11 | [Troubleshooting](11-troubleshooting.md) | Known traps, how to debug, and answers to the questions newcomers ask |
| 12 | [Maintenance](12-maintenance.md) | Keeping it alive: dependencies, Android versions, upstream LatinIME, keys, the dictionary, docs |

## Quick start

You need JDK 17 or later, the Android SDK (platform 36) and NDK 28.2.13676358. Gradle fetches itself. [02 Setup](02-setup.md) has the details.

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

```bash
./gradlew installFossDebug
```

Then open Futhok on the phone and follow its setup. The `foss` build has its own app ID (`dev.flowtype.app.foss`), so it installs beside the `full` build and any other keyboard.

Before you send a change, everything must pass:

```bash
./gradlew check
```

That runs lint, every unit test and the build checks that enforce the rules below.

## The rules that don't bend

These are checked by the build wherever a build can check them ([08 Privacy](08-privacy.md)). A change that breaks one is not merged, whatever else it does.

1. After setup, no feature may need the internet. Only the `:models` module may contain network code.
2. Typed text, transcripts and audio are never logged, stored or transmitted.
3. No language model in the typing or suggestion path. The model only cleans up dictated text, and translates while the translator is open.
4. No Firebase, Google Play services, analytics or crash-reporting libraries.
5. Password fields, and fields that ask keyboards not to learn, are respected.

## What is where

| Folder | What it holds |
| --- | --- |
| `app/` | The application: manifest, flavors, version, and debug-only practice screens |
| `ime/` | The keyboard: Futhok's own classes (`dev.flowtype.ime`), layouts, resources, the shipped dictionary and the native build |
| `third_party/latinime/` | AOSP LatinIME, vendored and changed in place. `:ime` compiles it |
| `voice/` | The voice process: microphone, speech detection, speech to text, cleanup and translation |
| `voice-client/` | The keyboard's side of the connection to the voice process |
| `models/` | Model list, downloads, verification, self-tests. The only module with network code |
| `settings/` | Settings and first-time setup, in Jetpack Compose |
| `build-logic/`, `lint-checks/` | The build checks and lint rules behind the rules above |
| `bench/` | A separate app that measures speech and cleanup models on a phone |
| `tools/` | Scripts: dictionary, typing measurements, benchmarks, model list, releases, emoji, privacy check |
| `eval/` | Test sets and prompts for dictation cleanup, speech to text and translation |
| `docs/` | The detailed reference: architecture, decisions, measurements, and what each phase did |
| `developers/` | These guides |

## The reference in docs/

The guides explain; these pages hold the detail, the numbers and the reasons. The guides link to them where they matter.

**How it works**
- [ARCHITECTURE.md](../docs/ARCHITECTURE.md): processes, modules and how a key press, a dictation and a translation travel through them, on one page.
- [GUARDRAILS.md](../docs/GUARDRAILS.md): the build checks, what each catches and how to test them.
- [MODELS.md](../docs/MODELS.md): the signed model list, downloads, self-tests and fallbacks.
- [DICTIONARY.md](../docs/DICTIONARY.md): how the English dictionary is built from public data.
- [VAD.md](../docs/VAD.md), [EMOJI.md](../docs/EMOJI.md), [HAPTICS.md](../docs/HAPTICS.md): speech detection, the emoji data, key vibration.
- [STYLE.md](../docs/STYLE.md): the visual style. [ACCESSIBILITY.md](../docs/ACCESSIBILITY.md): what TalkBack says, and the rules for new UI.

**How quality is measured**
- [TYPING_EVAL.md](../docs/TYPING_EVAL.md): autocorrect, prediction and swipe measurements.
- [BENCHMARKS.md](../docs/BENCHMARKS.md): speech to text, cleanup and translation on a real phone.

**Why, and what next**
- [DECISIONS.md](../docs/DECISIONS.md): every decision with its reason and what would change it.
- [PLAN.md](../docs/PLAN.md): the original build plan. [docs/phases/](../docs/phases/): what each phase did, with its measurements.
- [IDEAS.md](../docs/IDEAS.md): wanted, not planned yet.

**Shipping**
- [RELEASES.md](../docs/RELEASES.md): making a signed release. [TESTERS.md](../docs/TESTERS.md): the guide testers get.
- [PLAY.md](../docs/PLAY.md): Google Play's policies and how the app stands against them.
- [THIRD_PARTY.md](../THIRD_PARTY.md): every component, data set and model, with version and licence.

**Working on it**
- [CONTRIBUTING.md](../CONTRIBUTING.md): what a change needs before it can be merged.
- [AGENTS.md](../AGENTS.md): the short version for coding agents. [CLAUDE.md](../CLAUDE.md): the file Claude Code loads, with the current phase.

## For AI coding agents

Read [AGENTS.md](../AGENTS.md) first: it has the hard rules and the commands on one page. Then read the guide for the area of your task. The guides name real classes and files, so search for those names rather than reading `third_party/latinime` through. When a guide and the code disagree, the code is right: fix the guide in the same change.

## Keeping these guides true

These guides are only useful while they match the code. A change that alters what a guide says updates that guide in the same commit, as it would update a test. [12 Maintenance](12-maintenance.md) says which pages to check for which kind of change.

## History

The source was published in December 2026 as one commit. Dates, version tags in prose and short commit numbers such as `301de34` in the documents point to the private repository it was developed in until then.

## Forking

Futhok is yours to fork under its licence. Four things are tied to this project and must change in a fork that you distribute:

- **The app ID and name,** in `app/build.gradle.kts` and the app's resources.
- **The model list's key.** The app accepts only a model list signed by the key in `models/src/main/assets/models/manifest-key.pem`. Make your own with `tools/models/models.py keygen` and sign your list ([06 Models](06-models.md)).
- **The release key.** `tools/release/certificate.sha256` names this project's key; `tools/release/release.py keygen` makes yours ([docs/RELEASES.md](../docs/RELEASES.md)).
- **Where reports and privacy questions go:** `report_issues_url`, `privacy_policy_url` and `privacy_contact` in `settings/src/main/res/values/strings.xml`.

Neither private key is in this repository, and neither ever should be.

## Licence

Futhok's own code is under the [Apache License 2.0](../LICENSE), the same as the AOSP keyboard it builds on. The data and models it uses have their own licences, all listed in [THIRD_PARTY.md](../THIRD_PARTY.md). The dictionary is built from Creative Commons data, and the voice models are downloaded by the app and are not part of this repository.
