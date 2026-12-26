# 20261222-110321-cleanup-litertlm-gpu-wrapdictation-aheadeach-speculativeon-restMs2000

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'ahead': 'each', 'speculative': 'on', 'restMs': '2000'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 7 |
| Cases passed (facts kept, nothing forbidden) | 7 of 7 |
| Exact match with expected text | 2 of 7 |
| Character error rate vs expected, mean | 2.1% |
| Passed by kind | commands 1/1, fillers 1/1, instruction 1/1, self-correction 4/4 |
| Failed cases | none |
| Before the drift guard | 7 passed; it kept the raw text for none |
| Load | 3,646 ms |
| First call (warm-up) | 1,584 ms |
| Peak memory (RSS) | 884 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 951 / 1,014 ms |
| First token, median | 246 ms |
| Output tokens per second, median | 12.6 |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 39.2 / 39.2 °C |
| Charging | yes |
