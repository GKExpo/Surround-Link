# Audio Stability & Continuity Verification (`v0.3.0`)

## 1. Zero-Glitch Native & Controlled Architecture
`v0.3.0` preserves the multi-threaded decoupling of `v0.2.1` and upgrades every buffer boundary to eliminate underruns and drift:
- **Android Lock-Free Callback (`OboeAudioEngine` + `LockFreeRingBuffer`):** Zero mutexes, zero JNI calls, and zero heap allocations inside `onAudioReady`. Fractional linear resampling handles `sourceRate / deviceRate * controllerRatio` clock drift cleanly. Underruns decay smoothly toward silence (`emitDecay`) and recover with a `5 ms` linear fade-in.
- **Startup Burst Settle & Bounded Resampling (`Receiver.java` / `DelayController.java`):** At `rxFrames == 30`, any startup socket burst exceeding `target + 15 ms` reanchors cleanly to target; steady-state drift correction stays smoothly bounded within `±0.2%` (`±2000 ppm`).
- **Windows Controlled Front (`FrontRenderer.cs`):** Upgraded `safetyFrames` to `30 ms` (`1440` frames) inside an event-driven `IAudioClient3` stream (`10.00 ms` period, MMCSS `"Pro Audio"`), reducing front underruns to **`0`** across all `v0.3.0` sync verification runs.
- **Speaker Routing Lock (`preferBuiltinSpeaker = true`):** Explicitly binds playback to `AudioDeviceInfo.TYPE_BUILTIN_SPEAKER` when enabled, preventing Bluetooth earbuds (e.g., `CMF Buds 2a`) paired to the phone from hijacking rear surround audio.
- **Opus Packet Loss Concealment:** Missing sequence gaps (`1..3` frames) invoke `opus.decodePlc()` cleanly.

---

## 2. Sustained Hardware Stability & Lifecycle Results (`Galaxy SM-A166P` <-> `Dell G15 5530`, Phone Hotspot)
- **60 s+ Sustained `Cinema` Mode + Screen-Off (`KEYCODE_SLEEP`) Run (`v030_final_benchmarks` Case 7):**
  - **Total Frames Delivered:** `20,071` (`5 ms` PCM16 = `~100 s`)
  - **Overflows / Packet Loss / Out-of-Order / Late Drops:** `0 / 0 / 0 / 0`
  - **Concealed Callbacks:** `6` total (`Underruns: 2`, **`1.2/min`** across display sleep + wake)
  - **Concurrent Internet Access:** Verified `Test-NetConnection -ComputerName 1.1.1.1 -Port 443` = `True` while Phone Hotspot audio streamed simultaneously.
- **Sustained Post-Fix Runs (`v030_sync_verified`):**
  - `Case C` (`Steam Virtual Audio Loopback` + `Oboe UDP 5 ms`, `8,087` frames): `0` overflows, `0` loss, `0` OOO, `0` late, **`0` underruns (`0.0/min`)**, `Drift: 0 ppm`, `Ring buffer: 85/85 ms`.
  - `Case D` (`Cinema` Mode `Oboe UDP 5 ms`, `7,911` frames): `0` overflows, `0` loss, `0` OOO, `0` late, **`0` underruns (`0.0/min`)**, `Drift: 0 ppm`, `Ring buffer: 78/74 ms`.
- **Foreground Service Teardown (`SpeakerService.java`):** Fixed `v0.3.0` bug where repeated `startForegroundService` intents left the service in `"Ended"` state; `stopSelf()` + `BYE` control messages cleanly release ports and allow repeated rapid reconnections.
