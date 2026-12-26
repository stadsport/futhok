# 20261222-113559-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 52 |
| Cases passed (facts kept, nothing forbidden) | 46 of 52 |
| Exact match with expected text | 31 of 52 |
| Character error rate vs expected, mean | 10.2% |
| Passed by kind | clean 2/2, command 1/2, commands 1/1, edit 11/12, emoji 6/6, fillers 6/6, formatting 1/1, instruction 6/6, not-a-command 1/1, not-a-correction 2/2, numbers 2/2, self-correction 6/9, vocabulary 1/2 |
| Failed cases | long04, long12, z07, z10, z20, w04 |
| Before the drift guard | 46 passed; it kept the raw text for none |
| Load | 3,390 ms |
| First call (warm-up) | 1,375 ms |
| Peak memory (RSS) | 948 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 904 / 1,149 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 36.2 / 36.2 °C |
| Charging | no |
