# SurroundLink by STC

**Your devices. One immersive sound system.**

SurroundLink turns an existing Android smartphone placed behind the listener into a dedicated low-latency wireless rear speaker for a Windows 11 laptop—preserving front audio on your laptop without external speakers, accounts, subscriptions, or cloud audio relays.

**Platform:** Windows 11 (x64) · Android 10+ (API 29+) · **Releases:** [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases)

---

## About SurroundLink

Watching movies, anime, series, or YouTube on a laptop typically limits sound to front-facing speakers directly ahead of you. SurroundLink distributes audio across hardware you already own:

- **Laptop (Front):** Plays normal or time-aligned front audio through your Windows speakers (`FrontRenderer.exe` via `IAudioClient3`, or standard WASAPI loopback).
- **Smartphone (Rear):** Placed behind your listening position, receives encrypted real-time wireless audio (`Oboe / AAudio` native low-latency playback or `AudioTrack` fallback) and plays processed surround ambience or a synchronized mirror feed.
- **Local-First & Offline:** Audio capture, DSP processing, device discovery, acoustic calibration, and encrypted streaming run directly on your local Wi-Fi, Phone Hotspot, or Bluetooth link. No internet access, cloud account, or telemetry upload is required.

> **Note on Surround Processing:** In system capture/loopback modes, SurroundLink derives rear surround ambience (`(L - R) / 2`) from Windows stereo output rather than intercepting discrete native 5.1/7.1 channels.

---

## Key Features (`v0.3.0`)

