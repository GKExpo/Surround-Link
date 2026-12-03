# SurroundLink Test Results

## Automated Unit & Integration Tests (v0.2.1)
| Suite | Command | Result | Scope |
|---|---|---|---|
| Python host & TLS tests | `python -m unittest discover -s tests -v` | **9/9 Passed** (`0.299 s`) | Stereo ambience `(L-R)/2`, DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), mute gain ramping, test chime synthesis, RMS metering, UTF-8 BOM + desktop commands (`DELAY -250`), header validation, token auth, live TLS 1001-frame loopback resync |
| Android wire & audio engine JVM tests | `.\tests\android-wire.ps1` | **Passed** | `WireTest` (header bounds, wraparound, EOF, clock offset math) + `AudioEngineTest` (`PcmRingBuffer` 3x wraparound, overflow bounding, underrun concealment/fade recovery, `DelayController` `+150/+300/+500/-50/-150/-200/-500 ms` clamping, rapid sweeps, PI drift convergence, clock outlier rejection, `Automatic` jitter adaptation) |

## Packaging & Binary Verification (v0.2.1)
| Artifact | Build Command | Size | Verification |
|---|---|---|---|
| `windows/build/product/SurroundLink.exe` | `.\windows\package.ps1` | `92,672` bytes | Compiled `.NET Framework 4.8` x64 WPF |
| `windows/build/distribution/SurroundLink-Windows-x64.zip` | `.\windows\package.ps1` | `14,410,492` bytes | Standalone portable archive with bundled CPython 3.11.9 & OpenSSL |
| `windows/build/distribution/SurroundLink-Setup-x64.exe` | `.\windows\package.ps1` | `13,200,925` bytes | Inno Setup 6 per-user installer (`NotSigned`) |
| `android/build/SurroundLink-Android-debug.apk` | `.\android\build.ps1` | `22,941,990+` bytes | Gradle 8.13 / AGP 8.9.1 (`versionCode=3`, `versionName=0.2.1`), `apksigner verify` passed, installed on Galaxy `SM-A166P` |

## Hardware Delay Sweep (Dell G15 5530 <-> Galaxy SM-A166P, Phone Hotspot)
- **Test Duration:** ~90 s continuous 48 kHz encrypted `SL01` stream (`9,000` frames).
- **Tested Delays:** Initial `-150 ms` saved trim -> `+50` -> `+150` -> `+350` -> Reset `0` -> `-50` -> `-150` -> `-200` -> Reset `0` + live `Cinema` -> `Mirror` mode switch + `KEYCODE_SLEEP` screen-off + concurrent `TCP 443` internet.
- **Measured Galaxy Telemetry:**
  - `Underruns`: **0 (`0.0/min`)** across all delay transitions (compared to `2–21` underruns in v0.2.0 at fixed `0 ms`).
  - `Jitter`: `9–11 ms` (down from `13–16 ms` in v0.2.0).
  - `RTT`: `2.88 ms`.
  - `AudioTrack buffer`: `100 ms`; `Overflows`: `23` (from `-150 -> +350` sweep transitions); `Concealed`: `32` frames (startup prebuffer + reanchor transitions); `Drift`: `95 ppm` (`1.0001x`).
  - `Concurrent Internet (TCP 443)`: `True`.

## Sustained 10-Minute Streaming Run (Dell G15 5530 <-> Galaxy SM-A166P, Phone Hotspot)
- **Duration:** `9 min 59 s` continuous (`59,800` transmitted frames at `48 kHz`, `59` periodic resync boundaries, including `2 min` locked screen `18,000 -> 30,000` frames).
- **Measured Galaxy Telemetry:**
  - `Frames`: `59,735` · `Ring buffer`: `99/50 ms` · `Overflows`: `0`
  - `AudioTrack underruns`: **`0` (`0.0/min`)** · `Concealed`: `152` frames
  - `Drift`: `864 ppm` (`1.0009x`) · `RTT`: `2.47 ms` · `Jitter`: `9 ms`
