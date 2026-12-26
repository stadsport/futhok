# 20261221-211021-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 86 |
| Cases passed (facts kept, nothing forbidden) | 67 of 86 |
| Exact match with expected text | 50 of 86 |
| Character error rate vs expected, mean | 8.2% |
| Passed by kind | already-clean 3/3, command 2/5, fillers 15/16, formatting 4/6, instruction 9/9, long 3/3, not-a-command 2/2, not-a-correction 3/3, numbers 6/6, punctuation 6/6, self-correction 8/13, single-line 1/4, terms 2/2, vocabulary 3/8 |
| Failed cases | c02, c03, l02, r06, r08, r11, r26, r31, r49, s02, s04, k01, k03, v01, v02, v03, q01, q02, q04 |
| Load | 9,468 ms |
| First call (warm-up) | 1,329 ms |
| Peak memory (RSS) | 871 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 888 / 1,378 ms |
| First token, median | 481 ms |
| Output tokens per second, median | 15.1 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 30.9 / 31 °C |
| Charging | no |
