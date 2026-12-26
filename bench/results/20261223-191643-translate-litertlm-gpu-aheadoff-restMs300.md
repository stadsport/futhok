# 20261223-191643-translate-litertlm-gpu-aheadoff-restMs300

SM-F966U1 (SM8750), Android 17. Engine `litertlm`, model `Hy-MT2-1.8B_int8.litertlm`, options `{'ahead': 'off', 'restMs': '300'}`, requested backend `gpu`, used `gpu`. greedy, thinking off

| Measure | Value |
| --- | --- |
| Items | 126 |
| Names, numbers and links kept, nothing added | 125 of 126 |
| Failed cases | fr-en-04 |
| Likeness to our reference (chrF, 0 to 100), mean | 68.5 |
| By direction | en-es 77.8, es-en 73.5, en-fr 66.6, fr-en 62.7, en-zh 60.7, zh-en 70.4 |
| Load | 14,009 ms |
| First call (warm-up) | 1,407 ms |
| Peak memory (RSS) | 806 MB |
| Graphics memory | 47 MB |
| Time per message, median / 90th percentile / max | 644 / 1,035 / 3,982 ms |
| First words, median | 279 ms |
| Thermal status before / after (0 = none) | 0 / 0 |
| Battery temperature before / after | 27.4 / 30.9 °C |
| Charging | no |
