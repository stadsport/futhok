# 20261222-163137-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 138 |
| Cases passed (facts kept, nothing forbidden) | 134 of 138 |
| Exact match with expected text | 96 of 138 |
| Character error rate vs expected, mean | 5.4% |
| Passed by kind | already-clean 3/3, clean 2/2, command 7/7, commands 1/1, edit 11/12, emoji 6/6, fillers 22/22, formatting 7/7, instruction 15/15, long 3/3, not-a-command 3/3, not-a-correction 5/5, numbers 8/8, punctuation 6/6, self-correction 20/22, single-line 4/4, terms 2/2, vocabulary 9/10 |
| Failed cases | z07, z20, w04, long12 |
| Before the drift guard | 134 passed; it kept the raw text for none |
| Load | 3,974 ms |
| First call (warm-up) | 1,182 ms |
| Peak memory (RSS) | 989 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 676 / 1,067 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 36 / 36 °C |
| Charging | no |
