# 20261220-165416-dictation-parakeet-cpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Speech `parakeet` (`parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, cpu), cleanup `litertlm` (`gemma-4-E2B-it.litertlm`, gpu), options `{'wrap': 'dictation'}`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence | gemma-4-E2B-it.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Utterances | 42 (21 of 40+ words), 1,486 words |
| Session / speaking time | 10.2 min / 9.1 min |
| Load: speech / cleanup / warm-up | 280 / 3,285 / 1,997 ms |
| First partial text (first window), median / max | 237 / 388 ms |
| End of speech to clean text, median / 90th percentile / max | 1,554 / 2,282 / 2,344 ms |
| Same, utterances of 40+ words, median / max | 2,047 / 2,344 ms |
| Cleanup alone, median / 90th percentile | 1,329 / 2,088 ms |
| Latency, first fifth / last fifth of the session (median) | 1,698 / 1,467 ms |
| Processing ran into the next utterance | 22 times, up to 4,211 ms |
| Peak memory (RSS) / graphics | 1,563 MB / 72 MB |
| Free memory (MemAvailable), start / lowest | 3,108 MB / 3,088 MB |
| Thermal status, highest during session | 0 |
| Thermal headroom (1.0 = throttling), last | 0.68 |
| Battery temperature, start / highest / end | 29.3 / 30 / 30 °C |
| Battery used | 132 mAh, about 130 mAh per 10 min |
| Processes Android killed during the run | 0 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 29.3 / 30 °C |
| Charging | no |
