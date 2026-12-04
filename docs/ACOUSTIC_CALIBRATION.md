# SurroundLink Acoustic Calibration & Sample-Locked Chirp Alignment (`v0.3.0`)

## 1. Overview
Packet timestamps, network RTT, and zero underruns cannot prove that laptop front audio and smartphone rear audio arrive at the listener simultaneously — because OS audio mixers, Windows APOs (`Realtek(R) Audio` DSP), Bluetooth/USB HALs, and speaker acoustics introduce unmeasured latency beyond reported WASAPI/AAudio estimates.

SurroundLink `v0.3.0` adds an **explicitly user-initiated acoustic calibration pipeline** (`windows/calibration.py`) that measures the physical time-of-arrival difference between laptop front speakers and the rear smartphone using a single PC microphone.

---

## 2. Signal Synthesis & FFT Cross-Correlation (`windows/calibration.py`)
1. **Isolated Dual-Chirp Pair (`CALIBRATE_PAIR <gap_ms>`):**
   - `host.py` (`DspState.trigger_calibration_pair`) synthesizes a windowed logarithmic sine sweep (`650 Hz – 4200 Hz`, `45 ms`, `48000 Hz`, amplitude `0.78`) and injects it **into the exact sample stream**:
     - Front speakers play the chirp at `t_0` while rear receives silence.
     - Rear smartphone plays the identical chirp at `t_0 + 1000.0 ms` (`gap_ms = 1000`, bypassing surround side-subtraction during calibration so `Cinema`/`Anime` modes calibrate cleanly) while front receives silence.
2. **Simultaneous Local Microphone Recording (`Capture.exe --mic`):**
   - Emits `MIC_START` once the WASAPI capture client starts and records mono `48000 Hz` PCM16 (`3.0 s`).
3. **Sub-Sample Parabolic Matched Filtering (`find_chirp_arrival` & `measure_pair_mismatch`):**
   - Computes FFT linear cross-correlation (NumPy FFT when present, pure-Python Cooley-Tukey `_fft` fallback otherwise — zero required third-party dependencies).
   - Estimates SNR outside a `±15 ms` guard band around the matched-filter peak and refines the arrival sample via parabolic interpolation.
   - **No Fabrication Guarantee:** Requires `snr >= 10.0` and `peak > 1e-4` on both front and rear windows; low-SNR or silent recordings fail explicitly (`valid = False`) without guessing or modifying saved offsets.
   - Computes exact arrival error:
     $$\Delta = (t_{\text{rear}} - t_{\text{front}}) - \text{gap\_ms}$$
     - **Positive $\Delta$:** Rear arrived later than front (host adds $\Delta$ to front delay).
     - **Negative $\Delta$:** Rear arrived earlier than front (host adds $|\Delta|$ to rear `rear_delay` via bidirectional `SYNC_STATE`).

---

## 3. Desktop UI & Persistent Per-Device Profiles (`TrustedStore.cs`)
- Triggered only when the user clicks **Calibration -> Run Auto Sync Calibration** (`Desktop.cs` -> `RunAutoCalibration`).
- Updates the cumulative `cal_offset` immediately via `CAL_OFFSET <ms>` over stdin (`host.py`), which applies bidirectional compensation seamlessly (`FrontRenderer.cs` `±4%` smooth slew or Android `DelayController.java` `±3%` smooth slew).
- Saves the calibrated offset encrypted via Windows **DPAPI** inside `TrustedStore.cs` keyed by `(device_fingerprint, transport|routing|op_mode)`.

---

## 4. Measured Hardware Results (Dell G15 5530 Mic <-> Realtek Front <-> Galaxy `SM-A166P` Rear)
1. **Before Calibration (`Oboe/AAudio UDP 5 ms`, Controlled `FrontRenderer`):**
   - Because `Oboe/AAudio LowLatency` (`~19.5 ms` HAL + `18 ms` ring = `~38–42 ms`) is physically faster than Dell `Realtek(R) Audio` shared mode (`~70–85 ms` actual acoustic output including Realtek DSP), the uncalibrated smartphone rear consistently arrived **`~27–55 ms` EARLIER** than laptop front (`-43.8 ms` median in Cinema, `-44.8 ms` in UDP Opus, `-55.2 ms` in Steam Virtual Loopback).
2. **After Calibration (`CAL_OFFSET` bidirectional compensation):**
   - **Controlled System Virtual Audio (`Steam Streaming Speakers` -> `Realtek` + Galaxy `Oboe UDP PCM 5 ms`):** Trial 1 achieved **`-1.04 ms`** acoustic delta (`front_snr=80.4`, `rear_snr=23.3`); Trial 2 had a low front click SNR (`14.1`) at `428.7 ms`, Trial 3 missed rear SNR (`9.4 < 10.0`). Running calibration again refines iteratively.
   - **UDP Opus `5 ms` (`96 kbps`):** Before **`-44.75 ms`** (trials `-43.34`, `-45.04`, `-44.75`, spread `1.70 ms`) -> after **`+16.11 ms`** (trials `+15.81`, `+16.44`, `+16.11`, spread **`0.63 ms`** across 3 consecutive trials).
   - **Cinema Processed Mode (`Oboe UDP PCM 5 ms`):** Before **`-43.77 ms`** (trials `-43.14`, `-44.54`, `-43.77`, spread `1.40 ms`) -> after **`+9.01 ms`** (`+9.01`, `+11.48`, `+7.67` ms, `front_snr=130–165`, `rear_snr=60–76`, `0` underruns).
   - **Synthetic Unit Verification (`test_v030.py`):** Exact recovery within `±0.25 ms` across `0.0 ms`, `+24.5 ms`, and `-31.25 ms` injected delays, and clean rejection of silence.
