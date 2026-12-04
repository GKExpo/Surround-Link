# SurroundLink Real-Time Audio Engine (`v0.3.0`)

## 1. Overview
In `v0.2.1`, Windows WASAPI loopback + TCP streaming + `AudioTrack` default shared buffering introduced **~290 ms** of rear audio path latency (`244.2 ms` Android HAL alone), leaving smartphone rear speakers audibly behind laptop front speakers despite manual delay adjustments.

`v0.3.0` re-architects the entire signal chain around **native low-latency Windows capture/front rendering**, **encrypted real-time UDP (`SLU1`) / Opus**, **native C++/NDK Oboe/AAudio callback rendering**, and **bidirectional front/rear alignment**.

---

## 2. Complete 15-Stage End-to-End Latency Budget

| Stage | Component | `v0.2.1` Legacy Compat (`TCP + AudioTrack`) | Optimized `AudioTrack LowLatency` (`UDP 5 ms`) | `v0.3.0` Target (`Oboe/AAudio + UDP 5 ms`) |
|---:|---|---|---|---|
| 1 | Media / App Mix Output | ~5–10 ms | ~5–10 ms | ~5–10 ms |
| 2 | Virtual Audio / Endpoint Capture (`Capture.exe`) | `20 ms` buffer | `15 ms` buffer | `15 ms` buffer (`22 ms` Steam WASAPI period) |
| 3 | Windows Capture Queue (`host.py`) | up to `120 ms` cap (`10 ms` blk) | `40 ms` cap (`5 ms` blk) | `40 ms` cap (`5 ms` blk) |
| 4 | Windows DSP / Calibration Isolation | `< 0.5 ms` | `< 0.5 ms` | `< 0.5 ms` |
| 5 | Codec Encoding (`PCM16` / `Opus`) | `0.0 ms` (`PCM16`) | `0.0 ms` (`PCM16`) | `0.0 ms` (`PCM16`) / `2.5 ms` (`Opus Restricted LowDelay`) |
| 6 | AEAD Sealing / TLS Framing | `< 0.2 ms` (`TLS TCP`) | `< 0.2 ms` (`AES-256-GCM`) | `< 0.2 ms` (`AES-256-GCM`) |
| 7 | Network One-Way Transit (Hotspot) | `1–2 ms` (`RTT ~2.1 ms`) + TCP HOL risk | `~1.8 ms` (`RTT 3.5 ms`) | `~1.6–2.6 ms` (`RTT 3.3–5.2 ms`, zero HOL) |
| 8 | Android Socket RX & Replay Window | `10 ms` frame wait | `5 ms` frame wait | `5 ms` frame wait |
| 9 | Android Codec Decoding | `0.0 ms` (`PCM16`) | `0.0 ms` (`PCM16`) | `0.0 ms` / `< 0.1 ms` (`libopus 1.5.2`) |
| 10 | Jitter / Sync Ring Target (`OperatingMode`) | `70–80 ms` (`Compat` -> `220 ms` max) | `18 ms` (or dynamic) | **`18 ms`** (`Real-Time`), `14 ms` (`Gaming`), `28 ms` (`Cinema`) |
| 11 | Clock-Drift & Calibrated `hostAutoDelayMs` | Uncompensated `0 ms` | Bidirectional (`r_extra`) | Bidirectional (`r_extra` when rear faster) |
| 12 | Android Callback Wake / Mix | Java thread blocking writes | Java `AudioTrack` fast track | Lock-free C++ SPSC (`LockFreeRingBuffer.h`), zero locks/allocs |
| 13 | Android OS Buffer Granted | **`171 ms`** (`PowerSaving`) | **`85 ms`** (`LowLatency`) | **`10.7 ms`** (`512` frames @ 48 kHz, burst `256f`) |
| 14 | Android Audio HAL Hardware Latency | **`244.2 ms`** measured | **`99.2 ms`** measured | **`19.5–20.6 ms`** measured (**12.5x lower**) |
| 15 | Controlled Front Render Path (`FrontRenderer.exe`) | Uncontrolled immediate Realtek | `IAudioClient3` `22 ms` + `30 ms` safety (`52.0 ms` est) + Realtek DSP (~`70–85 ms` actual acoustic) | Matches Rear (`f_delay` or `r_extra`) within milliseconds |
| **Total Rear** | **Measured `Est. total rear`** | **`290.2 ms`** | **`157.0 ms`** | **`39.3–53.0 ms` (Real-Time/Cinema unpadded)** |

---

## 3. Windows Engine Components
1. **`windows/Capture.cs` (`Capture.exe`):**
   - `--list-devices`: enumerates render/capture WASAPI endpoints, `IAudioClient3` minimum/default periods, and virtual-endpoint candidates (`Steam Streaming Speakers`, `VB-Audio`, etc.).
   - `--device <id>`: explicit loopback capture from virtual endpoint (`15 ms` buffer, MMCSS `"Pro Audio"`, `timeBeginPeriod(1)`).
   - `--mic`: WASAPI microphone capture (`MIC_START` stderr marker) for explicitly user-initiated Auto Sync Calibration.
2. **`windows/FrontRenderer.cs` (`FrontRenderer.exe`) & `windows/front_renderer.py`:**
   - Event-driven `IAudioClient3.InitializeSharedAudioStream` (`10.00 ms` period, `22.00 ms` buffer, `30.0 ms` safety ring, MMCSS `"Pro Audio"`).
   - Supports dynamic `0–500 ms` front compensation with smooth `±4%` pitch-safe slewing (`±60 ms` jump reanchor) and `0` underruns verified across sustained streaming.

---

## 4. Android Native C++/NDK Engine (`libsurroundlink_native.so`)
- **`LockFreeRingBuffer.h`:** Wait-free single-producer single-consumer `int16_t` ring (`96,000` sample capacity). Consumer callback (`onAudioReady`) performs zero allocations, zero locks, linear fractional resampling, `5 ms` fade-in recovery, and exponential decay concealment on underrun.
- **`OboeAudioEngine.cpp` (`Oboe 1.9.3`):** Requests `AudioApi::AAudio`, `PerformanceMode::LowLatency`, `AudioFormat::I16`, Mono `48000 Hz`, preferred `TYPE_BUILTIN_SPEAKER` device ID (`Prefer phone loudspeaker`), `2 * burst` sizing (`512` frames = `10.67 ms` granted on Galaxy `SM-A166P`), and dynamic `calculateLatencyMillis()` polling.
- **`AudioTrackBackend.java`:** Preserved fallback using `PERFORMANCE_MODE_LOW_LATENCY`, burst-sized track allocation, `AudioTrack.getTimestamp()` HAL latency tracking, plus full `COMPATIBILITY` (`PowerSaving`) support.

---

## 5. Operating Modes vs Sound Modes
SurroundLink separates **Operating Modes** (transport/latency/engine tuning) from **DSP Sound Modes** (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`):
- `Real-Time` (`realtime`): Oboe/AAudio, UDP 5 ms, `18 ms` target ring (`10–45 ms`).
- `Synchronized Cinema` (`cinema`): Oboe/AAudio, UDP 5 ms, `28 ms` target ring (`16–75 ms`), bidirectional sync default.
- `Gaming` (`gaming`): Oboe/AAudio, UDP 5 ms, `14 ms` target ring (`8–35 ms`).
- `Maximum Stability` (`max_stability`): Adaptive `110–240 ms` `AudioTrack` buffering for congested wireless links.
- `Compatibility` (`compat`): Verified `v0.2.1` `SL01` TCP PCM + `AudioTrack` (`80 ms` initial / `244 ms` HAL).
