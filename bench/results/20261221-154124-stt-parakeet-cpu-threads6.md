# 20261221-154124-stt-parakeet-cpu-threads6

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'threads': '6'}`, requested backend `cpu`, used `cpu`. 6 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 35 |
| Word error rate, all | 3.1% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, mine | 5.0% |
| Load | 376 ms |
| First call (warm-up) | 830 ms |
| Peak memory (RSS) | 1,171 MB |
| Graphics memory | 47 MB |
| Real-time factor, median (lower is faster) | 0.089 |
| Time per clip, median / 90th percentile | 363 / 719 ms |
| First partial text (first window), median | 347 ms |
| End of speech to final text, median / 90th percentile | 347 / 375 ms |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.3 / 35.3 °C |
| Charging | no |
