# 20261225-165524-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 228 |
| Cases passed (facts kept, nothing forbidden) | 219 of 228 |
| Exact match with expected text | 165 of 228 |
| Character error rate vs expected, mean | 4.8% |
| Passed by kind | all-caps 9/9, already-clean 3/3, clean 2/2, command 12/12, commands 1/1, edit 11/12, emoji 6/6, fillers 22/22, formatting 7/7, instruction 15/15, list 14/14, long 3/3, not-a-command 4/4, not-a-correction 6/6, not-a-list 9/9, not-a-mark 9/9, not-all-caps 3/3, numbers 18/20, punctuation 6/6, self-correction 28/33, single-line 4/4, spoken-mark 16/16, terms 2/2, vocabulary 9/10 |
| Failed cases | op06, oc05, oc08, oc09, op12, z07, z20, w04, long12 |
| Before the drift guard | 217 passed; it kept the raw text for oc08 (half_taken_back), oc09 (lost), i01 (lost), s07 (lost), z07 (half_taken_back), z18 (changed), e02 (name), sl06 (half_taken_back), sn19 (changed) |
| Load | 3,853 ms |
| First call (warm-up) | 1,419 ms |
| Peak memory (RSS) | 1,090 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 760 / 1,082 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 36.1 / 36.3 °C |
| Charging | no |
