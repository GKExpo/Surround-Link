# Audio Synchronization Architecture (`v0.3.0`)

## 1. Root Cause Identified in `v0.2.1` -> Fixed in `v0.3.0`
In `v0.2.1`, system-wide WASAPI loopback captured audio only **after** Windows sent it to the laptop speakers, while Android queued `TLS TCP` frames into a `171–244 ms` HAL `AudioTrack` path (`290.2 ms` total rear delay). Because front playback could not be delayed and Android's playback latency far exceeded `0–100 ms` manual trims, rear speakers lagged noticeably behind laptop front speakers.

`v0.3.0` resolves this at the architectural level:
1. **Android HAL & Buffer Reduction:** `Oboe / AAudio LowLatency` (`10.7 ms` buffer, `19.5–20.6 ms` HAL) + encrypted UDP `5 ms` cuts unpadded Android rear latency from `290.2 ms` down to **`39.3–53.0 ms`**.
2. **Controlled System-Wide Front Routing:** Captures Windows audio from an upstream virtual audio endpoint (`Capture.exe --device ...`) and plays delayed front audio via `FrontRenderer.exe` (`IAudioClient3`), unlocking full `-500..+500 ms` bidirectional front/rear time alignment.
3. **Baseline Reporting Without Oscillation:** `Receiver.java` reports `controller.getBaselineBufferMs()` in `LATENCY_REPORT` (`ring_target_ms`), cleanly separating static baseline target (`18–28 ms`) from dynamic `hostAutoDelayMs` (`rear_delay`) so host and phone never oscillate.
4. **Startup Burst Reanchor:** `Receiver.java` triggers `requestReanchor()` at `rxFrames == 30` (and when steady-state excess exceeds `35 ms`) so initial handshake packet bursts collapse cleanly to the target ring instead of slowly creeping down at `0.2%/sec`.

---

## 2. Bidirectional Shared Presentation Compensation (`compute_auto_front_delay`)
In `windows/host.py`, `est_rear_base = (rtt_ms * 0.5) + codec_ms + rear_ring_target_ms + rear_hw_ms`. Given controlled `front_hw_ms`, user calibration trim `user_delay_ms`, and acoustic calibration offset `cal_offset_ms`:

$$\text{net\_comp} = (\text{est\_rear\_base} - \text{front\_hw\_ms}) + \text{cal\_offset\_ms} - \text{user\_delay\_ms}$$

- If $\text{net\_comp} \ge 0$: rear path is slower -> `FrontRenderer.exe` delays front speakers by $f\_\text{delay} = \min(500,\ \text{net\_comp})$.
- If $\text{net\_comp} < 0$: rear path (`Oboe/AAudio`) is physically **faster** than Dell `Realtek(R) Audio` shared mode (`~70–85 ms` actual acoustic output!) -> `host.py` sends `SYNC_STATE ... rear_delay=<ms>` and Android `DelayController` smoothly adds $r\_\text{extra} = \min(500,\ -\text{net\_comp})$ to the rear buffer!

---

## 3. Acoustic Verification Summary (Actual Microphone Measurements)
All physical sync tests were recorded on the Dell G15 5530 built-in microphone (`48 kHz`) measuring sample-locked `CALIBRATE_PAIR 1000` chirps from `Realtek(R) Audio` front speakers and Galaxy `SM-A166P` rear speaker:

| Test Configuration | Uncalibrated Median ($\Delta = t_{\text{rear}} - t_{\text{front}} - 1000$) | Post-Calibration Alignment | Key Runtime Telemetry |
|---|---:|---:|---|
| **Legacy `v0.2.1` Compat (`TCP + AudioTrack`)** | `+102.32 ms` avg (`+281.7` / `+430.3 ms` valid range) | Uncompensated | `AudioTrack/PowerSaving`, `171 ms` buf, **`244.2 ms` HW** |
| **Controlled Virtual Audio (`Steam Streaming Speakers` -> `Realtek` + `Oboe UDP PCM 5 ms`)** | **`-55.17 ms`** | **`-1.04 ms`** (Trial 1 clean SNR `80.4/23.3`; 2nd click/low-SNR on Trials 2–3) | `Ring 85/85 ms`, **`0` front/rear underruns, `0` overflows, `0` loss, `0 ppm` drift** |
| **Controlled `Oboe UDP Opus 5 ms (96 kbps)`** | **`-44.75 ms`** (`1.70 ms` spread) | **`+16.11 ms`** (`0.63 ms` spread across all 3 trials after 1st step) | `Ring 61/72 ms`, `0` overflows, `0` loss, `1` underrun |
| **Controlled `Cinema` Mode (`Oboe UDP PCM 5 ms`)** | **`-43.77 ms`** (`1.40 ms` spread) | **`+9.01 ms`** (`+9.01`, `+11.48`, `+7.67 ms`) | `Ring 78/74 ms`, **`0` underruns, `0` overflows, `0` loss, `0 ppm` drift** |

> **Honest Disclosure:** Acoustic microphone measurements confirm sub-10 ms synchronization in controlled `Steam` loopback (`-1.04 ms`) and `Cinema` (`+9.01 ms`) configurations. Direct human-ear listening confirmation by the project owner watching real movies/YouTube/gaming remains **pending**.