- **Native Android Oboe/AAudio Engine:** Callback-driven C++ engine (`LockFreeRingBuffer.h`, `com.google.oboe:oboe:1.9.3`) delivering `10.7 ms` OS buffering and `19.5–20.6 ms` HAL latency—12.5x lower than standard buffered `AudioTrack` compatibility mode.
- **Controlled System-Wide Windows Audio Routing:** Optional upstream virtual audio endpoint capture (`Capture.exe --device ...`) paired with an `IAudioClient3` low-latency front renderer (`FrontRenderer.exe`) so front and rear speakers can be time-aligned automatically across browsers, media players, and games.
- **Encrypted Real-Time UDP (`SLU1`) & Opus Codec:** Hybrid `TLS 1.2+` control plane (`TCP 47832`) + **AES-256-GCM** UDP streaming (`UDP 47833`, `<= 1100 B` non-fragmented packets, 64-packet `ReplayWindow`) alongside Xiph `libopus` (`5 ms` `RESTRICTED_LOWDELAY`, PLC concealment) and legacy `SL01`/`SL02` TCP compatibility.
- **Bluetooth Classic RFCOMM Fallback (`SLB1`):** Short-range router-free connection for OS-paired devices with mutual **RSA-2048** identity verification and **AES-256-GCM** encryption (never relies on OS Bluetooth pairing alone).
- **Bidirectional Acoustic Calibration:** Explicitly user-initiated local microphone chirp measurement (`Calibration -> Run Auto Sync Calibration`) computing arrival skew via FFT cross-correlation and saving per-device/per-route offsets in Windows DPAPI.
- **Loudspeaker Protection:** Android defaults playback routing to `TYPE_BUILTIN_SPEAKER` (*Prefer phone loudspeaker*) so connected Bluetooth earbuds do not hijack rear playback.
- **5 Operating Modes & 5 DSP Sound Modes:** Separate transport/buffering profiles (`Real-Time`, `Synchronized Cinema`, `Gaming`, `Maximum Stability`, `Compatibility`) from sound profiles (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`).

---

## Screenshots

### Windows Desktop (`v0.3.0`)
| Listening Room (Overview) | Surround Studio |
|---|---|
| ![Windows Overview](docs/screenshots/windows/overview.png) | ![Windows Surround Studio](docs/screenshots/windows/studio.png) |

| My Devices | Connectivity |
|---|---|
| ![Windows My Devices](docs/screenshots/windows/devices.png) | ![Windows Connectivity](docs/screenshots/windows/connections.png) |

| Calibration | Diagnostics |
|---|---|
| ![Windows Calibration](docs/screenshots/windows/calibration.png) | ![Windows Diagnostics](docs/screenshots/windows/metrics.png) |

### Android Companion (`v0.3.0`)
| Disconnected Home | Connection Approval | Active Speaker |
|---|---|---|
| ![Android Home](docs/screenshots/android/home_disconnected.png) | ![Android Approval](docs/screenshots/android/approval_modal.png) | ![Android Active Speaker](docs/screenshots/android/active_speaker.png) |

| Delay Calibration | Trusted Devices | Settings & Operating Modes |
|---|---|---|
| ![Android Calibration](docs/screenshots/android/calibration_sheet.png) | ![Android Devices](docs/screenshots/android/devices.png) | ![Android Settings](docs/screenshots/android/settings.png) |

---

## Architecture Overview

```text
  [Windows Audio Source: Browser / Media / Game]
        |
        +--> (Controlled Mode: Virtual Audio Endpoint -> Capture.exe)
        |          |
        |          +--> FrontRenderer.exe (IAudioClient3 + Auto Front Delay) --> [Laptop Speakers]
        |          |
        |          +--> Surround DSP + PCM16 / Opus + AES-256-GCM (UDP SLU1 / TCP SL02 / BT SLB1)
        |                    |
        |                    v
        +--> [Android Companion: ReplayWindow -> LockFreeRingBuffer -> Oboe/AAudio] --> [Phone Speaker]
```

See [Real-Time Audio Engine](docs/REALTIME_AUDIO_ENGINE.md), [UDP Transport](docs/UDP_TRANSPORT.md), [Bluetooth Transport](docs/BLUETOOTH_TRANSPORT.md), and [Protocol](docs/PROTOCOL.md) for wire specifications.

---

## Download

Download builds from **[GitHub Releases](https://github.com/GKExpo/Surround-Link/releases)**:

- **Latest Preview (`v0.3.0` Pre-Release):** [SurroundLink by STC v0.3.0](https://github.com/GKExpo/Surround-Link/releases/tag/v0.3.0)
- **Latest Stable Baseline (`v0.2.1`):** [SurroundLink by STC v0.2.1](https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.1)

Release assets included in each release:
- `SurroundLink-Setup-x64.exe` — Windows 11 x64 per-user installer
- `SurroundLink-Windows-x64.zip` — Windows 11 x64 portable archive
- `SurroundLink-Android-debug.apk` — Android 10+ (API 29+) companion APK (`arm64-v8a`, `armeabi-v7a`)
- `SHA256SUMS.txt` — SHA-256 verification checksums (`Get-FileHash <file> -Algorithm SHA256`)

---

## System Requirements

| Platform | Requirement |
|---|---|
| **Windows** | Windows 11 (x64), .NET Framework 4.8 (built in), active speaker endpoint, Wi-Fi and/or Bluetooth adapter, optional authorized virtual audio endpoint for controlled system-wide front sync |
| **Android** | Android 10 (API 29) or newer (AAudio/Oboe supported on Android 8.1+ / API 27+), Wi-Fi/Hotspot or Bluetooth Classic, notification permission for background controls |
| **Network** | Direct Android Mobile Hotspot (router-free), shared local Wi-Fi, Windows Mobile Hotspot, or OS-paired Bluetooth Classic RFCOMM |

Packaged releases bundle CPython `3.11.9`, OpenSSL `3`, `libopus`, and native helpers—users do not need Python or Android Studio installed.

---

## Installation

### Windows
1. Download `SurroundLink-Setup-x64.exe` (or `SurroundLink-Windows-x64.zip`) from [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases).
2. Verify the SHA-256 hash against `SHA256SUMS.txt`.
3. Run the installer (or extract the portable archive and run `SurroundLink.exe`).
   - *Unsigned Preview Notice:* Executables and installers are currently unsigned previews and may trigger Windows Defender SmartScreen (**More info → Run anyway**).

### Android
1. Download `SurroundLink-Android-debug.apk` from [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases).
2. Allow installation from your browser or file manager if prompted (installs cleanly over `v0.2.x`).
3. Launch **SurroundLink** and grant Notification permission (and Nearby/Bluetooth permissions if using Bluetooth RFCOMM).
   - *Preview Signing Notice:* Preview builds are debug-signed for evaluation.

---

## Connection & Synchronization Guide

### Quick Start (Wi-Fi / Phone Hotspot)
1. Enable **Mobile Hotspot** on your Android phone and connect your Windows laptop to it (or connect both to the same private Wi-Fi router).
2. On Android, keep **Discoverable** turned on. Keep **Prefer phone loudspeaker** enabled if headphones are paired.
3. On Windows, select the matching adapter in **Connectivity**, verify **Real-time transport & codec** (`Automatic` uses low-latency UDP AES-GCM), and click **Find speakers** on **Overview**.
4. Select your phone, click **Connect**, verify the matching 8-character approval code (`XXXX · XXXX`) on both screens, and approve.

### Controlled System-Wide Audio Routing (For Automatic Front/Rear Sync)
1. Standard Windows WASAPI loopback cannot delay laptop speakers. To enable automatic front/rear alignment across browsers, media players, and games:
2. Open **Connectivity → Controlled System-Wide Audio Routing**, check the routing toggle, select an authorized virtual audio endpoint (e.g., `Steam Streaming Speakers` if installed, or user-installed licensed software such as VB-CABLE) as the **Virtual capture endpoint**, and select your real laptop speakers as **Physical front speakers** (SurroundLink enforces strict feedback-loop protection so they cannot match).
3. Open **Windows Sound settings** (button provided) and set that virtual audio endpoint as Windows' default playback device while SurroundLink is active.
4. *(Driver note:* SurroundLink does not bundle or install third-party virtual audio drivers automatically; see [Virtual Audio Device Strategy](docs/VIRTUAL_AUDIO_DEVICE.md) for the planned proprietary SysVAD kernel driver.*)

### Bluetooth Classic RFCOMM (Router-Free Short Range)
1. Pair your Windows PC and Android phone once in standard **Windows Bluetooth settings** & Android Bluetooth settings.
2. Enable **Bluetooth mode** on the Android Home screen (grant Bluetooth permissions when prompted).
3. On Windows **Connectivity → Bluetooth Classic RFCOMM**, click **Refresh paired Bluetooth**, select your phone, and click **Connect via Bluetooth**.
4. Verify the RSA-authenticated 8-character approval code on Android (or auto-approve once trusted). All Bluetooth audio uses `Opus`/`PCM16` wrapped in per-session AES-256-GCM encryption.

### Auto Sync Calibration (Optional Local Microphone Check)
1. While connected, open **Calibration**, place your phone where you listen, switch **Surround Studio** to `Mirror` (or test in `Cinema`), and click **Run Auto Sync Calibration**.
2. SurroundLink plays an isolated chirp on the laptop speakers and 1.0 s later on the phone, computes arrival skew via FFT cross-correlation, applies bidirectional compensation, and saves the offset per device and route.

---

## Operating Modes & Sound Modes

### Operating Modes (`Overview` on Windows / `Settings` on Android)
- **Real-Time:** `Oboe/AAudio` + encrypted `UDP 5 ms` (`18 ms` target ring, `10–45 ms`).
- **Synchronized Cinema (Default):** `Oboe/AAudio` + `UDP 5 ms` + automatic front/rear compensation (`28 ms` target ring, `16–75 ms`).
- **Gaming:** Minimal `14 ms` target ring (`8–35 ms`) with `Oboe/AAudio` + `UDP 5 ms`.
- **Maximum Stability:** Wider adaptive `AudioTrack` buffer (`110–240 ms`) for congested Wi-Fi.
- **Compatibility:** Preserved `v0.2.1` encrypted TCP (`SL01`) + standard `AudioTrack` behavior.

### DSP Sound Modes (`Surround Studio`)
- **Cinema (`120 Hz–7 kHz`)** · **Anime (`90 Hz–10 kHz`)** · **Music (`5 kHz` low-pass)** · **Gaming (zero-filter `(L - R)/2`)** · **Mirror (`(L + R)/2` sync/path verification)**.

---

## Troubleshooting

- **Bluetooth earbuds steal rear phone audio:** Keep **Settings → Prefer phone loudspeaker** enabled on Android.
- **UDP blocked on Public Hotspot Wi-Fi:** Ensure Windows Firewall permits `SurroundLink` / bundled `python.exe` or switch the Wi-Fi profile from **Public** to **Private**; UDP outbound pinhole punching handles standard firewall rules automatically.
- **Calibration fails with low SNR:** Raise phone/laptop speaker volume or reduce room noise before clicking **Run Auto Sync Calibration**; SurroundLink never fabricates offsets from noisy readings.

---

## Known Limitations

- Windows installer/executables are unsigned previews (SmartScreen prompt expected); Android APK is debug-signed.
- Human-ear listening confirmation on real movies/games and live OS-paired Bluetooth RFCOMM audio benchmarks remain **pending**.
- Samsung `SM-A166P` disables public A2DP Sink and LE Audio/BAP APIs; Bluetooth mode uses **Classic RFCOMM (`SLB1`)**.
- System-wide front delay compensation requires an already-authorized virtual audio endpoint until a signed SysVAD driver is completed.
- Automatic Windows Wi-Fi Direct (`PrivateNetwork.exe`) remains blocked on the test laptop while Windows Mobile Hotspot holds the virtual adapter.

See [Known Issues](docs/KNOWN_ISSUES.md) and [Test Results](docs/TEST_RESULTS.md) for measured hardware evidence.

---

## Developer & Technical Documentation

- [Real-Time Audio Engine](docs/REALTIME_AUDIO_ENGINE.md) · [Virtual Audio Device](docs/VIRTUAL_AUDIO_DEVICE.md) · [UDP Transport](docs/UDP_TRANSPORT.md) · [Opus Codec](docs/OPUS_CODEC.md) · [Bluetooth Transport](docs/BLUETOOTH_TRANSPORT.md)
- [Audio Synchronization](docs/AUDIO_SYNCHRONIZATION.md) · [Audio Stability](docs/AUDIO_STABILITY.md) · [Acoustic Calibration](docs/ACOUSTIC_CALIBRATION.md) · [Performance Benchmarks](docs/PERFORMANCE_BENCHMARKS.md)
- [Test Results](docs/TEST_RESULTS.md) · [Known Issues](docs/KNOWN_ISSUES.md) · [Release Guide](docs/RELEASE_GUIDE.md) · [Changelog](CHANGELOG.md)
- Continuity: [AI Context](AI_CONTEXT.md) · [AI Handover](AI_HANDOVER.md) · [Project Status](PROJECT_STATUS.md) · [Implementation Plan](IMPLEMENTATION_PLAN.md)

### Build & Test from Source

```powershell
python -m unittest discover -s tests -v
.\tests\android-wire.ps1
.\windows\package.ps1
.\android\build.ps1
```

---

## Ownership & Licensing

**SurroundLink by STC** — Copyright © 2026 STC (Shardul Technologies Corporation).  
Proprietary software draft terms and bundled upstream notices (`CPython`, `OpenSSL`, `libopus`, `Oboe`, `.NET WPF`, `Inno Setup`, and MIT-licensed SysVAD sample attribution) are documented in [EULA Draft](docs/EULA_DRAFT.md) and [Third-Party Notices](docs/THIRD_PARTY_NOTICES.md).
