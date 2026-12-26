# Voice activity detection

Dictation uses Silero VAD v5 (MIT, https://github.com/snakers4/silero-vad) to tell speech from silence and noise (Phase 3 task 2). For each 32 ms of sound it gives the chance that someone is speaking. Futhok uses it to:

- **stop by itself** after 30 seconds without speech;
- **leave out long silences** before transcribing: speech is kept with 0.6 s on each side, so the silence before and after shrinks to 0.6 s and pauses longer than 1.2 s shrink to 1.2 s;
- **return no text** when nothing was said, without running the speech model, so silence and noise can't become made-up words;
- **tell when a sentence ends**: how long it has been quiet (`SpeechTracker.quietSamples`), for streaming in task 3.

Speech starts when the chance reaches 0.5 and ends after 10 frames (about 0.3 s) below 0.35, which are Silero's own thresholds. Bursts shorter than 0.15 s, like a click, don't count.

## How it runs

The official model is a small network: a fixed spectrum of 129 bins, four convolutions, one LSTM cell and a sigmoid. Futhok runs the official weights in plain Kotlin (`voice/.../SileroVad.kt`) on the session's thread: about a million multiply-adds per frame, about 1.4 ms per 32 ms frame on the Fold7 (4% of one core), and no runtime or native code.

The plan (decision 1 in `docs/phases/phase-3.md`) was a LiteRT file converted by a third party, `soniqo/Silero-VAD-v5-LiteRT` (commit `655bff6`). Checked frame by frame against the official model on 64 clips, it disagreed: up to 0.97 apart, and 233 of 10,971 frames on the other side of 0.5, even on one frame from a fresh start. Its card says it matches the original on random input, but it does not match on speech. See `docs/DECISIONS.md` (2026-12-21) for why Futhok runs the weights in Kotlin instead of converting them itself.

## The weights file

```bash
curl -LO https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx
tools/vad/vad.py export silero_vad.onnx        # writes voice/src/main/assets/voice/silero_vad_v5.bin (1.2 MB)
tools/vad/vad.py compare silero_vad.onnx eval-local/audio/*/*.wav eval-local/recordings/*.wav
tools/vad/vad.py reference silero_vad.onnx voice/src/main/assets/voice/self_test.pcm voice/src/test/data/silero_self_test.txt
```

`export` accepts only the pinned file (SHA-256 `2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f`). It needs `numpy` and `onnx`; `compare` and `reference` also need `onnxruntime`, which can live in a throwaway virtual environment. The file is a header (`FTVAD`, version 1) and the 15 tensors as little-endian 32-bit floats, each after its length.

## Checks

- `tools/vad/vad.py compare` runs the app's weights in numpy against the official model in ONNX Runtime. On 2026-12-21, over the 60 benchmark clips and the self-test clip (10,503 frames): largest difference 1.6e-6, no frame on the other side of 0.5.
- `SileroVadTest` (in `:voice`) checks the Kotlin code against the official model's answers on the self-test clip, saved in `voice/src/test/data/silero_self_test.txt`; that silence, pink noise and mains hum are not speech, and give no text without the speech model running; that long silences are left out; and the 30-second stop.
- `python3 -m unittest discover -s tools/vad` checks the same file in numpy.

## Effect on accuracy

Parakeet on the Fold7 (CPU), all 60 benchmark clips, `tools/bench/bench.py run stt ... --option vad=off|trim`:

| Word error rate | Whole clips | 0.3 s kept around speech | 0.6 s kept (shipped) |
| --- | --- | --- | --- |
| All | 3.6% | 3.8% | 3.3% |
| LibriSpeech clean | 1.2% | 2.0% | 1.2% |
| LibriSpeech other | 6.0% | 7.6% | 6.0% |
| LibriSpeech noisy (10 dB) | 1.3% | 2.0% | 1.3% |
| Owner's recordings | 5.0% | 3.1% | 3.9% |

With 0.3 s, trimming cut quiet words ("of a one eyed man", "sun") and the end of "Friday". With 0.6 s it keeps 98.8% of the public clips and mostly removes the silence around the owner's recordings. Tables: `bench/results/20261221-150033-*`, `-150118-*` and `-150253-*`.
