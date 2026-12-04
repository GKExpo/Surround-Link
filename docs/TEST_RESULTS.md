# Test Results (`v0.3.0`)

Every result below strictly separates **build verification**, **automated unit/simulation tests**, **virtual-endpoint controlled loopback**, **physical hardware acoustic tests**, and **pending owner checks**.

---

## 1. Automated Unit & Protocol Tests (Executed After Final Code Edits)

### Python Unit Suite (`python -m unittest discover -s tests -v`) — **14 / 14 PASSED (0.346 s)**
- `test_host.py`:
  - `test_center_cancellation`, `test_side_gain_and_polarity`, `test_truncated_header`, `test_wrong_token`, `test_finite_gain`, `test_dsp_modes_and_mute_ramp`, `test_chime_and_rms_and_desktop_commands`, `test_tls_session_and_periodic_resync`.
- `test_session.py`:
  - `test_1001_frames_and_resynchronization` (TLS TCP loopback framing & resync).
- `test_v030.py`:
  - `test_aes256_gcm_roundtrip_and_tamper_rejection` (`Aes256Gcm` roundtrip, ciphertext tamper, AAD mismatch, nonce mismatch).
  - `test_opus_low_delay_and_plc` (`RESTRICTED_LOWDELAY` 5 ms lookahead <= 5 ms, compressed packet < 1100 B, decode & PLC concealment).
  - `test_calibration_chirp_correlation_positive_and_negative_delta` (`0.0 ms`, `+24.5 ms`, `-31.25 ms` recovered within `±0.25 ms`).
  - `test_calibration_rejects_silence_and_noise` (silence returns `valid=False`).
  - `test_compute_auto_front_delay_compensation` (bidirectional front compensation, negative `cal_offset_ms` rear compensation `r_extra > 0`, uncompensated manual fallback).

### Android JVM Suite (`.\tests\android-wire.ps1`) — **PASSED**
- `WireTest`: binary `SL01` header parsing & clock offset arithmetic.
- `AudioEngineTest`: `PcmRingBuffer` wraparound/overflow bounding/underrun decay, `DelayController` `-500..+500 ms` calibration, `ReplayWindow` (in-order, OOO fill, duplicate replay rejection, >64 shift, stale drop), and `OperatingMode` (`REAL_TIME`, `GAMING` `8 ms` floor).

---

## 2. Build & Packaging Verification
- **`.\windows\package.ps1`:** Exit `0`; built `SurroundLink.exe` (`v0.3.0.0`), `Capture.exe`, `FrontRenderer.exe`, `BluetoothHelper.exe`, `PrivateNetwork.exe`, `SurroundLink-Windows-x64.zip` (`14.08 MB`), `SurroundLink-Setup-x64.exe` (`12.85 MB`), `SHA256SUMS.txt`.
- **`.\android\build.ps1` + `apksigner verify` + `adb install -r`:** Exit `0`; CMake `3.22.1` + NDK `27.0.12077973` compiled `Oboe 1.9.3` & `libopus 1.5.2` for `arm64-v8a` and `armeabi-v7a`; `apksigner verify` verified APK Signature Scheme v2; installed `versionCode=4`, `versionName=0.3.0` on Galaxy `SM-A166P`.
- **Visual Verification:** Captured 7 updated Windows WPF screenshots (`docs/screenshots/windows/`) and updated Android Compose screenshots (`docs/screenshots/android/`). Confirmed `0` lingering background `SurroundLink.exe` processes.

---

## 3. Virtual-Endpoint Controlled Loopback (`Steam Streaming Speakers`)
- Enumerated `Speakers (Steam Streaming Speakers)` via `Capture.exe --list-devices` and confirmed clean `48000 Hz` PCM loopback (`peak=11998/12000`, `rms=6687.5`).
- End-to-end controlled routing (`Steam Streaming Speakers` -> `Capture.exe` -> `host.py` -> `FrontRenderer.exe Realtek` + `Galaxy Oboe/UDP 5 ms`):
  - Before calibration: `-55.17 ms` median (`504.6 / 515.7 ms` front, `1449.4 / 1450.9 ms` rear on high-SNR trials).
  - After calibration (`CAL_OFFSET -55.17`): Trial 1 aligned to **`-1.04 ms`** (`front_snr=80.4`, `rear_snr=23.3`, `85/85 ms` ring lock, `0` underruns, `0` overflows, `0` loss, `0 ppm` drift). Trial 2 had a low front click SNR (`14.1`); Trial 3 missed rear SNR (`9.4`).

---

## 4. Real Physical Hardware Benchmarks (Dell G15 5530 <-> Galaxy `SM-A166P` Hotspot)
- **`Oboe/AAudio LowLatency` granted (`adb logcat -s SurroundLinkOboe`):** `AAudio | LowLatency | Shared | rate=48000 burst=256 buf=512 lat=10.67ms`, dynamic HAL `19.5–20.6 ms` (vs `AudioTrack/LowLatency` `99.2 ms` and `AudioTrack/PowerSaving` `244.2 ms`).
- **Controlled `Cinema` mode (`Oboe UDP PCM 5 ms`):** Before `-43.77 ms` -> after **`+9.01 ms`** median (`+9.01`, `+11.48`, `+7.67 ms`, `0` underruns, `0` loss).
- **Controlled `UDP Opus 5 ms` (`96 kbps`):** Before `-44.75 ms` -> after `+16.11 ms` (`0.63 ms` spread across 3 trials).
- **Sustained `60 s+` + Screen-Off (`KEYCODE_SLEEP`) + Internet Concurrency:** `20,071` frames (`~100 s`), `0` overflows, `0` loss, `0` OOO, `1.2/min` underruns across sleep/wake, `Internet TCP 443` reachable = `True`.

---

## 5. Pending Owner Verification (Honesty Boundary)
- **Human-Ear Listening Confirmation:** Not claimed; awaits owner watching movies, anime, YouTube, and games with real room listening.
- **Live Bluetooth Classic RFCOMM Acoustic Benchmark:** `BluetoothHelper.exe` & `BluetoothServer` implemented; awaits owner pairing `Shardul's A16` and Dell G15 5530 in OS Bluetooth Settings.
