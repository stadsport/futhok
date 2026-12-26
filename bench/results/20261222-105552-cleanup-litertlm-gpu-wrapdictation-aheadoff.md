# 20261222-105552-cleanup-litertlm-gpu-wrapdictation-aheadoff

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'off'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 14 |
| Cases passed (facts kept, nothing forbidden) | 13 of 14 |
| Exact match with expected text | 6 of 14 |
| Character error rate vs expected, mean | 4.9% |
| Passed by kind | clean 2/2, commands 1/1, fillers 3/3, instruction 2/2, numbers 1/1, self-correction 4/5 |
| Failed cases | long12 |
| Before the drift guard | 13 passed; it kept the raw text for none |
| Load | 3,532 ms |
| First call (warm-up) | 2,190 ms |
| Peak memory (RSS) | 849 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 1,541 / 3,013 ms |
| First token, median | 413 ms |
| Output tokens per second, median | 28.7 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 35 / 36 °C |
| Charging | yes |
