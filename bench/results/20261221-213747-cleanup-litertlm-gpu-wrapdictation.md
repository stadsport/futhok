# 20261221-213747-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 86 |
| Cases passed (facts kept, nothing forbidden) | 83 of 86 |
| Exact match with expected text | 59 of 86 |
| Character error rate vs expected, mean | 4.2% |
| Passed by kind | already-clean 3/3, command 5/5, fillers 16/16, formatting 6/6, instruction 9/9, long 3/3, not-a-command 2/2, not-a-correction 3/3, numbers 6/6, punctuation 6/6, self-correction 13/13, single-line 4/4, terms 2/2, vocabulary 5/8 |
| Failed cases | r31, v02, v03 |
| Before the drift guard | 82 passed; it kept the raw text for i01 |
| Load | 3,059 ms |
| First call (warm-up) | 794 ms |
| Peak memory (RSS) | 881 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 1,144 / 1,617 ms |
| First token, median | 646 ms |
| Output tokens per second, median | 11.4 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 34.9 / 35.9 °C |
| Charging | yes |
