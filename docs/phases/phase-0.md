# Phase 0: spikes and decisions

**Status: done (2026-12-20).** Four small Fold7 checks carry over to Phase 1 (listed at the end). Scope and exit criteria come from `docs/PLAN.md`.

Spike code is for learning and lives under `spikes/`. Nothing there ships without being rewritten or reviewed.

## Tasks

### 1. Toolchain and empty app
- Install a JDK supported by the chosen Android Gradle Plugin. This machine only has JDK 27; check whether that works before adding another.
- Gradle wrapper, version catalog, one app module, `full` and `foss` flavors.
- **Done when:** both flavors build from the command line and one installs on the Fold7.
- **Result (2026-12-20):** done. Both flavors build on JDK 27, and both install and launch on the Fold7 (12 GB model, Android 17).

### 2. Microphone test (highest risk to the architecture)
- Minimal keyboard with one mic key, bound to a service in `:voice` that opens the microphone.
- Try it with other apps in front, on both screens, while folding, after idle, and after the service is killed.
- Show only the audio level; never save audio.
- **Done when:** capture works in every case, or the pipe fallback is chosen and shown to work.
- **Code:** `spikes/mic`. Install with `./gradlew :spikes:mic:installDebug`; read results with `adb logcat -s FlowMicTest` (numbers only).

Emulator results (Pixel 9 Pro Fold image, Android 16, 2026-12-20). The emulator had no audio input, so these show access and lifecycle, not sound quality.

| Case | Result |
| --- | --- |
| Record from `:voice` with another app in front | Works; Android reports the microphone as not silenced |
| Request to first audio | 140–240 ms |
| Fold and unfold while recording | The keyboard is rebuilt for the new screen and capture can continue |
| Folding locks the phone | Recording continued behind the lock screen. Fixed: `:voice` checks lock and sleep state every 250 ms |
| Power button | Stops |
| `:voice` killed while recording | Keyboard survives, reports it, and reconnects in about 1 s |
| Go to the home screen | Android silences the microphone; the keyboard stops after a 2 s grace period |
| Permission revoked | Clear message, no crash |

Fold7 checks still to do:
- [x] Buttons clear the gesture area on both screens (needed a fix, see `docs/DECISIONS.md`)
- [x] Sound level follows the voice: peaks of -25 dB, no silent stretches, 133-226 ms from tap to first audio
- [x] Fold and unfold while recording: one 15-second recording ran main, cover, main with no gap over 104 ms (reads arrive every 100 ms)
- [x] `:voice` killed while recording: the keyboard survived and reconnected in 1.1 s
- [x] Record with another app in front and the test app closed: five recordings, none silenced. Android logged the access as foreground (`fg`), not top, so the keyboard's own access was enough. Sound levels for this round were lost when the log rolled over
- [x] Record again after killing `:voice`: the process restarted in 1.0 s and two more recordings worked
- [ ] Record after the keyboard has been idle for 10 minutes. Both processes were still alive after 10 minutes, but no recording was made

### 3. LatinIME builds standalone
- Import AOSP LatinIME at a pinned commit and build it outside the AOSP tree. List the hidden APIs and platform dependencies that need replacing.
- Confirm the native dictionary loads and returns suggestions.
- Check what gesture capture and trail code exists, for Phase 6.
- **Done when:** it runs as a keyboard on the Fold7 and returns English suggestions.
- **Code:** `third_party/latinime` (upstream copy, see its README) and `spikes/latinime` (build). Install with `./gradlew :spikes:latinime:installDebug`.

Results (2026-12-20):

