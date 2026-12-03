# SurroundLink by STC — Project Status
Last updated: 2026-12-03 (`v0.2.1`). Verification labels: `BUILD_VERIFIED`, `UNIT_TESTED`, `INTEGRATION_TESTED`, `HARDWARE_VERIFIED`, `VISUALLY_VERIFIED`, `BLOCKED`, `PLANNED`.

| Feature | Status | Verification Evidence | Remaining Work |
|---|---|---|---|
| Native WPF desktop (`SurroundLink.exe` v0.2.1) | `VISUALLY_VERIFIED` | Compiled `.NET 4.8` (`92,672` bytes); debounced delay slider; window restore/taskbar fix; 6 screenshots inspected | Interactive end-to-end GUI session against live phone |
| Portable Windows ZIP (`SurroundLink-Windows-x64.zip` v0.2.1) | `BUILD_VERIFIED` | Built via `package.ps1` (`14,410,492` bytes) with CPython 3.11.9 & OpenSSL | Independent extraction verify on downloaded release asset |
| Per-user Windows installer (`SurroundLink-Setup-x64.exe` v0.2.1) | `BUILD_VERIFIED` | Built by Inno Setup 6 (`13,200,925` bytes); `NotSigned` | Interactive install/uninstall QA; owner signing cert |
| Windows capture & host pacing (`Capture.cs`, `host.py`) | `UNIT_TESTED` / `HARDWARE_VERIFIED` | `timeBeginPeriod(1)`, preallocated buffers, sample-count loopback timestamps, `-500..+500 ms` `--wav` delay; 9/9 Python tests pass | Controlled `--wav` external-mic alignment test |
| Decoupled Android audio engine (`PcmRingBuffer`, `DelayController`, `Receiver`) | `UNIT_TESTED` / `HARDWARE_VERIFIED` | `AudioEngineTest` + `WireTest` pass; **`0` AudioTrack underruns** across `9,000`-frame delay sweep (`-200..+350 ms`) & `10-min` (`59,800`-frame) Phone Hotspot run | Owner human-ear listening confirmation |
| Playback Stability Profiles (`Automatic` + 5 fixed) | `HARDWARE_VERIFIED` / `VISUALLY_VERIFIED` | `Automatic` adapted cleanly (`50–220 ms`, `9–11 ms` jitter, `864 ppm` drift over 10 min); Settings UI screenshot verified | User subjective comparison across profiles |
| UDP 47834 discovery, RSA approval & trusted reconnection | `HARDWARE_VERIFIED` | Tested Dell <-> Galaxy SM-A166P over Phone Hotspot (`SLD1`/`PHONE`/`OFFER`/`ACCEPT`/`KEY`, DPAPI `TrustedStore` & `TrustedComputers`) | Test explicit `REJECT` flow from UI |
| Modernized Android app (`MainActivity.kt` v0.2.1) | `VISUALLY_VERIFIED` / `HARDWARE_VERIFIED` | Gradle 8.13 (`versionCode=3`, `versionName=0.2.1`), `apksigner` pass, installed on SM-A166P; screenshots inspected | Release keystore signing |
| Screen-off Android playback & concurrent internet | `HARDWARE_VERIFIED` | `2 min` locked screen inside 10-min run (`18,000 -> 30,000` frames) with `0` underruns; `TCP 443` concurrent internet `True` | Test incoming phone call focus interruption |
| Windows Wi-Fi Direct (`PrivateNetwork.exe`) | `BLOCKED` | Timed out after 12 s while `Local Area Connection* 4` (`Wi-Fi Direct Virtual Adapter #4`) is `Up` at `72.2 Mbps` | Disable Mobile Hotspot and test interactively |
| Human-ear audible playback & acoustic mic sync | `PLANNED` | `AudioTrack` delivery (`0` underruns / 10 min) verified; human-ear & mic measurements pending | Owner listening test & external mic impulse capture |
