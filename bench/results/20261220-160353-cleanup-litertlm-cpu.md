# 20261220-160353-cleanup-litertlm-cpu

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Qwen3.5-0.8B_mixed48_h1024.litertlm`, options `{}`, requested backend `cpu`, used `cpu`. Qwen3.5-0.8B_mixed48_h1024.litertlm; 4 cpu threads, greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 15 of 30 |
| Exact match with expected text | 2 of 30 |
| Character error rate vs expected, mean | 116.1% |
| Passed by kind | already-clean 1/1, fillers 3/6, formatting 3/4, instruction 0/3, numbers 1/3, punctuation 4/5, self-correction 1/6, terms 2/2 |
| Failed cases | f01, f02, f05, c01, c02, c03, c04, c05, p04, l02, n01, n02, i01, i02, i03 |
| Load | 1,317 ms |
| First call (warm-up) | 1,640 ms |
| Peak memory (RSS) | 1,343 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 1,544 / 2,052 ms |
| First token, median | 1,277 ms |
| Output tokens per second, median | 7.9 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.2 / 35.7 °C |
| Charging | yes |
