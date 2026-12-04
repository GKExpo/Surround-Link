# Proprietary Virtual Audio Device Strategy (`SurroundLink Virtual Audio`)

## 1. Purpose
Windows `WASAPI` loopback captures audio already committed to a physical playback device, so Windows renders laptop front speakers immediately without allowing host-side delay compensation. When rear wireless playback adds 35–60 ms (or Bluetooth/stable modes add 100+ ms), controlled **front/rear time-alignment** requires capturing Windows system audio from an upstream virtual render endpoint and rendering delayed front audio to physical speakers via SurroundLink's `FrontRenderer.exe` (`IAudioClient3` event-driven).

In v0.3.0:
- **Verified without extra driver installation:** SurroundLink validated end-to-end controlled system-wide routing on the Dell G15 5530 + Galaxy `SM-A166P` using the already-present Microsoft/Valve signed **`Speakers (Steam Streaming Speakers)`** endpoint (`Capture.exe --device ...` -> `host.py` -> `FrontRenderer.exe --device Realtek` + `Oboe/AAudio UDP 5 ms`), achieving **`-1.04 ms` post-calibration acoustic mismatch** (`0` rear underruns, `0` front underruns, `0` overflows, `0` packet loss, `0 ppm` drift at `85/85 ms` ring lock).
- **Long-term proprietary solution:** A first-party **SurroundLink Virtual Audio Device (`SurroundLinkVAD`)** based on Microsoft's open-source **SysVAD** (System Virtual Audio Driver) PortCls/WaveRT WDK architecture.

---

## 2. Licensing & Non-Redistribution Boundaries
- **Third-Party Virtual Audio Drivers (e.g., VB-AUDIO Virtual Cable):** VB-CABLE is distributed by VB-AUDIO Software under Donationware/Commercial terms. Bundling, silent installation, or commercial redistribution requires explicit vendor licensing. SurroundLink by STC **does not** bundle or install third-party proprietary virtual audio drivers automatically. Users who already have a licensed virtual audio endpoint may select it explicitly in **Connectivity -> Controlled System-Wide Audio Routing**, or open **Windows Sound Settings** manually.
- **Microsoft SysVAD Reference Sample:** Distributed under the MIT License (`Microsoft/Windows-driver-samples/audio/sysvad`). SurroundLink's driver scaffold (`windows/driver/sysvad/`) maintains strict copyright/license separation and is **not compiled, signed, or installed automatically** on owner machines.

---

## 3. WDK & Build Toolchain Requirements
Building a kernel-mode WDM/PortCls WaveRT audio driver for Windows 11 (`x64` and `ARM64`) requires:
1. **Visual Studio 2022** with the **Desktop development with C++** workload and Spectre-mitigated libraries (`MSVC v143` x64/x86 and ARM64 Spectre libs).
2. **Windows SDK** matching the target OS build (`10.0.22621` / `10.0.26100`).
3. **Windows Driver Kit (WDK) 11** integrated with VS2022 (`WDK.vsix`), providing `km/` headers (`portcls.h`, `ks.h`, `ksmedia.h`), `Inf2Cat.exe`, `SignTool.exe`, and **Static Driver Verifier (SDV) / CodeQL** driver compliance checks.

---

## 4. Target Kernel & User-Mode Architecture
```
[Any Windows App: Browser / VLC / Game]
               |
               v (Default Playback Endpoint)
+--------------------------------------------------+
| SurroundLink Virtual Audio Device (PortCls/WaveRT)|  <-- 48 kHz Stereo Float/PCM16, 10 ms period
| Kernel cyclic DMA buffer + shared ring section   |
+--------------------------------------------------+
               | (DeviceIoControl / Shared Section + Event)
               v
+--------------------------------------------------+
| SurroundLink Engine (host.py / FrontRenderer.exe)|
| - Applies synchronized presentation delay (Front)|
| - Extracts & streams rear audio (UDP/TCP/BT)     |
+--------------------------------------------------+
        |                               |
        v (IAudioClient3 Exclusive/LowLat) v (SLU1 / SLB1 / SL02)
[Physical Laptop Speakers]        [Android Rear Phone]
```

