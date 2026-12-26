# Key haptics

FlowType clicks when a key goes down and again, lighter, when it comes back up
(`ime/src/main/java/dev/flowtype/ime/KeyHaptics.java`). The "Key click strength" setting picks
how strong; the system's touch feedback setting applies on top.

## How the effects were chosen (2026-12-20)
A throwaway app played each candidate six times on the Fold7 (SM-F966U1), lying flat on a table,
and logged the accelerometer (STMicro LSM6DSV, 471 Hz). Numbers are medians: the peak change in
acceleration, and how much of the vibration energy comes after 70 ms (a crisp click has little).
The noise floor was about 0.04 m/s². The phone's touch intensity was below maximum, so the
system scaled touch feedback by 0.71.

| Effect | Channel | Peak (m/s²) | After 70 ms |
| --- | --- | --- | --- |
| System key tap (upstream LatinIME; Samsung plays a 122 ms effect) | touch | 0.09 | 10% |
| Click primitive, full scale | touch | 0.09 | 8% |
| Tick primitive, full scale | touch | 0.05 | at the noise floor |
| Low tick primitive, full scale | touch | 0.07 | 19% |
| Click primitive, full scale | media | 0.21 | 2% |
| Click primitive, full scale | hardware feedback | 0.08 | 12% |
| Prebaked click | touch | 0.16 | 3% |
| Prebaked heavy click | touch | 0.25 | 2% |
| Prebaked heavy click | media | 0.27 | 1% |
| 12 ms pulse, full amplitude | touch | 0.24 | 5% |
| 20 ms pulse, full amplitude | media | 0.27 | 8% |
| Two click primitives | media | 0.19 | 3% |

- The touch intensity setting cuts the primitives far more than the prebaked effects: the click
  primitive loses more than half on the touch channel, the heavy click almost nothing.
- The prebaked heavy click is the strongest crisp effect and stays on the touch channel, so the
  user's system setting is still respected. Plain pulses are as strong but peak later and ring
  longer, so they feel rounder.

## The strength ladder
| Strength | Press | Release |
| --- | --- | --- |
| 70-100% (default 100%) | prebaked heavy click | prebaked click |
| 40-69% | prebaked click | click primitive |
| 10-39% | click primitive, scaled | tick primitive, same scale |

Motors without prebaked effects use the click and tick primitives scaled by the strength. A
custom vibration duration in LatinIME's advanced settings replaces all of this with a plain
vibration of that length.

## Held Backspace
Each deletion while Backspace is held plays the spacebar cursor's tick (the click primitive, scaled
by the strength), 20 a second after the first 0.4 s. It stops when there is nothing left to delete.
"Ticks while deleting", under Vibration, turns it off; it is on by default. It also plays with a fixed
vibration length, as that buzz would run together at this pace. Motors without the effects play the
system's clock tick.

## Timing
The phone's vibration log (`adb shell dumpsys vibrator_manager`) showed Samsung queuing a new
touch vibration behind the one still playing instead of replacing it. The heavy click counts as
about 115 ms, so a release asked for 35-55 ms after its press started 60-90 ms late, and in fast
typing some queued clicks were dropped as superseded. KeyHaptics now cancels its own previous
vibration before each click, so each starts when asked; the accelerometer showed the heavy
click's energy is almost all within the first 70 ms anyway.

