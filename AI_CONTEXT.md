# SurroundLink by STC — Project Context
**Tagline:** Your devices. One immersive sound system.  
**Organization:** STC — Shardul Technologies Corporation  
**Repository:** https://github.com/GKExpo/Surround-Link (`main`) · **Latest Pre-Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0 (`v0.2.0`)

## Architecture Summary
- **Windows Desktop (`windows/desktop/`):** Native .NET Framework 4.8 WPF application (`SurroundLink.exe`, `Shell.xaml`, `Desktop.cs`, `Pairing.cs`, `TrustedStore.cs`, `ProcessGroup.cs`) compiled via `csc.exe` and packaged by `windows/package.ps1` with an embeddable CPython 3.11.9 runtime, bundled OpenSSL 3, `Capture.exe`, `PrivateNetwork.exe`, and Inno Setup 6 (`SurroundLink-Windows-x64.zip`, `SurroundLink-Setup-x64.exe`).
- **Windows Audio Host (`windows/host.py`, `Capture.cs`, `front.py`):** Captures 48 kHz WASAPI loopback (`Capture.exe`) or stereo PCM16 WAV (`--wav`), runs stateful DSP (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`) with linear gain ramping, mute, delay offset, rear test chime, and real PCM RMS `LEVEL` reporting, and streams over TLS 1.2+ TCP 47832 (`SL01`).
- **Android Companion (`android/`):** Kotlin + Jetpack Compose Material 3 (`MainActivity.kt`, `TrustedComputers.kt`) + Java engine (`Nearby.java`, `Receiver.java`, `SpeakerService.java`, `Wire.java`) targeting API 35 (min API 29), built via Gradle 8.13 / AGP 8.9.1 (`SurroundLink-Android-debug.apk`).
- **Discovery & Pairing (`UDP 47834`):** `Pairing.cs` sends `SLD1` to subnet broadcast and IPv4 gateways; `Nearby.java` responds with signed `PHONE` identity (RSA-2048 in `AndroidKeyStore`), presents verification code `XXXX · XXXX` (or auto-approves trusted hosts), exchanges `ACCEPT`/`REJECT`, and receives the TLS pin + session token encrypted via RSA-OAEP-SHA1 (`KEY`).
- **Network Modes:** Phone Hotspot (verified E2E router-free), Existing Wi-Fi, Manual IP/Ticket, Windows Mobile Hotspot (guided), and Windows Wi-Fi Direct (`PrivateNetwork.exe`, currently blocked when `Local Area Connection* 4` is already active).

## Key Build & Test Commands
- `python -m unittest discover -s tests -v` — 9 unit & loopback TLS/DSP tests.
- `.\tests\android-wire.ps1` — JVM wire format and clock offset fixtures.
- `.\windows\package.ps1` — Builds `SurroundLink.exe`, portable ZIP, and Inno Setup installer.
- `.\android\build.ps1` — Builds and verifies `SurroundLink-Android-debug.apk`.

## Known Limitations
- Human-ear audible confirmation and external-mic acoustic sync measurements are still pending owner participation.
- Windows `SurroundLink-Setup-x64.exe` and `SurroundLink.exe` are unsigned; Android APK uses a local debug keystore.
- WASAPI loopback cannot delay Windows front speakers independently (`--wav` controlled mode supports front/rear delay testing).
- `PrivateNetwork.exe` times out while Windows Mobile Hotspot / `Local Area Connection* 4` is already active.

## Continuity References
- `AGENTS.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `IMPLEMENTATION_PLAN.md`, `docs/PROTOCOL.md`, `docs/ANTIGRAVITY_TAKEOVER_SPEC.md`, `docs/PRODUCT_MODERNIZATION_SPEC.md`.
