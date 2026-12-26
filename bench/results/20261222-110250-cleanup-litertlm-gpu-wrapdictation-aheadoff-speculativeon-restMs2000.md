# 20261222-110250-cleanup-litertlm-gpu-wrapdictation-aheadoff-speculativeon-restMs2000

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'off', 'speculative': 'on', 'restMs': '2000'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 7 |
| Cases passed (facts kept, nothing forbidden) | 7 of 7 |
| Exact match with expected text | 3 of 7 |
| Character error rate vs expected, mean | 1.7% |
| Passed by kind | commands 1/1, fillers 1/1, instruction 1/1, self-correction 4/4 |
| Failed cases | none |
| Before the drift guard | 7 passed; it kept the raw text for none |
| Load | 4,019 ms |
| First call (warm-up) | 1,621 ms |
| Peak memory (RSS) | 874 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 1,023 / 1,036 ms |
| First token, median | 531 ms |
| Output tokens per second, median | 11.1 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 39.2 / 39.2 °C |
| Charging | yes |
