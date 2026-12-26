# 20261220-164058-dictation-parakeet-cpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Speech `parakeet` (`parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, cpu), cleanup `litertlm` (`gemma-4-E2B-it.litertlm`, gpu), options `{'wrap': 'dictation'}`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence | gemma-4-E2B-it.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Utterances | 5 (2 of 40+ words), 153 words |
| Session / speaking time | 1.1 min / 1.0 min |
| Load: speech / cleanup / warm-up | 310 / 3,278 / 2,056 ms |
| First partial text (first window), median / max | 334 / 378 ms |
| End of speech to clean text, median / 90th percentile / max | 1,140 / 2,329 / 2,329 ms |
| Same, utterances of 40+ words, median / max | 2,210 / 2,329 ms |
| Cleanup alone, median / 90th percentile | 855 / 2,153 ms |
| Latency, first fifth / last fifth of the session (median) | 832 / 970 ms |
| Processing ran into the next utterance | 3 times, up to 4,238 ms |
| Peak memory (RSS) / graphics | 1,491 MB / 72 MB |
| Free memory (MemAvailable), start / lowest | 3,135 MB / 3,090 MB |
| Thermal status, highest during session | 0 |
| Thermal headroom (1.0 = throttling), last | 0.74 |
| Battery temperature, start / highest / end | 29.3 / 29.4 / 29.4 °C |
| Battery used | -13 mAh, about -121 mAh per 10 min (charging: not meaningful) |
| Processes Android killed during the run | 0 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 29.4 / 29.4 °C |
| Charging | yes |
