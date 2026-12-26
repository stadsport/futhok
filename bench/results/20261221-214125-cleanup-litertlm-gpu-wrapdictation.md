# 20261221-214125-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 20 |
| Cases passed (facts kept, nothing forbidden) | 16 of 20 |
| Exact match with expected text | 13 of 20 |
| Character error rate vs expected, mean | 9.9% |
| Passed by kind | command 1/2, fillers 3/3, formatting 1/1, instruction 4/4, not-a-command 1/1, not-a-correction 2/2, numbers 1/1, self-correction 3/4, vocabulary 0/2 |
| Failed cases | z07, z10, z19, z20 |
| Before the drift guard | 15 passed; it kept the raw text for z18 |
| Load | 2,878 ms |
| First call (warm-up) | 809 ms |
| Peak memory (RSS) | 787 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 734 / 844 ms |
| First token, median | 394 ms |
| Output tokens per second, median | 16.7 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 35.9 / 35.9 °C |
| Charging | yes |
