# 20261220-162848-cleanup-litertlm-gpu-wrapdictation

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Qwen3.5-2B_int8_gpu_composite_v0200.litertlm`, options `{'wrap': 'dictation'}`, requested backend `gpu`, used `gpu`. Qwen3.5-2B_int8_gpu_composite_v0200.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 23 of 30 |
| Exact match with expected text | 13 of 30 |
| Character error rate vs expected, mean | 9.8% |
| Passed by kind | already-clean 1/1, fillers 5/6, formatting 3/4, instruction 3/3, numbers 2/3, punctuation 5/5, self-correction 2/6, terms 2/2 |
| Failed cases | f05, c01, c03, c04, c05, l02, n02 |
| Load | 12,923 ms |
| First call (warm-up) | 2,452 ms |
| Peak memory (RSS) | 1,580 MB |
| Graphics memory | 73 MB |
| Time per case, median / 90th percentile | 1,845 / 2,103 ms |
| First token, median | 1,214 ms |
| Output tokens per second, median | 6.5 |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 29.9 / 30.8 °C |
| Charging | yes |
