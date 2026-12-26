# 20261221-215037-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 20 |
| Cases passed (facts kept, nothing forbidden) | 17 of 20 |
| Exact match with expected text | 14 of 20 |
| Character error rate vs expected, mean | 9.1% |
| Passed by kind | command 2/2, fillers 3/3, formatting 1/1, instruction 4/4, not-a-command 1/1, not-a-correction 2/2, numbers 1/1, self-correction 3/4, vocabulary 0/2 |
| Failed cases | z07, z19, z20 |
| Before the drift guard | 16 passed; it kept the raw text for z07, z18 |
| Load | 2,670 ms |
| First call (warm-up) | 878 ms |
| Peak memory (RSS) | 844 MB |
| Graphics memory | 73 MB |
| Time per case, median / 90th percentile | 862 / 1,022 ms |
| First token, median | 484 ms |
| Output tokens per second, median | 13.9 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 36 / 36 °C |
| Charging | no |
