# 20261222-105721-cleanup-litertlm-gpu-wrapdictation-aheadonce

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'once'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 14 |
| Cases passed (facts kept, nothing forbidden) | 13 of 14 |
| Exact match with expected text | 7 of 14 |
| Character error rate vs expected, mean | 5.0% |
| Passed by kind | clean 2/2, commands 1/1, fillers 3/3, instruction 2/2, numbers 1/1, self-correction 4/5 |
| Failed cases | long12 |
| Before the drift guard | 13 passed; it kept the raw text for none |
| Load | 3,402 ms |
| First call (warm-up) | 2,646 ms |
| Peak memory (RSS) | 911 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 4,070 / 4,327 ms |
| First token, median | 2,238 ms |
| Output tokens per second, median | 11.1 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 37.2 / 37.2 °C |
| Charging | yes |
