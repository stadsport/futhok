# 20261220-161253-cleanup-litertlm-gpu

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Qwen3.5-2B_int8_gpu_composite_v0200.litertlm`, options `{}`, requested backend `gpu`, used `gpu`. Qwen3.5-2B_int8_gpu_composite_v0200.litertlm; greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 21 of 30 |
| Exact match with expected text | 12 of 30 |
| Character error rate vs expected, mean | 44.3% |
| Passed by kind | already-clean 1/1, fillers 6/6, formatting 2/4, instruction 1/3, numbers 1/3, punctuation 5/5, self-correction 3/6, terms 2/2 |
| Failed cases | c02, c03, c04, l02, l04, n01, n02, i01, i02 |
| Load | 23,161 ms |
| First call (warm-up) | 1,570 ms |
| Peak memory (RSS) | 1,483 MB |
| Graphics memory | 72 MB |
| Time per case, median / 90th percentile | 1,330 / 1,549 ms |
| First token, median | 741 ms |
| Output tokens per second, median | 9.0 |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 31.8 / 31.4 °C |
| Charging | yes |
