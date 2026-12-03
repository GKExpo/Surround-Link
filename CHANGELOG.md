# Changelog

## v0.2.0 Public Preview — 2026-12-03
**GitHub Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0 (tag `v0.2.0`, pre-release)

- **Windows Desktop (`SurroundLink.exe`):** Native .NET Framework 4.8 WPF application with STC dark theme, top-down listening room visualization, DPAPI-encrypted `TrustedStore`, gateway-unicast + broadcast UDP discovery (`Pairing.cs`), 5 DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), click-free gain ramping, rear test chime, live PCM RMS meters, system tray controls, portable ZIP (`SurroundLink-Windows-x64.zip`), and unsigned Inno Setup 6 per-user installer (`SurroundLink-Setup-x64.exe`).
- **Android Companion (`SurroundLink-Android-debug.apk` v0.2):** Modernized Kotlin + Jetpack Compose Material 3 UI (`Home`, `Devices`, `Settings`), adaptive vector icon, `AndroidKeyStore` RSA-2048 identity, approval verification modal, trusted-computer auto-reconnect, live PCM-reactive active speaker stage, live calibration delay sheet, and hardened `mediaPlayback` foreground service with wake/Wi-Fi locks and audio focus handling.
- **Release Assets & Checksums:** Published `SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Android-debug.apk`, and `SHA256SUMS.txt` on GitHub Releases and verified public downloadability.
- **Verification:** 9 Python unit/TLS tests and Java wire fixtures pass; independent portable Windows runtime verified; live Dell G15 <-> Galaxy SM-A166P discovery, approval, trusted reconnection, 2200+ frame 48 kHz encrypted streaming, screen-off continuity, and concurrent internet verified over Phone Hotspot. Human-ear audible confirmation and acoustic mic alignment remain pending owner test.

## 0.1 development — 2026-12-03
Initial Windows WLAN and WASAPI helpers, Python streaming host, Android Java receiver, authenticated SL01 PCM protocol, controlled stereo WAV playback, timing controls, local build scripts and acceptance documentation. Hardware validation is in progress. No public release has been published.
