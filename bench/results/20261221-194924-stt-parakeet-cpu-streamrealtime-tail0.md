# 20261221-194924-stt-parakeet-cpu-streamrealtime-tail0

SM-F966U1 (SM8750), Android 17. Engine `parakeet`, model `parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite, tokenizer.json`, options `{'stream': 'realtime', 'tail': '0'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, 5 s windows every 2.5 s, short windows padded with silence

| Measure | Value |
| --- | --- |
| Items | 50 |
| Word error rate, all | 7.5% |
| Word error rate, mine | 3.9% |
| Word error rate, mine-2 | 9.1% |
| Load | 326 ms |
| First call (warm-up) | 785 ms |
| Peak memory (RSS) | 896 MB |
| Graphics memory | 72 MB |
| Clips with partial text before the final | 50 of 50 |
| Start of speech to first partial text, median / 90th percentile / max | 600 / 964 / 1,819 ms |
| End of speech to final text, median / 90th percentile / max | 1,056 / 1,552 / 1,998 ms |
| Stop to final text, median / 90th percentile | 562 / 867 ms |
| Thermal status before / after (0 = none) | 0 / 2 |
| Battery temperature before / after | 32.9 / 34.8 °C |
| Charging | yes |