### Key Subsystems
1. **PortCls / WaveRT Miniport (`CMiniportWaveRT`, `CMiniportWaveRTStream`):** Exposes a standard WASAPI render endpoint (`48000 Hz`, 2-channel, 16-bit/32-bit float; future optional `5.1` virtual multichannel mix).
2. **WaveRT Cyclic Ring & Timing:** Maps kernel cyclic buffer pages cleanly without extra kernel-to-kernel copies (`IMiniportWaveRTStream::AllocatePagesForMdl` / `AllocateAudioBuffer`). Supports **Notification-driven** (`KSPROPERTY_RTAUDIO_BUFFER_WITH_NOTIFICATION`) wakeups aligned at 5 ms / 10 ms periods.
3. **User-Mode IPC Transport:** Custom KS property / DeviceIoControl + named waitable `KEVENT` + read-only mapped ring view in user mode so `host.py` / `SurroundLink` reads raw frames directly with sub-millisecond wakeup and zero double-capture WASAPI mix overhead.
4. **Glitch, Sleep & Buffer Management:** When the user-mode SurroundLink service is disconnected or stopped, `SurroundLinkVAD` either silences cleanly (sink mode) or optionally passes audio untouched until `SurroundLink` claims controlled routing, preventing frozen Windows media players when the app exits. Power IRPs (`Dx`/`D0`) follow WDF/PortCls modern standby requirements (`CS`).
5. **INF Installation & Removal (`pnputil`):**
   - Install: `pnputil /add-driver SurroundLinkVAD.inf /install` (requires elevation + valid Microsoft-trusted signature).
   - Uninstall: `pnputil /delete-driver oemXX.inf /uninstall /force`.

---

## 5. Signing, Security & Distribution Blockers (Production Reality)
Windows 11 enforces **Kernel-Mode Code Signing (KMCS)**, **Secure Boot**, and **Hypervisor-Protected Code Integrity (HVCI / Memory Integrity)**. Self-signed test certificates **cannot** load on standard consumer Windows 11 machines unless Test Signing Mode (`bcdedit /set testsigning on`) and Secure Boot changes are enabled — which SurroundLink **explicitly refuses to do** on owner/end-user systems.

Production shipment requires all four steps:
1. **Organization Validation / Extended Validation (EV) Code Signing Certificate** registered with a **Microsoft Partner Center (Hardware Dev Center)** account.
2. **HLK / WDK Audio Test Suite** passing Windows Hardware Lab Kit audio fidelity, glitch, and PnP tests.
3. **Microsoft Hardware Dev Center Portal Submission (Attestation Signing or HLK Certification):** Microsoft counter-signs the `.sys` + `.cat` so Windows 11 Secure Boot + HVCI loads it cleanly out of the box.
4. **Installer Elevation:** Per-user `SurroundLink-Setup-x64.exe` uses `PrivilegesRequired=lowest`; installing a kernel audio driver later requires an optional **separate elevated driver installer / UAC prompt** only when the user explicitly opts into controlled system-wide virtual routing.

---

## 6. Next Engineering Milestones for `windows/driver/sysvad`
1. Clone Microsoft `Windows-driver-samples/audio/sysvad` into an isolated build VM with WDK 11 + VS2022.
2. Strip unused Bluetooth/USB/cellular telephony endpoints, keeping a single clean `SpeakerWaveRT` endpoint locked to `48000 Hz` 2ch.
3. Add a custom `KSPROPSETID_SurroundLinkVad` IOCTL interface + shared ring buffer notification event.
4. Validate in a Hyper-V test-signed Windows 11 VM (NEVER weakening the developer/owner host).
5. Complete Microsoft Partner Center EV Attestation Signing before bundling.
