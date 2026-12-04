# Changelog

## v0.3.0 Real-Time Audio Engine Preview — 2026-12-04
- **Native Android Oboe/AAudio Engine:** Added `LockFreeRingBuffer.h`, `OboeAudioEngine.cpp` (`com.google.oboe:oboe:1.9.3`), and `OboeAudioBackend.java` (`10.7 ms` OS buffer, `19.5–20.6 ms` HAL latency — `12.5x` lower than `v0.2.1` `AudioTrack/PowerSaving` `244.2 ms`), while preserving `AudioTrack/LowLatency` (`99.2 ms`) and `Compatibility` fallbacks.
- **Controlled System-Wide Front Routing:** Added `Capture.cs --list-devices` / `--device` / `--mic` and native WASAPI `FrontRenderer.cs` (`IAudioClient3` `10 ms` period, MMCSS `"Pro Audio"`, `0` front underruns), validated end-to-end with `Steam Streaming Speakers` (`-1.04 ms` post-calibration Trial 1 acoustic alignment).
- **Encrypted Real-Time UDP (`SLU1`) & Opus (`libopus 1.6.1`/`1.5.2`):** Added hybrid `TLS` control + AES-256-GCM UDP streaming (`<= 1100 B` non-fragmented datagrams, 64-packet `ReplayWindow`, firewall pinhole punch), `5 ms` `RESTRICTED_LOWDELAY` Opus encoding/decoding with PLC, and `SL02` capability negotiation.
- **Bluetooth Classic RFCOMM (`SLB1`):** Audited `SM-A166P` capabilities (`A2DP Sink` and `LE Audio` disabled on public Android APIs) and implemented `BluetoothHelper.exe`, `BluetoothAudioTransport` (Windows & Android), and `BluetoothServer.java` with mutual RSA-2048 auth + AES-256-GCM.
- **Bidirectional Sync & Auto Calibration:** Added dual-chirp FFT correlation (`windows/calibration.py`), DPAPI per-device/per-route offsets (`TrustedStore.cs`), 5 Operating Modes (`Real-Time`, `Synchronized Cinema`, `Gaming`, `Maximum Stability`, `Compatibility`), loudspeaker routing preference (`TYPE_BUILTIN_SPEAKER`), and upgraded Desktop WPF & Android Compose UIs (`versionCode 4`, `versionName 0.3.0`).
- **Driver Strategy & Tests:** Added Microsoft SysVAD plan/scaffold (`docs/VIRTUAL_AUDIO_DEVICE.md`, `windows/driver/sysvad/`), `tests/test_v030.py` (`14/14` passing Python unit tests), and expanded `AudioEngineTest.java` (`ReplayWindow` + `OperatingMode`).

## v0.2.1 Audio Stability Update — 2026-12-03
- Decoupled Android network receiver + `PcmRingBuffer` (`2,000 ms`) + `DelayController` + urgent audio worker + 6 Stability Profiles, plus `timeBeginPeriod(1)` and sample-count WASAPI pacing.

## v0.2.0 Public Preview — 2026-12-03
**GitHub Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0 (tag `v0.2.0`, pre-release)

- Native Windows WPF desktop application (`SurroundLink.exe`), DPAPI `TrustedStore`, gateway-unicast UDP discovery (`Pairing.cs`), 5 DSP modes, portable ZIP, and Inno Setup 6 installer.
- Modernized Jetpack Compose Material 3 Android companion (`versionCode 2`, `v0.2`), `AndroidKeyStore` RSA-2048 identity, approval modal, and hardened foreground `SpeakerService`.

## 0.1 development — 2026-12-03
Initial Windows WLAN and WASAPI helpers, Python streaming host, Android Java receiver, authenticated SL01 PCM protocol, controlled stereo WAV playback, timing controls, local build scripts and acceptance documentation.
