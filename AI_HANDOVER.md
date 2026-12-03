# SurroundLink AI Handover

## Last Updated
2026-12-03

## Current Agent
Antigravity

## Previous Agent
OpenAI Codex

## Git State
- **Branch:** `main`
- **Base Commit:** `aaf5cb9` (`feat: implement SurroundLink wireless audio prototype`)
- **Uncommitted changes prior to final commit:** See `git status` and Milestone Commits below; all Codex work was preserved and extended.

## Recovered Codex Work
When Antigravity took over after Codex stopped mid-session, the repository (`aaf5cb9`) contained the following uncommitted Codex additions:
- **Windows desktop shell & packaging:** `windows/desktop/Desktop.cs`, `Pairing.cs`, `ProcessGroup.cs`, `Shell.xaml`, `mark.py`, `setup.iss`, `windows/package.ps1`, modified `windows/host.py` (`--desktop` stdin loop and bundled `tls/openssl.exe` lookup), plus pre-built `windows/build/product/SurroundLink.exe`, `SurroundLink-Windows-x64.zip`, and `SurroundLink-Setup-x64.exe`.
- **Android Gradle/Compose scaffolding:** `android/build.gradle`, `android/app/build.gradle` (AGP 8.9.1, Kotlin 2.0.21, Compose Material 3 `1.3.1`), `android/settings.gradle`, `android/gradle.properties`, modified `android/build.ps1`, `Nearby.java` (UDP 47834 RSA-2048 discovery/approval), and `SpeakerService.java` (foreground service referencing an uncreated `StudioActivity.class`).
- **Documentation:** `docs/PRODUCT_MODERNIZATION_SPEC.md`, `docs/EULA_DRAFT.md`, `docs/THIRD_PARTY_NOTICES.md`.

## Current Development Objective
Deliver a cohesive, locally-verified v0.2 Windows + Android companion release with GlideX-inspired UDP discovery, RSA approval, trusted-device persistence, modernized WPF and Jetpack Compose UIs, real cross-device encrypted PCM streaming over router-free Phone Hotspot, independent portable Windows runtime verification, and accurate documentation.

## Completed Work (Antigravity)
- **Takeover & Continuity:** Created `docs/ANTIGRAVITY_TAKEOVER_SPEC.md` preserving the takeover brief and recovered Codex state without modifying `docs/MASTER_SPECIFICATION.md`.
- **Windows Host & Desktop (`windows/`):**
  - Upgraded `windows/host.py`: preserved `rear()` API for existing tests; added `DspState`, `process_rear()` with 5 distinct DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), per-sample linear gain ramping, live `MUTE`, `DELAY`, `TEST` chime synthesis (active even during WASAPI silence), real PCM RMS `LEVEL` reporting, clean `STOP` shutdown via `stop_event` (no `os._exit(0)` orphan `Capture.exe`), unbuffered `sys.stdin.readline()`, and UTF-8 BOM (`\ufeff`) stripping for `.NET Process.StandardInput`.
  - Created `windows/desktop/TrustedStore.cs` (DPAPI `CurrentUser`-encrypted public-key fingerprint store in `%LOCALAPPDATA%\STC\SurroundLink\trusted.dat`).
  - Updated `windows/desktop/Pairing.cs`: added IPv4 gateway unicast alongside subnet broadcast for `SLD1` discovery (enables Phone Hotspot discovery and stateful UDP firewall return path), `REJECT` signature verification, and `Cancel()`.
  - Modernized `windows/desktop/Shell.xaml`, `Desktop.cs`, `mark.py`, and `package.ps1`: unified STC dark palette (`#111317` / `#171A20` / `#20252C` / `#7BD8BF`), dark `ComboBox` `ControlTemplate`, 7 navigation sections (`Overview`, `My Devices`, `Surround Studio`, `Calibration`, `Connectivity`, `Diagnostics`, `Settings & About`), live PCM meters, trusted auto-approve toggle, system tray Mute/Find/End/Exit, and `--capture-page` screenshot mode.
