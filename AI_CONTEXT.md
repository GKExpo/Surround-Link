# SurroundLink by STC — Project Context
**Tagline:** Your devices. One immersive sound system.  
**Organization:** STC — Shardul Technologies Corporation  
**Repository:** https://github.com/GKExpo/Surround-Link (`main`)

## Architecture Summary (`v0.3.0`)
- **Windows Desktop (`windows/desktop/`):** Native .NET Framework 4.8 WPF UI (`SurroundLink.exe` v0.3.0.0) with Operating Modes, Transport/Codec selectors, Controlled Audio Routing selectors + feedback-loop guard, Bluetooth RFCOMM controls, Auto Sync Calibration wizard, and DPAPI `TrustedStore.cs` (per-device/per-route saved calibration offsets). Packaged by `windows/package.ps1` with CPython 3.11.9, OpenSSL 3, `libopus-0.dll` (`1.6.1`), `Capture.exe`, `FrontRenderer.exe`, `BluetoothHelper.exe`, `PrivateNetwork.exe`, and Inno Setup 6.
- **Windows Real-Time Engine (`windows/`):** `Capture.cs` (`--list-devices`, `--device`, `--mic`), `FrontRenderer.cs` (`IAudioClient3` `10 ms` period, `30 ms` safety ring, MMCSS `"Pro Audio"`), `host.py` (`SL01`/`SL02`, bidirectional `compute_auto_front_delay`, `CALIBRATE_PAIR`), `calibration.py` (FFT chirp cross-correlation), `crypto_gcm.py`, `opus_codec.py`, and `transports/` (`TcpAudioTransport`, `UdpAudioTransport` `SLU1`, `BluetoothAudioTransport` `SLB1`).
- **Android Companion (`android/`):** Kotlin/Compose M3 (`MainActivity.kt`, `versionCode 4`, `versionName 0.3.0`), NDK `27.0.12077973` + CMake `3.22.1` native `libsurroundlink_native.so` (`LockFreeRingBuffer.h`, `OboeAudioEngine.cpp` via Oboe `1.9.3`, `OpusCodec.cpp` via `libopus 1.5.2`, `16 KB` aligned), `AudioTrackBackend` low-latency/compat fallbacks, `ReplayWindow.java`, `BluetoothServer.java`, and loudspeaker-first routing (`TYPE_BUILTIN_SPEAKER`).
- **Virtual Audio Strategy:** Validated via `Steam Streaming Speakers` loopback; long-term SysVAD plan/scaffold in `docs/VIRTUAL_AUDIO_DEVICE.md` & `windows/driver/sysvad/`.

## Key Build & Test Commands
- `python -m unittest discover -s tests -v` — 14 Python tests (`test_host.py`, `test_session.py`, `test_v030.py`).
- `.\tests\android-wire.ps1` — JVM `WireTest` + `AudioEngineTest` (`PcmRingBuffer`, `DelayController`, `ReplayWindow`, `OperatingMode`).
- `.\windows\package.ps1` / `.\android\build.ps1` — Windows EXE/ZIP/Setup & Android APK.

## Continuity References
- `AGENTS.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `IMPLEMENTATION_PLAN.md`, `docs/REALTIME_AUDIO_ENGINE.md`, `docs/PERFORMANCE_BENCHMARKS.md`, `docs/TEST_RESULTS.md`.
