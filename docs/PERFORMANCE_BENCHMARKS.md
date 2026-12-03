# SurroundLink Performance Benchmarks

All hardware measurements below were collected between the **Dell G15 5530** (Windows 11 x64, Intel AX201) and **Samsung Galaxy A16 5G (`SM-A166P`)** (Android 16) over router-free **Android Phone Hotspot** at `48,000 Hz` mono PCM16 (`SL01` over `TLS 1.2+` TCP `47832`).

## 1. Before vs. After Audio Stability Fix (v0.2.0 vs. v0.2.1)

| Metric | v0.2.0 (Coupled Thread) | v0.2.1 (Decoupled Ring Buffer) | Notes |
|---|---|---|---|
| **AudioTrack buffer size** | `100 ms` (`9,600` bytes) | `100 ms` (`AudioTrack`) + `2,000 ms` `PcmRingBuffer` | Decoupled worker feeds fixed 10 ms `short[]` blocks |
| **Interarrival jitter (48 kHz)** | `13–16 ms` | `9–11 ms` | `Capture.cs` `timeBeginPeriod(1)` + sample timestamps |
| **Clock probe RTT** | `1.5–1.67 ms` | `2.47–2.88 ms` | Outlier rejection (`> 40 ms`) + EMA filtering |
| **AudioTrack underruns (short run)** | `2–21` (even at fixed `0 ms`) | **`0` (`0.0/min`)** across `9,000`-frame delay sweep | Startup prebuffering + urgent audio thread |
| **`+150 ms` to `+350 ms` delay** | Continuous stuttering / starvation | **`0` underruns**, smooth `Buffer 227/152 -> 430/355 ms` | Accumulates in `PcmRingBuffer` without blocking net RX |
| **`-150 ms` to `-200 ms` delay** | Hard drop cliff (`wait < -100 ms`) & stutter | **`0` underruns**, clamped safely to `-25..-55 ms` (`25 ms` floor) | Displays `Effective` delay and clamp explanation |
| **Clock drift compensation** | Abrupt `PlaybackParams` on 1000-frame probe | Smooth PI occupancy stabilizer (`95–864 ppm` measured) | Fractional linear resampling in `PcmRingBuffer` |

## 2. Sustained 10-Minute Streaming Benchmark (v0.2.1)
- **Test Window:** `21:54:08` -> `22:04:07` (`9 min 59 s` continuous, `59,800` frames at `48,000 Hz`, crossing `59` periodic 1000-frame resync boundaries).
- **Screen-Off Window Included:** `21:57:09` (`18,000` frames) -> `21:59:09` (`30,000` frames) — `12,000` continuous frames processed with display locked (`KEYCODE_SLEEP`).
- **Final Galaxy `SM-A166P` Telemetry (`Settings -> Diagnostics`):**
  - `State`: `Playing · Stability: Automatic`
  - `Transport`: `TLS 1.2+ / TCP SL01 · AudioTrack buffer: 100 ms`
  - `Frames received`: `59,735`
  - `Ring buffer`: `99 / 50 ms` (`Overflows: 0`)
  - `AudioTrack underruns`: **`0` (`0.0/min`)**
  - `Concealed frames`: `152` (prebuffering + transient concealment with fade-out/fade-in)
  - `Drift correction`: `864 ppm` (`1.0009x`)
  - `RTT`: `2.47 ms` · `Jitter`: `9 ms`
