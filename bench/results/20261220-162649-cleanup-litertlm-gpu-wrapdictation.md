# 20261220-162649-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. gemma-4-E2B-it.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 29 of 30 |
| Exact match with expected text | 16 of 30 |
| Character error rate vs expected, mean | 9.3% |
| Passed by kind | already-clean 1/1, fillers 6/6, formatting 4/4, instruction 3/3, numbers 3/3, punctuation 5/5, self-correction 5/6, terms 2/2 |
| Failed cases | c02 |
| Load | 3,403 ms |
| First call (warm-up) | 1,105 ms |
| Peak memory (RSS) | 798 MB |
| Graphics memory | 73 MB |
| Time per case, median / 90th percentile | 630 / 903 ms |
| First token, median | 292 ms |
| Output tokens per second, median | 18.9 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 29.3 / 29.3 °C |
| Charging | yes |
