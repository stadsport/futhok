# 20261225-164714-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 60 |
| Cases passed (facts kept, nothing forbidden) | 60 of 60 |
| Exact match with expected text | 49 of 60 |
| Character error rate vs expected, mean | 0.9% |
| Passed by kind | all-caps 9/9, list 14/14, not-a-list 9/9, not-a-mark 9/9, not-all-caps 3/3, spoken-mark 16/16 |
| Failed cases | none |
| Before the drift guard | 59 passed; it kept the raw text for sl06 (half_taken_back), sn19 (changed) |
| Load | 3,159 ms |
| First call (warm-up) | 888 ms |
| Peak memory (RSS) | 951 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 878 / 996 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 33.5 / 33.5 °C |
| Charging | no |
