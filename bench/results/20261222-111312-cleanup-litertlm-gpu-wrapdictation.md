# 20261222-111312-cleanup-litertlm-gpu-wrapdictation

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
| Load | 3,890 ms |
| First call (warm-up) | 2,154 ms |
| Peak memory (RSS) | 974 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 1,498 / 1,797 ms |
| First token, median | 991 ms |
| Output tokens per second, median | 3.6 |
| Thermal status before / after (0 = none) | 2 / 2 |
| Battery temperature before / after | 40.8 / 40.8 °C |
| Charging | yes |
