# 20261221-195600-stt-phonon-cpu-streamrealtime-tail0

SM-F966U1 (SM8750), Android 17. Engine `phonon`, model `phonon25en_encoder_i8.tflite, phonon25en_mel_5s.tflite, phonon25en_mel_10s.tflite, phonon25en_mel_15s.tflite, phonon25en_decoder_i8.tflite, tokenizer.json`, options `{'stream': 'realtime', 'tail': '0'}`, requested backend `cpu`, used `cpu`. 4 cpu threads, windows 5/10/15 s

| Measure | Value |
| --- | --- |
| Items | 50 |
| Word error rate, all | 6.6% |
| Word error rate, mine | 8.9% |
| Word error rate, mine-2 | 5.6% |
| Load | 760 ms |
| First call (warm-up) | 498 ms |
| Peak memory (RSS) | 1,623 MB |
| Graphics memory | 72 MB |
| Clips with partial text before the final | 0 of 50 |
| Start of speech to first partial text, median / 90th percentile / max | none |
| End of speech to final text, median / 90th percentile / max | 598 / 902 / 2,014 ms |
| Stop to final text, median / 90th percentile | 181 / 237 ms |
| Thermal status before / after (0 = none) | 1 / 1 |
| Battery temperature before / after | 34.7 / 34.3 °C |
| Charging | yes |
