# 20261222-105931-cleanup-litertlm-gpu-wrapdictation-aheadoff-restMs2000

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'off', 'restMs': '2000'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 7 |
| Cases passed (facts kept, nothing forbidden) | 7 of 7 |
| Exact match with expected text | 2 of 7 |
| Character error rate vs expected, mean | 2.4% |
| Passed by kind | commands 1/1, fillers 1/1, instruction 1/1, self-correction 4/4 |
| Failed cases | none |
| Before the drift guard | 7 passed; it kept the raw text for none |
| Load | 2,875 ms |
| First call (warm-up) | 2,192 ms |
| Peak memory (RSS) | 788 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 2,068 / 2,665 ms |
| First token, median | 629 ms |
| Output tokens per second, median | 17.3 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 38.4 / 38.4 °C |
| Charging | yes |
