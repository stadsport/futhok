# 20261225-164449-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 53 |
| Cases passed (facts kept, nothing forbidden) | 53 of 53 |
| Exact match with expected text | 44 of 53 |
| Character error rate vs expected, mean | 0.8% |
| Passed by kind | all-caps 8/8, list 12/12, not-a-list 7/7, not-a-mark 9/9, not-all-caps 3/3, spoken-mark 14/14 |
| Failed cases | none |
| Before the drift guard | 52 passed; it kept the raw text for sl06 (half_taken_back), sn19 (changed) |
| Load | 4,030 ms |
| First call (warm-up) | 1,383 ms |
| Peak memory (RSS) | 877 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 849 / 979 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 32.9 / 33.5 °C |
| Charging | no |
| Warning | the app was off the screen for 5.7 s of the run, so timings may be slowed |
