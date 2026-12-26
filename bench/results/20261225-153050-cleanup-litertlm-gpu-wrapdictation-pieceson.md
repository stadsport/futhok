# 20261225-153050-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 166 |
| Cases passed (facts kept, nothing forbidden) | 154 of 166 |
| Exact match with expected text | 112 of 166 |
| Character error rate vs expected, mean | 8.7% |
| Passed by kind | already-clean 3/3, clean 2/2, command 12/12, commands 1/1, edit 11/12, emoji 6/6, fillers 22/22, formatting 7/7, instruction 15/15, long 3/3, not-a-command 4/4, not-a-correction 6/6, numbers 13/18, punctuation 6/6, self-correction 28/33, single-line 4/4, terms 2/2, vocabulary 9/10 |
| Failed cases | op02, op04, op05, op06, op09, oc05, oc08, oc09, z07, z20, w04, long12 |
| Before the drift guard | 153 passed; it kept the raw text for op02 (digits), op04 (digits), op05 (digits), op09 (digits), oc08 (half_taken_back), oc09 (lost), i01 (lost), s07 (lost), z07 (half_taken_back), z18 (changed), e02 (name) |
| Load | 3,899 ms |
| First call (warm-up) | 1,395 ms |
| Peak memory (RSS) | 914 MB |
| Graphics memory | 15 MB |
| Time per case, median / 90th percentile | 731 / 1,054 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 2 |
| Battery temperature before / after | 30.3 / 33.2 °C |
| Charging | no |
