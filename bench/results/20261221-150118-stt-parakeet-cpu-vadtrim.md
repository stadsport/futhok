# 20261221-150118-stt-parakeet-cpu-vadtrim

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'vad': 'trim'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.8% |
| Word error rate, librispeech-clean | 2.0% |
| Word error rate, librispeech-other | 7.6% |
| Word error rate, librispeech-noisy | 2.0% |
| Word error rate, mine | 3.1% |
| Load | 267 ms |
| First call (warm-up) | 513 ms |
| Peak memory (RSS) | 1,174 MB |
| Graphics memory | 47 MB |
| Real-time factor, median (lower is faster) | 0.127 |
| Time per clip, median / 90th percentile | 576 / 1,334 ms |
| First partial text (first window), median | 330 ms |
| End of speech to final text, median / 90th percentile | 324 / 361 ms |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 30.8 / 31.4 °C |
| Charging | no |
