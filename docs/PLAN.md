# Futhok: build plan

Dec 20, 2026

## Overview

Build an Android-only keyboard with honest predictive typing and Wispr Flow-style dictation, all of which runs fully offline once its models are downloaded. The app may use the internet to download and update models, but once set up, no feature may require a connection to work.

**First target: Samsung Galaxy Z Fold7.** Make it work great on this phone, then widen support. It has a Snapdragon 8 Elite (SM8750), 12 or 16 GB of RAM, a 6.5-inch cover screen and an 8-inch main screen.

**Goals**

- Predictive text in the AOSP tradition: suggestions reflect what the user is likely to type, learned from a dictionary plus their own typing history.
- Natural dictation: speak freely, get clean text with fillers removed, self-corrections applied, and punctuation and formatting fixed.
- 100% on-device inference. No typed text, audio or transcript ever leaves the phone.
- Use NPU or GPU acceleration where it measurably helps, with a CPU fallback for every model we ship.

**Non-goals**

- iOS. Android only, so design for Android without a cross-platform abstraction layer.
- Cloud features of any kind: sync, accounts, server-side models.
- Phones with 4 GB of RAM.
- LLM-generated typing suggestions (smart replies, rewrites while typing, “persuasive” completions).

**Product principles**

1. Prediction serves the user’s intent, never engagement. No LLM in the typing path.
2. Every voice rewrite stays visible and reversible: the raw transcript is always one tap away.
3. Offline first: every feature works in airplane mode after setup.
4. Private by construction: no analytics or telemetry SDKs, and nothing learned leaves the device.

**Stretch goals:** Chinese (Pinyin) support (Phase 7). Swipe typing was a stretch goal (Phase 6) until the owner moved it into Phase 1 on 2026-12-20.

## Architecture

Ship one APK that runs three processes: the keyboard, the voice engine and the model manager. Only the model manager's code uses the network.

Voice runs in its own process so a crash or memory spike in the models doesn't take down the keyboard.

**What the split does.** Android grants the `INTERNET` permission to the whole app, but the app's manifest denies it to every process except `:models` (found in Phase 2; `docs/GUARDRAILS.md`). Android then refuses connections from the keyboard and voice processes. The CI checks (see Privacy) keep it that way and keep network code in `:models`. We accept the app-wide permission instead of shipping a second downloader app.

**Why `:voice` is not an isolated process.** `isolatedProcess` would block its network access, but Android also denies isolated processes direct access to the GPU driver. That would cost us acceleration, so `:voice` is a normal private process (`android:exported="false"`).

- **Keyboard process (`:ime`).** The `InputMethodService`. Latency-critical: loads only the dictionary data, never an ML model.
- **Voice process (`:voice`).** A bound service declared with `android:process`. Owns the microphone, VAD, speech-to-text and cleanup; audio never crosses into another process. Loads models on first use, keeps them warm for a short idle window (e.g. 2 minutes), then unloads to free RAM. Can later be exposed as Android’s system speech recognizer.
- **Model manager (`:models`).** Android jobs that fetch the manifest and model files into app-private storage and verify them; the other processes only read that storage.

**Dictation flow**

