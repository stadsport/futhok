# 20261221-150033-stt-parakeet-cpu-vadoff

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'vad': 'off'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.6% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 5.0% |
| Load | 317 ms |
| First call (warm-up) | 861 ms |
| Peak memory (RSS) | 1,169 MB |
| Graphics memory | 47 MB |
| Real-time factor, median (lower is faster) | 0.080 |
| Time per clip, median / 90th percentile | 358 / 931 ms |
| First partial text (first window), median | 308 ms |
| End of speech to final text, median / 90th percentile | 296 / 344 ms |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 30.5 / 30.8 °C |
| Charging | no |
