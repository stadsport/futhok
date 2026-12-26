# 20261221-200934-stt-parakeet-cpu-vadtrim-windowsdump

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'vad': 'trim', 'windows': 'dump'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 30 |
| Word error rate, all | 9.1% |
| Word error rate, mine-2 | 9.1% |
| Load | 370 ms |
| First call (warm-up) | 640 ms |
| Peak memory (RSS) | 1,172 MB |
| Graphics memory | 72 MB |
| Real-time factor, median (lower is faster) | 0.161 |
| Time per clip, median / 90th percentile | 682 / 2,736 ms |
| First partial text (first window), median | 396 ms |
| End of speech to final text, median / 90th percentile | 388 / 439 ms |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.1 / 35.1 °C |
| Charging | yes |
