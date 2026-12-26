# 20261221-201408-stt-parakeet-cpu-vadtrim-windowsdump

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'vad': 'trim', 'windows': 'dump'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.3% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 3.9% |
| Load | 277 ms |
| First call (warm-up) | 646 ms |
| Peak memory (RSS) | 1,171 MB |
| Graphics memory | 72 MB |
| Real-time factor, median (lower is faster) | 0.183 |
| Time per clip, median / 90th percentile | 842 / 1,793 ms |
| First partial text (first window), median | 414 ms |
| End of speech to final text, median / 90th percentile | 404 / 557 ms |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.3 / 35.3 °C |
| Charging | yes |
