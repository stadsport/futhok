# 20261225-001726-stt-parakeet-cpu-streamrealtime

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 60 |
| Word error rate, all | 2.6% |
| Word error rate, fleurs-es | 2.6% |
| Word error rate, fleurs-es, accents not counted | 2.4% |
| Load | 279 ms |
| First call (warm-up) | 725 ms |
| Peak memory (RSS) | 1,124 MB |
| Graphics memory | 47 MB |
| Clips with partial text before the final | 60 of 60 |
| Start of speech to first partial text, median / 90th percentile / max | 705 / 944 / 1,076 ms |
| End of speech to final text, median / 90th percentile / max | 1,328 / 2,247 / 3,920 ms |
| Stop to final text, median / 90th percentile | 56 / 434 ms |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 34.9 / 33.6 °C |
| Charging | no |
