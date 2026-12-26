# 20261221-201150-stt-parakeet-cpu-windowsdump

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'windows': 'dump'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.6% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 5.0% |
| Load | 285 ms |
| First call (warm-up) | 510 ms |
| Peak memory (RSS) | 1,168 MB |
| Graphics memory | 72 MB |
| Real-time factor, median (lower is faster) | 0.101 |
| Time per clip, median / 90th percentile | 428 / 1,252 ms |
| First partial text (first window), median | 403 ms |
| End of speech to final text, median / 90th percentile | 394 / 428 ms |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 34.9 / 34.9 °C |
| Charging | yes |
