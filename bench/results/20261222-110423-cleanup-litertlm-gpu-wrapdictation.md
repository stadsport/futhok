# 20261222-110423-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 52 |
| Cases passed (facts kept, nothing forbidden) | 48 of 52 |
| Exact match with expected text | 32 of 52 |
| Character error rate vs expected, mean | 9.6% |
| Passed by kind | clean 2/2, command 2/2, commands 1/1, edit 11/12, emoji 6/6, fillers 6/6, formatting 1/1, instruction 6/6, not-a-command 1/1, not-a-correction 2/2, numbers 2/2, self-correction 7/9, vocabulary 1/2 |
| Failed cases | long12, z07, z20, w04 |
| Before the drift guard | 47 passed; it kept the raw text for z07, z18 |
| Load | 2,982 ms |
| First call (warm-up) | 1,235 ms |
| Peak memory (RSS) | 989 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 1,008 / 1,698 ms |
| First token, median | 767 ms |
| Output tokens per second, median | 5.0 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 39.2 / 39.6 °C |
| Charging | yes |
