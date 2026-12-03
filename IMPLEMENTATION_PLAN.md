# SurroundLink by STC — Implementation Plan & Roadmap

## Current Milestone
**Milestone M2 (Desktop Packaging, Android Modernization & Phone Hotspot E2E) — Code & Hardware Telemetry Complete**  
Remaining gate before M2 full sign-off: owner physical listening confirmation on Galaxy SM-A166P.

## Completed Milestones
- **M0 — Initialization & Core Signal Path (Codex):** `Capture.cs` (48 kHz WASAPI), `PrivateNetwork.cs`, `host.py` (`SL01` TLS + PCM), `front.py` (waveOut), `Wire.java`, `Receiver.java`, initial `MainActivity.java`, unit tests, and initial GitHub publication (`aaf5cb9`).
- **M1 — Interrupted Desktop Shell & Compose Scaffolding (Codex):** Initial WPF `Shell.xaml`/`Desktop.cs`/`Pairing.cs`/`package.ps1`/`setup.iss`, Gradle 8.13 + Material 3 Compose setup, `Nearby.java`, and `SpeakerService.java`.
- **M2 — Takeover Completion, Modernization & Cross-Device E2E (Antigravity):**
  - Completed Windows DSP modes, gain ramping, test chime, RMS metering, clean shutdown, UTF-8 BOM stdin fix, DPAPI `TrustedStore.cs`, gateway-unicast discovery, and polished dark WPF UI.
  - Completed Jetpack Compose Material 3 Android app (`MainActivity.kt`, `TrustedComputers.kt`, adaptive icons, `AndroidKeyStore` OAEP fix, `SpeakerService` wake/Wi-Fi locks & audio focus).
  - Verified independent portable Windows runtime, all 9 Python tests, Java wire tests, visual screenshots on both platforms, and live Phone Hotspot discovery, approval, trusted auto-reconnect, 2200+ frame encrypted PCM streaming, screen-off continuity, and concurrent internet on Dell G15 + Galaxy SM-A166P.

## Remaining Tasks (Priority Order)
1. **Owner Audible & Acoustic Check (P0):** Play media / `Test rear chime` with owner listening to verify audible Galaxy rear speaker output and subjective front/rear balance.
2. **Wi-Fi Direct / LAN Verification (P1):** Test `PrivateNetwork.exe` with Windows Mobile Hotspot (`Local Area Connection* 4`) turned off, and verify ordinary same-router LAN mode independently.
3. **Acoustic Synchronization Measurement (P1):** Record paired front/rear test impulses in `--wav` mode with an external microphone to measure actual speaker arrival offset and long-session drift.
4. **Installer & Interactive GUI Walkthrough (P1):** Test `SurroundLink-Setup-x64.exe` install/uninstall and drive an interactive `SurroundLink.exe` GUI session against the Galaxy.
5. **System-Wide Controlled Front Delay & Signing (P2 / Future):** Evaluate signed virtual audio endpoint architecture (requires owner driver-signing decision) and commercial Authenticode / Android release signing keys.
