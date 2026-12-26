# 20261220-160912-cleanup-litertlm-cpu

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{}`, requested backend `cpu`, used `cpu`. gemma-4-E2B-it.litertlm; 4 cpu threads, greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 23 of 30 |
| Exact match with expected text | 12 of 30 |
| Character error rate vs expected, mean | 52.5% |
| Passed by kind | already-clean 1/1, fillers 5/6, formatting 4/4, instruction 0/3, numbers 2/3, punctuation 5/5, self-correction 4/6, terms 2/2 |
| Failed cases | f05, c02, c04, n01, i01, i02, i03 |
| Load | 2,120 ms |
| First call (warm-up) | 1,003 ms |
| Peak memory (RSS) | 2,193 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 1,367 / 1,696 ms |
| First token, median | 978 ms |
| Output tokens per second, median | 8.9 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 32.6 / 31.9 °C |
| Charging | yes |