- **Android Companion (`android/`):**
  - Updated `AndroidManifest.xml` (removed legacy `<uses-sdk>`/version attributes for AGP 8.9, added `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, declared `.SpeakerService`).
  - Created vector adaptive launcher icon (`mipmap-anydpi-v26/ic_launcher*.xml`, `ic_launcher_background.xml`, `ic_launcher_foreground.xml`), monochrome notification icon (`ic_stat_surroundlink.xml`), and dark launch theme (`values/themes.xml`).
  - Upgraded `Nearby.java`: `AndroidKeyStore` RSA-2048 persistence with explicit `OAEPParameterSpec("SHA-1", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)` and in-memory fallback, exact 256-byte modulus extraction, `setReuseAddress(true)`, configurable device name, signed `REJECT`, `TrustCheck` auto-approve hook, and immediate retry acceptance for fresh signed `OFFER`s from the same host key.
  - Upgraded `Receiver.java`: added live `setVolume(volume, muted)`, live `setTrimMs(trimMs)`, PCM16 RMS level calculation, and structured `TelemetryListener`.
  - Upgraded `SpeakerService.java`: fixed notification intent target (`MainActivity.class`), added `ic_stat_surroundlink`, Mute/Disconnect notification actions, `PARTIAL_WAKE_LOCK`, `WIFI_MODE_FULL_LOW_LATENCY` lock, and `AudioFocusRequest` handling.
  - Created `TrustedComputers.kt` and replaced `MainActivity.java` with Jetpack Compose Material 3 `MainActivity.kt` (Disconnected Radar + Discoverable toggle, Connection Request Approval modal, Active Speaker stage with PCM-driven ring + live metrics + Mute/Delay sheet, Devices tab, Settings tab).
- **Tests:** Expanded `tests/test_host.py` with DSP mode, mute gain-ramp, chime synthesis, RMS, and desktop command + UTF-8 BOM tests.

## Work In Progress
- None in code for v0.2 scope; owner-involved physical listening check, acoustic front/rear mic sync, and Windows driver/Wi-Fi Direct ownership checks remain next-session gates.

## Planned Work
- Owner listening confirmation of audible rear playback on Galaxy SM-A166P and external-recorder acoustic sync measurement.
- Investigate/resolve Windows Mobile Hotspot conflict (`Local Area Connection* 4` active) for `PrivateNetwork.exe` Wi-Fi Direct mode.
- Controlled system-wide front audio delay routing (future virtual audio endpoint — requires signed driver strategy and owner approval).
- Commercial Authenticode and Android release key signing (awaiting owner certificates).

## Files Created
- `docs/ANTIGRAVITY_TAKEOVER_SPEC.md`
- `windows/desktop/TrustedStore.cs`
- `android/app/src/main/java/online/shardul/surroundlink/MainActivity.kt`
- `android/app/src/main/java/online/shardul/surroundlink/TrustedComputers.kt`
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- `android/app/src/main/res/drawable/ic_launcher_background.xml`
- `android/app/src/main/res/drawable/ic_launcher_foreground.xml`
- `android/app/src/main/res/drawable/ic_stat_surroundlink.xml`
- `android/app/src/main/res/values/themes.xml`
- `docs/screenshots/windows/{overview,devices,studio,calibration,connections,metrics}.png`
- `docs/screenshots/android/{home_disconnected,devices,settings,approval_modal,active_speaker,calibration_sheet}.png`

## Files Modified
- `windows/host.py`, `windows/package.ps1`, `windows/desktop/Desktop.cs`, `windows/desktop/Pairing.cs`, `windows/desktop/Shell.xaml`, `windows/desktop/mark.py`
- `android/app/src/main/AndroidManifest.xml`, `Nearby.java`, `Receiver.java`, `SpeakerService.java` (removed `MainActivity.java`)
- `tests/test_host.py`
- `AI_HANDOVER.md`, `AI_CONTEXT.md`, `PROJECT_STATUS.md`, `IMPLEMENTATION_PLAN.md`, `CHANGELOG.md`, `README.md`

## Existing Components Preserved
- `windows/Capture.cs` (WASAPI loopback capture at 48 kHz), `windows/PrivateNetwork.cs`, `windows/front.py`, `windows/build.ps1`, `windows/start.ps1`, `windows/diagnostics.ps1`.
- `android/app/src/main/java/online/shardul/surroundlink/Wire.java` and `tests/WireTest.java`.
- `SL01` wire framing, TLS 1.2+ SHA-256 certificate pinning, 5-probe clock offset estimation, periodic 1000-frame resync, and bounded AudioTrack scheduling.

## Architecture Decisions
- Retained native WPF (`Shell.xaml` + `Desktop.cs` via .NET Framework 4.8 `csc.exe`) + bundled CPython 3.11.9 embeddable host + Inno Setup 6 per-user installer to preserve zero-dependency packaging without requiring global Python or VS Build Tools.
- Added gateway-unicast `SLD1` discovery in `Pairing.cs` alongside subnet broadcast so router-free Android Phone Hotspot discovery works reliably even when Windows `Wi-Fi` is on the `Public` firewall profile.
- Preserved TCP/TLS `SL01` transport for initial cross-device benchmarking (observed 1.5–1.67 ms clock probe RTT and 13–16 ms jitter over Phone Hotspot).

## Commands Executed & Results
- `python -m unittest discover -s tests -v`: **9 passed in 0.288s** (`test_host.py` + `test_session.py`).
- `.\tests\android-wire.ps1`: **Passed** (`Android wire format and clock fixtures passed`).
- `.\windows\package.ps1`: **Exit 0**, built `SurroundLink.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Setup-x64.exe`.
- `.\android\build.ps1`: **Exit 0**, built & `apksigner verify` passed for `android/build/SurroundLink-Android-debug.apk`.

## Cross-Device & Hardware Verification (Dell G15 5530 <-> Galaxy SM-A166P)
- **Network Mode:** Router-free Android Phone Hotspot (`swlan0` `10.232.193.171/24` <-> Dell `Wi-Fi` Intel AX201 `10.232.193.169/24`).
- **UDP 47834 Discovery & RSA-2048 Approval:** Verified `SLD1` -> `PHONE|SM-A166P` (344-char modulus), explicit approval modal (`71A4 · 397D`), device Forget, and trusted auto-approve reconnection (`E2CB98B2`, `AUTO_APPROVED_TRUSTED=True`).
- **Encrypted TCP 47832 Streaming:** Verified `AndroidKeyStore` RSA-OAEP-SHA1 ticket decryption, pinned TLS `SL01` handshake, and `2200+` continuous 48 kHz PCM frames transmitted across the 1000-frame periodic resync boundary.
- **Measured Phone Telemetry (`Receiver.java` / UI dump):** `48 kHz`, clock probe RTT `1.5–1.67 ms`, interarrival jitter `13–16 ms`, late drops `0–7`, `AudioTrack` underruns `2–21`.
- **Screen-Off Playback (`KEYCODE_SLEEP`):** Confirmed `SpeakerService` remained active (`SERVICE_RUNNING_DURING_SLEEP=True`) and continued processing frames (`1300 -> 2100+` and `1500 -> 1900+`) while the Galaxy display was locked.
- **Concurrent Internet:** Confirmed Dell `TCP 443` connection to `github.com` succeeded (`CONCURRENT_INTERNET_TCP443=True`) during active Phone Hotspot streaming.
- **Windows Portable Runtime Verification:** Extracted `SurroundLink-Windows-x64.zip` to `%TEMP%\SurroundLink-Portable-Verify`, verified standalone `SurroundLink.exe` launch/screenshot capture, verified bundled `runtime\python.exe -u engine\host.py` ticket generation + UTF-8 BOM `MODE Mirror` command handling + clean `STOP` exit with `0` orphaned processes.
- **Bounded `PrivateNetwork.exe` Diagnostic (12 s):** Timed out because `Local Area Connection* 4` (`Microsoft Wi-Fi Direct Virtual Adapter #4`, `192.168.137.1/24`) is already `Up` at `72.2 Mbps`.

## Audible Playback & Acoustic Sync Verification
- **Human-ear audible playback:** **NOT YET VERIFIED** (requires owner listening test on the Galaxy SM-A166P; `AudioTrack` sample submission and `Receiver.java` telemetry were verified).
- **Acoustic synchronization:** **NOT YET VERIFIED** (requires external microphone/recorder measurement at listening position).

## Visual Verification
- Captured and inspected all 6 Windows screenshots in `docs/screenshots/windows/` (`overview.png`, `devices.png`, `studio.png`, `calibration.png`, `connections.png`, `metrics.png`) and fixed an initial light-themed `ComboBox` contrast defect.
- Captured and inspected all 6 Android screenshots in `docs/screenshots/android/` (`home_disconnected.png`, `devices.png`, `settings.png`, `approval_modal.png`, `active_speaker.png`, `calibration_sheet.png`) and fixed button label clipping/ellipsizing defects.

## Packaging & GitHub Release Verification
- **GitHub Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0 (`SurroundLink by STC — v0.2.0 Public Preview`, tag `v0.2.0` on `main` at `c8acac5`, marked `prerelease`).
- `windows/build/product/SurroundLink.exe` (`91,136` bytes, compiled x64 .NET Framework 4.8 WPF).
- `windows/build/distribution/SurroundLink-Windows-x64.zip` (`14,394,391` bytes, SHA-256 `a1fadab33b77852347685a2964879401872e920f17c0b6cdee5e85c79b6d6eb4`; independently extracted & runtime-verified).
- `windows/build/distribution/SurroundLink-Setup-x64.exe` (`13,188,157` bytes, SHA-256 `a3a648a2a91433d3d60fb16848edb819183f291cfdbf2924b3133fc321e49cb0`; built by Inno Setup 6; `Get-AuthenticodeSignature` reports `NotSigned`).
- `android/build/SurroundLink-Android-debug.apk` (`22,941,990` bytes, SHA-256 `990674c70d98a0547189431b20eafa2fa4abfa91a21d6b4c8dbe467f4c409120`; built by Gradle 8.13 / AGP 8.9.1, debug-signed & `apksigner` verified, installed on `SM-A166P` as v0.2 `versionCode=2`).
- `windows/build/distribution/SHA256SUMS.txt` (`285` bytes) generated and uploaded alongside the three binaries; all 4 assets verified publicly downloadable.

## Known Issues & Current Blockers
- `PrivateNetwork.exe` Wi-Fi Direct legacy GO times out while Windows Mobile Hotspot / `Local Area Connection* 4` holds the Wi-Fi Direct virtual adapter active; Phone Hotspot is the verified router-free mode.
- Windows `SurroundLink-Setup-x64.exe` and `SurroundLink.exe` are unsigned (SmartScreen prompt expected).
- System-wide WASAPI loopback cannot delay front speakers independently of Windows playback (`--wav` mode supports deterministic front/rear scheduling).
- Live Windows WPF `SurroundLink.exe` GUI session connecting to Galaxy was not interactively driven end-to-end (individual components—`SurroundLink.exe` portable launch, `Pairing.cs` + `host.py` E2E against Galaxy, and `Desktop.cs` DPAPI `TrustedStore`—were verified).

## Exact Next Steps
1. Ask the project owner to perform a short physical listening test (play stereo media / click `Test rear chime` in `Surround Studio`) to confirm audible rear sound on the Galaxy SM-A166P and subjective front/rear balance.
2. Disable Windows Mobile Hotspot (`Local Area Connection* 4`) and test `Start private Wi-Fi` (`PrivateNetwork.exe`) interactively, plus test existing-router LAN mode.
3. Measure acoustic front/rear arrival offset with an external recorder in `--wav` mode and calibrate default `trimMs`.
4. Test interactive `SurroundLink.exe` end-to-end GUI session (clicking `Find speakers` -> `Connect` -> `Surround Studio` sliders/meters -> `End session`).

## Instructions for the Next AI Agent
Read `AGENTS.md` and `AI_CONTEXT.md` first. Do not rewrite working `Capture.cs`, `host.py`, `Pairing.cs`, `Nearby.java`, `Receiver.java`, or `Wire.java` transport/crypto primitives. Remember `.NET Process.StandardInput` prepends a UTF-8 BOM on its first line (`host.py` now strips `\ufeff`), and remember Phone Hotspot discovery relies on gateway unicast `SLD1` in `Pairing.cs`.
