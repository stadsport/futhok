# Benchmarks

How Futhok measures speech-to-text and dictation cleanup on a real phone. Every quality or speed claim should come from a run of this harness.

## One-time setup

```bash
tools/bench/bench.py fetch
```

Downloads 30 LibriSpeech test clips (CC BY 4.0) into `eval-local/audio/`, checks them against pinned SHA-256 sums, and makes 10 noisy copies with seeded pink noise at 10 dB SNR. `eval-local/` is ignored by Git.

To add your own voice: open **Futhok Bench** on the phone, record the 20 prompts, then run `tools/bench/bench.py pull-recordings`. That moves them to `eval-local/recordings/` and deletes them from the phone. They are never committed.

## Running

Connect the phone over adb, unlock it and keep the screen on.

```bash
tools/bench/bench.py run stt --engine <id> --model <file> --backend cpu|gpu|npu
tools/bench/bench.py run cleanup --engine <id> --model <file> --backend cpu|gpu|npu
```

Each run installs the bench app, copies the model and audio to the app's private storage (skipped when unchanged), force-stops the app so memory peaks belong to this run, starts it, waits, and pulls the results. Raw outputs go to `eval-local/runs/`; a numbers-only table goes to `bench/results/<run>.md`. `--sets` picks speech sets, `--limit N` runs only the first N items, and `score <run dir>` rescores a finished run.

The engines are the ones the app ships, in `voice/`; `bench/src/main/kotlin/dev/flowtype/bench/Engines.kt` connects them to the options here. Built in: `null` (speech, outputs nothing, for checking the harness) and `echo` (cleanup, returns the input: the score of doing no cleanup).

### Dictation session (speech-to-text and cleanup together)

```bash
tools/bench/bench.py run dictation --engine parakeet --backend cpu \
  --model models-local/parakeet-tdt-0.6b-v3/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite models-local/parakeet-tdt-0.6b-v3/tokenizer.json \
  --cleanup-model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm --cleanup-backend gpu \
  --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation --sets librispeech-clean mine --minutes 10
```