| Question | Answer |
| --- | --- |
| Builds outside AOSP? | Yes, with Gradle and CMake. Native code needs no changes, with 14 distinct warnings of two kinds from the newer compiler: deprecated implicit copy constructors and variable-length arrays (`-Werror` is off) |
| Upstream changes needed | Three, each its own commit: the `res-auto` XML namespace in 425 resource files, a two-line fix to look up resources under the app ID, and room for the navigation bar |
| Hidden APIs | None blocked at runtime on Android 16 (emulator). Upstream reaches newer and hidden APIs through reflection in `compat/`; most of those are public now |
| Dependencies | AndroidX core, annotation and viewpager, plus jsr305 annotations at compile time |
| Permissions | The test build drops upstream's network, contacts, accounts, storage and sync permissions, dictionary downloads and the spell checker |
| Suggestions | Work on the emulator: "helo" suggests hell, help, he'll; "ar" suggests are, at, area |
| Bundled English dictionary | Loads, but is from **October 2014** and 1 MB. Needs replacing (see Open questions in `docs/PLAN.md`) |
| Gesture typing | Java side has stroke capture and trail drawing; the native decoder is an empty stub, as expected |
| Size | 22 MB debug APK, mostly unminified code |

Fold7 checks:
- [x] Installs (not enabled)
- [x] Enabled and typing works; suggestions appear (for example "though" suggests thought, through, thoughts)
- [x] Autocorrect works
- [ ] Next-word predictions after finishing a word
- [x] Unfolding mid-word keeps the word being typed
- [ ] Folding mid-word
- [x] Bottom row clear of the navigation bar on the main screen. The bar first drew over the bottom row because upstream predates edge-to-edge keyboards; fixed in a third_party commit and confirmed on the phone
- [ ] Bottom row clear of the gesture area on the cover screen

