# SurroundLink by STC

**Your devices. One immersive sound system.**

SurroundLink turns an existing Android smartphone placed behind the listener into a dedicated wireless rear speaker for a Windows 11 laptop—preserving front audio on your laptop without external speakers, accounts, subscriptions, or cloud audio relays.

**Platform:** Windows 11 (x64) · Android 10+ (API 29+) · **Latest Release:** [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases)

---

## About SurroundLink

Watching movies, anime, series, or YouTube on a laptop typically limits audio to the front speakers directly in front of you. SurroundLink distributes audio across devices you already own:

- **Laptop (Front):** Plays normal front audio through your Windows speakers.
- **Smartphone (Rear):** Placed behind your seating position, receives encrypted wireless PCM audio and reproduces ambience-extracted rear sound (or a synchronized mirror feed).
- **Local-First & Offline:** All audio capture, DSP processing, device discovery, and TLS-encrypted streaming happen directly on your local Wi-Fi or Phone Hotspot. No internet connection, cloud server, or user account is required.

> **Note on Surround Processing:** In system loopback mode, SurroundLink derives rear surround ambience (`(L - R) / 2`) from Windows stereo output rather than intercepting discrete native 5.1/7.1 channels.

---

## Key Features

- **Standalone Windows Desktop App (`SurroundLink.exe`):** Native WPF interface bundling its own Python audio runtime, OpenSSL, WASAPI loopback capture, and system tray controls.
- **Modernized Android Companion:** Built with Jetpack Compose Material 3, edge-to-edge layout, live PCM-reactive speaker indicator, and a foreground `mediaPlayback` service that keeps playing with the screen locked.
- **GlideX-Inspired Discovery & Approval:** Automatic `UDP` discovery on shared networks or Phone Hotspots, 8-character pairing code confirmation, and optional one-tap trusted-device reconnection.
- **Encrypted `SL01` Audio Transport:** `TLS 1.2+` with SHA-256 certificate pinning, RSA-2048 device identities, and one-time RSA-OAEP pairing tickets.
- **Decoupled Jitter Buffer & Stability Profiles:** Dedicated network receiver and urgent-priority audio playback worker with 6 stability profiles (`Automatic`, `Ultra Low Latency`, `Low Latency`, `Balanced`, `Smooth Audio`, `Maximum Stability`).
- **5 Selectable Audio Modes:** `Cinema`, `Anime`, `Music`, `Gaming`, and `Mirror`, plus independent rear speaker volume, mute, surround intensity, and an in-stream rear test chime.
- **Smooth Delay Calibration:** `-500 ms` to `+500 ms` calibration range with smooth playback-rate slewing, safe negative-buffer clamping, and live buffer/underrun/drift diagnostics.

---

## Screenshots

### Windows Desktop
| Listening Room (Overview) | Surround Studio |
|---|---|
| ![Windows Overview](docs/screenshots/windows/overview.png) | ![Windows Surround Studio](docs/screenshots/windows/studio.png) |

| My Devices | Connectivity |
|---|---|
| ![Windows My Devices](docs/screenshots/windows/devices.png) | ![Windows Connectivity](docs/screenshots/windows/connections.png) |

| Calibration | Diagnostics |
|---|---|
| ![Windows Calibration](docs/screenshots/windows/calibration.png) | ![Windows Diagnostics](docs/screenshots/windows/metrics.png) |

### Android Companion
| Disconnected Home | Connection Approval | Active Speaker |
|---|---|---|
| ![Android Home](docs/screenshots/android/home_disconnected.png) | ![Android Approval](docs/screenshots/android/approval_modal.png) | ![Android Active Speaker](docs/screenshots/android/active_speaker.png) |

| Delay Calibration | Trusted Devices | Settings & Stability |
|---|---|---|
| ![Android Calibration](docs/screenshots/android/calibration_sheet.png) | ![Android Devices](docs/screenshots/android/devices.png) | ![Android Settings](docs/screenshots/android/settings.png) |

---

## How It Works

```text
+-----------------------+      UDP 47834 Discovery       +-----------------------+
|   Windows 11 Laptop   | <----------------------------> |  Android Smartphone   |
|                       |   RSA-2048 Offer / Approval    |                       |
|  1. WASAPI Loopback   |                                |  4. Network Receiver  |
|  2. Rear DSP Engine   |     TCP 47832 (TLS 1.2+ SL01)  |  5. PCM Ring Buffer   |
|  3. Front Speakers    | =============================> |  6. AudioTrack Output |
+-----------------------+    Encrypted 48 kHz PCM16      +-----------------------+
```

