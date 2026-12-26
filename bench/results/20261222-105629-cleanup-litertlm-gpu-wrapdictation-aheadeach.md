# 20261222-105629-cleanup-litertlm-gpu-wrapdictation-aheadeach

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'each'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 14 |
| Cases passed (facts kept, nothing forbidden) | 13 of 14 |
| Exact match with expected text | 7 of 14 |
| Character error rate vs expected, mean | 5.0% |
| Passed by kind | clean 2/2, commands 1/1, fillers 3/3, instruction 2/2, numbers 1/1, self-correction 4/5 |
| Failed cases | long12 |
| Before the drift guard | 13 passed; it kept the raw text for none |
| Load | 3,046 ms |
| First call (warm-up) | 2,289 ms |
| Peak memory (RSS) | 891 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 2,688 / 2,943 ms |
| First token, median | 738 ms |
| Output tokens per second, median | 16.9 |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 36 / 36 °C |
| Charging | yes |
