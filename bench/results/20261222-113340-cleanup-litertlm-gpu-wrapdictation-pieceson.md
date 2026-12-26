# 20261222-113340-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 86 |
| Cases passed (facts kept, nothing forbidden) | 84 of 86 |
| Exact match with expected text | 62 of 86 |
| Character error rate vs expected, mean | 4.0% |
| Passed by kind | already-clean 3/3, command 5/5, fillers 16/16, formatting 6/6, instruction 9/9, long 3/3, not-a-command 2/2, not-a-correction 2/3, numbers 6/6, punctuation 6/6, self-correction 12/13, single-line 4/4, terms 2/2, vocabulary 8/8 |
| Failed cases | s04, s07 |
| Before the drift guard | 84 passed; it kept the raw text for none |
| Load | 3,774 ms |
| First call (warm-up) | 1,192 ms |
| Peak memory (RSS) | 973 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 906 / 1,161 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 37.2 / 36.2 °C |
| Charging | no |
