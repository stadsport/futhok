# 20261225-162510-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 30 |
| Cases passed (facts kept, nothing forbidden) | 25 of 30 |
| Exact match with expected text | 20 of 30 |
| Character error rate vs expected, mean | 10.9% |
| Passed by kind | command 5/5, not-a-command 1/1, not-a-correction 1/1, numbers 10/12, self-correction 8/11 |
| Failed cases | op06, oc05, oc08, oc09, op12 |
| Before the drift guard | 27 passed; it kept the raw text for oc08 (half_taken_back), oc09 (lost) |
| Load | 3,754 ms |
| First call (warm-up) | 1,723 ms |
| Peak memory (RSS) | 898 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 801 / 1,145 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 32.1 / 32.3 °C |
| Charging | no |
