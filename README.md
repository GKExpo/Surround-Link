# SurroundLink by STC
**Your devices. One immersive sound system.**

SurroundLink turns an Android smartphone placed behind the listener into an encrypted, local-network rear speaker for a Windows 11 laptop—requiring no cloud relay, accounts, or subscriptions.

## Download — v0.2.0 Public Preview
**Official GitHub Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0

> [!NOTE]
> `v0.2.0` is an early **Public Preview** (pre-release) for testing and evaluation. It is not production-ready: the Windows installer is currently unsigned (SmartScreen warning expected), the Android APK is debug-signed, Windows Wi-Fi Direct remains unresolved on test hardware, and human-ear audible confirmation / external-mic acoustic synchronization measurements are still pending.

| Asset | Platform | Size | SHA-256 |
|---|---|---|---|
| [SurroundLink-Setup-x64.exe](https://github.com/GKExpo/Surround-Link/releases/download/v0.2.0/SurroundLink-Setup-x64.exe) | Windows 11 x64 (Per-user installer) | 13,188,157 bytes | `a3a648a2a91433d3d60fb16848edb819183f291cfdbf2924b3133fc321e49cb0` |
| [SurroundLink-Windows-x64.zip](https://github.com/GKExpo/Surround-Link/releases/download/v0.2.0/SurroundLink-Windows-x64.zip) | Windows 11 x64 (Portable ZIP) | 14,394,391 bytes | `a1fadab33b77852347685a2964879401872e920f17c0b6cdee5e85c79b6d6eb4` |
| [SurroundLink-Android-debug.apk](https://github.com/GKExpo/Surround-Link/releases/download/v0.2.0/SurroundLink-Android-debug.apk) | Android 10+ / API 29+ (Debug preview APK) | 22,941,990 bytes | `990674c70d98a0547189431b20eafa2fa4abfa91a21d6b4c8dbe467f4c409120` |
| [SHA256SUMS.txt](https://github.com/GKExpo/Surround-Link/releases/download/v0.2.0/SHA256SUMS.txt) | Checksums | 285 bytes | Verify with `Get-FileHash <file> -Algorithm SHA256` |

## Installation & Quick Start (Router-Free Phone Hotspot)
1. **Install on Windows:** Download `SurroundLink-Setup-x64.exe` and run it (if SmartScreen warns about the unsigned preview, choose **More info -> Run anyway**), or extract `SurroundLink-Windows-x64.zip` and launch `SurroundLink.exe`. No separate Python installation is required.
2. **Install on Android:** Download and install `SurroundLink-Android-debug.apk` on your phone (or run `adb install -r SurroundLink-Android-debug.apk`).
3. **Connect over Phone Hotspot:**
   - Enable **Mobile Hotspot** on your Android smartphone and connect your Windows laptop to it.
   - Open **SurroundLink** on Android and keep **Discoverable** enabled (allow notifications when prompted for background/screen-off controls).
   - Open **SurroundLink** on Windows, verify your Wi-Fi adapter is selected in **Connectivity**, then go to **Overview** and click **Find speakers**.
   - Select your phone, click **Connect**, verify the 8-character code (`XXXX · XXXX`) matches on both devices, and tap **Approve** on Android / **Yes** on Windows.
4. **Control Audio:** Play stereo media on your laptop (or click **Test rear chime** in **Surround Studio**), place the phone behind you, and adjust **Rear volume**, **Surround intensity**, sound mode (`Cinema`, `Anime`, `Music`, `Gaming`, or `Mirror` for path verification), or **Delay** calibration (`-200..+500 ms` on Android).

## Current Development Status (v0.2.0)
- **Verified on Dell G15 5530 + Samsung Galaxy A16 5G (`SM-A166P`):** Router-free Phone Hotspot discovery (`UDP 47834`), RSA-2048 approval & trusted auto-reconnect, `AndroidKeyStore` ticket decryption, `TLS 1.2+` pinned `SL01` streaming (`2200+` frames at `48 kHz`, `1.5–1.67 ms` clock probe RTT, `13–16 ms` jitter), screen-off `SpeakerService` continuity, and concurrent laptop internet (`TCP 443`).
- **Pending Owner Verification:** Human-ear audible playback confirmation, external-mic acoustic synchronization measurement, and Windows Wi-Fi Direct testing when `Local Area Connection* 4` is off.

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