Loads both models in one process, then plays utterances paced as if spoken: single clips alternate with clips joined into one utterance of 50+ words, each followed by `--pause-ms` (1,500). After each utterance it records the end-of-speech-to-clean-text latency (Parakeet's last window plus cleanup), memory, free memory, thermal status, battery temperature and the battery's charge counter; it writes numbers only, never text. The runner also lists processes Android killed during the run (activity manager and low-memory killer logs). Run it off the charger over wireless debugging (`--serial` the `adb-...` name) for a battery number; the report says when the phone was charging. `--option` applies to both engines.

### Cleanup models

`litertlm` runs any `.litertlm` file on LiteRT-LM (cpu or gpu), greedy, thinking off, one conversation per case. Options: `threads`, `maxTokens` (context, default 2048), `maxOutput` (default 512; a reply that reaches it fails), `cache=off`, `wrap=dictation` (send the text inside `<dictation>` tags, as prompt v2 expects). `--prompt` picks the system prompt file (default `eval/cleanup/system_prompt.txt`).

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu \
  --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm \
  --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation
```

### Speech models

```bash
tools/bench/bench.py fetch-models            # about 4.3 GB into models-local/, checked against tools/bench/models.json
```

`--model` takes every file the engine needs; they are copied to one folder in the bench app, and files left there from an earlier run are removed. Engine options go in `--option key=value` (repeatable).

| Engine | Files | Backends | Options |
| --- | --- | --- | --- |
| `parakeet` | `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite` (CPU, GPU) or `..._f32_stateful_Qualcomm_SM8750.tflite` (NPU), and `tokenizer.json` | cpu, gpu, npu | `threads` (default 4), `stride` ms between 5 s windows (default 2500), `cache=off` |
| `phonon` | `phonon25en_encoder_i8.tflite` (CPU) or `..._f16.tflite` (GPU), one `phonon25en_mel_<n>s.tflite` per window length, `phonon25en_decoder_i8.tflite`, `tokenizer.json` | cpu, gpu | `threads`, `precision=fp32` (GPU), `cache=off` |

Example:

```bash
M=models-local/parakeet-tdt-0.6b-v3
tools/bench/bench.py run stt --engine parakeet --backend cpu --model $M/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite $M/tokenizer.json
```

Both engines use LiteRT directly. The Parakeet front end (NeMo log-mel) is ours, in `voice/`'s `MelFrontEnd.kt`; on the phone it matched the exported NeMo front end in the Phonon files to four decimal places. The `npu` backend needs Qualcomm's runtime, which the bench app bundles for SM8750 (Hexagon V79) only. CPU weight caches and GPU program caches go in the app's cache folder, so the first run after installing loads more slowly than later ones.

Speech runs also take `stream=realtime`: each clip is played through a dictation session in real time, as if spoken into the microphone, with the stop at its end (or after `tail=<ms>` of silence). The report then gives the word error rates of the final texts, the time from the start of speech to the first partial text, from the end of speech to the final text, and from the stop to the final text (docs/VAD.md has how speech is found). Speech runs also take `windows=dump` (whole-clip runs), which adds each 5 s window's tokens and their times to the outputs, to study how windows are joined (Phase 3 task 7). Speech runs also take `vad=trim`, which transcribes only what a dictation session would keep after leaving out long silences (docs/VAD.md); the outputs then record `vadMs` and `keptMs`, and the time per clip includes the VAD. An unknown option fails the run. Phase 0's investigation options (`debug`, `reverse`, `mel`, `pad`, `fresh`, `windows`) went when the engines moved to `voice/`; Phonon now uses the window lengths whose files it is given.

Before each run the script waits until Android's thermal status is 1 or lower (`--max-thermal`), because a hot phone is throttled.

## What is measured

| Measure | How |
| --- | --- |
| Word error rate | Word edit distance over reference words, per set and overall. Text is lowercased, punctuation removed, numbers 0-9999 spelled out |
| Cleanup pass | Scored on what the user would see: the raw text where the drift guard turned the clean text down ("Before the drift guard" gives the model alone). Every `keep` phrase present and no `forbid` phrase present (whole words, case-insensitive; digits and number words count as the same, so "6" keeps "six"). Checks meaning, fillers and corrections, not punctuation. A case can also ask for exact spelling (`literal`), `digits` in a row, a number of `paragraphs` or `lines`, or text fit for a one-line `field` |
| Exact match and character error rate | Against the hand-written expected text. Shows punctuation and formatting quality |
| Speed | Load time, first call (warm-up), time per item (median and 90th percentile), real-time factor, first partial text, first token, tokens per second, as the engine reports them |
| Memory | Peak resident memory of the app process (`VmHWM`) and graphics memory. The app is restarted before every run |
| Heat | Android thermal status and battery temperature before and after, and whether the phone was charging |

Timings are wall-clock in the app process. If the app is off the screen for more than half a second of a run, the table says so.

Word error rate scoring treats years as read aloud ("1837" = "eighteen thirty seven") and ordinals as words ("27th" = "twenty seventh"). It does not join compounds, so "courtyard" against "court yard" still counts as errors.

## Test sets

| Set | Items | Source |
| --- | --- | --- |
| `librispeech-clean` | 15 clips, 4-15 s, distinct speakers | LibriSpeech test-clean, listed in `eval/stt/librispeech.tsv` |
| `librispeech-other` | 15 clips | LibriSpeech test-other (harder speakers) |
| `librispeech-noisy` | 10 clips | The first 10 clean clips with pink noise at 10 dB SNR |
| `mine` | 20 prompts | Your recordings of `eval/stt/assets/my_prompts.json`: dictation-style, with quiet, fast and noisy settings |
| `mine-2` | 30 prompts | The second batch in the same file (`"batch": 2`), added in Phase 3 task 7 |
| `fleurs-es` | 60 clips, 708 s | Spanish: sentences without digits from the Latin American Spanish dev set of Google's FLEURS, one speaker each, chosen with a fixed seed (`tools/bench/es_speech.py`). Not in `--sets` unless named. See "Spanish speech" below |
| Cleanup | 86 cases | `eval/cleanup/cases.jsonl` (30 from Phase 0, 56 from Phase 4 task 2; new ones start in `drafts.jsonl`, run with `--cases drafts`, until the owner has reviewed them): fillers, self-corrections, punctuation, formatting, numbers, names and terms, spoken commands, custom vocabulary, one-line fields, dictated instructions that must not be obeyed, look-alikes to leave alone, already-clean text Also `reported.jsonl` (30, what went wrong in the owner's dictations, Phase 11) and `spoken.jsonl` (67: lists, punctuation said aloud and "all caps", Phase 11 task 7), run with `--cases reported` and `--cases spoken`. |

LibriSpeech is read audiobook speech, not dictation, so `mine` and `mine-2` are the sets that matter most for Futhok. The record screen shows only the newest batch. The runner installs the bench app only when the phone's copy differs from the build, since every install of a new debug build makes Play Protect ask the owner whether to send it for scanning.

## Baselines (Galaxy Z Fold7, 2026-12-20)

| Run | Result |
| --- | --- |
| Harness check, `null` engine | 40 clips, 100% WER as expected, 173 MB peak memory with nothing loaded |
| No cleanup, `echo` engine | 15 of 30 cases pass, 1 of 30 exact, 39.8% character error rate. A cleanup model must beat this |

## After moving the engines into the app (Galaxy Z Fold7, 2026-12-21)

| Run | Word errors or cases | Phase 0 | Peak memory, first run / with caches |
| --- | --- | --- | --- |
| Parakeet, CPU | 1.2% clean, 5.0% `mine` | 1.2%, 5.0% | 1,596 / 1,171 MB |
| Phonon (5, 10, 15 s), CPU | 2.4% clean, 5.8% `mine` | 2.4%, 5.8% | 1,689 MB / not run |
| Gemma 4 E2B, GPU | 29 of 30 | 29 of 30 | 816 / 757 MB |
| Gemma 4 E2B, CPU | 29 of 30 | 29 of 30 | 2,162 MB / not run |

The second runs were slower (Gemma 0.94 s against 0.55 s per case, Parakeet 0.41 s against 0.31 s per clip) with the phone warmer, at thermal status 1.

## Dictation in the keyboard (Galaxy Z Fold7, 2026-12-21, Phase 3 task 6)

Measured through the real mic key, in the debug Dictation check screen, with LibriSpeech clips played into the session instead of the microphone (`Next mic tap plays the clip`). Memory is the kernel's resident size (`VmRSS`) and the anonymous part of it (`RssAnon`), read from `/proc/<pid>/status`.

| | Keyboard (main process) | `:voice` |
| --- | --- | --- |
| Keyboard open, no dictation | 224 MB (62 anonymous) | 185 MB (65) |
| While dictating | 225 MB (63) | 914 MB (205), mostly the mapped speech model |
| 2 minutes after the session (model unloaded) | | 246 MB (139); after the fix below, 190 MB (67) |
| Over the 10-minute session | 188 to 216 MB (54 to 72), no growth | 903 to 965 MB (183 to 253) |

- **Keyboard:** unchanged by dictation.
- **`:voice` after the unload:** the model is gone, but freed memory was not given back: 24 MB of free Java heap and about 200 MB of free native heap stayed reserved while the keyboard stayed connected to the process.
- **Fixed the same day:** the keyboard now disconnects from `:voice` when it closes, and a session starts the service so the model still stays loaded for its 2 minutes (879 MB 60 s after closing the keyboard). When the model is freed the service runs a garbage collection and stops itself: 130 s after closing the keyboard `:voice` was at 190 MB (67 anonymous), its service no longer running, so Android may compact or end the process whenever it needs the memory.
- **10-minute session:** 623 s of LibriSpeech clips with 0.8 s gaps, main screen unfolded and on, off the charger. The session ended at its 10-minute limit with 1,399 words in the field.
  - Battery: 163 mAh (1,606,000 to 1,443,200 µAh), about 3.7% of 4,400 mAh. Phase 0 measured 132 mAh on the bench app with cleanup, on a fan.
  - Heat: battery 33.7 to 34.3 °C. Android's thermal status was 1 before the start and stayed 1.
  - No app was killed (activity manager and low-memory killer logs).
- **Network:** `tools/privacy/check-network.sh` mid-dictation passed: only `:models` may use the internet, and the app held no internet socket.

## Faster cleanup (Galaxy Z Fold7, 2026-12-22, Phase 4 task 5)
Options for `run cleanup`: `ahead=off|on` (read the instructions before the text), `speculative=off|on`, `pieces=on` (cut as while talking; the time is that of the last piece) and `restMs=2000` (a pause before each text). `--cases long` has 14 dictations of about 40 words. The GPU drops to about half speed after some 15 s without a pause, so compare times only between runs with rests, off the charger.

Seven long texts, each in one piece, 2 s rests:

| Instructions early | Speculative | Median | 90th percentile | First word |
| --- | --- | --- | --- | --- |
| no | no | 2.07 s | 2.72 s | 0.63 s |
| yes | no | 1.79 s | 2.45 s | 0.22 s |
| no | yes | 1.02 s | 1.11 s | 0.53 s |
| yes | yes | 0.95 s | 1.04 s | 0.25 s |

For whole dictations, open the debug Dictation check screen with `--es clips a.pcm,b.pcm` (16 kHz mono PCM in the app's files folder). It plays them at speaking speed and writes times and word counts, no text, to `files/dictation-times.jsonl`. Results are in docs/phases/phase-4.md, task 5.

## Ten minutes of dictation with cleanup (Galaxy Z Fold7, 2026-12-22, Phase 4 task 8)
`tools/bench/dictation_session.py CLIPS_DIR` plays clips into voice sessions of the installed debug build, from the Dictation check screen, one after another with about 4 s between them. Here: ten clips of 44 to 55 words made of the owner's recordings, repeated; main process and `:voice` as in real use; off the charger, screen on.

| | |
| --- | --- |
| Dictations | 31, 1,476 words, 9.6 min; all cleaned |
| End of speech to clean text | median 1.44 s, 90th percentile 1.67 s |
| First half / second half, median | 1.41 / 1.45 s |
| Heat (battery) | 34.6 to 36.3 °C; Android's thermal status 1 at the start, 2 at most |
| Battery | 123 mAh, about 2.8% of 4,400 mAh |
| Memory, highest | keyboard 214 MB; `:voice` 1,632 MB resident and 1,512 MB graphics |
| `:voice` 2 minutes after the last dictation | 227 MB (107 anonymous), no graphics memory, service stopped |
| Free on the phone (`MemAvailable`) | 3,930 MB before, 3,608 MB at the lowest; no app closed |

- **Leaks:** 49,138 log lines from all apps had none of the dictated text. Two matched three words in a row by chance ("Going to the application!", "the health check"), from other apps that wrote the same lines before the session too; the search now needs four. Futhok changed no files, and `check-network.sh` passed during the session.
- **Not measured:** on a charger, or with a demanding app in front.

## Short dictations after a pause (Galaxy Z Fold7, 2026-12-25, Phase 11 task 1)
`tools/bench/dictation_session.py CLIPS_DIR --pauses 0,3,3,150,3` plays one clip after each pause in seconds and prints what each got, with the same searches for leaks. Three of the owner's recordings, trimmed to 2.1 to 3.1 s of speech, right after an install, off the charger at 28 °C:

| Pause before | Cleanup model | Raw text after | Outcome | Clean text after the end of speech |
| --- | --- | --- | --- | --- |
| none (first after the app started) | cold, loaded 2.25 s after the raw text at the earliest | 0.27 s | **timed out**, kept as said | none (gave up at 3.91 s) |
| 3 s | loaded | 0.39 s | cleaned | 0.60 s |
| 3 s | loaded | 0.37 s | cleaned | 0.65 s |
| 150 s | cold again, loaded 1.84 s after the raw text | 0.23 s | cleaned | **2.91 s** |
| 3 s | loaded | 0.25 s | cleaned | 0.49 s |

(As measured that day. Since then the model stays loaded for 10 idle minutes and a clean text that comes late is used: docs/phases/phase-11.md.) The model is freed after 2 idle minutes and takes longer to load than a short dictation lasts, and the cleanup's 3 s limit includes that wait. So the first short dictation after a pause is either kept as said or comes clean about 3 s late; the next ones take half a second. No dictated words in the log or files; no network.

## What the owner reported (Galaxy Z Fold7, 2026-12-25, Phase 11)
`eval/cleanup/reported.jsonl`: 28 texts (30 since the owner's second pass: with the two new ones 25 of 30 pass, run `20261225-162510`; the table below is the 28) written after the owner's first dictations with the record on (docs/phases/phase-11.md): 10 with phone numbers and email addresses, 12 corrections ("scratch that", "no wait", "never mind") and 6 with "new line". They are guesses at the owner's wording and not yet reviewed, so they do not count towards the reviewed set.

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm \
  --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation --option pieces=on --cases reported cases drafts long
```

| | Before (`b7f30c6`) | Guard, commands and breaks fixed | And digits written by rule |
| --- | --- | --- | --- |
| Reported cases passed, of 28 | 18 | 20 | **24** |
| of them numbers and addresses, of 10 | 5 | 5 | 9 |
| corrections, of 12 | 7 | 9 | 9 |
| "new line", of 6 | 6 | 6 | 6 |
| Kept as said by the drift guard, in whole or in part | 8 | 6 | 2 |
| The 138 earlier cases passed | 134 (2026-12-22) | 134 | 134 |
| Time per case, median / 90th percentile | 912 / 1,072 ms (the 28 only) | 731 / 1,054 ms | 694 / 1,099 ms |

Runs `20261225-152859` (reported only), `20261225-153050` and `20261225-153552` (all 166). Same model, same prompt v4; only code around the model changed.

- **The phone numbers were the model's mistakes, and the guard was right.** In four of ten the model lost or moved a digit: "oh one four two" became "142", "eight hundred five five five" became "855", "five five five zero one seven seven" became "550-1777". The guard's digit rule refused each, and the whole dictation stayed as said, which is what the owner saw. `SpokenDigits` now writes four or more digits read out one by one in digits before the model sees them (ten as 617-555-0142, seven as 555-0199); all four pass, and no earlier case changed.
- **Two right corrections were being refused** for repeating a word of the mistake ("at four. No wait, it's at four thirty."); both pass with the guard's rule counting words.
- **"New line" passed before and after on the bench.** The model does carry it out for these texts; the owner's miss was with other words or at the end of a dictation, which is now code (`Cleanup.withBreaks`, unit tests).
- **Still missed, 4 of 28, all the model's:** the second of two email addresses in one sentence stays "billing at example.com"; "Tuesday, no wait, Tuesday next week" becomes "next Tuesday"; "Never mind" is taken out but the mistake before it stays (the guard refuses it, so the text is as said); and "Scratch that last part, make them both pepperoni" is cleaned rightly but refused for losing too many words. For the prompt work of Phase 11 task 7.
- **The report now says which rule refused a case,** and "Before the drift guard" is right for `pieces=on` too: until now such a run reported the guard as having refused nothing.

### A last word cut short (2026-12-25)
In the owner's recording "The first thing I noticed was the smell." ended in "sm". The same sentence cut from the recording's sound, ending or starting at different moments, on the Fold7 (Parakeet, CPU):

| | Before | Reading 0.48 s into the silence |
| --- | --- | --- |
| Cut 0.1 s before to 0.15 s after the end of the word (4 cuts) | "sm" in all 4 | "smell." in all 4 |
| Cut 0.15 s before its end | "smell" | "smell" |
| Cut 0.2 to 0.35 s before its end | "sm" or nothing (2 cuts) | "sm" or nothing (4 cuts) |

So the decoder now reads on after the sound, and a session listens up to 0.2 s longer when the user stops while still speaking, which covers the last row. The standard clips and 60 Spanish ones (run `20261225-182703`, 150 clips): 1.2% clean, 6.0% other, 1.3% noisy, 5.0% mine, 4.6% mine-2, 2.4% Spanish. Against the run before with the same join (`20261225-161548`, 116 clips), no word changed; 28 clips changed in punctuation or capitals only, mostly a final full stop that was missing. The last window takes slightly longer to decode, and the text comes up to 0.2 s later when the key is let go on a word.

### A phone number the speech step wrote twice (2026-12-25)
One of the owner's own dictations in a recorded pass, a phone number and an email address, came out as said. The speech step had written the number twice, with digits too many (docs/phases/phase-11.md, "The owner's second pass"). The fault is in the join of the speech model's 5 s windows (`WindowMerge`), not in the model's hearing: the same ten seconds of audio, cut from the recording and decoded with its windows starting at 13 moments 0.2 s apart, gave:

| | Old join | New join |
| --- | --- | --- |
| The number once and whole, of 13 | 4 | **13** |
| A word the decoder stuck on, written 8 or 9 times | 4 | 0 |
| Written in digits and again in words, or a digit lost between the two | 4 | 0 |
| A really repeated digit dropped as a repeat | 1 | 0 |

```bash
tools/bench/bench.py run stt --engine parakeet --backend cpu --model $M/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite $M/tokenizer.json --sets reported --option windows=dump
./gradlew :voice:testDebugUnitTest --tests '*WindowDump*'
```

The first decodes the clips in `eval-local/reported` on the phone and saves each window's words and times; the second joins those windows on the computer with the app's own code (`WindowDumpTest`), and gave the phone's text for all 28 clips before the change. With the new join built into the bench app the Fold7 gives the same 13 of 13 (run `20261225-162429`). The owner's audio and words stay in `eval-local`; `WindowMergeTest` has each fault with made-up numbers.

**The standard clips, same windows, old join against new** (run `20261225-161548`, decoded on the Fold7 and joined on the computer; the phone went to sleep 26 clips into the Spanish set):

| Word errors of words | Old join | New join |
| --- | --- | --- |
| LibriSpeech clean / other / noisy | 3 of 251 / 15 of 249 / 2 of 153 | the same |
| The owner's first 20 recordings | 13 of 258 | 13 of 258 |
| The owner's next 30 | 23 of 607 (3.8%) | 28 of 607 (4.6%): 21 as heard |
| Spanish (FLEURS), 26 of 60 clips | 3.3% | 2.6% |

Nine of 116 texts changed. Three in the owner's 30: a dropped "from" is back ("I'll text you from the taxi"), a doubled "Friday. Friday," is one, and a phone number that was "five five five two one two eight four four nine" is "555-212-8449", which is right but counts as seven wrong words against a reference in words. In Spanish, "NPWS N P W S" is written once. The other five differ in a comma or a capital.

## Lists, punctuation said aloud and all caps (Galaxy Z Fold7, 2026-12-25, Phase 11 task 7)
`eval/cleanup/spoken.jsonl`: 67 sentences for three things the owner asked for (docs/phases/phase-11.md): 14 lists, 16 with punctuation said aloud, 9 with "all caps", and 21 look-alikes that must come out as said ("a period of two weeks", "One, two, three, go!", "in all caps and bold"). Typed, not spoken, the two ways the speech model is likely to write them. Not yet reviewed by the owner. The first 53 were written and scored before any code; 7 harder ones were added after the first fixes, and 7 more from the owner's own dictations of 2026-12-25.

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm \
  --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation --option pieces=on --cases spoken
```

| | Before (`c0e63f0`), 53 sentences | With the rules, 53 | With the rules, all 60 |
| --- | --- | --- | --- |
| Passed | 23 | **53** | **60** |
| Lists | 0 of 12 | 12 of 12 | 14 of 14 |
| Punctuation said aloud | 5 of 14 | 14 of 14 | 16 of 16 |
| "All caps" | 0 of 8 | 8 of 8 | 9 of 9 |
| Look-alikes left as said | 18 of 19 | 19 of 19 | 21 of 21 |
| Time per case, median / 90th percentile | 782 / 880 ms | 849 / 979 ms | 878 / 996 ms |

Runs `20261225-163347`, `20261225-164449` and `20261225-164714`. Same model and prompt v4 throughout; only the code around the model changed (`SpokenMarks`, `SpokenCaps`, `SpokenLists`, and two rules of the drift guard).

- **What the model did on its own:** it kept "comma", "period" and "all caps" as words, or the drift guard refused its answer for the words that went (4 times); it wrote lists as one line, laid out two of three bullets, or dropped the "2." and "3." of a list the speech model had numbered; and for "The title should be in all caps and bold." it wrote the whole sentence in bold capitals, which the guard let through because every word was still there.
- **The one look-alike that failed before** is that last one. The guard now refuses more than three words in capitals that nobody asked for.
- **Two cases pass only because of the guard or the rules catching the model:** in the list with "Three, sunglasses. No wait, three, sunscreen." the model kept both and the guard refused that piece; the list rule then replaces the item that was taken back.
- **A prompt v5** with three more instructions and three more examples failed on the first sentence: for "Things to buy. One, milk. Two, eggs. Three, bread." the model wrote on until its 512-token limit (run `20261225-164556`). It was dropped; the rules need no new prompt for these.
- **The 168 earlier cases score as before:** 159 pass (25 of the 30 reported ones and 134 of the other 138, the same nine failing), in one run of all 228 with the rules (`20261225-165524`, 219 of 228, 760 / 1,082 ms per case). One text changed: "three things first book the venue second order food third send invites" is now the numbered list its expected text asked for. A first run had one more failure, found by comparing every output with the run before: the list rule took the "30." of "around 10:30. Actually, 11." for a counting word and threw the model's correction away. Fixed, with a test.
- **Time:** the rules do no model work. The medians of the three runs above rise from 782 to 878 ms as the phone warmed from 31 to 33.5 °C over consecutive runs, and the run of all 228 afterwards had 760 ms, so no cost shows.
- **After the owner's spoken pass (same day):** seven cases added from it, four misses and three look-alikes (`sl15`, `sl16`, `sp17`, `sp18`, `sn22` to `sn24`). All 235 in one run (`20261225-181034`): 226 pass, 67 of 67 here and the same nine earlier ones failing; no output of the earlier 228 changed; 908 / 1,198 ms per case.

### Another phone number in the prompt's example (2026-12-25)
One of prompt v4's examples had a phone number that could belong to someone. Before the source was published it was replaced, in v3 and v4, by one nobody can have: in North America the middle part never starts with 0 or 1. All 235 cases on the Fold7, against run `20261225-181034`:

| Number in the example | Passed | New failures |
| --- | --- | --- |
| The one before | 226 | |
| 610-555-0198 (run `20261225-190655`) | 223 | `s04`, `w09`, `op05` |
| **610-150-1998, chosen** (run `20261225-191141`) | 225 | `w09` |
| 610-050-1998 (run `20261225-191652`) | 225 | `w09` |

`w09` is "... around 10:30. Actually, 11.", which now keeps both times. 17 of the 235 outputs differ from before with the chosen number, mostly a comma or "4" for "four". So a changed example alone moves a few outputs, and differences of one or two cases between prompts say little. Results from before this date used the earlier number.

## Translation (Galaxy Z Fold7, 2026-12-23)
For the translator (docs/phases/phase-8.md). `eval/translation/cases.jsonl` has 126 everyday messages: 32 from English into Spanish, French and Chinese, 10 back from each. Our references are one good translation each, so the likeness score (chrF) only helps to compare runs.

```bash
tools/bench/bench.py run translate --engine litertlm --backend gpu --option ahead=off --option restMs=300 \
  --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm
```

| | Gemma 4 E2B (GPU) | Tencent Hy-MT2 1.8B int8 (GPU) | Firefox's models (CPU, one thread) |
| --- | --- | --- | --- |
| Right meaning, blind review | **121 of 126** | 116 | 96 |
| Wrong or misleading | **2** | 5 | 14 |
| Mean grade, 0 to 3 | 2.67 | 2.67 | 2.23 |
| Names, numbers and links kept | 126 | 125 | 126 |
| Time per message, median / 90th percentile / longest | 0.32 / 0.54 / 1.6 s | 0.64 / 1.04 / 4.0 s | 0.03 / 0.05 / 0.12 s |
| Load, prepared files already there | 3.6 s | 9.6 s | 0.1 to 0.2 s, first call included |
| Peak memory (RSS) | 1,177 MB | 806 MB | 223 to 345 MB |
| Extra download | none, part of Standard | 1.83 GB | 25 to 38 MB per direction |

- **The review** was done by a separate Claude agent that saw the three texts shuffled and without names. No fluent speaker has checked it, and 126 short messages are a small set.
- **Gemma's two wrong ones:** "allergic to peanuts" became "frutos secos" (nuts) in Spanish, and "at your place" became "en su lugar".
- **Hy-MT2** was the best into Chinese (32 of 32 right) and the weakest from French ("Tu me manques" became "You miss me"; "jeudi 14" lost its date). Of 9 mistakes rechecked on a computer's CPU, 8 were still wrong there, so it isn't the phone's GPU. Not tried: Hy-MT3, which has no build for LiteRT-LM.
- **Firefox's models** take idioms literally and are weak into Chinese (22 of 32). They ran in a command-line build of Mozilla's engine (github.com/mozilla/translations, 69c16b7) with NDK 28; that needed a few build fixes and is not in this repository.
- Graphics memory read 47 MB for both GPU models, which can't be right; see the dictation runs for Gemma's real share.

### The translator's prompt (2026-12-23, on a computer's CPU)
`eval/translation/hard.jsonl` has 114 harder messages: allergies, medicines, times, prices, negation, formal and informal, slang, links, and texts that look like instructions. Half (`tune`) chose the prompt; the other half (`held`) was only used to check it. They have no reference: someone has to read the results. On the phone: `bench.py run translate-hard`.

Five prompts were tried on the `tune` half. Longer instructions repaired one thing and broke another (with two of them "that movie was sick" became "bad" in French), so the one with the fewest serious mistakes was kept. Then, against the comparison's prompt, on the `held` half and the first 126 messages:

| | Comparison's prompt | The translator's |
| --- | --- | --- |
| Same translation from both | 99 of 183 | 99 of 183 |
| Of the 84 that differ: wrong or misleading, `held` (33) | 7 | **3** |
| Of the 84 that differ: wrong or misleading, first 126 (51) | 4 | **3** |

- Graded blind by a separate Claude agent; no fluent speaker has checked it.
- **Still wrong with the new prompt:** "allergic to peanuts, but other nuts are fine" became "allergic to nuts, but other nuts are fine" in Spanish; "¿lleva gambas?" (does it have shrimp?) became "does he have shrimp?"; "at most 4 a day" became "at most 4 times a day" in Chinese.
- The app also writes "half past six" as 6:30 before asking (`Translator.clockInDigits`); the runs above did too, `bench.py` doesn't.

#### In the app on the Fold7 (2026-12-23, GPU)
Through the app itself, debug build, one message after another (`DictationCheckActivity --es translate FILE`):

| | Time |
| --- | --- |
| The 57 `held` messages, median | 0.44 s |
| The slowest of them | 0.89 s |
| The first, with loading the model | 4.7 s |
| 500 characters of English, into Spanish, French, Chinese | 2.5, 3.0, 2.7 s |
| 1,000 characters of English | 5.4, 6.6, 5.8 s |
| 500 characters of Chinese, into English | 7.1 s |
| 1,000 characters of Chinese | stopped at 15 s |

All 57 were answered and passed the checks. These answers weren't graded, but the known mistakes are there too: "at most 4 a day" is "at most 4 times a day" in Chinese, and "it's not worth it" is nonsense in French.

## Spanish speech (Galaxy Z Fold7, 2026-12-25, Phase 10 task 1)
Whether the speech model the keyboard already ships can take Spanish dictation. 60 sentences from the Latin American Spanish (`es_419`) dev set of Google's FLEURS (CC BY 4.0, dataset revision `70bb2e84`; `dev.tar.gz` is 255 MB, SHA-256 `94f0f3d9...c815`), one speaker each, 708 s in all, 1,447 words. Sentences with digits are left out, since "1998" against "mil novecientos noventa y ocho" would count as errors that aren't. Words are compared in lowercase without punctuation, once with accents and once without (ñ always counts).

```bash
# In eval-local/fleurs-es: dev.tsv, and dev.tar.gz unpacked into audio/ (data/es_419 in the dataset).
M=models-local/parakeet-tdt-0.6b-v3
tools/bench/bench.py run stt --engine parakeet --backend cpu --model $M/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite $M/tokenizer.json --sets fleurs-es --option stream=realtime
```

| | Parakeet TDT 0.6B v3, the keyboard's live path (5 s windows, CPU, 4 threads) |
| --- | --- |
| Word error rate | **2.6%** (37 of 1,447) |
| Word error rate, accents not counted | 2.4% |
| Words with an accent that came out right | 143 of 146 |
| Words with ñ that came out right | 4 of 4 |
| Clips that came out in another language | 0 of 60 |
| Clips with no error at all | 34 of 60 |
| Start of speech to first partial text, median / 90th percentile | 705 / 944 ms |
| Stop to final text, median / 90th percentile | 56 / 434 ms |
| Peak memory | 1,124 MB |

- **It is in the range of the English results.** The same model on whole English clips got 1.2% on clean LibriSpeech and 5.0% on the owner's dictation recordings (the baselines above); NVIDIA's model card gives 3.45% on all of FLEURS Spanish. Nothing told the model which language to expect.
- **The mistakes are foreign names and words** ("bhajans", "Lakkha Singh", "Shri Shyam"), plus a few dropped or swapped short words.
- **Not measured:** ¿ and ¡, because none of the 60 sentences is a question or an exclamation. Every clip started with a capital and 50 of 60 ended with a full stop. FLEURS is people reading news-like sentences aloud, not dictating messages, and this part is Latin American Spanish: a fluent speaker's own recordings, and some from Spain, would tell more.
- **Whole clips at once** (`--sets fleurs-es` without `stream=realtime`): 2.8% (2.7% with accents not counted), a median 1.4 s for a clip, 0.13 of its length, 1,175 MB peak.
- **The bench app no longer starts a run twice.** The first whole-clip run was lost: the phone was folded during it, Android made a new screen from the same launch, and that started the run again over the first one's results. The run now belongs to the process.

## Chinese speech (2026-12-23, on a computer's CPU)
For dictating Chinese into the translator. 60 sentences from the Mandarin dev set of Google's FLEURS (CC BY 4.0, dataset revision `70bb2e84`), one speaker each, 648 s in all, chosen once with a fixed seed. LiteRT-LM 0.21.0, the version the app uses.

```bash
# In eval-local/fleurs-zh: dev.tsv, and dev.tar.gz unpacked into audio/ (data/cmn_hans_cn in the dataset).
python tools/bench/zh_speech.py funasr --model models-local/fun-asr-nano-2512/Fun-ASR-Nano-2512.litertlm
```

| | Fun-ASR-Nano 2512 | Gemma 4 E2B, Google's prompt | Gemma 4 E2B, short Chinese prompt |
| --- | --- | --- | --- |
| Characters wrong | **2.5%** | 15.9% | 16.0% |
| Clips without a mistake | **33 of 60** | 6 | 5 |
| With pink noise at 10 dB | 3.0%, 28 of 60 | not run | not run |
| Clips with Traditional characters | 0 | 10 | 4 |
| Download | 1.26 GB, Apache 2.0 | none, part of Standard | |

- **Scoring:** punctuation, spaces and Simplified or Traditional don't count, and 一九九零 equals 1990. A name the reference repeats in Latin letters in brackets may be there or not, as few speakers read it out. Scored with those brackets, it was 6.6% against 22.5% and 20.1%.
- **Gemma's mistakes change the meaning:** 卫星电话 (satellite phone) became 微信电话 (WeChat phone), and 室外 (outdoors) became 室内 (indoors).
- **Fun-ASR's** are mostly foreign names, and words that sound the same or nearly so.
- **Missing:** these are read sentences in an encyclopedia's style. Everyday speech, Chinese mixed with English, accents and very short utterances aren't measured, and no fluent speaker has looked at the results.

### Fun-ASR-Nano on the Galaxy Z Fold7
```bash
tools/bench/bench.py run stt --engine fun-asr --backend gpu --sets fleurs-zh \
  --model models-local/fun-asr-nano-2512/Fun-ASR-Nano-2512.litertlm   # needs the two Python packages zh_speech.py names
```

| Language part on | GPU | CPU |
| --- | --- | --- |
| Clips | 60 | the first 25 |
| Characters wrong | 2.4% | 1.6% (GPU on the same 25: 1.6%) |
| Time per clip, median / 90th percentile | 2.8 / 3.3 s | 3.8 / 4.6 s |
| Load | 4.2 s, then 2.9 s | 1.6 s |
| Peak memory (RSS) | 1.9 GB, 2.3 GB in a second run | 3.3 GB |

- **The wait hardly depends on the length:** about 2.3 s plus 0.04 s for each second spoken (clips of 3 to 24 s). The model's audio part, which runs only on the CPU, always works through a full 30 s window. Six threads instead of four didn't help.
- **For comparison,** English dictation gives clean text 1.4 s after the end of speech, and a translation takes about 0.4 s.
- **Next to Gemma,** both on the GPU in one process: 5.8 GB at the peak (4.1 GB of it graphics memory), with at least 2.3 GB still available to other apps; Android ended one cached browser process. The run ended after two dictations, because the English cleanup prompt it uses cut its reply to the second one short. The app doesn't clean up Chinese.
- **Not measured:** many dictations in a row next to Gemma, and text while speaking.
