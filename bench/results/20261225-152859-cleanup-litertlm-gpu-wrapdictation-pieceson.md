# 20261225-152859-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 28 |
| Cases passed (facts kept, nothing forbidden) | 18 of 28 |
| Exact match with expected text | 14 of 28 |
| Character error rate vs expected, mean | 33.9% |
| Passed by kind | command 5/5, not-a-command 1/1, not-a-correction 1/1, numbers 5/10, self-correction 6/11 |
| Failed cases | op02, op04, op05, op06, op09, oc03, oc04, oc05, oc08, oc09 |
| Before the drift guard | 18 passed; it kept the raw text for none |
| Load | 3,860 ms |
| First call (warm-up) | 1,194 ms |
| Peak memory (RSS) | 870 MB |
| Graphics memory | 48 MB |
| Time per case, median / 90th percentile | 912 / 1,072 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 30.3 / 30.3 °C |
| Charging | no |
