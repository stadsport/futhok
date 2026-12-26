# 20261220-161135-cleanup-litertlm-gpu

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{}`, requested backend `gpu`, used `gpu`. gemma-4-E2B-it.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 23 of 30 |
| Exact match with expected text | 13 of 30 |
| Character error rate vs expected, mean | 50.0% |
| Passed by kind | already-clean 1/1, fillers 5/6, formatting 3/4, instruction 1/3, numbers 2/3, punctuation 5/5, self-correction 4/6, terms 2/2 |
| Failed cases | f05, c02, c04, l04, n01, i01, i02 |
| Load | 11,592 ms |
| First call (warm-up) | 999 ms |
| Peak memory (RSS) | 768 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 666 / 1,233 ms |
| First token, median | 276 ms |
| Output tokens per second, median | 17.1 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 31.9 / 31.9 °C |
| Charging | yes |
