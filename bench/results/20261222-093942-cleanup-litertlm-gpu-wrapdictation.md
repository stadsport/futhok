# 20261222-093942-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 38 |
| Cases passed (facts kept, nothing forbidden) | 36 of 38 |
| Exact match with expected text | 26 of 38 |
| Character error rate vs expected, mean | 8.0% |
| Passed by kind | command 2/2, edit 11/12, emoji 6/6, fillers 3/3, formatting 1/1, instruction 4/4, not-a-command 1/1, not-a-correction 2/2, numbers 1/1, self-correction 4/4, vocabulary 1/2 |
| Failed cases | z20, w09 |
| Before the drift guard | 35 passed; it kept the raw text for z18 |
| Load | 2,692 ms |
| First call (warm-up) | 864 ms |
| Peak memory (RSS) | 896 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 655 / 1,064 ms |
| First token, median | 382 ms |
| Output tokens per second, median | 17.0 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 27.7 / 28.6 °C |
| Charging | no |
