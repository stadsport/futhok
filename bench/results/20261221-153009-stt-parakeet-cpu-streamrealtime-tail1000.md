# 20261221-153009-stt-parakeet-cpu-streamrealtime-tail1000

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime', 'tail': '1000'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 3.3% |
| Word error rate, librispeech-clean | 1.2% |
| Word error rate, librispeech-other | 6.0% |
| Word error rate, librispeech-noisy | 1.3% |
| Word error rate, mine | 3.9% |
| Load | 368 ms |
| First call (warm-up) | 627 ms |
| Peak memory (RSS) | 1,061 MB |
| Graphics memory | 47 MB |
| Clips with partial text before the final | 60 of 60 |
| Start of speech to first partial text, median / 90th percentile / max | 606 / 1,178 / 1,776 ms |
| End of speech to final text, median / 90th percentile / max | 1,420 / 1,736 / 2,007 ms |
| Stop to final text, median / 90th percentile | 50 / 418 ms |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 34.8 / 35.6 °C |
| Charging | no |
