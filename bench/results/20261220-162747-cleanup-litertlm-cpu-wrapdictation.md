# 20261220-162747-cleanup-litertlm-cpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation'}`, requested backend `cpu`, used `cpu`. gemma-4-E2B-it.litertlm; 4 cpu threads, greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 29 of 30 |
| Exact match with expected text | 19 of 30 |
| Character error rate vs expected, mean | 8.7% |
| Passed by kind | already-clean 1/1, fillers 6/6, formatting 4/4, instruction 3/3, numbers 3/3, punctuation 5/5, self-correction 5/6, terms 2/2 |
| Failed cases | c02 |
| Load | 353 ms |
| First call (warm-up) | 1,425 ms |
| Peak memory (RSS) | 1,426 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 2,018 / 2,210 ms |
| First token, median | 1,634 ms |
| Output tokens per second, median | 6.3 |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 29.3 / 29.9 °C |
| Charging | yes |
