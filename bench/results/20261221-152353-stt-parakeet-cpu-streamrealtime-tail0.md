# 20261221-152353-stt-parakeet-cpu-streamrealtime-tail0

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime', 'tail': '0'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.3% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 3.9% |
| Load | 284 ms |
| First call (warm-up) | 512 ms |
| Peak memory (RSS) | 1,062 MB |
| Graphics memory | 47 MB |
| Clips with partial text before the final | 60 of 60 |
| Start of speech to first partial text, median / 90th percentile / max | 579 / 1,081 / 1,209 ms |
| End of speech to final text, median / 90th percentile / max | 825 / 1,136 / 1,603 ms |
| Stop to final text, median / 90th percentile | 519 / 715 ms |
| Thermal status before / after (0 = none) | 0 / 1 |
| Battery temperature before / after | 33.5 / 34.8 °C |
| Charging | no |
| Warning | the app was off the screen for 3.9 s of the run, so timings may be slowed |
