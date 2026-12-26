# 20261221-135757-cleanup-litertlm-cpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 29 of 30 |
| Exact match with expected text | 19 of 30 |
| Character error rate vs expected, mean | 8.7% |
| Passed by kind | already-clean 1/1, fillers 6/6, formatting 4/4, instruction 3/3, numbers 3/3, punctuation 5/5, self-correction 5/6, terms 2/2 |
| Failed cases | c02 |
| Load | 1,870 ms |
| First call (warm-up) | 1,200 ms |
| Peak memory (RSS) | 2,162 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 2,100 / 2,313 ms |
| First token, median | 1,646 ms |
| Output tokens per second, median | 5.8 |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 30.7 / 31.9 °C |
| Charging | no |
