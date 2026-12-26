# 20261222-074218-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 26 |
| Cases passed (facts kept, nothing forbidden) | 25 of 26 |
| Exact match with expected text | 18 of 26 |
| Character error rate vs expected, mean | 7.7% |
| Passed by kind | command 2/2, emoji 6/6, fillers 3/3, formatting 1/1, instruction 4/4, not-a-command 1/1, not-a-correction 2/2, numbers 1/1, self-correction 4/4, vocabulary 1/2 |
| Failed cases | z20 |
| Before the drift guard | 24 passed; it kept the raw text for z18 |
| Load | 2,870 ms |
| First call (warm-up) | 1,188 ms |
| Peak memory (RSS) | 873 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 760 / 910 ms |
| First token, median | 470 ms |
| Output tokens per second, median | 14.5 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 38.7 / 38.7 °C |
| Charging | yes |
