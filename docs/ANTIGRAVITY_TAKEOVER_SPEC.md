# SurroundLink by STC — Antigravity Takeover Specification

**Tagline:** Your devices. One immersive sound system.  
**Organization:** STC — Shardul Technologies Corporation  
**Repository:** https://github.com/GKExpo/Surround-Link (`main`)  
**Takeover Date:** 2026-12-03  
**Previous Agent:** OpenAI Codex  
**Current Agent:** Antigravity  

---

## 1. Assignment & Scope

Antigravity is taking over an active, existing cross-device distributed audio project from OpenAI Codex. Development continues from the existing repository and uncommitted work without restarting from scratch, discarding working components, or inventing unverified results.

### Target Platforms & Physical Test Hardware
- **Windows 11 x64:** Dell G15 5530, Intel Core i7-13650HX, NVIDIA GeForce RTX 3050 6 GB, 16 GB RAM.
- **Android:** Samsung Galaxy A16 5G (`SM-A166P`), Android 16 / Samsung One UI, connected via authorized ADB (`R9ZY30882FV`).

### Core Product Requirements
- Offline, local-first, router-free wireless audio transmission (plus Phone Hotspot, Windows Mobile Hotspot, Existing Wi-Fi, and Manual IP fallbacks).
- Local front audio on Windows + processed rear/surround audio on Android.
- Stereo ambience extraction (`(L - R)/2`), selectable DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), independent rear volume, mute, surround intensity, manual delay calibration, and test tones.
- GlideX-inspired cross-device discovery, explicit user approval, trusted-device persistence, automatic reconnection, and background/screen-off Android playback.
- Proprietary STC branding and packaging (`SurroundLink.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Setup-x64.exe`, `SurroundLink-Android-debug.apk`), with no accounts, subscriptions, or cloud audio relays.

---

## 2. Recovered Codex State (Baseline at Takeover)

At takeover (`git` HEAD `aaf5cb9` on `main`, matching `origin/main`):
- **Committed baseline:** Initial `windows/` (`Capture.cs`, `PrivateNetwork.cs`, `host.py`, `front.py`, `build.ps1`, `start.ps1`, `diagnostics.ps1`), `android/` (`MainActivity.java`, `Receiver.java`, `Wire.java`, `build.ps1`), `tests/`, and initial continuity docs.
- **Uncommitted Codex work recovered:**
  - `windows/desktop/Desktop.cs`, `Pairing.cs`, `ProcessGroup.cs`, `Shell.xaml`, `mark.py`, `setup.iss`, `windows/package.ps1`, and modified `windows/host.py` (added `--desktop` stdin loop and bundled OpenSSL lookup).
  - Pre-built Windows artifacts in `windows/build/product/SurroundLink.exe`, `windows/build/distribution/SurroundLink-Windows-x64.zip`, and `windows/build/distribution/SurroundLink-Setup-x64.exe`.
  - Android Gradle + Kotlin + Jetpack Compose Material 3 project configuration (`android/build.gradle`, `android/app/build.gradle`, `android/settings.gradle`, `android/gradle.properties`, modified `android/build.ps1`).
  - Partial Android companion classes: `Nearby.java` (UDP port 47834 discovery + RSA-2048 invitation/approval) and `SpeakerService.java` (foreground `mediaPlayback` service, referencing an uncreated `StudioActivity.class`).
  - `docs/PRODUCT_MODERNIZATION_SPEC.md`, `docs/EULA_DRAFT.md`, `docs/THIRD_PARTY_NOTICES.md`.
- **Verified at takeover baseline:**
  - `python -m unittest discover -s tests -v`: 7/7 passed.
  - `.\tests\android-wire.ps1`: passed (`Android wire format and clock fixtures passed`).
  - Galaxy `SM-A166P` connected over ADB (`R9ZY30882FV`) with v0.1 APK (`versionCode=1`) installed and actively hosting Phone Hotspot (`swlan0` `10.232.193.171/24` <-> Dell `Wi-Fi` `10.232.193.169/24`).

---

## 3. Execution Priorities

1. **Windows Host & Native WPF Desktop (`windows/`):**
   - Preserve `rear()` compatibility while adding genuine DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), click-free gain ramping, live mute, delay updates, rear test chime, PCM RMS metering, and clean `STOP` shutdown (no `os._exit(0)` orphan `Capture.exe`).
   - Add DPAPI-protected trusted device store (`TrustedStore.cs`), gateway-unicast + subnet-broadcast UDP discovery and `REJECT` handling (`Pairing.cs`), and complete the STC dark-themed WPF UI (`Shell.xaml`, `Desktop.cs`) with Overview, My Devices, Surround Studio, Calibration, Connectivity, Diagnostics, and Settings/About.
   - Rebuild and independently verify `SurroundLink-Windows-x64.zip` outside the repository and inspect `SurroundLink-Setup-x64.exe`.
2. **Android Companion Modernization (`android/`):**
   - Add original vector adaptive launcher icon, monochrome notification icon, dark theme, and updated manifest permissions/foreground service declaration.
   - Upgrade `Nearby.java` (AndroidKeyStore RSA-2048 with safe fallback, `REJECT`, configurable name), `Receiver.java` (live volume/mute/trim/RMS telemetry), `SpeakerService.java` (fix `MainActivity` target, WakeLock/WifiLock, AudioFocus, notification controls), and `TrustedComputers.kt`.
   - Build `MainActivity.kt` in Jetpack Compose + Material 3 with Disconnected Home + Radar, Approval Modal, Active Speaker + live PCM rings + Calibration sheet, Devices, and Settings.
3. **Cross-Device Hardware Verification & Documentation:**
   - Test UDP discovery, RSA approval, encrypted SL01 PCM streaming, DSP/volume/calibration controls, screen-off playback, and concurrent internet on Dell G15 + Galaxy `SM-A166P`.
   - Capture and visually inspect screenshots in `docs/screenshots/windows/` and `docs/screenshots/android/`.
   - Update all continuity docs (`AI_HANDOVER.md`, `AI_CONTEXT.md`, `PROJECT_STATUS.md`, `IMPLEMENTATION_PLAN.md`, `CHANGELOG.md`, `README.md`) and commit verified milestones cleanly to `main`.

---

## 4. Missing Historical Material

The original pre-bootstrap specification prompt remains unavailable in the repository (`docs/MASTER_SPECIFICATION.md` notes this provenance gap). All requirements here derive from `docs/MASTER_SPECIFICATION.md`, `docs/PRODUCT_MODERNIZATION_SPEC.md`, the recovered Codex code, and the Antigravity takeover brief.