1. **Windows** captures system playback via WASAPI loopback (or a stereo WAV in controlled sync mode) and derives the rear channel while front speakers continue playing locally.
2. **Discovery & Pairing** exchanges RSA-2048 public identities over the local network, displays a matching verification code on both screens, and delivers a one-time TLS pin and session token.
3. **Android** receives sequenced 48 kHz PCM frames into a bounded `PcmRingBuffer` and renders them on a dedicated audio thread using `DelayController` clock-drift stabilization.

For wire details, see [Protocol (`SL01`)](docs/PROTOCOL.md) and [Architecture](docs/ARCHITECTURE.md).

---

## Download

Download the latest release from **[GitHub Releases](https://github.com/GKExpo/Surround-Link/releases/latest)**:

- **Windows Installer:** [SurroundLink-Setup-x64.exe](https://github.com/GKExpo/Surround-Link/releases/latest/download/SurroundLink-Setup-x64.exe) (Per-user installer, Windows 11 x64)
- **Windows Portable:** [SurroundLink-Windows-x64.zip](https://github.com/GKExpo/Surround-Link/releases/latest/download/SurroundLink-Windows-x64.zip) (Extract and run `SurroundLink.exe`)
- **Android Companion:** [SurroundLink-Android-debug.apk](https://github.com/GKExpo/Surround-Link/releases/latest/download/SurroundLink-Android-debug.apk) (Android 10+ / API 29+)
- **Integrity Checksums:** [SHA256SUMS.txt](https://github.com/GKExpo/Surround-Link/releases/latest/download/SHA256SUMS.txt) (verify via `Get-FileHash <file> -Algorithm SHA256`)

---

## System Requirements

| Platform | Requirement |
|---|---|
| **Windows** | Windows 11 (x64), .NET Framework 4.8 (built into Windows), active audio playback device, Wi-Fi adapter |
| **Android** | Android 10 (API 29) or newer, Wi-Fi or Mobile Hotspot capability, notification permission (recommended for background controls) |
| **Network** | Direct Android Mobile Hotspot (router-free), shared local Wi-Fi, or Windows Mobile Hotspot |

Users installing packaged releases do **not** need Python, Android Studio, or development tools.

---

## Installation

### Windows
1. Download `SurroundLink-Setup-x64.exe` (or `SurroundLink-Windows-x64.zip`) from [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases).
2. Verify the downloaded file against the release `SHA256SUMS.txt` using `Get-FileHash <filename> -Algorithm SHA256`.
3. Run the installer (or extract the ZIP and launch `SurroundLink.exe`).
   - *Unsigned Preview Notice:* Development installers and executables are currently unsigned and may trigger a Windows Defender SmartScreen prompt (**More info → Run anyway**).

### Android
1. Download `SurroundLink-Android-debug.apk` from [GitHub Releases](https://github.com/GKExpo/Surround-Link/releases).
2. Allow installation from your browser or file manager if prompted.
3. Open **SurroundLink** and grant notification permission when requested so foreground/screen-off playback controls appear.
   - *Preview Signing Notice:* Preview APKs are debug-signed for evaluation.

---

## Quick Start (Phone Hotspot — Router-Free)

1. Turn on **Mobile Hotspot** on your Android phone and connect your Windows laptop to that Wi-Fi network.
2. Open **SurroundLink** on Android and keep **Discoverable** enabled.
3. Launch **SurroundLink** on Windows, confirm the Wi-Fi adapter is selected in **Connectivity**, then open **Overview** and click **Find speakers**.
4. Select your phone and click **Connect**.
5. Verify the 8-character code (`XXXX · XXXX`) matches on both screens and tap **Approve** on Android and **Yes** on Windows.
6. Place your phone behind your listening position, start playing stereo media on Windows (or click **Test rear chime** in **Surround Studio**), and adjust **Rear volume**, **Surround intensity**, **Playback stability**, or **Delay** calibration.

---

## Audio Modes & Stability Profiles

### Sound Modes (Windows → Surround Studio)
- **Cinema:** Warm stereo ambience extraction (`120 Hz–7 kHz` bandpass) tuned for movies and shows.
- **Anime:** Wider rear presence (`90 Hz–10 kHz`) for animation soundtracks and effects.
- **Music:** Gentle `5 kHz` low-pass rear ambience preserving front stereo imaging.
- **Gaming:** Zero-filter raw `(L - R) / 2` side extraction for minimal processing delay.
- **Mirror:** Mono `(L + R) / 2` feed (not surround) for verifying wireless audio path and sync.

### Playback Stability Profiles (Android → Settings)
- **Automatic (Recommended):** Adapts buffering (`50–220 ms`) based on measured network jitter and underruns.
- **Ultra Low Latency (~35 ms, Experimental)** / **Low Latency (~55 ms)** / **Balanced (~90 ms)** / **Smooth Audio (~150 ms)** / **Maximum Stability (~240 ms):** Fixed buffer targets trading latency for wireless resilience.

---

## Audio Synchronization & Calibration

- **Positive Delay (`+0` to `+500 ms`):** Accumulates additional audio cleanly in Android's `PcmRingBuffer` before playback.
- **Negative Delay (`-1` to `-500 ms`):** In system WASAPI loopback mode, Windows renders laptop front speakers immediately, so negative trim can only reduce Android's existing receiver buffer down to a safe `25 ms` floor (preventing frame-drop stuttering). Full `-500 ms` negative compensation is supported in controlled `--wav` playback mode by delaying front output.
- **Smooth Transitions:** Moderate adjustments slew smoothly via bounded playback-rate control (`±1.2%`); large jumps perform a single controlled fade transition.

See [Audio Stability](docs/AUDIO_STABILITY.md) and [Audio Synchronization](docs/AUDIO_SYNCHRONIZATION.md) for engineering details.

---

## Connection Modes

| Mode | Router Required | Status | Notes |
|---|---|---|---|
| **Android Phone Hotspot** | No | **Hardware Verified** | Recommended router-free mode; retains cellular/laptop internet where supported |
| **Existing Shared Wi-Fi** | Yes | **Implemented** | Both devices on the same subnet with UDP 47834 & TCP 47832 reachable |
| **Windows Mobile Hotspot** | No | **Guided Workflow** | Enable Windows Mobile Hotspot from Settings, connect phone, refresh adapters |
| **Manual IP / Ticket** | Optional | **Implemented** | Fallback under Android *Manual or private Wi-Fi connection* |
| **Windows Automatic Wi-Fi Direct** | No | **Unresolved / Blocked** | `PrivateNetwork.exe` times out when `Local Area Connection* 4` is already active |

---

## Troubleshooting

- **Phone not discovered:** Ensure both devices are on the same hotspot/Wi-Fi subnet, **Discoverable** is enabled on Android, and Windows **Connectivity** has the active Wi-Fi adapter selected.
- **Connection blocked or times out:** Allow `SurroundLink` / bundled `python.exe` on Private/local networks if Windows Defender Firewall prompts, or switch your Phone Hotspot Wi-Fi profile in Windows from **Public** to **Private**.
- **Audio stutters on congested Wi-Fi:** Switch Android **Settings → Playback stability** to **Smooth Audio** or **Maximum Stability**.
- **No rear audio during dialogue:** Mono-centered speech cancels in `(L - R) / 2` surround modes; switch temporarily to **Mirror** or play stereo music/movies, or click **Test rear chime**.

---

## Privacy & Security

- All audio capture, DSP, pairing, and encrypted streaming run strictly on your local network.
- No cloud servers, telemetry uploads, user accounts, or subscriptions.
- Trusted computer/speaker fingerprints are stored locally (`AndroidKeyStore` / Windows DPAPI `CurrentUser`), never in plaintext pairing logs.

---

## Known Limitations

- Windows installer and executable are currently unsigned (SmartScreen warning expected).
- Android APK is debug-signed for preview testing.
- Windows automatic Wi-Fi Direct (`PrivateNetwork.exe`) remains unresolved on test hardware when Windows Mobile Hotspot holds the virtual adapter.
- Acoustic front/rear synchronization has not yet been independently measured with an external microphone.
- System-wide WASAPI loopback cannot delay laptop front speakers independently without a future signed virtual audio driver.

See [Known Issues](docs/KNOWN_ISSUES.md) for full details.

---

## Developer & Technical Documentation

- [Architecture](docs/ARCHITECTURE.md) · [Protocol (`SL01`)](docs/PROTOCOL.md) · [Audio Stability](docs/AUDIO_STABILITY.md) · [Audio Synchronization](docs/AUDIO_SYNCHRONIZATION.md)
- [Performance Benchmarks](docs/PERFORMANCE_BENCHMARKS.md) · [Test Results](docs/TEST_RESULTS.md) · [Testing Guide](docs/TESTING.md) · [Release Guide](docs/RELEASE_GUIDE.md)
- [Changelog](CHANGELOG.md) · [Project Status](PROJECT_STATUS.md) · [Implementation Plan](IMPLEMENTATION_PLAN.md) · [AI Context](AI_CONTEXT.md) · [AI Handover](AI_HANDOVER.md)

### Build from Source

```powershell
python -m unittest discover -s tests -v
.\tests\android-wire.ps1
.\windows\package.ps1
.\android\build.ps1
```

---

## Ownership & Licensing

**SurroundLink by STC** — Copyright © 2026 STC (Shardul Technologies Corporation).  
Proprietary software draft terms and third-party dependency notices are provided in [EULA Draft](docs/EULA_DRAFT.md) and [Third-Party Notices](docs/THIRD_PARTY_NOTICES.md).
