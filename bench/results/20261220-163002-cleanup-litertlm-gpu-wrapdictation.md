# 20261220-163002-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Qwen3.5-0.8B_mixed48_h1024.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. Qwen3.5-0.8B_mixed48_h1024.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 15 of 30 |
| Exact match with expected text | 3 of 30 |
| Character error rate vs expected, mean | 60.3% |
| Passed by kind | already-clean 1/1, fillers 1/6, formatting 2/4, instruction 2/3, numbers 1/3, punctuation 5/5, self-correction 1/6, terms 2/2 |
| Failed cases | f01, f02, f03, f04, f05, c01, c02, c03, c04, c05, l02, l04, n01, n02, i01 |
| Load | 1,911 ms |
| First call (warm-up) | 1,065 ms |
| Peak memory (RSS) | 757 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 922 / 1,037 ms |
| First token, median | 757 ms |
| Output tokens per second, median | 11.7 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 30.8 / 31.6 °C |
| Charging | yes |
