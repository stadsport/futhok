# Futhok for developers

Futhok is a keyboard for Android that types, swipes, takes dictation and translates entirely on the phone. Nothing you type or say is logged, stored off the device or sent anywhere. The only network use is downloading the voice models, when the user asks for them.

It is built on the Android Open Source Project's keyboard (LatinIME), with a new dictionary, autocorrect that adapts to where your fingers land, and on-device speech and language models run with LiteRT.

**Status:** in testing. It has been used every day on one phone, a Galaxy Z Fold7. English only for typing.

**Name:** Futhok was called FlowType until December 2026. The app ID (`dev.flowtype.app`), the package names and many comments still say FlowType. They are the same project.

## Where to start

| You want to | Read |
| --- | --- |
| Understand how it is put together | [docs/ARCHITECTURE.md](ARCHITECTURE.md) |
| Build it, change it, send a change | [CONTRIBUTING.md](../CONTRIBUTING.md) |
| Work on it as a coding agent | [AGENTS.md](../AGENTS.md) |
| Know why something is the way it is | [docs/DECISIONS.md](DECISIONS.md) |
| Report a problem as a user | [github.com/stadsport/futhok](https://github.com/stadsport/futhok) |

## Build it

You need JDK 17 or later, the Android SDK (platform 36) and NDK 28.2.13676358. Gradle fetches itself.

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

```bash
./gradlew assembleFossDebug
```

```bash
./gradlew installFossDebug
```

Then open Futhok on the phone and follow its setup. The debug build is a separate app (`dev.flowtype.app.foss`), so it sits beside any other keyboard.

Before you send a change, everything must pass:

```bash
./gradlew check
```

That runs lint, every unit test and the build checks that enforce the rules below.

## The rules that don't bend

These are checked by the build wherever a build can check them ([docs/GUARDRAILS.md](GUARDRAILS.md)). A change that breaks one is not merged, whatever else it does.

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
| `docs/` | Everything written down: architecture, decisions, how each part is built and measured |

## History

The source was published here in December 2026 as one commit. Dates, version tags in prose and short commit numbers such as `301de34` in the documents point to the private repository it was developed in until then.

## Documentation

**How it works**
- [ARCHITECTURE.md](ARCHITECTURE.md): processes, modules and how a key press, a dictation and a translation travel through them.
- [GUARDRAILS.md](GUARDRAILS.md): the build checks, what each catches and how to test them.
- [MODELS.md](MODELS.md): the signed model list, downloads, self-tests and fallbacks.
- [DICTIONARY.md](DICTIONARY.md): how the English dictionary is built from public data.
- [VAD.md](VAD.md), [EMOJI.md](EMOJI.md), [HAPTICS.md](HAPTICS.md): speech detection, the emoji data, key vibration.
- [STYLE.md](STYLE.md): the visual style. [ACCESSIBILITY.md](ACCESSIBILITY.md): what TalkBack says, and the rules for new UI.

**How quality is measured**
- [TYPING_EVAL.md](TYPING_EVAL.md): autocorrect, prediction and swipe measurements.
- [BENCHMARKS.md](BENCHMARKS.md): speech to text, cleanup and translation on a real phone.

**Why, and what next**
- [DECISIONS.md](DECISIONS.md): every decision with its reason and what would change it.
- [PLAN.md](PLAN.md): the original build plan. `docs/phases/`: what each phase did, with its measurements.
- [IDEAS.md](IDEAS.md): wanted, not planned yet.

**Shipping**
- [RELEASES.md](RELEASES.md): making a signed release. [TESTERS.md](TESTERS.md): the guide testers get.
- [PLAY.md](PLAY.md): Google Play's policies and how the app stands against them.
- [THIRD_PARTY.md](../THIRD_PARTY.md): every component, data set and model, with version and licence.

## Forking

Futhok is yours to fork under its licence. Four things are tied to this project and must change in a fork that you distribute:

- **The app ID and name,** in `app/build.gradle.kts` and the app's resources.
- **The model list's key.** The app accepts only a model list signed by the key in `models/src/main/assets/models/manifest-key.pem`. Make your own with `tools/models/models.py keygen` and sign your list ([docs/MODELS.md](MODELS.md)).
- **The release key.** `tools/release/certificate.sha256` names this project's key; `tools/release/release.py keygen` makes yours ([docs/RELEASES.md](RELEASES.md)).
- **Where reports and privacy questions go:** `report_issues_url`, `privacy_policy_url` and `privacy_contact` in `settings/src/main/res/values/strings.xml`.

Neither private key is in this repository, and neither ever should be.

## Licence

Futhok's own code is under the [Apache License 2.0](../LICENSE), the same as the AOSP keyboard it builds on. The data and models it uses have their own licences, all listed in [THIRD_PARTY.md](../THIRD_PARTY.md); note that the dictionary is built from Creative Commons data, and that the voice models are downloaded by the app and are not part of this repository.
