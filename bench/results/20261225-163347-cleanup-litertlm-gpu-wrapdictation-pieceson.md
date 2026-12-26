# 20261225-163347-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 53 |
| Cases passed (facts kept, nothing forbidden) | 23 of 53 |
| Exact match with expected text | 19 of 53 |
| Character error rate vs expected, mean | 28.9% |
| Passed by kind | all-caps 0/8, list 0/12, not-a-list 7/7, not-a-mark 9/9, not-all-caps 2/3, spoken-mark 5/14 |
| Failed cases | sl01, sl02, sl03, sl04, sl05, sl06, sl07, sl08, sl09, sl10, sl11, sl12, sp01, sp03, sp05, sp06, sp07, sp08, sp10, sp11, sp12, sc01, sc02, sc03, sc04, sc05, sc06, sc07, sc08, sn19 |
| Before the drift guard | 27 passed; it kept the raw text for sl06 (half_taken_back), sp01 (lost), sp05 (lost), sp11 (lost), sp12 (lost) |
| Load | 3,801 ms |
| First call (warm-up) | 1,257 ms |
| Peak memory (RSS) | 927 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 782 / 880 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 31.8 / 30.9 °C |
| Charging | no |
