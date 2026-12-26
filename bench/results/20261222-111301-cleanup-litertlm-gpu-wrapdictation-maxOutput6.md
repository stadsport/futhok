# 20261222-111301-cleanup-litertlm-gpu-wrapdictation-maxOutput6

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'maxOutput': '6'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 5 |
| Cases passed (facts kept, nothing forbidden) | 2 of 5 |
| Exact match with expected text | 0 of 5 |
| Character error rate vs expected, mean | 18.1% |
| Passed by kind | fillers 1/3, self-correction 1/2 |
| Failed cases | z01, z02, z04 |
| Before the drift guard | 1 passed; it kept the raw text for z01, z03 |
| Load | 3,431 ms |
| First call (warm-up) | 966 ms |
| Peak memory (RSS) | 835 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 597 / 733 ms |
| First token, median | 545 ms |
| Output tokens per second, median | 6.7 |
| Thermal status before / after (0 = none) | 2 / 2 |
| Battery temperature before / after | 40.8 / 40.8 °C |
| Charging | yes |
