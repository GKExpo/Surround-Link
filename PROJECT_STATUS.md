# SurroundLink by STC — Project Status
Last updated: 2026-12-04 (`v0.3.0`). Verification labels: `BUILD_VERIFIED`, `UNIT_TESTED`, `HARDWARE_VERIFIED`, `VISUALLY_VERIFIED`, `BLOCKED`, `PENDING_OWNER`.

| Feature | Status | Verification Evidence | Remaining Work |
|---|---|---|---|
| **Android Native Oboe/AAudio Engine (`v0.3.0`)** | `HARDWARE_VERIFIED` | NDK `27.0` CMake build; `AAudio LowLatency/Shared` `10.7 ms` buf, `19.5–20.6 ms` HAL (`12.5x` < `v0.2.1` `244.2 ms`), `0` overflows | Release keystore signing |
| **AudioTrack Low-Latency & Compat Fallbacks** | `HARDWARE_VERIFIED` | `AudioTrack/LowLatency` (`85 ms` buf, `99.2 ms` HAL); `Compatibility` (`171 ms` buf, `244.2 ms` HAL) verified on `SM-A166P` | — |
| **Windows Controlled Front (`FrontRenderer.exe` + `Capture.exe`)** | `HARDWARE_VERIFIED` | `IAudioClient3` `10 ms` period, `0` underruns; `Steam Streaming Speakers` loopback -> `Realtek` verified cleanly | EV-signed proprietary `SurroundLinkVAD` driver |
| **Encrypted Real-Time UDP (`SLU1`) & ReplayWindow** | `UNIT_TESTED` / `HARDWARE_VERIFIED` | `test_v030.py` + `AudioEngineTest` pass; `0` loss / `0` OOO / `<= 1100 B` over hotspot with Public firewall hole punch | LAN router-based multi-hop test |
| **Xiph `libopus` (`5 ms` LowDelay + PLC)** | `UNIT_TESTED` / `HARDWARE_VERIFIED` | `61 B` / `77.4 µs` micro-bench pass; `test_v030.py` pass; live `SM-A166P` UDP Opus stream verified (`0` loss, `0.63 ms` chirp spread) | — |
| **Acoustic Auto Sync Calibration & Bidirectional Sync** | `HARDWARE_VERIFIED` | `-1.04 ms` on `Steam` controlled Trial 1 (`0` underruns); `+9.01 ms` median in `Cinema` mode; `+16.11 ms` in Opus 1st-step; rejected silence in unit test | Multi-pass chirp polish for noisy rooms |
| **Bluetooth Classic RFCOMM (`SLB1`)** | `BUILD_VERIFIED` | `SM-A166P` A2DP/LE Sink audited `false`; `BluetoothHelper.exe --list` verified on Dell G15; RSA-2048 + AES-256-GCM stack built | `PENDING_OWNER`: OS Bluetooth pairing & live RFCOMM benchmark |
| **Windows WPF App & Installer (`v0.3.0`)** | `VISUALLY_VERIFIED` / `BUILD_VERIFIED` | `SurroundLink.exe` (`0.3.0`), ZIP (`14.08 MB`), Setup EXE (`12.85 MB`), `SHA256SUMS.txt`, 7 Windows & Android screenshots verified | Owner Authenticode signing certificate |
| **SysVAD Virtual Driver Plan & Scaffold** | `BUILD_VERIFIED` (docs) | `docs/VIRTUAL_AUDIO_DEVICE.md` & `windows/driver/sysvad/*` authored cleanly | Build/HLK test in isolated VM + EV Attestation |
| **Human-Ear Audible Confirmation** | `PENDING_OWNER` | Acoustic mic & hardware telemetry verified; human listening not inferred from telemetry | Owner real-room movie/game listening check |