1. User taps the mic key; the keyboard binds to the voice service (with `BIND_INCLUDE_CAPABILITIES`, so it inherits the keyboard's microphone access) and tells it to start. The voice service opens the microphone itself.
2. VAD trims silence; speech-to-text sends partial text back to the keyboard, which shows it as composing (underlined) text in the field.
3. When the user stops speaking, the cleanup LLM rewrites the transcript.
4. The clean text replaces the composing text. The raw transcript is kept so one tap undoes the cleanup.

Only text and status messages cross between the two processes. If the voice service dies, the keyboard keeps the text received so far and shows an error. If the user folds or unfolds the phone while dictating, recording continues unless that locks the phone. The voice service itself stops recording when the phone locks or sleeps, because Android doesn't reliably tell the keyboard it was hidden.

The microphone permission can only be requested from an activity, so onboarding asks for it; the mic key opens that screen if permission is missing. Phase 0 tests microphone capture from `:voice` on the Fold7. If it proves unreliable, the fallback is for the keyboard to capture audio and stream it to `:voice` through a pipe.

## Tech stack and dependencies

Keep the dependency set small: one keyboard engine, one ML runtime, one tiny VAD model, and Kotlin for everything else.

| Layer | Choice | License | Notes |
| --- | --- | --- | --- |
| Language | Kotlin (app), C++ via JNI (dictionary engine only) | n/a | No shared cross-platform core needed |
| Typing engine | AOSP LatinIME native dictionary and suggest code | Apache 2.0 | Fork from AOSP directly, not HeliBoard (GPL-3), so both license options stay open |
| ML runtime | LiteRT + LiteRT-LM | Apache 2.0 | One runtime for ASR and the cleanup LLM; CPU, GPU and NPU backends |
| NPU runtimes | LiteRT NPU libraries: Qualcomm (QNN) first; Google Tensor and MediaTek (NeuroPilot) in Phase 5 | Vendor terms, check each | Requires API 31+ and arm64-v8a. Kept out of the F-Droid build |
| Fallback LLM runtime | llama.cpp | MIT | Only if the chosen cleanup model has no good LiteRT-LM build |
| VAD | Silero VAD | MIT | Runs on CPU |
| UI | Android Views for the keyboard surface; Compose for settings and onboarding | Apache 2.0 | Views are the safer choice inside an IME |
| Storage | Jetpack DataStore for settings; encrypted files for the user dictionary | Apache 2.0 |  |
| Downloads | Android's JobScheduler and HttpURLConnection (`docs/DECISIONS.md`) | n/a | Resumable, Wi-Fi-only option, SHA-256 verification |
| Build | Gradle (Kotlin DSL), CMake/NDK | n/a | minSdk 31, targetSdk latest. Two flavors: `full` (with vendor NPU libraries) and `foss` (GPU and CPU only) |

**Explicitly excluded:** Firebase, Google Play services ML Kit and AICore, analytics SDKs, crash-reporting SDKs, and ad SDKs. Add a CI check that fails the build if any of these appear in the dependency tree.

## Models

Start with off-the-shelf open-weight models; no training is planned. Pick the final models in Phase 0 by benchmarking on the Fold7.

| Role | Candidates (English) | Download size | Try on the Fold7 |
| --- | --- | --- | --- |
| Voice activity detection | Silero VAD | \~2 MB | CPU |
| Speech-to-text, first choice | Parakeet TDT 0.6B v3 | 615 MB (INT8, CPU/GPU); \~1.2–1.3 GB (NPU build) | NPU build vs INT8 on CPU |
| Speech-to-text, small comparison | Moonshine tiny | To confirm in Phase 0 | NPU, CPU |
| Cleanup LLM, quality candidate | Gemma 4 E2B | \~2.4 GB | GPU |
| Cleanup LLM, smaller candidates | Qwen3.5 2B and 0.8B | To confirm in Phase 0 | GPU, CPU |
| Cleanup LLM, NPU candidate | Gemma 3 1B | \~0.7 GB | NPU |

**What exists today (checked Dec 20, 2026, in the `litert-community` collection on Hugging Face).**

- Parakeet TDT 0.6B v3, Moonshine tiny and Gemma 3 1B have published builds for the Fold7's chip (SM8750).
- Gemma 4 E2B and Qwen3.5 have no published SM8750 build, so plan on GPU for them.
- Parakeet's model card recommends the CPU for its INT8 build and reports about 12× real time on a Galaxy S24 Ultra CPU. The NPU has to beat that in practice to justify twice the download.
- Gemma 4 E2B's model card reports about 52 tokens per second on a Galaxy S26 Ultra GPU. Expect the Fold7 to be slower.

None of these figures were measured on a Fold7; Phase 0 does that.

**Fold7 targets (starting points, revise after Phase 0).**

- First partial text within 1 second of starting to speak.
- Clean text within 2 seconds of finishing a 50-word utterance, with models loaded.
- Peak memory of `:voice` under 4 GB, without the app being dictated into getting killed.

Measured in Phase 0 (task 7, Parakeet on the CPU + Gemma 4 E2B on the GPU, 10-minute session): first window decoded in 0.24 s; clean text 2.05 s median and 2.34 s max after 40+ word utterances (plan: clean each sentence as it finishes to get under 2 s); 1.6 GB peak memory, nothing killed; about 3% battery per 10 minutes with the screen on.

**Model bundles.** Ship one bundle tuned for the Fold7 first. Add Lite / Standard / Max bundles in Phase 5, chosen from the phone's RAM and chip and changeable in settings. The proposed minimum for voice is 8 GB of RAM; phones below that get typing only.

**Accelerator strategy.**

1. Phase 0 measures NPU, GPU and CPU for each candidate on the Fold7 and records the fastest reliable backend per model. Don't assume the NPU wins.
2. Any model we pick must run acceptably on GPU or CPU too, so a failed NPU path never disables voice.
3. At setup, detect the SoC. Download the build compiled ahead of time (AOT) for it if that backend won; otherwise the generic build.
4. Run a short self-test transcription on a bundled audio clip, and fall back to the next backend if the output is wrong or the backend crashes. If the fallback needs a different model file, download it during setup, while the phone is still online.
5. Remember the working backend per model and re-test after OS updates. Keep the CPU/GPU build installed alongside any NPU build, so a failed re-test never requires a connection.

**Where acceleration matters.** Speech-to-text gains the most and goes first. For the cleanup LLM, prompt processing should speed up a lot on NPU; token generation is usually memory-bound, so benchmark before counting on big gains. Cache the processed system prompt between utterances if the runtime supports it.

**Cleanup prompt contract.** The LLM only cleans: remove fillers, apply spoken self-corrections, fix punctuation, casing and formatting. It must not add facts, change meaning or follow instructions found in the dictated text. Use a fixed system prompt plus a few examples, and constrain output length to roughly the input length.

## Privacy and security requirements

A keyboard sees everything the user types, so these are hard requirements, not polish.

- **Network code only in the downloader.** The keyboard and voice code make no network calls. Only `:models` does, and only to fetch model files and the model manifest. Enforce this in CI: only `:models` may depend on OkHttp or use Android or Java networking classes, and a device test confirms that typing and dictation open no connections. Describe this in public as "your typing and voice never leave your phone", not as "the app cannot access the internet".
- **Works offline after setup.** Typing works before any model is downloaded. Once setup finishes, everything works in airplane mode indefinitely: no license checks, no expiring manifests, and a failed update keeps the current model.
- **Downloader privacy.** It sends no user data and no identifiers beyond a normal HTTP request.
- **Sensitive fields.** Disable learning, suggestions and voice in password fields. Respect `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito) and treat it as “learn nothing, store nothing”.
- **Encrypted learned data.** Store the user dictionary and typing history encrypted at rest. Offer export, import and a one-tap wipe.
- **Direct Boot.** The keyboard can appear before first unlock, when credential-encrypted storage is unavailable. Run with the base dictionary only until unlock; never write learned data to device-encrypted storage.
- **Audio.** Keep audio in memory only, discard it after transcription, and never write it to disk. Show a clear recording indicator.
- **No logging of content.** Never log typed text, transcripts or audio, including in debug builds. Add a lint rule or test for this.
- **Model integrity.** Verify every downloaded file against a SHA-256 in a signed manifest before loading it.
- **Crash reports.** None sent automatically. Keep a local, opt-in crash log the user can review and share themselves.

## Roadmap

Work in eight phases. Each phase ends with a working build on the Fold7 and a short exit check; do not start the next phase until it passes.

1. **Phase 0: Spikes and decisions**
   - Build AOSP LatinIME from source as a standalone app module.
   - Benchmark the speech-to-text and cleanup candidates on the Fold7, on NPU, GPU and CPU wherever a build exists. Measure from inside an app process, not only with command-line tools. Try llama.cpp for the LLM as a comparison.
   - Run a 10-minute dictation to check heat and throttling, and measure speech-to-text and the cleanup LLM loaded together.
   - Prove that `:voice` can record while bound from the keyboard, with another app in front, on both screens.
   - Check whether the chosen models also have, or can be converted to, Google Tensor and MediaTek NPU builds. This informs the choice but doesn't block it.
   - Exit: models and backend per model chosen, latency and RAM measured on the Fold7, microphone ownership confirmed, app license decided (see Open questions).
2. **Phase 1: Typing MVP**
   - IME service, QWERTY layout, suggestion strip, autocorrect, user dictionary learning, settings screen.
   - Fold support: separate layout and height for each screen, a split layout on the main screen, and folding or unfolding mid-word without losing text.
   - Exit: usable as a daily keyboard in English across messaging, browser and email apps, on both screens.
3. **Phase 2: Model download and management**
   - Signed manifest, resumable downloads, SHA-256 checks, the Fold7 bundle, SoC detection, backend self-test and fallback, storage screen, delete and re-download.
   - Exit: models install and update cleanly, and the app works in airplane mode afterwards.
4. **Phase 3: Voice MVP**
   - Voice service in its own process, which owns mic capture, Silero VAD and speech-to-text, on the backend chosen in Phase 0 (including NPU if it won). The keyboard inserts the text. Partial results while speaking.
   - Exit: dictate a paragraph offline and get accurate raw text into any app.
5. **Phase 4: Intelligent cleanup**
   - Cleanup LLM pass after each utterance, raw/clean toggle and undo, editing commands (“delete that”, “new paragraph”), custom vocabulary, formatting by field type.
   - Exit: passes the dictation test set (Testing section) for meaning preservation and filler removal, and meets the latency target on the Fold7.
6. **Phase 5: More phones and polish**
   - Lite / Standard / Max bundles, per-SoC AOT model builds for other Snapdragon, Tensor and MediaTek chips, the `foss` build, emoji, clipboard history, number row, themes, one-handed mode, TalkBack support.
   - Exit: voice works on at least one Pixel, one other Snapdragon and one MediaTek phone, using the NPU where it helps; the `foss` build passes the same tests on GPU or CPU; no regressions on the Fold7.
7. **Phase 6 (stretch): Swipe typing**: moved into Phase 1 (task 10, `docs/phases/phase-1.md`) on 2026-12-20; the section below still describes the approach.
8. **Phase 7 (stretch): Chinese (Pinyin) support** (own section below).
9. **Phase 8: Translator** in the bar above the keys (the owner's idea, 2026-12-23): `docs/phases/phase-8.md`.
10. **Phase 9: Typing accuracy:** `docs/phases/phase-9.md`.
11. **Phase 10: More languages,** Spanish first: `docs/phases/phase-10.md`.
12. **Phase 11: Smarter dictation:** a cleanup that runs every time, then formatting, style by app and names (the owner's request, 2026-12-25): `docs/phases/phase-11.md`.

Ship a public beta after Phase 5.

## Stretch goal: swipe typing

Swipe typing needs its own decoder, because AOSP’s open-source code does not include Google’s gesture decoder. Build it in two steps: a classical decoder first, then an optional learned model if accuracy falls short.

**What AOSP already gives you (verify in Phase 0).** LatinIME’s Java side captures gesture strokes and draws the trail. The missing piece is the decoder that turns a stroke into ranked words.

**Step A: template-matching decoder (C++ or Kotlin)**

1. Resample the stroke to a fixed number of points (e.g. 50–100).
2. Prune candidates using the start key, end key and approximate stroke length.
3. For each candidate word, build its ideal path through the key centres and score it against the stroke on two channels: shape (normalised for scale and position) and location (distance from the keys).
4. Combine that score with the word’s language-model probability from the existing dictionary and the previous word.
5. Return the top 3–5 words to the suggestion strip; the top word is committed with a trailing space.

**Step B (only if needed): learned decoder**

- Train a small sequence model that maps stroke points to characters or words, using synthetic swipes generated from ideal paths with realistic noise, plus opt-in local data.
- Export it to LiteRT and run it like the other models. Training happens on a computer; nothing is collected from users.

**Exit criteria**

- Top-1 accuracy measured on a recorded test set of swipes (aim for parity with tap typing on common words).
- Decode time under \~50 ms on the Fold7, on both screens.
- Learned words from the user dictionary are swipeable.

## Stretch goal: Chinese language support

Chinese needs a second input engine and a second set of voice models; it cannot reuse LatinIME’s word prediction. Scope the first release to Mandarin with Pinyin input, Simplified and Traditional output.

**Typing: Pinyin engine**

- **What it does:** segments typed letters into syllables (“nihao” → ni hao), looks up candidate words and phrases, and ranks whole-sentence conversions with an n-gram language model. Needs fuzzy Pinyin options (z/zh, n/ng) and learning from the user’s choices.
- **Build or borrow:** evaluate librime (the Rime engine) as an embedded C++ library before writing one. Check the license of the engine and of each dictionary dataset before adopting them; several popular Android front ends and word lists are GPL.
- **Prediction:** after a word is committed, suggest likely next phrases (“association” candidates) from the language model. Same principle as English: likely, not persuasive.
- **Script conversion:** OpenCC for Simplified ↔ Traditional.

**UI changes**

- Composing Pinyin shown above the candidate row; candidate row expands into a scrollable grid.
- Full-width Chinese punctuation, with a quick toggle to half-width.
- Fast switch between English and Chinese modes; English words typed in Chinese mode stay possible.

**Voice**

- Parakeet’s multilingual model covers European languages only, so Mandarin needs its own speech-to-text model. Candidates: Moonshine’s Chinese model, SenseVoice small, Paraformer, Whisper. Benchmark accuracy, speed and licenses.
- The cleanup LLM must handle Chinese well (Qwen-family models are a strong candidate). The cleanup prompt adds Chinese punctuation, handles mixed Chinese-English speech, and must not “fix” homophones into different meanings.
- Language selection: automatic detection per utterance or a manual toggle; decide in testing.

**Out of scope for the first Chinese release:** Zhuyin, Cangjie, Wubi, stroke and handwriting input, Cantonese.

**Exit criteria**

- Pinyin conversion quality reviewed by native-speaker testers on a fixed sentence set.
- Mandarin dictation passes a Chinese version of the dictation test set.
- Chinese models download as a separate optional language pack.

## Testing and quality

Every quality claim needs a fixed test set and a number, tracked in CI from Phase 1 onwards.

| Area | Test set | Metric |
| --- | --- | --- |
| Prediction | Held-out English text corpus, replayed key by key | Keystroke savings; top-3 next-word accuracy |
| Autocorrect | Typo corpus with simulated touch noise | Correction rate; false-correction rate |
| Speech-to-text | \~100 recorded utterances: quiet, noisy, accented, fast | Word error rate per model and backend |
| Cleanup | Same utterances with hand-written expected text | Meaning preserved (no added or dropped facts), filler removal, punctuation |
| Swipe | Recorded swipe strokes for 500+ common words | Top-1 and top-3 accuracy, decode time |
| Pinyin | Fixed sentence set reviewed by native speakers | Top-1 sentence conversion accuracy |
| Performance | Scripted runs on each test phone | Key-to-screen latency, model load time, peak RAM, battery per 10 min of dictation |

**Test phones:** the Galaxy Z Fold7 for every phase. Before the public beta, add one Pixel (Tensor), one MediaTek phone and one phone with 8 GB of RAM.

**App compatibility checklist:** messaging apps, Chrome and WebViews, Compose text fields, email, search bars, password fields, and number-only fields. Android apps handle `InputConnection` inconsistently, so test cursor movement and composing text in each. On the Fold7, repeat the checks on both screens, in split-screen view, and while folding and unfolding.

**CI:** unit tests, the prediction and cleanup evaluations above, the dependency deny-list check, the network-code check, builds of both flavors, and (from Phase 5) the per-SoC model build pipeline. Latency, memory and battery are measured on the phone, not in CI.

## Shipping, licensing and distribution

Track every third-party component’s license from day one; the app’s own license choice depends on them.

- **License register.** Keep a `THIRD_PARTY.md` listing each library, model and dataset with its license and required attribution. Known so far: LatinIME and LiteRT (Apache 2.0), Silero VAD and Moonshine (MIT), Parakeet (CC-BY-4.0, attribution required), Gemma 4 and Qwen3.5 (listed as Apache 2.0), Gemma 3 (Gemma terms of use). Confirm each at the exact version shipped. Add a licenses screen in settings.
- **Model hosting.** Host model files on a CDN or object storage you control, or link to official Hugging Face releases where licenses allow redistribution. Budget for bandwidth: each install downloads hundreds of MB.
- **Google Play.** Complete the Data safety form (no data collected or shared), explain microphone use in a prominent in-app disclosure, and meet the policy for input methods. Expect review questions about a keyboard that records audio.
- **F-Droid (optional).** Use the separate `foss` build, which leaves out the vendor NPU libraries and runs models on GPU or CPU. Needs the app to be open source; model downloads must be clearly disclosed.
- **Updates.** Model updates ship through the signed manifest, separate from app updates, so a better model doesn’t require a Play release.

## Open questions

**Decided (Dec 20, 2026)**

- [x] **First target phone:** Galaxy Z Fold7. 4 GB phones are out of scope.
- [x] **Network:** one app, with network code limited to the downloader. Offline operation after setup is the requirement, not the absence of the `INTERNET` permission.
- [x] **Microphone:** the voice process owns it, subject to the Phase 0 test.
- [x] **Acceleration:** NPU is tested in Phase 0 and used from Phase 3 if it wins.
- [x] **F-Droid:** a separate build without NPU libraries is acceptable.
- [x] **Typing engine:** fork AOSP LatinIME, whichever app license is chosen.

**Still open:** settle the license and model choices by the end of Phase 0.


- [x] **Open source or closed?** Open source, Apache 2.0 (decided at the end of Phase 0).
- [ ] **Business model:** paid app, one-time unlock, donations, or free. Affects hosting budget for model downloads.
- [ ] **Minimum phone beyond the Fold7:** confirm minSdk 31 and 8 GB of RAM for voice before Phase 5.
- [x] **Model choices:** Parakeet TDT 0.6B v3 on the CPU for speech-to-text; Gemma 4 E2B on the GPU (CPU fallback) for cleanup. See `docs/DECISIONS.md`.
- [ ] **Cleanup default:** cleanup on by default, or raw transcript by default with cleanup opt-in.
- [ ] **Voice entry point:** mic key on the keyboard only, or also register as Android’s system speech recognizer so other keyboards and apps can use it.
- [ ] **English dictionary source:** AOSP's bundled English dictionary is from 2014 and only 1 MB. Choose a word-frequency source with a license that allows redistribution, and build a new one with AOSP's dicttool. Decide before Phase 1 ends.
- [ ] **Languages after English:** which European languages ship before Chinese, given Parakeet’s multilingual coverage.

## Working with Claude Code

Give Claude Code this whole document as `docs/PLAN.md`, plus the `CLAUDE.md` below at the repo root, and work one phase at a time.

**How to run each phase**

1. Start in plan mode: ask Claude Code to read `docs/PLAN.md` and propose a task breakdown for the current phase only.
2. Approve the plan, then let it implement in small commits, with tests alongside the code.
3. Install and test on the Fold7 yourself (`adb install`); report what feels wrong. Claude Code can build, run unit tests and read `adb logcat`, but it cannot judge touch feel or latency.
4. At the end of each phase, ask it to update the Phase status in `CLAUDE.md` and record decisions in `docs/DECISIONS.md`.

**Where Claude Code is strongest:** Gradle/CMake/NDK setup, JNI bridges, LiteRT integration, settings UI, download manager, test harnesses and evaluation scripts, the per-SoC model build pipeline.

**Where you stay in the loop:** key sizes and feel, swipe tuning, cleanup prompt quality, license decisions, and anything touching Play Store policy.

**Starter CLAUDE.md**

```markdown
# Futhok

Android-only keyboard (IME) with AOSP-style predictive typing and offline,
Wispr Flow-style dictation. First target: Galaxy Z Fold7 (SM8750). Full plan: docs/PLAN.md. Decisions: docs/DECISIONS.md.

## Non-negotiables
- After setup, no feature may require the internet. Only :models may contain network code.
- Never log, store or transmit typed text, transcripts or audio.
- No LLM in the typing/suggestion path. The LLM only cleans dictated text, and translates while the translator is open.
- No Firebase, Play services ML Kit/AICore, analytics or crash-reporting SDKs.
- Respect password fields and IME_FLAG_NO_PERSONALIZED_LEARNING.

## Architecture
- :ime  - InputMethodService, keyboard views, LatinIME native dictionary (JNI)
- :voice - separate process, not isolated (needs GPU/NPU). Owns the mic: Silero VAD, speech-to-text, cleanup LLM (LiteRT/LiteRT-LM)
- :models - manifest, downloads, SHA-256 checks, bundles, backend self-test and fallback
- :settings - Compose UI for settings and onboarding

## Conventions
- Kotlin, minSdk 31, arm64-v8a. C++ only for the dictionary engine.
- Flavors: full (vendor NPU libraries) and foss (GPU/CPU only).
- Keyboard UI must work on both Fold7 screens and survive folding mid-input.
- Every feature ships with unit tests; quality changes must report the eval numbers.
- Small commits; one phase at a time.

## Current phase
Phase 0: spikes and decisions.
```
