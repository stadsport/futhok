# 20261221-135723-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 29 of 30 |
| Exact match with expected text | 16 of 30 |
| Character error rate vs expected, mean | 9.3% |
| Passed by kind | already-clean 1/1, fillers 6/6, formatting 4/4, instruction 3/3, numbers 3/3, punctuation 5/5, self-correction 5/6, terms 2/2 |
| Failed cases | c02 |
| Load | 11,103 ms |
| First call (warm-up) | 1,408 ms |
| Peak memory (RSS) | 816 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 554 / 968 ms |
| First token, median | 292 ms |
| Output tokens per second, median | 21.0 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 30.2 / 30.7 °C |
| Charging | no |
