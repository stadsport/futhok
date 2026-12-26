# 20261221-151640-stt-parakeet-cpu-streamrealtime

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.3% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 3.9% |
| Load | 283 ms |
| First call (warm-up) | 841 ms |
| Peak memory (RSS) | 1,015 MB |
| Graphics memory | 47 MB |
| Clips with partial text before the final | 60 of 60 |
| Start of speech to first partial text, median / 90th percentile / max | 558 / 1,065 / 1,107 ms |
| End of speech to final text, median / 90th percentile / max | 830 / 1,133 / 1,307 ms |
| Stop to final text, median / 90th percentile | 474 / 688 ms |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 32.4 / 33.5 °C |
| Charging | no |
