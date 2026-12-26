# 20261220-160728-cleanup-litertlm-gpu

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Qwen3.5-0.8B_mixed48_h1024.litertlm`, options `{}`, requested backend `gpu`, used `gpu`. Qwen3.5-0.8B_mixed48_h1024.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 14 of 30 |
| Exact match with expected text | 3 of 30 |
| Character error rate vs expected, mean | 103.1% |
| Passed by kind | already-clean 1/1, fillers 2/6, formatting 3/4, instruction 0/3, numbers 1/3, punctuation 4/5, self-correction 1/6, terms 2/2 |
| Failed cases | f01, f02, f04, f05, c01, c02, c03, c04, c05, p04, l02, n01, n02, i01, i02, i03 |
| Load | 4,506 ms |
| First call (warm-up) | 899 ms |
| Peak memory (RSS) | 650 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 860 / 1,122 ms |
| First token, median | 666 ms |
| Output tokens per second, median | 13.8 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.7 / 34.3 °C |
| Charging | yes |
