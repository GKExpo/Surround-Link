# SurroundLink by STC
**Your devices. One immersive sound system.**

SurroundLink turns an Android smartphone placed behind the listener into an encrypted, local-network rear speaker for a Windows 11 laptop—requiring no cloud relay, accounts, or subscriptions.

## Current Development Status (v0.2)
- **Windows 11 x64 (`SurroundLink.exe`):** Native WPF desktop app bundling CPython 3.11.9, OpenSSL 3, WASAPI capture (`Capture.exe`), and Wi-Fi Direct helper (`PrivateNetwork.exe`). Available as a portable ZIP (`SurroundLink-Windows-x64.zip`) and unsigned per-user installer (`SurroundLink-Setup-x64.exe`).
- **Android (`SurroundLink-Android-debug.apk`):** Jetpack Compose Material 3 companion app with `Discoverable` mode, RSA-2048 connection approval, trusted computers, rear volume/mute, live delay calibration (`-200..+500 ms`), and background `mediaPlayback` foreground service.
- **Verified on Dell G15 5530 + Samsung Galaxy A16 5G (`SM-A166P`):** Router-free Android Phone Hotspot discovery (`UDP 47834`), RSA approval & trusted auto-reconnect, `AndroidKeyStore` ticket decryption, `TLS 1.2+` pinned `SL01` streaming (`2200+` frames at `48 kHz`, `1.5–1.67 ms` clock probe RTT, `13–16 ms` jitter), screen-off service continuity, and concurrent laptop internet.
- **Pending Owner Verification:** Human-ear audible playback confirmation, external-mic acoustic synchronization measurement, and Wi-Fi Direct testing when Windows Mobile Hotspot (`Local Area Connection* 4`) is off.

## Quick Start (Router-Free Phone Hotspot)
1. Enable **Mobile Hotspot** on your Android smartphone and connect your Windows laptop to it.
2. Open **SurroundLink** on Android and keep **Discoverable** enabled.
3. Launch **SurroundLink.exe** on Windows (from the extracted portable ZIP or Start Menu).
4. In **Overview**, click **Find speakers**, select your phone, and click **Connect**.
5. Compare the 8-character verification code on both devices and tap **Approve**.
6. Adjust **Rear volume**, **Surround intensity**, and sound profile (`Cinema`, `Anime`, `Music`, `Gaming`, or `Mirror` for path testing) in **Surround Studio**, and fine-tune timing in **Delay** on Android.

## Build & Test from Source
Requires Windows 11 x64 (.NET Framework 4.8), Python 3.11, Git for Windows (OpenSSL), JDK 17, Android SDK Platform 35 + Build Tools 36.0.0, Gradle 8.13, and Inno Setup 6 (for the installer).

```powershell
# Run automated tests
python -m unittest discover -s tests -v
.\tests\android-wire.ps1

# Build Windows app, portable ZIP, and per-user installer
.\windows\package.ps1

# Build Android debug APK and install over ADB
.\android\build.ps1
adb install -r android\build\SurroundLink-Android-debug.apk
```

## Documentation
- [AI Handover](AI_HANDOVER.md) · [Context](AI_CONTEXT.md) · [Project Status](PROJECT_STATUS.md) · [Implementation Plan](IMPLEMENTATION_PLAN.md)
- [Protocol (`SL01`)](docs/PROTOCOL.md) · [Architecture](docs/ARCHITECTURE.md) · [Testing Guide](docs/TESTING.md) · [Takeover Spec](docs/ANTIGRAVITY_TAKEOVER_SPEC.md)
- **Proprietary Notice:** Original SurroundLink source code and artwork © 2026 STC — Shardul Technologies Corporation. See [EULA Draft](docs/EULA_DRAFT.md) and [Third-Party Notices](docs/THIRD_PARTY_NOTICES.md).
