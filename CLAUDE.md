# Futhok

Android-only keyboard (IME) with AOSP-style predictive typing and offline,
Wispr Flow-style dictation. Called FlowType until 2026-12-23: the app ID, packages and code still use that name. First target: Galaxy Z Fold7 (SM8750). Full plan: docs/PLAN.md. Decisions: docs/DECISIONS.md.

## Non-negotiables
- After setup, no feature may require the internet. Only :models may contain network code.
- Never log, store or transmit typed text, transcripts or audio.
- No LLM in the typing/suggestion path. The LLM only cleans dictated text, and translates while the translator is open.
- No Firebase, Play services ML Kit/AICore, analytics or crash-reporting SDKs.
- Respect password fields and IME_FLAG_NO_PERSONALIZED_LEARNING.

## Architecture
In full: docs/ARCHITECTURE.md. For contributors: developers/ (a guide to each part, start at developers/README.md), CONTRIBUTING.md, AGENTS.md (keep them true when the code changes).
- :ime  - InputMethodService, keyboard views, LatinIME native dictionary (JNI)
- :voice - separate process, not isolated (needs GPU/NPU). Owns the mic: Silero VAD, speech-to-text, cleanup LLM (LiteRT/LiteRT-LM)
- :models - manifest, downloads, SHA-256 checks, bundles, backend self-test and fallback
- :settings - Compose UI for settings and onboarding

## Conventions
- Kotlin, minSdk 31, arm64-v8a. C++ only for the dictionary engine.
- Flavors: full (vendor NPU libraries) and foss (GPU/CPU only).
- Keyboard UI must work on both Fold7 screens and survive folding mid-input.
- Visual style is Material Flow (docs/STYLE.md), shared with No BS Teleprompter.
- Every feature ships with unit tests; quality changes must report the eval numbers.
- Small commits; one phase at a time.

## Current phase
Phase 0 (spikes and decisions) is done: docs/phases/phase-0.md, including what carries over.
Phase 1: typing MVP. Task breakdown and status: docs/phases/phase-1.md. Start each task only when the user says so.
The daily-driver trial (task 9) started 2026-12-21; development continues alongside it, and the owner types on the installed build every day, so install only builds that pass `./gradlew check`.
Phase 2 (model download and management) is done: docs/phases/phase-2.md.
Phase 3 (voice MVP, raw dictation) is done: docs/phases/phase-3.md. The mic key is on by default.
Phase 4 (intelligent cleanup of dictated text) is done: docs/phases/phase-4.md, including what carries over.
The tilted split keyboard is done (docs/IDEAS.md).
Phase 8 (translator) is in progress: docs/phases/phase-8.md.
Phase 9 (typing accuracy) is in progress alongside it: docs/phases/phase-9.md.
Phase 10 (more languages, Spanish first) is in progress, tasks 1 and 2: docs/phases/phase-10.md.
Phase 5 (more phones and polish) is paused for it: docs/phases/phase-5.md. The owner is looking for more phones for its second half.
Phase 11 (smarter dictation) is in progress, task 1, the fixes it led to, and the first part of task 7 (lists, punctuation said aloud, "all caps"): docs/phases/phase-11.md.

## Build
- Build both: `./gradlew assembleFullDebug assembleFossDebug`
- Lint: `./gradlew lint`
- All checks, lint and tests, including the non-negotiables' build checks: `./gradlew check` (docs/GUARDRAILS.md)
- Install on the phone: `./gradlew installFullDebug`
- Benchmarks: `tools/bench/bench.py` (see docs/BENCHMARKS.md); scoring tests: `python3 -m unittest discover -s tools/bench`
- Dictionary: `tools/dict/` (see docs/DICTIONARY.md); tests: `python3 -m unittest discover -s tools/dict`
- Speech detector weights: `tools/vad/vad.py` (see docs/VAD.md); tests: `python3 -m unittest discover -s tools/vad`
- Emoji list: `tools/emoji/emoji.py` (see docs/EMOJI.md); tests: `python3 -m unittest discover -s tools/emoji`
- Model list: `tools/models/models.py` (see docs/MODELS.md; only the owner runs `keygen` and `sign`); tests: `python3 -m unittest discover -s tools/models`
- Releases for testers: `tools/release/release.py` (see docs/RELEASES.md; only the owner runs `keygen` and `sign`); tests: `python3 -m unittest discover -s tools/release`
- Google Play: what closed testing needs and how the app stands against Play's policies: docs/PLAY.md
- Network check on a phone: `tools/privacy/check-network.sh` (see docs/GUARDRAILS.md)
- Typing quality: `tools/typing-eval/typing-eval.sh` (see docs/TYPING_EVAL.md); tests: `./gradlew :typing-eval:test`, `python3 -m unittest discover -s tools/typing-eval`
- TalkBack: what is said, rules for new UI, how to test: docs/ACCESSIBILITY.md
- `local.properties` must set `sdk.dir`; adb is in the SDK's `platform-tools`.
