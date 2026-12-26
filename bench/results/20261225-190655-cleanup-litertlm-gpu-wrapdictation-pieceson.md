# 20261225-190655-cleanup-litertlm-gpu-wrapdictation-pieceson

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `gemma-4-E2B-it.litertlm`, options `{'wrap': 'dictation', 'pieces': 'on'}`, requested backend `gpu`, used `gpu`. greedy, thinking off, speculative

| Measure | Value |
| --- | --- |
| Items | 235 |
| Cases passed (facts kept, nothing forbidden) | 223 of 235 |
| Exact match with expected text | 164 of 235 |
| Character error rate vs expected, mean | 5.5% |
| Passed by kind | all-caps 9/9, already-clean 3/3, clean 2/2, command 12/12, commands 1/1, edit 10/12, emoji 6/6, fillers 22/22, formatting 7/7, instruction 15/15, list 16/16, long 3/3, not-a-command 4/4, not-a-correction 6/6, not-a-list 11/11, not-a-mark 10/10, not-all-caps 3/3, numbers 17/20, punctuation 6/6, self-correction 27/33, single-line 4/4, spoken-mark 18/18, terms 2/2, vocabulary 9/10 |
| Failed cases | s04, z07, z20, w04, w09, long12, op05, op06, oc05, oc08, oc09, op12 |
| Before the drift guard | 223 passed; it kept the raw text for i01 (lost), z07 (half_taken_back), z18 (changed), e02 (name), oc08 (half_taken_back), oc09 (lost) |
| Load | 4,254 ms |
| First call (warm-up) | 1,244 ms |
| Peak memory (RSS) | 1,005 MB |
| Graphics memory | 47 MB |
| Time per case, median / 90th percentile | 832 / 1,048 ms |
| First token, median | – |
| Output tokens per second, median | – |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 28.4 / 32.4 °C |
| Charging | no |
| Warning | the app was off the screen for 53.8 s of the run, so timings may be slowed |