### 4. Benchmark app and test set
- In-app runner reporting load time, latency, peak RAM and backend actually used. Results contain numbers only, not transcripts.
- Public-domain or openly licensed clips for repeatable tests, plus about 20 of your own recordings kept in the Git-ignored `eval-local/`.
- About 30 raw transcripts with hand-written clean versions for the cleanup test.
- **Done when:** one command runs a benchmark on the Fold7 and saves a results table.
- **Result (2026-12-20):** done. `tools/bench/bench.py run ...` installs, runs and scores in one command; see `docs/BENCHMARKS.md`. Checked on the Fold7 with the placeholder `null` and `echo` engines.
- [ ] Record the 20 prompts in the FlowType Bench app (needed before task 5's results mean much)

### 5. Speech-to-text benchmark
- Parakeet TDT 0.6B v3: NPU build, and INT8 on CPU and GPU. Moonshine tiny for comparison.
- Measure word error rate, time to first partial text, and time from end of speech to final text.
- **Done when:** one model and backend is chosen, with a working GPU or CPU fallback.
- **Result (2026-12-20):** done on the public clips; the choice is provisional until your own recordings are scored. Moonshine was replaced by Phonon-2.5 English, a newer English model built on Parakeet with an SM8750-compatible CPU/GPU build. 40 LibriSpeech clips (15 clean, 15 harder speakers, 10 with noise), Galaxy Z Fold7, LiteRT 2.5.0, 4 CPU threads, thermal status 1 or lower at the start of each run. Tables are in `bench/results/`.

  | Model, backend | WER all / clean / other / noisy | Time per clip, median | Real time factor | Peak memory | Load |
  | --- | --- | --- | --- | --- | --- |
  | **Phonon-2.5 English, CPU, windows 5/10/15 s** | 3.4% / 2.4% / 6.0% / 0.7% | 197 ms | 0.029 (35× real time) | 1.6 GB | 0.7 s |
  | Phonon-2.5 English, CPU, one 15 s window | 3.4% / 2.4% / 6.0% / 0.7% | 476 ms | 0.081 | 1.7 GB | 1.6 s |
  | Phonon-2.5 English, GPU, windows 5/10/15 s | 3.4% / 2.4% / 6.0% / 0.7% | 248 ms | 0.044 | 2.2 GB | 27–33 s |
  | Parakeet TDT 0.6B v3, CPU | 3.1% / 1.2% / 6.0% / 1.3% | 844 ms | 0.125 | 1.2 GB | 0.4 s |
  | Parakeet TDT 0.6B v3, GPU | 3.5% / 1.6% / 6.0% / 2.6% | 869 ms | 0.145 | 0.9 GB | 8.3 s |
  | Parakeet TDT 0.6B v3, NPU (SM8750 build) | 100%: encoder returns NaN | 3,742 ms | 0.65 | 1.4 GB | 0.9 s |

  Streaming proxies: Parakeet decodes 5 s windows, so the first partial text comes after one window (423 ms median) and the final text one window after speech ends (410 / 592 ms median / 90th percentile). Phonon decodes the whole utterance, so its final text takes the whole clip's time (197 / 308 ms for these 4–15 s clips).

  Findings:
  - The differences in word error rate between the two models are 2–3 words out of about 700 and are not meaningful on this set.
  - Parakeet's 5 s windows needed three fixes before its accuracy matched NVIDIA's published numbers: padding short windows with silence before the front end (clean WER 6.0% → 1.2%), retrying windows that decode to nothing (5 of 40 clips), and removing words repeated at window seams. Phonon needs none of this up to 30 s.
  - The GPU is no faster than the CPU for either model, and Phonon's GPU load took 27 s even with LiteRT's program cache on (the cache did not help; not investigated).
  - NPU: with Qualcomm runtime 2.53 the precompiled model (built with 2.44) loads fully on the NPU but returns NaN; with runtime 2.44 LiteRT 2.5's NPU dispatch does not start. Even running, it was 5× slower than the CPU, because every decoder step goes to the NPU.
  - Phonon's model card reports 6 GB peak memory with all seven window lengths on the CPU; loading only the needed lengths keeps it at 1.6 GB.
  - The app was briefly off the screen during several runs (up to 32 s, shown in the tables), which may have slowed those timings.
- **Your recordings (2026-12-20):** 20 dictation-style clips (12 quiet, 4 fast, 4 noisy), CPU.

  | Model | WER | Real word errors (by hand) | End of speech to final text, median | Peak memory |
  | --- | --- | --- | --- | --- |
  | **Parakeet TDT 0.6B v3** | 5.0% | 1: "Pittell" for Patel | 266 ms | 1.1 GB |
  | Phonon-2.5 English | 5.8% | 4: "no eight" for "no wait", "season" for "see you soon", "packet", "came is" | 101 ms | 1.6 GB |

  The rest of the WER is written form, not mistakes: "Dr.", "12th", "$123.50", "example.com", "Fold 7", "42", "7B". Both models kept "um" and "uh" as spoken. Phonon's "no eight" matters most: it hides the self-correction the cleanup model has to act on.
- **Choice: Parakeet TDT 0.6B v3 on the CPU, Phonon-2.5 English on the CPU as fallback.** It made fewer real errors on your voice, uses less memory and covers 25 languages; both are fast enough. Only 20 clips, so re-check with more recordings in Phase 2.

### 6. Cleanup benchmark
- Gemma 4 E2B and Qwen3.5 (2B, 0.8B) on GPU and CPU; Gemma 3 1B on NPU and GPU or CPU; one llama.cpp comparison.
- Check for changed meaning, added or dropped facts, and obeying instructions found in the dictated text, as well as speed.
- **Done when:** one model and backend is chosen, with a working fallback.
- **Results (2026-12-20, Fold7, LiteRT-LM 0.21.0, greedy, thinking off, 30 cases):** "Pass" means every fact kept and nothing forbidden (fillers, corrected words, obeyed instructions); digits and number words count as the same.

  | Model, backend | Prompt | Pass | Exact | Char. error | Per case, median / p90 | First token | Peak memory | Load (cached) |
  | --- | --- | --- | --- | --- | --- | --- | --- | --- |
  | No cleanup (`echo`) | | 15 | 1 | 39.8% | | | | |
  | **Gemma 4 E2B, GPU** | v2 | **29** | 16 | 9.3% | **630 / 903 ms** | 292 ms | 0.8 GB | 3.4 s |
  | Gemma 4 E2B, CPU | v2 | 29 | 19 | 8.7% | 2,018 / 2,210 ms | 1,634 ms | 1.4 GB | 0.4 s |
  | Qwen3.5 2B, GPU | v2 | 23 | 13 | 9.8% | 1,845 / 2,103 ms | 1,214 ms | 1.6 GB | 12.9 s |
  | Qwen3.5 0.8B, GPU | v2 | 15 | 3 | 60.3% | 922 / 1,037 ms | 757 ms | 0.8 GB | 1.9 s |
  | Gemma 4 E2B, GPU | v1 | 23 | 13 | 50.0% | 666 / 1,233 ms | 276 ms | 0.8 GB | 11.6 s (cold) |
  | Gemma 4 E2B, CPU | v1 | 23 | 12 | 52.5% | 1,367 / 1,696 ms | 978 ms | 2.2 GB | 2.1 s |
  | Qwen3.5 2B, GPU | v1 | 21 | 12 | 44.3% | 1,330 / 1,549 ms | 741 ms | 1.5 GB | 23.2 s (cold) |
  | Qwen3.5 0.8B, CPU | v1 | 15 | 2 | 116.1% | 1,544 / 2,052 ms | 1,277 ms | 1.3 GB | 1.3 s |
  | Qwen3.5 0.8B, GPU | v1 | 14 | 3 | 103.1% | 860 / 1,122 ms | 666 ms | 0.7 GB | 4.5 s |

  Findings:
  - With the first prompt (`system_prompt.txt`, text sent as is) every model obeyed dictated instructions: Gemma 4 wrote a poem about cats and translated a sentence into French. The second prompt (`system_prompt_v2.txt`) wraps the text in `<dictation>` tags, says it is never addressed to the model and gives four worked examples not taken from the test set; with it Gemma 4 passed all three instruction cases on both backends, and its character error rate fell from about 50% to 9%.
  - Gemma 4's one remaining failure on both backends is "send it to Mark sorry I mean Mike", which it left as written. Qwen3.5 2B misses most self-corrections; Qwen3.5 0.8B often leaves fillers in and runs on.
  - GPU and CPU give the same pass count for Gemma 4 and differ in 3 of 30 outputs. The GPU is 3× faster and uses half the memory; its first load builds GPU programs (11.6 s), later loads use the cache (3.4 s).
  - Not run: Gemma 3 1B on the NPU (its files need a Gemma license sign-in; skipped by choice) and the llama.cpp comparison (LiteRT-LM already meets the speed target, so it would not change the choice).
  - 30 cases is a small set, with only 3 instruction cases. The app should also refuse a cleanup whose output drifts far from the transcript (see `docs/DECISIONS.md`).
- **Choice: Gemma 4 E2B on the GPU with prompt v2; Gemma 4 E2B on the CPU as fallback** (same file, same quality, 2 s instead of 0.6 s). Approved by you after reviewing the outputs (2026-12-20).

### 7. Combined run
- Speech-to-text and cleanup loaded together for a 10-minute dictation. Record RAM, temperature, slowdown, battery and whether other apps get killed.
- **Done when:** the plan's Fold7 targets are met or revised with measured numbers.
- **Results (2026-12-20, Fold7 off the charger, wireless debugging, screen on, a fan blowing on the phone):** Parakeet on the CPU and Gemma 4 E2B on the GPU (prompt v2) loaded together in one process; 42 utterances paced as if spoken (librispeech-clean clips and your recordings, half of them joined into 50+ word utterances), 1.5 s pause after each, 10.2 minutes in all. Report: `bench/results/20261220-165416-dictation-parakeet-cpu-wrapdictation.md`.

  | Plan target | Measured | Met |
  | --- | --- | --- |
  | First partial text within 1 s of starting to speak | First window decoded in 237 ms median, 388 ms max | Yes, for the compute part; see below |
  | Clean text within 2 s of finishing a 50-word utterance, models loaded | 40+ word utterances: 2,047 ms median, 2,344 ms max (12 of 21 over 2 s); all utterances: 1,554 ms median | Narrowly missed |
  | Peak memory of `:voice` under 4 GB, app not killed | 1.56 GB RSS + 72 MB graphics; free memory stayed above 3.0 GB; Android killed no processes | Yes |

  Also measured: loading both models 3.6 s (Parakeet 0.3 s, Gemma 4 3.3 s with its GPU cache) plus a 2.0 s first call; latency did not grow over the session (1,698 ms median in the first fifth, 1,467 ms in the last); thermal status stayed 0 and the battery reached 30.0 °C (the fan helped, so real use will run warmer); 132 mAh for the session, about 3% of the Fold7's 4,400 mAh per 10 minutes, including the screen.

  Findings:
  - For 50-word utterances almost all of the wait is Gemma writing about 63 tokens (1,815 ms median; first token at 298 ms). Parakeet's last window adds about 200 ms. Ways to get under 2 s, for Phase 2: clean each sentence as soon as it is finished, while the speaker goes on, so only the last sentence is left at the end; show the cleaned text as it streams; try LiteRT-LM's speculative decoding, which Google reports gives Gemma 4 E2B about 1.7× faster decoding on the GPU.
  - "First partial" here is the time to decode the first 5 s window. In the app the first window can start before 5 s of audio exist (short windows are padded), which still has to be shown in Phase 2.
  - The harness transcribes each utterance whole after it ends, so its work ran into the next utterance 22 times; a streaming engine spreads that work over the speech. This does not change the latency numbers above, which count only Parakeet's last window.
- **Targets:** the first-partial and memory targets stand as met. The 2 s clean-text target stays, with sentence-by-sentence cleanup in Phase 2 as the way to reach it; measured today: 2.05 s median, 2.34 s max.

### 8. Close the phase
- Check Google Tensor and MediaTek NPU options for the chosen models.
- Record model, backend, microphone and license decisions in `docs/DECISIONS.md`, and update `THIRD_PARTY.md`.
- **Results (2026-12-20):**
  - NPU builds on other phones: Parakeet has them for Tensor G5/G6, most recent MediaTek Dimensity chips and Snapdragon from SM8450; Gemma 4 E2B only for Tensor G5/G6 (plus an uncompiled NPU file). Neither chosen model needs an NPU, so this does not block anything; see `docs/DECISIONS.md`.
  - Decisions recorded: speech-to-text (Parakeet TDT 0.6B v3, CPU; Phonon fallback), cleanup (Gemma 4 E2B, GPU; CPU fallback), microphone (`:voice` owns it, stops on lock), runtime (LiteRT and LiteRT-LM, not MediaPipe), license (Apache 2.0, `LICENSE` added).
  - `THIRD_PARTY.md` lists every library and model used so far.

## Exit check
- Models and backend per model chosen: yes (tasks 5 and 6).
- Latency and RAM measured on the Fold7: yes (tasks 5–7).
- Microphone ownership confirmed: yes (task 2).
- App license decided: yes, Apache 2.0.

## Carried over to Phase 1
- Record with the mic after the keyboard has been idle for 10 minutes (task 2).
- Next-word predictions after finishing a word (task 3).
- Folding mid-word keeps the word (task 3).
- Bottom row clear of the gesture area on the cover screen (task 3).
- Show that the first partial text arrives within 1 s in real streaming, and get clean text under 2 s for 50-word utterances (task 7 findings; Phase 2).

## Order
Task 1 comes first. Tasks 2, 3 and 4 are then independent; do 2 first because it can change the architecture. Tasks 5 and 6 need 4, and 7 needs both.

## Needed from you
- The Fold7 connected by USB with USB debugging on (tasks 1–7).
- About 20 short recordings in your normal speaking style (task 4).
- Approval before model downloads, several GB in total (tasks 5 and 6).
- A judgment on cleanup quality (task 6).
- Open source or closed (task 8): Apache 2.0.
