# 20261221-201821-stt-parakeet-cpu-streamrealtime-tail0

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime', 'tail': '0'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 50 |
| Word error rate, all | 4.6% |
| Word error rate, mine | 3.9% |
| Word error rate, mine-2 | 4.9% |
| Load | 446 ms |
| First call (warm-up) | 619 ms |
| Peak memory (RSS) | 899 MB |
| Graphics memory | 72 MB |
| Clips with partial text before the final | 50 of 50 |
| Start of speech to first partial text, median / 90th percentile / max | 644 / 1,057 / 1,744 ms |
| End of speech to final text, median / 90th percentile / max | 1,088 / 1,668 / 2,176 ms |
| Stop to final text, median / 90th percentile | 628 / 945 ms |
| Thermal status before / after (0 = none) | 1 / 2 |
| Battery temperature before / after | 35.4 / 36.1 °C |
| Charging | yes |
