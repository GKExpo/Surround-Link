# SurroundLink by STC — Implementation Plan & Roadmap

## Current Milestone
**Milestone M3 (`v0.2.1` Audio Stability, Synchronization, Permanent Docs & Official Release)** — Decoupled audio engine implemented and delay-sweep verified (`0` underruns across `9,000` frames); active 10-minute sustained hardware benchmark in progress prior to tagging and publishing `v0.2.1`.

## Completed Milestones
- **M0 — Initialization & Core Signal Path (Codex):** `Capture.cs`, `PrivateNetwork.cs`, `host.py` (`SL01` TLS + PCM), `front.py`, `Wire.java`, `Receiver.java`, initial `MainActivity.java`, unit tests, and initial GitHub publication (`aaf5cb9`).
- **M1 — Interrupted Desktop Shell & Compose Scaffolding (Codex):** Initial WPF `Shell.xaml`/`Desktop.cs`/`Pairing.cs`/`package.ps1`/`setup.iss`, Gradle 8.13 + Material 3 Compose setup, `Nearby.java`, and `SpeakerService.java`.
- **M2 (`v0.2.0`) — Takeover Completion, Modernization & Phone Hotspot E2E (Antigravity):** Completed DSP modes, DPAPI `TrustedStore`, dark WPF UI, Jetpack Compose `MainActivity.kt`, Phone Hotspot discovery/approval/streaming, Desktop window restore fix (`651414d`), and published `v0.2.0` pre-release (`467910648`).
- **M3 (`v0.2.1`) — Audio Stability & Synchronization (Antigravity, verifying 10m sustained run):**
  - Built decoupled `PcmRingBuffer`, `DelayController`, `StabilityProfile`, two-thread `Receiver`, `Capture.cs` 1 ms timer + preallocated buffers, `host.py` sample-timeline WASAPI & `-500..+500 ms` controlled WAV delay, and debounced sliders.
  - Verified 9/9 Python tests, `WireTest` + `AudioEngineTest` JVM tests, and `0`-underrun live Galaxy delay sweep (`-200..+350 ms`).

## Remaining Tasks (Priority Order)
1. **Complete 10-Minute Sustained Benchmark & Publish `v0.2.1` Release (P0, active):** Record final 10-minute hardware telemetry, commit/push docs, tag `v0.2.1`, publish GitHub Release with `SHA256SUMS.txt`, and independently download-verify all assets.
2. **Owner Audible & Acoustic Check (P0):** Owner listening confirmation on Dell + Galaxy SM-A166P and external-mic impulse alignment in `--wav` mode.
3. **Wi-Fi Direct / LAN Verification (P1):** Test `PrivateNetwork.exe` with Windows Mobile Hotspot (`Local Area Connection* 4`) turned off, and verify shared-router LAN mode independently.
4. **System-Wide Controlled Front Delay & Signing (P2):** Evaluate signed virtual audio endpoint for system-wide front delay, optional Oboe/UDP transport if ever needed, and commercial Authenticode / Android release signing.
