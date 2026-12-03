# Changelog

## v0.2.1 Audio Stability Update — 2026-12-03
- **Decoupled Android Audio Engine:** Replaced single-threaded `Receiver.java` blocking writes with a dedicated network receiver thread (`surround-net-rx`), a preallocated `2,000 ms` `PcmRingBuffer`, a `DelayController` (`-500..+500 ms` with smooth `±1.2%` slewing and safe negative clamping in WASAPI loopback mode), and an urgent-priority `surround-audio-out` worker.
- **6 Playback Stability Profiles:** Added `Automatic` (default, adaptive `50–220 ms`), `Ultra Low Latency`, `Low Latency`, `Balanced`, `Smooth Audio`, and `Maximum Stability` in Android Settings.
- **Clock Drift & Resync Fixes:** Added PI occupancy drift stabilization (`±0.2%`), RTT-filtered periodic clock probes (no `AudioTrack` pauses), and 5 ms fade-out/fade-in underrun concealment.
- **Windows Capture & Host Pacing:** Added `timeBeginPeriod(1)` + preallocated buffers in `Capture.cs`, `120 ms` capture queue and sample-count WASAPI timestamps in `host.py`, controlled `--wav` `-500..+500 ms` relative front/rear delay, and `120 ms` debounced delay sliders on Windows & Android.
- **Documentation Reorganization:** Rewrote `README.md` as permanent product documentation and added `docs/AUDIO_STABILITY.md`, `docs/AUDIO_SYNCHRONIZATION.md`, `docs/PERFORMANCE_BENCHMARKS.md`, `docs/TEST_RESULTS.md`, `docs/KNOWN_ISSUES.md`, `docs/RELEASE_GUIDE.md`, and `docs/releases/v0.2.0.md` + `v0.2.1.md`.

## v0.2.0 Public Preview — 2026-12-03
**GitHub Release:** https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.0 (tag `v0.2.0`, pre-release)

- Native Windows WPF desktop application (`SurroundLink.exe`), DPAPI `TrustedStore`, gateway-unicast UDP discovery (`Pairing.cs`), 5 DSP modes (`Cinema`, `Anime`, `Music`, `Gaming`, `Mirror`), tray controls, portable ZIP, and Inno Setup 6 installer.
- Modernized Jetpack Compose Material 3 Android companion (`SurroundLink-Android-debug.apk` v0.2), adaptive vector icon, `AndroidKeyStore` RSA-2048 identity, approval verification modal, and hardened foreground `SpeakerService`.

## 0.1 development — 2026-12-03
Initial Windows WLAN and WASAPI helpers, Python streaming host, Android Java receiver, authenticated SL01 PCM protocol, controlled stereo WAV playback, timing controls, local build scripts and acceptance documentation.
