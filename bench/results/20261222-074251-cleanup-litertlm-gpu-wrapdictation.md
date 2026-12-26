# 20261222-074251-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 86 |
| Cases passed (facts kept, nothing forbidden) | 86 of 86 |
| Exact match with expected text | 62 of 86 |
| Character error rate vs expected, mean | 2.6% |
| Passed by kind | already-clean 3/3, command 5/5, fillers 16/16, formatting 6/6, instruction 9/9, long 3/3, not-a-command 2/2, not-a-correction 3/3, numbers 6/6, punctuation 6/6, self-correction 13/13, single-line 4/4, terms 2/2, vocabulary 8/8 |
| Failed cases | none |
| Before the drift guard | 85 passed; it kept the raw text for i01 |
| Load | 3,209 ms |
| First call (warm-up) | 975 ms |
| Peak memory (RSS) | 933 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 1,350 / 1,999 ms |
| First token, median | 733 ms |
| Output tokens per second, median | 10.5 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 38.7 / 38.9 °C |
| Charging | no |
| Warning | the app was off the screen for 1.1 s of the run, so timings may be slowed |
