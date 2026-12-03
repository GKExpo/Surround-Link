# SurroundLink by STC — Project Context
**Tagline:** Your devices. One immersive sound system.  
**Organization:** STC — Shardul Technologies Corporation  
**Repository:** https://github.com/GKExpo/Surround-Link (`main`)

## Architecture Summary
- **Windows Desktop (`windows/desktop/`):** Native .NET Framework 4.8 WPF application (`SurroundLink.exe`, `Shell.xaml`, `Desktop.cs`, `Pairing.cs`, `TrustedStore.cs`, `ProcessGroup.cs`) compiled via `csc.exe` and packaged by `windows/package.ps1` with embeddable CPython 3.11.9, bundled OpenSSL 3, `Capture.exe`, `PrivateNetwork.exe`, and Inno Setup 6 (`SurroundLink-Windows-x64.zip`, `SurroundLink-Setup-x64.exe`).
- **Windows Audio Host (`windows/host.py`, `Capture.cs`, `front.py`):** Captures 48 kHz WASAPI loopback (`Capture.exe` with `timeBeginPeriod(1)` and preallocated buffers) or stereo WAV (`--wav` supporting `-500..+500 ms` relative front/rear delay), runs 5 DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`) with click-free gain ramping, test chime, and PCM RMS meters, and streams sample-timeline-paced 48 kHz PCM16 over `TLS 1.2+` TCP 47832 (`SL01`).
- **Android Companion (`android/`):** Kotlin + Jetpack Compose Material 3 (`MainActivity.kt`, `TrustedComputers.kt`) + decoupled audio engine (`Nearby.java`, `Receiver.java`, `PcmRingBuffer.java`, `DelayController.java`, `StabilityProfile.java`, `SpeakerService.java`, `Wire.java`) targeting API 35 (min API 29), built via Gradle 8.13 / AGP 8.9.1.
- **Decoupled Playback Pipeline:** Network RX thread writes sequenced PCM16 into a `2,000 ms` `PcmRingBuffer`; urgent-priority playback worker prebuffers to the active `StabilityProfile` (`Automatic` 50–220 ms default) + manual delay (`-500..+500 ms`) and drives `AudioTrack` with PI clock-drift resampling (`±0.2%`) and smooth calibration slewing (`±1.2%`).
- **Discovery & Pairing (`UDP 47834`):** `Pairing.cs` sends `SLD1` to subnet broadcast and IPv4 gateways; `Nearby.java` responds with signed `PHONE` identity (RSA-2048 in `AndroidKeyStore`), presents 8-character approval code (or auto-approves trusted hosts), and receives the TLS pin + session token via RSA-OAEP-SHA1.

## Key Build & Test Commands
- `python -m unittest discover -s tests -v` — 9 Python unit & TLS loopback tests.
- `.\tests\android-wire.ps1` — JVM wire format (`WireTest`) and audio engine (`AudioEngineTest`) tests.
- `.\windows\package.ps1` — Builds `SurroundLink.exe`, portable ZIP, and Inno Setup installer.
- `.\android\build.ps1` — Builds and verifies `SurroundLink-Android-debug.apk`.

## Continuity References
- `AGENTS.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `IMPLEMENTATION_PLAN.md`, `docs/AUDIO_STABILITY.md`, `docs/AUDIO_SYNCHRONIZATION.md`, `docs/PERFORMANCE_BENCHMARKS.md`, `docs/TEST_RESULTS.md`.
