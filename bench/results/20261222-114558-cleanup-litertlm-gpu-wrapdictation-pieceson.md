# 20261222-114558-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 86 |
| Cases passed (facts kept, nothing forbidden) | 86 of 86 |
| Exact match with expected text | 64 of 86 |
| Character error rate vs expected, mean | 2.8% |
| Passed by kind | already-clean 3/3, command 5/5, fillers 16/16, formatting 6/6, instruction 9/9, long 3/3, not-a-command 2/2, not-a-correction 3/3, numbers 6/6, punctuation 6/6, self-correction 13/13, single-line 4/4, terms 2/2, vocabulary 8/8 |
| Failed cases | none |
| Before the drift guard | 86 passed; it kept the raw text for none |
| Load | 4,643 ms |
| First call (warm-up) | 1,348 ms |
| Peak memory (RSS) | 1,006 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 932 / 1,227 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.5 / 36.1 °C |
| Charging | no |
