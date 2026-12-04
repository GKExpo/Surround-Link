# SurroundLink AI Handover

## Last Updated
2026-12-04 (`v0.3.0`)

## Current Agent
Antigravity

## Previous Agent
Antigravity (`v0.2.0` / `v0.2.1`) · OpenAI Codex (`v0.1`)

## Git State
- **Branch:** `main`
- **Preserved Releases:** `v0.2.0` (Release ID `467910648`, pre-release) and `v0.2.1` (Release ID `468038063`, `Audio Stability Update`).
- **New Release Target:** `v0.3.0` (`SurroundLink by STC — v0.3.0 Real-Time Audio Engine Preview`, `prerelease=true`).

## v0.3.0 Development Objective & Outcome
Eliminate the high end-to-end rear audio lag confirmed by the owner on `v0.2.1` (`~290 ms` `AudioTrack` + TCP path), build real-time Android & Windows audio pipelines (`Oboe/AAudio`, `FrontRenderer` `IAudioClient3`, encrypted UDP `SLU1`, Opus), implement bidirectional acoustic calibration and Operating Modes, evaluate and implement public-API Bluetooth RFCOMM fallback, document proprietary SysVAD driver strategy, and publish an independently verified `v0.3.0` pre-release.

## Implemented Architecture (`v0.3.0`)
- **Android Native Engine (`android/app/src/main/cpp/` & `audio/`):** `LockFreeRingBuffer.h`, `OboeAudioEngine.cpp` (Oboe `1.9.3` `AAudio LowLatency`), `OpusCodec.cpp` (Xiph `libopus 1.5.2`, `-O2`, 16 KB aligned `libsurroundlink_native.so`), `OboeAudioBackend.java`, `AudioTrackBackend.java` (LowLatency + Compatibility), `OperatingMode.java` (`realtime`, `cinema`, `gaming`, `max_stability`, `compat`), `DelayController.java` (`8 ms` low-latency floor, bidirectional `hostAutoDelayMs`), `Receiver.java` (startup burst reanchor at `rxFrames == 30`, baseline `LATENCY_REPORT`, `TYPE_BUILTIN_SPEAKER` loudspeaker lock), `SpeakerService.java` (fixed repeated-start `stopSelf()` cleanup).
- **Windows Audio & Native Helpers (`windows/`):** `Capture.cs` (`--list-devices`, `--device`, `--mic`), `FrontRenderer.cs` (`IAudioClient3` `10 ms` period, `22 ms` buffer, `30 ms` safety ring, MMCSS `"Pro Audio"`, `±4%` calibration slew), `BluetoothHelper.cs`, `front_renderer.py`, `calibration.py` (FFT dual-chirp correlation), `crypto_gcm.py` (`libcrypto-3-x64.dll`), `opus_codec.py` (`libopus-0.dll` `1.6.1`), `transports/` (`TcpAudioTransport`, `UdpAudioTransport`, `BluetoothAudioTransport`), and `host.py` (`SL02` negotiation, bidirectional `compute_auto_front_delay`).
- **Desktop WPF & Packaging (`windows/desktop/`, `windows/package.ps1`):** `Shell.xaml`, `Desktop.cs` (`v0.3.0.0`), `TrustedStore.cs` (DPAPI per-device/per-route calibration offsets), `setup.iss` (`0.3.0`), bundling `libopus-0.dll` and `notices\Opus.txt`.
- **SysVAD Driver Plan (`docs/VIRTUAL_AUDIO_DEVICE.md`, `windows/driver/sysvad/`):** Complete architecture plan, template INF, and MIT/STC notice without touching Windows driver/security settings.

## Key Hardware Benchmarks (`Dell G15 5530 <-> Galaxy SM-A166P`, Phone Hotspot)
- **Android Backend HAL:** `Oboe/AAudio LowLatency/Shared` measured `10.7 ms` buffer / `19.5–20.6 ms` HAL latency (`0` overflows, `0` loss) vs `AudioTrack/LowLatency` (`85 ms` buf, `99.2 ms` HAL) and `v0.2.1` `AudioTrack/PowerSaving` (`171 ms` buf, `244.2 ms` HAL — **12.5x HAL reduction**).
- **Controlled Virtual Audio Routing (`Steam Streaming Speakers` -> `Realtek` + `Oboe UDP 5 ms`):** Uncalibrated `-55.17 ms` -> Trial 1 calibrated **`-1.04 ms`** (`front_snr=80.4`, `rear_snr=23.3`, `Ring 85/85 ms`, `0` front/rear underruns, `0` overflows, `0` loss, `0 ppm` drift; Trial 2 hit low-SNR click `14.1`, Trial 3 missed rear SNR `9.4`).
- **`Cinema` Mode (`Oboe UDP 5 ms`):** `-43.77 ms` -> **`+9.01 ms`** median (`+9.01`, `+11.48`, `+7.67`, `0` underruns, `0` loss).
- **`UDP Opus 5 ms 96k` (`Oboe`):** `-44.75 ms` -> `+16.11 ms` (`0.63 ms` spread across 3 trials; `1` underrun, `0` loss).
- **60 s+ Sustained + Screen-Off (`KEYCODE_SLEEP`) + Concurrent Internet:** `20,071` frames (`~100 s`), `0` overflows, `0` loss, `0` OOO, `1.2/min` underruns, `TCP 443` reachability `True`.

## Automated Tests & Builds Verified After Final Code Edits
- `.\tests\android-wire.ps1`: Passed (`WireTest` + `AudioEngineTest` with `ReplayWindow` & `OperatingMode`).
- `python -m unittest discover -s tests -v`: **14/14 passed** (`0.346 s`).
- `.\windows\package.ps1` & `.\android\build.ps1`: Both exited `0`; `apksigner verify` v2 valid; installed `versionCode=4`, `versionName=0.3.0` on `SM-A166P`; 7 Windows + updated Android screenshots verified visually; `0` background `SurroundLink` processes left running.

## Open Actions for Owner / Next Phase
1. Owner human-ear listening verification across movies, anime, YouTube, and games using `SurroundLink` `v0.3.0` (enable Controlled Routing with an authorized virtual audio endpoint and run **Auto Sync Calibration** if desired).
2. Interactive OS Bluetooth pairing between Dell G15 and Galaxy `SM-A166P`, followed by live Bluetooth Classic RFCOMM audio benchmark.
3. SysVAD EV Code Signing + Hardware Dev Center Attestation Signing in an isolated build VM.
