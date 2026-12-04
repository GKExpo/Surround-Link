# SurroundLink by STC — Implementation Plan & Roadmap

## Current Milestone
**Milestone M4 (`v0.3.0` Real-Time Audio Engine, Bluetooth RFCOMM, Controlled Sync & Pre-Release)** — Implemented, hardware-benchmarked on Dell G15 5530 + Samsung Galaxy A16 5G (`SM-A166P`), unit/JVM-tested (`14/14` Python + `WireTest` + `AudioEngineTest`), packaged (`SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Android-debug.apk`), installed on test hardware, documented, and ready for official `v0.3.0` pre-release publication.

## Completed Milestones
- **M0–M1 (Codex):** Initial WASAPI helpers, `SL01` TLS PCM host, initial WPF & Material 3 scaffolding.
- **M2 (`v0.2.0`, Antigravity):** Complete DSP modes, DPAPI `TrustedStore`, Phone Hotspot E2E, `SurroundLink.exe` + Inno Setup, published `v0.2.0` pre-release (`467910648`).
- **M3 (`v0.2.1`, Antigravity):** Decoupled Android `PcmRingBuffer` (`2,000 ms`) + `DelayController` + 6 Stability Profiles + sample-count WASAPI pacing (`0` underruns over 10 min), published `v0.2.1` (`468038063`).
- **M4 (`v0.3.0`, Antigravity):**
  - Native C++/NDK `Oboe/AAudio` (`10.7 ms` buf, `19.5–20.6 ms` HAL, `12.5x` lower HAL than `v0.2.1`), `AudioTrack/LowLatency`, and preserved `Compatibility` fallback.
  - Controlled Windows `FrontRenderer.exe` (`IAudioClient3`) + `Capture.exe --device` virtual endpoint routing (`Steam Streaming Speakers` verified at `-1.04 ms`).
  - Encrypted `SLU1` UDP + `libopus` (`5 ms` low-delay + PLC) + `Bluetooth Classic RFCOMM` (`SLB1` mutual RSA-2048 + AES-256-GCM) + Operating Modes + bidirectional Auto Sync Calibration.
  - Full `docs/` expansion, SysVAD driver scaffold (`windows/driver/sysvad/`), `test_v030.py`, and updated Windows/Android UIs & screenshots.

## Remaining Tasks (Post-`v0.3.0` Preview)
1. **Owner Human-Ear Listening Confirmation (P0):** Owner evaluates movie, anime, YouTube, and gaming playback in-room with Controlled Audio Routing + Auto Sync Calibration.
2. **OS-Paired Bluetooth RFCOMM Hardware Benchmark (P1):** After interactive Windows <-> Android Bluetooth pairing by the owner, measure live RFCOMM Opus latency, throughput, and acoustic sync vs Wi-Fi UDP.
3. **Proprietary SysVAD Virtual Audio Driver Build & Signing (P2):** Implement full WDK PortCls/WaveRT driver from Microsoft SysVAD in an isolated Windows 11 VM, pass HLK tests, and complete EV Code Signing + Microsoft Hardware Dev Center Attestation Signing.
4. **Commercial App Signing (P2):** Apply Authenticode certificate for Windows EXEs/installers and release keystore signing for Android APK.
