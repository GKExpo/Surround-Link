# SurroundLink AI Handover

## Last Updated
2026-12-03

## Current Agent
Antigravity

## Previous Agent
OpenAI Codex

## Git State
- **Branch:** `main`
- **Previous Release:** `v0.2.0` (tag `c8acac5`, Release ID `467910648`, pre-release, preserved untouched)
- **Latest Published Release:** `v0.2.1` (`SurroundLink by STC — v0.2.1 Audio Stability Update`, Release ID `468038063`, tag `b1c2aac`, `draft=false`, `prerelease=false`, `latest=true`, published `2026-12-03T16:36:53Z`, URL: https://github.com/GKExpo/Surround-Link/releases/tag/v0.2.1). Independently downloaded all 4 assets and verified `SHA256SUMS.txt`, portable ZIP entries (`47`), and `apksigner verify`.

## Current Development Objective
Eliminate the owner-reported manual delay stuttering around `>= +150 ms` and `<= -150 ms`, stabilize wireless playback to Bluetooth-like smoothness using a decoupled jitter ring buffer and dedicated playback worker, reorganize `README.md` as permanent product documentation, and publish + independently verify the official `v0.2.1` GitHub Release.

## Completed Work (`v0.2.1` Audio Stability & Documentation)
- **Root Cause Identified:**
  - `Receiver.java` (v0.2.0) coupled TCP packet reception and blocking `AudioTrack.write()` on one thread with only a `100 ms` `AudioTrack` buffer, zero prebuffering, blocking 5-RTT periodic clock probes, and a hard `-100 ms` discard cliff (`wait < -100_000 µs`). Waiting `>= 150 ms` starved `AudioTrack`, while negative trim triggered continuous frame-drop/underrun sawtooth stuttering.
  - `Capture.cs` slept under Windows' ~15.6 ms timer tick (`Thread.Sleep(3)`) and allocated per-packet buffers; `host.py` used wall-clock `now()` in WASAPI loopback mode (`13–16 ms` jitter).
- **Android Decoupled Audio Engine (`android/app/src/main/java/online/shardul/surroundlink/`):**
  - `PcmRingBuffer.java`: Preallocated `2,000 ms` circular `short[]` buffer (`96,000` samples at 48 kHz), fractional linear resampling (`0.95x–1.05x`), bounded overflow dropping, 5 ms fade-out/fade-in underrun concealment, and controlled `reanchorTo()` transitions.
  - `DelayController.java`: Independent tracking of `requestedDelayMs` (`-500..+500 ms`), `effectiveDelayMs` (clamped safely in WASAPI loopback mode to preserve a `25 ms` minimum buffer floor), `appliedDelayMs` (`±1.2%` smooth slewing for `<= 120 ms` changes, single controlled fade for larger jumps), `Automatic` jitter hysteresis (`50–220 ms`), PI clock drift stabilization (`±0.2%`), and `> 40 ms` RTT clock-probe outlier rejection.
  - `StabilityProfile.java`: 6 selectable stability profiles (`Automatic`, `Ultra Low Latency`, `Low Latency`, `Balanced`, `Smooth Audio`, `Maximum Stability`).
  - `Receiver.java` & `SpeakerService.java`: Decoupled `surround-net-rx` and `THREAD_PRIORITY_URGENT_AUDIO` `surround-audio-out` worker with startup prebuffering and expanded live diagnostics (`bufferOccupancyMs`, `targetBufferMs`, `audioTrackBufferMs`, `overflows`, `concealedFrames`, `underrunsPerMin`, `driftPpm`, `playbackRate`, `requestedDelayMs`, `effectiveDelayMs`).
  - `MainActivity.kt` & `app/build.gradle`: Bumped `versionCode 3`, `versionName '0.2.1'`; added **Playback stability** selector, `-500..+500 ms` debounced (`120 ms`) **Rear delay calibration** sheet with `Effective` delay and `Adjusting synchronization` indicators, and expanded **Diagnostics**.
- **Windows Capture, Host & Desktop (`windows/`):**
  - `Capture.cs`: Added `winmm.dll` `timeBeginPeriod(1)`/`timeEndPeriod(1)` with `Thread.Sleep(2)` and preallocated byte buffers.
  - `host.py`: Expanded capture queue to `maxsize=12`, added sample-count monotonic timestamps for WASAPI loopback (re-anchoring only across `> 150 ms` silence gaps), and added `-500..+500 ms` relative front/rear delay support in controlled `--wav` mode.
  - `Desktop.cs`, `Shell.xaml`, `setup.iss`: Bumped to `v0.2.1` and added `120 ms` `DispatcherTimer` debouncing on `DelaySlider`.
- **Tests:** Created `tests/AudioEngineTest.java`, updated `tests/android-wire.ps1` and `tests/test_host.py`.
- **Documentation:** Rewrote `README.md` as permanent product documentation and added `docs/AUDIO_STABILITY.md`, `docs/AUDIO_SYNCHRONIZATION.md`, `docs/PERFORMANCE_BENCHMARKS.md`, `docs/TEST_RESULTS.md`, `docs/KNOWN_ISSUES.md`, `docs/RELEASE_GUIDE.md`, `docs/releases/v0.2.0.md`, and `docs/releases/v0.2.1.md`.

## Automated Test & Build Results (`v0.2.1`)
- `python -m unittest discover -s tests -v`: **9/9 passed** (`0.299 s`).
- `.\tests\android-wire.ps1`: **Passed** (`WireTest` + `AudioEngineTest`).
- `.\windows\package.ps1`: **Exit 0**, built `SurroundLink.exe` (`92,672` bytes), `SurroundLink-Windows-x64.zip` (`14,410,492` bytes, SHA-256 `d75c8986996d5cecdbf9881a5443f0d8adc6d0a05c8e51c985266c6f4b860c1a`), `SurroundLink-Setup-x64.exe` (`13,200,925` bytes, SHA-256 `b029242205787c488e75dbf79f6313d95d72467e2316dcd5a2560e070b485b7c`, `NotSigned`).
- `.\android\build.ps1`: **Exit 0**, built & `apksigner verify` passed for `android/build/SurroundLink-Android-debug.apk` (`22,637,270` bytes, SHA-256 `2eacfdd1e9e78533e43eabef0aa533c586932db75f58995b63cf73b55cedf294`), installed on `SM-A166P` (`versionCode=3`, `versionName=0.2.1`).

## Hardware Verification (`v0.2.1`, Dell G15 5530 <-> Galaxy SM-A166P, Phone Hotspot)
- **Delay Sweep (`9,000` frames at `48 kHz`):** Exercised initial `-150 ms` -> `+50` -> `+150` -> `+350` -> `0` -> `-50` -> `-150` -> `-200` -> `0 ms` + `Cinema`/`Mirror` live mode switch + `TCP 443` concurrent internet (`True`) + `KEYCODE_SLEEP` screen-off. Measured **`0` AudioTrack underruns (`0.0/min`)**, `9–11 ms` jitter, `2.88 ms` RTT, `95 ppm` drift correction, and safe negative clamping (`-25..-55 ms`).
- **Sustained 10-Minute Streaming Test (`9 min 59 s`, `59,800` transmitted / `59,735` received frames, `59` periodic resyncs, including `2 min` screen locked `18,000 -> 30,000`):** Measured **`0` AudioTrack underruns (`0.0/min`)**, `0` overflows, `Ring buffer: 99/50 ms`, `Concealed: 152` frames, `Drift: 864 ppm (1.0009x)`, `RTT: 2.47 ms`, `Jitter: 9 ms`.

## Audible & Acoustic Verification Status
- **Human-ear audible playback:** Pending owner listening confirmation on the Galaxy `SM-A166P`.
- **Acoustic microphone synchronization:** Pending external-recorder measurement.

## Known Issues & Current Blockers
- Windows `SurroundLink-Setup-x64.exe` and `SurroundLink.exe` are unsigned (SmartScreen prompt expected); Android APK is debug-signed.
- `PrivateNetwork.exe` Wi-Fi Direct legacy GO remains blocked while `Local Area Connection* 4` (`Microsoft Wi-Fi Direct Virtual Adapter #4`) is `Up`.
- System-wide WASAPI loopback cannot independently delay front laptop speakers (`--wav` mode supports `-500..+500 ms` controlled front/rear scheduling).

## Exact Next Steps
1. Owner listening test on Dell + Galaxy `SM-A166P` at `0`, `+150`, `+300`, `+500 ms`, and negative trim to confirm subjective audio smoothness.
2. Disable Windows Mobile Hotspot (`Local Area Connection* 4`) and test `PrivateNetwork.exe` Wi-Fi Direct and shared-router LAN modes.
3. Measure external-mic acoustic front/rear alignment in `--wav` mode.

## Instructions for the Next AI Agent
Read `AGENTS.md`, `AI_CONTEXT.md`, `docs/AUDIO_STABILITY.md`, and `docs/AUDIO_SYNCHRONIZATION.md`. Never re-couple the network socket thread with `AudioTrack.write()`, never drop frames below the `25 ms` safe floor on negative delay requests, and remember `windows/package.ps1` uses Python `zipfile` to avoid Defender `FileShare.None` locks on newly compiled `.exe`s.
