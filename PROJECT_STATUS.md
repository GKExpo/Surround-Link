# SurroundLink by STC — Project Status
Last updated: 2026-12-03. Verification labels are strictly separated: `BUILD_VERIFIED`, `UNIT_TESTED`, `INTEGRATION_TESTED`, `HARDWARE_VERIFIED`, `VISUALLY_VERIFIED`, `BLOCKED`, `PLANNED`.

| Feature | Status | Verification Evidence | Remaining Work |
|---|---|---|---|
| Native WPF desktop (`SurroundLink.exe`) | `VISUALLY_VERIFIED` | Compiled with `csc.exe`; launched independently from portable ZIP; all 6 pages screenshot-inspected | Interactive end-to-end GUI click-through against live phone |
| Portable Windows ZIP (`SurroundLink-Windows-x64.zip`) | `INTEGRATION_TESTED` | Extracted outside repo to `%TEMP%`; launched GUI and bundled `host.py` cleanly (`0` orphans on `STOP`) | Clean-VM check on another PC |
| Per-user Windows installer (`SurroundLink-Setup-x64.exe`) | `BUILD_VERIFIED` | Built by Inno Setup 6 (`13,188,157` bytes); verified `NotSigned`; published & downloadable on `v0.2.0` release | Interactive install/uninstall QA; owner code-signing cert |
| Windows audio host (`host.py`, `Capture.cs`, `front.py`) | `UNIT_TESTED` / `HARDWARE_VERIFIED` | 9/9 Python tests pass; 48 kHz WASAPI capture & `2200+` real frames streamed to Galaxy; UTF-8 BOM fix verified | Controlled WAV front/rear acoustic balance test with owner |
| DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`) & chime | `UNIT_TESTED` | Unit-tested filter separation, mute ramping, `TEST` chime synthesis, and live BOM stdin commands | Owner subjective listening comparison across presets |
| UDP 47834 discovery & RSA-2048 approval (`Pairing.cs`, `Nearby.java`) | `HARDWARE_VERIFIED` | Tested Dell <-> Galaxy SM-A166P over Phone Hotspot (`SLD1` -> `PHONE` -> `OFFER` -> `ACCEPT` -> `KEY`) | Test explicit `REJECT` flow from UI |
| Trusted devices (`TrustedStore.cs`, `TrustedComputers.kt`) | `HARDWARE_VERIFIED` | Galaxy auto-approved `DESKTOP-DJDNH67` across APK reinstall (`AUTO_APPROVED_TRUSTED=True`); Forget flow verified | Live interactive DPAPI rename/forget check in WPF `My Devices` |
| Modernized Android app (`MainActivity.kt`, `SpeakerService.java`) | `VISUALLY_VERIFIED` / `HARDWARE_VERIFIED` | Gradle 8.13 build + `apksigner` pass; installed on SM-A166P; 6 screenshots inspected; `AudioTrack` streamed `2200+` frames | Release keystore configuration for Play/distribution |
| Cross-device encrypted `SL01` streaming (Phone Hotspot) | `HARDWARE_VERIFIED` | `48 kHz`, clock probe RTT `1.5–1.67 ms`, jitter `13–16 ms`, `0–7` late drops, `2–21` underruns across `2200+` frames | Sustained 15+ minute stability & drift test |
| Screen-off Android playback (`SpeakerService`) | `HARDWARE_VERIFIED` | `KEYCODE_SLEEP` test confirmed `SpeakerService` stayed running and processed `1300 -> 2100+` frames while screen locked | Test incoming phone call audio-focus interruption |
| Concurrent laptop internet during Phone Hotspot audio | `HARDWARE_VERIFIED` | `TCP 443` to `github.com` succeeded (`True`) during active Phone Hotspot streaming | Test high-bitrate internet video streaming alongside audio |
| Windows Wi-Fi Direct private network (`PrivateNetwork.exe`) | `BLOCKED` | 12 s diagnostic timed out while `Local Area Connection* 4` (Wi-Fi Direct Virtual Adapter #4) is already `Up` at `72.2 Mbps` | Disable Mobile Hotspot and test Wi-Fi Direct interactively |
| Human-ear audible playback confirmation | `PLANNED` | Packet/AudioTrack delivery verified; human-ear listening cannot be automated | Owner listening test on Dell + Galaxy SM-A166P |
| Acoustic front/rear synchronization measurement | `PLANNED` | Software clock probes (`1.5–1.67 ms` RTT) measured; no mic recording | External recorder impulse measurement; owner system-routing decision |
