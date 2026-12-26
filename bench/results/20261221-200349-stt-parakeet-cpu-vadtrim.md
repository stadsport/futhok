# 20261221-200349-stt-parakeet-cpu-vadtrim

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'vad': 'trim'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 30 |
| Word error rate, all | 9.1% |
| Word error rate, mine-2 | 9.1% |
| Load | 1,740 ms |
| First call (warm-up) | 674 ms |
| Peak memory (RSS) | 1,008 MB |
| Graphics memory | 72 MB |
| Real-time factor, median (lower is faster) | 0.169 |
| Time per clip, median / 90th percentile | 774 / 2,818 ms |
| First partial text (first window), median | 450 ms |
| End of speech to final text, median / 90th percentile | 423 / 472 ms |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 34.9 / 34.9 °C |
| Charging | yes |
